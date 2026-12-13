const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validCompanionPayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    name: "ルミ",
    auraColor: "MOONBEAM",
    equippedCharm: "NONE",
    usualVisitPhase: "",
    fullness: 85,
    happiness: 85,
    bondExp: 0,
    bondLevel: 1,
    petCount: 0,
    feedCount: 0,
    playCount: 0,
    affectionTrait: 20,
    curiosityTrait: 20,
    calmTrait: 20,
    favoriteTreat: "",
    createdAt: timestamp,
    lastInteractionAt: timestamp,
    updatedAt: timestamp,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied read and write on companions and memories", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("companions").doc("main").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("companions")
      .doc("main")
      .set(validCompanionPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
});

test("Owner: valid companion create, care update with personality/habits, and charm customization succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const companionRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("companions")
    .doc("main");

  const created = new Date(Date.now() - 10000);
  await assertSucceeds(companionRef.set(validCompanionPayload(ALICE_UID, created)));
  await assertSucceeds(companionRef.get());

  // Action 1: Care interaction update (mirroring CompanionRepository.recordCareAction)
  const interactionTime = new Date(Date.now() - 1000);
  await assertSucceeds(
    companionRef.update({
      fullness: 95,
      happiness: 98,
      bondExp: 18,
      bondLevel: 1,
      feedCount: 1,
      affectionTrait: 24,
      curiosityTrait: 22,
      calmTrait: 25,
      favoriteTreat: "STAR_DROP",
      usualVisitPhase: "NIGHT",
      lastInteractionAt: interactionTime,
      updatedAt: interactionTime,
    })
  );

  // Action 2: Customization update (mirroring CompanionRepository.updateProfile & updateCharm)
  await assertSucceeds(
    companionRef.update({
      name: "るみまる",
      auraColor: "SKY_CYAN",
      equippedCharm: "DEW_DROP",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner: companion rejects shadow fields, @DocumentId id field, immutable edits, and out-of-bounds values", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const companionRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("companions")
    .doc("main");

  // Reject extra `id` field
  await assertFails(
    companionRef.set({
      ...validCompanionPayload(ALICE_UID),
      id: "main",
    })
  );

  // Reject shadow/ghost field
  await assertFails(
    companionRef.set({
      ...validCompanionPayload(ALICE_UID),
      isAdmin: true,
    })
  );

  // Reject future timestamp
  await assertFails(
    companionRef.set(validCompanionPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Create valid doc first
  const created = new Date(Date.now() - 10000);
  await assertSucceeds(companionRef.set(validCompanionPayload(ALICE_UID, created)));

  // Reject modifying createdAt
  await assertFails(
    companionRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject out-of-bounds fullness (> 100)
  await assertFails(
    companionRef.update({
      fullness: 150,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject out-of-bounds affectionTrait (> 100)
  await assertFails(
    companionRef.update({
      affectionTrait: 101,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid favoriteTreat
  await assertFails(
    companionRef.update({
      favoriteTreat: "INVALID_SNACK",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid equippedCharm
  await assertFails(
    companionRef.update({
      equippedCharm: "FAKE_CROWN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid usualVisitPhase
  await assertFails(
    companionRef.update({
      usualVisitPhase: "MIDNIGHT_INVALID",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid auraColor
  await assertFails(
    companionRef.update({
      auraColor: "NEON_INVALID",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mixing care and customization keys not allowed together (ghost combo)
  await assertFails(
    companionRef.update({
      name: "るみ",
      happiness: 100,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Bob cannot read, write, or delete Alice's companion or memories", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("companions")
      .doc("main")
      .set(validCompanionPayload(ALICE_UID));
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_1")
      .set({
        userId: ALICE_UID,
        category: "MILESTONE",
        message: "はじめて出会った日",
        createdAt: new Date(Date.now() - 5000),
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("companions").doc("main").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("companions")
      .doc("main")
      .update({ name: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete()
  );
});

test("Owner: memory CRUD and ordered list query succeed; invalid memory fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const memoriesCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("memories");

  // Empty subcollection query succeeds (mirroring CompanionRepository.observeMemories)
  await assertSucceeds(memoriesCol.orderBy("createdAt", "desc").limit(40).get());

  // Create valid memory
  const created = new Date(Date.now() - 3000);
  await assertSucceeds(
    memoriesCol.doc("mem_1").set({
      userId: ALICE_UID,
      category: "NOTE",
      message: "今日もぷかぷかしててかわいい",
      createdAt: created,
    })
  );

  // Ordered query with document succeeds
  await assertSucceeds(memoriesCol.orderBy("createdAt", "desc").limit(40).get());

  // Update message succeeds
  await assertSucceeds(
    memoriesCol.doc("mem_1").update({
      message: "今日もなでたらニコニコしてた",
    })
  );

  // Reject oversized message (> 140 chars)
  await assertFails(
    memoriesCol.doc("mem_2").set({
      userId: ALICE_UID,
      category: "NOTE",
      message: "あ".repeat(141),
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid category
  await assertFails(
    memoriesCol.doc("mem_3").set({
      userId: ALICE_UID,
      category: "UNKNOWN",
      message: "テスト",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Delete succeeds
  await assertSucceeds(memoriesCol.doc("mem_1").delete());
});

test("Keepsakes: unauth denied, owner create/ordered query/delete succeed, invalid/immutable/cross-user denied", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("keepsakes").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("keepsakes").doc("ks_unauth").set({
      userId: ALICE_UID,
      kind: "DAWN_DEW",
      seed: 12345,
      tonePitchIndex: 2,
      collectedAt: new Date(Date.now() - 2000),
    })
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const keepsakesCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("keepsakes");

  // Empty ordered query succeeds (mirrors CompanionRepository.observeKeepsakes)
  await assertSucceeds(keepsakesCol.orderBy("collectedAt", "desc").limit(80).get());

  // Valid create succeeds
  const collected = new Date(Date.now() - 3000);
  await assertSucceeds(
    keepsakesCol.doc("ks_1").set({
      userId: ALICE_UID,
      kind: "SEASON_CRYSTAL",
      seed: 482913,
      tonePitchIndex: 5,
      collectedAt: collected,
    })
  );

  // Ordered query and single get succeed
  await assertSucceeds(keepsakesCol.doc("ks_1").get());
  await assertSucceeds(keepsakesCol.orderBy("collectedAt", "desc").limit(80).get());

  // Keepsakes are immutable once collected
  await assertFails(
    keepsakesCol.doc("ks_1").update({
      tonePitchIndex: 3,
    })
  );

  // Reject extra @DocumentId `id` field
  await assertFails(
    keepsakesCol.doc("ks_bad_id").set({
      id: "ks_bad_id",
      userId: ALICE_UID,
      kind: "DAWN_DEW",
      seed: 100,
      tonePitchIndex: 0,
      collectedAt: collected,
    })
  );

  // Reject invalid kind
  await assertFails(
    keepsakesCol.doc("ks_bad_kind").set({
      userId: ALICE_UID,
      kind: "FAKE_GEM",
      seed: 100,
      tonePitchIndex: 0,
      collectedAt: collected,
    })
  );

  // Reject out-of-bounds seed (> 999999)
  await assertFails(
    keepsakesCol.doc("ks_bad_seed").set({
      userId: ALICE_UID,
      kind: "LAMP_EMBER",
      seed: 1000000,
      tonePitchIndex: 1,
      collectedAt: collected,
    })
  );

  // Reject out-of-bounds tonePitchIndex (> 7)
  await assertFails(
    keepsakesCol.doc("ks_bad_pitch").set({
      userId: ALICE_UID,
      kind: "CHARGE_AMBER",
      seed: 42,
      tonePitchIndex: 8,
      collectedAt: collected,
    })
  );

  // Reject future collectedAt timestamp
  await assertFails(
    keepsakesCol.doc("ks_future").set({
      userId: ALICE_UID,
      kind: "MIDNIGHT_STAR",
      seed: 42,
      tonePitchIndex: 4,
      collectedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user isolation: Bob cannot read, create, or delete Alice's keepsakes
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceKeepsakesAsBob = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("keepsakes");
  await assertFails(aliceKeepsakesAsBob.get());
  await assertFails(aliceKeepsakesAsBob.doc("ks_1").get());
  await assertFails(aliceKeepsakesAsBob.doc("ks_1").delete());
  await assertFails(
    aliceKeepsakesAsBob.doc("ks_bob").set({
      userId: BOB_UID,
      kind: "DUSK_PETAL",
      seed: 77,
      tonePitchIndex: 2,
      collectedAt: collected,
    })
  );

  // Owner delete succeeds
  await assertSucceeds(keepsakesCol.doc("ks_1").delete());
});

