package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

/** Remembers places that went badly, and safe places to come back to instead. */
final class Trouble {
    private static final class Place { Home.Spot at; int count; long last; boolean heard; }
    private static final List<Place> places = new ArrayList<>();
    private static final Deque<Home.Spot> crumbs = new ArrayDeque<>();
    static final int SIZE = 32;

    static void clear() { places.clear(); crumbs.clear(); }
    /** A new shift still knows for an hour where the last one got hurt, except right here: the player picked this spot. */
    static void fresh(LocalPlayer p) { crumbs.clear(); Home.Spot s = Home.Spot.of(p); places.removeIf(x -> close(x.at, s, 48)); }
    private static boolean close(Home.Spot a, Home.Spot b, double r) { return a.dim().equals(b.dim()) && a.pos().distSqr(b.pos()) <= r * r; }

    /** Returns how often this area has gone wrong in the last hour. */
    static int add(Home.Spot s, int weight) {
        long now = System.currentTimeMillis();
        places.removeIf(p -> now - p.last > 3_600_000);
        for (Place p : places) if (close(p.at, s, SIZE)) { p.count += weight; p.last = now; p.heard = false; return p.count; }
        Place p = new Place(); p.at = s; p.count = weight; p.last = now; places.add(p);
        return weight;
    }
    private static void old() { long now = System.currentTimeMillis(); if (now - swept > 5000) { swept = now; places.removeIf(p -> now - p.last > 3_600_000); } }
    private static long swept;
    static boolean bad(Home.Spot s) { old(); for (Place p : places) if (p.count >= 2 && close(p.at, s, SIZE * 1.5)) return true; return false; }
    /** Right in the middle of a bad place */
    static boolean close(Home.Spot s) { old(); for (Place p : places) if (p.count >= 2 && close(p.at, s, 20)) return true; return false; }
    private static boolean close(Home.Spot s, double r) { for (Place p : places) if (p.count >= 2 && close(p.at, s, r)) return true; return false; }
    /** This one's own bad places, for the others to hear about. */
    static List<Home.Spot> spots() { List<Home.Spot> l = new ArrayList<>(); for (Place p : places) if (p.count >= 2 && !p.heard) l.add(p.at); return l; }
    /** Somebody else got hurt there. */
    static void hear(Home.Spot s) { for (Place p : places) if (close(p.at, s, SIZE)) { p.count = Math.max(2, p.count); if (p.heard) p.last = System.currentTimeMillis(); return; } Place p = new Place(); p.at = s; p.count = 2; p.last = System.currentTimeMillis(); p.heard = true; places.add(p); }
    static int count() { int n = 0; for (Place p : places) if (p.count >= 2) n++; return n; }

    /** Drops a breadcrumb while all is well. */
    static void crumb(LocalPlayer p) {
        Home.Spot s = Home.Spot.of(p);
        if (!crumbs.isEmpty() && close(crumbs.peekLast(), s, 12)) return;
        crumbs.addLast(s);
        while (crumbs.size() > 80) crumbs.removeFirst();
    }
    /** The latest safe spot that isn't near trouble, or null. */
    static Home.Spot instead() {
        for (var i = crumbs.descendingIterator(); i.hasNext(); ) { Home.Spot s = i.next(); if (!bad(s)) return s; }
        return null;
    }
    /** Around the closest bad place instead of back the way it came, for when everything worth having is on the other side. */
    static BlockPos aside(LocalPlayer p, int blocks, boolean left) {
        Home.Spot me = Home.Spot.of(p); Place near = null;
        for (Place q : places) if (q.at.dim().equals(me.dim()) && (near == null || q.at.pos().distSqr(me.pos()) < near.at.pos().distSqr(me.pos()))) near = q;
        if (near == null) return away(p, blocks);
        double x = near.at.pos().getX() - me.pos().getX(), z = near.at.pos().getZ() - me.pos().getZ(), n = Math.max(1, Math.hypot(x, z)); x /= n; z /= n;
        double side = left ? 1 : -1, reach = blocks + 32;
        BlockPos b = p.blockPosition().offset((int) (-z * side * reach + x * blocks * 0.8), 0, (int) (x * side * reach + z * blocks * 0.8));
        Home.Spot o = Shift.origin();
        return o != null && Fighter.RADIUS.get() > 0 && Math.hypot(o.pos().getX() - b.getX(), o.pos().getZ() - b.getZ()) > Fighter.RADIUS.get() ? away(p, blocks) : b;
    }
    /** A direction that leads away from every bad place around. */
    static BlockPos away(LocalPlayer p, int blocks) {
        Home.Spot me = Home.Spot.of(p);
        BlockPos best = p.blockPosition().offset(blocks, 0, 0);
        double top = -1;
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            BlockPos b = p.blockPosition().offset((int) (Math.cos(a) * blocks), 0, (int) (Math.sin(a) * blocks));
            double score = Double.MAX_VALUE;
            for (Place q : places) if (q.at.dim().equals(me.dim())) score = Math.min(score, Math.sqrt(q.at.pos().distSqr(b)));
            Home.Spot o = Shift.origin();
            if (o != null && Fighter.RADIUS.get() > 0 && Math.hypot(o.pos().getX() - b.getX(), o.pos().getZ() - b.getZ()) > Fighter.RADIUS.get()) score = 0;
            if (score > top) { top = score; best = b; }
        }
        return best;
    }
}
