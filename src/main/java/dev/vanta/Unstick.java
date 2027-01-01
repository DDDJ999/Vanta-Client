package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** Notices when Baritone is busy but going nowhere, works out why, and tries a fix that suits the cause. */
final class Unstick {
    enum Cause { NONE, NO_PICK, SLOW_BLOCK, MODDED, BAG_FULL, ITEM, NO_BLOCKS, WEDGED, LEDGE, UNKNOWN }

    static final int WINDOW = 240; // 12 seconds without progress

    static String last = "";
    static int fixes;
    private static Vec3 anchor = Vec3.ZERO;
    private static int still, strikes, wiggle, sinceStrike;
    private static BlockPos digging;
    private static BlockState diggingWas;
    private static boolean tuned;

    static void reset() { jog = 0; after = ""; still = strikes = wiggle = 0; digging = null; stuck = null; }
    static void newWorld() { reset(); tuned = false; last = ""; }

    /** Baritone will only bridge and pillar with four vanilla blocks by default, none of which exist in the End. */
    private static void tune() {
        if (tuned) return;
        tuned = true;
        if (Terrain.add("acceptableThrowawayItems", Gear.BUILDING)) return;
        StringJoiner j = new StringJoiner(",");
        for (Item i : Gear.BUILDING) j.add(BuiltInRegistries.ITEM.getKey(i).toString());
        BaritoneLink.command("set acceptableThrowawayItems " + j);
    }

    private static int soon;
    /** Plans again shortly, after Baritone has learned about a new block. */
    static void restartSoon() { soon = 5; }

    private static String after = "";
    private static int jog;
    /** Walks a little way off and carries on from there, since Baritone can't be told to skip a block while mining. */
    private static String elsewhere(LocalPlayer p) {
        if (Shift.on) { Shift.moveOn(p, "I can't get any further here"); return "Trying somewhere else."; }
        after = BaritoneLink.job; jog = 300;
        BlockPos b = Trouble.away(p, 14 + p.getRandom().nextInt(10));
        BaritoneLink.command("cancel");
        BaritoneLink.command("goto " + b.getX() + " " + b.getZ());
        return "Trying from another side.";
    }
    static boolean jogs() { return jog > 0; }
    /** Goes back to the job after such a walk. */
    private static void jogging() {
        if (jog == 0) return;
        if (!BaritoneLink.job.startsWith("goto")) { jog = 0; after = ""; return; } // the player gave it something else to do
        if (--jog > 0 && (jog > 280 || BaritoneLink.working())) return;
        jog = 0;
        BaritoneLink.command("cancel"); BaritoneLink.command(after); after = "";
    }
    static boolean busy() { return wiggle > 0; }

    private static Home.Spot stuck;
    /** A picture showed that something's wrong, and nothing got done either. */
    static void seen(LocalPlayer p) { if (stuck == null && Solve.ready()) { stuck = Home.Spot.of(p); if (last.isEmpty()) last = "it got nothing done for a while"; } }
    /** The player's own AI gets a say while the ordinary fixes go on. */
    private static void ask(LocalPlayer p) {
        if (stuck == null) return; if (!Shift.on || Shift.state != Shift.State.WORK || !stuck.near(p, 10)) { stuck = null; Solve.drop(); return; }
        boolean mining = !Shift.build && !Shift.craft && Shift.pots == 0 && Shift.yard == 0; List<Solve.Way> l = new ArrayList<>(); BlockState at = target(p);
        if (mining) { l.add(new Solve.Way("move_on", "leave this spot and work about 100 blocks away", () -> { Shift.moveOn(p, "I can't get any further here"); return true; })); l.add(new Solve.Way("go_up", "climb back to the surface first", () -> Shift.surface(p))); }
        if (at != null) { Block x = at.getBlock(); l.add(new Solve.Way("go_around", "go around the " + x.getName().getString() + " instead of digging it", () -> { if (!Terrain.add("blocksToDisallowBreaking", List.of(x))) return false; restart(); return true; })); }
        l.add(new Solve.Way("step_back", "walk back a few steps and plan a new way", () -> { Fighter.setPause(true); wiggle = 70; return true; }));
        if (Home.set() && !Home.chests().isEmpty()) l.add(new Solve.Way("go_home", "go home and start somewhere else", () -> Shift.rescue(p, last)));
        String note = Shift.note; boolean wait = Solve.think(p, "stuck", "Its pathfinding gets nowhere: " + last + ". Its own fixes here failed " + strikes + " times.", l); if (wait && Solve.waiting()) { Shift.note = note; return; } // it keeps trying meanwhile
        stuck = null; if (wait) { strikes = 0; still = 0; }
    }

