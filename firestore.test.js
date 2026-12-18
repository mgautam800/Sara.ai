import { describe, it, before, after, beforeEach } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import { createRequire } from "node:module";

const require = createRequire(
  fs.existsSync("/tmp/rules-test/node_modules")
    ? "/tmp/rules-test/index.js"
    : import.meta.url,
);
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");
const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  serverTimestamp,
  Timestamp,
} = require("firebase/firestore");

const PROJECT_ID = "sara-rules-test";
const RULES_PATH = "./firestore.rules";

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync(RULES_PATH, "utf8"),
      host: "127.0.0.1",
      port: 8085,
    },
  });
});

after(async () => {
  await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

function validProfile(uid) {
  return {
    uid,
    displayName: "Gautam",
    email: "mgautam800@gmail.com",
    languageMode: "HINGLISH",
    operatingMode: "AUTO",
    voiceGender: "FEMALE",
    speechSpeed: 1.0,
    speechPitch: 1.0,
    speakResponsesAloud: true,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function validMemory() {
  return {
    title: "Favorite IDE",
    content: "Use dark mode and quick Hinglish voice replies",
    category: "PREFERENCE",
    isUserApproved: true,
    localId: 1,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function validConversation() {
  return {
    title: "Morning Voice Commands",
    lastMessage: "Online aur offline mode synced hai.",
    agentId: "PERSONAL_ASSISTANT",
    runMode: "ONLINE",
    localId: 10,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

describe("SARA Firestore Zero-Trust Security Rules", () => {
  it("allows owner to create, read, and update their profile while keeping createdAt immutable", async () => {
    const db = testEnv.authenticatedContext("user_alice").firestore();
    const ref = doc(db, "users", "user_alice");

    await assertSucceeds(setDoc(ref, validProfile("user_alice")));
    const snap = await assertSucceeds(getDoc(ref));
    assert.equal(snap.exists(), true);

    await assertSucceeds(
      updateDoc(ref, {
        languageMode: "HINDI",
        updatedAt: serverTimestamp(),
      }),
    );

    // Mutating createdAt must fail
    await assertFails(
      updateDoc(ref, {
        createdAt: Timestamp.fromMillis(1000),
        updatedAt: serverTimestamp(),
      }),
    );
  });

  it("denies unauthenticated access and cross-user reads/writes", async () => {
    const aliceDb = testEnv.authenticatedContext("user_alice").firestore();
    const bobDb = testEnv.authenticatedContext("user_bob").firestore();
    const unauthDb = testEnv.unauthenticatedContext().firestore();

    await assertSucceeds(setDoc(doc(aliceDb, "users", "user_alice"), validProfile("user_alice")));
    await assertSucceeds(setDoc(doc(aliceDb, "users", "user_alice", "memories", "mem_1"), validMemory()));

    await assertFails(getDoc(doc(unauthDb, "users", "user_alice")));
    await assertFails(setDoc(doc(unauthDb, "users", "user_anon"), validProfile("user_anon")));
    await assertFails(getDoc(doc(bobDb, "users", "user_alice")));
    await assertFails(getDoc(doc(bobDb, "users", "user_alice", "memories", "mem_1")));
    await assertFails(setDoc(doc(bobDb, "users", "user_alice", "memories", "mem_2"), validMemory()));
    await assertFails(deleteDoc(doc(bobDb, "users", "user_alice", "memories", "mem_1")));
  });

  it("allows owner CRUD on memories and conversations and rejects ghost fields, id field, and oversized payloads", async () => {
    const aliceDb = testEnv.authenticatedContext("user_alice").firestore();
    const memRef = doc(aliceDb, "users", "user_alice", "memories", "mem_1");
    const convRef = doc(aliceDb, "users", "user_alice", "conversations", "conv_1");

    await assertSucceeds(setDoc(memRef, validMemory()));
    await assertSucceeds(setDoc(convRef, validConversation()));

    // Ghost field 'id' (e.g. @DocumentId leaked into map) must fail
    await assertFails(
      setDoc(doc(aliceDb, "users", "user_alice", "memories", "mem_bad"), {
        ...validMemory(),
        id: "mem_bad",
      }),
    );

    // Oversized content must fail
    await assertFails(
      setDoc(doc(aliceDb, "users", "user_alice", "memories", "mem_big"), {
        ...validMemory(),
        content: "x".repeat(4500),
      }),
    );

    // Future timestamp must fail
    await assertFails(
      setDoc(doc(aliceDb, "users", "user_alice", "conversations", "conv_future"), {
        ...validConversation(),
        createdAt: Timestamp.fromMillis(Date.now() + 3_600_000),
      }),
    );

    await assertSucceeds(deleteDoc(memRef));
    await assertSucceeds(deleteDoc(convRef));
  });

  it("denies arbitrary unknown root collections", async () => {
    const aliceDb = testEnv.authenticatedContext("user_alice").firestore();
    await assertFails(setDoc(doc(aliceDb, "adminConfig", "global"), { ok: true }));
    await assertFails(getDoc(doc(aliceDb, "adminConfig", "global")));
  });
});
