package dev.vanta;

import com.google.gson.*;
import java.io.IOException;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;

/** One big wish, such as an ATM Star: works out everything it takes, does what it can by itself, and lists the rest for the player. */
final class Goal {
    static final String WHY = "working on your goal";
    record Want(Item item, int n) {}
    enum Kind {
        GATHER("Mine and gather"), HUNT("Hunt"), YOU("Only you can get these"), MACHINE("In a machine, by you"), SMELT("Smelt"), CRAFT("Craft"); final String title; Kind(String t) { title = t; }
    }

    // ---------------------------------------------------------------- every recipe in the pack, machines too

    /** So many of any one of these */
    static final class Cell { final List<Item> any; final int n; Item best; Cell(List<Item> any, int n) { this.any = any; this.n = n; } }
    /** One way to make something. type is empty for the crafting table and the furnace. */
    record Make(String id, String type, Item out, int n, List<Cell> cells, Kind kind) {}
    record Leaf(Kind kind, double cost) {}
    /** The way chosen for every item. Rank is the order they were settled in: everything something is made from has a lower one, so nothing goes in circles. */
    static final class Index { final Map<Item, Make> how = new IdentityHashMap<>(); final Map<Item, Leaf> leaf = new IdentityHashMap<>(); final Map<Item, Integer> rank = new IdentityHashMap<>(); final Map<Item, Double> cost = new IdentityHashMap<>(); int recipes; long ms; }
    private static final double NONE = 1e6, LAST = 1e12;
    private record Try(double cost, int nr, Item item, Make make) {}
    /** Cheapest first: a recipe counts once all it needs is settled, so the first way that reaches an item is its best one. */
    static Index settle(Collection<Make> all, Collection<Item> items, Function<Item, Leaf> leafs) {
        long at = System.nanoTime(); Index x = new Index(); x.recipes = all.size(); int nr = 0; Set<Item> made = Collections.newSetFromMap(new IdentityHashMap<>()); for (Make m : all) made.add(m.out);
        PriorityQueue<Try> q = new PriorityQueue<>(Comparator.comparingDouble(Try::cost).thenComparingInt(Try::nr));
        Map<Item, List<int[]>> uses = new IdentityHashMap<>(); List<Make> l = new ArrayList<>(all); int[] open = new int[l.size()]; double[] sum = new double[l.size()];
        for (int k = 0; k < l.size(); k++) { Make m = l.get(k); open[k] = m.cells.size(); for (int c = 0; c < m.cells.size(); c++) for (Item i : m.cells.get(c).any) uses.computeIfAbsent(i, y -> new ArrayList<>(2)).add(new int[]{k, c}); }
        for (Item i : items) { Leaf f = leafs.apply(i); q.add(new Try(f != null ? f.cost : made.contains(i) ? LAST : NONE, nr++, i, null)); if (f != null) x.leaf.put(i, f); }
        while (!q.isEmpty()) {
            Try t = q.poll(); if (x.rank.containsKey(t.item)) continue; x.rank.put(t.item, x.rank.size()); x.cost.put(t.item, t.cost); if (t.make != null) x.how.put(t.item, t.make);
            for (int[] u : uses.getOrDefault(t.item, List.of())) {
                Make m = l.get(u[0]); Cell c = m.cells.get(u[1]); if (c.best != null) continue; c.best = t.item; sum[u[0]] += t.cost * c.n;
                if (--open[u[0]] == 0 && !x.rank.containsKey(m.out)) q.add(new Try(Math.max(t.cost, (base(m) + sum[u[0]]) / m.n), nr++, m.out, m));
            }
        }
        x.ms = (System.nanoTime() - at) / 1_000_000; return x;
    }
    private static double base(Make m) { return m.kind == Kind.CRAFT ? 0.05 + (m.id.startsWith("minecraft:") ? 0 : 0.01) : m.kind == Kind.SMELT ? 0.35 : ODD.matcher(m.type).find() ? 3000 : 200; }
    /** Machines that take things apart or turn anything into anything are the last resort */
    private static final java.util.regex.Pattern ODD = java.util.regex.Pattern.compile("combin|recycl|dissol|uncraft|salvag|disassem|transmut|crushing|milling|grind|pulver|sawing|cutting|dyeing|copying");

