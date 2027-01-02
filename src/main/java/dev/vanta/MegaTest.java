package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Developer test: the base on a grid ("mega"). -Dvanta.top=true above the ground, -Dvanta.nohop=true without teleports */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class MegaTest {
    static int t, phase, mark; static boolean made; static BlockPos o; static final boolean TOP = Boolean.getBoolean("vanta.top"); static long began; static int rooms;
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void check(boolean b, String s) { ShiftTest.check(b, s); }
    static void next() { phase++; mark = t; }
    static BaseContainerBlockEntity box(BlockPos b) { return l().getBlockEntity(b) instanceof BaseContainerBlockEntity c ? c : null; }
    static void stock(int full) { run(() -> { Item[] k = {Items.COBBLESTONE, Items.COBBLESTONE, Items.COBBLESTONE, Items.STONE, Items.OAK_LOG, Items.COAL, Items.TORCH, Items.STICK, Items.IRON_INGOT};
        for (int c = 0; c < 6; c++) { var x = box(o.offset(3, 0, c * 2)); for (int s = 0; s < 27; s++) x.setItem(s, s < full ? new ItemStack(k[s % k.length], 64) : ItemStack.EMPTY); } }); }
    /** What isn't the way the grid says it should be, over all finished plots */
    static String wrong() {
        return l().getServer().submit(() -> { Mega.Grid g = Mega.grid(); int w = 0, n = 0; StringBuilder s = new StringBuilder(); for (var e : g.plots.entrySet()) { if (!e.getValue().done) continue; BlockPos c = Mega.corner(g, e.getKey());
            for (int y = 0; y < Mega.H; y++) for (int z = 0; z < Mega.SIDE; z++) for (int x = 0; x < Mega.SIDE; x++) { BlockState q = Mega.at(g, e.getKey(), e.getValue().kind, e.getKey().i() * Mega.P - 1 + x, y, e.getKey().j() * Mega.P - 1 + z), is = l().getBlockState(c.offset(x, y, z)); if (q == null) continue; n++; boolean solid = is.isCollisionShapeFullBlock(l(), c.offset(x, y, z)), ok = q.isAir() ? is.getCollisionShape(l(), c.offset(x, y, z)).isEmpty() && is.getFluidState().isEmpty() : q.getBlock() == is.getBlock() || solid && q.is(Blocks.COBBLESTONE) && y > 0; if (!ok && w++ < 12) s.append(e.getValue().kind).append(' ').append(x).append(' ').append(y).append(' ').append(z).append(" is ").append(is.getBlock()).append(" not ").append(q.getBlock()).append("; "); } }
            return w + " of " + n + " wrong: " + s; }).join();
    }
    /** Whether somebody can walk from the top of the stairs to every room */
    static int reached() {
        return l().getServer().submit(() -> { Mega.Grid g = Mega.grid(); BlockPos s = g.deep ? Mega.way(g).offset(1, g.ground - g.o.getY(), 1) : g.o.offset(1, 1, 1); Deque<BlockPos> q = new ArrayDeque<>(); Set<BlockPos> had = new HashSet<>(); for (BlockPos b : BlockPos.betweenClosed(s.offset(-3, -2, -3), s.offset(5, 2, 5))) if (free(b)) { q.add(b.immutable()); had.add(b.immutable()); }
            Set<Mega.Cell> in = new HashSet<>(); while (!q.isEmpty() && had.size() < 60_000) { BlockPos b = q.poll(); int x = b.getX() - g.o.getX(), z = b.getZ() - g.o.getZ(); if (b.getY() == g.o.getY() + 1 && Math.floorMod(x, Mega.P) > 4 && Math.floorMod(z, Mega.P) > 4) { Mega.Cell c = new Mega.Cell(Math.floorDiv(x, Mega.P), Math.floorDiv(z, Mega.P)); if (g.plots.containsKey(c)) in.add(c); } for (Direction d : Direction.Plane.HORIZONTAL) for (int y = -1; y <= 1; y++) { BlockPos n = b.relative(d).above(y); if (Math.abs(n.getX() - s.getX()) < 90 && Math.abs(n.getZ() - s.getZ()) < 90 && !had.contains(n) && free(n) && (y < 1 || clear(b.above(2))) && (y > -1 || clear(n.above(2)))) { had.add(n); q.add(n); } } }
            return in.size(); }).join();
    }
    static boolean clear(BlockPos b) { return l().getBlockState(b).getCollisionShape(l(), b).isEmpty(); }
    static boolean free(BlockPos b) { return clear(b) && clear(b.above()) && !clear(b.below()); }
    static void put(Build.Print b, BlockPos o) { run(() -> { for (int k = 0; k < 2; k++) for (int y = 0; y < b.h; y++) for (int z = 0; z < b.l; z++) for (int x = 0; x < b.w; x++) { BlockState q = b.get(x, y, z); if (!q.is(Blocks.STRUCTURE_VOID)) l().setBlock(o.offset(x, y, z), q, 18); } }); }
    static void view(String n) { ShiftTest.shot(n); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("mega")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("g" + System.currentTimeMillis(), new LevelSettings("g", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(Long.getLong("vanta.seed", 7L), true, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; mc.getToasts().clear(); int s = t - mark;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' left " + Build.left + "/" + Build.total + " at " + p.blockPosition().toShortString() + " hops " + Build.hopsMade + " " + RunLog.recent.peekFirst());
        switch (phase) {
            case 0 -> {
                if (s == 100) { o = new BlockPos(p.getBlockX(), Loops.ground(p.level(), p.getBlockX(), p.getBlockZ()), p.getBlockZ()); Mega.forget(); for (var x : List.of(Fighter.KIT, Fighter.SMITH, Fighter.NEARBY, Fighter.AI, Fighter.SUGGEST)) Fighter.put(x, false); Fighter.put(Fighter.BUILD_HOP, !Boolean.getBoolean("vanta.nohop")); Fighter.put(Fighter.MEGA_DEEP, !TOP);
                    run(() -> { l().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, l().getServer()); l().setDayTime(5000); for (int x = -2; x < 6; x++) for (int z = -2; z < 14; z++) { for (int y = 0; y < 5; y++) l().setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2); l().setBlock(o.offset(x, -1, z), Blocks.OAK_PLANKS.defaultBlockState(), 2); } for (int c = 0; c < 6; c++) l().setBlockAndUpdate(o.offset(3, 0, c * 2), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST));
                        l().setBlockAndUpdate(o.offset(-1, 0, 8), Blocks.CRAFTING_TABLE.defaultBlockState()); l().setBlockAndUpdate(o.offset(-1, 0, 10), Blocks.FURNACE.defaultBlockState()); var v = l().players().get(0).getInventory(); v.clearContent(); ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE); pick.enchant(l().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 5); if (Boolean.getBoolean("vanta.worn")) pick.setDamageValue(pick.getMaxDamage() - 60); v.add(pick); l().players().get(0).addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DIG_SPEED, -1, 1)); v.add(new ItemStack(Items.DIAMOND_SHOVEL)); v.add(new ItemStack(Items.DIAMOND_AXE)); v.add(new ItemStack(Items.BREAD, 64)); l().players().get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 4.5); }); }
                if (s == 130) stock(18);
                if (s == 160) { Home.here(p); List<String> c = new ArrayList<>(); for (int k = 0; k < 6; k++) c.add(new Home.Chest(o.offset(3, 0, k * 2), Direction.WEST, o.offset(2, 0, k * 2)).write()); Fighter.put(Fighter.CHESTS, c); MenuScreen.show("build"); HomeTest.set("mega", true); mc.setScreen(new MenuScreen(null)); }
                if (s == 180) { ShiftTest.shot("mg_menu0"); mc.setScreen(null); }
                if (s == 200) { Build.DEBUG = Boolean.getBoolean("vanta.talk"); long a = System.nanoTime(); String r = Talk.hear(p, "build a megabase"); ShiftTest.log(r + " in " + (System.nanoTime() - a) / 1_000_000 + " ms"); check(Mega.waiting() && Mega.grid() != null, "found a place: " + Mega.status()); began = t; if (!Mega.waiting()) { ShiftTest.done(); phase = 99; } else next(); } }
            case 1 -> { // the stairs, the hall and the first storage room
                if (Boolean.getBoolean("vanta.fast")) { if (s == 2) { Shift.stop("test"); Mega.halt(); Mega.Grid g = Mega.grid(); Build.Print st = Mega.stairs(p.level(), g); put(st, Mega.way(g)); g.stairs = true; for (Mega.Cell c : List.of(new Mega.Cell(0, 0), new Mega.Cell(1, 0))) { String k = c.i() == 0 ? "hall" : "storage"; put(Mega.print(p.level(), g, c, k, k), Mega.corner(g, c)); Mega.Plot q = new Mega.Plot(k, false); g.plots.put(c, q); } }
                    if (s == 40) for (Mega.Cell c : List.copyOf(Mega.grid().plots.keySet())) Mega.built(new Home.Spot(Mega.grid().dim, Mega.corner(Mega.grid(), c)), 0); if (s == 60) { ShiftTest.log("set up: " + wrong() + " " + Mega.status()); phase = 3; mark = t; } return; }
                Mega.Grid g = Mega.grid(); int n = (g.stairs ? 1 : 0) + (int) g.plots.values().stream().filter(q -> q.done).count(); if (n != rooms) { rooms = n; ShiftTest.log("done so far " + n + " at " + (t - began) / 20 + " s: " + wrong()); ShiftTest.shot("mg_" + n); }
                if (s % 2000 == 0) ShiftTest.shot("mg_t" + s / 2000);
                if (!Mega.waiting() && !Shift.on && s > 100 && Build.until == 0 || s > Integer.getInteger("vanta.most", 36000)) { check(g.rooms() == 1, "hall and storage room in " + s / 20 + " s: " + wrong()); check(wrong().startsWith("0 of") || Integer.parseInt(wrong().split(" ")[0]) < 6, "the way the plan says: " + wrong()); check(reached() == g.plots.size(), "can walk to " + reached() + " of " + g.plots.size() + " rooms"); check(Home.chests().size() == 22, "its chests are home chests now: " + Home.chests().size() + ", first ones " + Home.chests().stream().map(c -> Shelf.label(c.pos())).filter(Objects::nonNull).limit(9).toList()); next(); } }
            case 2 -> { // look at it
                if (Mega.grid().plots.isEmpty()) { ShiftTest.done(); phase = 99; return; }
                Mega.Grid g = Mega.grid(); BlockPos r = Mega.corner(g, g.plots.keySet().stream().reduce((a, b) -> b).get()); if (s == 5) { run(() -> l().players().get(0).teleportTo(l(), r.getX() + 7, r.getY() + 1, r.getZ() + 15, 150, 15)); } if (s == 60) ShiftTest.shot("mg_room"); if (s == 65) run(() -> l().players().get(0).teleportTo(l(), r.getX() + 2.5, r.getY() + 1, r.getZ() + 2.5, -45, 10)); if (s == 110) ShiftTest.shot("mg_road"); if (s == 112) { MenuScreen.show("build"); HomeTest.set("mega", true); mc.setScreen(new MenuScreen(null)); } if (s == 130) { ShiftTest.shot("mg_menu1"); mc.setScreen(null); next(); } }
            case 3 -> { // full chests while it's mining: it builds another one by itself and goes on
                if (s == 5) { stock(27); run(() -> l().players().get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 4.5)); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); List<String> c = new ArrayList<>(); for (int k = 0; k < 6; k++) c.add(new Home.Chest(o.offset(3, 0, k * 2), Direction.WEST, o.offset(2, 0, k * 2)).write()); Fighter.put(Fighter.CHESTS, c); }
                if (s == 60) { for (Home.Chest c : Home.chests()) { var f = HomeTest.class; } Shift.start(); fillAll(); } if (s > 60 && s % 100 == 0 && Mega.grid().rooms() == 1) fillAll();
                if (s > 300 && Mega.grid().rooms() == 2 && Shift.on && Shift.kind().equals("mine") || s > 40000) { check(Mega.grid().rooms() == 2 && Shift.kind().equals("mine"), "grew by itself after " + s / 20 + " s and went back to mining: " + Mega.status()); check(reached() == Mega.grid().plots.size(), "can walk to " + reached() + " of " + Mega.grid().plots.size() + ", " + wrong()); ShiftTest.shot("mg_second"); Shift.stop("test"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; } }
            default -> { }
        }
    }
    static void fillAll() { try { var f = Mega.class.getDeclaredField("fill"); f.setAccessible(true); @SuppressWarnings("unchecked") Map<BlockPos, int[]> m = (Map<BlockPos, int[]>) f.get(null); for (Home.Chest c : Home.chests()) m.put(c.pos(), new int[]{26, 27}); } catch (ReflectiveOperationException x) { check(false, "" + x); } }
}
