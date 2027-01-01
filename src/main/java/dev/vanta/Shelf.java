package dev.vanta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.neoforged.neoforge.common.Tags;

/** What goes into which chest: labels from the menu, signs on the chest, and places the player keeps for one thing. Both games on this PC share all of it. */
final class Shelf {
    static final String ALL = "Everything", LEAVE = "Leave alone";
    /** What the menu offers. Anything else is taken as the player's own words. */
    static final List<String> KINDS = List.of(ALL, "Ores and metals", "Redstone", "Food", "Mob drops", "Building blocks", "Wood", "Tools and armor", "Farming", "Junk", LEAVE);

    // ---------------------------------------------------------------- shared between the games on this PC

    /** "dimension x y z" to label, chests taken off the list, and what single items are kept as markers */
    private static volatile Map<String, String> labels = Map.of(), kept = Map.of(); private static volatile Set<String> off = Set.of(); private static volatile List<Home.Chest> theirs = List.of();
    private static volatile String of = ""; private static long looked; private static String wrote = "";
    private static final ExecutorService DISK = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "Vanta shelf"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); return t; });
    private static Path dir() { return Team.DIR.resolveSibling("chests"); }
    private static String hash(String w) { return Integer.toHexString(w.hashCode()); }
    private static String me() { return Minecraft.getInstance().getUser().getName().replaceAll("[^A-Za-z0-9_]", ""); }
    private static String key(String dim, BlockPos b) { return dim + " " + b.getX() + " " + b.getY() + " " + b.getZ(); }
    private static String key(BlockPos b) { var l = Minecraft.getInstance().level; Home.Spot h = Home.spot(); return key(h != null ? h.dim() : l == null ? "" : l.dimension().location().toString(), b); }

    private record Read(Map<String, String> labels, Map<String, String> kept, Set<String> off) {}
    private static Read read(String w) throws IOException {
        Map<String, String> a = new HashMap<>(), k = new HashMap<>(); Set<String> o = new HashSet<>(); Path f = dir().resolve(hash(w) + ".txt");
        if (Files.exists(f)) for (String s : Files.readAllLines(f, StandardCharsets.UTF_8)) { String[] x = s.split("\t", 3); if (x.length < 2) continue; if (x[0].equals("label") && x.length == 3) a.put(x[1], x[2]); else if (x[0].equals("keep") && x.length == 3) k.put(x[1], x[2]); else if (x[0].equals("off")) o.add(x[1]); }
        return new Read(a, k, o);
    }
    /** Reads the file again, changes one thing and writes it back, so two games never undo each other's work. */
    private static void change(java.util.function.Consumer<Read> c) {
        String w = Home.where(); if (w == null) return; ready();
        Read now = new Read(new HashMap<>(labels), new HashMap<>(kept), new HashSet<>(off)); c.accept(now); labels = Map.copyOf(now.labels); kept = Map.copyOf(now.kept); off = Set.copyOf(now.off); signs.clear(); looked = System.currentTimeMillis();
        DISK.execute(() -> { try { locked(() -> { Read r = read(w); c.accept(r); List<String> l = new ArrayList<>(); r.labels.forEach((k, v) -> l.add("label\t" + k + "\t" + v)); r.kept.forEach((k, v) -> l.add("keep\t" + k + "\t" + v)); r.off.forEach(k -> l.add("off\t" + k)); Collections.sort(l); put(dir().resolve(hash(w) + ".txt"), l); if (w.equals(of)) { labels = Map.copyOf(r.labels); kept = Map.copyOf(r.kept); off = Set.copyOf(r.off); } }); } catch (IOException | RuntimeException e) { RunLog.add("Couldn't save the chest labels: " + e); } });
    }
    private interface Work { void run() throws IOException; }
    private static void locked(Work w) throws IOException { Files.createDirectories(dir()); try (var ch = java.nio.channels.FileChannel.open(dir().resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE); var lock = ch.lock()) { w.run(); } }
    private static void put(Path f, List<String> l) throws IOException { Path t = f.resolveSibling(f.getFileName() + "." + ProcessHandle.current().pid() + ".new"); Files.write(t, l, StandardCharsets.UTF_8); try { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (AtomicMoveNotSupportedException e) { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); } }

    private static void load(String w) {
        try {
            Read r = read(w); List<Home.Chest> l = new ArrayList<>(); String mine = me(), h = Fighter.HOME_POS.get(); Home.Spot home = Home.Spot.read(h);
            if (home != null && Files.isDirectory(dir())) try (var s = Files.list(dir())) { for (Path f : (Iterable<Path>) s::iterator) {
                String n = f.getFileName().toString(); if (!n.startsWith(hash(w) + "-") || !n.endsWith(".txt") || n.equals(hash(w) + "-" + mine + ".txt")) continue;
                try { List<String> in = Files.readAllLines(f, StandardCharsets.UTF_8); Home.Spot o = in.isEmpty() ? null : Home.Spot.read(in.get(0)); if (o == null || !o.dim().equals(home.dim()) || o.pos().distSqr(home.pos()) > 32 * 32) continue; for (int i = 1; i < in.size(); i++) { Home.Chest c = Home.Chest.read(in.get(i)); if (c != null) l.add(c); } } catch (IOException e) { /* the other game was just writing it */ }
            } }
            if (w.equals(of)) { labels = Map.copyOf(r.labels); kept = Map.copyOf(r.kept); off = Set.copyOf(r.off); theirs = List.copyOf(l); }
        } catch (IOException | RuntimeException e) { /* next time */ }
    }
    private static boolean warm;
    private static void ready() {
        String w = Home.where(); if (w == null) return;
        if (!warm) { warm = true; DISK.execute(() -> { for (Item i : BuiltInRegistries.ITEM) try { words(i); } catch (RuntimeException | LinkageError e) { /* later, one by one */ } }); }
        if (!w.equals(of)) { of = w; labels = Map.of(); kept = Map.of(); off = Set.of(); theirs = List.of(); signs.clear(); wrote = ""; looked = System.currentTimeMillis(); load(w); }
    }
    /** Every few seconds: what the other game changed, and this game's own chests for the other one. */
    static void tick(LocalPlayer p) {
        ready(); if (System.currentTimeMillis() - looked < 4000) return; looked = System.currentTimeMillis(); String w = of; if (w.isEmpty()) return;
        List<String> l = new ArrayList<>(); if (Home.set()) { l.add(Fighter.HOME_POS.get()); l.addAll(Fighter.CHESTS.get()); } String now = String.join("\n", l), who = me(); boolean write = Home.set() && !now.equals(wrote); if (write) wrote = now;
        DISK.execute(() -> { if (write) try { locked(() -> put(dir().resolve(hash(w) + "-" + who + ".txt"), l)); } catch (IOException | RuntimeException e) { /* next time */ } load(w); });
    }
    /** For the developer test */
    static void wipe() { change(r -> { r.labels.clear(); r.kept.clear(); r.off.clear(); }); }

    /** All home chests: this account's own, then the ones only the other account has. */
    static List<Home.Chest> all() {
        ready(); List<Home.Chest> l = new ArrayList<>(); Set<BlockPos> have = new HashSet<>();
        for (String s : Fighter.CHESTS.get()) { Home.Chest c = Home.Chest.read(s); if (c != null && have.add(c.pos())) l.add(c); }
        for (Home.Chest c : theirs) if (!off.contains(key(c.pos())) && have.add(c.pos())) l.add(c);
        return l;
    }
    /** The ones with a purpose first, so the others only get what's left. Without the ones to leave alone. */
    static List<Home.Chest> open() {
        ready(); Object[] now = {Fighter.CHESTS.get(), labels, off, theirs, of, Fighter.HOME_POS.get()}; long t = System.currentTimeMillis(); boolean same = openFrom != null && t - openAt < 500; for (int i = 0; same && i < now.length; i++) same = now[i] == openFrom[i];
        if (same) return openList; openFrom = now; openAt = t; return openList = List.copyOf(sorted()); // asked for many times a tick
    }
    private static Object[] openFrom; private static long openAt; private static List<Home.Chest> openList = List.of();
    private static List<Home.Chest> sorted() { List<Home.Chest> l = all(); l.removeIf(c -> leave(c.pos())); if (l.size() > 1) l.sort(Comparator.comparing(c -> general(c.pos()))); return l; }
    static void added(BlockPos b) { String k = key(b); if (off.contains(k)) change(r -> r.off.remove(k)); }
    /** Off the list for both accounts. */
    static void takeOff(BlockPos b) { String k = key(b); List<String> l = new ArrayList<>(Fighter.CHESTS.get()); l.removeIf(x -> { Home.Chest o = Home.Chest.read(x); return o == null || o.pos().equals(b); }); Fighter.put(Fighter.CHESTS, l); change(r -> r.off.add(k)); }
    static void label(BlockPos b, String s) { String k = key(b), v = s == null ? "" : s.replaceAll("[\\t\\r\\n]", " ").trim(); change(r -> { if (v.isEmpty()) r.labels.remove(k); else r.labels.put(k, v.length() > 100 ? v.substring(0, 100) : v); }); }

    // ---------------------------------------------------------------- reading a chest's label

    /** The other half of a double chest, or the same block. */
    static BlockPos other(Level l, BlockPos b) {
        BlockState s = l.getBlockState(b); if (!s.hasProperty(BlockStateProperties.CHEST_TYPE) || !s.hasProperty(BlockStateProperties.HORIZONTAL_FACING) || s.getValue(BlockStateProperties.CHEST_TYPE) == ChestType.SINGLE) return b;
        Direction f = s.getValue(BlockStateProperties.HORIZONTAL_FACING); BlockPos o = b.relative(s.getValue(BlockStateProperties.CHEST_TYPE) == ChestType.LEFT ? f.getClockWise() : f.getCounterClockWise());
        return l.getBlockState(o).is(s.getBlock()) ? o : b;
    }
    private record Seen(String text, long at) {} private static final Map<BlockPos, Seen> signs = new HashMap<>();
    /** What the player picked in the menu, or null. */
    static String chosen(BlockPos b) { ready(); String s = labels.get(key(b)); if (s != null) return s; var l = Minecraft.getInstance().level; if (l == null || labels.isEmpty() || !l.isLoaded(b)) return null; BlockPos o = other(l, b); return o.equals(b) ? null : labels.get(key(o)); }
    /** What the signs on it say, or null. */
    static String sign(BlockPos b) {
        var l = Minecraft.getInstance().level; if (l == null || !l.isLoaded(b)) return null; Seen s = signs.get(b); long now = System.currentTimeMillis(); if (s != null && now - s.at < 1500) return s.text;
        StringBuilder t = new StringBuilder(); BlockPos o = other(l, b);
        for (BlockPos h : o.equals(b) ? List.of(b) : List.of(b, o)) {
            for (Direction d : Direction.Plane.HORIZONTAL) { BlockPos q = h.relative(d); BlockState x = l.getBlockState(q); if (x.getBlock() instanceof WallSignBlock && x.getValue(WallSignBlock.FACING) == d) text(l, q, t); }
            if (l.getBlockState(h.above()).getBlock() instanceof SignBlock) text(l, h.above(), t);
        }
        if (signs.size() > 500) signs.clear(); String v = t.toString().trim(); if (v.length() > 200) v = v.substring(0, 200); v = v.isEmpty() ? null : v; signs.put(b.immutable(), new Seen(v, now)); return v;
    }
    private static void text(Level l, BlockPos b, StringBuilder t) { if (!(l.getBlockEntity(b) instanceof SignBlockEntity s)) return; for (var side : List.of(s.getFrontText(), s.getBackText())) { StringBuilder one = new StringBuilder(); for (Component c : side.getMessages(false)) if (!c.getString().isBlank()) one.append(c.getString().trim()).append(' '); if (one.length() > 0) t.append(t.length() > 0 ? ", " : "").append(one.toString().trim()); } }
    /** The label that counts: the menu's before the sign's. Null when there's none. */
    static String label(BlockPos b) { String s = chosen(b); return s != null ? s : sign(b); }
    static boolean leave(BlockPos b) { String s = label(b); return s != null && rule(s).leave; }
    static boolean general(BlockPos b) { String s = label(b); return s == null || rule(s).any && rule(s).no.isEmpty(); }
    /** Short, for the menu */
    static String shown(BlockPos b) { String c = chosen(b); if (c != null) return c; String s = sign(b); return s == null ? ALL : "Sign: " + s; }

    // ---------------------------------------------------------------- what the words mean

    private interface Match { int of(ItemStack s); }
    private record Rule(boolean any, boolean leave, List<Match> yes, List<Match> no) {}
    private static final Map<String, Rule> rules = new HashMap<>();
    private static final Set<String> FILL = Set.of("only", "just", "stuff", "thing", "item", "chest", "box", "barrel", "storage", "the", "my", "our", "all", "any", "in", "here", "put", "goe", "go", "for", "of", "please", "adjacent", "related", "kind", "type", "sort", "a", "an", "to", "other", "etc", "s", "more", "vanta"),
        MATERIAL = Set.of("diamond", "gold", "iron", "emerald", "redstone", "coal", "copper", "lapis", "quartz", "netherite", "tin", "lead", "silver", "osmium", "uranium", "nickel", "zinc", "aluminum", "ruby", "sapphire", "allthemodium", "vibranium", "unobtainium", "stone", "dirt", "sand", "gravel", "cobble", "glass", "obsidian", "leather", "string", "bone"),
        GEARWORD = Set.of("pickaxe", "pick", "sword", "axe", "shovel", "hoe", "bow", "helmet", "chestplate", "legging", "boot", "armor", "armour", "tool", "weapon", "gear");
    private static final Map<String, Integer> WORDS = new HashMap<>();
    static {
        String[] w = {"everything", "ore|ores and metal|ore and metal|metal|ingot|raw ore|mineral|gem", "redstone", "food|meal|snack", "mob drop|mob|drop|monster drop|loot", "building block|building|block|build|decoration|deco", "wood|log|plank|lumber|tree", "tool and armor|tool|armor|armour|weapon|gear|equipment", "farming|farm|crop|seed|sapling|plant", "junk|trash|rubbish|garbage|rubble", "leave alone|leave|private|keep out|do not touch|dont touch|do not open|dont open|hand off|no touching|no bot|no vanta"};
        for (int i = 0; i < w.length; i++) for (String x : w[i].split("\\|")) WORDS.put(x, i);
        for (String x : List.of("anything", "misc", "mixed", "rest", "overflow", "whatever")) WORDS.put(x, 0);
    }
    private static String stem(String w) { return w.length() > 4 && w.endsWith("ies") ? w.substring(0, w.length() - 3) + "y" : w.length() > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.equals("lapis") && !w.equals("glass") ? w.substring(0, w.length() - 1) : w; }
    private static Rule rule(String text) { if (rules.size() > 300) rules.clear(); return rules.computeIfAbsent(text, Shelf::parse); }
    private static Rule parse(String text) {
        List<Match> yes = new ArrayList<>(), no = new ArrayList<>(); boolean any = false; String low = " " + text.toLowerCase(Locale.ROOT).replace('\u2019', '\'').replace("n't", " not").replaceAll("[^\\p{L}\\p{N}_:,/&+;-]", " ").replaceAll("\\s+", " ").trim() + " ";
        for (String k : new String[]{" leave alone ", " leave ", " private ", " keep out ", " do not touch ", " dont touch ", " do not open ", " dont open ", " hands off ", " no touching ", " no bots ", " no vanta "}) if (low.contains(k)) return new Rule(false, true, List.of(), List.of());
        String whole = low.trim(); for (int i = 0; i < KINDS.size(); i++) if (KINDS.get(i).equalsIgnoreCase(whole)) { if (i == 0) return new Rule(true, false, List.of(), List.of()); int n = i; return new Rule(false, false, List.of(s -> kind(n, s)), List.of()); }
        low = low.replace(" ores and metals ", " ores ").replace(" tools and armor ", " tools ");
        boolean not = false;
        for (String part : low.split("[,/&+;]| and | or | plus ")) {
            boolean sticky = false, neg = not; List<String> l = new ArrayList<>(); String[] ws = part.trim().split("\\s+");
            for (int i = 0; i < ws.length; i++) {
                String r = ws[i]; boolean minus = r.startsWith("-") && r.length() > 1; for (String x : r.split("-")) { if (x.isEmpty()) continue; String w = stem(x);
                if (minus || Set.of("no", "not", "never", "nothing").contains(w)) { if (!l.isEmpty()) { any |= add(l, neg ? no : yes, neg); l = new ArrayList<>(); } neg = true; if (minus) l.add(w); }
                else if (Set.of("except", "without", "but", "excluding", "besides").contains(w)) { if (!l.isEmpty()) { any |= add(l, neg ? no : yes, neg); l = new ArrayList<>(); } neg = not = true; }
                else if (!FILL.contains(w)) l.add(w); }
            }
            if (!l.isEmpty()) any |= add(l, neg ? no : yes, neg);
        }
        if (yes.isEmpty() && !any) any = true; // only says what it doesn't want, or nothing that can be understood
        return new Rule(any, false, List.copyOf(yes), List.copyOf(no));
    }
    /** One phrase. True when it means everything. */
    private static boolean add(List<String> w, List<Match> to, boolean neg) {
        String all = String.join(" ", w); Integer k = WORDS.get(all);
        if (k != null) { if (k == 0) return !neg; if (k < 10) { int n = k; to.add(s -> kind(n, s)); } return false; }
        if (w.size() > 1) {
            boolean kinds = w.stream().allMatch(x -> WORDS.containsKey(x) || MATERIAL.contains(x)), stuff = w.stream().allMatch(MATERIAL::contains);
            if (!stuff && !(kinds && w.stream().allMatch(WORDS::containsKey))) { // "iron ingots", "applied energistics": belongs together if there's anything called that
                List<String> q = List.copyOf(w); String mod = mod(all); if (mod != null) { to.add(s -> id(s).getNamespace().equals(mod) ? 3 : 0); return false; }
                boolean exists = false; for (Item i : BuiltInRegistries.ITEM) { Set<String> n = words(i); if (q.stream().allMatch(x -> hit(n, x))) { exists = true; break; } }
                if (exists) { to.add(s -> { Set<String> n = words(s.getItem()); return q.stream().allMatch(x -> hit(n, x)) ? 4 : 0; }); return false; }
            }
            boolean any = false; for (String x : w) any |= add(List.of(x), to, neg); return any;
        }
        String x = w.get(0); if (x.indexOf(':') > 0) { to.add(s -> id(s).toString().equals(x) ? 5 : 0); return false; }
        String mod = mod(x); boolean gear = GEARWORD.contains(x); if (mod == null && !exists(x)) return false; // a name or a greeting: that doesn't close the chest
        to.add(s -> { if (mod != null && id(s).getNamespace().equals(mod)) return 3; if (!hit(words(s.getItem()), x)) return 0; return !gear && MATERIAL.contains(x) && s.isDamageableItem() ? 0 : 3; });
        return false;
    }
    private static net.minecraft.resources.ResourceLocation id(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()); }
    /** A mod called this, or null. */
    private static String mod(String t) {
        String j = t.replace(" ", ""); if (j.length() < 3 || MATERIAL.contains(j)) return null;
        for (var m : net.neoforged.fml.ModList.get().getMods()) { String id = m.getModId(), name = m.getDisplayName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); if (id.equals(j) || name.equals(j) || j.length() >= 5 && (id.startsWith(j) || name.startsWith(j)) || (id + "s").equals(j) || id.equals(j + "s")) return id; }
        return null;
    }
    private static final Map<String, Boolean> known = new HashMap<>();
    private static boolean exists(String x) { return known.computeIfAbsent(x, k -> { for (Item i : BuiltInRegistries.ITEM) if (hit(words(i), k)) return true; return false; }); }
    private static final Map<Item, Set<String>> named = new ConcurrentHashMap<>();
    private static Set<String> words(Item i) { return named.computeIfAbsent(i, k -> { Set<String> s = new HashSet<>(); String n = ""; try { n = new ItemStack(k).getHoverName().getString(); } catch (RuntimeException | LinkageError e) { /* the id will do */ } for (String w : (BuiltInRegistries.ITEM.getKey(k).getPath() + " " + n.toLowerCase(Locale.ROOT)).split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty()) s.add(stem(w)); return s; }); }
    private static boolean hit(Set<String> n, String w) { if (n.contains(w)) return true; if (w.length() >= 4) for (String x : n) if (x.startsWith(w)) return true; return false; }

    private static final Set<String> SPARK = Set.of("repeater", "comparator", "piston", "hopper", "observer", "dispenser", "dropper", "lever", "button", "tripwire", "daylight", "rail", "minecart", "sculk", "tnt");
    private static final Set<Item> MOB = Set.of(Items.GUNPOWDER, Items.ROTTEN_FLESH, Items.BONE, Items.STRING, Items.SPIDER_EYE, Items.LEATHER, Items.RABBIT_HIDE, Items.RABBIT_FOOT, Items.FEATHER, Items.ENDER_PEARL, Items.SLIME_BALL, Items.BLAZE_ROD, Items.BLAZE_POWDER, Items.MAGMA_CREAM, Items.INK_SAC, Items.GLOW_INK_SAC, Items.GHAST_TEAR, Items.PHANTOM_MEMBRANE, Items.PRISMARINE_SHARD, Items.PRISMARINE_CRYSTALS, Items.NETHER_STAR, Items.SHULKER_SHELL, Items.WITHER_SKELETON_SKULL, Items.SKELETON_SKULL, Items.ZOMBIE_HEAD, Items.CREEPER_HEAD, Items.EGG, Items.TURTLE_SCUTE, Items.TOTEM_OF_UNDYING, Items.WHITE_WOOL, Items.ENDER_EYE, Items.ARROW);
    private static int kind(int k, ItemStack s) { try { return sort(k, s); } catch (RuntimeException | LinkageError e) { return 0; } }
    private static boolean food(ItemStack s) { return Port.edible(s) && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE) && !s.is(Items.POISONOUS_POTATO) || Block.byItem(s.getItem()) instanceof CakeBlock || id(s).getPath().matches("(.*_)?(cake|pie|stew|soup)(_block)?"); }
    /** 0 = no, more = the better it fits */
    private static int sort(int k, ItemStack s) {
        Item i = s.getItem(); Set<String> w = words(i); Block b = Block.byItem(i);
        return switch (k) {
            case 1 -> { boolean metal = s.is(Tags.Items.ORES) || s.is(Tags.Items.RAW_MATERIALS) || s.is(Tags.Items.INGOTS) || s.is(Tags.Items.NUGGETS) || s.is(Tags.Items.GEMS) || s.is(Tags.Items.DUSTS) || s.is(ItemTags.COALS) || s.is(Tags.Items.STORAGE_BLOCKS) && !food(s) && !s.is(Items.HAY_BLOCK) || s.is(Items.ANCIENT_DEBRIS); yield !metal ? 0 : w.contains("redstone") ? 1 : 2; }
            case 2 -> w.contains("redstone") || w.stream().anyMatch(SPARK::contains) || w.contains("pressure") && w.contains("plate") || w.contains("note") && w.contains("block") || s.is(Items.TARGET) ? 2 : 0;
            case 3 -> food(s) ? 2 : 0;
            case 4 -> MOB.contains(i) || s.is(ItemTags.WOOL) || w.contains("skull") || w.contains("inferium") ? s.is(ItemTags.WOOL) && !s.is(Items.WHITE_WOOL) ? 1 : 2 : 0;
            case 5 -> b == Blocks.AIR || food(s) || b instanceof SaplingBlock || b instanceof CropBlock || s.is(Tags.Items.ORES) || sort(2, s) > 0 || b instanceof EntityBlock ? 0 : 1;
            case 6 -> s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS) || s.is(Items.STICK) || s.is(Items.CHARCOAL) || s.is(ItemTags.WOODEN_SLABS) || s.is(ItemTags.WOODEN_STAIRS) || s.is(ItemTags.WOODEN_FENCES) || s.is(ItemTags.WOODEN_DOORS) || s.is(ItemTags.WOODEN_TRAPDOORS) || w.contains("wood") && b != Blocks.AIR && !(b instanceof EntityBlock) ? 2 : 0;
            case 7 -> s.isDamageableItem() || i instanceof ArmorItem || i instanceof TieredItem || s.is(net.neoforged.neoforge.common.Tags.Items.TOOLS) || i instanceof ArrowItem || i instanceof AnimalArmorItem ? 2 : 0;
            case 8 -> s.is(Tags.Items.SEEDS) || s.is(Tags.Items.CROPS) || s.is(ItemTags.SAPLINGS) || s.is(Items.BONE_MEAL) || s.is(Items.HAY_BLOCK) || b instanceof CropBlock || w.contains("seed") || w.contains("sapling") || w.contains("fertilizer") || w.contains("essence") || w.contains("compost") ? food(s) ? 1 : 2 : 0;
            case 9 -> Gear.common(i) || i instanceof ArmorItem a && a.getMaterial() == ArmorMaterials.LEATHER && !s.isEnchanted() || s.is(Items.ROTTEN_FLESH) || s.is(Items.POISONOUS_POTATO) ? 3 : 0;
            default -> 0;
        };
    }
    /** How well this belongs under that label. 0 = not at all, 1 = a chest for everything. */
    static int score(String label, ItemStack s) {
        if (s.isEmpty()) return 0; if (label == null) return 1; Rule r = rule(label); if (r.leave) return 0; for (Match t : r.no) if (t.of(s) > 0) return 0;
        int v = r.any ? 1 : 0; for (Match t : r.yes) { int n = t.of(s); if (n > 0) v = Math.max(v, n + 1); } return v;
    }
    static boolean matches(String label, ItemStack s) { return score(label, s) > 0; }
    /** Whether this goes into that chest now: it belongs there, and no better one is still to come on this round. */
    static java.util.function.Predicate<ItemStack> goes(BlockPos b, java.util.function.Predicate<BlockPos> done) {
        String here = label(b); List<String> rest = new ArrayList<>(); for (Home.Chest c : Home.chests()) if (!c.pos().equals(b) && !done.test(c.pos())) { String s = label(c.pos()); if (s != null && !rest.contains(s)) rest.add(s); }
        return s -> { int v = score(here, s); if (v == 0) return false; for (String r : rest) if (score(r, s) > v) return false; return true; };
    }

    // ---------------------------------------------------------------- places the player keeps for one thing

    private static AbstractContainerMenu menu; private static int menuAt = -1; private static Set<Item> marks = Set.of();
    /** Things the player holds a place for with single items: three or more places with exactly one. Remembered until the last one is gone. */
    private static Set<Item> marks(LocalPlayer p, AbstractContainerMenu m) {
        if (m == menu && p.tickCount == menuAt) return marks; menu = m; menuAt = p.tickCount;
        Map<Item, Integer> one = new HashMap<>(); Set<Item> there = new HashSet<>(); int items = 0;
        for (Slot s : m.slots) if (s.container != p.getInventory() && s.hasItem()) { items++; ItemStack i = s.getItem(); there.add(i.getItem()); if (i.getCount() == 1 && i.getMaxStackSize() > 1 && i.isComponentsPatchEmpty()) one.merge(i.getItem(), 1, Integer::sum); }
        Set<Item> now = new HashSet<>(); one.forEach((i, n) -> { if (n >= 3) now.add(i); });
        BlockPos at = Storage.open(); if (at != null && !(m instanceof CraftingMenu) && !(m instanceof AbstractFurnaceMenu)) {
            String k = key(at), old = kept.getOrDefault(k, ""); for (String x : old.split(" ")) { var r = x.isEmpty() ? null : net.minecraft.resources.ResourceLocation.tryParse(x); if (r != null) { Item i = BuiltInRegistries.ITEM.get(r); if (i != Items.AIR && there.contains(i)) now.add(i); } }
            if (items > 0 && Storage.settled()) { StringJoiner j = new StringJoiner(" "); now.stream().filter(there::contains).map(i -> BuiltInRegistries.ITEM.getKey(i).toString()).sorted().forEach(j::add); String v = j.toString(); if (!v.equals(old)) change(r -> { if (v.isEmpty()) r.kept.remove(k); else r.kept.put(k, v); }); }
        }
        return marks = now;
    }
    /** How many may be taken out of this place in an open chest. */
    static int free(LocalPlayer p, AbstractContainerMenu m, Slot s) { if (!s.hasItem()) return 0; int n = s.getItem().getCount(); return s.container == p.getInventory() || !s.getItem().isComponentsPatchEmpty() || !marks(p, m).contains(s.getItem().getItem()) ? n : n - 1; }

    // ---------------------------------------------------------------- small things for the ones that move items

    /** Upgrades for Sophisticated Storage go straight into the chest's upgrade places on a quick move, and some of them void things. */
    static boolean upgrade(ItemStack s) { var r = id(s); return r.getNamespace().startsWith("sophisticated") && r.getPath().contains("upgrade"); }
    /** Moves a bag place into the open chest. */
    static void put(LocalPlayer p, AbstractContainerMenu m, Slot from) {
        if (!upgrade(from.getItem()) || !Stacks.sophisticated(m)) { Gear.click(p, m, from.index, 0, ClickType.QUICK_MOVE); return; }
        for (Slot s : m.slots) if (s.container != p.getInventory() && !s.hasItem() && s.mayPlace(from.getItem())) { Gear.click(p, m, from.index, 0, ClickType.PICKUP); Gear.click(p, m, s.index, 0, ClickType.PICKUP); if (!m.getCarried().isEmpty()) Gear.click(p, m, from.index, 0, ClickType.PICKUP); return; }
    }
    /** Part of the base, for the sorter. */
    static boolean area(Level l, BlockPos b) { Home.Spot h = Home.spot(); if (h == null || !l.dimension().location().toString().equals(h.dim())) return false; if (Base.area(l, b)) return true; return Math.abs(b.getX() - h.pos().getX()) <= 40 && Math.abs(b.getZ() - h.pos().getZ()) <= 40 && Math.abs(b.getY() - h.pos().getY()) <= 24; }
}
