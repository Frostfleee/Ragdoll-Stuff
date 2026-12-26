<p align="center"><img src="src/main/resources/assets/ragdollstuff/icon.png" width="128" alt="Ragdoll Stuff icon"></p>

<h1 align="center">Ragdoll Stuff</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.20--26.4-62b47a" alt="Minecraft 1.20-26.4">
  <img src="https://img.shields.io/badge/loaders-Fabric%20%7C%20Quilt%20%7C%20NeoForge%20%7C%20Forge-4a7bbf" alt="Fabric, Quilt, NeoForge, Forge">
  <img src="https://img.shields.io/badge/side-client%20%2B%20server-8a8a8a" alt="Client and server">
  <img src="https://img.shields.io/badge/license-MIT-blue" alt="MIT license">
</p>

Big hits, long falls and explosions turn mobs and players into physics ragdolls, and they get back up once the body settles. The server runs the physics, so every player sees the same body fall the same way.

## Requirements

| | |
|---|---|
| Minecraft | Java Edition **1.20 to 1.20.6**, **1.21 to 1.21.11** and **26.1 to 26.4.1** (Quilt up to 26.3; NeoForge from 1.20.1; Forge: every version that has a Forge release) |
| Loader | **Fabric** 0.18.0+, **Quilt** 0.30.1+, **NeoForge** or **Forge** |
| Where | On the server **and** in every player's game; in single player, just yours |
| Required mod | None: on Fabric and Quilt the parts of Fabric API it uses are inside the jar |
| Optional | [**Ragdoll Deaths**](https://github.com/Frostfleee/Ragdoll-Deaths) 1.2.4+, for dead mobs and players to become bodies too; **Mod Menu** on Fabric and Quilt, for the in-game settings screen |
| Java | 17 for 1.20 to 1.20.4, 21 for 1.20.5 to 1.21.11, 25 for 26.x |

## What it does

- **Death bodies.** Dead mobs and players fall as real physics bodies, thrown by the blow that killed them. The server runs them, so every player sees the same body fall the same way. They need **Ragdoll Deaths** 1.2.4 or newer installed alongside Ragdoll Stuff on the server (in single player, in your game), and they follow **only Ragdoll Deaths' settings**: whether a mob gets one, how hard the blow throws it, how long it lies, knees and elbows, dismemberment, skeletons coming apart, fall reflexes and so on. Ragdoll Stuff's own settings are for the living ragdolls. Without Ragdoll Deaths, deaths stay the game's own, and everything else still works.
- **Living ragdolls.** A huge hit, an explosion or a long fall turns a mob or a player into a ragdoll; once the body settles they get back up.
- **The ragdoll key (R).** Go ragdoll whenever you like (jump off a cliff, then press R), and press it again to get up once your body has settled. Going ragdoll does not save you from fall damage. Another key can be picked in the Keybinds section of the settings or in the game's Controls.
- **Body interactions: hold and push bodies.** Look at a body within your reach for mobs (your entity interaction range, so a longer reach from an attribute, a weapon or a mod goes further): a thin white outline shows around it, and right of the crosshair the controls as small key caps, "LMB Hold" and "RMB Push" (Body Interactions Guide, on by default, hides them). Hold the left mouse button to hold it (it hangs in front of you as you walk; let go to drop it); while holding, the scroll wheel brings it closer or sends it further, from one block up to your reach, instead of changing the hotbar slot, and the outline stays on it in first and third person. Press the right one to shove a body, held or not (a held body is let go); your arm swings, and everyone sees it. Parts that came off a body (a skeleton's bones, limbs cut off by Dismemberment) are held, outlined and pushed each on its own. One player holds a body, or such a part, at a time: a body someone else holds is outlined in red, with "Already being held!". The outline and the text are only on your screen.
- **Bodies are part of the world.** Players and mobs walking into a body push it along, and what a dead mob drops always travels with its body and lands where the body lands. Explosions and wind charges throw bodies that already lie there, pistons push them, bubble columns lift or pull them and currents carry them. Arms and legs never pass through each other, and an elytra's wings stop at the ground and walls.
- **A list of mobs that never go ragdoll** (any mod's mobs too; the sulfur cube by default, as minigames use it to hit hard), and a switch for all mobs at once, so you can keep the living ragdolls to players.

Current version: **Ragdoll Stuff v1.0.2**, for Minecraft 1.20 to 1.20.6, 1.21 to 1.21.11 and 26.1 to 26.4.1 on Fabric, NeoForge, Forge and Quilt (Quilt up to 26.3).

## Installation

There are three jars for each loader: 1.20.x, 1.21.x and 26.x. Pick the one for your loader and game version, for example `Ragdoll Stuff v1.0.2 - NeoForge 26.x.jar`, and put it in your `mods` folder **on the server and on every player's game** (in single player, just yours). For the death bodies, put Ragdoll Deaths (1.2.4 or newer; an older one is refused at start-up) next to it on the server too. No Fabric API or Quilted Fabric API is needed: the Fabric and Quilt jars carry the parts of Fabric API they use, made for each game version, and a Fabric API you have anyway is used instead when it is newer. Add Mod Menu on Fabric or Quilt if you want the settings screen. The ragdoll physics is in Frostfleee Library Modules, which comes inside the jar: there is nothing else to download.

Every player needs the mod to join: a player's corpse with items is an entity of its own (`ragdollstuff:player_corpse`).

With **Ragdoll Deaths** installed too, the bodies the server runs are drawn with Ragdoll Deaths' looks (Blood, Stuck Arrows and so on), and there is never a second body for one death.

## Settings

In single player: Mod Menu (Fabric, Quilt) or *Mods → Ragdoll Stuff → Config* (NeoForge, Forge) opens the **Ragdoll Settings** screen. With Ragdoll Deaths installed too, both mods share it, whichever one you open it from: Body Interactions, Body Interactions Guide and Fight Through Bodies are one switch each and set both mods, and each mob in the grid has a Death choice and an Alive choice. On a server: `config/ragdollstuff.json`, read when the server starts.

These settings are for the living ragdolls. Death bodies follow Ragdoll Deaths' settings alone: its screen in single player, and on a server its `config/ragdolldeaths.json` (written with the defaults the first time the server starts with both mods), read when the server starts. Body Interactions and its Guide on a dead body follow Ragdoll Deaths' switches too.

| Setting | Default | What it does |
| --- | --- | --- |
| Body Interactions | on | Players can hold bodies (left mouse button), push them (right mouse button) and bring a held body closer or further (scroll wheel). Read from `handleBodies` in a file written before it was renamed. |
| Body Interactions Guide | on | The controls are shown next to the crosshair while looking at a body or holding one. Each player's own setting, from their own `config/ragdollstuff.json`. |
| Body Interactions Outline | on | A white outline is drawn around the body looked at or held. Each player's own setting, from their own `config/ragdollstuff.json`. |
| Fight Through Bodies | on | While you are fighting, your clicks go through bodies to the mobs behind them. Stop swinging for a moment to hold or push bodies again. For living ragdolls; corpses follow Ragdoll Deaths' setting. Each player's own setting, from their own `config/ragdollstuff.json`. |
| Living Ragdolls | on | Huge hits, explosions and long falls turn mobs and players into ragdolls. |
| Hit Strength | 40% | A hit taking at least this share of a mob's health turns it into a ragdoll. |
| Fall Height | 8 blocks | A survived fall at least this high turns it into a ragdoll. |
| Players | on | Players can go ragdoll. |
| All Mobs | on | Mobs can go ragdoll; off keeps it to players. |
| Vanilla Options | `minecraft:sulfur_cube` | The mobs that never go ragdoll, picked from a grid of every mob (`disabledMobs` in the file, ids separated by commas). A bare name means `minecraft:`. |

Player Corpses, on the screen with Ragdoll Deaths installed (a server has them in its `config/ragdollstuff.json`):

| Setting | Default | What it does |
| --- | --- | --- |
| `lootablePlayerCorpses` | `true` | With Ragdoll Deaths and keepInventory off, a dead player's items stay in their corpse for 5 minutes, looted with Loot Corpse (E). |
| `lootOthersCorpses` | `false` | Players may loot corpses that are not their own. |
| `carryOthersCorpses` | `true` | Players may hold and fish other players' corpses. Off: only a corpse's owner may. |
| `fishableCorpses` | `true` | A fishing rod's hook catches on any corpse and reeling in pulls it to you. |

## Limitations

- Bodies are drawn only by players who have the mod.
- A body's shape comes from each mob's rig, measured once from its model on Minecraft 26.3 and used on every version. A mob from another mod gets a single box the size of its hitbox.
- Bodies block no one: players and mobs walk through them, pushing them along.

## Building

Build Frostfleee Library Modules first (its `build-all.sh`; the library jars stay in a build folder, as each mod carries the library inside), then `./build-all.sh` here: the jars go to `Desktop/Ragdoll Stuff/Builds/<Loader>/<version>/`. The loader glue (network, events, keys) for every game version is made by `python make-glue.py` from the 26.2 copies. The release gate is `./release-check.sh`.

## License

MIT.
