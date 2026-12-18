const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_vortex_123";
const BOB_UID = "bob_vortex_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user cannot read or write playlists or addons", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection(`users/${ALICE_UID}/playlists`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/addons`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/playlists/pl_1`).set({
      userId: ALICE_UID,
      name: "Mi Lista",
      sourceUrl: "https://example.com/list.m3u",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/addons/ad_1`).set({
      userId: ALICE_UID,
      addonId: "org.stremio.nuvio",
      name: "Nuvio",
      platform: "NUVIO",
      manifestUrl: "https://nuvio.example.com/manifest.json",
      enabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Authenticated owner can create, list, update, and delete playlists matching Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/playlists/pl_abc123`).set({
      userId: ALICE_UID,
      name: "Latam TV",
      sourceUrl: "https://iptv.example.com/playlist.m3u8",
      epgUrl: "https://iptv.example.com/epg.xml",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/playlists`).get());

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/playlists/pl_abc123`).update({
      active: false,
      name: "Latam TV HD",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/playlists/pl_abc123`).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId id key inside map
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/playlists/pl_bad`).set({
      id: "pl_bad",
      userId: ALICE_UID,
      name: "Bad",
      sourceUrl: "https://iptv.example.com/bad.m3u",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/playlists/pl_future`).set({
      userId: ALICE_UID,
      name: "Future",
      sourceUrl: "https://iptv.example.com/future.m3u",
      active: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/playlists/pl_abc123`).delete());
});

test("Authenticated owner can create, list, update, and delete addons matching Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/addons/ad_nuvio_1`).set({
      userId: ALICE_UID,
      addonId: "nuvio.streams",
      name: "Nuvio Streams",
      platform: "NUVIO",
      manifestUrl: "https://nuvio.example.com/manifest.json",
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/addons`).get());

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/addons/ad_nuvio_1`).update({
      enabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid platform enum
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/addons/ad_invalid`).set({
      userId: ALICE_UID,
      addonId: "invalid.addon",
      name: "Invalid",
      platform: "UNKNOWN",
      manifestUrl: "https://invalid.example.com/manifest.json",
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/addons/ad_nuvio_1`).delete());
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's playlists or addons", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${ALICE_UID}/playlists/pl_alice`).set({
      userId: ALICE_UID,
      name: "Alice List",
      sourceUrl: "https://alice.example.com/list.m3u",
      active: true,
      createdAt: created,
      updatedAt: created,
    });
    await db.doc(`users/${ALICE_UID}/addons/ad_alice`).set({
      userId: ALICE_UID,
      addonId: "cinemeta",
      name: "Cinemeta",
      platform: "STREMIO",
      manifestUrl: "https://v3-cinemeta.strem.io/manifest.json",
      enabled: true,
      createdAt: created,
      updatedAt: created,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.doc(`users/${ALICE_UID}/playlists/pl_alice`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/playlists`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/playlists/pl_alice`).update({ name: "Hijacked" }));
  await assertFails(bobDb.doc(`users/${ALICE_UID}/playlists/pl_alice`).delete());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/addons/ad_alice`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/addons`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/addons/ad_alice`).delete());
  await assertFails(
    bobDb.doc(`users/${BOB_UID}/playlists/pl_spoof`).set({
      userId: ALICE_UID,
      name: "Spoof",
      sourceUrl: "https://bob.example.com/list.m3u",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );
});
