const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "aliceUid123456";
const BOB_UID = "bobUid789012";
const EVE_UID = "eveUid345678";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const SAMPLE_PUBKEY =
  "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE1234567890abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ==";
const SAMPLE_FP = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55";
const past = () => new Date(Date.now() - 5000);
const recent = () => new Date(Date.now() - 1000);
const future = () => new Date(Date.now() + 120000);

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

// ---- 1. Public Directory ----

test("public_directory: owner can create/update without PII; list requires discoverable==true", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = past();

  await assertFails(unauthDb.collection("public_directory").doc(ALICE_UID).get());

  await assertSucceeds(
    aliceDb.collection("public_directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Ayeconet",
      handle: "alice_1234",
      about: "Encrypted on Ayeconet Instant Messenger",
      publicKey: SAMPLE_PUBKEY,
      keyFingerprint: SAMPLE_FP,
      onlineStatus: "online",
      discoverable: true,
      lastSeenAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject PII leak / ghost field
  await assertFails(
    aliceDb.collection("public_directory").doc(ALICE_UID).update({
      email: "alice@example.com",
      updatedAt: recent(),
    })
  );

  // Bob can query discoverable users but cannot unfiltered list
  await assertSucceeds(
    bobDb.collection("public_directory").where("discoverable", "==", true).get()
  );
  await assertFails(bobDb.collection("public_directory").get());

  // Bob cannot overwrite Alice's public key
  await assertFails(
    bobDb.collection("public_directory").doc(ALICE_UID).update({
      publicKey: SAMPLE_PUBKEY + "X",
      updatedAt: recent(),
    })
  );
});

// ---- 2. Private User Profile (PII Isolation) ----

test("users: private PII restricted strictly to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@ayeconet.example",
      displayName: "Alice",
      about: "Private",
      readReceiptsEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob cannot read or mutate Alice's private doc
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: recent(),
    })
  );

  // Owner cannot write future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      about: "Future",
      updatedAt: future(),
    })
  );
});

// ---- 3. Chats, Key Envelopes & Encrypted Messages ----

test("chats & messages: members can read/write E2EE messages; outsiders denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const chatId = `dm_${ALICE_UID}_${BOB_UID}`;
  const ts = past();

  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set({
      chatType: "direct",
      creatorId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      encVersion: "ECDH-P256-AES256GCM-v1",
      lastMessageAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Query aligned with client repository
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB_UID).get()
  );
  // Unfiltered query denied
  await assertFails(eveDb.collection("chats").get());
  // Eve cannot read chat
  await assertFails(eveDb.collection("chats").doc(chatId).get());

  // Alice sends encrypted message
  const msgRef = aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      chatId,
      senderId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      ciphertext: "YWJjZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXo=",
      iv: "MTIzNDU2Nzg5MDEy",
      encVersion: "ECDH-P256-AES256GCM-v1",
      messageType: "text",
      readBy: [ALICE_UID],
      edited: false,
      deleted: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can query messages with memberUids filter
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Eve cannot read messages
  await assertFails(
    eveDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Bob can react / mark read but cannot edit Alice's ciphertext
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      readBy: [ALICE_UID, BOB_UID],
      reactions: { [BOB_UID]: "🔒" },
      updatedAt: recent(),
    })
  );
  await assertFails(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").update({
      ciphertext: "dGFtcGVyZWQ=",
      updatedAt: recent(),
    })
  );

  // Update chat preview
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).update({
      lastMessageCiphertext: "YWJjZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXo=",
      lastMessageIv: "MTIzNDU2Nzg5MDEy",
      lastMessageSenderId: ALICE_UID,
      lastMessageType: "text",
      lastMessageAt: recent(),
      updatedAt: recent(),
    })
  );

  // Group key envelope access control
  const groupId = "group_test_1";
  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId).set({
      chatType: "group",
      title: "Ayeconet Core",
      description: "Encrypted group",
      creatorId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      encVersion: "GROUP-AES256GCM-v1",
      lastMessageAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb
      .collection("chats")
      .doc(groupId)
      .collection("key_envelopes")
      .doc(BOB_UID)
      .set({
        chatId: groupId,
        recipientUid: BOB_UID,
        senderUid: ALICE_UID,
        memberUids: [ALICE_UID, BOB_UID],
        wrappedKey: "d3JhcHBlZEtleUNpcGhlcnRleHRCYXNlNjQxMjM0NTY=",
        iv: "MTIzNDU2Nzg5MDEy",
        createdAt: ts,
      })
  );

  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(groupId)
      .collection("key_envelopes")
      .doc(BOB_UID)
      .get()
  );
  await assertFails(
    eveDb
      .collection("chats")
      .doc(groupId)
      .collection("key_envelopes")
      .doc(BOB_UID)
      .get()
  );
});

// ---- 4. Statuses, Call Logs & Verified Contacts ----

test("statuses: visible only to visibleToUids; viewer can mark seen", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = past();

  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_1").set({
      authorId: ALICE_UID,
      authorName: "Alice",
      caption: "Hello from Ayeconet!",
      bgColorHex: "#1C1709",
      visibleToUids: [ALICE_UID, BOB_UID],
      viewerUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("statuses").where("visibleToUids", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("statuses").doc("st_1").update({
      viewerUids: [ALICE_UID, BOB_UID],
      updatedAt: recent(),
    })
  );
  await assertFails(eveDb.collection("statuses").doc("st_1").get());
  await assertFails(eveDb.collection("statuses").get());
});

test("call_logs & verified_contacts: strictly isolated to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_logs").doc("call_1").set({
      peerUid: BOB_UID,
      peerName: "Bob",
      callType: "voice",
      direction: "outgoing",
      durationSeconds: 42,
      encrypted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_logs").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("call_logs").get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("verified_contacts")
      .doc(BOB_UID)
      .set({
        peerUid: BOB_UID,
        fingerprint: SAMPLE_FP,
        verifiedAt: ts,
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("verified_contacts")
      .doc(BOB_UID)
      .get()
  );
});
