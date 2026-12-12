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
- **Credenciales:** `config/zianmanager/secrets/twitch-bot.json` y `twitch-broadcaster.json` en el servidor (ver "Credenciales: cuenta bot" al final) (no está en git, no se muestra en la GUI, no se registra). Campos: `client_id`, `client_secret`, `refresh_token` del canal ZIANBLK con los scopes `moderator:read:chatters user:read:chat channel:read:redemptions`. Ian lo rellena (por ejemplo con Twitch CLI). El servidor refresca el access token y vuelve a escribir solo `refresh_token` si Twitch lo cambia, de forma atómica. Si falta o está mal, el módulo queda apagado con un motivo claro en el log y en la GUI.
- **Leer el chat:** EventSub por WebSocket (`channel.chat.message`), oficial. Estado del directo: Helix `Get Streams`.
- **Vinculación:** `/zianmanager streamer vincular` da un código de 6 caracteres válido 10 minutos; el jugador escribe `!zian <código>` en el chat de ZIANBLK. Una cuenta de Twitch por jugador y viceversa; vincular de nuevo sustituye el vínculo anterior (queda en la auditoría). `/zianmanager streamer desvincular` y `/zianmanager streamer estado` (bajo la raíz pública que ya existe, sin raíces nuevas).
- **Cuenta del tiempo:** solo cuentan los segundos reales entre dos sondeos con el canal en directo, con un máximo de 2 intervalos de sondeo por paso (un corte de red no regala minutos).
- **Orden de entrega:** primero se guarda la cola sin ese drop y después se da (como las misiones: nada se duplica; si el servidor cae entre medias, el drop se pierde y queda en `[ZIAN-AUDIT]`). Los ítems que no caben caen al lado del jugador. Un comando que falla avisa al jugador y a los admins conectados, sin reintento. **Premios por tiempo:** en cada sondeo primero se guarda el contador con los segundos descontados y después la cola; si la cola falla se devuelven los segundos. Si el servidor cae entre las dos escrituras se pierde como mucho un drop, pero nunca se duplica ("guardar antes de dar").
- **Archivos:** `config/zianmanager/streamer.json` (versión 1); `world/data/zianmanager/streamer/links.json` (versión 1: vínculos y minutos acumulados); `world/data/zianmanager/streamer/pending/<uuid>.json` (versión 1, cola por jugador). Guardado atómico, copias rotadas y deshacer de la configuración con la historia común (módulo `streamer`).
- **Rendimiento:** las llamadas HTTP van en un hilo aparte; el resultado se aplica en el hilo del servidor. Nada por tick.

## Casillas

