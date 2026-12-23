import assert from "node:assert/strict";
import test from "node:test";
import {
  managePilotAdmission,
  pilotAdmissionStatus,
  pilotAudience,
  PILOT_ADMISSION_PATH,
  releasePilotAdmission,
  requirePilotAdmission,
} from "../supabase/functions/woodmatch/admission.mjs";

function fixture() {
  const docs = new Map([["users/person", { uid: "person" }]]);
  const db = {
    get: async (path) => docs.get(path) ?? null,
    atomic: async (work) => {
      const pending = new Map();
      const result = await work({
        get: async (path) => docs.get(path) ?? null,
        set: (path, value) => pending.set(path, value),
      });
      for (const [path, value] of pending) docs.set(path, value);
      return result;
    },
  };
  return { db, docs };
}

test("missing config is staged; invalid config fails closed for access and recipients", async () => {
  const { db, docs } = fixture();
  await requirePilotAdmission(db, "person");
  assert.equal((await pilotAudience(db))("person"), true);
  for (const config of [
    { mode: "legacy", accepting: true, approvedUids: ["person"] },
    { mode: "enforced", approvedUids: ["person"] },
    { mode: "enforced", accepting: true, approvedUids: ["person", "person"] },
    { mode: "enforced", accepting: true, approvedUids: ["person", 12] },
  ]) {
    docs.set(PILOT_ADMISSION_PATH, config);
    await assert.rejects(requirePilotAdmission(db, "person"), { code: "pilot_configuration" });
    assert.equal((await pilotAudience(db))("person"), false);
  }
});

test("only an active registered UID can take a seat; erasure releases it while paused", async () => {
  const { db, docs } = fixture();
  await assert.rejects(managePilotAdmission(db, { action: "enable", uids: ["missing"] }),
    { code: "pilot_profile" });
  docs.set("users/deleting", { uid: "deleting", deleting: true });
  docs.set("users/tombstoned", { uid: "tombstoned" });
  docs.set("account_tombstones/tombstoned", { createdAt: 1 });
  assert.deepEqual(await managePilotAdmission(db, { action: "enable", uids: ["person"] }),
    { enforced: true, accepting: true, approved: 1, capacity: 100 });
  for (const uid of ["deleting", "tombstoned"]) {
    await assert.rejects(managePilotAdmission(db, { action: "approve", uids: [uid] }), { code: "pilot_profile" });
    await assert.rejects(requirePilotAdmission(db, uid), { code: "pilot_pending" });
  }
  const audience = await pilotAudience(db);
  assert.equal(audience("person"), true);
  assert.equal(audience("missing"), false);
  await managePilotAdmission(db, { action: "pause" });
  await requirePilotAdmission(db, "person");
  await releasePilotAdmission(db, "person");
  await releasePilotAdmission(db, "person");
  assert.deepEqual(await pilotAdmissionStatus(db),
    { enforced: true, accepting: false, approved: 0, capacity: 100 });
  await assert.rejects(requirePilotAdmission(db, "person"), { code: "pilot_pending" });
});
