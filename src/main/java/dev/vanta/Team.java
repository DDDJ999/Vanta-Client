package dev.vanta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

/**
 * Two games on one PC working together. Each writes where it is and what it does into a small folder in the user's own folder,
 * and reads what the others wrote. Nothing leaves the computer, and it only counts players who are on the same server right now.
 */
final class Team {
    record Mate(String name, String version, long time, String dim, BlockPos pos, String doing, boolean mining, boolean looting, BlockPos target, List<Home.Spot> bad) {
        double from(LocalPlayer p) { return !dim.equals(p.level().dimension().location().toString()) ? 1e9 : Math.hypot(pos.getX() - p.getX(), pos.getZ() - p.getZ()); }
    }
    static final Path DIR = Path.of(System.getProperty("vanta.team", System.getProperty("user.home", ".")), ".vanta", "team");
    private static volatile List<Mate> read = List.of(); static List<Mate> mates = List.of();
    /** An order from another game: who, when, and what */
    private record Order(String from, long time, int nr, String text) {}
    private static final BlockingQueue<Order> orders = new LinkedBlockingQueue<>(200);
    /** Goes up on leaving, so that what's still being read then doesn't count any more */
    private static volatile int visit; private static final java.util.concurrent.atomic.AtomicBoolean beating = new java.util.concurrent.atomic.AtomicBoolean(); private static volatile Runnable beat; private static final java.util.concurrent.atomic.AtomicInteger sent = new java.util.concurrent.atomic.AtomicInteger();
    private static final long FRESH = 15_000, SKEW = 3_000;
    private static boolean fresh(long time) { long age = System.currentTimeMillis() - time; return age > -SKEW && age < FRESH; }
    private static final ExecutorService DISK = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "Vanta team"); t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); return t; });
    /** For the developer test: count everyone, not only players on this server */
    static boolean anyone;
    /** When each one was last mentioned in the log: a busy game that skips a beat isn't news. */
    private static final Map<String, Long> met = new HashMap<>();

    private static String me() { return Minecraft.getInstance().getUser().getName(); }
    private static String safe(String n) { return n.replaceAll("[^A-Za-z0-9_]", ""); }

    private static boolean in;
    static void tick(LocalPlayer p) {
        if (!Fighter.TEAM.get()) { if (in) left(); return; }
        in = true;
        if (p.tickCount % 10 != 4) return;
        // write
        BlockPos t = Dig.digging() != null ? Dig.digging() : Shift.loot ? Loot.target() : null;
        StringBuilder b = new StringBuilder();
        for (String[] s : new String[][]{{"name", me()}, {"version", Vanta.version()}, {"time", "" + System.currentTimeMillis()}, {"dim", p.level().dimension().location().toString()}, {"pos", xyz(p.blockPosition())},
            {"doing", Shift.on || Shift.busy() ? Shift.describe() : BaritoneLink.working() ? "Baritone" : "playing"}, {"mining", "" + (Shift.on && !Shift.loot && Shift.state == Shift.State.WORK)}, {"looting", "" + (Shift.on && Shift.loot && !Shift.hunt && Shift.state == Shift.State.WORK)}, {"target", t == null ? "" : xyz(t)}})
            b.append(s[0]).append('=').append(s[1].replace('\n', ' ')).append('\n');
        for (Home.Spot s : Trouble.spots()) b.append("bad=").append(s.write()).append('\n');
        String text = b.toString(), who = safe(me());
        int v = visit; beat = () -> { if (v == visit) try { disk(text, who, v); } catch (IOException | RuntimeException e) { /* next time */ } };
        if (beating.compareAndSet(false, true)) DISK.execute(() -> { beating.set(false); Runnable r = beat; if (r != null) r.run(); }); // on a slow disk only the newest one counts, and orders never have to wait for more than one
        // use what was read
        var c = p.connection; List<Mate> l = new ArrayList<>();
        for (Mate m : read) if (fresh(m.time) && l.stream().noneMatch(o -> o.name.equals(m.name)) && (anyone || c.getPlayerInfo(m.name) != null)) l.add(m);
        if (l.size() > mates.size()) for (Mate m : l) if (mates.stream().noneMatch(x -> x.name.equals(m.name)) && System.currentTimeMillis() - met.getOrDefault(m.name, 0L) > 3_600_000) { met.put(m.name, System.currentTimeMillis()); RunLog.add("Working together with " + m.name + ", Vanta " + m.version); }
        mates = l;
        for (Mate m : l) for (Home.Spot s : m.bad) Trouble.hear(s); // what hurt one shouldn't hurt the other
        List<Order> todo = new ArrayList<>(rest); rest.clear(); orders.drainTo(todo); if (todo.isEmpty()) return; todo.sort(Comparator.comparingLong(Order::time).thenComparingInt(Order::nr));
        int from = 0; for (int i = 0; i < todo.size(); i++) if (todo.get(i).text.trim().equals("stop") && ok(l, todo.get(i))) from = i; // whatever came before a stop doesn't matter any more
        String last = ""; int n = 0; for (int i = from; i < todo.size(); i++) { Order x = todo.get(i); if (n >= 20) { if (rest.size() < 1000) rest.add(x); continue; } if (!ok(l, x) || (x.from + x.text).equals(last) && !x.text.startsWith("say")) continue; last = x.from + x.text; n++; obey(p, new String[]{x.from, x.text}); }
    }
    /** What didn't fit into this turn */
    private static final List<Order> rest = new ArrayList<>();
    private static boolean ok(List<Mate> l, Order x) { return fresh(x.time) && l.stream().anyMatch(m -> m.name.equals(x.from)); }
    private static String xyz(BlockPos b) { return b.getX() + " " + b.getY() + " " + b.getZ(); }
    private static BlockPos xyz(String s) { try { String[] a = s.trim().split(" "); return new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])); } catch (RuntimeException e) { return null; } }

    private static void disk(String text, String who, int v) throws IOException {
        Files.createDirectories(DIR);
        put(DIR.resolve(who + ".txt"), text);
        List<Mate> l = new ArrayList<>(); int swept = 0, seen = 0; long now = System.currentTimeMillis();
        try (var s = Files.list(DIR)) {
            for (Path f : (Iterable<Path>) s::iterator) {
                if (++seen > 5000) break; String n = f.getFileName().toString(); if (!n.endsWith(".new") && !n.endsWith(".txt") && !n.endsWith(".order")) continue;
                try { var a = Files.readAttributes(f, java.nio.file.attribute.BasicFileAttributes.class); long at = a.lastModifiedTime().toMillis(); if (!a.isRegularFile()) continue;
                if (now - at > 600_000 || at - now > 600_000) { if (swept++ < 300 && !n.equals(who + ".txt")) Files.deleteIfExists(f); continue; } // left behind by a game that's long gone
                if (n.endsWith(".new") || a.size() > 100_000) continue;
                if (n.endsWith(".txt") && !n.equals(who + ".txt") && now - at < 60_000 && l.size() < 40) { Mate m = parse(Files.readString(f, StandardCharsets.UTF_8)); if (m != null) l.add(m); }
                else if (n.startsWith(who + "-from-") && n.endsWith(".order")) { if (orders.remainingCapacity() == 0) continue; // the next look takes it
                    String x = Files.readString(f, StandardCharsets.UTF_8), by = n.substring((who + "-from-").length(), n.length() - 6); Files.delete(f); int cut = by.indexOf('-'); long time = at; int nr = 0; if (cut > 0) try { int c2 = by.lastIndexOf('-'); time = Long.parseLong(by.substring(cut + 1, c2)); nr = Integer.parseInt(by.substring(c2 + 1)); } catch (RuntimeException e) { continue; }
                    if (cut > 0) by = by.substring(0, cut); if (v == visit && fresh(time)) orders.offer(new Order(by, time, nr, x)); }
                } catch (IOException e) { /* only this file: the other game was just writing it */ }
            }
        }
        if (v == visit) read = List.copyOf(l);
    }
    private static void put(Path f, String text) throws IOException { Path t = f.resolveSibling(f.getFileName() + ".new"); Files.writeString(t, text, StandardCharsets.UTF_8); try { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (IOException e) { Files.writeString(f, text, StandardCharsets.UTF_8); Files.deleteIfExists(t); } }
    static Mate parse(String s) {
        if (s == null) return null;
        Map<String, String> m = new HashMap<>(); List<Home.Spot> bad = new ArrayList<>();
        for (String x : s.split("\\R")) { int i = x.indexOf('='); if (i < 1) continue; if (x.startsWith("bad=")) { Home.Spot q = Home.Spot.read(x.substring(4)); if (q != null && bad.size() < 40) bad.add(q); } else m.put(x.substring(0, i), x.substring(i + 1)); }
        try { BlockPos at = xyz(m.getOrDefault("pos", "")); if (at == null || m.get("name") == null || m.get("dim") == null) return null;
            return new Mate(m.get("name"), m.getOrDefault("version", "?"), Long.parseLong(m.getOrDefault("time", "0")), m.get("dim"), at, m.getOrDefault("doing", ""), m.getOrDefault("mining", "").equals("true"), m.getOrDefault("looting", "").equals("true"), xyz(m.getOrDefault("target", "")), bad);
        } catch (RuntimeException e) { return null; }
    }
    static void left() { visit++; in = false; beat = null; read = List.of(); orders.clear(); rest.clear(); mates = List.of(); String who = safe(me()); DISK.execute(() -> { try { Files.deleteIfExists(DIR.resolve(who + ".txt")); } catch (IOException e) { /* it goes stale by itself */ } }); }

    // ---------------------------------------------------------------- keeping apart

    /** One of the two gives way, always the same one, so they don't both walk off. */
    static boolean yields(String mine, String other) { return mine.compareToIgnoreCase(other) > 0; }
    /** Someone else mining too close by, when it's this one's turn to move. */
    static Mate crowding(LocalPlayer p) { for (Mate m : mates) if (m.mining && m.from(p) < Fighter.APART.get() && yields(me(), m.name)) return m; return null; }
    /** Away from the others, to a direction that keeps clear of trouble as well. */
    static BlockPos apart(LocalPlayer p, Mate m, int n) {
        double x = p.getX() - m.pos.getX(), z = p.getZ() - m.pos.getZ(), d = Math.hypot(x, z); if (d < 2) { x = 1; z = 0; d = 1; }
        double far = Fighter.APART.get() * (1.5 + 0.5 * Math.min(n, 4)); BlockPos best = null; double top = -1;
        for (double turn : new double[]{0, 0.6, -0.6, 1.2, -1.2, 1.8, -1.8}) {
            double c = Math.cos(turn), s = Math.sin(turn), a = (x * c - z * s) / d, b = (x * s + z * c) / d;
            BlockPos q = new BlockPos((int) (m.pos.getX() + a * far), p.getBlockY(), (int) (m.pos.getZ() + b * far)); Home.Spot at = new Home.Spot(p.level().dimension().location().toString(), q);
            double v = 10 - Math.abs(turn) - (Trouble.bad(at) ? 8 : 0); Home.Spot o = Shift.origin(); if (o != null && Fighter.RADIUS.get() > 0 && Math.hypot(o.pos().getX() - q.getX(), o.pos().getZ() - q.getZ()) > Fighter.RADIUS.get()) v -= 6;
            if (v > top) { top = v; best = q; }
        }
        return best;
    }
    /** A chest that's more the other one's than this one's. */
    static boolean theirs(LocalPlayer p, BlockPos b) {
        if (!Fighter.SHARE_LOOT.get()) return false;
        for (Mate m : mates) if (m.looting && m.dim.equals(p.level().dimension().location().toString())) { if (b.equals(m.target)) return true; double a = b.distSqr(m.pos), mine = b.distSqr(p.blockPosition()); if (a < mine || a == mine && yields(me(), m.name)) return true; }
        return false;
    }

    // ---------------------------------------------------------------- telling the other one what to do

    /** Every order gets a file of its own, so a quick second one never replaces the first. */
    static void send(String to, String order) {
        long time = System.currentTimeMillis(); String name = safe(to) + "-from-" + safe(me()) + "-" + time + "-" + sent.incrementAndGet() + ".order";
        DISK.execute(() -> {
            for (int i = 0; ; i++) try { Files.createDirectories(DIR); put(DIR.resolve(name), order); return; }
                catch (IOException e) { if (i == 4) { String why = to + " didn't get \"" + order.split(" ")[0] + "\": I couldn't write to the folder we share."; Minecraft.getInstance().execute(() -> { RunLog.add(why); Fighter.say(why); }); return; } try { Thread.sleep(100L * (i + 1)); } catch (InterruptedException x) { return; } }
        });
    }
    static void sendList(String to) { send(to, "list " + String.join(" ", Fighter.MINE.get())); }
    private static void obey(LocalPlayer p, String[] x) {
        String[] a = x[1].trim().split("\\s+"); RunLog.add(x[0] + " says: " + a[0]);
        switch (a[0]) {
            case "start" -> { if (!Shift.on) Shift.start(); }
            case "stop" -> Shift.stop(x[0] + " told me to stop.");
            case "home" -> Shift.comeHome();
            case "say" -> { String s = x[1].trim().substring(3).trim(); if (s.matches("(?i)(tell|ask|have|both|everyone|everybody|all of you).*")) return; Talk.from = x[0]; try { Fighter.say(x[0] + " says: " + s + ". " + Talk.hear(p, s)); } finally { Talk.from = null; } } // never passed on again
            case "list" -> { List<String> l = new ArrayList<>(); for (int i = 1; i < a.length; i++) if (net.minecraft.resources.ResourceLocation.tryParse(a[i]) != null) l.add(a[i]); Fighter.put(Fighter.MINE, l); Fighter.say("I got the block list from " + x[0] + "."); if (Shift.on && !Shift.loot) Shift.again(p); }
            default -> { }
        }
    }
}
