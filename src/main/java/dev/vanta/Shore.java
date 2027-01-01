package dev.vanta;

import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Baritone hangs in the water under vines and at steep banks: it plans and plans and never moves. Then this swims to the best bank, cuts a step into it when it's too high, and hands back on land. */
final class Shore {
    private static final int FAR = 44; private static final List<BlockPos> way = new ArrayList<>(); private static BlockPos exit; private static boolean cut, on; private static int at, idle, stuck, rest, last = -9, dug; private static Vec3 anchor = Vec3.ZERO; private static double best; private static int wet, calm;
    private static final Map<BlockPos, Long> used = new HashMap<>(); static int rescued;
    static boolean busy() { return on; }
    static String state() { return "on " + on + " idle " + idle + " rest " + rest + " exit " + exit + " cut " + cut + " at " + at + "/" + way.size() + " stuck " + stuck + " dug " + dug; }
    static void newWorld() { quit(0); used.clear(); idle = 0; }
    private static Options o() { return Minecraft.getInstance().options; }
    private static void keys(boolean f, boolean j) { o().keyUp.setDown(f); o().keyJump.setDown(j); }
    private static void quit(int wait) { if (on) keys(false, false); on = false; way.clear(); exit = null; stuck = 0; rest = wait; idle = 0; }
    /** Every tick, before anything else: keys that nobody asked for any more are let go. */
    static void watch(LocalPlayer p) { if (rest > 0) rest--; if (on && Math.abs(p.tickCount - last) > 1) quit(20); }

    private static boolean water(Level l, BlockPos b) { BlockState s = l.getBlockState(b); return s.getFluidState().is(FluidTags.WATER) && s.getCollisionShape(l, b).isEmpty(); }
    /** Room for the body: nothing solid and nothing that burns */
    private static boolean room(Level l, BlockPos b) { BlockState s = l.getBlockState(b); return s.getCollisionShape(l, b).isEmpty() && !s.getFluidState().is(FluidTags.LAVA) && !(s.getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock); }
    private static boolean soft(LocalPlayer p, BlockPos b) { Level l = p.level(); BlockState s = l.getBlockState(b); float h = s.getDestroySpeed(l, b); return h >= 0 && h <= 2 && !s.hasBlockEntity() && !Inside.made(s) && !Base.inside(l, b) && (!s.requiresCorrectToolForDrops() || Gear.best(p, 0) > 0); }

    private static boolean plan(LocalPlayer p) {
        Level l = p.level(); BlockPos s = p.blockPosition(); while (!water(l, s) && s.getY() > p.getBlockY() - 2) s = s.below(); if (!water(l, s)) return false; for (int i = 0; i < 8 && water(l, s.above()); i++) s = s.above(); int y = s.getY();
        List<BlockPos> path = BaritoneLink.path(); BlockPos goal = path.isEmpty() ? null : path.get(path.size() - 1); if (goal != null && goal.distManhattan(s) < 8) goal = null; var m = java.util.regex.Pattern.compile("^goto (-?\\d+) (?:-?\\d+ )?(-?\\d+)$").matcher(BaritoneLink.job); if (goal == null && m.find()) goal = new BlockPos(Integer.parseInt(m.group(1)), y, Integer.parseInt(m.group(2)));
        long now = System.currentTimeMillis(); used.values().removeIf(t -> now - t > 180_000); Map<BlockPos, BlockPos> from = new HashMap<>(); Map<BlockPos, Integer> dist = new HashMap<>(); ArrayDeque<BlockPos> open = new ArrayDeque<>(); open.add(s); from.put(s, s); dist.put(s, 0); double top = 1e9; BlockPos end = null; exit = null;
        while (!open.isEmpty() && from.size() < 6000) {
            BlockPos b = open.poll(); int d = dist.get(b); if (!l.hasChunkAt(b)) continue;
            for (Direction f : Direction.Plane.HORIZONTAL) {
                BlockPos n = b.relative(f); if (Math.abs(n.getX() - s.getX()) > FAR || Math.abs(n.getZ() - s.getZ()) > FAR || from.containsKey(n) || !l.hasChunkAt(n)) continue;
                if (water(l, n) && room(l, n.above())) { from.put(n, b); dist.put(n, d + 1); open.add(n); continue; } if (room(l, n)) continue; // a drop or a waterfall
                BlockPos a = n.above(); boolean low = room(l, a) && room(l, a.above()), high = !low && (room(l, a) || soft(p, a)) && (room(l, a.above()) || soft(p, a.above())) && l.getFluidState(a.above(2)).isEmpty() && !(l.getBlockState(a.above(2)).getBlock() instanceof net.minecraft.world.level.block.FallingBlock); if (!low && !high) continue;
                double cost = d + (high ? room(l, a) || room(l, a.above()) ? 25 : 45 : 0) + (goal == null ? 0 : 1.2 * Math.hypot(goal.getX() - n.getX(), goal.getZ() - n.getZ())); for (BlockPos u : used.keySet()) if (u.closerThan(n, 7)) cost += 60; if (cost < top) { top = cost; end = b; exit = n.immutable(); cut = high; }
            }
        }
        if (exit == null) return false; way.clear(); for (BlockPos b = end; !b.equals(s); b = from.get(b)) way.add(b); Collections.reverse(way); at = 0; return true;
    }

