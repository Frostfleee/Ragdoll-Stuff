# Ragdoll Stuff

Server-side ragdoll physics that every player sees the same.

- **Death bodies.** Dead mobs and players fall as real physics bodies, thrown by the blow that killed them. The server runs them, so every player sees the same body fall the same way. They need **Ragdoll Deaths** 1.2.2 or newer installed alongside Ragdoll Stuff on the server (in single player, in your game), and they follow **only Ragdoll Deaths' settings**: whether a mob gets one, how hard the blow throws it, how long it lies, knees and elbows, skeletons coming apart, fall reflexes and so on. Ragdoll Stuff's own settings are for the living ragdolls. Without Ragdoll Deaths, deaths stay the game's own, and everything else still works.
- **Living ragdolls.** A huge hit, an explosion or a long fall turns a mob or a player into a ragdoll; once the body settles they get back up.
- **The ragdoll key (R).** Go ragdoll whenever you like (jump off a cliff, then press R), and press it again to get up once your body has settled. Going ragdoll does not save you from fall damage.
- **Body interactions: hold and push bodies.** Look at a body within your reach for mobs (your entity interaction range, so a longer reach from an attribute, a weapon or a mod goes further): a thin white outline shows around it, and right of the crosshair the controls as small key caps, "LMB Hold" and "RMB Push" (Body Interactions Guide, on by default, hides them). Hold the left mouse button to hold it (it hangs in front of you as you walk; let go to drop it); while holding, the scroll wheel brings it closer or sends it further, from one block up to your reach, instead of changing the hotbar slot, and the outline stays on it in first and third person. Press the right one to shove a body, held or not (a held body is let go); your arm swings, and everyone sees it. One player holds a body at a time: a body someone else holds is outlined in red, with "Already being held!". The outline and the text are only on your screen.
- **Bodies are part of the world.** Players and mobs walking into a body push it along, and what a dead mob drops always travels with its body and lands where the body lands. Explosions and wind charges throw bodies that already lie there, pistons push them, bubble columns lift or pull them and currents carry them. Arms and legs never pass through each other, and an elytra's wings stop at the ground and walls.
- **A switch for every mob,** and one for all mobs at once, so you can keep the living ragdolls to players.

Current version: **Ragdoll Stuff v1.0.0**, for Minecraft 1.21 to 1.21.11 and 26.1 to 26.3 on Fabric, Quilt, NeoForge and Forge.

## Installation

Pick the jar for your loader and game version, for example `Ragdoll Stuff v1.0.0 - NeoForge 26.2-26.3.jar`, and put it in your `mods` folder **on the server and on every player's game** (in single player, just yours). For the death bodies, put Ragdoll Deaths (1.2.2 or newer; an older one is refused at start-up) next to it on the server too. On Quilt, add the Quilted Fabric API too; the Fabric jar carries the parts of Fabric API it uses. Add Mod Menu on Fabric or Quilt if you want the settings screen. The ragdoll physics is in Frostfleee Library Modules, which comes inside the jar: there is nothing else to download.

Players without the mod can still join: they see the normal deaths and are never turned into ragdolls.

With **Ragdoll Deaths** installed too, the bodies the server runs are drawn with Ragdoll Deaths' looks (Blood, Stuck Arrows and so on), and there is never a second body for one death.

## Settings

In single player: Mod Menu (Fabric, Quilt) or *Mods → Ragdoll Stuff → Config* (NeoForge, Forge). On a server: `config/ragdollstuff.json`, read when the server starts.

These settings are for the living ragdolls. Death bodies follow Ragdoll Deaths' settings alone: its screen in single player, and on a server its `config/ragdolldeaths.json` (written with the defaults the first time the server starts with both mods), read when the server starts. Body Interactions and its Guide on a dead body follow Ragdoll Deaths' switches too.

| Setting | Default | What it does |
| --- | --- | --- |
| Body Interactions | on | Players can hold bodies (left mouse button), push them (right mouse button) and bring a held body closer or further (scroll wheel). Read from `handleBodies` in a file written before it was renamed. |
| Body Interactions Guide | on | The controls are shown next to the crosshair while looking at a body or holding one. Each player's own setting, from their own `config/ragdollstuff.json`. |
| Ragdoll Key | on | Players can go ragdoll with R. |
| Living Ragdolls | on | Huge hits, explosions and long falls turn mobs and players into ragdolls. |
| Hit Strength | 40% | A hit taking at least this share of a mob's health turns it into a ragdoll. |
| Fall Height | 8 blocks | A survived fall at least this high turns it into a ragdoll. |
| Players | on | Players can go ragdoll. |
| All Mobs | on | Mobs can go ragdoll; off keeps it to players. |
| Each mob | on | A switch per mob (`disabledMobs` in the file). |

## Limitations

- Bodies are drawn only by players who have the mod.
- A body's shape comes from each mob's rig, measured once from its model on Minecraft 26.3 and used on every version. A mob from another mod gets a single box the size of its hitbox.
- Bodies block no one: players and mobs walk through them, pushing them along.

## Building

Build Frostfleee Library Modules first (its `build-all.sh`; the library jars stay in a build folder, as each mod carries the library inside), then `./build-all.sh` here: the jars go to `Desktop/Ragdoll Stuff/Builds/<Loader>/<version>/`. The loader glue (network, events, keys) for every game version is made by `python make-glue.py` from the 26.2 copies. The release gate is `./release-check.sh`.

## License

MIT.
