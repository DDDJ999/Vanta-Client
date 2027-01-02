package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;

/**
 * The auto crafter. Takes an order such as 128 pipes, works out every step from the pack's own recipes, uses what's in the chests at home,
 * and goes out for whatever is missing: mining, chopping, digging or farming mobs. Smelting and the crafting table are part of it.
 */
final class Craft {
    /** One way to make something. cells = the crafting grid row by row, or the single thing to smelt. */
    record Way(ResourceLocation id, Item out, int n, List<Ingredient> cells, int w, int h, boolean smelt, boolean small, boolean use) { Way(ResourceLocation id, Item out, int n, List<Ingredient> cells, int w, int h, boolean smelt, boolean small) { this(id, out, n, cells, w, h, smelt, small, false); } }
    /** Do this so many times, with these exact items in the cells (null = empty) */
    record Step(Way way, Item[] with, int times) { String nice() { return times * way.n + " " + name(way.out); } }
    static final class Plan { final List<Step> steps = new ArrayList<>(); final Map<Item, Integer> lack = new LinkedHashMap<>(); boolean table, furnace; Set<Item> own = Set.of(); }
    static final class Order { final Item item; int n, made; final boolean quiet; final String why; boolean again, asked; int trips, tries, stuck, least = Integer.MAX_VALUE; Item root; Order(Item i, int n, boolean quiet, String why) { item = i; this.n = n; this.quiet = quiet; this.why = why; root = i; } int left() { return Math.max(0, n - made); }
        /** Something that comes from outside as it is, like coal: counted by how many more there are than at the start */
        int base = -1; void count(LocalPlayer p) { if (base >= 0) made = Math.max(made, pool(p).getOrDefault(item, 0) - base); } }

    static String name(Item i) { return Names.of(i); }
    static final Deque<Order> orders = new ArrayDeque<>();
    static boolean active() { return Shift.craft && !orders.isEmpty(); }
    static Order now() { return orders.peekFirst(); }

    // ---------------------------------------------------------------- the pack's recipes

