package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: a bag full of looted gear has to end up in the chests, also ones set into the floor. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class StashTest {
    static int t = -1, phase, mark; static boolean made; static BlockPos o;
    static Container box(ServerLevel l, BlockPos b) { return (Container) l.getChunkAt(b).getBlockEntity(b); }
    static int inside(ServerLevel l, Item i) { return box(l, o.offset(4, -1, 0)).countItem(i) + box(l, o.offset(4, -1, 3)).countItem(i); }
    static void loot(ServerLevel l) { var v = l.players().get(0).getInventory(); Item[] a = {Items.IRON_AXE, Items.IRON_PICKAXE, Items.LEATHER_LEGGINGS, Items.CHAINMAIL_LEGGINGS, Items.ENCHANTED_BOOK, Items.MUSIC_DISC_13, Items.SADDLE, Items.GOLDEN_PICKAXE, Items.GOLDEN_AXE, Items.IRON_SWORD, Items.IRON_SHOVEL, Items.TRIDENT, Items.IRON_HORSE_ARMOR, Items.POTION, Items.CHAINMAIL_HELMET, Items.LEATHER_BOOTS, Items.IRON_BOOTS, Items.SHEARS}; for (int i = 0; i < 26; i++) v.setItem(9 + i, new ItemStack(a[i % a.length])); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("stash")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("h" + System.currentTimeMillis(), new LevelSettings("h", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' free " + Gear.free(p));
        if (t == 40) { Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.SMITH, false); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); Fighter.put(Fighter.GEAR, true);
            srv.execute(() -> { o = l.players().get(0).blockPosition(); for (int z : new int[]{0, 3}) l.setBlockAndUpdate(o.offset(4, -1, z), Blocks.CHEST.defaultBlockState()); l.setBlockAndUpdate(o.offset(3, 0, 3), Blocks.BEDROCK.defaultBlockState()); l.setBlockAndUpdate(o.offset(3, 1, 3), Blocks.BEDROCK.defaultBlockState());
                for (int i = 0; i < 40; i++) l.setBlockAndUpdate(o.offset(80 + i * 3, -1, i % 3 * 3), Blocks.COAL_ORE.defaultBlockState());
                var q = l.players().get(0); FightTest.outfit(q); q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); q.getInventory().setItem(1, new ItemStack(Items.DIAMOND_SWORD)); q.getInventory().setItem(2, new ItemStack(Items.BREAD, 20)); q.getInventory().setItem(3, new ItemStack(Items.IRON_AXE)); }); }
        if (t == 90) { Home.here(p); // the second one was marked from a spot that's walled up now
            Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(4, -1, 0), Direction.UP, o.offset(3, 0, 0)).write(), new Home.Chest(o.offset(4, -1, 3), Direction.UP, o.offset(3, 0, 3)).write())); }
        switch (phase) {
            case 0 -> { if (t == 100) srv.execute(() -> loot(l)); if (t == 130) { Shift.startLoot(); phase = 1; mark = t; } } // a bag that's already full of loot, as in the user's game
            case 1 -> { if (!Shift.on && s > 40 || s > 2500) { int f = Gear.free(p); ShiftTest.log("after " + s + " free " + f + " bag " + p.getInventory().items.stream().filter(x -> !x.isEmpty()).toList());
                    FightTest.check(f >= 28, "put the looted gear away, " + f + " places free"); FightTest.check(p.getInventory().countItem(Items.DIAMOND_PICKAXE) == 1 && p.getInventory().countItem(Items.DIAMOND_SWORD) == 1 && p.getInventory().countItem(Items.IRON_AXE) == 1 && p.getInventory().countItem(Items.BREAD) >= 16, "kept its own tools and food");
                    FightTest.check(inside(l, Items.ENCHANTED_BOOK) == 2 && inside(l, Items.SADDLE) == 2 && inside(l, Items.IRON_AXE) == 2, "books, saddles and spare axes are in the chests"); phase = 2; mark = t; } }
            case 2 -> { // the first chest is full: everything has to go through the walled up one
                if (s == 5) srv.execute(() -> { var c = box(l, o.offset(4, -1, 0)); for (int i = 0; i < c.getContainerSize(); i++) c.setItem(i, new ItemStack(Items.COBBLESTONE, 64)); box(l, o.offset(4, -1, 3)).clearContent(); loot(l); });
                if (s == 40) Shift.startLoot(); if (s > 80 && !Shift.on || s > 2500) { FightTest.check(Gear.free(p) >= 26 && box(l, o.offset(4, -1, 3)).countItem(Items.ENCHANTED_BOOK) >= 1, "used the chest in the floor with its old spot blocked, free " + Gear.free(p) + " after " + s); phase = 3; mark = t; } }
            case 3 -> { // mining keeps everything it set out with
                if (s == 5) srv.execute(() -> { var q = l.players().get(0); q.getInventory().setItem(20, new ItemStack(Items.SHEARS)); q.getInventory().setItem(21, new ItemStack(Items.LEATHER_BOOTS)); q.teleportTo(o.getX() + 80.5, o.getY(), o.getZ() + .5); });
                if (s == 40) Shift.start(); if (s == 70) srv.execute(() -> { var v = l.players().get(0).getInventory(); v.add(new ItemStack(Items.LEATHER_BOOTS)); v.add(new ItemStack(Items.SADDLE)); v.add(new ItemStack(Items.DIAMOND, 5)); }); if (s == 100) Shift.comeHome();
                if (s > 160 && Shift.state == Shift.State.WORK && Shift.trips > 0 || s > 2500) { FightTest.check(p.getInventory().countItem(Items.SHEARS) == 1 && p.getInventory().countItem(Items.SADDLE) == 0 && p.getInventory().countItem(Items.DIAMOND) == 0, "mining: kept the shears, put away the saddle"); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
            default -> { }
        }
    }
}
