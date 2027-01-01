package dev.vanta;

import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.*;

/** Collects what finished quests give (FTB Quests), picks the most valuable thing where there's a choice, and brings it home. */
final class Quests {
    private static final String Q = "dev.ftb.mods.ftbquests.";
    static boolean there() { return net.neoforged.fml.ModList.get().isLoaded("ftbquests"); }
    private static Class<?> c(String n) throws ClassNotFoundException { return Class.forName(n.startsWith("dev.") ? n : Q + n); }
    private static final Map<String, Method> methods = new HashMap<>();
    private static Object call(Object o, String name, Object... a) throws ReflectiveOperationException {
        Method m = methods.get(o.getClass().getName() + name + a.length); if (m == null) { for (Method x : o.getClass().getMethods()) if (x.getName().equals(name) && x.getParameterCount() == a.length) { boolean ok = true; for (int i = 0; i < a.length; i++) ok &= x.getParameterTypes()[i].isInstance(a[i]); if (ok) { m = x; break; } } if (m == null) throw new NoSuchMethodException(name); methods.put(o.getClass().getName() + name + a.length, m); }
        return m.invoke(o, a);
    }
    private static Object file() throws ReflectiveOperationException { return c("client.ClientQuestFile").getField("INSTANCE").get(null); }
    private static Object team(Object f) throws ReflectiveOperationException { return f == null ? null : f.getClass().getField("selfTeamData").get(f); }
    private static boolean is(Object o, String type) { try { return c("quest.reward." + type).isInstance(o); } catch (ClassNotFoundException e) { return false; } }

