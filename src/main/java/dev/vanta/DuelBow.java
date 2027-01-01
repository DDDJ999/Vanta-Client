package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.*;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;

/** Shooting at somebody who moves, and not being where an arrow lands. */
final class DuelBow {
    private static int slot = -1, old = -1, drawn; private static Vec3 pace = Vec3.ZERO; private static Player last; static int shots;
    static void reset() { slot = old = -1; drawn = 0; last = null; }
    static int slot(LocalPlayer p) {
        int c = Duel.hotbar(p, s -> s.getItem() instanceof CrossbowItem && Gear.works(s) && (CrossbowItem.isCharged(s) || !p.getProjectile(s).isEmpty())); int b = Duel.hotbar(p, s -> s.getItem() instanceof BowItem && Gear.works(s) && !p.getProjectile(s).isEmpty());
        return b >= 0 ? b : c;
    }
    static void stop(LocalPlayer p) { if (slot < 0) return; if (p.isUsingItem() && p.getUseItem().getItem() instanceof ProjectileWeaponItem) { int s = p.getInventory().selected; p.getInventory().selected = s == 8 ? 0 : s + 1; p.stopUsingItem(); } /* another slot lets go without a shot */ Minecraft.getInstance().options.keyUse.setDown(false); if (old >= 0) p.getInventory().selected = old; reset(); }

    /** The pitch for a hit at this distance and height, or NaN when it doesn't get there. Also how long it flies. */
    static float pitch(double far, double up, double speed, int[] ticks) {
        double lo, hi, y; // flies it for a few angles and closes in on the flat one
        double best = Double.NaN; for (double a = -88.5; a <= 60; a += 1.5) { y = rise(far, speed, a, ticks); if (!Double.isNaN(y) && y >= up) { best = a; break; } } if (Double.isNaN(best)) return Float.NaN;
        lo = best - 1.5; hi = best; for (int i = 0; i < 14; i++) { double m = (lo + hi) / 2; y = rise(far, speed, m, ticks); if (!Double.isNaN(y) && y >= up) hi = m; else lo = m; } rise(far, speed, hi, ticks); return (float) -hi;
    }
    /** How high it is when it has gone that far */
    private static double rise(double far, double speed, double angle, int[] ticks) { double x = 0, y = 0, vx = Math.cos(Math.toRadians(angle)) * speed, vy = Math.sin(Math.toRadians(angle)) * speed; for (int i = 1; i < 120; i++) { if (x + vx >= far) { ticks[0] = i; return y + vy * (far - x) / Math.max(1e-6, vx); } x += vx; y += vy; vx *= 0.99; vy = vy * 0.99 - 0.05; } return Double.NaN; }
    /** Looks where the arrow has to go. False when it can't reach. */
    static boolean aim(LocalPlayer p, Player t, double speed) {
        Vec3 now = new Vec3(t.getX() - t.xo, 0, t.getZ() - t.zo); if (last != t) { last = t; pace = now; } pace = pace.scale(0.7).add(now.scale(0.3)); Vec3 eye = p.getEyePosition().subtract(0, 0.1, 0), at = t.position().add(0, t.getBbHeight() * 0.6, 0); /* an arrow also takes along how the shooter is moving */ Vec3 mine = new Vec3(p.getX() - p.xo, p.onGround() ? 0 : p.getY() - p.yo, p.getZ() - p.zo); int[] n = {(int) (eye.distanceTo(at) / speed)}; float x = 0; Vec3 q = at;
        for (int i = 0; i < 4; i++) { q = at.add(pace.scale(n[0] + 1)).subtract(mine.scale((1 - Math.pow(0.99, n[0])) * 100)); Vec3 v = q.subtract(eye); x = pitch(Math.sqrt(v.x * v.x + v.z * v.z), v.y, speed, n); if (Float.isNaN(x)) return false; }
        Vec3 v = q.subtract(eye); p.setYRot((float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90); p.setXRot(x); return true;
    }
    static boolean tick(LocalPlayer p, Player t) {
        int s = slot(p); if (s < 0 || !Gear.handsFree(p)) return false; if (slot != s) { if (old < 0) old = p.getInventory().selected; slot = s; drawn = 0; } p.getInventory().selected = s; ItemStack w = p.getInventory().getItem(s); var o = Minecraft.getInstance().options; var g = Minecraft.getInstance().gameMode;
        if (w.getItem() instanceof CrossbowItem) {
            if (CrossbowItem.isCharged(w)) { o.keyUse.setDown(false); if (!aim(p, t, 3.15)) return false; if (++drawn < 3) return true; drawn = 0; turn(p); g.useItem(p, InteractionHand.MAIN_HAND); shots++; return true; }
            aim(p, t, 3.15); o.keyUse.setDown(true); if (!p.isUsingItem()) g.useItem(p, InteractionHand.MAIN_HAND); else if (p.getTicksUsingItem() > CrossbowItem.getChargeDuration(w, p) + 2) { o.keyUse.setDown(false); g.releaseUsingItem(p); } return true;
        }
        if (!aim(p, t, 3)) return false; o.keyUse.setDown(true); if (!p.isUsingItem()) { g.useItem(p, InteractionHand.MAIN_HAND); return true; }
        if (p.getTicksUsingItem() >= 21) { turn(p); o.keyUse.setDown(false); g.releaseUsingItem(p); shots++; } return true;
    }
    /** The server shoots where it last saw the player look */
    private static void turn(LocalPlayer p) { p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround())); }

    static int dodged;
    static void dodge(LocalPlayer p, Input in) {
        AABB me = p.getBoundingBox().inflate(0.35);
        for (AbstractArrow a : p.level().getEntitiesOfClass(AbstractArrow.class, p.getBoundingBox().inflate(28))) {
            Vec3 v = a.getDeltaMovement(), at = a.position(); if (a.getOwner() == p || v.lengthSqr() < 0.2 || at.subtract(a.xo, a.yo, a.zo).lengthSqr() < 0.01) continue; boolean hit = false;
            for (int i = 0; i < 25 && !hit; i++) { Vec3 n = at.add(v); hit = me.clip(at, n).isPresent() || me.contains(at); at = n; v = v.scale(0.99).subtract(0, 0.05, 0); } if (!hit) continue;
            Vec3 w = a.getDeltaMovement(); float y = p.getYRot() * Mth.DEG_TO_RAD; Vec3 right = new Vec3(-Mth.cos(y), 0, -Mth.sin(y)), front = new Vec3(-Mth.sin(y), 0, Mth.cos(y)), out = new Vec3(-w.z, 0, w.x).normalize(); // straight across its path
            Vec3 off = p.position().subtract(a.position()); if (off.x * out.x + off.z * out.z < 0) out = out.scale(-1); float f = (float) out.dot(front), s = (float) out.dot(right); if (!Duel.safe(p, f, -s)) { f = -f; s = -s; if (!Duel.safe(p, f, -s)) return; }
            in.forwardImpulse = f; in.leftImpulse = -s; dodged++; return;
        }
    }
}
