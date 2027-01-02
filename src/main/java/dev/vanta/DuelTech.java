package dev.vanta;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;

/** Fighting the way good players do it: hit at full charge, let go of W, stay just out of their reach, go in again. Timings were measured from a video with the keys on screen. */
final class DuelTech {
    /** Ticks since the last hit, and how the next one should land */
    private static int since = 99, side = 1, swap, waited, broke = 99, webbed = -999, thrown = -999, sneer; private static boolean up, got;
    static boolean log; private static double low, high; static float fell; static int lost; static int sprints, crits, ups, breaks, blocks, resets, webs, smashes;
    static float forward, strafe; static boolean jump, sprint;
    static void reset() { since = 99; broke = 99; up = false; swap = waited = 0; lower(); }
    private static boolean raised;
    /** Shield down again, but only when it was this code that put it up */
    static void lower() { var mc = Minecraft.getInstance(); if (raised) { mc.options.keyUse.setDown(false); if (mc.player != null && mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player); } raised = false; }
    private static void sprint(LocalPlayer p, boolean on) { if (p.isSprinting() == on) return; p.setSprinting(on); p.connection.send(new ServerboundPlayerCommandPacket(p, on ? ServerboundPlayerCommandPacket.Action.START_SPRINTING : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING)); }
    private static Vec3 aim(LocalPlayer p, Player t) { var b = t.getBoundingBox(); return new Vec3((b.minX + b.maxX) / 2, Mth.clamp(p.getEyeY(), b.minY + 0.1, b.maxY - 0.15), (b.minZ + b.maxZ) / 2); }
    private static void swing(LocalPlayer p, Player t) { Fighter.hit(Minecraft.getInstance(), p, t); p.swing(InteractionHand.MAIN_HAND); Duel.hits++; }
    private static boolean axe(Player t) { return t.getMainHandItem().getItem() instanceof AxeItem; }

    private static Player whom; private static Vec3 was = Vec3.ZERO; private static double before, closing; private static int last; static int style = 2; private static boolean ready;
    /** Where the other one really is by now. What's drawn on screen glides three ticks behind. */
    static AABB real(Player t) { return t.getBoundingBox().move(t.lerpTargetX() - t.getX(), t.lerpTargetY() - t.getY(), t.lerpTargetZ() - t.getZ()); }
    static double gap(Vec3 e, AABB b) { return e.distanceTo(new Vec3(Mth.clamp(e.x, b.minX, b.maxX), Mth.clamp(e.y, b.minY, b.maxY), Mth.clamp(e.z, b.minZ, b.maxZ))); }
    private static Vec3 point(Vec3 e, AABB b) { double k = 0.05; return new Vec3(Mth.clamp(e.x, b.minX + k, b.maxX - k), Mth.clamp(e.y, b.minY + k, b.maxY - k), Mth.clamp(e.z, b.minZ + k, b.maxZ - k)); }