    private static volatile Map<Item, List<Way>> book = Map.of(); private static volatile Object from; static volatile int recipes; static volatile long pricedIn = -1;
    /** Reads all recipes once per server, next to the game so it doesn't stutter. */
    static void read(LocalPlayer p) {
        RecipeManager m = p.level().getRecipeManager(); if (m == from || m.getRecipes().isEmpty()) return; from = m; book = Map.of(); price = Map.of(); listed.clear(); livesOf.clear(); alike.clear(); groups.clear(); troubles.clear(); logs.clear(); cant.clear(); fails.clear(); clashes.clear(); Same.forget();
        List<RecipeHolder<?>> all = new ArrayList<>(m.getRecipes()); var access = p.level().registryAccess();
        Thread t = new Thread(() -> {
            Map<Item, List<Way>> b = new HashMap<>(); int n = 0;
            for (RecipeHolder<?> held : all) try { Recipe<?> r = held.value();
                if ("create:item_application".equals(String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(r.getType())))) { // a block put down and something used on it
                    ItemStack x = r.getResultItem(access); if (r.getIngredients().size() == 2 && x.getItem() instanceof BlockItem && x.getCount() == 1 && plain(x)) { b.computeIfAbsent(x.getItem(), k -> new ArrayList<>()).add(new Way(held.id(), x.getItem(), 1, List.copyOf(r.getIngredients()), 2, 1, false, true, true)); n++; } continue; }
                if ("create:sandpaper_polishing".equals(String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(r.getType())))) { ItemStack x = r.getResultItem(access); if (r.getIngredients().size() == 1 && !x.isEmpty() && x.getCount() == 1 && plain(x)) { b.computeIfAbsent(x.getItem(), k -> new ArrayList<>()).add(new Way(held.id(), x.getItem(), 1, List.copyOf(r.getIngredients()), 1, 1, false, true, true)); n++; } continue; }
                boolean smelt = r.getType() == RecipeType.SMELTING; if (!smelt && !(r instanceof CraftingRecipe) || r.isSpecial()) continue;
                ItemStack out = r.getResultItem(access); if (out.isEmpty() || !plain(out)) continue; // a new tool carries a tag too, for its damage
                List<Ingredient> cells = new ArrayList<>(r.getIngredients()); if (cells.isEmpty() || cells.size() > 9) continue;
                int w = 3, h = 3;
                if (r instanceof ShapedRecipe s) { w = s.getWidth(); h = s.getHeight(); if (w > 3 || h > 3 || cells.size() != w * h) continue; }
                else if (!smelt && !(r instanceof ShapelessRecipe) && r.getClass().getName().toLowerCase(Locale.ROOT).contains("shaped")) continue;
                else { cells.removeIf(Ingredient::isEmpty); w = cells.size() <= 4 ? 2 : 3; h = (cells.size() + w - 1) / w; }
                if (cells.stream().allMatch(Ingredient::isEmpty) || !smelt && !r.canCraftInDimensions(3, 3)) continue;
                b.computeIfAbsent(out.getItem(), k -> new ArrayList<>()).add(new Way(held.id(), out.getItem(), out.getCount(), cells, w, h, smelt, !smelt && w <= 2 && h <= 2)); n++;
            } catch (RuntimeException | LinkageError e) { /* one odd recipe doesn't matter */ }
            for (Item k : List.of(Items.LAVA_BUCKET, Items.WATER_BUCKET)) b.computeIfAbsent(k, x -> new ArrayList<>()).add(new Way(ResourceLocation.fromNamespaceAndPath("vanta", "scoop/" + path(k)), k, 1, List.of(Ingredient.of(Items.BUCKET)), 1, 1, false, true, true)); // a pool will do, no recipe needed
            for (Block k : BuiltInRegistries.BLOCK) if (k.asItem() != Items.AIR && k.defaultBlockState().is(BlockTags.LOGS)) { var to = AxeItem.getAxeStrippingState(k.defaultBlockState()); if (to != null && to.getBlock().asItem() != Items.AIR) { b.computeIfAbsent(to.getBlock().asItem(), x -> new ArrayList<>()).add(new Way(ResourceLocation.fromNamespaceAndPath("vanta", "strip/" + BuiltInRegistries.BLOCK.getKey(k).toString().replace(':', '/')), to.getBlock().asItem(), 1, List.of(Ingredient.of(k)), 1, 1, false, true, true)); n++; } }
            if (from != m) return; Map<Item, List<Way>> first = new HashMap<>(); b.forEach((i, l) -> first.put(i, List.copyOf(l))); book = first; recipes = n; Worth.index(all.stream().<Recipe<?>>map(RecipeHolder::value).toList(), access); RunLog.add("Read " + n + " recipes");
            // it can plan now. What everything costs comes after, and only makes it better at it
            try { long at = System.nanoTime(); Map<Item, Double> cost = prices(b); Map<Item, List<Way>> neat = new HashMap<>(); b.forEach((i, l) -> { tidy(l, cost); neat.put(i, List.copyOf(l)); }); if (from == m) { price = cost; book = neat; pricedIn = (System.nanoTime() - at) / 1_000_000; RunLog.add("Worked out what things cost in " + pricedIn + " ms"); } }
            catch (RuntimeException | LinkageError e) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("No price list, planning without one", e); RunLog.add("Couldn't work out what things cost, planning without that: " + e); }
        }, "Vanta recipes");
        t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); t.start();
    }
    static void reread() { from = null; }
    static boolean ready() { return !book.isEmpty(); }
    static boolean makes(Item i) { return book.containsKey(i); }
    static Set<Item> makeable() { return book.keySet(); }
    static Map<Item, List<Way>> book() { return book; }
    /** Recipes that turned out not to work here, such as ones that need a skill or a stage */
    private static final Set<ResourceLocation> cant = new HashSet<>();

    // ---------------------------------------------------------------- what there is

    private static final Map<BlockPos, Map<Item, Integer>> stock = new HashMap<>();
    /** Notes what's in the chest that's open now. */
    static void look(LocalPlayer p, BlockPos at) { Where.look(p, at);
        Map<Item, Integer> m = new HashMap<>();
        for (Slot s : p.containerMenu.slots) if (s.container != p.getInventory() && s.hasItem() && plain(s.getItem()) && s.mayPickup(p) && Shelf.free(p, p.containerMenu, s) > 0) m.merge(s.getItem().getItem(), Shelf.free(p, p.containerMenu, s), Integer::sum);
        stock.put(at.immutable(), m);
    }
    /** What came out of the grid last */
    private static Item got;
    /** Ingredients that make something else in this recipe, because another mod uses the same pattern */
    private static final Set<String> clashes = new HashSet<>();
    private static boolean usable(Way w, Item i) { return clashes.isEmpty() || !clashes.contains(w.id + " " + i); }
    /** Don't use these for it again. False when there's no other choice. */
    private static boolean clash(Step s) { boolean any = false; for (int c = 0; c < s.with.length; c++) if (s.with[c] != null && items(s.way.cells.get(c)).size() > 1) any |= clashes.add(s.way.id + " " + s.with[c]); return any; }
    static Way way(ResourceLocation id) { if (book != byIdOf) { Map<ResourceLocation, Way> m = new HashMap<>(); book.values().forEach(l -> l.forEach(w -> m.put(w.id, w))); byId = m; byIdOf = book; } return byId.get(id); }
    private static Map<ResourceLocation, Way> byId = Map.of(); private static Object byIdOf;
    /** The recipe the player picked for something. It goes before any other, as long as that order is open. */
    static final Map<Item, Way> picked = new HashMap<>();
    private static boolean plain(ItemStack s) { return s.isComponentsPatchEmpty() || s.isDamageableItem() && (s.getDamageValue() == 0 || life(s.getItem()) > 0) && !s.isEnchanted() && !s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME); }
    /** For how many crafts it lasts, when it comes back out of the grid like a hammer does. 0 when it's used up. */
    static int life(Item i) { return lives.computeIfAbsent(i, x -> { try { ItemStack s = new ItemStack(x); return s.hasCraftingRemainingItem() && s.getCraftingRemainingItem().is(x) ? s.isDamageableItem() ? Math.max(1, s.getMaxDamage()) : MOST : 0; } catch (RuntimeException | LinkageError e) { return 0; } }); }
    private static final Map<Item, Integer> lives = new java.util.concurrent.ConcurrentHashMap<>(); private static final Map<List<Item>, Integer> livesOf = Collections.synchronizedMap(new IdentityHashMap<>());
    private static int life(List<Item> l) { return livesOf.computeIfAbsent(l, x -> { int n = x.isEmpty() ? 0 : MOST; for (Item i : x) if ((n = Math.min(n, life(i))) == 0) break; return n; }); }
    /** How many of these it takes for so many crafts */
    private static long takes(List<Item> l, int cells, long times) { int n = life(l); return n == 0 ? cells * times : cells * ((times + n - 1) / n); }
    private static volatile Set<Item> now = Set.of(); private static volatile boolean nowRuns, nowDone; private static long nowAt; private static Map<Item, Integer> nowOf = Map.of();
    static boolean nowReady() { return nowDone; }
    /** Everything there's enough for in the chests and the bag, also over a few steps. Counted again when something changed. */
    static Set<Item> now(LocalPlayer p) {
        long t = System.currentTimeMillis(); if (nowRuns || t - nowAt < 2000) return now; nowAt = t; Map<Item, Integer> have = new HashMap<>(); for (var m : stock.values()) m.forEach((i, n) -> have.merge(i, n, Craft::plus)); for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && plain(s)) have.merge(s.getItem(), s.getCount(), Craft::plus);
        if (have.equals(nowOf) && nowDone) return now; nowOf = have; nowRuns = true;
        java.util.concurrent.CompletableFuture.runAsync(() -> { // what one step makes counts for the next one. Rough: it doesn't add up two parts that share a material
            Map<Item, Integer> got = new HashMap<>(have); Set<Item> made = new HashSet<>(); for (int round = 0; round < 4; round++) { Map<Item, Integer> more = new HashMap<>(); for (var e : book.entrySet()) { if (made.contains(e.getKey())) continue; int k = 0; for (Way w : e.getValue()) { if (++k > 40) break; if (cant.contains(w.id)) continue; long times = 100_000; for (var g : groups(w).entrySet()) { long n = 0; boolean lasts = life(g.getKey()) > 0; for (Item x : g.getKey()) if (usable(w, x)) { n += got.getOrDefault(x, 0); if (lasts && n > 0) break; } if (!lasts) times = Math.min(times, n / g.getValue().size()); else if (n == 0) times = 0; if (times == 0) break; } if (times > 0) { more.put(e.getKey(), (int) Math.min(1_000_000, times * w.n)); break; } } } if (more.isEmpty()) break; more.forEach((i, n) -> { made.add(i); got.merge(i, n, Craft::plus); }); }
            now = made;
        }).whenComplete((v, x) -> { nowRuns = false; nowDone = true; if (x != null) org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't work out what can be made", x); }); return now;
    }
    private static Set<Item> there = Set.of(); private static long thereAt;
    /** Every kind of thing in the chests it has looked into */
    static Set<Item> there() { long t = System.currentTimeMillis(); if (t - thereAt > 1000) { thereAt = t; Set<Item> s = new HashSet<>(); for (var m : stock.values()) m.forEach((i, n) -> { if (n > 0) s.add(i); }); there = s; } return there; }
    static int stock(Item i) { int n = 0; for (var m : stock.values()) n += m.getOrDefault(i, 0); return n; }
    /** A chest at home that has this, or null. */
    static BlockPos where(Item i) { for (var e : stock.entrySet()) if (e.getValue().getOrDefault(i, 0) > 0) return e.getKey(); return null; }
    static int foodAtHome() { int n = 0; for (var m : stock.values()) for (var e : m.entrySet()) if (Port.edible(new ItemStack(e.getKey())) && !new ItemStack(e.getKey()).getFoodProperties(null).effects().stream().anyMatch(x -> !x.effect().getEffect().value().isBeneficial())) n += e.getValue(); return n; }
    static int bag(LocalPlayer p, Item i) { int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(i) && plain(s)) n += s.getCount(); return n; }
    static void forget() { boxedAt = 0; stock.clear(); Ovens.forget(); }
    /** What it made this session: not rubbish, whatever it is */
    static final Set<Item> products = new HashSet<>();
    /** What the player ordered and hasn't got into the chests yet. Nobody else may use it, and it's never kept as gear or for the road. */
    private static final Map<Item, Integer> due = new LinkedHashMap<>(); private static final Map<Item, Integer> brought = new LinkedHashMap<>();
    /** The orders have just been handed in: no making tools from them on this visit */
    static boolean handing() { return !due.isEmpty() || !brought.isEmpty(); }
    static int due(Item i) { return due.getOrDefault(i, 0); }
    private static void made(LocalPlayer p, Item i, int n) { if (n > 0 && !Home.chests().isEmpty()) due.merge(i, n, Craft::plus); }
    static void stored(Item i, int n) { int d = Math.min(n, due(i)); if (d <= 0) return; brought.merge(i, d, Craft::plus); if (due.merge(i, -d, Integer::sum) <= 0) due.remove(i); }
    static void handed() { due.clear(); brought.clear(); puts = 0; }
    private static int puts;
    /** Puts on what was ordered, one piece a call, where there's an empty place for it. True while it's at it. */
    static boolean putOn(LocalPlayer p) {
        if (++puts > 200 || !Gear.handsFree(p)) return puts <= 200; if (puts % (Lag.gap() + 2) != 0) return true; if (Gear.wear(p)) return true;
        for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (s.isEmpty() || due(s.getItem()) == 0) continue; var e = p.getEquipmentSlotForItem(s); if (e.getType() == net.minecraft.world.entity.EquipmentSlot.Type.HUMANOID_ARMOR && p.getItemBySlot(e).isEmpty()) { due.remove(s.getItem()); Gear.click(p, p.inventoryMenu, i < 9 ? i + 36 : i, 0, ClickType.QUICK_MOVE); return true; } } return false;
    }
    /** Where the order ended up, going by what really went into the chests. */
    static String where(LocalPlayer p) {
        StringJoiner j = new StringJoiner(", "); boolean worn = true; int all = 0; for (var e : due.entrySet()) { int n = Math.min(e.getValue(), p.getInventory().countItem(e.getKey())); if (n <= 0) continue; all += n; worn &= new ItemStack(e.getKey()).isDamageableItem(); j.add(n + " " + name(e.getKey())); }
        String s = all == 0 ? brought.isEmpty() ? "" : "It's in your chests." : (brought.isEmpty() ? "" : "Some of it is in your chests. ") + (worn ? "I'm keeping " + j + " on me, it's better than what I had." : Shift.keeps() ? "It's in your bag." : "Still in my bag: " + j + ". Your chests have no room for it."); handed(); return s;
    }
    /** The home chests, and every other chest in the base: sorting spreads things over all of them. */
    private static List<BlockPos> boxes = List.of(); private static long boxedAt; private static Home.Spot boxedFor;
    static List<BlockPos> boxes(LocalPlayer p) {
        Home.Spot h = Home.spot(); long now = System.currentTimeMillis(); if (h == null) return List.of(); boolean same = h.equals(boxedFor);
        if (same && (now - boxedAt < 5000 || !h.near(p, 64))) { List<BlockPos> l = new ArrayList<>(boxes); for (Home.Chest c : Home.chests()) if (!l.contains(c.pos())) l.add(c.pos()); return l; }
        Set<BlockPos> have = new HashSet<>(); List<BlockPos> l = new ArrayList<>(); for (Home.Chest c : Home.chests()) { l.add(c.pos()); have.add(c.pos()); if (h.near(p, 64)) have.add(Shelf.other(p.level(), c.pos())); }
        if (h.near(p, 64)) for (BlockPos b : Sorter.chests(p)) if (l.size() < 60 && !have.contains(b) && !have.contains(Shelf.other(p.level(), b))) l.add(b);
        boxes = List.copyOf(l); boxedAt = now; boxedFor = h; return l;
    }
    /** Every chest at home that has it, the fullest first */
    static List<Map.Entry<BlockPos, Integer>> holding(Item i) { List<Map.Entry<BlockPos, Integer>> l = new ArrayList<>(); stock.forEach((b, m) -> { int n = m.getOrDefault(i, 0); if (n > 0) l.add(Map.entry(b, n)); }); l.sort((a, b) -> b.getValue() - a.getValue()); return l; }
    static List<Block> from(Item i) { List<Block> l = source(i); if (!l.isEmpty()) return l; for (Way w : book.getOrDefault(i, List.of())) if (w.smelt) for (Item x : w.cells.isEmpty() ? List.<Item>of() : items(w.cells.get(0))) { if (path(x).startsWith("raw_") && !(l = source(x)).isEmpty()) return l; } return List.of(); }
    private static String path(Item i) { return BuiltInRegistries.ITEM.getKey(i).getPath(); }
    /** Everything in the chests it has looked into, added up */
    static Map<Item, Integer> store() { Map<Item, Integer> m = new HashMap<>(); for (var c : stock.values()) c.forEach((i, n) -> m.merge(i, n, Integer::sum)); return m; }
    static int in(BlockPos b, Item i) { return stock.getOrDefault(b, Map.of()).getOrDefault(i, 0); }
    static boolean knows(BlockPos b) { return stock.containsKey(b); }
    private static Map<Item, Integer> pool(LocalPlayer p) {
        Map<Item, Integer> m = new HashMap<>(); Set<BlockPos> home = new HashSet<>(boxes(p));
        stock.keySet().retainAll(home); for (var c : stock.values()) c.forEach((i, n) -> m.merge(i, n, Integer::sum));
        for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (!s.isEmpty() && plain(s) && (!s.isDamageableItem() || life(s.getItem()) > 0)) m.merge(s.getItem(), s.getCount(), Integer::sum); }
        due.forEach((i, n) -> m.computeIfPresent(i, (k, v) -> Math.max(0, v - n))); return m;
    }

    // ---------------------------------------------------------------- planning

    private static int budget; static int TRIES = 1500; static int budget() { return budget; }
    /** Everything it takes to make this many. What's lacking at the end has to be fetched from outside. */
    static Plan plan(LocalPlayer p, Item item, int n, Map<Item, Integer> pool) {
        banned.clear(); if (System.currentTimeMillis() - knownAt > 300_000) { knownBad.clear(); knownAt = System.currentTimeMillis(); } banned.addAll(knownBad.getOrDefault(item, Set.of())); Plan first = once(p, item, n, pool); if (first.lack.isEmpty()) { banned.clear(); return first; } long t = System.nanoTime(); Plan best = first; int worst = dead(first, item);
        // it ended at something it can't get: then every recipe that needs that is out, and it looks for another way
        for (int k = 0; k < 14 && worst > 0 && System.nanoTime() - t < 120_000_000L; k++) {
            boolean more = false; for (Item x : (k == 0 ? first : last2).lack.keySet()) if (x != item && gone(x)) more |= banned.add(x); if (!more) break;
            Plan q = last2 = once(p, item, n, pool); int d = dead(q, item); if (d < worst) { worst = d; best = q; if (d == 0) knownBad.put(item, Set.copyOf(banned)); }
        }
        banned.clear(); return best;
    }
    private static final Set<Item> banned = new HashSet<>(); private static Plan last2; private static final Map<Item, Set<Item>> knownBad = new HashMap<>(); private static long knownAt;
    private static boolean hopeless(Way w, Pool pool) { for (List<Item> l : groups(w).keySet()) { boolean ok = false; for (Item x : l) if (!banned.contains(x) || pool.get(x) > 0) { ok = true; break; } if (!ok) return true; } return false; }
    private static boolean gone(Item x) { return !canGet(x) && Stock.prey(x) == null; }
    private static int dead(Plan pl, Item item) { int d = 0; for (Item x : pl.lack.keySet()) if (gone(x)) d += x == item ? 1000 : 1; return d; }
    private static Plan once(LocalPlayer p, Item item, int n, Map<Item, Integer> pool) {
        near.clear(); boolean table = false, furnace = false; int coal = 0; boolean noTable = Storage.table(p) == null, noOven = furnaces(p).isEmpty();
        for (int round = 0; ; round++) {
            budget = TRIES; Plan out = new Plan(); Map<Item, Integer> bag = new HashMap<>(pool); bag.remove(item); Pool have = new Pool(bag); // an order is for new ones, on top of what's there
            // what it has to put down first is also made first, from what's there now and not from what the rest leaves over
            if (table) make(Items.CRAFTING_TABLE, 1, have, out.steps, out.lack, new HashSet<>(), 0);
            if (furnace) make(Items.FURNACE, 1, have, out.steps, out.lack, new HashSet<>(), 0);
            if (coal > 0) make(Items.COAL, coal, have, out.steps, out.lack, new HashSet<>(), 0);
            make(item, n, have, out.steps, out.lack, new HashSet<>(), 0);
            // a big pack has hundreds of recipes for a glass pane, and those can use up all the tries. What was left over then gets tries of its own, before it's called impossible
            Set<Item> again2 = new HashSet<>(); long began = System.nanoTime(); for (boolean more = true; more && System.nanoTime() - began < 60_000_000L; ) { more = false; for (Item x : List.copyOf(out.lack.keySet())) { if (x == item || canGet(x) || !makes(x) || banned.contains(x) || !again2.add(x)) continue;
                int k = out.lack.remove(x); budget = TRIES; List<Step> first = new ArrayList<>(); make(x, k, have, first, out.lack, new HashSet<>(Set.of(item)), 0); int to = 0; while (to < out.steps.size() && !Arrays.asList(out.steps.get(to).with).contains(x)) to++; out.steps.addAll(to == out.steps.size() ? 0 : to, first); more = true; } }
            merge(out.steps);
            long smelts = 0; for (Step s : out.steps) { if (s.way.smelt) { out.furnace = true; smelts += s.times; } else if (!s.way.small) out.table = true; }
            if (round > 4) return out; boolean again = false;
            if (out.table && !table && noTable && Same.in(have.all(), Items.CRAFTING_TABLE) == null) table = again = true;
            if (out.furnace && !furnace && noOven && Same.in(have.all(), Items.FURNACE) == null) furnace = again = true;
            if (out.furnace && coal == 0 && Ovens.needsFuel(furnaces(p)) && fuel(have.all(), (int) Math.min(MOST, smelts)) == null) { coal = (int) Math.min(MOST, (smelts + 7) / 8); again = true; }
            if (!again) return out;
        }
    }
    /** The same step twice becomes one bigger step, where the first one stood. */
    private static void merge(List<Step> l) {
        for (int i = 0; i < l.size(); i++) for (int j = l.size() - 1; j > i; j--) { Step a = l.get(i), b = l.get(j); if (a.way == b.way && Arrays.equals(a.with, b.with)) {
            // only when nothing in between makes what the later one needs
            boolean ok = true; for (int k = i + 1; k < j; k++) for (Item x : b.with) ok &= x == null || l.get(k).way.out != x; if (!ok) continue;
            l.set(i, new Step(a.way, a.with, a.times + b.times)); l.remove(j); } }
    }
    /** Returns how much trouble it is. Takes from the pool what it uses, and adds what's left over. */
    private static double make(Item i, int n, Pool pool, List<Step> steps, Map<Item, Integer> lack, Set<Item> path, int depth) {
        int use = Math.min(n, pool.get(i)); if (use > 0) { pool.add(i, -use); n -= use; } if (n <= 0) return 0.01;
        double leaf = trouble(i) * n;
        List<Way> ways = path.contains(i) || depth > 10 || budget <= 0 ? List.of() : ways(i, n, pool, path);
        if (!ways.isEmpty() && trouble(i) >= 5000) leaf = 1e6 * n; // better to name the part it can't get than the thing itself
        double best = leaf; Pool bPool = null; Map<Item, Integer> bLack = null; List<Step> bSteps = null;
        path.add(i);
        int tried = 0; for (Way w : ways) {
            if (--budget < 0 || bLack != null && bLack.isEmpty() || tried >= (depth < 2 ? 3 : 2) || bPool != null && best <= fair(i, Math.max(n, ways.get(0).n)) && tried > 0 && depth > 0) break; tried++; int hold = depth < 2 && tried < ways.size() ? budget * 2 / 5 : 0; budget -= hold; // one bad idea mustn't use up all the tries: the next way gets its share
            Pool q = pool.over(); Map<Item, Integer> l = new LinkedHashMap<>(); List<Step> s = new ArrayList<>(); int times = (int) ((n + w.n - 1L) / w.n); double cost = 0.05 * times + (w.smelt ? 0.3 * times : w.use ? times : 0);
            Map<List<Integer>, List<Bit>> parts = new LinkedHashMap<>(); Map<List<Item>, List<Integer>> same = groups(w);
            for (var e : same.entrySet()) {
                if ((long) e.getValue().size() * times > MOST) { cost = Double.POSITIVE_INFINITY; break; }
                int all = e.getValue().size() * times, need = (int) takes(e.getKey(), e.getValue().size(), times); boolean lasts = life(e.getKey()) > 0; Item pick = null; int most = 0; List<Bit> bits = null;
                for (Item x : e.getKey()) { int h = q.get(x); if (h >= need && h > most && !path.contains(x) && usable(w, x)) { pick = x; most = h; } }
                if (pick != null) q.add(pick, -need);
                else {
                    List<Item> order = new ArrayList<>(e.getKey()); order.removeIf(path::contains); order.removeIf(x -> !usable(w, x)); if (!banned.isEmpty()) order.removeIf(x -> banned.contains(x) && q.get(x) < need); if (order.isEmpty()) { cost = Double.POSITIVE_INFINITY; break; }
                    if (order.size() > 1 && order.stream().anyMatch(x -> !path(x).startsWith("stripped_"))) order.removeIf(x -> path(x).startsWith("stripped_") && q.get(x) == 0); // no use stripping a log where any log will do
                    boolean big = order.size() > 40; Map<Item, long[]> key = new IdentityHashMap<>(); // worked out once each, not at every comparison
                    for (Item x : order) key.put(x, new long[]{(long) (guess(x, need, q, path, big) * 1000), near(x, q, big), rank(x)});
                    order.sort((x, y) -> Arrays.compare(key.get(x), key.get(y)));
                    // nothing like it anywhere near: then only the cheapest way from scratch counts, unless that turns out not to work
                    int tries = key.get(order.get(0))[1] >= 9 ? 1 : 2; double top = Double.MAX_VALUE; Pool tp = null; Map<Item, Integer> tl = null; List<Step> ts = null;
                    for (int k = 0; k < order.size() && (k < tries || k < 4 && top > fair(order.get(0), need)); k++) {
                        Pool q2 = q.over(); Map<Item, Integer> l2 = new LinkedHashMap<>(); List<Step> s2 = new ArrayList<>(); double c = make(order.get(k), need, q2, s2, l2, path, depth + 1);
                        if (c < top) { top = c; pick = order.get(k); tp = q2; tl = l2; ts = s2; } if (tl != null && tl.isEmpty() || depth > 0 && top <= 1.3 * price(order.get(0)) * need + 5) break; // no dearer than expected: good
                    }
                    if (tl != null && !tl.isEmpty() && !lasts) { // not enough of one sort: a bit of everything then, as a player would
                        Pool q2 = q.over(); Map<Item, Integer> l2 = new LinkedHashMap<>(); List<Step> s2 = new ArrayList<>(); List<Bit> b2 = new ArrayList<>(); double c = mixed(order, need, q2, s2, l2, b2, path, depth);
                        if (c < top) { top = c; tp = q2; tl = l2; ts = s2; bits = b2; }
                    }
                    if (tp == null) { cost = Double.POSITIVE_INFINITY; break; }
                    cost += top; q.keep(tp); s.addAll(ts); tl.forEach((x, y) -> l.merge(x, y, Craft::plus));
                }
                parts.put(e.getValue(), bits != null ? bits : List.of(new Bit(pick, all))); if (lasts) q.add(pick, need); // and it's still there afterwards
                if (cost >= best) break;
            }
            budget = Math.max(0, budget) + hold; if (cost >= best) continue;
            deal(w, parts, times, s); if ((long) times * w.n > n) q.add(i, (int) ((long) times * w.n - n));
            best = cost; bPool = q; bLack = l; bSteps = s;
        }
        path.remove(i);
        if (bPool == null) { lack.merge(i, n, Craft::plus); return leaf; }
        pool.keep(bPool); steps.addAll(bSteps); bLack.forEach((x, y) -> lack.merge(x, y, Craft::plus));
        return best;
    }
    /** So many of one thing, as part of what goes into the same sort of cell */
    private record Bit(Item item, int n) {}
    /** More of one thing than this is no order, it's a typing mistake. */
    private static final int MOST = 5_000_000;
    private static int plus(int a, int b) { return (int) Math.min(1_000_000_000L, (long) a + b); }
    /** Fills the same cells with several sorts: what's there first, then what can be made from what's there, and only the rest is missing. */
    private static double mixed(List<Item> order, int need, Pool q, List<Step> s, Map<Item, Integer> l, List<Bit> bits, Set<Item> path, int depth) {
        double cost = 0.02; int rest = need; List<Item> there = new ArrayList<>(); for (Item x : order) if (q.get(x) > 0) there.add(x);
        there.sort(Comparator.comparingInt((Item x) -> -q.get(x)));
        for (Item x : there) { int k = Math.min(rest, q.get(x)); q.add(x, -k); bits.add(new Bit(x, k)); if ((rest -= k) == 0) return cost; }
        int tries = 0; for (Item x : order) {
            int k = Math.min(rest, could(x, q, path)); if (k <= 0) continue; if (++tries > 12 || budget <= 0) break;
            Pool q2 = q.over(); Map<Item, Integer> l2 = new LinkedHashMap<>(); List<Step> s2 = new ArrayList<>(); double c = make(x, k, q2, s2, l2, path, depth + 1); if (!l2.isEmpty()) continue;
            cost += c; q.keep(q2); s.addAll(s2); bits.add(new Bit(x, k)); if ((rest -= k) == 0) return cost;
        }
        // the rest has to come from outside: the sort that's easiest to get, not more of the odd one that happens to lie around
        Item get = order.get(0); for (Item x : order) if (price(x) < 0.7 * price(get)) get = x;
        cost += make(get, rest, q, s, l, path, depth + 1); bits.add(new Bit(get, rest)); return cost;
    }
    /** At least so many of this can be made straight from what's there. A quick guess, planning it properly comes after. */
    private static int could(Item i, Pool pool, Set<Item> path) {
        long best = 0; int n = 0; if (path.contains(i)) return 0;
        for (Way w : book.getOrDefault(i, List.of())) {
            if (++n > 8) break; if (cant.contains(w.id)) continue;
            long times = MOST; for (var e : groups(w).entrySet()) { long have = 0; for (Item x : e.getKey()) if (!path.contains(x) && usable(w, x)) have += pool.get(x); times = Math.min(times, have / e.getValue().size() * Math.max(1, life(e.getKey()))); if (times == 0) break; }
            best = Math.max(best, times * w.n);
        }
        return (int) Math.min(MOST, best);
    }
    /** Deals the sorts out over the crafts. Crafts that come out the same stay one step. */
    private static void deal(Way w, Map<List<Integer>, List<Bit>> parts, int times, List<Step> s) {
        List<Map.Entry<List<Integer>, List<Bit>>> l = new ArrayList<>(parts.entrySet()); int[] bit = new int[l.size()], used = new int[l.size()];
        for (int done = 0; done < times; ) {
            Item[] with = new Item[w.cells.size()]; int run = times - done;
            for (int g = 0; g < bit.length; g++) { List<Bit> b = l.get(g).getValue(); int size = l.get(g).getKey().size(), left = b.get(bit[g]).n - used[g]; run = Math.min(run, Math.max(1, left / size)); }
            for (int g = 0; g < bit.length; g++) { List<Bit> b = l.get(g).getValue(); List<Integer> cells = l.get(g).getKey();
                for (int c : cells) { while (used[g] >= b.get(bit[g]).n) { bit[g]++; used[g] = 0; } with[c] = b.get(bit[g]).item; used[g]++; }
                used[g] += (run - 1) * cells.size(); if (used[g] >= b.get(bit[g]).n && bit[g] < b.size() - 1) { bit[g]++; used[g] = 0; } }
            s.add(new Step(w, with, run)); done += run;
        }
    }
    /** 0 = it's there, 1 or 2 = what it's made of is there, more = no idea. Oak planks when there's oak, not acacia. */
    private static int close(Item i, Pool pool, int deep) {
        if (pool.get(i) > 0) return 0; if (deep == 0) return 9;
        int best = 9, n = 0; for (Way w : book.getOrDefault(i, List.of())) { if (++n > 6) break; int worst = 0; for (Ingredient c : w.cells) if (!c.isEmpty()) { int in = 9; List<Item> l = items(c); for (int k = 0; k < Math.min(24, l.size()) && in > 0; k++) in = Math.min(in, l.get(k) == i ? 9 : close(l.get(k), pool, deep - 1)); worst = Math.max(worst, in); if (worst >= best) break; } best = Math.min(best, worst + 1); }
        return best;
    }
    private static final Map<Item, int[]> near = new HashMap<>(); // per plan, or a tag with hundreds of members takes forever
    private static final Map<Ingredient, List<Item>> listed = new java.util.concurrent.ConcurrentHashMap<>();
    private static List<Item> items(Ingredient g) { return listed.computeIfAbsent(g, k -> { Set<Item> s = new LinkedHashSet<>(); for (ItemStack x : k.getItems()) if (x.isComponentsPatchEmpty() || x.isDamageableItem()) s.add(x.getItem()); List<Item> l = List.copyOf(s); List<Item> o = alike.putIfAbsent(l, l); return o == null ? l : o; }); }
    private static final Map<List<Item>, List<Item>> alike = new java.util.concurrent.ConcurrentHashMap<>();
    /** The likeliest recipes first: those whose parts are there already, then the ones with the fewest different parts. */
    /** Some of everything it takes is there */
    private static boolean stocked(Way w, Pool pool) { for (List<Item> l : groups(w).keySet()) { boolean any = false; for (Item x : l) if (pool.get(x) > 0) { any = true; break; } if (!any) return false; } return true; }
    private static List<Way> ways(Item i, int want, Pool pool, Set<Item> path) {
        Way own = picked.get(i); if (own != null && !cant.contains(own.id)) return List.of(own); if (noScoop && (i == Items.LAVA_BUCKET || i == Items.WATER_BUCKET)) return book.getOrDefault(i, List.of()).stream().filter(w -> !cant.contains(w.id) && !w.id.getPath().startsWith("scoop/")).toList();
        List<Way> l = new ArrayList<>(); for (Way w : book.getOrDefault(i, List.of())) if (l.size() >= 600) break; else if (l.size() >= 300 && !stocked(w, pool)) continue; else if (!cant.contains(w.id) && (banned.isEmpty() || !hopeless(w, pool)) && w.cells.stream().allMatch(c -> c.isEmpty() || !items(c).isEmpty())) l.add(w);
        if (l.size() < 2) return l;
        Map<Way, Double> v = new IdentityHashMap<>();
        for (Way w : l) {
            double c = 0.05 + (w.smelt ? 0.3 : w.use ? 1 : 0) + (w.id.getNamespace().equals("minecraft") ? 0 : 0.01);
            long times = (want + w.n - 1L) / w.n; c *= times;
            for (var e : groups(w).entrySet()) {
                double min = Double.MAX_VALUE; int n = 0, need = (int) Math.min(MOST, takes(e.getKey(), e.getValue().size(), times)); List<Item> k = e.getKey(); boolean big = k.size() > 40; long there = 0;
                for (Item x : k) { if (x == i || path.contains(x)) continue; there += pool.get(x); if (there >= need) { min = 0.01; break; } min = Math.min(min, ++n <= 24 ? guess(x, need, pool, path, big) : price(x) * (need - Math.min(need, pool.get(x)))); }
                c += min;
            }
            v.put(w, c);
        }
        l.sort(Comparator.comparingDouble(v::get)); return l.size() > 7 ? l.subList(0, 7) : l;
    }

    /** What's there, layer on layer: trying something out only writes down what changes, instead of copying everything the base holds. */
    private static final class Pool {
        private final Pool under; private final Map<Item, Integer> own; private final int deep;
        Pool(Map<Item, Integer> m) { under = null; own = m; deep = 0; }
        private Pool(Pool u) { under = u; own = new HashMap<>(); deep = u.deep + 1; }
        Pool over() { return new Pool(this); }
        int get(Item i) { for (Pool p = this; p != null; p = p.under) { Integer n = p.own.get(i); if (n != null) return n; } return 0; }
        void add(Item i, int n) { own.put(i, plus(get(i), n)); }
        /** Makes real what was tried out in a layer above this one. */
        void keep(Pool top) { if (top == this) return; if (top.under != this) keep(top.under); own.putAll(top.own); }
        Map<Item, Integer> all() { return own; }
    }
    /** What one of each costs when there's nothing at all, worked out once with the recipes. It shows the planner the sensible way, so it doesn't have to try them all. */
    private static final double NEVER = 1e7; private static volatile Map<Item, Double> price = Map.of();

    /** What so many will cost with what there is now: a quick look, one step deep. */
    private static double guess(Item x, int need, Pool q, Set<Item> path, boolean big) {
        int rest = need - Math.min(need, q.get(x)); if (rest == 0) return 0; if (near(x, q, big) >= 9) return rest * price(x);
        int k = Math.min(rest, could(x, q, path)); return k * 0.1 + (rest - k) * price(x) * 0.97;
    }
    /** About what so many should cost. Much more than that and it's worth looking for another way. */
    private static double fair(Item i, int n) { return 4 * price(i) * n + 20; }

    static double cost(Item i) { return price(i); }
    private static double price(Item i) { Double d = price.get(i); return d == null ? trouble(i) : d; }
    static Map<Item, Double> prices(Map<Item, List<Way>> b) {
        Map<Item, Double> m = new IdentityHashMap<>(); List<Way> all = new ArrayList<>(); b.values().forEach(all::addAll); Map<Way, Map<List<Item>, List<Integer>>> cells = new IdentityHashMap<>(); for (Way w : all) cells.put(w, groups(w));
        for (Item i : BuiltInRegistries.ITEM) { double t = trouble(i); m.put(i, t >= 1000 ? NEVER : t); }
        for (int round = 0; round < 30; round++) {
            boolean any = false; Map<List<Item>, Double> least = new IdentityHashMap<>();
            for (Way w : all) {
                double c = 0.05 + (w.smelt ? 0.3 : w.use ? 1 : 0); for (var e : cells.get(w).entrySet()) { double min = least.computeIfAbsent(e.getKey(), l -> { double v = NEVER; for (Item x : l) v = Math.min(v, m.getOrDefault(x, NEVER)); return v; }); if (e.getKey().size() == 1 && e.getKey().get(0) == w.out) min = NEVER; c += min * e.getValue().size() / Math.max(1, life(e.getKey())); } // copying a template needs one first
                c /= w.n; if (c < m.getOrDefault(w.out, NEVER) - 1e-6) { m.put(w.out, c); any = true; }
            }
            if (!any) break;
        }
        return m;
    }
    /** Things with a great many recipes: doubles go, and the cheapest come first, so that looking at the first few hundred is enough. */
    static void tidy(List<Way> l, Map<Item, Double> cost) {
        if (l.size() < 40) return; Set<List<Object>> had = new HashSet<>(); l.removeIf(w -> { List<Object> k = new ArrayList<>(List.of(w.n, w.w, w.h, w.smelt)); for (Ingredient c : w.cells) k.add(items(c)); return !had.add(k); });
        Map<Way, Double> v = new IdentityHashMap<>(); for (Way w : l) { double c = 0; for (var e : groups(w).entrySet()) { double min = NEVER; for (Item x : e.getKey()) min = Math.min(min, cost.getOrDefault(x, NEVER)); c += min * e.getValue().size() / Math.max(1, life(e.getKey())); } v.put(w, c / w.n); } l.sort(Comparator.comparingDouble(v::get));
    }
    private static int near(Item x, Pool q, boolean big) { return near.computeIfAbsent(x, y -> new int[]{close(y, q, big ? 1 : 2)})[0]; }
    /** The cells of a recipe that take the same things */
    private static final Map<Way, Map<List<Item>, List<Integer>>> groups = Collections.synchronizedMap(new IdentityHashMap<>());
    private static Map<List<Item>, List<Integer>> groups(Way w) { return groups.computeIfAbsent(w, x -> { Map<List<Item>, List<Integer>> m = new LinkedHashMap<>(); for (int c = 0; c < x.cells.size(); c++) if (!x.cells.get(c).isEmpty()) m.computeIfAbsent(items(x.cells.get(c)), k -> new ArrayList<>()).add(c); return m; }); }
    /** The game's own things first, then by name */
    private static Map<Item, Integer> ranks; private static long rank(Item i) {
        if (ranks == null) { List<Item> l = new ArrayList<>(); BuiltInRegistries.ITEM.forEach(l::add); Map<Item, String> id = new IdentityHashMap<>(); for (Item x : l) { var k = BuiltInRegistries.ITEM.getKey(x); id.put(x, (k.getNamespace().equals("minecraft") ? "0" : "1") + k); } l.sort(Comparator.comparing(id::get)); Map<Item, Integer> m = new IdentityHashMap<>(); for (Item x : l) m.put(x, m.size()); ranks = m; }
        return ranks.getOrDefault(i, Integer.MAX_VALUE);
    }

    // ---------------------------------------------------------------- where raw things come from

    private static final Map<Item, List<Block>> source = new java.util.concurrent.ConcurrentHashMap<>(); private static volatile List<Block> ores;
    private static boolean flower(Item k) { net.minecraft.world.level.block.state.BlockState s = Block.byItem(k).defaultBlockState(); return BuiltInRegistries.ITEM.getKey(k).getNamespace().equals("minecraft") && (s.is(BlockTags.SMALL_FLOWERS) || s.is(BlockTags.TALL_FLOWERS)) && k != Items.WITHER_ROSE && k != Items.TORCHFLOWER && k != Items.PITCHER_PLANT; }
    /** Blocks that give this when they're mined, found in nature. Empty when it can't be mined. */
    static List<Block> source(Item i) {
        return source.computeIfAbsent(i, k -> {
            List<Block> l = new ArrayList<>(); String path = BuiltInRegistries.ITEM.getKey(k).getPath();
            if (path.startsWith("stripped_")) return l; // made with an axe, not found
            if (new ItemStack(k).is(ItemTags.LOGS)) return logBlocks();
            Map<Item, List<Block>> easy = Map.of(Items.COBBLESTONE, List.of(Blocks.STONE), Items.COBBLED_DEEPSLATE, List.of(Blocks.DEEPSLATE), Items.DIRT, List.of(Blocks.DIRT, Blocks.GRASS_BLOCK), Items.CLAY_BALL, List.of(Blocks.CLAY), Items.FLINT, List.of(Blocks.GRAVEL),
                Items.GLOWSTONE_DUST, List.of(Blocks.GLOWSTONE), Items.QUARTZ, List.of(Blocks.NETHER_QUARTZ_ORE), Items.AMETHYST_SHARD, List.of(Blocks.AMETHYST_CLUSTER), Items.MELON_SLICE, List.of(Blocks.MELON), Items.SNOWBALL, List.of(Blocks.SNOW));
            if (easy.containsKey(k)) return easy.get(k);
            Block crop = Map.of(Items.CARROT, Blocks.CARROTS, Items.POTATO, Blocks.POTATOES, Items.BEETROOT, Blocks.BEETROOTS, Items.BEETROOT_SEEDS, Blocks.BEETROOTS, Items.WHEAT, Blocks.WHEAT, Items.NETHER_WART, Blocks.NETHER_WART, Items.SWEET_BERRIES, Blocks.SWEET_BERRY_BUSH, Items.COCOA_BEANS, Blocks.COCOA).get(k); if (crop != null) return List.of(crop);
            if (k == Items.WHEAT_SEEDS) return List.of(Blocks.SHORT_GRASS, Blocks.TALL_GRASS); if (k == Items.BROWN_MUSHROOM || k == Items.RED_MUSHROOM || flower(k)) return List.of(Block.byItem(k));
            if (path.endsWith("_sapling")) { ResourceLocation at = BuiltInRegistries.ITEM.getKey(k); Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(at.getNamespace(), path.replace("_sapling", "_leaves"))); if (b != Blocks.AIR) return List.of(b); }
            if (Set.of(Items.SAND, Items.RED_SAND, Items.GRAVEL, Items.NETHERRACK, Items.SOUL_SAND, Items.SOUL_SOIL, Items.END_STONE, Items.OBSIDIAN, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF, Items.BASALT, Items.BLACKSTONE, Items.CALCITE, Items.CACTUS, Items.SUGAR_CANE, Items.BAMBOO, Items.PUMPKIN, Items.MAGMA_BLOCK, Items.ICE, Items.MOSS_BLOCK).contains(k)) return List.of(Block.byItem(k));
            if (ores == null) { List<Block> o = new ArrayList<>(); for (Block b : BuiltInRegistries.BLOCK) if (Places.ore(b)) o.add(b); ores = o; }
            for (Block b : oresFor(k, path)) { String g = Mix.group(b); if (g.indexOf(':') < 0 && (path.equals(g) || path.equals("raw_" + g) || path.equals(g + "_lazuli") || path.equals(g + "_gem") || path.equals(g + "_crystal")) || b.asItem() == k && path.contains("debris")) l.add(b); }
            return l;
        });
    }
    /** The ores by what they give, looked up instead of going through all of them for every item */
    private static volatile Map<String, List<Block>> byGift;
    private static List<Block> oresFor(Item k, String path) {
        Map<String, List<Block>> m = byGift; if (m == null) { m = new HashMap<>(); for (Block b : ores) { String g = Mix.group(b); if (g.indexOf(':') < 0) m.computeIfAbsent(g, x -> new ArrayList<>()).add(b); } byGift = m; }
        List<Block> l = new ArrayList<>(); Set<String> names = new LinkedHashSet<>(List.of(path)); if (path.startsWith("raw_")) names.add(path.substring(4)); for (String e : new String[]{"_lazuli", "_gem", "_crystal"}) if (path.endsWith(e)) names.add(path.substring(0, path.length() - e.length()));
        for (String n : names) l.addAll(m.getOrDefault(n, List.of())); if (path.contains("debris")) for (Block b : ores) if (b.asItem() == k && !l.contains(b)) l.add(b); return l;
    }
    private static List<Block> logBlocks; private static synchronized List<Block> logBlocks() { if (logBlocks == null) { List<Block> l = new ArrayList<>(); for (Block b : BuiltInRegistries.BLOCK) if (b.defaultBlockState().is(BlockTags.LOGS) && !path(b).startsWith("stripped") && !path(b).endsWith("_wood") && !path(b).endsWith("hyphae")) l.add(b); logBlocks = l; } return logBlocks; }
    private static String path(Block b) { return BuiltInRegistries.BLOCK.getKey(b).getPath(); }
    static Hunt.Want prey(Item i) { for (Hunt.Want w : Hunt.WANTS) if (w.icon() == i && i != Items.REDSTONE) return w; return null; }
    /** Rough effort to get one from outside. Four digits means it can't get it at all. */
    private static final Map<Item, Double> troubles = new java.util.concurrent.ConcurrentHashMap<>(); private static double trouble(Item i) { Double d = troubles.get(i); if (d == null) troubles.put(i, d = effort(i)); return d; }
    static double effort(Item i) {
        if (new ItemStack(i).is(ItemTags.LOGS) && !path(i).startsWith("stripped_")) return 1; if (i == Items.COBBLESTONE || i == Items.DIRT || i == Items.SAND) return 0.3;
        List<Block> l = source(i); if (!l.isEmpty()) return i == Items.DIAMOND || i == Items.EMERALD || i == Items.OBSIDIAN || i == Items.FLINT ? 12 : path(i).endsWith("_sapling") ? 15 : Places.ore(l.get(0)) ? 3 : 1;
        return prey(i) != null ? 8 : 5000;
    }
    static boolean canGet(Item i) { return trouble(i) < 1000; }

    // ---------------------------------------------------------------- carrying it out, at home

    private static final Map<net.minecraft.resources.ResourceLocation, Integer> fails = new HashMap<>(); private static int dry;
    private enum Do { SCAN, THINK, FETCH, USE, OPEN, LAY, TAKE, PLACE, LOAD, COOK, UNLOAD, WAIT }
    private static Do doing = Do.THINK; private static Step step; private static int k, takes, wait, time, miss, had; private static boolean exact; private static final Deque<int[]> clicks = new ArrayDeque<>();
    private static Item placing; private static BlockPos goal; private static final Set<BlockPos> shut = new HashSet<>();
    static String result = "", plan = ""; private static Plan last;
    static Plan last() { return last; }
    /** For the menu */
    static final List<Item> recent = new ArrayList<>();
    static Plan preview(LocalPlayer p, Item i, int n) { Plan pl = plan(p, i, n, pool(p)); pl.own = ownSort(p, i, n, pl); return pl; }
    /** One line of what's missing, as the player should read it */
    record Need(Item icon, int n, String name, boolean can) {}
    static List<Need> needs(Plan pl) {
        List<Need> l = new ArrayList<>(); int logs = 0, at = -1; for (var e : pl.lack.entrySet()) { Item i = e.getKey(); if (log(i) && !pl.own.contains(i)) { if (at < 0) at = l.size(); logs = plus(logs, e.getValue()); } else l.add(new Need(i, e.getValue(), name(i), canGet(i))); }
        if (logs > 0) l.add(at, new Need(Items.OAK_LOG, logs, logs == 1 ? "log (any kind)" : "logs (any kind)", true)); return l;
    }
    static boolean seen(LocalPlayer p) { return boxes(p).stream().allMatch(b -> stock.containsKey(b) || shut.contains(b)); }

    static void order(Item i, int n) { if (orders.isEmpty()) again(); orders.addLast(new Order(i, n, false, "")); }
    /** Something it needs itself comes before the player's orders. */
    static void need(Item i, int n, String why) { Order o = new Order(i, n, true, why); if (Shift.craft && now() != null) o.root = now().root; orders.addFirst(o); go(Do.THINK); }
    /** For the builder: one after the other, and when one can't be had the rest goes on. */
    static void also(Item i, int n, String why) { orders.addLast(new Order(i, n, true, why)); }
    static void clear() { picked.clear(); barren.clear(); orders.clear(); handed(); quit(); }
    static boolean began;
    /** Hands and the little grid back to normal when it stops halfway. */
    private static void putBack() {
        LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player; if (p == null || p.containerMenu != p.inventoryMenu || step == null || !little || step.way.use) return; var m = p.inventoryMenu;
        if (!m.getCarried().isEmpty()) { int to = empty(p, m, m.getCarried()); if (to >= 0) Gear.click(p, m, to, 0, ClickType.PICKUP); }
        for (int i = 1; i <= 4; i++) if (m.getSlot(i).hasItem()) Gear.click(p, m, i, 0, ClickType.QUICK_MOVE);
    }
    static void quit() { Scoop.quit(); letGo(); putBack(); doing = Do.THINK; step = null; clicks.clear(); cooking.clear(); goal = null; plan = ""; last = null; }
    /** Called on arriving at home. */
    static void begin() { began = false; dry = 0; shut.clear(); clicks.clear(); cooking.removeIf(c -> c.n <= 0); go(cooking.isEmpty() ? Do.SCAN : Do.COOK); miss = 0; }
    private static void go(Do d) { doing = d; wait = 0; }
    /** FastWorkbench only shows what comes out while the crafting or the inventory screen is open. */
    private static final boolean HIDDEN = net.neoforged.fml.ModList.get().isLoaded("fastbench");
    /** This one goes into the small grid of the bag */
    private static boolean little; private static int good;
    /** Recipes written off get another chance with every new order. */
    static void again() { asking = null; Scoop.dry = ""; cant.clear(); fails.clear(); good = 0; }
    private static BlockPos spot; private static int uses, waited;
    /** Puts a block down, uses the thing on it, and picks up what it turned into. Null while it's at it, "" when done. */
    private static String apply(LocalPlayer p) {
        if (step.with.length == 1 && !step.way.id.getNamespace().equals("vanta")) return polish(p);
        if (step.way.id.getPath().startsWith("scoop/")) { Item out = step.way.out; if (k <= 0 || bag(p, Items.BUCKET) == 0 && part == 0) return ""; part = 1; int r = Scoop.fill(p, out, k <= 1); if (r == 0) return null; part = 0;
            if (r < 0) { cant.add(step.way.id); RunLog.add("Found no " + Scoop.dry + " to scoop around here"); return ""; } products.add(out); if (out == o()) now().made++; miss = 0; k--; return null; }
        Item base = step.with[0], tool = step.with.length > 1 ? step.with[1] : null; Block to = Block.byItem(step.way.out); var l = p.level(); waited++;
        Shift.note = "making " + name(step.way.out) + " out of " + name(base);
        switch (part) {
            case 0 -> { if (k <= 0) return ""; if (tool == null && !hasAxe(p)) { if (orders.size() > 6) return "I need an axe for " + name(step.way.out) + "."; need(Items.STONE_AXE, 1, "getting an axe"); return ""; }
                if (bag(p, base) == 0 || tool != null && bag(p, tool) == 0) return ""; int r = Storage.put(p, base); if (r == 1) { spot = Storage.put; Base.allow(spot); part = 1; uses = waited = 0; } else if (r < 0 && ++miss > 3) return "There's no room near home to put down " + name(base) + "."; }
            case 1 -> { if (l.getBlockState(spot).is(to)) { part = 2; waited = 0; had = p.getInventory().countItem(step.way.out); return null; }
                if (l.getBlockState(spot).isAir()) { part = 0; return null; }
                if (waited % (4 + 2 * Lag.gap()) != 0 || !Gear.handsFree(p)) return waited > 600 ? "I can't use anything on the block I put down." : null;
                if (!Crops.hold(p, s -> tool == null ? s.getItem() instanceof AxeItem : s.is(tool))) return null;
                if (++uses > 6) { cant.add(step.way.id); RunLog.add("Using " + (tool == null ? "an axe" : name(tool)) + " on " + name(base) + " does nothing here"); part = 3; waited = 0; return null; }
                Crops.use(p, spot, net.minecraft.world.phys.Vec3.atCenterOf(spot).add(0, 0.5, 0), net.minecraft.core.Direction.UP); }
            case 2, 3 -> { if (waited % 40 == 0) Base.allow(spot); if (l.getBlockState(spot).isAir()) { if (part == 3) return ""; if (p.getInventory().countItem(step.way.out) > had) { products.add(step.way.out); if (step.way.out == o()) now().made++; miss = 0; k--; part = 0; waited = 0; return null; }
                    if (waited > 20) Crops.drops(p); if (waited > 160) { k--; part = 0; waited = 0; Feet.stop(); } return null; }
                if (waited > 400) return "I can't pick up the " + name(step.way.out) + " I made at " + spot.toShortString() + "."; if (!(p.getMainHandItem().getItem() instanceof AxeItem) && hasAxe(p) && !Crops.hold(p, s -> s.getItem() instanceof AxeItem)) return null;
                Fighter.look(p, net.minecraft.world.phys.Vec3.atCenterOf(spot)); net.minecraft.client.Minecraft.getInstance().gameMode.continueDestroyBlock(spot, net.minecraft.core.Direction.UP); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); if (l.getBlockState(spot).isAir()) waited = 0; }
        }
        return null;
    }
    private static final net.minecraft.tags.TagKey<Item> PAPER = ItemTags.create(ResourceLocation.fromNamespaceAndPath("create", "sandpaper")); private static Item offhand; private static boolean pressing;
    private static void letGo() { if (pressing) { pressing = false; net.minecraft.client.Minecraft.getInstance().options.keyUse.setDown(false); } }
    private static int slot(LocalPlayer p, Item i) { for (int n = 0; n < 36; n++) if (p.getInventory().getItem(n).is(i)) return n < 9 ? n + 36 : n; return -1; }
    /** Create's sandpaper: the thing in the off hand, the paper in the other, and rub. */
    private static String polish(LocalPlayer p) {
        Item in = step.with[0]; Shift.note = "polishing " + name(in); waited++; if (waited > 0 && waited % (2 + Lag.gap()) != 0 && !pressing) return null; if (p.containerMenu != p.inventoryMenu) { letGo(); return null; }
        if (!pressing && (k <= 0 || bag(p, in) == 0 && !p.getOffhandItem().is(in))) { letGo(); // what was in the off hand goes back there
            if (p.getOffhandItem().is(in) || offhand != null) { int s = offhand == null ? -1 : slot(p, offhand); offhand = null; if (s < 0) s = p.getInventory().getFreeSlot() < 0 ? -1 : p.getInventory().getFreeSlot() < 9 ? p.getInventory().getFreeSlot() + 36 : p.getInventory().getFreeSlot(); if (s >= 0) { Gear.click(p, p.inventoryMenu, s, 40, ClickType.SWAP); return null; } } return ""; }
        if (!pressing && p.getInventory().items.stream().noneMatch(s -> s.is(PAPER))) { letGo(); Item paper = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", "sand_paper")); if (paper == Items.AIR || orders.size() > 6) return "I need sandpaper for " + name(step.way.out) + "."; k = 0; if (p.getOffhandItem().is(in)) return null; need(paper, 1, "getting sandpaper"); return ""; }
        if (!pressing && !p.getOffhandItem().is(in)) { letGo(); if (!p.getOffhandItem().isEmpty()) offhand = p.getOffhandItem().getItem(); int s = slot(p, in); if (s >= 0) Gear.click(p, p.inventoryMenu, s, 40, ClickType.SWAP); return null; }
        if (!pressing) { if (!Crops.hold(p, s -> s.is(PAPER))) return null; if (uses > 3) { cant.add(step.way.id); RunLog.add("Polishing " + name(in) + " doesn't work here"); k = 0; return null; } had = p.getInventory().countItem(step.way.out); pressing = true; uses++; waited = 0; Fighter.look(p, p.getEyePosition().add(p.getLookAngle().x, 0.6, p.getLookAngle().z)); }
        var key = net.minecraft.client.Minecraft.getInstance().options.keyUse; if (waited == 2) net.minecraft.client.Minecraft.getInstance().gameMode.useItem(p, net.minecraft.world.InteractionHand.MAIN_HAND); if (waited >= 1) key.setDown(true);
        if (p.getInventory().countItem(step.way.out) > had) { letGo(); uses = 0; miss = 0; products.add(step.way.out); if (step.way.out == o()) now().made++; k--; waited = 0; return null; } if (waited > 90) letGo(); return null;
    }
    static String debug(LocalPlayer p) { return doing + " step " + (step == null ? "-" : step.way.id) + " k " + k + " uses " + uses + " waited " + waited + " pressing " + pressing + " using " + p.isUsingItem() + " main " + p.getMainHandItem() + p.getMainHandItem().getComponentsPatch() + " off " + p.getOffhandItem() + " kept " + offhand + " free " + Gear.free(p) + " screen " + net.minecraft.client.Minecraft.getInstance().screen; }
    private static Item o() { Order o = now(); return o == null ? null : o.item; }
    private static boolean hasAxe(LocalPlayer p) { for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof AxeItem) return true; return false; }
    static boolean busy() { return doing == Do.LAY || doing == Do.TAKE; }

    /** What's in the bag and the chests it has looked into so far does it: no need to open the rest. */
    private static boolean noScoop; // while there are chests it hasn't looked into: a full bucket may well be in one of them
    private static boolean enough(LocalPlayer p, Order o) {
        if (stock.isEmpty()) return false; o.count(p); if (o.left() == 0) return true; banned.clear(); Plan q; noScoop = true; try { q = once(p, o.item, o.left(), pool(p)); } finally { noScoop = false; } return q.lack.isEmpty() && !q.steps.isEmpty();
    }
    /** The next chest to look into: one that had something useful last time comes first, then the closest. */
    private static BlockPos likely(LocalPlayer p, Order o) {
        List<BlockPos> l = new ArrayList<>(); for (BlockPos b : boxes(p)) if (!stock.containsKey(b) && !shut.contains(b)) l.add(b); if (l.size() < 2) return l.isEmpty() ? null : l.get(0);
        if (hinted != o) { hinted = o; hint.clear(); Map<Item, Integer> m = pool(p); Where.all().forEach((i, n) -> m.merge(i, n, Craft::plus)); banned.clear(); Plan q = once(p, o.item, Math.max(1, o.left()), m); hint.add(o.item); for (Step s : q.steps) for (Item i : s.with) if (i != null) hint.add(i); }
        Map<BlockPos, Integer> good = new HashMap<>(); for (Item i : hint) for (var e : Where.holding(i)) good.merge(e.getKey(), 1, Integer::sum);
        l.sort(Comparator.<BlockPos>comparingInt(b -> -good.getOrDefault(b, 0)).thenComparingDouble(b -> b.distSqr(p.blockPosition()))); return l.get(0);
    }
    private static Order hinted; private static final Set<Item> hint = new HashSet<>();
    /** One tick at home. Null while it's at it, otherwise "gather", or "done". */
    static String home(LocalPlayer p) {
        time++; wait++; began = true;
        Order o = now(); if (o == null) { picked.clear(); return "done"; }
        if (p.containerMenu == p.inventoryMenu) { // something closed the table or the chest: a hit, the pause key, Escape
            boolean table = step != null && !little;
            if (table && (doing == Do.LAY || doing == Do.TAKE)) { clicks.clear(); go(Do.WAIT); }
            else if ((doing == Do.FETCH || doing == Do.PLACE || doing == Do.LOAD || table && doing == Do.WAIT) && !clicks.isEmpty()) { clicks.clear(); if (doing == Do.FETCH) goal = null; }
            ItemStack in = p.inventoryMenu.getCarried();
            if (!in.isEmpty() && clicks.isEmpty() && doing != Do.LAY && doing != Do.TAKE) { int to = empty(p, p.inventoryMenu, in); if (to >= 0) { if (time % Lag.gap() == 0) Gear.click(p, p.inventoryMenu, to, 0, ClickType.PICKUP); return null; } }
        }
        if (!ready()) { Shift.note = "reading the recipes"; if (wait > 1200) return end(p, "I couldn't read this pack's recipes."); return null; }
        String what = o.quiet ? o.why : "making " + o.n + " " + name(o.item);
        switch (doing) {
            case SCAN -> { // look into every chest it doesn't know yet
                Shift.note = "checking the chests";
                if (goal == null) { goal = seen(p) || enough(p, o) ? null : likely(p, o); if (goal == null) { go(Do.THINK); return null; } }
                int r = Storage.use(p, goal); if (r != 1) seenOpen = 0; else if (++seenOpen <= 4 + 2 * Lag.gap()) return null; // what's in it arrives a moment after the screen
                if (r == 1) { seenOpen = dry = 0; look(p, goal); Storage.drop(p); goal = null; } else if (r < 0) { if (++dry > 2) { dry = 0; shut.add(goal); goal = null; } }
            }
            case THINK -> {
                if (waits()) return null;
                o.count(p); if (o.left() == 0) { orders.pollFirst(); products.add(o.item); if (o.why.isEmpty() || o.why.equals(Stock.WHY) || o.why.equals(Goal.WHY) || o.why.equals(Colony.WHY)) Night.made(o.item, o.made); String s = "Made " + o.made + " " + name(o.item); if (!o.quiet) { made(p, o.item, o.base < 0 ? o.made : Math.min(o.made, bag(p, o.item))); Fighter.say(s + "." + (Home.chests().isEmpty() ? " It's in my bag." : "")); RunLog.discord(s + "."); } else { if (o.why.equals(Stock.WHY) || o.why.equals(Goal.WHY) || o.why.equals(Colony.WHY)) made(p, o.item, Math.min(o.made, bag(p, o.item))); RunLog.add(s); } result = s + "."; if (orders.isEmpty()) return "done"; go(Do.THINK); return null; }
                boolean cooks = false; if (o.why.equals("getting food")) for (Item[] m : Hunger.MEATS) cooks |= o.item == m[0] && o.n <= bag(p, m[1]) + stock(m[1]);
                if (o.why.equals("getting food") && o.made == 0 && !cooks) for (Item[] m : Hunger.MEATS) { int n = bag(p, m[1]) + stock(m[1]); if (n < 2 || o.item == m[0] && o.n <= n) continue; orders.pollFirst(); Order x = new Order(m[0], Math.min(16, n), true, o.why); x.root = o.root; x.trips = o.trips; orders.addFirst(x); return null; } // whatever meat there is will do
                if (Gear.free(p) < 9 && miss < 3) { miss++; Storage.begin(); go(Do.UNLOAD); return null; }
                Plan pl = plan(p, o.item, o.left(), pool(p)); last = pl; plan = ""; if (o.base < 0 && pl.lack.containsKey(o.item)) o.base = pool(p).getOrDefault(o.item, 0) - o.made;
                if (!pl.lack.isEmpty()) return gather(p, o, pl);
                if (pl.steps.isEmpty() || ++o.tries > 400) return end(p, "I can't find a way to make " + name(o.item) + ".");
                if (pl.table && Storage.table(p) == null && Same.in(pool(p), Items.CRAFTING_TABLE) != null) { placing = Same.in(pool(p), Items.CRAFTING_TABLE); go(Do.PLACE); return null; }
                if (pl.furnace && furnaces(p).isEmpty() && Same.in(pool(p), Items.FURNACE) != null) { placing = Same.in(pool(p), Items.FURNACE); go(Do.PLACE); return null; }
                step = pl.steps.get(0); batch(p); goal = null; dry = 0; go(Do.FETCH);
            }
            case FETCH -> { Shift.note = what; int f = fetch(p, needs(p)); if (f == 1) { if (step.way.smelt) { load = -1; go(Do.LOAD); } else if (step.way.use) { part = uses = waited = 0; offhand = null; go(Do.USE); } else { little = step.way.small && !(HIDDEN && Storage.table(p) != null); go(Do.OPEN); } } else if (f < 0) { if (++miss > 6) return end(p, "Things keep going missing from the chests while I'm crafting."); forget(); shut.clear(); go(Do.SCAN); } }
            case OPEN -> {
                Shift.note = what;
                if (little && p.containerMenu == p.inventoryMenu && Gear.handsFree(p)) { var mc = net.minecraft.client.Minecraft.getInstance(); if (HIDDEN && !(mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) { if (mc.screen == null || wait > 200) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p)); return null; } lay(p); go(Do.LAY); return null; }
                if (little) { if (wait > 400) return end(p, "My hands aren't free, so I can't craft."); return null; }
                Home.Chest t = Storage.table(p); if (t == null) { go(Do.THINK); return null; }
                int r = Storage.use(p, t.pos()); if (r == 1) { lay(p); go(Do.LAY); } else if (r < 0 && ++miss > 4) return end(p, "I can't get to the crafting table.");
            }
            case LAY -> {
                if (time % Math.max(1, Lag.gap() - 1) != 0) return null;
                if (!clicks.isEmpty()) { click(p); wait = 0; return null; }
                ItemStack r = p.containerMenu.getSlot(0).getItem();
                got = r.isEmpty() ? null : r.getItem();
                if (got != null && got != step.way.out && wait > 8) { // another mod answers to the same pattern
                    boolean other = clash(step); boolean fine = Same.same(got, step.way.out); RunLog.add("These make " + BuiltInRegistries.ITEM.getKey(got) + " instead of " + BuiltInRegistries.ITEM.getKey(step.way.out) + (fine ? ", which is just as good" : other ? ", so I'm using something else" : ""));
                    if (!fine) { if (!other) cant.add(step.way.id); got = null; sweep(p); go(Do.WAIT); return null; }
                    had = p.getInventory().countItem(got); takes = k; go(Do.TAKE); return null;
                }
                if (r.is(step.way.out)) { had = p.getInventory().countItem(got); takes = k; go(Do.TAKE); return null; }
                if (wait > 60 + 5 * Lag.gap()) { if (fails.merge(step.way.id, 1, Integer::sum) >= 3) { RunLog.add("The recipe " + step.way.id + " doesn't work here" + (little ? " in the small grid" : "")); cant.add(step.way.id); if (cant.size() - good >= 3) { cant.clear(); fails.clear(); good = 0; return end(p, "The crafting grid isn't answering: three recipes in a row gave nothing. It's not the recipes, so I'm not writing them off. Is another mod or a lagging server in the way?"); } } sweep(p); go(Do.WAIT); }
            }
            case TAKE -> {
                if (time % Math.max(1, Lag.gap() - 1) != 0) return null;
                if (!clicks.isEmpty()) { click(p); return null; }
                AbstractContainerMenu m = p.containerMenu; ItemStack in = m.getCarried();
                if (exact && takes > 0) { Gear.click(p, m, 0, 0, ClickType.QUICK_MOVE); takes = 0; return null; }
                if (takes > 0 && m.getSlot(0).getItem().is(got) && (in.isEmpty() || ItemStack.isSameItemSameComponents(in, m.getSlot(0).getItem()) && in.getCount() + step.way.n <= in.getMaxStackSize())) { Gear.click(p, m, 0, 0, ClickType.PICKUP); takes--; wait = 0; return null; }
                if (!in.isEmpty()) { int to = empty(p, m, in); if (to < 0) { if (wait > 100) return end(p, "My bag is too full to craft."); return null; } Gear.click(p, m, to, 0, ClickType.PICKUP); return null; }
                if (takes > 0 && wait < 20) return null;
                sweep(p); go(Do.WAIT);
            }
            case WAIT -> { // the grid is emptied, then count what came out
                if (time % Lag.gap() != 0) return null;
                if (!clicks.isEmpty()) { click(p); wait = 0; return null; }
                if (wait < 4) return null;
                Item it = got == null ? step.way.out : got; int n = Math.max(0, p.getInventory().countItem(it) - had); if (n > 0) { products.add(it); fails.remove(step.way.id); good = cant.size(); } had = 1 << 20; if (step.way.out == o.item) { o.made += n; miss = 0; }
                if (little && HIDDEN && net.minecraft.client.Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) p.closeContainer();
                Storage.drop(p); go(Do.THINK);
            }
            case USE -> { String r = apply(p); if (r == null) return null; if (!r.isEmpty()) return end(p, r); go(Do.THINK); }
            case PLACE -> {
                Shift.note = "putting down a " + name(placing).toLowerCase(Locale.ROOT);
                if (bag(p, placing) == 0) { if (fetch(p, Map.of(placing, 1)) < 0) { forget(); go(Do.SCAN); } return null; }
                int r = Storage.put(p, placing); if (r == 1) go(Do.THINK); else if (r < 0 && ++miss > 3) return end(p, "There's no room near home to put down a " + name(placing).toLowerCase(Locale.ROOT) + ".");
            }
            case LOAD -> { if (!loading(p)) return null; go(Do.COOK); }
            case COOK -> { if (cook(p, o)) go(Do.THINK); }
            case UNLOAD -> { Shift.note = "making room"; if (Storage.done(p, Shift.own())) go(Do.THINK); }
        }
        return null;
    }
    private static void click(LocalPlayer p) { int[] c = clicks.poll(); Gear.click(p, p.containerMenu, c[0], c[1], ClickType.values()[c[2]]); }
    private static int empty(LocalPlayer p, AbstractContainerMenu m, ItemStack in) {
        for (Slot q : m.slots) if ((m instanceof AbstractFurnaceMenu || !Ovens.bag(p, m, q) || q.container == p.getInventory() ? q.container == p.getInventory() && q.getContainerSlot() < 36 : true) && ItemStack.isSameItemSameComponents(q.getItem(), in) && q.getItem().getCount() + in.getCount() <= in.getMaxStackSize()) return q.index;
        for (Slot q : m.slots) if ((m instanceof AbstractFurnaceMenu || !Ovens.bag(p, m, q) || q.container == p.getInventory() ? q.container == p.getInventory() && q.getContainerSlot() < 36 : true) && !q.hasItem()) return q.index; return -1;
    }
    /** How many to make in one go: as many as fit one stack in each square. */
    private static void batch(LocalPlayer p) {
        k = step.times; Map<Item, Integer> c = cells(); for (var e : c.entrySet()) if (life(e.getKey()) == 0) k = Math.min(k, Math.max(1, new ItemStack(e.getKey()).getMaxStackSize() / (step.way.smelt ? 1 : e.getValue())));
        if (step.way.smelt) { int all = 0; for (BlockPos b : furnaces(p)) all += Ovens.columns(b); k = Math.min(step.times, 64 * Math.max(1, Math.min(all, Gear.free(p) - 3))); }
        int most = new ItemStack(step.way.out).getMaxStackSize(); if (!step.way.smelt) k = Math.min(k, Math.max(1, most * Math.max(1, Gear.free(p) - 6) / step.way.n));
    }
    private static Map<Item, Integer> cells() { Map<Item, Integer> c = new LinkedHashMap<>(); for (Item i : step.with) if (i != null) c.merge(i, 1, Integer::sum); return c; }
    private static Map<Item, Integer> needs(LocalPlayer p) {
        Map<Item, Integer> n = new LinkedHashMap<>(); cells().forEach((i, c) -> n.put(i, life(i) > 0 ? c : c * k));
        if (step.way.smelt && Ovens.needsFuel(furnaces(p))) { Item f = fuel(pool(p), k); if (f != null) n.merge(f, (int) Math.ceil(k / burns(f)) + furnaces(p).size(), Integer::sum); }
        return n;
    }
    /** Gets these into the bag. 1 = there, 0 = busy, -1 = can't find them. */
    private static int fetch(LocalPlayer p, Map<Item, Integer> need) {
        if (!clicks.isEmpty()) { if (time % Lag.gap() == 0) click(p); wait = 0; return 0; }
        if (goal != null) {
            int r = Storage.use(p, goal);
            if (r < 0) { if (++dry > 2) { dry = 0; shut.add(goal); stock.remove(goal); goal = null; } return 0; }
            if (r == 0 || time % Lag.gap() != 0) return 0;
            if (wait < 3) return 0;
            for (var e : need.entrySet()) { int n = e.getValue() - bag(p, e.getKey()); if (n <= 0) continue;
                for (Slot s : p.containerMenu.slots) if (s.container != p.getInventory() && s.getItem().is(e.getKey()) && plain(s.getItem()) && s.mayPickup(p) && Gear.free(p) > 0) { int[] was = {clicks.size()}; int there = s.getItem().getCount(); if (Kit.split(p, p.containerMenu, s, n, clicks) && clicks.size() > was[0]) { Storage.tookOut(e.getKey(), Math.min(n, there)); wait = dry = 0; return 0; } } }
            look(p, goal); Storage.drop(p); goal = null; if (++dry > 6) { dry = 0; return -1; } return 0;
        }
        boolean all = true;
        for (var e : need.entrySet()) if (bag(p, e.getKey()) < e.getValue()) {
            // a spare piece of fuel more or less doesn't matter
            if (step != null && step.way.smelt && burns(e.getKey()) > 0 && !cells().containsKey(e.getKey()) && bag(p, e.getKey()) > 0 && stock(e.getKey()) == 0) continue;
            all = false; for (var c : stock.entrySet()) if (c.getValue().getOrDefault(e.getKey(), 0) > 0 && !shut.contains(c.getKey())) { goal = c.getKey(); wait = 0; return 0; }
        }
        return all ? 1 : -1;
    }

    /** Fills the grid. A stack is dragged over all squares that need it, so even big batches take only a few clicks. */
    private static int at1;
    private static void lay(LocalPlayer p) {
        AbstractContainerMenu m = p.containerMenu; int grid = m == p.inventoryMenu ? 2 : 3, pick = ClickType.PICKUP.ordinal(), drag = ClickType.QUICK_CRAFT.ordinal(); clicks.clear(); exact = true;
        Map<Item, List<Integer>> at = new LinkedHashMap<>(); for (int c = 0; c < step.with.length; c++) if (step.with[c] != null) at.computeIfAbsent(step.with[c], x -> new ArrayList<>()).add(1 + c / step.way.w * grid + c % step.way.w);
        // the biggest stack of each decides how many fit
        for (var e : at.entrySet()) if (life(e.getKey()) == 0) { int big = 0; for (ItemStack s : p.getInventory().items) if (s.is(e.getKey()) && plain(s)) big = Math.max(big, s.getCount()); k = Math.max(1, Math.min(k, big / e.getValue().size())); }
        for (var e : at.entrySet()) if (life(e.getKey()) > 0) { // a tool that comes back: one in its square, the most worn first, and no more crafts than it has left
            List<Slot> have = new ArrayList<>(); for (Slot q : m.slots) if (q.container == p.getInventory() && q.getContainerSlot() < 36 && q.getItem().is(e.getKey()) && plain(q.getItem())) have.add(q);
            have.sort(Comparator.comparingInt((Slot q) -> -q.getItem().getDamageValue())); int j = 0;
            for (int c : e.getValue()) { if (j >= have.size()) break; Slot q = have.get(j); ItemStack s = q.getItem(); if (s.isDamageableItem()) k = Math.max(1, Math.min(k, s.getMaxDamage() - s.getDamageValue())); clicks.add(new int[]{q.index, 0, pick}); clicks.add(new int[]{c, 1, pick}); if (s.getCount() > 1) clicks.add(new int[]{q.index, 0, pick}); if (s.getCount() == 1 || ++at1 >= s.getCount()) { j++; at1 = 0; } }
            at1 = 0;
        }
        for (var e : at.entrySet()) {
            List<Integer> to = e.getValue(); int left = to.size(); if (life(e.getKey()) > 0) continue;
            List<Slot> have = new ArrayList<>(); for (Slot q : m.slots) if (q.container == p.getInventory() && q.getContainerSlot() < 36 && q.getItem().is(e.getKey()) && plain(q.getItem())) have.add(q);
            have.sort(Comparator.comparingInt((Slot q) -> -q.getItem().getCount())); if (have.isEmpty()) continue;
            int n = have.get(0).getItem().getCount();
            if (n >= left * k) {
                clicks.add(new int[]{have.get(0).index, 0, pick});
                if (left * k <= 6 && n > left * k) { for (int t = 0; t < k; t++) for (int c : to) clicks.add(new int[]{c, 1, pick}); }
                else if (left == 1) { clicks.add(new int[]{to.get(0), 0, pick}); if (n != k) exact = false; }
                else { clicks.add(new int[]{-999, 0, drag}); for (int c : to) clicks.add(new int[]{c, 1, drag}); clicks.add(new int[]{-999, 2, drag}); if (n / left != k) exact = false; }
                if (n > left * k || n % left != 0) clicks.add(new int[]{have.get(0).index, 0, pick});
            } else { // small bits from several stacks, one in each square
                k = 1; int c = 0; for (Slot q : have) { if (c >= left) break; int z = q.getItem().getCount(); clicks.add(new int[]{q.index, 0, pick}); while (z > 0 && c < left) { clicks.add(new int[]{to.get(c++), 1, pick}); z--; } if (z > 0) clicks.add(new int[]{q.index, 0, pick}); }
            }
        }
        // quick crafting makes all it can, so only when every square holds just enough and there's room
        if (step.way.n * k > (Gear.free(p) - 1) * new ItemStack(step.way.out).getMaxStackSize()) exact = false;
    }
    private static void sweep(LocalPlayer p) { AbstractContainerMenu m = p.containerMenu; clicks.clear(); int n = m == p.inventoryMenu ? 4 : m instanceof CraftingMenu ? 9 : 0; for (int i = 1; i <= n; i++) if (m.getSlot(i).hasItem()) clicks.add(new int[]{i, 0, ClickType.QUICK_MOVE.ordinal()}); }

    // ---------------------------------------------------------------- smelting

    private static final class Oven { BlockPos at; int n; Item out; long ready; int looks; }
    private static final List<Oven> cooking = new ArrayList<>(); private static int load, part, phase, seenOpen;
    static List<BlockPos> furnaces(LocalPlayer p) {
        List<BlockPos> l = new ArrayList<>(); Home.Spot h = Home.spot(); if (h == null || !h.near(p, 48)) return l;
        for (BlockPos b : BlockPos.betweenClosed(h.pos().offset(-8, -3, -8), h.pos().offset(8, 4, 8))) if (p.level().getBlockState(b).getBlock() != Blocks.AIR && Ovens.is(p.level().getBlockState(b).getBlock()) && !shut.contains(b)) l.add(b.immutable());
        l.sort(Comparator.comparingDouble(b -> b.distSqr(h.pos()))); return l.size() > 6 ? l.subList(0, 6) : l;
    }
    /** Things one piece of this fuel smelts */
    static double burns(Item i) { ItemStack s = new ItemStack(i); return i == Items.LAVA_BUCKET || s.isDamageableItem() ? 0 : s.getBurnTime(RecipeType.SMELTING) / 200.0; }
    private static Item fuel(Map<Item, Integer> pool, int n) {
        for (Item i : List.of(Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK, Items.DRIED_KELP_BLOCK)) if (pool.getOrDefault(i, 0) * burns(i) >= n) return i;
        for (var e : pool.entrySet()) if (new ItemStack(e.getKey()).is(ItemTags.PLANKS) && e.getValue() * burns(e.getKey()) >= n + 24) return e.getKey();
        return null;
    }
    private static Ovens.Look oven; private static int column;
    private static boolean loading(LocalPlayer p) {
        List<BlockPos> f = furnaces(p); Item raw = step.with[0]; if (load < 0) { load = 0; phase = column = 0; int all = 0; for (BlockPos b : f) all += Ovens.columns(b); part = (k + Math.max(1, all) - 1) / Math.max(1, all); }
        if (load >= f.size() || phase == 0 && bag(p, raw) == 0) { Storage.drop(p); if (cooking.isEmpty()) miss++; return true; }
        Shift.note = "filling the furnace"; BlockPos at = f.get(load);
        int r = Storage.use(p, at); if (r < 0) { shut.add(at); load++; phase = 0; return false; }
        if (r == 0 || time % Lag.gap() != 0) return false;
        if (!clicks.isEmpty()) { click(p); return false; }
        AbstractContainerMenu m = p.containerMenu; if (phase == 0) oven = Ovens.look(m, at);
        if (!oven.cooks(p, raw)) { if (!oven.ok()) RunLog.add("Not using the furnace at " + at.toShortString() + ": " + oven.why()); Storage.drop(p); shut.add(at); load++; phase = 0; return false; }
        if (phase == 0) { // what lies ready in there, and what Vanta put in itself for later
            for (int s : oven.out()) if (m.getSlot(s).hasItem()) { if (++seenOpen > 12) { seenOpen = 0; Storage.drop(p); shut.add(at); load++; return false; } Gear.click(p, m, s, 0, ClickType.QUICK_MOVE); return false; }
            if (Melt.owns(at)) for (int s : oven.in()) if (m.getSlot(s).hasItem() && !m.getSlot(s).getItem().is(raw)) { Gear.click(p, m, s, 0, ClickType.QUICK_MOVE); return false; }
            Melt.lose(at); phase = 1; column = seenOpen = 0;
        }
        if (phase == 1) {
            if (column >= oven.in().length) { phase = oven.fuel() < 0 ? 3 : 2; return false; }
            Slot s = m.getSlot(oven.in()[column]); if (s.hasItem() && !s.getItem().is(raw)) { if (column == 0 || oven.in().length == 1) { Storage.drop(p); shut.add(at); load++; phase = 0; } else column++; return false; }
            part = Math.min(part, 64); into(p, m, raw, s.index, Math.min(part - s.getItem().getCount(), bag(p, raw))); column++; return false;
        }
        if (phase == 2 && m.getSlot(1).hasItem() && burns(m.getSlot(1).getItem().getItem()) <= 0) { if (++seenOpen > 3) { seenOpen = 0; shut.add(at); Gear.click(p, m, 0, 0, ClickType.QUICK_MOVE); Storage.drop(p); load++; phase = 0; return false; } Gear.click(p, m, 1, 0, ClickType.QUICK_MOVE); return false; } // an empty lava bucket
        if (phase == 2) { phase = 3; seenOpen = 0; Item fuel = m.getSlot(1).hasItem() ? m.getSlot(1).getItem().getItem() : fuel(bagPool(p), 1); int n = m.getSlot(0).getItem().getCount(); if (fuel != null && burns(fuel) > 0) into(p, m, fuel, 1, Math.min((int) Math.ceil(n / burns(fuel)) - m.getSlot(1).getItem().getCount(), bag(p, fuel))); return false; }
        int n = 0, most = 0; for (int s : oven.in()) if (m.getSlot(s).getItem().is(raw)) { n += m.getSlot(s).getItem().getCount(); most = Math.max(most, m.getSlot(s).getItem().getCount()); }
        if (n > 0) { Oven o = new Oven(); o.at = at; o.n = n; o.out = step.way.out; o.ready = p.level().getGameTime() + most * (m instanceof AbstractFurnaceMenu ? 200L : 100L); cooking.add(o); }
        Storage.drop(p); load++; phase = 0; return false;
    }
    /** For the smelting it does by itself: the same hands, without an order. */
    static Set<Item> stocked() { Set<Item> s = new HashSet<>(); for (var m : stock.values()) s.addAll(m.keySet()); return s; }
    static Item fuelFor(LocalPlayer p, int n) { return fuel(pool(p), n); }
    static Item fuelInBag(LocalPlayer p) { return fuel(bagPool(p), 1); }
    static int bring(LocalPlayer p, Map<Item, Integer> need) { time++; wait++; step = null; return fetch(p, need); }
    static boolean pump(LocalPlayer p) { if (clicks.isEmpty()) return false; click(p); return true; }
    static void clean() { clicks.clear(); goal = null; dry = wait = 0; step = null; shut.clear(); }
    private static Map<Item, Integer> bagPool(LocalPlayer p) { Map<Item, Integer> m = new HashMap<>(); for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && plain(s)) m.merge(s.getItem(), s.getCount(), Integer::sum); return m; }
    static void into(LocalPlayer p, AbstractContainerMenu m, Item i, int slot, int n) {
        int pick = ClickType.PICKUP.ordinal(); if (n <= 0) return;
        for (Slot q : m.slots) if (Ovens.bag(p, m, q) && q.getItem().is(i) && plain(q.getItem())) { int z = q.getItem().getCount(); clicks.add(new int[]{q.index, 0, pick});
            if (z <= n) { clicks.add(new int[]{slot, 0, pick}); n -= z; } else { if (n > 40) { clicks.add(new int[]{slot, 0, pick}); } else for (int t = 0; t < n; t++) clicks.add(new int[]{slot, 1, pick}); n = 0; }
            clicks.add(new int[]{q.index, 0, pick}); if (n <= 0) return; }
    }
    private static boolean lit(LocalPlayer p, BlockPos b) { if (p.containerMenu instanceof AbstractFurnaceMenu m) return m.isLit(); var s = p.level().getBlockState(b); return s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT) && s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT); }
    /** Waits for the furnaces and empties them. True when all are done. */
    private static boolean cook(LocalPlayer p, Order o) {
        if (cooking.isEmpty()) { Storage.drop(p); return true; }
        long now = p.level().getGameTime(); Oven next = null; for (Oven c : cooking) if (next == null || c.ready < next.ready) next = c;
        if (goal == null && now < next.ready) { Shift.note = "smelting, " + Eta.nice((next.ready - now) / 20.0) + " left"; return false; }
        goal = next.at; Shift.note = "emptying the furnace";
        int r = Storage.use(p, goal); if (r < 0) { if (++next.looks > 3) cooking.remove(next); goal = null; next.ready = now + 100; return false; }
        if (r == 0) { seenOpen = 0; return false; }
        if (++seenOpen < 6 || time % Lag.gap() != 0) return false; // give its contents time to arrive
        AbstractContainerMenu m = p.containerMenu; Ovens.Look v = Ovens.look(m, goal); if (v.in().length == 0) { cooking.remove(next); Storage.drop(p); goal = null; seenOpen = 0; return false; }
        for (int s : v.out()) { ItemStack out = m.getSlot(s).getItem(); if (out.isEmpty()) continue;
            Item what = out.getItem(); int before = p.getInventory().countItem(what); Gear.click(p, m, s, 0, ClickType.QUICK_MOVE); int n = p.getInventory().countItem(what) - before; next.n -= n; if (o != null && what == o.item) o.made += n; if (n == 0) cooking.remove(next); return false; }
        int in = 0; for (int s : v.in()) in = Math.max(in, m.getSlot(s).getItem().getCount());
        boolean hot = v.fuel() < 0 ? v.ok() : burns(m.getSlot(v.fuel()).getItem().getItem()) > 0 || lit(p, goal);
        if (in == 0 || ++next.looks > 12 || !hot) { if (in > 0) for (int s : v.in()) if (m.getSlot(s).hasItem()) Gear.click(p, m, s, 0, ClickType.QUICK_MOVE); cooking.remove(next); } else next.ready = now + Math.min(in, 5) * 200L;
        Storage.drop(p); goal = null; seenOpen = 0; return false;
    }

    // ---------------------------------------------------------------- going out for what's missing

    static final Map<Item, Integer> wanted = new LinkedHashMap<>(); private static boolean wood;
    /** The world this trip goes to, when it isn't the one home is in */
    static String realm, land = "";
    static Item first() { return wanted.isEmpty() ? null : wanted.keySet().iterator().next(); }
    /** Where something is found: at home's own world when it's known there or nothing says otherwise. */
    static String realm(Item i, String home) { Set<String> all = new LinkedHashSet<>(); List<Block> l = source(i); if (l.isEmpty()) return home; if (barren.contains(i)) for (Block b : l) if (Places.of(b).contains(Places.NETHER)) return Places.NETHER;
        // other mods have rare sorts of the same ore elsewhere: the game's own one says where to look
        List<Block> own = l.stream().filter(b -> BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals("minecraft") && !Places.of(b).isEmpty()).toList(); if (!own.isEmpty()) l = own; for (Block b : l) { Set<String> d = Places.of(b); if (d.isEmpty() || d.contains(home)) return home; all.addAll(d); } return all.contains(Places.NETHER) ? Places.NETHER : all.iterator().next(); }
    private static final Map<Item, Long> alone = new HashMap<>();
    /** A big plan has only so many tries, and then calls a part impossible that's easy when it's looked at by itself. Makes that part first. */
    private static boolean alone(LocalPlayer p, Order o, Item i, int n) {
        long now = System.currentTimeMillis(); if (!makes(i) || orders.size() > 6 || now - alone.getOrDefault(i, 0L) < 10 * 60_000 || orders.stream().anyMatch(x -> x.item == i)) return false; alone.put(i, now);
        Plan q = preview(p, i, n); if (!q.lack.keySet().stream().allMatch(Craft::canGet)) return false; RunLog.add("Making " + n + " " + name(i) + " for " + name(o.item) + " first"); need(i, n, "a part of " + name(o.item)); go(Do.THINK); return true;
    }
    private static java.util.concurrent.CompletableFuture<String[]> asking; private static long askedAt; private static final Map<String, Way> choices = new LinkedHashMap<>();
    /** Every recipe for the thing and for the parts it can't get, each looked at by itself. One that works out is taken at once, otherwise the local AI picks one. */
    private static boolean other(LocalPlayer p, Order o, Plan pl) {
        choices.clear(); StringBuilder t = new StringBuilder("The bot has to craft " + o.left() + " " + name(o.item) + " but its plan needs something it can't get: "); for (var e : pl.lack.entrySet()) t.append(e.getValue()).append(' ').append(name(e.getKey())).append(", ");
        t.append("\nIt can mine ores and blocks, chop wood, smelt and hunt. It can't get boss drops, rare loot or things only machines make. Pick the recipe whose missing things are the easiest to get, or 'none'.\nRecipes:\n"); Set<Item> out = new LinkedHashSet<>(pl.lack.keySet()); out.removeIf(Craft::canGet); out.add(o.item); long at = System.nanoTime();
        for (Item x : out) { Way was = picked.get(x); int k = 0; for (Way w : book.getOrDefault(x, List.of())) {
            if (++k > 5 || choices.size() >= 10 || System.nanoTime() - at > 400_000_000L) break; if (w == was && x == o.item) continue; picked.put(x, w); Plan q = preview(p, o.item, o.left());
            if (q.lack.keySet().stream().allMatch(Craft::canGet)) { RunLog.add("Another recipe works: " + w.id); return true; }
            String id = "r" + (choices.size() + 1); choices.put(id, w); t.append(id).append(": ").append(name(x)).append(" from ").append(w.cells.stream().filter(c -> !c.isEmpty()).map(c -> name(items(c).get(0))).distinct().limit(6).collect(java.util.stream.Collectors.joining(", "))).append(w.smelt ? " (in a furnace)" : "").append(", still missing ").append(lacking(q)).append('\n'); }
            if (was == null) picked.remove(x); else picked.put(x, was); }
        if (!Solve.ready() || choices.size() < 2) return false; List<String> ids = new ArrayList<>(choices.keySet()); ids.add("none"); askedAt = System.currentTimeMillis(); asking = Brain.pick(t.toString(), ids, List.of()); Shift.note = "asking your AI about the recipe"; RunLog.add("Asking the local AI which recipe to use for " + name(o.item)); return true;
    }
    /** True while it waits for the AI */
    private static boolean waits() {
        if (asking == null) return false; if (!asking.isDone()) { if (System.currentTimeMillis() - askedAt < 60_000) return true; asking = null; return false; }
        String[] a = null; try { a = asking.getNow(null); } catch (RuntimeException x) { RunLog.add("The AI didn't answer: " + x.getMessage()); } asking = null; Way w = a == null ? null : choices.get(a[0]); if (w != null) { picked.put(w.out, w); RunLog.add("The AI says " + w.id + ": " + a[1]); } return false;
    }
    /** What a part that can be made is short of itself, so the player knows what to bring */
    private static String part(LocalPlayer p, Plan pl, String x) { for (var e : pl.lack.entrySet()) if (x.equals(e.getValue() + " " + name(e.getKey())) && makes(e.getKey())) { Plan q = preview(p, e.getKey(), e.getValue()); q.lack.remove(e.getKey()); if (!q.lack.isEmpty()) return " (short of " + lacking(q) + ")"; } return ""; }
    private static String gather(LocalPlayer p, Order o, Plan pl) {
        List<String> no = new ArrayList<>(); List<Block> blocks = new ArrayList<>(); wanted.clear(); before.clear(); sort.clear(); wood = false; Hunt.Want mob = null;
        Set<Item> own = pl.own = ownSort(p, o.item, o.left(), pl); if (o.base >= 0 && log(o.item)) { own = pl.own = new HashSet<>(own); own.add(o.item); }
        for (var e : pl.lack.entrySet()) {
            if (!canGet(e.getKey()) && !(e.getKey() == o.item && Stock.prey(o.item) != null)) { if (e.getKey() != o.item && alone(p, o, e.getKey(), e.getValue())) return null; no.add(e.getValue() + " " + name(e.getKey())); continue; }
            List<Block> l = source(e.getKey()); if (l.isEmpty()) { mob = prey(e.getKey()); if (mob == null) mob = Stock.prey(e.getKey()); continue; }
            Item it = e.getKey(); if (log(it)) { if (own.contains(it)) { sort.add(it); l = l.stream().filter(b -> b.asItem() == it).toList(); if (l.isEmpty()) { no.add(e.getValue() + " " + name(it)); continue; } } }
            blocks.addAll(l); wood |= log(it); wanted.merge(it, e.getValue(), Craft::plus);
        }
        for (Item i : wanted.keySet()) before.put(i, held(p, i)); // the plan has used those already
        realm = null; land = "";
        if (no.isEmpty() && !wanted.isEmpty()) { // one kind of place at a time: home's own world first, then the Nether
            String h = Home.spot().dim(); boolean may = Go.may(p); record Place(String dim, String land) {} Map<Place, List<Item>> by = new LinkedHashMap<>();
            for (Item i : wanted.keySet()) by.computeIfAbsent(new Place(realm(i, h), !may ? "" : log(i) && !sort.contains(i) ? "b #minecraft:is_forest" : Go.land(i)), x -> new ArrayList<>()).add(i);
            Place to = by.keySet().stream().filter(x -> x.dim.equals(h)).findFirst().orElse(by.keySet().iterator().next());
            for (var e : by.entrySet()) if (!e.getKey().equals(to)) for (Item i : e.getValue()) { wanted.remove(i); before.remove(i); blocks.removeAll(source(i)); } for (Item i : wanted.keySet()) if (!log(i) || !sort.contains(i)) for (Block b : source(i)) if (!blocks.contains(b)) blocks.add(b);
            if (!to.dim.equals(h) && (!to.dim.equals(Places.NETHER) || !may)) no.addAll(wanted.keySet().stream().map(i -> pl.lack.get(i) + " " + name(i) + " (from the " + Places.label(to.dim) + (to.dim.equals(Places.NETHER) ? ", where I can only go if I may teleport)" : ")")).toList());
            else { if (!to.dim.equals(h)) realm = to.dim; land = to.land; }
        }
        if (no.isEmpty() && Care.pick(p)) { wanted.clear(); go(Do.THINK); return null; }
        gain = -1; gainAt = System.currentTimeMillis();
        if (o.why.equals("getting food") && mob != null) { mob = Hunger.MEAT; blocks.clear(); wanted.clear(); }
        if (!no.isEmpty() && !o.again) { // before it gives up: a look into every chest again, also the ones that didn't open, and every recipe gets another chance
            o.again = true; RunLog.add("Can't get " + String.join(", ", no) + " for " + name(o.item) + ", so I'm looking through the chests again"); stock.clear(); shut.clear(); alone.clear(); troubles.clear(); again(); hinted = null; goal = null; dry = 0; wanted.clear(); go(Do.SCAN); return null;
        }
        if (!no.isEmpty() && !o.asked) { o.asked = true; if (other(p, o, pl)) { wanted.clear(); go(Do.THINK); return null; } }
        if (!no.isEmpty() && !Scoop.dry.isEmpty()) { String what = Scoop.dry; Scoop.dry = ""; return end(p, "I need a bucket of " + what + " for " + name(o.item) + ", and I found none around here, all the way down. Put a " + what + " bucket in a chest at home and order again" + (what.equals("lava") ? ", or let me mine deep down for a while: I remember the lava I come past." : ".")); }
        if (!no.isEmpty()) no.replaceAll(x -> x + part(p, pl, x));
        if (!no.isEmpty()) return end(p, "I need " + String.join(", ", no.size() > 4 ? no.subList(0, 4) : no) + (no.size() > 4 ? " and more" : "") + " for " + name(o.item) + ", and I can't get that by myself. Put it in a chest at home and order again.");
        if (!Fighter.FETCH.get()) return end(p, "I'm missing " + lacking(pl) + " for " + name(o.item) + ". Going out for things is switched off.");
        int sum = 0; for (int v : pl.lack.values()) sum = plus(sum, v); if (sum < o.least) { o.least = sum; o.stuck = 0; } else if (++o.stuck >= 5) return end(p, "I've been out " + o.trips + " times for " + name(o.item) + " and I'm still missing " + lacking(pl) + ", no less than before. Something's in the way, so I'm leaving it. Put it in a chest at home and order again.");
        if (++o.trips > 40) return end(p, "I went out 40 times for " + name(o.item) + " and still don't have enough.");
        if (blocks.isEmpty()) { wanted.clear(); int n = 0; for (var e : pl.lack.entrySet()) if (e.getKey() == mob.icon()) n = e.getValue(); if (mob == Hunger.MEAT) n = 8; Fighter.say("I need " + n + " " + (mob == Hunger.MEAT ? "meat of any kind" : name(mob.icon())) + ", so I'm going hunting."); Hunt.only = mob; Hunt.need = n + (mob == Hunger.MEAT ? 0 : p.getInventory().countItem(mob.icon())); Shift.quest = null; return "hunt"; }
        // ores its tools can't mine need a better pickaxe first
        List<Block> can = Gear.mineable(p, blocks);
        for (Item w : List.copyOf(wanted.keySet())) if (source(w).stream().noneMatch(can::contains)) {
            Item pick = Care.pickFor(source(w)); if (pick == null || orders.size() > 6 || orders.stream().anyMatch(x -> x.item == pick)) { if (wanted.size() > 1) { wanted.remove(w); continue; } return end(p, "I have no tool that can mine " + name(w) + "."); }
            need(pick, 1, "making a better pickaxe"); return null;
        }
        List<String> q = new ArrayList<>(); for (Block b : can) { String id = BuiltInRegistries.BLOCK.getKey(b).toString(); if (!q.contains(id)) q.add(id); }
        Shift.quest = q; Fighter.say("For " + name(o.item) + " I still need " + lacking(pl) + ". Going to get it.");
        RunLog.add("Out for " + lacking(pl) + " for " + o.item + ": " + q.size() + " kinds of blocks"); return "gather";
    }
    static String lacking(Plan pl) { StringJoiner j = new StringJoiner(", "); int n = 0; for (Need e : needs(pl)) { if (++n > 4) { j.add("..."); break; } j.add(e.n + " " + e.name); } return j.toString(); }
    /** What was in the bag when it left, and logs that have to be exactly that sort */
    private static final Map<Item, Integer> before = new HashMap<>(); private static final Set<Item> sort = new HashSet<>(); private static long checked;
    private static final Map<Item, Boolean> logs = new IdentityHashMap<>(); private static boolean log(Item i) { return logs.computeIfAbsent(i, x -> new ItemStack(x).is(ItemTags.LOGS) && !path(x).startsWith("stripped_")); }
    /** The logs that are still missing when there are plenty of another sort: those have to be exactly that one. */
    private static Set<Item> ownSort(LocalPlayer p, Item item, int left, Plan pl) {
        int n = 0; for (var e : pl.lack.entrySet()) if (log(e.getKey())) n = plus(n, e.getValue()); if (n == 0) return Set.of();
        Item other = Items.OAK_LOG; for (Item x : new Item[]{Items.SPRUCE_LOG, Items.BIRCH_LOG, Items.JUNGLE_LOG, Items.DARK_OAK_LOG, Items.ACACIA_LOG}) if (pl.lack.containsKey(other)) other = x;
        Map<Item, Integer> m = pool(p); m.merge(other, n, Craft::plus); Set<Item> s = new HashSet<>(); for (Item x : plan(p, item, left, m).lack.keySet()) if (log(x)) s.add(x); return s;
    }
    /** Has it all. The same sum it does at home decides, so it doesn't come back to find that something's missing after all. */
    static boolean gathered(LocalPlayer p) {
        if (wanted.isEmpty()) return false; for (var e : wanted.entrySet()) if (got(p, e.getKey()) < e.getValue()) return false;
        Order o = now(); if (o == null || !seen(p)) return true; o.count(p); long t = System.currentTimeMillis(); if (t - checked < 5000) return false; checked = t;
        Plan pl = plan(p, o.item, o.left(), pool(p)); boolean more = false; for (var e : pl.lack.entrySet()) if (wanted.containsKey(e.getKey()) || log(e.getKey()) && wood && sort.isEmpty()) more = true;
        if (!more) return true; // the rest, if any, is something else, and that's planned at home
        Map<Item, Integer> w = new LinkedHashMap<>(); for (var e : pl.lack.entrySet()) { Item k = e.getKey(); if (!wanted.containsKey(k)) { if (!log(k) || !wood || !sort.isEmpty()) continue; } w.merge(k, e.getValue(), Craft::plus); }
        RunLog.add("Counted again, still short of " + w + " for " + o.item); wanted.clear(); wanted.putAll(w); before.clear(); for (Item i : w.keySet()) before.put(i, held(p, i)); return false;
    }
    private static int gain; private static long gainAt; static long PATIENCE = 20 * 60_000;
    /** The blocks out of this list that still have something it's short of. Null when that's all of them. */
    static List<String> still(LocalPlayer p, List<String> all) {
        if (wanted.size() < 2) return null; Set<String> keep = new HashSet<>(); boolean done = false, logs = false; for (var e : wanted.entrySet()) { if (got(p, e.getKey()) >= e.getValue()) { done = true; continue; } if (log(e.getKey())) logs = true; for (Block b : source(e.getKey())) keep.add(Crops.id(b)); }
        if (!done || keep.isEmpty() && !logs) return null; final boolean any = logs; List<String> l = all.stream().filter(s -> keep.contains(s) || any && Gear.blocks(List.of(s)).stream().anyMatch(b -> log(b.asItem()))).toList(); return l.isEmpty() || l.size() == all.size() ? null : l;
    }
    static String after() { return String.join(" or ", wanted.keySet().stream().limit(3).map(i -> log(i) && sort.isEmpty() ? "logs" : name(i)).toList()); }
    /** Nothing at all came in for a long time. Written-off recipes get another chance then: maybe there's an easier way. */
    /** Looked for at home's own world without finding any */
    private static final Set<Item> barren = new HashSet<>();
    static void nothing() { barren.addAll(wanted.keySet()); Fighter.say("I looked everywhere around here and found no " + after() + "."); gainAt = System.currentTimeMillis(); again(); Order o = now(); if (o != null) o.stuck += 2; }
    /** The same for something that mobs drop: two or three places, then it's left out */
    static void noPrey(String s) { Fighter.say(s + " and found none. I'll try somewhere else."); again(); Order o = now(); if (o != null) o.stuck++; }
    static boolean fruitless(LocalPlayer p) {
        if (wanted.isEmpty()) return false; int n = 0; for (Item i : wanted.keySet()) n += got(p, i); long t = System.currentTimeMillis(); if (n > gain) { gain = n; gainAt = t; return false; } if (t - gainAt < PATIENCE) return false;
        gainAt = t; again(); barren.addAll(wanted.keySet()); Order o = now(); if (o != null) o.stuck++; return true;
    }
    /** What came in since it left */
    static int got(LocalPlayer p, Item i) { return Math.max(0, held(p, i) - before.getOrDefault(i, 0)); }
    private static int held(LocalPlayer p, Item i) { if (!log(i) || sort.contains(i)) { ItemStack x = Extras.heater(p) ? Worth.melted(i) : ItemStack.EMPTY; return bag(p, i) + (x.isEmpty() ? 0 : bag(p, x.getItem())); } int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(ItemTags.LOGS)) n += s.getCount(); return n; }
    /** The order can't be done. The next one gets its turn. */
    private static String end(LocalPlayer p, String because) { Storage.drop(p); Order o = orders.pollFirst(); quit(); result = because; Fighter.say(because); failed = o != null && o.quiet; if (failed && Shift.build) { failed = false; Build.cant(o.root); orders.removeIf(x -> x.root == o.root); go(Do.THINK); } else if (failed) { while (!orders.isEmpty() && orders.peekFirst().quiet) orders.pollFirst(); if (!orders.isEmpty()) orders.pollFirst(); } return orders.isEmpty() ? "done" : null; }
    static boolean failed;
    static void giveUp(String because) { Order o = orders.pollFirst(); if (o != null) { result = because; RunLog.add("Gave up on " + name(o.item) + ": " + because); failed = o.quiet; if (failed && Shift.build) { failed = false; Build.cant(o.root); orders.removeIf(x -> x.root == o.root); } } quit(); }

    /** Seconds until the order is done, from what's still to fetch and to make. */
    static double eta(LocalPlayer p, double rate) {
        Order o = now(); if (o == null) return -1; if (last == null) return -1;
        if (Shift.hunt && Hunt.only != null) return Hunt.eta(p); if (Shift.quest != null && Shift.state == Shift.State.WORK && !wanted.isEmpty() && wanted.keySet().stream().allMatch(i -> got(p, i) == 0)) return -1; // no idea until the first one is there
        double s = 20; if (Shift.quest != null && Shift.state != Shift.State.HOME) for (var e : wanted.entrySet()) s += Math.max(0, e.getValue() - got(p, e.getKey())) / Math.max(0.02, rate);
        int ovens = Math.max(1, furnaces(p).size()); for (Step x : last.steps) s += x.way.smelt ? x.times * 10.0 / ovens + 15 : 6 + x.times * 0.1;
        return s;
    }
    static String line(LocalPlayer p) {
        Order o = now(); if (o == null) return ""; if (Shift.quest != null && Shift.state == Shift.State.WORK) { StringJoiner j = new StringJoiner(", "); for (var e : wanted.entrySet()) j.add(Math.min(got(p, e.getKey()), e.getValue()) + "/" + e.getValue() + " " + (log(e.getKey()) && !sort.contains(e.getKey()) ? "logs" : name(e.getKey()))); return j.toString(); }
        return o.made + " of " + o.n + " " + name(o.item);
    }
}
