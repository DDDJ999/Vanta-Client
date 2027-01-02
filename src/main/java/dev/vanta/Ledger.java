package dev.vanta;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

/** Keeps track of what's in the chests over time: what piles up, what runs low and when it will be gone. */
final class Ledger {
    private record Shot(long time, Map<Item, Integer> has) {}
    private static final Deque<Shot> shots = new ArrayDeque<>(); private static String of = ""; static long EVERY = 15 * 60_000, LEAST = 10 * 60_000; private static final long KEEP = 48 * 3_600_000L;
    private static Path file() { return Report.folder().resolve("overview-" + Where.key() + ".txt"); }
    private static void load() {
        String k = Where.key(); if (k.equals(of)) return; of = k; shots.clear(); long t = System.currentTimeMillis();
        try { if (Files.exists(file())) for (String l : Files.readAllLines(file())) { String[] a = l.split(" "); long at = Long.parseLong(a[0]); if (t - at > KEEP) continue; Map<Item, Integer> m = new HashMap<>(); for (int i = 1; i < a.length; i++) { int e = a[i].lastIndexOf('='); ResourceLocation r = ResourceLocation.tryParse(a[i].substring(0, e)); if (r != null && BuiltInRegistries.ITEM.containsKey(r)) m.put(BuiltInRegistries.ITEM.get(r), Integer.parseInt(a[i].substring(e + 1))); } shots.add(new Shot(at, m)); } } catch (IOException | RuntimeException e) { shots.clear(); }
    }
    static void newWorld() { of = ""; shots.clear(); }
    /** For the test */
    static void add(long time, Map<Item, Integer> m) { load(); shots.addLast(new Shot(time, m)); }
    static void tick(LocalPlayer p) {
        if (p.tickCount % 600 != 77 || !Home.set()) return; load(); long t = System.currentTimeMillis(); if (!shots.isEmpty() && t - shots.peekLast().time < EVERY) return; Map<Item, Integer> m = Where.all(); if (m.isEmpty()) return;
        shots.addLast(new Shot(t, m)); while (shots.size() > 200 || t - shots.peekFirst().time > KEEP) shots.pollFirst(); List<String> l = new ArrayList<>();
        for (Shot s : shots) { StringBuilder b = new StringBuilder().append(s.time); s.has.entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(600).forEach(e -> b.append(' ').append(BuiltInRegistries.ITEM.getKey(e.getKey())).append('=').append(e.getValue())); l.add(b.toString()); }
        Path f = file(); RunLog.OUT.execute(() -> { try { Files.createDirectories(f.getParent()); Files.write(f, l); } catch (IOException e) { /* only the overview */ } });
    }
    /** Change since then, and how long ago that was. hours is 0 when there's nothing to compare with yet. */
    record Move(Item item, int now, int change, double left) {}
    record View(List<Move> down, List<Move> up, List<Map.Entry<Item, Integer>> big, int kinds, long items, double hours) {}
    static View view() {
        load(); long t = System.currentTimeMillis(); Map<Item, Integer> m = Where.all(); Shot old = null; for (Shot s : shots) { if (t - s.time < LEAST) break; if (old == null || t - s.time > 24 * 3_600_000L) old = s; } double h = old == null ? 0 : (t - old.time) / 3_600_000.0;
        List<Move> down = new ArrayList<>(), up = new ArrayList<>(); if (old != null) { Set<Item> all = new HashSet<>(m.keySet()); all.addAll(old.has.keySet()); for (Item i : all) { int a = old.has.getOrDefault(i, 0), b = m.getOrDefault(i, 0), d = b - a; if (d < 0) down.add(new Move(i, b, d, b / (-d / h))); else if (d > 0) up.add(new Move(i, b, d, -1)); } }
        down.sort(Comparator.comparingDouble(Move::left)); up.sort(Comparator.comparingDouble(x -> -(double) x.change / new ItemStack(x.item).getMaxStackSize()));
        List<Map.Entry<Item, Integer>> big = m.entrySet().stream().map(e -> Map.entry(e.getKey(), (e.getValue() + new ItemStack(e.getKey()).getMaxStackSize() - 1) / new ItemStack(e.getKey()).getMaxStackSize())).sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(40).toList();
        return new View(down, up, big, m.size(), m.values().stream().mapToLong(i -> i).sum(), h);
    }
    static String span(double h) { return h < 1 ? Math.max(1, Math.round(h * 60)) + "m" : h < 48 ? Math.round(h) + "h" : Math.round(h / 24) + "d"; }
    static String tell() {
        View v = view(); if (v.kinds == 0) return "I haven't looked into your chests yet. Say sort the chests, or send me home once."; int f = Mega.full(); String s = v.items + " items of " + v.kinds + " kinds" + (f < 0 ? "" : ", chests " + f + "% full") + ".";
        if (v.hours == 0) return s + " I'm only just starting to keep track, so ask again later for what goes up and down."; List<String> low = v.down.stream().filter(x -> x.left < 48).limit(3).map(x -> Craft.name(x.item) + (x.now == 0 ? " (gone)" : " (" + x.now + ", gone in " + span(x.left) + ")")).toList(), up = v.up.stream().limit(3).map(x -> Craft.name(x.item) + " +" + x.change).toList();
        return s + (low.isEmpty() ? " Nothing is running out." : " Running low: " + String.join(", ", low) + ".") + (up.isEmpty() ? "" : " More in the last " + span(v.hours) + ": " + String.join(", ", up) + ".");
    }
}