    static void tick(LocalPlayer p, Player t, double seen) {
        since++; broke++; forward = strafe = 0; jump = sprint = false; var inv = p.getInventory(); double reach = p.entityInteractionRange(); AABB box = real(t); Vec3 at = new Vec3(t.lerpTargetX(), t.lerpTargetY(), t.lerpTargetZ()); if (t != whom) { whom = t; was = at; before = 9; } Vec3 step = at.subtract(was); was = at; if (step.lengthSqr() < 1) box = box.move(step.x, 0, step.z); // a hit takes a tick to arrive, by then they're one step further
        double d = gap(p.getEyePosition(), box); closing = closing * 0.6 + Mth.clamp(before - d, -1, 1) * 0.4; before = d; double eta = d <= reach ? 0 : (d - reach) / Math.max(0.08, closing);
        boolean hurt = p.hurtTime > last; last = p.hurtTime; if (hurt) got = true; Fighter.look(p, d < 0.3 ? box.getCenter() : point(p.getEyePosition(), box));
        if (stuck(p)) return; if (p.tickCount % 20 == 0 && !raised && p.getHealth() > p.getMaxHealth() * 0.4f && p.getOffhandItem().isEmpty()) Trip.shield(p);
        if (mace(p, t, d, box)) return;
        // somebody with a shield: the axe stays in the hand until it's open, then the sword. Changing back and forth would empty the charge every time
        boolean shielded = t.getOffhandItem().getItem() instanceof ShieldItem || t.getMainHandItem().getItem() instanceof ShieldItem; int ax = shielded && broke > 95 ? Duel.hotbar(p, x -> x.getItem() instanceof AxeItem && Gear.works(x)) : -1;
        int s = ax >= 0 ? ax : shielded && broke <= 95 ? sword(p, t) : blade(p, t); if (inv.selected != s) inv.selected = s;
        if (ax >= 0 && t.isBlocking() && d < reach - 0.02 && p.getMainHandItem() == inv.getItem(ax)) { lower(); if (!ready) { ready = true; } else { swing(p, t); breaks++; broke = 0; since = 6; ready = false; return; } }
        float delay = Math.max(1, p.getCurrentItemAttackStrengthDelay()), full = p.getAttackStrengthScale(0.5f); int left = full >= 0.92f ? 0 : Mth.ceil((0.92f - full) * delay);
        // the shield goes up right after the own hit and comes down before the next
        boolean shield = p.getOffhandItem().getItem() instanceof ShieldItem && !p.getCooldowns().isOnCooldown(p.getOffhandItem().getItem());
        if (raised && (left <= 1 || d > 5.5 || axe(t) || !p.isUsingItem())) lower();
        if (shield && Coach.now.guard() && !raised && !p.isUsingItem() && left >= 7 && d < 5 && !axe(t)) { if (Minecraft.getInstance().gameMode.useItem(p, InteractionHand.OFF_HAND).consumesAction()) { raised = true; blocks++; Minecraft.getInstance().options.keyUse.setDown(true); } }
        boolean web = web(p, t, d);
        boolean open = p.level().noCollision(p, p.getBoundingBox().move(0, 0.6, 0)) && !p.isInWater() && !p.onClimbable(), air = !p.onGround(), falls = air && p.fallDistance > 0, held = web || broke < 90 && !t.isBlocking();
        if (hurt && !air && since > 2) { jump = true; resets++; } // jumping the moment a hit lands takes most of the push away
        // where to stand
        if (since <= 3) { forward = d < 2.9 && Duel.safe(p, -1, 0) ? -1 : 0; if (since == 1 && p.getRandom().nextInt(3) > 0) side = -side; }
        else if (since <= 5 && left > 1) forward = 0;
        else if (web && left > 4) { forward = d < reach + 0.4 && Duel.safe(p, -1, 0) ? -1 : 0; } else if (left > (Coach.now.press() ? 8 : 5)) { double far = Coach.now.space(); if (d < reach + 0.5 + far) forward = Duel.safe(p, -1, 0) ? -1 : 0; else if (d > reach + 1.5 + far) go(p, d); }
        else go(p, d);
        if (since % 23 == 22 && p.getRandom().nextBoolean()) side = -side;
        if (Duel.CIRCLE.get() && d < 6) { if (p.horizontalCollision || !Duel.safe(p, 0, side)) side = -side; strafe = Duel.safe(p, 0, side) ? side * (d > reach ? 0.9f : 0.6f) : 0; }
        // the jump: early, so the hit lands on the way down for half as much again, or late for an uppercut that throws them up
        boolean crit = Duel.CRIT.get() && open && (style == 2 || style == 1 && (held || d < 2.3)) && !(t.isBlocking());
        double when = Math.max(left, eta); if (crit && !air && when <= 8.5 && when >= (held ? 0 : 5) && d < reach + 3.5) jump = true; else if (!crit && open && !air && !up && left <= 3 && d < reach + 0.6 && since > 5 && sneer % 3 == 2) { jump = true; up = true; ups++; }
        if (left > 0 || d > reach - 0.02 || p.isUsingItem() && !raised) return;
        // rising and about to fall: worth a moment, unless they'd get away or hit first
        if (crit && air && !falls && waited < 6 && d < reach - 0.5 && (held || t.getAttackStrengthScale(0) < 0.7f || style == 2 && p.getDeltaMovement().y < 0.1)) { waited++; return; }
        if (t.hurtTime > 1 && t.hurtTime < 9 && waited < 10) { waited++; return; } // a hit in that half second would be lost
        lower(); waited = 0; if (falls) { sprint(p, false); crits++; Duel.crits++; } else { sprint(p, true); sprints++; }
        swing(p, t); since = 0; up = false; got = false; sneer++;
    }
    /** The weapon it starts with stays in the hand unless another is clearly better: every change empties the charge */
    private static int blade(LocalPlayer p, Player t) { int i = Duel.hotbar(p, x -> x.getItem() instanceof SwordItem && Gear.works(x)); return i >= 0 ? i : Fighter.bestWeapon(p, t); }
    /** In a cobweb nobody gets away: cut it first */
    private static boolean stuck(LocalPlayer p) {
        for (BlockPos b : new BlockPos[]{p.blockPosition(), p.blockPosition().above()}) if (p.level().getBlockState(b).is(net.minecraft.world.level.block.Blocks.COBWEB)) { lower(); int s = Duel.hotbar(p, x -> x.is(Items.SHEARS) || x.getItem() instanceof SwordItem); if (s >= 0) p.getInventory().selected = s; Fighter.look(p, Vec3.atCenterOf(b)); var g = Minecraft.getInstance().gameMode; if (!b.equals(cutting)) { cutting = b; g.startDestroyBlock(b, net.minecraft.core.Direction.UP); } else g.continueDestroyBlock(b, net.minecraft.core.Direction.UP); p.swing(InteractionHand.MAIN_HAND); return true; }
        cutting = null; return false;
    }
    private static BlockPos cutting;
    private static void go(LocalPlayer p, double d) { boolean go = Duel.CHASE.get() || d < 5 || d < 9 && since < 200; if (go && Duel.safe(p, 1, 0)) { forward = 1; sprint = true; if (p.horizontalCollision && p.onGround()) jump = true; } }
    private static int sword(LocalPlayer p, Player t) { int i = Duel.hotbar(p, x -> x.getItem() instanceof SwordItem && Gear.works(x)); return i >= 0 ? i : Fighter.bestWeapon(p, t); }

