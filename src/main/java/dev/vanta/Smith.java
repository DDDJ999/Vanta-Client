package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

/** Makes a sword, armor and a pickaxe at home out of what's in the chests, when that beats what the player has. */
final class Smith {
    /** Which squares of the crafting grid get the metal and which get a stick */
    private record Recipe(Item out, Item metal, int[] cells, int[] sticks) {}
    private static final int[] HEAD = {1, 2, 3, 4, 6}, BODY = {1, 3, 4, 5, 6, 7, 8, 9}, LEGS = {1, 2, 3, 4, 6, 7, 9}, FEET = {1, 3, 4, 6}, NONE = {};
    // the most useful first, in case there isn't enough for everything
    private static final Recipe[][] LIST = {
        both(Items.DIAMOND_SWORD, Items.IRON_SWORD, new int[]{2, 5}, new int[]{8}),
        both(Items.DIAMOND_CHESTPLATE, Items.IRON_CHESTPLATE, BODY, NONE), both(Items.DIAMOND_LEGGINGS, Items.IRON_LEGGINGS, LEGS, NONE),
        both(Items.DIAMOND_HELMET, Items.IRON_HELMET, HEAD, NONE), both(Items.DIAMOND_BOOTS, Items.IRON_BOOTS, FEET, NONE),
        both(Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE, new int[]{1, 2, 3}, new int[]{5, 8})};
    private static Recipe[] both(Item d, Item i, int[] cells, int[] sticks) {
        Recipe a = new Recipe(d, Items.DIAMOND, cells, sticks), b = new Recipe(i, Items.IRON_INGOT, cells, sticks);
        // stone will do when there's no metal at all
        return sticks.length == 0 ? new Recipe[]{a, b} : new Recipe[]{a, b, new Recipe(sticks.length == 1 ? Items.STONE_SWORD : Items.STONE_PICKAXE, Items.COBBLESTONE, cells, sticks)};
    }
    private static int kind(Item metal) { return metal == Items.DIAMOND ? 0 : metal == Items.IRON_INGOT ? 1 : 5; }

    /** What each chest held the last time it was open */
    private static final Map<BlockPos, int[]> stock = new HashMap<>();
    private static final List<Recipe> todo = new ArrayList<>();
    private static final Set<Item> cant = new HashSet<>();
    private static final Deque<int[]> clicks = new ArrayDeque<>();
    private static boolean planned, tidy; private static int wait, tries; private static Item expect;
    static final List<String> made = new ArrayList<>();

    private static final Map<BlockPos, Integer> visits = new HashMap<>();
    static void halt() { clicks.clear(); }
    static void begin() { visits.clear(); stock.clear(); todo.clear(); clicks.clear(); planned = tidy = false; tries = 0; expect = null; made.clear(); pack = null; }
    static void reset() { begin(); cant.clear(); }
    static boolean wanted() { return !Craft.handing() && Pots.shopping == null && !Shift.craft && !Shift.build && Fighter.SMITH.get() && Fighter.GEAR.get(); }

    private static int kind(ItemStack s) { return s.is(Items.DIAMOND) ? 0 : s.is(Items.IRON_INGOT) ? 1 : s.is(Items.STICK) ? 2 : s.is(ItemTags.PLANKS) ? 3 : s.is(ItemTags.LOGS) ? 4 : s.is(ItemTags.STONE_TOOL_MATERIALS) ? 5 : -1; }
    /** Notes what's in the chest that's open now. */
    static void look(LocalPlayer p, BlockPos at) {
        int[] n = new int[6];
        for (Slot s : p.containerMenu.slots) if (s.container != p.getInventory() && s.hasItem()) { int k = kind(s.getItem()); if (k >= 0) n[k] += Shelf.free(p, p.containerMenu, s); }
        stock.put(at, n);
    }
    static int bag(LocalPlayer p, int kind) { int n = 0; for (ItemStack s : p.getInventory().items) if (kind(s) == kind) n += s.getCount(); Item one = kind == 0 ? Items.DIAMOND : kind == 1 ? Items.IRON_INGOT : kind == 2 ? Items.STICK : kind == 5 ? Items.COBBLESTONE : null; return one == null ? n : Math.max(0, n - Craft.due(one)); }
    private static int home(int kind) { int n = 0; for (int[] c : stock.values()) n += c[kind]; return n; }