    static void tick(LocalPlayer p) {
        Minecraft mc = Minecraft.getInstance(); ask(p);
        if (wiggle > 0) { wiggle(p); return; }
        jogging();
        if (soon > 0 && --soon == 0) restart();
        if (!Fighter.UNSTICK.get() || !BaritoneLink.working() && !Trip.on()) { still = 0; return; }
        tune();
        if (++sinceStrike > 1200) strikes = 0;

        // breaking blocks counts as progress even when standing still
        if (digging != null && p.level().getBlockState(digging) != diggingWas) { digging = null; still = 0; }
        BlockPos now = Dig.digging();
        if (now != null && !now.equals(digging)) {
            digging = now.immutable();
            diggingWas = p.level().getBlockState(digging);
        }
        if (p.position().distanceTo(anchor) > 1.5) { anchor = p.position(); still = 0; }
        if (++still < WINDOW) return;
        still = 0;
        sinceStrike = 0;
        fix(p, ++strikes);
    }

    static Cause cause(LocalPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        BlockState s = target(p);
        if (s != null && Gear.best(p, 0) == 0 && s.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE) && ticksToBreak(p, s) > 60) return Cause.NO_PICK;
        if (s != null && ticksToBreak(p, s) > 300) return Cause.SLOW_BLOCK;
        if (modded(p) != null) return Cause.MODDED;
        boolean full = p.getInventory().getFreeSlot() < 0;
        boolean item = !Trip.on() && BaritoneLink.job.startsWith("mine") && !p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4), i -> i.getAge() > 100).isEmpty();
        if (full && item) return Cause.BAG_FULL;
        if (item) return Cause.ITEM;
        for (BlockPos b : new BlockPos[]{p.blockPosition(), p.blockPosition().above()}) {
            var shape = p.level().getBlockState(b).getCollisionShape(p.level(), b);
            if (!shape.isEmpty()) return Cause.WEDGED;
        }
        if (p.horizontalCollision && Moves.step(p)) return Cause.LEDGE;
        boolean blocks = false;
        for (int i = 0; i < 9; i++) if (Gear.BUILDING.contains(p.getInventory().getItem(i).getItem())) blocks = true;
        if (!blocks && Dig.digging() == null) return Cause.NO_BLOCKS;
        return Cause.UNKNOWN;
    }

    /** A modded block touching the player that Baritone mistakes for open air. */
    private static Block modded(LocalPlayer p) {
        for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(p.position().add(-1, -0.5, -1)), BlockPos.containing(p.position().add(1, 2.2, 1)))) {
            BlockState s = p.level().getBlockState(q);
            if (!s.isAir() && Terrain.fake(s.getBlock(), s)) return s.getBlock();
        }
        return null;
    }

    private static BlockState target(LocalPlayer p) {
        BlockPos b = Dig.digging();
        return b == null ? null : p.level().getBlockState(b);
    }

    /** With the best tool in the hotbar. */
    private static double ticksToBreak(LocalPlayer p, BlockState s) {
        BlockPos at = Dig.digging();
        float hard = Gear.hardness(s, p.level(), at == null ? BlockPos.ZERO : at);
        if (hard < 0) return Double.MAX_VALUE;
        double best = hard * (s.requiresCorrectToolForDrops() ? 100 : 30);
        for (int i = 0; i < 9; i++) {
            ItemStack t = p.getInventory().getItem(i); if (!t.isEmpty() && t.isDamageableItem() && !Gear.works(t)) continue; // Baritone won't touch a used-up one
            boolean right = !s.requiresCorrectToolForDrops() || t.isCorrectToolForDrops(s);
            best = Math.min(best, hard * (right ? 30 : 100) / Math.max(1, t.getDestroySpeed(s)));
        }
        return best;
    }

    private static String name(Block b) { return b.getName().getString() + " (" + BuiltInRegistries.BLOCK.getKey(b) + ")"; }

    static String explain(LocalPlayer p, Cause c) {
        BlockState s = target(p);
        return switch (c) {
            case NO_PICK -> "I'm digging by hand, because no pickaxe works any more";
            case SLOW_BLOCK -> "your tools can barely break " + (s == null ? "that block" : name(s.getBlock()));
            case MODDED -> "a modded block is in the way: " + name(modded(p));
            case BAG_FULL -> "your inventory is full, so it can't pick up what it mined";
            case ITEM -> "it's chasing a dropped item it can't pick up";
            case WEDGED -> {
                BlockState f = p.level().getBlockState(p.blockPosition());
                yield "you're wedged in " + name((f.isAir() ? p.level().getBlockState(p.blockPosition().above()) : f).getBlock());
            }
            case LEDGE -> "it isn't jumping up the block in front";
            case NO_BLOCKS -> "it may need blocks to bridge or climb, and there are none in your hotbar";
            case UNKNOWN -> Base.near(p) ? "there's no way through without digging in your base" : p.hasEffect(net.minecraft.world.effect.MobEffects.DIG_SLOWDOWN) ? "you have Mining Fatigue, so digging takes forever" : "it can't find a way from here";
            case NONE -> "nothing looks wrong";
        };
    }

    private static void fix(LocalPlayer p, int n) {
        if (Shift.on && Shift.yard > 0 && !Shift.craft) { strikes = 0; return; } // it finds another way itself, and shaking loose would trample the field
        if (Shift.on && Shift.hunt && Shift.state == Shift.State.WORK && Hunt.lost(p)) { strikes = 0; fixes++; return; }
        Cause c = cause(p);
        last = explain(p, c);
        if (c == Cause.NO_PICK && Shift.fetchPick(p)) { strikes = 0; fixes++; return; }
        if (n >= 3 && !Trip.on() && Shift.on && Solve.ready()) { stuck = Home.Spot.of(p); } // it gets until the last try to come up with something
        if (n > 5 && Shift.on && !Shift.build && !Shift.craft && !Shift.pickGone(p) && Shift.state == Shift.State.WORK && Shift.pots == 0) { // nothing works here: keep away from it for a while and go on somewhere else
            Fighter.say("I can't get out of this by planning: " + last + ". I'll stay away from here and go on somewhere else."); Trouble.add(Home.Spot.of(p), 1); strikes = 0; elsewhere(p); return;
        }
        if (n > 5 && Shift.rescue(p, last)) { strikes = 0; Report.auto("still stuck: " + last); return; }
        if (n > 5) {
            Fighter.say("Baritone is still stuck: " + last + ". I've stopped it, so please take a look.");
            strikes = 0; Report.auto("still stuck: " + last);
            if (Trip.on()) Trip.stuck(p, last); else BaritoneLink.command("cancel");
            return;
        }
        fixes++;
        boolean mining = !Shift.build && BaritoneLink.job.startsWith("mine"); Heal.Way r = Heal.Way.RESTART, w = Heal.Way.SHAKE, e = Heal.Way.ELSEWHERE, b = Heal.Way.BACK;
        List<Heal.Way> ways = c == Cause.SLOW_BLOCK ? mining ? List.of(e, r, b) : List.of(Heal.Way.AROUND, r, b, w) : c == Cause.BAG_FULL || c == Cause.ITEM ? List.of(Heal.Way.IGNORE, r, w, b) : c == Cause.WEDGED || c == Cause.MODDED ? mining ? List.of(w, r, e, b) : List.of(w, r, b) : mining ? List.of(r, w, e, b) : List.of(r, w, b);
        Heal.Way way = Heal.pick(p, c, ways, n); BlockState at = target(p); if (way == Heal.Way.AROUND && at == null) way = r; String did;
        switch (way) {
            case ELSEWHERE -> did = elsewhere(p);
            case AROUND -> { Block x = at.getBlock(); if (!Terrain.add("blocksToDisallowBreaking", List.of(x))) BaritoneLink.command("set blocksToDisallowBreaking " + avoid(x)); restart(); did = "Going around it."; }
            case IGNORE -> { if (!Terrain.setFalse("mineScanDroppedItems")) BaritoneLink.command("set mineScanDroppedItems false"); did = "I told it to ignore dropped items."; }
            case SHAKE -> { Fighter.setPause(true); wiggle = 30; did = "Shaking loose."; }
            case BACK -> { Fighter.setPause(true); wiggle = 70; did = "Stepping back a bit."; }
            default -> { restart(); did = "Planning again."; }
        }
        Fighter.say("Baritone is stuck: " + last + ". " + did);
    }

    private static final Set<String> avoided = new LinkedHashSet<>(List.of("minecraft:crafting_table", "minecraft:furnace", "minecraft:chest", "minecraft:trapped_chest"));
    private static String avoid(Block b) { avoided.add(BuiltInRegistries.BLOCK.getKey(b).toString()); return String.join(",", avoided); }

    static void restart() {
        if (Trip.on()) { Trip.again(); return; }
        if (Shift.build && !Shift.craft && Shift.state == Shift.State.WORK) { BaritoneLink.command("cancel"); Build.leave(); return; }
        String job = BaritoneLink.job;
        if (job.isEmpty()) return;
        // cancelling would throw away the goal the player set
        if (job.startsWith("path") || job.startsWith("thisway") || job.startsWith("goal")) { BaritoneLink.command("path"); return; }
        BaritoneLink.command("cancel");
        BaritoneLink.command(job);
    }

    /** Hops backwards while sneaking, so it can't step off an edge. */
    private static void wiggle(LocalPlayer p) {
        var o = Minecraft.getInstance().options;
        boolean on = --wiggle > 0;
        o.keyShift.setDown(on);
        o.keyDown.setDown(on);
        o.keyJump.setDown(on && wiggle % 10 < 5);
        if (!on) Fighter.setPause(false);
    }

    static void release() {
        if (wiggle == 0) return;
        wiggle = 0;
        var o = Minecraft.getInstance().options;
        o.keyShift.setDown(false); o.keyDown.setDown(false); o.keyJump.setDown(false);
        Fighter.setPause(false);
    }
}
