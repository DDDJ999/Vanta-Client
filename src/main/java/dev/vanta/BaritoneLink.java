package dev.vanta;

import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.client.Minecraft;

/**
 * Talks to Baritone without needing it at build time.
 * The "api" build is driven directly. The "standalone" build hides its classes, so it gets the same
 * chat commands a player would type, which Baritone catches before they reach the server.
 */
final class BaritoneLink {
    private static final Set<String> START = Set.of("mine", "goto", "path", "farm", "build", "explore", "follow", "tunnel", "resume",
        "r", "unpause", "come", "surface", "top", "axis", "highway", "thisway", "forward", "pickup", "elytra", "sel", "litematica", "wp", "waypoint", "repack");
    private static final Set<String> STOP = Set.of("stop", "cancel", "c", "forcecancel", "pause", "p", "paws");

    private static boolean looked, api;
    private static Method getProvider;
    private static boolean typedActive;
    /** The last job given to Baritone, so it can be restarted. */
    static String job = "";

    private static void look() {
        if (looked) return;
        looked = true;
        try {
            getProvider = Class.forName("baritone.api.BaritoneAPI").getMethod("getProvider");
            api = true;
        } catch (Throwable t) { api = false; }
    }

    static boolean installed() {
        look();
        if (api) return true;
        var mods = net.neoforged.fml.ModList.get();
        return mods.isLoaded("baritoe") || mods.isLoaded("baritone") || mods.isLoaded("baritonem");
    }

    static String kind() { look(); return !installed() ? "not found" : api ? "connected" : "connected through chat commands"; }

    /** Notices the player's own # commands, for builds that can't be asked. */
    static void typed(String msg) {
        if (!msg.startsWith("#")) return;
        String word = msg.substring(1).trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (START.contains(word)) {
            typedActive = true;
            if (!Set.of("resume", "r", "unpause", "sel", "wp", "waypoint", "repack").contains(word)) job = msg.substring(1).trim();
        }
        else if (STOP.contains(word)) typedActive = false;
    }

    static void reset() { typedActive = false; }

    private static long woke;
    /** Someone put Baritone on pause, and then it does nothing at all, whatever it's told. */
    static boolean onPause() {
        look(); if (!api) return false;
        try {
            Optional<?> p = (Optional<?>) call("baritone.api.pathing.calc.IPathingControlManager", call("baritone.api.IBaritone", baritone(), "getPathingControlManager"), "mostRecentInControl"); String name = "baritone.api.process.IBaritoneProcess";
            return p.isPresent() && (Boolean) call(name, p.get(), "isActive") && String.valueOf(call(name, p.get(), "displayName0")).toLowerCase(Locale.ROOT).contains("pause");
        } catch (Throwable t) { return false; }
    }
    /** Before a new job: a pause that was left over from earlier would only keep it standing there. */
    static void wake() { if (Fighter.paused || Fighter.held || System.currentTimeMillis() - woke < 1000 || !onPause()) return; woke = System.currentTimeMillis(); String keep = job; run("resume"); job = keep; RunLog.add("Baritone was on pause, switched it back on"); Fighter.say("Baritone was on pause, so I switched it back on."); }
    /** What the player types: pausing Baritone while Vanta works means that Vanta should wait too. */
    static void player(String msg) {
        typed(msg); String w = msg.startsWith("#") ? msg.substring(1).trim().split("\\s+")[0].toLowerCase(Locale.ROOT) : "";
        if (Set.of("pause", "p", "paws").contains(w) && !Fighter.held && (Shift.on || Trip.on())) { Fighter.held = Fighter.paused = true; Fighter.say("Waiting. Type #resume or press the pause key to go on."); }
        else if (Set.of("resume", "r", "unpause", "unpaws").contains(w) && Fighter.held) { Fighter.held = Fighter.paused = false; Fighter.say("Going on."); }
    }

    /** True for builds that hide their state, where "working" is only what was last typed. */
    static boolean guessing() { look(); return !api; }

    // Call through the public interfaces, since the classes behind them are hidden
    private static Object call(String iface, Object on, String name) throws ReflectiveOperationException {
        return Class.forName(iface).getMethod(name).invoke(on);
    }
    private static Object baritone() throws ReflectiveOperationException {
        return call("baritone.api.IBaritoneProvider", getProvider.invoke(null), "getPrimaryBaritone");
    }

