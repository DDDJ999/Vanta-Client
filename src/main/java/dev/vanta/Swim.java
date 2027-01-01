package dev.vanta;

import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Baritone only paddles along on top of the water. Over a longer stretch this swims properly, just under the surface and up for air, and hands back at the shore. */
final class Swim {
    private static boolean swims, floats, air; private static int last = -9, lastFloat = -9, stuck, rest, dive, top; private static double best;
    private static final Deque<BlockPos> way = new ArrayDeque<>(); static double swum; private static Vec3 was;
    static boolean busy() { return swims; }
    private static Options o() { return Minecraft.getInstance().options; }

    /** Every tick, before anything else: keys that nobody asked for any more are let go. */
    static void watch(LocalPlayer p) {
        if (rest > 0) rest--;
        if (swims && p.tickCount - last > 1) letGo(); if (floats && Math.abs(p.tickCount - lastFloat) > 1) { floats = false; o().keyJump.setDown(false); }
    }
    static void newWorld() { if (swims) letGo(); if (floats) { floats = false; o().keyJump.setDown(false); } rest = 0; last = lastFloat = -9; air = false; }
    private static void letGo() { swims = false; way.clear(); air = false; KeyMapping[] k = {o().keyUp, o().keySprint, o().keyShift, o().keyJump}; for (KeyMapping x : k) x.setDown(false); }
    /** Stays at the surface while it's fighting or waiting. */
    static void afloat(LocalPlayer p) { if (!p.isInWater() || p.onGround() && !p.isUnderWater()) return; floats = true; lastFloat = p.tickCount; o().keyJump.setDown(true); }

    private static boolean water(LocalPlayer p, int x, int y, int z) { BlockPos b = new BlockPos(x, y, z); var s = p.level().getBlockState(b); return s.getFluidState().is(FluidTags.WATER) && s.getCollisionShape(p.level(), b).isEmpty(); }
    /** The highest water block of this column with room above it, or MIN when there's none around that height. */
    private static int surface(LocalPlayer p, int x, int y, int z) {
        if (!water(p, x, y, z)) { if (water(p, x, y - 1, z)) y--; else return Integer.MIN_VALUE; }
        for (int i = 0; i < 6 && water(p, x, y + 1, z); i++) y++; BlockPos a = new BlockPos(x, y + 1, z); var s = p.level().getBlockState(a); return s.getFluidState().isEmpty() && s.getCollisionShape(p.level(), a).isEmpty() ? y : Integer.MIN_VALUE;
    }
    /** Deep enough to swim, and nothing in the way beside it. */
    private static boolean lane(LocalPlayer p, double x, double z, int y) {
        for (int i = 0; i < 4; i++) { int a = Mth.floor(x + (i % 2 == 0 ? -0.35 : 0.35)), c = Mth.floor(z + (i < 2 ? -0.35 : 0.35)); if (!water(p, a, y, c) || !water(p, a, y - 1, c)) return false; } return true;
    }
    private static boolean straight(LocalPlayer p, BlockPos to, int y) {
        double dx = to.getX() + 0.5 - p.getX(), dz = to.getZ() + 0.5 - p.getZ(), n = Math.hypot(dx, dz); for (double k = 0.5; k < n; k += 0.5) if (!lane(p, p.getX() + dx * k / n, p.getZ() + dz * k / n, y)) return false; return true;
    }
    /** The part of Baritone's way that goes over water from here. */
    private static boolean plan(LocalPlayer p) {
        way.clear(); List<BlockPos> l = BaritoneLink.path(); if (l.isEmpty()) return false; int at = -1; double near = 9;
        for (int i = 0; i < l.size(); i++) { double d = l.get(i).distToCenterSqr(p.position()); if (d < near) { near = d; at = i; } } if (at < 0) return false;
        top = surface(p, p.getBlockX(), p.getBlockY(), p.getBlockZ()); if (top == Integer.MIN_VALUE || p.getY() < top - 3) return false; // down there it's after something
        for (int i = at; i < l.size() && way.size() < 200; i++) { BlockPos b = l.get(i); if (!p.level().hasChunkAt(b) || Math.abs(b.getY() - top) > 2 || surface(p, b.getX(), b.getY(), b.getZ()) != top || !lane(p, b.getX() + 0.5, b.getZ() + 0.5, top)) break; way.add(b); }
        return way.size() >= 10 && way.peekLast().distToCenterSqr(p.position()) > 64;
    }
    /** True while it swims. Baritone is paused for that long. */
    static boolean tick(LocalPlayer p) {
        if (!swims) {
            if (!p.isInWater() || p.isPassenger() || p.getAbilities().flying) return false;
            if (p.isUnderWater() && p.getAirSupply() < 80) air = true; // whatever it's doing down there, it needs a breath
            if (air) { if (p.getAirSupply() > 200 || !p.isInWater()) air = false; else { afloat(p); return true; } }
            if (!Fighter.SWIM.get() || rest > 0 || p.tickCount % 10 != 3 || !BaritoneLink.working() || p.getFoodData().getFoodLevel() <= 6 || !plan(p)) return false;
            swims = true; stuck = dive = 0; best = 1e9; was = p.position();
        }
        last = p.tickCount; swum += p.position().distanceTo(was); was = p.position();
        while (way.size() > 1 && way.peekFirst().distToCenterSqr(p.getX(), way.peekFirst().getY() + 0.5, p.getZ()) < 4) way.pollFirst();
        BlockPos end = way.peekLast(); double left = Math.hypot(end.getX() + 0.5 - p.getX(), end.getZ() + 0.5 - p.getZ());
        if (left < 1.8 || !p.isInWater() && !p.onGround() && ++dive > 60 || p.onGround() && !p.isInWater()) { letGo(); rest = 20; return false; }
        if (left < best - 0.3) { best = left; stuck = 0; } else if (++stuck > 60) { letGo(); rest = 200; return false; }
        // straight for the farthest point that can be reached without hitting anything
        BlockPos to = way.peekFirst(); int n = 0; for (BlockPos b : way) { if (++n % 4 != 0 && b != end) continue; if (n > 48 || !straight(p, b, top)) break; to = b; }
        if (p.getAirSupply() < 120) air = true; else if (p.getAirSupply() >= p.getMaxAirSupply() - 10) air = false;
        double want = air ? top + 0.75 : top - 0.55; float pitch = p.isSwimming() ? Mth.clamp((float) ((p.getY() - want) * 30), air ? -45 : -25, 35) : 10;
        p.setYRot((float) (Mth.atan2(to.getZ() + 0.5 - p.getZ(), to.getX() + 0.5 - p.getX()) * Mth.RAD_TO_DEG) - 90); p.setXRot(pitch);
        o().keyUp.setDown(true); o().keySprint.setDown(true); o().keyJump.setDown(air); o().keyShift.setDown(!p.isSwimming() && !air && !p.isUnderWater()); // under once, and it goes over into swimming
        return true;
    }
}
