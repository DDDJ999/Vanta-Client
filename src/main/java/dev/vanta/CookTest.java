package dev.vanta;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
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

/** Developer test: cooked meat with Fire Aspect, with flint and steel, and from the furnace ("cook"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class CookTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; at = 0; }
    static int bag(Item i) { return Minecraft.getInstance().player.getInventory().countItem(i); }
    static int chest(Item i) { return ((Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0))).countItem(i); }
    static void give(int x, ItemStack... s) { run(() -> { var q = l().players().get(0); q.getInventory().clearContent(); for (int i = 0; i < s.length; i++) q.getInventory().setItem(i, s[i]); q.connection.teleport(o.getX() + x, o.getY(), o.getZ(), -90, 0); for (int i = 0; i < 4; i++) { var c = net.minecraft.world.entity.EntityType.COW.create(l()); c.setPos(o.getX() + x + 10 + i * 5, o.getY(), o.getZ() + i % 2 * 3); l().addFreshEntity(c); } }); }
    static boolean over(int max) { return at > 200 && (!Shift.on || at > max); }
    static int fires() { int n = 0; for (BlockPos b : BlockPos.betweenClosed(Minecraft.getInstance().player.blockPosition().offset(-40, -1, -20), Minecraft.getInstance().player.blockPosition().offset(40, 2, 20))) if (l().getBlockState(b).getBlock() instanceof BaseFireBlock) n++; return n; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("cook")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("k" + System.currentTimeMillis(), new LevelSettings("k", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' cooked " + bag(Items.COOKED_BEEF) + " raw " + bag(Items.BEEF) + " " + p.getMainHandItem() + " craft " + Craft.line(p));
        try { switch (phase) {
            case 0 -> { if (at == 20) run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(0, 0, 3), Blocks.FURNACE.defaultBlockState()); });
                if (at == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.MELT, Fighter.GEAR, Fighter.KIT, Fighter.SMITH)) Fighter.put(c, false); Fighter.put(Fighter.HUNT, List.of("minecraft:beef")); Fighter.put(Fighter.PREY, List.of()); Fighter.put(Fighter.COOKED, true); }
                if (at > 100 && Drops.ready() && Craft.ready()) { check(Drops.mobs(Items.COOKED_BEEF).contains("minecraft:cow"), "cooked beef can be picked too: " + Drops.mobs(Items.COOKED_BEEF)); next(); } }
            case 1 -> { if (at == 5) { ItemStack s = new ItemStack(Items.IRON_SWORD); s.enchant(PackTest.sv(net.minecraft.world.item.enchantment.Enchantments.FIRE_ASPECT), 1); give(300, new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.BREAD, 9), new ItemStack(Items.STONE, 1), new ItemStack(Items.STONE, 1), new ItemStack(Items.STONE, 1), new ItemStack(Items.STONE, 1), new ItemStack(Items.STONE, 1), new ItemStack(Items.STONE, 1), new ItemStack(Items.STONE, 1), new ItemStack(Items.STONE, 1), s); }
                if (at == 60) { Fighter.put(Fighter.HUNT_GOAL, 4); Shift.startHunt(); }
                if (at > 200 && (Shift.state != Shift.State.WORK || !Shift.on) || at > 2500) { int c = bag(Items.COOKED_BEEF) + chest(Items.COOKED_BEEF), r = bag(Items.BEEF) + chest(Items.BEEF); check(c >= 3 && r == 0, "Fire Aspect from the bag, though the axe hits harder: " + c + " cooked, " + r + " raw after " + at); Shift.stop("test"); next(); } }
            case 2 -> { if (at == 5) { run(() -> ((Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0))).clearContent()); give(700, new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.BREAD, 9)); }
                if (at == 60) { Fighter.put(Fighter.HUNT_GOAL, 4); Shift.startHunt(); } if (at == 200) ShiftTest.shot("cook_flint");
                if (at > 200 && (Shift.state != Shift.State.WORK || !Shift.on) || at > 2500) { int c = bag(Items.COOKED_BEEF) + chest(Items.COOKED_BEEF), r = bag(Items.BEEF) + chest(Items.BEEF); check(c >= 3 && c > r, "flint and steel: " + c + " cooked, " + r + " raw after " + at); check(fires() == 0, "and no fire left burning: " + fires()); check(p.getHealth() == 20, "without burning itself"); Shift.stop("test"); next(); } }
            case 3 -> { if (at == 5) { run(() -> { var c = (Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); c.clearContent(); c.setItem(0, new ItemStack(Items.COAL, 5)); }); Craft.forget(); give(1100, new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.BREAD, 9)); }
                if (at == 60) { Fighter.put(Fighter.HUNT_GOAL, 4); Shift.startHunt(); }
                if (over(6000)) { check(chest(Items.COOKED_BEEF) + bag(Items.COOKED_BEEF) >= 4 && chest(Items.BEEF) + bag(Items.BEEF) == 0, "the furnace at home: " + chest(Items.COOKED_BEEF) + " cooked, " + chest(Items.BEEF) + " raw in the chest after " + at + ": " + RunLog.recent.stream().limit(3).map(RunLog.Line::text).toList()); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; } }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
