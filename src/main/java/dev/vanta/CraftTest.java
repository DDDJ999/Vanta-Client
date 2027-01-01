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

/** Developer test: the auto crafter from start to finish. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class CraftTest {
    static int t = -1, phase = 0, at = 0; static { if (System.getProperty("vanta.shift", "").equals("craft2")) phase = 1; } static boolean made; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Container box(int n) { return (Container) l().getChunkAt(o.offset(3, 0, n * 2)).getBlockEntity(o.offset(3, 0, n * 2)); }
    static int have(Item i) { int n = Minecraft.getInstance().player.getInventory().countItem(i); for (int k = 0; k < 2; k++) n += box(k).countItem(i); return n; }
    static void bag(ItemStack... s) { run(() -> { var v = l().players().get(0).getInventory(); v.clearContent(); for (int i = 0; i < s.length; i++) v.setItem(i, s[i]); }); }
    static void fill(ItemStack... s) { run(() -> { box(0).clearContent(); box(1).clearContent(); for (int i = 0; i < s.length; i++) box(i % 2).setItem(i, s[i]); }); Craft.forget(); }
    static void next() { phase++; at = 0; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.startsWith("craft")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(12);
            mc.createWorldOpenFlows().createFreshLevel("c" + System.currentTimeMillis(), new LevelSettings("c", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' order " + Craft.line(p) + " eta " + Eta.line() + " at " + p.blockPosition().toShortString() + "\n[AUTOTEST]    " + Storage.debug(p));
        if (o == null && phase == 1) { if (at == 40) run(() -> { BlockPos q = l().players().get(0).blockPosition(); l().setBlockAndUpdate(q.offset(-3, 0, 3), Blocks.BARREL.defaultBlockState()); for (int k = 0; k < 2; k++) l().setBlockAndUpdate(q.offset(3, 0, k * 2), Blocks.CHEST.defaultBlockState()); });
            if (at == 80) { o = p.blockPosition(); Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(3, 0, 2), Direction.WEST, o).write())); at = 0; } return; }
        if (phase == 2 && ShiftTest.KIND.equals("craft2")) { check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; return; }
        try { switch (phase) {
            case 0 -> {
                if (at == 40) { run(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(-3, 0, 3), Blocks.BARREL.defaultBlockState()); for (int k = 0; k < 2; k++) l().setBlockAndUpdate(o.offset(3, 0, k * 2), Blocks.CHEST.defaultBlockState());
                    for (int i = 0; i < 40; i++) { l().setBlockAndUpdate(o.offset(130 + i % 8, 0, i / 8 * 2), Blocks.OAK_LOG.defaultBlockState()); l().setBlockAndUpdate(o.offset(150 + i % 8, -1, i / 8), Blocks.STONE.defaultBlockState()); l().setBlockAndUpdate(o.offset(165 + i % 8, -1, i / 8), Blocks.COAL_ORE.defaultBlockState()); } }); }
                if (at == 80) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(3, 0, 2), Direction.WEST, o).write())); }
                if (at == 100) { fill(new ItemStack(Items.RAW_IRON, 20), new ItemStack(Items.COAL, 5), new ItemStack(Items.OAK_LOG, 12), new ItemStack(Items.COBBLESTONE, 30)); bag(new ItemStack(Items.BREAD, 10)); }
                if (at == 140) { check(Craft.ready(), "read the recipes: " + Craft.recipes); Craft.order(Items.HOPPER, 3); Shift.startCraft(); check(Shift.on && Shift.craft, "started on the order"); }
                if (at == 400) ShiftTest.shot("c_smelt");
                if (at > 200 && !Shift.on || at > 6000) { check(have(Items.HOPPER) == 3, "3 hoppers from raw iron, logs and cobblestone after " + at + " ticks: " + have(Items.HOPPER) + ", " + Craft.result); check(have(Items.IRON_INGOT) + have(Items.RAW_IRON) == 5, "nothing wasted: " + have(Items.IRON_INGOT) + " ingots, " + have(Items.RAW_IRON) + " raw"); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 1 -> { // rubbish that's an ingredient, and a hit in the middle of it
                if (at == 20) { fill(new ItemStack(Items.GRAVEL, 64), new ItemStack(Items.SAND, 64), new ItemStack(Items.WHITE_DYE, 16), new ItemStack(Items.OAK_LOG, 32), new ItemStack(Items.CRAFTING_TABLE)); bag(new ItemStack(Items.BREAD, 10)); run(() -> { var q = l().players().get(0); q.setHealth(20); }); }
                if (at == 60) { Craft.order(Items.WHITE_CONCRETE_POWDER, 64); Craft.order(Items.LADDER, 30); Shift.startCraft(); }
                if (at > 60 && at % 97 == 0 && at < 1000) run(() -> { var q = l().players().get(0); q.hurt(q.damageSources().generic(), 1); });
                if (at > 100 && !Shift.on || at > 4000) { check(have(Items.WHITE_CONCRETE_POWDER) == 64 && have(Items.LADDER) >= 30, "concrete powder and ladders while being hit, after " + at + " ticks: " + have(Items.WHITE_CONCRETE_POWDER) + " and " + have(Items.LADDER) + ", " + Craft.result); int log = have(Items.OAK_LOG), gr = have(Items.GRAVEL), sa = have(Items.SAND); check(gr == 32 && sa == 32 && p.inventoryMenu.getCarried().isEmpty(), "nothing lost: gravel " + gr + " sand " + sa + " logs " + log); check(((Container) l().getChunkAt(o.offset(-3, 0, 3)).getBlockEntity(o.offset(-3, 0, 3))).isEmpty(), "left the barrel that isn't its own alone"); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 2 -> { // out for wood
                if (at == 20) { fill(new ItemStack(Items.COBBLESTONE, 10)); bag(new ItemStack(Items.BREAD, 10), new ItemStack(Items.IRON_AXE)); }
                if (at == 60) { Craft.order(Items.CHEST, 4); Shift.startCraft(); }
                if (at == 1200) ShiftTest.shot("c_wood");
                if (at > 100 && !Shift.on || at > 4000) { check(have(Items.CHEST) == 4, "4 chests with wood it chopped itself after " + at + " ticks: " + have(Items.CHEST) + ", " + Craft.result); check(p.blockPosition().distSqr(o) < 2500, "ended at home"); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 3 -> { // nothing at all: tools from scratch, then the day's work
                if (at == 20) { fill(new ItemStack(Items.BREAD, 20)); bag(new ItemStack(Items.BREAD, 10)); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); Fighter.put(Fighter.CHECKPOINT, "minecraft:overworld " + (o.getX() + 128) + " " + o.getY() + " " + (o.getZ() + 4)); }
                if (at == 60) { Shift.start(); check(Shift.on, "starts without any tool"); }
                if (at > 100 && Dig.mined > 0 && !Shift.craft && p.getInventory().countItem(Items.COAL) >= 5 || at > 12000 || at > 100 && !Shift.on) { check(p.getInventory().items.stream().anyMatch(s -> s.is(net.minecraft.tags.ItemTags.PICKAXES)), "made itself a pickaxe from nothing after " + at + " ticks"); check(Shift.on && p.getInventory().countItem(Items.COAL) >= 5, "and went to work: " + p.getInventory().countItem(Items.COAL) + " coal, " + Shift.describe()); Shift.stop("test"); next(); }
            }
            case 4 -> { // something it can't get
                if (at == 40) { Craft.order(Items.BEACON, 1); Shift.startCraft(); }
                if (at > 60 && !Shift.on || at > 1500) { check(Craft.result.contains("Nether Star"), "says what it can't get: " + Craft.result); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
