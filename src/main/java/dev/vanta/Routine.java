package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;

/** The day's jobs one after the other: set once, then it goes down the list by itself. */
final class Routine {
    record Step(String kind, int minutes) { String nice() { return name(kind) + (timed(kind) ? " for " + minutes + "m" : ""); } }
    static final List<String> KINDS = List.of("mine", "hunt", "loot", "crops", "herd", "sort", "stock", "goal", "clean", "quests");
    /** One the player typed: do:make 16 torches */
    static boolean own(String k) { return k.startsWith("do:") && k.length() > 4; }
    /** Why this can't be a job, or null */
    static String refuse(String t) { String s = t.toLowerCase(Locale.ROOT).trim(); return s.length() < 3 ? "Type what I should do first." : Talk.question(s) ? "That's a question, not a job." : s.matches("(?:stop|pause|wait|continue|resume|help|cancel|protect|report|logs?)\\b.*") || s.contains("routine") ? "That one can't be on the list." : null; }
    static String name(String k) { if (own(k)) return Character.toUpperCase(k.charAt(3)) + k.substring(4); return switch (k) { case "mine" -> "Mine"; case "quests" -> "Collect quest rewards"; case "hunt" -> "Farm mobs"; case "loot" -> "Look for loot"; case "crops" -> "Harvest crops"; case "herd" -> "Feed the animals"; case "sort" -> "Sort the chests"; case "stock" -> "Fill up the stock"; case "goal" -> "Work on my goal"; case "clean" -> "Clean out the chests"; default -> k; }; }
    /** These go on until they're told to stop */
    static boolean timed(String k) { return !k.equals("crops") && !k.equals("sort") && !k.equals("clean") && !k.equals("quests"); }
    static List<Step> steps() { List<Step> l = new ArrayList<>(); for (String s : Fighter.ROUTINE.get()) { int i = s.lastIndexOf('='); try { String k = i < 0 ? s : s.substring(0, i); if (KINDS.contains(k) || own(k)) l.add(new Step(k, i < 0 ? 30 : Math.max(1, Math.min(1440, Integer.parseInt(s.substring(i + 1)))))); } catch (NumberFormatException e) { /* skip */ } } return l; }
    static void put(List<Step> l) { Fighter.put(Fighter.ROUTINE, l.stream().map(s -> s.kind + "=" + s.minutes).toList()); }
    static boolean running, changing; private static int at, pause, skipped; private static long until; private static boolean began, wrapping; static int MINUTE = 1200;
    static String start() {
        if (steps().isEmpty()) return "Put something on the list first."; if (!Home.set() || Home.chests().isEmpty()) return "Set home and add a chest first."; if (Shift.on) quietly(() -> Shift.stop("Stopped."));
        running = true; at = -1; skipped = 0; next(); RunLog.add("Daily routine started: " + String.join(", ", steps().stream().map(Step::nice).toList())); return "Starting your routine: " + steps().get(0).nice() + " first.";
    }
    static void end(String why) { if (!running) return; back(); running = began = wrapping = false; RunLog.add("Daily routine ended" + (why.isEmpty() ? "" : ": " + why)); }
    /** The routine's own starts and stops don't count as the player's */
    static void quietly(Runnable r) { changing = true; try { r.run(); } finally { changing = false; } }
    private static List<? extends String> mine, prey, hunt;
    /** "Mine iron" and "farm pearls" change the lists on the pages. After a typed job those are the player's own again. */
    private static void keep() { mine = Fighter.MINE.get(); prey = Fighter.PREY.get(); hunt = Fighter.HUNT.get(); }
    private static void back() { if (mine == null) return; Fighter.put(Fighter.MINE, List.copyOf(mine)); Fighter.put(Fighter.PREY, List.copyOf(prey)); Fighter.put(Fighter.HUNT, List.copyOf(hunt)); mine = prey = hunt = null; }
    private static void next() { back(); at++; pause = 40; began = wrapping = false; }
    private static int left, longest;
    static void tick(LocalPlayer p) {
        if (!running) return; List<Step> l = steps(); if (l.isEmpty()) { end("the list is empty"); return; } if (pause > 0) { pause--; return; } if (!p.isAlive()) return;
        if (at >= l.size()) { if (!Fighter.ROUTINE_LOOP.get()) { end("all done"); Fighter.say("That's my routine done."); return; } if (skipped >= l.size()) { end("nothing on it could start"); Fighter.say("Nothing on your routine can start right now, so I've stopped it."); return; } at = 0; skipped = 0; }
        Step s = l.get(at);
        if (!began) { String no = begin(s); if (no != null) { RunLog.add("Skipped \"" + s.nice() + "\": " + no); skipped++; next(); return; } began = true; longest = 90 * MINUTE; left = s.minutes * MINUTE; return; }
        if (!Shift.on) { if (Shift.busy() || Trip.on() || Quests.on || Shift.hauling()) return; next(); return; } // done by itself
        if (Fighter.held) return; if (timed(s.kind) && --left <= 0 && !wrapping) { wrapping = true; quietly(() -> Shift.wrapUp("Time for the next thing.")); left = 6000; } else if (wrapping && --left <= 0) { quietly(() -> Shift.stop("Stopped.")); }
        if (!timed(s.kind) && !wrapping && --longest <= 0) { wrapping = true; left = 6000; RunLog.add(s.nice() + " takes too long, so I'm going on"); quietly(() -> Shift.wrapUp("Time for the next thing.")); }
        if (!timed(s.kind) || wrapping) return; if (s.kind.equals("stock") && Shift.pots == 5 && Craft.seen(p) && Stock.lows() == 0) quietly(() -> Shift.stop("Stopped.")); // it's all there
        if (s.kind.equals("goal") && !Goal.unfinished()) quietly(() -> Shift.stop("Stopped."));
    }
    private static String begin(Step s) {
        if (s.kind.equals("clean") && Clean.list().isEmpty()) return "nothing is picked to throw away";
        if (s.kind.equals("herd") && Fighter.HERD.get().isEmpty()) return "no animal is picked"; if (s.kind.equals("goal") && Goal.wants().isEmpty()) return "there's no goal"; if (s.kind.equals("stock") && Stock.list().isEmpty()) return "the stock list is empty"; if (s.kind.equals("hunt") && Hunt.mobs().isEmpty()) return "nothing is picked on the Farm page";
        Fighter.say("Next on the list: " + s.nice() + ".");
        if (s.kind.equals("quests")) { var p = net.minecraft.client.Minecraft.getInstance().player; return p == null ? "no player" : Quests.start(p); }
        if (own(s.kind)) { var p = net.minecraft.client.Minecraft.getInstance().player; if (p == null) return "no player"; keep(); String[] r = {""}; quietly(() -> r[0] = Talk.hear(p, s.kind.substring(3))); if (Shift.on || Shift.busy() || Trip.on()) return null; back(); Fighter.say(r[0]); return r[0]; }
        quietly(() -> { switch (s.kind) { case "mine" -> Shift.start(); case "hunt" -> Shift.startHunt(); case "loot" -> Shift.startLoot(); case "crops" -> Shift.startCrops(); case "herd" -> Shift.startHerd(); case "sort" -> Shift.startSort(); case "stock" -> Shift.startStock(); case "goal" -> Shift.startGoal(); case "clean" -> Shift.startClean(false); default -> { } } });
        return Shift.on ? null : "it couldn't start";
    }
    static String status() { List<Step> l = steps(); return !running ? "" : at < 0 || at >= l.size() ? "Between two jobs" : l.get(at).nice() + (began && timed(l.get(at).kind) && !wrapping ? ", " + Math.max(1, left / 1200) + "m left" : ""); }
    static void from(int n) { if (running && n > 0 && n < steps().size()) { at = n; pause = 20; } }
    static int at() { return running ? at : -1; }
}
