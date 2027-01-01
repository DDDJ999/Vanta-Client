package dev.vanta;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

/** Remembers what it's doing, so that a crash or a closed game doesn't lose it. A small file, written next to the game and only when something changed. */
final class Memo {
    /** kind: mine, loot, hunt, crops, herd, build, pots1..7, or craft for nothing but an order */
    record Job(String on, String kind, String at, String origin, List<String> mine, Map<String, Integer> orders, long time) {}
    private static final ExecutorService DISK = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "Vanta memory"); t.setDaemon(true); return t; });
    private static volatile String last = ""; private static int tick, ask; private static volatile Job old; static volatile int writes;
    static Path file() { return Report.folder().resolve("doing-" + Minecraft.getInstance().getUser().getName().replaceAll("[^A-Za-z0-9_]", "") + ".json"); }

    static String write(Job j) {
        JsonObject o = new JsonObject(); o.addProperty("version", 1); o.addProperty("server", j.on); o.addProperty("kind", j.kind); o.addProperty("at", j.at); o.addProperty("origin", j.origin); JsonArray m = new JsonArray(); j.mine.forEach(m::add); o.add("mine", m); JsonObject r = new JsonObject(); j.orders.forEach(r::addProperty); o.add("orders", r); return o.toString();
    }
    /** Null when the text makes no sense */
    static Job parse(String s, long time) {
        try {
            JsonObject o = JsonParser.parseString(s).getAsJsonObject(); if (o.get("version").getAsInt() != 1) return null; List<String> m = new ArrayList<>(); o.getAsJsonArray("mine").forEach(x -> m.add(x.getAsString())); Map<String, Integer> r = new LinkedHashMap<>(); for (var e : o.getAsJsonObject("orders").entrySet()) r.put(e.getKey(), Math.max(1, Math.min(100_000, e.getValue().getAsInt())));
            return new Job(o.get("server").getAsString(), o.get("kind").getAsString(), o.get("at").getAsString(), o.get("origin").getAsString(), m, r, time);
        } catch (RuntimeException e) { return null; }
    }
    private static Job now() {
        Map<String, Integer> l = new LinkedHashMap<>(); for (Craft.Order o : Craft.orders) if (!o.quiet && o.left() > 0) l.merge(BuiltInRegistries.ITEM.getKey(o.item).toString(), o.left(), Integer::sum);
        return new Job(Fighter.HOME_ON.get(), Routine.running ? "routine" + Math.max(0, Routine.at()) : Build.until > 0 ? "build" : Shift.kind(), Shift.spot(false), Shift.spot(true), Shift.kind().equals("mine") ? List.copyOf(Fighter.MINE.get()) : List.of(), l, 0);
    }
    static void tick(LocalPlayer p) {
        if (ask > 0 && --ask == 0) offer(p);
        if (++tick % 100 != 0 || (!Shift.on || Shift.kind().isEmpty()) && (Build.until == 0 || Build.print == null)) return; String s = write(now()); if (s.equals(last)) return; last = s; old = null; save(s);
    }
    private static void save(String s) {
        Path f = file(); DISK.execute(() -> { try { Files.createDirectories(f.getParent()); Path t = f.resolveSibling(f.getFileName() + ".new"); Files.writeString(t, s); try { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (AtomicMoveNotSupportedException e) { Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); } writes++; } catch (IOException e) { last = ""; /* and again in a moment */ } });
    }
    /** It ended by itself or the player stopped it: nothing to carry on with. Losing the connection or the game doesn't come through here. */
    static void done() { last = ""; old = null; Path f = file(); DISK.execute(() -> { try { Files.deleteIfExists(f); } catch (IOException e) { /* asked again next time at worst */ } }); }
    /** Looks for something unfinished after joining. */
    static void joined() { last = ""; old = null; Path f = file(); DISK.execute(() -> { try { if (!Files.exists(f)) return; long t = Files.getLastModifiedTime(f).toMillis(); if (Files.size(f) > 200_000) return; old = parse(Files.readString(f), t); } catch (IOException e) { /* then there's nothing */ } }); ask = 300; }
    static void left() { ask = 0; old = null; }
    static Job open() { Job j = old; return j == null || Home.foreign() || !j.on.equals(Fighter.HOME_ON.get()) ? null : j; }
    static String nice(Job j) {
        String o = j.orders.isEmpty() ? "" : String.join(", ", j.orders.entrySet().stream().limit(2).map(e -> e.getValue() + " " + name(e.getKey())).toList());
        return switch (j.kind) { case "mine" -> "mining"; case "loot" -> "looking for loot"; case "hunt" -> "farming mobs"; case "crops" -> "harvesting"; case "herd" -> "looking after the animals"; case "build" -> "building" + (Build.noted().isEmpty() ? "" : " " + Build.noted()); case "craft" -> "making " + o; case "pots1" -> "looking after the pots"; case "pots3" -> "sorting the chests"; case "pots5" -> "keeping the stock full"; case "pots6" -> "working on your goal"; case "pots7" -> "cleaning out the chests"; case "pots8" -> "working for the colony"; default -> j.kind.startsWith("routine") ? "going through your daily routine" : "busy"; } + (j.kind.equals("craft") || o.isEmpty() ? "" : ", with an order for " + o);
    }
    private static String name(String id) { ResourceLocation r = ResourceLocation.tryParse(id); return r == null || !BuiltInRegistries.ITEM.containsKey(r) ? id : Craft.name(BuiltInRegistries.ITEM.get(r)); }
    private static void offer(LocalPlayer p) {
        Job j = open(); if (j == null || Shift.on || Shift.busy() || Reconnect.wanted) return; if (!Craft.ready() && !j.orders.isEmpty()) { ask = 60; return; }
        if (Fighter.CARRY_ON.get()) { Fighter.say("I was " + nice(j) + " when the game closed. Carrying on in 10 seconds, press stop if you don't want that."); auto = 200; return; }
        Ideas.ask(p, "resume", "I was " + nice(j) + " when the game closed. Should I carry on?", "[Carry on]");
    }
    private static int auto;
    static void auto() { if (auto > 0 && --auto == 0 && open() != null && !Shift.on && !Shift.busy()) resume(); }
    /** False when nothing was waiting. */
    static boolean waiting() { return auto > 0; }
    static boolean calm() { boolean was = auto > 0; auto = 0; return was; }
    /** Takes the job up again. False when there is none. */
    static boolean resume() {
        Job j = open(); if (j == null) return false; old = null; auto = 0; Craft.orders.removeIf(o -> !o.quiet); RunLog.add("Carrying on after a restart: " + nice(j));
        switch (j.kind) {
            case "build" -> { String no = Build.recall(); if (no == null) Shift.startBuild(); else { Fighter.say(no.isEmpty() ? "I don't have that blueprint's spot any more." : no); return true; } }
            case "mine" -> { if (!j.mine.isEmpty()) Fighter.put(Fighter.MINE, j.mine); Shift.carry(j.at, j.origin); }
            case "loot" -> Shift.startLoot(); case "hunt" -> { Shift.startHunt(); Shift.move(j.at, j.origin); } case "crops" -> Shift.startCrops(); case "herd" -> Shift.startHerd();
            case "pots1" -> Shift.startPots(); case "pots3" -> Shift.startSort(); case "pots5" -> Shift.startStock(); case "pots6" -> Shift.startGoal(); case "pots7" -> { Fighter.openMenu("clean"); return true; } // that one always asks first
            case "pots8" -> Shift.startColony(); case "craft" -> { } default -> { if (!j.kind.startsWith("routine")) return false; int n; try { n = Integer.parseInt(j.kind.substring(7)); } catch (NumberFormatException e) { n = 0; } Fighter.say(Routine.start()); Routine.from(n); return true; }
        }
        boolean any = false; for (var e : j.orders.entrySet()) { ResourceLocation r = ResourceLocation.tryParse(e.getKey()); if (r != null && BuiltInRegistries.ITEM.containsKey(r)) { Craft.order(BuiltInRegistries.ITEM.get(r), e.getValue()); any = true; } } if (any) Shift.startCraft(); return true;
    }
}
