package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;

/** Looks after itself: gets tools, food and wood by itself instead of asking, sleeps, and starts by itself when the player walks away. */
final class Care {
    private static final List<Item> PICKS = List.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE);
    /** The simplest pickaxe that gets something out of at least one of these, or null when no ordinary one does. */
    static Item pickFor(List<Block> l) { for (Item i : PICKS) for (Block b : l) if (Gear.safely(() -> !b.defaultBlockState().requiresCorrectToolForDrops() || new ItemStack(i).isCorrectToolForDrops(b.defaultBlockState()))) return i; return null; }
    private static int tools, meals; private static long toolsAt, mealsAt;
    static void reset() { tools = meals = 0; meal = null; failed.clear(); }
    private static int looks; private static Item meal; private static final Map<Item, Long> failed = new HashMap<>();

    /** Home without a working tool: makes one, from nothing if need be. False when that isn't possible. */
    static boolean tool(LocalPlayer p) {
        if (!Fighter.SELF.get() || Home.chests().isEmpty()) return false;
        if (System.currentTimeMillis() - toolsAt > 3_600_000) tools = 0;
        if (++tools > 6) return false; toolsAt = System.currentTimeMillis();
        List<Block> l = Gear.blocks(Shift.list()); Item i = pickFor(l); if (i == null) return false;
        // one step better lasts longer, when the metal for it is there
        if (i != Items.DIAMOND_PICKAXE && Craft.stock(Items.IRON_INGOT) + Craft.bag(p, Items.IRON_INGOT) >= 3) i = Items.IRON_PICKAXE;
        Fighter.say("I have no working tools, so I'm making a " + Craft.name(i).toLowerCase(Locale.ROOT) + " myself.");
        Craft.need(i, i == Items.WOODEN_PICKAXE || i == Items.STONE_PICKAXE ? 2 : 1, "making a pickaxe"); Shift.startCraft(); return true;
    }
    /** Before going out: a pickaxe for the way, when all it has are used up. */
    static boolean pick(LocalPlayer p) { return pick(p, false); }
    static boolean pick(LocalPlayer p, boolean none) {
        if (!Fighter.SELF.get() || !none && !Shift.pickGone(p) || Craft.orders.size() > 6 || Craft.orders.stream().anyMatch(o -> o.why.equals("making a pickaxe"))) return false;
        if (System.currentTimeMillis() - toolsAt > 3_600_000) tools = 0; if (++tools > 6) return false; toolsAt = System.currentTimeMillis();
        Item i = Craft.stock(Items.IRON_INGOT) + Craft.bag(p, Items.IRON_INGOT) >= 3 ? Items.IRON_PICKAXE : Items.STONE_PICKAXE; Fighter.say("I have no pickaxe that still works, so I'm making one first."); Craft.need(i, i == Items.STONE_PICKAXE ? 2 : 1, "making a pickaxe"); return true;
    }
    /** Home without food: cooks or bakes what's there, or goes out for meat. */
    static boolean food(LocalPlayer p) {
        if (Fighter.SELF.get() && !Home.chests().isEmpty() && !Craft.seen(p) && looks < 600) { looks++; if (Stock.look(p)) { Shift.note = "looking for something to eat"; return true; } } else looks = 0; // not "none at home" before it has looked
        if (!Fighter.SELF.get() || Home.chests().isEmpty() || (System.currentTimeMillis() - mealsAt > 3_600_000 ? meals = 1 : ++meals) > 8) return false; mealsAt = System.currentTimeMillis();
        // something that didn't work out a moment ago isn't worth another try right away: 16 times "no room for a furnace" feeds nobody
        long now = System.currentTimeMillis(); if (meal != null) { if (Craft.stock(meal) + Craft.bag(p, meal) == 0) failed.put(meal, now); meal = null; } failed.values().removeIf(t -> now - t > 20 * 60_000);
        List<Item[]> ways = new ArrayList<>(List.of(Hunger.MEATS)); ways.add(new Item[]{Items.BAKED_POTATO, Items.POTATO}); Item[] bread = {Items.BREAD, Items.WHEAT}; ways.add(Craft.furnaces(p).isEmpty() ? 0 : ways.size(), bread); // bread needs no furnace
        for (Item[] x : ways) {
            if (failed.containsKey(x[0])) continue; int n = Craft.stock(x[1]) + Craft.bag(p, x[1]); if (x == bread) n = (n + 9 * (Craft.stock(Items.HAY_BLOCK) + Craft.bag(p, Items.HAY_BLOCK))) / 3; if (n < (x == bread ? 2 : 4)) continue;
            meal = x[0]; Fighter.say("I'm out of food, so I'm making " + Craft.name(x[0]).toLowerCase(Locale.ROOT) + "."); Craft.need(x[0], Math.min(32, n), "cooking"); Shift.startCraft(); return true;
        }
        Fighter.say("I'm out of food and there's none at home, so I'm going hunting."); Craft.need(Items.COOKED_BEEF, 12, "getting food"); Shift.startCraft(); return true;
    }
    /** A few basics nobody should have to ask for, once per visit and only from what's in the chests: an axe and a shovel. */
    static boolean basics(LocalPlayer p) {
        if (!Fighter.SELF.get() || !Fighter.SMITH.get() || Shift.loot || Craft.stock(Items.IRON_INGOT) < Fighter.SMITH_KEEP.get() + 4 || !Craft.ready()) return false;
        for (int kind : new int[]{3, 2}) if (Gear.best(p, kind) == 0 && Craft.preview(p, kind == 3 ? Items.IRON_SHOVEL : Items.IRON_AXE, 1).lack.isEmpty() && System.currentTimeMillis() - basicsAt > 20 * 60_000) { basicsAt = System.currentTimeMillis(); Craft.need(kind == 3 ? Items.IRON_SHOVEL : Items.IRON_AXE, 1, "making tools"); Shift.startCraft(); return true; }
        return false;
    }
    private static long basicsAt;

    // ---------------------------------------------------------------- sleeping

    private static int sleeping;
    /** At night, at home, with a bed close by: sleeps until it's day or somebody gets up. True while it's at it. */
    static boolean sleep(LocalPlayer p) {
        if (!Fighter.SLEEP.get() || !p.level().dimensionType().bedWorks() || sleeping < 0) { if (sleeping < 0) sleeping++; return false; }
        if (p.isSleeping()) { Shift.note = "sleeping"; if (++sleeping > (p.connection.getOnlinePlayers().size() > 1 ? 900 : 2400)) { p.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.STOP_SLEEPING)); sleeping = -6000; } return true; }
        long t = p.level().getDayTime() % 24000; if (t < 12600 || t > 23400) { sleeping = 0; bed = null; Storage.dropUse(p); return false; }
        if (bed == null) { BlockPos h = Home.spot().pos(); for (BlockPos b : BlockPos.withinManhattan(h, 10, 4, 10)) if (p.level().getBlockState(b).getBlock() instanceof BedBlock && !p.level().getBlockState(b).getValue(BedBlock.OCCUPIED)) { bed = b.immutable(); break; } if (bed == null) { sleeping = -1200; return false; } }
        Shift.note = "going to bed"; if (++sleeping > 500) { sleeping = -6000; bed = null; Storage.dropUse(p); return false; }
        var s = p.level().getBlockState(bed); if (!(s.getBlock() instanceof BedBlock)) { bed = null; return true; }
        // the game only lets you in from right next to it
        BlockPos head = s.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD ? bed : bed.relative(s.getValue(BedBlock.FACING));
        if (Math.abs(p.getX() - head.getX() - 0.5) > 2.6 || Math.abs(p.getZ() - head.getZ() - 0.5) > 2.6 || Math.abs(p.getY() - head.getY()) > 1.8) {
            if (sleeping % 100 == 1) { Home.Chest c = Storage.stand(p, head); if (c == null) c = Storage.stand(p, bed); if (c == null || sleeping > 400) { RunLog.add("I can't get to the bed at " + bed.toShortString()); sleeping = -6000; bed = null; BaritoneLink.command("cancel"); return false; } BaritoneLink.command("goto " + c.stand().getX() + " " + c.stand().getY() + " " + c.stand().getZ()); }
            clicks = 0; return true;
        }
        if (BaritoneLink.working()) BaritoneLink.command("cancel");
        if (sleeping % 40 == 0) { if (++clicks > 4) { RunLog.add("The bed won't let me in"); sleeping = -6000; clicks = 0; bed = null; return false; } var at = net.minecraft.world.phys.Vec3.atCenterOf(bed); Fighter.look(p, at); net.minecraft.client.Minecraft.getInstance().gameMode.useItemOn(p, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(at, net.minecraft.core.Direction.UP, bed, false)); }
        return true;
    }
    private static int clicks;
    private static BlockPos bed;

    // ---------------------------------------------------------------- starting by itself

    private static long input = System.currentTimeMillis(); private static int countdown; private static boolean mine; private static double mx, my;
    /** The player touched the mouse or the keyboard. */
    static void touched() { Night.touched();
        input = System.currentTimeMillis();
        if (countdown > 0) { countdown = 0; Fighter.say("You're here, so I'm not starting."); }
        if (mine && Shift.on && Minecraft.getInstance().screen == null) { mine = false; Shift.stop("You're back, so I stopped."); } else if (!Shift.on) mine = false;
    }
    static boolean byItself() { return mine; }
    static void stopped() { if (!mine) input = System.currentTimeMillis() + 5 * 60_000; mine = false; } // stopped by hand: leave it alone for a while
    static void tick(LocalPlayer p) {
        var m = Minecraft.getInstance().mouseHandler; if (Minecraft.getInstance().isWindowActive() && (Math.abs(m.xpos() - mx) > 2 || Math.abs(m.ypos() - my) > 2)) { mx = m.xpos(); my = m.ypos(); if (Minecraft.getInstance().screen != null || !Shift.on) touched(); }
        if (Fighter.AWAY.get() == 0 || Shift.on || Shift.busy() || Trip.on() || Trip.protect || BaritoneLink.working() || Fighter.held || p.isDeadOrDying()) { countdown = 0; return; }
        if (Minecraft.getInstance().screen != null && !(Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.PauseScreen)) { countdown = 0; return; }
        if (System.currentTimeMillis() - input < Fighter.AWAY.get() * 60_000L) return;
        if (Home.foreign() || Shift.missing(p, false) != null) return;
        if (countdown == 0) { countdown = 300; Fighter.say("You've been away for " + (Fighter.AWAY.get() == 1 ? "a minute" : Fighter.AWAY.get() + " minutes") + ", so I'll start working in 15 seconds. Move or press anything to stop me."); }
        else if (--countdown == 1) { countdown = 0; mine = true; if (Minecraft.getInstance().screen != null) Minecraft.getInstance().setScreen(null); Shift.start(); if (!Shift.on) { mine = false; input = System.currentTimeMillis(); } }
    }
}
