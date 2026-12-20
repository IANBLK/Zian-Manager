# Zian Manager 0.4.0 — 2026-12-19

New **streamer mode** with Twitch: several channels, channel-point redemptions, drop weights shown as percentages (editable with -/+), fixed prizes, giveaway, live announcement with a button to open the stream, and account linking by code. New per-player **quests** (progress, atomic item delivery, active-quest limit, GUI editor) and **NPC skins** (upload by file or link, validated PNGs, pending/approved flow, bounded client cache). NPC loot editor gains rotating backups, a change log and undo. Fixed doubled team prefix on nameplates, text-box borders at GUI scale 3-4 and plural forms. New free **nicknames** for players, and every text is available in English. Review fixes included.

Requires **Zian Core** (`ziancore`) on client and server: it provides the SQLite driver, so the jar is much smaller. Built for NeoForge 21.1.268 with updated dependencies.

## Español

Nuevo **modo streamer** con Twitch: varios canales, canjes de puntos, pesos de drops con porcentaje (editables con -/+), premios fijos, sorteo, aviso de directo con botón para abrirlo y vinculación por código. Nuevas **misiones** por jugador (progreso, entrega atómica de objetos, máximo de misiones activas y editor en la GUI) y **skins de NPC** (subida por archivo o enlace, PNG validados, flujo pendiente/aprobada y caché limitada en el cliente). El editor de botín de NPC añade copias rotativas, registro y deshacer. Corregidos el prefijo de equipo duplicado sobre la cabeza, los bordes de las cajas de texto con escala 3-4 y los plurales. Nuevos **apodos** gratuitos para los jugadores, y todos los textos están en inglés. Incluye las correcciones de la revisión.

Requiere **Zian Core** (`ziancore`) en cliente y servidor: aporta el driver SQLite y el jar pesa mucho menos. Compilado para NeoForge 21.1.268 con dependencias actualizadas.

## Installation / Instalación

Minecraft 1.21.1 · NeoForge 21.1.268 · Java 21. Install the same mod version on client and server, together with Zian Core (required on both sides). Back up your world before upgrading; replace the old JAR instead of keeping both copies.

Instala la misma versión en cliente y servidor, junto con Zian Core (obligatorio en ambos). Haz copia del mundo antes de actualizar; sustituye el JAR antiguo en vez de conservar ambos.

---

# Zian Manager 0.3.0 — 2026-10-19

## Dungeon configuration moved to Zian Mobs / Configuración de dungeons trasladada

Dungeon zones, mobs, bosses, waves, encounters and mob/boss loot tables have moved from **Zian Manager to Zian Mobs**. Configure combat in Zian Mobs. Manager retains chest loot, vaults, NPCs/trades, entrances and world time limits. For existing Manager definitions, use the guarded import preview in Mobs after backing up the world; pending delivery receipts are not moved.

La configuración de zonas de dungeon, mobs, jefes, oleadas, encuentros y tablas de loot de mobs/jefes pasó de **Zian Manager a Zian Mobs**. Las definiciones antiguas se conservan para importarlas con la vista previa protegida de Mobs; respalda el mundo antes y no elimines los datos antiguos. Los recibos de entregas pendientes no se trasladan.

Manager now focuses on personal dungeon chests and chest reward tables, reusable vaults with GUI and commands, dialogue/trading NPCs, dungeon entrances and per-world time limits. Combat editing belongs to Zian Mobs. Legacy combat definitions remain available for guarded import; existing active encounters retain their completion and delivery handling. Physical NPC trades exchange 1–4 payment stacks for 1–4 result stacks with unlimited stock, including modded item components. Administrator setup copies hotbar slots 1–4 as payment and 6–9 as output; slot 5 is ignored. The trading GUI has more spacing and full hover details. Protocol manager21: update both sides.

## Español

Manager conserva cofres y sus tablas de loot, bóvedas con GUI/comandos, NPC y comercios, entradas y tiempos por mundo. Mobs, jefes, zonas y sus tablas de combate se gestionan en Zian Mobs. Intercambios físicos ilimitados de hasta cuatro pagos por cuatro resultados, con objetos de mods y componentes. Solo los administradores configuran las ofertas; los jugadores intercambian.

## Installation / Instalación

Minecraft 1.21.1 · NeoForge · Java 21. Install the same mod version on client and server. Back up your world before upgrading; replace the old JAR instead of keeping both copies.
