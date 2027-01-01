package dev.vanta;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.tags.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Where blocks can be found and what sort they are, for the filters on the Blocks page. Worked out from tags and names,
 * from the world generation files inside the mods, and from what it has come across itself.
 */
final class Places {
    static final String OVER = "minecraft:overworld", NETHER = "minecraft:the_nether", END = "minecraft:the_end";
    enum Kind { ORE("Ores"), WOOD("Wood"), STONE("Stone"), DIRT("Dirt and sand"), CRYSTAL("Crystals"), PLANT("Plants"), CHOSEN("Chosen"), ALL("Everything"); final String label; Kind(String s) { label = s; } }

    /** Seen by itself while playing, per dimension */
    private static final Map<String, Set<String>> met = new ConcurrentHashMap<>();
    /** From the mods' own files */
    private static final Map<String, Set<String>> files = new ConcurrentHashMap<>();
    private static final Map<Block, Kind> kinds = new ConcurrentHashMap<>(); private static final Map<Block, Set<String>> cache = new HashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger version = new java.util.concurrent.atomic.AtomicInteger(); private static int cached = -1; private static boolean started, dirty; private static int step;

    // ---------------------------------------------------------------- questions

    static String id(Block b) { return BuiltInRegistries.BLOCK.getKey(b).toString(); }
    static boolean ore(Block b) { return kind(b) == Kind.ORE; }
    private static final Pattern ORE = Pattern.compile("(.*_)?ore(_.*)?|ancient_debris|.*_debris"), CRYSTAL = Pattern.compile(".*(crystal|cluster|_bud|budding|geode|gem_).*"), MADE = Pattern.compile(".*(stairs|slab|wall|fence|door|button|plate|sign|brick|polished|chiseled|smooth|cut_|tile|pillar|lamp|glass|carpet|bed|bookshelf|pane|post|panel|beam|frame|crate|barrel|chest|table|painted|compressed|infested|potted).*");
    static Kind kind(Block b) {
        return kinds.computeIfAbsent(b, x -> {
            BlockState s = x.defaultBlockState(); String n = BuiltInRegistries.BLOCK.getKey(x).getPath();
            if (s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || ORE.matcher(n).matches()) return Kind.ORE;
            if (s.is(BlockTags.LOGS)) return Kind.WOOD;
            if (CRYSTAL.matcher(n).matches() && !MADE.matcher(n).matches()) return Kind.CRYSTAL;
            if (s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || n.matches("(.*_)?(gravel|clay|sand|dirt|mud|soul_soil|snow_block|silt)")) return Kind.DIRT;
            if ((s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(net.neoforged.neoforge.common.Tags.Blocks.STONES) || s.is(net.neoforged.neoforge.common.Tags.Blocks.NETHERRACKS) || s.is(net.neoforged.neoforge.common.Tags.Blocks.END_STONES) || s.is(net.neoforged.neoforge.common.Tags.Blocks.COBBLESTONES) || s.is(net.neoforged.neoforge.common.Tags.Blocks.SANDSTONE_BLOCKS) || s.is(net.neoforged.neoforge.common.Tags.Blocks.OBSIDIANS)) && !MADE.matcher(n).matches()) return Kind.STONE;
            if (s.is(BlockTags.CROPS) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.LEAVES) || s.is(BlockTags.SAPLINGS) || x instanceof net.minecraft.world.level.block.BushBlock) return Kind.PLANT;
            return Kind.ALL;
        });
    }
    private static final Pattern MAT = Pattern.compile("^(deepslate|netherrack|nether|endstone|end_stone|end|stone|granite|diorite|andesite|tuff|gravel|sand|red_sand|sandstone|basalt|blackstone|soul_sand|soul_soil|other|poor|dense|rich|small|large|raw|red_granite|marble|limestone|mining|dirt|clay|calcite|dripstone|ice|packed_ice)_|_(deepslate|netherrack|nether|endstone|end_stone|end|stone|other)$");
    /** What an ore gives, so that all its versions count as one: gold for gold_ore, deepslate_gold_ore and nether_gold_ore. */
    static String metal(Block b) {
        String n = b.builtInRegistryHolder().tags().map(t -> t.location()).filter(t -> t.getNamespace().equals("c") && t.getPath().startsWith("ores/")).map(t -> t.getPath().substring(5)).findFirst().orElse(null);
        if (n != null) return n;
        n = BuiltInRegistries.BLOCK.getKey(b).getPath().replaceAll("_?ores?(?=_|$)", "");
        for (int i = 0; i < 3; i++) { String m = MAT.matcher(n).replaceAll(""); if (m.equals(n) || m.isEmpty()) break; n = m; }
        return n.isEmpty() ? id(b) : n;
    }
    /** The dimensions a block is known to be in. Empty when there's nothing to go by. */
    static Set<String> of(Block b) {
        int v = version.get(); if (cached != v) { cache.clear(); cached = v; }
        return cache.computeIfAbsent(b, Places::work);
    }
    private static TagKey<Block> tag(String s) { return TagKey.create(Registries.BLOCK, ResourceLocation.parse(s)); }
    private static final TagKey<Block> IN_STONE = tag("c:ores_in_ground/stone"), IN_DEEP = tag("c:ores_in_ground/deepslate"), IN_RACK = tag("c:ores_in_ground/netherrack"), IN_END = tag("c:ores_in_ground/end_stone");
    private static Set<String> work(Block b) {
        String id = id(b), n = id.substring(id.indexOf(':') + 1); BlockState s = b.defaultBlockState(); Set<String> out = new TreeSet<>();
        for (var e : met.entrySet()) if (e.getValue().contains(id)) out.add(e.getKey());
        if (files.containsKey(id)) out.addAll(files.get(id));
        if (s.is(IN_RACK) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(net.neoforged.neoforge.common.Tags.Blocks.NETHERRACKS)) out.add(NETHER);
        else if (s.is(IN_END) || s.is(net.neoforged.neoforge.common.Tags.Blocks.END_STONES)) out.add(END);
        else if (s.is(IN_STONE) || s.is(IN_DEEP) || s.is(BlockTags.BASE_STONE_OVERWORLD)) { if (out.isEmpty()) out.add(OVER); }
        if (!out.isEmpty()) return out;
        // names are the last thing to go by
        if (n.contains("nether") || n.contains("soul_") || n.matches(".*(crimson|warped|basalt|blackstone|ancient_debris|glowstone|magma).*")) out.add(NETHER);
        else if (n.startsWith("end_") || n.contains("_end_") || n.contains("endstone") || n.contains("chorus")) out.add(END);
        else if (id.startsWith("minecraft:") || n.startsWith("deepslate_")) out.add(OVER);
        return out;
    }
    static String label(String dim) {
        return switch (dim) { case OVER -> "Overworld"; case NETHER -> "Nether"; case END -> "End"; default -> { StringBuilder b = new StringBuilder(); for (String w : dim.substring(dim.indexOf(':') + 1).split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); yield b.toString(); } };
    }
    /** The usual three, then every other one it knows something about, this one included. */
    static List<String> dims() {
        Set<String> l = new LinkedHashSet<>(List.of(OVER, NETHER, END)); l.addAll(new TreeSet<>(met.keySet()));
        var w = Minecraft.getInstance().level; if (w != null) l.add(w.dimension().location().toString());
        return new ArrayList<>(l);
    }
    static String here() { var w = Minecraft.getInstance().level; return w == null ? null : w.dimension().location().toString(); }

    // ---------------------------------------------------------------- learning while playing

    private static Path file() { return Report.folder().resolve("blocks-seen.txt"); }
    /** Looks through the kinds of block in one loaded chunk a second. It only reads each chunk's short list of kinds, so it costs next to nothing. */
    static void tick(LocalPlayer p) {
        if (!started) { started = true; begin(); }
        if (p.level() != last) { // another server can sort its blocks differently
            last = p.level(); kinds.clear(); version.incrementAndGet();
            Thread w = new Thread(() -> { try { MenuScreen.warm(); } catch (RuntimeException | LinkageError x) { /* the page does it itself then */ } }, "Vanta blocks"); w.setDaemon(true); w.setPriority(Thread.MIN_PRIORITY); w.start();
        }
        if (p.tickCount % 20 != 7) return;
        step++; int r = 6, x = step % (2 * r + 1) - r, z = step / (2 * r + 1) % (2 * r + 1) - r;
        String dim = p.level().dimension().location().toString();
        Home.Spot h = Home.spot(); if (h != null && h.near(p, 160)) return; // whatever stands at home was brought there
        ChunkAccess c = p.level().getChunk(p.chunkPosition().x + x, p.chunkPosition().z + z, ChunkStatus.FULL, false); if (c == null) return;
        Set<String> have = met.computeIfAbsent(dim, k -> ConcurrentHashMap.newKeySet()); int was = have.size();
        for (LevelChunkSection s : c.getSections()) if (!s.hasOnlyAir()) s.getStates().maybeHas(b -> { Kind k = kind(b.getBlock()); if (k != Kind.ALL && k != Kind.PLANT) have.add(id(b.getBlock())); return false; });
        if (have.size() != was) { version.incrementAndGet(); dirty = true; }
        if (dirty && step % 60 == 0) save();
    }
    static void save() {
        if (!dirty) return; dirty = false;
        try { Files.createDirectories(Report.folder()); List<String> l = new ArrayList<>(); met.forEach((d, s) -> new TreeSet<>(s).forEach(b -> l.add(d + " " + b))); Files.write(file(), l, StandardCharsets.UTF_8); } catch (IOException e) { /* it just learns it again */ }
    }

    // ---------------------------------------------------------------- reading the mods' own files

    /** On a thread of its own, once. */
    static void begin() {
        Thread t = new Thread(() -> {
            try { if (Files.exists(file())) for (String s : Files.readAllLines(file(), StandardCharsets.UTF_8)) { int i = s.indexOf(' '); if (i > 0) met.computeIfAbsent(s.substring(0, i), k -> ConcurrentHashMap.newKeySet()).add(s.substring(i + 1)); } } catch (IOException | RuntimeException e) { /* start fresh */ }
            version.incrementAndGet();
            try { read(); } catch (RuntimeException | LinkageError | IOException e) { RunLog.add("Couldn't read where the mods' blocks are: " + e); }
            version.incrementAndGet();
        }, "Vanta places");
        t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); t.start();
    }
    private static Object last;
    private static final int BIG = 400_000;
    private static void read() throws IOException {
        Map<String, String> placed = new HashMap<>(); Map<String, Set<String>> made = new HashMap<>(); List<JsonObject> adds = new ArrayList<>(); Map<String, JsonObject> loot = new HashMap<>();
        for (var info : net.neoforged.fml.ModList.get().getModFiles()) {
            Path data; try { data = info.getFile().findResource("data"); } catch (RuntimeException e) { continue; }
            if (!Files.isDirectory(data)) continue;
            List<Path> spaces; try (var s = Files.list(data)) { spaces = s.toList(); } catch (IOException | RuntimeException e) { continue; }
            for (Path ns : spaces) {
                String name = ns.getFileName().toString().replace("/", "");
                each(ns.resolve("worldgen/configured_feature"), name, (id, j) -> { Set<String> b = new HashSet<>(); blocks(j, b); made.put(id, b); });
                each(ns.resolve("worldgen/placed_feature"), name, (id, j) -> { JsonElement f = j.get("feature"); if (f == null) return; if (f.isJsonPrimitive()) placed.put(id, full(f.getAsString())); else { Set<String> b = new HashSet<>(); blocks(f, b); made.put("in " + id, b); placed.put(id, "in " + id); } });
                each(ns.resolve("loot_table/entities"), name, loot::put);
                each(ns.resolve("neoforge/biome_modifier"), name, (id, j) -> { if (j.has("features") && j.has("biomes")) adds.add(j); });
            }
        }
        try { Drops.read(loot); RunLog.add("Read what " + loot.size() + " kinds of mobs drop"); } catch (RuntimeException | LinkageError e) { RunLog.add("Couldn't read what mobs drop: " + e); }
        // features a mod hangs into its own biomes can still give themselves away by name
        for (var e : placed.entrySet()) { String n = e.getKey(); String d = n.contains("nether") ? NETHER : n.matches(".*(_end|:end|end_).*") ? END : null; if (d != null) for (String b : made.getOrDefault(e.getValue(), Set.of())) if (!b.startsWith("minecraft:")) files.computeIfAbsent(b, k -> ConcurrentHashMap.newKeySet()).add(d); }
        for (JsonObject j : adds) {
            Set<String> dims = new HashSet<>(); for (String s : words(j.get("biomes"))) { String d = biome(s); if (d != null) dims.add(d); }
            if (dims.isEmpty()) continue;
            for (String f : words(j.get("features"))) for (String b : made.getOrDefault(placed.getOrDefault(full(f), ""), Set.of())) files.computeIfAbsent(b, k -> ConcurrentHashMap.newKeySet()).addAll(dims);
        }
        RunLog.add("Read where " + files.size() + " kinds of mod blocks are found");
    }
    static int known() { return files.size(); }
    private interface Found { void at(String id, JsonObject j); }
    private static void each(Path dir, String ns, Found f) {
        if (!Files.isDirectory(dir)) return;
        try (var s = Files.walk(dir, 6)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = dir.relativize(p).toString().replace('\\', '/'); if (!n.endsWith(".json") || Files.size(p) > BIG) continue;
                try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) { JsonElement j = JsonParser.parseReader(r); if (j.isJsonObject()) f.at(ns + ":" + n.substring(0, n.length() - 5), j.getAsJsonObject()); }
                catch (IOException | RuntimeException e) { /* one odd file doesn't matter */ }
            }
        } catch (IOException | UncheckedIOException e) { /* nor does an odd folder */ }
    }
    private static String full(String s) { return s.indexOf(':') < 0 ? "minecraft:" + s : s; }
    /** Every block a feature can put down. What it replaces is written under "target", so that part is left out. */
    private static void blocks(JsonElement e, Set<String> out) {
        if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) blocks(x, out);
        else if (e.isJsonObject()) for (var m : e.getAsJsonObject().entrySet()) {
            if (m.getKey().equals("Name") && m.getValue().isJsonPrimitive()) out.add(full(m.getValue().getAsString()));
            else if (!m.getKey().equals("target") && !m.getKey().equals("predicate") && !m.getKey().equals("can_place_on")) blocks(m.getValue(), out);
        }
    }
    private static List<String> words(JsonElement e) {
        List<String> l = new ArrayList<>();
        if (e == null) return l;
        if (e.isJsonPrimitive()) l.add(e.getAsString()); else if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) l.addAll(words(x));
        else if (e.isJsonObject()) for (var m : e.getAsJsonObject().entrySet()) if (!m.getKey().equals("type")) l.addAll(words(m.getValue()));
        return l;
    }
    private static String biome(String s) {
        String n = s.toLowerCase(Locale.ROOT);
        if (n.contains("nether") || n.matches(".*(crimson_forest|warped_forest|soul_sand_valley|basalt_deltas)")) return NETHER;
        if (n.contains("is_end") || n.contains(":end_") || n.contains("the_end") || n.contains("is_outer_end")) return END;
        if (n.startsWith("allthemodium:")) return n.contains("mining") ? "allthemodium:mining" : n.contains("beyond") ? "allthemodium:the_beyond" : "allthemodium:the_other";
        return n.startsWith("#") || n.startsWith("minecraft:") ? OVER : null;
    }
}
