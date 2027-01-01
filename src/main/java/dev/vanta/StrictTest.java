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

/** Developer test: every case from the 3.0 stress audit ("strict"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class StrictTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o; static int said;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Container box() { return (Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    static int have(Item i) { return Minecraft.getInstance().player.getInventory().countItem(i) + box().countItem(i); }
    static void fill(ItemStack... s) { run(() -> { box().clearContent(); for (int i = 0; i < s.length; i++) box().setItem(i, s[i]); }); Craft.forget(); }
    static void bag(ItemStack... s) { run(() -> { var v = l().players().get(0).getInventory(); v.clearContent(); for (int i = 0; i < s.length; i++) v.setItem(i, s[i]); }); }
    static void next() { phase++; at = 0; }
    static ItemStack is(Item i, int n) { return new ItemStack(i, n); }
    /** Follows a plan with what there is plus what it says is missing: nothing may ever go below zero. */
    static String follow(Craft.Plan pl, Map<Item, Integer> pool, Item want, int n) {
        Map<Item, Integer> m = new HashMap<>(pool); m.remove(want); pl.lack.forEach((i, k) -> m.merge(i, k, Integer::sum)); if (pl.lack.containsKey(want)) return null;
        for (Craft.Step s : pl.steps) { for (Item i : s.with()) if (i != null) { int left = m.merge(i, -s.times(), Integer::sum); if (left < 0) return "short of " + -left + " " + i + " for " + s.nice(); } for (int c = 0; c < s.with().length; c++) { boolean e = s.way().cells().get(c).isEmpty(); if (e != (s.with()[c] == null)) return "an empty cell in " + s.nice(); if (!e && !s.way().cells().get(c).test(new ItemStack(s.with()[c]))) return s.with()[c] + " doesn't go into " + s.nice(); } m.merge(s.way().out(), s.times() * s.way().n(), Integer::sum); }
        return m.getOrDefault(want, 0) >= n ? null : "only " + m.get(want) + " of " + n + " " + want;
    }
    static byte[] raw(int type, String name, byte[] body) throws IOException { var b = new ByteArrayOutputStream(); try (var d = new DataOutputStream(new GZIPOutputStream(b))) { d.writeByte(10); d.writeUTF(""); d.writeByte(type); d.writeUTF(name); d.write(body); } return b.toByteArray(); }
    static String read(Path d, String n, byte[] b) throws IOException { Path f = d.resolve(n); Files.write(f, b); Build.Print p = Build.read(f); Files.delete(f); return p == null ? "no: " + Build.problem : "yes"; }
    static String read(Path d, String n, CompoundTag c) throws IOException { var b = new ByteArrayOutputStream(); NbtIo.writeCompressed(c, b); return read(d, n, b.toByteArray()); }
    static CompoundTag schem(int w, int h, int l, Map<String, Integer> pal, byte... data) { CompoundTag s = new CompoundTag(), p = new CompoundTag(); pal.forEach(p::putInt); s.putInt("Version", 2); s.putShort("Width", (short) w); s.putShort("Height", (short) h); s.putShort("Length", (short) l); s.put("Palette", p); s.putByteArray("BlockData", data); return s; }
    static ListTag ints(int... a) { ListTag l = new ListTag(); for (int i : a) l.add(IntTag.valueOf(i)); return l; }
    static CompoundTag nbt(int[] size, int[]... blocks) { CompoundTag n = new CompoundTag(); n.put("size", ints(size)); ListTag pal = new ListTag(), b = new ListTag(); for (Block x : new Block[]{Blocks.STONE, Blocks.DIAMOND_BLOCK}) pal.add(NbtUtils.writeBlockState(x.defaultBlockState())); n.put("palette", pal); for (int[] x : blocks) { CompoundTag c = new CompoundTag(); c.put("pos", ints(x[0], x[1], x[2])); c.putInt("state", x[3]); b.add(c); } n.put("blocks", b); return n; }
    static void order(String from, long time, int nr, String text) throws IOException { Files.createDirectories(Team.DIR); Files.writeString(Team.DIR.resolve("Dev-from-" + from + "-" + time + "-" + nr + ".order"), text); }
    static void mate(String name, long time) throws IOException { Files.createDirectories(Team.DIR); Files.writeString(Team.DIR.resolve(name + ".txt"), "name=" + name + "\nversion=3.1.1\ntime=" + time + "\ndim=minecraft:overworld\npos=900 60 900\ndoing=x\n"); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("strict")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("s" + System.currentTimeMillis(), new LevelSettings("s", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' order " + Craft.line(p) + " at " + p.blockPosition().toShortString());
        try { switch (phase) {
            case 0 -> { if (at == 60) run(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); }); if (at == 100) { for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.MELT)) Fighter.put(c, false); check(Craft.ready(), "recipes are there"); check(Craft.pricedIn >= 0 && Craft.pricedIn < 4000, "price list in " + Craft.pricedIn + " ms for " + Craft.recipes + " recipes and " + net.minecraft.core.registries.BuiltInRegistries.ITEM.size() + " items"); next(); } }
            case 1 -> { planner(p); many(p); huge(); next(); }
            case 2 -> { files(mc.gameDirectory.toPath().resolve("schematics")); small(p); next(); }
            case 3 -> team(p);
            case 4 -> flood();
            case 7 -> { // what the player reads about wood
                var m = MenuScreen.class.getDeclaredField("making"); m.setAccessible(true);
                if (at == 5) { bag(is(Items.BREAD, 5)); fill(); }
                if (at == 40) { Craft.Plan a = Craft.preview(p, Items.CHEST, 2), b = Craft.preview(p, Items.SPRUCE_SLAB, 6); String x = Craft.lacking(a), y = Craft.lacking(b); check(x.contains("logs (any kind)") && !x.contains("Log"), "a chest takes any wood: " + x); check(y.contains("Spruce Log"), "spruce slabs name the spruce: " + y); check(Craft.needs(a).stream().filter(q -> q.name().contains("any kind")).count() == 1, "one line for all wood"); m.set(null, Items.CHEST); MenuScreen.show("Craft"); mc.setScreen(new MenuScreen(null)); }
                if (at == 60) ShiftTest.shot("craftpage"); if (at == 70) { mc.setScreen(null); m.set(null, null); MenuScreen.show("Settings"); mc.setScreen(new MenuScreen(null)); } if (at == 90) ShiftTest.shot("settings"); if (at == 100) { mc.setScreen(null); ShiftTest.done(); phase = 99; }
            }
            // the crash from the user's game: every chest marked from above, no furnace, no table, and three sorts of wood
            case 5 -> {
                if (at == 5) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.UP, o.offset(2, 0, 0)).write())); fill(is(Items.SAND, 10), is(Items.COAL, 5), is(Items.COBBLESTONE, 5), is(Items.COBBLED_DEEPSLATE, 4), is(Items.OAK_LOG, 1), is(Items.BIRCH_LOG, 1), is(Items.SPRUCE_LOG, 1), is(Items.CHERRY_PLANKS, 1)); bag(is(Items.BREAD, 5)); }
                if (at == 60) { Craft.order(Items.GLASS, 6); Craft.order(Items.CHEST, 1); Shift.startCraft(); }
                if (at == 700) ShiftTest.shot("s_up");
                if (at > 100 && !Shift.on || at > 4000) { check(have(Items.GLASS) == 6 && Report.crashes == 0, "puts down a furnace beside a chest marked from above, after " + at + ": " + have(Items.GLASS) + " glass, " + Craft.result); check(have(Items.CHEST) == 1, "a chest from three sorts of wood: " + have(Items.CHEST) + ", " + Craft.result); if (Shift.on) Shift.stop("test"); next(); }
            }
            // logs in the bag that the plan has already used: once out, once home
            case 6 -> {
                if (at == 5) { fill(is(Items.BREAD, 10)); bag(is(Items.IRON_AXE, 1), is(Items.BREAD, 5), is(Items.OAK_LOG, 7)); run(() -> { for (int i = 0; i < 40; i++) l().setBlockAndUpdate(o.offset(90 + i % 10, 0, i / 10 * 3), (i % 2 == 0 ? Blocks.BIRCH_LOG : Blocks.SPRUCE_LOG).defaultBlockState()); }); said = 0; Craft.wanted.clear(); }
                if (at == 60) { Craft.order(Items.CHEST, 6); Shift.startCraft(); trips = 0; }
                if (Shift.quest != null && !out) { out = true; trips++; } if (Shift.quest == null) out = false;
                if (at == 500) ShiftTest.shot("s_wood");
                if (at > 100 && !Shift.on || at > 6000) { check(have(Items.CHEST) == 6, "6 chests, 7 logs in the bag and the rest chopped, after " + at + ": " + have(Items.CHEST) + ", " + Craft.result); check(trips == 1, "went out " + trips + " time(s) for it"); check(Report.crashes == 0, "no bugs"); if (Shift.on) Shift.stop("test"); ShiftTest.log(Cost.slowest()); next(); }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
    static int trips; static boolean out;

    static void planner(net.minecraft.client.player.LocalPlayer p) {
        Craft.Plan a = Craft.plan(p, Items.STICK, 4, new HashMap<>(Map.of(Items.OAK_PLANKS, 1, Items.BIRCH_PLANKS, 1))); check(a.lack.isEmpty() && a.steps.size() == 1, "V3-03 sticks from one oak and one birch plank: " + a.lack);
        a = Craft.plan(p, Items.STONE_PICKAXE, 1, new HashMap<>(Map.of(Items.COBBLED_DEEPSLATE, 1, Items.STICK, 8, Items.CRAFTING_TABLE, 1))); check(a.lack.equals(Map.of(Items.COBBLESTONE, 2)), "one odd deepslate at home: the rest is plain cobblestone: " + a.lack);
        Map<Item, Integer> wood = Map.of(Items.OAK_LOG, 1, Items.BIRCH_LOG, 1, Items.CHERRY_PLANKS, 3, Items.CRAFTING_TABLE, 1); a = Craft.plan(p, Items.CHEST, 1, new HashMap<>(wood)); check(a.lack.isEmpty() && follow(a, wood, Items.CHEST, 1) == null, "V3-03 a chest from two sorts of logs and some planks: " + a.lack + " " + follow(a, wood, Items.CHEST, 1));
        a = Craft.plan(p, Items.SPRUCE_SLAB, 6, new HashMap<>(Map.of(Items.OAK_LOG, 64))); check(a.lack.keySet().stream().allMatch(i -> i == Items.SPRUCE_LOG || i == Items.SPRUCE_PLANKS) && !a.lack.isEmpty(), "spruce slabs still need spruce: " + a.lack);
        a = Craft.plan(p, Items.STICK, 2_000_000_000, new HashMap<>()); check(a.steps.stream().allMatch(s -> s.times() > 0) && (!a.lack.isEmpty()), "V3-15 an absurd number isn't called done: " + a.lack);
        Random r = new Random(5); List<Item> all = new ArrayList<>(Craft.makeable()); all.sort(Comparator.comparing(Object::toString)); List<Item> stuff = new ArrayList<>(); for (Item i : net.minecraft.core.registries.BuiltInRegistries.ITEM) { var s = new ItemStack(i); if (s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(net.minecraft.tags.ItemTags.LOGS) || s.is(net.minecraft.tags.ItemTags.STONE_CRAFTING_MATERIALS) || s.is(net.minecraft.tags.ItemTags.WOOL) || s.is(net.minecraft.tags.ItemTags.COALS)) stuff.add(i); } stuff.addAll(List.of(Items.IRON_INGOT, Items.RAW_IRON, Items.STICK, Items.STRING, Items.REDSTONE, Items.SAND, Items.CLAY_BALL));
        int bad = 0, mixed = 0, silly = 0, least = 9999; long worst = 0, sum = 0; int n = 600; String why = "";
        for (int k = 0; k < n; k++) { Map<Item, Integer> m = new HashMap<>(); for (int j = r.nextInt(14); j > 0; j--) m.put(stuff.get(r.nextInt(stuff.size())), 1 + r.nextInt(r.nextBoolean() ? 3 : 40)); Item i = all.get(r.nextInt(all.size())); int c = 1 + r.nextInt(r.nextBoolean() ? 4 : 70);
            long s0 = System.nanoTime(); Craft.Plan pl = Craft.plan(p, i, c, new HashMap<>(m)); long d = System.nanoTime() - s0; sum += d; least = Math.min(least, Craft.budget()); if (d > 30_000_000) ShiftTest.log("slow: " + c + " " + i + " " + d / 1000000 + " ms, " + pl.steps.size() + " steps, short of " + pl.lack); if (k > 50) worst = Math.max(worst, d);
            if (Craft.cost(i) < 1000) for (Item x : pl.lack.keySet()) if (!Craft.canGet(x)) { silly++; if (silly < 6) ShiftTest.log("silly: " + c + " " + i + " from " + m + " short of " + pl.lack); break; } String f = follow(pl, m, i, c); if (f != null) { bad++; if (bad < 4) why += " | " + c + " " + i + " from " + m + ": " + f; } for (Craft.Step s : pl.steps) if (Arrays.stream(s.with()).filter(Objects::nonNull).distinct().count() > s.way().cells().stream().filter(x -> !x.isEmpty()).map(Object::toString).distinct().count()) { mixed++; break; } }
        check(bad == 0, "V3-03 " + n + " random plans can all be carried out, " + mixed + " with mixed sorts, " + bad + " can't" + why); check(silly == 0, "V3-04 never says it can't get something it could make: " + silly); ShiftTest.log("tries left at worst: " + least); ShiftTest.log("planning: " + sum / n / 1000 + " us on average, worst " + worst / 1000 + " us");
    }
    /** One thing with 10 000 recipes */
    static void many(net.minecraft.client.player.LocalPlayer p) throws Exception {
        var f = Craft.class.getDeclaredField("book"); f.setAccessible(true); @SuppressWarnings("unchecked") Map<Item, List<Craft.Way>> real = (Map<Item, List<Craft.Way>>) f.get(null), b = new HashMap<>(real); List<Craft.Way> l = new ArrayList<>(); List<Item> its = new ArrayList<>(real.keySet());
        for (int i = 0; i < 10_000; i++) l.add(new Craft.Way(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("x", "r" + i), Items.BEDROCK, 1, List.of(net.minecraft.world.item.crafting.Ingredient.of(its.get(i % its.size())), net.minecraft.world.item.crafting.Ingredient.of(its.get(i / its.size()))), 2, 1, false, true)); l.add(new Craft.Way(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("x", "easy"), Items.BEDROCK, 1, List.of(net.minecraft.world.item.crafting.Ingredient.of(Items.OAK_LOG)), 1, 1, false, true));
        var pr = Craft.class.getDeclaredField("price"); pr.setAccessible(true); @SuppressWarnings("unchecked") Map<Item, Double> cost = (Map<Item, Double>) pr.get(null); Craft.tidy(l, cost); b.put(Items.BEDROCK, l); f.set(null, b);
        Craft.plan(p, Items.BEDROCK, 1, new HashMap<>()); long at = System.nanoTime(); Craft.Plan pl = Craft.plan(p, Items.BEDROCK, 3, new HashMap<>(Map.of(Items.OAK_LOG, 3))); long d = System.nanoTime() - at; f.set(null, real); check(pl.lack.isEmpty() && d < 40_000_000, "V3-14 one thing with 10 000 recipes: " + d / 1000 + " us, " + pl.lack);
    }
    /** As many recipes as ATM9 has, with big groups of things that will all do */
    static void huge() {
        Random r = new Random(3); List<Item> its = new ArrayList<>(); net.minecraft.core.registries.BuiltInRegistries.ITEM.forEach(its::add); List<net.minecraft.world.item.crafting.Ingredient> in = new ArrayList<>();
        for (int i = 0; i < 6000; i++) { int k = i % 60 == 0 ? 400 : i % 10 == 0 ? 40 : 1 + r.nextInt(3); Item[] a = new Item[k]; for (int j = 0; j < k; j++) a[j] = its.get(r.nextInt(its.size())); in.add(net.minecraft.world.item.crafting.Ingredient.of(a)); }
        Map<Item, List<Craft.Way>> b = new HashMap<>(); for (int i = 0; i < 40_000; i++) { int c = 1 + r.nextInt(9); List<net.minecraft.world.item.crafting.Ingredient> l = new ArrayList<>(); for (int j = 0; j < c; j++) l.add(in.get(r.nextInt(in.size()))); Item o = its.get(r.nextInt(its.size())); b.computeIfAbsent(o, x -> new ArrayList<>()).add(new Craft.Way(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("x", "h" + i), o, 1 + r.nextInt(4), l, 3, 3, false, false)); }
        long at = System.nanoTime(); Map<Item, Double> m = Craft.prices(b); b.values().forEach(l -> Craft.tidy(l, m)); long d = (System.nanoTime() - at) / 1_000_000; long at2 = System.nanoTime(); for (Item i : its) Craft.effort(i); long e = (System.nanoTime() - at2) / 1000;
        check(d < 8000, "prices for 40 000 recipes in " + d + " ms"); check(e / its.size() < 200, "each item on its own: " + e / its.size() + " us, so 25 000 take " + e * 25 / its.size() + " ms");
    }
    static void files(Path d) throws Exception {
        Files.createDirectories(d); byte[] huge = {0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xF0};
        for (int type : new int[]{7, 11, 12}) { long free = Runtime.getRuntime().totalMemory(); String a = read(d, "bomb.nbt", raw(type, "x", huge)); check(a.startsWith("no"), "V3-02 a tiny file that claims to be huge (" + type + "): " + a); }
        check(read(d, "bomb.nbt", raw(9, "x", new byte[]{10, 0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xF0})).startsWith("no"), "V3-02 a list that claims to be huge: " + Build.problem);
        byte[] deep = new byte[4 * 5000]; for (int i = 0; i < 5000; i++) { deep[i * 4] = 10; } check(read(d, "deep.nbt", raw(10, "x", deep)).startsWith("no"), "V3-02 5000 boxes in boxes: " + Build.problem);
        check(read(d, "zeros.schem", raw(7, "x", new byte[]{0x0F, 0, 0, 0})).startsWith("no"), "V3-02 cut off: " + Build.problem);
        var pal = Map.of("minecraft:air", 0, "minecraft:stone", 1);
        check(read(d, "a.schem", schem(2, 1, 1, pal, (byte) 1, (byte) 0)).equals("yes"), "a good .schem still reads: " + Build.problem);
        check(read(d, "a.schem", schem(8, 8, 8, pal, (byte) 1)).startsWith("no"), "V3-07 one block instead of 512: " + Build.problem);
        check(read(d, "a.schem", schem(1, 1, 1, pal, (byte) 0x81)).startsWith("no"), "V3-07 a number that doesn't end: " + Build.problem);
        check(read(d, "a.schem", schem(1, 1, 1, pal, (byte) 0x81, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x7F)).startsWith("no"), "V3-07 a number that's too long: " + Build.problem);
        check(read(d, "a.schem", schem(2, 1, 1, pal, (byte) 5, (byte) 1)).startsWith("no"), "V3-07 a block that isn't on the list: " + Build.problem);
        check(read(d, "a.schem", schem(1, 1, 1, pal, (byte) 1, (byte) 1)).startsWith("no"), "V3-07 too much data: " + Build.problem);
        check(read(d, "a.nbt", nbt(new int[]{2, 2, 1}, new int[]{0, 0, 0, 0}, new int[]{1, 1, 0, 1})).equals("yes"), "a good .nbt still reads: " + Build.problem);
        check(read(d, "a.nbt", nbt(new int[]{2, 2, 1}, new int[]{2, 0, 0, 0})).startsWith("no"), "V3-08 outside on one side: " + Build.problem);
        check(read(d, "a.nbt", nbt(new int[]{2, 2, 2}, new int[]{-1, 0, 1, 0})).startsWith("no"), "V3-08 below zero: " + Build.problem);
        check(read(d, "a.nbt", nbt(new int[]{2, 2, 1}, new int[]{0, 0, 0, 0}, new int[]{0, 0, 0, 1})).startsWith("no"), "V3-09 twice the same spot: " + Build.problem);
        // unzipped, packed another way, in a zip, and a saved web page
        { var o = new ByteArrayOutputStream(); NbtIo.write(schem(2, 1, 1, pal, (byte) 1, (byte) 0), new DataOutputStream(o)); byte[] un = o.toByteArray(); check(read(d, "raw.schem", un).equals("yes"), "an unzipped blueprint: " + Build.problem);
          var zl = new ByteArrayOutputStream(); try (var x = new java.util.zip.DeflaterOutputStream(zl)) { x.write(un); } check(read(d, "zl.schem", zl.toByteArray()).equals("yes"), "one packed the other way: " + Build.problem);
          var zp = new ByteArrayOutputStream(); try (var x = new java.util.zip.ZipOutputStream(zp)) { x.putNextEntry(new java.util.zip.ZipEntry("farm.schem")); x.write(un); x.closeEntry(); } check(read(d, "zp.schem", zp.toByteArray()).equals("yes"), "one inside a zip: " + Build.problem);
          check(read(d, "page.schem", "<!DOCTYPE html>".getBytes()).contains("web page"), "a saved web page: " + Build.problem); check(read(d, "none.schem", new byte[0]).contains("empty"), "an empty file: " + Build.problem); }
        Path mine = Path.of("/tmp/bp/tnt-oak-tree-farm-bcc3f9f8.litematic"); if (Files.exists(mine)) {
            Build.Print a = Build.read(mine); check(a != null, "the user's own litematic: " + Build.problem); String no = Build.unknown.toString(); Build.Print b = Build.read(Path.of(mine.toString().replace(".litematic", ".nbt"))); check(b != null, "and the .nbt of it: " + Build.problem);
            int diff = 0, blocks = 0; for (int y = 0; y < a.h; y++) for (int z = 0; z < a.l; z++) for (int x = 0; x < a.w; x++) { if (!a.get(x, y, z).isAir()) blocks++; if (a.get(x, y, z) != b.get(x, y, z)) diff++; } check(a.w == 29 && a.h == 20 && a.l == 19 && blocks == 4302 && diff == 0, "the same farm twice: " + a.w + "x" + a.h + "x" + a.l + ", " + blocks + " blocks, " + diff + " different, not here: " + no);
            StringBuilder s = new StringBuilder(); Build.needs(a).entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).forEach(x -> s.append(x.getValue()).append(' ').append(Craft.name(x.getKey())).append(", ")); ShiftTest.log("it needs: " + s); Set<String> cant = new TreeSet<>(); for (var k : a.kinds) if (!k.isAir() && Build.item(k) == null) cant.add(k.toString()); ShiftTest.log("not placed as blocks: " + cant); }
        check(read(d, "a.nbt", nbt(new int[]{2, 2, 1}, new int[]{0, 0, 0, 7})).startsWith("no"), "V3-08 a block that isn't on the list: " + Build.problem);
    }
    static void small(net.minecraft.client.player.LocalPlayer p) throws Exception {
        String dim = "minecraft:overworld"; Find.things.clear(); int before = Find.things.size(); Find.later(new Home.Spot(dim, new BlockPos(9000, 64, 0)), "Diamond Ore"); Find.later(new Home.Spot(dim, new BlockPos(9005, 64, 5)), "Iron Ore"); Find.later(new Home.Spot(dim, new BlockPos(9008, 64, 5)), "Iron Ore"); check(Find.things.size() == before + 2, "V3-10 two ores next to each other are two notes: " + (Find.things.size() - before));
        var add = Find.class.getDeclaredMethod("add", Find.Kind.class, String.class, BlockPos.class, String.class, int.class, int.class); add.setAccessible(true); for (int i = 0; i < 3000; i++) add.invoke(null, Find.Kind.SPAWNER, dim, new BlockPos(100_000 + i * 50, 64, 0), "Spawner", 1, 6);
        check(Find.things.stream().filter(x -> x.kind == Find.Kind.LATER).count() >= 2 && Find.things.size() < 1000, "V3-20 3000 finds don't push the ore notes out: " + Find.things.size()); RunLog.OUT.submit(() -> { }).get(); check(Files.readString(Report.folder().resolve("ores-for-later.txt")).contains("Diamond Ore"), "V3-20 and they're on the disk"); Find.things.clear();
        for (String s : new String[]{"nowhere 1 2 3", "minecraft:overworld 2147483647 64 0", "minecraft:overworld 0 9999 0", "minecraft:overworld 1 2 3 4", "Mine craft:x 1 2 3", "", "minecraft:overworld 1 2"}) check(Home.Spot.read(s) == null, "V3-17 no home at '" + s + "'"); check(Home.Spot.read("allthemodium:mining 100 -60 -200") != null, "V3-17 a modded dimension is fine"); check(Home.Chest.read("1 64 0 up 0 64 0") != null && Home.Chest.read("1 64 0 up 0 64") == null && Home.Chest.read("1 64 0 sideways 0 64 0") == null, "V3-17 chests");
        for (Direction d : Direction.values()) check(Storage.beside(d).stream().allMatch(x -> x.getAxis().isHorizontal()) && Storage.beside(d).size() >= 2, "V3-01 beside a chest opened from " + d);
        for (String s : new String[]{"https://discord.com/api/webhooks/", "https://discord.com/api/webhooks/x y", "https://discord.com/api/webhooks/123/", "https://discord.com.evil.com/api/webhooks/1/abcdefghijkl", "http://discord.com/api/webhooks/1/abcdefghijkl", "https://discord.com/api/webhooks/1/abcdefghijkl\n"}) check(!RunLog.webhookOk(s), "V3-18 not a webhook: " + s.trim()); check(RunLog.webhookOk("https://discord.com/api/webhooks/1234567890/abcDEF_ghi-jklmnop") && RunLog.webhookOk("https://canary.discord.com/api/v10/webhooks/1234567890/abcDEF_ghi-jklmnop?thread_id=55"), "V3-18 real ones are fine");
        check(Eta.nice(Double.NaN).equals("?") && Eta.nice(1 / 0.0).equals("?") && Eta.nice(-1 / 0.0).equals("?") && Eta.nice(300).equals("5m"), "V3-19 no made-up times");
        Cost.reset(); Cost.frame(System.nanoTime() - 400_000_000); check(Cost.startFrame >= 400_000_000 && Cost.frameWorst == 0 && Cost.text().contains("40"), "V3-16 a slow first picture is shown: " + Cost.text()); Cost.reset();
        for (String[] f : new String[][]{{"Dig", "hole"}}) { var x = Class.forName("dev.vanta." + f[0]).getDeclaredField(f[1]); x.setAccessible(true); x.set(null, BlockPos.ZERO); Dig.newWorld(); check(x.get(null) == null, "V3-21 " + f[1] + " is gone in a new world"); } var lastY = Moves.class.getDeclaredField("lastY"); lastY.setAccessible(true); lastY.setDouble(null, 55); Moves.newWorld(); check(lastY.getDouble(null) == 0, "V3-21 so is lastY");
        var done = Loot.class.getDeclaredField("done"); done.setAccessible(true); var gave = Loot.class.getDeclaredField("gaveUp"); gave.setAccessible(true); @SuppressWarnings("unchecked") Set<String> ds = (Set<String>) done.get(null), gs = (Set<String>) gave.get(null); ds.add("a"); ds.add("b"); gs.add("b"); Loot.reset(true); check(ds.contains("a") && !ds.contains("b"), "V3-22 another try for what it couldn't reach, not for what's empty"); Loot.reset(false);
    }
    static void team(net.minecraft.client.player.LocalPlayer p) throws Exception {
        long now = System.currentTimeMillis(); if (at == 1) { Team.anyone = true; Fighter.put(Fighter.TEAM, true); mate("Zzz", now); mate("Later", now + 86_400_000L); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore"));
            for (int i = 0; i < 2000; i++) { Path f = Team.DIR.resolve("Old" + i + ".txt"); Files.writeString(f, "name=Old" + i + "\ntime=5\ndim=minecraft:overworld\npos=1 2 3\n"); Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(now - 7_200_000L)); } }
        if (at % 40 == 0) mate("Zzz", now);
        if (at == 60) check(Team.mates.size() == 1, "V3-12 one from tomorrow doesn't count: " + Team.mates.stream().map(Team.Mate::name).toList());
        // a list, then nothing after it may be lost
        if (at == 70) { order("Zzz", now, 1, "start"); order("Zzz", now, 2, "stop"); order("Zzz", now + 1, 3, "list minecraft:iron_ore minecraft:gold_ore"); }
        if (at == 110) { check(!Shift.on && Fighter.MINE.get().equals(List.of("minecraft:iron_ore", "minecraft:gold_ore")), "V3-05 start, stop and a list at once, all in the right order: " + Fighter.MINE.get()); order("Zzz", now - 20_000, 4, "list minecraft:dirt"); order("Zzz", now + 86_400_000L, 5, "list minecraft:dirt"); order("Stranger", now, 6, "list minecraft:dirt"); }
        if (at == 150) { check(!Fighter.MINE.get().contains("minecraft:dirt"), "V3-12 too old, from tomorrow or from a stranger: ignored"); for (int i = 0; i < 1000; i++) order("Zzz", now, 10 + i, "list minecraft:stone"); }
        if (at == 260) { try (var s = Files.list(Team.DIR)) { List<String> l = s.map(x -> x.getFileName().toString()).toList(); check(l.stream().noneMatch(x -> x.endsWith(".order")), "V3-12 1000 orders at once are read and gone"); check(l.stream().filter(x -> x.startsWith("Old")).count() == 0, "V3-11 2000 old files are cleared up: " + l.stream().filter(x -> x.startsWith("Old")).count() + " left"); } }
        // what this one sends, 100 in a row, while the disk is busy
        if (at == 270) { var f = Team.class.getDeclaredField("DISK"); f.setAccessible(true); ExecutorService ex = (ExecutorService) f.get(null); CountDownLatch c = new CountDownLatch(1); ex.execute(() -> { try { c.await(); } catch (InterruptedException x) { } }); for (int i = 0; i < 99; i++) Team.send("Mate2", "list minecraft:stone"); Team.send("Mate2", "stop"); hold = c; q = ((ThreadPoolExecutor) ex).getQueue(); }
        if (at == 330) { check(q.size() <= 103, "V3-06 a busy disk doesn't pile up messages: " + q.size()); hold.countDown(); }
        if (at == 420) { try (var s = Files.list(Team.DIR)) { List<Path> l = s.filter(x -> x.getFileName().toString().startsWith("Mate2-from-")).toList(); int stop = 0; for (Path x : l) { if (Files.readString(x).equals("stop")) stop++; Files.delete(x); } check(l.size() == 100 && stop == 1, "V3-05 V3-06 all 100 orders arrive, the stop too: " + l.size()); }
            Team.left(); var r = Team.class.getDeclaredField("read"); r.setAccessible(true); check(((List<?>) r.get(null)).isEmpty() && Team.mates.isEmpty(), "V3-12 leaving forgets everybody"); Files.deleteIfExists(Team.DIR.resolve("Zzz.txt")); Files.deleteIfExists(Team.DIR.resolve("Later.txt")); Team.anyone = false; Fighter.put(Fighter.TEAM, false); next(); }
    }
    static CountDownLatch hold; static BlockingQueue<?> q;
    static boolean[] ran = {false};
    static void flood() throws Exception {
        if (at == 1) { CountDownLatch c = hold = new CountDownLatch(1); RunLog.OUT.execute(() -> { try { c.await(); } catch (InterruptedException x) { } }); RunLog.OUT.execute(() -> ran[0] = true); for (int i = 0; i < 10_000; i++) RunLog.add("line " + i); check(((ThreadPoolExecutor) RunLog.OUT).getQueue().size() < 2100, "V3-13 the log doesn't pile up: " + ((ThreadPoolExecutor) RunLog.OUT).getQueue().size()); hold.countDown(); }
        if (at == 40) { RunLog.OUT.submit(() -> { }).get(); check(ran[0], "V3-13 saving something isn't thrown away for log lines"); RunLog.add("after"); RunLog.OUT.submit(() -> { }).get(); check(Files.readString(RunLog.file()).contains("lines left out here"), "V3-13 and it says when lines are missing"); next(); }
    }
}
