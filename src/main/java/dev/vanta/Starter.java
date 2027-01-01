package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** A new world with empty hands: chops wood, makes a table and a chest, puts them down, calls that home, and then makes its first tools. */
final class Starter {
    enum Step { NONE, WOOD, SPOT, TABLE, PUT_TABLE, OPEN, CHEST, PUT_CHEST }
    static Step step = Step.NONE; private static int time, tries, walks; private static BlockPos table, chest, from; private static final int PLANKS = 32;
    static boolean busy() { return step != Step.NONE; }
    static void stop() { if (!busy()) return; var p = Minecraft.getInstance().player; if (p != null && p.containerMenu instanceof CraftingMenu) p.closeContainer(); step = Step.NONE; Smith.halt(); }
    private static void go(Step s) { step = s; time = 0; }
    private static boolean chestItem(ItemStack s) { return s.getItem() instanceof BlockItem b && b.getBlock() instanceof ChestBlock && !(b.getBlock() instanceof TrappedChestBlock); }
    private static int slot(LocalPlayer p, java.util.function.Predicate<ItemStack> f) { for (int i = 0; i < 36; i++) if (f.test(p.getInventory().getItem(i))) return i; return -1; }
    private static boolean hasChest(LocalPlayer p) { return slot(p, Starter::chestItem) >= 0; }
    /** Planks it can't do without */
    private static int least(LocalPlayer p) { return hasChest(p) ? 0 : 8 + (Gear.count(p, Items.CRAFTING_TABLE) > 0 || Road.near(p) != null ? 0 : 4); }

    /** Says what it's going to do, or why not. */
    static String start(LocalPlayer p) {
        if (!BaritoneLink.installed()) return "I need Baritone for this."; if (Home.foreign()) return "Your home is saved for another server. Press Same server or Home is here on the Work page first.";
        if (Home.set() && !Home.chests().isEmpty()) return "You have a home and a chest already."; if (busy()) return "I'm on it already.";
        if (Shift.on) Shift.stop("Stopped."); if (Trip.on()) Trip.clear(); BaritoneLink.wake(); BaritoneLink.command("cancel"); from = p.blockPosition(); table = chest = null; tries = walks = 0; Smith.begin(); go(Step.WOOD); return "Starting from nothing: wood, a table, a chest and your first tools.";
    }
    private static boolean fail(String s) { stop(); BaritoneLink.command("cancel"); Fighter.say(s); return false; }
    static String describe() { return switch (step) { case WOOD -> "chopping the first wood"; case SPOT -> "looking for a good spot"; case TABLE, PUT_TABLE -> "making a crafting table"; case OPEN, CHEST, PUT_CHEST -> "making the first chest"; default -> ""; }; }