- [x] 1. Modelo sin Minecraft (`streamer/`): configuración versionada con validación, vínculos y códigos, contador de tiempo, cola de drops por jugador, sorteo con pesos. Pruebas.
- [x] 1b. Ampliación del modelo (ver más abajo): varios canales vigilados, canjes de puntos, probabilidad, premios fijos y sorteo. Pruebas.
- [x] 2. `StreamPlatform` + `TwitchPlatform` (Helix y EventSub WebSocket para varios canales y canjes, refresco de token, archivo de secretos). Falso para pruebas y smoke.
- [x] 3. Runtime: sondeo cada 60 s fuera del hilo principal, aviso de directo, visión nocturna del streamer, entrega al conectar y en el momento.
- [x] 4. Comandos con `.requires` explícito (`zianmanager.streamer` para jugadores, `zianmanager.admin.streamer` para admin; comandos solo OP4 con el nodo de la lista blanca).
- [x] 5. GUI OP (ResponsiveScreen, ZianTheme): activar, intervalo, aviso, visión nocturna, lista de drops (ítem de la mano, comando elegido de la lista blanca), estado de la conexión.
- [x] 6. Idiomas es_es/en_us/es_mx (el es_es existente no cambia).
- [x] 7. Pruebas (vinculación por código, cola a desconectados, reinicios), banco `todo` Youer y NeoForge, guion de cliente, `carga`, capturas, revisor, PR con pruebas manuales con Twitch real. (PR #17 abierto, pendiente de "Probado, fusiona")

## Ampliación de Ian, 12-12-2026

Varios streamers, puntos del canal, probabilidad y premios fijos. Se adapta lo hecho sin rehacer lo que sirve.

- **Varios streamers.** Existe el rango de creador: nodo `zianmanager.streamer.creador` (por defecto nadie; LuckPerms TRUE exacto, o OP). Un creador con Twitch vinculado ejecuta `/zianmanager streamer canal registrar` y su cuenta pasa a ser un canal vigilado; `canal quitar` lo quita él o un admin (`zianmanager.admin.streamer`); los admin también registran y quitan canales de otros jugadores vinculados. El canal de los secretos (ZIANBLK, `channel` en `streamer.json`) siempre está registrado.
- **Un solo token** (el de ZIANBLK). Para leer los chatters de otro canal, ZIANBLK debe ser moderador de ese canal; si Helix da 403, el streamer y los admin conectados reciben el aviso "haz moderador a ZIANBLK en tu canal de Twitch" y ese canal se salta sin romper el resto (el aviso se repite como mucho cada 30 minutos por canal).
- **EventSub** `channel.chat.message` por canal, con `user_id` = ZIANBLK. El código de vinculación vale en el chat de cualquier canal vigilado. Los directos se consultan con un solo `Get Streams` (hasta 100 canales) y `Get Chatters` solo de los canales en directo.
- **Aviso** en el servidor cuando cualquier canal vigilado empieza el directo (nombre y enlace). **Visión nocturna** para cada streamer mientras su canal está en directo.
- **Tiempo:** un espectador en varios canales a la vez suma una sola vez por sondeo; el streamer no gana drops de su propio canal. La lista de drops es común a todos los canales (v1).
- **Formato:** `links.json` guarda los canales registrados (`channels`: lista de UUID de creadores); la lectura tolera que falte.
- **Puntos del canal** (solo ZIANBLK; scope `channel:read:redemptions`; si falta se avisa y se sigue sin puntos): EventSub `channel.channel_points_custom_reward_redemption.add`. `redemptions` en la configuración: lista de {título exacto del canje -> premio (ítem o comando de la lista blanca)}. Si quien canjea está vinculado, el premio entra en su cola; si no, se ignora y se registra. Se edita en la GUI OP.
- **Probabilidad y premios fijos:** `dropChance` 1-100 % (por defecto 100) para el drop sorteado de cada intervalo; `fixedEntries`: premios que se dan siempre en cada intervalo además del sorteo (vacía por defecto). `/zianmanager streamer drops` (jugador): ver sus premios pendientes. `/zianmanager streamer sorteo [canal]` (admin): elige al azar un jugador vinculado que esté viendo ahora un canal en directo y le da un drop sorteado (sin tirar el `dropChance`); se anuncia en el chat.
- El orden de entrega no cambia: primero se guarda y después se da.

## Credenciales: cuenta bot (Ian, 12-12-2026)

El servidor usa una cuenta bot propia (por ejemplo ZianBot), no la de ZIANBLK. Sustituye al `twitch.json` único y a los scopes anteriores.

- `config/zianmanager/secrets/twitch-bot.json` (obligatorio): `client_id`, `client_secret`, `refresh_token` del bot con los scopes `moderator:read:chatters user:read:chat`. Es el `moderator_id` de Get Chatters y el `user_id` de las suscripciones `channel.chat.message`. Los creadores hacen moderadora de su canal a la cuenta bot; si Get Chatters da 403 el aviso dice "haz moderador a <nombre del bot> en tu canal" (nombre sacado de `/helix/users` del token).
- `config/zianmanager/secrets/twitch-broadcaster.json` (opcional): `refresh_token` de ZIANBLK con `channel:read:redemptions`; `client_id` y `client_secret` son los del bot si no los trae. Solo sirve para los puntos del canal de ZIANBLK. Una sesión WebSocket de EventSub pertenece a un solo usuario, así que este token usa su propia sesión (la más simple que funciona). Si falta o es de otro canal, los puntos quedan apagados y se avisa en el log y en la GUI; el resto funciona.
- El canal principal es `zianblk` (login en `streamer.json`), registrado siempre aunque ZIANBLK no esté vinculado. Su visión nocturna va al jugador vinculado a esa cuenta de Twitch.
- Los dos archivos se refrescan y se reescriben solo con el `refresh_token`, de forma atómica. Nunca se muestran ni se registran.
