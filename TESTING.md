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

**Dedicated server** (Fabric, NeoForge and Forge, each with two players who have the mod and one who does not)
- [ ] Kill a zombie: both modded players see one body falling the same way, at the same place; the player without the mod sees the vanilla death and can keep playing
- [ ] The modded players press R: each goes ragdoll, falls, and gets up with R again once settled; the others see the body, not a standing player
- [ ] Ragdoll Stuff alone (no Ragdoll Deaths), single player: jump off a 10-block drop and press R, then look up and down while you lie there: your body is in one piece (not spread apart in a stiff T-pose), and the view behind you does not zoom in and out
- [ ] The player without the mod presses R: nothing happens; a creeper explosion next to them does not turn them into ragdolls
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
- [ ] Every setting has a name and tooltip in all 25 languages; the list of mobs shows each mob's name and switches it
- [ ] With Ragdoll Deaths too: Blood and Stuck Arrows show on the server's bodies, and every death has one body, not two

## Reporting

One line per problem: loader, game version, what you did, what you saw.
