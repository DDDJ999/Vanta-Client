package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

/** Clears junk out of the base chests: only what's on the list, only what's more than should be kept, and never anything with a name, an enchantment or something inside. */
final class Clean {
    private static Map<Item, Integer> list = Map.of(); private static Object from;
    /** What may go, and how much of it stays */
    static Map<Item, Integer> list() {
        var raw = Fighter.CLEAN_LIST.get(); if (raw != from) { from = raw; Map<Item, Integer> m = new LinkedHashMap<>(); for (String s : raw) { int i = s.lastIndexOf('='); ResourceLocation r = i < 1 ? null : ResourceLocation.tryParse(s.substring(0, i)); if (r != null && BuiltInRegistries.ITEM.containsKey(r)) try { m.put(BuiltInRegistries.ITEM.get(r), Math.max(0, Integer.parseInt(s.substring(i + 1).trim()))); } catch (NumberFormatException e) { /* skip */ } } list = m; } return list;
    }
    /** Less than 0 takes it off the list */
    static void set(Item i, int keep) { Map<Item, Integer> m = new LinkedHashMap<>(list()); if (keep < 0) m.remove(i); else m.put(i, keep); List<String> l = new ArrayList<>(); m.forEach((k, v) -> l.add(BuiltInRegistries.ITEM.getKey(k) + "=" + v)); Fighter.put(Fighter.CLEAN_LIST, l); }
    /** Why this has to stay, whatever the list says, or null. */
    static String needed(Item i) {
        for (Stock.Entry e : Stock.list()) if (e.item() == i) return "on your stock list"; if (Kit.amount(new ItemStack(i)) > 0) return "in the road kit"; for (Goal.Want w : Goal.wants()) if (w.item() == i) return "part of your goal";
        Goal.Plan pl = Goal.plan; if (Goal.unfinished() && pl != null && pl.lines.containsKey(i)) return "needed for your goal"; if (Build.pending(i)) return "needed for the blueprint"; for (Craft.Order o : Craft.orders) if (o.item == i) return "being ordered"; return null;
    }
    static int over(Item i) { Integer keep = list().get(i); return keep == null || needed(i) != null ? 0 : Math.max(0, Craft.stock(i) - keep); }
    static int total() { int n = 0; for (Item i : list().keySet()) n += over(i); return n; }
    /** Not worth bringing home: there's enough of it already. Only with the automatic cleaning on. */
    static boolean full(Item i) { if (!Fighter.CLEAN_AUTO.get()) return false; Integer keep = list().get(i); return keep != null && Craft.stock(i) >= keep && needed(i) == null; }
    /** What's in the chests and usually counts as junk, the most first */
    static List<Item> usual() { Map<Item, Integer> m = Craft.store(); List<Item> l = new ArrayList<>(); m.forEach((i, n) -> { if (!list().containsKey(i) && (Gear.common(i) || SEEDS.matcher(BuiltInRegistries.ITEM.getKey(i).getPath()).matches())) l.add(i); }); l.sort(Comparator.comparingInt(i -> -m.get(i))); return l; }
    private static final java.util.regex.Pattern SEEDS = java.util.regex.Pattern.compile(".*_seeds|.*(rotten|poisonous).*|.*_sapling|dead_bush|.*_petals");

    // ---------------------------------------------------------------- the job