    /** A cobweb at their feet holds them for a few critical hits */
    private static boolean web(LocalPlayer p, Player t, double d) {
        BlockPos b = t.blockPosition(); if (p.level().getBlockState(b).is(net.minecraft.world.level.block.Blocks.COBWEB)) return true;
        if (!Duel.WEB.get() || closing > -0.05 || d > 4.2 || t.getHealth() > t.getMaxHealth() * 0.6f || p.tickCount - webbed < 160 && p.tickCount >= webbed || !t.onGround() || p.isUsingItem() || b.equals(p.blockPosition())) return false; int s = Duel.hotbar(p, x -> x.is(Items.COBWEB)); if (s < 0) return false;
        if (Duel.place(p, b, s)) { webbed = p.tickCount; webs++; return true; } return false;
    }
    /** Up on a wind charge, down on them with the mace: the higher, the harder */
    /** Coming down on somebody: the fall counts for the mace, so it's only softened right above the floor */
    static boolean diving(LocalPlayer p) { int ago = p.tickCount - thrown; return Duel.foe != null && ago >= 0 && ago < 90 && p.getY() - from > 1.7; } private static double from;
    private static boolean mace(LocalPlayer p, Player t, double d, AABB box) {
        if (!Duel.MACE.get()) return false; int m = Duel.hotbar(p, x -> x.is(Items.MACE) && Gear.works(x)); if (m < 0) return false; var inv = p.getInventory();
        int ago = p.tickCount - thrown; if (thrown > 0 && ago > 6 && p.onGround()) { lost++; if (log) RunLog.add(String.format(Locale.ROOT, "mace missed: up %.1f, closest %.1f, %d ticks", high - p.getY(), low, ago)); } if (ago < 0 || ago > 6 && p.onGround()) thrown = -999; boolean flying = ago >= 0 && ago < 90;
        if (flying && !p.onGround()) {
            double flat = Math.hypot(box.getCenter().x - p.getX(), box.getCenter().z - p.getZ()); forward = flat > 0.6 ? 1 : 0; p.setSprinting(flat > 1.5); low = Math.min(low, d); high = Math.max(high, p.getY()); sprint = false; lower();
            if (p.getDeltaMovement().y < 0 && high - p.getY() > 1.5) { // counted here: after a wind charge the game itself doesn't
                if (d > p.entityInteractionRange() - 0.05) { inv.selected = m; return true; } // in the hand before they're in reach, so it's ready
                { inv.selected = m; sprint(p, false); fell += high - p.getY(); swing(p, t); smashes++; Duel.crits++; thrown = -999; since = 0; return true; } }
            return true;
        }
        int w = Duel.hotbar(p, x -> x.is(Items.WIND_CHARGE)); if (w < 0 || !p.onGround() || d > 6.5 || d < 2.5 || thrown > 0 || p.getCooldowns().isOnCooldown(Items.WIND_CHARGE) || p.getHealth() < 6) return false;
        for (int i = 2; i < 9; i++) if (!p.level().getBlockState(p.blockPosition().above(i)).getCollisionShape(p.level(), p.blockPosition().above(i)).isEmpty()) return false; // no room above
        lower(); p.setXRot(90); inv.selected = w; if (Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND).consumesAction()) { thrown = p.tickCount; jump = true; low = 99; high = from = p.getY(); } return true;
    }
}
