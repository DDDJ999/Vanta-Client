package dev.vanta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;

/** Remembers what the player collects, in every pack they play, and suggests what's worth getting in this one. */
final class Learn {
    private static final Path FILE = Path.of(System.getProperty("vanta.team", System.getProperty("user.home", ".")), ".vanta", "favorites.txt");
    /** Name of the ore or item, and how much of it was ever brought home */
    private static final Map<String, Long> ever = new HashMap<>(); private static boolean loaded; private static volatile boolean dirty;
    private static void load() { if (loaded) return; loaded = true; try { if (Files.exists(FILE)) for (String s : Files.readAllLines(FILE, StandardCharsets.UTF_8)) { int i = s.lastIndexOf('='); if (i > 0) ever.put(s.substring(0, i), Long.parseLong(s.substring(i + 1).trim())); } } catch (IOException | RuntimeException e) { /* start fresh */ } }
    private static Map<Item, String> names;
    static void stored(Item i, int n) {
        load(); if (names == null) { names = new HashMap<>(); for (Block b : BuiltInRegistries.BLOCK) if (Places.ore(b)) { String g = Mix.group(b); if (g.indexOf(':') < 0) for (Item x : drops(g)) names.put(x, g); } }
        String g = names.get(i); if (g == null) return; ever.merge(g, (long) n, Long::sum); dirty = true;
    }
    private static List<Item> drops(String g) { List<Item> l = new ArrayList<>(); for (String s : new String[]{g, "raw_" + g, g + "_lazuli", g + "_gem", g + "_ingot", g + "_ore"}) for (Item i : byPath().getOrDefault(s, List.of())) l.add(i); return l; }
    private static Map<String, List<Item>> paths; private static Map<String, List<Item>> byPath() { if (paths == null) { paths = new HashMap<>(); for (Item i : BuiltInRegistries.ITEM) paths.computeIfAbsent(BuiltInRegistries.ITEM.getKey(i).getPath(), k -> new ArrayList<>(1)).add(i); } return paths; }
    static void save() {
        if (!dirty) return; dirty = false; List<String> l = new ArrayList<>(); ever.forEach((k, v) -> l.add(k + "=" + v)); Collections.sort(l);
        RunLog.OUT.execute(() -> { try { Files.createDirectories(FILE.getParent()); // the other account writes here too: keep the higher number of each
            Map<String, Long> m = new TreeMap<>(); if (Files.exists(FILE)) for (String s : Files.readAllLines(FILE, StandardCharsets.UTF_8)) { int i = s.lastIndexOf('='); if (i > 0) try { m.put(s.substring(0, i), Long.parseLong(s.substring(i + 1).trim())); } catch (NumberFormatException e) { /* skip */ } }
            for (String s : l) { int i = s.lastIndexOf('='); m.merge(s.substring(0, i), Long.parseLong(s.substring(i + 1)), Math::max); }
            List<String> o = new ArrayList<>(); m.forEach((k, v) -> o.add(k + "=" + v)); RunLog.replace(FILE, o); } catch (IOException | RuntimeException e) { dirty = true; RunLog.trouble("what you collect", e); } });
    }

    private static Map<String, Integer> use; private static Object usedFrom;
    /** How many of this pack's recipes need something made of it. */
    private static Map<String, Integer> use(Set<String> groups) {
        var book = Craft.book(); if (use != null && usedFrom == book) return use;
        Map<String, Integer> u = new HashMap<>(); Map<Item, String> of = new HashMap<>();
        for (String g : groups) for (Item i : drops(g)) of.put(i, g);
        for (var l : book.values()) for (Craft.Way w : l) { Set<String> s = new HashSet<>(); for (var c : w.cells()) if (!c.isEmpty()) { var x = c.getItems(); for (int k = 0; k < Math.min(4, x.length); k++) { String g = of.get(x[k].getItem()); if (g != null) s.add(g); } } for (String g : s) u.merge(g, 1, Integer::sum); }
        usedFrom = book; return use = u;
    }
    /** The ores worth getting here, best first: what the player always went for, and what the most recipes ask for. */
    static List<String> suggest(Collection<Block> all) {
        load(); Set<String> groups = new LinkedHashSet<>(); for (Block b : all) if (Places.ore(b)) groups.add(Mix.group(b));
        var u = use(groups); long most = 1, top = 1; for (String g : groups) { most = Math.max(most, ever.getOrDefault(g, 0L)); top = Math.max(top, u.getOrDefault(g, 0)); }
        Map<String, Double> v = new HashMap<>(); for (String g : groups) v.put(g, 1.5 * Math.sqrt(ever.getOrDefault(g, 0L) / (double) most) + Math.sqrt(u.getOrDefault(g, 0) / (double) top) + (g.equals("diamond") ? 0.3 : 0));
        List<String> l = new ArrayList<>(groups); l.removeIf(g -> v.get(g) < 0.05); l.sort(Comparator.comparingDouble(g -> -v.get(g))); return l.size() > 16 ? l.subList(0, 16) : l;
    }
    static String why(String g) { load(); long n = ever.getOrDefault(g, 0L); int u = use == null ? 0 : use.getOrDefault(g, 0); return (n > 0 ? "You've brought home " + n + " so far. " : "") + (u > 0 ? "Used in " + u + " recipes here." : ""); }
}
