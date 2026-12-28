# Agentes de código y skills

Referencia para trabajar WoodMatch con agentes de código (Codex y similares). Verificado el 2026-12-27: este repositorio aún no tiene `AGENTS.md` ni carpeta de skills (`.codex/skills/`, `.agents/skills/`); cuando se creen, este documento puede enlazarse desde ahí.

## Lista curada con contenido Android

- [kodustech/awesome-agent-skills](https://github.com/kodustech/awesome-agent-skills): lista curada de Agent Skills (`SKILL.md`) para Claude Code, Codex y Cursor. Se incluye porque tiene sección *Mobile Development* y skills Android concretas:
  - [android-kotlin](https://github.com/alinaqi/claude-bootstrap/tree/main/skills/android-kotlin): desarrollo Android con Kotlin, Coroutines, Jetpack Compose, Hilt y pruebas con MockK.
  - [reviewing-changes](https://github.com/bitwarden/android/tree/main/.claude/skills/reviewing-changes): revisión de PR Android con checklists por tipo de cambio y validación de patrones MVVM/Compose (Kotlin, ViewModel, Repository, Gradle).

## Seguridad antes de instalar una skill

Una skill es instrucciones (y a veces scripts) de terceros que el agente ejecutará. Antes de instalar cualquiera:

1. Leer su `SKILL.md` completo y cualquier script que incluya.
2. No instalar skills que pidan tokens, credenciales o acceso a producción.
3. Probar primero en rama con PR borrador, sin fusionar ni desplegar, y con gasto $0 (planes gratuitos de Firebase/Supabase sin facturación).
