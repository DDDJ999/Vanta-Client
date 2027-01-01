package dev.vanta;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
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

/** Developer test: what happens to an order: delivered, or said where it is ("order"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class OrderTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Container box() { return (Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    static int bag(Item i) { return Minecraft.getInstance().player.getInventory().countItem(i); }
    static void set(ItemStack full, ItemStack... s) { run(() -> { box().clearContent(); if (full != null) for (int i = 0; i < 27; i++) box().setItem(i, full.copy()); var v = l().players().get(0).getInventory(); v.clearContent(); for (int i = 0; i < s.length; i++) v.setItem(i, s[i]); }); Craft.forget(); }
    static ItemStack is(Item i, int n) { return new ItemStack(i, n); }
    static void next() { phase++; at = 0; }
    static boolean over() { return at > 100 && !Shift.on || at > 2500; }
    static String said() { return RunLog.recent.stream().limit(6).map(RunLog.Line::text).toList().toString(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("order")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("d" + System.currentTimeMillis(), new LevelSettings("d", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' order " + Craft.line(p));
        try { switch (phase) {
            case 0 -> { if (at == 60) run(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(-3, 0, 0), Blocks.CRAFTING_TABLE.defaultBlockState()); });
                if (at == 100) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.MELT)) Fighter.put(c, false); next(); } }
            case 1 -> { // sticks are also something it likes to carry
                if (at == 5) set(null, is(Items.OAK_PLANKS, 1), is(Items.BIRCH_PLANKS, 1), is(Items.IRON_SWORD, 1), is(Items.COOKED_BEEF, 16)); if (at == 40) { Craft.order(Items.STICK, 4); Shift.startCraft(); }
                if (over()) { check(box().countItem(Items.STICK) == 4 && bag(Items.STICK) == 0, "LIVE-03 LIVE-04 4 sticks from two sorts of planks, in the chest after " + at + ": " + box().countItem(Items.STICK) + " there, " + bag(Items.STICK) + " in the bag"); check(said().contains("in your chests"), "and it says so: " + said()); next(); } }
            case 2 -> { // no room, and no pickaxe either
                if (at == 5) set(is(Items.COBBLESTONE, 64), is(Items.OAK_PLANKS, 2), is(Items.IRON_SWORD, 1), is(Items.COOKED_BEEF, 16)); if (at == 40) { Craft.order(Items.STICK, 4); Shift.startCraft(); }
                if (over()) { check(bag(Items.STICK) == 4 && bag(Items.STONE_PICKAXE) == 0, "LIVE-05 full chest: all 4 sticks still there, no pickaxe made of them: " + bag(Items.STICK) + ", " + bag(Items.STONE_PICKAXE)); check(said().contains("Still in my bag"), "and it says so: " + said()); next(); } }
            case 3 -> { // what's carried in and taken out again doesn't count
                if (at == 5) set(null, is(Items.SAND, 3), is(Items.COAL, 3), is(Items.FURNACE, 1), is(Items.IRON_SWORD, 1), is(Items.COOKED_BEEF, 16)); if (at == 40) { Craft.order(Items.GLASS, 3); Shift.startCraft(); }
                if (over()) { check(box().countItem(Items.GLASS) == 3, "LIVE-07 3 glass in the chest: " + box().countItem(Items.GLASS) + ", " + said()); check(RunLog.haul.getOrDefault(Items.SAND, 0) == 0 && RunLog.haul.getOrDefault(Items.FURNACE, 0) == 0 && RunLog.haul.getOrDefault(Items.GLASS, 0) == 3, "and only the glass counts as brought in: " + RunLog.haul); next(); } }
            case 4 -> { // an ordered tool while it has none
                if (at == 5) set(null, is(Items.OAK_PLANKS, 5), is(Items.IRON_SWORD, 1), is(Items.COOKED_BEEF, 16)); if (at == 40) { Craft.order(Items.WOODEN_PICKAXE, 1); Shift.startCraft(); }
                if (over()) { check(bag(Items.WOODEN_PICKAXE) + box().countItem(Items.WOODEN_PICKAXE) == 1 && said().contains(bag(Items.WOODEN_PICKAXE) == 1 ? "keeping" : "in your chests"), "an ordered pickaxe, and it says where: " + said()); 
                    check(!Cmds.has("trashcan") && Files.readString(RunLog.file()).contains("This server has no /trashcan"), "LIVE-06 doesn't try a command the server hasn't got"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; } }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
