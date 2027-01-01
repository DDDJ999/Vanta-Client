package dev.vanta;

import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: what the audit of 4.0.1 found, one after the other ("four"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class FourTest {
    static int t = -1, phase, at; static boolean made; static float hp; static boolean hunted; static String said = ""; static long most; static BlockPos o, wall;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; at = 0; }
    static Component said(String key, String what, int x) { return Component.translatable(key, what, "[" + x + ", 64, 200]", "9"); }
    static Component raw(String key, String what, String at) { return Component.translatable(key, what, at, "9"); }
    static Object get(Class<?> c, String f) throws ReflectiveOperationException { var x = c.getDeclaredField(f); x.setAccessible(true); return x.get(null); }
    static void set(Class<?> c, String f, Object v) throws ReflectiveOperationException { var x = c.getDeclaredField(f); x.setAccessible(true); x.set(null, v); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("four")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8); mc.createWorldOpenFlows().createFreshLevel("f" + System.currentTimeMillis(), new LevelSettings("f", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " on " + Shift.on + " '" + Shift.describe() + "'");
        try { switch (phase) {
            case 0 -> {
                if (at == 20) run(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(6, 0, 6), Blocks.OAK_PLANKS.defaultBlockState()); });
                if (at == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.GEAR, Fighter.KIT, Fighter.SMITH)) Fighter.put(c, false); }
                if (at >= 100 && phase == 0 && Craft.ready() && Craft.pricedIn >= 0) {
                    // 03: somebody else's answers to /locate
                    String ok = "commands.locate.biome.success"; Go.plan("minecraft:overworld", "b #minecraft:is_taiga"); check(!Go.heard(said(ok, "#minecraft:is_taiga (minecraft:taiga)", 5)), "03 an answer before the question doesn't count");
                    set(Go.class, "asked", System.currentTimeMillis()); check(!Go.heard(said(ok, "minecraft:desert", 7)) && !Go.heard(said("commands.locate.structure.success", "#minecraft:village", 7)) && !Go.heard(Component.translatable("commands.locate.biome.not_found", "minecraft:desert")) && get(Go.class, "at") == null && !(boolean) get(Go.class, "none"), "03 other answers don't count");
                    check(Go.heard(raw(ok, "#minecraft:is_taiga (minecraft:taiga)", "[99999999999, ~, 5]")) && (boolean) get(Go.class, "none"), "03 an impossible place is no answer"); set(Go.class, "none", false); check(Go.heard(said(ok, "#minecraft:is_taiga (minecraft:taiga)", 800)) && ((BlockPos) get(Go.class, "at")).getX() == 800, "03 the right answer does");
                    Go.newWorld(); for (int i = 0; i < 100_000; i++) Go.plan("minecraft:overworld", "b x"); check(((Map<?, ?>) get(Go.class, "visits")).values().stream().allMatch(v -> (int) v <= 24), "04 the search doesn't go further and further for ever"); Go.newWorld();
                    // 20: the only diamond
                    Find.reset(); Find.later(new Home.Spot("minecraft:overworld", new BlockPos(5000, 10, 0)), "Diamond Ore"); for (int i = 0; i < 1500; i++) Find.later(new Home.Spot("minecraft:overworld", new BlockPos(i * 100, 10, 9000)), "Iron Ore"); check(Find.things.stream().anyMatch(x -> x.name.equals("Diamond Ore")) && Find.things.size() <= 501, "20 the diamond stays, " + Find.things.size() + " noted"); Find.reset();
                    // 25: odd numbers
                    check(Talk.amount("-1 diamonds").n() == -1 && Talk.amount("1e9 diamonds").n() == -1 && Talk.amount("2.5 pistons").n() == -1 && Talk.amount("20 pistons").n() == 20 && Talk.amount("half a stack of torches").n() == 1 && Talk.amount("pistons").n() == 0, "25 odd amounts are refused, normal ones aren't");
                    // 10, 12: the board
                    Path d = Files.createTempDirectory("board"); Home.Spot h = Home.spot(); for (int i = 0; i < 700; i++) Files.writeString(d.resolve("junk" + i + ".tmp"), "x"); for (int i = 0; i < 800; i++) Files.writeString(d.resolve(String.format("%04d", i) + ".job"), Colony.write(new Colony.Job("x", Items.COAL, 3, "A", h, List.of(), "", 0))); Files.writeString(d.resolve("9999.job"), Colony.write(new Colony.Job("x", Items.COAL, 3, "A", h, List.of("9999"), "", 0)));
                    check(Colony.read(d).size() == 800, "10 and 12 all 800 jobs show, the one waiting for itself doesn't: " + Colony.read(d).size());
                    // 17: one plank of the player's in the way
                    Build.Print b = new Build.Print("one", 3, 3, 3); int k = b.kind(Blocks.STONE.defaultBlockState()); for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) b.set(x, y, z, k);
                    check(Build.way(p, b, o.offset(5, 0, 5)) != null && Build.way(p, b, o.offset(20, 0, 20)) == null, "17 asks before it touches a single plank of the base: " + Build.way(p, b, o.offset(5, 0, 5)));
                    // a recipe that looks cheap but needs something nobody can get
                    var bf = Craft.class.getDeclaredField("book"); bf.setAccessible(true); @SuppressWarnings("unchecked") Map<Item, List<Craft.Way>> was = (Map<Item, List<Craft.Way>>) bf.get(null), nw = new HashMap<>(was); var pf = Craft.class.getDeclaredField("price"); pf.setAccessible(true); @SuppressWarnings("unchecked") Map<Item, Double> pw = (Map<Item, Double>) pf.get(null), np = new IdentityHashMap<>(pw);
                    List<Craft.Way> lw = new ArrayList<>(); for (int i = 0; i < 9; i++) { Item bad = List.of(Items.DRAGON_EGG, Items.BARRIER, Items.ELYTRA, Items.BEDROCK, Items.NETHER_STAR, Items.HEART_OF_THE_SEA, Items.TOTEM_OF_UNDYING, Items.TRIDENT, Items.DRAGON_HEAD).get(i); np.put(bad, 0.0001); lw.add(new Craft.Way(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("test", "w" + i), Items.LIME_WOOL, 1, List.of(net.minecraft.world.item.crafting.Ingredient.of(bad)), 1, 1, false, true, false)); } lw.addAll(was.getOrDefault(Items.LIME_WOOL, List.of())); nw.put(Items.LIME_WOOL, lw); bf.set(null, nw); pf.set(null, np);
                    long ns = System.nanoTime(); var pl = Craft.preview(p, Items.LIME_WOOL, 28); ns = System.nanoTime() - ns; check(!pl.lack.containsKey(Items.LIME_WOOL) && pl.lack.keySet().stream().allMatch(x -> Craft.canGet(x) || Stock.prey(x) != null), "lime wool without the nine dead ends, in " + ns / 1_000_000 + " ms: " + pl.lack); bf.set(null, was); pf.set(null, pw);
                    check(Craft.canGet(Items.QUARTZ) && Craft.realm(Items.QUARTZ, "minecraft:overworld").equals(Places.NETHER), "quartz comes from the Nether"); var ob = Craft.preview(p, Items.OBSERVER, 5); check(ob.lack.keySet().stream().allMatch(x -> Craft.canGet(x) || Stock.prey(x) != null), "an observer: " + ob.lack);
                    next(); } }
            case 1 -> { // 14 and 22: a build that's waiting is remembered, and Stop ends it
                if (at == 5) { Build.Print b = new Build.Print("one", 2, 2, 2); int k = b.kind(Blocks.BEDROCK.defaultBlockState()); b.set(0, 0, 0, k); Fighter.put(Fighter.MINE, List.of()); Build.print = b; Build.site = new Home.Spot("minecraft:overworld", o.offset(20, 0, 20)); Build.later(p, "Test."); check(Build.until > 0 && !Shift.on, "waits without mining"); }
                if (at == 260) { check(Files.exists(Memo.file()) && Files.readString(Memo.file()).contains("\"build\""), "14 a waiting build is written down"); String a = Talk.hear(p, "stop"); check(Build.until == 0 && a.equals("OK."), "22 stop ends it: " + a); }
                if (at == 500) { check(!Files.exists(Memo.file()), "and it stays ended"); check(Build.until == 0 && !Shift.on, "nothing starts by itself"); Fighter.put(Fighter.ROUTINE, List.of("sort=1", "sort=1")); Routine.start(); Fighter.halt(); check(!Routine.running, "22 stop between two routine steps ends the routine"); next(); } }
            case 2 -> { // 08: more orders at once than one turn takes
                if (at == 5) { Team.anyone = true; Fighter.put(Fighter.TEAM, true); Files.createDirectories(Team.DIR); Files.writeString(Team.DIR.resolve("Zzz.txt"), "name=Zzz\nversion=4\ntime=" + System.currentTimeMillis() + "\ndim=minecraft:overworld\npos=900 60 900\n"); long now = System.currentTimeMillis(); for (int i = 0; i < 70; i++) Files.writeString(Team.DIR.resolve("Dev-from-Zzz-" + now + "-" + i + ".order"), "list minecraft:" + (i == 69 ? "emerald_ore" : i % 2 == 0 ? "coal_ore" : "iron_ore")); }
                if (at == 120) { check(Fighter.MINE.get().equals(List.of("minecraft:emerald_ore")), "08 all 70 orders arrive, the last one last: " + Fighter.MINE.get()); Files.deleteIfExists(Team.DIR.resolve("Zzz.txt")); Fighter.put(Fighter.TEAM, false); next(); phase = 5; } }
            case 5 -> { // a wall against arrows is taken down again
                if (at == 5) { run(() -> { var q = l().players().get(0).getInventory(); q.clearContent(); q.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); q.setItem(1, new ItemStack(Items.COBBLESTONE, 32)); q.setItem(2, new ItemStack(Items.BREAD, 9)); l().players().get(0).teleportTo(o.getX() + 60.5, o.getY(), o.getZ() + 0.5); for (int i = 0; i < 9; i++) l().setBlockAndUpdate(o.offset(80 + i * 3, -1, 3), Blocks.COAL_ORE.defaultBlockState()); }); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); }
                if (at == 40) Shift.start(); if (at == 60) { p.getInventory().selected = 1; } if (at == 62) { var m = Guard.class.getDeclaredMethod("put", net.minecraft.client.player.LocalPlayer.class, BlockPos.class); m.setAccessible(true); BaritoneLink.command("cancel"); wall = p.blockPosition().relative(Direction.NORTH); p.getInventory().selected = 1; m.invoke(null, p, wall); m.invoke(null, p, wall.above()); }
                if (at == 68) ShiftTest.log("wall " + l().getBlockState(wall) + " " + l().getBlockState(wall.above()) + " " + Shift.state); if (at == 260) { check(l().getBlockState(wall).isAir() && l().getBlockState(wall.above()).isAir() && Guard.tidied >= 1, "took its wall down again, " + Guard.tidied); }
                if (at == 300) { Shift.stop("test"); Goal.change(Items.DIAMOND_PICKAXE, 2); MenuScreen.show("goal"); mc.setScreen(new MenuScreen(null)); }
                if (at == 340) { ShiftTest.shot("goal2"); for (var c : List.copyOf(mc.screen.children())) if (c instanceof net.minecraft.client.gui.components.EditBox b && b.getValue().equals("2")) b.setValue("7"); check(Goal.wants().stream().anyMatch(w -> w.item() == Items.DIAMOND_PICKAXE && w.n() == 7), "typing an amount: " + Goal.wants()); }
                if (at == 350) { mc.setScreen(null); Goal.change(Items.DIAMOND_PICKAXE, 0); next(); phase = 6; } }
            case 6 -> { // on fire: with a bucket, then with a pond
                var sp = l().players().get(0);
                if (at == 5) run(() -> { var q = sp.getInventory(); q.clearContent(); q.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); q.setItem(12, new ItemStack(Items.WATER_BUCKET)); q.setItem(2, new ItemStack(Items.BREAD, 9)); int[] n = {64, 2, 60, 5, 64, 7}; for (int i = 0; i < 6; i++) q.setItem(20 + i, new ItemStack(i % 2 == 0 ? Items.NETHERRACK : Items.QUARTZ, n[i])); for (int i = 0; i < 20; i++) if (i != 0 && i != 2 && i != 12) q.setItem(i, new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(700 + i))); sp.setHealth(20); });
                if (at == 20) { Fighter.put(Fighter.JUNK, false); Shift.start(); } if (at == 60) { hp = p.getHealth(); run(() -> sp.igniteForSeconds(14)); }
                if ((at > 60 && at < 130 || at > 226 && at < 340) && at % 3 == 0) ShiftTest.log("fire " + p.isOnFire() + " " + Douse.debug(p));
                if (at == 130) { check(!sp.isOnFire() && Douse.outs == 1, "put itself out with the bucket, " + Douse.outs + ", health " + hp + " to " + p.getHealth()); check(p.getInventory().countItem(Items.WATER_BUCKET) == 1, "and has its water back"); int w = 0; for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-6, -1, -6), p.blockPosition().offset(6, 2, 6))) if (l().getFluidState(b).isSource()) w++; check(w == 0, "no water left standing: " + w); }
                if (at == 200) { int k = 0; for (ItemStack s : p.getInventory().items) if (s.is(Items.QUARTZ)) k++; check(k == 1 && p.getInventory().countItem(Items.QUARTZ) == 14, "three bits of quartz are one stack now: " + k + ", " + p.getInventory().countItem(Items.QUARTZ)); check(Gear.blocks(p).size() == 2, "two stacks of blocks stay: " + Gear.blocks(p)); }
                if (at == 226) run(() -> { sp.getInventory().clearOrCountMatchingItems(s -> s.is(Items.WATER_BUCKET), -1, sp.inventoryMenu.getCraftSlots()); BlockPos b = sp.blockPosition(); for (int x = 3; x < 5; x++) for (int z = 0; z < 2; z++) l().setBlockAndUpdate(b.offset(x, -1, z), Blocks.WATER.defaultBlockState()); });
                if (at == 230) run(() -> sp.igniteForSeconds(14)); if (at == 340) { check(!sp.isOnFire() && Douse.outs == 2, "jumped into the pond, " + Douse.outs); Shift.stop("test"); Fighter.put(Fighter.JUNK, true); next(); phase = 7; } }
            case 7 -> { // typing in the search
                if (at == 5) { MenuScreen.show("craft"); mc.setScreen(new MenuScreen(null)); MenuScreen.rebuilt = 0; }
                if (at >= 10 && at < 17) for (var c : List.copyOf(mc.screen.children())) if (c instanceof net.minecraft.client.gui.components.EditBox b) { long n = System.nanoTime(); b.setValue("diamond".substring(0, at - 9)); most = Math.max(most, System.nanoTime() - n); break; }
                if (at == 30) { String v = ""; int cur = -1; for (var c : mc.screen.children()) if (c instanceof net.minecraft.client.gui.components.EditBox b) { v = b.getValue(); cur = b.getCursorPosition(); break; } ShiftTest.shot("search"); check(v.equals("diamond") && cur == 7 && mc.screen.getFocused() instanceof net.minecraft.client.gui.components.EditBox, "typed diamond, all there and still typing: " + v + " " + cur); check(MenuScreen.rebuilt <= 3 && most < 3_000_000, "seven letters, " + MenuScreen.rebuilt + " new lists, " + most / 1000 + " us a letter at most, list in " + MenuScreen.took / 1000 + " us"); }
                if (at == 40) { mc.setScreen(null); next(); phase = 8; } }
            case 8 -> { // slimeballs where there are no slimes
                if (at == 5) { Shift.reset(); Hunt.PATIENCE = 12_000; Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); Craft.forget(); run(() -> { var q = l().players().get(0).getInventory(); q.clearContent(); q.setItem(0, new ItemStack(Items.IRON_SWORD)); q.setItem(1, new ItemStack(Items.BREAD, 9)); q.setItem(2, new ItemStack(Items.IRON_PICKAXE)); }); }
                if (at == 40) { Craft.order(Items.SLIME_BALL, 5); Shift.startCraft(); }
                if (at > 60 && Shift.craft && Shift.hunt && Shift.state == Shift.State.WORK && !hunted) { hunted = true; ShiftTest.log("hud: " + Eta.line()); }
                if (hunted && at % 100 == 0 && Shift.hunt) said = Eta.line().isEmpty() ? said : Eta.line();
                if (at > 200 && !Shift.on || at > 5000) { check(hunted && !Shift.on && at < 5000, "a hopeless hunt ends after " + at + " ticks: " + Craft.result); check(said.startsWith("Looking for 5 Slimeball"), "and says so meanwhile: " + said); next(); phase = 3; } }
            case 3 -> { // 01: no way home at all
                if (at == 5) { Shift.stop("test"); Home.noOp = true; Fighter.put(Fighter.HOME_CMD, "nothing"); Fighter.put(Fighter.HOME_POS, new Home.Spot("minecraft:the_nether", new BlockPos(0, 60, 0)).write()); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); Shift.PATIENCE = 20; run(() -> { var q = l().players().get(0).getInventory(); q.setItem(0, new ItemStack(Items.IRON_PICKAXE)); q.setItem(1, new ItemStack(Items.BREAD, 9)); }); }
                if (at == 40) { Shift.on = true; Shift.comeHome(); ShiftTest.log("state " + Shift.state + " on " + Shift.on); }
                if (at > 60 && !Shift.on || at > 2000) { check(!Shift.on && at < 2000, "01 gives up on the way home after " + at + " ticks instead of trying for ever: " + Shift.note); Home.noOp = false; check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; } }
            default -> { }
        } } catch (Exception x) { check(false, phase + ": " + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
