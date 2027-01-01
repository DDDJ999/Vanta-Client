package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

/** Puts a stack upgrade into Sophisticated chests that are getting full, from what's at home. Never goes out for one. */
final class Stacks {
    private static final List<String> THERE = List.of("5", "4", "3", "2", "1_plus", "1"), MAKE = List.of("4", "3", "2", "1_plus", "1");
    private static final Map<String, Double> POWER = Map.of("1", 2.0, "1_plus", 3.0, "2", 4.0, "3", 8.0, "4", 16.0, "5", 32.0);
    private static Class<?> kind; private static boolean asked;
    static boolean sophisticated(AbstractContainerMenu m) { if (!asked) { asked = true; try { kind = Class.forName("net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase"); } catch (ClassNotFoundException | LinkageError e) { kind = null; } } return kind != null && kind.isInstance(m); }
    private static Item upgrade(String n) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("sophisticatedstorage", "stack_upgrade_tier_" + n)); }
    private static int number(AbstractContainerMenu m, String method) { try { return (Integer) kind.getMethod(method).invoke(m); } catch (ReflectiveOperationException | RuntimeException e) { return -1; } }

    /** The real upgrade places. The mod's own list goes on with the filter and settings places of the upgrades that are in there: those take a picture of anything, which looked like a fitted upgrade. */
    @SuppressWarnings("unchecked") static List<Slot> places(AbstractContainerMenu m) {
        if (!sophisticated(m)) return List.of(); List<Slot> l; try { l = (List<Slot>) kind.getField("upgradeSlots").get(m); } catch (ReflectiveOperationException | RuntimeException e) { return List.of(); }
        int n = number(m, "getNumberOfUpgradeSlots"); List<Slot> out = new ArrayList<>(); for (int i = 0; i < l.size() && i < n; i++) if (real(l.get(i))) out.add(l.get(i)); return out;
    }
    private static boolean real(Slot s) { for (Class<?> c = s.getClass(); c != null; c = c.getSuperclass()) if (c.getName().endsWith("$StorageUpgradeSlot")) return true; return false; }
    /** The storage places, also the ones with a memory, which the mod leaves out of the normal list. */
    static List<Slot> cells(LocalPlayer p, AbstractContainerMenu m) {
        List<Slot> l = new ArrayList<>(); int n = sophisticated(m) ? number(m, "getNumberOfStorageInventorySlots") : -1;
        if (n >= 0) for (int i = 0; i < n; i++) l.add(m.getSlot(i)); else for (Slot s : m.slots) if (s.container != p.getInventory()) l.add(s); return l;
    }
    /** How many times more fits into a place with this one. 0 when it's no stack upgrade. */
    static double power(Item i) {
        try { return (Double) i.getClass().getMethod("getStackSizeMultiplier").invoke(i); } catch (ReflectiveOperationException | RuntimeException e) { /* another version */ }
        ResourceLocation r = BuiltInRegistries.ITEM.getKey(i); return r.getNamespace().equals("sophisticatedstorage") && r.getPath().startsWith("stack_upgrade_tier_") ? POWER.getOrDefault(r.getPath().substring(19), 0.0) : 0;
    }
    /** The free upgrade place this one goes into. Null when there's none. */
    static Slot way(AbstractContainerMenu m, Item i) { ItemStack s = new ItemStack(i); for (Slot q : places(m)) if (!q.hasItem() && q.isActive() && q.mayPlace(s)) return q; return null; }
    static int fitted(AbstractContainerMenu m, Item i) { int n = 0; for (Slot q : places(m)) if (q.getItem().is(i)) n++; return n; }

    private enum Do { GET, FIT, CHECK }
    /** Nearly full chests, and which upgrades would help them */
    private static final Map<BlockPos, Set<Item>> full = new LinkedHashMap<>(); private static final Map<BlockPos, Long> tried = new HashMap<>(); private static final Set<String> no = new HashSet<>();
    private static BlockPos chest, from; private static Item item; private static Do doing; private static int time, wait, goes, before; private static final Deque<int[]> clicks = new ArrayDeque<>(); static int fitted;
    static void newWorld() { tried.clear(); full.clear(); no.clear(); drop(); }
    static boolean busy() { return chest != null && !Shift.craft; }
    static void quit() { if (chest != null) { shut(); drop(); } }
    /** Closing the chest puts what's in the hand back into the bag, which always has a place left for it. */
    static void shut() { var p = net.minecraft.client.Minecraft.getInstance().player; if (p != null) Storage.dropUse(p); }
    private static void drop() { chest = from = null; item = null; time = wait = goes = 0; clicks.clear(); }
    private static void go(Do d) { doing = d; wait = 0; clicks.clear(); }

    /** Notes how full the open chest is, and what could be done about it. */
    static void look(LocalPlayer p, BlockPos at) {
        full.remove(at); var m = p.containerMenu; if (!sophisticated(m) || m.getClass().getName().contains("backpack")) return;
        int all = 0, used = 0, top = 0; for (Slot s : cells(p, m)) { all++; if (!s.hasItem()) continue; used++; if (s.getItem().isStackable() && s.getItem().getCount() >= s.getMaxStackSize(s.getItem())) top++; } if (all == 0 || used <= all * 0.8 || top < Math.max(2, all / 10)) return; // bigger stacks only help where stacks are full, not in a chest with one of everything
        Set<Item> s = new HashSet<>(); for (String n : THERE) { Item i = upgrade(n); if (i != Items.AIR && !no.contains(at.toShortString() + i) && way(m, i) != null) s.add(i); } if (!s.isEmpty()) full.put(at.immutable(), s);
    }
    /** At home, with the bag put away. True while it's at it. */
    static boolean tick(LocalPlayer p) {
        if (chest == null) {
            if (full.isEmpty() || Gear.free(p) < 2) return false;
            for (BlockPos b : List.copyOf(full.keySet())) {
                if (System.currentTimeMillis() - tried.getOrDefault(b, 0L) < 3_600_000 || Shelf.leave(b)) continue; Set<Item> ok = full.get(b);
                for (String n : THERE) { Item i = upgrade(n); if (ok.contains(i) && (Craft.bag(p, i) > 0 || Craft.stock(i) > 0)) { tried.put(b, System.currentTimeMillis()); chest = b; item = i; go(Do.GET); return true; } }
                if (!Craft.ready() || !Craft.seen(p)) continue; tried.put(b, System.currentTimeMillis()); if (!Fighter.SELF.get()) continue; // only once it knows there's none lying around
                for (String n : MAKE) { Item i = upgrade(n); if (!ok.contains(i) || !Craft.makes(i) || !Craft.preview(p, i, 1).lack.isEmpty()) continue;
                    chest = b; item = i; go(Do.GET); Fighter.say("The chest at " + b.toShortString() + " is nearly full, so I'm making it a " + Craft.name(i) + "."); Craft.need(i, 1, "making a stack upgrade"); Shift.startCraft(); return true; }
            }
            return false;
        }
        if (Craft.active()) return false;
        Shift.note = "upgrading a chest"; if (++time > 2400) { RunLog.add("Upgrading the chest at " + chest.toShortString() + " took too long, so I left it"); return end(p); }
        var m = p.containerMenu; if (m == p.inventoryMenu && !clicks.isEmpty()) { clicks.clear(); wait = 0; } // closed halfway: the server put what was in the hand back into the bag
        if (!clicks.isEmpty()) { if (time % Lag.gap() == 0) { click(p, clicks); wait = 0; } return true; }
        switch (doing) {
            case GET -> {
                if (bag(p, item) >= 0) { if (from != null) { if (wait++ < 4 + Lag.gap()) return true; Craft.look(p, from); Storage.dropUse(p); from = null; } go(Do.FIT); return true; }
                if (from == null) { from = Craft.where(item); if (from == null || ++goes > 4) return end(p); } // it went into a chest with everything else
                int r = Storage.use(p, from); if (r < 0) return end(p); if (r == 0) { wait = 0; return true; } if (++wait < 4 || time % Lag.gap() != 0) return true;
                for (Slot s : cells(p, m)) if (s.getItem().is(item) && s.mayPickup(p) && Shelf.free(p, m, s) > 0) { Slot to = place(p, m); if (to == null) return end(p); split(s, 1, to, clicks); return true; }
                if (wait > 30) return end(p);
            }
            case FIT -> {
                int at = bag(p, item); if (at < 0) return end(p); int r = Storage.use(p, chest); if (r < 0) return end(p); if (r == 0) { wait = 0; return true; } if (++wait < 4 || time % Lag.gap() != 0) return true;
                Slot to = way(m, item); if (to == null) { RunLog.add("A " + Craft.name(item) + " is no use in the chest at " + chest.toShortString()); return end(p); }
                before = fitted(m, item);
                if (!fit(p, m, item, to, clicks)) return end(p); doing = Do.CHECK; wait = 0;
            }
            case CHECK -> { // the server never corrects its picture of an upgrade place, so only a freshly opened chest tells the truth
                if (wait >= 0) { if (++wait > 6 + 2 * Lag.gap()) { Storage.dropUse(p); wait = -8 - 2 * Lag.gap(); } return true; }
                if (wait < -1) { wait++; return true; }
                int r = Storage.use(p, chest); if (r < 0) return end(p); if (r == 0) return true;
                if (fitted(m, item) > before) { fitted++; full.remove(chest); Fighter.say("I put a " + Craft.name(item) + " into the chest at " + chest.toShortString() + "."); drop(); Storage.dropUse(p); return true; } // the bag is as it was, so there is nothing to put away again
                no.add(chest.toShortString() + item); RunLog.add("The chest at " + chest.toShortString() + " doesn't take a " + Craft.name(item)); return end(p);
            }
            default -> { }
        }
        return true;
    }
    static void click(LocalPlayer p, Deque<int[]> clicks) { int[] c = clicks.poll(); Gear.click(p, p.containerMenu, c[0], c[1], ClickType.PICKUP); }
    /** The bag place that holds this, a single one if there is one. */
    private static int bag(LocalPlayer p, Item i) { int at = -1; for (int k = 0; k < 36; k++) { ItemStack s = p.getInventory().getItem(k); if (s.is(i) && (at < 0 || s.getCount() == 1)) at = k; } return at; }
    static Slot slot(LocalPlayer p, AbstractContainerMenu m, int k) { for (Slot s : m.slots) if (s.container == p.getInventory() && s.getContainerSlot() == k) return s; return null; }
    /** An empty bag place */
    private static Slot place(LocalPlayer p, AbstractContainerMenu m) { for (int k = 35; k >= 0; k--) if (p.getInventory().getItem(k).isEmpty()) return slot(p, m, k); return null; }
    /** Moves so many (at most one stack) into an empty place, with plain clicks: a quick move would send upgrades anywhere. */
    static void split(Slot s, int n, Slot to, Deque<int[]> clicks) {
        int hand = Math.min(s.getItem().getCount(), s.getItem().getMaxStackSize()); clicks.add(new int[]{s.index, 0}); if (n >= hand) { clicks.add(new int[]{to.index, 0}); return; }
        for (int i = 0; i < n; i++) clicks.add(new int[]{to.index, 1}); clicks.add(new int[]{s.index, 0});
    }
    /** Queues the clicks that put it in. What comes out, or what isn't taken, goes back to where the upgrade was. */
    static boolean fit(LocalPlayer p, AbstractContainerMenu m, Item i, Slot to, Deque<int[]> clicks) {
        int at = bag(p, i); if (at < 0) return false; Slot s = slot(p, m, at); if (s == null) return false;
        if (s.getItem().getCount() > 1) { Slot one = place(p, m); if (one == null) return false; split(s, 1, one, clicks); s = one; }
        clicks.add(new int[]{s.index, 0}); clicks.add(new int[]{to.index, 0}); clicks.add(new int[]{s.index, 0}); return true;
    }
    /** Whatever is left in the hand goes back into the bag, and the bag into the chests. */
    private static boolean end(LocalPlayer p) { var m = p.containerMenu; if (!m.getCarried().isEmpty()) for (Slot s : m.slots) if (s.container == p.getInventory() && !s.hasItem()) { Gear.click(p, m, s.index, 0, ClickType.PICKUP); break; } Storage.dropUse(p); Storage.begin(); drop(); return true; }
}
