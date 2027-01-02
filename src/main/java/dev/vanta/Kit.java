package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

/** The road kit: what it takes along from home, and how much of each. Topped up on every visit. */
final class Kit {
    static final String LOGS = "#minecraft:logs";
    record Entry(String id, int n) {
        boolean is(ItemStack s) { return !s.isEmpty() && (id.equals(LOGS) ? s.is(ItemTags.LOGS) : s.is(item()) && (!s.isDamageableItem() || Gear.works(s))); }
        Item item() { if (id.equals(LOGS)) return Items.OAK_LOG; var r = ResourceLocation.tryParse(id); return r == null ? Items.AIR : BuiltInRegistries.ITEM.get(r); }
        String name() { return id.equals(LOGS) ? "Logs, any kind" : new ItemStack(item()).getHoverName().getString(); }
    }
    private static List<? extends String> from; private static List<Entry> list = List.of();
    static List<Entry> list() {
        if (Pots.shopping != null) return Pots.shopping; List<Entry> young = Replant.kit(); if (!young.isEmpty()) { List<Entry> l = new ArrayList<>(chosen()); for (Entry y : young) if (l.stream().noneMatch(e -> e.id.equals(y.id))) l.add(y); return l; } return chosen();
    }
    private static List<Entry> chosen() {
        var raw = Fighter.KIT_LIST.get();
        if (raw != from) { from = raw; List<Entry> l = new ArrayList<>(); for (String s : raw) { int i = s.lastIndexOf('='); if (i > 0) try { Entry e = new Entry(s.substring(0, i), Integer.parseInt(s.substring(i + 1).trim())); if (e.item() != Items.AIR) l.add(e); } catch (NumberFormatException x) { /* a line someone mistyped */ } } list = l; }
        return list;
    }
    static void set(String id, int n) {
        List<String> l = new ArrayList<>(); boolean there = false;
        for (Entry e : chosen()) if (e.id.equals(id)) { there = true; if (n >= 0) l.add(id + "=" + n); } else l.add(e.id + "=" + e.n);
        if (!there && n >= 0) l.add(id + "=" + n);
        Fighter.put(Fighter.KIT_LIST, l);
    }
    static int carried(LocalPlayer p, Entry e) { int n = 0; for (ItemStack s : p.getInventory().items) if (e.is(s)) n += s.getCount(); return n + Pack.kit(p, e::is); }
    private static Entry entry(ItemStack s) { for (Entry e : list()) if (e.n > 0 && e.is(s)) return e; return null; }
    /** How many of this kind are part of the kit. 0 for anything else. */
    static int amount(ItemStack s) { if (Shift.craft || !Fighter.KIT.get() && Pots.shopping == null || !s.isComponentsPatchEmpty() && !s.isDamageableItem()) return 0; Entry e = entry(s); return e == null ? 0 : e.n; }
    static Object key(ItemStack s) { return entry(s); }

    // ---------------------------------------------------------------- packing, at home