    /** Decides what to make, once every chest has been looked into. */
    private static void plan(LocalPlayer p) {
        planned = true; todo.clear(); road = false;
        int[] have = new int[6]; for (int k = 0; k < 6; k++) have[k] = bag(p, k) + home(k);
        int keep = Fighter.SMITH_KEEP.get();
        if (Gear.best(p, 0) == 0 && Shift.needsPick()) { // no pickaxe at all: that comes before everything else, and may use what's normally left at home
            Recipe[] r = LIST[LIST.length - 1]; int sticks = have[2] + have[3] / 2 * 4 + have[4] * 8;
            Recipe x = sticks < 2 ? null : have[0] - keep >= 3 && !cant.contains(r[0].out) ? r[0] : have[1] >= 3 && !cant.contains(r[1].out) ? r[1] : have[5] >= 3 && !cant.contains(r[2].out) ? r[2] : have[0] >= 3 && !cant.contains(r[0].out) ? r[0] : null;
            if (x != null) { todo.add(x); have[kind(x.metal)] -= 3; if (have[2] >= 2) have[2] -= 2; else have[4] = Math.max(0, have[4] - 1); }
        }
        for (int k = 0; k < 2; k++) have[k] -= keep;
        list(p, have);
    }
    private static boolean road;
    /** Away from home it only replaces what's gone or worn out, so what it mines isn't used up on small improvements. */
    private static boolean missing(LocalPlayer p, Recipe x) {
        if (x.out instanceof ArmorItem a) { var e = a.getEquipmentSlot(); return p.getItemBySlot(e).isEmpty() && !Gear.has(p, e); }
        return x.sticks.length == 1 ? !Gear.armed(p) : Gear.best(p, 0) == 0;
    }
    /** What it could make right here from what it carries. */
    static boolean planRoad(LocalPlayer p) { return planRoad(p, false); }
    /** pack: count the kit in the backpack too */
    static boolean planRoad(LocalPlayer p, boolean pack) {
        begin(); planned = road = true;
        int[] have = new int[6]; for (int k = 0; k < 6; k++) { int q = k; have[k] = bag(p, k) + (pack ? Pack.kit(p, s -> kind(s) == q) : 0); }
        list(p, have); return !todo.isEmpty();
    }
    private static void list(LocalPlayer p, int[] have) {
        int sticks = have[2] + have[3] / 2 * 4 + have[4] * 8;
        for (Recipe[] r : LIST) for (Recipe x : r) {
            int k = kind(x.metal);
            if (todo.contains(r[0]) || todo.contains(r[1]) || r.length > 2 && todo.contains(r[2])) break;
            if (road && !missing(p, x)) break;
            if (cant.contains(x.out) || have[k] < x.cells.length || sticks < x.sticks.length || !Gear.upgrade(p, new ItemStack(x.out))) continue;
            have[k] -= x.cells.length; sticks -= x.sticks.length; todo.add(x); break;
        }
    }
    private static int[] need(LocalPlayer p) {
        int[] n = new int[6];
        for (Recipe x : todo) { n[kind(x.metal)] += x.cells.length; n[2] += x.sticks.length; }
        int missing = n[2] - bag(p, 2) - home(2);
        if (missing > 0) { int planks = (missing + 3) / 4 * 2; n[2] -= missing; if (bag(p, 3) + home(3) >= planks) n[3] = planks; else n[4] = (planks + 3) / 4; }
        for (int k = 0; k < 6; k++) n[k] = Math.max(0, n[k] - bag(p, k));
        return n;
    }
    /** A chest that holds something it still needs, or null. */
    static BlockPos source(LocalPlayer p) {
        if (!planned) plan(p);
        if (todo.isEmpty()) return null;
        int[] n = need(p);
        for (var e : stock.entrySet()) for (int k = 0; k < 6; k++) if (n[k] > 0 && e.getValue()[k] > 0 && visits.merge(e.getKey(), 1, Integer::sum) <= 3) return e.getKey();
        return null;
    }
    static boolean ready() { return planned && !todo.isEmpty(); }
    /** True once, after crafting, so that what's left over goes back into the chests. */
    static boolean leftovers() { boolean t = tidy; tidy = false; return t; }
    static void giveUp() { todo.clear(); clicks.clear(); expect = null; tidy = true; }

