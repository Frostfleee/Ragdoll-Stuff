# Testing Ragdoll Stuff

The self-test (`./selftest-all.sh`) runs on every loader and game version, in a single player world (the server and the client in one game), with Ragdoll Deaths installed too (its release jar, put in the test game's mods folder): the death bodies need it. It checks that:
- a dead zombie becomes a server body that the client draws where the server says, and that the body falls;
- a cow hit by an explosion turns into a ragdoll, is drawn as one, and gets back up with its AI;
- the ragdoll key makes the player go ragdoll, with the view behind them, and stand up again; the ragdoll is drawn in one piece (no part more than 1.2 blocks from its torso), and the view stays steady while the player looks a little up (their pose never changes and the camera never jumps in or out by a block in one tick);
- a dead zombie's sword rides its body and is let go where it lies;
- a body is held and carried along;
- a mob switched off, and all mobs switched off, are not knocked limp; corpses follow only Ragdoll Deaths' settings: a pig Ragdoll Stuff switched off still gets one when killed, a zombie Ragdoll Deaths leaves out gets none, and on a corpse the guide follows Ragdoll Deaths' switch, not Ragdoll Stuff's;
- the dead zombie's drawn parts meet at their joints (widest gap under 0.08 blocks once it lies still: no gap at the waist); the same with Ragdoll Deaths' Knees and Elbows on (the corpse has knees on the server), and with the server's Knees and Elbows off while the player's is on (whole limbs); a killed skeleton comes apart.

Three more runs (26.x Fabric, 1.21.x NeoForge, 1.21.x Forge, labelled `-alone`) have Ragdoll Stuff without Ragdoll Deaths, as a player may have it: a killed zombie must die the game's own way, and the cow, the R key, the one-piece body and the steady view are checked the same.

The release check also runs a dedicated server (Fabric 26.2-26.3) twice, without Ragdoll Deaths and with it: a zombie's body falls, an explosion beside it throws it, and a killed zombie becomes a body only with Ragdoll Deaths installed.

It does not look at the pictures and tries a dedicated server only on Fabric: the points below are checked by hand.

## 1. New in 1.0.0

**Dedicated server** (Fabric, NeoForge and Forge, each with two players who have the mod, and one who does not try to join)
- [ ] The player without the mod is refused at joining (the server has the `ragdollstuff:player_corpse` entity), with a message saying the mod is missing
- [ ] Kill a zombie: both modded players see one body falling the same way, at the same place
- [ ] The modded players press R: each goes ragdoll, falls, and gets up with R again once settled; the others see the body, not a standing player
- [ ] Ragdoll Stuff alone (no Ragdoll Deaths), single player: jump off a 10-block drop and press R, then look up and down while you lie there: your body is in one piece (not spread apart in a stiff T-pose), and the view behind you does not zoom in and out
- [ ] `config/ragdollstuff.json` on the server: set `"allMobs": false`, restart: no mob is knocked limp, players still go ragdoll; with Ragdoll Deaths, killed mobs still get corpses (those follow its settings)
- [ ] Without Ragdoll Deaths on the server (NeoForge and Forge too): a killed zombie dies the vanilla way for everyone; a creeper next to a cow still turns it into a ragdoll. With Ragdoll Deaths added to the server: killed zombies become bodies again
- [ ] TNT and a wind charge next to bodies lying on the server: every player sees them thrown the same way; a piston pushes a body, a soul sand bubble column lifts one
- [ ] A zombie wearing an elytra killed against a wall: its wings stay out of the wall and the ground, for every player

**Living ragdolls**
- [ ] An iron golem hits a villager without killing it: it turns into a ragdoll, is thrown, lies still, then gets up and walks on
- [ ] TNT next to a few cows: they are thrown and turn into ragdolls; they get up once they lie still
- [ ] A zombie falls ten blocks and lives: it turns into a ragdoll, then gets up
- [ ] Jump off a 30-block cliff, press R in the air: you tumble down, take the fall damage when you land, and can get up with R

**Bodies**
- [ ] Walk into a body: it is pushed along
- [ ] Look at a body within reach: a thin white outline, one HUD pixel wide, follows its exact shape (every part, the villager's robe and arms included, nothing filled in, no hat brim on a villager without a hat), with two key caps right of the crosshair, "LMB Hold" and "RMB Push"; at GUI scale 1, 2, 3 and 4 the key caps and the line keep their size on the HUD
- [ ] Hold the left mouse button on it: it hangs in front of you as you walk and turn, and no block behind it breaks; let go: it drops
- [ ] Press the right mouse button on it: it is shoved the way you look, and nothing behind it is used or placed
- [ ] **Body Interactions.** The self-test (section 7) holds a body from about 9.4 blocks with a reach of 12 and checks on the server that it is held there, that the scroll wheel's new distance reaches the server, that the guide shows 4 controls while holding and none with Body Interactions Guide off, and that the right mouse button while holding lets go, shoves the body on and swings the arm on the server. By hand:
- [ ] Holding a body, the guide shows four rows (LMB Hold lit, RMB Push, SCRL ↑ Closer, SCRL ↓ Further); scroll up and down: the body comes in to 1 block and goes out to your reach, the hotbar slot never changes, and a second player sees the body move the same way
- [ ] `/attribute @s minecraft:entity_interaction_range base set 10` (on 1.21 and 1.21.1 `minecraft:player.entity_interaction_range`) on a dedicated server: a body 9 blocks away is outlined and held at that distance by you, and seen held there by a second player
- [ ] Holding a body, press F5 (both third person views) and turn fast: the outline stays on it the whole time
- [ ] Holding a body, press the right mouse button: it is let go and shoved, and a second player sees your arm swing
- [ ] Body Interactions Guide off (in your own settings): no key caps; Body Interactions off on the server: nobody can hold or push
- [ ] Body Interactions Outline off (in your own settings): no outline on a living body you look at or hold
- [ ] A `config/ragdollstuff.json` with `"handleBodies": false` from a test build: Body Interactions comes up off and the file is saved with `"bodyInteractions": false`
- [ ] A second player looks at the body the first one holds: red outline, "Already being held!", and their left and right clicks do nothing to it
- [ ] Out of reach, behind a block, or your own ragdoll: no outline, no text
- [ ] A zombie holding a sword killed by a fall: the sword falls with the body and lands next to it
- [ ] A body in water floats and drifts; one in lava sinks slowly
- [ ] Ragdoll Deaths' Body Lifetime at 1 s: corpses go after a second; its Max Active Ragdolls at 4 with ten kills: at most four corpses
- [ ] Ragdoll Deaths' Knees and Elbows on, a zombie killed with a sword: its legs bend at the knees, and the legs meet the torso (no gap at the waist); off again: whole legs, also no gap
- [ ] A skeleton killed with a sword: it falls whole and comes apart where it lands; with a Knockback II sword it shatters at once
- [ ] Ragdoll Deaths' Always Vanilla Death for zombies: a killed zombie dies the vanilla way; Ragdoll Stuff's own zombie switch off: zombies are not knocked limp, but a killed one still gets a corpse
- [ ] On a dedicated server, Ragdoll Deaths' `config/ragdolldeaths.json` (made the first time) with `bodyLifetimeTicks` 40: corpses go after two seconds
- [ ] Ragdoll Deaths 1.2.2-beta next to this: the game refuses to start, naming Ragdoll Deaths 1.2.2 as needed

**Settings screen**
- [ ] Every setting has a name and tooltip in all 25 languages; `disabledMobs` in the file takes ids separated by commas (a bare name means minecraft:), starts with minecraft:sulfur_cube, and a mob in it never goes limp
- [ ] With Ragdoll Deaths too: Blood and Stuck Arrows show on the server's bodies, and every death has one body, not two

## 2. New in 1.0.1

Ragdoll Deaths' Dismemberment. The self-test turns it on, kills a zombie (step 872) and needs its corpse to lose five parts on the server and this player to hear which (`dismemberment cuts off heads and limbs`). It does not look at the body:

- [ ] With Ragdoll Deaths 1.2.3 on both sides and its Dismemberment on, kill a zombie and a cow: the head, arms and legs come off the corpse and lie loose; a second player sees the same parts in the same places
- [ ] The corpse's limbs that came off flop and come to rest within a second; none spins, whips at its knee or elbow, or rolls away
- [ ] Two players, Dismemberment on, a zombie's and a skeleton's corpse: one carries the torso far away, the other can still hold, carry and push every part left; both can hold a part of the same corpse at once; a part someone else holds is outlined red, the others white. The self-test does it with one player (`loose parts each a thing of their own`)
- [ ] Only the part looked at or held is outlined, and each part goes in its own puff at the end, for both players
- [ ] With Blood on too: blood sprays from each cut when it dies (a player with Blood off sees none)
- [ ] On a dedicated server, `"dismemberment": true` in its `config/ragdolldeaths.json`: corpses lose their limbs for every player, whatever each player's own Dismemberment says
- [ ] Blood on, Ragdoll Deaths 1.2.3 on both sides: a cow corpse's legs each show their own blood, not the same splotches on every leg
- [ ] Go limp (R) in a soul sand bubble column one block wide, as a player, and make a zombie go limp in one: each body rises with the bubbles

Fabric API inside the jars (from the library, made for each game version). The Quilt runs of the self-test have no Fabric API or Mod Menu, on the newest and the oldest version of each group (`EDGES=1 ./selftest-all.sh quilt edge`). On 1.21 and 1.21.1, Fabric and Quilt take hits with `LivingHurtMixin` (Fabric API for 1.21 has no `AFTER_DAMAGE`); the self-test's limp cow and player need it.

- [ ] Each Fabric and each Quilt jar alone in a fresh `mods` folder (with Ragdoll Deaths), no Fabric API, on a server and on a player: the game starts, the settings show their names, not keys, and R makes you go limp
- [ ] Fabric and Quilt on Minecraft 1.21 (not 1.21.1): the game starts, and a hard hit makes a zombie go limp
- [ ] With the newest Fabric API for that game version next to it: the same

Corpses hit hard (`PhysicsWorld.projectSwing`). The library's `BlastSettleTest` throws 600 lying zombies, cows and skeletons each with a blast: no zombie or cow may end with a limb folded past its stop. The self-test fails when one body keeps shaking, or on more than eight jolts in a game (limbs of one body jolting in one tick, as on landing, count once), and its result says how many there were. By hand:

- [ ] Blow up lying zombies, skeletons and cows with TNT, ten or more at a time, several times: every body goes still within a few seconds, no leg stays folded through its body, and none jumps or climbs a wall as a leg swings back out (a whole skeleton balanced on its head may still swing a leg now and then)

## 3. Player corpses, burning corpses (1.0.1)

Lootable player corpses. The self-test kills the player with keepInventory off and needs: no items dropped, the corpse holding every slot, drawn as a stand-in in the player's skin while they are dead (seen in at least 4 samples), the loot screen opening on Loot with the corpse's model drawn (300 pixels or more), shift-click taking the apples and putting them back. Burning corpses: the player dies burning, the corpse must still burn past the player's fire time, on the server and as drawn, and water must put it out for this client too. By hand:

- [ ] Die with a full inventory, respawn, walk back and press E at your corpse: every item is in its slot, the armor shows on it, and taking items works with the mouse and shift-click
- [ ] A second player cannot loot it; with `lootOthersCorpses` on they can
- [ ] Leave the area so its chunk unloads and come back: the corpse is there with its items; after 5 minutes its items drop
- [ ] Die burning in lava's edge: your corpse keeps burning while you watch; push it into water: the flames go out for both players
- [ ] Hold and push a skeleton's bone or a cut limb (Dismemberment on): no other part moves
- [ ] On 1.21.1 and 1.21.8 (no mannequin there: the corpse is Ragdoll Stuff's own stand-in player): the corpse lies in your skin with your skin layers and armor, shows no name above it, and the loot screen's panel, slots and model look like the game's own; on Forge 1.21.9 and 26.3: dying and looting work as on Fabric

## 4. Corpses saved with the world, Carry Others' Corpses, Fishable Corpses (1.0.1)

The self-test's corpse (steps 1026 to 1060) is taken away as if its owner left the game, and must come back where it lay with its items and the time it had (`away with its owner`). It is saved to `data/ragdollstuff_corpses.dat` in the world's folder, all corpses are forgotten and read back from the file, and it must come back with its items, name, skin layers and helmet (`saved with the world`). With `carryOthersCorpses` off, the server must refuse another player's hold and allow its owner's, and this client must be told within a second (`carry others' corpses`). Then a killed zombie's corpse is hooked by a fishing hook coming down on it and reeled in: it must be caught, cost the rod 5, and come at least a block nearer (`fishing reels corpses in`). It does not close the world, play with two players, or cast a rod by hand:

- [ ] Die with items, close the world (or stop the server) and open it again: your corpse is there, with its items and skin; its 5 minutes went on from where they were
- [ ] On a server, die and leave: the corpse is gone for others; come back: it is where it lay, and its time did not run out while you were away. Stop the server while you are away: it comes back when you next join
- [ ] `carryOthersCorpses` off on a server: a second player sees no Hold on your corpse and clicking it does nothing; you can still hold it; turning it back on works without rejoining
- [ ] Cast a fishing rod at a zombie's corpse and at a player's corpse: the bobber sticks to the part it hit and moves with it; reeling in pulls the corpse toward you, and the rod loses durability; with `fishableCorpses` off the bobber passes through
- [ ] Die with items and Dismemberment on, carry an arm of your corpse away, reopen the world: the corpse is there in the same parts, where they lay, and the items are in it
- [ ] The settings' Player Corpses section shows the 4 switches with their tooltips, in your language

## 5. New in 1.0.2

- [ ] Fight Through Bodies off in Ragdoll Stuff's settings: a click on a limp mob in a fight holds it; on: it does not
- [ ] In a crowd of mobs on a server: hit one mob after another with a sword, then an axe: no swing picks up a body, and a shield goes up with a body in front of you. Stop for about a second: the body looked at is outlined and can be held

- [ ] A ghast killed high over the Nether, with the corpses the server runs: it hangs a moment, sinks and sways from side to side, then drops, the same for every player
- [ ] On NeoForge 1.21.1 with Sable: join a server; the game gets in, and limp bodies and corpses stay when Sable's contraptions are about

3D Skin Layers and Sodium. Ragdoll Deaths' `LAYERS=1 SODIUM=1 ./selftest-all.sh fabric 26.2-26.3` checks the shared drawing code with both mods; it does not look at corpses run by a server:

- [ ] With 3D Skin Layers and Sodium, and Ragdoll Deaths' Knees and Elbows on: a dead player's corpse has its raised skin layer bending with each arm and leg, for the player who died and for another player
- [ ] With Sodium and Blood on: a villager, a pillager and a cow hit a few times and killed keep their own skin, with the blood where they were hit

Minecraft 1.20 to 1.20.6. `jartest/jartest.sh` of Frostfleee Library Modules installs a loader as a player does, puts only the finished jars in its `mods` folder and runs the self-test on each game version. It does not look at the pictures, and it does not use other mods:

- [ ] A dedicated server for 1.20.1 on Forge and on Fabric with two players: a hard hit makes a zombie go limp for both, and one player sees the other hold its body
- [ ] The same server with Ragdoll Deaths: a player's corpse keeps their items, and they can be taken out

Ragdoll Settings with both mods installed (Ragdoll Stuff's self-test opens it with Ragdoll Deaths and alone, counts its sections and clicks both choices of a mob):

- [ ] It opens from either mod's *Config*, titled *Ragdoll Settings*, with 14 sections under Basics, Bodies, Living, Looks, World and Controls
- [ ] Body Interactions, its Guide and Fight Through Bodies are there once; after *Done*, `ragdolldeaths.json` and `ragdollstuff.json` both have the new value
- [ ] Each mob in Vanilla Options has a Death choice and an Alive choice; each is kept after a restart, in `excludedEntities` and `disabledMobs`
- [ ] *Reset to Defaults* then *Done* resets both files
- [ ] With only one of the mods, the same screen has that mod's sections alone: 12 for Ragdoll Deaths, 4 for Ragdoll Stuff
- [ ] In a small window the sections down the side scroll with the wheel and with their own scrollbar, and keep their size

The settings screen, the one Ragdoll Deaths 1.2.4 has (its TESTING.md, section 24, lists what to try):

- [ ] *Mods → Ragdoll Stuff → Configure* on 1.20.1, 1.21.1 and 26.x: sections down the side, each setting's text under its name, nothing cut off
- [ ] Search `corpse`: the Player Corpses switches show; change one, the arrow beside its name puts it back; *Done* saves, and it is kept after a restart
- [ ] On a server with Ragdoll Deaths too, `arrowSync` and `arrowsNailBodies` in the server's `ragdolldeaths.json`: both players see arrows and nailed corpses by the server's values, whatever their own settings say
- [ ] Vanilla Options shows a card for every mob and none for player corpses, playing its idle animation and looking at the mouse; the sulfur cube starts at *Never* where the game has it; pick *Never* for a zombie and it never goes limp

## Reporting

One line per problem: loader, game version, what you did, what you saw.
