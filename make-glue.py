"""Writes Ragdoll Stuff's loader glue for every game-version group: the network payload, the events and the keys.

The glue differs between versions only in names (ResourceLocation became Identifier in 1.21.11, Fabric API renamed
its events for 26.x, keys got categories of their own in 1.21.9, Forge changed its event bus twice), so it is made from
one template per loader. The 26.2 copies (src/*_mc26_2) are the hand-written originals; run this after changing them.

Usage: python make-glue.py
"""
import pathlib
import re

ROOT = pathlib.Path(__file__).parent / "src"
PKG = "com/frostfleee/ragdollstuff"

# compat: (id class, string key category?, label)
VERSIONS = {
    "mc1_21_0": ("ResourceLocation", True, "1.21 and 1.21.1"),
    "mc1_21_2": ("ResourceLocation", True, "1.21.2 to 1.21.4"),
    "mc1_21_5": ("ResourceLocation", True, "1.21.5 to 1.21.8"),
    "mc1_21_9": ("ResourceLocation", False, "1.21.9 and 1.21.10"),
    "mc1_21_11": ("Identifier", False, "1.21.11"),
    "mc26_1": ("Identifier", False, "26.1"),
}


def ids(text, id_class):
    if id_class == "ResourceLocation":
        text = text.replace("import net.minecraft.resources.Identifier;", "import net.minecraft.resources.ResourceLocation;")
        text = re.sub(r"\bIdentifier\.fromNamespaceAndPath", "ResourceLocation.fromNamespaceAndPath", text)
    return text


def string_keys(text, register_line_pattern):
    """Keys in a category named by a translation key (before 1.21.9) instead of a KeyMapping.Category."""
    text = re.sub(r"\t\tKeyMapping\.Category category = [^\n]*\n", "\t\tString category = \"key.categories.ragdollstuff\";\n", text)
    return text


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    print("wrote", path.relative_to(ROOT.parent))


def fabric():
    source = (ROOT / "fabric_mc26_2/java" / PKG / "fabric/FabricGlue.java").read_text(encoding="utf-8")
    for compat, (id_class, string_category, label) in VERSIONS.items():
        text = source.replace("for Minecraft 26.2 and later", "for Minecraft " + label)
        text = ids(text, id_class)
        if compat.startswith("mc1_21"):
            # Fabric API before 26.x: the play payloads were S2C/C2S, levels were worlds, key mappings key bindings.
            text = text.replace("PayloadTypeRegistry.clientboundPlay()", "PayloadTypeRegistry.playS2C()")
            text = text.replace("PayloadTypeRegistry.serverboundPlay()", "PayloadTypeRegistry.playC2S()")
            text = text.replace("ServerTickEvents.END_LEVEL_TICK", "ServerTickEvents.END_WORLD_TICK")
            text = text.replace("import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;", "import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;")
            text = text.replace("ServerLevelEvents.UNLOAD", "ServerWorldEvents.UNLOAD")
            text = text.replace("import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;", "import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;")
            text = text.replace("KeyMappingHelper.registerKeyMapping(", "KeyBindingHelper.registerKeyBinding(")
        if string_category:
            text = string_keys(text, None)
        write(ROOT / f"fabric_{compat}/java" / PKG / "fabric/FabricGlue.java", text)


def neoforge():
    source = (ROOT / "neoforge_mc26_2/java" / PKG / "neoforge/NeoForgeGlue.java").read_text(encoding="utf-8")
    for compat, (id_class, string_category, label) in VERSIONS.items():
        text = source.replace("for Minecraft 26.1 and later", "for Minecraft " + label)
        text = ids(text, id_class)
        if compat.startswith("mc1_21"):
            # NeoForge 21.x: the damage after armor was the "new" damage.
            text = text.replace("event.getInflictedDamage()", "event.getNewDamage()")
        if compat in ("mc1_21_0", "mc1_21_2", "mc1_21_5"):
            # NeoForge 21.1 to 21.6: one handler for both directions; the side is told by who sent it.
            text = re.sub(
                r"playBidirectional\(Payload\.TYPE, Payload\.CODEC,\n\t+\(payload, context\) -> \{\n(.*?)\n\t+\},\n\t+\(payload, context\) -> StuffClient\.onMessage\(payload\.data\(\)\)\)\);",
                "playBidirectional(Payload.TYPE, Payload.CODEC,\n\t\t\t\t(payload, context) -> {\n\t\t\t\t\tif (context.player() instanceof ServerPlayer player) {\n\t\t\t\t\t\tRagdollStuff.onMessage(player, payload.data());\n\t\t\t\t\t} else {\n\t\t\t\t\t\tStuffClient.onMessage(payload.data());\n\t\t\t\t\t}\n\t\t\t\t}));",
                text, flags=re.S)
        if string_category:
            text = string_keys(text, None)
            text = text.replace("\t\t\tevent.registerCategory(category);\n", "")
        if compat == "mc1_21_5":
            # One jar runs on NeoForge 21.6 to 21.8: from 21.7 the one handler only gets what clients send, and the
            # client's handler comes from an event that 21.5 and 21.6 do not have, so it is looked up by name.
            assert "\tstatic void client(IEventBus modBus) {\n" in text
            text = text.replace("\tstatic void client(IEventBus modBus) {\n", CLIENT_HANDLER_EVENT, 1)
        write(ROOT / f"neoforge_{compat}/java" / PKG / "neoforge/NeoForgeGlue.java", text)


