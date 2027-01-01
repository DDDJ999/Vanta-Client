package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** Walking around a field or a pen: no digging, no bridging and no jumping across, which would trample farmland. */
final class Feet {
    private static BlockPos goal, stand; private static int walk, idle, soft; private static final Set<BlockPos> useless = new HashSet<>();
    static void soft() { letGo();
        if (soft++ % 20 != 0) return; Base.gentle(true);
        for (String s : new String[]{"allowParkour", "allowParkourPlace", "allowParkourAscend"}) Terrain.lend(s, false);
    }
    static void stop() { goal = stand = null; walk = idle = 0; useless.clear(); if (BaritoneLink.working()) BaritoneLink.command("cancel"); }
    /** Done with all of it. What was lent is given back by the shift. */
    static void release() { letGo(); goal = stand = null; useless.clear(); soft = 0; Base.gentle(false); }

    private static boolean open(LocalPlayer p, BlockPos b) { var s = p.level().getBlockState(b); return s.getCollisionShape(p.level(), b).isEmpty() && s.getFluidState().isEmpty() && !(s.getBlock() instanceof SweetBerryBushBlock) && !(s.getBlock() instanceof BaseFireBlock); }
    /** Nothing solid in between. Other plants don't count. */
    static boolean clear(LocalPlayer p, Vec3 eye, BlockPos b) { var h = p.level().clip(new ClipContext(eye, Vec3.atCenterOf(b), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)); return h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(b); }
    /** Walks to where this block can be reached from. 1 = there, 0 = on the way, -1 = no way. */
    static int go(LocalPlayer p, BlockPos b) {
        if (!b.equals(goal)) { goal = b.immutable(); stand = null; useless.clear(); walk = idle = 0; }
        if (stand == null) {
            double top = 1e9; Vec3 to = Vec3.atCenterOf(b);
            for (BlockPos s : BlockPos.betweenClosed(b.offset(-3, -2, -3), b.offset(3, 1, 3))) {
                if (useless.contains(s) || !open(p, s) || !open(p, s.above()) || open(p, s.below()) || p.level().getBlockState(s.below()).getBlock() instanceof CactusBlock || p.level().getBlockState(s.below()).getBlock() instanceof MagmaBlock || p.level().getBlockState(s.below()).getBlock() instanceof FenceBlock) continue;
                Vec3 eye = Vec3.atBottomCenterOf(s).add(0, 1.62, 0); double far = eye.distanceTo(to); if (far > 3.7 || !clear(p, eye, b)) continue;
                boolean prick = false; for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) prick |= p.level().getBlockState(s.relative(d)).getBlock() instanceof CactusBlock;
                double v = Vec3.atBottomCenterOf(s).distanceTo(p.position()) + far * 0.4 + (p.level().getBlockState(s.below()).getBlock() instanceof FarmBlock ? 1 : 0) + (prick ? 4 : 0); if (v < top) { top = v; stand = s.immutable(); }
            }
            if (stand == null || useless.size() > 4) return -1; walk = idle = 0;
        }
        return step(p);
    }
    private static boolean steering;
    private static void letGo() { if (steering) { steering = false; net.minecraft.client.Minecraft.getInstance().options.keyUp.setDown(false); } }
    /** The last few steps straight ahead, for ground Baritone won't walk on, such as soul sand. Never jumps, and stops at an edge, at water and at cactus. */
    static boolean steer(LocalPlayer p, Vec3 to) {
        Vec3 d = to.subtract(p.position()); double n = d.horizontalDistance(); if (n > 4 || n < 0.1 || Math.abs(d.y) > 0.7 || !p.onGround()) return false;
        for (double k = 0.6; k < n + 0.3; k += 0.4) {
            BlockPos b = BlockPos.containing(p.getX() + d.x / n * k, p.getY() + 0.3, p.getZ() + d.z / n * k); if (!open(p, b) || !open(p, b.above()) || open(p, b.below())) return false;
            for (var e : net.minecraft.core.Direction.Plane.HORIZONTAL) if (p.level().getBlockState(b.relative(e)).getBlock() instanceof CactusBlock) return false;
        }
        if (BaritoneLink.working()) BaritoneLink.command("cancel"); goal = null; Fighter.look(p, to.add(0, 1, 0)); steering = true; net.minecraft.client.Minecraft.getInstance().options.keyUp.setDown(true); return true;
    }
    /** Walks right onto this spot. */
    static int to(LocalPlayer p, BlockPos b) {
        if (!b.equals(goal)) { goal = b.immutable(); useless.clear(); walk = idle = 0; } stand = goal;
        int r = step(p); if (stand == null) { goal = null; return -1; } return r;
    }
    private static int step(LocalPlayer p) {
        if (p.position().distanceTo(Vec3.atBottomCenterOf(stand)) < 0.7) { if (++idle > 20) { useless.add(stand); stand = null; } return 1; }
        idle = BaritoneLink.working() || walk < 5 ? 0 : idle + 1; if (idle > 30 || walk > 600) { useless.add(stand); stand = null; return useless.size() > 4 ? -1 : 0; }
        if (walk++ % 120 == 0) BaritoneLink.command("goto " + stand.getX() + " " + stand.getY() + " " + stand.getZ());
        return 0;
    }
}
