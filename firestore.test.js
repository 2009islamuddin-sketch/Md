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

test("Unauthenticated user: cannot read or write any VibeReel collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("reels").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reels")
      .doc("reel_1")
      .set({
        userId: ALICE_UID,
        caption: "Hack",
        videoUri: "https://example.com/v.mp4",
        soundTitle: "Original Audio",
        category: "For You",
        likesCount: 0,
        commentsCount: 0,
        createdAt: past,
        updatedAt: past,
      })
  );
});

test("Authenticated owner: profile create with Google name/email/avatar and partial update succeed; ghost fields, cross-user PII read, & immutable edits fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Creator",
      handle: "@alice_vibe",
      email: "alice@gmail.com",
      bio: "Filmmaker & dancer",
      avatarUrl: "https://lh3.googleusercontent.com/a/alice-avatar",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Cross-user PII read must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bio: "Updated creator bio",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt edit
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field (e.g., isAdmin)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Authenticated owner: reel create, partial update, list, and delete succeed; invalid fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // List empty subcollection must succeed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reels").get()
  );

  // Create reel matching Kotlin payload (no `id` key)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reels")
      .doc("reel_1")
      .set({
        userId: ALICE_UID,
        caption: "Neon night vibes",
        hashtags: "#neon #dance",
        videoUri: "https://example.com/clip.mp4",
        soundTitle: "Midnight Synth",
        category: "Dance",
        likesCount: 0,
        commentsCount: 0,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Partial update on caption and counts succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reels")
      .doc("reel_1")
      .update({
        likesCount: 1,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject extra `id` field matching @DocumentId trap
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reels")
      .doc("reel_2")
      .set({
        id: "reel_2",
        userId: ALICE_UID,
        caption: "Bad ID",
        videoUri: "https://example.com/clip.mp4",
        soundTitle: "Audio",
        category: "For You",
        likesCount: 0,
        commentsCount: 0,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reels")
      .doc("reel_future")
      .set({
        userId: ALICE_UID,
        caption: "Future",
        videoUri: "https://example.com/clip.mp4",
        soundTitle: "Audio",
        category: "For You",
        likesCount: 0,
        commentsCount: 0,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reels")
      .doc("reel_1")
      .delete()
  );
});

test("Authenticated owner: interactions, comments, and following subcollections work; cross-user access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("interactions")
      .doc("curated_1")
      .set({
        userId: ALICE_UID,
        reelId: "curated_1",
        liked: true,
        saved: false,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("interactions")
      .doc("curated_1")
      .update({
        saved: true,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("comments")
      .doc("comment_1")
      .set({
        userId: ALICE_UID,
        reelId: "curated_1",
        authorName: "Alice Creator",
        authorHandle: "@alice_vibe",
        text: "Love this transition!",
        createdAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("following")
      .doc("creator_aria")
      .set({
        userId: ALICE_UID,
        creatorId: "creator_aria",
        creatorHandle: "@aria_beats",
        creatorName: "Aria Chen",
        createdAt: past,
      })
  );

  // Cross-user isolation: Bob cannot read or write Alice's collections
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("reels").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("interactions")
      .doc("curated_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("comments")
      .doc("comment_1")
      .delete()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("following")
      .doc("creator_aria")
      .get()
  );
});
