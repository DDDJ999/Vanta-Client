package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The base is where people live, not a wall around everything: this knows which part of the land around home is really built on, and takes what was asked for from in there when that harms nothing. */
final class Inside {
    private static final Map<Block, Boolean> KIND = new java.util.concurrent.ConcurrentHashMap<>(); private static final Map<Long, long[]> cells = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.regex.Pattern MADE = java.util.regex.Pattern.compile(".*(plank|brick|glass|polished|concrete|smooth_|cut_|chiseled|tiles?$|lamp|lantern|torch|carpet|wool|rail|casing|cable|pipe|conduit|scaffold|ladder|door|fence|stairs|slab|_wall$|button|pressure_plate|lever|redstone_(wire|torch|block)|machine|pillar|cobblestone$|cobbled|farmland|hay_block|_block_of|iron_bars|chain).*");
    /** Somebody put this here. */
    static boolean made(BlockState s) {
        return !s.isAir() && KIND.computeIfAbsent(s.getBlock(), b -> {
            if (b instanceof LiquidBlock || b instanceof LeavesBlock || b instanceof SpawnerBlock) return false; BlockState d = b.defaultBlockState(); String n = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath(); if (n.contains("ore")) return false;
            if (d.is(BlockTags.LOGS)) return n.startsWith("stripped"); return d.hasBlockEntity() || d.is(BlockTags.BEDS) || d.is(BlockTags.CROPS) || MADE.matcher(n).matches(); });
    }
    private static long key(int x, int y, int z) { return BlockPos.asLong(x, y, z); }
    /** Whether anything built stands about this close. Looked up in cells of 8 blocks that stay valid for some seconds. */
    static boolean built(Level l, BlockPos b, int reach) {
        for (int x = b.getX() - reach >> 3; x <= b.getX() + reach >> 3; x++) for (int z = b.getZ() - reach >> 3; z <= b.getZ() + reach >> 3; z++) for (int y = b.getY() - reach >> 3; y <= b.getY() + reach >> 3; y++) if (cell(l, x, y, z)) return true; return false;
    }
    private static boolean cell(Level l, int x, int y, int z) {
        long now = System.currentTimeMillis(), k = key(x, y, z); long[] was = cells.get(k); if (was != null && now < was[1]) return was[0] == 1;
        boolean yes = false; int by = y << 3; if (l.hasChunk(x >> 1, z >> 1) && by + 7 >= l.getMinBuildHeight() && by < l.getMaxBuildHeight()) {
            var c = l.getChunk(x >> 1, z >> 1); int i = l.getSectionIndex(by); if (i >= 0 && i < c.getSections().length) { var s = c.getSections()[i]; int ax = (x & 1) << 3, ay = by & 15, az = (z & 1) << 3;
                if (!s.hasOnlyAir() && s.maybeHas(Inside::made)) look: for (int a = 0; a < 8; a++) for (int d = 0; d < 8; d++) for (int e = 0; e < 8; e++) if (made(s.getBlockState(ax + a, ay + d, az + e))) { yes = true; break look; } } }
        if (cells.size() > 20_000) cells.clear(); cells.put(k, new long[]{yes ? 1 : 0, now + 6000 + Math.floorMod(k * 31, 4000)}); return yes;
    }
    private static BlockPos asked; private static long askedAt; private static boolean town;
    /** A real base, and not just the first chest and table in a wild place: then there may be trees and walls of wood that somebody planted or built. */
    static boolean town(Level l, BlockPos h) {
        long now = System.currentTimeMillis(); if (h.equals(asked) && now - askedAt < 20_000) return town; asked = h; askedAt = now; int n = 0;
        for (int x = h.getX() - 48 >> 3; x <= h.getX() + 48 >> 3; x++) for (int z = h.getZ() - 48 >> 3; z <= h.getZ() + 48 >> 3; z++) for (int y = h.getY() - 8 >> 3; y <= h.getY() + 16 >> 3; y++) if (cell(l, x, y, z) && ++n > 6) return town = true; return town = false;
    }
    static void reset() { cells.clear(); asked = null; goal = null; skip.clear(); }

