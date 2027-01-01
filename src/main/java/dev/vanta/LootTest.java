package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: looting with the pack's real mods, the pause button and the keys. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class LootTest {
    static int t = -1, phase, mark, inChest, cobble; static boolean made, in; static BlockPos o; static Vec3 last; static double jump; static float wasX;
    static void check(boolean b, String s) { PackTest.check(b, s); }
    static void next() { phase++; mark = t; }
    static void click(Minecraft mc, String s) { for (var c : List.copyOf(mc.screen.children())) if (c instanceof AbstractButton b && b.getMessage().getString().equals(s)) { b.onPress(); return; } check(false, "no button " + s); }
    static int count(Level l, BlockPos b, Item i) { return l.getChunkAt(b).getBlockEntity(b) instanceof Container c ? c.countItem(i) : -1; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("loot")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("l" + System.currentTimeMillis(), new LevelSettings("l", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' chests " + Loot.chests + " items " + Loot.taken + " packed " + Pack.stashed + " free " + Gear.free(p) + " pos " + (o == null ? "" : p.blockPosition().subtract(o).toShortString()) + " screen " + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()));
        if (phase == 1 && Shift.state == Shift.State.WORK) { if (last != null && s > 100 && p.isAlive()) jump = Math.max(jump, last.distanceTo(p.position())); last = p.position(); } else if (phase == 1) last = null;
        switch (phase) {
            case 0 -> { if (t == 40) { for (var c : List.of(Fighter.CHESTS, Fighter.MINE, Fighter.KEEP, Fighter.TOSS)) Fighter.put((net.neoforged.neoforge.common.ModConfigSpec.ConfigValue) c, List.of()); Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.BIN, ""); Fighter.put(Fighter.GEAR, true); Fighter.put(Fighter.JUNK, true); Fighter.put(Fighter.TRASH, true); Fighter.put(Fighter.LOOT_ANY, false); Fighter.put(Fighter.LOOT_RANGE, 96); Fighter.put(Fighter.RADIUS, 0); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.PARKOUR, true); Fighter.put(Fighter.GOAL, 0); Fighter.put(Fighter.HOURS, 0);
                    srv.execute(() -> { var q = l.players().get(0); o = q.blockPosition(); q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); q.getInventory().setItem(1, new ItemStack(Items.BREAD, 32));
                        q.setItemSlot(EquipmentSlot.CHEST, new ItemStack(PackTest.item("sophisticatedbackpacks:backpack")));
                        for (int i = 2; i < 9; i++) q.getInventory().setItem(i, new ItemStack(Items.BRICK, 64)); for (int i = 9; i < 29; i++) q.getInventory().setItem(i, new ItemStack(Items.CLAY_BALL, 64)); for (int i = 29; i < 34; i++) q.getInventory().setItem(i, new ItemStack(Items.COBBLED_DEEPSLATE, 64));
                        q.getInventory().setItem(34, new ItemStack(PackTest.item("minecraft:string"), 64));
                        PackTest.put(l, o.offset(4, 0, 2), "minecraft:chest"); PackTest.put(l, o.offset(4, 0, 4), "minecraft:chest"); PackTest.put(l, o.offset(4, 0, -2), "trashcans:item_trash_can");
                        var home = (ChestBlockEntity) l.getBlockEntity(o.offset(4, 0, 4)); home.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); home.setItem(1, new ItemStack(Items.DIAMOND_SWORD)); home.setItem(2, new ItemStack(Items.IRON_HELMET)); home.setItem(3, new ItemStack(Items.DIAMOND_HELMET)); home.setItem(4, new ItemStack(Items.IRON_BOOTS)); home.setItem(5, new ItemStack(Items.TORCH, 64)); home.setItem(6, new ItemStack(Items.STONE_PICKAXE)); home.setItem(7, new ItemStack(Items.DIAMOND_CHESTPLATE)); Fighter.put(Fighter.BRING, List.of("minecraft:torch"));
                        int n = 0; for (String id : new String[]{"lootr:lootr_chest", "lootr:lootr_barrel", "lootr:lootr_chest", "lootr:lootr_chest", "lootr:lootr_barrel", "lootr:lootr_chest"}) { BlockPos b = o.offset(80 + n * 9, n == 3 ? -2 : 0, n % 2 * 6); if (n == 3) { l.setBlockAndUpdate(b.above(), Blocks.AIR.defaultBlockState()); } PackTest.put(l, b, id); if (l.getBlockEntity(b) instanceof RandomizableContainerBlockEntity r) r.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, ResourceLocation.parse("minecraft:chests/simple_dungeon")), 100 + n); else check(false, "no loot block " + id + " " + l.getBlockEntity(b)); n++; }
                        PackTest.put(l, o.offset(95, 0, -4), "minecraft:chest"); ((ChestBlockEntity) l.getBlockEntity(o.offset(95, 0, -4))).setItem(0, new ItemStack(Items.NETHERITE_INGOT, 5)); }); }
                if (t == 80) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(4, 0, 2), Direction.WEST, o.offset(3, 0, 2)).write(), new Home.Chest(o.offset(4, 0, 4), Direction.WEST, o.offset(3, 0, 4)).write())); Fighter.put(Fighter.BIN, new Home.Chest(o.offset(4, 0, -2), Direction.WEST, o.offset(3, 0, -2)).write()); Gear.choice(Items.STRING, 2); }
                // starting without a list goes straight to the list, from the pause screen's menu too
                if (t == 85) { MenuScreen.show("work"); mc.setScreen(new MenuScreen(new PauseScreen(true))); click(mc, "Start working"); check(mc.screen instanceof MenuScreen && MenuScreen.on("blocks") && !Shift.on, "Start without a list opens the list right there"); }
                if (t == 90) { mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), 344, 0, 1, 0); check(mc.screen == null, "Right Shift closes the menu back to the game"); }
                if (t == 95) mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), 344, 0, 1, 0);
                if (t == 97) { mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), 344, 0, 0, 0); check(mc.screen instanceof MenuScreen, "Right Shift opens it, " + mc.screen); }
                if (t == 100) { srv.execute(() -> l.players().get(0).teleportTo(o.getX() + 74.5, o.getY(), o.getZ() + .5)); if (mc.screen != null) mc.setScreen(null); }
                if (t == 160) { MenuScreen.show("loot"); mc.setScreen(new MenuScreen(null)); }
                if (t == 175) { ShiftTest.shot("n_loot"); check(Loot.scan(p).size() == 6, "sees 6 loot chests and not the ordinary one: " + Loot.scan(p).size()); MenuScreen.show("items"); mc.setScreen(new MenuScreen(null)); }
                if (t == 185) { ShiftTest.shot("n_items"); MenuScreen.show("loot"); mc.setScreen(new MenuScreen(null)); click(mc, "Loot nearby chests"); check(Shift.on && mc.screen == null, "starts looting and goes back to the game"); next(); } }
            case 1 -> { if (Loot.chests == 1 && !Loot.open() && cobble == 0) { cobble = 1; srv.execute(() -> { var inv = l.players().get(0).getInventory(); int left = inv.items.stream().mapToInt(i -> i.isEmpty() ? 1 : 0).sum() - 2; for (int i = 9; i < 36 && left > 0; i++) if (inv.getItem(i).isEmpty()) { inv.setItem(i, new ItemStack(Items.QUARTZ, 64)); left--; } }); }
                if (s == 60) ShiftTest.shot("n_run");
                if (!Shift.on || s > 6000) { check(Loot.chests == 6, "emptied every loot chest, " + Loot.chests + ": " + Shift.note); check(jump < 4, "walked between them, biggest step " + jump); check(Pack.stashed > 0, "used the backpack for " + Pack.stashed); check(!Pack.holding(), "took its things out of the backpack again");
                    check(count(l, o.offset(95, 0, -4), Items.NETHERITE_INGOT) == 5, "left the ordinary chest alone"); int clay = count(l, o.offset(4, 0, 2), Items.CLAY_BALL) + count(l, o.offset(4, 0, 4), Items.CLAY_BALL); check(clay == 1280, "good things are in the home chests, clay " + clay + ", haul " + Shift.haul());
                    int bad = 0; for (Item i : new Item[]{Items.COBBLED_DEEPSLATE, Items.STRING, Items.ROTTEN_FLESH}) bad += count(l, o.offset(4, 0, 2), i) + count(l, o.offset(4, 0, 4), i); check(bad == 0, "no rubbish in the chests, " + bad); check(p.getInventory().countItem(Items.STRING) == 0 && p.getInventory().countItem(Items.COBBLED_DEEPSLATE) <= 128, "rubbish went into the real trash can, " + Shift.trashed); check(p.getItemBySlot(EquipmentSlot.CHEST).is(PackTest.item("sophisticatedbackpacks:backpack")), "still wears the backpack"); check(Home.spot().near(p, 30), "ended at home");
                    check(p.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET) && p.getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS), "took the best armor from home and wears it: " + p.getItemBySlot(EquipmentSlot.HEAD) + " " + p.getItemBySlot(EquipmentSlot.FEET)); boolean sword = false; for (int i = 0; i < 9; i++) sword |= p.getInventory().getItem(i).is(Items.DIAMOND_SWORD); check(sword && p.getInventory().countItem(Items.DIAMOND_PICKAXE) == 1, "took the diamond pickaxe, and the sword is in the hotbar"); check(p.getInventory().countItem(Items.STONE_PICKAXE) == 0 && p.getInventory().countItem(Items.DIAMOND_CHESTPLATE) == 0, "left the worse pickaxe, and the chestplate because of the backpack"); check(p.getInventory().countItem(Items.TORCH) == 64, "brought the torches"); next(); } }
            case 2 -> { // pause
                if (s == 5) { Fighter.panic(); srv.execute(() -> { for (int i = 0; i < 60; i++) l.setBlockAndUpdate(o.offset(70 + i * 3, -1, 20 + i % 3 * 3), Blocks.IRON_ORE.defaultBlockState()); l.players().get(0).teleportTo(o.getX() + 70.5, o.getY(), o.getZ() + 18.5); }); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); }
                if (s == 60) Shift.start();
                if (s == 300) { check(Dig.mined > 0, "mining, " + Dig.mined); mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), 346, 0, 1, 0); }
                if (s == 310) { mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), 346, 0, 0, 0); inChest = Dig.mined; last = p.position(); check(Fighter.held, "Right Alt pauses"); }
                if (s == 500) { ShiftTest.shot("n_paused"); check(Dig.mined <= inChest + 1 && p.position().distanceTo(last) < 1.5 && Shift.on, "stood still for 10 seconds, " + (Dig.mined - inChest)); MenuScreen.show("work"); mc.setScreen(new MenuScreen(null)); }
                if (s == 505) { ShiftTest.shot("n_work"); click(mc, "Continue"); mc.setScreen(null); }
                if (s == 800) { check(Dig.mined > inChest + 1, "went on after that, " + (Dig.mined - inChest)); Fighter.panic(); next(); } }
            case 3 -> { // a mine command the player typed, with a full bag
                if (s == 5) srv.execute(() -> { var q = l.players().get(0); q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); q.getInventory().setItem(1, new ItemStack(Items.BREAD, 32)); for (int i = 2; i < 36; i++) q.getInventory().setItem(i, new ItemStack(i < 9 ? Items.COBBLESTONE : Items.BRICK, 64)); for (int z = 2; z < 5; z += 2) ((Container) l.getBlockEntity(o.offset(4, 0, z))).clearContent(); });
                if (s == 30) BaritoneLink.command("mine minecraft:iron_ore");
                if (s > 100 && !Shift.busy() && count(l, o.offset(4, 0, 2), Items.BRICK) > 0 && BaritoneLink.working() || s == 2500) { check(count(l, o.offset(4, 0, 2), Items.BRICK) + count(l, o.offset(4, 0, 4), Items.BRICK) == 27 * 64, "unloaded for a typed mine command"); check(!Home.spot().near(p, 40) && BaritoneLink.working() && !Shift.on, "and went back to it"); BaritoneLink.command("cancel"); next(); } }
            case 4 -> { // the Get gear button, away from home and without a job
                if (s == 5) srv.execute(() -> { var q = l.players().get(0); q.getInventory().clearContent(); q.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY); q.getInventory().setItem(20, new ItemStack(Items.BRICK, 64)); ((Container) l.getBlockEntity(o.offset(4, 0, 4))).setItem(20, new ItemStack(Items.NETHERITE_HELMET)); ((Container) l.getBlockEntity(o.offset(4, 0, 4))).setItem(21, new ItemStack(Items.IRON_PICKAXE)); q.teleportTo(o.getX() + 150.5, o.getY(), o.getZ() + .5); });
                if (s == 60) { MenuScreen.show("work"); mc.setScreen(new MenuScreen(null)); click(mc, "Get gear"); }
                if (s > 100 && !Shift.busy() && p.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET) && !Home.spot().near(p, 100) || s == 1500) { check(p.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET) && p.getInventory().countItem(Items.IRON_PICKAXE) == 1, "Get gear: wears the helmet and has a pickaxe"); check(p.getInventory().countItem(Items.BRICK) == 64, "and kept what was in the bag"); check(!Home.spot().near(p, 100) && !Shift.busy(), "and came back"); next(); } }
            case 99 -> { }
            default -> { // the player's own 40 emeralds are in the backpack; 17 more go in and exactly 17 come out
                if (s == 10) { Fighter.panic(); Pack.reset(); srv.execute(() -> { var q = l.players().get(0).getInventory(); q.clearContent(); q.setItem(12, new ItemStack(Items.EMERALD, 40)); l.players().get(0).setItemSlot(EquipmentSlot.CHEST, new ItemStack(PackTest.item("sophisticatedbackpacks:backpack"))); }); }
                if (s > 40 && s < 200 && !in) in = !Pack.stash(p, Set.of());
                if (s == 200) { check(in && p.getInventory().countItem(Items.EMERALD) == 0, "40 emeralds are in the backpack"); Pack.reset(); Pack.wipe(); in = false; srv.execute(() -> { var q = l.players().get(0).getInventory(); q.setItem(12, new ItemStack(Items.EMERALD, 17)); }); }
                if (s > 220 && s < 400 && !in) in = !Pack.stash(p, Set.of());
                if (s == 400) { check(Pack.held(Items.EMERALD) == 17, "17 more went in: " + Pack.held(Items.EMERALD)); in = false; }
                if (s > 410 && s < 700 && !in) in = !Pack.unload(p);
                if (s == 700) { check(in && p.getInventory().countItem(Items.EMERALD) == 17 && !Pack.holding(), "took out exactly its own 17: " + p.getInventory().countItem(Items.EMERALD)); check(Report.crashes == 0, "no bugs caught, " + Report.crashes); ShiftTest.done(); } }
        }
    }
}
