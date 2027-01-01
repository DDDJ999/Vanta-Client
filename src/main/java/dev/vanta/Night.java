package dev.vanta;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

/** What happened while nobody was at the keyboard. */
final class Night {
    static final class Tale { long from, worked; int deaths, escapes, trips; final Map<Item, Integer> got = new LinkedHashMap<>(), made = new LinkedHashMap<>(); final Set<String> needs = new LinkedHashSet<>(), died = new LinkedHashSet<>(); boolean empty() { return worked < 60 && got.isEmpty() && made.isEmpty() && deaths == 0; } }
    static Tale now = new Tale(); private static long input = System.currentTimeMillis(), saved; private static int tick, trips, escapes; private static boolean dirty; static long AWAY = 20 * 60_000L;
    private static Path file() { return Report.folder().resolve("night-" + Minecraft.getInstance().getUser().getName().replaceAll("[^A-Za-z0-9_]", "") + ".json"); }
    /** A key or the mouse */
    static void touched() {
        long t = System.currentTimeMillis(), gone = t - input; input = t; long[] b = base; base = new long[]{now.worked, sum(), now.deaths, now.needs.size()}; if (gone < AWAY || b == null) return; var p = Minecraft.getInstance().player; if (p == null || now.worked - b[0] < 60 && sum() == b[1] && now.deaths == b[2]) return;
        Ideas.ask(p, "report", "Welcome back! While you were gone: " + line(b) + ".", "[Show me]");
    }
    /** How much there was the last time a key was touched: the greeting is only about what came after that */
    private static long[] base; private static long sum() { return now.got.values().stream().mapToLong(i -> i).sum(); }
    static String line() { return line(new long[4]); }
    private static String line(long[] b) { StringJoiner j = new StringJoiner(", "); j.add("I worked " + time(Math.max(0, now.worked - b[0]))); long n = sum() - b[1], d = now.deaths - b[2], w = now.needs.size() - b[3]; if (n > 0) j.add("brought home " + n + " items"); if (d > 0) j.add("died " + (d == 1 ? "once" : d + " times")); if (w > 0) j.add((w == 1 ? "one thing needs" : w + " things need") + " you"); return j.toString(); }
    static String time(long s) { return s >= 3600 ? s / 3600 + "h " + s / 60 % 60 + "m" : Math.max(1, s / 60) + "m"; }
    static List<Map.Entry<Item, Integer>> best(Map<Item, Integer> m, int n) { return m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(n).toList(); }
    static void got(Item i, int n) { if (n > 0) { now.got.merge(i, n, Integer::sum); dirty = true; } }
    static void made(Item i, int n) { if (n > 0) { now.made.merge(i, n, Integer::sum); dirty = true; } }
    /** Reads along with the log for what matters */
    static void heard(String s) {
        if (s.startsWith("I died at")) { now.deaths++; if (now.died.size() < 5) now.died.add(s.replaceFirst(" and marked it.*", "")); dirty = true; return; }
        if (s.startsWith("----") || s.startsWith("Report written") || s.startsWith("Gave up on ")) return; // the same thing once more
        boolean need = s.contains("by myself") || s.contains("bucket in a chest at home") || s.contains("chests are full") || s.contains("have no room") || s.startsWith("I'm home with no") || s.contains("still stuck") || s.startsWith("I've been out ") || s.contains("trash can doesn't open");
        if (need && now.needs.size() < 12) { now.needs.add(s.length() > 160 ? s.substring(0, 157) + "..." : s); dirty = true; }
    }
    static void tick(LocalPlayer p) {
        if (Shift.on && ++tick % 20 == 0) { now.worked++; if (now.from == 0) now.from = System.currentTimeMillis(); if (Shift.trips > trips) now.trips += Shift.trips - trips; if (Shift.escapes > escapes) now.escapes += Shift.escapes - escapes; trips = Shift.trips; escapes = Shift.escapes; dirty = true; }
        if (dirty && System.currentTimeMillis() - saved > 60_000) save();
    }
    static void clear() { now = new Tale(); base = null; save(); }
    static void open() { Fighter.openMenu("report"); }
    static String write(Tale t) { JsonObject o = new JsonObject(), g = new JsonObject(), m = new JsonObject(); o.addProperty("version", 1); o.addProperty("from", t.from); o.addProperty("worked", t.worked); o.addProperty("deaths", t.deaths); o.addProperty("escapes", t.escapes); o.addProperty("trips", t.trips); t.got.forEach((i, n) -> g.addProperty(BuiltInRegistries.ITEM.getKey(i).toString(), n)); t.made.forEach((i, n) -> m.addProperty(BuiltInRegistries.ITEM.getKey(i).toString(), n)); o.add("got", g); o.add("made", m); JsonArray a = new JsonArray(), b = new JsonArray(); t.needs.forEach(a::add); t.died.forEach(b::add); o.add("needs", a); o.add("died", b); return o.toString(); }
    static Tale parse(String s) {
        Tale t = new Tale(); try { JsonObject o = JsonParser.parseString(s).getAsJsonObject(); if (o.get("version").getAsInt() != 1) return t; Tale x = new Tale(); x.from = o.get("from").getAsLong(); x.worked = o.get("worked").getAsLong(); x.deaths = o.get("deaths").getAsInt(); x.escapes = o.get("escapes").getAsInt(); x.trips = o.get("trips").getAsInt();
            for (String k : List.of("got", "made")) for (var e : o.getAsJsonObject(k).entrySet()) { ResourceLocation r = ResourceLocation.tryParse(e.getKey()); if (r != null && BuiltInRegistries.ITEM.containsKey(r)) (k.equals("got") ? x.got : x.made).put(BuiltInRegistries.ITEM.get(r), e.getValue().getAsInt()); } o.getAsJsonArray("needs").forEach(e -> x.needs.add(e.getAsString())); o.getAsJsonArray("died").forEach(e -> x.died.add(e.getAsString())); return x;
        } catch (RuntimeException e) { return t; }
    }
    private static void save() { dirty = false; saved = System.currentTimeMillis(); String s = write(now); Path f = file(); RunLog.OUT.execute(() -> { try { RunLog.replace(f, List.of(s)); } catch (java.io.IOException e) { RunLog.trouble("the night report", e); } }); }
    static void left() { if (dirty) save(); trips = escapes = 0; }
    static void joined() { if (!now.empty()) return; Path f = file(); RunLog.OUT.execute(() -> { try { if (!Files.exists(f) || Files.size(f) > 500_000) return; Tale t = parse(Files.readString(f)); Minecraft.getInstance().execute(() -> { if (now.empty()) now = t; }); } catch (java.io.IOException e) { /* a fresh one then */ } }); }
}