    private enum Do { LOOK, PICK, TAKE, DUMP } private static Do doing = Do.LOOK; private static BlockPos at; private static int time, wait, seen, fails, misses, visit = -1, sent; static int gone; private static boolean onlyLook, auto; private static final Set<BlockPos> shut = new HashSet<>(); private static final boolean[] mine = new boolean[36]; private static final Deque<int[]> clicks = new ArrayDeque<>(); private static Map<Item, Integer> left = new HashMap<>(); private static final Map<Item, Integer> took = new HashMap<>();
    static void begin(LocalPlayer p, boolean look) { onlyLook = look; auto = false; reset(p); Craft.forget(); }
    private static void reset(LocalPlayer p) { doing = Do.LOOK; at = null; time = wait = seen = fails = misses = sent = gone = 0; shut.clear(); clicks.clear(); left.clear(); took.clear(); for (int i = 0; i < 36; i++) mine[i] = p.getInventory().getItem(i).isEmpty(); }
    static void quit(LocalPlayer p) { clicks.clear(); at = null; if (p != null) Storage.dropUse(p); }
    static void fresh() { visit = -1; }
    static String check(LocalPlayer p) { return !Home.set() ? "Set home first." : !Home.spot().near(p, 64) && !Home.admin(p) ? "Come home first." : Gear.free(p) < 5 ? "I need at least 5 free places in the bag for that." : null; }
    /** Between two trips, with the switch on. True while it's busy. */
    static boolean home(LocalPlayer p, int trip) {
        if (!Fighter.CLEAN_AUTO.get() || list().isEmpty() || visit == trip && !auto) return false;
        if (!auto) { visit = trip; if (!Craft.seen(p) || total() < 64 || Gear.free(p) < 5) return false; onlyLook = false; auto = true; reset(p); auto = true; }
        String end = tick(p); if (end == null) return true; auto = false; RunLog.add(end); return false;
    }
    /** One tick. Null while it's at it, otherwise how it ended. */
    static String tick(LocalPlayer p) {
        time++; int gap = Lag.gap(); if (p.containerMenu == p.inventoryMenu && !clicks.isEmpty()) clicks.clear();
        if (!clicks.isEmpty()) { if (time % gap == 0) { int[] c = clicks.poll(); Gear.click(p, p.containerMenu, c[0], c[1], ClickType.values()[c[2]]); wait = 0; } return null; }
        switch (doing) {
            case LOOK -> {
                Shift.note = "looking for junk in the chests"; if (at == null) { for (BlockPos b : Craft.boxes(p)) if (!Craft.knows(b) && !shut.contains(b)) { at = b; break; } if (at == null) { if (onlyLook) return total() == 0 ? "I've looked into all chests. There's nothing on your list to throw away." : "I've looked into all chests: " + total() + " items could go. The Clean out page shows what."; String no = nowhere(); if (no != null) return no; for (Item i : list().keySet()) { int n = over(i); if (n > 0) left.put(i, n); } go(Do.PICK); return null; } }
                int r = open(p); if (r == 1) { Craft.look(p, at); Storage.dropUse(p); at = null; } else if (r < 0) at = null;
            }
            case PICK -> {
                if (room(p) == 0 && load(p)) { go(Do.DUMP); return null; }
                at = null; double best = 1e9; for (BlockPos b : Craft.boxes(p)) if (!shut.contains(b)) for (Item i : left.keySet()) if (left.get(i) > 0 && Craft.in(b, i) > 0) { double d = b.distToCenterSqr(p.position()); if (d < best) { best = d; at = b; } break; }
                if (at != null) { go(Do.TAKE); return null; } if (load(p)) { go(Do.DUMP); return null; }
                return "Cleaned out. " + gone + " items are gone." + (misses > 0 ? " I couldn't get to " + misses + " chests." : "");
            }
            case TAKE -> {
                Shift.note = "taking junk out of a chest"; int r = open(p); if (r < 0) { at = null; go(Do.PICK); return null; } if (r == 0 || time % gap != 0) return null;
                if (room(p) > 0) for (Slot s : p.containerMenu.slots) {
                    if (s.container == p.getInventory() || !s.hasItem() || !s.mayPickup(p)) continue; ItemStack i = s.getItem(); int want = left.getOrDefault(i.getItem(), 0); if (want <= 0 || !i.isComponentsPatchEmpty() || Gear.precious(i)) continue;
                    int n = Math.min(want, Shelf.free(p, p.containerMenu, s)); if (n <= 0) continue; int to = -1; for (int k = 35; k >= 0; k--) if (mine[k] && p.getInventory().getItem(k).isEmpty()) { to = k; break; } int put = -1; for (Slot q : p.containerMenu.slots) if (q.container == p.getInventory() && q.getContainerSlot() == to) put = q.index; if (put < 0) break;
                    int c = i.getCount(), pick = ClickType.PICKUP.ordinal(); if (c > i.getMaxStackSize()) { if (n < i.getMaxStackSize()) continue; clicks.add(new int[]{s.index, 0, pick}); clicks.add(new int[]{put, 0, pick}); n = i.getMaxStackSize(); } // a drawer hands out one stack at a time
                    else if (n == c) { clicks.add(new int[]{s.index, 0, pick}); clicks.add(new int[]{put, 0, pick}); }
                    else if (n >= c - 6) { clicks.add(new int[]{s.index, 0, pick}); for (int k = 0; k < c - n; k++) clicks.add(new int[]{s.index, 1, pick}); clicks.add(new int[]{put, 0, pick}); }
                    else if (n <= 6) { clicks.add(new int[]{s.index, 0, pick}); for (int k = 0; k < n; k++) clicks.add(new int[]{put, 1, pick}); clicks.add(new int[]{s.index, 0, pick}); }
                    else if ((c + 1) / 2 <= want) { clicks.add(new int[]{s.index, 1, pick}); clicks.add(new int[]{put, 0, pick}); n = (c + 1) / 2; } // half now, the rest on the next look
                    else { n = Math.min(want, 31); clicks.add(new int[]{s.index, 0, pick}); for (int k = 0; k < n; k++) clicks.add(new int[]{put, 1, pick}); clicks.add(new int[]{s.index, 0, pick}); }
                    left.merge(i.getItem(), -n, Integer::sum); took.merge(i.getItem(), n, Integer::sum); return null;
                }
                if (wait++ < 4 + gap) return null; Craft.look(p, at); boolean more = false; for (Item i : left.keySet()) more |= left.get(i) > 0 && Craft.in(at, i) > 0; if (more && room(p) > 0) shut.add(at); Storage.dropUse(p); at = null; go(Do.PICK); // it's locked or it's all filled with something inside
            }
            case DUMP -> { Shift.note = "throwing the junk away"; String r = dump(p); if (r != null) { if (r.isEmpty()) go(Do.PICK); else return r; } }
        }
        return null;
    }
    /** Why there's no place to throw things away, or null. Asked before anything is taken out. */
    private static String nowhere() { if (Storage.can() != null) return null; String c = Home.clean(Fighter.TRASH_CMD.get()); return !c.isEmpty() && Cmds.has(c.split(" ")[0]) ? null : (c.isEmpty() ? "No trash command is set" : "This server has no /" + c) + ", so put down a trash can at home, look at it and press Use trash can on the Items page."; }
    private static void go(Do d) { doing = d; wait = 0; sent = 0; }
    /** Into the player's own trash can, or the one the server's command opens. Null while busy, "" when done. */
    private static String dump(LocalPlayer p) {
        Home.Chest can = Storage.can(); wait++; boolean ready;
        if (can != null) { at = can.pos(); int r = open(p); if (r < 0) return "I can't get to your trash can. " + held(p); ready = r == 1; }
        else { String c = Home.clean(Fighter.TRASH_CMD.get()); if (nowhere() != null) return nowhere() + " " + held(p);
            var s = Minecraft.getInstance().screen; ready = p.containerMenu != p.inventoryMenu && s != null && s.getTitle().getString().toLowerCase(Locale.ROOT).contains("trash");
            if (!ready) { if (p.containerMenu != p.inventoryMenu && wait > 40) p.closeContainer(); if (sent == 0 || wait > 100 + 10 * Lag.gap()) { if (++sent > 5) return "The trash can doesn't open. " + held(p); wait = 1; p.connection.sendCommand(c); } return null; } }
        if (!ready || time % Lag.gap() != 0 || !Storage.ready(p)) return null;
        for (int i = 0; i < 36; i++) if (mine[i] && !p.getInventory().getItem(i).isEmpty()) { ItemStack was = p.getInventory().getItem(i); if (!list().containsKey(was.getItem()) || !was.isComponentsPatchEmpty() || needed(was.getItem()) != null || was.getCount() > took.getOrDefault(was.getItem(), 0)) { mine[i] = false; continue; } // picked up on the way: not ours to throw away
            for (Slot x : p.containerMenu.slots) if (x.container == p.getInventory() && x.getContainerSlot() == i) { int n = was.getCount(); Gear.click(p, p.containerMenu, x.index, 0, ClickType.QUICK_MOVE); int went = n - p.getInventory().getItem(i).getCount(); gone += went; took.merge(was.getItem(), -went, Integer::sum); if (++seen > 400) return "The trash can is full. " + held(p); return null; } }
        seen = 0; if (can != null) Storage.dropUse(p); else p.closeContainer(); at = null; return "";
    }
    private static String held(LocalPlayer p) { int n = 0; for (int i = 0; i < 36; i++) if (mine[i]) n += p.getInventory().getItem(i).getCount(); return gone + " items are gone" + (n > 0 ? ", " + n + " are still in my bag." : "."); }
    private static int room(LocalPlayer p) { int n = 0; for (int i = 0; i < 36; i++) if (mine[i] && p.getInventory().getItem(i).isEmpty()) n++; return n; }
    private static boolean load(LocalPlayer p) { for (int i = 0; i < 36; i++) if (mine[i] && !p.getInventory().getItem(i).isEmpty() && list().containsKey(p.getInventory().getItem(i).getItem())) return true; return false; }
    private static int opened; private static int open(LocalPlayer p) { int r = Storage.use(p, at); if (r == 1) { if (++opened < 6 + 2 * Lag.gap()) return 0; fails = 0; return 1; } opened = 0; if (r < 0 && ++fails > 2) { fails = 0; misses++; shut.add(at); return -1; } return 0; }
}
