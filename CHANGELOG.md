# Historial de cambios de WoodMatch

Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y
versionado semántico para la app Android.

## Cómo se versiona

- **`versionName`** (semver): `MAYOR.MENOR.PARCHE` con sufijo de canal mientras
  dure el piloto, hoy `2.3.0-pilot` (definido en `app/build.gradle.kts`).
  - MAYOR: cambios incompatibles de flujo o de datos.
  - MENOR: funciones nuevas compatibles.
  - PARCHE: correcciones.
- **`versionCode`** (entero, siempre creciente, nunca se reutiliza):
  - Compilaciones locales: `8` por defecto.
  - Beta conectada de GitHub Actions: `1000 + número de corrida`
    (workflow `pilot.yml`), para que cada APK de CI actualice al anterior.
  - Se puede fijar con `-PWOODMATCH_VERSION_CODE=<entero>` (rango 8..2100000000).
- **Backend**: cada Edge Function de Supabase tiene su propio contador de
  despliegue (p. ej. `woodmatch` v13); no es el mismo número que el del APK.
  Cada despliegue se registra en `docs/HISTORIAL_DESPLIEGUES.md` y, cuando
  aplique, en `docs/deployments/`.
- **Dashboard web**: se publica en Firebase Hosting; su versión es el commit
  desde el que se construyó. Registrar ese commit al publicar.
- Todo cambio que llegue a `main` debe añadir su entrada aquí, en
  «Sin publicar», y al publicar una versión se mueve a su sección con fecha.

## Sin publicar

### Añadido

- PR #28 (2026-12-28, fusionado en `main`): mejora de las pantallas del
  piloto, navegación y pines del mapa; incluye el pin-match y su SVG en
  versión mejorada (pines por estado). Es la base vigente de la app con
  conexión al backend.

- Notificaciones que abren el caso o retiro (capa A del PR #23 revertido,
  reaplicada sola en `feat/notificaciones-caso`): el aviso push y el de la
  bandeja llevan directo al detalle de la solicitud/retiro (`request/{id}`) o
  del caso de soporte (`support/{id}`), con ids validados, destinatario
  verificado contra la sesión activa y marcado como leído sin bloquear la
  navegación. Solo cliente: el backend desplegado ya envía
  `requestId`/`caseId`/`notificationId`. Sin admisión, privacidad de
  ubicación, migración ni cambios de reglas/Edge.

- Dirección visual pin-match (concepto B): vector Android
  `ic_woodmatch_pin.xml`, marca SVG y paleta en `docs/diseno/`, con propuestas
  de pantallas coherentes (`docs/diseno/pantallas-pin-match.md`).
- Este CHANGELOG y la política de versionado.
- Reconciliación Fase 0 repo vs. despliegues
  (`docs/RECONCILIACION_FASE0_2026-12-26.md`), con los hallazgos de la
  auditoría del dashboard del PR #20 extraídos y diagnosticados en código.

### Corregido

- Dashboard (Fase 1, auditoría PR #20): navegación deshabilitada sin sesión
  (UX-01), marca en una línea en tablet (UX-02), anillo de foco de doble
  contorno con contraste suficiente en temas claros y oscuros (UX-03),
  navegación móvil colapsable que ya no desplaza el acceso (UX-04), control
  «Tema» renombrado a «Temporada» (UX-05), iconos decorativos fuera del
  nombre accesible (UX-06), texto de acceso que explica permisos y sesión en
  memoria (UX-07) y confirmación en dos pasos con resumen de destinatario,
  contenido y permiso antes de enviar un aviso (UX-08). SEC-01: prueba de
  regresión que deniega a un actor no administrador en las 11 operaciones
  sin tocar datos; la verificación con cuentas reales queda para la Fase 3.
- Dashboard: las consultas de lectura se deduplican y se cachean 30 s en el
  cliente, un HTTP 429 ya no borra la tabla ni se confunde con pérdida de
  sesión, y un 401/403 vuelve a mostrar el formulario de acceso. No se cambió
  ningún límite del servidor (sigue en 30 consultas/min por administrador en
  `woodmatch-admin` y 10/min en `woodmatch-dashboard`).

## [2.3.0-pilot] — piloto vigente en `main`

- `versionName` `2.3.0-pilot`, `versionCode` local 8; beta de CI con
  `1000 + corrida`.
- PR #24 (2026-12-23) revirtió la UI/endurecimiento del PR #23 para volver a
  la interfaz compatible con el backend desplegado. La admisión hasta 100
  cuentas, la ubicación exacta privada y demás cambios del PR #23 **no** están
  en esta versión; reaplicarlos por capas o diferirlos es una decisión
  pendiente.
- PR #22 (2026-12-22): la beta conectada de Actions solo se genera con
  cambios de Android.
- Backend registrado: Edge Function `woodmatch` v13 (2026-11-09, ver
  `docs/deployments/2026-11-09-woodmatch-v13.json`), con diferencias previas
  conocidas frente al repo en `firestore.mjs`, `cleanup.mjs` y `support.mjs`
  que deben reconciliarse antes de un despliegue general.
