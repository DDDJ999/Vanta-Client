package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/** Fills an empty bucket with lava or water from a pool near home, and brings it back. */
final class Scoop {
    private static BlockPos pool, stand; private static int time, wait, had = -1, clicks; private static boolean home; private static final Set<BlockPos> bad = new HashSet<>();
    /** What it found none of, for the player to read */
    static String dry = ""; private static final LinkedHashSet<BlockPos> known = new LinkedHashSet<>(); private static String knownFor = "";
    private static java.nio.file.Path file() { return Report.folder().resolve("lava-" + Where.key() + ".txt"); }
    private static void load() {
        String k = Where.key(); if (k.equals(knownFor)) return; knownFor = k; known.clear(); try { if (java.nio.file.Files.exists(file())) for (String s : java.nio.file.Files.readAllLines(file())) { String[] a = s.split(" "); if (a.length == 3) known.add(new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]))); } } catch (java.io.IOException | NumberFormatException e) { /* then it finds them again */ }
    }
    private static void save() { String s = String.join("\n", known.stream().map(b -> b.getX() + " " + b.getY() + " " + b.getZ()).toList()); java.nio.file.Path f = file(); RunLog.OUT.execute(() -> { try { java.nio.file.Files.createDirectories(f.getParent()); java.nio.file.Files.writeString(f, s); } catch (java.io.IOException e) { /* only in memory */ } }); }
    /** Remembers lava it comes past at work, in home's own world: that's where a bucket gets filled later. */
    static void watch(LocalPlayer p) {
        Home.Spot h = Home.spot(); if (pool != null || home || h == null || Home.foreign() || !p.level().dimension().location().toString().equals(h.dim())) return; load(); if (known.size() >= 12 || known.stream().anyMatch(b -> b.closerThan(p.blockPosition(), 48))) return;
        if (find(p, true, 1)) { known.add(pool); RunLog.add("Lava at " + pool.toShortString() + ", good to know"); save(); } pool = stand = null;
    }
    private static boolean remembered(LocalPlayer p) { load(); BlockPos best = null; for (BlockPos b : known) if (!bad.contains(b) && (best == null || b.distSqr(p.blockPosition()) < best.distSqr(p.blockPosition()))) best = b; if (best == null) return false; pool = best; stand = null; return true; }
    /** Far away it teleports when it may, otherwise it walks. */
    private static void travel(LocalPlayer p, BlockPos to) {
        if (Home.admin(p) && Math.sqrt(to.distSqr(p.blockPosition())) > 20) { if (time % 50 == 1) { BaritoneLink.command("cancel"); Home.teleport(p, new Home.Spot(Home.Spot.of(p).dim(), to)); } return; }
        if (time % 200 == 1 || !BaritoneLink.working() && time % 40 == 1) BaritoneLink.command("goto " + to.getX() + " " + to.getY() + " " + to.getZ());
    }
    static void quit() { if (pool != null || home) BaritoneLink.command("cancel"); pool = stand = null; time = wait = clicks = 0; had = -1; home = false; bad.clear(); }
    /** 1 = the bucket is full and it's back, 0 = at it, -1 = nothing to scoop around here */
    static int fill(LocalPlayer p, Item full, boolean last) {
        boolean lava = full == Items.LAVA_BUCKET; time++; if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); return 0; }
        if (home) { Home.Spot h = Home.spot(); if (h == null || h.near(p, 10) || time > 20 * 240) { quit(); return 1; } travel(p, h.pos()); return 0; }
        if (had >= 0 && p.getInventory().countItem(full) > had) { had = -1; if (!last) { clicks = 0; time = 0; return 1; } pool = null; home = true; time = 0; return 0; }
        if (had < 0) had = p.getInventory().countItem(full);
        if (pool == null) { if (!find(p, lava, 6) && !(lava && Home.admin(p) && remembered(p))) { dry = lava ? "lava" : "water"; quit(); return -1; } dry = ""; time = clicks = 0; RunLog.add("Going to scoop " + (lava ? "lava" : "water") + " at " + pool.toShortString()); }
        Shift.note = "scooping " + (lava ? "lava" : "water"); var f = p.level().getFluidState(pool);
        if (stand == null) { // a remembered one: to the surface above it first, and the place to stand is looked up once the land has loaded
            if (p.level().isLoaded(pool)) { stand = spot(p, pool, lava); if (stand == null) { known.remove(pool); save(); bad.add(pool); pool = null; } return 0; } if (time > 200) { bad.add(pool); pool = null; return 0; } if (time % 100 == 2) Base.jump(p, pool); return 0; }
        if (p.level().isLoaded(pool) && !(f.isSource() && p.level().getBlockState(pool).is(lava ? Blocks.LAVA : Blocks.WATER)) || time > 20 * (Home.admin(p) ? 75 : 240) || clicks > 6) { bad.add(pool); pool = null; BaritoneLink.command("cancel"); if (bad.size() > 4) { quit(); return -1; } return 0; }
        if (p.blockPosition().distSqr(stand) > 1.5 || Math.abs(p.getY() - stand.getY()) > 1.1) { travel(p, stand); return 0; }
        if (BaritoneLink.working()) { BaritoneLink.command("cancel"); return 0; } if (wait > 0) { wait--; return 0; } if (!Crops.hold(p, s -> s.is(Items.BUCKET))) return 0;
        Fighter.look(p, Vec3.atLowerCornerWithOffset(pool, 0.5, 0.7, 0.5)); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround())); Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND); p.swing(InteractionHand.MAIN_HAND); wait = 12 + 2 * Lag.gap(); clicks++; return 0;
    }
    /** The closest pool with open air above and firm ground to stand on. Not the player's own lava, and only water that refills itself. */
    private static boolean find(LocalPlayer p, boolean lava, int r) {
        boolean fly = Home.admin(p);
        var l = p.level(); Block want = lava ? Blocks.LAVA : Blocks.WATER; Home.Spot h = Home.spot(); double top = 1e9; int cx = p.chunkPosition().x, cz = p.chunkPosition().z; BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();
        for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
            if (!(l.getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk c)) continue;
            for (int i = 0; i < c.getSections().length; i++) { var s = c.getSections()[i]; if (s.hasOnlyAir() || !s.getStates().maybeHas(k -> k.is(want))) continue; int y0 = c.getSectionYFromSectionIndex(i) << 4;
                for (int q = 0; q < 4096; q++) { var st = s.getBlockState(q & 15, q >> 8, q >> 4 & 15); if (!st.is(want) || !st.getFluidState().isSource()) continue; b.set((x << 4) + (q & 15), y0 + (q >> 8), (z << 4) + (q >> 4 & 15));
                    double d = Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ()) + (fly ? 0.2 : 1) * Math.abs(p.getY() - b.getY()); if (d >= top || !fly && d > 320 || bad.contains(b) || !l.getBlockState(b.above()).isAir()) continue;
                    if (lava && h != null && h.here(p) && b.closerThan(h.pos(), 12)) continue; if (!lava) { int n = 0; for (Direction e : Direction.Plane.HORIZONTAL) { var o = l.getFluidState(b.relative(e)); if (o.isSource() && l.getBlockState(b.relative(e)).is(want)) n++; } if (n < 2) continue; }
                    BlockPos at = spot(p, b, lava); if (at == null) continue; top = d; pool = b.immutable(); stand = at; } } }
        return pool != null;
    }
    /** Two blocks away from lava, right next to water, with a clear view */
    private static BlockPos spot(LocalPlayer p, BlockPos b, boolean lava) {
        for (Direction d : Direction.Plane.HORIZONTAL) { boolean ok = true; for (int i = 1; i <= (lava ? 2 : 1); i++) { BlockPos g = b.relative(d, i); ok &= p.level().getBlockState(g).isCollisionShapeFullBlock(p.level(), g) && p.level().getBlockState(g.above()).getCollisionShape(p.level(), g.above()).isEmpty() && p.level().getFluidState(g.above()).isEmpty() && p.level().getBlockState(g.above(2)).getCollisionShape(p.level(), g.above(2)).isEmpty(); } if (ok) return b.relative(d, lava ? 2 : 1).above(); } return null;
    }
}
