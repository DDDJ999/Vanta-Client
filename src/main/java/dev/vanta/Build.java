package dev.vanta;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;

/** Builds a schematic: works out what it takes, gets it, brings it along in loads, and lets Baritone lay the blocks. */
final class Build {
    /** A blueprint. at = which kind of block is at x, y, z; kind 0 is air. */
    static final class Print {
        final String name; int sink; final int w, h, l; final int[] at; final List<BlockState> kinds;
        private Item[] its;
        /** The item for a kind, worked out once */
        Item it(int k) { if (its == null || its.length != kinds.size()) { its = new Item[kinds.size()]; for (int i = 0; i < its.length; i++) its[i] = item(kinds.get(i)); } return its[k]; }
        Print(String n, int w, int h, int l) { name = n; this.w = w; this.h = h; this.l = l; at = new int[w * h * l]; kinds = new ArrayList<>(List.of(Blocks.AIR.defaultBlockState())); }
        int kind(BlockState s) { if (s.isAir()) return 0; int i = kinds.indexOf(s); if (i < 0) { i = kinds.size(); kinds.add(s); } return i; }
        BlockState get(int x, int y, int z) { return x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= l ? kinds.get(0) : kinds.get(at[(y * l + z) * w + x]); }
        void set(int x, int y, int z, int k) { at[(y * l + z) * w + x] = k; }
    }
    static final int MOST = 4_000_000;
    static Path folder() { return Minecraft.getInstance().gameDirectory.toPath().resolve("schematics"); }
    static List<Path> files() { List<Path> l = new ArrayList<>(); if (Files.isDirectory(folder())) try (var s = Files.walk(folder(), 3)) { s.filter(f -> f.toString().toLowerCase(Locale.ROOT).matches(".*\\.(litematic|schem|nbt)")).sorted().limit(500).forEach(l::add); } catch (IOException | UncheckedIOException e) { /* nothing to show */ } return l; }

    // ---------------------------------------------------------------- reading blueprints

