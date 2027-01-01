package dev.vanta;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

/** One job board for all games on this PC that share a home: big orders are split up, everyone takes what suits them, and nothing is done twice. */
final class Colony {
    /** after: jobs that have to be done first. by: who has it, empty when nobody does. */
    record Job(String id, Item item, int n, String from, Home.Spot home, List<String> after, String by, long beat) {}
    static final String WHY = "a job for the colony"; private static final long DEAD = 180_000;
    private static final ExecutorService DISK = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "Vanta colony"); t.setDaemon(true); return t; });
    private static volatile List<Job> board = List.of(); private static volatile Job mine; private static volatile boolean claiming, reading; private static int tick, had; private static boolean ordered; private static final Map<String, Long> cant = new HashMap<>(); private static int count; static volatile String said = ""; private static volatile String lost = ""; static int done;
    static boolean on() { return Fighter.COLONY.get() && Fighter.TEAM.get(); }
    static List<Job> board() { return board; } static Job mine() { return mine; }
    private static String me() { return Minecraft.getInstance().getUser().getName().replaceAll("[^A-Za-z0-9_]", ""); }
    private static Path dir() { return Team.DIR.resolve("colony-" + Integer.toHexString(Fighter.HOME_ON.get().hashCode())); }

    static String write(Job j) { return String.join("\n", "1", BuiltInRegistries.ITEM.getKey(j.item).toString(), "" + j.n, j.from, j.home.write(), String.join(" ", j.after)); }
    static Job parse(String id, String text, String by, long beat) {
        try { String[] a = text.split("\n", -1); if (a.length < 6 || !a[0].equals("1")) return null; ResourceLocation r = ResourceLocation.tryParse(a[1]); Home.Spot h = Home.Spot.read(a[4]); int n = Integer.parseInt(a[2]); if (r == null || !BuiltInRegistries.ITEM.containsKey(r) || h == null || n < 1 || n > Talk.MOST || !a[3].matches("[A-Za-z0-9_]{1,16}")) return null; return new Job(id, BuiltInRegistries.ITEM.get(r), n, a[3], h, a[5].isBlank() ? List.of() : List.of(a[5].trim().split(" ")), by, beat); } catch (RuntimeException e) { return null; }
    }
    /** Reads the board. A job is a file: name.job when it's free, name.job.by-Somebody when it's taken. */
    static List<Job> read(Path d) throws IOException {
        List<Job> l = new ArrayList<>(); if (!Files.isDirectory(d)) return l; long now = System.currentTimeMillis();
        try (var s = Files.list(d)) { for (Path f : (Iterable<Path>) s.filter(f -> f.getFileName().toString().contains(".job")).sorted().limit(5000)::iterator) try {
            String n = f.getFileName().toString(); int i = n.indexOf(".job"); if (i < 1 || !n.substring(0, i).matches("[A-Za-z0-9-]{1,60}") || Files.size(f) > 20_000) continue; String id = n.substring(0, i), by = n.length() == i + 4 ? "" : n.startsWith(".by-", i + 4) ? n.substring(i + 8) : null; if (by == null) continue; long at = Files.getLastModifiedTime(f).toMillis();
            if (now - at > (by.isEmpty() ? 86_400_000L : 0) && by.isEmpty()) { Files.deleteIfExists(f); continue; } // a day old: nobody wants it any more
            if (!by.isEmpty() && now - at > DEAD) { try { Files.move(f, d.resolve(id + ".job")); Files.setLastModifiedTime(d.resolve(id + ".job"), java.nio.file.attribute.FileTime.fromMillis(now)); } catch (IOException e) { /* another one was faster */ } continue; } // whoever had it is gone
            Job j = parse(id, Files.readString(f), by, at); if (j != null && !j.after.contains(id)) l.add(j);
        } catch (IOException e) { /* just being taken */ } }
        l.sort(Comparator.comparing(Job::id)); return l;
    }
    /** Takes it, or gives false when somebody else was faster: moving a file works only once. */
    static boolean claim(Path d, String id, String who) { Path t = d.resolve(id + ".job.by-" + who); try { Files.move(d.resolve(id + ".job"), t); Files.setLastModifiedTime(t, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())); return true; } catch (IOException e) { return false; } }
    private static void put(Path d, Job j) throws IOException { Files.createDirectories(d); Path t = d.resolve(j.id + ".new"); Files.writeString(t, write(j)); Files.move(t, d.resolve(j.id + ".job")); }

    /** Puts an order on the board. What has to be gathered for it becomes jobs of its own, big ones in two halves. */
    static String post(Item i, int n) {
        var p = Minecraft.getInstance().player; Home.Spot h = Home.spot(); if (p == null || !on()) return "Switch Colony mode on first, on the Team page."; if (h == null || Home.chests().isEmpty()) return "Set home and add a chest first."; if (!Craft.ready()) return "I'm still reading this pack's recipes. Ask again in a moment.";
        n = Math.min(n, Talk.MOST); Craft.Plan pl = Craft.preview(p, i, n); long t = System.currentTimeMillis(); List<Job> l = new ArrayList<>(); List<String> first = new ArrayList<>(); String no = null; int parts = Math.max(1, Math.min(4, Team.mates.size() + 1));
        for (var e : pl.lack.entrySet()) { if (!Craft.canGet(e.getKey()) && !(e.getKey() == i && Stock.prey(i) != null)) { no = e.getValue() + " " + Craft.name(e.getKey()); break; } if (e.getKey() == i) continue; int left = Math.min(e.getValue(), Talk.MOST), k = left >= 32 ? parts : 1; for (int q = 0; q < k; q++) { int m = left / k + (q < left % k ? 1 : 0); if (m < 1) continue; String id = t + "-" + String.format("%03d", count++ % 1000) + "-" + me(); l.add(new Job(id, e.getKey(), m, me(), h, List.of(), "", t)); first.add(id); } }
        if (no != null) return "I can't get " + no + " for that by myself."; int k = pl.lack.containsKey(i) && n >= 32 ? parts : 1; for (int q = 0; q < k; q++) { int m = n / k + (q < n % k ? 1 : 0); if (m > 0) l.add(new Job(t + "-" + String.format("%03d", count++ % 1000) + "-" + me(), i, m, me(), h, List.copyOf(first), "", t)); }
        Path d = dir(); DISK.execute(() -> { for (Job j : l) try { put(d, j); } catch (IOException e) { said = "Couldn't write to the board: " + e.getMessage(); } reading = false; }); tick = 38; return "On the board: " + n + " " + Craft.name(i) + (l.size() > 1 ? ", split into " + l.size() + " jobs." : ".");
    }
    static void remove(Job j) { Path d = dir(); DISK.execute(() -> { try { Files.deleteIfExists(d.resolve(j.id + ".job")); } catch (IOException e) { /* gone already */ } }); }
    static void tick(LocalPlayer p) {
        if (!on() || Home.foreign()) { if (mine != null) drop(); board = List.of(); return; } if (++tick % 40 != 0) return; Path d = dir(); Job m = mine; String who = me();
        if (!reading) { reading = true; DISK.execute(() -> { try { if (m != null) try { Files.setLastModifiedTime(d.resolve(m.id + ".job.by-" + who), java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())); } catch (NoSuchFileException e) { lost = m.id; /* removed by hand, or somebody else has it now */ } catch (IOException e) { /* a slow disk */ } board = List.copyOf(read(d)); } catch (IOException | RuntimeException e) { /* next time */ } finally { reading = false; } }); }
    }
    /** Can it do this at all, and how well? Less is better, below 0 is no. */
    private static int suits(LocalPlayer p, Job j) {
        if (!j.by.isEmpty() || !j.home.dim().equals(Home.spot().dim()) || j.home.pos().distSqr(Home.spot().pos()) > 48 * 48 || cant.getOrDefault(j.id, 0L) > System.currentTimeMillis()) return -1; for (String a : j.after) if (board.stream().anyMatch(x -> x.id.equals(a))) return -1; // not its turn yet
        if (!Craft.makes(j.item) && !Craft.canGet(j.item) && Stock.prey(j.item) == null) return -1; var l = Craft.from(j.item); return l.isEmpty() || !Gear.mineable(p, l).isEmpty() ? 1 : 5;
    }
    /** At home. 0 = nothing to do, 1 = busy, 2 = an order is in */
    static int home(LocalPlayer p) {
        if (!on() || !Craft.ready() || !Craft.orders.isEmpty()) return 0; Job m = mine;
        if (m != null && m.id.equals(lost)) { mine = null; ordered = false; lost = ""; RunLog.add("Somebody else has that job now, so I'm leaving it"); return 0; }
        if (m != null) {
            if (!ordered) { if (!Craft.seen(p)) return Stock.look(p) ? 1 : 0; ordered = true; had = Craft.stock(m.item) + p.getInventory().countItem(m.item); Craft.again(); Craft.result = ""; Craft.need(m.item, m.n, WHY); Fighter.say("Taking a job from the board: " + m.n + " " + Craft.name(m.item) + (m.from.equals(me()) ? "." : ", for " + m.from + ".")); return 2; }
            // back from it
            mine = null; ordered = false; Path d = dir(); String who = me(); int got = Craft.stock(m.item) + p.getInventory().countItem(m.item) - had; boolean ok = got >= m.n || Craft.result.startsWith("Made "); if (!ok && got > 0) { Job rest = new Job(m.id, m.item, m.n - got, m.from, m.home, m.after, "", System.currentTimeMillis()); cant.put(m.id, System.currentTimeMillis() + 1_800_000); DISK.execute(() -> { try { Path f = d.resolve(m.id + ".job.by-" + who); if (Files.exists(f)) { Files.writeString(f, write(rest)); Files.move(f, d.resolve(m.id + ".job")); } } catch (IOException e) { /* it goes back by itself */ } }); RunLog.add("Did part of a job: " + got + " of " + m.n + " " + Craft.name(m.item) + ", the rest is back on the board"); return 0; } if (ok) { done++; DISK.execute(() -> { try { Files.deleteIfExists(d.resolve(m.id + ".job.by-" + who)); } catch (IOException e) { /* it goes back on the board by itself */ } }); board = board.stream().filter(x -> !x.id.equals(m.id)).toList(); RunLog.add("Job done: " + m.n + " " + Craft.name(m.item)); }
            else { cant.put(m.id, System.currentTimeMillis() + 1_800_000); DISK.execute(() -> { try { Files.move(d.resolve(m.id + ".job.by-" + who), d.resolve(m.id + ".job")); } catch (IOException e) { /* gone */ } }); RunLog.add("Couldn't do the job " + m.n + " " + Craft.name(m.item) + ", so it's back on the board: " + Craft.result); }
            return 0;
        }
        if (claiming) return 1; Job best = null; int v = 99; for (Job j : board) { int s = suits(p, j); if (s >= 0 && s < v) { v = s; best = j; } } if (best == null) return 0;
        Job b = best; claiming = true; Path d = dir(); String who = me(); DISK.execute(() -> { try { if (claim(d, b.id, who)) { ordered = false; mine = b; } } finally { claiming = false; } }); board = board.stream().filter(x -> !x.id.equals(b.id)).toList(); return 1;
    }
    private static void drop() { Job m = mine; mine = null; ordered = false; if (m == null) return; Path d = dir(); String who = me(); DISK.execute(() -> { try { Files.move(d.resolve(m.id + ".job.by-" + who), d.resolve(m.id + ".job")); } catch (IOException e) { /* gone */ } }); }
    /** Stopped or disconnected: somebody else may have it */
    static void left() { drop(); board = List.of(); cant.clear(); }
    static void stopped() { if (mine != null) drop(); }
    static String status() { if (!on()) return "Colony mode is off."; if (board.isEmpty()) return "The board is empty."; StringJoiner j = new StringJoiner(", "); board.stream().limit(5).forEach(x -> j.add(x.n + " " + Craft.name(x.item) + (x.by.isEmpty() ? "" : " (" + x.by + ")"))); return board.size() + (board.size() == 1 ? " job: " : " jobs: ") + j + "."; }
}
