# Zian-Manager

NPC con diálogo, multi-TP y tradeos; tiempos, bóvedas y utilidades de servidor. Incluye el plugin `rassvet-rules` en `server-companion` (Bukkit, por reflexión; no se auditó en detalle).

## Reglas fijas (detalle en la skill `zian-mods`)

- Responde y escribe commits y PRs en español. Un hallazgo = un commit con su número; un lote = una rama (`fix/lote-x`) = un PR. Nunca se toca `main`.
- No reformatear líneas que no cambias. No subir jars. No subir dependencias fuera de ramas `chore/*`.
- No cambiar formatos de datos guardados sin migración. Los ids de registro son intocables.
- Todo subcomando admin lleva `.requires` explícito (en Youer olvidarlo lo abre a todos). Lo nuevo no depende de plugins: debe funcionar en NeoForge puro.
- Texto nuevo en `es_es`, `en_us` y `es_mx` con las mismas claves; el `es_es` existente no cambia salvo que Ian lo pida (el hook solo avisa).
- Toda función nueva trae su configuración editable dentro del juego (por ahora solo OP).
- No des nada por terminado sin compilar y probar; si no puedes, dilo.
- Pruebas completas con el banco (`D:\Claude\zian\banco`, skill `zian-banco`) antes de pedir prueba o fusión.

## Compilar y probar (Windows)

- `.\gradlew.bat build`. Para gastar menos tokens usa el resumen de la skill `zian-mods` (sección "Cómo gastar pocos tokens").

## Este repo

- `ManagerRuntime.java` (`action`), `core/Definitions.java`, `ManagerPermissions`. Raíces `zianmanager` y `tiempos`.
- Líneas muy densas: cambios mínimos, sin reformatear.
- Apodos (`nick/`, `NickCommands`, `NickAdmin`): `/zianmanager apodo poner|quitar|ver|deshacer` (nodo `zianmanager.admin.nick`), sección Apodos en la GUI de admin. Se ven en tab y sobre la cabeza/chat (`NameFormat`, `TabListNameFormat`); el nombre real sale de `getGameProfile().getName()`. Copias rotadas, deshacer y registro `[ZIAN-AUDIT]`. Plan: `docs/plan/apodos.md`.
- Modo streamer (`streamer/` sin Minecraft, `StreamerRuntime`, `StreamerCommands`, `StreamerAdmin`, pantallas `client/Streamer*Screen`): premios por ver directos de Twitch (varios canales, puntos del canal, probabilidad, fijos, sorteo), cola por jugador en `world/data/zianmanager/streamer/`. Credenciales en `config/zianmanager/secrets/twitch-bot.json` y `twitch-broadcaster.json` (nunca en git ni en logs). Comandos `/zianmanager streamer ...`, nodos `zianmanager.streamer`, `.streamer.creador` y `zianmanager.admin.streamer`; lista blanca de comandos compartida con las misiones. Smoke: `ZIANMANAGER_STREAMER_SMOKE=true` (la lanza `tools/manager-smoke.py`). Plan: `docs/plan/modo-streamer.md`.
