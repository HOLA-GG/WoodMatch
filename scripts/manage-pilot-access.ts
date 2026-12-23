// Pilot operator only. Changes require an explicit --apply and return counts.
import { importPKCS8, SignJWT } from "npm:jose@5.9.6";
import {
  managePilotAdmission,
  pilotAdmissionStatus,
} from "../supabase/functions/woodmatch/admission.mjs";
import { Firestore } from "../supabase/functions/woodmatch/firestore.mjs";

const mutations = new Set(["enable", "approve", "revoke", "pause", "resume"]);
const [action = "status", ...args] = Deno.args;
const apply = args.includes("--apply");
const uids = args.filter((arg) => arg !== "--apply");
if (action === "--help" || (action !== "status" && !mutations.has(action))) {
  console.log("Uso: status | enable [UID...] --apply | approve UID --apply | revoke UID --apply | pause --apply | resume --apply");
  Deno.exit(action === "--help" ? 0 : 1);
}
if ((action === "status" && args.length !== 0) ||
    (action !== "status" && !apply) ||
    uids.some((uid) => uid.startsWith("-")) ||
    args.length - uids.length > 1) {
  console.error("Revisa los argumentos. Los cambios requieren --apply.");
  Deno.exit(1);
}

try {
  const raw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT");
  const project = Deno.env.get("FIREBASE_PROJECT_ID");
  if (!raw || !project) throw new Error("Configura el proyecto Firebase y su cuenta de servicio.");
  const account = JSON.parse(raw);
  if (account.project_id !== project) {
    throw new Error("La cuenta de servicio no corresponde al proyecto indicado.");
  }
  let token = "";
  async function access() {
    if (token) return token;
    const assertion = await new SignJWT({
      scope: "https://www.googleapis.com/auth/datastore",
    }).setProtectedHeader({ alg: "RS256" }).setIssuer(account.client_email)
      .setAudience("https://oauth2.googleapis.com/token").setIssuedAt()
      .setExpirationTime("1h").sign(await importPKCS8(account.private_key, "RS256"));
    const response = await fetch("https://oauth2.googleapis.com/token", {
      method: "POST",
      signal: AbortSignal.timeout(15000),
      body: new URLSearchParams({
        grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
        assertion,
      }),
    });
    if (!response.ok) throw new Error("No se pudo autorizar la gestión del piloto.");
    token = (await response.json()).access_token;
    return token;
  }
  const db = new Firestore(project, access);
  const result = action === "status"
    ? await pilotAdmissionStatus(db)
    : await managePilotAdmission(db, { action, uids });
  console.log(JSON.stringify(result));
} catch (error) {
  const message = error instanceof SyntaxError
    ? "La configuración de la cuenta de servicio no es JSON válido."
    : error instanceof Error ? error.message : "No se pudo completar la operación.";
  console.error(message);
  Deno.exit(1);
}
