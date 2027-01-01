package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: home chests that can't be walked to. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class WallTest {
    static int t = -1, phase, mark, trips; static boolean made; static BlockPos o;
    static Container box(ServerLevel l, int x, int z) { return (Container) l.getChunkAt(o.offset(x, 0, z)).getBlockEntity(o.offset(x, 0, z)); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("wall")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("w" + System.currentTimeMillis(), new LevelSettings("w", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "'");
        if (t == 40) { Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.SMITH, false); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.JUNK, false);
            srv.execute(() -> { o = l.players().get(0).blockPosition(); var q = l.players().get(0); FightTest.outfit(q);
                // one sealed in completely, one in a closed cell with room to stand
                for (int x = 5; x <= 7; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 1; z++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.BEDROCK.defaultBlockState()); l.setBlockAndUpdate(o.offset(6, 0, 0), Blocks.BARREL.defaultBlockState());
                for (int x = -8; x <= -4; x++) for (int y = 0; y <= 3; y++) for (int z = -1; z <= 1; z++) l.setBlockAndUpdate(o.offset(x, y, z), (x > -8 && x < -4 && z == 0 && y < 3 ? Blocks.AIR : Blocks.BEDROCK).defaultBlockState()); l.setBlockAndUpdate(o.offset(-7, 0, 0), Blocks.BARREL.defaultBlockState());
                for (int i = 0; i < 40; i++) l.setBlockAndUpdate(o.offset(80 + i * 3, -1, i % 3 * 3), Blocks.COAL_ORE.defaultBlockState()); }); }
        if (t == 90) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(6, 0, 0), Direction.WEST, o.offset(4, 0, 0)).write(), new Home.Chest(o.offset(-7, 0, 0), Direction.EAST, o.offset(-6, 0, 0)).write())); }
        if (t < 120) return;
        if (phase < 4) { // four trips
            if (s >= 0 && mark == 0) { mark = t; s = 0; srv.execute(() -> l.players().get(0).teleportTo(o.getX() + 80.5, o.getY(), o.getZ() + .5)); }
            if (s == 40 && !Shift.on) Shift.start();
            if (s == 80) { srv.execute(() -> l.players().get(0).getInventory().add(new ItemStack(Items.DIAMOND, 10))); trips = Shift.trips; }
            if (s == 100) Shift.comeHome();
            if (s > 160 && Shift.state == Shift.State.WORK && Shift.trips > trips || s > 3500) { int d = box(l, -7, 0).countItem(Items.DIAMOND); ShiftTest.log("trip " + phase + " took " + (s - 100) + " ticks, diamonds in the cell " + d); FightTest.check(s < 3500 && d == 10 * (phase + 1) && (phase < 2 || s - 100 < 800), "trip " + (phase + 1)); phase++; mark = 0; }
        } else { FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); }
    }
}
