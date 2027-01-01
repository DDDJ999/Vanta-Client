package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: keeping things in stock, from a second base chest, from ore, from animals, and between two trips ("stock"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class StockTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; at = 0; }
    static Container box(int z) { return (Container) l().getChunkAt(o.offset(3, 0, z)).getBlockEntity(o.offset(3, 0, z)); }
    static int home(Item i) { return box(0).countItem(i) + box(-3).countItem(i); }
    static String log() { return "" + RunLog.recent.stream().limit(6).map(RunLog.Line::text).toList(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("stock")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("st" + System.currentTimeMillis(), new LevelSettings("st", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' note " + Shift.note + " craft " + Craft.line(p));
        try { switch (phase) {
            case 0 -> { if (at == 20) run(() -> { var g = l().getGameRules(); g.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); g.getRule(GameRules.RULE_DAYLIGHT).set(false, l().getServer()); l().setDayTime(1000); o = l().players().get(0).blockPosition();
                    l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(3, 0, -3), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(0, 0, 3), Blocks.FURNACE.defaultBlockState()); l().setBlockAndUpdate(o.offset(-2, 0, 3), Blocks.CRAFTING_TABLE.defaultBlockState());
                    for (int i = 0; i < 60; i++) l().setBlockAndUpdate(o.offset(70 + i % 10, i / 30, -3 + i / 10 % 3), Blocks.COAL_ORE.defaultBlockState());
                    for (int i = 0; i < 12; i++) { var c = net.minecraft.world.entity.EntityType.COW.create(l()); c.setPos(o.getX() + 85 + i % 4 * 2, o.getY(), o.getZ() + 10 + i / 4 * 2); l().addFreshEntity(c); } });
                if (at == 40) run(() -> { box(0).setItem(0, new ItemStack(Items.COAL, 9)); box(-3).setItem(0, new ItemStack(Items.OAK_LOG, 64)); box(-3).setItem(1, new ItemStack(Items.RAW_IRON, 10)); box(-3).setItem(2, new ItemStack(Items.TORCH, 5)); var q = l().players().get(0).getInventory(); q.setItem(0, new ItemStack(Items.DIAMOND_SWORD)); q.setItem(1, new ItemStack(Items.DIAMOND_PICKAXE)); q.setItem(2, new ItemStack(Items.BREAD, 20)); q.setItem(3, new ItemStack(Items.DIAMOND_AXE)); });
                if (at == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.MELT, Fighter.GEAR, Fighter.KIT, Fighter.SMITH)) Fighter.put(c, false); Fighter.put(Fighter.STOCK, true); Fighter.put(Fighter.STOCK_LIST, List.of("minecraft:torch=64", "minecraft:iron_ingot=8", "minecraft:coal=24", "minecraft:leather=6", "minecraft:nether_star=1")); }
                if (at == 80) { MenuScreen.show("stock"); mc.setScreen(new MenuScreen(null)); } if (at == 100) ShiftTest.shot("stock_page"); if (at == 110) mc.setScreen(null);
                if (at > 140 && Craft.ready() && Drops.ready()) { check(Stock.list().size() == 5, "the list is read"); check(Stock.can(Items.PHANTOM_MEMBRANE) && !Stock.can(Items.BEDROCK), "knows what it can get"); Shift.startStock(); check(Shift.on, "it starts: "); next(); } }
            case 1 -> { boolean all = home(Items.TORCH) >= 32 && home(Items.IRON_INGOT) >= 4 && home(Items.COAL) >= 12 && home(Items.LEATHER) >= 6;
                if (all && !Stock.trouble("minecraft:nether_star").isEmpty() && !Shift.craft || at > 16000) { check(home(Items.TORCH) >= 32, "torches: " + home(Items.TORCH)); check(home(Items.IRON_INGOT) >= 4, "iron from the raw iron in the other chest: " + home(Items.IRON_INGOT)); check(home(Items.COAL) >= 12, "coal mined: " + home(Items.COAL)); check(home(Items.LEATHER) >= 6, "leather hunted: " + home(Items.LEATHER)); check(!Stock.trouble("minecraft:nether_star").isEmpty(), "says why not: " + Stock.trouble("minecraft:nether_star")); ShiftTest.log("took " + at + " " + log()); next(); } }
            case 2 -> { if (at == 200) { check(Shift.on && !Shift.craft, "and it waits at home: " + Shift.note); MenuScreen.show("stock"); mc.setScreen(new MenuScreen(null)); } if (at == 220) ShiftTest.shot("stock_done"); if (at == 230) { mc.setScreen(null); Shift.stop("test");
                    run(() -> { box(0).clearContent(); box(-3).clearContent(); box(-3).setItem(1, new ItemStack(Items.OAK_LOG, 64)); box(-3).setItem(0, new ItemStack(Items.COAL, 20)); }); Craft.forget(); Fighter.put(Fighter.STOCK_LIST, List.of("minecraft:torch=64")); Fighter.put(Fighter.HUNT, List.of("minecraft:beef")); Fighter.put(Fighter.PREY, List.of()); Fighter.put(Fighter.COOKED, false); Fighter.put(Fighter.HUNT_GOAL, 0); }
                if (at == 260) { Shift.startHunt(); next(); } }
            case 3 -> { if (at == 400) { check(Shift.on, "hunting goes on"); Shift.comeHome(); }
                if (at > 500 && home(Items.TORCH) >= 32 && Shift.state == Shift.State.WORK && !Shift.craft || at > 5000) { check(home(Items.TORCH) >= 32, "torches made between two trips: " + home(Items.TORCH)); check(Shift.on && Shift.hunt && !Shift.craft, "then back to hunting: " + Shift.describe() + " " + log()); check(Report.crashes == 0, "no bugs"); Shift.stop("test"); ShiftTest.done(); phase = 99; } }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