    /** One tick. True while it swims; Baritone is paused for that long. */
    static boolean tick(LocalPlayer p) {
        if (!on) {
            if (p.isInWater()) wet = p.tickCount; if (Math.abs(p.tickCount - wet) > 20 || p.isPassenger() || p.getAbilities().flying || Swim.busy() || !BaritoneLink.working()) { idle = calm = 0; anchor = p.position(); return false; }
            // bobbing up and down is no progress, and neither is digging at two blocks by turns, which starts over every time
            if (Math.hypot(p.getX() - anchor.x, p.getZ() - anchor.z) > 1.6) { anchor = p.position(); idle = calm = 0; return false; } idle++; calm = Dig.digging() == null ? calm + 1 : 0;
            if (calm < 50 && idle < 120 || rest > 0 || !p.isInWater()) return false; idle = calm = 0; if (!plan(p)) { rest = 200; return false; }
            on = true; stuck = dug = 0; best = 1e9; used.put(exit, System.currentTimeMillis()); RunLog.add("Baritone hangs in the water, so I'm swimming to the bank at " + exit.toShortString() + (cut ? " and cutting a step" : ""));
        }
        last = p.tickCount; Level l = p.level(); if (p.onGround() && !p.isInWater() && (p.blockPosition().below().equals(exit) || p.distanceToSqr(Vec3.atCenterOf(exit)) < 9)) { rescued++; quit(60); Fighter.setPause(false); Unstick.restart(); return false; }
        while (at < way.size() && Math.hypot(way.get(at).getX() + 0.5 - p.getX(), way.get(at).getZ() + 0.5 - p.getZ()) < (at == way.size() - 1 ? 0.45 : 0.8)) { at++; best = 1e9; }
        if (at < way.size()) { // on along the surface
            BlockPos b = way.get(at); double d = Math.hypot(b.getX() + 0.5 - p.getX(), b.getZ() + 0.5 - p.getZ()); if (d < best - 0.1) { best = d; stuck = 0; } else if (++stuck > 80) { quit(100); return false; }
            Fighter.look(p, new Vec3(b.getX() + 0.5, p.getEyeY(), b.getZ() + 0.5)); keys(true, true); return true;
        }
        BlockPos a = !room(l, exit.above(2)) ? exit.above(2) : exit.above(); if (cut && !room(l, a)) { // too high: make a step
            if (++dug > 400 || !soft(p, a)) { quit(200); return false; } int hand = p.getInventory().selected; float v = p.getInventory().getItem(hand).getDestroySpeed(l.getBlockState(a)); for (int i = 0; i < 9; i++) { var x = p.getInventory().getItem(i); if (Gear.works(x) && x.getDestroySpeed(l.getBlockState(a)) > v) { v = x.getDestroySpeed(l.getBlockState(a)); hand = i; } } p.getInventory().selected = hand;
            Vec3 c = Vec3.atCenterOf(a), e = p.getEyePosition().subtract(c); Fighter.look(p, c); keys(false, p.isInWater()); Minecraft.getInstance().gameMode.continueDestroyBlock(a, Direction.getNearest(e.x, 0, e.z)); p.swing(InteractionHand.MAIN_HAND); return true;
        }
        if (++stuck > 100) { quit(100); return false; } Fighter.look(p, new Vec3(exit.getX() + 0.5, p.getEyeY(), exit.getZ() + 0.5)); keys(true, true); return true;
    }
}
