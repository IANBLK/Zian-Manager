# Misiones por pasos y skins de NPC - Zian Manager

Decisiones (decisiones.md + respuestas de Ian del 11-12-2026):
- Misiones por pasos entre NPC: inicio en un NPC, diálogos, recompensas, repetibles o no. Sin ligar al tope de nivel ni a las medallas.
- Tipos de paso (v1): **hablar** con un NPC concreto y, opcionalmente, **entregar** ítems (se quitan al completar el paso; si faltan no se quita nada).
- Recompensas: **ítems** exactos (de la mano en la GUI) y **comandos** OP4 solo de una **lista blanca** (por ahí salen AveCoins, rangos...). Sin Pokémon.
- Skins: un **OP** sube un PNG (archivo de una carpeta de su cliente) o pega un **link https**; el servidor valida (PNG real, 64x64 o 64x32, máx. 64 KB), queda **pendiente** con vista previa y un OP la **aprueba**; modelo **slim o normal**. Se reparte a los clientes y se cachea. Las skins del jar siguen igual.
- Texto libre del admin (diálogos, nombres de misión) en un idioma por NPC, sin traducir.

## Casillas

- [x] 1. Modelo de misiones (`quest/`): definición versionada (`config/zianmanager/quests.json`, version 1): id, nombre, NPC de inicio, pasos [{npc, texto, entregas[]}], recompensas [{item | command}], repetible (y espera en s). Validación con mensajes claros. Pruebas.
- [x] 2. Progreso por jugador (`world/data/zianmanager/quest_progress.json`, version 1, ligado a UUID): misión activa, paso, completadas, última vez. Guardado atómico. Avance al hablar con el NPC del paso (desde la sesión de diálogo); entrega comprobada y quitada de forma atómica (nada si falta algo); recompensas al final. Ítems que no caben se sueltan al lado del jugador. Pruebas.
- [x] 3. Lista blanca de comandos de recompensa (`config/zianmanager/quest-commands.json`, version 1): editable en el juego solo OP4 (confirmación doble), falla cerrado, no deja quitar un comando en uso. Pruebas.
- [x] 4. Guardado seguro común: copias rotadas (10) en `config/zianmanager/config-backups/`, deshacer el último cambio, registro JSONL y `[ZIAN-AUDIT]` (reutilizar lo de apodos).
- [x] 5. Skins: almacén `world/data/zianmanager/skins/` (PNG + índice versionado: id, nombre, slim, estado pendiente/aprobada, quién subió/aprobó, sha256). Validación (cabecera PNG, tamaño, dimensiones, máx. 64 KB). Link https descargado en el servidor con límite de tamaño y tiempo, fuera del hilo principal. Envío a clientes por payload (bajo demanda, por id+hash) y caché en el cliente; `DialogueNpcRenderer` usa la textura dinámica si el id no es del jar. Pruebas del validador.
- [x] 6. (misiones: `mision lista|borrar|deshacer|reiniciar|comandos`, `misiones`; skins: `skin lista|link <id> <url> [slim]|aprobar|rechazar|deshacer`, nodo `zianmanager.admin.skins`) Comandos admin con `.requires` explícito (`zianmanager.admin.quests`, `zianmanager.admin.skins`; el de comandos de recompensa OP4 no concedible por TRUE/comodín) y comando de jugador para ver sus misiones si hace falta.
- [x] 7. (misiones y skins) GUI (ResponsiveScreen, ZianTheme carbón y oro): editor de misiones (lista, pasos, entregas desde la mano, recompensas, repetible), lista blanca (OP4), skins (subir archivo/link, pendientes con vista previa 3D/2D, aprobar/rechazar, slim/normal, asignar a NPC). Diálogo del NPC muestra el texto del paso y el botón "Entregar"/"Continuar".
- [x] 8. Idiomas es_es/en_us/es_mx (sin cambiar es_es existente).
- [ ] 9. Pruebas unitarias, banco `todo` Youer y NeoForge + guion de cliente, capturas, revisor, PR.

## Decisiones tomadas en la parte de misiones

- Un jugador puede tener **varias misiones en marcha**; cada NPC muestra las que le tocan (empezar o resolver su paso), máximo 6 por diálogo.
- Las entregas cuentan y quitan por **tipo de objeto** (sin mirar componentes) en inventario y mano secundaria, no armadura. Se comprueba todo antes de quitar y, si algo falla, se devuelve.
- Orden al terminar: se guarda el progreso y después se dan las recompensas; si una recompensa falla no se repite (queda en el registro `[ZIAN-AUDIT]`).
- Las recompensas de tipo comando son **entradas exactas** de `quest-commands.json` (se eligen, no se escriben); nodo OP4 `zianmanager.admin.quest-commands` (TRUE o comodín no lo conceden, FALSE lo quita). Cambiar el conjunto de comandos de una misión, editar la lista blanca y deshacer cambios que los toquen exigen OP 4 comprobado en cada acción.
- Confirmación doble (30 s) en el servidor para cambios de la lista blanca, deshacer y `mision borrar`.
- Copias rotadas y registro comparten carpeta con apodos; el deshacer de cada módulo solo ve sus archivos (`NickHistory.latest(nombres)`).

## Decisiones tomadas en la parte de skins

- Paquete `skin/` sin Minecraft: `SkinValidator` (firma, IHDR 64x64 o 64x32, 64 KB, decodifica con ImageIO), `HostGuard` (solo https, puerto 443, sin usuario, todas las IP públicas), `SkinFetch` (10 s, lee 64 KB+1, redirecciones revisadas una a una), `SkinStore` (`world/data/zianmanager/skins/index.json` versión 1 + `<id>.png`) y `SkinService` (subir, aprobar, rechazar, slim/normal, deshacer con copias rotadas y registro, módulo "skins").
- Ids propios `custom_<nombre>`; `NpcSpec` solo valida el formato (no rompe datos si luego se rechaza); al guardar un NPC, una skin propia **nueva** debe estar aprobada. No se puede rechazar una skin que algún NPC usa. Rechazar borra el PNG y por eso no se puede deshacer (el deshacer lo avisa y descarta esa copia).
- Reparto: catálogo (id, nombre, slim, hash, aprobada) al entrar y tras cada cambio (los OP de skins reciben también las pendientes); el cliente pide el PNG por id+hash, comprueba el hash, lo registra como textura dinámica (64x32 se pasa a 64x64) y lo guarda en `zianmanager-skin-cache/<hash>.png`. Mientras llega se usa `heraldo_real`.
- Subida por archivo: carpeta `<juego>/zianmanager-skins/` (se crea sola). Por enlace: hilo aparte (2 hilos, cola de 8) y resultado aplicado en el hilo del servidor; el resultado llega al chat.
