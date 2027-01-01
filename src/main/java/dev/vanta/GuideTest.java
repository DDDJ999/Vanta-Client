package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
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

/** Takes the pictures for the guide: starting from nothing in a real forest, and then every page. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class GuideTest {
    static int t = -1, phase, mark, page, wait; static boolean made; static Starter.Step seen = Starter.Step.NONE; static final Set<String> took = new HashSet<>();
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; mark = t; }
    static void shot(String n) { if (took.add(n)) ShiftTest.shot("guide_" + n); }
    static boolean click(String label) { var s = Minecraft.getInstance().screen; if (s != null) for (var c : List.copyOf(s.children())) if (c instanceof AbstractButton b && b.getMessage().getString().split("\t")[0].equals(label)) { b.onPress(); return true; } ShiftTest.log("no button " + label); return false; }
    /** Baritone's own lines and commands out of the pictures */
    @SuppressWarnings("unchecked") static void quiet(Minecraft mc) { try { var c = mc.gui.getChat(); var f = ChatComponent.class.getDeclaredField("allMessages"); f.setAccessible(true); var l = (List<net.minecraft.client.GuiMessage>) f.get(c); if (l.removeIf(m -> { String x = m.content().getString(); return x.contains("[Baritone]") || x.contains("BlockOptionalMeta") || x.startsWith("Spread") || x.startsWith("Teleported") || x.contains("server keeps pulling") || x.contains("JourneyMap") || x.contains("made the advancement"); })) c.rescaleChat(); } catch (ReflectiveOperationException e) { ShiftTest.log("chat " + e); } }
    /** The mouse in the corner, so that no explanation covers the page */
    static void away(Minecraft mc) { for (String n : new String[]{"xpos", "ypos"}) try { var f = net.minecraft.client.MouseHandler.class.getDeclaredField(n); f.setAccessible(true); f.setDouble(mc.mouseHandler, 2); } catch (ReflectiveOperationException e) { ShiftTest.log("mouse " + e); } }
    static void type(String x) { var s = Minecraft.getInstance().screen; if (s != null) for (var c : s.children()) if (c instanceof EditBox b) { b.setValue(x); return; } }
    static void open(String tab) { MenuScreen.show(tab); Minecraft.getInstance().setScreen(new MenuScreen(null)); }
    static final String[] PAGES = {"work", "base", "blocks", "craft", "build", "loot", "farm", "find", "travel", "team", "pvp", "log", "settings", "stock", "goal", "clean", "routine", "where", "colony", "safety", "rules", "items", "kit", "mobs", "map", "mods", "enchant", "other", "report"};
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("guide")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(10); mc.options.bobView().set(false);
            mc.createWorldOpenFlows().createFreshLevel("g" + System.currentTimeMillis(), new LevelSettings("g", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(4242L, true, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; int s = t - mark; mc.getToasts().clear(); if (mc.screen != null) away(mc); quiet(mc);
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Starter.step + " '" + Shift.describe() + "' " + p.blockPosition().toShortString());
        try { switch (phase) {
            case 0 -> {
                if (s == 40) run(() -> { var g = l().getGameRules(); g.getRule(GameRules.RULE_DAYLIGHT).set(false, l().getServer()); g.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, l().getServer()); l().setDayTime(3000); l().setWeatherParameters(99999, 0, false, false); var q = l().players().get(0);
                    var f = l().findClosestBiome3d(b -> b.is(net.minecraft.world.level.biome.Biomes.FOREST) || b.is(net.minecraft.world.level.biome.Biomes.BIRCH_FOREST), q.blockPosition(), 3000, 32, 64); if (f != null) { l().getChunkAt(f.getFirst()); BlockPos b = l().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, f.getFirst()); q.teleportTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5); } q.getInventory().clearContent(); });
                if (s == 200) { Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.HOME_ON, ""); Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.MINE, List.of()); Fighter.put(Fighter.BRIGHT, false); }
                if (s == 300) { p.setXRot(12); shot("01_in_game_corner"); } if (s == 320) { mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)); } if (s == 335) { shot("02_logo_button_in_menu"); mc.setScreen(null); }
                if (s == 345) open("work"); if (s == 400) { shot("03_work_page_first_time"); mc.setScreen(null); } if (s == 410) { NewTest.wipe(); mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("vanta start from nothing")); } if (s == 425) { shot("04_type_vanta_in_chat"); mc.setScreen(null); Talk.typed("vanta start from nothing"); next(); } }
            case 1 -> { // the first chest
                var st = Starter.step; if (st != seen) { seen = st; wait = 0; } wait++;
                if (st == Starter.Step.WOOD && Kit.wood(p) > 4) shot("05_chopping_wood"); if (st == Starter.Step.OPEN && wait == 2) shot("06_table_placed"); if (st == Starter.Step.CHEST && !took.contains("07_making_the_chest") && p.containerMenu.getSlot(0).getItem().getItem() instanceof BlockItem b && b.getBlock() instanceof ChestBlock) shot("07_making_the_chest");
                if (!Home.chests().isEmpty() && !Starter.busy()) { if (!took.contains("08_home_and_chest")) { shot("08_home_and_chest"); mark = t; } if (Shift.on && Shift.state == Shift.State.WORK && Dig.mined > 0) shot("09_getting_stone"); if (Craft.active() && mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && s > 60) shot("10_crafting_by_itself"); if (s > 3600 || s > 200 && !Shift.on && !Shift.busy()) { Fighter.halt(); next(); } } else if (s > 6000) { ShiftTest.log("FAIL no chest"); Fighter.halt(); next(); } }
            case 2 -> { // a small base to show the pages with
                if (s == 20) { BlockPos h = Home.set() ? Home.spot().pos() : p.blockPosition(); run(() -> { var q = l().players().get(0); q.teleportTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5); q.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); q.getInventory().setItem(1, new ItemStack(Items.DIAMOND_SWORD)); q.getInventory().setItem(8, new ItemStack(Items.COOKED_BEEF, 32)); int[][] at = {{3, -2}, {3, 0}, {3, 2}};
                    Item[][] in = {{Items.DIAMOND, Items.IRON_INGOT, Items.GOLD_INGOT, Items.REDSTONE, Items.COAL, Items.LAPIS_LAZULI}, {Items.OAK_LOG, Items.OAK_PLANKS, Items.COBBLESTONE, Items.STONE, Items.GLASS, Items.BIRCH_LOG}, {Items.COOKED_BEEF, Items.BREAD, Items.CARROT, Items.WHEAT, Items.ENDER_PEARL, Items.BONE}};
                    for (int x = -5; x < 8; x++) for (int z = -6; z < 7; z++) for (int y = -1; y < 5; y++) { BlockPos b = h.offset(x, y, z); var was = l().getBlockState(b); if (was.getBlock() instanceof ChestBlock || was.is(Blocks.CRAFTING_TABLE)) continue; l().setBlock(b, (y < 0 ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), 2); }
                    for (int i = 0; i < 3; i++) { BlockPos b = h.offset(at[i][0], 0, at[i][1]); l().setBlockAndUpdate(b.below(), Blocks.GRASS_BLOCK.defaultBlockState()); l().setBlockAndUpdate(b.above(), Blocks.AIR.defaultBlockState()); l().setBlockAndUpdate(b, Blocks.BARREL.defaultBlockState()); var c = (Container) l().getBlockEntity(b); for (int k = 0; k < 6; k++) c.setItem(k * 2, new ItemStack(in[i][k], 20 + k * 7)); } }); }
                if (s == 60) { BlockPos h = Home.spot().pos(); for (int z : new int[]{-2, 0, 2}) Home.addChest(p, h.offset(3, 0, z), Direction.WEST); Fighter.put(Fighter.MINE, List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:iron_ore", "minecraft:deepslate_iron_ore", "minecraft:gold_ore", "minecraft:coal_ore")); Waypoints.save("Village", new Home.Spot("minecraft:overworld", h.offset(220, 0, 40)), 0x55FF55); }
                if (s == 80) { p.setYRot(-90); p.setXRot(18); NewTest.wipe(); } if (s == 100) { shot("11_a_small_base"); Shift.startSort(); } if (s > 160 && mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) shot("12_sorting_chests"); if (s > 160 && !Shift.on && !Shift.busy() || s > 1500) { Fighter.halt(); page = 0; next(); } }
            case 3 -> { if (s == 1) { Fighter.put(Fighter.STOCK_LIST, List.of("minecraft:cooked_beef=64", "minecraft:torch=128", "minecraft:oak_planks=128")); Routine.put(List.of(new Routine.Step("crops", 20), new Routine.Step("mine", 60), new Routine.Step("sort", 0), new Routine.Step("stock", 0))); } if (page >= PAGES.length) { next(); return; } int n = s % 50; if (n == 1) open(PAGES[page]); if (n == 6 && PAGES[page].equals("goal")) type("diamond chestplate"); if (n == 6 && PAGES[page].equals("craft")) type("piston"); if (n == 45) { shot(String.format("%02d_page_%s", 20 + page, PAGES[page])); page++; } }
            case 4 -> { // pages inside pages
                if (s == 5) open("work"); if (s == 10) click("Chests"); if (s == 40) shot("60_home_chests"); if (s == 45) MenuScreen.make(Items.PISTON, null); if (s == 90) shot("61_make_a_piston"); if (s == 95) MenuScreen.search("diamond"); if (s == 96) mc.setScreen(new MenuScreen(null)); if (s == 140) shot("62_search_blocks"); if (s == 145) mc.setScreen(null);
                if (s == 150) { NewTest.wipe(); Talk.typed("vanta where are my diamonds"); } if (s == 154) Talk.typed("vanta how many iron ingots"); if (s == 158) Talk.typed("vanta what are you doing"); if (s == 164) mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("vanta get me 20 pistons")); if (s == 180) { shot("63_talking_to_vanta"); mc.setScreen(null); NewTest.wipe(); Talk.typed("vanta make 32 torches"); }
                if (s > 200 && Craft.active() && mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen) shot("64_making_torches"); if (s > 230 && !Shift.on && !Shift.busy() || s > 1800) { Fighter.halt(); next(); } }
            case 5 -> { if (s == 20) { NewTest.wipe(); Shift.start(); } if (s == 200) shot("65_going_to_mine"); if (Dig.mined > 5 && s > 300) shot("66_mining"); if (s == 1600) { open("work"); } if (s == 1640) { shot("67_work_page_while_working"); mc.setScreen(null); Fighter.halt(); } if (s == 1700) { open("log"); } if (s == 1745) { shot("68_log_after_working"); ShiftTest.log("took " + took.size() + " crashes " + Report.crashes); } if (s == 1840) ShiftTest.done(); }
            default -> { }
        } } catch (Exception x) { x.printStackTrace(); ShiftTest.log("FAIL " + x + " in phase " + phase); next(); if (phase > 5) ShiftTest.done(); }
    }
}
