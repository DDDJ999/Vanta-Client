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

/** Developer test: even ores, time left, team, self-care and finder. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class MoreTest {
    static int t = -1, phase = 0, at = 0, red, gold; static { if (System.getProperty("vanta.shift", "").equals("more2")) phase = 4; } static boolean made; static BlockPos o; static String seen = ""; static double first = -1; static long since;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Container box(int n) { return (Container) l().getChunkAt(o.offset(3, 0, n * 2)).getBlockEntity(o.offset(3, 0, n * 2)); }
    static int have(Item i) { int n = Minecraft.getInstance().player.getInventory().countItem(i); for (int k = 0; k < 2; k++) n += box(k).countItem(i); return n; }
    static void bag(ItemStack... s) { run(() -> { var v = l().players().get(0).getInventory(); v.clearContent(); for (int i = 0; i < s.length; i++) v.setItem(i, s[i]); }); }
    static void fill(ItemStack... s) { run(() -> { box(0).clearContent(); box(1).clearContent(); for (int i = 0; i < s.length; i++) box(i % 2).setItem(i, s[i]); }); Craft.forget(); }
    static int left(Block b) { int n = 0; for (BlockPos q : BlockPos.betweenClosed(o.offset(35, -3, -25), o.offset(95, 0, 25))) if (l().getBlockState(q).is(b)) n++; return n; }
    static void next() { if (Shift.on) Shift.stop("test"); phase++; at = 0; }
    static void mate(String name, BlockPos b, boolean mining) throws Exception { java.nio.file.Files.createDirectories(Team.DIR); java.nio.file.Files.writeString(Team.DIR.resolve(name + ".txt"), "name=" + name + "\nversion=3.0.0\ntime=" + System.currentTimeMillis() + "\ndim=minecraft:overworld\npos=" + b.getX() + " " + b.getY() + " " + b.getZ() + "\ndoing=mining\nmining=" + mining + "\nlooting=false\ntarget=\n"); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.startsWith("more")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(10); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("m" + System.currentTimeMillis(), new LevelSettings("m", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' got " + Mix.got() + " skipping " + Mix.skipping() + " eta " + Eta.line() + " at " + p.blockPosition().toShortString());
        try { switch (phase) {
            case 0 -> { // a field full of redstone with a little gold in it
                if (at == 40) { Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.JUNK, false); run(() -> { o = l().players().get(0).blockPosition(); for (int k = 0; k < 2; k++) l().setBlockAndUpdate(o.offset(3, 0, k * 2), Blocks.CHEST.defaultBlockState());
                    for (int x = 40; x < 70; x++) for (int z = -10; z < 10; z += 2) l().setBlockAndUpdate(o.offset(x, -1, z), Blocks.REDSTONE_ORE.defaultBlockState()); for (int i = 0; i < 12; i++) l().setBlockAndUpdate(o.offset(76 + i, -1, i % 5 * 3), Blocks.GOLD_ORE.defaultBlockState());
                    for (int i = 0; i < 5; i++) l().setBlockAndUpdate(o.offset(80, i % 3, 60), Blocks.STONE.defaultBlockState()); }); }
                if (at == 80) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(3, 0, 2), Direction.WEST, o).write())); fill(new ItemStack(Items.BREAD, 20)); bag(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.BREAD, 10)); }
                if (at == 120) { Fighter.put(Fighter.MINE, List.of("minecraft:redstone_ore", "minecraft:gold_ore")); Fighter.put(Fighter.CHECKPOINT, "minecraft:overworld " + (o.getX() + 38) + " " + o.getY() + " " + o.getZ()); Shift.start(); check(Shift.on, "started"); since = System.currentTimeMillis(); red = left(Blocks.REDSTONE_ORE); }
                if (at > 200 && !Mix.skipping().isEmpty() && seen.isEmpty()) { seen = "" + Mix.skipping() + " " + Mix.got(); red = left(Blocks.REDSTONE_ORE); }
                if (first < 0 && Eta.tools > 0) { first = Eta.tools; ShiftTest.log("first estimate for the tools: " + first + " s, bag " + Eta.bag); }
                if (at == 3000) ShiftTest.shot("m_eta");
                if (at > 300 && left(Blocks.GOLD_ORE) == 0 || at > 7000) { check(seen.contains("redstone"), "noticed there's plenty of redstone: " + seen); check(left(Blocks.GOLD_ORE) == 0 && left(Blocks.REDSTONE_ORE) > 40, "so it went for the gold: " + have(Items.RAW_GOLD) + " raw gold, redstone ore left " + left(Blocks.REDSTONE_ORE) + " of " + red + " after " + at + " ticks"); red = left(Blocks.REDSTONE_ORE); check(first > 0, "knows how long the tools last: " + (int) first + " s, now " + (int) Eta.tools + " s, bag " + (int) Eta.bag + " s, " + Eta.perHour() + " an hour, '" + Eta.line() + "'"); at = 0; phase = 1; }
            }
            case 1 -> { if (left(Blocks.REDSTONE_ORE) < red - 5 || at > 1500) { check(left(Blocks.REDSTONE_ORE) < red - 5, "nothing rarer left, so it's back on redstone after " + at + " ticks"); at = 0; phase = 2; } }
            case 2 -> { // the other bot is mining right here
                if (at == 1) { Team.anyone = true; run(() -> { for (int x = 200; x < 230; x++) for (int z = -10; z < 10; z += 3) l().setBlockAndUpdate(o.offset(x, -1, z), Blocks.GOLD_ORE.defaultBlockState()); }); }
                if (at % 20 == 1) mate("Aaa", o.offset(55, 0, 0), true);
                if (at == 60) check(Team.mates.size() == 1, "sees the other bot: " + Team.mates);
                double d = Math.hypot(p.getX() - o.getX() - 55, p.getZ() - o.getZ()); if (at > 60 && d > 64 || at > 1500) { check(d > 64, "gave the other bot room, " + (int) d + " blocks away after " + at + " ticks"); ShiftTest.shot("m_team"); mate("Zzz", p.blockPosition().offset(5, 0, 0), true); java.nio.file.Files.deleteIfExists(Team.DIR.resolve("Aaa.txt")); at = 0; phase = 3; }
            }
            case 3 -> { // orders from the other one, and the one that doesn't have to give way
                if (at % 20 == 1) mate("Zzz", p.blockPosition().offset(5, 0, 0), true);
                if (at == 200) check(Team.mates.size() == 1 && Team.crowding(p) == null, "stays put when it's the other one's turn to move");
                if (at == 210) java.nio.file.Files.writeString(Team.DIR.resolve("Dev-from-Zzz.order"), "list minecraft:gold_ore minecraft:iron_ore");
                if (at == 260) check(Fighter.MINE.get().size() == 2 && Fighter.MINE.get().get(1).equals("minecraft:iron_ore"), "took over the block list: " + Fighter.MINE.get());
                if (at == 270) java.nio.file.Files.writeString(Team.DIR.resolve("Dev-from-Zzz.order"), "stop");
                if (at == 320) { check(!Shift.on, "and stopped when told"); java.nio.file.Files.writeString(Team.DIR.resolve("Dev-from-Stranger.order"), "start"); }
                if (at == 380) { check(!Shift.on, "doesn't listen to a stranger"); java.nio.file.Files.deleteIfExists(Team.DIR.resolve("Zzz.txt")); Team.anyone = false; if (ShiftTest.KIND.equals("more")) { ShiftTest.done(); phase = 9; return; } next(); }
            }
            case 4 -> { // hungry, with only wheat at home
                if (o == null) { if (at == 40) { Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.JUNK, false); run(() -> { BlockPos q = l().players().get(0).blockPosition(); for (int k = 0; k < 2; k++) l().setBlockAndUpdate(q.offset(3, 0, k * 2), Blocks.CHEST.defaultBlockState()); for (int i = 0; i < 60; i++) l().setBlockAndUpdate(q.offset(40 + i, -1, i % 7), Blocks.GOLD_ORE.defaultBlockState()); }); }
                    if (at == 80) { o = p.blockPosition(); Home.here(p); Fighter.put(Fighter.MINE, List.of("minecraft:gold_ore")); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(3, 0, 2), Direction.WEST, o).write())); at = 0; } return; }
                if (at == 5) { run(() -> { var q = l().players().get(0); q.teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); q.getFoodData().setFoodLevel(6); q.getFoodData().setSaturation(0); }); fill(new ItemStack(Items.WHEAT, 40), new ItemStack(Items.CRAFTING_TABLE)); bag(new ItemStack(Items.IRON_PICKAXE)); }
                if (at == 60) { l().getServer().execute(() -> l().getServer().setDifficulty(Difficulty.EASY, true)); Shift.start(); }
                if (at > 100 && p.getInventory().countItem(Items.BREAD) >= 4 || at > 4000) { check(p.getInventory().countItem(Items.BREAD) >= 4, "baked its own bread: " + p.getInventory().countItem(Items.BREAD) + " after " + at + " ticks"); next(); l().getServer().execute(() -> l().getServer().setDifficulty(Difficulty.PEACEFUL, true)); }
            }
            case 5 -> { // night
                if (at == 5) { Fighter.put(Fighter.SLEEP, true); bag(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.BREAD, 20)); run(() -> { l().getPlayers(x -> true).get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); l().setBlockAndUpdate(o.offset(-3, 0, 0), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH)); l().setBlockAndUpdate(o.offset(-3, 0, -1), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD)); l().setDayTime(14000); }); }
                if (at == 60) { Shift.start(); Shift.comeHome(); }
                if (p.isSleeping()) made = false;
                long d = l().getDayTime() % 24000; if (at > 100 && (d < 12000) || at > 1500) { check(!made && d < 12000, "slept through the night after " + at + " ticks, time " + d); made = true; Fighter.put(Fighter.SLEEP, false); next(); }
            }
            case 6 -> { // walked away
                if (at == 5) { Fighter.put(Fighter.AWAY, 1); Care.touched(); since = System.currentTimeMillis(); }
                if (at == 6) { try { var f = Care.class.getDeclaredField("input"); f.setAccessible(true); f.setLong(null, System.currentTimeMillis()); } catch (ReflectiveOperationException x) { check(false, "" + x); } }
                if (at > 20 && Shift.on || at > 2400) { check(Shift.on && Care.byItself(), "started by itself " + (System.currentTimeMillis() - since) / 1000 + " s after the player left"); Care.touched(); check(!Shift.on, "and stopped when they came back"); Fighter.put(Fighter.AWAY, 0); next(); }
            }
            case 7 -> { // somebody's base, and a structure
                if (at == 5) run(() -> { BlockPos b = o.offset(-110, 0, 100); int i = 0; for (Block x : List.of(Blocks.CHEST, Blocks.FURNACE, Blocks.BARREL, Blocks.BREWING_STAND, Blocks.HOPPER, Blocks.CHEST, Blocks.BLAST_FURNACE, Blocks.ENCHANTING_TABLE)) l().setBlockAndUpdate(new BlockPos((b.getX() >> 4 << 4) + 2 + i++, b.getY(), (b.getZ() >> 4 << 4) + 4), x.defaultBlockState()); l().setBlockAndUpdate(o.offset(-60, 0, -40), Blocks.SPAWNER.defaultBlockState()); });
                if (at == 1200) { check(Find.things.stream().anyMatch(x -> x.kind == Find.Kind.BASE) && Find.things.stream().anyMatch(x -> x.kind == Find.Kind.SPAWNER), "found the base and the spawner: " + Find.things.stream().map(x -> x.kind + " " + x.pos.toShortString()).toList()); check(Find.things.stream().filter(x -> x.kind == Find.Kind.BASE).count() == 1, "not its own home"); mc.setScreen(new MenuScreen(null)); MenuScreen.show("find"); mc.setScreen(new MenuScreen(null)); }
                if (at == 1220) { ShiftTest.shot("m_find"); }
                if (at == 1230) { MenuScreen.show("team"); mc.setScreen(new MenuScreen(null)); check(Cmds.here() != null, "commands here: " + Cmds.here()); }
                if (at == 1250) { mc.setScreen(null); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
