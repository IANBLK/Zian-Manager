# Modo streamer - Zian Manager

Rama `feat/modo-streamer` desde `origin/main` (5975dea). Un PR.

## Decisiones

De `decisiones.md`: solo Twitch, canal ZIANBLK; visión nocturna infinita mientras está en directo y aviso en el chat; drops por tiempo de visualización (intervalo y lista configurables, sin tope, cobran aunque el jugador esté desconectado, en cola, y con mensaje al entregar); vinculación del ID de Twitch con un código escrito en el chat del canal; token en un archivo aparte fuera del repo; comandos solo de la lista blanca OP4.

Respuestas de Ian (12-12-2026):
- **Tiempo de visualización:** lista de chatters del canal (Helix `Get Chatters`) cada 60 s. Cuenta quien está en el chat aunque no escriba.
- **Visión nocturna:** solo el streamer (el jugador vinculado a la cuenta de Twitch del canal). Se quita al acabar el directo.
- **Intervalo por defecto:** 30 minutos.
- **Pokémon:** no en la v1. Drops de ítems y de comandos de la lista blanca.
- **Kick:** base común ahora, Kick en un PR aparte. Su API no tiene lista de chatters (solo `viewer_count`) y el chat solo llega por webhook a una URL HTTPS pública; en Kick el tiempo contaría solo para quien escribe. Por eso el código va detrás de una interfaz `StreamPlatform` y los vínculos guardan la plataforma.

Criterio de Claude (Ian deja estas decisiones a su criterio):
- **Lista blanca compartida** con las misiones (`config/zianmanager/quest-commands.json`): una sola lista OP4. No se puede quitar un comando que usa una misión o un drop.
- **Credenciales:** `config/zianmanager/secrets/twitch.json` en el servidor (no está en git, no se muestra en la GUI, no se registra). Campos: `client_id`, `client_secret`, `refresh_token` del canal ZIANBLK con los scopes `moderator:read:chatters user:read:chat`. Ian lo rellena (por ejemplo con Twitch CLI). El servidor refresca el access token y vuelve a escribir solo `refresh_token` si Twitch lo cambia, de forma atómica. Si falta o está mal, el módulo queda apagado con un motivo claro en el log y en la GUI.
- **Leer el chat:** EventSub por WebSocket (`channel.chat.message`), oficial. Estado del directo: Helix `Get Streams`.
- **Vinculación:** `/zianmanager streamer vincular` da un código de 6 caracteres válido 10 minutos; el jugador escribe `!zian <código>` en el chat de ZIANBLK. Una cuenta de Twitch por jugador y viceversa; vincular de nuevo sustituye el vínculo anterior (queda en la auditoría). `/zianmanager streamer desvincular` y `/zianmanager streamer estado` (bajo la raíz pública que ya existe, sin raíces nuevas).
- **Cuenta del tiempo:** solo cuentan los segundos reales entre dos sondeos con el canal en directo, con un máximo de 2 intervalos de sondeo por paso (un corte de red no regala minutos).
- **Orden de entrega:** primero se guarda la cola sin ese drop y después se da (como las misiones: nada se duplica; si el servidor cae entre medias, el drop se pierde y queda en `[ZIAN-AUDIT]`). Los ítems que no caben caen al lado del jugador. Un comando que falla avisa al jugador y a los admins conectados, sin reintento.
- **Archivos:** `config/zianmanager/streamer.json` (versión 1); `world/data/zianmanager/streamer/links.json` (versión 1: vínculos y minutos acumulados); `world/data/zianmanager/streamer/pending/<uuid>.json` (versión 1, cola por jugador). Guardado atómico, copias rotadas y deshacer de la configuración con la historia común (módulo `streamer`).
- **Rendimiento:** las llamadas HTTP van en un hilo aparte; el resultado se aplica en el hilo del servidor. Nada por tick.

## Casillas

- [x] 1. Modelo sin Minecraft (`streamer/`): configuración versionada con validación, vínculos y códigos, contador de tiempo, cola de drops por jugador, sorteo con pesos. Pruebas.
- [ ] 2. `StreamPlatform` + `TwitchPlatform` (Helix y EventSub WebSocket, refresco de token, archivo de secretos). Falso para pruebas y smoke.
- [ ] 3. Runtime: sondeo cada 60 s fuera del hilo principal, aviso de directo, visión nocturna del streamer, entrega al conectar y en el momento.
- [ ] 4. Comandos con `.requires` explícito (`zianmanager.streamer` para jugadores, `zianmanager.admin.streamer` para admin; comandos solo OP4 con el nodo de la lista blanca).
- [ ] 5. GUI OP (ResponsiveScreen, ZianTheme): activar, intervalo, aviso, visión nocturna, lista de drops (ítem de la mano, comando elegido de la lista blanca), estado de la conexión.
- [ ] 6. Idiomas es_es/en_us/es_mx (el es_es existente no cambia).
- [ ] 7. Pruebas (vinculación por código, cola a desconectados, reinicios), banco `todo` Youer y NeoForge, guion de cliente, `carga`, capturas, revisor, PR con pruebas manuales con Twitch real.