    /** Everything that can be collected right now */
    private static List<Object> open(LocalPlayer p) throws ReflectiveOperationException {
        Object f = file(), t = team(f); List<Object> out = new ArrayList<>(); if (t == null || (Boolean) call(t, "isLocked")) return out; List<Object> quests = new ArrayList<>(); call(f, "forAllQuests", (Consumer<Object>) quests::add);
        for (Object q : quests) { if (!(Boolean) call(t, "isCompleted", q)) continue; for (Object r : (Collection<?>) call(q, "getRewards")) if (!tried.contains(id(r)) && (Boolean) call(call(t, "getClaimType", p.getUUID(), r), "canClaim") && !(Boolean) call(t, "isRewardBlocked", r)) out.add(r); }
        return out;
    }
    private static long id(Object r) throws ReflectiveOperationException { return r.getClass().getField("id").getLong(r); }
    /** What's rare, in the same measure as Craft's sums, where a log is 1. Those only count how hard it is to dig, and a netherite ingot isn't four easy ores. */
    private static final Map<Item, Double> RARE = new HashMap<>(Map.ofEntries(Map.entry(Items.ANCIENT_DEBRIS, 70.0), Map.entry(Items.NETHERITE_SCRAP, 70.0), Map.entry(Items.NETHER_STAR, 400.0), Map.entry(Items.DIAMOND, 15.0), Map.entry(Items.EMERALD, 12.0), Map.entry(Items.SHULKER_SHELL, 80.0), Map.entry(Items.ELYTRA, 900.0), Map.entry(Items.TOTEM_OF_UNDYING, 150.0), Map.entry(Items.ENCHANTED_GOLDEN_APPLE, 600.0), Map.entry(Items.DRAGON_EGG, 3000.0), Map.entry(Items.DRAGON_BREATH, 40.0), Map.entry(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 250.0), Map.entry(Items.HEART_OF_THE_SEA, 300.0), Map.entry(Items.ECHO_SHARD, 60.0), Map.entry(Items.WITHER_SKELETON_SKULL, 120.0), Map.entry(Items.TRIDENT, 250.0), Map.entry(Items.HEAVY_CORE, 800.0), Map.entry(Items.GOLD_INGOT, 5.0), Map.entry(Items.IRON_INGOT, 3.0)));
    private static double metal(Item i) { String n = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getPath(); double d = n.contains("unobtainium") ? 6000 : n.contains("vibranium") ? 3000 : n.contains("allthemodium") ? 1200 : 0; return d == 0 ? 0 : n.endsWith("_nugget") || n.endsWith("_dust_small") ? d / 9 : n.endsWith("_block") && !n.contains("ore") ? d * 9 : n.endsWith("_ingot") || n.endsWith("_ore") || n.startsWith("raw_") || n.endsWith("_dust") ? d : 0; }
    private static final Map<Item, Double> values = new HashMap<>(); private static Object valuesOf;
    /** Worked out from what goes into it, a few steps down */
    private static double value(Item i, int deep, Set<Item> path) {
        if (valuesOf != Craft.book()) { valuesOf = Craft.book(); values.clear(); } Double r = RARE.get(i); if (r != null) return r; if ((r = values.get(i)) != null) return r; double m = metal(i); if (m > 0) return m; double plain = Math.min(5000, Craft.cost(i)); var ways = Craft.book().get(i); if (ways == null || deep == 0 || !path.add(i)) return plain;
        double best = Double.MAX_VALUE; for (Craft.Way w : ways.subList(0, Math.min(6, ways.size()))) { double sum = 0; for (var c : w.cells()) { if (c.isEmpty()) continue; double least = Double.MAX_VALUE; ItemStack[] o = c.getItems(); for (int k = 0; k < Math.min(4, o.length); k++) least = Math.min(least, path.contains(o[k].getItem()) ? 1e6 : value(o[k].getItem(), deep - 1, path)); if (o.length > 0) sum += least; } best = Math.min(best, sum / Math.max(1, w.n())); }
        path.remove(i); double v = best > 1e5 ? deep == 4 ? plain : 1e6 : Math.max(plain, best); if (deep == 4) values.put(i, v); return v;
    }
    /** How much one of these is worth: what it takes to get it. Things nobody can make or mine count most. */
    static double worth(ItemStack s, int n) { if (s.isEmpty()) return 0; double d = Math.min(20_000, value(s.getItem(), 4, new HashSet<>())); d *= switch (s.getRarity()) { case COMMON -> 1; case UNCOMMON -> 1.2; case RARE -> 1.5; default -> 2; }; if (s.isEnchanted() || s.has(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS)) d += 30; return d * Math.max(1, n); }
    private static double worth(Object r, int deep) throws ReflectiveOperationException {
        if (is(r, "ItemReward")) { ItemStack s = (ItemStack) call(r, "getItem"); return worth(s, (Integer) call(r, "getCount")); }
        if (deep < 3 && is(r, "RandomReward")) { Object t = call(r, "getTable"); if (t == null) return 1; double sum = 0, best = 0; int n = 0; for (Object w : (List<?>) call(t, "getWeightedRewards")) { double v = worth(call(w, "getReward"), deep + 1); sum += v; best = Math.max(best, v); n++; } return is(r, "ChoiceReward") ? best : n == 0 ? 0 : sum / n; }
        return is(r, "XPLevelsReward") ? 15 : 4; // experience, a stage, a command
    }
    /** The best of a choice: its place in the list */
    private static int best(Object choice) throws ReflectiveOperationException {
        Object t = call(choice, "getTable"); int at = 0, i = 0; double top = -1; StringBuilder b = new StringBuilder(); List<?> l = (List<?>) call(t, "getWeightedRewards"); picked = "";
        for (Object w : l) { Object r = call(w, "getReward"); double v = worth(r, 1); if (b.length() < 300) b.append(b.isEmpty() ? "" : ", ").append(name(r)).append(' ').append(Math.round(v)); if (v > top) { top = v; at = i; picked = name(r); } i++; }
        RunLog.add("Quest choice: took " + picked + " out of " + b); return at;
    }
    private static String name(Object r) { try { if (is(r, "ItemReward")) { ItemStack s = (ItemStack) call(r, "getItem"); int n = (Integer) call(r, "getCount"); return (n > 1 ? n + " " : "") + s.getHoverName().getString(); } return ((net.minecraft.network.chat.Component) call(r, "getTitle")).getString(); } catch (ReflectiveOperationException | RuntimeException e) { return "something"; } }
    private static void send(Object msg) throws ReflectiveOperationException { for (Method m : c("dev.architectury.networking.NetworkManager").getMethods()) if (m.getName().equals("sendToServer") && m.getParameterCount() == 1) { m.invoke(null, msg); return; } throw new NoSuchMethodException("sendToServer"); }

