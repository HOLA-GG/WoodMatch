import { RESPONSE_WINDOW, pickupDeadline, expireRequest, reschedule, movement, notifyParticipants, validFutureDate } from "./lifecycle.mjs";
import { enqueueMaterialNotice } from "./notifications.mjs";
// Shared by the Edge Function and deterministic Node tests. No provider keys here.
export class Fault extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}
export const requireThat = (ok, status, code, message) => {
  if (!ok) throw new Fault(status, code, message);
};
const text = (value, max, optional = false) => {
  requireThat(
    typeof value === "string" && value.length <= max &&
      (optional || value.trim()),
    400,
    "invalid",
    "Revisa los campos.",
  );
  return value.trim();
};
export const safeId = (value) => {
  requireThat(
    typeof value === "string" && /^[A-Za-z0-9_-]{1,128}$/.test(value),
    400,
    "invalid",
    "Identificador no válido.",
  );
  return value;
};
// Fixed reference points describe the sector without using the owner's coordinates.
const sectorPoints = new Map([
  ["Suba Centro", [4.7472, -74.0841]],
  ["Niza / La Colina", [4.7214, -74.0725]],
  ["El Rincón", [4.7335, -74.0952]],
  ["Tibabuyes", [4.7431, -74.1167]],
  ["San José de Bavaria", [4.7645, -74.0583]],
  ["Britalia / Carmelo", [4.7501, -74.0558]],
  ["Lombardía / Compartir", [4.7490, -74.1030]],
  ["Guaymaral / Torca", [4.8050, -74.0380]],
]);
export const SECTORS = [...sectorPoints.keys()];
export const MATERIALS = [
  "Árbol",
  "Podas y ramas",
  "Troncos",
  "Estibas",
  "Tablas",
  "Muebles",
  "Madera recuperable",
];
export const CATEGORIES = ["BIOMASA", "ESTANDAR", "FINA"];
export const PRIVACY_VERSION = "2026-PILOTO-2";
export const PRIVATE_LOCATION_SCHEMA = 4;
export const PHOTO_BUDGET_MAX_BYTES = 700 * 1024 * 1024;
export const publicItem = (item) =>
  item && item.schemaVersion === PRIVATE_LOCATION_SCHEMA &&
  ["DISPONIBLE", "RESERVADO", "HALLAZGO"].includes(item.status);
export const participant = (request, uid) =>
  request && [request.authorId, request.requesterId].includes(uid);
export const canReadItem = (item, uid) =>
  item &&
  (item.authorId === uid || (item.schemaVersion === PRIVATE_LOCATION_SCHEMA &&
    (publicItem(item) || item.completedBy === uid)));

export const canReadPhoto = (item, uid) => Boolean(item &&
  (item.authorId === uid || (item.schemaVersion === PRIVATE_LOCATION_SCHEMA &&
    (["DISPONIBLE", "HALLAZGO"].includes(item.status) ||
      (item.status === "RESERVADO" && item.reservedBy === uid) ||
      (item.status === "APROVECHADO" && item.completedBy === uid)))));

export function ownedPhotoPath(path, uid, id) {
  return typeof path === "string" && path.startsWith(`${uid}/${id}/`) &&
    /^[A-Za-z0-9_-]{1,128}\/[A-Za-z0-9_-]{1,128}\/[A-Za-z0-9_-]{1,128}\.jpg$/.test(path);
}

export const locationDocument = (id) => `publication_locations/${safeId(id)}`;
const validPoint = ({ exactLatitude, exactLongitude }) =>
  Number.isFinite(exactLatitude) && exactLatitude >= 4.66 && exactLatitude <= 4.86 &&
  Number.isFinite(exactLongitude) && exactLongitude >= -74.18 && exactLongitude <= -74.01;
function sectorPoint(sector) {
  const [approximateLatitude, approximateLongitude] = sectorPoints.get(sector);
  return { approximateLatitude, approximateLongitude };
}

