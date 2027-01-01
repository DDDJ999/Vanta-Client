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

/** Developer test: makes its own gear at home. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class SmithTest {
    static int t = -1, phase, mark; static boolean made; static BlockPos o;
    static Container box(ServerLevel l, int z) { return (Container) l.getChunkAt(o.offset(5, 0, z)).getBlockEntity(o.offset(5, 0, z)); }
    static int all(ServerLevel l, Item i) { return box(l, 0).countItem(i) + box(l, 3).countItem(i); }
    static void setup(ServerLevel l, Runnable r) { ShiftTest.clearMobs(l); box(l, 0).clearContent(); box(l, 3).clearContent(); var q = l.players().get(0); q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.STONE_PICKAXE)); q.getInventory().setItem(1, new ItemStack(Items.WOODEN_SWORD)); q.getInventory().setItem(2, new ItemStack(Items.BREAD, 32)); r.run(); q.teleportTo(o.getX() + 60.5, o.getY(), o.getZ() + .5); }
    static String wears(net.minecraft.world.entity.player.Player p) { StringBuilder b = new StringBuilder(); for (ItemStack s : p.getArmorSlots()) b.append(s.getItem()).append(' '); return b.toString(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("smith")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("s" + System.currentTimeMillis(), new LevelSettings("s", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t % 100 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "'");
        switch (phase) {
            case 0 -> { if (t == 40) { Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); Fighter.put(Fighter.GEAR, true); Fighter.put(Fighter.SMITH, true); Fighter.put(Fighter.SMITH_KEEP, 16); Fighter.put(Fighter.KIT_BOX, new Home.Chest(new BlockPos(9, -60, 9), Direction.WEST, new BlockPos(8, -60, 9)).write()); Fighter.put(Fighter.NEARBY, true); MenuScreen.show("rules"); mc.setScreen(new MenuScreen(null));
                srv.execute(() -> { o = l.players().get(0).blockPosition(); l.setBlockAndUpdate(o.offset(5, 0, 0), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST)); l.setBlockAndUpdate(o.offset(5, 0, 3), Blocks.BARREL.defaultBlockState()); l.setBlockAndUpdate(o.offset(5, 0, -3), Blocks.CRAFTING_TABLE.defaultBlockState()); for (int i = 0; i < 40; i++) l.setBlockAndUpdate(o.offset(60 + i * 4, -1, i % 3 * 3), Blocks.COAL_ORE.defaultBlockState()); }); }
                if (t == 90) ShiftTest.shot("s_rules");
                if (t == 100) { mc.setScreen(null); Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(5, 0, 0), Direction.WEST, o.offset(3, 0, 0)).write(), new Home.Chest(o.offset(5, 0, 3), Direction.WEST, o.offset(3, 0, 3)).write()));
                    srv.execute(() -> setup(l, () -> { box(l, 0).setItem(3, new ItemStack(Items.DIAMOND, 30)); box(l, 3).setItem(5, new ItemStack(Items.IRON_INGOT, 64)); box(l, 3).setItem(6, new ItemStack(Items.IRON_INGOT, 9)); box(l, 0).setItem(9, new ItemStack(Items.BIRCH_LOG, 5)); })); }
                if (t == 160) { Shift.start(); phase = 1; mark = t; } }
            case 1 -> { if (s == 40 && Shift.state == Shift.State.WORK) Shift.comeHome(); if (s % 20 == 0 && mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen) ShiftTest.shot("s_craft");
                if (s > 60 && Shift.state == Shift.State.WORK && Shift.trips > 0 || s == 2400) { ShiftTest.log("made " + Smith.made + " wears " + wears(p) + " after " + s);
                    FightTest.check(p.getInventory().countItem(Items.DIAMOND_SWORD) == 1 && p.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), "sword and chestplate from diamonds");
                    FightTest.check(p.getItemBySlot(EquipmentSlot.LEGS).is(Items.IRON_LEGGINGS) && p.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && !p.getItemBySlot(EquipmentSlot.FEET).isEmpty(), "the rest from iron");
                    FightTest.check(all(l, Items.DIAMOND) + p.getInventory().countItem(Items.DIAMOND) >= 16 && all(l, Items.IRON_INGOT) >= 16 && p.getInventory().countItem(Items.DIAMOND) == 0, "left diamonds " + all(l, Items.DIAMOND) + " and iron " + all(l, Items.IRON_INGOT) + " at home");
                    ShiftTest.log("pickaxes " + p.getInventory().items.stream().filter(x -> x.is(net.minecraft.tags.ItemTags.PICKAXES)).toList()); phase = 2; mark = t; } }
            case 2 -> { // a second visit makes nothing twice
                if (s == 60) Shift.comeHome(); if (s > 100 && Shift.state == Shift.State.WORK || s == 2000) { FightTest.check(p.getInventory().countItem(Items.DIAMOND_SWORD) == 1 && Smith.made.isEmpty(), "nothing made twice: " + Smith.made); Shift.stop("next"); phase = 3; mark = t; } }
            case 3 -> { // no table: makes one out of the wood
                if (s == 5) srv.execute(() -> { l.setBlockAndUpdate(o.offset(5, 0, -3), Blocks.AIR.defaultBlockState()); setup(l, () -> { box(l, 0).setItem(3, new ItemStack(Items.IRON_INGOT, 64)); box(l, 0).setItem(4, new ItemStack(Items.STICK, 3)); }); });
                if (s == 60) Shift.start(); if (s == 100 && Shift.state == Shift.State.WORK) Shift.comeHome();
                if (s > 130 && Shift.state == Shift.State.WORK || s == 2000) { FightTest.check(all(l, Items.IRON_INGOT) + p.getInventory().countItem(Items.IRON_INGOT) == 64 && RunLog.recent.stream().anyMatch(x -> x.text().contains("crafting table")), "without a table it says so and leaves the iron: " + all(l, Items.IRON_INGOT)); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
            default -> { }
        }
    }
}