    private static final Set<Long> tried = new HashSet<>(); private static final List<String> choices = new ArrayList<>(); private static String picked = ""; private static Map<Item, Integer> before = Map.of(); private static final Map<Item, Integer> gained = new LinkedHashMap<>();
    static boolean on; static int got, skipped; private static int wait, idle, quiet; private static boolean home;
    /** Starts collecting. Null when it does, or why it can't. */
    static String start(LocalPlayer p) {
        if (!there()) return "There's no FTB Quests in this pack."; if (on) return "I'm on it already."; if (Shift.on || Shift.busy() || Trip.on()) return "I'm busy. Stop me first, or put it on the daily routine.";
        try { tried.clear(); if (file() == null) return "The quest book isn't loaded yet. Try again in a moment."; int n = open(p).size(); if (n == 0) return "No quest rewards to collect right now."; on = true; got = skipped = wait = idle = quiet = 0; home = false; choices.clear(); gained.clear(); before = bag(p); RunLog.add("Collecting " + n + " quest rewards"); return null; }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e) { Report.crashed(e); return "I can't read this version of the quest book."; }
    }
    static void stop() { on = false; }
    static int waiting(LocalPlayer p) { if (!there()) return 0; try { return file() == null ? 0 : open(p).size(); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return 0; } }
    private static Map<Item, Integer> bag(LocalPlayer p) { Map<Item, Integer> m = new HashMap<>(); for (ItemStack s : p.getInventory().items) if (!s.isEmpty()) m.merge(s.getItem(), s.getCount(), Integer::sum); return m; }
    private static Map<Item, Integer> fresh(LocalPlayer p) { Map<Item, Integer> m = bag(p); before.forEach((i, n) -> m.computeIfPresent(i, (k, v) -> v > n ? v - n : null)); return m; }

    static void tick(LocalPlayer p) {
        if (!on || p == null || !p.isAlive()) return; if (wait > 0) { wait--; return; }
        try {
            if (home) { if (Shift.hauling() || Shift.busy()) { if (++idle > 6000) { on = false; } return; } home = false; idle = 0; before = bag(p); wait = 20; if (Gear.free(p) < 4) { end("My chests or my bag are full, so I stopped."); } return; }
            List<Object> l = open(p);
            if (l.isEmpty() || Gear.free(p) < 4) {
                if (++quiet < 20) return; quiet = 0; Map<Item, Integer> m = fresh(p); m.forEach((i, n) -> gained.merge(i, n, Integer::sum)); boolean more = !l.isEmpty();
                if (!m.isEmpty() && Home.set() && !Home.chests().isEmpty()) { home = true; idle = 0; if (!more) { end(""); } Shift.bring(p, m); return; }
                end(more ? "My bag is full and I have no chest to put things in. Set home and add a chest." : ""); return;
            }
            quiet = 0; Object r = l.get(0); long id = id(r); tried.add(id); wait = 4 + Lag.gap();
            if (is(r, "CommandReward") && (Boolean) call(r, "getExcludeFromClaimAll")) { skipped++; return; } // the pack keeps these out of "collect all" on purpose: some move you or reset things
            if (is(r, "ChoiceReward")) { if (Craft.pricedIn < 0 && ++idle < 600) { tried.remove(id); return; } int i = best(r); send(c("net.ClaimChoiceRewardMessage").getConstructor(long.class, int.class).newInstance(id, i)); choices.add(picked); }
            else send(c("net.ClaimRewardMessage").getConstructor(long.class, boolean.class).newInstance(id, false)); got++;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { on = false; Report.crashed(e); Fighter.say("Something about the quest book went wrong, so I stopped. It's in the report."); }
    }
    private static void end(String why) {
        on = false; StringBuilder b = new StringBuilder("Collected " + got + " quest reward" + (got == 1 ? "" : "s") + "."); if (!choices.isEmpty()) b.append(" Where I could choose, I took ").append(String.join(", ", choices.subList(0, Math.min(4, choices.size())))).append(choices.size() > 4 ? " and " + (choices.size() - 4) + " more." : ".");
        if (skipped > 0) b.append(" I left ").append(skipped).append(" that run a command, because the pack wants you to click those yourself."); if (!why.isEmpty()) b.append(' ').append(why); RunLog.add(b.toString()); Fighter.say(b.toString());
    }
}
