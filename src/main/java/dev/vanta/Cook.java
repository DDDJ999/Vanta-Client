package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** Meat that comes off the animal cooked: with Fire Aspect, or else a fire under its feet, or else the furnace at home. */
final class Cook {
    /** The raw meats that should end up cooked, and what they become */
    static Map<Item, Item> list() {
        Map<Item, Item> m = new LinkedHashMap<>(); if (Hunt.only != null) return m; List<String> l = new ArrayList<>(Fighter.HUNT.get());
        for (Item[] x : Hunger.MEATS) if (l.contains(id(x[0])) || Fighter.COOKED.get() && l.contains(id(x[1]))) m.put(x[1], x[0]); return m;
    }
    private static String id(Item i) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).toString(); }
    /** Raw or cooked, it's what this trip is for. */
    static boolean part(ItemStack s) { for (var e : list().entrySet()) if (s.is(e.getKey()) || s.is(e.getValue())) return true; return false; }
    private static boolean meaty(LivingEntity t) { String k = Fighter.id(t.getType()); for (Item raw : list().keySet()) { Hunt.Want w = Hunt.want(id(raw)); if (w != null && Arrays.asList(w.mobs()).contains(k)) return true; } return false; }

    private static int fire(ItemStack s) { return s.isEmpty() ? 0 : Port.level(Enchantments.FIRE_ASPECT, s); }
    private static int find(LocalPlayer p, java.util.function.Predicate<ItemStack> ok) { for (int i = 0; i < 36; i++) if (ok.test(p.getInventory().getItem(i))) return i; return -1; }
    private static BlockPos lit; private static int who = -1, tries, wait; private static long moved;
    static void drop() { lit = null; who = -1; tries = wait = 0; }

    /** The hotbar place of the weapon to use on this one, or -1 when any will do. */
    static int weapon(LocalPlayer p, LivingEntity t) {
        if (!Hunt.active() || t.isOnFire() || !meaty(t)) return -1; int best = -1; double top = 0;
        for (int i = 0; i < 9; i++) { ItemStack s = p.getInventory().getItem(i); if (fire(s) > 0 && Gear.works(s)) { double v = Fighter.damage(p, s, t); if (v > top) { top = v; best = i; } } } return best;
    }
    /** Before the first hit. True while it's still getting the fire going. */
    static boolean busy(LocalPlayer p, LivingEntity t) {
        if (!Hunt.active() || !Gear.handsFree(p)) return false;
        if (lit != null) { // out again before anything drops into it
            if (!(p.level().getBlockState(lit).getBlock() instanceof BaseFireBlock) || p.getEyePosition().distanceTo(Vec3.atCenterOf(lit)) > 4.5) lit = null;
            else if (t.isOnFire() || ++wait > 25 || !t.isAlive()) { if (p.tickCount % 3 == 0) { Fighter.look(p, Vec3.atBottomCenterOf(lit).add(0, 0.2, 0)); Minecraft.getInstance().gameMode.startDestroyBlock(lit, Direction.UP); p.swing(InteractionHand.MAIN_HAND); } if (wait > 80) lit = null; return true; }
            else return true;
        }
        if (t.isOnFire() || !t.isAlive() || !meaty(t)) return false;
        if (weapon(p, t) >= 0) return false;
        int f = find(p, s -> fire(s) > 0 && Gear.works(s) && !(s.getItem() instanceof BowItem)); if (f >= 9) { hand(p, f); return true; }
        if (t.getId() != who) { who = t.getId(); tries = 0; } if (tries >= 3 || t.isInWaterRainOrBubble()) return false;
        int k = find(p, s -> s.is(Items.FLINT_AND_STEEL)); if (k < 0) return false; BlockPos b = t.blockPosition(); if (!safe(p, t, b)) return false;
        if (k >= 9) { hand(p, k); return true; } if (p.getInventory().selected != k) { p.getInventory().selected = k; return true; }
        if (p.tickCount % 4 != 0) return true; tries++; wait = 0; lit = b.immutable();
        Vec3 at = Vec3.atBottomCenterOf(b); Fighter.look(p, at); Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, b.below(), false)); p.swing(InteractionHand.MAIN_HAND); return true;
    }
    private static void hand(LocalPlayer p, int from) { if (System.currentTimeMillis() - moved < 1000) return; moved = System.currentTimeMillis(); int to = 7; for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).isEmpty()) { to = i; break; } Gear.click(p, p.inventoryMenu, from, to, ClickType.SWAP); }
    /** Bare ground with nothing around that burns, away from home and not under itself. */
    private static boolean safe(LocalPlayer p, LivingEntity t, BlockPos b) {
        var l = p.level(); Home.Spot h = Home.spot(); if (h != null && h.dim().equals(l.dimension().location().toString()) && h.pos().distSqr(b) < 48 * 48 || Base.inside(l, b, 8)) return false;
        if (!l.getBlockState(b).isAir() || !l.getBlockState(b.below()).isFaceSturdy(l, b.below(), Direction.UP) || p.blockPosition().equals(b) || p.distanceTo(t) < 1.3 || p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 4.2) return false;
        for (BlockPos q : BlockPos.betweenClosed(b.offset(-3, -1, -3), b.offset(3, 4, 3))) { BlockState s = l.getBlockState(q); if (s.isAir()) continue; boolean near = Math.max(Math.abs(q.getX() - b.getX()), Math.abs(q.getZ() - b.getZ())) <= 1; if ((near || !s.canBeReplaced()) && (s.isFlammable(l, q, Direction.UP) || s.ignitedByLava())) return false; }
        return true;
    }

    // ---------------------------------------------------------------- the furnace at home

    private static int asked = -1; static void begin() { asked = -1; drop(); }
    /** Whatever is still raw goes into the furnace, once per visit. True when it has put that on the crafter's list. */
    static boolean home(LocalPlayer p, int visit) {
        if (asked == visit || !Shift.hunt || Home.chests().isEmpty() || !Craft.ready()) return false; asked = visit; boolean any = false;
        for (var e : list().entrySet()) { int n = Math.min(256, Math.min(RunLog.haul.getOrDefault(e.getKey(), 0), Craft.stock(e.getKey())) + Craft.bag(p, e.getKey())); if (n <= 0) continue; if (!any) Fighter.say("Cooking what's still raw."); any = true; Craft.need(e.getValue(), n, "cooking"); }
        return any;
    }
}
