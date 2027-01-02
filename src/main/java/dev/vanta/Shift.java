package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.*;

/**
 * Works without supervision: mines a list of blocks, goes home to unload, restock and heal, and comes back.
 * When it's losing it marks the spot in JourneyMap, teleports home, and returns once it's fit again. It never logs out.
 */
final class Shift {
    enum State { WORK, LEAVE, HOME, RETURN, RECOVER, WAIT }

    static boolean on;
    static State state = State.WORK;
    static String why = "", note = "";
    static int trips, escapes;
    static long startedAt;

    /** Things the player brought in the hotbar, which are never put away. */
    private static final Set<Item> own = new HashSet<>();
    static Set<Item> own() { return own; }
    private static String full(LocalPlayer p) { return Gear.spare(p, own).isEmpty() ? "My bag is full of things I'm keeping. Take some out, or set them to throw away on the Items page." : Storage.missed > 0 ? "I couldn't get into " + Storage.missed + " of the chests at home, and the others are full." : "The chests at home are full."; }
    static boolean hurting() { return hurtFor > 0; }
    /** Picks the day's work back up after something in between. */
    static void again(LocalPlayer p) { errand = null; note = ""; Hunt.drop(); if (!loot && !hunt) job(p); }
    private static Set<Item> wanted = Set.of();
    private static final Deque<Long> dangers = new ArrayDeque<>();
    private static final Set<Integer> skip = new HashSet<>();
    private static Home.Spot work, origin, died, before;
    /** Where the shift began, kept while the connection is gone */
    private static Home.Spot firstSpot;
    /** Detours around trouble this shift. Each one goes wider, also after a trip home. */
    private static int dodges;
    private static boolean danger, deadBefore, tried;
    private static int time, tries, idle, hops, batch, waiting, hurtFor, junk;
    /** What was running before an escape, when it wasn't this shift. */
    private static String otherJob = "";
    private static Waypoints.Point otherTrip;

    private static int trash, fightFor, stuckDark, bagUsed, bagAtDeath, inGoo;
    private static boolean noTrash; private static int trashMiss;
    /** Only when the server says it has such a command. It tells everyone which ones they may use. */
    private static boolean noTrash() { if (noTrash) return true; String c = Home.clean(Fighter.TRASH_CMD.get()); if (!c.isEmpty() && Cmds.has(c.split(" ")[0])) return false; noTrash = true; RunLog.add("This server has no /" + c + ", so rubble goes on the ground"); return true; }
    private static final Deque<Long> deaths = new ArrayDeque<>();
    static Home.Spot origin() { return origin; }

    static boolean busy() { return state != State.WORK; }

    // ---------------------------------------------------------------- start and stop