    // ---------------------------------------------------------------- taking what was asked for, without harming anything

    private static BlockPos goal; private static boolean direct; private static int dug, wait; private static final Map<BlockPos, Long> skip = new HashMap<>(); static int taken;
    /** An ore with solid ground behind it, or the log of a living tree. Never part of a wall, never something that opens one. */
    static boolean fine(Level l, BlockPos b, BlockState s) {
        if (s.is(BlockTags.LOGS)) { if (made(s)) return false; BlockPos t = b; for (int i = 0; i < 12 && l.getBlockState(t).is(BlockTags.LOGS); i++) t = t.above(); for (BlockPos q : BlockPos.betweenClosed(t.offset(-2, -2, -2), t.offset(2, 1, 2))) { BlockState x = l.getBlockState(q); if (x.getBlock() instanceof LeavesBlock && x.hasProperty(LeavesBlock.PERSISTENT) && !x.getValue(LeavesBlock.PERSISTENT)) return true; } return false; }
        if (!Places.ore(s.getBlock())) return false; int open = 0; for (Direction d : Direction.values()) { BlockState x = l.getBlockState(b.relative(d)); if (!x.isSolidRender(l, b.relative(d))) open++; if (made(x) || !x.getFluidState().isEmpty()) return false; } return open == 1; // one side open: seen in a wall of rock, with rock behind it
    }
    /** One tick. True while there's something in here worth taking, reachable on foot. */
    static boolean tick(LocalPlayer p, List<Block> want) {
        if (wait > 0) { wait--; return goal != null; } Level l = p.level(); if (goal != null && !want.contains(l.getBlockState(goal).getBlock())) { if (dug > 0) { taken++; Dig.sinceMined = 0; } BlockPos up = goal.above(); // the rest of the trunk, from where it stands
            for (int i = 0; i < 4; i++, up = up.above()) if (l.getBlockState(up).is(BlockTags.LOGS) && want.contains(l.getBlockState(up).getBlock()) && !made(l.getBlockState(up)) && p.getEyePosition().distanceTo(Vec3.atCenterOf(up)) < 4.4 && !skip.containsKey(up)) { goal = up; direct = true; dug = 0; wait = 2; return true; }
            goal = null; direct = false; dug = 0; wait = 8; return true; }
        if (goal == null) {
            long now = System.currentTimeMillis(); double top = 1e9; for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-20, -4, -20), p.blockPosition().offset(20, 7, 20))) {
                BlockState s = l.getBlockState(q); if (!want.contains(s.getBlock()) || !Base.inside(l, q) || skip.getOrDefault(q, 0L) > now || !fine(l, q, s)) continue; double d = q.distSqr(p.blockPosition()); if (d < top) { top = d; goal = q.immutable(); } }
            if (goal == null) return false; dug = 0;
        }
        int r = direct ? 1 : Feet.go(p, goal); if (r < 0 || dug > 200) { skip.put(goal, System.currentTimeMillis() + 600_000); goal = null; direct = false; dug = 0; Feet.stop(); return true; } if (r == 0) { Shift.note = "getting something in the base"; return true; }
        BlockState s = l.getBlockState(goal); int at = p.getInventory().selected; float v = p.getInventory().getItem(at).getDestroySpeed(s); for (int i = 0; i < 9; i++) { var x = p.getInventory().getItem(i); if (Gear.works(x) && x.getDestroySpeed(s) > v) { v = x.getDestroySpeed(s); at = i; } } if (p.getInventory().selected != at) { p.getInventory().selected = at; return true; }
        dug++; Base.allow(goal); Fighter.look(p, Vec3.atCenterOf(goal)); Minecraft.getInstance().gameMode.continueDestroyBlock(goal, Direction.UP); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); return true;
    }
    static void quit() { if (goal != null) { goal = null; direct = false; Feet.stop(); } }
}
