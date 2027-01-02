package dev.vanta;

import java.util.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.chunk.*;

/** Sorts the whole base: looks into every chest, then carries what's in the wrong one to where it belongs, and brings split things together. */
final class Sorter {
    private enum Do { SCAN, NEXT, TAKE, PUT, CHECK }
    /** What was in a chest: how many of each may be moved, and how many places are empty */
    private static final class Box { final Map<Item, Integer> has = new HashMap<>(), spare = new HashMap<>(); int empty; String label; }
    private static final Map<BlockPos, Box> boxes = new LinkedHashMap<>(); private static final Deque<BlockPos> todo = new ArrayDeque<>();
    private static final Set<String> full = new HashSet<>(), tried = new HashSet<>(); private static final Set<BlockPos> shut = new HashSet<>();
    /** Bag places that were empty at the start, so whatever is in them now came out of a chest */
    private static final boolean[] mine = new boolean[36]; private static final BlockPos[] source = new BlockPos[36]; private static final boolean[] back = new boolean[36];
    private static Do doing = Do.SCAN; private static BlockPos at; private static int time, wait, misses, last, seenN, before; private static final Deque<int[]> clicks = new ArrayDeque<>(); private static boolean stuck;
    static int moved, trips; static String result = "";

    /** Chests, barrels and the like inside the base. Machines aren't chests. */
    static List<BlockPos> chests(LocalPlayer p) {
        List<BlockPos> l = new ArrayList<>(); Home.Spot h = Home.spot(); if (h == null || !h.here(p)) return l; Set<BlockPos> have = new HashSet<>();
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) if (p.level().getChunk((h.pos().getX() >> 4) + x, (h.pos().getZ() >> 4) + z, ChunkStatus.FULL, false) instanceof LevelChunk c)
            for (BlockPos b : c.getBlockEntities().keySet()) {
                if (!Storage.container(p, b) || have.contains(b) || !Shelf.area(p.level(), b) || Shelf.leave(b)) continue; Block k = p.level().getBlockState(b).getBlock();
                if (k instanceof TrappedChestBlock || net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(k).getNamespace().equals("lootr") || Kit.box() != null && Kit.box().pos().equals(b)) continue;
                BlockPos o = Shelf.other(p.level(), b); if (Shelf.label(b) == null && (p.level().getBlockState(b.below()).getBlock() instanceof HopperBlock || p.level().getBlockState(o.below()).getBlock() instanceof HopperBlock)) continue; // part of a machine
                if (have.contains(o)) continue; have.add(b.immutable()); have.add(o.immutable()); l.add(b.immutable());
            }
        l.sort(Comparator.comparingDouble(b -> b.distSqr(h.pos()))); return l;
    }
    /** Why it can't start, or null. */
    static String check(LocalPlayer p) { return !Home.set() ? "Set home first." : !Home.spot().near(p, 64) && !Home.admin(p) ? "Come home first." : Gear.free(p) < 5 ? "I need at least 5 free places in the bag for that." : null; }
    static void begin(LocalPlayer p) {
        boxes.clear(); todo.clear(); full.clear(); tried.clear(); shut.clear(); looks.clear(); scores.clear(); clicks.clear(); aims.clear(); planned.clear(); loose.clear(); left.clear(); at = looked = null; time = wait = misses = moved = trips = 0; seenN = 0; stuck = false; result = ""; doing = Do.SCAN;
        for (int i = 0; i < 36; i++) { mine[i] = p.getInventory().getItem(i).isEmpty(); source[i] = null; back[i] = false; }
    }
    static void quit() { clicks.clear(); at = null; }
    private static void go(Do d) { doing = d; wait = 0; }
    private static boolean gone(BlockPos b) { return shut.contains(b); }

    /** One tick at home. Null while it's at it, otherwise how it ended. */
    static String tick(LocalPlayer p) {
        time++; int gap = Lag.gap();
        if (p.containerMenu == p.inventoryMenu && !clicks.isEmpty()) { clicks.clear(); wait = 0; } // closed by a hit or by Escape: what was in the hand is back in the bag
        if (p.containerMenu == p.inventoryMenu && !p.inventoryMenu.getCarried().isEmpty()) { for (int i = 9; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) { if (time % gap == 0) Gear.click(p, p.inventoryMenu, i, 0, ClickType.PICKUP); return null; } }
        if (!clicks.isEmpty()) { if (time % gap == 0) { int[] c = clicks.poll(); Gear.click(p, p.containerMenu, c[0], c[1], ClickType.values()[c[2]]); wait = 0; } return null; }
        switch (doing) {
            case SCAN -> {
                if (seenN == 0) { if (time < 40) return null; todo.addAll(chests(p)); seenN = todo.size(); if (seenN < 2) return finish(p, seenN == 0 ? "I see no chests in your base." : "There's only one chest, so there's nothing to sort."); Fighter.say("Sorting " + seenN + " chests. I'm looking into all of them first."); }
                if (at == null) { while (at == null && !todo.isEmpty()) { BlockPos b = nearest(p, todo); todo.remove(b); if (Storage.container(p, b)) at = b; } if (at == null) { go(Do.NEXT); return null; } }
                Shift.note = "looking into chest " + (seenN - todo.size()) + " of " + seenN; int r = open(p); if (r < 0) { at = null; return null; } if (r == 1) { note(p); Storage.dropUse(p); at = null; }
            }
            case NEXT -> {
                boolean room = room(p) > 1, load = load(p) >= 0; if (!load) aim(p); BlockPos b = room ? wrong(p) : null;
                if (b != null) { at = b; go(Do.TAKE); return null; }
                if (!load) { String no = leftover(); return finish(p, (moved == 0 ? no.isEmpty() ? "Everything is where it belongs." : "I couldn't move anything." : "Sorted. I moved " + moved + " items in " + trips + " trips.") + no + (misses > 0 ? " I couldn't get to " + misses + " chests." : "")); }
                BlockPos to = target(p, load(p)); if (to == null) return finish(p, "The chests are full, so I'm holding on to what I couldn't put away. Make some room and press it again.");
                at = to; last = -1; trips++; go(Do.PUT);
            }
            case TAKE -> {
                Shift.note = "taking out what's in the wrong chest"; int r = open(p); if (r < 0) { at = null; go(Do.NEXT); return null; } if (r == 0 || time % gap != 0) return null; if (looked != at) { looked = at; took = false; }
                if (room(p) > 1) for (Slot s : p.containerMenu.slots) {
                    if (s.container == p.getInventory() || !s.hasItem() || !s.mayPickup(p)) continue; ItemStack i = s.getItem(); int n = Shelf.free(p, p.containerMenu, s); if (n <= 0 || tried.contains(name(i) + at)) continue; BlockPos to0 = dest(at, i); if (to0 == null || !aims.contains(to0) || !fits(to0, i, true)) continue;
                    int to = -1; for (int k = 35; k >= 0; k--) if (mine[k] && p.getInventory().getItem(k).isEmpty()) { to = k; break; } if (to < 0) break;
                    int put = -1; for (Slot q : p.containerMenu.slots) if (q.container == p.getInventory() && q.getContainerSlot() == to) put = q.index; if (put < 0) break;
                    int k = ClickType.PICKUP.ordinal(); clicks.add(new int[]{s.index, 0, k}); if (n < i.getCount() && i.getCount() <= i.getMaxStackSize()) clicks.add(new int[]{s.index, 1, k}); // one stays, to keep the place
                    clicks.add(new int[]{put, 0, k}); source[to] = at; back[to] = false; took = true; if (boxes.get(to0).spare.getOrDefault(i.getItem(), 0) < 64) planned.merge(to0, 1, Integer::sum); return null;
                }
                if (wait++ < 4 + gap) return null; note(p); if (!took) for (Item i : boxes.get(at).has.keySet()) { BlockPos d = dest(at, new ItemStack(i)); if (d != null && aims.contains(d)) tried.add(name(new ItemStack(i)) + at); } // nothing in there could be taken after all
                Storage.dropUse(p); at = looked = null; go(Do.NEXT);
            }
            case PUT -> {
                Shift.note = "putting things where they belong"; int r = open(p); if (r < 0) { for (int i = 0; i < 36; i++) if (ours(p, i)) refused(p, i); at = null; go(Do.NEXT); return null; } if (r == 0 || time % gap != 0) return null;
                for (int i = last + 1; i < 36; i++) { last = i; if (!ours(p, i) || !at.equals(target(p, i))) continue; for (Slot s : p.containerMenu.slots) if (s.container == p.getInventory() && s.getContainerSlot() == i) { int n = s.getItem().getCount(); boolean home = back[i]; Shelf.put(p, p.containerMenu, s); if (!home) moved += n - s.getItem().getCount(); wait = 0; return null; } }
                before = 0; go(Do.CHECK);
            }
            case CHECK -> { // the server may have refused some of it
                int r = open(p); if (r < 0) { at = null; go(Do.NEXT); return null; } if (r == 0 || ++before < 6 + 2 * gap) return null;
                for (int i = 0; i < 36; i++) if (ours(p, i) && at.equals(target(p, i))) { refused(p, i); stuck = true; }
                note(p); Storage.dropUse(p); at = null; go(Do.NEXT);
            }
        }
        return null;
    }
    private static BlockPos looked; private static boolean took;
    private static void refused(LocalPlayer p, int i) { String n = name(p.getInventory().getItem(i)); full.add(n + at); if (back[i]) full.add(n + "back" + at); }
    private static String finish(LocalPlayer p, String s) { Storage.dropUse(p); result = s; quit(); Craft.forget(); return s; }
    /** Opens the chest it's at. 1 = open and its contents are there, 0 = on the way, -1 = can't. */
    private static int open(LocalPlayer p) {
        if (at == null) return -1; int r = Storage.use(p, at); if (r == 1) { seen++; if (seen < 6 + 2 * Lag.gap()) return 0; fails = 0; return 1; } seen = 0;
        if (r < 0 && ++fails > 2) { fails = 0; misses++; shut.add(at); boxes.remove(at); return -1; } return 0;
    }
    private static int seen, fails;
    private static BlockPos nearest(LocalPlayer p, Collection<BlockPos> l) { return l.stream().min(Comparator.comparingDouble(b -> b.distToCenterSqr(p.position()))).orElse(null); }
    private static void note(LocalPlayer p) {
        Box b = new Box(); b.label = Shelf.label(at); for (Slot s : p.containerMenu.slots) if (s.container != p.getInventory()) { if (!s.hasItem()) b.empty++; else { int n = Shelf.free(p, p.containerMenu, s); if (s.mayPickup(p)) b.has.merge(s.getItem().getItem(), n, Integer::sum); int more = s.getMaxStackSize(s.getItem()) - s.getItem().getCount(); if (more > 0 && s.getItem().isComponentsPatchEmpty()) b.spare.merge(s.getItem().getItem(), more, Integer::sum); } } Box old = boxes.put(at, b); loose.clear();
        if (old != null && b.empty > old.empty) for (Iterator<String> i = full.iterator(); i.hasNext(); ) { String f = i.next(); if (!f.endsWith("" + at)) continue; i.remove(); String n = f.substring(0, f.indexOf('@') + 1); tried.removeIf(t -> t.startsWith(n)); } // there's room now, so what was turned away gets another chance
        Stacks.look(p, at); Mega.saw(p, at); Where.look(p, at);
    }
    private static String name(ItemStack s) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()) + "@"; }
    private static boolean ours(LocalPlayer p, int i) { return mine[i] && !p.getInventory().getItem(i).isEmpty(); }
    private static int room(LocalPlayer p) { int n = 0; for (int i = 0; i < 36; i++) if (mine[i] && p.getInventory().getItem(i).isEmpty()) n++; return n; }
    /** A bag place with something to deliver, or -1. */
    private static int load(LocalPlayer p) { for (int i = 0; i < 36; i++) if (ours(p, i)) return i; return -1; }

    /** Where this belongs, best first: the chests labelled for it, then the ones for everything, the one that has most of it leading. */
    private static List<BlockPos> order(ItemStack s) {
        Map<BlockPos, Integer> v = new HashMap<>(); for (BlockPos b : boxes.keySet()) if (!gone(b)) { int n = score(b, s); if (n > 0) v.put(b, n); }
        List<BlockPos> l = new ArrayList<>(v.keySet()); l.sort(Comparator.comparingInt((BlockPos b) -> -v.get(b)).thenComparingInt(b -> -boxes.get(b).has.getOrDefault(s.getItem(), 0) - (boxes.get(b).has.containsKey(s.getItem()) ? 1 : 0)).thenComparingInt(b -> -boxes.get(b).empty).thenComparing(b -> b)); return l;
    }
    /** Where this should go from here, or null when it's fine where it is. */
    private static BlockPos dest(BlockPos b, ItemStack s) {
        int here = score(b, s); for (BlockPos x : order(s)) {
            if (x.equals(b)) return null; if (full.contains(name(s) + x) || !fits(x, s, false)) continue;
            int best = score(x, s); if (best < here) return null; if (best > here) return x;
            // just as good a place: single things needn't travel, and the fullest one keeps what it has
            return s.getMaxStackSize() == 1 || full.contains(name(s) + b) ? null : x;
        }
        return null;
    }
    /** What this bagful is for: a few chests at a time, or it walks past all of them with a little for each */
    private static final Set<BlockPos> aims = new HashSet<>(); private static final Map<BlockPos, Integer> planned = new HashMap<>(), loose = new HashMap<>();
    private static void aim(LocalPlayer p) {
        aims.clear(); planned.clear(); Map<BlockPos, Integer> v = new HashMap<>();
        for (var e : boxes.entrySet()) if (!gone(e.getKey())) for (var i : e.getValue().has.entrySet()) if (i.getValue() > 0) { ItemStack s = new ItemStack(i.getKey()); if (tried.contains(name(s) + e.getKey())) continue; BlockPos d = dest(e.getKey(), s); if (d != null) v.merge(d, (i.getValue() + s.getMaxStackSize() - 1) / s.getMaxStackSize(), Integer::sum); }
        List<BlockPos> l = new ArrayList<>(v.keySet()); l.sort(Comparator.comparingInt((BlockPos b) -> -Math.min(v.get(b), 27)).thenComparing(b -> b)); int most = room(p), sum = 0; for (BlockPos b : l) { aims.add(b); sum += v.get(b); if (sum >= most || aims.size() >= 4 && sum * 2 >= most) break; }
    }
    /** Room for this in that chest, also counting what will be taken out of it because it doesn't belong there. */
    private static boolean fits(BlockPos b, ItemStack s, boolean now) {
        Box x = boxes.get(b); if (x == null) return false; if (x.spare.getOrDefault(s.getItem(), 0) > 0) return true;
        return x.empty + loose(b) > (now ? planned.getOrDefault(b, 0) : 0);
    }
    /** How many places are taken by things that belong somewhere else */
    private static int loose(BlockPos b) {
        Integer k = loose.get(b); if (k != null) return k; int n = 0; for (var i : boxes.get(b).has.entrySet()) if (i.getValue() > 0) { ItemStack s = new ItemStack(i.getKey()); if (tried.contains(name(s) + b)) continue; List<BlockPos> l = order(s); if (!l.isEmpty() && !l.get(0).equals(b) && !full.contains(name(s) + l.get(0)) && score(l.get(0), s) > score(b, s)) n += (i.getValue() + s.getMaxStackSize() - 1) / s.getMaxStackSize(); }
        loose.put(b, n); return n;
    }
    /** For the log: which chests have no room, and what for */
    static final List<String> left = new ArrayList<>();
    private static String leftover() {
        left.clear(); Map<BlockPos, Map<Item, Integer>> m = new HashMap<>(); int all = 0;
        for (var e : boxes.entrySet()) for (var i : e.getValue().has.entrySet()) if (i.getValue() > 0) { ItemStack s = new ItemStack(i.getKey()); List<BlockPos> l = order(s); if (l.isEmpty() || l.get(0).equals(e.getKey()) || score(l.get(0), s) <= score(e.getKey(), s)) continue; m.computeIfAbsent(l.get(0), k -> new HashMap<>()).merge(i.getKey(), i.getValue(), Integer::sum); all += i.getValue(); }
        if (all == 0) return ""; List<BlockPos> l = new ArrayList<>(m.keySet()); l.sort(Comparator.comparingInt(b -> -m.get(b).values().stream().mapToInt(x -> x).sum()));
        for (BlockPos b : l) { StringJoiner j = new StringJoiner(", "); m.get(b).entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(3).forEach(x -> j.add(x.getValue() + " " + Craft.name(x.getKey()))); String n = boxes.get(b).label; left.add((n == null || n.isEmpty() ? "The chest" : "The \"" + n + "\" chest") + " at " + b.getX() + " " + b.getY() + " " + b.getZ() + " has no room for " + j + (m.get(b).size() > 3 ? " and more" : "")); }
        for (int k = Math.min(8, left.size()) - 1; k >= 0; k--) RunLog.add(left.get(k)); return " " + all + " items had to stay in the wrong chest. " + left.get(0) + "." + (left.size() > 1 ? " So " + (left.size() == 2 ? "has one more" : "have " + (left.size() - 1) + " more") + ", see the Log page." : "");
    }
    private static final Map<String, Map<Item, Integer>> scores = new HashMap<>();
    private static int score(BlockPos b, ItemStack s) { Box x = boxes.get(b); if (x == null) return 0; return !s.isComponentsPatchEmpty() && !s.isDamageableItem() ? Shelf.score(x.label, s) : scores.computeIfAbsent(x.label == null ? "" : x.label, k -> new HashMap<>()).computeIfAbsent(s.getItem(), i -> Shelf.score(x.label, s)); }
    /** The closest chest with something in it that belongs elsewhere. */
    private static BlockPos wrong(LocalPlayer p) {
        List<BlockPos> l = new ArrayList<>(); for (var e : boxes.entrySet()) if (!gone(e.getKey())) for (var i : e.getValue().has.entrySet()) if (i.getValue() > 0) { ItemStack s = new ItemStack(i.getKey()); if (tried.contains(name(s) + e.getKey())) continue; BlockPos d = dest(e.getKey(), s); if (d != null && aims.contains(d) && fits(d, s, true)) { l.add(e.getKey()); break; } }
        BlockPos b = nearest(p, l); if (b != null && looks.merge(b, 1, Integer::sum) > 60) { l.remove(b); for (Item i : boxes.get(b).has.keySet()) tried.add(name(new ItemStack(i)) + b); b = nearest(p, l); } return b; // enough of that one, on to the others
    }
    private static final Map<BlockPos, Integer> looks = new HashMap<>();
    /** Where the thing in this bag place goes: the best chest that still has room, or else back where it was. */
    private static BlockPos target(LocalPlayer p, int i) {
        ItemStack s = p.getInventory().getItem(i); for (BlockPos b : order(s)) if (!full.contains(name(s) + b)) return b;
        BlockPos b = source[i]; if (b == null || gone(b) || !boxes.containsKey(b) || back[i] && full.contains(name(s) + "back" + b)) return null; tried.add(name(s) + b); back[i] = true; return b;
    }
}