    static String goal() { try { Object b = baritone(), pb = call("baritone.api.IBaritone", b, "getPathingBehavior"); return call("baritone.api.behavior.IPathingBehavior", pb, "getGoal") + " pathing " + call("baritone.api.behavior.IPathingBehavior", pb, "isPathing") + " in control " + call("baritone.api.pathing.calc.IPathingControlManager", call("baritone.api.IBaritone", b, "getPathingControlManager"), "mostRecentInControl"); } catch (Throwable t) { return "" + t; } }
    /** Where it's going to walk next, or nothing when it can't tell. */
    static List<net.minecraft.core.BlockPos> path() {
        look(); if (!api) return List.of();
        try {
            Optional<?> p = (Optional<?>) call("baritone.api.behavior.IPathingBehavior", call("baritone.api.IBaritone", baritone(), "getPathingBehavior"), "getPath"); if (p.isEmpty()) return List.of();
            List<net.minecraft.core.BlockPos> l = new ArrayList<>(); for (Object b : (List<?>) call("baritone.api.pathing.calc.IPath", p.get(), "positions")) if (b instanceof net.minecraft.core.BlockPos q) l.add(q); return l;
        } catch (Throwable t) { return List.of(); }
    }
    /** Goes after something that moves and keeps up with it. False when this Baritone can't. */
    static boolean follow(net.minecraft.world.entity.Entity e) {
        look(); if (!api) return false;
        try {
            Base.before(); Object proc = call("baritone.api.IBaritone", baritone(), "getFollowProcess"); java.util.function.Predicate<net.minecraft.world.entity.Entity> it = x -> x == e;
            Class.forName("baritone.api.process.IFollowProcess").getMethod("follow", java.util.function.Predicate.class).invoke(proc, it); job = ""; return true;
        } catch (Throwable t) { return false; }
    }
    /** True while Baritone is busy with something and isn't paused. */
    static boolean working() {
        look();
        if (!installed()) return false;
        if (!api) return typedActive;
        try {
            Object control = call("baritone.api.IBaritone", baritone(), "getPathingControlManager");
            Optional<?> p = (Optional<?>) call("baritone.api.pathing.calc.IPathingControlManager", control, "mostRecentInControl");
            if (p.isEmpty()) return false;
            String name = "baritone.api.process.IBaritoneProcess";
            return (Boolean) call(name, p.get(), "isActive")
                && !String.valueOf(call(name, p.get(), "displayName0")).toLowerCase(Locale.ROOT).contains("pause");
        } catch (Throwable t) { return typedActive; }
    }

    static void command(String cmd) { long t = System.nanoTime(); try { send(cmd); } finally { Cost.part("Baritone starting on '" + cmd.split(" ")[0] + "'", t); } }
    private static void send(String cmd) { String w = cmd.split(" ")[0]; if (START.contains(w) && !Set.of("resume", "r", "unpause", "sel", "wp", "waypoint", "repack").contains(w)) wake(); run(cmd); }
    private static void run(String cmd) {
        if (cmd.equals("resume")) woke = System.currentTimeMillis(); // it takes Baritone a tick to notice
        look();
        if (!installed()) return;
        typed("#" + cmd); if (START.contains(cmd.split(" ")[0])) Base.before();
        if (api) try {
            Object m = call("baritone.api.IBaritone", baritone(), "getCommandManager");
            Class.forName("baritone.api.command.manager.ICommandManager").getMethod("execute", String.class).invoke(m, cmd); if (cmd.startsWith("mine")) spare();
            return;
        } catch (Throwable ignored) { }
        var p = Minecraft.getInstance().player;
        if (p != null) p.connection.sendChat("#" + cmd);
    }

    /** Baritone leaves the ores alone that it couldn't reach. Everything in the base counts as one of those, so it never sets out for them. False when this Baritone has no such list. */
    static boolean spares;
    private static void spare() {
        spares = false; try {
            Object m = call("baritone.api.IBaritone", baritone(), "getMineProcess"); List<java.lang.reflect.Field> l = new ArrayList<>(); for (var f : m.getClass().getDeclaredFields()) if (f.getType() == List.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) l.add(f);
            if (l.size() != 2) return; var f = l.get(1); f.setAccessible(true); if (!(f.get(m) instanceof List<?> now) || !now.isEmpty()) return; f.set(m, new Spared()); spares = true;
        } catch (Throwable t) { /* then it gets walked away from them, as before */ }
    }
    private static final class Spared extends ArrayList<net.minecraft.core.BlockPos> { @Override public boolean contains(Object o) { return super.contains(o) || o instanceof net.minecraft.core.BlockPos b && Base.keeps(b); } }
}