    static String problem = "";
    static Print read(Path f) { return read(f, null); }
    static Print read(Path f, String as) {
        problem = ""; unknown.clear(); source = f;
        try {
            if (Files.size(f) > 30_000_000) throw new IOException("the file is too big");
            CompoundTag t = Nbt.read(f);
            String n = f.getFileName().toString(), low = n.toLowerCase(Locale.ROOT); n = n.substring(0, n.lastIndexOf('.')); if (as != null) n = as;
            return low.endsWith(".litematic") ? litematic(t, n) : low.endsWith(".nbt") ? structure(t, n) : sponge(t.contains("Schematic", 10) ? t.getCompound("Schematic") : t, n);
        } catch (IOException | RuntimeException e) { problem = "I can't read this file: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); return null; }
    }
    private static HolderGetter<Block> blocks() { return BuiltInRegistries.BLOCK.asLookup(); }
    private static void size(long w, long h, long l) { if (w < 1 || h < 1 || l < 1 || w > 100_000 || h > 100_000 || l > 100_000 || w * h * l > MOST) throw new IllegalArgumentException("it's too big, " + w + " x " + h + " x " + l); }
    private static void known(ListTag pal) { for (int i = 0; i < pal.size(); i++) { String id = pal.getCompound(i).getString("Name"); var r = net.minecraft.resources.ResourceLocation.tryParse(id); if (r == null || !BuiltInRegistries.BLOCK.containsKey(r)) unknown.add(id); } }
    private static Print litematic(CompoundTag t, String name) {
        CompoundTag regions = t.getCompound("Regions"); long[] lo = {1L << 40, 1L << 40, 1L << 40}, hi = {-(1L << 40), -(1L << 40), -(1L << 40)}; String[] ax = {"x", "y", "z"};
        if (regions.isEmpty()) throw new IllegalArgumentException("there's nothing in it");
        for (String r : regions.getAllKeys()) for (int i = 0; i < 3; i++) { long p = regions.getCompound(r).getCompound("Position").getInt(ax[i]), s = regions.getCompound(r).getCompound("Size").getInt(ax[i]); if (s == 0 || Math.abs(s) > 100_000) throw broken("a part of size " + s); lo[i] = Math.min(lo[i], s < 0 ? p + s + 1 : p); hi[i] = Math.max(hi[i], s < 0 ? p : p + s - 1); }
        size(hi[0] - lo[0] + 1, hi[1] - lo[1] + 1, hi[2] - lo[2] + 1); Print b = new Print(name, (int) (hi[0] - lo[0] + 1), (int) (hi[1] - lo[1] + 1), (int) (hi[2] - lo[2] + 1));
        for (String r : regions.getAllKeys()) {
            CompoundTag g = regions.getCompound(r); int[] s = new int[3], o = new int[3]; for (int i = 0; i < 3; i++) { int p = g.getCompound("Position").getInt(ax[i]), z = g.getCompound("Size").getInt(ax[i]); s[i] = Math.abs(z); o[i] = (int) ((z < 0 ? (long) p + z + 1 : p) - lo[i]); }
            ListTag pal = g.getList("BlockStatePalette", 10); known(pal); int[] k = new int[pal.size()]; for (int i = 0; i < k.length; i++) k[i] = b.kind(NbtUtils.readBlockState(blocks(), pal.getCompound(i)));
            if (k.length == 0) throw broken("no list of blocks");
            long[] d = g.getLongArray("BlockStates"); int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(k.length - 1)); long mask = (1L << bits) - 1, at = 0, full = (long) s[0] * s[1] * s[2]; if (d.length < (full * bits + 63) / 64) throw broken("it stops halfway");
            for (int y = 0; y < s[1]; y++) for (int z = 0; z < s[2]; z++) for (int x = 0; x < s[0]; x++, at += bits) {
                int i = (int) (at >> 6), off = (int) (at & 63); long v = d[i] >>> off; if (off + bits > 64) v |= d[i + 1] << 64 - off; int id = (int) (v & mask); if (id >= k.length) throw broken("a block that isn't in its own list"); if (k[id] != 0) b.set(x + o[0], y + o[1], z + o[2], k[id]);
            }
        }
        return b;
    }
    private static Print sponge(CompoundTag t, String name) {
        int w = t.getShort("Width") & 0xFFFF, h = t.getShort("Height") & 0xFFFF, l = t.getShort("Length") & 0xFFFF; size(w, h, l); Print b = new Print(name, w, h, l);
        CompoundTag c = t.contains("Blocks", 10) ? t.getCompound("Blocks") : t, pal = c.getCompound("Palette"); byte[] d = c.contains("Data", 7) ? c.getByteArray("Data") : c.getByteArray("BlockData");
        Map<Integer, Integer> k = new HashMap<>(); for (String s : pal.getAllKeys()) { int id = 0; try { id = b.kind(net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState()); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { unknown.add(s.replaceAll("\\[.*", "")); } k.put(pal.getInt(s), id); }
        if (t.contains("Version") && (t.getInt("Version") < 1 || t.getInt("Version") > 3)) throw broken("version " + t.getInt("Version") + " is one I don't know"); if (k.isEmpty()) throw broken("no list of blocks");
        int i = 0; for (int n = 0; n < b.at.length; n++) {
            int v = 0, sh = 0; while (true) { if (i >= d.length) throw broken("it stops halfway"); byte q = d[i++]; if (sh == 28 && (q & 0xF8) != 0) throw broken("a number that makes no sense"); v |= (q & 127) << sh; if (q >= 0) break; sh += 7; }
            Integer id = k.get(v); if (id == null) throw broken("a block that isn't in its own list"); b.at[n] = id;
        }
        if (i != d.length) throw broken("there's more in it than fits its size");
        return b;
    }
    private static IllegalArgumentException broken(String what) { return new IllegalArgumentException("it's damaged, " + what); }
    private static Print structure(CompoundTag t, String name) {
        ListTag s = t.getList("size", 3); size(s.getInt(0), s.getInt(1), s.getInt(2)); Print b = new Print(name, s.getInt(0), s.getInt(1), s.getInt(2)); b.sink = Math.max(0, Math.min(b.h - 1, t.getInt("sink")));
        ListTag pal = t.contains("palettes", 9) ? t.getList("palettes", 9).getList(0) : t.getList("palette", 10); known(pal); int[] k = new int[pal.size()]; for (int i = 0; i < k.length; i++) k[i] = b.kind(NbtUtils.readBlockState(blocks(), pal.getCompound(i)));
        BitSet had = new BitSet(b.at.length);
        for (Tag x : t.getList("blocks", 10)) {
            CompoundTag c = (CompoundTag) x; ListTag p = c.getList("pos", 3); int px = p.getInt(0), py = p.getInt(1), pz = p.getInt(2), st = c.getInt("state");
            if (p.size() != 3 || px < 0 || py < 0 || pz < 0 || px >= b.w || py >= b.h || pz >= b.l) throw broken("a block outside of its own size"); if (st < 0 || st >= k.length) throw broken("a block that isn't in its own list");
            int n = (py * b.l + pz) * b.w + px; if (had.get(n)) throw broken("two blocks in the same place"); had.set(n); b.at[n] = k[st];
        }
        return b;
    }
    /** Blocks in the file this pack doesn't have */
    static final Set<String> unknown = new TreeSet<>();

    /** What it takes to place this, or null for things that come by themselves, such as the upper half of a door. */
    static Item item(BlockState s) {
        if (s.isAir() || s.is(Blocks.STRUCTURE_VOID) || s.getBlock() instanceof LiquidBlock || s.is(Blocks.PISTON_HEAD) || s.is(Blocks.MOVING_PISTON) || s.is(Blocks.FIRE) || s.is(Blocks.NETHER_PORTAL)) return null;
        if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER || s.hasProperty(BlockStateProperties.BED_PART) && s.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) return null;
        Item i = s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND) || s.is(Blocks.GRASS_BLOCK) ? Items.DIRT : s.getBlock().asItem(); return i == Items.AIR ? null : i;
    }
    private static int count(BlockState s) { return s.hasProperty(BlockStateProperties.SLAB_TYPE) && s.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1; }
    static Map<Item, Integer> needs(Print b) { Map<Item, Integer> m = new LinkedHashMap<>(); for (int k : b.at) if (k != 0) { BlockState s = b.kinds.get(k); Item i = b.it(k); if (i != null) m.merge(i, count(s), Integer::sum); } return m; }

    /** What it carries for the building is not rubbish */
    static Set<Item> items() { if (print == null) return Set.of(); if (itemsOf != print) { items = Set.copyOf(needs(print).keySet()); itemsOf = print; } return items; }
    private static Set<Item> items = Set.of(); private static Print itemsOf;

    // ---------------------------------------------------------------- the job

    static Print print; static Home.Spot site; private static boolean asked, clearing, sent; private static long askedAt; private static int rounds, idle, dry, last, checkAt, loads, started; static int left = -1, total; private static List<Kit.Entry> load, shopped; private static final Set<Item> cantGet = new HashSet<>(); private static boolean loose;
    /** The file the last blueprint came from, and the build it's working on, so a restart doesn't lose it */
    private static Path source, from;
    private static Path file() { return Report.folder().resolve("building.txt"); }
    static void keep() {
        if (print == null || site == null || from == null) return; String s = String.join("\n", "1", Fighter.HOME_ON.get(), site.dim(), site.pos().getX() + " " + site.pos().getY() + " " + site.pos().getZ(), clearing ? "clear" : "", from.toString(), print.w + " " + print.h + " " + print.l + " " + Arrays.hashCode(print.at));
        try { Files.createDirectories(file().getParent()); Path t = file().resolveSibling("building.new"); Files.writeString(t, s); Files.move(t, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { RunLog.add("Couldn't note down the build: " + e.getMessage()); }
    }
    static String noted() { try { return Files.exists(file()) ? Path.of(Files.readAllLines(file()).get(5)).getFileName().toString().replaceFirst("\\.[a-z]+$", "") : ""; } catch (IOException | RuntimeException e) { return ""; } }
    static void forget() { try { Files.deleteIfExists(file()); } catch (IOException e) { /* it's only a note */ } }
    /** The build from before a restart, if there is one on this server. Null when it's ready to go on, otherwise why not, "" when there's none. */
    static String recall() {
        List<String> l; try { if (!Files.exists(file())) return ""; l = Files.readAllLines(file()); } catch (IOException e) { return ""; }
        try {
            if (l.size() < 6 || !l.get(0).equals("1") || !l.get(1).equals(Fighter.HOME_ON.get())) return ""; String[] a = l.get(3).split(" "); Path f = Path.of(l.get(5)); if (!Files.exists(f)) return "I was building " + f.getFileName() + ", but that file is gone.";
            Print b = read(f); if (b == null) return "I was building " + f.getFileName() + ", but I can't read it any more: " + problem;
            if (l.size() > 6 && !l.get(6).equals(b.w + " " + b.h + " " + b.l + " " + Arrays.hashCode(b.at))) return "I was building " + f.getFileName() + ", but that file has changed since. Start it again if you want the new one.";
            fresh(b, new Home.Spot(l.get(2), new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])))); clearing = l.get(4).equals("clear"); return null;
        } catch (RuntimeException e) { forget(); return ""; }
    }
    private static void fresh(Print b, Home.Spot s) {
        collected = told2 = false; sum = ""; kinds = lacks = 0; settled.clear(); never.clear(); hole = null; holeFor = 0; filled.clear(); turns.clear(); tested.clear(); easy.clear(); lean = false; tired = 0; least = 1 << 30; paceAt = 0;
        print = b; from = source; site = s; asked = clearing = sent = loose = false; left = -1; total = rounds = 0; dry = idle = loads = 0; last = low = 1 << 30; since = 0; packed = false; bad.clear(); cantGet.clear(); load = null;
        for (int k : b.at) if (k != 0 && b.it(k) != null) total++;
    }
    /** Whether this place belongs to the blueprint */
    static boolean covers(BlockPos b) { if (site == null || print == null) return false; int x = b.getX() - site.pos().getX(), y = b.getY() - site.pos().getY(), z = b.getZ() - site.pos().getZ(); return x >= 0 && y >= 0 && z >= 0 && x < print.w && y < print.h && z < print.l; }
    static boolean active() { return Shift.build && print != null; }
    /** Checks a place. Null when it's fine, or what stands in the way. */
    static String way(LocalPlayer p, Print b, BlockPos o) {
        for (int x = 0; x < b.w + 15; x += 16) for (int z = 0; z < b.l + 15; z += 16) if (!p.level().hasChunk(o.getX() + Math.min(x, b.w - 1) >> 4, o.getZ() + Math.min(z, b.l - 1) >> 4)) return "far"; // what isn't loaded looks empty
        int solid = 0, stuff = 0, built = 0; BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = 0; y < b.h; y++) for (int z = 0; z < b.l; z++) for (int x = 0; x < b.w; x++) { m.set(o.getX() + x, o.getY() + y, o.getZ() + z); BlockState s = p.level().getBlockState(m); if (s.canBeReplaced() || s.getBlock() == b.get(x, y, z).getBlock() || b.get(x, y, z).is(Blocks.STRUCTURE_VOID)) continue; if (y >= b.sink) solid++; if (s.hasBlockEntity()) stuff++; else if (Inside.made(s) && Base.inside(p.level(), m)) built++; }
        return stuff > 0 ? "machines" : solid > 12 || built > 0 ? "" + solid : null;
    }
    /** Starts here: the corner is where the player stands, and it goes to the south-east. */
    static String start(LocalPlayer p, Print b) {
        if (!Home.set() || Home.chests().isEmpty()) return "Set your home and add a chest on the Work page first.";
        if (b == null) return "Pick a blueprint first.";
        if (BaritoneLink.guessing()) return "Building needs the \"api\" version of Baritone.";
        fresh(b, new Home.Spot(Home.Spot.of(p).dim(), p.blockPosition().below(b.sink)));
        String no = way(p, b, site.pos());
        showing = false; if (no != null) { if (no.equals("far")) return "Part of that spot is too far away to see. Stand closer to its middle, or raise the render distance."; if (no.equals("machines")) return "There are chests or machines in that spot. Pick another one."; ask(p, no); return null; }
        String by = manual(b); if (!by.isEmpty()) Fighter.say("This blueprint has " + by + " in it. I don't place that, so it's for you at the end."); Shift.startBuild(); return null;
    }
    private static void ask(LocalPlayer p, String n) {
        asked = true; askedAt = System.currentTimeMillis();
        Component yes = Component.literal("[Clear it]").withStyle(s -> s.withColor(0x7BE0A0).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vanta clear yes"))), no = Component.literal("[Find another spot]").withStyle(s -> s.withColor(0xB58CFF).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vanta clear no")));
        p.displayClientMessage(Component.literal("[Vanta] There are " + n + " blocks in the way here." + (unknown.isEmpty() ? "" : " This blueprint also has " + unknown.size() + " kinds of block that aren't in this pack, and those spots stay empty.") + " Should I clear them? ").append(yes).append(" ").append(no).append(" I'll look for another spot in a minute if you don't answer."), false);
    }
    static void cancelAsk() { asked = false; }
    static void answer(LocalPlayer p, boolean yes) { if (asked && !site.here(p)) asked = false; if (!asked) { Fighter.say("I'm not asking anything right now."); return; } asked = false; if (yes) { clearing = true; Shift.startBuild(); } else elsewhere(p); }
    /** Every tick, also before it has begun. */
    static void tick(LocalPlayer p) { if (asked && !site.here(p)) asked = false; if (asked && System.currentTimeMillis() - askedAt > 60_000) { asked = false; Fighter.say("No answer, so I'm looking for a better spot."); elsewhere(p); } }
    /** Finds a place for it by itself, as close by as it can. Null when it has begun, otherwise why not. */
    static String near(LocalPlayer p, Print b) {
        if (!Home.set() || Home.chests().isEmpty()) return "Set your home and add a chest on the Work page first."; if (BaritoneLink.guessing()) return "Building needs the \"api\" version of Baritone.";
        fresh(b, Home.Spot.of(p)); showing = false; elsewhere(p); return null;
    }
    /** The flattest, closest place around that's big enough. */
    private static void elsewhere(LocalPlayer p) {
        Print b = print; if (b == null) return; int checks = 0, most = 6_000_000 / Math.max(1, b.at.length) + 3; BlockPos c = p.blockPosition(), best = null; double top = 1e9;
        for (int r = 0; r <= 160; r += 8) { for (int x = -r; x <= r; x += 8) for (int z = -r; z <= r; z += 8) { if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
            int lo = 1 << 30, hi = -(1 << 30); boolean ok = true; int step = Math.max(2, Math.max(b.w, b.l) / 12);
            for (int i = 0; i < b.w + step && ok; i += step) for (int j = 0; j < b.l + step; j += step) { int a = c.getX() + x + Math.min(i, b.w - 1), d = c.getZ() + z + Math.min(j, b.l - 1); if (!p.level().hasChunk(a >> 4, d >> 4)) { ok = false; break; } int h = Loops.ground(p.level(), a, d); lo = Math.min(lo, h); hi = Math.max(hi, h); if (hi - lo > 3 || !p.level().getFluidState(new BlockPos(a, h - 1, d)).isEmpty()) { ok = false; break; } }
            if (!ok) continue; double v = (hi - lo) * 30 + r + Math.abs(hi - c.getY()) * 8; BlockPos o = new BlockPos(c.getX() + x, hi - b.sink, c.getZ() + z); if (v < top && ++checks <= most && way(p, b, o) == null) { top = v; best = o; } }
            if (best != null && r > 40) break; }
        if (best == null) { Fighter.say("I found no flat spot of " + b.w + " x " + b.l + " around here. Go somewhere flatter and start again."); return; }
        site = new Home.Spot(p.level().dimension().location().toString(), best); Waypoints.save("Vanta build", site, 0x4AE0C0); Fighter.say("Building at " + site.nice() + " instead."); Shift.startBuild();
    }

    /** Of those still open: nobody can place them like that, and they only have to be turned */
    private static int barred, turned; private static final Set<BlockPos> never = new HashSet<>();
    /** What's still to place: how many blocks, and the items for the lowest unfinished layers first. */
    private static Map<Item, Integer> missing(LocalPlayer p, int most) {
        Map<Item, Integer> m = new LinkedHashMap<>(); int n = 0; barred = turned = 0; boolean near = site.near(p, 200); BlockPos o = site.pos(); BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(); int slots = 0;
        for (int y = 0; y < print.h; y++) for (int z = 0; z < print.l; z++) for (int x = 0; x < print.w; x++) {
            int kd = print.at[(y * print.l + z) * print.w + x]; if (kd == 0) continue; BlockState s = print.kinds.get(kd); Item i = print.it(kd); if (i == null) continue; q.set(o.getX() + x, o.getY() + y, o.getZ() + z);
            if (near && p.level().isLoaded(q)) done(p, q, x, y, z, s); if (there.get((y * print.l + z) * print.w + x)) continue;
            n++; if (never.contains(q)) barred++; if (near && crooked(p.level().getBlockState(q), s)) { turned++; if (off(p.level().getBlockState(q), s, true) == 0 && !s.hasProperty(BlockStateProperties.SLAB_TYPE) || Craft.stock(i) == 0) continue; } if (cantGet.contains(i)) continue; int have = m.getOrDefault(i, 0), max = new ItemStack(i).getMaxStackSize(); int c = count(s), more = (have + c + max - 1) / max - (have + max - 1) / max; if (slots + more > most) continue; slots += more; m.merge(i, c, Integer::sum);
        }
        left = n; return m;
    }
    /** Every sort of block in it: how many are still to place. Counted again every other second. */
    private static Map<Item, Integer> open = Map.of(); private static long openAt; private static Print openOf;
    static Map<Item, Integer> open() {
        if (print == null) return Map.of(); long t = System.currentTimeMillis(); if (openOf == print && t - openAt < 2000) return open; openAt = t; openOf = print; Map<Item, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < print.at.length; i++) { int k = print.at[i]; if (k == 0) continue; Item x = print.it(k); if (x != null) m.merge(x, there.get(i) ? 0 : count(print.kinds.get(k)), Integer::sum); } return open = m;
    }
    private static long paceAt; private static int paceLeft;
    /** Seconds for the rest, going by what it really placed so far, waits and trips included. -1 when nothing has been placed yet. */
    static double eta() { if (left < 0 || !Shift.build) return -1; long t = System.currentTimeMillis(); if (paceAt == 0) { paceAt = t; paceLeft = left; } int did = paceLeft - left; return did < 20 || t - paceAt < 60_000 ? -1 : left * ((t - paceAt) / 1000.0) / did; }
    static boolean without(Item i) { return cantGet.contains(i); }
    /** One line about one of them: what's there and what still has to come from where */
    static String about(LocalPlayer p, Item i) {
        int left = open().getOrDefault(i, 0), have = Craft.stock(i) + Craft.bag(p, i); if (left == 0) return Craft.name(i) + ": all placed."; if (have >= left) return Craft.name(i) + ": " + left + " to place, all of them are there."; if (!Craft.ready()) return "Still reading the recipes.";
        var pl = Craft.preview(p, i, left - have); return Craft.name(i) + ": " + (left - have) + " more. " + (pl.lack.isEmpty() ? "It can make them from what's in the chests." : "For that it still has to get " + Craft.lacking(pl) + ".");
    }
    private static final BitSet there = new BitSet();
    private static void done(LocalPlayer p, BlockPos q, int x, int y, int z, BlockState s) { Block b = p.level().getBlockState(q).getBlock(); boolean ok = b == s.getBlock() && !(count(s) == 2 && count(p.level().getBlockState(q)) == 1) || item(s) == Items.DIRT && (b == Blocks.DIRT || b == Blocks.GRASS_BLOCK); if (ok && crooked(p.level().getBlockState(q), s) && !settled.contains(q)) ok = false; there.set((y * print.l + z) * print.w + x, ok); }
    /** What makes a machine work: which way it faces, how long it waits. Everything else follows from its neighbours or from power. */
    private static final Set<String> FIRM = Set.of("facing", "axis", "half", "face", "rotation", "delay", "mode", "note"), CLICKS = Set.of("delay", "mode", "note");
    /** Turned as well as it goes: it tried several times, and these are named at the end */
    private static final Set<BlockPos> settled = new HashSet<>(); private static final Map<BlockPos, Integer> turns = new HashMap<>();
    static boolean crooked(BlockState a, BlockState b) { return a.getBlock() == b.getBlock() && (off(a, b, false) > 0 || b.hasProperty(BlockStateProperties.SLAB_TYPE) && b.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE && a.getValue(BlockStateProperties.SLAB_TYPE) != b.getValue(BlockStateProperties.SLAB_TYPE)); }
    private static int off(BlockState a, BlockState b, boolean hard) { int n = 0; for (Property<?> r : b.getProperties()) if (FIRM.contains(r.getName()) && (!hard || !CLICKS.contains(r.getName())) && a.hasProperty(r) && !a.getValue(r).equals(b.getValue(r))) n++; return n; }
    /** What's in the blueprint that it doesn't do itself */
    static String manual(Print b) { if (b == null) return ""; int w = 0, l = 0; for (int k : b.at) if (k != 0) { BlockState s = b.kinds.get(k); if (s.getBlock() instanceof LiquidBlock && s.getFluidState().isSource()) { if (s.is(Blocks.LAVA)) l++; else w++; } } return w + l == 0 ? "" : (w > 0 ? w + " water" : "") + (w > 0 && l > 0 ? " and " : "") + (l > 0 ? l + " lava" : ""); }
    private static String finished() { String m = manual(print); int c = settled.size(); return "Finished building " + print.name + "." + (c > 0 ? " " + c + (c == 1 ? " block faces" : " blocks face") + " the wrong way and I couldn't turn " + (c == 1 ? "it" : "them") + ", such as the " + print.get(settled.iterator().next().getX() - site.pos().getX(), settled.iterator().next().getY() - site.pos().getY(), settled.iterator().next().getZ() - site.pos().getZ()).getBlock().getName().getString() + " at " + settled.iterator().next().toShortString() + "." : "") + (never.isEmpty() ? "" : " I can't place " + never.size() + " of them the way they should be: " + String.join(", ", never.stream().limit(5).map(b -> print.get(b.getX() - site.pos().getX(), b.getY() - site.pos().getY(), b.getZ() - site.pos().getZ()).getBlock().getName().getString() + " at " + b.toShortString()).toList()) + ".") + (m.isEmpty() ? "" : " Still for you: " + m + ". Check it before you switch it on."); }
    static boolean pending(Item i) { return print != null && left != 0 && items().contains(i); }
    static Home.Spot spot;
    /** Where to come back to: next to the building, on the ground, not inside it. */
    static Home.Spot beside(LocalPlayer p) {
        BlockPos o = site.pos();
        for (int[] d : new int[][]{{-2, -2}, {print.w + 1, -2}, {-2, print.l + 1}, {print.w + 1, print.l + 1}, {-4, print.l / 2}, {print.w + 3, print.l / 2}}) { int x = o.getX() + d[0], z = o.getZ() + d[1]; if (!p.level().hasChunk(x >> 4, z >> 4)) continue; int y = p.level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z); if (Math.abs(y - o.getY() - print.sink) <= 3 && p.level().getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) return spot = new Home.Spot(site.dim(), new BlockPos(x, y, z)); }
        return spot = new Home.Spot(site.dim(), o.offset(-2, print.sink, -2));
    }
    /** Can't go on right now: does its ordinary mining for a while instead of standing around, then tries again with everything open. */
    static long until; static long PAUSE = 30 * 60_000; private static long told; private static boolean wrapping; private static int tired, least = 1 << 30;
    static void later(LocalPlayer p, String why) {
        long now = System.currentTimeMillis(); boolean dig = !Fighter.MINE.get().isEmpty(); tired = left >= 0 && left < least ? 0 : Math.min(3, tired + 1); if (left >= 0) least = Math.min(least, left); long PAUSE = Build.PAUSE << Math.max(0, tired - 1); String s = why + " I'll try again in " + Math.max(1, (dig ? PAUSE : PAUSE / 3) / 60_000) + " minutes" + (dig ? " and mine until then." : ".");
        if (now - told > 3 * 3_600_000L) { told = now; RunLog.discord(s); } Report.auto("the build can't go on"); keep(); Home.Spot at = site; Print b = print; Path f = from;
        Routine.quietly(() -> Shift.stop("Waiting with the build.")); print = b; site = at; from = f; until = now + (dig ? PAUSE : PAUSE / 3); wrapping = false; Fighter.say(s); if (dig) { Routine.quietly(Shift::start); keep(); }
    }
    static void waiting(LocalPlayer p) {
        if (until == 0 || System.currentTimeMillis() < until || !p.isAlive() || print == null || site == null) return;
        if (Shift.on) { if (!wrapping && Shift.kind().equals("mine")) { wrapping = true; Routine.quietly(() -> Shift.wrapUp("Time for the next thing.")); } return; }
        if (Shift.busy()) return; until = 0; wrapping = collected = false; cantGet.clear(); bad.clear(); dry = loads = 0; last = 1 << 30; Craft.again(); Fighter.say("Trying the build again."); Routine.quietly(Shift::startBuild);
    }
    private static final Set<Item> tested = new HashSet<>(), easy = new HashSet<>(); private static boolean lean;
    static void begin() { there.clear(); }

    /** First everything it needs, then the building. What's counted is what's in the chests and the bag, against the whole plan. */
    private static boolean collected; static int kinds, lacks;
    private static String list(Map<Item, Integer> m) { return String.join(", ", m.entrySet().stream().limit(6).map(e -> e.getValue() + " " + Craft.name(e.getKey())).toList()) + (m.size() > 6 ? " and " + (m.size() - 6) + " more kinds" : ""); }
    private static Map<Item, Integer> lacking(LocalPlayer p, Map<Item, Integer> m) { Map<Item, Integer> l = new LinkedHashMap<>(); m.forEach((i, n) -> { int have = Craft.stock(i) + Craft.bag(p, i); if (have < n) l.put(i, n - have); }); return l; }
    static String collecting() { return collected || !Fighter.BUILD_FIRST.get() || print == null || kinds == 0 ? "" : "Collecting for " + print.name + ": " + (kinds - lacks) + " of " + kinds + " kinds are there"; }
    /** One last look at every block of the plan */
    private static String checked(LocalPlayer p) { there.clear(); Set<Item> no = Set.copyOf(cantGet); cantGet.clear(); Map<Item, Integer> m = missing(p, 100_000); cantGet.addAll(no); return m.isEmpty() ? " I checked all " + total + " blocks against the plan and they're all there." : " Still missing: " + list(m) + "."; }

    /** At home: packs the next load. Null while busy, "go" when it can leave, otherwise why it's finished. */
    static String home(LocalPlayer p) {
        if (load != null) { load = null; packed = true; } // packed by the kit code meanwhile
        if (packed) return "go"; // it may still be healing or getting dressed
        if (!Craft.ready()) return null;
        Pots.shopping = null; Map<Item, Integer> m = missing(p, 22);
        if (left == 0) never.clear(); if (left == 0 || loads > 0 && left >= last && barred == left) { forget(); return finished() + (left == 0 ? sum : ""); }
        if (!back) { /* still the same visit: this runs once a tick */ } else if (loads > 0 && left >= last) { if (++dry >= 3) return "later:I'm stuck on the last " + left + " blocks of " + print.name + ". " + (cantGet.isEmpty() ? "" : "I couldn't get " + names(cantGet) + "."); loose = true; } else dry = 0; last = left; back = false;
        // whatever isn't in the chests gets made or fetched first, all of it on one round
        if (!Craft.ready()) return null;
        boolean first = Fighter.BUILD_FIRST.get() && !collected; if (first) { Map<Item, Integer> whole = missing(p, 100_000), l = lacking(p, whole); int was = lacks; kinds = whole.size() + cantGet.size(); lacks = l.size();
            if (l.isEmpty() || rounds >= 200) { collected = true; first = false; rounds = 0; lean = false; tested.clear(); easy.clear(); String s = cantGet.isEmpty() ? "I have everything for " + print.name + ": " + whole.values().stream().mapToInt(i -> i).sum() + " blocks of " + whole.size() + " kinds. Now I'm building." : "I have everything for " + print.name + " except " + names(cantGet) + ". I'm building the rest."; if (loads == 0 || was > 0) Fighter.say(s); }
            else { if (!told2) { told2 = true; Fighter.say("First I'm collecting everything for " + print.name + ". Still missing: " + list(l) + "."); } m = whole; } }
        int there = 0; Map<Item, Integer> all = missing(p, 10_000), ready = new LinkedHashMap<>(); int slots = 0; for (var e : all.entrySet()) { int have = Math.min(e.getValue(), Craft.stock(e.getKey()) + Craft.bag(p, e.getKey())), max = new ItemStack(e.getKey()).getMaxStackSize(); if (have <= 0) continue; if (slots >= 22) break; have = Math.min(have, (22 - slots) * max); slots += (have + max - 1) / max; ready.put(e.getKey(), have); there += have; }
        boolean short_ = false; for (var e : m.entrySet()) short_ |= Craft.stock(e.getKey()) + Craft.bag(p, e.getKey()) < e.getValue();
        if (short_ && !first && dry == 0 && (there >= 32 || there >= left)) { m = ready; tested.clear(); easy.clear(); lean = false; } // something to do already: the rest can come later
        else if (short_ && !lean) { // what it can make from the chests comes before anything it has to go out for. One sort a tick, it's a lot of sums
            for (var e : m.entrySet()) { int have = Craft.stock(e.getKey()) + Craft.bag(p, e.getKey()); if (have >= e.getValue() || !tested.add(e.getKey())) continue; if (Craft.preview(p, e.getKey(), e.getValue() - have).lack.isEmpty()) easy.add(e.getKey()); return null; }
            lean = true; if (!easy.isEmpty()) { for (var e : m.entrySet()) if (easy.contains(e.getKey())) { int have = Craft.stock(e.getKey()) + Craft.bag(p, e.getKey()); if (have < e.getValue()) Craft.also(e.getKey(), e.getValue() - have, "making things for " + print.name); } tested.clear(); easy.clear(); if (++rounds < (first ? 200 : 40)) { Shift.startCraft(); return null; } }
        }
        int asks = 0; for (var e : m.entrySet()) { int have = Craft.stock(e.getKey()) + Craft.bag(p, e.getKey()); if (have < e.getValue()) { Craft.also(e.getKey(), e.getValue() - have, "making things for " + print.name); asks++; } }
        if (asks > 0 && ++rounds < (first ? 200 : 40)) { Shift.startCraft(); return null; } if (first) { rounds = 200; return null; }
        lean = false; tested.clear(); easy.clear(); Craft.orders.removeIf(o -> o.quiet); rounds = 0;
        if (m.isEmpty() && turned == 0) return "later:I can't get " + names(cantGet) + ", which is all that's left of " + print.name + ".";
        load = new ArrayList<>(); // something to climb with
        for (Item c : List.of(Items.DIRT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.NETHERRACK)) if (Craft.stock(c) + Craft.bag(p, c) >= m.getOrDefault(c, 0) + 24) { m.merge(c, 24, Integer::sum); break; }
        m.forEach((i, n) -> load.add(new Kit.Entry(BuiltInRegistries.ITEM.getKey(i).toString(), n))); Pots.shopping = shopped = load; bad.clear(); loads++; Storage.begin(); return null;
    }
    static void cant(Item i) { cantGet.add(i); RunLog.add("Leaving out " + Craft.name(i) + ": " + Craft.result); }
    private static String names(Collection<Item> l) { return String.join(", ", l.stream().limit(5).map(Craft::name).toList()); }
    private static boolean packed, back, told2; private static String sum = ""; private static int low, since;
    /** At the site. Null while building, otherwise it's time to go home. */
    static String work(LocalPlayer p) {
        Shift.note = "building " + print.name + (left >= 0 && total > 0 ? ", " + (100 - 100 * left / Math.max(1, total)) + "%" : "");
        packed = false; back = true; if (!site.here(p)) { leave(); return "I'm not where the building goes"; }
        if (left >= 0 && left < low) { low = left; since = 0; } else if (++since > 6000) { since = 0; BaritoneLink.command("cancel"); leave(); return "the blocks don't stay here"; }
        if (hands) { Boolean r = hand(p); if (r == null) return null; hands = false; sent = false; if (!r) { missing(p, 0); return "I need more blocks"; } rest = 0; return null; }
        if (rest > 0) { rest--; return null; }
        if (!sent) { sent = true; idle = 0; if (!go(p)) return "Baritone didn't take the blueprint."; return null; }
        if (++checkAt % (print.at.length > 200_000 ? 600 : 100) == 0) missing(p, 0);
        if (BaritoneLink.working()) { idle = 0; return null; }
        if (++idle < 25) return null;
        missing(p, 0); if (left == 0) { sum = checked(p); missing(p, 0); if (left == 0) { sent = false; return "It's finished"; } }
        BaritoneLink.command("cancel"); hands = true; placed = 0; cell = null; queue.clear(); return null;
    }

    // ---------------------------------------------------------------- placing by hand: what has to face the right way, and what Baritone couldn't do

    static boolean DEBUG;
    private static final List<BlockPos> queue = new ArrayList<>();
    private static boolean hands, walking; private static int rest, placed, handFor, aim; private static BlockPos cell; private static BlockHitResult hit; private static float yaw, pitch; private static final Map<BlockPos, Integer> bad = new HashMap<>();
    /** Full, plain blocks that look the same however they're placed. */
    private static boolean plain(BlockState s) { return s == s.getBlock().defaultBlockState() && !s.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && !s.hasProperty(BlockStateProperties.FACING) && !s.hasProperty(BlockStateProperties.SLAB_TYPE) && !s.hasProperty(BlockStateProperties.ATTACH_FACE) && !s.hasProperty(BlockStateProperties.AXIS) && s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO); }
    private static boolean hollow(LocalPlayer p, BlockPos m) {
        BlockPos g = m.below().immutable(), o = site.pos(); int x = g.getX() - o.getX(), y = g.getY() - o.getY(), z = g.getZ() - o.getZ(); if (hole != null || filled.contains(g) || y >= 0 && !print.get(x, y, z).is(Blocks.STRUCTURE_VOID)) return false;
        if (!p.level().getBlockState(g).canBeReplaced() || p.level().getBlockState(g.below()).getCollisionShape(p.level(), g.below()).isEmpty()) return false; hole = g; return true;
    }
    private static BlockPos hole; private static int holeFor; private static final Set<BlockPos> filled = new HashSet<>();
    /** Ground that got dug away while walking around, under something that has to stand on it: a block goes back in. */
    private static Boolean fill(LocalPlayer p) {
        if (++holeFor > 300 || !p.level().getBlockState(hole).canBeReplaced()) { filled.add(hole); never.remove(hole.above()); RunLog.add("Filled the ground at " + hole.toShortString()); hole = null; holeFor = 0; BaritoneLink.command("cancel"); placed++; return null; }
        int s = -1; for (int k = 0; k < 36 && s < 0; k++) { ItemStack q = p.getInventory().getItem(k); if (q.is(net.minecraft.tags.ItemTags.DIRT) || q.is(net.minecraft.tags.ItemTags.STONE_CRAFTING_MATERIALS) || q.is(Items.NETHERRACK) || q.is(Items.STONE)) s = k; } if (s < 0) { filled.add(hole); hole = null; holeFor = 0; return null; }
        if (p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(hole)) || p.getEyePosition().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(hole)) > 4.2) { if (holeFor % 40 == 1) for (Direction d : Direction.Plane.HORIZONTAL) { BlockPos q = hole.relative(d, 2).above(); if (p.level().getBlockState(q).getCollisionShape(p.level(), q).isEmpty() && p.level().getBlockState(q.above()).getCollisionShape(p.level(), q.above()).isEmpty() && !p.level().getBlockState(q.below()).canBeReplaced()) { BaritoneLink.command("goto " + q.getX() + " " + q.getY() + " " + q.getZ()); break; } } return null; }
        if (BaritoneLink.working()) { BaritoneLink.command("cancel"); return null; } if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); return null; } if (holeFor % Math.max(6, Lag.gap()) != 0) return null;
        if (s >= 9) { Gear.click(p, p.inventoryMenu, s, 8, net.minecraft.world.inventory.ClickType.SWAP); return null; } if (p.getInventory().selected != s) { p.getInventory().selected = s; return null; }
        var at = net.minecraft.world.phys.Vec3.atBottomCenterOf(hole); Fighter.look(p, at); Minecraft.getInstance().gameMode.useItemOn(p, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, hole.below(), false)); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); return null;
    }
    /** Null while at it. True when it placed something, false when there was nothing it could do. */
    private static Boolean hand(LocalPlayer p) {
        Shift.note = "building " + print.name + (left >= 0 && total > 0 ? ", " + (100 - 100 * left / Math.max(1, total)) + "%" : "");
        if (hole != null) return fill(p);
        if (cell == null) {
            BlockPos o = site.pos(); double top = 1e9; BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(); int n = 0;
            if (queue.isEmpty()) { for (int y = 0; y < print.h; y++) for (int z = 0; z < print.l; z++) for (int x = 0; x < print.w; x++) {
                int kd = print.at[(y * print.l + z) * print.w + x]; if (kd == 0) continue; BlockState w = print.kinds.get(kd); Item i = print.it(kd); if (i == null) continue; m.set(o.getX() + x, o.getY() + y, o.getZ() + z); if (!p.level().isLoaded(m)) continue; done(p, m, x, y, z, w); if (there.get((y * print.l + z) * print.w + x)) continue; n++;
                if (!has(p, m, w)) continue; if (!support(p, m, w)) { never.add(m.immutable()); hollow(p, m); } else if (bad.getOrDefault(m, 0) < 3) { never.remove(m); if (queue.size() < 256) queue.add(m.immutable()); }
            } left = n; if (hole != null) { holeFor = 0; return null; } }
            for (var it = queue.iterator(); it.hasNext(); ) { // the closest of those
                BlockPos c = it.next(); int x = c.getX() - o.getX(), y = c.getY() - o.getY(), z = c.getZ() - o.getZ(); BlockState w = print.get(x, y, z); done(p, c, x, y, z, w); int b = bad.getOrDefault(c, 0);
                if (there.get((y * print.l + z) * print.w + x) || b >= 3 || !has(p, c, w) || !support(p, c, w)) { it.remove(); continue; }
                double d = Math.abs(c.getY() - p.getY()) * 4 + b * 400 + Math.sqrt(c.distToCenterSqr(p.position())); if (d < top) { top = d; cell = c; }
            }
            if (cell != null) queue.remove(cell); else if (n == 0 && placed > 0) { return true; } if (cell == null) { if (walking) { BaritoneLink.command("cancel"); walking = false; } return placed > 0; }
            handFor = aim = pressed = 0; clicked = null;
        }
        BlockPos o = site.pos(); int x = cell.getX() - o.getX(), y = cell.getY() - o.getY(), z = cell.getZ() - o.getZ(); BlockState want = print.get(x, y, z); Item i = item(want);
        done(p, cell, x, y, z, want); if (there.get((y * print.l + z) * print.w + x)) { bad.merge(cell, 1, Integer::sum); for (Direction d : Direction.values()) if (never.remove(cell.relative(d))) bad.remove(cell.relative(d)); placed++; left--; cell = null; return null; } // counts only if the server takes it away again
        if (dug > 0) { // what it dug out comes along again
            var it = p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(cell).inflate(3), k -> k.getItem().is(i));
            if (--dug == 0 || Craft.bag(p, i) > had || it.isEmpty() && dug < 140) { dug = 0; BaritoneLink.command("cancel"); return null; }
            if (dug % 40 == 0 && !it.isEmpty()) BaritoneLink.command("goto " + it.get(0).getBlockX() + " " + it.get(0).getBlockY() + " " + it.get(0).getBlockZ()); return null;
        }
        if (++handFor > (walking ? 400 : 60) || turning == null && !has(p, cell, want)) { failed(p, walking ? "couldn't get there" : "the server didn't take it"); if (walking) BaritoneLink.command("cancel"); walking = false; return null; }
        if (!stands(p.getX(), p.getY(), p.getZ(), cell, 4.3) || p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(cell)) ) { if (!walking || handFor % 60 == 59 && !BaritoneLink.working()) { near(cell, want, walking); walking = true; } if (DEBUG && handFor % 20 == 5) System.out.println("[AUTOTEST] hand " + handFor + " " + cell.toShortString() + " from " + p.position() + " working " + BaritoneLink.working() + " " + BaritoneLink.goal()); aim = 0; return null; }
        if (walking) { walking = false; handFor = 0; BaritoneLink.command("cancel"); return null; }
        if (turning != null) { // out with it, and once more
            if (!turning.equals(cell) || p.level().getBlockState(cell).canBeReplaced() || ++digFor > 200) { if (turning.equals(cell)) { turns.merge(cell, 1, Integer::sum); if (digFor <= 200) { dug = 201; had = Craft.bag(p, i); } } turning = null; handFor = 0; aim = 0; return null; }
            handFor = 0; BlockState now = p.level().getBlockState(cell); int at = p.getInventory().selected; float v = p.getInventory().getItem(at).getDestroySpeed(now); for (int k = 0; k < 9; k++) { ItemStack tool = p.getInventory().getItem(k); if (Gear.works(tool) && tool.getDestroySpeed(now) > v) { v = tool.getDestroySpeed(now); at = k; } } if (p.getInventory().selected != at) { p.getInventory().selected = at; return null; }
            Base.allow(cell); Fighter.look(p, net.minecraft.world.phys.Vec3.atCenterOf(cell)); Minecraft.getInstance().gameMode.continueDestroyBlock(cell, Direction.UP); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); return null;
        }
        if (!p.onGround() || p.getDeltaMovement().horizontalDistance() > 0.05 || handFor % Math.max(3, Lag.gap()) != 0) return null;
        if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); return null; }
        BlockState now = p.level().getBlockState(cell); if (crooked(now, want)) { // it's there, but not the way it should be
            var mid = net.minecraft.world.phys.Vec3.atCenterOf(cell);
            if (off(now, want, true) == 0 && !want.hasProperty(BlockStateProperties.SLAB_TYPE)) { handFor = 0; if (now == clicked && ++waited % 10 != 0) return null; if (now == clicked) pressed += 10; clicked = now; if (++pressed > 60) { pressed = 0; settled.add(cell); return null; } handFor = 0; Fighter.look(p, mid); Direction f = Direction.getNearest(p.getEyePosition().subtract(mid).x, p.getEyePosition().subtract(mid).y, p.getEyePosition().subtract(mid).z); Minecraft.getInstance().gameMode.useItemOn(p, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(mid, f, cell, false)); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); return null; }
            if (now.hasBlockEntity() && !Base.own(cell) || turns.getOrDefault(cell, 0) >= 3) { settled.add(cell); return null; } // somebody's things may be in it
            turning = cell; digFor = 0; return null;
        }
        if (!now.canBeReplaced() && now.getBlock() != want.getBlock()) { turning = cell; digFor = 0; return null; } // something else is there
        int s = -1; for (int k = 0; k < 36 && s < 0; k++) if (p.getInventory().getItem(k).is(i)) s = k; if (s < 0) return null;
        if (s >= 9) { Gear.click(p, p.inventoryMenu, s, 8, net.minecraft.world.inventory.ClickType.SWAP); return null; }
        p.getInventory().selected = s;
        if (aim == 0) { if (!plan(p, want, p.getInventory().getItem(s))) { if (hollow(p, cell)) { cell = null; holeFor = 0; return null; } if (bad.getOrDefault(cell, 0) == 2) never.add(cell); failed(p, "no way to place it like that"); return null; } aim = 1; }
        p.setYRot(yaw); p.setXRot(pitch); if (aim++ < 2) return null; // the server has to know where it looks before it places
        boolean sneak = sneaks(want, p.level().getBlockState(hit.getBlockPos())), was = p.input.shiftKeyDown; if (sneak) { p.input.shiftKeyDown = true; Pots.sneak(true); }
        Minecraft.getInstance().gameMode.useItemOn(p, net.minecraft.world.InteractionHand.MAIN_HAND, hit); p.input.shiftKeyDown = was; if (sneak) Pots.sneak(false); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); aim = 0; return null;
    }
    private static BlockPos turning; private static int digFor, dug, had, pressed, waited; private static BlockState clicked;
    /** Something to place there, or it's there already and only has to be turned */
    private static boolean has(LocalPlayer p, BlockPos b, BlockState w) { return Craft.bag(p, item(w)) > 0 || crooked(p.level().getBlockState(b), w); }
    /** Sneaking, a click on a chest or a repeater places something against it. Chests only when they have to, or they don't join up */
    private static boolean sneaks(BlockState w, BlockState on) { return !(w.getBlock() instanceof ChestBlock) || opens(on); }
    private static void failed(LocalPlayer p, String because) { int n = bad.merge(cell, 1, Integer::sum); if (n == 3) RunLog.add("Skipping " + print.get(cell.getX() - site.pos().getX(), cell.getY() - site.pos().getY(), cell.getZ() - site.pos().getZ()) + " at " + cell.toShortString() + ": " + because + ", from " + p.blockPosition().toShortString()); cell = null; }
    private static boolean opens(BlockState s) { Block b = s.getBlock(); return s.hasBlockEntity() || b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock || b instanceof ButtonBlock || b instanceof LeverBlock || b instanceof BedBlock || b instanceof CraftingTableBlock || b instanceof AnvilBlock || b instanceof DiodeBlock || b instanceof NoteBlock; }
    private static boolean support(LocalPlayer p, BlockPos b, BlockState w) { BlockState now = p.level().getBlockState(b); if (now.getBlock() == w.getBlock()) return true; if (!now.canBeReplaced() && (now.hasBlockEntity() || now.getDestroySpeed(p.level(), b) < 0)) return false; for (Direction d : Direction.values()) { if (!p.level().getBlockState(b.relative(d)).canBeReplaced()) return w.canSurvive(p.level(), b); } return false; }
    /** Tries every side to click and every way to look, and takes what comes closest to the blueprint. */
    private static boolean plan(LocalPlayer p, BlockState want, ItemStack s) {
        if (!(s.getItem() instanceof BlockItem)) return false; float a = p.getYRot(), c = p.getXRot(); int top = 1 << 30; boolean on = p.level().getBlockState(cell).getBlock() == want.getBlock(), was = p.input.shiftKeyDown;
        for (Direction d : Direction.values()) {
            BlockPos q = on ? cell : cell.relative(d); BlockState n = p.level().getBlockState(q); if (!on && n.canBeReplaced()) continue; p.input.shiftKeyDown = sneaks(want, n); Direction face = on ? d : d.getOpposite();
            for (int v = 0; v < 2; v++) { var at = net.minecraft.world.phys.Vec3.atCenterOf(q).add(face.getStepX() * 0.5, face.getAxis() == Direction.Axis.Y ? face.getStepY() * (on ? 0 : 0.5) : v == 0 ? -0.3 : 0.3, face.getStepZ() * 0.5); if (p.getEyePosition().distanceTo(at) > 5) continue; BlockHitResult h = new BlockHitResult(at, face, q, false);
                for (int t = 0; t < 4; t++) for (int u = -1; u < 2; u++) { p.setYRot(t * 90); p.setXRot(u * 65); BlockState g; try { var x = new net.minecraft.world.item.context.BlockPlaceContext(p, net.minecraft.world.InteractionHand.MAIN_HAND, s, h); if (!x.getClickedPos().equals(cell) || !x.canPlace()) continue; g = want.getBlock().getStateForPlacement(x); } catch (RuntimeException e) { continue; } if (g == null) continue;
                    int off = off(g, want, true) * 1000 + differs(g, want) * 10 + (u == 0 ? 0 : 1) + (opens(n) ? 2 : 0); if (off < top) { top = off; hit = h; yaw = t * 90; pitch = u * 65; } } }
        }
        p.setYRot(a); p.setXRot(c); p.input.shiftKeyDown = was; return top < (bad.getOrDefault(cell, 0) >= 2 ? 1000 : 10);
    }
    private static final Set<String> FREE = Set.of("north", "south", "east", "west", "up", "down", "waterlogged", "powered", "lit", "open", "shape", "in_wall", "distance", "persistent", "snowy", "power", "triggered", "enabled", "occupied", "age", "stage", "moisture", "level", "has_record", "extended", "delay", "mode", "note", "instrument");
    private static int differs(BlockState a, BlockState b) { int n = 0; for (Property<?> r : b.getProperties()) if (a.hasProperty(r) && !FREE.contains(r.getName()) && !a.getValue(r).equals(b.getValue(r)) && !(r == BlockStateProperties.SLAB_TYPE && b.getValue(r).toString().equals("double"))) n++; return n; }
    /** Close enough to reach it, and not in the way */
    private static boolean stands(double x, double y, double z, BlockPos b, double reach) { double dx = b.getX() + 0.5 - x, dy = b.getY() + 0.5 - y - 1.62, dz = b.getZ() + 0.5 - z; return dx * dx + dy * dy + dz * dz < reach * reach && Math.max(Math.abs(dx), Math.abs(dz)) > 0.9 || dy < -1.9 && dy > -3 && Math.max(Math.abs(dx), Math.abs(dz)) < 0.9; }
    private static void near(BlockPos b, BlockState w, boolean dig) {
        Terrain.lend("allowBreak", dig); Terrain.lend("maxFallHeightNoWater", Minecraft.getInstance().player.getHealth() > 14 ? 5 : 3); // digs only when there's no other way, and what it breaks gets built again
        BlockPos me = Minecraft.getInstance().player.blockPosition(); boolean wide = in(me.getX(), me.getY(), me.getZ(), b, w); // on the edge of the right place: one step further, or Baritone thinks it's there already
        try {
            Class<?> type = Class.forName("baritone.api.pathing.goals.Goal");
            Object goal = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, m, a) -> switch (m.getName()) {
                case "isInGoal" -> a.length == 3 ? !(wide && me.getX() == (int) a[0] && me.getZ() == (int) a[2]) && in((int) a[0], (int) a[1], (int) a[2], b, w) : !(wide && me.equals(a[0])) && in(((BlockPos) a[0]).getX(), ((BlockPos) a[0]).getY(), ((BlockPos) a[0]).getZ(), b, w);
                case "heuristic" -> a == null ? 0.0 : a.length == 3 ? far((int) a[0], (int) a[1], (int) a[2], b) : far(((BlockPos) a[0]).getX(), ((BlockPos) a[0]).getY(), ((BlockPos) a[0]).getZ(), b);
                case "hashCode" -> System.identityHashCode(self); case "equals" -> self == a[0]; case "toString" -> "next to " + b.toShortString(); default -> null; });
            Object bar = Class.forName("baritone.api.IBaritoneProvider").getMethod("getPrimaryBaritone").invoke(Class.forName("baritone.api.BaritoneAPI").getMethod("getProvider").invoke(null)), proc = Class.forName("baritone.api.IBaritone").getMethod("getCustomGoalProcess").invoke(bar);
            Class.forName("baritone.api.process.ICustomGoalProcess").getMethod("setGoalAndPath", type).invoke(proc, goal);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { RunLog.add("Couldn't walk to " + b.toShortString() + ": " + e); }
    }
    private static boolean in(int x, int y, int z, BlockPos b, BlockState w) { if (!stands(x + 0.5, y, z + 0.5, b, 3.4)) return false; if (print == null) return true; BlockPos o = site.pos(); return print.get(x - o.getX(), y - o.getY(), z - o.getZ()).isAir() && print.get(x - o.getX(), y + 1 - o.getY(), z - o.getZ()).isAir(); } // not where something still has to go
    private static double far(int x, int y, int z, BlockPos b) { return Math.max(0, Math.sqrt(b.distToCenterSqr(x + 0.5, y + 1.6, z + 0.5)) - 3.4) * 3.6; }
    static void leave() { turning = null; dug = 0; sent = hands = walking = false; cell = null; queue.clear(); }
    /** Hands the blueprint to Baritone. */
    private static boolean go(LocalPlayer p) {
        Terrain.lend("buildInLayers", true); Terrain.lend("buildIgnoreDirection", loose); Terrain.lend("buildIgnoreExisting", false); Terrain.lend("allowPlace", true); Terrain.lend("allowBreak", true); Terrain.lend("allowInventory", true);
        Set<Item> carried = new HashSet<>(); for (Item i : items()) if (Craft.bag(p, i) > 0) carried.add(i);
        try {
            Class<?> type = Class.forName("baritone.api.schematic.ISchematic"); Print b = print; BlockPos o = site.pos();
            Object s = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, m, a) -> switch (m.getName()) {
                case "widthX" -> b.w; case "heightY" -> b.h; case "lengthZ" -> b.l; case "reset" -> null;
                case "inSchematic" -> { int x = (int) a[0], y = (int) a[1], z = (int) a[2]; if (x < 0 || y < 0 || z < 0 || x >= b.w || y >= b.h || z >= b.l) yield false; BlockState w = b.get(x, y, z); if (w.isAir()) yield true; if (item(w) == null || cantGet.contains(item(w))) yield false; yield plain(w) && carried.contains(item(w)) || there.get((y * b.l + z) * b.w + x); }
                case "desiredState" -> { BlockState w = b.get((int) a[0], (int) a[1], (int) a[2]); if (a[3] instanceof BlockState n && n.getBlock() == w.getBlock()) yield n; yield w.is(Blocks.GRASS_BLOCK) || w.is(Blocks.DIRT_PATH) || w.is(Blocks.FARMLAND) ? a[3] instanceof BlockState n && (n.is(Blocks.DIRT) || n.is(Blocks.GRASS_BLOCK)) ? n : Blocks.DIRT.defaultBlockState() : w; }
                case "size" -> a[0] == Direction.Axis.X ? b.w : a[0] == Direction.Axis.Y ? b.h : b.l;
                case "hashCode" -> System.identityHashCode(self); case "equals" -> self == a[0]; case "toString" -> "Vanta blueprint"; default -> m.isDefault() ? InvocationHandler.invokeDefault(self, m, a) : null; });
            Object bar = Class.forName("baritone.api.IBaritoneProvider").getMethod("getPrimaryBaritone").invoke(Class.forName("baritone.api.BaritoneAPI").getMethod("getProvider").invoke(null)), proc = Class.forName("baritone.api.IBaritone").getMethod("getBuilderProcess").invoke(bar);
            Class.forName("baritone.api.process.IBuilderProcess").getMethod("build", String.class, type, Vec3i.class).invoke(proc, b.name, s, o); return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { RunLog.add("Couldn't hand over the blueprint: " + e); return false; }
    }
    static void stop() { if (shopped != null && Pots.shopping == shopped) Pots.shopping = null; shopped = load = null; asked = showing = packed = false; leave(); }

    // ---------------------------------------------------------------- showing where it goes

    static Print shown; // on the Build page
    static void draw(net.neoforged.neoforge.client.event.RenderLevelStageEvent e) {
        var mc = Minecraft.getInstance(); var p = mc.player; if (e.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || p == null) return;
        Print b = active() || asked ? print : showing ? shown : null; if (b == null) return; BlockPos o = active() || asked ? site.pos() : p.blockPosition().below(b.sink); if (o.distSqr(p.blockPosition()) > 200 * 200) return;
        var c = e.getCamera().getPosition(); var src = mc.renderBuffers().bufferSource(); var pose = e.getPoseStack(); pose.pushPose(); pose.translate(o.getX() - c.x, o.getY() - c.y, o.getZ() - c.z);
        net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, src.getBuffer(net.minecraft.client.renderer.RenderType.lines()), 0, 0, 0, b.w, b.h, b.l, 0.29f, 0.88f, 0.75f, 1); pose.popPose(); src.endBatch(net.minecraft.client.renderer.RenderType.lines());
    }
    static boolean showing;
}
