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
    static void quit() { if (pool != null || home) BaritoneLink.command("cancel"); pool = stand = null; time = wait = clicks = 0; had = -1; home = false; bad.clear(); }
    /** 1 = the bucket is full and it's back, 0 = at it, -1 = nothing to scoop around here */
    static int fill(LocalPlayer p, Item full, boolean last) {
        boolean lava = full == Items.LAVA_BUCKET; time++; if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); return 0; }
        if (home) { Home.Spot h = Home.spot(); if (h == null || h.near(p, 10) || time > 20 * 90) { quit(); return 1; } if (time % 100 == 1 || !BaritoneLink.working() && time % 40 == 1) BaritoneLink.command("goto " + h.pos().getX() + " " + h.pos().getY() + " " + h.pos().getZ()); return 0; }
        if (had >= 0 && p.getInventory().countItem(full) > had) { had = -1; if (!last) { clicks = 0; time = 0; return 1; } pool = null; home = true; time = 0; return 0; }
        if (had < 0) had = p.getInventory().countItem(full);
        if (pool == null) { if (!find(p, lava) ) { quit(); return -1; } time = clicks = 0; RunLog.add("Going to scoop " + (lava ? "lava" : "water") + " at " + pool.toShortString()); }
        Shift.note = "scooping " + (lava ? "lava" : "water"); var f = p.level().getFluidState(pool);
        if (p.level().isLoaded(pool) && !(f.isSource() && p.level().getBlockState(pool).is(lava ? Blocks.LAVA : Blocks.WATER)) || time > 20 * 75 || clicks > 6) { bad.add(pool); pool = null; BaritoneLink.command("cancel"); if (bad.size() > 4) { quit(); return -1; } return 0; }
        if (p.blockPosition().distSqr(stand) > 1.5 || Math.abs(p.getY() - stand.getY()) > 1.1) { if (time % 200 == 1 || !BaritoneLink.working() && time % 40 == 1) BaritoneLink.command("goto " + stand.getX() + " " + stand.getY() + " " + stand.getZ()); return 0; }
        if (BaritoneLink.working()) { BaritoneLink.command("cancel"); return 0; } if (wait > 0) { wait--; return 0; } if (!Crops.hold(p, s -> s.is(Items.BUCKET))) return 0;
        Fighter.look(p, Vec3.atLowerCornerWithOffset(pool, 0.5, 0.7, 0.5)); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround())); Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND); p.swing(InteractionHand.MAIN_HAND); wait = 12 + 2 * Lag.gap(); clicks++; return 0;
    }
    /** The closest pool with open air above and firm ground to stand on. Not the player's own lava, and only water that refills itself. */
    private static boolean find(LocalPlayer p, boolean lava) {
        var l = p.level(); Block want = lava ? Blocks.LAVA : Blocks.WATER; Home.Spot h = Home.spot(); double top = 1e9; int cx = p.chunkPosition().x, cz = p.chunkPosition().z; BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();
        for (int x = cx - 6; x <= cx + 6; x++) for (int z = cz - 6; z <= cz + 6; z++) {
            if (!(l.getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk c)) continue;
            for (int i = 0; i < c.getSections().length; i++) { var s = c.getSections()[i]; if (s.hasOnlyAir() || !s.getStates().maybeHas(k -> k.is(want))) continue; int y0 = c.getSectionYFromSectionIndex(i) << 4;
                for (int q = 0; q < 4096; q++) { var st = s.getBlockState(q & 15, q >> 8, q >> 4 & 15); if (!st.is(want) || !st.getFluidState().isSource()) continue; b.set((x << 4) + (q & 15), y0 + (q >> 8), (z << 4) + (q >> 4 & 15));
                    double d = Math.sqrt(b.distSqr(p.blockPosition())) + 2 * Math.max(0, p.getY() - b.getY() - 6); if (d >= top || d > 140 || bad.contains(b) || !l.getBlockState(b.above()).isAir()) continue;
                    if (lava && h != null && h.here(p) && b.closerThan(h.pos(), 12)) continue; if (!lava) { int n = 0; for (Direction e : Direction.Plane.HORIZONTAL) { var o = l.getFluidState(b.relative(e)); if (o.isSource() && l.getBlockState(b.relative(e)).is(want)) n++; } if (n < 2) continue; }
                    BlockPos at = spot(p, b, lava); if (at == null) continue; top = d; pool = b.immutable(); stand = at; } } }
        return pool != null;
    }
    /** Two blocks away from lava, right next to water, with a clear view */
    private static BlockPos spot(LocalPlayer p, BlockPos b, boolean lava) {
        for (Direction d : Direction.Plane.HORIZONTAL) { boolean ok = true; for (int i = 1; i <= (lava ? 2 : 1); i++) { BlockPos g = b.relative(d, i); ok &= p.level().getBlockState(g).isCollisionShapeFullBlock(p.level(), g) && p.level().getBlockState(g.above()).getCollisionShape(p.level(), g.above()).isEmpty() && p.level().getFluidState(g.above()).isEmpty() && p.level().getBlockState(g.above(2)).getCollisionShape(p.level(), g.above(2)).isEmpty(); } if (ok) return b.relative(d, lava ? 2 : 1).above(); } return null;
    }
}
