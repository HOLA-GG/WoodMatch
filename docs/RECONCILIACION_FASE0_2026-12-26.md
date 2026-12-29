# Fase 0 — Reconciliación repo vs. despliegues (2026-12-26)

Trabajo autorizado por Jhon (noche del 2026-12-25 y confirmación del
2026-12-26), ejecutado en la rama `diseno/icono-pin-match` / PR borrador #25.
Sin despliegues, sin merge a `main`, sin tocar datos reales ni límites de
seguridad, gasto $0. Lo que no se pudo verificar sin acceso a consolas queda
marcado como pendiente, no como hecho.

> **Actualización 2026-12-29:** el PR #28 se fusionó en `main`
> (`7236b97`, 2026-12-28) con las pantallas del piloto, navegación y pines
> del mapa; el PR #25 se cerró sin fusionar por sustituido y su rama quedó
> como respaldo. Este documento y las correcciones del dashboard de la
> Fase 1 se rescatan sobre el `main` actual en un PR borrador separado,
> sin tocar pantallas ni código Android. Las referencias a `main` en
> `6e5c2e9` describen el estado al 2026-12-26.

## 1. Estado del repositorio

- `main` en `6e5c2e9` (merge del PR #24, 2026-12-23, que revirtió el PR #23).
- Issues abiertos: **0**. PR abiertos al empezar: **#25** (borrador, ícono
  pin-match, cabeza `84673e7`) y **#20** (auditoría dashboard 2026-11-10,
  base antigua `1a5b844`).
- Ramas remotas: 25 además de `main`. La mayoría son ramas de PR ya
  fusionados o documentación de octubre/noviembre (`docs/*`, `feat/*`,
  `fix/*`, `codex/*`, `piloto/interfaz-y-limpieza`,
  `release/woodmatch-2.1.0`). No se borró ninguna: limpiarlas es decisión de
  Jhon (ver §6).
- Sin `CHANGELOG.md` hasta este cambio; ahora existe con política de
  versionado semver + `versionCode`.

## 2. Versiones: repo vs. desplegado conocido