    private static final Map<BlockPos, Map<Item, Integer>> seen = new HashMap<>();
    private static final Set<BlockPos> empty = new HashSet<>();
    private static final Deque<int[]> clicks = new ArrayDeque<>(); private static int wait, times;
    static void halt() { clicks.clear(); }
    static void begin() { seen.clear(); empty.clear(); visits.clear(); clicks.clear(); times = 0; }
    static Home.Chest box() { return Fighter.KIT_BOX.get().isBlank() || Home.foreign() ? null : Home.Chest.read(Fighter.KIT_BOX.get()); }
    static void look(LocalPlayer p, BlockPos at) { Map<Item, Integer> m = new HashMap<>(); for (Slot s : p.containerMenu.slots) if (s.container != p.getInventory() && Shelf.free(p, p.containerMenu, s) > 0) m.merge(s.getItem().getItem(), Shelf.free(p, p.containerMenu, s), Integer::sum); seen.put(at, m); }
    private static int short_(LocalPlayer p, Entry e) { return Math.max(0, e.n - carried(p, e)); }
    /** Metal set aside with "Leave iron and diamonds" stays where it is. */
    private static int spare(Entry e) {
        int n = 0; for (var m : seen.values()) for (var i : m.entrySet()) if (e.is(new ItemStack(i.getKey()))) n += i.getValue();
        return Pots.shopping != null ? n : e.item() == Items.DIAMOND || e.item() == Items.IRON_INGOT ? n - Fighter.SMITH_KEEP.get() : n;
    }
    /** The next chest to take something from: the player's kit chest first, then the others. Null when the kit is packed. */
    static Home.Chest source(LocalPlayer p) {
        if (Shift.craft || !Fighter.KIT.get() && Pots.shopping == null || times > 24) return null;
        boolean any = false; for (Entry e : list()) any |= short_(p, e) > 0;
        if (!any || Gear.free(p) < 2) return null;
        Home.Chest b = box();
        if (b != null && !empty.contains(b.pos()) && p.level().isLoaded(b.pos()) && !p.level().getBlockState(b.pos()).hasBlockEntity()) { empty.add(b.pos()); Fighter.say("My kit chest at " + b.pos().toShortString() + " is gone, so I'm packing from the other chests."); }
        if (b != null && !empty.contains(b.pos())) return once(b);
        for (Home.Chest c : Home.chests()) if (seen.containsKey(c.pos()) && !empty.contains(c.pos()))
            for (Entry e : list()) if (short_(p, e) > 0 && spare(e) > 0) for (Item i : seen.get(c.pos()).keySet()) if (e.is(new ItemStack(i))) return once(c);
        return null;
    }
    /** A chest that won't open is left alone after two goes, instead of trying it all day. */
    private static Home.Chest once(Home.Chest c) { if (visits.merge(c.pos(), 1, Integer::sum) >= 2) empty.add(c.pos()); return c; }
    private static final Map<BlockPos, Integer> visits = new HashMap<>();
    /** Queues the clicks that move this many out of a chest and into the bag. False when there's no room. */
    static boolean split(LocalPlayer p, AbstractContainerMenu m, Slot s, int n, Deque<int[]> clicks) {
        int pick = ClickType.PICKUP.ordinal(), has = s.getItem().getCount(); n = Math.min(n, Shelf.free(p, m, s)); if (n <= 0) return false;
        if (n >= has) { clicks.add(new int[]{s.index, 0, ClickType.QUICK_MOVE.ordinal()}); return true; }
        int stack = Math.min(has, s.getItem().getMaxStackSize()), to = -1; // a stack that's already begun, or else an empty place
        n = Math.min(n, stack);
        for (Slot q : m.slots) if (q.container == p.getInventory() && q.getContainerSlot() < 36 && ItemStack.isSameItemSameComponents(q.getItem(), s.getItem()) && q.getItem().getCount() + n <= q.getItem().getMaxStackSize()) to = q.index;
        for (Slot q : m.slots) if (to < 0 && q.container == p.getInventory() && q.getContainerSlot() > 8 && q.getContainerSlot() < 36 && !q.hasItem()) to = q.index;
        for (Slot q : m.slots) if (to < 0 && q.container == p.getInventory() && q.getContainerSlot() < 9 && !q.hasItem()) to = q.index;
        if (to < 0 || stack <= 0) return false;
        clicks.add(new int[]{s.index, 0, pick}); if (n == stack) { clicks.add(new int[]{to, 0, pick}); return true; } // all of what's in hand at once
        for (int i = 0; i < n; i++) clicks.add(new int[]{to, 1, pick}); clicks.add(new int[]{s.index, 0, pick});
        return true;
    }
    /** Takes exactly what's missing out of the open chest. True when done with it. */
    static boolean take(LocalPlayer p, BlockPos at) {
        AbstractContainerMenu m = p.containerMenu;
        if (!clicks.isEmpty()) { int[] c = clicks.poll(); Gear.click(p, m, c[0], c[1], ClickType.values()[c[2]]); wait = 0; return false; }
        if (wait++ < 3) return false;
        look(p, at); boolean own = box() != null && box().pos().equals(at);
        for (Entry e : list()) {
            int n = short_(p, e); if (!own) n = Math.min(n, spare(e));
            if (n <= 0) continue;
            for (Slot s : m.slots) {
                if (s.container == p.getInventory() || !e.is(s.getItem()) || !s.mayPickup(p) || Shelf.free(p, m, s) <= 0) continue;
                if (!split(p, m, s, n, clicks)) break;
                wait = 0; return false;
            }
        }
        if (wait < 8) return false;
        wait = 0; times++; empty.add(at);
        return true;
    }

    // ---------------------------------------------------------------- wood on the way

    /** Wood in the bag, counted in planks */
    static int wood(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) n += s.is(ItemTags.LOGS) ? s.getCount() * 4 : s.is(ItemTags.PLANKS) ? s.getCount() : 0; return n + 4 * Pack.kit(p, s -> s.is(ItemTags.LOGS)) + Pack.kit(p, s -> s.is(ItemTags.PLANKS)); }
    static int woodWanted() { if (!Fighter.KIT.get()) return 0; for (Entry e : list()) if (e.id.equals(LOGS)) return e.n * 4; return 0; }
}
