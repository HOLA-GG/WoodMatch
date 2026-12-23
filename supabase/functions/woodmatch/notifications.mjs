import { requireThat } from './domain.mjs';
import { pilotAudience } from './admission.mjs';

export async function registerDevice(db, hash, actor, profile, data) {
  const token = typeof data.token === 'string' ? data.token.trim() : '';
  requireThat(token.length >= 20 && token.length <= 4096,400,'token','No se pudo registrar este dispositivo.');
  const path = 'notification_devices/' + await hash(token);
  await db.atomic(async tx => {
    const previous = await tx.get(path);
    requireThat(data.enabled !== false || !previous || previous.uid === actor.uid,403,'owner','El dispositivo pertenece a otra sesión.');
    tx.set(path,{ uid:actor.uid,token,enabled:data.enabled === true,updatedAt:Date.now() });
  });
  return {ok:true};
}

// Written in the same transaction as the publication. The worker can resume it
// after the request that created the publication has already returned.
export function enqueueMaterialNotice(tx, publication, at) {
  if (publication.status !== 'DISPONIBLE') return;
  tx.set('material_notice_queue/' + publication.id, {
    publicationId: publication.id,
    state: 'PENDING',
    attempts: 0,
    createdAt: at,
  });
}

export async function deliverMaterialNotices(db, hash, send, now = Date.now(), audience) {
  const canReceive = audience ?? await pilotAudience(db);
  const pending = await db.list('material_notice_queue', 'state', 'PENDING', 10);
  let delivered = 0;
  for (const job of pending) {
    const publication = await db.get('wood_wastes/' + job.publicationId);
    const path = 'material_notice_queue/' + job.publicationId;
    if (!publication || publication.status !== 'DISPONIBLE') {
      await updateMaterialJob(db, path, job, { state: 'SKIPPED', finishedAt: now });
      continue;
    }
    const complete = await notifyMaterial(db, hash, send, publication, now, canReceive);
    const attempts = job.attempts + 1;
    if (complete) delivered++;
    await updateMaterialJob(db, path, job, {
      attempts,
      lastAttemptAt: now,
      state: complete ? 'SENT' : attempts >= 5 ? 'FAILED' : 'PENDING',
    });
  }
  return { processed: pending.length, delivered };
}

async function updateMaterialJob(db, path, job, changes) {
  await db.atomic(async tx => {
    const current = await tx.get(path);
    if (current?.state !== 'PENDING' || current.createdAt !== job.createdAt || current.attempts !== job.attempts) return;
    tx.set(path, { ...current, ...changes });
  });
}

// Each publication/device pair has a stable delivery record. Tokens never reach other users.
export async function notifyMaterial(db, hash, send, publication, now = Date.now(), audience) {
  if (!publication || publication.status !== 'DISPONIBLE') return true;
  const canReceive = audience ?? await pilotAudience(db);
  let cursor = null;
  let complete = true;
  do {
    const devices = await db.list('notification_devices', 'enabled', true, 100, cursor);
    for (let offset = 0; offset < devices.length; offset += 8) {
      const results = await Promise.all(devices.slice(offset, offset + 8).map(async device => {
        if (device.uid === publication.authorId || !canReceive(device.uid)) return true;
        const profile = await db.get('users/' + device.uid);
        if (!profile || profile.deleting || !['RECEPTOR','MIXTO'].includes(profile.role)
            || await db.get('account_tombstones/' + device.uid)) return true;
        const id = await hash(publication.id + ':' + device.token), path = 'notification_deliveries/' + id;
        const state = await db.atomic(async tx => {
          const row = await tx.get(path);
          if (row?.state === 'SENT') return 'SENT';
          if (row?.state === 'SENDING' && row.at > now - 120000) return 'BUSY';
          tx.set(path,{state:'SENDING',at:now,publicationId:publication.id});
          return 'READY';
        });
        if (state !== 'READY') return state === 'SENT';
        try {
          await send(device.token, {
            title: 'Nuevo material disponible', body: 'Abre WoodMatch para explorar la comunidad.',
            publicationId: publication.id, uid: device.uid,
          });
          await db.set(path,{state:'SENT',at:now,publicationId:publication.id});
          return true;
        } catch {
          await db.set(path,{state:'PENDING',at:now,publicationId:publication.id});
          return false;
        }
      }));
      if (results.includes(false)) complete = false;
    }
    cursor = devices.length === 100 ? devices.at(-1)._path : null;
  } while (cursor);
  return complete;
}
