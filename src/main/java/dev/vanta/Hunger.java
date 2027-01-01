package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** No food and no health is a trap: without food nothing heals. Finds out whether dying costs anything here, and eats what has to be put down first, such as cake. */
final class Hunger {
    enum Keep { AUTO, YES, NO }

    // ---------------------------------------------------------------- does this world keep the inventory?

    private static Boolean known; private static String on = ""; private static long asked, next; private static int bagAt = -1;
    /** Null while it isn't known. */
    static Boolean keeps() { return switch (Fighter.KEEP_INV.get()) { case YES -> true; case NO -> false; default -> known; }; }
    static boolean safe() { return Boolean.TRUE.equals(keeps()); }
    static void tick(LocalPlayer p) {
        String w = Home.where(); if (w != null && !w.equals(on)) { on = w; known = null; next = System.currentTimeMillis() + 4000; }
        if (Fighter.KEEP_INV.get() != Keep.AUTO) return;
        var s = Minecraft.getInstance().getSingleplayerServer(); if (s != null) { known = s.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY); return; }
        if (System.currentTimeMillis() < next || !Home.admin(p) || !(known == null || Shift.on)) return;
        asked = System.currentTimeMillis(); next = asked + 10 * 60_000; p.connection.sendCommand("gamerule keepInventory");
    }
    /** The server's answer. True when it's the one that was asked for, which nobody needs to see. */
    static boolean heard(net.minecraft.network.chat.Component c) {
        if (!(c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t) || !t.getKey().equals("commands.gamerule.query") || t.getArgs().length < 2 || !"keepInventory".equals(text(t.getArgs()[0]))) return false;
        Boolean was = known; known = "true".equals(text(t.getArgs()[1])); if (!known.equals(was)) RunLog.add("This server " + (known ? "keeps" : "doesn't keep") + " your inventory when you die");
        boolean mine = System.currentTimeMillis() - asked < 10_000; asked = 0; return mine;
    }
    private static String text(Object o) { return o instanceof net.minecraft.network.chat.Component c ? c.getString() : String.valueOf(o); }
    /** Dying shows it too, for players who may not ask. */
    static void died(int bag) { bagAt = bag; }
    static void back(LocalPlayer p) { if (bagAt > 3 && known == null) { int n = 36 - Gear.free(p); known = n >= bagAt - 1; RunLog.add("I " + (known ? "still have everything after dying" : "lost my things when I died")); } bagAt = -1; }

    // ---------------------------------------------------------------- the trap

    /** Nothing to eat, and too hungry to heal by itself */
    static boolean starving(LocalPlayer p) { return p.getFoodData().getFoodLevel() < 18 && Gear.food(p) == 0; }
    /** Hurt, nothing to eat, and dying costs nothing: waiting or running home won't help, so carry on. */
    static boolean brave(LocalPlayer p) { return safe() && starving(p); }
    /** Healing at home makes sense only while something can heal. Without kept things it at least waits for daylight. */
    static boolean pointless(LocalPlayer p) { if (!starving(p)) return false; if (safe()) return true; long t = p.level().getDayTime() % 24000; return p.getHealth() >= p.getMaxHealth() * 0.3f || t < 12000 || !p.level().dimensionType().hasSkyLight(); }

    /** Any of the ordinary meats, whatever comes along first */
    static final Hunt.Want MEAT = new Hunt.Want("minecraft:beef", "minecraft:cow", "minecraft:mooshroom", "minecraft:pig", "minecraft:sheep", "minecraft:chicken", "minecraft:rabbit");
    static final Item[][] MEATS = {{Items.COOKED_BEEF, Items.BEEF}, {Items.COOKED_PORKCHOP, Items.PORKCHOP}, {Items.COOKED_MUTTON, Items.MUTTON}, {Items.COOKED_CHICKEN, Items.CHICKEN}, {Items.COOKED_RABBIT, Items.RABBIT}};
    static int meat(LocalPlayer p) { int n = 0; for (Item[] m : MEATS) n += p.getInventory().countItem(m[1]); return n; }

    // ---------------------------------------------------------------- cake and pies

    static boolean cake(ItemStack s) { return s.getItem() instanceof BlockItem b && cake(b.getBlock()); }
    static boolean cake(Block b) { if (b instanceof CakeBlock) return true; for (Class<?> c = b.getClass(); c != null && c != Block.class; c = c.getSuperclass()) if (c.getName().equals("vectorwing.farmersdelight.common.block.PieBlock")) return true; return false; }
    static int cakes(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) if (cake(s)) n += s.getCount(); return n; }
    private static BlockPos at; private static int step, old = -1, wait, rest, bites; static int eaten;
    static boolean busy() { return step > 0; }
    /** Puts a cake down next to it and eats that when there's nothing simpler. True while it's at it. */
    static boolean cake(LocalPlayer p) {
        if (rest > 0) { rest--; return false; }
        if (!Fighter.EAT.get()) return false; int food = p.getFoodData().getFoodLevel(); boolean home = Shift.state == Shift.State.HOME && Shift.on;
        if (step == 0) {
            if (food >= 20 || food > 14 && !(home && p.getHealth() < p.getMaxHealth()) && p.getHealth() >= p.getMaxHealth() * 0.7f || !p.onGround() || Eater.has(p)) return false;
            boolean left = at != null && cake(p.level().getBlockState(at).getBlock()) && p.getEyePosition().distanceTo(Vec3.atCenterOf(at)) < 4;
            if (!left) { if (cakes(p) == 0) return false; at = spot(p); if (at == null) { rest = 60; return false; } }
            old = p.getInventory().selected; step = 1; wait = bites = 0; if (left) step = 3;
        }
        if (++wait > 200 || !Gear.handsFree(p)) return end(p, 200);
        if (wait % (2 + Lag.gap()) != 0) return true;
        if (step == 1) { // into the hand
            int s = -1; for (int i = 0; i < 36 && s < 0; i++) if (cake(p.getInventory().getItem(i))) s = i; if (s < 0) return end(p, 100);
            if (s >= 9) { Gear.click(p, p.inventoryMenu, s, 7, ClickType.SWAP); return true; } p.getInventory().selected = s; step = 2; return true;
        }
        if (step == 2) { if (cake(p.level().getBlockState(at).getBlock())) { step = 3; return true; } if (bites++ > 4) { at = null; return end(p, 200); } use(p, at.below(), Vec3.atBottomCenterOf(at)); return true; }
        if (!cake(p.level().getBlockState(at).getBlock())) { at = null; return end(p, 10); }
        if (food >= 20 || bites > 40) return end(p, 100); // the rest is for next time
        int had = food; use(p, at, Vec3.atCenterOf(at).add(0, -0.25, 0)); bites++; eaten++; return had < 20;
    }
    private static boolean end(LocalPlayer p, int pause) { step = 0; rest = pause; if (old >= 0) p.getInventory().selected = old; old = -1; return false; }
    static void drop() { step = 0; old = -1; }
    private static void use(LocalPlayer p, BlockPos b, Vec3 to) {
        Fighter.look(p, to); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(to, Direction.UP, b, false)); p.swing(InteractionHand.MAIN_HAND);
    }
    private static BlockPos spot(LocalPlayer p) {
        for (int r = 1; r <= 2; r++) for (int y = 0; y >= -1; y--) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos b = p.blockPosition().relative(d, r).above(y); var s = p.level().getBlockState(b);
            if (!s.isAir() || !p.level().getBlockState(b.below()).isFaceSturdy(p.level(), b.below(), Direction.UP) || p.level().getBlockState(b.below()).hasBlockEntity() || !p.level().getEntitiesOfClass(LivingEntity.class, new AABB(b)).isEmpty()) continue;
            var h = p.level().clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), Vec3.atBottomCenterOf(b).add(0, 0.05, 0), net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            if (h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(b)) return b;
        }
        return null;
    }
}
