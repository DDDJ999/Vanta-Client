package dev.vanta;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

/** Remembers which way out worked where, so the next time it tries that first. Both games on this PC share what they learn. */
final class Heal {
    enum Way { RESTART, SHAKE, ELSEWHERE, AROUND, IGNORE, BACK }
    /** Per place and cause: how often each way worked and failed */
    private static final Map<String, int[]> mine = new LinkedHashMap<>(256, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, int[]> e) { return size() > 2000; } }; private static volatile Map<String, int[]> others = Map.of();
    private static final ExecutorService DISK = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "Vanta learning"); t.setDaemon(true); return t; });
    private static String server = null; private static String key; private static Way tried; private static BlockPos at; private static int wait, tick; private static boolean dirty; static int learned;

    static String key(String dim, BlockPos b, Unstick.Cause c) { return dim + "|" + (b.getX() >> 3) + "|" + (b.getY() >> 3) + "|" + (b.getZ() >> 3) + "|" + c; }
    private static int[] of(String k) { int[] a = mine.get(k), b = others.get(k); int n = Way.values().length * 2; int[] r = new int[n]; for (int i = 0; i < n; i++) r[i] = (a == null ? 0 : a[i]) + (b == null ? 0 : b[i]); return r; }
    /** The ways that fit, with what worked here before in front and what never did at the end. */
    static List<Way> order(String k, List<Way> usual) {
        int[] v = of(k); Map<Way, Integer> s = new EnumMap<>(Way.class); for (Way w : usual) { int ok = v[w.ordinal() * 2], no = v[w.ordinal() * 2 + 1]; s.put(w, ok > 0 && ok * 2 >= no ? 10 + ok : no >= 2 && ok == 0 ? -no : 0); }
        List<Way> l = new ArrayList<>(new LinkedHashSet<>(usual)); l.sort(Comparator.comparingInt(w -> -s.get(w))); return l;
    }
    static Way pick(LocalPlayer p, Unstick.Cause c, List<Way> usual, int n) {
        BlockPos b = p.blockPosition(); if (tried != null && at != null && near(b, at)) note(false); // the last one didn't help
        key = key(p.level().dimension().location().toString(), b, c); List<Way> l = order(key, usual); tried = l.get((n - 1) % l.size()); at = b.immutable(); wait = 900;
        if (of(key)[tried.ordinal() * 2] > 0 && n == 1) RunLog.add("I know this spot: " + word(tried) + " helped here before"); return tried;
    }
    private static boolean near(BlockPos a, BlockPos b) { return a.distSqr(b) < 64; }
    private static void note(boolean ok) { if (key == null || tried == null) return; int[] v = mine.computeIfAbsent(key, k -> new int[Way.values().length * 2]); int i = tried.ordinal() * 2 + (ok ? 0 : 1); v[i] = Math.min(99, v[i] + 1); if (ok) learned++; dirty = true; tried = null; }
    static void tick(LocalPlayer p) {
        String s = Fighter.HOME_ON.get(); if (!s.equals(server)) { server = s; mine.clear(); others = Map.of(); load(); }
        if (tried != null) { if (!near(p.blockPosition(), at) && !Unstick.busy()) note(true); else if (--wait <= 0) note(false); }
        if (++tick % 6000 == 0) load(); if (tick % 600 == 0 && dirty) { dirty = false; save(); }
    }
    static String word(Way w) { return switch (w) { case RESTART -> "planning again"; case SHAKE -> "shaking loose"; case ELSEWHERE -> "trying from another side"; case AROUND -> "going around that block"; case IGNORE -> "leaving dropped items alone"; case BACK -> "stepping back a bit"; }; }
    /** For the menu: what's known, the most useful first */
    static int spots() { Set<String> s = new HashSet<>(mine.keySet()); s.addAll(others.keySet()); return s.size(); }

    static String write(Map<String, int[]> m) { StringBuilder b = new StringBuilder("1\n"); m.forEach((k, v) -> { b.append(k); for (int x : v) b.append(' ').append(x); b.append('\n'); }); return b.toString(); }
    static Map<String, int[]> parse(List<String> l) {
        Map<String, int[]> m = new HashMap<>(); if (l.isEmpty() || !l.get(0).equals("1")) return m; int n = Way.values().length * 2;
        for (String s : l) { String[] a = s.split(" "); if (a.length != n + 1 || a[0].split("\\|").length != 5 || m.size() > 5000) continue; try { int[] v = new int[n]; for (int i = 0; i < n; i++) v[i] = Math.max(0, Math.min(99, Integer.parseInt(a[i + 1]))); m.put(a[0], v); } catch (NumberFormatException e) { /* skip that line */ } } return m;
    }
    private static String end() { return "-" + Integer.toHexString(server.hashCode()) + ".learned"; }
    private static String me() { return Minecraft.getInstance().getUser().getName().replaceAll("[^A-Za-z0-9_]", ""); }
    private static void save() { String t = write(mine); Path f = Team.DIR.resolve(me() + end()); DISK.execute(() -> { try { RunLog.replace(f, List.of(t.split("\n"))); } catch (IOException e) { /* next time */ } }); }
    private static void load() {
        String end = end(), me = me(); boolean first = mine.isEmpty(); DISK.execute(() -> {
            Map<String, int[]> all = new HashMap<>(), own = new HashMap<>(); if (!Files.isDirectory(Team.DIR)) return; try (var s = Files.list(Team.DIR)) { for (Path f : (Iterable<Path>) s::iterator) { String n = f.getFileName().toString(); if (!n.endsWith(end)) continue; try { if (Files.size(f) > 2_000_000) continue; Map<String, int[]> m = parse(Files.readAllLines(f)); if (n.equals(me + end)) own.putAll(m); else m.forEach((k, v) -> all.merge(k, v, (a, b) -> { int[] r = new int[a.length]; for (int i = 0; i < r.length; i++) r[i] = a[i] + b[i]; return r; })); } catch (IOException | RuntimeException e) { /* only this file */ } } } catch (IOException e) { return; }
            others = all; if (first) Minecraft.getInstance().execute(() -> { if (end.equals(end())) own.forEach(mine::putIfAbsent); });
        });
    }
}
