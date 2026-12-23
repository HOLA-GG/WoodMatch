import { requireThat, safeId } from "./domain.mjs";

export const PILOT_ADMISSION_PATH = "pilot_access/community";
export const PILOT_CAPACITY = 100;

function validAdmission(record) {
  return record?.mode === "enforced" && typeof record.accepting === "boolean" &&
    Array.isArray(record.approvedUids) &&
    record.approvedUids.length <= PILOT_CAPACITY &&
    record.approvedUids.every((uid) => typeof uid === "string" && /^[A-Za-z0-9_-]{1,128}$/.test(uid)) &&
    new Set(record.approvedUids).size === record.approvedUids.length;
}

export async function pilotAudience(db) {
  const record = await db.get(PILOT_ADMISSION_PATH);
  if (record == null) return () => true;
  const approved = new Set(validAdmission(record) ? record.approvedUids : []);
  return (uid) => approved.has(uid);
}

export async function requirePilotAdmission(db, uid) {
  const record = await db.get(PILOT_ADMISSION_PATH);
  // A missing document lets a release be staged before the operator seeds it.
  if (record == null) return;
  requireThat(validAdmission(record), 503, "pilot_configuration",
    "No pudimos comprobar el acceso al piloto. Inténtalo más tarde.");
  requireThat(record.approvedUids.includes(uid), 403, "pilot_pending",
    "Tu cuenta está pendiente de aprobación. Contacta al equipo del piloto.");
}

export async function releasePilotAdmission(db, uid) {
  await db.atomic(async (tx) => {
    const record = await tx.get(PILOT_ADMISSION_PATH);
    if (validAdmission(record) && record.approvedUids.includes(uid)) {
      tx.set(PILOT_ADMISSION_PATH, {
        ...record,
        approvedUids: record.approvedUids.filter((member) => member !== uid),
      });
    }
  });
}

export async function pilotAdmissionStatus(db) {
  const record = await db.get(PILOT_ADMISSION_PATH);
  if (record == null) return { enforced: false, capacity: PILOT_CAPACITY };
  requireThat(validAdmission(record), 503, "pilot_configuration",
    "La configuración del piloto requiere revisión.");
  return admissionSummary(record);
}

function admissionSummary(record) {
  return {
    enforced: true,
    accepting: record.accepting,
    approved: record.approvedUids.length,
    capacity: PILOT_CAPACITY,
  };
}

async function requireActiveProfile(tx, uid) {
  const profile = await tx.get(`users/${uid}`);
  const tombstone = await tx.get(`account_tombstones/${uid}`);
  requireThat(profile?.uid === uid && profile.deleting !== true && !tombstone,
    409, "pilot_profile", "La aprobación requiere un perfil activo del piloto.");
}

// Only the operator tool invokes mutations, using a private service identity.
/**
 * @param {object} db
 * @param {{ action: string, uids?: string[] }} command
 */
export async function managePilotAdmission(db, command) {
  const { action, uids = [] } = command;
  requireThat(["enable", "approve", "revoke", "pause", "resume"].includes(action),
    400, "pilot_action", "Operación de admisión no válida.");
  const ids = [...new Set(uids.map(safeId))];
  requireThat(
    action === "enable" ? ids.length <= PILOT_CAPACITY
      : ["approve", "revoke"].includes(action) ? ids.length === 1 : ids.length === 0,
    400, "pilot_capacity", "Revisa la cantidad de participantes.",
  );
  return db.atomic(async (tx) => {
    const current = await tx.get(PILOT_ADMISSION_PATH);
    if (action === "enable") {
      requireThat(current == null, 409, "pilot_enabled",
        "La admisión ya se activó. Usa approve o revoke para ajustar la lista.");
      for (const uid of ids) await requireActiveProfile(tx, uid);
      const initial = { mode: "enforced", accepting: true, approvedUids: ids };
      tx.set(PILOT_ADMISSION_PATH, initial);
      return admissionSummary(initial);
    }
    requireThat(validAdmission(current), 409, "pilot_configuration",
      "Activa la admisión del piloto antes de modificarla.");
    let next = current;
    const [uid] = ids;
    switch (action) {
      case "approve":
        if (current.approvedUids.includes(uid)) break;
        requireThat(current.accepting, 409, "pilot_paused",
          "Las nuevas aprobaciones están en pausa.");
        requireThat(current.approvedUids.length < PILOT_CAPACITY,
          409, "pilot_capacity", "Se alcanzó el límite de 100 participantes.");
        await requireActiveProfile(tx, uid);
        next = { ...current, approvedUids: [...current.approvedUids, uid] };
        break;
      case "revoke":
        next = { ...current, approvedUids: current.approvedUids.filter((id) => id !== uid) };
        break;
      case "pause":
      case "resume":
        next = { ...current, accepting: action === "resume" };
        break;
    }
    if (next !== current) tx.set(PILOT_ADMISSION_PATH, next);
    return admissionSummary(next);
  });
}
