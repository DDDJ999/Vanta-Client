package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.*;

/** Works out from its own pace how long things will last: the bag, the tools, the food and the job. */
final class Eta {
    /** Ticks really spent working, and what was used up in them. Recent minutes count most. */
    private static double worked, slots, wear, blocks, items, food, chests; private static long at;
    private static int lastSlots = -1, lastWear = -1, lastBlocks, lastItems, lastFood = -1, lastChests;
    private static double atHome = 1, wasTrip; private static long leftAt;

    static void reset() { worked = slots = wear = blocks = items = food = chests = 0; lastSlots = lastWear = lastFood = -1; lastBlocks = Dig.mined; lastItems = 0; lastChests = 0; at = 0; bag = tools = job = need = -1; what = ""; }
    private static int wearLeft(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(net.minecraft.tags.ItemTags.PICKAXES) && s.isDamageableItem()) n += Math.max(0, s.getMaxDamage() - s.getDamageValue() - Gear.least); return n; }
    /** Things that never wear out, or run on power */
    private static boolean endless(LocalPlayer p) { return p.getInventory().items.stream().anyMatch(s -> s.is(net.minecraft.tags.ItemTags.PICKAXES) && !s.isDamageableItem() && Gear.works(s)); }

    /** Seconds until each of these, or -1 when it can't tell yet. need = until the player has to step in. */
    static double bag = -1, tools = -1, job = -1, need = -1; static String what = "";
    private static int total() { int n = 0; for (int v : RunLog.haul.values()) n += v; return n; }

    /** Once a second. */
    static void tick(LocalPlayer p) {
        if (!Shift.on || p.tickCount % 20 != 11) return;
        boolean work = Shift.state == Shift.State.WORK && !Fighter.held;
        int s = 36 - Gear.free(p), w = wearLeft(p), f = Gear.food(p), i = bagCount(p) + total(), c = Loot.chests;
        if (work && at != 0) {
            double keep = Math.pow(0.5, 1 / 480.0); // half the weight after eight minutes
            worked = worked * keep + 1; slots *= keep; wear *= keep; blocks *= keep; items *= keep; food *= keep; chests *= keep;
            if (lastSlots >= 0 && s > lastSlots) slots += s - lastSlots; if (lastSlots >= 0 && s < lastSlots) slots -= Math.min(slots, lastSlots - s);
            if (lastWear > w && lastWear - w < 60) wear += lastWear - w; // more than that is a tool put away, not used
            if (Dig.mined > lastBlocks) blocks += Dig.mined - lastBlocks;
            if (i > lastItems && lastItems > 0) items += i - lastItems;
            if (lastFood > f && lastFood - f < 4) food += lastFood - f;
            if (c > lastChests) chests += c - lastChests;
        }
        at = work ? 1 : 0; lastSlots = s; lastWear = w; lastBlocks = Dig.mined; lastItems = i; lastFood = f; lastChests = c;
        if (Shift.state == Shift.State.LEAVE && leftAt == 0) leftAt = System.currentTimeMillis();
        if (work && leftAt != 0) { double t = (System.currentTimeMillis() - leftAt) / 1000.0; atHome = wasTrip == 0 ? t : atHome * 0.6 + t * 0.4; wasTrip = 1; leftAt = 0; }
        work(p);
    }
    private static int bagCount(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && s.getMaxStackSize() > 1 && !Gear.rubble(s)) n += s.getCount(); return n; }

    private static void work(LocalPlayer p) {
        boolean known = worked > 60;
        bag = !known || slots < 0.5 ? -1 : Math.max(0, Gear.free(p) - 2) / (slots / worked);
        // picks still to be made: from the bag on the road, and from the chests when it's home
        double perPick = 250, spare = 0;
        if (Fighter.ROAD.get()) spare += Math.min(Gear.count(p, Items.IRON_INGOT) / 3, 64) * perPick + Gear.count(p, Items.DIAMOND) / 3 * 1561;
        if (Fighter.SMITH.get() && Fighter.GEAR.get()) spare += Craft.stock(Items.IRON_INGOT) / 3 * perPick + Craft.stock(Items.DIAMOND) / 3 * 1561;
        double rate = wear / Math.max(1, worked);
        tools = endless(p) || Shift.loot ? -1 : !known || wear < 3 ? -1 : wearLeft(p) / rate;
        double all = tools < 0 ? -1 : (wearLeft(p) + spare) / rate;
        double eat = !known || food < 0.5 ? -1 : (Gear.food(p) + Craft.foodAtHome()) / (food / worked);
        need = -1; what = "";
        if (all >= 0) { need = all; what = "tools"; }
        if (eat >= 0 && (need < 0 || eat < need)) { need = eat; what = "food"; }
        if (Home.chests().isEmpty() && bag >= 0 && (need < 0 || bag < need)) { need = bag; what = "a chest to unload into"; }
        // trips home take time too, so stretch working time to real time
        double stretch = bag > 0 && !Home.chests().isEmpty() ? 1 + atHome / Math.max(60, bag + 60) : 1;
        if (need >= 0) need *= stretch;
        job = -1;
        if (Shift.build) job = Build.eta(); else if (Craft.active()) job = Craft.eta(p, known && items > 0 ? items / worked : 0.5);
        else if (Shift.hunt && Fighter.HUNT_GOAL.get() > 0) { double done = Hunt.collected(p), per = (Fighter.kills - Hunt.startKills) == 0 ? 0 : done / Math.max(1, seconds()); if (per > 0) job = Math.max(0, Fighter.HUNT_GOAL.get() - done) / per; }
        else if (Shift.loot && Shift.pots == 0 && Shift.yard == 0 && !Shift.hunt) { if (chests > 0.5) job = Loot.left() / (chests / worked); }
        else if (Fighter.GOAL.get() > 0 && known && items > 0) job = Math.max(0, Fighter.GOAL.get() - total()) / (items / worked) * stretch;
        if (Fighter.HOURS.get() > 0) { double t = Math.max(0, Fighter.HOURS.get() * 3600.0 - seconds()); if (job < 0 || t < job) job = t; }
    }
    private static double seconds() { return Math.max(1, (System.currentTimeMillis() - Shift.startedAt) / 1000.0); }
    /** Ores and items an hour, for the menu */
    static int perHour() { return worked < 60 ? 0 : (int) (items / worked * 3600); }

    /** "5m", "1h 20m", "over a day" */
    static String nice(double s) { if (s < 0 || !Double.isFinite(s)) return "?"; long m = Math.round(s / 60); return s < 45 ? "under 1m" : m < 60 ? Math.max(1, m) + "m" : m < 24 * 60 ? m / 60 + "h" + (m % 60 >= 5 ? " " + m % 60 / 5 * 5 + "m" : "") : "over a day"; }
    /** For the corner panel, short. */
    static String line() {
        if (!Shift.on) return "";
        StringJoiner j = new StringJoiner("   ");
        if (job >= 0 && Double.isFinite(job)) j.add((Shift.build ? "Built in about " : Craft.active() ? "This one in " : "Done in ") + nice(job)); else if (Shift.craft && Shift.hunt && Hunt.only != null && net.minecraft.client.Minecraft.getInstance().player != null) j.add(Hunt.search(net.minecraft.client.Minecraft.getInstance().player)); else if (Craft.active() && Shift.state == Shift.State.WORK && Shift.quest != null) j.add("Looking for " + Craft.after());
        if (Shift.state == Shift.State.WORK && bag >= 0 && Double.isFinite(bag) && !Craft.active()) j.add("Bag full in " + nice(bag));
        if (need >= 0 && Double.isFinite(need)) j.add("Can go on alone for " + nice(need));
        return j.length() == 0 ? worked < 60 && Shift.state == Shift.State.WORK ? "Working out how long..." : "" : j.toString();
    }
    static String tip() { return need < 0 ? "Nothing's running out that I can see." : "Can go on alone: how long the tools and the food last, not how long the job takes. It runs out of " + what + " first."; }
}
