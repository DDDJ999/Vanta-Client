package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

/** Keeps the things the player lists in stock at home: when one runs low it goes and mines, hunts or crafts more. */
final class Stock {
    record Entry(String id, int n) { Item item() { ResourceLocation r = ResourceLocation.tryParse(id); return r == null ? Items.AIR : BuiltInRegistries.ITEM.get(r); } }
    static final String WHY = "keeping it in stock";
    private static List<Entry> list = List.of(); private static Object from;
    static List<Entry> list() {
        var raw = Fighter.STOCK_LIST.get(); if (raw != from) { from = raw; List<Entry> l = new ArrayList<>(); for (String s : raw) { int i = s.lastIndexOf('='); if (i > 0) try { Entry e = new Entry(s.substring(0, i), Integer.parseInt(s.substring(i + 1).trim())); if (e.item() != Items.AIR && e.n > 0) l.add(e); } catch (NumberFormatException x) { /* skip */ } } list = List.copyOf(l); } return list;
    }
    /** Changes one, adds it, or takes it off with 0. */
    static void set(String id, int n) { List<String> l = new ArrayList<>(); boolean had = false; for (Entry e : list()) { if (e.id.equals(id)) { had = true; if (n > 0) l.add(id + "=" + n); } else l.add(e.id + "=" + e.n); } if (!had && n > 0) l.add(id + "=" + n); Fighter.put(Fighter.STOCK_LIST, l); trouble.remove(id); }
    private static final int[] STEPS = {1, 4, 8, 16, 32, 64, 128, 192, 256, 384, 512, 640, 1024, 1536, 2048, 4096};
    static int step(int n, int d) { if (d > 0) { for (int s : STEPS) if (s > n) return s; return n; } int b = STEPS[0]; for (int s : STEPS) if (s < n) b = s; return b; }

    /** What went wrong with one, and when it may be tried again */
    private record Bad(String why, long until, int had) {} private static final Map<String, Bad> trouble = new HashMap<>(); private static String asked = ""; private static int askedHad, visit = -1, done; private static long lookAt; private static BlockPos at; private static int seen, fails; private static final Set<BlockPos> shut = new HashSet<>();
    static String trouble(String id) { Bad b = trouble.get(id); return b == null ? "" : b.why; }
    static void begin() { asked = ""; visit = -1; done = 0; lookAt = 0; at = null; shut.clear(); trouble.clear(); }
    static boolean on() { return Fighter.STOCK.get() && !list().isEmpty(); }
    /** Low: under half of what should be there. Small amounts are topped up right away. */
    static boolean low(Entry e) { int h = Craft.stock(e.item()); return e.n <= 8 ? h < e.n : h * 2 < e.n; }

    /** Looks into the chests it doesn't know yet, one after the other. True while it's at it. */
    static boolean look(LocalPlayer p) {
        if (at == null) { for (BlockPos b : Craft.boxes(p)) if (!Craft.knows(b) && !shut.contains(b)) { at = b; seen = 0; break; } if (at == null) return false; }
        Shift.note = "checking what's in stock"; int r = Storage.use(p, at); if (r < 0) { if (++fails > 2) { fails = 0; shut.add(at); at = null; } return true; } if (r == 0) { seen = 0; return true; }
        if (++seen < 5 + 2 * Lag.gap()) return true; fails = 0; Craft.look(p, at); Storage.dropUse(p); at = null; return true;
    }
    /** At home, with the bag emptied. 0 = nothing to do, 1 = busy, 2 = an order is in, so off to the crafter. always: this is all it does, so it keeps going. */
    static int home(LocalPlayer p, int trip, boolean always) {
        if (!on() || !Craft.ready() || !Craft.orders.isEmpty()) return 0; long now = System.currentTimeMillis(); if (trip != visit) { visit = trip; done = 0; }
        if (!always && done >= 2) return 0; // the day's work has to go on as well
        if (always && now - lookAt > 300_000) { lookAt = now; shut.clear(); Craft.forget(); } // somebody may have taken something out
        if (look(p)) return 1;
        if (!asked.isEmpty()) { // how did the last one go?
            String id = asked; asked = ""; Entry e = null; for (Entry x : list()) if (x.id.equals(id)) e = x;
            if (e != null && Craft.stock(e.item()) <= askedHad) { String why = Craft.result.isEmpty() ? "It didn't work out." : Craft.result; trouble.put(id, new Bad(why, now + 1_800_000, askedHad)); RunLog.add("Couldn't restock " + Craft.name(e.item()) + ", trying again in half an hour: " + why); }
        }
        for (Entry e : list()) {
            Item i = e.item(); if (!low(e)) { trouble.remove(e.id); continue; } Bad b = trouble.get(e.id); if (b != null && now < b.until) continue;
            if (Team.mates.stream().anyMatch(m -> m.doing().contains(Craft.name(i)))) continue; // the other one is on it
            int have = Craft.stock(i), n = Math.min(e.n - have, Math.max(64, e.n / 4)); asked = e.id; askedHad = have; done++;
            String s = "Down to " + have + " of " + e.n + " " + Craft.name(i) + ", so I'm getting " + n + " more."; if (always) Fighter.say(s); else RunLog.add(s); Craft.again(); Craft.need(i, n, WHY); return 2;
        }
        return 0;
    }
    /** Who drops something nobody can mine or craft. Nothing that would be the end of it. */
    static Hunt.Want prey(Item i) { if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getPath().endsWith("_wool") && i != net.minecraft.world.item.Items.WHITE_WOOL) return null; // no waiting for a green sheep: that gets dyed
       
        Hunt.Want w = Drops.ready() ? Hunt.want(BuiltInRegistries.ITEM.getKey(i).toString()) : null; if (w == null) return null;
        String[] m = Arrays.stream(w.mobs()).filter(x -> Drops.hard(x) < 1000 && Drops.health(x) <= 60 && !x.endsWith(":evoker") && !x.endsWith(":illusioner")).toArray(String[]::new); return m.length == 0 ? null : new Hunt.Want(w.item(), m);
    }
    static boolean can(Item i) { return Craft.makes(i) || Craft.canGet(i) || prey(i) != null; }
    static int lows() { int n = 0; for (Entry e : list()) if (low(e)) n++; return n; }
}
