package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: a house with a door and ore under its floor has to stay whole, and no food never means standing still. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class BaseTest {
    static int t = -1, phase, at, low = 99, ate; static { if (System.getProperty("vanta.shift", "").equals("hunger")) phase = 3; } static boolean made, opened, hunted; static BlockPos o; static final Map<BlockPos, BlockState> house = new HashMap<>();
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static net.minecraft.server.level.ServerPlayer q() { return l().players().get(0); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Container box() { return (Container) l().getChunkAt(o.offset(2, 0, 2)).getBlockEntity(o.offset(2, 0, 2)); }
    static void bag(ItemStack... s) { run(() -> { var v = q().getInventory(); v.clearContent(); for (int i = 0; i < s.length; i++) v.setItem(i, s[i]); }); }
    static void put(int x, int y, int z, Block b) { l().setBlockAndUpdate(o.offset(x, y, z), b.defaultBlockState()); }
    static BlockPos door() { return o.offset(0, 0, 4); }
    /** Stone walls all round with one closed oak door, a chest, and ore under the floor and just outside. */
    static void build() {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -2; y <= 4; y++) { boolean wall = Math.abs(x) == 4 || Math.abs(z) == 4 || y < 0 || y == 4; put(x, y, z, wall ? Blocks.STONE_BRICKS : Blocks.AIR); }
        put(2, 0, 2, Blocks.CHEST); put(-2, -1, -2, Blocks.DIAMOND_ORE); put(3, -2, 0, Blocks.DIAMOND_ORE); put(-3, 0, -3, Blocks.TORCH);
        var d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH); l().setBlock(door(), d, 3); l().setBlock(door().above(), d.setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
        for (int i = 0; i < 14; i++) put(60 + i % 7 * 3, -1, 20 + i / 7 * 4, Blocks.DIAMOND_ORE);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-20, -3, -20), o.offset(20, 5, 20))) house.put(b.immutable(), l().getBlockState(b));
    }
    static List<String> damage() { List<String> x = new ArrayList<>(); for (var e : house.entrySet()) { var s = l().getBlockState(e.getKey()); if (s.getBlock() != e.getValue().getBlock() && !s.is(Blocks.CAKE) && !(s.is(Blocks.DIRT) && e.getValue().is(Blocks.GRASS_BLOCK))) x.add(e.getValue().getBlock() + " -> " + s.getBlock() + " at " + e.getKey().subtract(o)); } return x; }
    static boolean shut() { return !l().getBlockState(door()).getValue(DoorBlock.OPEN); }
    static void next() { if (Shift.on) Shift.stop("test"); phase++; at = 0; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("base") && !ShiftTest.KIND.equals("hunger")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(10); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("b" + System.currentTimeMillis(), new LevelSettings("b", GameType.SURVIVAL, false, Difficulty.EASY, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' hp " + p.getHealth() + " food " + p.getFoodData().getFoodLevel() + " held " + Base.held() + " doors " + Base.closed + " stopped " + Base.stopped + " at " + p.blockPosition().subtract(o == null ? BlockPos.ZERO : o).toShortString() + " " + BaritoneLink.goal());
        try {
            if (o == null) { if (at == 40) { Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.JUNK, false); Fighter.put(Fighter.SMITH, false); Fighter.put(Fighter.KIT, false); run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setDayTime(1000); o = q().blockPosition(); build(); }); at = 41; } return; }
            if (at > 100 && phase < 2 && !shut()) opened = true;
            switch (phase) {
                case 0 -> { // starts inside with the door closed
                    if (at == 60) bag(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.BREAD, 20), new ItemStack(Items.COBBLESTONE, 32));
                    if (at == 80) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(2, 0, 2), Direction.WEST, o.offset(1, 0, 2)).write())); Fighter.put(Fighter.MINE, List.of("minecraft:diamond_ore")); Fighter.put(Fighter.CHECKPOINT, ""); Fighter.put(Fighter.BASE_SIZE, 16); ShiftTest.shot("b_idle"); }
                    if (at == 100) { check(Base.near(p), "knows this is the base"); Shift.start(); }
                    if (at == 700) ShiftTest.log("Baritone leaves the base out: " + BaritoneLink.spares);
                    if (p.getInventory().countItem(Items.DIAMOND) >= 8 || at > 3600) { check(p.getInventory().countItem(Items.DIAMOND) >= 8, "mined " + p.getInventory().countItem(Items.DIAMOND) + " diamonds outside after " + at + " ticks"); check(damage().isEmpty(), "the house is whole: " + damage()); check(opened && shut(), "used the door (" + opened + ") and closed it (" + shut() + "), " + Base.closed + " closed"); opened = false; at = 0; phase = 1; }
                }
                case 1 -> { // home on foot, through the door again, and back out
                    if (at == 1) { Home.noOp = true; Fighter.put(Fighter.HOME_CMD, "nothing"); Shift.comeHome(); }
                    if (Shift.trips > 0 && Shift.state == Shift.State.WORK && !Base.near(p) || at > 5000) { check(box().countItem(Items.DIAMOND) >= 8, "walked home and unloaded " + box().countItem(Items.DIAMOND)); check(damage().isEmpty(), "still whole: " + damage()); check(opened && shut(), "closed the door again, " + Base.closed + " in all"); Home.noOp = false; next(); phase = 5; }
                }
                case 5 -> { // asked for wood: the tree in the yard may go, the house may not, and the land around it isn't untouchable
                    if (at == 5) run(() -> { q().teleportTo(o.getX() + .5, o.getY(), o.getZ() + .5); for (int y = 0; y < 5; y++) put(9, y, 9, Blocks.OAK_LOG); for (int x = 7; x <= 11; x++) for (int z = 7; z <= 11; z++) for (int y = 3; y <= 5; y++) if ((x != 9 || z != 9 || y == 5)) l().setBlock(o.offset(x, y, z), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1), 3); put(-3, 0, 3, Blocks.OAK_LOG); put(-3, 1, 3, Blocks.OAK_LOG); });
                    if (at == 40) { bag(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_AXE), new ItemStack(Items.BREAD, 20)); Fighter.put(Fighter.BASE_SIZE, 96); Fighter.put(Fighter.MINE, List.of("minecraft:oak_log")); Fighter.put(Fighter.CHECKPOINT, ""); Inside.reset(); Inside.taken = 0; house.keySet().removeIf(q -> q.getX() - o.getX() >= 7 && q.getZ() - o.getZ() >= 7); house.put(o.offset(-3, 0, 3), Blocks.OAK_LOG.defaultBlockState()); house.put(o.offset(-3, 1, 3), Blocks.OAK_LOG.defaultBlockState()); }
                    if (at == 60) { check(Base.inside(p.level(), o) && Base.inside(p.level(), o.offset(9, 1, 9)) && !Base.inside(p.level(), o.offset(60, -1, 20)), "the base is where things are built, not everything around it"); Shift.start(); }
                    if (at > 60 && Inside.taken >= 3 || at > 2400) { check(Inside.taken >= 3, "took wood from the tree in the yard, " + Inside.taken + " after " + at); check(l().getBlockState(o.offset(-3, 0, 3)).is(Blocks.OAK_LOG), "but not the logs in the house"); check(damage().isEmpty(), "house whole: " + damage()); Shift.stop("test"); run(() -> { q().teleportTo(o.getX() + .5, o.getY(), o.getZ() + .5); for (int i = 0; i < 14; i++) put(60 + i % 7 * 3, -1, 20 + i / 7 * 4, Blocks.DIAMOND_ORE); }); next(); phase = 6; }
                }
                case 6 -> { // 60 blocks away is inside the 96 around home, and mining there is fine now
                    if (at == 40) { bag(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.BREAD, 20)); Fighter.put(Fighter.MINE, List.of("minecraft:diamond_ore")); Shift.start(); }
                    if (at > 60 && p.getInventory().countItem(Items.DIAMOND) >= 6 || at > 3000) { check(p.getInventory().countItem(Items.DIAMOND) >= 6, "mines close to home, " + p.getInventory().countItem(Items.DIAMOND) + " after " + at); check(damage().isEmpty(), "house still whole: " + damage()); next(); phase = 2; at = 0; }
                }
                case 2 -> { // the menu
                    if (at == 20) { MenuScreen.show("base"); mc.setScreen(new MenuScreen(null)); } if (at == 40) { ShiftTest.shot("b_base"); Fighter.put(Fighter.MINE, List.of()); MenuScreen.show("blocks"); MenuScreen.say("Pick what to collect, then press Start."); mc.setScreen(new MenuScreen(null)); } if (at == 60) { ShiftTest.shot("b_blocks"); mc.setScreen(null); }
                    if (at == 80) { check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; }
                }
                case 3 -> { // hurt, hungry, nothing to eat, and things are kept
                    if (at == 60) { run(() -> { l().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, l().getServer()); for (int i = 0; i < 10; i++) { var c = (i % 2 == 0 ? EntityType.PIG : EntityType.SHEEP).create(l()); c.moveTo(o.getX() + 85 + i * 2, o.getY(), o.getZ() + 10 + i, 0, 0); l().addFreshEntity(c); } put(-3, 0, 2, Blocks.FURNACE); put(-3, 0, 1, Blocks.CRAFTING_TABLE); house.clear(); box().setItem(0, new ItemStack(Items.COAL, 16)); }); bag(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_SWORD)); }
                    if (at == 80) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(2, 0, 2), Direction.WEST, o.offset(1, 0, 2)).write())); Fighter.put(Fighter.MINE, List.of("minecraft:diamond_ore")); Fighter.put(Fighter.CHECKPOINT, ""); Fighter.put(Fighter.BASE_SIZE, 16); run(() -> { q().setHealth(6); q().getFoodData().setFoodLevel(6); q().getFoodData().setSaturation(0); }); }
                    if (at == 110) { check(Hunger.safe(), "knows things are kept"); Shift.start(); }
                    if (at > 120 && Shift.craft && Shift.hunt && Shift.state == Shift.State.WORK) hunted = true;
                    if (at > 130) ate = Math.max(ate, p.getFoodData().getFoodLevel()); if (ate >= 14 || at > 7000) { check(hunted, "went hunting at low health"); check(ate >= 14, "ate, food " + ate + " health " + p.getHealth() + " after " + at + " ticks, escapes " + Shift.escapes); next(); }
                }
                case 4 -> { // cake in the chest is food
                    if (at == 5) { Shift.reset(); BaritoneLink.command("cancel"); run(() -> { box().clearContent(); box().setItem(3, new ItemStack(Items.CAKE)); box().setItem(4, new ItemStack(Items.CAKE)); q().teleportTo(o.getX() + .5, o.getY(), o.getZ() + .5); q().setHealth(9); q().getFoodData().setFoodLevel(7); q().getFoodData().setSaturation(0); }); bag(new ItemStack(Items.IRON_PICKAXE)); Hunger.eaten = 0; }
                    if (at == 40) { Craft.forget(); Shift.start(); }
                    if (at > 60 && Hunger.eaten >= 5 && p.getFoodData().getFoodLevel() >= 17 || at > 2400) { check(Hunger.eaten >= 5 && p.getFoodData().getFoodLevel() >= 15, "took a cake from the chest and ate " + Hunger.eaten + " slices, food " + p.getFoodData().getFoodLevel()); ShiftTest.shot("b_cake"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; }
                }
                default -> { }
            }
        } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
