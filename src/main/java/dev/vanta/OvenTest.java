package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test, with Quark: only cobbled deepslate at home, so its own furnace comes out. That has to do. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class OvenTest {
    static int t = -1, phase, at; static boolean made; static BlockPos o;
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static Container box() { return (Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    static int all(Item i) { return box().countItem(i) + Minecraft.getInstance().player.getInventory().countItem(i); }
    static int furnaces() { int n = 0; for (ItemStack s : Minecraft.getInstance().player.getInventory().items) if (Same.same(s.getItem(), Items.FURNACE)) n += s.getCount(); for (int i = 0; i < 27; i++) if (Same.same(box().getItem(i).getItem(), Items.FURNACE)) n += box().getItem(i).getCount(); return n; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("oven")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6); mc.options.pauseOnLostFocus = false; mc.createWorldOpenFlows().createFreshLevel("q" + System.currentTimeMillis(), new LevelSettings("q", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' " + Craft.result);
        if (at == 40 && phase == 0) l().getServer().execute(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(3, 0, 3), Blocks.CRAFTING_TABLE.defaultBlockState()); });
        if (at == 60 && phase == 0) l().getServer().execute(() -> { box().setItem(0, new ItemStack(Items.COBBLED_DEEPSLATE, 64)); box().setItem(1, new ItemStack(Items.COAL, 16)); box().setItem(2, new ItemStack(Items.SAND, 8)); });
        if (at == 100 && phase == 0) { Home.here(p); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.MELT, false); Fighter.put(Fighter.SUGGEST, false); Fighter.put(Fighter.JUNK, false); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o.offset(2, 0, 0)).write())); Craft.order(Items.FURNACE, 2); Shift.startCraft(); }
        if (at > 140 && phase == 0 && !Shift.on || phase == 0 && at > 1600) { FightTest.check(furnaces() == 2 && !Shift.on, "made 2 furnaces with what's there: " + furnaces() + ", '" + Craft.result + "' after " + at); FightTest.check(all(Items.COBBLED_DEEPSLATE) == 48, "used 16 cobbled deepslate, " + all(Items.COBBLED_DEEPSLATE) + " left"); phase = 1; at = 0; }
        if (phase == 1 && at == 40) { Craft.order(Items.GLASS, 8); Shift.startCraft(); }
        if (phase == 1 && at > 100 && (!Shift.on || at > 3400)) { FightTest.check(all(Items.GLASS) == 8, "put one down and smelted 8 glass in it: " + all(Items.GLASS) + ", '" + Craft.result + "' after " + at); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
    }
}
