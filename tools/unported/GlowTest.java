package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: glowing particles of CoFH Core around the player while it's teleported far away and back ("glow", with the library cofh). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class GlowTest {
    static int t = -1; static boolean made;
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (e.phase != TickEvent.Phase.START || !ShiftTest.KIND.equals("glow")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(3); mc.createWorldOpenFlows().createFreshLevel("g" + System.currentTimeMillis(), new LevelSettings("g", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null || p.isDeadOrDying()) return; t++;
        try {
            if (t > 40 && t < 700) { var m = Class.forName("cofh.core.common.TransientLightManager").getMethod("addLight", BlockPos.class, int.class); for (int i = -8; i < 9; i += 2) for (int k = -8; k < 9; k += 4) m.invoke(null, p.blockPosition().offset(i, 1, k), 12); }
            if (t > 60 && t < 700 && t % 40 == 0) { int x = t / 40 % 2 == 0 ? 6000 : 0; mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().overworld().players().get(0).teleportTo(x + 0.5, -60, 0.5)); }
            if (t == 740) { FightTest.check(Glow.saved > 0, "forgot lights in land that's gone " + Glow.saved + " times, and the game still runs"); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); }
        } catch (Exception x) { FightTest.check(false, "" + x); ShiftTest.done(); }
    }
}
