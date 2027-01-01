package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.tags.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** Puts itself out when it burns: beats out the flames it stands in, then a bucket of water at its feet and back into the bucket, or water that's close by. */
final class Douse {
    private static int burning, wait, tries, rest, walk; private static BlockPos poured, pool; static int outs;
    static String debug(LocalPlayer p) { return "burning " + burning + " wait " + wait + " tries " + tries + " rest " + rest + " poured " + poured + " pool " + pool + " walk " + walk + " scoops " + scoops + " at " + p.blockPosition() + " sel " + p.getInventory().selected + " " + p.getMainHandItem() + " fluid " + p.level().getFluidState(p.blockPosition()) + " pitch " + p.getXRot(); }
    static boolean busy() { return poured != null || pool != null; }
    static boolean walking() { return pool != null; }
    static void newWorld() { burning = wait = tries = rest = walk = 0; poured = pool = null; }
    private static int slot(LocalPlayer p, Item i) { for (int k = 0; k < 36; k++) if (p.getInventory().getItem(k).is(i)) return k; return -1; }
    private static boolean fire(BlockState s) { return s.is(BlockTags.FIRE); }
    /** True while it's at it. */
    static boolean tick(LocalPlayer p) {
        if (rest > 0) rest--; if (wait > 0) { wait--; return true; } /* or the miner takes the pickaxe back in between */ if (poured != null) return back(p);
        boolean hot = p.isOnFire() && !p.isInLava() && !p.fireImmune() && !p.hasEffect(MobEffects.FIRE_RESISTANCE) && !p.isCreative();
        if (!hot) { burning = 0; if (pool != null) { pool = null; walk = 0; BaritoneLink.command("cancel"); outs++; } return false; }
        if (++burning < 4) return false; if (burning % 200 == 0) tries = 0;
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-1, 0, -1), p.blockPosition().offset(1, 1, 1))) if (fire(p.level().getBlockState(b)) && b.distManhattan(p.blockPosition()) <= 2) { Minecraft.getInstance().gameMode.startDestroyBlock(b.immutable(), Direction.UP); p.swing(InteractionHand.MAIN_HAND); wait = 1; return true; }
        if (p.level().dimensionType().ultraWarm()) return false; // water is gone in a puff there
        if (pool != null) { if (++walk > 80) { pool = null; walk = 0; rest = 200; BaritoneLink.command("cancel"); return false; } return true; }
        if (rest > 0 || !Gear.handsFree(p)) return false;
        int s = slot(p, Items.WATER_BUCKET);
        if (s >= 0 && tries < 2 && p.onGround() && harmless(p)) {
            if (s >= 9) { Gear.click(p, p.inventoryMenu, s, 8, ClickType.SWAP); wait = 1; return true; } if (p.getInventory().selected != s) { p.getInventory().selected = s; wait = 1; return true; }
            tries++; look(p, 90); Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND); p.swing(InteractionHand.MAIN_HAND); poured = p.blockPosition(); wait = 4 + Lag.gap(); return true;
        }
        BlockPos best = null; double top = 1e9; for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-7, -3, -7), p.blockPosition().offset(7, 2, 7))) if (p.level().getFluidState(b).is(FluidTags.WATER) && p.level().getBlockState(b.above()).isAir()) { double d = b.distSqr(p.blockPosition()); if (d < top) { top = d; best = b.immutable(); } }
        if (best == null) { rest = s >= 0 && tries < 2 ? 3 : 60; return false; } pool = best; walk = 0; BaritoneLink.command("goto " + best.getX() + " " + best.getY() + " " + best.getZ()); return true;
    }
    private static void look(LocalPlayer p, float down) { p.setXRot(down); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), down, p.onGround())); }
    /** The water goes back into the bucket: only the one it poured itself */
    private static int scoops;
    private static boolean back(LocalPlayer p) {
        BlockPos b = null; for (BlockPos q : List.of(poured, poured.above(), poured.below())) if (p.level().getFluidState(q).is(FluidTags.WATER) && p.level().getFluidState(q).isSource()) { b = q; break; }
        int s = slot(p, Items.BUCKET); if (b == null || s < 0 || ++scoops > 8 || p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 5) { if (scoops > 8) RunLog.add("I couldn't take my water back at " + poured.toShortString()); if (!p.isOnFire()) outs++; poured = null; scoops = 0; rest = 40; return false; }
        if (p.isOnFire() && scoops < 3) { wait = 2; return true; }
        if (s >= 9) { Gear.click(p, p.inventoryMenu, s, 8, ClickType.SWAP); wait = 1; return true; } if (p.getInventory().selected != s) { p.getInventory().selected = s; wait = 1; return true; }
        Fighter.look(p, Vec3.atCenterOf(b)); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround())); Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND); p.swing(InteractionHand.MAIN_HAND); wait = 4 + Lag.gap(); return true;
    }
    /** A splash washes away torches, rails, redstone and crops. Nothing like that may be close, and the water needs a floor. */
    private static boolean harmless(LocalPlayer p) {
        var l = p.level(); if (l.getBlockState(p.blockPosition().below()).getCollisionShape(l, p.blockPosition().below()).isEmpty()) return false;
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-3, -2, -3), p.blockPosition().offset(3, 1, 3))) { BlockState s = l.getBlockState(b); if (s.isAir() || fire(s) || !s.getFluidState().isEmpty() && s.is(Blocks.WATER) || !s.getCollisionShape(l, b).isEmpty() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.REPLACEABLE_BY_TREES) || s.canBeReplaced() && !s.hasBlockEntity()) continue; return false; }
        return true;
    }
}
