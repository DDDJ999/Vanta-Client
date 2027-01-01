package dev.vanta;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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

/** Developer test: one check per finding of the outside audit of 2.3.1. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class AuditTest {
    static int t = -1; static boolean made; static BlockPos o; static Path f; static long took;
    static Container box() { var l = Minecraft.getInstance().getSingleplayerServer().overworld(); return (Container) l.getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static Object setting(String s) throws Exception { Object a = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null), o = a.getClass().getField(s).get(a); return o.getClass().getField("value").get(o); }
    static int n(Item i) { return Minecraft.getInstance().player.getInventory().countItem(i); }
    static void tp(double dx, double dz) { var s = Minecraft.getInstance().getSingleplayerServer(); s.execute(() -> s.getPlayerList().getPlayers().get(0).teleportTo(o.getX() + dx, o.getY(), o.getZ() + dz)); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("audit")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("h" + System.currentTimeMillis(), new LevelSettings("h", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        try { switch (t) {
            // V-01: Keep and Bring for ordinary things, on a real trip to the chest and in the trash
            case 40 -> { for (var c : List.of(Fighter.KIT, Fighter.SMITH, Fighter.NEARBY, Fighter.GEAR)) Fighter.put(c, false);
                Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); Fighter.put(Fighter.KEEP, List.of("minecraft:iron_ingot", "minecraft:redstone", "minecraft:andesite")); Fighter.put(Fighter.BRING, List.of("minecraft:lapis_lazuli"));
                srv.execute(() -> { o = l.players().get(0).blockPosition(); l.setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); var v = l.players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); v.setItem(1, new ItemStack(Items.BREAD, 20)); }); }
            case 60 -> { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); tp(100, 0); }
            case 100 -> { Shift.start(); srv.execute(() -> { var v = l.players().get(0).getInventory(); for (int i = 0; i < 3; i++) { v.setItem(9 + i, new ItemStack(Items.IRON_INGOT, 64)); v.setItem(12 + i, new ItemStack(Items.REDSTONE, 64)); v.setItem(15 + i, new ItemStack(Items.LAPIS_LAZULI, 64)); v.setItem(18 + i, new ItemStack(Items.GOLD_INGOT, 64)); v.setItem(21 + i, new ItemStack(Items.ANDESITE, 64)); }
                ItemStack named = new ItemStack(Items.IRON_SWORD); named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Old friend")); v.setItem(30, named); }); }
            case 130 -> { check(Gear.junk(p, Shift.own(), Set.of()).stream().noneMatch(i -> p.getInventory().getItem(i).is(Items.ANDESITE) || !p.getInventory().getItem(i).getHoverName().getString().equals(new ItemStack(p.getInventory().getItem(i).getItem()).getHoverName().getString())), "V-01 nothing kept or named goes in the trash"); Shift.comeHome(); }
            case 500 -> { var c = box(); check(n(Items.IRON_INGOT) == 192 && n(Items.REDSTONE) == 192 && n(Items.ANDESITE) == 192, "V-01 things marked Always keep stayed in the bag: " + n(Items.IRON_INGOT) + " " + n(Items.REDSTONE) + " " + n(Items.ANDESITE));
                check(n(Items.LAPIS_LAZULI) == 64 && c.countItem(Items.LAPIS_LAZULI) == 128, "V-01 Bring keeps one stack, the rest is stored: " + n(Items.LAPIS_LAZULI) + " and " + c.countItem(Items.LAPIS_LAZULI)); check(n(Items.GOLD_INGOT) == 0 && c.countItem(Items.GOLD_INGOT) == 192, "V-01 everything else is stored"); check(c.countItem(Items.IRON_SWORD) + n(Items.IRON_SWORD) == 1, "V-01 the named sword is safe"); Shift.stop("test"); Shift.reset(); tp(0.3, 0.7); }
            // V-02
            case 530 -> { List<String> two = List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(3, 0, 3), Direction.WEST, o).write()); Fighter.put(Fighter.CHESTS, two); Home.here(p); check(Home.chests().size() == 2, "V-02 home again on the same spot keeps the chests"); tp(10, 0); }
            case 560 -> { Home.here(p); check(Home.chests().size() == 2, "V-02 ten blocks on keeps them too"); tp(80, 0); }
            case 590 -> { Home.here(p); check(Home.chests().isEmpty(), "V-02 a new place starts empty"); }
            // V-03
            case 600 -> { Fighter.put(Fighter.CHECKPOINT, "minecraft:overworld 5000 200 5000"); Reconnect.server = new ServerData("x", "other.example:25565", net.minecraft.client.multiplayer.ServerData.Type.OTHER); Reconnect.wanted = true; }
            case 960 -> { check(!Shift.on && !Reconnect.wanted && p.getX() < 1000, "V-03 didn't carry on in another world"); Fighter.put(Fighter.HOME_ON, "other.example"); Shift.start(); check(!Shift.on && !Home.set() && Home.chests().isEmpty(), "V-03 a home from another server isn't used"); mc.setScreen(new MenuScreen(null)); }
            case 970 -> ShiftTest.shot("a_foreign");
            case 980 -> { mc.setScreen(null); Shift.resumeLast(); check(!Shift.on, "V-03 Last spot stays put as well"); Home.adopt(); check(Home.set(), "V-03 Same server brings it back"); }
            // V-04 and V-05: a big game log, and other threads writing to the log at the same time
            case 990 -> { Path log = mc.gameDirectory.toPath().resolve("logs/latest.log"); StringBuilder b = new StringBuilder(); for (int i = 0; i < 400_000; i++) b.append("[12:00:00] [main/INFO]: something baritone did, line ").append(i).append('\n'); Files.writeString(log, b, StandardOpenOption.APPEND);
                Report.write("warm up"); RunLog.OUT.submit(() -> { }).get();
                for (int k = 0; k < 4; k++) new Thread(() -> { for (int i = 0; i < 500; i++) RunLog.add("from the side"); }).start();
                long at = System.nanoTime(); f = Report.write("big log"); took = System.nanoTime() - at; }
            case 1100 -> { RunLog.OUT.submit(() -> { }).get(); String r = Files.readString(f); check(r.contains("GAME LOG LINES") && r.contains("==== MODS") && r.contains("Slow moments"), "V-04 the report is complete"); check(took < 50_000_000, "V-04 the game only waited " + took / 1000 + " us for it"); check(RunLog.recent.size() <= 60 && Report.crashes == 0, "V-05 2000 lines from four threads, none broke anything");
                ShiftTest.log(Cost.slowest()); }
            case 1105 -> { Trouble.clear(); Home.Spot here = Home.Spot.of(p); Trouble.add(new Home.Spot(here.dim(), here.pos().offset(40, 0, 0)), 2); Trouble.crumb(p); check(Trouble.bad(here) && Trouble.instead() == null, "never picks a spot inside the danger area");
                var fl = Trouble.class.getDeclaredField("places"); fl.setAccessible(true); Object q = ((List<?>) fl.get(null)).get(0); var la = q.getClass().getDeclaredField("last"); la.setAccessible(true); la.setLong(q, System.currentTimeMillis() - 3_700_000); var sw = Trouble.class.getDeclaredField("swept"); sw.setAccessible(true); sw.setLong(null, 0); check(!Trouble.bad(here) && Trouble.count() == 0, "forgets a danger area after an hour"); Trouble.clear();
                // the player's own Baritone settings survive a shift
                Terrain.setValue("blocksToDisallowBreaking", new ArrayList<>(List.of(Blocks.BEACON))); Terrain.add("blocksToDisallowBreaking", List.of(Blocks.BEACON, Blocks.OBSERVER)); Terrain.remove("blocksToDisallowBreaking", List.of(Blocks.BEACON, Blocks.OBSERVER)); check(setting("blocksToDisallowBreaking").equals(List.of(Blocks.BEACON)), "only takes its own blocks off Baritone's list: " + setting("blocksToDisallowBreaking"));
                Terrain.setValue("itemSaverThreshold", 3); Terrain.setValue("avoidance", false); Terrain.lend("itemSaverThreshold", 15); Terrain.lend("itemSaverThreshold", 15); Terrain.lend("avoidance", true); Terrain.setValue("avoidance", false); Terrain.giveBack(); check(setting("itemSaverThreshold").equals(3) && setting("avoidance").equals(false), "gives Baritone's settings back"); Terrain.setValue("itemSaverThreshold", 10);
                Cost.reset(); Cost.tick(System.nanoTime() - 30_000_000, true); Cost.tick(System.nanoTime() - 30_000_000, false); check(Cost.startWorst >= 60_000_000, "both halves of a tick count, also while starting up: " + Cost.startWorst / 1000000 + " ms"); Cost.reset(); }
            // V-07
            case 1110 -> { CountDownLatch c = new CountDownLatch(1); RunLog.POST.execute(() -> { try { c.await(); } catch (InterruptedException x) { } }); for (int i = 0; i < 1000; i++) RunLog.POST.execute(() -> { }); int q = ((ThreadPoolExecutor) RunLog.POST).getQueue().size(); long at = System.nanoTime(); RunLog.OUT.submit(() -> { }).get(); check(q <= 20 && System.nanoTime() - at < 2_000_000_000L, "V-07 Discord hanging: " + q + " waiting, and the log goes on"); c.countDown(); }
            // no pickaxe anywhere, and less at home than what it normally leaves there
            case 1130 -> { Shift.reset(); Smith.reset(); Fighter.put(Fighter.SMITH, true); Fighter.put(Fighter.GEAR, true); Fighter.put(Fighter.KEEP, List.of()); Fighter.put(Fighter.BRING, List.of()); tp(0.5, 0.5);
                srv.execute(() -> { l.setBlockAndUpdate(o.offset(3, 0, 2), Blocks.CRAFTING_TABLE.defaultBlockState()); var c = box(); c.clearContent(); c.setItem(0, new ItemStack(Items.IRON_INGOT, 10)); c.setItem(1, new ItemStack(Items.STICK, 4)); l.players().get(0).getInventory().clearContent(); for (int i = 0; i < 20; i++) l.setBlockAndUpdate(o.offset(80 + i * 2, -1, i % 3), Blocks.COAL_ORE.defaultBlockState()); }); }
            case 1170 -> { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); tp(80, 0); }
            case 1210 -> { check(n(Items.IRON_PICKAXE) == 0, "starts without a pickaxe"); Shift.start(); }
            case 2200 -> { check(n(Items.IRON_PICKAXE) == 1 && box().countItem(Items.IRON_INGOT) + n(Items.IRON_INGOT) == 7, "made itself a pickaxe from the last iron: " + n(Items.IRON_PICKAXE) + ", left " + box().countItem(Items.IRON_INGOT)); check(Shift.on && Shift.state == Shift.State.WORK, "and went to work: " + Shift.describe()); Shift.stop("test"); Shift.reset(); }
            // a chest in the rock with a spawner on its lid and crying obsidian on that, as in the user's screenshot; another one with only stone on it
            case 2220 -> { tp(140, 0); srv.execute(() -> { var v = l.players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); v.setItem(1, new ItemStack(Items.BREAD, 20));
                for (int k = 0; k < 3; k++) { BlockPos c = o.offset(150 + k * 14, 0, 0); for (BlockPos b : BlockPos.betweenClosed(c.offset(-3, 0, -3), c.offset(3, 4, 3))) l.setBlockAndUpdate(b, Blocks.GRANITE.defaultBlockState());
                    l.setBlockAndUpdate(c, Blocks.CHEST.defaultBlockState()); ((net.minecraft.world.level.block.entity.ChestBlockEntity) l.getBlockEntity(c)).setItem(3, new ItemStack(Items.EMERALD, 7));
                    if (k == 0) { l.setBlockAndUpdate(c.above(), Blocks.SPAWNER.defaultBlockState()); l.setBlockAndUpdate(c.above(2), Blocks.CRYING_OBSIDIAN.defaultBlockState()); }
                    if (k == 2) l.setBlockAndUpdate(c.above(), Blocks.BEDROCK.defaultBlockState()); } }); }
            case 2280 -> { Fighter.put(Fighter.SPAWNERS, Guard.Spawners.IGNORE); Shift.startLoot(); }
            case 2400 -> ShiftTest.shot("a_chest");
            case 4600 -> { check(n(Items.EMERALD) + box().countItem(Items.EMERALD) == 14, "opened the chest under a spawner and the one under stone, emeralds " + (n(Items.EMERALD) + box().countItem(Items.EMERALD))); check(RunLog.recent.stream().anyMatch(x -> x.text().contains("can't open: Bedrock")), "gave up on the one under bedrock and said why");
                ShiftTest.log("log " + RunLog.recent.stream().limit(12).map(RunLog.Line::text).toList()); Shift.stop("test"); Shift.reset(); tp(100, 20); srv.execute(() -> { var v = l.players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); v.setItem(1, new ItemStack(Items.BREAD, 5)); v.setItem(2, new ItemStack(Items.GOLDEN_APPLE, 3)); v.setItem(3, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE)); }); Fighter.put(Fighter.ESCAPE, false); }
            case 4640 -> { Shift.start(); srv.execute(() -> { var q = l.players().get(0); q.getFoodData().setFoodLevel(20); q.setHealth(6); }); }
            case 4720 -> { check(n(Items.GOLDEN_APPLE) == 2 && n(Items.ENCHANTED_GOLDEN_APPLE) == 1, "badly hurt with a full stomach: ate one golden apple, left " + n(Items.GOLDEN_APPLE) + ", health " + p.getHealth()); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); }
    }
}