    /** Takes what's needed out of the open chest. Returns true when done with it. */
    static boolean take(LocalPlayer p, BlockPos at) {
        if (!clicks.isEmpty()) { int[] c = clicks.poll(); Gear.click(p, p.containerMenu, c[0], c[1], ClickType.values()[c[2]]); wait = 0; return false; }
        if (wait < 3) { wait++; return false; }
        int[] n = need(p);
        for (Slot s : p.containerMenu.slots) {
            if (s.container == p.getInventory() || !s.hasItem() || !s.mayPickup(p)) continue;
            int k = kind(s.getItem());
            if (k < 0 || n[k] <= 0 || Gear.free(p) == 0) continue;
            if (!Kit.split(p, p.containerMenu, s, n[k], clicks)) continue;
            wait = 0; return false;
        }
        if (wait++ < 9) return false;
        wait = 0; stock.put(at, new int[6]); // whatever it had is in the bag now, or can't be had
        return true;
    }

    /** One step at the crafting table. Returns true when everything is made. */
    /** The squares of the backpack's crafting upgrade while that's what it works on, the result first */
    static List<Slot> pack;
    private static Slot at(AbstractContainerMenu m, int i) { return pack != null && m == p().containerMenu && m != p().inventoryMenu ? pack.get(i) : m.getSlot(i); }
    private static LocalPlayer p() { return net.minecraft.client.Minecraft.getInstance().player; }
    /** From a square of the backpack's grid to an empty place in the bag. A shift-click would put it into the backpack. */
    private static void out(LocalPlayer p, Slot from) { Set<Integer> used = new HashSet<>(); for (int[] c : clicks) used.add(c[0]); for (Slot q : p.containerMenu.slots) if (q.container == p.getInventory() && q.getContainerSlot() < 36 && !q.hasItem() && !used.contains(q.index)) { int pick = ClickType.PICKUP.ordinal(); clicks.add(new int[]{from.index, 0, pick}); clicks.add(new int[]{q.index, 0, pick}); return; } }
    static boolean craft(LocalPlayer p) {
        AbstractContainerMenu m = p.containerMenu;
        if (!clicks.isEmpty()) { int[] c = clicks.poll(); Gear.click(p, m, c[0], c[1], ClickType.values()[c[2]]); wait = 0; return false; }
        if (expect != null) { // the grid is filled: only take what it was meant to become
            ItemStack r = at(m, 0).getItem();
            boolean right = expect == Items.OAK_PLANKS ? r.is(ItemTags.PLANKS) : r.is(expect);
            if (!right && wait++ < 10) return false;
            wait = 0;
            Item was = expect; expect = null;
            if (right) {
                if (pack == null) Gear.click(p, m, 0, 0, ClickType.QUICK_MOVE); else out(p, pack.get(0)); tries = 0;
                if (was != Items.OAK_PLANKS && was != Items.STICK) { made.add(new ItemStack(was).getHoverName().getString()); todo.removeIf(x -> x.out == was); }
            } else if (++tries > 2) { cant.add(was); todo.removeIf(x -> x.out == was || was == Items.STICK && x.sticks.length > 0 || was == Items.OAK_PLANKS && x.sticks.length > 0); tries = 0; }
            clear(p, m);
            return false;
        }
        if (wait++ < 2) return false;
        wait = 0;
        while (!todo.isEmpty()) {
            Recipe x = todo.get(0); int k = kind(x.metal);
            if (bag(p, k) < x.cells.length || Gear.free(p) == 0) { todo.remove(0); continue; }
            if (bag(p, 2) < x.sticks.length) {
                if (bag(p, 3) >= 2) { lay(p, 3, new int[]{1, 4}); expect = Items.STICK; }
                else if (bag(p, 4) >= 1) { lay(p, 4, new int[]{1}); expect = Items.OAK_PLANKS; }
                else { todo.remove(0); continue; }
                return false;
            }
            lay(p, k, x.cells); lay(p, 2, x.sticks); expect = x.out;
            return false;
        }
        tidy = true;
        if (!made.isEmpty()) Fighter.say((road ? "Made on the road: " : "Made at home: ") + String.join(", ", made) + ".");
        return true;
    }
    /** Makes a crafting table in the player's own small grid. One step a call, true when there is one or there's no wood. */
    static boolean table(LocalPlayer p) { return make(p, p.inventoryMenu, Items.CRAFTING_TABLE, new int[]{1, 2, 3, 4}); }
    /** A chest, on the crafting table that's open now */
    static boolean chest(LocalPlayer p) { return make(p, p.containerMenu, Items.CHEST, new int[]{1, 2, 3, 4, 6, 7, 8, 9}); }
    private static boolean is(ItemStack r, Item what) { return r.is(what) || what == Items.CHEST && r.getItem() instanceof BlockItem b && b.getBlock() instanceof net.minecraft.world.level.block.ChestBlock; } // some mods give every wood its own chest
    private static boolean make(LocalPlayer p, AbstractContainerMenu m, Item what, int[] cells) {
        if (!clicks.isEmpty()) { int[] c = clicks.poll(); Gear.click(p, m, c[0], c[1], ClickType.values()[c[2]]); wait = 0; return false; }
        if (expect != null) {
            ItemStack r = m.getSlot(0).getItem(); boolean right = expect == Items.OAK_PLANKS ? r.is(ItemTags.PLANKS) : is(r, expect);
            if (!right && wait++ < 10) return false;
            wait = 0; expect = null; if (right) Gear.click(p, m, 0, 0, ClickType.QUICK_MOVE); else tries++;
            clear(p, m); return false;
        }
        if (wait++ < 2) return false;
        wait = 0;
        if (tries > 2 || p.getInventory().items.stream().anyMatch(s -> is(s, what))) return true;
        if (bag(p, 3) >= cells.length) { lay(p, 3, cells); expect = what; }
        else if (bag(p, 4) >= 1) { lay(p, 4, new int[]{1}); expect = Items.OAK_PLANKS; }
        else return true;
        return false;
    }
    /** Spreads one kind of material over squares of the grid, one in each. */
    private static void lay(LocalPlayer p, int kind, int[] cells) {
        int c = 0, pick = ClickType.PICKUP.ordinal();
        for (int i = 0; i < 36 && c < cells.length; i++) {
            ItemStack s = p.getInventory().getItem(i); if (kind(s) != kind) continue;
            // two sorts of planks still make sticks, so any stack will do
            int n = s.getCount(), at = -1; for (Slot q : p.containerMenu.slots) if (q.container == p.getInventory() && q.getContainerSlot() == i) at = q.index;
            if (at < 0) continue;
            clicks.add(new int[]{at, 0, pick});
            while (n > 0 && c < cells.length) { clicks.add(new int[]{at(p.containerMenu, cells[c++]).index, 1, pick}); n--; }
            if (n > 0) clicks.add(new int[]{at, 0, pick});
        }
    }
    private static void clear(LocalPlayer p, AbstractContainerMenu m) { for (int i = 1; i <= (m == p.inventoryMenu ? 4 : 9); i++) if (at(m, i).hasItem()) { if (pack != null && m != p.inventoryMenu) out(p, at(m, i)); else clicks.add(new int[]{i, 0, ClickType.QUICK_MOVE.ordinal()}); } }
}
