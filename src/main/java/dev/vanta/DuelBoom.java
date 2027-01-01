package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** End crystals and respawn anchors: only where it hurts the other one a lot, the player little and the base not at all. */
final class DuelBoom {
    private static int next, shellAt; private static boolean told; static int blown;
    static void newWorld() { next = shellAt = 0; told = false; anchor = null; }
    static void idle() { anchor = null; }
    /** What an explosion there would do to somebody, armor counted */
    static float harm(LivingEntity e, Vec3 at, float power) { return harm(e, at, power, Explosion.getSeenPercent(at, e)); }
    private static float harm(LivingEntity e, Vec3 at, float power, float seen) {
        double r = power * 2, d = Math.sqrt(e.distanceToSqr(at)) / r; if (d > 1) return 0; double k = (1 - d) * seen; float n = (float) ((k * k + k) / 2 * 7 * r + 1); var l = e.level();
        if (e instanceof Player) switch (l.getDifficulty()) { case PEACEFUL -> { return 0; } case EASY -> n = Math.min(n / 2 + 1, n); case HARD -> n *= 1.5f; default -> { } }
        n = CombatRules.getDamageAfterAbsorb(e, n, l.damageSources().explosion(null, null), e.getArmorValue(), (float) e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS)); return CombatRules.getDamageAfterMagicAbsorb(n, Port.blast(e));
    }
    /** Worth it: more than a scratch for them, no danger for the player */
    private static double gain(LocalPlayer p, Player t, Vec3 at, float power) { return gain(p, harm(t, at, power), harm(p, at, power), t); }
    private static double gain(LocalPlayer p, float a, float b, Player t) { float left = p.getHealth() + p.getAbsorptionAmount(); return a < 4 && a < t.getHealth() || b > left - 5 || b > 10 || b > a * 1.2 ? -1 : a - b * 0.7; }
    private static boolean home(LocalPlayer p, BlockPos b) {
        var l = p.level(); boolean in = Base.inside(l, b, 7); if (in && !told) { told = true; Fighter.say("No explosions here, this is your base."); } return in;
    }
    static boolean tick(LocalPlayer p, Player t) {
        if (p.tickCount < next && next - p.tickCount < 100) return false; if (home(p, t.blockPosition()) || home(p, p.blockPosition()) || !p.level().getEntitiesOfClass(Player.class, t.getBoundingBox().inflate(9), x -> x != p && x != t && Duel.friendly(p, x)).isEmpty()) return false;
        return Duel.CRYSTAL.get() && crystal(p, t) || Duel.ANCHOR.get() && anchor(p, t);
    }
    private static boolean crystal(LocalPlayer p, Player t) {
        EndCrystal hit = null; double top = 0; for (EndCrystal c : p.level().getEntitiesOfClass(EndCrystal.class, p.getBoundingBox().inflate(6))) { if (Duel.gap(p, c) > p.entityInteractionRange()) continue; double g = gain(p, t, c.position(), 6); if (g > top) { top = g; hit = c; } }
        if (hit != null) { Fighter.hit(Minecraft.getInstance(), p, hit); p.swing(InteractionHand.MAIN_HAND); blown++; next = p.tickCount + 2; return true; }
        int s = Duel.hotbar(p, x -> x.is(Items.END_CRYSTAL)); if (s < 0) return false; BlockPos best = null; top = 0; var l = p.level(); BlockPos me = BlockPos.containing(p.getEyePosition());
        for (BlockPos b : BlockPos.betweenClosed(me.offset(-4, -4, -4), me.offset(4, 3, 4))) { var x = l.getBlockState(b); if (!x.is(Blocks.OBSIDIAN) && !x.is(Blocks.BEDROCK) || !fits(p, b)) continue; double g = gain(p, t, Vec3.atBottomCenterOf(b.above()), 6); if (g > top) { top = g; best = b.immutable(); } }
        if (best != null) { Vec3 v = Vec3.atBottomCenterOf(best.above()); Fighter.look(p, v); next = p.tickCount + 2; return Duel.use(p, new BlockHitResult(v, Direction.UP, best, false), s); }
        // nothing to put it on: bring the obsidian
        int o = Duel.hotbar(p, x -> x.is(Items.OBSIDIAN)); if (o < 0) return false; BlockPos f = t.blockPosition(); for (BlockPos b : BlockPos.betweenClosed(f.offset(-2, -1, -2), f.offset(2, 0, 2))) { if (!l.getBlockState(b).canBeReplaced() || !l.getBlockState(b.above()).isAir() || !l.getBlockState(b.above(2)).isAir() || !l.getEntities(null, new AABB(b).expandTowards(0, 2, 0)).isEmpty() || Vec3.atCenterOf(b).distanceTo(p.getEyePosition()) > p.blockInteractionRange() - 0.1 || Vec3.atBottomCenterOf(b.above()).distanceTo(p.getEyePosition()) > Math.min(p.blockInteractionRange(), p.entityInteractionRange() + 1.2)) continue; double g = gain(p, t, Vec3.atBottomCenterOf(b.above()), 6); if (g > top) { top = g; best = b.immutable(); } }
        if (best == null || !Duel.place(p, best, o)) return false; next = p.tickCount + 3; return true;
    }
    private static boolean fits(LocalPlayer p, BlockPos b) { var l = p.level(); BlockPos u = b.above(); return l.getBlockState(u).isAir() && Vec3.atBottomCenterOf(u).distanceTo(p.getEyePosition()) <= Math.min(p.blockInteractionRange(), p.entityInteractionRange() + 1.2) && l.getEntities(null, new AABB(u.getX(), u.getY(), u.getZ(), u.getX() + 1, u.getY() + 2, u.getZ() + 1)).isEmpty(); }

    private static BlockPos anchor; private static int tries;
    /** Gives up on this one, and doesn't put the next one down right away. */
    private static boolean drop(LocalPlayer p) { if (anchor != null) next = p.tickCount + 60; anchor = null; return false; }
    private static boolean anchor(LocalPlayer p, Player t) {
        var l = p.level(); if (l.dimensionType().respawnAnchorWorks()) return false; int a = Duel.hotbar(p, x -> x.is(Items.RESPAWN_ANCHOR)), g = Duel.hotbar(p, x -> x.is(Items.GLOWSTONE)), other = Duel.hotbar(p, x -> !x.is(Items.GLOWSTONE) && !(x.getItem() instanceof net.minecraft.world.item.BlockItem)); if (other < 0) return drop(p);
        if (anchor != null) { var s = l.getBlockState(anchor); Vec3 c = Vec3.atCenterOf(anchor); if (!s.is(Blocks.RESPAWN_ANCHOR) || ++tries > 20 || c.distanceTo(p.getEyePosition()) > p.blockInteractionRange()) { if (tries > 2) return drop(p); return true; }
            BlockHitResult h = new BlockHitResult(c, Direction.UP, anchor, false); next = p.tickCount + 2; if (s.getValue(RespawnAnchorBlock.CHARGE) == 0) return g >= 0 && Duel.use(p, h, g) || drop(p); Vec3 u = c.add(0, 0.55, 0); /* the block itself is gone when it goes off, but until then it hides everything behind it */ if (gain(p, harm(t, c, 5, Explosion.getSeenPercent(u, t)), harm(p, c, 5, 1), t) <= 0) return tries > 12 ? drop(p) : false; Duel.use(p, h, other); blown++; anchor = null; return true; }
        if (a < 0 || g < 0) return false; BlockPos best = null, f = t.blockPosition(); double top = 0;
        for (BlockPos b : BlockPos.betweenClosed(f.offset(-2, -1, -2), f.offset(2, 2, 2))) { if (!l.getBlockState(b).canBeReplaced() || !l.getEntities(null, new AABB(b)).isEmpty() || Vec3.atCenterOf(b).distanceTo(p.getEyePosition()) > p.blockInteractionRange() - 0.3) continue; double v = gain(p, t, Vec3.atCenterOf(b), 5); if (v > top) { top = v; best = b.immutable(); } }
        if (best == null || !Duel.place(p, best, a)) return false; anchor = best; tries = 0; next = p.tickCount + 2; return true;
    }
    /** Obsidian on all four sides of the feet, while there are crystals around or somebody holds one */
    static boolean shell(LocalPlayer p) {
        if (!p.onGround() || p.tickCount < shellAt && shellAt - p.tickCount < 100) return false; boolean need = !p.level().getEntitiesOfClass(EndCrystal.class, p.getBoundingBox().inflate(8)).isEmpty() || Duel.foe != null && (Duel.foe.getMainHandItem().is(Items.END_CRYSTAL) || Duel.foe.getOffhandItem().is(Items.END_CRYSTAL)); if (!need) return false;
        int s = Duel.hotbar(p, x -> x.is(Items.OBSIDIAN)); if (s < 0) return false; BlockPos f = p.blockPosition(); for (Direction d : Direction.Plane.HORIZONTAL) { BlockPos b = f.relative(d); if (!p.level().getBlockState(b).canBeReplaced() || !p.level().getEntities(null, new AABB(b)).isEmpty()) continue; if (Duel.place(p, b, s) || Duel.place(p, b.below(), s)) { shellAt = p.tickCount + 1; return true; } }
        shellAt = p.tickCount + 10; return false;
    }
}