export async function publicationLocation(db, uid, { id, requestId }, now = Date.now()) {
  const itemId = safeId(id);
  return await db.atomic(async (tx) => {
    const item = await tx.get(`wood_wastes/${itemId}`);
    const owner = item?.authorId === uid;
    let acceptedReceiver = false;
    if (!owner && item?.status === "RESERVADO" && item.reservedBy === uid && requestId) {
      const request = await tx.get(`withdrawal_requests/${safeId(requestId)}`);
      if (request?.status === "ACEPTADA" && request.wasteId === itemId &&
          request.authorId === item.authorId && request.requesterId === uid) {
        const deadline = request.reservationExpiresAt ?? pickupDeadline(request.proposedDate);
        const pendingReschedule = request.reschedule;
        const lapsed = pendingReschedule?.state === "PENDIENTE" &&
          pendingReschedule.requires === "REQUESTER" && pendingReschedule.expiresAt <= now;
        acceptedReceiver = Number.isFinite(request.passValidatedAt) || (deadline > now && !lapsed);
      }
    }
    requireThat(owner || acceptedReceiver, 403, "location_private", "El punto exacto se comparte solo durante un retiro aceptado.");
    const point = item.schemaVersion === PRIVATE_LOCATION_SCHEMA
      ? await tx.get(locationDocument(itemId))
      : item;
    requireThat(
      point?.authorId === item.authorId && validPoint(point),
      404,
      "location_unavailable",
      "Todavía no está disponible el punto de retiro.",
    );
    return { exactLatitude: point.exactLatitude, exactLongitude: point.exactLongitude };
  });
}

// Only records already using the private photo flow can be migrated automatically.
// Other legacy records stay hidden from the community until the author reviews them.
export function separateLegacyLocation(item) {
  if (item?.schemaVersion !== 3 || !sectorPoints.has(item.subaSector) ||
      !item.locationConfirmed || !item.exactLocationConsent ||
      !validPoint(item) || !item.authorId || !Number.isFinite(item.createdAt) ||
      !ownedPhotoPath(item.imagePath, item.authorId, item.id)) return null;
  const publicRecord = Object.fromEntries([
    "id", "entryType", "title", "description", "wasteType", "category",
    "materialState", "quantityValue", "quantityUnit", "quantityEstimated",
    "subaSector", "locationConfirmed", "exactLocationConsent", "authorizedToOffer",
    "speciesName", "suggestedUses", "isAiAssisted", "authorId", "authorName",
    "imagePath", "status", "reservedBy", "reservedByName", "completedBy",
    "completedAt", "createdAt", "updatedAt", "moderationReason", "moderatedBy",
    "moderatedAt",
  ].filter(field => Object.hasOwn(item, field)).map(field => [field, item[field]]));
  return {
    publicRecord: {
      ...publicRecord, ...sectorPoint(item.subaSector), schemaVersion: PRIVATE_LOCATION_SCHEMA,
      referenceAddress: "", authorPhone: "", imageUri: null,
      revision: (item.revision ?? 0) + 1,
    },
    privateLocation: {
      exactLatitude: item.exactLatitude, exactLongitude: item.exactLongitude,
      authorId: item.authorId,
    },
  };
}

export function validateEntry(data, profile) {
  requireThat(
    ["HALLAZGO", "OFERTA"].includes(data.entryType),
    400,
    "invalid",
    "Elige hallazgo o material ofrecido.",
  );
  if (data.entryType === "OFERTA") {
    requireThat(
      ["GENERADOR", "MIXTO"].includes(profile.role),
      403,
      "role",
      "Tu perfil no puede ofrecer material.",
    );
    requireThat(
      data.authorizedToOffer === true,
      400,
      "authorization",
      "Confirma tu autorización para entregar el material.",
    );
    requireThat(
      Number.isFinite(data.quantityValue) && data.quantityValue > 0 &&
        data.quantityValue <= 1000000 &&
        ["unidades", "bultos", "kg", "m³"].includes(data.quantityUnit),
      400,
      "quantity",
      "Revisa la cantidad y su unidad.",
    );
  }
  requireThat(
    data.locationConfirmed === true && data.exactLocationConsent === true,
    400,
    "location",
    "Confirma el punto privado y cómo se comparte.",
  );
  // Bounds are an initial service area, not a claim about administrative boundaries.
  requireThat(
    validPoint(data),
    400,
    "location",
    "El punto debe estar en el área de atención de Suba.",
  );
  requireThat(
    SECTORS.includes(data.subaSector) && MATERIALS.includes(data.wasteType) &&
      CATEGORIES.includes(data.category),
    400,
    "invalid",
    "Revisa el sector y el material.",
  );
  const condition = text(data.materialState, 120);
  return {
    entryType: data.entryType,
    title: text(data.title, 120),
    description: text(data.description ?? "", 3000, true),
    wasteType: data.wasteType,
    category: data.category,
    materialState: condition,
    quantityValue: data.entryType === "OFERTA" ? data.quantityValue : 0,
    quantityUnit: data.entryType === "OFERTA" ? data.quantityUnit : "hallazgo",
    quantityEstimated: true,
    subaSector: data.subaSector,
    ...sectorPoint(data.subaSector),
    locationConfirmed: true,
    exactLocationConsent: true,
    authorizedToOffer: data.entryType === "OFERTA",
    speciesName: text(data.speciesName ?? "", 160, true),
    suggestedUses: "",
    isAiAssisted: false,
  };
}

