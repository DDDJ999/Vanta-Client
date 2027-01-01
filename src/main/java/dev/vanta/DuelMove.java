package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.Vec3;

/** Getting around: bridges, edges, falls, water and wings. */
final class DuelMove {
    static int placed; private static int rest; private static Vec3 way = Vec3.ZERO;
    private static boolean down() { return Minecraft.getInstance().options.keyShift.isDown(); }
    static void reset() { rest = 0; }
    static void tick(LocalPlayer p) {
        if (p.getAbilities().flying || p.isPassenger()) return; var o = Minecraft.getInstance().options;
        if (Duel.SPRINT.get() && o.keyUp.isDown() && !p.isShiftKeyDown() && !p.isUsingItem() && !p.horizontalCollision && p.getFoodData().getFoodLevel() > 6) p.setSprinting(true);
        if (Duel.SOFT.get() && !p.isFallFlying() && p.fallDistance > 2.4f) { p.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true)); p.fallDistance = 0; }
        if (Duel.WATER.get() && !down() && !p.isFallFlying()) { var l = p.level(); Vec3 v = p.getDeltaMovement(); boolean in = l.getFluidState(p.blockPosition()).is(FluidTags.WATER), under = l.getFluidState(BlockPos.containing(p.position().subtract(0, 0.15, 0))).is(FluidTags.WATER);
            if (in && v.y < 0.12) p.setDeltaMovement(v.x, 0.12, v.z); else if (under && v.y < 0) { p.setDeltaMovement(v.x, 0, v.z); p.setOnGround(true); p.fallDistance = 0; } }
        if (Duel.WINGS.get() && p.isFallFlying()) { Vec3 v = p.getDeltaMovement(), w = p.getLookAngle(); if (o.keyUp.isDown() && v.length() < 1.6) p.setDeltaMovement(v.add(w.scale(0.07))); if (o.keyJump.isDown()) p.setDeltaMovement(p.getDeltaMovement().add(0, 0.06, 0)); }
        if (Duel.BRIDGE.get()) bridge(p);
    }
    private static void bridge(LocalPlayer p) {
        if (rest > 0) { rest--; return; } if (!Gear.handsFree(p) || down() || Minecraft.getInstance().screen != null) return; int s = Duel.hotbar(p, x -> Gear.BUILDING.contains(x.getItem()) && x.getItem() instanceof BlockItem); if (s < 0) return;
        Vec3 v = p.getDeltaMovement(); BlockPos now = BlockPos.containing(p.getX(), p.getY() - 0.6, p.getZ()), soon = BlockPos.containing(p.getX() + v.x * 2 + way.x * 0.5, p.getY() - 0.6, p.getZ() + v.z * 2 + way.z * 0.5); boolean up = Minecraft.getInstance().options.keyJump.isDown() && v.horizontalDistance() < 0.08;
        if (up && p.level().getBlockState(now).canBeReplaced() && v.y < 0.1 && !p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(now))) { if (Duel.place(p, now, s)) placed++; return; }
        for (BlockPos b : new BlockPos[]{now, soon}) { if (!p.level().getBlockState(b).canBeReplaced()) continue; BlockPos q = b; if (!Duel.place(p, q, s)) { q = new BlockPos(b.getX(), b.getY(), now.getZ()); if (!p.level().getBlockState(q).canBeReplaced() || !Duel.place(p, q, s)) { q = new BlockPos(now.getX(), b.getY(), b.getZ()); if (!p.level().getBlockState(q).canBeReplaced() || !Duel.place(p, q, s)) continue; } } placed++; return; }
    }
    /** At the edge it counts as sneaking, and nobody walks off an edge while sneaking. */
    static void steer(LocalPlayer p, Input in) {
        float y = p.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD; way = new Vec3(net.minecraft.util.Mth.cos(y) * in.leftImpulse - net.minecraft.util.Mth.sin(y) * in.forwardImpulse, 0, net.minecraft.util.Mth.cos(y) * in.forwardImpulse + net.minecraft.util.Mth.sin(y) * in.leftImpulse).normalize();
        if (!Duel.EDGE.get() && !Duel.BRIDGE.get() || !p.onGround() || in.jumping || p.getAbilities().flying || in.forwardImpulse == 0 && in.leftImpulse == 0) return; Vec3 v = p.getDeltaMovement(); double k = 1.5;
        if (p.level().noCollision(p, p.getBoundingBox().move(v.x * k, -0.7, v.z * k))) in.shiftKeyDown = true;
    }
}