    /** Emptying chests instead of mining. */
    static boolean loot;
    /** Farming mobs. Goes together with loot, which stands for anything that isn't mining. */
    static boolean hunt;
    /** Making something at home and fetching what it takes. */
    static boolean craft;
    /** Building a blueprint */
    static boolean build;
    static void startBuild() {
        var p = Minecraft.getInstance().player; if (p == null) return; if (on) stop("Stopped, to start building.");
        if (!Home.set() || Home.chests().isEmpty() || Home.foreign()) { Fighter.say("Set your home here and add a chest first."); return; }
        loot = true; hunt = false; build = true; Build.begin(); Craft.again(); start(false, true); if (!on) { build = false; return; } Build.keep();
        work = origin = Build.beside(p); wants(); Fighter.say("Building " + Build.print.name + ". I'm packing the first load."); if (Home.spot().near(p, 40)) go(State.HOME); else { leave(p, "packing blocks"); work = Build.spot; }
    }
    /** What to mine for the crafter, instead of the player's own list */
    static List<String> quest; private static List<String> whole, cut;
    static List<String> list() { return quest != null ? quest : new ArrayList<>(Fighter.MINE.get()); }
    private static String kept = "", stocked = "";
    private static boolean craftOnly, dayLoot, dayHunt; private static Home.Spot dayWork, dayOrigin; private static boolean outNow;
    /** Starts on the crafter's orders. Whatever was going on is picked up again afterwards. */
    static void startCraft() {
        var p = Minecraft.getInstance().player; if (p == null || craft || Craft.orders.isEmpty()) return;
        String no = !BaritoneLink.installed() ? "I need Baritone for this." : !Home.set() ? "Set home first." : Home.chests().isEmpty() ? "Add a chest at home first." : null;
        if (no == null && on && pots == 3) no = "I'm sorting the chests. Order it again when I'm done.";
        if (no != null) { Craft.clear(); Fighter.say(no); MenuScreen.say(no); return; }
        if (!on) { boolean pot = false; hunt = false; craftOnly = true; craft = true; start(false, true); if (!on) { craft = false; return; } }
        else craftOnly = false;
        craft = true; quest = null; dayLoot = loot; dayHunt = hunt; dayWork = state == State.WORK && !build ? Home.Spot.of(p) : work; dayOrigin = origin; outNow = false; Craft.failed = false;
        if (yard > 0) Feet.release(); Fighter.dropJob(); Loot.drop(p); Hunt.drop();
        if (state == State.HOME) Craft.begin(); else if (Home.spot().near(p, 40)) go(State.HOME); else leave(p, "crafting");
    }
    /** Back to what it was doing before the order. */
    private static void endCraft(LocalPlayer p) {
        craft = false; quest = null; Hunt.only = null; Craft.quit(); if (dayOrigin != null) origin = dayOrigin;
        if (craftOnly) { wants(); finish = Craft.result.isEmpty() ? "Done crafting." : Craft.result; return; }
        if (build) Storage.begin(); loot = dayLoot; hunt = dayHunt; work = dayWork == null ? work : dayWork; wants();
    }
    private static void wants() { Set<Item> w = new HashSet<>(); Gear.blocks(list()).forEach(b -> w.add(b.asItem())); if (quest != null) w.addAll(Craft.wanted.keySet()); w.addAll(Craft.products); if (build) w.addAll(Build.items()); wanted = w; }
    /** Somewhere to gather things: where it last worked if that's well away from home, otherwise a good walk out. */
    private static Home.Spot field(LocalPlayer p) {
        Home.Spot h = Home.spot(), c = dayWork; if (c == null || c.near(p, 96)) c = Home.Spot.read(Fighter.CHECKPOINT.get());
        if (c != null && c.dim().equals(h.dim()) && Math.hypot(c.pos().getX() - h.pos().getX(), c.pos().getZ() - h.pos().getZ()) > 96 && !Trouble.bad(c)) return c;
        return null;
    }
    /** Unloading for a Baritone job the player started. */
    private static boolean hauling;
    static boolean fetching() { return fetching; }
    /** Only making something the player asked for, so the bag is the player's and gets left alone */
    static boolean order() { return on && craftOnly; }
    /** What was made stays with the player */
    static boolean keeps() { return order() && Fighter.MADE.get() != Fighter.Made.CHEST; }
    static boolean bad(ItemStack s) { return Gear.bad(s, own, wanted); }
    static List<Integer> rubbish(LocalPlayer p) { return Gear.junk(p, own, wanted); }
    /** What still has to be set before it can start: the tab to do that on and what to say, or null. */
    static String[] missing(LocalPlayer p, boolean looting) {
        if (!BaritoneLink.installed()) return new String[]{"work", "I need Baritone for this."};
        if (looting) return hunt && Hunt.mobs().isEmpty() ? new String[]{"farm", "Pick what you need, then press Start."} : null;
        boolean spares = Fighter.GEAR.get() && Home.set() && !Home.chests().isEmpty(); // it can fetch a tool from the chests
        if (Home.foreign()) return new String[]{"work", "Your home is saved for another server."};
        if (!Home.set()) return new String[]{"work", "Where is home? Stand there and press Home is here."};
        if (Fighter.MINE.get().isEmpty()) return new String[]{"blocks", "Pick what to collect, then press Start."};
        if (!spares && !(Fighter.SELF.get() && !Home.chests().isEmpty()) && Gear.mineable(p, Gear.blocks(Fighter.MINE.get())).isEmpty()) return new String[]{"work", "You have no working tool for the blocks on your list."};
        return null;
    }
    /** 0 = not working on pots, 1 = harvesting them until it's stopped, 2 = building a line, 3 = no pots at all but sorting the chests */
    static int pots;
    private static boolean potted;
    /** 0 = neither, 1 = picking crops, 2 = looking after animals. Goes together with loot, like hunting. */
    static int yard;
    static void startCrops() { yard(1); }
    static void startHerd() { yard(2); }
    static void startMove() { hunt = false; loot = true; yard = 3; start(false, true); if (!on) yard = 0; }
    private static void yard(int what) {
        var p = Minecraft.getInstance().player; if (p == null) return;
        String no = !BaritoneLink.installed() ? "I need Baritone for this." : what == 2 && Fighter.HERD.get().isEmpty() ? "Pick an animal first." : null; if (no != null) { Fighter.say(no); MenuScreen.say(no); return; }
        if (on) stop("Stopped."); hunt = false; loot = true; yard = what; if (what == 1) Crops.begin(p); else Herd.begin(p);
        start(false, true); if (!on) { yard = 0; return; } Fighter.say(what == 1 ? "Picking ripe crops within " + Fighter.CROP_RANGE.get() + " blocks and planting them again." : "Looking after the animals around here. I keep " + Fighter.HERD_KEEP.get() + " grown ones of each.");
    }
    /** One tick in the field or the pen. */
    private static boolean yard(LocalPlayer p) {
        if (yard == 3) { String e = Move.tick(p); if (e != null) { Move.quit(p); stop(e); } return true; }
        String end = yard == 1 ? Crops.tick(p) : Herd.tick(p); if (end == null) return true;
        boolean store = Home.set() && !Home.chests().isEmpty(), unload = end.equals("unload"); danger = false;
        if (unload) { if (store) leave(p, "putting things away"); return true; }
        if (store && (!Gear.spare(p, own).isEmpty() || Pack.holding())) { finish = end; Fighter.say(end + " Taking it home."); leave(p, "done farming"); } else giveUp(end);
        return true;
    }
    /** What it's doing, for the memory: empty when it's nothing to carry on with */
    static String kind() { return !on ? "" : build ? "build" : craft && craftOnly ? "craft" : pots > 0 ? "pots" + pots : yard == 1 ? "crops" : yard == 3 ? "move" : yard == 2 ? "herd" : (craft ? dayHunt : hunt) ? "hunt" : (craft ? dayLoot : loot) ? "loot" : "mine"; }
    static String spot(boolean first) { Home.Spot s = first ? craft && dayOrigin != null ? dayOrigin : origin : craft && dayWork != null ? dayWork : work; return s == null ? "" : s.write(); }
    /** Mining again where it was, after a restart */
    static void carry(String at, String first) { hunt = false; fresh(); start(false); move(at, first); }
    static void move(String at, String first) { Home.Spot s = Home.Spot.read(at), o = Home.Spot.read(first); if (!on || s == null) return; BaritoneLink.command("cancel"); work = s; origin = o == null ? s : o; go(State.RETURN); }
    static void startPots() { pots(1); }
    static void buildPots() { pots(2); }
    static void startSort() { pots(3); }
    /** Clears junk out of the chests. look: only see what's there */
    static void startClean(boolean look) { cleanLook = look; pots(7); } private static boolean cleanLook;
    /** Stays at home and keeps what's on the stock list in stock */
    static void startStock() { pots(5); }
    /** Stays home and does what's on the shared board */
    static void startColony() { pots(8); }
    /** Works on the big goal until it's reached */
    static void startGoal() { pots(6); }
    /** To the Enchanting Infuser, for what Infuse was asked to do */
    static void startInfuse() { pots(4); }
    private static void pots(int what) {
        var p = Minecraft.getInstance().player; if (p == null) return;
        String no = what == 8 ? !Colony.on() ? "Switch Colony mode on first." : !Home.set() ? "Set home first." : Home.chests().isEmpty() ? "Add a chest at home first." : null : what == 7 ? Clean.check(p) : what == 6 ? !Home.set() ? "Set home first." : Home.chests().isEmpty() ? "Add a chest at home first." : Goal.wants().isEmpty() ? "Set a goal first." : null : what == 5 ? !Home.set() ? "Set home first." : Home.chests().isEmpty() ? "Add a chest at home first." : Stock.list().isEmpty() ? "Put something on the list first." : null : what == 4 ? Infuse.check(p) : what == 3 ? Sorter.check(p) : !Pots.here() ? "Botany Pots isn't installed." : !Home.set() ? "Set home first." : what == 2 ? Pots.check(p) : !Home.spot().near(p, 64) && !Home.admin(p) ? "Come home first." : null;
        if (no != null) { Fighter.say(no); MenuScreen.say(no); return; }
        if (on) stop("Stopped.");
        loot = true; hunt = false; pots = what; start(false, true); if (!on) { pots = 0; return; }
         if (what == 2) Pots.startBuild(p);
        if (what == 3) Sorter.begin(p); else if (what == 7) { Clean.begin(p, cleanLook); Fighter.say(cleanLook ? "Looking into all chests to see what's junk." : "Clearing out the junk. I'm looking into all chests first."); }
        else if (what == 4) Infuse.begin(); else Fighter.say(what == 8 ? "Working for the colony until you stop me." : what == 6 ? "Working on your goal: " + Goal.names(Goal.wants()) + "." : what == 5 ? "Keeping " + Stock.list().size() + (Stock.list().size() == 1 ? " thing" : " things") + " in stock until you stop me." : what == 2 ? "Building a line of " + Fighter.POT_COUNT.get() + " pots." : "Looking after the pots until you stop me.");
        if (Home.spot().near(p, 64)) go(State.HOME); else leave(p, what == 3 || what >= 5 ? "the chests are at home" : "the pots are at home");
    }
    private static void fresh() { if (on && (build || craft || pots > 0 || yard > 0)) stop("Stopped, to start something else."); }
    static void startLoot() { fresh(); hunt = false; loot = true; start(false, true); }
    static void startHunt() { fresh(); hunt = true; loot = true; start(false, true); }
    static void start() { fresh(); hunt = false; start(false); }
    private static void start(boolean again) { start(again, again && loot); }
    private static void start(boolean again, boolean looting) {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        String[] miss = missing(p, looting);
        if (miss != null) { Fighter.say(miss[1]); Fighter.openMenu(miss[0]); MenuScreen.say(miss[1]); return; }
        loot = looting; hunt &= looting; Hunt.reset(p); Fighter.held = false; hauling = false;
        List<Block> list = Gear.blocks(list());
        Trip.cancel(false);
        if (!again || mine.isEmpty()) mark(p); // after a reconnect the bag also holds what it collected
        Set<Item> w = new HashSet<>(); list.forEach(b -> w.add(b.asItem())); w.addAll(Craft.products); wanted = w;
        if (!again && !build && !craft && pots == 0 && yard == 0) Build.forget(); // something else now, so Resume means that
        on = true; hops = batch = 0;
        if (!again) { dodges = 0; trips = escapes = Storage.stored = 0; startedAt = System.currentTimeMillis(); RunLog.haul.clear(); Trouble.fresh(p); Smith.reset(); Road.reset(); Care.reset(); Solve.reset(); Extras.reset(); Eta.reset(); homeless = trapped = lastStored = 0; deaths.clear(); dangers.clear(); }
        if (!again) { Pack.reset(); Cook.begin(); Stock.begin(); Goal.begin(); Clean.fresh(); kept = stocked = ""; } Pack.none = false; Loot.reset(again);
        trash = fightFor = stuckDark = inGoo = 0; Guard.reset(); Loops.reset(); noTrash = false; trashMiss = 0; Dig.reset();
        RunLog.add("---- shift " + (again ? "resumed" : "started") + ": " + (hunt ? "farming " + Hunt.mobs() : craft ? "crafting" : pots == 3 ? "sorting the base" : pots == 4 ? "enchanting" : pots == 7 ? "cleaning out the chests" : pots == 8 ? "working for the colony" : pots == 5 ? "keeping things in stock" : pots == 6 ? "working on the goal" : pots > 0 ? "botany pots" : yard == 3 ? "moving house" : yard > 0 ? "the farm" : loot ? "looting" : list.size() + " kinds of blocks") + ", home " + Fighter.HOME_POS.get());
        skip.clear(); died = null; danger = false; note = "";
        work = origin = Home.Spot.of(p);
        tune(); if (!again) Mix.reset(p);
        go(State.WORK);
        if (craft || build) { }
        else if (yard > 0) { }
        else if (pots == 0 && hunt) Fighter.say(Fighter.STAY.get() ? "Farming from this spot." : "Farming mobs. I'll leave animals within 64 blocks of home alone.");
        else if (pots == 0 && loot) Fighter.say("Looking for loot chests within " + Fighter.LOOT_RANGE.get() + " blocks." + (Home.set() && !Home.chests().isEmpty() ? "" : " There's no home chest set, so I'll stop when I'm full."));
        else if (pots == 0 && Home.chests().isEmpty()) Fighter.say("I have no chest to unload into, so I'll stop when the bag is full. Look at one at home and type /vanta chest.");
        if (!loot) Fighter.say("Working. If it gets dangerous I'll go home, heal and come back. /vanta stop ends it.");
        if (!craft && !build) Fighter.put(Fighter.CHECKPOINT, work.write());
        if (craft || build) return;
        if (pots == 0 && yard == 0 && !again && Fighter.GEAR.get() && Home.set() && !Home.chests().isEmpty() && (noTool(p) || Gear.lacking(p) && System.currentTimeMillis() - lastLook > 30 * 60_000)) {
            lastLook = System.currentTimeMillis(); Fighter.say("I'm missing some gear, so I'm checking the chests at home first."); leave(p, "fetching gear"); return; }
        job(p);
    }
    private static long lastLook;
    private static boolean fetching;
    /** Goes home for armor, tools, food and whatever is marked to bring, and comes straight back. */
    static void gearUp() {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        if (!Home.set() || Home.chests().isEmpty()) { Fighter.say("Set your home and add a chest first."); Fighter.openMenu("work"); return; }
        if (state != State.WORK) { Fighter.say("I'm already " + describe() + "."); return; }
        if (!on) { mark(p); wanted = Set.of(); otherTrip = Trip.goal; otherJob = BaritoneLink.working() ? BaritoneLink.job : ""; fetching = true; }
        danger = false; Fighter.say("Getting gear from home.");
        leave(p, "fetching gear");
    }
    /** What was in the bag at the start, and how many: that much of it is never put away. When looting only the hotbar counts, plus bags, charms and named things. */
    static final Map<Item, Integer> mine = new HashMap<>();
    private static void mark(LocalPlayer p) {
        mine.clear(); for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (!s.isEmpty() && (i < 9 || !loot || craft && craftOnly || Gear.precious(s))) mine.merge(s.getItem(), s.getCount(), Integer::sum); }
        own.clear(); for (int i = 0; i < 9; i++) { ItemStack s = p.getInventory().getItem(i); if (!s.isEmpty() && !Gear.common(s.getItem()) && !Eater.safe(p, s) && !(s.getItem() instanceof BlockItem)) own.add(s.getItem()); } }
    /** The player typed a mine command and the bag is full: empty it at home and carry on. */
    static void unloadFor(LocalPlayer p) {
        if (!BaritoneLink.job.startsWith("mine") || !Home.set() || Home.chests().isEmpty() || Gear.free(p) > 1 || Home.spot().near(p, 48) || p.containerMenu != p.inventoryMenu) return;
        mark(p); wanted = new HashSet<>(); for (Block b : Gear.blocks(Arrays.asList(BaritoneLink.job.split("\\s+")))) wanted.add(b.asItem());
        otherJob = BaritoneLink.job; otherTrip = null; danger = false; noTrash = bring = false; trash = 0; hauling = true;
        Fighter.say("Your bag is full, so I'm unloading at home and coming back.");
        leave(p, "the bag is full");
    }
    /** Takes these things home and puts them away. What was in the bag before stays. */
    static void bring(LocalPlayer p, Map<Item, Integer> things) { boolean l = loot; loot = false; mark(p); loot = l; things.forEach((i, n) -> mine.computeIfPresent(i, (k, v) -> v > n ? v - n : null)); wanted = new HashSet<>(things.keySet()); own.removeAll(things.keySet()); Pack.none = false; escape(p, "you asked", false); hauling = bring = true; noTrash = false; trash = 0; Storage.begin(); }
    static boolean hauling() { return hauling; }
    private static boolean bring; static boolean bringing() { return bring && hauling; }
    /** Goes back to the last checkpoint, also after the game was closed. */
    static void resumeLast() { resumeLast(false); }
    static void resumeLast(boolean again) {
        Home.Spot s = Home.Spot.read(Fighter.CHECKPOINT.get());
        var p = Minecraft.getInstance().player;
        if (Home.foreign()) { Fighter.say("That spot is on another server."); return; }
        int was = again ? pick : 0; pick = 0;
        if (!again && !on && p != null) { Build.Saved b = Build.looked(p); if (b != null) { String r = Build.goOn(p, b); if (!build) Fighter.say(r); return; } } // it's looking at what it should go on with
        if (was == 7 || !again && !on && Goal.unfinished()) { startGoal(); return; }
        if (!again && !on && Memo.open() != null) { Memo.resume(); return; }
        if (was == 1 && Build.print != null && Build.site != null && Build.site.here(p)) { startBuild(); return; }
        if (was == 1 || !again && !on) { String b = Build.recall(); if (b == null) { startBuild(); return; } if (!b.isEmpty()) Fighter.say(b); else if (was == 1) Fighter.say("I was building, but I can't pick that up from here."); if (was == 1) return; }
        if (was == 2) { startPots(); return; }
        if (was == 6) { Fighter.say("I was busy with the chests or the pots at home when the connection went. Start that again from the menu."); return; }
        if (was == 4) { startCrops(); return; } if (was == 5) { startHerd(); return; }
        if (was == 3) { if (!Craft.orders.isEmpty()) startCraft(); return; }
        if (s == null) { Fighter.say("There's no saved spot yet."); return; }
        start(again);
        if (!on) return;
        BaritoneLink.command("cancel");
        work = s; origin = again && firstSpot != null ? firstSpot : s; firstSpot = null; // the work area stays where it was
        go(State.RETURN); if (again && !Craft.orders.isEmpty()) startCraft();
    }
    /** What it was in the middle of when the connection went: 1 building, 2 pots, 3 an order */
    private static int pick;
    /** Comes home, unloads and goes back, without any danger. */
    /** Home with everything that's in the backpack */
    static void dump() { var p = Minecraft.getInstance().player; if (p == null) return; if (!Home.set() || Home.chests().isEmpty()) { Fighter.say("Set home and add a chest first, so I know where to put it."); return; } if (on && state != State.WORK) { Pack.all = true; return; } Pack.none = bring = false; if (on) { Pack.all = true; comeHome(); } else { boolean l = loot; loot = false; mark(p); loot = l; wanted = Set.of(); escape(p, "you asked", false); hauling = true; noTrash = false; trash = 0; Pack.all = true; Storage.begin(); } }
    static void comeHome() {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        if (!Home.set()) { String c = Cmds.home(); if (!c.isEmpty() && Cmds.has(c.split(" ")[0])) { Fighter.say("I don't know your home yet, so I'm using /" + c + "."); p.connection.sendCommand(c); } else Fighter.say("Where is home? Stand there and press Home is here."); return; }
        if (!on && Home.spot().near(p, 6)) { Fighter.say("You're home."); return; }
        if (!on) { escape(p, "you asked", false); return; }
        if (state != State.WORK) { Fighter.say("I'm already " + describe() + "."); return; }
        danger = false;
        Fighter.say("Coming home to unload.");
        leave(p, "you asked");
    }
    static void stop(String because) {
        Build.cancelAsk(); boolean asked = because.startsWith("Stopped") || because.endsWith("told me to stop.");
        if (asked && !Routine.changing) { Routine.end("stopped"); if (Build.until > 0) { Build.until = 0; Memo.done(); } } if (!on && !busy()) { if (asked) Fighter.unguard(); return; } if (on) Memo.done(); if (asked && !Routine.changing) { Routine.end("stopped"); Build.until = 0; } Colony.stopped();
        if (asked) Fighter.guardOn();
        boolean was = on; String sum = summary(); if (!because.equals(Craft.result)) Craft.clear();
        reset();
        if (Eater.eating) Eater.stop(Minecraft.getInstance().player);
        BaritoneLink.command("cancel");
        if (was) { RunLog.add("---- shift ended: " + because + " " + sum + " " + haul()); Fighter.say(because + (because.isEmpty() || sum.isEmpty() ? "" : " ") + sum); }
    }
    static String summary() { return craft || build || pots > 0 ? "" : (yard == 3 ? "" : yard > 0 ? (yard == 1 ? Crops.line() : Herd.line()).replace("   ", ", ") + ", " : hunt ? Fighter.kills - Hunt.startKills + " kills, " : loot ? Loot.chests + " chests emptied, " : "") + trips + " trips home, " + Storage.stored + " items stored, " + escapes + " escapes."; }
    /** "340 Diamond, 212 Raw Iron" */
    static String haul() { StringJoiner j = new StringJoiner(", "); RunLog.best(5).forEach(e -> j.add(e.getValue() + " " + e.getKey().getDescription().getString())); return j.toString(); }
    static void reset() { landing = taking = false; Inside.quit(); if (yard == 3) Move.quit(Minecraft.getInstance().player); if (yard > 0) { yard = 0; Feet.release(); } leaving = false; outside = 0; brave = false; Stacks.quit(); if (pots == 3) { if (Minecraft.getInstance().player != null) Storage.dropUse(Minecraft.getInstance().player); Sorter.quit(); } if (pots == 7) Clean.quit(Minecraft.getInstance().player); Infuse.quit(Minecraft.getInstance().player); Mend.quit(); Melt.begin(); Terrain.giveBack(); Gear.told = -1; craft = craftOnly = false; quest = null; Build.stop(); build = false; rtpWait = 0; outNow = false; Hunt.only = null; Mix.drop(); Learn.save(); Care.stopped(); if (pots == 2) Pots.endBuild(); else Pots.release(); pots = 0; trash = 0; Pack.abort(); hauling = fetching = false; Fighter.held = false; on = false; state = State.WORK; danger = false; otherJob = ""; otherTrip = null; why = ""; errand = null; finish = ""; note = ""; }
    /** Ends the shift but stays where it is, for problems the player has to solve. */
    /** Home, unload, and that's it */
    static void wrapUp(String because) { var p = Minecraft.getInstance().player; if (!on || p == null) return; if (state == State.WORK && Home.set() && !Home.chests().isEmpty()) { finish = because; danger = false; leave(p, "time for the next thing"); } else if (state == State.HOME && pots > 0) stop("Stopped."); else finish = because; }
    private static void giveUp(String because) { if (because.startsWith("Time for the next")) { stop(because); return; } if (on) RunLog.discord("I stopped. " + because + " " + summary() + (RunLog.haul.isEmpty() ? "" : "\nHaul: " + haul())); stop(because); note = because; Trip.guard = true; Report.auto("stopped: " + because); }

    /** What could still be done about it from home */
    private static List<Solve.Way> ways(LocalPlayer p) {
        List<Solve.Way> l = new ArrayList<>(); boolean store = !Home.chests().isEmpty() && !craft && !build; long t = p.level().getDayTime() % 24000;
        if (store && Fighter.SELF.get()) {
            int wheat = Craft.stock(Items.WHEAT) + Craft.bag(p, Items.WHEAT) + 9 * (Craft.stock(Items.HAY_BLOCK) + Craft.bag(p, Items.HAY_BLOCK)); if (wheat >= 3) l.add(new Solve.Way("bake_bread", "bake " + Math.min(32, wheat / 3) + " bread from what's in the chests, needs no furnace", () -> order(Items.BREAD, Math.min(32, wheat / 3), "cooking")));
            for (Item[] m : Hunger.MEATS) { int n = Craft.stock(m[1]) + Craft.bag(p, m[1]); if (n > 0) { l.add(new Solve.Way("cook_meat", "cook " + n + " " + Craft.name(m[1]).toLowerCase(Locale.ROOT) + ", needs a furnace", () -> order(m[0], n, "cooking"))); break; } }
            if (Gear.food(p) < 8) l.add(new Solve.Way("hunt_for_food", "go out and hunt animals for meat", () -> order(Items.COOKED_BEEF, 8, "getting food")));
            if (Gear.best(p, 0) == 0 || noTool(p)) l.add(new Solve.Way("make_pickaxe", "make a new pickaxe, and get wood and stone for it if needed", () -> Care.pick(p, true) && order(null, 0, "")));
            if (!Gear.armed(p)) l.add(new Solve.Way("make_sword", "make a stone sword", () -> order(Items.STONE_SWORD, 1, "making a weapon")));
            if (Craft.stock(Items.IRON_INGOT) >= 24) l.add(new Solve.Way("make_armor", "make iron armor from the iron in the chests", () -> { Craft.need(Items.IRON_LEGGINGS, 1, "making armor"); return order(Items.IRON_CHESTPLATE, 1, "making armor"); }));
        }
        if (p.level().dimensionType().hasSkyLight() && t > 12000 && t < 23000) l.add(new Solve.Way("wait_for_day", "stay home until the morning", () -> rest((int) (23500 - t), "waiting for the morning")));
        if (p.getHealth() < p.getMaxHealth() * 0.9f && Gear.food(p) > 0) l.add(new Solve.Way("rest", "stay home for two minutes, eat and heal", () -> rest(2400, "resting")));
        if (!craft && !build && pots == 0 && yard == 0 && work != null && !work.near(p, 64)) l.add(new Solve.Way("work_near_home", "leave that place alone and start again close to home", () -> { Trouble.add(work, 2); work = Home.Spot.of(p); danger = false; go(State.RETURN); return true; }));
        l.add(new Solve.Way("stop", "stop and wait for the player", () -> false)); return l;
    }
    private static boolean order(Item i, int n, String why) { if (i != null) Craft.need(i, n, why); danger = false; startCraft(); return craft; }
    private static boolean rest(int ticks, String what) { danger = false; go(State.WAIT); waiting = ticks; note = what; return true; }
    private static boolean solve(LocalPlayer p, String key, String problem) { return on && Solve.think(p, key, problem, ways(p)); }

    private static boolean wary;
    /** Baritone counts cows and villagers as mobs to stay away from too, which can close a pen or a village to it. So that's only on while something dangerous is about. */
    private static void wary(LocalPlayer p) {
        boolean now = yard != 2 && !p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48, 24, 48), x -> x.isAlive() && Fighter.hostile(x)).isEmpty();
        if (now != wary && Terrain.lend("mobAvoidanceCoefficient", now ? 2.5 : 1.0)) wary = now;
    }
    private static void tune() {
        for (String s : new String[]{"itemSaver", "avoidance", "allowInventory", "autoTool"}) if (!Terrain.lend(s, true)) BaritoneLink.command("set " + s + " true");
        // plan around spawners and mobs much harder than Baritone does by itself
        wary = true;
        for (String[] s : new String[][]{{"mobSpawnerAvoidanceCoefficient", "6.0"}, {"mobAvoidanceCoefficient", "2.5"}}) if (!Terrain.lend(s[0], Double.valueOf(s[1]))) BaritoneLink.command("set " + s[0] + " " + s[1]);
        if (!Terrain.lend("mobSpawnerAvoidanceRadius", 18)) BaritoneLink.command("set mobSpawnerAvoidanceRadius 18");
        Gear.told = -1; Gear.saving(Minecraft.getInstance().player);
    }

    /** Gives Baritone the next part of the list. Chat commands are short, so the hidden-class build gets it in pieces. */
    private static boolean fewer;
    private static boolean job(LocalPlayer p) {
        if (loot) return true;
        List<Block> can = Gear.mineable(p, Gear.blocks(list()));
        if (can.isEmpty()) return false;
        if (on && Base.near(p)) { leaveBase(p); return true; }
        if (on && !Base.held() && Boolean.FALSE.equals(Terrain.flag("allowBreak"))) { RunLog.add("Baritone wasn't allowed to break blocks, switched that on"); Terrain.lend("allowBreak", true); }
        List<Block> rest = can.stream().filter(b -> !Mix.skipped(b)).toList(); if (!rest.isEmpty()) can = rest;
        int all = can.size(); if (quest != null) can = Mix.woods(p, can); fewer = can.size() < all;
        Dig.protect(p);
        if (Fighter.SPAWNERS.get() == Guard.Spawners.BREAK) { can = new ArrayList<>(can); can.add(net.minecraft.world.level.block.Blocks.SPAWNER); }
        int max = BaritoneLink.guessing() ? 220 : 6000;
        List<String> parts = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (Block x : can) {
            String id = BuiltInRegistries.BLOCK.getKey(x).toString();
            if (b.length() + id.length() + 1 > max) { parts.add(b.toString()); b.setLength(0); }
            b.append(' ').append(id);
        }
        parts.add(b.toString());
        BaritoneLink.command("mine" + parts.get(Math.floorMod(batch++, parts.size())));
        idle = 0;
        return true;
    }

    // ---------------------------------------------------------------- danger

    private static final float[] recentHits = new float[60];
    private static float lastTotal = -1, biggest;
    private static int bigFor, tick; private static boolean brave; private static long hungryAt;

    /** Why it isn't safe to stay, or null. */
    static String threat(LocalPlayer p) {
        float now = p.getHealth() + p.getAbsorptionAmount(), hit = lastTotal < 0 ? 0 : Math.max(0, lastTotal - now);
        lastTotal = now;
        recentHits[tick++ % 60] = hit;
        if (hit > 0) hurtFor = 100; else if (hurtFor > 0) hurtFor--;
        if (hit > biggest || bigFor <= 0) { biggest = hit; bigFor = 200; } else bigFor--;
        float recent = 0; for (float x : recentHits) recent += x;
        String place = place(p);
        if (place != null || hurtFor == 0) return place;
        if (on && Hunger.brave(p)) { if (!brave) { brave = true; RunLog.add("I have no food, and this server keeps my things if I die, so I'm carrying on at " + (int) p.getHealth() + " health"); } return null; }
        brave = false;
        boolean wasting = p.hasEffect(MobEffects.WITHER) || p.hasEffect(MobEffects.POISON);
        float limit = Math.max(Fighter.FLEE_HEALTH.get(), p.getMaxHealth() * (wasting ? 0.65f : 0.4f)); if (on && !wasting && leftWith > 0 && leftWith <= limit + 3 && Hunger.starving(p)) limit = Math.max(4, leftWith - 3); // it went out for food like this: turning back at once would only go round in circles
        if (now <= limit) return wasting ? "poison or wither" : "low health";
        // several mobs around it can all land a hit before it gets away
        int around = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(2.5), e -> e != p && Fighter.hostile(e)).size();
        if (biggest * 1.3f * Math.max(1, Math.min(3, around)) >= now) return around > 1 ? around + " mobs hitting too hard" : "one more hit like that would kill me";
        if (recent >= p.getMaxHealth() * 0.4f && recent * 1.2f >= now) return "losing health too fast";
        return null;
    }
    /** Somewhere that kills no matter how healthy the player is. */
    private static String place(LocalPlayer p) {
        if (p.isInLava() && !p.hasEffect(MobEffects.FIRE_RESISTANCE) && !p.fireImmune()) return "lava";
        if (p.getAirSupply() < 60 && p.isUnderWater()) return "drowning";
        deep = p.getY() < p.level().getMinBuildHeight() - 4 ? deep + 1 : 0; if (deep > (hurtFor > 0 ? 0 : Go.moving() ? 300 : 80)) return "falling into the void"; // after a teleport the land can be late, and it only looks like falling
        if (p.isInPowderSnow && p.getTicksFrozen() > 40) return "powder snow";
        var f = p.level().getFluidState(p.blockPosition()); // acid, molten metal and other modded fluids
        inGoo = !f.isEmpty() && !f.is(net.minecraft.tags.FluidTags.WATER) && !f.is(net.minecraft.tags.FluidTags.LAVA) ? inGoo + 1 : 0;
        if (inGoo > (hurtFor > 0 ? 2 : 60)) return "stuck in " + f.getType().getFluidType().getDescription().getString();
        return null;
    }
    /** The Deep Dark: a Warden kills through any armor, so go before one is called. */
    private static String dark(LocalPlayer p) {
        if (Fighter.BOSS_HEALTH.get() == 0) return null;
        if (p.hasEffect(MobEffects.DARKNESS)) return "a Warden may be coming";
        for (BlockPos b : BlockPos.withinManhattan(p.blockPosition(), 7, 4, 7)) if (p.level().getBlockState(b).is(net.minecraft.world.level.block.Blocks.SCULK_SHRIEKER)) return "a sculk shrieker is close";
        return null;
    }
    /** A mob far too strong to take on alone. */
    private static String boss(LocalPlayer p) {
        if (Fighter.BOSS_HEALTH.get() == 0) return null;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(20), e -> e != p && e.getMaxHealth() >= Fighter.BOSS_HEALTH.get() && Fighter.hostile(e)))
            if (p.hasLineOfSight(e)) return e.getName().getString() + " nearby";
        return null;
    }

    /** Runs first every tick. */
    static void watch(LocalPlayer p, boolean working) {
        if (deadBefore) { deadBefore = false; lastTotal = -1; }
        String t = threat(p);
        if (t == null && on && tick % 10 == 0) t = boss(p);
        int weight = 2; // once is enough: work somewhere else after this
        if (state == State.WORK && on) {
            if (t == null && tick % 20 == 0 && (t = dark(p)) != null) weight = 2;
            if (Dig.sinceMined < 20) fightFor = 0; else if (Fighter.fighting) fightFor++;
            if (t == null && fightFor > 1200) { t = "the fighting never ends here"; weight = 2; }
        }
        if (tick % 10 == 0) bagUsed = 36 - Gear.free(p);
        if (on && tick % 20 == 0) wary(p);
        if (state == State.LEAVE) { leaving(p); return; }
        if (!Fighter.ESCAPE.get() || !Home.set() || t == null || !on && !working && !Trip.on()) return;
        if (state == State.HOME || state == State.WAIT) { // hurt at home: fight there, there's nowhere better to go
            if (p.containerMenu != p.inventoryMenu) { Infuse.rescue(p); p.closeContainer(); closedAt = tick; if (craft || Infuse.busy()) Storage.drop(p); }
            return;
        }
        // hurt while looking around after coming back counts just as much, or it would keep coming back here
        if (on && (state == State.WORK || state == State.RETURN && work != null && work.near(p, 48))) { fightFor = 0; Trouble.add(Home.Spot.of(p), weight); }
        escape(p, t, true);
    }
    /** resume = go back and carry on with whatever was running */
    static void escape(LocalPlayer p, String because, boolean resume) {
        danger = resume; if (resume) escapes++;
        long now = System.currentTimeMillis();
        dangers.addLast(now);
        while (!dangers.isEmpty() && now - dangers.peekFirst() > 20 * 60_000) dangers.removeFirst();
        Home.Spot s = Home.Spot.of(p);
        if (resume) Waypoints.save("Vanta danger", new Home.Spot(s.dim(), s.pos().above(2)), 0xFF4040); // JourneyMap 6 keeps only one marker per block
        if (!on) { otherTrip = Trip.goal; otherJob = Trip.on() || !resume ? "" : BaritoneLink.job; if (!resume) otherTrip = null; }
        if (resume && on) Eyes.picture().thenAccept(b -> Eyes.trouble(b, "fled: " + because)); // what danger looks like
        if (resume) Fighter.say("Danger: " + because + ". I marked the spot and I'm going home.");
        leave(p, because);
    }
    private static void leave(LocalPlayer p, String because) {
        why = because; if (build) Terrain.giveBack("allowBreak", "allowPlace", "buildInLayers", "buildIgnoreDirection", "buildIgnoreExisting", "maxFallHeightNoWater"); // on the way for more it has to be able to dig again
        if (state == State.WORK && (!build || craft)) work = Home.Spot.of(p);
        Waypoints.save("Vanta work spot", work, 0x40C0FF);
        if (on && !craft) Fighter.put(Fighter.CHECKPOINT, work.write());
        if (!Home.admin(p) && !backCommand().isEmpty() && !(craft && (quest != null || Hunt.only != null)) && backCommand().startsWith("home ")) p.connection.sendCommand("set" + backCommand());
        leaving = false; Road.reset(); errand = null; errandItem = 0; trash = 0; Pack.abort(); Loot.drop(p); Hunt.drop(); Fighter.held = false; Mix.drop(); rtpWait = 0;
        if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        Fighter.dropJob(); Mend.quit(); Melt.quit(p); Infuse.quit(p);
        if (craft && quest != null && !because.equals("stuck") && !danger) for (Item i : Craft.wanted.keySet()) if (Craft.got(p, i) > 0) Go.found(i, Home.Spot.of(p));
        go(State.LEAVE);
        leaving(p);
    }
    private static String backCommand() { return Home.clean(Fighter.BACK_CMD.get()); }
    private static void go(State s) { if (s != state) RunLog.add(switch (s) { case WORK -> "Working"; case LEAVE -> "Leaving: " + why; case HOME -> "At home"; case RETURN -> "Going back"; case RECOVER -> "Fetching gear"; case WAIT -> "Waiting for things to calm down"; }); if (s == State.RETURN) { var q = Minecraft.getInstance().player; leftWith = q == null ? 0 : q.getHealth(); } state = s; hopeless = false; time = tries = 0; tried = false; before = null; arrive = 0; if (s == State.HOME) { outNow = false; crowded = 0; if (craft) Craft.begin(); slept = melted = infused = false; Melt.begin(); Infuse.begin(); Storage.begin(); dressing = dressAt = healAt = 0; potted = false; Pots.harvested = 0; Pots.begin(); } }

    /** True once the last teleport command moved the player. */
    private static boolean moved(LocalPlayer p) { return before != null && (!before.here(p) || before.pos().distSqr(p.blockPosition()) > 12 * 12); }

    /** Keeps asking to go home. Fighting and eating carry on meanwhile. */
    private static void leaving(LocalPlayer p) {
        Home.Spot h = Home.spot();
        if (h == null) { go(State.WORK); return; }
        if (h.near(p, !on && why.equals("you asked") ? 5 : 40)) { go(State.HOME); return; } // somebody who presses Home a few houses away wants to be brought there
        if (moved(p)) before = null; // somewhere else, such as spawn
        if (time++ % 30 != 0) return;
        before = Home.Spot.of(p); int n = tries++, most = Fighter.DEATHS.get();
        if (on && most > 0 && deaths.size() >= most + 2 && System.currentTimeMillis() - deaths.peekFirst() < 30 * 60_000) { giveUp("I died " + deaths.size() + " times and can't get home, so I'm stopping here."); return; }
        if (n > (h.here(p) ? 3 * PATIENCE : PATIENCE)) { if (on) giveUp("I couldn't get home, whatever I tried."); else reset(); return; }
        if (Home.admin(p)) { if (n < 10) { Home.teleport(p, h); return; } n -= 10; } // no answer to that: like everybody else then
        // home first; if it's still cooling down and this is an emergency, spawn is better than staying
        if (n % 2 == 1 && danger && !tried && hurtFor > 0) { p.connection.sendCommand("spawn"); if (n > 4) tried = true; return; }
        if (n < 6 || n % 10 == 0) { String c = Cmds.home(); if (c.isEmpty()) { if (n == 0) { tries = 9; n = 8; } } else p.connection.sendCommand(c); }
        if (n == 8) {
            Fighter.say("I couldn't teleport home, probably because it's cooling down. " + (h.here(p) ? "Walking instead." : "I'll keep trying."));
            if (h.here(p)) goTo(h.pos());
        } else if (n > 8 && n % 40 == 0 && h.here(p)) goTo(h.pos());
    }

    // ---------------------------------------------------------------- short detours while working

    private static BlockPos errand;
    private static int errandTime, lazy, errandItem;
    private static int arrive;
    private static void goTo(BlockPos b) { BaritoneLink.command("goto " + b.getX() + " " + b.getY() + " " + b.getZ()); }

    private static boolean crowd(LocalPlayer p) { return !p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(16, 6, 16), e -> e != p && Fighter.hostile(e) && p.hasLineOfSight(e)).isEmpty(); }

    /** Goes after an archer just out of reach, or picks up a drop Baritone doesn't recognise. */
    private static boolean errands(LocalPlayer p) {
        if (taking) { if (Base.near(p) && Inside.tick(p, Gear.mineable(p, Gear.blocks(list())))) return true; taking = false; Inside.quit(); note = ""; job(p); return true; }
        if (errand != null) {
            if (leaving && !Base.near(p)) { leaving = false; errand = null; note = ""; outside = 0; if (work != null && work.near(p, 200)) work = Home.Spot.of(p); RunLog.add("Outside the base now"); BaritoneLink.command("cancel");
                long t = System.currentTimeMillis(); if (t - outAt > 300_000 || Dig.mined != outMined) outs = 0; outAt = t; outMined = Dig.mined; Home.Spot h = Home.spot(); // out for the fourth time without having mined anything: what's around here only leads back in
                if (++outs >= (wayOut == null ? 3 : 5) && h != null && h.here(p) && !craft) { double a = Math.atan2(p.getZ() - h.pos().getZ(), p.getX() - h.pos().getX()) + (outs % 2 == 0 ? 1 : -1) * 0.8 * (outs / 4), r = Fighter.BASE_SIZE.get() + 50 + 15 * Math.min(outs, 8); note = "getting well away from the base"; roam(p, h.pos().offset((int) (Math.cos(a) * r), 0, (int) (Math.sin(a) * r)), 2400); work = Home.Spot.of(p); return true; }
                job(p); return true; }
            lazy = BaritoneLink.working() || BaritoneLink.guessing() ? 0 : lazy + 1;
            var thing = errandItem == 0 ? null : p.level().getEntity(errandItem);
            if (thing != null && thing.isAlive() && --errandTime > 0) { // stay until it's really picked up
                if (lazy > 10 && !BaritoneLink.guessing() || errandTime % 60 == 0) { lazy = 0; goTo(thing.blockPosition()); }
                return true;
            }
            if (errandItem == 0 && --errandTime > 0 && lazy < 40 && p.position().distanceTo(Vec3.atBottomCenterOf(errand)) > 1.3) return true;
            boolean stuckIn = leaving; leaving = false; errand = null; errandItem = 0; note = "";
            if (stuckIn && Base.near(p) && ++outside >= 6) { outside = 0; if (Home.admin(p) && !p.level().dimensionType().hasCeiling()) { RunLog.add("No way out on foot without digging, so I'm teleporting outside"); Base.jump(p, Base.out(p, null)); errand = p.blockPosition(); errandTime = 60; leaving = true; note = "stepping outside"; return true; } giveUp("I can't find a way out of your base without digging. Is a door locked or blocked? Or start me outside."); return true; }
            BaritoneLink.command("cancel");
            job(p);
            return true;
        }
        // with the Pickaxe Heater ores drop as ingots, and Baritone only picks up what the ore itself gives
        if (tick % 4 == 0 && Extras.heater(p) && Gear.free(p) > 0 && Dig.digging() == null && !Extras.holding()) for (ItemEntity i : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6, 4, 6), i -> i.getAge() > 8 && !skip.contains(i.getId()) && smelted(i.getItem().getItem()))) {
            if (Base.inside(p.level(), i.blockPosition())) continue; skip.add(i.getId()); detour(i.blockPosition(), 80); errandItem = i.getId(); note = "picking up"; return true;
        }
        if (tick % 10 != 0) return false;
        if (hurtFor > 60) for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(14, 4, 14), Fighter::attacked))
            if (!(e instanceof FlyingMob) && Math.abs(e.getY() - p.getY()) < 4 && p.hasLineOfSight(e)) return detour(e.blockPosition(), 80);
        // better gear lying around is worth a walk
        for (ItemEntity i : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(16, 6, 16), i -> i.getAge() > 20 && !skip.contains(i.getId()) && Gear.upgrade(p, i.getItem()))) {
            if (!p.hasLineOfSight(i) || Gear.free(p) == 0) continue;
            skip.add(i.getId()); Fighter.say("I see a better " + i.getItem().getHoverName().getString() + ", getting it.");
            detour(i.blockPosition(), 300); errandItem = i.getId(); return true;
        }
        for (ItemEntity i : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(5, 3, 5), i -> i.getAge() > 60 && !skip.contains(i.getId()))) {
            if (Gear.BUILDING.contains(i.getItem().getItem()) || !p.hasLineOfSight(i) || Gear.free(p) == 0) continue;
            skip.add(i.getId());
            detour(i.blockPosition(), 100); errandItem = i.getId(); return true;
        }
        if (skip.size() > 500) skip.clear();
        return false;
    }
    private static boolean leaving, taking; private static int outside, outs, outMined; private static BlockPos wayOut; private static long outAt; static int PATIENCE = 400;
    /** Nothing gets dug in the base, so the first thing is to walk out of it. */
    private static void leaveBase(LocalPlayer p) {
        if (!leaving && !hunt && !loot && !build && Inside.tick(p, Gear.mineable(p, Gear.blocks(list())))) { taking = true; BaritoneLink.command("cancel"); return; }
        BlockPos to = hunt || loot || build || quest == null && craft || outside > 1 || outs > 4 ? null : Base.goal(p, Set.copyOf(Gear.mineable(p, Gear.blocks(list())))); wayOut = to;
        BlockPos b = to != null ? Base.toward(p, to) : Base.out(p, work != null ? work : Home.Spot.read(Fighter.CHECKPOINT.get())); if (!leaving) note = "walking out of the base first"; leaving = true;
        errand = b; errandItem = 0; errandTime = 1200; lazy = 0; BaritoneLink.command("cancel"); BaritoneLink.command("goto " + b.getX() + " " + b.getZ());
    }
    private static Set<Item> hot = Set.of(); private static List<String> hotFor;
    /** What the ores on the list turn into with the heater */
    private static boolean smelted(Item i) {
        List<String> l = list(); if (!l.equals(hotFor) && Worth.ready()) { hotFor = l; Set<Item> h = new HashSet<>(), raw = new HashSet<>(); Set<String> g = new HashSet<>(); for (Block b : Gear.blocks(l)) if (Places.ore(b)) { raw.add(b.asItem()); g.add(Mix.group(b)); } for (Item x : BuiltInRegistries.ITEM) if (Worth.raw(x) && g.stream().anyMatch(k -> Mix.drop(x, k))) raw.add(x); for (Item x : raw) { ItemStack m = Worth.melted(x); if (!m.isEmpty()) h.add(m.getItem()); } hot = h; }
        return hot.contains(i);
    }
    /** A long way off: any height will do, or it would dig through caves and lava to come out at just this one. */
    private static boolean roam(LocalPlayer p, BlockPos b, int ticks) { if (Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ()) < 40) return detour(b, ticks); errand = b; errandItem = 0; errandTime = ticks; lazy = 0; BaritoneLink.command("cancel"); BaritoneLink.command("goto " + b.getX() + " " + b.getZ()); return true; }
    private static boolean detour(BlockPos b, int ticks) { errand = b; errandItem = 0; errandTime = ticks; BaritoneLink.command("cancel"); goTo(b); return true; }

    // ---------------------------------------------------------------- the working day

    /** Runs on ticks when it isn't fighting or eating. Returns true if it's using the player. */
    static boolean tick(LocalPlayer p) {
        if (!on && !busy()) return false;
        keepTotem(p);
        switch (state) {
            case WORK -> { return working(p); }
            case HOME -> atHome(p);
            case RETURN -> returning(p);
            case RECOVER -> recovering(p);
            case WAIT -> { if (--waiting <= 0) { if (crowd(p)) go(State.HOME); else { elsewhere(p); go(State.RETURN); } } }
            default -> { }
        }
        return true;
    }
    static void keepTotem(LocalPlayer p) {
        if (!on || !Fighter.TOTEM.get() || !Gear.handsFree(p) || p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || tick % 5 != 0) return;
        for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) { Gear.click(p, p.inventoryMenu, i < 9 ? i + 36 : i, 40, ClickType.SWAP); return; }
    }

    private static int checked, crowded, closedAt = -99; private static long armorAt;
    private static boolean working(LocalPlayer p) {
        if (!on) return false;
        if (yard == 3 && !craft) return yard(p); // nothing of this gets thrown away, put on or sorted out on the way
        boolean due = Math.abs(tick - checked) >= 20; if (due) { checked = tick; Gear.saving(p); } // not "every 20th tick": a fight could swallow just that one, every time
        if (due && (Gear.wear(p) || Gear.arm(p))) return false;
        if (build && !craft) {
            if (due && Gear.food(p) == 0 && p.getFoodData().getFoodLevel() <= 8) { Build.leave(); leave(p, "I'm out of food"); return true; }
            String r = Build.work(p); if (r != null) { danger = false; Home.Spot s = Build.spot; leave(p, r); work = s; }
            return true;
        }
        if (trash > 0) { emptying(p); return loot; }
        // rubbish goes early, so that it's gone whatever sends it home
        if (due && Fighter.JUNK.get() && !Fighter.fighting && hurtFor == 0 && !(loot && Loot.open()) && Gear.handsFree(p) && Gear.free(p) > 2 && Math.abs(tick - tossedAt) > (Gear.free(p) < 8 ? 500 : 1200) && (tossing || Gear.junk(p, own, wanted).size() >= (Gear.free(p) < 8 ? 2 : 4))) {
            tossing = true; if (Fighter.TRASH.get() && !noTrash()) { tossing = false; trash = 1; p.connection.sendCommand(Home.clean(Fighter.TRASH_CMD.get())); return false; }
            p.setXRot(10); p.setYRot(p.getYRot() + 180); if (!Gear.dropJunk(p, own, wanted)) { tossing = false; tossedAt = tick; } return false;
        }
        if (!Road.busy() && !(loot && Loot.open()) && !Fighter.fighting && Pack.kit(p)) { note = "seeing to my kit"; return loot; }
        if (!Road.busy() && !(loot && Loot.open()) && !Fighter.fighting && Pack.smelt(p)) { note = "smelting in the backpack"; return loot; }
        if (Pack.busy() && !Road.busy()) { Pack.stash(p, own); return loot; }
        if (!loot && !craft && !build && Cage.tick(p, tick)) return true;
        if (!Fighter.fighting && Replant.tick(p)) return true;
        if (Road.tick(p)) return true;
        String need = null;
        if (Gear.free(p) <= (loot ? 1 : 2) && !(loot && Loot.open())) {
            if (junk > 0) junk--;
            if (Fighter.JUNK.get() && junk == 0 && trash == 0 && !noTrash() && Fighter.TRASH.get() && Gear.handsFree(p) && !Gear.junk(p, own, wanted).isEmpty()) {
                trash = 1; p.connection.sendCommand(Home.clean(Fighter.TRASH_CMD.get()));
                return false;
            }
            if (Fighter.JUNK.get() && junk == 0 && tick % 3 == 0 && Gear.handsFree(p)) {
                p.setXRot(10); p.setYRot(p.getYRot() + 180);
                if (!Gear.dropJunk(p, own, wanted)) junk = 1200;
                return false;
            }
            if (!Fighter.JUNK.get() || junk > 0 || Gear.junk(p, own, wanted).isEmpty()) {
                if (Pack.usable() && Gear.spare(p, own).size() > 3) { note = "filling the backpack"; Pack.stash(p, own); return loot; }
                need = "the bag is full";
            }
        }
        if (need == null && due) {
            if (noTool(p) && !Road.soon(p)) need = "my tools are worn out";
            else if (pickGone(p) && !Road.soon(p) && System.currentTimeMillis() - pickAt > 15 * 60_000) { need = "my pickaxe is used up"; pickAt = System.currentTimeMillis(); }
            else if (!craft && Gear.food(p) == 0 && p.getFoodData().getFoodLevel() <= 8 && !(Hunger.safe() && System.currentTimeMillis() - hungryAt < 15 * 60_000)) { need = "I'm out of food"; hungryAt = System.currentTimeMillis(); }
            else if (System.currentTimeMillis() - armorAt > 30 * 60_000) for (EquipmentSlot s : EquipmentSlot.values()) if (s.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) { ItemStack a = p.getItemBySlot(s); if (a.isDamageableItem() && a.getMaxDamage() - a.getDamageValue() <= 5) { need = "my armor is about to break"; armorAt = System.currentTimeMillis(); } }
        }
        if (need == null && due && Fighter.HOURS.get() > 0 && System.currentTimeMillis() - startedAt > Fighter.HOURS.get() * 3_600_000L) { need = "time's up"; finish = "I worked " + Fighter.HOURS.get() + " hours, as you asked."; }
        if (need != null && loot && (!Home.set() || Home.chests().isEmpty())) { giveUp("I stopped: " + need + "."); return true; }
        if (need != null) { danger = false; Fighter.say("Going home: " + need + "."); leave(p, need); return true; }
        if (craft && (hunt || quest != null)) {
            if (tick % 100 == 0 && quest != null && Craft.fruitless(p)) { danger = false; Fighter.say("I can't find any " + Craft.after() + " around here, so I'm going home to think again."); leave(p, "nothing found"); return true; }
            if (tick % 100 == 0 && quest == null && Hunt.fruitless(p)) { danger = false; Craft.noPrey(Hunt.search(p)); leave(p, "none of them here"); return true; }
            if (tick % 20 == 0 && (quest != null ? Craft.gathered(p) : Hunt.collected(p) >= Hunt.need)) { danger = false; Fighter.say("I have what I need, going home to craft."); leave(p, "I have what I need"); return true; }
            Home.Spot h = Home.spot(); // whatever stands at home was built by somebody
            if (quest != null && tick % 40 == 0 && errand == null) { // enough of one thing: no more of it, on to what's still missing
                if (quest != cut) whole = quest; List<String> l = Craft.still(p, whole); if (l == null) l = whole; if (!l.equals(quest)) { cut = quest = l; RunLog.add("Now only what's still missing: " + l.size() + " of " + whole.size() + " kinds of blocks"); job(p); } }
            if (fewer && quest != null && tick % 1200 == 0 && Dig.sinceMined > 1200 && errand == null) job(p); // other trees grow here
            if (quest != null && tick % 20 == 0 && h != null && h.here(p) && Math.hypot(h.pos().getX() - p.getX(), h.pos().getZ() - p.getZ()) < 72 && errand == null && Inside.town(p.level(), h.pos())) { BlockPos b = hop(h.pos(), 1 + homeless++ % 8); b = h.pos().offset((int) ((b.getX() - h.pos().getX()) * 1.7), 0, (int) ((b.getZ() - h.pos().getZ()) * 1.7)); note = "walking away from home first"; errand = b; errandTime = 2400; errandItem = 0; BaritoneLink.command("cancel"); BaritoneLink.command("goto " + b.getX() + " " + b.getZ()); return true; }
        }
        if (yard > 0 && !craft) return yard(p);
        if (hunt) {
            String end = Hunt.tick(p);
            if (end == null) return true;
            if (Home.set() && !Home.chests().isEmpty() && (!Gear.spare(p, own).isEmpty() || Pack.holding())) { danger = false; finish = end; Fighter.say(end + " Taking it home."); leave(p, "done farming"); } else giveUp(end);
            return true;
        }
        if (loot) {
            if (!Loot.open() && errands(p)) { Loot.drop(p); return true; }
            String end = Loot.tick(p);
            if (end == null || end.equals("full")) return true; // a full bag is dealt with next tick
            if (Home.set() && !Home.chests().isEmpty() && !Gear.spare(p, own).isEmpty() | Pack.holding()) { danger = false; finish = end; Fighter.say(end + " Taking it home."); leave(p, "done looting"); }
            else giveUp(end);
            return true;
        }
        if (rtpWait > 0) { // give the teleport time, then carry on from wherever it went
            rtpWait--; note = "going somewhere new"; boolean there = !rtpFrom.near(p, 48);
            if (there || rtpWait == 0) { rtpWait = 0; if (there) work = origin = Home.Spot.of(p); note = ""; job(p); } return true;
        }
        if (errands(p)) return true;
        if (tick % 5 == 0 && Base.near(p)) { leaveBase(p); return true; } // an ore led it back in
        if (Mix.grab(p)) return true;
        if (Mix.tick(p)) job(p);
        if (tick % 40 == 9) { Team.Mate m = Team.crowding(p); if (m != null) { near++; note = "giving " + m.name() + " some room"; RunLog.add(m.name() + " is mining " + (int) m.from(p) + " blocks away, so I'm moving off"); BlockPos b = Team.apart(p, m, near); errand = b; errandItem = 0; errandTime = 1200; BaritoneLink.command("cancel"); BaritoneLink.command("goto " + b.getX() + " " + b.getZ()); return true; } else if (tick % 2400 == 9) near = 0; }
        if (tick % 40 == 0) Dig.mark(p);
        if (tick % 40 == 0 && hurtFor == 0 && !Fighter.fighting && p.onGround() && !Trouble.close(Home.Spot.of(p))) Trouble.crumb(p);
        if (tick % 40 == 10 && Fighter.SPAWNERS.get() != Guard.Spawners.IGNORE && Cage.trial(p, 14) != null) { moveOn(p, "There's a trial chamber here"); return true; }
        if (tick % 40 == 0 && (Fighter.SPAWNERS.get() == Guard.Spawners.AVOID || Fighter.SPAWNERS.get() == Guard.Spawners.TAKE && Cage.unfit(p) != null) && Guard.near(p, 12).size() >= 2) {
            var sp = Guard.spawners(p, 14);
            if (!sp.isEmpty()) { Waypoints.save("Spawner " + sp.get(0).toShortString(), new Home.Spot(p.level().dimension().location().toString(), sp.get(0)), 0xFF8040); moveOn(p, sp.size() + (sp.size() == 1 ? " spawner is" : " spawners are") + " making mobs here"); return true; }
        }
        // Baritone goes for the nearest ore, which can lead it straight back
        if (tick % 40 == 0 && Trouble.close(Home.Spot.of(p))) { hops++; dodges++; note = "keeping away from trouble"; int far = 64 * Math.min(dodges, 5); roam(p, dodges % 2 == 0 ? Trouble.aside(p, far, dodges % 4 == 0) : Trouble.away(p, far), 1200 + far * 10); return true; }
        if (tick % 40 == 20 && Loops.up(p)) return true;
        if (Dig.claimed()) { moveOn(p, "The blocks here keep coming back, so this is probably someone's claim"); return true; }
        if (p.hasEffect(MobEffects.DIG_SLOWDOWN) && Dig.sinceMined > 400) { Dig.sinceMined = 0; moveOn(p, "I have Mining Fatigue here and can't dig"); return true; }
        if (tick % 10 == 0 && Fighter.RADIUS.get() > 0 && origin != null && origin.here(p) && far(p.blockPosition()) > Fighter.RADIUS.get() + 4) {
            if (++hops > Math.max(4, Fighter.MAX_HOPS.get())) { danger = false; finish = "I found nothing more within " + Fighter.RADIUS.get() + " blocks."; leave(p, "nothing left to mine"); return true; }
            RunLog.add("Outside the work area, turning back"); note = "staying in the work area";
            detour(origin.pos(), 2400); return true;
        }
        // Baritone wanders off by itself when it runs out, so keep it from walking away forever
        if (tick % 100 == 0 && Fighter.MAX_HOPS.get() > 0 && origin != null && (!origin.here(p) || Math.hypot(origin.pos().getX() - p.getX(), origin.pos().getZ() - p.getZ()) > Fighter.MAX_HOPS.get() * 80 + 40)) {
            danger = false; if (craft && quest != null) { hops = 0; Craft.nothing(); } else finish = "I searched everything around and found nothing more."; leave(p, "nothing left to mine"); return true;
        }

        if (BaritoneLink.working()) { idle = 0; if (tick % 1200 == 0) hops = 0; return false; }
        if (++idle < 15) return false;
        // Baritone gave up, so there's nothing left close by. Try the next part of the list, then move on.
        idle = 0;
        if (Mix.relax()) { job(p); return false; }
        if (tries++ % 2 == 0) { job(p); return false; }
        if (hops >= 4 && farther(p)) return true;
        if (++hops > Fighter.MAX_HOPS.get()) { danger = false; if (craft && quest != null) { hops = 0; Craft.nothing(); } else finish = "I looked everywhere around and found nothing more."; leave(p, "nothing left to mine"); return true; }
        BlockPos b = hop(work == null ? p.blockPosition() : work.pos(), hops);
        while (Fighter.RADIUS.get() > 0 && far(b) > Fighter.RADIUS.get()) {
            if (++hops > Math.max(8, Fighter.MAX_HOPS.get())) { danger = false; finish = "I found nothing more within " + Fighter.RADIUS.get() + " blocks."; leave(p, "nothing left to mine"); return true; }
            b = hop(work == null ? p.blockPosition() : work.pos(), hops);
        }
        note = "looking further away";
        errand = b; errandTime = 1200;
        BaritoneLink.command("goto " + b.getX() + " " + p.getBlockY() + " " + b.getZ());
        errand = new BlockPos(b.getX(), p.getBlockY(), b.getZ());
        return true;
    }
    private static boolean landing;
    private static int near, homeless; private static boolean slept; private static long jumped;
    /** Nothing left here: servers with a random teleport can put it on fresh land. */
    private static boolean farther(LocalPlayer p) {
        String c = Cmds.far(); if (c == null || Craft.realm != null && craft || !Fighter.RTP.get() || Fighter.RADIUS.get() > 0 || !Home.set() || System.currentTimeMillis() - jumped < 600_000) return false;
        jumped = System.currentTimeMillis(); hops = 0; note = "going somewhere new"; Fighter.say("Nothing left around here, so I'm trying /" + c + "."); p.connection.sendCommand(c);
        rtpFrom = Home.Spot.of(p); rtpWait = 200; BaritoneLink.command("cancel"); return true;
    }
    private static Home.Spot rtpFrom; private static int rtpWait;
    private static double far(BlockPos b) { return origin == null ? 0 : Math.hypot(origin.pos().getX() - b.getX(), origin.pos().getZ() - b.getZ()); }
    /** Leaves a place that isn't worth it, and works somewhere else. */
    static void moveOn(LocalPlayer p, String because) {
        Trouble.add(Home.Spot.of(p), 2);
        Fighter.say(because + ". Moving on.");
        note = "moving on";
        roam(p, Trouble.away(p, 96), 1800);
    }
    /** Puts rubble in the server's trash can. Only ever touches a screen that calls itself one. */
    private static void emptying(LocalPlayer p) {
        trash++;
        var s = Minecraft.getInstance().screen;
        if (p.containerMenu == p.inventoryMenu) { if (trash > 30 + 5 * Lag.gap()) { trash = 0; if (++trashMiss < 3) return; noTrash = true; RunLog.add("The trash command didn't open anything, so I'll throw rubble on the ground"); } return; }
        if (s == null || !s.getTitle().getString().toLowerCase(Locale.ROOT).contains("trash")) { trash = 0; noTrash = true; p.closeContainer(); return; }
        if (trash % Lag.gap() != 0 || !Storage.ready(p)) return;
        var l = Gear.junk(p, own, wanted);
        for (int i : l) for (Slot x : p.containerMenu.slots) if (x.container == p.getInventory() && x.getContainerSlot() == i) { Gear.click(p, p.containerMenu, x.index, 0, ClickType.QUICK_MOVE); if (trash < 200) return; }
        if (!l.isEmpty()) noTrash = true; else { trashed++; trashMiss = 0; }
        trash = 0; p.closeContainer();
    }
    private static boolean tossing, melted, infused; private static int tossedAt = -9999;
    static boolean opening() { return trash > 0; }
    static int trashed; private static int deep;
    /** Spots on a widening square, 80 blocks apart. */
    static BlockPos hop(BlockPos from, int n) {
        int[][] d = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
        int[] v = d[(n - 1) % 8]; int r = 80 * (1 + (n - 1) / 8);
        return from.offset(v[0] * r, 0, v[1] * r);
    }
    static String finish = "";

    // ---------------------------------------------------------------- at home

    private static void atHome(LocalPlayer p) {
        time++;
        if (time < 20) return; // let the chunks and the bag arrive
        if (yard == 3 && !craft) { note = "healing"; if (time < 2400 && p.getHealth() < p.getMaxHealth() * 0.9f && (Gear.food(p) > 0 || p.getFoodData().getFoodLevel() >= 18) || crowded < 1200 && crowd(p)) { crowded++; return; } note = ""; go(State.WORK); return; }
        if (time == 20) Hunger.back(p);
        if (time == 20) lost = died != null && !recovered && bagAtDeath - (36 - Gear.free(p)) > 2;
        if (hurtFor > 70 && p.containerMenu != p.inventoryMenu) { Infuse.rescue(p); p.closeContainer(); closedAt = tick; if (craft || Melt.busy() || Infuse.busy()) Storage.drop(p); }
        if (craft && !outNow && Math.abs(tick - closedAt) < 30) { note = "taking cover"; return; } // chests that get closed right away would look out of reach
        if (pots == 4) { if (Math.abs(tick - closedAt) < 30) { note = "taking cover"; return; } String end = Infuse.visit(p); if (end != null) stop(end.isEmpty() ? "Done at the infuser." : end); return; }
        if (pots == 7) { String end = Clean.tick(p); if (end != null) stop(end); return; }
        if (pots == 3) { String end = Sorter.tick(p); if (end != null) stop(end); return; }
        if (Stacks.busy()) { Stacks.tick(p); return; }
        if (pots == 2) {
            if (!Storage.done(p, own)) { note = Storage.note; return; }
            String end = Pots.build(p); if (end != null) stop(end); return;
        }
        if (pots == 1 && potted && !craft) { // between two rounds
            note = "waiting for the pots to grow";
            if (time % 40 == 0 && Pots.all(p).stream().anyMatch(Pots::ripe)) { potted = false; Pots.begin(); }
            else if (time % 40 == 0 && Gear.spare(p, own).size() > 0) Storage.begin();
            if (potted && !Storage.done(p, own)) note = Storage.note;
            return;
        }
        // once per visit the bag gets emptied; after that it belongs to the crafter, or its ingredients would go straight back into the chests
        if ((on || hauling) && !(craft && craftOnly && !Craft.began && Gear.free(p) >= 9) && !(craft && Craft.began && trash == 0 && !Pack.busy()) && !Melt.busy() && !Infuse.busy()) {
            // rubbish first, so that only good things reach the chests
            if (trash > 0) { note = "taking out the trash"; emptying(p); return; }
            if (Fighter.JUNK.get() && Fighter.TRASH.get() && !noTrash() && Storage.can() == null && Storage.idle() && Gear.handsFree(p) && !rubbish(p).isEmpty()) { trash = 1; p.connection.sendCommand(Home.clean(Fighter.TRASH_CMD.get())); return; }
            if (Pack.busy()) { note = "emptying the backpack"; if (!Pack.unload(p)) Storage.begin(); return; }
            if (!Storage.done(p, own)) { note = Storage.note; return; }
            if (Pack.holding() && Gear.free(p) > 2) { Pack.unload(p); return; }
        }
        if (on && !craft && !build && Stacks.tick(p)) return;
        if (on && !craft && !build && pots == 0 && Clean.home(p, trips)) return;
        if (craft && !outNow) { // the order: at the chests, the table and the furnace
            String r = Craft.home(p); if (r == null) return;
            Storage.dropUse(p); outNow = true;
            if (r.equals("done")) { endCraft(p); Storage.begin(); return; }
            hunt = r.equals("hunt"); loot = hunt; wants(); if (hunt) Hunt.reset(p);
            Home.Spot f = field(p); work = f != null ? f : Home.Spot.of(p); origin = work; landing = false;
            if (hunt && Hunt.only != null) { Hunt.out(p); String l = Go.may(p) ? Hunt.land(Hunt.only) : ""; if (!l.isEmpty()) { landing = true; Go.plan(Hunt.realm(Hunt.only), l); } }
            if (r.equals("gather")) { Item i = Craft.first(); Home.Spot k = i == null ? null : Go.known(i); if (k != null) work = origin = k; else if (Craft.realm != null || !Craft.land.isEmpty()) { landing = true; Go.plan(Craft.realm != null ? Craft.realm : Home.spot().dim(), Craft.land); } }
        }
        if (build && !craft) {
            String r = Build.home(p); if (r == null) { note = "packing blocks"; return; }
            if (r.startsWith("later:") && solve(p, "build", "The building can't go on: " + r.substring(6))) return; if (r.startsWith("later:")) { Build.later(p, r.substring(6)); return; }
            if (!r.equals("go")) { finish = r; build = false; Build.stop(); } else work = Build.spot;
        }
        if (!potted && !craft && !build && (pots == 1 || on && Fighter.POTS.get()) && Pots.here()) {
            int n = Pots.harvested; note = "harvesting the pots";
            if (!Pots.harvest(p)) return;
            potted = true; if (Pots.harvested > 0) Storage.begin(); // what they gave goes into the chests
            return;
        }
        if (pots == 1 && !craft) return;
        if (on && !melted && !craft && !build && !fetching) { if (!Melt.home(p)) return; melted = true; if (Melt.carried) Storage.begin(); return; }
        if (on && !infused && !craft && !build && !fetching) { if (Infuse.busy() && Math.abs(tick - closedAt) < 30) return; if (!Infuse.home(p)) return; infused = true; }
        if (fetching) { if (Storage.done(p, own)) { fetching = false; } else { note = "getting gear"; return; } if (home2(p)) return; }
        // get dressed before going anywhere, one piece at a time so the server keeps up
        if (time < dressAt) return;
        if (dressing < 12 && (Gear.wear(p) || Gear.arm(p))) { dressing++; dressAt = time + Lag.gap() + 2; return; }
        if (on && !craft && Gear.food(p) == 0 && p.getFoodData().getFoodLevel() <= 10 && !(Fighter.GOAL.get() > 0 && Storage.stored >= Fighter.GOAL.get()) && finish.isEmpty() && Care.food(p)) return; // without food there's no healing either
        if (!slept && Care.sleep(p)) return;
        note = "healing";
        boolean fed = Gear.food(p) > 0;
        if (on && Hunger.pointless(p) && !p.isOnFire()) { // nothing to eat, so standing here won't heal anything
            healAt = 0; if (!hopeless) { hopeless = true; RunLog.add("There's nothing to eat, so waiting won't heal me. Going on at " + (int) p.getHealth() + " health"); }
        } else if (p.getHealth() < p.getMaxHealth() * (fed ? 0.99f : 0.9f) || p.isOnFire() || fed && p.getFoodData().getFoodLevel() < 15) {
            if (healAt == 0 || healAt > time || p.getHealth() > healBest + 0.4f) { healBest = p.getHealth(); healAt = time; }
            // nothing gained for a minute: good enough is good enough, or it would stand here all night
            boolean stuck = time - healAt > 1200 && (p.getHealth() >= p.getMaxHealth() * 0.6f || Hunger.safe() || time - healAt > 6000) && !p.isOnFire();
            if (!stuck) { if (time % 1200 == 0 && Gear.food(p) == 0) Fighter.say("I'm healing slowly because I have no food. Put some in the chest."); return; }
            if (time - healAt == 1201) RunLog.add("I'm not healing any further, so I'm carrying on at " + (int) p.getHealth() + " health, hunger " + p.getFoodData().getFoodLevel());
        } else healAt = 0;
        if (crowded < 1200 && crowd(p)) { crowded++; note = "waiting for mobs near home to clear"; return; } // not forever: it may be standing in a pit or behind a fence
        note = "";
        if ((pots == 5 || pots == 6) && !craft) { int r = pots == 6 ? Goal.home(p, trips, true) : Stock.home(p, trips, true); if (r == 3) { stop("The goal is reached: " + Goal.names(Goal.wants()) + "!"); return; } if (r == 1) return; if (r == 2) { startCraft(); return; } if (time < dressAt) return; if (dressing < 12 && (Gear.wear(p) || Gear.arm(p))) { dressing++; dressAt = time + Lag.gap() + 2; return; } if (Gear.food(p) == 0 && p.getFoodData().getFoodLevel() <= 10 && Care.food(p)) return; if (Care.sleep(p)) return; int low = Stock.lows(); note = pots == 6 ? Goal.note() : low == 0 ? "everything is in stock" : "can't get " + low + " of the things right now"; return; }
        if (pots == 8 && !craft) { int r = Colony.home(p); if (r == 1) return; if (r == 2) { startCraft(); return; } if (time < dressAt) return; if (dressing < 12 && (Gear.wear(p) || Gear.arm(p))) { dressing++; dressAt = time + Lag.gap() + 2; return; } if (Gear.food(p) == 0 && p.getFoodData().getFoodLevel() <= 10 && Care.food(p)) return; if (Care.sleep(p)) return; note = Colony.board().isEmpty() ? "waiting for a job" : "waiting for my turn"; return; }
        if (on && pots == 0 && !craft && !build && Colony.on()) { int r = Colony.home(p); if (r == 1) return; if (r == 2) { stocked = finish; finish = ""; startCraft(); return; } if (!stocked.isEmpty()) { finish = stocked; stocked = ""; } }
        if (on && pots == 0 && !craft && !build) { int r = Stock.home(p, trips, false); if (r == 0) r = Goal.home(p, trips, false); if (r == 1) return; if (r == 2) { stocked = finish; finish = ""; startCraft(); return; } if (!stocked.isEmpty()) { finish = stocked; stocked = ""; } }
        if (on && hunt && !craft && Cook.home(p, trips)) { kept = finish; finish = ""; startCraft(); return; }
        if (!craft && !kept.isEmpty()) { finish = kept; kept = ""; }
        if (!finish.isEmpty() && craft) { Craft.giveUp(finish); finish = ""; if (Craft.orders.isEmpty()) endCraft(p); else { quest = null; outNow = false; Craft.begin(); return; } }
        if (!finish.isEmpty() && order() && Fighter.MADE.get() == Fighter.Made.WEAR && Craft.putOn(p)) return;
        if (!finish.isEmpty()) { String f = finish, w = craftOnly ? Craft.where(p) : ""; finish = ""; giveUp(w.isEmpty() ? f : f + " " + w); return; }
        if (Craft.handing() && !craft) { String w = Craft.where(p); if (!w.isEmpty() && !w.startsWith("It's")) Fighter.say(w); } // on with the day's work
        if (hauling && Gear.free(p) <= 2) { reset(); Fighter.say(full(p) + " I stopped here."); return; }
        if (!on) { backToOther(p); return; }
        long now = System.currentTimeMillis();
        while (!deaths.isEmpty() && now - deaths.peekFirst() > 30 * 60_000) deaths.removeFirst();
        if (Fighter.DEATHS.get() > 0 && deaths.size() >= Fighter.DEATHS.get()) { giveUp("I died " + deaths.size() + " times in half an hour, so I'm staying home."); return; }
        if (Fighter.GOAL.get() > 0 && Storage.stored >= Fighter.GOAL.get()) { giveUp("I've stored " + Storage.stored + " items, as you asked."); return; }
        if (lost && !Hunger.safe() && Home.admin(p)) { lost = false; recovered = true; go(State.RECOVER); return; }
        if (!craft && noTool(p) && Care.tool(p)) return;
        if (on && !craft && !build && !loot && pots == 0 && yard == 0 && Gear.best(p, 0) == 0 && !noTool(p) && Care.pick(p, true)) { startCraft(); return; } // without one it digs its way through stone by hand
        if (!craft && !build && Craft.failed) Craft.failed = false; else if (!craft && !build && Care.basics(p)) return;
        if (noTool(p)) {
            if (solve(p, "tools", "It is home with no working tools, and making one didn't work.")) return;
            giveUp("I'm home with no working tools. Give me some, or put spares in the chest."); return;
        }
        if (!build && Gear.free(p) <= 2) { giveUp(Home.chests().isEmpty() ? "My bag is full and I have no chest to unload into." : full(p)); return; }
        if (!craft && Gear.food(p) == 0 && p.getFoodData().getFoodLevel() <= 10 && Care.food(p)) return;
        if (Gear.food(p) == 0 && p.getFoodData().getFoodLevel() <= 8 && !craft && !Hunger.safe()) { if (solve(p, "food", "It is home with nothing to eat, too hungry to heal, and its own tries to get food failed.")) return; giveUp("I'm home with no food. Put some in the chest."); return; }
        if (danger && !tried && dangers.size() >= 3 && solve(p, "danger", "It had to flee home " + dangers.size() + " times in 20 minutes. The last reason: " + why + ". It was " + (hunt ? "fighting mobs" : loot ? "looking for loot" : "mining") + ".")) return;
        if (danger && !tried) { // the more often it goes wrong, the longer it lets things settle
            tried = true;
            // somewhere else to go: no reason to wait
            boolean elsewhere = Trouble.bad(work) && Home.admin(p) && Trouble.instead() != null;
            int n = dangers.size(), secs = elsewhere ? n > 4 ? 60 : 0 : n <= 1 ? 10 : n == 2 ? 20 : n == 3 ? 45 : n < 7 ? 120 : 300;
            danger = false;
            if (secs >= 45) Fighter.say("That was escape " + n + " in 20 minutes, so I'll wait " + secs + " seconds.");
            go(State.WAIT); waiting = secs * 20; note = "waiting for things to calm down";
            return;
        }
        elsewhere(p);
        go(State.RETURN);
    }
    /** Picks another place to work when the last one went wrong. Has to happen on every way back, the wait at home included. */
    private static void elsewhere(LocalPlayer p) {
        if (build && !craft) { work = Build.spot; return; }
        if (Trouble.bad(work) && Home.admin(p)) { Home.Spot s = Trouble.instead(); if (s != null) { work = s; Fighter.say("That place is trouble, so I'll work near " + s.nice() + " instead."); }
            else if (Home.spot() != null) { work = Home.Spot.of(p); Fighter.say("I know no safe place out there, so I'll start over from here."); } }
    }
    private static boolean recovered, lost, hopeless; private static float leftWith;
    /** Looting and farming do fine without a pickaxe. */
    /** It has pickaxes, but every one of them is about to break. Without one it can end up in a hole it can't dig out of, even when it's only after wood. */
    static boolean pickGone(LocalPlayer p) { boolean any = false; for (ItemStack s : p.getInventory().items) if (s.is(net.minecraft.tags.ItemTags.PICKAXES)) { if (Gear.works(s)) return false; any = true; } return any; }
    private static long pickAt; private static int trapped, lastStored;
    /** Nothing gets it out of where it is: home, then on with the job somewhere else. False when there's no home to go to. */
    static boolean rescue(LocalPlayer p, String because) {
        if (!on || state != State.WORK || !Home.set()) return false; Trouble.add(Home.Spot.of(p), 2); if (Storage.stored > lastStored) { trapped = 0; lastStored = Storage.stored; } if (++trapped > 6) { trapped = 0; danger = false; finish = "I got stuck 6 times without bringing anything home, so I'm staying here."; leave(p, "stuck again and again"); return true; } Fighter.say("I can't get out of here: " + because + ". Going home, and then on somewhere else."); danger = false; leave(p, "stuck"); if (craft) work = origin; return true;
    }
    /** Out of a cave, to daylight a little way off */
    static boolean surface(LocalPlayer p) {
        if (!p.level().dimensionType().hasSkyLight() || p.level().dimensionType().hasCeiling()) return false; BlockPos best = null;
        for (int r = 0; r <= 32 && best == null; r += 8) for (int i = 0; i < 8 && best == null; i++) { BlockPos q = p.blockPosition().offset((int) (Math.cos(i * Math.PI / 4) * r), 0, (int) (Math.sin(i * Math.PI / 4) * r)); if (!p.level().isLoaded(q)) continue; BlockPos top = q.atY(Loops.ground(p.level(), q.getX(), q.getZ())); if (p.level().getFluidState(top.below()).isEmpty() && !Base.inside(p.level(), top)) best = top; }
        if (best == null || best.getY() - p.getY() < 6) return false; note = "going up to the surface"; detour(best, 2400); return true;
    }
    /** Digging by hand gets nowhere: home for a pickaxe, or to make one. At most every three minutes. */
    static boolean fetchPick(LocalPlayer p) {
        if (!on || state != State.WORK || !Home.set() || Home.chests().isEmpty() || craft || build || System.currentTimeMillis() - handAt < 180_000 || Road.soon(p)) return false; handAt = System.currentTimeMillis();
        danger = false; Fighter.say("I'm digging by hand, because no pickaxe works any more. Going home for one."); leave(p, "no pickaxe"); return true;
    }
    private static long handAt;
    static boolean needsPick() { return !loot && !hunt && !craft; }
    static boolean noTool(LocalPlayer p) { return !loot && Gear.mineable(p, Gear.blocks(list())).isEmpty(); }

    // ---------------------------------------------------------------- going back

    private static void returning(LocalPlayer p) {
        note = "going back to work";
        if (landing) { // the server knows where that kind of land is
            note = Go.note(); int r = Go.tick(p); if (r == 0) return; landing = false; tries = 0;
            if (r > 0) { work = origin = Home.Spot.of(p); RunLog.add("There: " + note.replace("going to ", "")); resume(p); return; }
            if (Craft.realm != null) { Fighter.say("I couldn't get to the " + Places.label(Craft.realm) + "."); Craft.nothing(); leave(p, "no way there"); return; }
            RunLog.add("The server knows no such place, so I'm looking around myself"); arrive = 0;
        }
        if (work == null || work.near(p, 24) || moved(p) && work.near(p, 48)) {
            // look all the way round first: the fighting code hits anything in reach meanwhile
            note = "checking that it's clear";
            if (arrive == 0) BaritoneLink.command("cancel");
            if (arrive++ < 20) { p.setYRot(p.getYRot() + 18); p.setXRot(35); return; } // looking down keeps endermen calm
            resume(p); return;
        }
        if (time++ % 60 != 0) return;
        before = Home.Spot.of(p);
        if (Home.admin(p)) { if (tries++ < 5) Home.teleport(p, work); else { giveUp("I couldn't get back to work."); } return; }
        int n = tries++;
        if (n < 2 && !backCommand().isEmpty()) { p.connection.sendCommand(backCommand()); return; }
        if (work.here(p)) { if (n == 2) { Fighter.say("Walking back to work."); goTo(work.pos()); } else if (n % 20 == 0) goTo(work.pos()); if (n > 400) giveUp("I couldn't find a way back to work."); }
        else if (n > 200) giveUp("I couldn't find a way back to work."); else if (n % 10 == 0) { if (n == 10) Fighter.say("I can't teleport back yet, so I'll keep trying."); if (!backCommand().isEmpty()) p.connection.sendCommand(backCommand()); }
    }
    private static void resume(LocalPlayer p) { trips++; hops = 0; junk = 0; recovered = lost = false; died = null; go(State.WORK); note = ""; if (craft && hunt) Hunt.reset(p); BaritoneLink.command("cancel"); fightFor = 0; Dig.sinceMined = 0; if (!loot && Trouble.bad(Home.Spot.of(p))) moveOn(p, "This place went wrong before"); else { Loot.drop(p); Hunt.drop(); job(p); } }
    private static int dressing, dressAt, healAt; private static float healBest;
    private static boolean home2(LocalPlayer p) { returnAfter = true; return false; }
    private static boolean returnAfter;
    private static void backToOther(LocalPlayer p) {
        if (returnAfter && otherTrip == null && otherJob.isEmpty() && !work.near(p, 24)) { if (tries < 4) { returningOther(p); return; } }
        returnAfter = false;
        // an escape during an ordinary Baritone job or a trip
        if (otherTrip == null && otherJob.isEmpty()) { reset(); return; }
        if (!work.near(p, 24)) { returningOther(p); return; }
        var t = otherTrip; String j = otherJob;
        reset();
        if (t != null) Trip.start(t); else if (!j.isEmpty()) BaritoneLink.command(j);
        Fighter.say("Carrying on.");
    }
    private static void returningOther(LocalPlayer p) {
        if (time % 60 != 0) return;
        if (Home.admin(p) && tries < 8) { tries++; Home.teleport(p, work); }
        else if (tries++ < 2) p.connection.sendCommand(backCommand());
        else if (otherTrip != null) { var t = otherTrip; reset(); Trip.start(t); }
        else if (work.here(p)) goTo(work.pos());
        else { reset(); Fighter.say("I'm healed, but I can't get back by myself."); }
    }

    // ---------------------------------------------------------------- dying

    /** Called while dead. Respawns, then goes home. */
    static void dead(LocalPlayer p) {
        if (!on) { if (busy()) reset(); return; }
        if (!deadBefore) {
            deadBefore = true; errand = null; bagAtDeath = bagUsed;
            died = Home.Spot.of(p); escapes++; if (!(Hunger.safe() && Gear.food(p) == 0)) deaths.addLast(System.currentTimeMillis()); Hunger.died(bagUsed); Trouble.add(died, 2);
            Report.auto("died");
            RunLog.discord("I died at " + died.nice() + ". Going home, then carrying on."); dangers.addLast(System.currentTimeMillis());
            Waypoints.save("Vanta died here", died, 0xFF0000);
            Fighter.say("I died at " + died.nice() + " and marked it. Going home.");
            if (state == State.WORK) work = died;
            BaritoneLink.command("cancel");
            danger = true; time = 0; recovered = false;
        }
        if (++time % 30 == 0) { p.respawn(); Minecraft.getInstance().setScreen(null); }
        state = State.LEAVE; before = null; tries = 0;
    }
    /** Fetches dropped gear once. Only as an admin, because everyone else would have to walk there unarmed. */
    private static void recovering(LocalPlayer p) {
        note = "fetching my gear";
        if (!Home.admin(p)) { go(State.HOME); return; }
        if (time == 0) Home.teleport(p, died);
        if (time % 5 == 0) Gear.wear(p);
        if (++time > 20 && time % 20 == 0) { // walk over whatever is still lying around
            var left = p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(9, 4, 9));
            var next = left.stream().min(Comparator.comparingDouble(i -> i.distanceToSqr(p)));
            if (next.isPresent() && time < 500) goTo(next.get().blockPosition());
            else { BaritoneLink.command("cancel"); why = "got my gear back"; go(State.LEAVE); }
        }
    }

    static String describe() {
        return switch (state) { case WORK -> craft && note.isEmpty() ? hunt ? "hunting" : "getting " + (Craft.now() == null ? "things" : "things for " + Craft.name(Craft.now().item)) : note.isEmpty() ? hunt ? "farming mobs" : loot ? "looking for chests" : "mining" : note; case LEAVE -> "going home (" + why + ")"; case HOME, WAIT, RETURN, RECOVER -> note.isEmpty() ? "at home" : note; };
    }
    /** Pulled out of the world: remember where to carry on. */
    static void disconnected(LocalPlayer p) {
        if (!on) return;
        RunLog.add("Lost the connection while " + describe()); firstSpot = origin;
        Home.Spot s = state == State.WORK && p != null ? Home.Spot.of(p) : work;
        pick = build ? 1 : pots == 6 ? 7 : pots == 1 ? 2 : pots > 1 ? 6 : yard > 0 && !craft ? 3 + yard : craft && craftOnly ? 3 : 0; Craft.orders.removeIf(o -> o.quiet);
        if (craft && !craftOnly) { loot = dayLoot; hunt = dayHunt; if (dayWork != null) s = dayWork; if (dayOrigin != null) firstSpot = dayOrigin; }
        if (s != null) Fighter.put(Fighter.CHECKPOINT, s.write());
    }
}