CLIENT_HANDLER_EVENT = """\tstatic void client(IEventBus modBus) {
		try {
			@SuppressWarnings("unchecked")
			Class<net.neoforged.bus.api.Event> event = (Class<net.neoforged.bus.api.Event>) Class.forName("net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent");
			java.lang.reflect.Method register = event.getMethod("register", CustomPacketPayload.Type.class, net.neoforged.neoforge.network.handling.IPayloadHandler.class);
			net.neoforged.neoforge.network.handling.IPayloadHandler<Payload> handler = (payload, context) -> StuffClient.onMessage(payload.data());
			modBus.addListener(event, e -> {
				try {
					register.invoke(e, Payload.TYPE, handler);
				} catch (ReflectiveOperationException failed) {
					throw new IllegalStateException("Could not register Ragdoll Stuff's client network handler", failed);
				}
			});
		} catch (ReflectiveOperationException absent) {
			// NeoForge 21.5 and 21.6: the one handler registered in common() gets both directions.
		}
"""


FORGE_BUS = {
    # (compat, bus): label
    ("mc1_21_0", "6"): "1.21 and 1.21.1 (Forge 51 and 52)",
    ("mc1_21_2", "6"): "1.21.3 and 1.21.4 (Forge 53 and 54)",
    ("mc1_21_5", "6"): "1.21.5 (Forge 55)",
    ("mc1_21_5", "7class"): "1.21.6 to 1.21.8 (Forge 56 to 58)",
    ("mc1_21_9", "7"): "1.21.9 and 1.21.10 (Forge 59 and 60)",
    ("mc1_21_11", "7"): "1.21.11 (Forge 61)",
    ("mc26_1", "7"): "26.1 (Forge 62 to 64)",
    ("mc26_2", "7"): "26.2 and later (Forge 65 and later)",
}


def forge():
    source = (ROOT / "forge_mc26_2_bus7/java" / PKG / "forge/ForgeGlue.java").read_text(encoding="utf-8")
    for (compat, bus), label in FORGE_BUS.items():
        id_class, string_category, _ = VERSIONS.get(compat, ("Identifier", False, ""))
        text = source.replace("for Minecraft 26.1 and later (Forge 62 and later)", "for Minecraft " + label)
        text = ids(text, id_class)
        if bus == "7class":
            # Forge 56 to 58: the new event bus, but events are classes, and the key event is on the mod's bus group.
            text = text.replace("TickEvent.LevelTickEvent.Post.BUS.addListener(event -> {\n\t\t\tif (event.level() instanceof ServerLevel level) {",
                                "TickEvent.LevelTickEvent.Post.BUS.addListener(event -> {\n\t\t\tif (event.level instanceof ServerLevel level) {")
            text = text.replace("RegisterKeyMappingsEvent.BUS.addListener(event -> {", "RegisterKeyMappingsEvent.getBus(context.getModBusGroup()).addListener(event -> {")
        elif bus == "6":
            # Forge 51 to 55: the old event bus, with listeners typed by their event.
            text = text.replace("import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;",
                                "import net.minecraftforge.common.MinecraftForge;\nimport net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;")
            text = text.replace("LivingDeathEvent.BUS.addListener(event -> {", "MinecraftForge.EVENT_BUS.addListener((LivingDeathEvent event) -> {")
            text = text.replace("LivingDamageEvent.BUS.addListener(event -> {", "MinecraftForge.EVENT_BUS.addListener((LivingDamageEvent event) -> {")
            text = text.replace("\t\t\treturn false;\n\t\t});", "\t\t});")
            text = text.replace("TickEvent.LevelTickEvent.Post.BUS.addListener(event -> {\n\t\t\tif (event.level() instanceof ServerLevel level) {",
                                "MinecraftForge.EVENT_BUS.addListener((TickEvent.LevelTickEvent event) -> {\n\t\t\tif (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {")
            text = text.replace("PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> {", "MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {")
            text = text.replace("LevelEvent.Unload.BUS.addListener(event -> {", "MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {")
            text = text.replace("ServerStoppedEvent.BUS.addListener(event -> RagdollStuff.onServerStop());", "MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> RagdollStuff.onServerStop());")
            text = text.replace("RegisterKeyMappingsEvent.BUS.addListener(event -> {", "context.getModEventBus().addListener((RegisterKeyMappingsEvent event) -> {")
            text = text.replace("ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(event -> StuffClient.onJoin());", "MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> StuffClient.onJoin());")
            text = text.replace("ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> StuffClient.onLeave());", "MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> StuffClient.onLeave());")
            text = text.replace("TickEvent.ClientTickEvent.Post.BUS.addListener(event -> StuffClient.onTick(Minecraft.getInstance()));",
                                "MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {\n\t\t\tif (event.phase == TickEvent.Phase.END) {\n\t\t\t\tStuffClient.onTick(Minecraft.getInstance());\n\t\t\t}\n\t\t});")
            if compat == "mc1_21_0":
                # Forge 51 (Minecraft 1.21) has the config screen extension point on ModLoadingContext only.
                text = text.replace("\t\tcontext.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,",
                                    "\t\tnet.minecraftforge.fml.ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,")
        if string_category:
            text = string_keys(text, None)
        if (compat, bus) == ("mc26_2", "7"):
            continue
        write(ROOT / f"forge_{compat}_bus{bus}/java" / PKG / "forge/ForgeGlue.java", text)


if __name__ == "__main__":
    fabric()
    neoforge()
    forge()
