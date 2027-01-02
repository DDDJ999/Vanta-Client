package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;

/** Comes along with another player: stays close, fights what comes near, picks up what's lying around, and takes it home when the bag is full. */
final class Pal {
    private static String who = ""; private static boolean hauling; private static long lost, asked; private static Player after; private static int hauls; private static final Map<net.minecraft.world.item.Item, Integer> had = new HashMap<>();
    private static Map<net.minecraft.world.item.Item, Integer> bag(LocalPlayer p) { Map<net.minecraft.world.item.Item, Integer> m = new HashMap<>(); for (var s : p.getInventory().items) if (!s.isEmpty() && !s.isDamageableItem()) m.merge(s.getItem(), s.getCount(), Integer::sum); return m; }
    static boolean on() { return !who.isEmpty(); }
    static String name() { return who; }
    static String line() { return who.isEmpty() ? "" : hauling ? "taking things home for " + who : "going along with " + who; }
    static void stop() { if (who.isEmpty()) return; who = ""; hauling = false; after = null; Trip.guard = false; Feet.release(); if (BaritoneLink.working()) BaritoneLink.command("cancel"); }
    private static Player seen(LocalPlayer p) { for (Player q : p.level().players()) if (q != p && q.getGameProfile().getName().equalsIgnoreCase(who)) return q; return null; }
    private static Team.Mate mate() { for (Team.Mate m : Team.mates) if (m.name().equalsIgnoreCase(who)) return m; return null; }
    static String start(LocalPlayer p, String n) {
        if (!BaritoneLink.installed()) return "I need Baritone for this."; if (n.equalsIgnoreCase(p.getGameProfile().getName())) return "That's me."; var i = p.connection.getPlayerInfo(n); if (i == null) for (var x : p.connection.getOnlinePlayers()) if (x.getProfile().getName().equalsIgnoreCase(n)) i = x;
        if (i == null) return "I don't see " + n + " on this server."; Fighter.halt(); if (Fighter.MODE.get() == Fighter.Mode.OFF) Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); who = i.getProfile().getName(); hauling = false; lost = asked = 0; hauls = 0; after = null; had.clear(); had.putAll(bag(p)); return "I'm coming along with " + who + ". Say stop when that's enough.";
    }
    static void tick(LocalPlayer p) {
        if (who.isEmpty() || !p.isAlive()) return; long now = System.currentTimeMillis();
        if (hauling) { if (Shift.on || Shift.busy() || Shift.hauling()) return; if (p.tickCount % 20 != 3) return; hauling = false; hauls++; asked = 0; if (Gear.free(p) < 3) { Fighter.say("There's no room at home for what I carry, so I only come along now."); hauls = -1000; } }
        if (Shift.on) { stop(); return; } // something else was started
        Trip.guard = true; if (p.tickCount % 5 != 3) return; Player q = seen(p);
        if (q == null || q.distanceTo(p) > 48) {
            after = null; if (lost == 0) lost = now; if (now - lost < 2000) return;
            if (p.connection.getPlayerInfo(who) == null) { if (now - lost > 120_000) { Fighter.say(who + " has left, so I stay here."); stop(); } return; }
            if (now - asked < 8000) return; asked = now; if (Home.admin(p)) { p.connection.sendCommand("tp @s " + who); return; }
            Team.Mate m = mate(); BlockPos to = q != null ? q.blockPosition() : m != null && m.dim().equals(p.level().dimension().location().toString()) ? m.pos() : null;
            if (to != null) BaritoneLink.command("goto " + to.getX() + " " + to.getY() + " " + to.getZ()); else if (now - lost > 180_000) { Fighter.say("I've lost " + who + ", so I stay here."); stop(); } return;
        }
        lost = 0; if (Gear.free(p) < 3 && hauls >= 0 && Home.set() && !Home.chests().isEmpty() && Guard.near(p, 10).isEmpty()) { hauling = true; after = null; BaritoneLink.command("cancel"); Fighter.say("My bag is full. I'm taking it home and then I come back."); Map<net.minecraft.world.item.Item, Integer> m = bag(p); had.forEach((i, n) -> m.computeIfPresent(i, (k, v) -> v > n ? v - n : null)); if (m.isEmpty()) { hauling = false; hauls = -1000; return; } Shift.bring(p, m); return; }
        if (!Guard.near(p, 7).isEmpty() && q.distanceTo(p) < 20) { if (after != null && BaritoneLink.working()) BaritoneLink.command("cancel"); after = null; return; }
        if (q.distanceTo(p) < 8 && Gear.free(p) > 3 && Gear.handsFree(p) && near(p)) { if (after != null && BaritoneLink.working()) BaritoneLink.command("cancel"); after = null; return; }
        if (q.distanceTo(p) < 4) return; if (after == q && BaritoneLink.working()) return; after = q; Terrain.lend("followRadius", 3); if (!BaritoneLink.follow(q)) BaritoneLink.command("goto " + q.getBlockX() + " " + q.getBlockY() + " " + q.getBlockZ());
    }
    private static boolean near(LocalPlayer p) { return Crops.drops(p) != null; }
}