    /** One tick. False when there's nothing (more) to do. */
    static boolean tick(LocalPlayer p) {
        if (!busy()) return false; if (Shift.on || Trip.on()) { stop(); return false; } time++;
        switch (step) {
            case WOOD -> {
                if (Kit.wood(p) >= PLANKS || hasChest(p)) { BaritoneLink.command("cancel"); go(Step.SPOT); return true; }
                if (Gear.free(p) < 3) return fail("My bag is full. Empty it a little, then try again."); if (time > 6000) return fail("I didn't get enough wood in 5 minutes, so I stopped. Bring me near some trees and try again.");
                if (time % 40 != 1 || BaritoneLink.working()) return true;
                if (tries++ < 3) { StringBuilder b = new StringBuilder("mine 8"); for (Block k : Ideas.trees(p)) b.append(' ').append(BuiltInRegistries.BLOCK.getKey(k)); BaritoneLink.command(b.toString()); return true; }
                if (Kit.wood(p) >= least(p)) { go(Step.SPOT); return true; }
                if (++walks > 8) return fail("I can't find any trees around here. Bring me near some and try again."); tries = 1; BlockPos b = Shift.hop(from, walks); BaritoneLink.command("goto " + b.getX() + " " + b.getZ());
            }
            case SPOT -> {
                if (time < 5) return true; if (time > 900) return fail("I found no room to put a chest down. Stand somewhere flat and try again.");
                if (time % 200 == 100 && !BaritoneLink.working()) { int k = time / 200; BaritoneLink.command("goto " + (from.getX() + (k % 2 == 0 ? 0 : 6 * k)) + " " + (from.getZ() + (k % 2 == 0 ? 6 * k : 0))); }
                if (!p.onGround() || p.isInWater() || time % 10 != 0) return true; table = Road.near(p); List<BlockPos> l = Road.free(p); if (table != null) l.remove(table);
                if (l.size() < (table == null ? 2 : 1)) return true; BaritoneLink.command("cancel"); if (table == null) { table = l.get(0); chest = l.get(1); } else chest = l.get(0);
                go(hasChest(p) ? Step.PUT_CHEST : p.level().getBlockState(table).is(Blocks.CRAFTING_TABLE) ? Step.OPEN : Step.TABLE);
            }
            case TABLE -> { if (time > 400) return fail("I couldn't make a crafting table."); if (time % Lag.gap() == 0 && Smith.table(p)) { if (Gear.count(p, Items.CRAFTING_TABLE) > 0) go(Step.PUT_TABLE); else return fail("I couldn't make a crafting table out of that wood."); } }
            case PUT_TABLE -> { if (p.level().getBlockState(table).is(Blocks.CRAFTING_TABLE)) { go(Step.OPEN); return true; } if (!put(p, table, s -> s.is(Items.CRAFTING_TABLE))) go(Step.SPOT); }
            case OPEN -> {
                if (p.containerMenu instanceof CraftingMenu) { Smith.begin(); go(Step.CHEST); return true; } if (time > 200) return fail("I couldn't open the crafting table."); if (time % 20 != 5) return true;
                Vec3 c = Vec3.atCenterOf(table); Fighter.look(p, c); Vec3 d = p.getEyePosition().subtract(c); Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(c, Direction.getNearest(d.x, d.y, d.z), table, false));
            }
            case CHEST -> {
                if (!(p.containerMenu instanceof CraftingMenu)) { if (hasChest(p)) go(Step.PUT_CHEST); else if (tries++ > 6) return fail("The crafting table kept closing."); else go(Step.OPEN); return true; }
                if (time > 600) return fail("I couldn't make a chest."); if (time < 6 || time % Lag.gap() != 0 || !Smith.chest(p)) return true;
                p.closeContainer(); if (hasChest(p)) go(Step.PUT_CHEST); else return fail("I couldn't make a chest out of that wood.");
            }
            case PUT_CHEST -> { if (p.level().getBlockState(chest).getBlock() instanceof ChestBlock) { done(p); return true; } if (!put(p, chest, Starter::chestItem)) go(Step.SPOT); }
            default -> { }
        }
        return true;
    }
    /** False when it doesn't work here. */
    private static boolean put(LocalPlayer p, BlockPos b, java.util.function.Predicate<ItemStack> what) {
        if (time > 160) return false; if (time % 10 != 5) return true; int s = slot(p, what); if (s < 0) return false; if (s > 8) { Gear.click(p, p.inventoryMenu, s, 7, ClickType.SWAP); return true; }
        p.getInventory().selected = s; Vec3 top = Vec3.atBottomCenterOf(b); Fighter.look(p, top); Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(top, Direction.UP, b.below(), false)); p.swing(InteractionHand.MAIN_HAND); return true;
    }
    private static void done(LocalPlayer p) {
        BlockPos b = chest; step = Step.NONE; if (!Home.set() || !Home.spot().near(p, 40)) Home.here(p); Vec3 d = p.position().subtract(Vec3.atBottomCenterOf(b)); Fighter.say(Home.addChest(p, b, Direction.getNearest(d.x, 0, d.z)));
        if (!Craft.ready()) { Fighter.say("Your first chest is set up."); return; } var bag = p.getInventory().items;
        if (Gear.best(p, 0) == 0) { Craft.order(Items.WOODEN_PICKAXE, 1); Craft.order(Items.STONE_PICKAXE, 1); } if (bag.stream().noneMatch(s -> s.is(net.minecraft.tags.ItemTags.SWORDS))) Craft.order(Items.STONE_SWORD, 1);
        if (bag.stream().noneMatch(s -> s.is(net.minecraft.tags.ItemTags.AXES))) Craft.order(Items.STONE_AXE, 1); if (Gear.food(p) == 0) Craft.order(Items.COOKED_BEEF, 8); if (Craft.orders.isEmpty()) return; Fighter.say("Your first chest is set up. Now your first tools and something to eat."); Shift.startCraft();
    }
}
