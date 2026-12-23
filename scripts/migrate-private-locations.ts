// Operator command. Preview is read-only and prints counts, never coordinates.
import {
  locationDocument,
  PRIVATE_LOCATION_SCHEMA,
  safeId,
  separateLegacyLocation,
} from "../supabase/functions/woodmatch/domain.mjs";
import { Firestore } from "../supabase/functions/woodmatch/firestore.mjs";

const [project, mode, ...extra] = Deno.args;
if (!project || !/^[a-z][a-z0-9-]{4,28}[a-z0-9]$/.test(project) ||
    (mode !== undefined && mode !== "--apply") || extra.length > 0) {
  throw new Error("Uso: deno run --allow-env=FIREBASE_ACCESS_TOKEN --allow-net=firestore.googleapis.com scripts/migrate-private-locations.ts PROYECTO [--apply]");
}

const accessToken = Deno.env.get("FIREBASE_ACCESS_TOKEN")?.trim();
if (!accessToken) throw new Error("Configura FIREBASE_ACCESS_TOKEN con una credencial autorizada para el proyecto indicado.");
const db = new Firestore(project, async () => accessToken);
const apply = mode === "--apply";
const summary = { apply, reviewed: 0, eligible: 0, alreadyPrivate: 0, requiresReview: 0, migrated: 0 };
let cursor = null;
while (true) {
  const rows = await db.list("wood_wastes", null, null, 100, cursor);
  for (const row of rows) {
    summary.reviewed++;
    if (row.schemaVersion === PRIVATE_LOCATION_SCHEMA) {
      summary.alreadyPrivate++;
      continue;
    }
    if (!separateLegacyLocation(row) || row._path !== `wood_wastes/${row.id}`) {
      summary.requiresReview++;
      continue;
    }
    summary.eligible++;
    if (!apply) continue;
    const migrated = await db.atomic(async (tx: { get(path: string): Promise<any>; set(path: string, value: unknown): void }) => {
      const path = `wood_wastes/${safeId(row.id)}`;
      const current = await tx.get(path);
      const split = current?.id === row.id ? separateLegacyLocation(current) : null;
      const privatePath = locationDocument(row.id);
      if (!split || await tx.get(privatePath)) return false;
      tx.set(privatePath, split.privateLocation);
      tx.set(path, split.publicRecord);
      return true;
    });
    if (migrated) summary.migrated++;
    else summary.requiresReview++;
  }
  if (rows.length < 100) break;
  cursor = rows.at(-1)._path;
}
console.log(JSON.stringify(summary));
