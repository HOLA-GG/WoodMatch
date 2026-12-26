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

// Fase 1 (auditoría PR #20): UX-01…UX-08 sobre el código fuente del cliente.
const html = readFileSync(
  new URL("../dashboard/index.html", import.meta.url),
  "utf8",
);
const css = readFileSync(
  new URL("../dashboard/public/style.css", import.meta.url),
  "utf8",
);
const themes = readFileSync(
  new URL("../dashboard/themes.js", import.meta.url),
  "utf8",
);

test("UX-01: navigation is disabled without a session", () => {
  assert.match(html, /data-page="Resumen" aria-current="page" disabled/);
  assert.match(html, /Requiere iniciar sesión/);
  assert.match(source, /function setNavEnabled\(enabled\)/);
  assert.match(source, /setNavEnabled\(!!user\)/);
  assert.match(source, /setNavEnabled\(false\)/);
});

test("UX-02/UX-04: brand stays on one line and mobile nav collapses", () => {
  assert.match(css, /\.brand\{white-space:nowrap\}/);
  assert.match(html, /id="navToggle"[^>]*aria-expanded="false"/);
  assert.match(css, /nav#sections\{display:none\}/);
  assert.match(source, /\$\("navToggle"\)\.onclick/);
});

test("UX-03: focus ring is a double contour with a darker focus color", () => {
  assert.doesNotMatch(css, /#ce8c24/i);
  assert.match(css, /box-shadow:0 0 0 5px var\(--focus/);
  assert.match(themes, /"focus": "#7A4E00"/);
  assert.match(themes, /focus: "#FFD166"/);
});

test("UX-05/UX-06/UX-07: Temporada label, decorative icons, login copy", () => {
  assert.match(html, /aria-label="Temporada"/);
  assert.doesNotMatch(html, /aria-label="Tema"/);
  assert.match(html, /<span aria-hidden="true">▣<\/span> Resumen/);
  assert.match(html, /cuentas administrativas autorizadas/);
});

test("UX-08: sending a notice requires summary and explicit confirmation", () => {
  assert.match(source, /confirmSummary = null/);
  assert.match(source, /if \(confirmSummary && !confirmed\)/);
  assert.match(source, /Confirmar y enviar aviso/);
  assert.match(source, /Vas a enviar un aviso a/);
  // Ambos puntos de envío (Usuarios y Alertas) pasan el resumen.
  assert.equal(source.match(/Vas a enviar un aviso a/g).length, 2);
});
