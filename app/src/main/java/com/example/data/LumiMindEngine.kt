package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "LumiMindEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class MindContextSnapshot(
    val companionName: String,
    val bondLevel: Long,
    val daysTogether: Int,
    val fullness: Int,
    val happiness: Int,
    val affectionTrait: Long,
    val curiosityTrait: Long,
    val calmTrait: Long,
    val favoriteTreatName: String?,
    val timePhase: TimeOfDayPhase,
    val isNapping: Boolean,
    val elapsedMinutesSinceLastCare: Long,
    val recentEvent: String,
    val recentMemories: List<String>,
    val isCharging: Boolean = false,
    val batteryPercent: Int = 85,
    val usualVisitPhase: TimeOfDayPhase? = null,
    val equippedCharmName: String? = null,
    val spokenMessage: String? = null
)

class LumiMindEngine {

    private val mindSchema = Schema.obj(
        properties = mapOf(
            "thoughtSymbol" to Schema.enumeration(
                values = ThoughtSymbol.entries.map { it.name },
                description = "Single iconic non-verbal symbol floating in Lumi's thought bubble."
            ),
            "intent" to Schema.enumeration(
                values = MindIntent.entries.map { it.name },
                description = "Physical behavioral intent expressed purely through motion and timing."
            ),
            "gazeTarget" to Schema.enumeration(
                values = MindGazeTarget.entries.map { it.name },
                description = "Where Lumi's glowing pill eyes should glance while thinking."
            ),
            "energyLevel" to Schema.double(
                description = "Floating motion energy from 0.2 (sleepy/serene) to 1.0 (bouncy/excited)."
            ),
            "hesitationSeconds" to Schema.double(
                description = "Brief thoughtful pause (0.0 to 2.0 seconds) before Lumi acts, showing deliberation rather than pure reflex."
            ),
            "quietImpression" to Schema.string(
                description = "Short poetic third-person observation in Japanese (12-34 chars, no speech quotes) describing Lumi's unspoken inner state for the quiet mind card."
            )
        )
    )

    private val systemPrompt = content {
        text(
            """
            You are the quiet, non-verbal subconscious mind of Lumi, a tiny translucent glowing orb creature living inside a smartphone.
            Lumi NEVER speaks words or talks to the user; it thinks through fleeting impressions, curiosity, memories, hesitation, eye glances, and body motion.
            Based on Lumi's personality traits (affection, curiosity, calm), favorite treat, fullness, happiness, time of day, reunion gap, recent memories, and what just happened:
            - Decide one authentic inner thought and behavioral intention that feels organic, slightly whimsical, and true to this specific Lumi's evolving personality.
            - If fullness < 52, occasionally crave its favorite treat (thoughtSymbol=TREAT or STAR, intent=CRAVE_TREAT, gazeTarget=FEED_DOCK).
            - If curiosityTrait is high, favor OBSERVE_CURIOUSLY, INVITE_PLAY, or HESITATE_THEN_APPROACH with FIREFLY, PLAY, or QUESTION symbols.
            - If affectionTrait is high, favor SEEK_AFFECTION or JOYFUL_WIGGLE with HEART or MUSIC symbols and gazeTarget=USER.
            - If calmTrait is high or it is NIGHT/napping, favor DAYDREAM or COZY_REST with MOON, STAR, or REST symbols and lower energyLevel.
            - If isCharging is true, Lumi feels warm, nourished, and gently glowing (SPARKLE or HEART, calm-to-joyful energy).
            - If batteryPercent < 20 and not charging, Lumi feels softly sleepy and conserves energy (REST or MOON, COZY_REST, energyLevel 0.2-0.38).
            - If the current timePhase matches usualVisitPhase, Lumi subtly recognizes this familiar daily routine with comfort.
            - On reunion after >= 60 minutes, include a subtle hesitationSeconds (0.6 to 1.6) as Lumi pauses to recognize the user before approaching.
            - If spokenMessage is provided, Lumi genuinely listens to and feels the meaning and emotion of what the owner said (e.g., greetings, praise, tiredness, hunger/treats, wanting to play, daily stories) and responds purely non-verbally with a matching thoughtSymbol, intent, gazeTarget, energyLevel, and a warm third-person Japanese quietImpression that reflects understanding what was heard without ever speaking back in quotes.
            - Keep quietImpression gentle, observational Japanese (e.g. "さっきの光を思い出しながら、そっと様子をうかがっている"), never first-person spoken dialogue.
            """.trimIndent()
        )
    }

    private fun buildGenerationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = mindSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        // gemini-4-hydrogen requires ThinkingLevel.LOW (never MINIMAL).
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildGenerationConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildGenerationConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateThought(snapshot: MindContextSnapshot): LumiThought {
        val memorySummary = if (snapshot.recentMemories.isEmpty()) {
            "まだ出会ったばかり"
        } else {
            snapshot.recentMemories.take(4).joinToString(" / ")
        }
        val spokenLine = snapshot.spokenMessage
            ?.takeIf { it.isNotBlank() }
            ?.let { "\n            飼い主さんがマイクで話しかけた言葉: 「$it」" }
            .orEmpty()
        val prompt = """
            名前: ${snapshot.companionName}
            一緒にいる日数: ${snapshot.daysTogether}日目 (なかよしLv.${snapshot.bondLevel})
            おなか: ${snapshot.fullness}/100, ごきげん: ${snapshot.happiness}/100
            育った性格傾向: 甘え=${snapshot.affectionTrait}, 好奇心=${snapshot.curiosityTrait}, おだやか=${snapshot.calmTrait}
            好きなおやつ: ${snapshot.favoriteTreatName ?: "まだ不明"}
            時間帯: ${snapshot.timePhase.name}, お昼寝ランプ: ${snapshot.isNapping}
            よく会う時間帯の習慣: ${snapshot.usualVisitPhase?.name ?: "まだ学習中"}
            端末の電源状態: 充電中=${snapshot.isCharging}, バッテリー残量=${snapshot.batteryPercent}%
            身につけている光チャーム: ${snapshot.equippedCharmName ?: "なし"}
            前回のお世話からの経過時間: 約${snapshot.elapsedMinutesSinceLastCare}分
            いま起きたこと: ${snapshot.recentEvent}$spokenLine
            最近の思い出: $memorySummary
            この瞬間のルミの頭の中に浮かぶ非言語の思考と行動意図をJSONで出力してください。
        """.trimIndent()

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("思考の生成結果が空でした。")
        }

        val json = JSONObject(jsonString)
        val symbol = ThoughtSymbol.fromRaw(json.optString("thoughtSymbol", "SPARKLE"))
        val intent = MindIntent.fromRaw(json.optString("intent", "DAYDREAM"))
        val gazeTarget = MindGazeTarget.fromRaw(json.optString("gazeTarget", "USER"))
        val energy = json.optDouble("energyLevel", 0.55).toFloat().coerceIn(0.2f, 1.0f)
        val hesitation = json.optDouble("hesitationSeconds", 0.4).toFloat().coerceIn(0f, 2.2f)
        val impression = json.optString("quietImpression", "").trim().take(48)

        return LumiThought(
            symbol = symbol,
            intent = intent,
            gazeTarget = gazeTarget,
            energyLevel = energy,
            hesitationSeconds = hesitation,
            quietImpression = impression
        )
    }
}
