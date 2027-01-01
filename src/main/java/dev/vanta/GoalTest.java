package dev.vanta;

import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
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

/** Developer test: the big goal ("goal"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class GoalTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; at = 0; }
    static Container box() { return (Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    static Goal.Cell c(int n, Item... i) { return new Goal.Cell(List.of(i), n); }
    static Goal.Make m(String id, Goal.Kind k, Item out, int n, Goal.Cell... c) { return new Goal.Make(id, k == Goal.Kind.MACHINE ? "fake:press" : "", out, n, List.of(c), k); }
    static final Goal.Kind CRAFT = Goal.Kind.CRAFT, SMELT = Goal.Kind.SMELT, MACHINE = Goal.Kind.MACHINE;
    static Goal.Leaf leaf(Item i) { return i == Items.RAW_IRON ? new Goal.Leaf(Goal.Kind.GATHER, 3) : i == Items.OAK_LOG || i == Items.COBBLESTONE ? new Goal.Leaf(Goal.Kind.GATHER, 1) : i == Items.STRING ? new Goal.Leaf(Goal.Kind.HUNT, 8) : null; }
    static void maths() {
        List<Goal.Make> l = List.of(m("a", SMELT, Items.IRON_INGOT, 1, c(1, Items.RAW_IRON)), m("b", CRAFT, Items.IRON_BLOCK, 1, c(9, Items.IRON_INGOT)), m("c", CRAFT, Items.IRON_INGOT, 9, c(1, Items.IRON_BLOCK)), m("d", CRAFT, Items.IRON_NUGGET, 9, c(1, Items.IRON_INGOT)), m("e", CRAFT, Items.IRON_INGOT, 1, c(9, Items.IRON_NUGGET)),
            m("f", CRAFT, Items.OAK_PLANKS, 4, c(1, Items.OAK_LOG)), m("g", CRAFT, Items.STICK, 4, c(2, Items.OAK_PLANKS, Items.BIRCH_PLANKS)), m("h", CRAFT, Items.IRON_PICKAXE, 1, c(3, Items.IRON_INGOT), c(2, Items.STICK)),
            m("i", MACHINE, Items.COPPER_BLOCK, 2, c(4, Items.IRON_BLOCK), c(1, Items.STRING)), m("j", CRAFT, Items.BEACON, 1, c(3, Items.COPPER_BLOCK), c(1, Items.NETHER_STAR)));
        List<Item> all = List.of(Items.IRON_INGOT, Items.RAW_IRON, Items.IRON_BLOCK, Items.IRON_NUGGET, Items.OAK_PLANKS, Items.BIRCH_PLANKS, Items.OAK_LOG, Items.STICK, Items.IRON_PICKAXE, Items.COPPER_BLOCK, Items.BEACON, Items.NETHER_STAR, Items.STRING);
        Goal.Index x = Goal.settle(l, all, GoalTest::leaf); check(x.rank.size() == all.size(), "every item has a place");
        for (var e : x.how.entrySet()) for (Goal.Cell c : e.getValue().cells()) check(x.rank.get(c.best) < x.rank.get(e.getKey()), "no circle at " + e.getKey());
        Goal.Plan p = Goal.compute(x, List.of(new Goal.Want(Items.IRON_PICKAXE, 5)), Map.of()); check(p.lines.get(Items.RAW_IRON).left == 15 && p.lines.get(Items.OAK_PLANKS).left == 6 && p.lines.get(Items.OAK_LOG).left == 2, "5 pickaxes: " + str(p)); check(p.percent == 0, "nothing done yet");
        p = Goal.compute(x, List.of(new Goal.Want(Items.IRON_PICKAXE, 5)), Map.of(Items.IRON_PICKAXE, 2, Items.IRON_INGOT, 4, Items.BIRCH_PLANKS, 1)); check(p.lines.get(Items.RAW_IRON).left == 5 && p.lines.get(Items.IRON_PICKAXE).have() == 2, "what's there counts: " + str(p)); check(p.percent > 30 && p.percent < 100, "progress " + p.percent);
        p = Goal.compute(x, List.of(new Goal.Want(Items.BEACON, 1)), Map.of()); check(p.lines.get(Items.COPPER_BLOCK).left == 3 && p.lines.get(Items.COPPER_BLOCK).kind == MACHINE && p.lines.get(Items.RAW_IRON).left == 72 && p.lines.get(Items.NETHER_STAR).kind == Goal.Kind.YOU, "goes on below a machine: " + str(p));
        check(!p.lines.get(Items.BEACON).clean && p.lines.get(Items.IRON_BLOCK).clean, "knows what it can't do alone"); check(Goal.how(p.lines.get(Items.COPPER_BLOCK)).equals("Fake: Press makes 2 from 4 Block of Iron, 1 String"), Goal.how(p.lines.get(Items.COPPER_BLOCK)));
        Goal.Want w = Goal.next(x, p, i -> false); check(w != null && (w.item() == Items.IRON_BLOCK || w.item() == Items.STRING), "does the parts for the machine: " + w); Goal.Want v = Goal.next(x, p, i -> i == Items.STRING); check(v != null && v.item() == Items.IRON_BLOCK && v.n() == 8, "something else when one is stuck: " + v);
        v = Goal.next(x, p, i -> i == Items.STRING || i == Items.IRON_BLOCK); check(v != null && v.item() == Items.IRON_INGOT, "then the parts of it: " + v);
        p = Goal.compute(x, List.of(new Goal.Want(Items.BEACON, 1)), Map.of(Items.COPPER_BLOCK, 3, Items.NETHER_STAR, 1)); check(p.lines.get(Items.BEACON).clean && Goal.next(x, p, i -> false).item() == Items.BEACON && !p.lines.containsKey(Items.RAW_IRON), "ticked off once it's in a chest: " + str(p));
        p = Goal.compute(x, List.of(new Goal.Want(Items.BEACON, 1)), Map.of(Items.BEACON, 1)); check(p.done() && p.percent == 100, "done is done");
        p = Goal.compute(x, List.of(new Goal.Want(Items.BEACON, 2_000_000_000)), Map.of()); check(p.work > 0, "huge numbers");
        Random r = new Random(3); List<Item> reg = BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).toList(); List<Goal.Make> big = new ArrayList<>(); for (int i = 0; i < 40_000; i++) { Goal.Cell[] cs = new Goal.Cell[1 + r.nextInt(6)]; for (int k = 0; k < cs.length; k++) { Item[] a = new Item[1 + r.nextInt(8)]; for (int z = 0; z < a.length; z++) a[z] = reg.get(r.nextInt(reg.size())); cs[k] = c(1 + r.nextInt(3), new LinkedHashSet<>(List.of(a)).toArray(Item[]::new)); } big.add(m("r" + i, i % 3 == 0 ? MACHINE : CRAFT, reg.get(r.nextInt(reg.size())), 1 + r.nextInt(2), cs)); }
        long s = System.nanoTime(); Goal.Index bx = Goal.settle(big, reg, i -> r.nextInt(200) == 0 ? new Goal.Leaf(Goal.Kind.GATHER, 1) : null); long a = System.nanoTime(); Goal.Plan bp = Goal.compute(bx, List.of(new Goal.Want(Items.BEACON, 64), new Goal.Want(Items.ELYTRA, 10)), Map.of()); long b = System.nanoTime(); check((a - s) / 1e6 < 5000 && (b - a) / 1e6 < 500, "40,000 recipes: " + (a - s) / 1_000_000 + " ms, then " + (b - a) / 1_000_000 + " ms for " + bp.lines.size() + " lines");
        check(Goal.gear("full diamond gear").size() == 8 && Goal.gear("diamond armor").size() == 4 && Goal.gear("gold tools").size() == 4 && Goal.gear("full nonsense gear").isEmpty(), "gear sets: " + Goal.gear("full diamond gear"));
        try { Path f = Files.createTempDirectory("goal").resolve("g.json"); Goal.put(f, Goal.write(List.of(new Goal.Want(Items.BEACON, 3)), true, false, false)); Goal.Saved q = Goal.parse(Files.readString(f)); check(q.wants().size() == 1 && q.wants().get(0).n() == 3 && q.running() && !q.between(), "saved and read again"); check(Goal.parse("{\"items\":{\"minecr") == null && Goal.parse("") == null && Goal.parse("[]") == null, "a damaged file is noticed"); check(Goal.parse("{\"items\":{\"gone:thing\":3,\"minecraft:stick\":2}}").wants().size() == 1, "things that are gone are left out"); } catch (Exception e) { check(false, "" + e); }
    }
    static String str(Goal.Plan p) { StringJoiner j = new StringJoiner(", "); p.lines.values().forEach(l -> j.add(l.left + "/" + l.need + " " + l.item)); return j.toString(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("goal")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("go" + System.currentTimeMillis(), new LevelSettings("go", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' note " + Shift.note + " craft " + Craft.line(p) + " | " + Goal.status());
        try { switch (phase) {
            case 0 -> { if (at == 5) maths(); if (at == 20) run(() -> { var g = l().getGameRules(); g.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); g.getRule(GameRules.RULE_DAYLIGHT).set(false, l().getServer()); l().setDayTime(1000); o = l().players().get(0).blockPosition();
                    l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(0, 0, 3), Blocks.FURNACE.defaultBlockState()); l().setBlockAndUpdate(o.offset(-2, 0, 3), Blocks.CRAFTING_TABLE.defaultBlockState());
                    for (int i = 0; i < 40; i++) l().setBlockAndUpdate(o.offset(70 + i % 10, i / 20, -3 + i / 10 % 2), Blocks.IRON_ORE.defaultBlockState()); });
                if (at == 40) run(() -> { box().setItem(0, new ItemStack(Items.COAL, 10)); box().setItem(1, new ItemStack(Items.OAK_LOG, 8)); var q = l().players().get(0).getInventory(); q.setItem(0, new ItemStack(Items.DIAMOND_SWORD)); q.setItem(1, new ItemStack(Items.DIAMOND_PICKAXE)); q.setItem(2, new ItemStack(Items.BREAD, 20)); q.setItem(3, new ItemStack(Items.DIAMOND_AXE)); });
                if (at == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.MELT, Fighter.GEAR, Fighter.KIT, Fighter.SMITH)) Fighter.put(c, false); Fighter.put(Fighter.STOCK, false); Goal.again = 15_000; }
                if (at == 70) { MenuScreen.show("goal"); mc.setScreen(new MenuScreen(null)); } if (at == 80) ShiftTest.shot("goal_empty"); if (at == 90) mc.setScreen(null);
                if (at == 100) ShiftTest.log(Goal.set(List.of(new Goal.Want(Items.BUCKET, 1), new Goal.Want(Items.LADDER, 3), new Goal.Want(Items.NETHERITE_HOE, 1), new Goal.Want(Items.DRAGON_HEAD, 1))));
                if (at > 100 && at % 20 == 0) Goal.refresh(p);
                if (at > 140 && Goal.plan != null) { var h = Goal.plan.lines.get(Items.NETHERITE_HOE); check(h != null && h.kind == Goal.Kind.MACHINE, "smithing is read, though it keeps its parts to itself: " + (h == null ? "" : Goal.how(h))); ShiftTest.log(str(Goal.plan)); check(Goal.yours().stream().anyMatch(x -> x.item == Items.DRAGON_HEAD), "asks for what it can't get"); MenuScreen.show("goal"); mc.setScreen(new MenuScreen(null)); next(); } else if (at == 1500) { check(false, "the plan never comes"); ShiftTest.done(); phase = 99; } }
            case 1 -> { if (at == 10) ShiftTest.shot("goal_page"); if (at == 20) { mc.setScreen(null); Goal.set(List.of(new Goal.Want(Items.BUCKET, 1), new Goal.Want(Items.LADDER, 3), new Goal.Want(Items.DRAGON_HEAD, 1))); }
                if (at == 40) { Goal.start(); check(Shift.on && Shift.pots == 6, "it starts"); }
                if (at > 40 && box().countItem(Items.BUCKET) >= 1 && box().countItem(Items.LADDER) >= 3 && !Shift.craft || at > 5000) { check(box().countItem(Items.BUCKET) >= 1, "bucket, from ore it mined"); check(box().countItem(Items.LADDER) >= 3, "ladders"); ShiftTest.log("took " + at); next(); } }
            case 2 -> { if (at == 200) { check(Shift.on && Goal.note().contains("waiting for 1 thing"), "waits for the player: " + Goal.note()); ShiftTest.log(Goal.status()); Goal.load(Home.where()); check(Goal.wants().size() == 3 && Goal.running(), "the goal survives a restart: " + Goal.wants()); run(() -> box().setItem(20, new ItemStack(Items.DRAGON_HEAD))); }
                if (at > 200 && !Shift.on || at > 2500) { check(!Shift.on && Goal.status().startsWith("The goal is reached"), "and finishes when it's there: " + Goal.status()); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; } }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
