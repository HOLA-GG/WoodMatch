import { expireRequest } from './lifecycle.mjs';
import { deliverMaterialNotices } from './notifications.mjs';
import { pilotAudience } from './admission.mjs';

export async function runMaintenance(db,hash,send,now=Date.now()) {
  const id = crypto.randomUUID();
  const acquired=await db.atomic(async tx=>{
    const row=await tx.get('maintenance/lease');
    if(row?.until>now) return false;
    tx.set('maintenance/lease',{id,until:now+240000});return true;
  });
  if(!acquired) return {ok:true,busy:true};

  async function finish(result) {
    await db.atomic(async tx => {
      const lease = await tx.get('maintenance/lease');
      if (lease?.id !== id) return;
      const previous = await tx.get('maintenance/status');
      const completedAt = Date.now();
      tx.set('maintenance/status', {
        startedAt: now, completedAt, ...result,
        lastSuccessAt: result.ok ? completedAt : previous?.lastSuccessAt ?? null,
      });
      tx.set('maintenance/lease', { id, until: 0 });
    });
  }

  try {
    let expired=0;
    for(const status of ['PENDIENTE','ACEPTADA']) {
      let after=null;
      for(let page=0;page<10;page++) {
        const rows=await db.list('withdrawal_requests','status',status,100,after);
        for(const row of rows) if(await expireRequest(db,hash,row.id,now)) expired++;
        if(rows.length<100) break;
        after=rows[rows.length-1]._path;
      }
    }
    const audience = await pilotAudience(db);
    await deliverNotices(db,hash,send,now,audience);
    const material = await deliverMaterialNotices(db,hash,send,now,audience);
    const result = {ok:true,expired,material};
    await finish(result);
    return result;
  } catch (error) {
    await finish({ ok: false }).catch(() => {});
    throw error;
  }
}

export async function deliverNotices(db,hash,send,now=Date.now(),audience) {
  // A stable per-device marker avoids duplicate pushes across scheduled retries.
  const canReceive = audience ?? await pilotAudience(db);
  const pending=await db.list('notifications','deliveryState','PENDING');
  for(const notice of pending.slice(0,100)) {
    const profile=await db.get('users/'+notice.uid);
    if(!canReceive(notice.uid) || !profile || profile.deleting || await db.get('account_tombstones/'+notice.uid)) {
      await db.atomic(async tx => {
        const current = await tx.get('notifications/' + notice.id);
        if (current?.deliveryState === 'PENDING') tx.set('notifications/' + notice.id,{...current,deliveryState:'SKIPPED'});
      });
      continue;
    }
    const devices=(await db.list('notification_devices','uid',notice.uid)).filter(d=>d.enabled);
    let succeeded=true;
    for(const device of devices) {
      const id=await hash(notice.id+':'+device.token),path='notification_deliveries/'+id;
      const claimed=await db.atomic(async tx=>{const previous=await tx.get(path);if(previous?.state==='SENT' || (previous?.state==='SENDING' && previous.at>now-120000))return false;tx.set(path,{state:'SENDING',at:now});return true;});
      if(!claimed) {const previous=await db.get(path);if(previous?.state!=='SENT') succeeded=false;continue;}
      try {await send(device.token,notice);await db.set(path,{state:'SENT',at:now});}
      catch {succeeded=false;await db.set(path,{state:'PENDING',at:now});}
    }
    if(succeeded) await db.atomic(async tx=>{const current=await tx.get('notifications/'+notice.id);if(current)tx.set('notifications/'+notice.id,{...current,deliveryState:'SENT'});});
  }
}
