package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;
import net.minecraft.world.level.LightLayer;

/**
 * When its own fixes run out, Vanta asks the player's own AI what to try next. The AI only sees how things stand and a short list
 * of steps that are possible right now, and can only name one of them. What didn't help before is on the list it gets to see.
 */
final class Solve {
    /** id: what the AI answers with, about: what it means, go: does it and says whether it worked out */
    record Way(String id, String about, java.util.function.BooleanSupplier go) {}
    private static final class Case { String why = ""; long at; int asked; final Map<String, Long> tried = new LinkedHashMap<>(); }
    private static final Map<String, Case> cases = new HashMap<>();
    private static String open = ""; private static volatile String[] answer; private static volatile boolean thinking, failed; private static long since; private static int round;
    static final long AGAIN = 30 * 60_000, PATIENCE = 60_000; static int solved; static String last = "";

    static void reset() { cases.clear(); drop(); trying = null; }
    static void drop() { open = ""; answer = null; thinking = failed = false; round++; }
    static boolean ready() { return Brain.on() && Fighter.AI_SOLVE.get(); }
    static boolean waiting() { return !open.isEmpty(); }

    /** For a job that's about to be given up, or keeps going wrong. Called every tick: true while the AI thinks, and when what it picked is being done. */
    static boolean think(LocalPlayer p, String key, String problem, List<Way> ways) {
        if (!ready()) return false; Case c = cases.computeIfAbsent(key, k -> new Case()); long now = System.currentTimeMillis();
        if (!open.equals(key)) { if (!open.isEmpty() && now - since < PATIENCE) return false; if (c.asked >= 6 && now - c.at < 2 * AGAIN || !ask(p, key, c, problem, ways)) return false; }
        if (thinking) { if (now - since < PATIENCE) { Shift.note = "thinking"; return true; } RunLog.add("The local AI took too long"); drop(); c.asked = 6; return false; }
        String[] a = answer; boolean no = failed; drop(); if (no || a == null) { c.asked = 6; return false; }
        for (Way w : ways) if (w.id.equals(a[0])) {
            c.tried.put(w.id, now); last = w.about; RunLog.add("The local AI picked \"" + w.id + "\" for: " + problem + (a[1].isEmpty() ? "" : " (" + a[1] + ")"));
            if (w.id.equals("stop")) return false; remember(key, problem, w.id, a[1], ways); boolean ok = w.go.getAsBoolean(); if (ok) { solved++; Fighter.say("My AI says: " + w.about + "." + (a[1].isEmpty() ? "" : " " + a[1])); } return ok;
        }
        return false;
    }
    private static boolean ask(LocalPlayer p, String key, Case c, String problem, List<Way> all) {
        long now = System.currentTimeMillis(); if (trying != null && trying.key.equals(key)) settle(false); if (now - c.at > 2 * AGAIN) { c.asked = 0; } c.tried.values().removeIf(t -> now - t > AGAIN);
        List<Way> ways = all.stream().filter(w -> w.id.equals("stop") || !c.tried.containsKey(w.id)).toList(); if (ways.stream().allMatch(w -> w.id.equals("stop"))) return false;
        StringBuilder b = new StringBuilder("Problem: ").append(problem).append("\nSituation: ").append(Brain.notes(p)).append(' ').append(around(p)).append(' ').append(Loops.story(p, 10));
        if (!c.tried.isEmpty()) b.append("\nAlready tried for this, and the problem came back: ").append(String.join(", ", c.tried.keySet())).append('.');
        b.append("\nPossible steps:"); for (Way w : ways) b.append("\n- ").append(w.id).append(": ").append(w.about);
        open = key; since = c.at = now; c.asked++; thinking = true; failed = false; answer = null; int mine = ++round; c.why = problem;
        String seen = Eyes.hint(); if (!seen.isEmpty()) b.append("\nA look at the last picture said: ").append(seen); String known = learned(key, ways); if (!known.isEmpty()) b.append("\nExperience with this kind of problem: ").append(known);
        facts = b.toString(); String job = Shift.kind(); List<String> ids = ways.stream().map(Way::id).toList();
        Eyes.picture().thenComposeAsync(pic -> { List<byte[]> l = new ArrayList<>(); String more = ""; if (pic != null) { Eyes.trouble(pic, problem); byte[] good = Eyes.example(job); if (good != null) l.add(good); l.add(pic); more = good == null ? "\n[pictures: what it sees right now]" : "\n[pictures: first an example of this job going well, then what it sees right now]"; } return Brain.pick(facts(b.toString(), more), ids, l); }, RunLog.OUT).whenComplete((r, x) -> { if (mine != round) return; if (x != null || r == null) { failed = true; if (x != null) { String s = x.toString(); Minecraft.getInstance().execute(() -> RunLog.add("The local AI didn't answer: " + s)); } } else answer = r; thinking = false; });
        return true;
    }

