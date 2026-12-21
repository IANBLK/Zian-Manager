# Zian Manager

Dungeon and server services for your community: reward chests, vaults, NPCs, entrances, playtime limits and quests. / Servicios de dungeon y de servidor: cofres de botín, vaults, NPC, entradas, límites de tiempo y misiones.

## 📖 Guide / Guía

**Full guide with installation, commands, permissions and configuration:** [English](https://ianblk.github.io/Zian-Docs/en/manager/) · [Español](https://ianblk.github.io/Zian-Docs/manager/)

All Zian mods: [ianblk.github.io/Zian-Docs/en](https://ianblk.github.io/Zian-Docs/en/) · [ianblk.github.io/Zian-Docs](https://ianblk.github.io/Zian-Docs/)

> **Combat lives in Zian Mobs.** Dungeon zones, mobs, bosses, waves and combat rewards are configured in **Zian Mobs**. Manager keeps its old definitions so Mobs can import them (back up the world first; pending delivery receipts are not moved).

## What it does

- **Personal reward chests:** each player gets their own roll and their own cooldown, with key requirements and editable loot tables.
- **Reusable vanilla vaults**, with separate normal and ominous cooldowns.
- **Dialogue NPCs** with buttons and **unlimited trading** (up to four payment stacks for up to four results; items keep their components).
- **Dungeon entrances** with safe arrival points and **daily time limits per world**, with an on-screen timer.
- **Step-by-step quests between NPCs**, **nicknames** with a word filter, **custom NPC skins** and a **streamer mode** for Twitch.
- Everything is managed in game from `/zianmanager`. Pending deliveries keep their result for review and recovery. Optional SQLite storage through Zian Core.

## Requirements

Install on **client and server**:

| | Version |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 (21.1.252 or newer) |
| Java | 21 |
| **Zian Core** | 1.0.0 or newer (required) |
| Lootr | optional |
| LuckPerms | optional |

Cobblemon and RCT API are **not** required.

**Language notice:** most in-game texts are written in Spanish first; English translations exist, but NPC names, dialogues and other texts written by the administrator are never translated.

## Español

- **Cofres de botín personales** (cada jugador tiene su tirada y su espera), **vaults vanilla reutilizables**, **NPC con diálogo y comercio ilimitado**, **entradas de dungeon** con llegada segura y **tiempo diario por mundo**.
- **Misiones por pasos entre NPC**, **apodos** con filtro de palabras, **skins de NPC** y **modo streamer** para Twitch. Todo desde el panel `/zianmanager`.
- El combate (zonas, mobs, jefes, oleadas) se configura ahora en **Zian Mobs**.
- Requisitos: Minecraft 1.21.1, NeoForge 21.1.268, Java 21 y **Zian Core**, en cliente y servidor. Lootr y LuckPerms son opcionales.
- **Guía completa:** [ianblk.github.io/Zian-Docs/manager](https://ianblk.github.io/Zian-Docs/manager/)

## License and credits

Original code uses MIT. Imported models, skins and other artwork retain their separate rights and notices. The maintainer identifies https://es.namemc.com/ as the source of the 27 additional NPC skins and states they are publicly distributed; this is source attribution, not a claim that NameMC or Zian authored them or that they are MIT licensed.

## Latest update — 0.4.1

`/zianstorage` is now unified across Zian mods: each mod checks its own permission (`zianmanager.admin`) and a player without permission no longer sees the command. LuckPerms wildcards (`*`) do not grant the admin permissions; without LuckPerms, OP level 2 is required. Updating all Zian mods at once is recommended (with mixed versions, an admin who only has the LuckPerms node may not get in). The loot editor now shows the singular "1 item per delivery", and admin alerts (OpAlerts) also reach anyone with `zianmanager.admin` through LuckPerms.

## Novedades — Español

`/zianstorage` queda unificado entre los mods Zian: cada mod comprueba su propio permiso (`zianmanager.admin`) y un jugador sin permiso ya no ve el comando. Los comodines de LuckPerms (`*`) no conceden los permisos de administración; sin LuckPerms hace falta OP 2. Se recomienda actualizar todos los mods Zian a la vez (con versiones mezcladas, un admin con solo el nodo de LuckPerms puede no entrar). El editor de loot muestra el singular «1 objeto por entrega», y los avisos para administradores (OpAlerts) llegan también a quien tenga `zianmanager.admin` por LuckPerms.

Minecraft 1.21.1 · NeoForge · Java 21. Install the same mod version on client and server. Back up your world before upgrading; replace the old JAR instead of keeping both copies.