| Componente | En el repo (`main`) | Desplegado conocido | Estado |
|---|---|---|---|
| Android | `versionName 2.3.0-pilot`, `versionCode` local 8, beta CI `1000+corrida`, paquete `com.example.kotlinapp.pilot`, SDK 36, JDK 21 | APK `2.3.0-pilot` (versionCode 8) verificado en dispositivo físico el 2026-11-09 | Coincide con lo registrado; falta confirmar qué APK llevan hoy los teléfonos de prueba |
| Edge `woodmatch` | Código en `supabase/functions/woodmatch/` (incluye cambios del PR #23 revertido en UI, no necesariamente en backend) | **v13** desde 2026-11-09 (`docs/deployments/2026-11-09-woodmatch-v13.json`); solo se añadió `clientAccess` a `index.ts` sobre la v12 | **Deriva conocida**: el servidor conserva versiones anteriores de `firestore.mjs`, `cleanup.mjs` y `support.mjs`. No desplegar general sin reconciliar esos tres módulos |
| Edge `woodmatch-admin` | Código en `supabase/functions/woodmatch-admin/`; límite 30 consultas/min por administrador | En uso por el dashboard publicado (auditoría 2026-11-10 lo observó respondiendo 200/429) | Versión de despliegue no registrada en el repo; pendiente anotarla desde la consola de Supabase |
| Edge `woodmatch-dashboard` | Código en `supabase/functions/woodmatch-dashboard/`; límite 10/min por lector | No consta despliegue registrado | Pendiente confirmar si está desplegada o solo es código |
| Dashboard web | `dashboard/` (Vite), endpoint esperado `/functions/v1/woodmatch-admin` | Publicado en Firebase Hosting (`woodmatch-piloto.firebaseapp.com`) según auditoría 2026-11-10 | Commit publicado no registrado; pendiente anotarlo al republicar |
| Firestore | `firestore.rules` + `firestore.indexes.json` en repo; `firebase.json` solo define Firestore y emulador | Reglas/índices publicados según guía del piloto | Sin acceso a consola no se puede confirmar paridad; pendiente verificación |
| Firebase Auth / Spark | Proyecto con paquete piloto registrado; `google-services.json` fuera de Git | En uso (login verificado 2026-11-09) | Sin facturación; mantener Spark |

## 3. Workflows de GitHub (conexión con backend)

Ningún workflow despliega a producción: todos son comprobación o artefacto.

- `pilot.yml` (WoodMatch pilot): en PR, pruebas unitarias + lint sin
  configuración conectada; en push a `main` con cambios Android, compila la
  beta conectada (secreto `WOODMATCH_GOOGLE_SERVICES_JSON`, variable
  `WOODMATCH_API_URL`) y sube el APK como artefacto por 14 días. No publica
  en Play ni despliega backend.
- `backend.yml`: pruebas de dominio/reglas (npm) y chequeo de tipos + pruebas
  Deno de las Edge Functions `woodmatch`, `woodmatch-admin`. No despliega.
- `dashboard.yml`: `check`, `build`, smoke web con Playwright y pruebas Deno
  de `woodmatch-dashboard`/`woodmatch-admin`. No publica Hosting.
- `docs.yml`: enlaces de la wiki.

Conclusión: compilar un APK o fusionar a `main` **no** actualiza Edge
Functions, reglas ni Hosting; cada despliegue es manual y debe registrarse
(esa fue la causa del incidente `clientAccess` de noviembre).

## 4. Hallazgos del PR #20, extraídos y diagnosticados en código

El PR #20 era solo el documento de auditoría del 2026-11-10 (142 líneas).
Sus hallazgos quedan trasladados aquí; el PR se cierra con comentario que
apunta a este documento y al PR #25. Resumen observado entonces: los 7
módulos cargaban; en un recorrido rápido hubo **13 HTTP 429** con el mensaje
«Espera un minuto antes de volver a consultar.» y la tabla desapareció; tras
62 s apareció «Inicia sesión para continuar.» sin causa confirmada. Hallazgos
UX-01…UX-08 y SEC-01 (roles/permisos sin verificar) siguen vigentes como
pendientes, salvo lo corregido abajo.

### Diagnóstico en código (2026-12-26)

- **Origen del 429**: `woodmatch-admin` limita a **30 consultas por minuto
  por administrador** (ventana fija por minuto, documento
  `administration_limits/<uid>`); `woodmatch-dashboard` a 10/min. El límite es
  deliberado y **no se tocó**.
- **Amplificación en el cliente**: cada clic de navegación, filtro o detalle
  hacía una petición nueva sin caché ni deduplicación; recorrer los 7 módulos
  repetidamente agota las 30/min con facilidad. Además `render()` borraba la
  vista («Cargando…») antes de pedir datos, así que cualquier error dejaba la
  pantalla sin tabla.
- **Sesión tras el error**: un 429 no cerraba sesión en el código (solo
  401/403 limpian el estado), pero la vista quedaba vacía con el mensaje de
  espera, lo que se percibe como pérdida de sesión. La persistencia de Auth
  es en memoria (`inMemoryPersistence`): recargar la página sí exige volver a
  iniciar sesión, por diseño. En 401/403 el estado se limpiaba pero el
  formulario de acceso seguía oculto, dejando al usuario sin dónde volver a
  entrar sin recargar.

### Corrección aplicada en esta rama (cliente, sin tocar límites)

- Caché de lecturas de 30 s y deduplicación de peticiones idénticas en vuelo
  en `dashboard/app.js`; las mutaciones invalidan la caché.
- Un 429 conserva la última tabla visible y muestra el aviso de espera; ya no
  se confunde con pérdida de sesión.
- Un 401/403 limpia el estado y vuelve a mostrar el formulario de acceso.
- Respuestas no-JSON ya no rompen el manejo de errores.
- Prueba estática de regresión en `backend-tests/dashboard-client.test.mjs`,
  incluida en `npm --prefix dashboard run check` (workflow `dashboard.yml`).

Pendiente de la auditoría, no corregido aquí: UX-01…UX-07 (navegación sin
sesión, marca en tablet, foco, cabecera móvil, copy, iconos accesibles,
login), UX-08 (confirmación antes de enviar avisos) y SEC-01 (verificación
de roles/permisos por operación con cuentas de prueba). Propuestas visuales
en `docs/diseno/pantallas-pin-match.md`.

**Actualización Fase 1 (2026-12-26, misma rama/PR #25):** UX-01…UX-08
corregidos en el cliente del dashboard con pruebas de regresión
(`backend-tests/dashboard-client.test.mjs`) y smoke web ampliado (navegación
deshabilitada sin sesión, aviso en dos pasos, menú móvil colapsable). De
SEC-01 se añadió la prueba de denegación por operación a un actor no
administrador (`backend-tests/admin.test.mjs`), que se suma a las ya
existentes de allowlist, CORS y tokens (`admin-edge.test.ts`); sigue
pendiente la verificación con cuentas reales de prueba y denegación a un
tercero en entorno controlado (Fase 3), sin tocar límites ni permisos del
servidor.

## 5. Qué no se pudo verificar

- Versiones realmente desplegadas hoy de `woodmatch-admin` y
  `woodmatch-dashboard`, paridad de reglas/índices de Firestore y commit
  publicado en Hosting: requiere consola Firebase/Supabase o capturas de
  Jhon. No se inventaron valores.
- Pruebas locales del dashboard: no se ejecutaron en este entorno; la
  verificación queda en el CI del PR #25 (workflow `dashboard.yml`) y en una
  prueba manual con cuenta administradora de prueba, deteniéndose al primer
  429.

## 6. Decisiones que esperan a Jhon

1. Fecha/objetivo de la entrega de 8.º semestre y del piloto.
2. PR #23: reaplicar por capas (admisión 100 cuentas, ubicación exacta
   privada, privacidad/beta) o diferirlo con el riesgo escrito.
3. Acceso de verificación a Firebase/Supabase o capturas de versiones
   desplegadas para cerrar la tabla del §2.
4. Limpieza de las 25 ramas remotas antiguas (no se borró ninguna).
5. Dos teléfonos y cuentas de prueba para la validación física (Fase 3).
6. Aprobar el merge del PR #25 cuando lo revise (sigue en borrador).