    private static volatile Index index; private static volatile Object from; private static volatile boolean reading;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "Vanta goal"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); return t; });
    static boolean ready() { return index != null; }
    private static long waited; private static volatile int failed;
    /** Reads the recipes once they're needed. Mob drops come first, or everything they give would look out of reach. */
    static boolean read(LocalPlayer p) {
        RecipeManager m = p.level().getRecipeManager(); if (m == from) return index != null; if (!Craft.ready() || reading) return false; long now = System.currentTimeMillis(); if (waited == 0) waited = now; if (!Drops.ready() && now - waited < 30_000) return false;
        reading = true; index = null; plan = null; List<RecipeHolder<?>> all = new ArrayList<>(m.getRecipes()); var access = p.level().registryAccess();
        WORK.execute(() -> { try { List<Make> l = new ArrayList<>(); Map<List<Item>, List<Item>> same = new HashMap<>(); for (RecipeHolder<?> r : all) try { Make k = make(r, access, same); if (k != null) l.add(k); } catch (RuntimeException | LinkageError e) { /* one odd recipe doesn't matter */ }
            Index x = settle(l, BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).toList(), Goal::leaf); index = x; RunLog.add("Goal: looked through " + l.size() + " recipes, " + l.stream().filter(k -> k.kind == Kind.MACHINE).count() + " of them for machines, in " + x.ms + " ms"); }
            catch (RuntimeException | LinkageError e) { Report.crashed(e); } finally { if (index != null || ++failed >= 3) from = m; reading = false; waited = 0; } }); // a second and a third try when it went wrong
        return false;
    }
    private static Leaf leaf(Item i) { double e = Craft.effort(i); if (!Craft.source(i).isEmpty() && e < 1000) return new Leaf(Kind.GATHER, e); if (e < 1000 || Stock.prey(i) != null) return new Leaf(Kind.HUNT, Math.min(e, 20)); return null; }
    static Make make(RecipeHolder<?> held, RegistryAccess access, Map<List<Item>, List<Item>> same) {
        Recipe<?> r = held.value(); ItemStack out = r.getResultItem(access); boolean craft = r instanceof CraftingRecipe, smelt = r.getType() == RecipeType.SMELTING; if (craft && r.isSpecial()) return null; List<Ingredient> in = new ArrayList<>(r.getIngredients()); List<Integer> many = new ArrayList<>(Collections.nCopies(in.size(), 1));
        in.removeIf(x -> x == null || x.isEmpty()); while (many.size() > in.size()) many.remove(0);
        if (!craft && !smelt && (in.isEmpty() || out == null || out.isEmpty())) { Peek k = new Peek(); k.look(r, 0, false, in.isEmpty()); if (in.isEmpty()) { in = k.in; many = k.n; } if (out == null || out.isEmpty()) out = k.out; }
        if (out == null || out.isEmpty() || out.is(Items.AIR) || in.isEmpty() || in.size() > 200) return null;
        Map<List<Item>, Integer> n = new LinkedHashMap<>(); for (int k = 0; k < in.size(); k++) { Set<Item> s = new LinkedHashSet<>(); for (ItemStack x : in.get(k).getItems()) if (!x.isEmpty() && x.getItem() != out.getItem() && x.getItem() != Items.BARRIER) s.add(x.getItem()); if (s.isEmpty()) return null; List<Item> l = List.copyOf(s); List<Item> o = same.putIfAbsent(l, l); n.merge(o == null ? l : o, Math.max(1, many.get(k)), Integer::sum); }
        List<Cell> cells = new ArrayList<>(); n.forEach((l, c) -> cells.add(new Cell(l, c))); Kind kind = craft && r.canCraftInDimensions(3, 3) ? Kind.CRAFT : smelt ? Kind.SMELT : Kind.MACHINE;
        if (kind != Kind.MACHINE && !Craft.makes(out.getItem())) kind = Kind.MACHINE; ResourceLocation t = BuiltInRegistries.RECIPE_TYPE.getKey(r.getType());
        return new Make("" + held.id(), kind != Kind.MACHINE ? "" : t == null ? held.id().getNamespace() + ":machine" : t.toString(), out.getItem(), Math.max(1, out.getCount()), cells, kind);
    }
    /** Mods that keep what goes in and out to themselves: looks at what the recipe holds, two steps deep. */
    private static final class Peek {
        final List<Ingredient> in = new ArrayList<>(); final List<Integer> n = new ArrayList<>(); ItemStack out = ItemStack.EMPTY; private int left = 200;
        private static final Map<Class<?>, List<Field>> fields = new HashMap<>();
        private static List<Field> of(Class<?> c) { return fields.computeIfAbsent(c, k -> { List<Field> l = new ArrayList<>(); for (Class<?> x = k; x != null && x != Object.class; x = x.getSuperclass()) for (Field f : x.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers()) && !f.getType().isPrimitive()) try { f.setAccessible(true); l.add(f); } catch (RuntimeException e) { /* locked up */ } return l; }); }
        private static int count(Object o) { for (Class<?> x = o.getClass(); x != null && x != Object.class; x = x.getSuperclass()) for (Field f : x.getDeclaredFields()) if (f.getType() == int.class && !Modifier.isStatic(f.getModifiers()) && (f.getName().equals("amount") || f.getName().equals("count"))) try { f.setAccessible(true); return Mth(f.getInt(o)); } catch (ReflectiveOperationException | RuntimeException e) { return 1; } return 1; }
        private static int Mth(int v) { return Math.max(1, Math.min(4096, v)); }
        void look(Object o, int deep, boolean gives, boolean wantIn) {
            if (o == null || --left < 0) return; if (o instanceof Ingredient i) { if (!gives && wantIn && !i.isEmpty()) { in.add(i); n.add(1); } return; } if (o instanceof ItemStack s) { if (s.isEmpty()) return; if (gives) { if (out.isEmpty()) out = s; } else if (wantIn) { in.add(Ingredient.of(s)); n.add(s.getCount()); } return; }
            if (o instanceof Optional<?> x) { x.ifPresent(y -> look(y, deep, gives, wantIn)); return; } if (o instanceof Collection<?> l) { for (Object x : l) look(x, deep, gives, wantIn); return; } if (o instanceof Object[] l) { for (Object x : l) look(x, deep, gives, wantIn); return; }
            String pack = o.getClass().getName(); if (deep > 2 || pack.startsWith("java") || pack.startsWith("net.minecraft.") && deep > 0 || pack.startsWith("com.google") || o instanceof Enum) return; int had = in.size();
            for (Field f : of(o.getClass())) { String s = f.getName().toLowerCase(Locale.ROOT); boolean g = gives || s.contains("out") || s.contains("result"); if (s.contains("remainder") || s.contains("icon") || s.contains("toast")) continue; try { look(f.get(o), deep + 1, g, wantIn); } catch (IllegalAccessException e) { /* never mind */ } }
            if (deep > 0 && in.size() == had + 1 && n.get(had) == 1) n.set(had, count(o));
        }
    }

    // ---------------------------------------------------------------- what it takes

    static final class Line { final Item item; final Kind kind; final Make make; long need, left; boolean goal, clean, forDirty; final int rank; final Set<Item> parts = new LinkedHashSet<>(); Line(Item i, Kind k, Make m, int rank) { item = i; kind = k; make = m; this.rank = rank; } long have() { return need - left; } }
    static final class Plan { final Map<Item, Line> lines = new LinkedHashMap<>(); double work; int percent; List<Line> todo(Kind k) { return lines.values().stream().filter(l -> l.kind == k && l.left > 0).sorted(Comparator.comparingInt(l -> l.rank)).toList(); } boolean done() { return lines.values().stream().noneMatch(l -> l.goal && l.left > 0); } }
    private static final long MOST = 1_000_000_000_000L; private static long plus(long a, long b) { return Math.min(MOST, a + b); }
    static Plan compute(Index x, List<Want> wants, Map<Item, Integer> stock) {
        Plan pl = work(x, wants, stock); double all = work(x, wants, Map.of()).work; pl.percent = pl.done() ? 100 : all <= 0 ? 0 : (int) Math.max(0, Math.min(99, 100 - 100 * pl.work / all)); return pl;
    }
    /** Highest rank first: by the time something is worked out, everything that needs it has said how many. */
    private static Plan work(Index x, List<Want> wants, Map<Item, Integer> stock) {
        Plan pl = new Plan(); Map<Item, Long> pool = new IdentityHashMap<>(); stock.forEach((i, n) -> pool.put(i, (long) n)); Map<Item, Long> due = new IdentityHashMap<>(); PriorityQueue<Item> q = new PriorityQueue<>(Comparator.comparingInt((Item i) -> -x.rank.getOrDefault(i, 0)));
        for (Want w : wants) { Line l = line(x, pl, w.item); l.goal = true; l.need += w.n; long h = Math.min(pool.getOrDefault(w.item, 0L), w.n); if (h > 0) pool.merge(w.item, -h, Long::sum); if (w.n > h && due.merge(w.item, w.n - h, Goal::plus) == w.n - h) q.add(w.item); }
        while (!q.isEmpty()) {
            Item i = q.poll(); long n = due.remove(i); Line l = line(x, pl, i); if (!l.goal) { long h = Math.min(pool.getOrDefault(i, 0L), n); if (h > 0) { pool.merge(i, -h, Long::sum); n -= h; } } if (n <= 0) continue; l.left = plus(l.left, n); if (l.make == null) continue;
            long times = (n + l.make.n - 1) / l.make.n;
            for (Cell c : l.make.cells) {
                long need = Math.min(MOST, c.n * times); Item whole = null; for (Item o : c.any) if (pool.getOrDefault(o, 0L) >= need) { whole = o; break; }
                for (Item o : whole != null ? List.of(whole) : c.any) { long h = Math.min(need, pool.getOrDefault(o, 0L)); if (h <= 0) continue; pool.merge(o, -h, Long::sum); need -= h; Line u = line(x, pl, o); u.need = plus(u.need, h); l.parts.add(o); if (need == 0) break; }
                if (need > 0) { Item o = c.best; Line u = line(x, pl, o); u.need = plus(u.need, need); l.parts.add(o); if (!due.containsKey(o)) q.add(o); due.merge(o, need, Goal::plus); }
            }
        }
        List<Line> up = new ArrayList<>(pl.lines.values()); up.sort(Comparator.comparingInt(l -> l.rank));
        for (Line l : up) { l.clean = l.left == 0 || l.kind == Kind.GATHER || l.kind == Kind.HUNT || (l.kind == Kind.CRAFT || l.kind == Kind.SMELT) && l.parts.stream().allMatch(o -> pl.lines.get(o).clean); pl.work += l.left * switch (l.kind) { case GATHER, HUNT -> Math.max(0.1, x.leaf.get(l.item).cost); case YOU -> 20; case MACHINE -> 2.0 / l.make.n; case SMELT -> 0.35; case CRAFT -> 0.05; }; }
        for (Line l : up) if (!l.clean && l.left > 0) for (Item o : l.parts) pl.lines.get(o).forDirty = true;
        return pl;
    }
    private static Line line(Index x, Plan pl, Item i) { return pl.lines.computeIfAbsent(i, k -> { Make m = x.how.get(k); Leaf f = x.leaf.get(k); return new Line(k, m != null ? m.kind : f != null ? f.kind : Kind.YOU, m, x.rank.getOrDefault(k, 0)); }); }

    /** What it can do next by itself: the biggest piece that's still a reasonable job, the rest in smaller ones first. */
    static Want next(Index x, Plan pl, java.util.function.Predicate<Item> skip) {
        Deque<Line> q = new ArrayDeque<>(); Set<Item> had = new HashSet<>(); pl.lines.values().stream().filter(l -> l.left > 0 && l.clean && (l.goal || l.forDirty)).sorted(Comparator.comparingInt(l -> l.rank)).forEach(q::add);
        while (!q.isEmpty()) {
            Line l = q.poll(); if (l.left <= 0 || !had.add(l.item)) continue; double one = Math.max(0.01, x.cost.getOrDefault(l.item, 1.0)); List<Line> parts = l.parts.stream().map(pl.lines::get).filter(o -> o.left > 0).toList();
            if (!parts.isEmpty() && (one > JOB || skip.test(l.item))) { for (Line o : parts) q.addFirst(o); continue; }
            if (skip.test(l.item)) continue; long n = Math.min(l.left, (long) Math.max(1, JOB / one)); return new Want(l.item, (int) Math.max(1, Math.min(n, 9L * new ItemStack(l.item).getMaxStackSize())));
        }
        return null;
    }
    static final double JOB = 600;

    // ---------------------------------------------------------------- the goal itself, kept on disk per server

    private static List<Want> wants = List.of(); private static boolean running, between = true, reached; private static String server; private static long version;
    static volatile Plan plan; private static volatile boolean asking; private static volatile long planned; private static long askedAt;
    static List<Want> wants() { return wants; } static boolean between() { return between; } static void between(boolean b) { between = b; save(); } static boolean running() { return running; }
    private static Path file(String s) { return Report.folder().resolve("goal-" + s.replaceAll("[^A-Za-z0-9._-]+", "_") + ".json"); }
    private static void save() { if (server == null) return; Path f = file(server); String text = write(wants, running, between, reached); WORK.execute(() -> { try { put(f, text); } catch (IOException e) { RunLog.add("I couldn't save the goal: " + e.getMessage()); } }); }
    static void put(Path f, String text) throws IOException { Files.createDirectories(f.getParent()); Path t = f.resolveSibling(f.getFileName() + ".new"); Files.writeString(t, text, StandardCharsets.UTF_8); try { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (AtomicMoveNotSupportedException e) { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); } }
    static String write(List<Want> l, boolean run, boolean betw, boolean end) { JsonObject o = new JsonObject(), m = new JsonObject(); for (Want w : l) m.addProperty(id(w.item), w.n); o.add("items", m); o.addProperty("running", run); o.addProperty("between", betw); o.addProperty("reached", end); return o.toString(); }
    record Saved(List<Want> wants, boolean running, boolean between, boolean reached) {}
    /** Null when it can't be made sense of. Things that are no longer in the pack are left out. */
    static Saved parse(String text) {
        try { JsonObject o = JsonParser.parseString(text).getAsJsonObject(); List<Want> l = new ArrayList<>(); for (var e : o.getAsJsonObject("items").entrySet()) { ResourceLocation r = ResourceLocation.tryParse(e.getKey()); if (r != null && BuiltInRegistries.ITEM.containsKey(r) && e.getValue().getAsInt() > 0) l.add(new Want(BuiltInRegistries.ITEM.get(r), e.getValue().getAsInt())); }
            return new Saved(List.copyOf(l), flag(o, "running", false), flag(o, "between", true), flag(o, "reached", false)); } catch (RuntimeException e) { return null; }
    }
    private static boolean flag(JsonObject o, String k, boolean d) { return o.has(k) ? o.get(k).getAsBoolean() : d; }
    static void load(String s) {
        server = s; wants = List.of(); running = false; between = true; reached = false; plan = null; version++; begin(); Path f = file(s); if (!Files.exists(f)) return;
        try { Saved v = parse(Files.readString(f, StandardCharsets.UTF_8)); if (v == null) { Files.move(f, f.resolveSibling(f.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING); Fighter.say("The file with your goal was damaged, so I put it aside. Please set the goal again."); return; } wants = v.wants; running = v.running && !wants.isEmpty(); between = v.between; reached = v.reached; }
        catch (IOException e) { RunLog.add("I couldn't read the saved goal: " + e.getMessage()); }
    }
    private static int off; private static boolean told;
    /** Every tick: picks up the goal of the server it's on, and notices when it was told to stop. */
    static void tick(LocalPlayer p) {
        if (p == null) { off = 0; told = false; return; } String s = Home.where(); if (s != null && !s.equals(server)) load(s); if (wants.isEmpty()) return;
        if (Shift.on && Shift.pots == 6) { off = 0; told = true; if (!running) { running = true; save(); } } else if (running && told && !Shift.on && ++off > 100) { running = false; told = false; save(); }
        else if (running && Shift.on && Shift.pots != 6) { running = false; save(); }
        if (!told && running && !Shift.on && p.tickCount == 300) { told = true; off = -1_000_000; Fighter.say("I was working on your goal: " + names(wants) + ". Press Resume on the Work page and I'll carry on."); }
        if (running || between && Shift.on) read(p);
    }
    /** It was at it when the game was closed, and nothing else was started since. */
    static boolean unfinished() { return running && !wants.isEmpty(); }

    // ---------------------------------------------------------------- for the menu and the chat

    private static String id(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }
    static String names(List<Want> l) { StringJoiner j = new StringJoiner(", "); int n = 0; for (Want w : l) { if (++n > 4) { j.add("and " + (l.size() - 4) + " more"); break; } j.add(w.n + " " + Craft.name(w.item)); } return j.toString(); }
    static String set(List<Want> l) {
        Map<Item, Integer> m = new LinkedHashMap<>(); for (Want w : l) if (w.item != Items.AIR && w.n > 0) m.merge(w.item, w.n, (a, b) -> (int) Math.min(1_000_000, (long) a + b)); if (m.isEmpty()) return "I don't know what that is."; List<Want> x = new ArrayList<>(); m.forEach((i, n) -> x.add(new Want(i, n)));
        wants = List.copyOf(x); reached = false; changed(); return "Your goal is " + names(wants) + ". I'm working out what that takes. Say \"start the goal\" or press Start on the Goal page.";
    }
    /** Changes one, adds it, or takes it off with 0. */
    static void change(Item i, int n) { List<Want> l = new ArrayList<>(); boolean had = false; for (Want w : wants) if (w.item == i) { had = true; if (n > 0) l.add(new Want(i, n)); } else l.add(w); if (!had && n > 0) l.add(new Want(i, n)); wants = List.copyOf(l); reached = false; changed(); }
    static void forgetIt() { if (Shift.on && Shift.pots == 6) Shift.stop("Stopped, the goal is off."); wants = List.of(); running = false; reached = false; changed(); }
    private static void changed() { version++; plan = null; trouble.clear(); asked = null; planned = 0; if (server == null) server = Home.where(); save(); }
    private static final String[] PARTS = {"helmet", "chestplate", "leggings", "boots", "sword", "pickaxe", "axe", "shovel"};
    /** "full diamond gear", "allthemodium armor": every piece there is. Empty when that's not what was said. */
    static List<Want> gear(String words) {
        var m = java.util.regex.Pattern.compile("^(?:a |the )?(?:full |whole |complete )?(?:set of )?(.+?) (gear|armou?r(?: set)?|tools|set|kit)$").matcher(words.toLowerCase(Locale.ROOT).trim()); if (!m.matches()) return List.of(); String q = m.group(1).replace(' ', '_'); if (q.equals("gold")) q = "golden"; boolean tools = m.group(2).equals("tools"), armor = m.group(2).startsWith("armo");
        Map<String, List<Want>> by = new TreeMap<>(); for (Item i : BuiltInRegistries.ITEM) { ResourceLocation r = BuiltInRegistries.ITEM.getKey(i); for (int k = tools ? 4 : 0; k < (armor ? 4 : 8); k++) if (r.getPath().equals(q + "_" + PARTS[k])) by.computeIfAbsent(r.getNamespace(), x -> new ArrayList<>()).add(new Want(i, 1)); }
        List<Want> best = List.of(); for (var e : by.entrySet()) if (e.getValue().size() > best.size() || e.getKey().equals("minecraft") && e.getValue().size() == best.size()) best = e.getValue(); List<Want> l = new ArrayList<>(best); l.sort(Comparator.comparingInt(w -> { for (int k = 0; k < 8; k++) if (id(w.item).endsWith("_" + PARTS[k])) return k; return 9; })); return l.size() < 2 ? List.of() : l;
    }
    static void start() { if (wants.isEmpty()) { Fighter.say("You haven't set a goal yet."); MenuScreen.say("Set a goal first."); return; } Shift.startGoal(); }
    static List<Line> yours() { Plan pl = plan; if (pl == null) return List.of(); List<Line> l = new ArrayList<>(pl.todo(Kind.YOU)); l.addAll(pl.todo(Kind.MACHINE)); return l; }
    /** "Create mixing makes 1 Brass Ingot from 1 Copper Ingot, 1 Zinc Ingot" */
    static String how(Line l) {
        if (l.make == null) return l.kind == Kind.YOU ? "I know no way to get this." : l.kind.title; StringJoiner j = new StringJoiner(", "); for (Cell c : l.make.cells) j.add(c.n + " " + Craft.name(c.best == null ? c.any.get(0) : c.best)); return (l.kind == Kind.MACHINE ? machine(l.make.type) : l.kind.title) + " makes " + l.make.n + " from " + j;
    }
    static String machine(String type) { int i = type.indexOf(':'); String a = Find.nice(type.substring(0, i)), b = Find.nice(type); return a.equals("Minecraft") ? b : b.toLowerCase(Locale.ROOT).startsWith(a.toLowerCase(Locale.ROOT)) ? b : a + ": " + b; }
    static String status() {
        if (wants.isEmpty()) return "You haven't set a goal yet. Say \"my goal is an ATM Star\", or use the Goal page."; if (reached) return "The goal is reached: " + names(wants) + "."; var p = Minecraft.getInstance().player; if (p != null) refresh(p); Plan pl = plan; if (pl == null) return "Your goal is " + names(wants) + ". I'm still working out what it takes, ask again in a moment.";
        List<Line> y = yours(); StringJoiner j = new StringJoiner(", "); y.stream().limit(4).forEach(l -> j.add(l.left + " " + Craft.name(l.item))); return "Goal: " + names(wants) + ", " + pl.percent + "% done." + (Shift.on && Shift.pots == 6 ? " I'm on it." : "") + (y.isEmpty() ? "" : " I need these from you: " + j + (y.size() > 4 ? " and " + (y.size() - 4) + " more, see the Goal page" : "") + ".");
    }
    /** Everything it has, at home and on it, armor too */
    static Map<Item, Integer> have(LocalPlayer p) { Map<Item, Integer> m = Craft.store(); for (int i = 0; i < p.getInventory().getContainerSize(); i++) { ItemStack s = p.getInventory().getItem(i); if (!s.isEmpty()) m.merge(s.getItem(), s.getCount(), Integer::sum); } ItemStack c = p.containerMenu.getCarried(); if (!c.isEmpty()) m.merge(c.getItem(), c.getCount(), Integer::sum); return m; }
    static int have(LocalPlayer p, Item i) { return Craft.stock(i) + p.getInventory().countItem(i); }
    /** Works the plan out again, next to the game. True when nothing is going on, so the plan can be used. */
    static void ask(LocalPlayer p) {
        if (asking || wants.isEmpty() || !read(p)) return; asking = true; askedAt = System.currentTimeMillis(); Index x = index; List<Want> w = wants; long v = version; Map<Item, Integer> h = have(p);
        WORK.execute(() -> { try { Plan pl = compute(x, w, h); if (v == version) { plan = pl; planned = System.currentTimeMillis(); } } catch (RuntimeException | LinkageError e) { Report.crashed(e); } finally { asking = false; } });
    }
    static void refresh(LocalPlayer p) { if (System.currentTimeMillis() - askedAt > 2000) ask(p); }

    // ---------------------------------------------------------------- working on it

    private record Bad(String why, long until) {} private static final Map<Item, Bad> trouble = new HashMap<>(); private static Item asked; private static int askedHad, visit = -1; private static boolean fresh; private static long looked, wanted, rest; static long again = 120_000; private static boolean visited;
    static void begin() { asked = null; visit = -1; fresh = false; trouble.clear(); looked = rest = 0; }
    static String trouble(Item i) { Bad b = trouble.get(i); return b == null || System.currentTimeMillis() > b.until ? "" : b.why; }
    private static String note = ""; static String note() { return note; }
    /** At home, with the bag emptied. 0 = nothing to do, 1 = busy, 2 = an order is in, so off to the crafter, 3 = the goal is reached. always: this is all it does. */
    static int home(LocalPlayer p, int trip, boolean always) {
        if (wants.isEmpty() || reached || !always && !between || !Craft.ready() || !Craft.orders.isEmpty()) return 0; long now = System.currentTimeMillis(); if (trip != visit) { visit = trip; visited = false; fresh = false; } if (!always && (visited || asked == null && now < rest)) return 0; // between trips one try is enough: going on with its ingredients meant looking through all the chests every time it came home
        if (!read(p)) { Shift.note = "looking through all recipes for your goal"; return always ? 1 : 0; }
        if (always && now - looked > again) { looked = now; Craft.forget(); fresh = false; } if (Stock.look(p)) { fresh = false; return 1; }
        if (asked != null) { Item i = asked; asked = null; fresh = false; if (have(p, i) <= askedHad) { String why = Craft.result.isEmpty() ? "It didn't work out." : Craft.result; trouble.put(i, new Bad(why, now + 1_800_000)); if (!always) rest = now + 1_800_000; RunLog.add("Goal: couldn't get " + Craft.name(i) + ", trying again in half an hour: " + why); } else trouble.remove(i); }
        if (!fresh || now - wanted > 10_000) { if (asking) return 1; fresh = true; wanted = now; planned = 0; ask(p); return 1; } if (planned == 0) { if (!asking) ask(p); return 1; }
        Plan pl = plan; if (pl == null) { fresh = false; return 1; }
        if (pl.done()) { reached = true; running = false; told = false; save(); String s = "The goal is reached: " + names(wants) + "!"; RunLog.discord(s); if (always) return 3; Fighter.say(s); return 0; }
        Want w = next(index, pl, i -> !trouble(i).isEmpty() || Team.mates.stream().anyMatch(m -> m.doing().contains(Craft.name(i))));
        if (w == null) { int y = yours().size(); long t = trouble.values().stream().filter(b -> now < b.until).count(); note = y > 0 ? "goal at " + pl.percent + "%, waiting for " + y + (y == 1 ? " thing" : " things") + " from you" : t > 0 ? "goal at " + pl.percent + "%, trying again later" : "goal at " + pl.percent + "%"; visited = true; return 0; }
        asked = w.item; askedHad = have(p, w.item); visited = true; String s = "Goal at " + pl.percent + "%. Next: " + w.n + " " + Craft.name(w.item) + "."; if (always) Fighter.say(s); else RunLog.add(s); Craft.need(w.item, w.n, WHY); return 2;
    }
}
