package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;

/** Deals with mobs that hurt from a distance: shoots back, runs them down, or gets out of their sight. */
final class Ranged {
    private static LivingEntity foe; private static int time, slow, draw = -1, old = -1; private static double best; private static boolean running;
    private static final Map<UUID, Integer> leave = new HashMap<>();
    static int shots;

    static void reset() { leave.clear(); stop(Minecraft.getInstance().player); }
    static String debug() { var p = Minecraft.getInstance().player; return foe == null ? "none, left " + leave.size() : foe.getName().getString() + " d " + (int) foe.distanceTo(p) + " t " + time + " slow " + slow + " run " + running + " ok " + reachable(p) + " draw " + draw; }
    static boolean busy() { return foe != null; }
    static boolean shooter(LivingEntity e) { return e instanceof RangedAttackMob || e instanceof Blaze || e instanceof Ghast || e.getMainHandItem().getItem() instanceof ProjectileWeaponItem; }

    /** The archer that matters most: one that's after the player and can see it. */
    private static LivingEntity find(LocalPlayer p) {
        LivingEntity out = null; double top = 1e9;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(24, 14, 24), e -> e != p && shooter(e) && Fighter.hostile(e))) {
            if (leave.getOrDefault(e.getUUID(), 0) > p.tickCount || !p.hasLineOfSight(e)) continue;
            if (!Fighter.attacked(e) && !(e instanceof Mob m && m.isAggressive()) && e.distanceTo(p) > 12) continue;
            double d = e.distanceTo(p) - (Fighter.attacked(e) ? 8 : 0);
            if (d < top) { top = d; out = e; }
        }
        return out;
    }

    /** True while it's using the player. Runs when nothing is in reach of the sword. */
    static boolean tick(LocalPlayer p) {
        if (!Fighter.RANGED.get()) { if (foe != null) stop(p); return false; }
        if (foe != null && (!foe.isAlive() || foe.isRemoved() || foe.distanceTo(p) > 30 || !Fighter.hostile(foe))) stop(p);
        if (foe != null && !p.hasLineOfSight(foe)) { if (++slow > 25) stop(p); } // it lost sight of us too
        if (foe == null) {
            if (p.tickCount % 4 != 0 || !Gear.handsFree(p)) return false;
            foe = find(p); if (foe == null) return false;
            time = slow = 0; best = 1e9; draw = -1; old = p.getInventory().selected;
        }
        time++;
        Fighter.setPause(true);
        double d = foe.distanceTo(p);
        int bow = bow(p);
        if (bow >= 0 && d > 4) { run(false); shoot(p, bow); if (time > 400) giveUp(p); return true; }
        if (draw >= 0) letGo(p, false);
        if (reachable(p) && time < 200) {
            if (d < best - 0.5) { best = d; slow = 0; } else if (++slow > 30) { giveUp(p); return false; }
            Fighter.look(p, foe.position().add(0, foe.getBbHeight() * 0.5, 0));
            run(true);
            if (p.horizontalCollision && p.onGround() || time % 9 == 0 && p.onGround() && d > 5) p.jumpFromGround(); // hopping about makes it hard to hit
            return true;
        }
        run(false);
        if (Guard.cover(p, foe)) return true;
        giveUp(p);
        return false;
    }
    private static void giveUp(LocalPlayer p) { if (foe != null) leave.put(foe.getUUID(), p.tickCount + 160); stop(p); }
    static void stop(LocalPlayer p) {
        run(false);
        if (p != null && draw >= 0) letGo(p, false);
        if (p != null && foe != null && old >= 0) p.getInventory().selected = old;
        foe = null; draw = -1; old = -1;
    }
    private static void run(boolean on) { if (on == running) return; running = on; var o = Minecraft.getInstance().options; o.keyUp.setDown(on); o.keySprint.setDown(on); }

    /** A straight run with floor all the way: no lava, no drops, nothing taller than a block. */
    private static boolean reachable(LocalPlayer p) {
        if (foe instanceof FlyingMob || foe.distanceTo(p) > 20 || Math.abs(foe.getY() - p.getY()) > 5) return false;
        Vec3 way = foe.position().subtract(p.position()); double n = Math.max(1, way.horizontalDistance()); int y = p.getBlockY(); var l = p.level();
        for (double i = 1; i < n - 1; i++) {
            BlockPos.MutableBlockPos b = BlockPos.containing(p.getX() + way.x / n * i, y, p.getZ() + way.z / n * i).mutable();
            if (solid(p, b)) { b.move(0, 1, 0); if (solid(p, b)) return false; y++; } // a step up
            else { int down = 0; while (!solid(p, b.below()) && down < 4) { if (l.getFluidState(b).is(FluidTags.LAVA) || l.getFluidState(b.below()).is(FluidTags.LAVA)) return false; b.move(0, -1, 0); down++; } if (down >= 4) return false; y -= down; }
            if (solid(p, b.above())) return false;
        }
        return true;
    }
    private static boolean solid(LocalPlayer p, BlockPos b) { return !p.level().getBlockState(b).getCollisionShape(p.level(), b).isEmpty(); }

    // ---------------------------------------------------------------- the bow

    private static int bow(LocalPlayer p) {
        boolean arrows = p.getInventory().items.stream().anyMatch(s -> s.getItem() instanceof ArrowItem) || p.getOffhandItem().getItem() instanceof ArrowItem;
        for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (s.getItem() instanceof BowItem && Gear.works(s) && (arrows || Port.level(net.minecraft.world.item.enchantment.Enchantments.INFINITY, s) > 0 && arrows)) return i; }
        return -1;
    }
    private static void shoot(LocalPlayer p, int slot) {
        if (slot >= 9) { if (Gear.handsFree(p)) Gear.click(p, p.inventoryMenu, slot, 7, ClickType.SWAP); return; }
        if (p.getInventory().selected != slot) { if (draw >= 0) letGo(p, false); p.getInventory().selected = slot; return; }
        aim(p);
        var mc = Minecraft.getInstance();
        if (draw < 0) { mc.gameMode.useItem(p, InteractionHand.MAIN_HAND); draw = 0; return; }
        mc.options.keyUse.setDown(true);
        if (!p.isUsingItem() && draw > 3) { letGo(p, false); return; }
        if (++draw > 21 && p.hasLineOfSight(foe)) { letGo(p, true); shots++; }
    }
    private static void letGo(LocalPlayer p, boolean fire) {
        var mc = Minecraft.getInstance(); mc.options.keyUse.setDown(false);
        if (p.isUsingItem()) {
            if (!fire) p.getInventory().selected = (p.getInventory().selected + 1) % 9; // changing slots lets the string go without a shot
            else { p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround())); mc.gameMode.releaseUsingItem(p); }
        }
        draw = -1;
    }
    /** Where to point a fully drawn bow: works out the arrow's arc and how far the mob will have moved. */
    private static void aim(LocalPlayer p) {
        Vec3 eye = p.getEyePosition().subtract(0, 0.1, 0), at = foe.position().add(0, foe.getBbHeight() * 0.6, 0), v = foe.position().subtract(foe.xo, foe.yo, foe.zo);
        double t = eye.distanceTo(at) / 2.8; Vec3 to = at.add(v.x * t, foe.onGround() ? 0 : v.y * t, v.z * t).subtract(eye);
        double h = to.horizontalDistance(), pitch = Math.atan2(to.y, h);
        for (int k = 0; k < 12; k++) { double miss = to.y - height(pitch, h); if (Math.abs(miss) < 0.05) break; pitch += Math.atan2(miss, Math.max(1, h)) * 0.9; }
        p.setYRot((float) (Mth.atan2(to.z, to.x) * (180 / Math.PI)) - 90f); p.setXRot((float) Mth.clamp(-Math.toDegrees(pitch), -90, 90));
    }
    /** How high an arrow is after flying this far: 3 blocks a tick, slowed by 1% and pulled down 0.05 each tick */
    static double height(double pitch, double far) {
        double x = 0, y = 0, vx = Math.cos(pitch) * 3, vy = Math.sin(pitch) * 3;
        for (int i = 0; i < 80; i++) { if (x + vx >= far) return y + vy * (far - x) / Math.max(1e-6, vx); x += vx; y += vy; vx *= 0.99; vy = vy * 0.99 - 0.05; }
        return y;
    }
    /** Ghast fireballs can be hit back. */
    static Entity fireball(LocalPlayer p) {
        for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(4), e -> e instanceof AbstractHurtingProjectile && e.isPickable())) { Vec3 v = e.getDeltaMovement(); if (v.dot(p.position().subtract(e.position())) > 0) return e; }
        return null;
    }
}