    private static String facts(String text, String more) { return text + more; }

    // ---------------------------------------------------------------- learning from what it tried

    private static final class Try { String key, way; long at; com.google.gson.JsonObject line; }
    private static Try trying; private static String facts = ""; private static Map<String, int[]> known; static final long HELPED = 10 * 60_000;
    private static java.nio.file.Path file() { return Report.folder().resolve("lessons.jsonl"); }
    private static Map<String, int[]> known() {
        if (known != null) return known; known = new HashMap<>();
        try { if (java.nio.file.Files.exists(file())) for (String s : java.nio.file.Files.readAllLines(file())) try { var o = com.google.gson.JsonParser.parseString(s).getAsJsonObject(); count(o.get("kind").getAsString(), o.get("step").getAsString(), o.get("helped").getAsBoolean()); } catch (RuntimeException e) { /* one odd line */ } } catch (java.io.IOException | RuntimeException e) { /* then it starts from nothing */ }
        return known;
    }
    private static void count(String key, String way, boolean helped) { int[] n = known.computeIfAbsent(key + " " + way, k -> new int[2]); n[1]++; if (helped) n[0]++; }
    /** How often each step has helped, for the AI to go by */
    static String learned(String key, List<Way> ways) { StringJoiner j = new StringJoiner(", "); for (Way w : ways) { int[] n = known().get(key + " " + w.id); if (n != null) j.add(w.id + " helped " + n[0] + " of " + n[1] + " times"); } return j.toString(); }
    private static void remember(String key, String problem, String way, String why, List<Way> ways) {
        settle(true); Try t = new Try(); t.key = key; t.way = way; t.at = System.currentTimeMillis(); var o = new com.google.gson.JsonObject(); o.addProperty("time", java.time.LocalDateTime.now().withNano(0).toString()); o.addProperty("kind", key); o.addProperty("job", Shift.kind()); o.addProperty("question", facts);
        var l = new com.google.gson.JsonArray(); ways.forEach(w -> l.add(w.id)); o.add("steps", l); o.addProperty("step", way); o.addProperty("reason", why); o.addProperty("model", Brain.model()); t.line = o; trying = t;
    }
    /** The same problem came back within ten minutes, or it didn't. One line per try, in a form a model can be trained with later. */
    private static void settle(boolean helped) {
        Try t = trying; if (t == null) return; trying = null; known(); count(t.key, t.way, helped); t.line.addProperty("helped", helped); var f = file(); RunLog.OUT.execute(() -> { try { Eyes.add(f, t.line); } catch (java.io.IOException e) { RunLog.trouble("what it learned", e); } });
    }
    /** For the tests */
    static void learn(String key, String way, boolean helped) { known(); count(key, way, helped); }
    static void tick() { if (trying != null && System.currentTimeMillis() - trying.at > HELPED && Shift.on) settle(true); }

    /** What's around, without saying where that is */
    static String around(LocalPlayer p) {
        var l = p.level(); BlockPos b = p.blockPosition(); StringBuilder s = new StringBuilder(); long t = l.getDayTime() % 24000;
        if (l.dimensionType().hasSkyLight()) s.append(t < 12500 || t > 23400 ? "It is day" : "It is night, mobs are out").append(l.getBrightness(LightLayer.SKY, b) > 8 ? ", under the open sky. " : ", underground or under a roof. ");
        if (p.isInWater()) s.append("Standing in water. "); if (p.isInLava()) s.append("Standing in lava. ");
        int mobs = l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, p.getBoundingBox().inflate(16), e -> e != p && Fighter.hostile(e)).size(); s.append(mobs == 0 ? "No hostile mobs near. " : mobs + " hostile mobs near. ");
        s.append(Gear.best(p, 0) == 0 ? "No pickaxe that works. " : "Has a working pickaxe. ").append(Gear.armed(p) ? "" : "No weapon. "); int armor = 0; for (ItemStack a : p.getArmorSlots()) if (!a.isEmpty()) armor++; return s.append("Wears ").append(armor).append(" of 4 armor pieces.").toString();
    }
}
