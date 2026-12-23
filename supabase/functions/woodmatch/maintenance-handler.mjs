import { timingSafeEqual } from 'node:crypto';

export function createMaintenanceHandler({ secret, run }) {
  const encoder = new TextEncoder();
  const expected = encoder.encode(secret);
  return async request => {
    if (request.method !== 'POST') return new Response(null, { status: 405 });
    if (expected.length < 32) return Response.json({ ok: false }, { status: 503 });
    const supplied = encoder.encode(request.headers.get('x-woodmatch-maintenance-key') || '');
    if (supplied.length !== expected.length || !timingSafeEqual(supplied, expected)) {
      return Response.json({ ok: false }, { status: 401 });
    }
    try {
      return Response.json(await run());
    } catch {
      return Response.json({ ok: false }, { status: 503 });
    }
  };
}
