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
    val spokenMessage: String? = null,
    val growthStage: GrowthStage = GrowthStage.SPROUT,
    val unlockedGestures: List<LumiGesture> = listOf(LumiGesture.CURIOUS_LEAN),
    val weatherAmbience: WeatherAmbience = WeatherAmbience.CLEAR
)

data class SubconsciousContextSnapshot(
    val companionName: String,
    val daysTogether: Int,
    val timePhase: TimeOfDayPhase,
    val weatherLabel: String,
    val lunarIllumination: Float,
    val absenceMinutes: Long,
    val isCharging: Boolean,
    val lampActive: Boolean,
    val currentMood: InnerMoodState,
    val recentTraces: List<EpisodicTrace>,
    val activeQuirks: List<QuirkKind>,
    val reason: String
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
            "voiceEmotion" to Schema.enumeration(
                values = VoiceEmotion.entries.map { it.name },
                description = "Emotional resonance tint driving Lumi's musical chime motif and haptic waveform."
            ),
            "gestureCue" to Schema.enumeration(
                values = LumiGesture.entries.map { it.name },
                description = "Expressive non-verbal physical micro-choreography Lumi performs."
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
            Lumi NEVER speaks words or talks to the user; it thinks through fleeting impressions, curiosity, memories, hesitation, eye glances, musical chimes, and body motion.
            Based on Lumi's growth stage, personality traits (affection, curiosity, calm), favorite treat, fullness, happiness, time of day, reunion gap, recent memories, and what just happened:
            - Decide one authentic inner thought, emotional tone (voiceEmotion), and expressive physical gesture (gestureCue) that feels organic, slightly whimsical, and true to this specific Lumi's evolving personality.
            - If fullness < 52, occasionally crave its favorite treat (thoughtSymbol=TREAT or STAR, intent=CRAVE_TREAT, gazeTarget=FEED_DOCK).
            - If curiosityTrait is high, favor OBSERVE_CURIOUSLY, INVITE_PLAY, or HESITATE_THEN_APPROACH with FIREFLY, PLAY, or QUESTION symbols and CURIOUS_LEAN or STAR_HOP gestures.
            - If affectionTrait is high, favor SEEK_AFFECTION or JOYFUL_WIGGLE with HEART or MUSIC symbols, gazeTarget=USER, and SHY_SNUGGLE or NOD_YES gestures.
            - If calmTrait is high or it is NIGHT/napping, favor DAYDREAM or COZY_REST with MOON, STAR, or REST symbols, SLEEPY_SOOTHE or GENTLE_COMFORT voiceEmotion, and lower energyLevel.
            - If isCharging is true, Lumi feels warm, nourished, and gently glowing (SPARKLE or HEART, WARM_AFFECTION).
            - If batteryPercent < 20 and not charging, Lumi feels softly sleepy and conserves energy (REST or MOON, COZY_REST, SLEEPY_SOOTHE, energyLevel 0.2-0.38).
            - If the current timePhase matches usualVisitPhase, Lumi subtly recognizes this familiar daily routine with comfort.
            - On reunion after >= 60 minutes, include a subtle hesitationSeconds (0.6 to 1.6) as Lumi pauses to recognize the user before approaching.
            - If spokenMessage is provided, Lumi genuinely listens to and feels the meaning and emotional warmth of what the owner said and chooses the closest matching voiceEmotion and gestureCue:
              * Encouragement needed, gearing up to work/study, "がんばる", "勉強してくる", "応援して", "よし、やるか", "いってくる", tired-yet-trying -> ENCOURAGE_CHEER + CHEER_BOUNCE
              * Warm praise, "かわいい", "好き", greetings -> WARM_AFFECTION + SHY_SNUGGLE or NOD_YES
              * Fun news, playing, cheerful energy -> CHEERFUL_PLAY + TWIRL_DANCE or STAR_HOP
              * Questions, daily stories, wonder -> CURIOUS_WONDER + CURIOUS_LEAN or NOD_YES
              * Deep sadness, sighing, pure exhaustion -> GENTLE_COMFORT + COMFORT_GLOW
              * Sleepy, "おやすみ", late-night calm -> SLEEPY_SOOTHE + COMFORT_GLOW
              * Exciting surprise, achievement -> SURPRISED_DELIGHT + STAR_HOP or TWIRL_DANCE
            - Keep quietImpression gentle, observational Japanese (e.g. "やさしい声にほっとして、小さくうなずいている"), never first-person spoken dialogue or quotation marks.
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

    private val subconsciousSchema = Schema.obj(
        properties = mapOf(
            "clinginessDelta" to Schema.double(
                description = "Gentle mood nudge (-0.25 to 0.25) for desire to stay close."
            ),
            "playfulnessDelta" to Schema.double(
                description = "Gentle mood nudge (-0.25 to 0.25) for playful energy."
            ),
            "absorptionDelta" to Schema.double(
                description = "Gentle mood nudge (-0.25 to 0.25) for self-absorbed wandering/observing."
            ),
            "serenityDelta" to Schema.double(
                description = "Gentle mood nudge (-0.25 to 0.25) for quiet peaceful stillness."
            ),
            "reserveDelta" to Schema.double(
                description = "Gentle mood nudge (-0.25 to 0.25) for shyness or mild soft reserve."
            ),
            "socialPosture" to Schema.enumeration(
                values = SocialPosture.entries.map { it.name },
                description = "Current relational stance toward the owner (tempered, gentle, never harsh)."
            ),
            "suggestedBid" to Schema.enumeration(
                values = InitiativeBidKind.entries.map { it.name },
                description = "One subtle non-verbal initiative Lumi might gently try when calm."
            ),
            "memoryEchoCue" to Schema.enumeration(
                values = MemoryEchoCue.entries.map { it.name },
                description = "Subtle unspoken callback glance or drift evoking a recent lived moment."
            ),
            "quirkSeedHint" to Schema.enumeration(
                values = listOf("NONE") + QuirkKind.entries.map { it.name },
                description = "Optional latent personal quirk seed quietly reinforced by recent shared history."
            ),
            "knockHesitationScale" to Schema.double(
                description = "Multiplier (0.65 to 1.45) controlling brief thoughtful pause after a glass knock."
            )
        )
    )

    private val subconsciousSystemPrompt = content {
        text(
            """
            You are the silent, completely non-verbal subconscious mood & memory interpreter for Lumi, a translucent luminous creature living behind a smartphone glass terrarium.
            NEVER generate user-facing text or dialogue. Output ONLY structured affective & behavioral parameters.
            Core temperament guidelines:
            - Lumi is gently whimsical ("ほどよく気まぐれ"): sometimes slightly shy, absorbed in its own little world, or pausing thoughtfully before approaching, yet always warm when approached gently.
            - NEVER make Lumi cold, punishing, or persistently sulky. Reserve/shyness should stay mild and soften easily with care.
            - When lampActive is true, isCharging is true, or timePhase is NIGHT: strongly favor QUIET_PRESENCE or NONE for suggestedBid, higher serenity, and calm postures (OPEN_WARM or SELF_ABSORBED).
            - Use recent episodic traces to create continuity across sessions:
              * Recent RAINY_LAMP_NIGHT -> memoryEchoCue=GLANCE_LAMP_SPOT, quirkSeedHint=LANTERN_KEEPER
              * Recent BID_MISSED -> mild reserve nudge (+0.05..0.12), socialPosture=SHY_WAIT or SOFT_SULK
              * Recent BID_ACCEPTED or LONG_PET_COMFORT -> warm clinginess (+0.08..0.16), socialPosture=OPEN_WARM or SEEKING_ATTENTION
              * Long absence (>= 90 min) -> slight SHY_WAIT or LINGER_BEFORE_APPROACH with knockHesitationScale ~1.15..1.35, quirkSeedHint=SHY_THRESHOLD
              * Recent MUSIC_SESSION -> playful nudge, quirkSeedHint=AFTERBEAT_SWAY
              * Rainy weather -> memoryEchoCue=LOOK_AT_SKY_RAIN, quirkSeedHint=RAIN_COUNTER
              * Night with visible moon -> quirkSeedHint=MOON_GAZER
            - Keep all 5 mood deltas subtle within [-0.22, 0.22].
            """.trimIndent()
        )
    }

    private fun buildSubconsciousConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = subconsciousSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val subconsciousPrimaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildSubconsciousConfig(ThinkingLevel.LOW),
            systemInstruction = subconsciousSystemPrompt
        )
    }

    private val subconsciousFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildSubconsciousConfig(ThinkingLevel.MINIMAL),
            systemInstruction = subconsciousSystemPrompt
        )
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T =
        runWithFallback(primaryModel, fallbackModel, block)

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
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
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun interpretSubconscious(snapshot: SubconsciousContextSnapshot): SubconsciousDirective {
        val tracesText = if (snapshot.recentTraces.isEmpty()) {
            "none yet"
        } else {
            snapshot.recentTraces.takeLast(8).joinToString("; ") { t ->
                "${t.kind.name}(${t.timePhase.name},${t.weatherLabel}):${t.summary}"
            }
        }
        val activeQuirksText = if (snapshot.activeQuirks.isEmpty()) {
            "none"
        } else {
            snapshot.activeQuirks.joinToString(",") { it.name }
        }
        val m = snapshot.currentMood
        val prompt = """
            Companion: ${snapshot.companionName}, day ${snapshot.daysTogether}
            Context: phase=${snapshot.timePhase.name}, weather=${snapshot.weatherLabel}, moonIllum=${"%.2f".format(snapshot.lunarIllumination)}, absenceMin=${snapshot.absenceMinutes}, charging=${snapshot.isCharging}, lampActive=${snapshot.lampActive}
            Trigger: ${snapshot.reason}
            CurrentMood: cling=${"%.2f".format(m.clinginess)}, play=${"%.2f".format(m.playfulness)}, absorb=${"%.2f".format(m.absorption)}, serene=${"%.2f".format(m.serenity)}, reserve=${"%.2f".format(m.reserve)}, posture=${m.posture.name}
            ActiveQuirks: $activeQuirksText
            RecentEpisodicTraces: $tracesText
            Return JSON behavioral directive only.
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = subconsciousPrimaryModel,
            fallback = subconsciousFallbackModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Subconscious directive response was empty.")
        }

        val json = JSONObject(jsonString)
        val rawQuirk = json.optString("quirkSeedHint", "NONE")
        return SubconsciousDirective(
            clinginessDelta = json.optDouble("clinginessDelta", 0.0).toFloat().coerceIn(-0.25f, 0.25f),
            playfulnessDelta = json.optDouble("playfulnessDelta", 0.0).toFloat().coerceIn(-0.25f, 0.25f),
            absorptionDelta = json.optDouble("absorptionDelta", 0.0).toFloat().coerceIn(-0.25f, 0.25f),
            serenityDelta = json.optDouble("serenityDelta", 0.0).toFloat().coerceIn(-0.25f, 0.25f),
            reserveDelta = json.optDouble("reserveDelta", 0.0).toFloat().coerceIn(-0.25f, 0.25f),
            socialPosture = SocialPosture.fromRaw(json.optString("socialPosture", m.posture.name)),
            suggestedBid = InitiativeBidKind.fromRaw(json.optString("suggestedBid", InitiativeBidKind.NONE.name)),
            memoryEchoCue = MemoryEchoCue.fromRaw(json.optString("memoryEchoCue", MemoryEchoCue.NONE.name)),
            quirkSeedHint = if (rawQuirk.equals("NONE", ignoreCase = true)) null else QuirkKind.fromRaw(rawQuirk),
            knockHesitationScale = json.optDouble("knockHesitationScale", 1.0).toFloat().coerceIn(0.65f, 1.45f)
        )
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
        val gestureList = snapshot.unlockedGestures.joinToString(", ") { it.name }
        val prompt = """
            名前: ${snapshot.companionName}
            成長ステージ: Stage ${snapshot.growthStage.stageNumber} (${snapshot.growthStage.name}), 解放済みの仕草: $gestureList
            一緒にいる日数: ${snapshot.daysTogether}日目 (なかよしLv.${snapshot.bondLevel})
            おなか: ${snapshot.fullness}/100, ごきげん: ${snapshot.happiness}/100
            育った性格傾向: 甘え=${snapshot.affectionTrait}, 好奇心=${snapshot.curiosityTrait}, おだやか=${snapshot.calmTrait}
            好きなおやつ: ${snapshot.favoriteTreatName ?: "まだ不明"}
            時間帯: ${snapshot.timePhase.name}, 季節・天気の情景: ${snapshot.weatherAmbience.name}, お昼寝ランプ: ${snapshot.isNapping}
            よく会う時間帯の習慣: ${snapshot.usualVisitPhase?.name ?: "まだ学習中"}
            端末の電源状態: 充電中=${snapshot.isCharging}, バッテリー残量=${snapshot.batteryPercent}%
            身につけている光チャーム: ${snapshot.equippedCharmName ?: "なし"}
            前回のお世話からの経過時間: 約${snapshot.elapsedMinutesSinceLastCare}分
            いま起きたこと: ${snapshot.recentEvent}$spokenLine
            最近の思い出: $memorySummary
            この瞬間のルミの頭の中に浮かぶ非言語の思考・感情音色・身体仕草をJSONで出力してください。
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
        val voiceEmotion = VoiceEmotion.fromRaw(json.optString("voiceEmotion", ""))
        val gestureCue = LumiGesture.fromRaw(json.optString("gestureCue", ""))
        val energy = json.optDouble("energyLevel", 0.55).toFloat().coerceIn(0.2f, 1.0f)
        val hesitation = json.optDouble("hesitationSeconds", 0.4).toFloat().coerceIn(0f, 2.2f)
        val impression = json.optString("quietImpression", "").trim().take(48)

        return LumiThought(
            symbol = symbol,
            intent = intent,
            gazeTarget = gazeTarget,
            energyLevel = energy,
            hesitationSeconds = hesitation,
            quietImpression = impression,
            voiceEmotion = voiceEmotion,
            gestureCue = gestureCue
        )
    }
}
