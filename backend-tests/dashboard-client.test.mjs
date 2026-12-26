import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

// Regresión de la auditoría del dashboard 2026-11-10 (PR #20): recorrer los
// módulos no debe agotar la cuota ni un 429 debe borrar la tabla o parecer
// pérdida de sesión. El límite del servidor no se toca; esto verifica el
// comportamiento del cliente sobre su código fuente.
const source = readFileSync(
  new URL("../dashboard/app.js", import.meta.url),
  "utf8",
);

test("dashboard client caches and deduplicates read operations", () => {
  assert.match(source, /readOperations/);
  assert.match(source, /responseCache/);
  assert.match(source, /inFlight/);
  assert.match(source, /30000/);
});

test("dashboard client keeps last view on 429 and only clears on 401/403", () => {
  assert.match(source, /response\.status === 429/);
  assert.match(source, /\[401, 403\]\.includes\(response\.status\)/);
  assert.doesNotMatch(source, /\[401, 403, 429\]/);
  // La última tabla solo se conserva al recargar el mismo módulo; al cambiar
  // de módulo la vista anterior no sigue visible ni interactuable.
  assert.match(source, /const keepView = authorized && renderedPage === page/);
  assert.match(source, /if \(!keepView\) view\.replaceChildren/);
});

test("dashboard client shows the login form again after 401/403", () => {
  assert.match(source, /\$\("login"\)\.hidden = false/);
});
