package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: "crops" picks a field and looks after a pen, "ideas" answers the suggestions, "pagesui" takes a photo of every farm page. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class FarmTwoTest {
    static int t = -1, phase, at, had; static boolean made; static BlockPos o; static final List<Animal> special = new ArrayList<>();
    static final String KIND = ShiftTest.KIND;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void set(int x, int y, int z, Block b) { l().setBlockAndUpdate(o.offset(x, y, z), b.defaultBlockState()); }
    static int count(Block b, java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> f) { int n = 0; for (BlockPos q : BlockPos.betweenClosed(o.offset(8, -2, -14), o.offset(34, 6, 14))) { var s = l().getBlockState(q); if (s.is(b) && f.test(s)) n++; } return n; }
    static int have(Item i) { int n = Minecraft.getInstance().player.getInventory().countItem(i); return l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)) instanceof Container c ? n + c.countItem(i) : n; }
    static <T extends Animal> T put(EntityType<T> k, double x, double z) { T a = k.spawn(l(), o.offset((int) x, 0, (int) z), MobSpawnType.COMMAND); a.setAge(0); return a; }
    static int grown(EntityType<?> k) { return l().getEntitiesOfClass(Animal.class, new AABB(o).inflate(60), a -> a.isAlive() && a.getType() == k && !a.isBaby() && !a.hasCustomName()).size(); }
    static int young(EntityType<?> k) { return l().getEntitiesOfClass(Animal.class, new AABB(o).inflate(60), a -> a.isAlive() && a.getType() == k && a.isBaby()).size(); }
    static void next() { phase++; at = 0; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!((KIND.equals("crops") || KIND.equals("herd") || KIND.equals("wart")) || KIND.equals("ideas") || KIND.equals("pagesui"))) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("c" + System.currentTimeMillis(), new LevelSettings("c", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (KIND.equals("wart") && phase == 0 && at > 100 && at % 20 == 0) ShiftTest.log("wart " + mc.player.getInventory().countItem(Items.NETHER_WART) + " note " + Shift.note + " feet " + p.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(o)) + " drops " + mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(12), x -> true).stream().map(x -> x.getItem() + " " + x.onGround() + " bad " + Shift.bad(x.getItem())).toList()); if (KIND.equals("wart") && phase == 1) { ShiftTest.done(); phase = 9; }
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' yard " + Shift.yard + " | " + Crops.line() + " | " + Herd.line() + " at " + (o == null ? "" : p.blockPosition().subtract(o).toShortString()) + " " + BaritoneLink.job);
        try { if (KIND.equals("ideas")) ideas(mc); else if (KIND.equals("pagesui")) pages(mc); else crops(mc); } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); }
    }

    static void crops(Minecraft mc) {
        var p = mc.player;
        switch (phase) {
            case 0 -> {
                if (at == 40) { Fighter.put(Fighter.SUGGEST, false); Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.SMITH, false); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.CROPS, List.of()); Fighter.put(Fighter.CROP_STAY, false); Fighter.put(Fighter.CROP_RANGE, 32); run(() -> {
                    l().getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, l().getServer()); l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setDayTime(1000); o = l().players().get(0).blockPosition();
                    set(3, 0, 0, Blocks.CHEST);
                    if (!KIND.equals("wart")) for (int x = 10; x < 19; x++) for (int z = -4; z < 5; z++) if (x == 14) set(x, -1, z, Blocks.WATER); else { l().setBlockAndUpdate(o.offset(x, -1, z), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7)); boolean ripe = (x + z) % 4 != 0; l().setBlockAndUpdate(o.offset(x, 0, z), z < 2 ? ((CropBlock) Blocks.WHEAT).getStateForAge(ripe ? 7 : 3) : ((CropBlock) Blocks.CARROTS).getStateForAge(ripe ? 7 : 2)); }
                    for (int i = 0; i < 4; i++) { set(22 + i, -1, -8, Blocks.SOUL_SAND); l().setBlockAndUpdate(o.offset(22 + i, 0, -8), Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, i == 0 ? 1 : 3)); }
                    for (int i = 0; i < 4; i++) { set(22 + i, -1, 1, Blocks.WATER); set(22 + i, -1, 0, Blocks.DIRT); for (int y = 0; y < 3; y++) set(22 + i, y, 0, Blocks.SUGAR_CANE); }
                    set(24, -1, 8, Blocks.FARMLAND); l().setBlockAndUpdate(o.offset(24, 0, 8), Blocks.ATTACHED_MELON_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING, Direction.EAST)); set(25, 0, 8, Blocks.MELON); set(28, 0, 8, Blocks.PUMPKIN); // the pumpkin is somebody's decoration
                    set(30, -1, 0, Blocks.SAND); for (int y = 0; y < 3; y++) set(30, y, 0, Blocks.CACTUS); }); }
                if (at == 70) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o.offset(2, 0, 0)).write())); run(() -> { var v = l().players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.IRON_SWORD)); v.setItem(1, new ItemStack(Items.BREAD, 10)); }); }
                if (at == 90 && KIND.equals("herd")) { phase = 2; at = 0; return; }
                if (at == 100) { had = count(Blocks.FARMLAND, s -> true); check(Crops.kinds(p).size() >= 6, "sees " + Crops.kinds(p).size() + " kinds of crops"); check(Base.inside(p.level(), o.offset(12, 0, 0)), "the field is inside the protected base"); ShiftTest.log("ripe " + Crops.ripe(p, o, 32).size()); Shift.startCrops(); check(Shift.on && Shift.yard == 1, "started"); }
                if (at == 300) ShiftTest.shot("c_field");
                if (at > 120 && !Shift.on || at > 5000) {
                    int ripe = count(Blocks.WHEAT, s -> ((CropBlock) Blocks.WHEAT).isMaxAge(s)) + count(Blocks.CARROTS, s -> ((CropBlock) Blocks.CARROTS).isMaxAge(s)); int wheat = count(Blocks.WHEAT, s -> true), carrots = count(Blocks.CARROTS, s -> true);
                    check(ripe == 0 && !Shift.on, "picked every ripe one after " + at + " ticks, " + ripe + " left: " + Crops.line() + " | " + Shift.note); check(wheat >= 46 && carrots >= 23, "planted them again: " + wheat + " of 48 wheat, " + carrots + " of 24 carrots");
                    check(count(Blocks.WHEAT, s -> ((CropBlock) Blocks.WHEAT).getAge(s) == 3) + count(Blocks.CARROTS, s -> ((CropBlock) Blocks.CARROTS).getAge(s) == 2) == 18, "left the young ones alone"); check(count(Blocks.FARMLAND, s -> true) == had, "trampled nothing: " + count(Blocks.FARMLAND, s -> true) + " of " + had + " farmland");
                    check(count(Blocks.NETHER_WART, s -> true) == 4 && count(Blocks.NETHER_WART, s -> s.getValue(NetherWartBlock.AGE) == 3) == 0, "nether wart picked and planted"); check(count(Blocks.SUGAR_CANE, s -> true) == 4, "cut the cane above the ground: " + count(Blocks.SUGAR_CANE, s -> true)); check(count(Blocks.CACTUS, s -> true) == 1, "cactus " + count(Blocks.CACTUS, s -> true));
                    check(count(Blocks.MELON, s -> true) == 0 && count(Blocks.PUMPKIN, s -> true) == 1 && count(Blocks.ATTACHED_MELON_STEM, s -> true) + count(Blocks.MELON_STEM, s -> true) == 1, "took the melon, left its stem and the pumpkin on the ground");
                    check(have(Items.WHEAT) >= 25 && l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)) instanceof Container c && c.countItem(Items.WHEAT) > 0, "wheat " + have(Items.WHEAT) + ", in the chest too"); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 1 -> { // keeps going, and only the kind that was picked
                if (at == 5) { Fighter.put(Fighter.CROP_STAY, true); Fighter.put(Fighter.CROPS, List.of("minecraft:carrots")); run(() -> { for (int x = 10; x < 19; x++) for (int z = -4; z < 5; z++) { BlockPos b = o.offset(x, 0, z); var s = l().getBlockState(b); if (s.getBlock() instanceof CropBlock c) l().setBlockAndUpdate(b, c.getStateForAge(c.getMaxAge())); } l().players().get(0).teleportTo(o.getX() + 9.5, o.getY(), o.getZ() + 3.5); }); }
                if (at == 40) Shift.startCrops();
                int carrots = at < 60 ? 9 : count(Blocks.CARROTS, s -> ((CropBlock) Blocks.CARROTS).isMaxAge(s)); if (at > 60 && carrots == 0 && at > 900 || at > 3000) { check(carrots == 0 && Shift.on, "picked the carrots and waits: " + Shift.note); check(count(Blocks.WHEAT, s -> ((CropBlock) Blocks.WHEAT).isMaxAge(s)) >= 46, "left the wheat"); Shift.stop("test"); check(!Base.held() || Base.near(p), "Baritone may dig again away from home"); next(); }
            }
            case 2 -> { // a pen with too many cows
                if (KIND.equals("herd") && at % 40 == 0) ShiftTest.log("pen " + p.position() + " " + Shift.note + " goal " + BaritoneLink.goal() + " follow " + BaritoneLink.working() + " gate " + l().getBlockState(o.offset(0, 0, 18)) + " break " + Terrain.flag("allowBreak") + " place " + Terrain.flag("allowPlace") + " avoid " + Terrain.solid);
                if (at == 5) { Fighter.put(Fighter.HERD, List.of("minecraft:cow")); Fighter.put(Fighter.HERD_KEEP, 4); Fighter.put(Fighter.HERD_BREED, false); Fighter.put(Fighter.HERD_TAKE, true); Fighter.put(Fighter.HERD_STAY, false); run(() -> { l().players().get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 14.5); for (int i = 0; i < 9; i++) for (int[] q : new int[][]{{-4 + i, 18}, {-4 + i, 26}, {-4, 18 + i}, {4, 18 + i}}) set(q[0], 0, q[1], Blocks.OAK_FENCE); set(0, 0, 18, Blocks.OAK_FENCE_GATE);
                    for (int i = 0; i < 8; i++) put(EntityType.COW, -2 + i % 5, 21 + i / 5 * 2); for (int i = 0; i < 2; i++) { Cow c = put(EntityType.COW, i, 24); c.setBaby(true); special.add(c); } Cow b = put(EntityType.COW, 2, 24); b.setCustomName(net.minecraft.network.chat.Component.literal("Betsy")); special.add(b); }); }
                if (System.getProperty("vanta.gate") != null) {
                    if (at % 150 == 60) { int n = at / 150; BlockPos g = o.offset(0, 0, 21); run(() -> l().players().get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 14.5)); Terrain.setValue("allowBreak", n == 1); Terrain.setValue("allowPlace", n == 1); if (n == 2) run(() -> { for (var a : l().getEntitiesOfClass(Animal.class, new AABB(o).inflate(60))) a.discard(); }); if (n == 3) run(() -> l().setBlockAndUpdate(o.offset(0, 0, 18), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN, true))); if (n == 4) run(() -> set(0, 0, 18, Blocks.AIR)); BaritoneLink.command("goto " + g.getX() + " " + g.getY() + " " + g.getZ()); }
                    if (at % 150 == 50) ShiftTest.log("gate try " + (at / 150 - 1) + " ended at " + p.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(o)) + " " + BaritoneLink.goal()); if (at > 760) ShiftTest.done(); return; }
                if (at == 60) { check(grown(EntityType.COW) == 8, "8 cows in the pen"); Shift.startHerd(); }
                if (at == 200) ShiftTest.shot("c_pen");
                if (at > 80 && !Shift.on || at > 3000) { check(grown(EntityType.COW) == 4, "kept " + grown(EntityType.COW) + " of 8, " + Herd.line() + " after " + at + " | " + Shift.note); check(special.stream().allMatch(LivingEntity::isAlive), "left the calves and Betsy alone"); check(have(Items.BEEF) >= 3, "beef " + have(Items.BEEF)); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 3 -> { // and breeds them, with wheat from the chest
                if (at == 5) { Fighter.put(Fighter.HERD_BREED, true); Fighter.put(Fighter.HERD_TAKE, false); Fighter.put(Fighter.HERD_STAY, true); had = young(EntityType.COW); run(() -> { ((Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0))).setItem(10, new ItemStack(Items.WHEAT, 32)); var v = l().players().get(0).getInventory(); for (int i = 2; i < 36; i++) v.setItem(i, ItemStack.EMPTY); l().players().get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 15.5); }); }
                if (at == 40) Shift.startHerd();
                if (at > 60 && young(EntityType.COW) >= had + 2 || at > 4000) { check(young(EntityType.COW) >= had + 2, "calves: " + had + " before, " + young(EntityType.COW) + " now, " + Herd.line() + " after " + at + " | " + Shift.note); Shift.stop("test"); next(); }
            }
            case 4 -> { // sheep keep their lives
                if (at == 5) { Fighter.put(Fighter.HERD, List.of("minecraft:sheep")); Fighter.put(Fighter.HERD_KEEP, 2); Fighter.put(Fighter.HERD_TAKE, true); Fighter.put(Fighter.HERD_BREED, false); Fighter.put(Fighter.HERD_STAY, false); run(() -> { for (int i = 0; i < 4; i++) put(EntityType.SHEEP, -14 + i, 14); l().players().get(0).getInventory().setItem(3, new ItemStack(Items.SHEARS)); l().players().get(0).teleportTo(o.getX() - 11.5, o.getY(), o.getZ() + 10.5); }); }
                if (at == 60) Shift.startHerd();
                if (at > 80 && !Shift.on || at > 2500) { long bare = l().getEntitiesOfClass(Sheep.class, new AABB(o).inflate(60), Sheep::isSheared).size(); check(bare >= 3 && grown(EntityType.SHEEP) == 4, "sheared " + bare + " of 4, all alive"); check(have(Items.WHITE_WOOL) + have(Items.BLACK_WOOL) + have(Items.GRAY_WOOL) + have(Items.LIGHT_GRAY_WOOL) + have(Items.BROWN_WOOL) + have(Items.PINK_WOOL) >= 3, "picked up the wool"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        }
    }

    static net.minecraft.network.chat.Style find(Minecraft mc, String id) { for (int y = mc.getWindow().getGuiScaledHeight() - 1; y > 0; y -= 2) for (int x = 1; x < mc.getWindow().getGuiScaledWidth(); x += 2) { var s = mc.gui.getChat().getClickedComponentStyleAt(x, y); if (s != null && s.getClickEvent() != null && s.getClickEvent().getValue().equals("/vanta do " + id)) { had = x; spot = y; return s; } } return null; }
    static int spot;
    static void ideas(Minecraft mc) {
        var p = mc.player;
        if (at == 20) { Fighter.put(Fighter.SUGGEST, true); Fighter.put(Fighter.SUGGEST_NOT, List.of()); Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.CHESTS, List.of()); }
        if (at == 700) { check(Ideas.offered.size() == 2 && Ideas.offered.contains("home") && Ideas.offered.contains("starter"), "offered " + Ideas.offered); mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("")); }
        if (at == 720) { ShiftTest.shot("i_chat"); check(find(mc, "home") != null, "there's a Yes to click"); check(net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(mc.screen, had, spot, 0), "the click is ours"); }
        if (at == 730) { check(Home.set() && mc.screen == null, "clicking Yes set the home: " + Fighter.HOME_POS.get()); mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("")); }
        if (at == 740) { check(find(mc, "never-starter") != null, "and a way to say never"); net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(mc.screen, had, spot, 0); }
        if (at == 750) { check(Fighter.SUGGEST_NOT.get().contains("starter"), "won't ask for that again: " + Fighter.SUGGEST_NOT.get()); p.connection.sendCommand("vanta do chest"); }
        if (at == 760) { check(mc.screen instanceof MenuScreen && MenuScreen.on("work"), "typed answers work too"); ShiftTest.shot("i_chest"); mc.setScreen(null); check(Report.crashes == 0, "no bugs"); }
        if (at == 765) ShiftTest.done();
    }

    static final String[] NAMES = {"items", "mobs", "crops", "animals", "pots"};
    static void pages(Minecraft mc) {
        if (at == 30) { o = mc.player.blockPosition(); Fighter.put(Fighter.SUGGEST, false); Fighter.put(Fighter.PREY, List.of("minecraft:zombie", "minecraft:enderman")); Fighter.put(Fighter.HUNT, List.of("minecraft:bone")); Fighter.put(Fighter.HERD, List.of("minecraft:cow")); run(() -> { Block[] b = {Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS}; for (int i = 0; i < 4; i++) { set(3 + i, -1, 3, Blocks.FARMLAND); set(3 + i, 0, 3, b[i]); } set(8, -1, 3, Blocks.SOUL_SAND); set(8, 0, 3, Blocks.NETHER_WART); set(9, 0, 3, Blocks.PUMPKIN); }); }
        int n = (at - 80) / 20, s = (at - 80) % 20; if (at < 80) return; boolean small = n >= 5; if (n >= 10) { check(Report.crashes == 0, "no bugs"); ShiftTest.done(); return; }
        if (n == 5 && s == 0) { mc.setScreen(null); mc.getWindow().setWindowed(640, 480); mc.options.guiScale().set(2); mc.resizeDisplay(); }
        if (s == 4) { mc.mouseHandler.releaseMouse(); MenuScreen.showFarm(n % 5); mc.setScreen(new MenuScreen(null)); }
        if (s == 14) {
            var l = mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget).map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).toList(); int bad = 0;
            for (int i = 0; i < l.size(); i++) { var a = l.get(i); if (a.getX() < 0 || a.getY() < 0 || a.getX() + a.getWidth() > mc.screen.width || a.getY() + a.getHeight() > mc.screen.height) { bad++; ShiftTest.log("OUTSIDE " + a.getMessage().getString()); } for (int j = i + 1; j < l.size(); j++) { var b = l.get(j); if (a.getX() < b.getX() + b.getWidth() && b.getX() < a.getX() + a.getWidth() && a.getY() < b.getY() + b.getHeight() && b.getY() < a.getY() + a.getHeight()) { bad++; ShiftTest.log("OVERLAP '" + a.getMessage().getString() + "' and '" + b.getMessage().getString() + "'"); } } }
            check(bad == 0, NAMES[n % 5] + (small ? " in a small window" : "") + ": nothing overlaps"); ShiftTest.shot("f_" + (small ? "small_" : "") + NAMES[n % 5]); }
    }
}