export function createDomain({ db, hash, passCode, now = Date.now }) {
  // Every mutation's actor, role and current revision are rechecked inside the transaction.
  async function mutate(actor, operation, data, work) {
    const op = safeId(data.operationId);
    const fingerprint = await hash(JSON.stringify({ operation, data }));
    const path = `operations/${await hash(`${actor.uid}:${operation}:${op}`)}`;
    return db.atomic(async (tx) => {
      const profile = await tx.get(`users/${actor.uid}`);
      const tombstone = await tx.get(`account_tombstones/${actor.uid}`);
      requireThat(
        profile && !profile.deleting && !tombstone,
        403,
        "account",
        "Tu cuenta no está disponible.",
      );
      requireThat(profile.role !== "SOPORTE" && actor.uid !== "yDGu1WUesuc01uUbUzc3By4qyL02",403,"support","Esta cuenta está dedicada a soporte y moderación.");
      const existing = await tx.get(path);
      if (existing) {
        requireThat(
          existing.fingerprint === fingerprint,
          409,
          "operation",
          "Esta operación ya se utilizó con otros datos.",
        );
        return existing.result;
      }
      const result = await work(tx, profile);
      tx.set(path, { uid: actor.uid, fingerprint, result, createdAt: now() });
      return result;
    });
  }
  async function event(tx, requestId, op, actor, action) {
    tx.set(`withdrawal_requests/${requestId}/events/${safeId(op)}`, {
      actorId: actor.uid,
      action,
      at: now(),
    });
  }
  async function call(actor, operation, data) {
    safeId(actor.uid);
    if (data.requestId) await expireRequest(db, hash, safeId(data.requestId), now());
    if (operation === "proposeReschedule" || operation === "respondReschedule") return mutate(actor, operation, data, tx => reschedule(tx, hash, actor, operation, data, now()));
    if (operation === "reservePhoto") {
      return mutate(actor, operation, data, async (tx) => {
        const path = `${actor.uid}/${safeId(data.id)}/${
          safeId(data.operationId)
        }.jpg`;
        requireThat(
          Number.isInteger(data.bytes) && data.bytes > 0 &&
            data.bytes <= 1048576,
          400,
          "photo",
          "Fotografía demasiado grande.",
        );
        const globalRef = "photo_budget/global",
          userRef = `photo_budget/${actor.uid}`;
        const global = await tx.get(globalRef), user = await tx.get(userRef);
        requireThat(
          (global?.bytes || 0) + data.bytes <= PHOTO_BUDGET_MAX_BYTES &&
            (user?.count || 0) < 100,
          429,
          "quota",
          "Se alcanzó el límite de fotografías del piloto.",
        );
        tx.set(globalRef, { bytes: (global?.bytes || 0) + data.bytes });
        tx.set(userRef, {
          uid: actor.uid,
          count: (user?.count || 0) + 1,
          bytes: (user?.bytes || 0) + data.bytes,
        });
        tx.set(`photo_uploads/${await hash(path)}`, {
          uid: actor.uid,
          entryId: data.id,
          path,
          bytes: data.bytes,
          contentHash: data.contentHash,
          state: "pending",
          createdAt: now(),
        });
        return { path };
      });
    }
    if (operation === "publishEntry" || operation === "editEntry") {
      const id = safeId(data.id);
      return mutate(actor, operation, data, async (tx, profile) => {
        const ref = `wood_wastes/${id}`, existing = await tx.get(ref);
        if (operation === "editEntry") {
          requireThat(
            existing?.authorId === actor.uid,
            403,
            "owner",
            "Solo puedes editar tus publicaciones.",
          );
          requireThat(
            (existing.revision ?? 0) === data.expectedRevision,
            409,
            "revision",
            "La publicación cambió. Vuelve a abrirla.",
          );
          requireThat(
            ["HALLAZGO", "DISPONIBLE"].includes(existing.status),
            409,
            "reserved",
            "Cancela la reserva antes de editar.",
          );
        } else {requireThat(
            !existing,
            409,
            "exists",
            "La publicación ya existe.",
          );}
        const entry = validateEntry(data, profile);
        const imagePath = data.imagePath || existing?.imagePath || null;
        const image = imagePath
          ? await tx.get(`photo_uploads/${await hash(imagePath)}`)
          : null;
        requireThat(
          ownedPhotoPath(imagePath, actor.uid, id) && image?.uid === actor.uid && image?.entryId === id &&
            image?.state === "ready",
          400,
          "photo",
          "Adjunta una fotografía antes de publicar.",
        );
        const item = {
          ...entry,
          id,
          schemaVersion: PRIVATE_LOCATION_SCHEMA,
          revision: (existing?.revision ?? 0) + 1,
          authorId: actor.uid,
          authorName: profile.name,
          authorPhone: "",
          referenceAddress: "",
          imageUri: null,
          imagePath,
          status: entry.entryType === "HALLAZGO" ? "HALLAZGO" : "DISPONIBLE",
          reservedBy: null,
          reservedByName: null,
          completedBy: null,
          completedAt: null,
          createdAt: existing?.createdAt ?? now(),
          updatedAt: now(),
        };
        tx.set(ref, item);
        tx.set(locationDocument(id), {
          authorId: actor.uid,
          exactLatitude: data.exactLatitude,
          exactLongitude: data.exactLongitude,
        });
        if (operation === "publishEntry" && item.status === "DISPONIBLE") {
          await enqueueMaterialNotice(tx, item, now());
        }
        tx.set(`wood_wastes/${id}/events/${data.operationId}`, {
          actorId: actor.uid,
          action: existing ? "edit" : "publish",
          revision: item.revision,
          at: now(),
        });
        return { id, revision: item.revision };
      });
    }
    if (operation === "deactivateEntry") {
      return mutate(actor, operation, data, async (tx) => {
        const ref = `wood_wastes/${safeId(data.id)}`, item = await tx.get(ref);
        requireThat(
          item?.authorId === actor.uid,
          403,
          "owner",
          "Solo puedes retirar tus publicaciones.",
        );
        requireThat(
          ["HALLAZGO", "DISPONIBLE"].includes(item.status),
          409,
          "reserved",
          "Cancela la reserva antes de retirar la publicación.",
        );
        tx.set(ref, {
          ...item,
          status: "INACTIVO",
          revision: (item.revision ?? 0) + 1,
          updatedAt: now(),
        });
        return { ok: true };
      });
    }
    if (operation === "createWithdrawal") {
      return mutate(actor, operation, data, async (tx, profile) => {
        requireThat(
          ["RECEPTOR", "MIXTO"].includes(profile.role),
          403,
          "role",
          "Tu perfil no puede solicitar material.",
        );
        const wasteId = safeId(data.wasteId),
          item = await tx.get(`wood_wastes/${wasteId}`);
        requireThat(
          item?.status === "DISPONIBLE" && item.authorId !== actor.uid &&
            item.entryType !== "HALLAZGO",
          409,
          "unavailable",
          "Este material no está disponible para solicitarlo.",
        );
        const id = safeId(data.id), ref = `withdrawal_requests/${id}`;
        requireThat(
          !await tx.get(ref),
          409,
          "exists",
          "La solicitud ya existe.",
        );
        const claimRef = `withdrawal_claims/${await hash(
          `${wasteId}:${actor.uid}`,
        )}`;
        const claim = await tx.get(claimRef);
        requireThat(
          !claim?.active,
          409,
          "duplicate",
          "Ya tienes una solicitud activa para este material.",
        );
        const proposedDate = text(data.proposedDate, 10);
        validFutureDate(proposedDate, now());
        requireThat(
          /^\d{4}-\d{2}-\d{2}$/.test(proposedDate) &&
            !isNaN(Date.parse(proposedDate)) &&
            new Date(proposedDate).toISOString().slice(0, 10) === proposedDate,
          400,
          "date",
          "Revisa la fecha propuesta.",
        );
        const request = {
          id,
          wasteId,
          authorId: item.authorId,
          wasteTitle: item.title,
          requesterId: actor.uid,
          requesterName: profile.name,
          requesterPhone: "",
          requesterRole: profile.role,
          intendedUse: text(data.intendedUse, 500),
          proposedDate,
          requestedQuantity: text(data.requestedQuantity, 100),
          message: text(data.message ?? "", 1000, true),
          status: "PENDIENTE",
          responseExpiresAt: now() + RESPONSE_WINDOW,
          reservationExpiresAt: null,
          timeline: [{action:"SOLICITADA",reason:"Solicitud de material",actorId:actor.uid,at:now()}],
          createdAt: now(),
          updatedAt: now(),
          passValidatedAt: null,
          authorConfirmedAt: null,
          requesterConfirmedAt: null,
          completedAt: null,
        };
        tx.set(ref, request);
        tx.set(claimRef, { active: true, requestId: id });
        await event(tx, id, data.operationId, actor, "request");
        await notifyParticipants(tx,hash,request,data.operationId,actor.uid,"Nueva solicitud de material",item.title,now());
        return { id };
      });
    }
    if (operation === "transitionWithdrawal") {
      return mutate(actor, operation, data, async (tx) => {
        const requestId = safeId(data.requestId),
          ref = `withdrawal_requests/${requestId}`,
          request = await tx.get(ref);
        requireThat(
          participant(request, actor.uid),
          403,
          "participant",
          "Esta solicitud no pertenece a tu cuenta.",
        );
        const itemRef = `wood_wastes/${request.wasteId}`,
          item = await tx.get(itemRef);
        requireThat(
          item,
          404,
          "missing",
          "La publicación ya no está disponible.",
        );
        const owner = request.authorId === actor.uid,
          updated = { ...request, updatedAt: now() };
        if (data.action === "accept") {
          requireThat(
            owner && request.status === "PENDIENTE" &&
              item.status === "DISPONIBLE",
            409,
            "transition",
            "La solicitud ya no se puede aceptar.",
          );
          updated.status = "ACEPTADA";
          validFutureDate(request.proposedDate, now());
          updated.reservationExpiresAt = pickupDeadline(request.proposedDate);
          tx.set(itemRef, {
            ...item,
            status: "RESERVADO",
            reservedBy: request.requesterId,
            revision: (item.revision ?? 0) + 1,
            updatedAt: now(),
          });
        } else if (data.action === "reject") {
          requireThat(
            owner && request.status === "PENDIENTE",
            409,
            "transition",
            "La solicitud ya cambió.",
          );
          updated.status = "RECHAZADA";
        } else if (data.action === "cancel") {
          requireThat(
            ["PENDIENTE", "ACEPTADA"].includes(request.status),
            409,
            "transition",
            "Esta solicitud ya está cerrada.",
          );
          requireThat(typeof data.reason === "string" && data.reason.trim() && data.reason.length <= 1000,400,"reason","Indica el motivo de cancelación.");
          requireThat(!request.passValidatedAt,409,"handover","La entrega ya fue validada. Contacta soporte si hay un problema.");
          updated.closeReason = data.reason.trim();
          updated.status = "CANCELADA";
          tx.set(`withdrawal_passes/${requestId}`,{hash:null,expiresAt:0,attempts:0,lockedUntil:0});
          updated.activePassHash = null;
          if (request.status === "ACEPTADA") {
            requireThat(
              item.status === "RESERVADO" &&
                item.reservedBy === request.requesterId,
              409,
              "transition",
              "La reserva ya cambió.",
            );
            tx.set(itemRef, {
              ...item,
              status: "DISPONIBLE",
              reservedBy: null,
              revision: (item.revision ?? 0) + 1,
              updatedAt: now(),
            });
          }
        } else if (data.action === "confirm" || data.action === "complete") {
          requireThat(
            request.status === "ACEPTADA" &&
              Number.isFinite(request.passValidatedAt) &&
              item.status === "RESERVADO" &&
              item.reservedBy === request.requesterId,
            409,
            "pass",
            "Valida el pase de retiro antes de confirmar.",
          );
          updated[owner ? "authorConfirmedAt" : "requesterConfirmedAt"] ??=
            now();
          if (updated.authorConfirmedAt && updated.requesterConfirmedAt) {
            updated.status = "COMPLETADA";
            updated.completedAt = now();
            updated.receipt = {
              id: requestId,
              title: item.title,
              quantity: item.quantityValue,
              unit: item.quantityUnit,
              authorName: item.authorName,
              requesterName: request.requesterName,
              completedAt: now(),
              label: "Comprobante de entrega",
            };
            tx.set(itemRef, {
              ...item,
              status: "APROVECHADO",
              completedBy: request.requesterId,
              completedAt: now(),
              revision: (item.revision ?? 0) + 1,
              updatedAt: now(),
            });
          }
        } else throw new Fault(400, "action", "Acción no válida.");
        if (["RECHAZADA", "CANCELADA", "COMPLETADA"].includes(updated.status)) {
          tx.set(
            `withdrawal_claims/${await hash(
              `${request.wasteId}:${request.requesterId}`,
            )}`,
            { active: false, requestId },
          );
        }
        updated.timeline = movement(request,data.action,data.reason || "Cambio de estado",actor.uid,now());
        tx.set(ref, updated);
        await notifyParticipants(tx,hash,request,data.operationId,actor.uid,"Solicitud: " + updated.status,request.wasteTitle + (data.reason ? " · " + data.reason : ""),now());
        await event(tx, requestId, data.operationId, actor, data.action);
        return { ok: true, status: updated.status };
      });
    }
    if (operation === "issuePass") {
      const requestId = safeId(data.requestId),
        code = await passCode(
          `${actor.uid}:${requestId}:${safeId(data.operationId)}`,
        );
      const digest = await hash(`${requestId}:${code}`);
      const result = await mutate(actor, operation, data, async (tx) => {
        const ref = `withdrawal_requests/${requestId}`,
          request = await tx.get(ref);
        requireThat(
          request?.requesterId === actor.uid && request.status === "ACEPTADA" &&
            !request.passValidatedAt,
          403,
          "pass",
          "No puedes emitir este pase.",
        );
        requireThat(
          !request.passIssuedAt || now() - request.passIssuedAt >= 10000,
          429,
          "rate",
          "Espera unos segundos antes de emitir otro pase.",
        );
        const expiresAt = now() + 600000;
        tx.set(ref, {
          ...request,
          passExpiresAt: expiresAt,
          passIssuedAt: now(),
        });
        tx.set(`withdrawal_passes/${requestId}`, {
          hash: digest,
          expiresAt,
          attempts: 0,
          lockedUntil: 0,
        });
        return { requestId, expiresAt };
      });
      return { ...result, code, token: `${requestId}:${code}` };
    }
    if (operation === "redeemPass") {
      const requestId = safeId(data.requestId), code = text(data.code, 8);
      requireThat(
        /^\d{8}$/.test(code),
        400,
        "pass",
        "El código debe tener ocho dígitos.",
      );
      const digest = await hash(`${requestId}:${code}`);
      const result = await mutate(actor, operation, data, async (tx) => {
        const ref = `withdrawal_requests/${requestId}`,
          request = await tx.get(ref);
        const passRef = `withdrawal_passes/${requestId}`,
          pass = await tx.get(passRef);
        requireThat(
          request?.authorId === actor.uid,
          403,
          "pass",
          "Este pase no corresponde a una entrega tuya.",
        );
        requireThat(
          request.status === "ACEPTADA" && !request.passValidatedAt &&
            pass?.expiresAt > now(),
          409,
          "pass",
          "Pase vencido, utilizado o no disponible.",
        );
        requireThat(
          !(pass.lockedUntil > now()),
          429,
          "pass",
          "Demasiados intentos. Espera diez minutos.",
        );
        if (pass.hash !== digest) {
          const attempts = (pass.attempts ?? 0) + 1;
          tx.set(passRef, {
            ...pass,
            attempts,
            lockedUntil: attempts >= 5 ? now() + 600000 : 0,
          });
          return { invalid: true }; // Commit the failed attempt before returning the error.
        }
        tx.set(ref, { ...request, passValidatedAt: now(), updatedAt: now() });
        tx.set(passRef, { ...pass, hash: null, usedAt: now() });
        await event(tx, requestId, data.operationId, actor, "validate-pass");
        return { ok: true };
      });
      requireThat(
        !result.invalid,
        400,
        "pass",
        "Código incorrecto. Comprueba el pase de la otra persona.",
      );
      return result;
    }
    throw new Fault(404, "operation", "Operación no disponible.");
  }
  return { call };
}
