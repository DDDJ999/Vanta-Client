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

/** Developer test: item finder, self-repair memory, routine, night report and the job board ("info"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class InfoTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o; static int had;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; at = 0; }
    static Container box(int z) { return (Container) l().getChunkAt(o.offset(3, 0, z)).getBlockEntity(o.offset(3, 0, z)); }
    static int home(Item i) { return box(0).countItem(i) + box(-3).countItem(i); }
    static String log() { return "" + RunLog.recent.stream().limit(6).map(RunLog.Line::text).toList(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("info")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("st" + System.currentTimeMillis(), new LevelSettings("st", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' note " + Shift.note + " craft " + Craft.line(p));
        try { switch (phase) {
            case 0 -> { if (at == 20) run(() -> { var g = l().getGameRules(); g.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); g.getRule(GameRules.RULE_DAYLIGHT).set(false, l().getServer()); l().setDayTime(1000); o = l().players().get(0).blockPosition();
                    l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(3, 0, -3), Blocks.CHEST.defaultBlockState()); });
                if (at == 40) run(() -> { box(0).setItem(0, new ItemStack(Items.OAK_LOG, 40)); box(0).setItem(1, new ItemStack(Items.COAL, 9)); box(-3).setItem(1, new ItemStack(Items.DIAMOND, 7)); var q = l().players().get(0).getInventory(); q.setItem(0, new ItemStack(Items.DIAMOND_SHOVEL)); q.setItem(1, new ItemStack(Items.DIAMOND_PICKAXE)); q.setItem(2, new ItemStack(Items.BREAD, 20)); });
                if (at == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.MELT, Fighter.GEAR, Fighter.KIT, Fighter.SMITH, Fighter.STOCK, Fighter.COLONY)) Fighter.put(c, false); Fighter.put(Fighter.TEAM, true); Fighter.put(Fighter.MINE, List.of("minecraft:dirt")); Fighter.put(Fighter.ROUTINE, List.of()); Night.clear(); }
                if (at == 100) { var h = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(o.offset(3, 0, -3)), Direction.WEST, o.offset(3, 0, -3), false); mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h); }
                if (at == 150) { check(p.containerMenu != p.inventoryMenu, "chest is open"); check(Where.holding(Items.DIAMOND).size() >= 1, "remembers a chest the player opened: " + Where.all()); p.closeContainer(); }
                if (at == 160) { check(Where.parse(Where.write(Map.of(new BlockPos(1, -2, 3), new Where.Box(Map.of(Items.DIAMOND, 5), 9)))).equals(Map.of(new BlockPos(1, -2, 3), new Where.Box(Map.of(Items.DIAMOND, 5), 9))) && Where.parse("{\"a\":").isEmpty(), "chest memory reads back"); ShiftTest.log(Where.show(Items.DIAMOND)); check(Where.shining(), "lights up"); p.setYRot(-90); p.setXRot(20); }
                if (at == 175) ShiftTest.shot("where_world"); if (at == 180) { MenuScreen.show("where"); mc.setScreen(new MenuScreen(null)); } if (at == 195) ShiftTest.shot("where_page"); if (at == 200) mc.setScreen(null);
                if (at == 205) { var c = Unstick.Cause.UNKNOWN; List<Heal.Way> u = List.of(Heal.Way.RESTART, Heal.Way.SHAKE, Heal.Way.BACK); check(Heal.order("t|0|0|0|UNKNOWN", u).equals(u), "nothing known: the usual order"); int[] v = new int[12]; v[Heal.Way.BACK.ordinal() * 2] = 2; v[Heal.Way.RESTART.ordinal() * 2 + 1] = 3; var m = Heal.parse(List.of(Heal.write(new HashMap<>(Map.of("t|1|1|1|UNKNOWN", v))).split("\n"))); check(m.size() == 1 && Arrays.equals(m.get("t|1|1|1|UNKNOWN"), v), "what it learned reads back"); check(Heal.parse(List.of("1", "bad line", "t|1|1|1|X 1 2")).isEmpty(), "damaged lines are left out");
                    try { var f = Heal.class.getDeclaredField("others"); f.setAccessible(true); f.set(null, m); } catch (ReflectiveOperationException x) { check(false, "" + x); } check(Heal.order("t|1|1|1|UNKNOWN", u).equals(List.of(Heal.Way.BACK, Heal.Way.SHAKE, Heal.Way.RESTART)), "what helped comes first, also when the other one learned it: " + Heal.order("t|1|1|1|UNKNOWN", u));
                    try { java.nio.file.Path d = java.nio.file.Files.createTempDirectory("colony"); Colony.Job j = new Colony.Job("1-000-A", Items.TORCH, 5, "A", Home.spot(), List.of("x"), "", 0); java.nio.file.Files.writeString(d.resolve("1-000-A.job"), Colony.write(j)); java.nio.file.Files.writeString(d.resolve("2-000-A.job"), "1\nminecraft:nonsense\n5"); check(Colony.read(d).size() == 1 && Colony.read(d).get(0).item() == Items.TORCH && Colony.read(d).get(0).after().equals(List.of("x")), "the board reads back, without the broken one");
                        var pool = java.util.concurrent.Executors.newFixedThreadPool(8); var wins = new java.util.concurrent.atomic.AtomicInteger(); List<java.util.concurrent.Future<?>> w = new ArrayList<>(); for (int i = 0; i < 8; i++) { String n = "P" + i; w.add(pool.submit(() -> { if (Colony.claim(d, "1-000-A", n)) wins.incrementAndGet(); })); } for (var x : w) x.get(); pool.shutdown(); check(wins.get() == 1, "eight at once, one gets it: " + wins); check(!Colony.read(d).get(0).by().isEmpty(), "and it says who");
                        java.nio.file.Path f; try (var s = java.nio.file.Files.list(d)) { f = s.filter(x -> x.toString().contains(".by-")).findFirst().orElseThrow(); } java.nio.file.Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 400_000)); Colony.read(d); check(Colony.read(d).get(0).by().isEmpty(), "whoever vanishes loses the job"); } catch (Exception x) { check(false, "colony files " + x); x.printStackTrace(); } next(); } }
            case 1 -> { if (at == 5) { Routine.MINUTE = 2200; Fighter.put(Fighter.ROUTINE_LOOP, false); Routine.put(List.of(new Routine.Step("herd", 5), new Routine.Step("mine", 1), new Routine.Step("sort", 5))); Fighter.put(Fighter.HERD, List.of()); ShiftTest.log(Routine.start()); check(Routine.running, "routine starts"); }
                if (at == 120) { check(Shift.on && Shift.kind().equals("mine"), "skips the animals, then mines: " + Shift.kind()); MenuScreen.show("routine"); mc.setScreen(new MenuScreen(null)); } if (at == 135) ShiftTest.shot("routine"); if (at == 140) mc.setScreen(null);
                if (at > 150 && !Routine.running || at > 5000) { check(!Routine.running && RunLog.recent.stream().anyMatch(x -> x.text().contains("sorting the base")), "then sorts, then it's done after " + at + ": " + log()); check(home(Items.DIRT) + p.getInventory().countItem(Items.DIRT) > 0, "with some dirt: " + home(Items.DIRT) + " " + p.getInventory().countItem(Items.DIRT)); RunLog.stored(new ItemStack(Items.DIRT), 5); next(); } }
            case 2 -> { if (at == 20) { Routine.put(List.of(new Routine.Step("mine", 30))); Routine.start(); } if (at == 100) { check(Shift.on, "again"); Shift.stop("Stopped."); check(!Routine.running, "stopping it by hand ends the routine"); }
                if (at == 120) { check(!Night.now.empty() && Night.now.got.getOrDefault(Items.DIRT, 0) > 0, "the report counted: " + Night.line()); RunLog.add("I died at 1 2 3 and marked it."); RunLog.add("I need 1 Nether Star for Beacon, and I can't get that by myself. Put it in a chest at home and order again."); check(Night.now.deaths == 1 && Night.now.needs.size() == 1, "and what went wrong"); check(Night.parse(Night.write(Night.now)).got.equals(Night.now.got) && Night.parse("{").empty(), "and reads back"); MenuScreen.show("report"); mc.setScreen(new MenuScreen(null)); } if (at == 135) ShiftTest.shot("report"); if (at == 140) { mc.setScreen(null); next(); } }
            case 3 -> { String[] pg = {"work", "base", "craft", "log", "team", "rules", "clean", "goal"}; int g = at - 1000; if (at == 1) { at = 1000; } if (g >= 0 && g < pg.length * 20) { if (g % 20 == 1) { MenuScreen.show(pg[g / 20]); mc.setScreen(new MenuScreen(null)); } if (g % 20 == 18) ShiftTest.shot("pg_" + pg[g / 20]); return; } if (at == 1000 + pg.length * 20) { mc.setScreen(null); at = 4; phase = 5; } }
            case 5 -> { if (at == 5) { Fighter.put(Fighter.COLONY, true); Craft.forget(); Shift.startColony(); check(Shift.on && Shift.kind().equals("pots8"), "colony mode starts"); }
                if (at == 300) { ShiftTest.log(Colony.post(Items.TORCH, 8)); ShiftTest.log(Colony.post(Items.DIRT, 10)); had = home(Items.DIRT); } if (at == 380) { MenuScreen.show("colony"); mc.setScreen(new MenuScreen(null)); ShiftTest.log(Colony.status() + " mine " + Colony.mine()); } if (at == 395) ShiftTest.shot("colony"); if (at == 400) mc.setScreen(null);
                if (at > 500 && Colony.done >= 2 && Colony.board().isEmpty() && Colony.mine() == null || at > 6000) { check(home(Items.TORCH) >= 8, "torches for the board: " + home(Items.TORCH)); check(home(Items.DIRT) >= had + 10, "dirt too: " + home(Items.DIRT) + " after " + had); phase = 4; at = 0; } }
            case 4 -> { if (at == 100) { check(Colony.board().isEmpty(), "the board is empty again: " + Colony.status()); check(Report.crashes == 0, "no bugs"); Shift.stop("test"); ShiftTest.done(); phase = 99; } }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
