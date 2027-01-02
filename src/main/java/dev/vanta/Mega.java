package dev.vanta;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/**
 * A base that grows on a grid: square plots with roads between them, under the ground or on top of it. Every room is a plot of its own, has a door on each
 * side, and gets the road all around it, so it's always joined up with the rest. When the chests get full it builds the next storage room.
 * One rule (at) says what belongs in any spot of the whole grid. A room's blueprint is a piece cut out of that, and Build does the work.
 */
final class Mega {
    /** A plot is R wide with its walls, a road is W wide. H counts the floor and the ceiling. */
    static final int R = 11, W = 3, P = R + W, H = 6, DEPTH = 14, FAR = 8;
    static final List<String> KINDS = List.of("storage", "workshop", "machines");
    static String name(String k) { return switch (k) { case "storage" -> "Storage room"; case "workshop" -> "Workshop"; case "machines" -> "Machine hall"; case "hall" -> "Entrance hall"; case "stairs" -> "Stairs down"; default -> k; }; }
    record Cell(int i, int j) { int far() { return i * i + j * j; } }
    static final class Plot { final String kind; boolean done; Plot(String k, boolean d) { kind = k; done = d; } }
    /** o is the corner of the grid at floor height; ground is the height people walk at outside. */
    static final class Grid {
        final String dim; final BlockPos o; final boolean deep; final int ground, style; boolean stairs; final Map<Cell, Plot> plots = new LinkedHashMap<>();
        Grid(String d, BlockPos o, boolean deep, int ground, int style) { dim = d; this.o = o; this.deep = deep; this.ground = ground; this.style = style; stairs = !deep; }
        int rooms() { return (int) plots.values().stream().filter(p -> p.done && !p.kind.equals("hall")).count(); }
    }

    // ---------------------------------------------------------------- kept in a file both games on this PC share

    private static Grid grid; private static String of = ""; private static FileTime seen; private static long looked;
    private static Path file(String w) { return Team.DIR.resolveSibling("megabase-" + Integer.toHexString(w.hashCode()) + ".txt"); }
    static Grid grid() {
        String w = Home.where(); if (w == null) return null; long t = System.currentTimeMillis(); if (w.equals(of) && t - looked < 2000) return grid; looked = t;
        try { Path f = file(w); if (!Files.exists(f)) { grid = null; of = w; seen = null; return null; } FileTime m = Files.getLastModifiedTime(f); if (w.equals(of) && m.equals(seen)) return grid; grid = read(Files.readAllLines(f, StandardCharsets.UTF_8)); of = w; seen = m; }
        catch (IOException | RuntimeException e) { RunLog.add("Couldn't read the plan of the megabase: " + e.getMessage()); if (!w.equals(of)) { grid = null; of = w; } } return grid;
    }
    private static Grid read(List<String> l) {
        Grid g = null; for (String s : l) { String[] a = s.trim().split(" "); switch (a[0]) {
            case "grid" -> { g = new Grid(a[1], new BlockPos(n(a[2]), n(a[3]), n(a[4])), a[5].equals("deep"), n(a[6]), n(a[7])); g.stairs = a[8].equals("yes"); }
            case "plot" -> { if (g != null) g.plots.put(new Cell(n(a[1]), n(a[2])), new Plot(a[3], a[4].equals("done"))); } default -> { } } } return g;
    }
    private static int n(String s) { return Integer.parseInt(s); }
    private static void save() {
        String w = Home.where(); if (w == null) return; List<String> l = new ArrayList<>();
        if (grid != null) { Grid g = grid; l.add("grid " + g.dim + " " + g.o.getX() + " " + g.o.getY() + " " + g.o.getZ() + (g.deep ? " deep " : " top ") + g.ground + " " + g.style + (g.stairs ? " yes" : " no")); g.plots.forEach((c, p) -> l.add("plot " + c.i + " " + c.j + " " + p.kind + (p.done ? " done" : " open"))); }
        try { Path f = file(w); if (grid == null) { Files.deleteIfExists(f); seen = null; } else { Files.createDirectories(f.getParent()); Path t = f.resolveSibling(f.getFileName() + "." + ProcessHandle.current().pid() + ".new"); Files.write(t, l, StandardCharsets.UTF_8); Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); seen = Files.getLastModifiedTime(f); } of = w; looked = System.currentTimeMillis(); }
        catch (IOException e) { RunLog.add("Couldn't keep the plan of the megabase: " + e.getMessage()); }
    }

    // ---------------------------------------------------------------- what belongs where

    static final String[] STYLES = {"Cobblestone", "Stone bricks", "Deepslate"};
    private static BlockState main(Grid g) { return (switch (g.style) { case 1 -> Blocks.STONE_BRICKS; case 2 -> Blocks.DEEPSLATE_BRICKS; default -> Blocks.COBBLESTONE; }).defaultBlockState(); }
    private static BlockState line(Grid g) { return (switch (g.style) { case 1 -> Blocks.COBBLESTONE; case 2 -> Blocks.COBBLED_DEEPSLATE; default -> Blocks.STONE; }).defaultBlockState(); }
    private static BlockState step(Grid g) { return (switch (g.style) { case 1 -> Blocks.STONE_BRICK_STAIRS; case 2 -> Blocks.DEEPSLATE_BRICK_STAIRS; default -> Blocks.COBBLESTONE_STAIRS; }).defaultBlockState(); }
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), TORCH = Blocks.TORCH.defaultBlockState();
    /** Whether a road runs here: around every plot that's taken, or is being built */
    private static boolean open(Grid g, Cell mine, int x, int z) {
        int i = Math.floorDiv(x, P), j = Math.floorDiv(z, P); for (int a = i - 1; a <= i; a++) for (int b = j - 1; b <= j; b++) { Cell c = new Cell(a, b); if ((c.equals(mine) || g.plots.containsKey(c)) && x - a * P < P + W && z - b * P < P + W) return true; } return false;
    }
    /** What belongs here, or null for "leave it as it is". x and z count from the corner of the grid, y from the floor. */
    static BlockState at(Grid g, Cell mine, String kind, int x, int y, int z) {
        int u = Math.floorMod(x, P), v = Math.floorMod(z, P); Cell c = new Cell(Math.floorDiv(x, P), Math.floorDiv(z, P));
        if (u >= W && v >= W) { if (c.equals(mine)) return room(g, kind, u - W, y, v - W); if (g.plots.containsKey(c)) return null; }
        else if (open(g, mine, x, z)) return road(g, u, y, v);
        if (!g.deep || y == 0 || y == H - 1) return null; // rock next to a road: a wall, in case there's a cave
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) { int q = x + a, r = z + b; if ((Math.floorMod(q, P) < W || Math.floorMod(r, P) < W) && open(g, mine, q, r)) return main(g); } return null;
    }
    private static BlockState road(Grid g, int u, int y, int v) {
        if (y == 0) return u == 1 || v == 1 ? line(g) : main(g); if (y == H - 1) return g.deep ? main(g) : AIR;
        return y == 1 && (u == 1 && (v == 1 || v == 8) || u == 8 && v == 1) ? TORCH : AIR;
    }
    private static boolean mid(int a) { return a >= R / 2 - 1 && a <= R / 2 + 1; }
    private static BlockState room(Grid g, String kind, int a, int y, int b) {
        int c = R / 2, l = R - 1; if (kind.equals("hall") && g.deep && mid(a) && mid(b) && y > 0) return null; // the stairs
        if (y == 0 || y == H - 1) return main(g);
        if (a == 0 || b == 0 || a == l || b == l) return y <= 3 && (mid(a) || mid(b)) ? AIR : main(g);
        if (kind.equals("machines") || kind.equals("hall")) return y == 1 && (a == 2 || a == l - 2) && (b == 2 || b == l - 2) ? TORCH : AIR;
        if (y == 1 && a == c && b == c) return TORCH;
        // along the walls, two on each side of every door
        Direction f = a == 1 ? Direction.EAST : a == l - 1 ? Direction.WEST : b == 1 ? Direction.SOUTH : b == l - 1 ? Direction.NORTH : null; if (f == null) return AIR;
        int k = f.getAxis() == Direction.Axis.X ? b : a; if (k != 2 && k != 3 && k != l - 3 && k != l - 2) return AIR;
        if (kind.equals("storage")) return y <= 2 ? chest(f, k == 2 || k == l - 3) : AIR;
        if (kind.equals("workshop") && y == 1) return f == Direction.EAST ? k <= 3 ? Blocks.CRAFTING_TABLE.defaultBlockState() : chest(f, k == l - 3) : Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, f);
        return AIR;
    }
    /** One half of a double chest; low is the half with the smaller number. */
    private static BlockState chest(Direction f, boolean low) { Direction r = f.getClockWise(); boolean on = r.getAxisDirection() == Direction.AxisDirection.POSITIVE; return Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, f).setValue(ChestBlock.TYPE, low == on ? ChestType.LEFT : ChestType.RIGHT); }

    // ---------------------------------------------------------------- blueprints

    private static boolean rock(Level l, BlockPos b) { BlockState s = l.getBlockState(b); return s.isCollisionShapeFullBlock(l, b) && !(s.getBlock() instanceof FallingBlock) && !s.hasBlockEntity(); }
    static BlockPos corner(Grid g, Cell c) { return g.o.offset(c.i * P - 1, 0, c.j * P - 1); }
    static final int SIDE = P + W + 2;
    /** The room with the roads around it */
    static Build.Print print(Level l, Grid g, Cell c, String kind, String name) {
        Build.Print b = new Build.Print(name, SIDE, H, SIDE); int keep = b.kind(Blocks.STRUCTURE_VOID.defaultBlockState()); BlockPos o = corner(g, c); b.deep = g.deep; b.sink = g.deep ? 0 : 1;
        for (int y = 0; y < H; y++) for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
            int gx = c.i * P - 1 + x, gz = c.j * P - 1 + z; BlockState s = at(g, c, kind, gx, y, gz); boolean shell = y == H - 1 || Math.floorMod(gx, P) >= W && Math.floorMod(gz, P) >= W && !new Cell(Math.floorDiv(gx, P), Math.floorDiv(gz, P)).equals(c) || !open(g, c, gx, gz);
            boolean own = Math.floorMod(gx, P) >= W && Math.floorMod(gz, P) >= W && new Cell(Math.floorDiv(gx, P), Math.floorDiv(gz, P)).equals(c);
            if (s != null && g.deep && !s.isAir() && (y == H - 1 || shell && !own) && rock(l, o.offset(x, y, z))) s = null; // solid rock is a good wall and a good ceiling
            b.set(x, y, z, s == null ? keep : b.kind(s)); }
        return b;
    }
    /** Round and round a pillar, from the floor of the hall up to the ground: a step, a landing, a step, a landing. */
    static Build.Print stairs(Level l, Grid g) {
        int up = g.ground - g.o.getY(), h = up + 3; Build.Print b = new Build.Print(name("stairs"), 5, h, 5); int keep = b.kind(Blocks.STRUCTURE_VOID.defaultBlockState()); b.sink = up; BlockPos o = way(g);
        for (int y = 0; y < h; y++) for (int z = 0; z < 5; z++) for (int x = 0; x < 5; x++) {
            boolean wall = x == 0 || z == 0 || x == 4 || z == 4; BlockState s = y == 0 ? wall ? null : main(g) : wall ? y < H - 1 || y >= up ? y >= up ? AIR : null : rock(l, o.offset(x, y, z)) ? null : main(g) : x == 2 && z == 2 && y < up ? main(g) : AIR; b.set(x, y, z, s == null ? keep : b.kind(s)); }
        int[][] corner = {{1, 1}, {3, 1}, {3, 3}, {1, 3}}, side = {{2, 1}, {3, 2}, {2, 3}, {1, 2}}; Direction[] to = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};
        for (int n = 1; n < up; n++) { int[] s = side[(n - 1) % 4], c = corner[n % 4]; b.set(s[0], n, s[1], b.kind(step(g).setValue(StairBlock.FACING, to[(n - 1) % 4]))); b.set(c[0], n, c[1], b.kind(main(g)));
            if (n <= 3) for (int y = 1; y < n; y++) { b.set(s[0], y, s[1], b.kind(main(g))); b.set(c[0], y, c[1], b.kind(main(g))); }
            if (n % 4 == 2 && n + 1 < h) b.set(c[0], n + 1, c[1], b.kind(TORCH)); }
        return b;
    }
    /** The corner of the 5 x 5 the stairs take up, in the middle of the first plot */
    static BlockPos way(Grid g) { return g.o.offset(W + R / 2 - 2, 0, W + R / 2 - 2); }
    /** At the bottom of the stairs, where it starts digging and where it comes back to */
    static Home.Spot foot(Grid g) { return new Home.Spot(g.dim, way(g).offset(1, 1, 1)); }
    /** Where to come back to when this is being built, or null when it isn't one of these */
    static Home.Spot base(Home.Spot site) { Grid g = grid(); if (g == null || !g.deep || site == null || !site.dim().equals(g.dim) || cell(g, site) == null) return null; return foot(g); }
    private static Cell cell(Grid g, Home.Spot s) { for (Cell c : g.plots.keySet()) if (corner(g, c).equals(s.pos())) return c; return null; }
    private static Path write(Build.Print b, Grid g, String id) throws IOException { return write(b, Report.folder().resolve("megabase").resolve(Integer.toHexString(Home.where().hashCode()) + "_" + g.o.getX() + "_" + g.o.getZ()).resolve(id + ".nbt")); }
    static Path write(Build.Print b, Path f) throws IOException {
        CompoundTag t = new CompoundTag(); ListTag size = new ListTag(), pal = new ListTag(), at = new ListTag(); for (int n : new int[]{b.w, b.h, b.l}) size.add(IntTag.valueOf(n)); for (BlockState s : b.kinds) pal.add(NbtUtils.writeBlockState(s));
        for (int y = 0; y < b.h; y++) for (int z = 0; z < b.l; z++) for (int x = 0; x < b.w; x++) { int k = b.at[(y * b.l + z) * b.w + x]; if (k == 0) continue; CompoundTag c = new CompoundTag(); ListTag q = new ListTag(); q.add(IntTag.valueOf(x)); q.add(IntTag.valueOf(y)); q.add(IntTag.valueOf(z)); c.put("pos", q); c.putInt("state", k); at.add(c); }
        t.put("size", size); t.put("palette", pal); t.put("blocks", at); t.putInt("sink", b.sink); t.putBoolean("deep", b.deep);
        Files.createDirectories(f.getParent()); NbtIo.writeCompressed(t, f); return f;
    }

    // ---------------------------------------------------------------- finding room

    /** Null when it can go there, or why not: water, somebody's things, or land that isn't loaded. */
    static String blocked(Level l, Build.Print b, BlockPos o, boolean deep) {
        for (int x = -1; x <= b.w; x += Math.min(8, b.w)) for (int z = -1; z <= b.l; z += Math.min(8, b.l)) if (!l.hasChunk(o.getX() + x >> 4, o.getZ() + z >> 4)) return "it's too far away to see";
        if (!l.hasChunk(o.getX() + b.w >> 4, o.getZ() + b.l >> 4)) return "it's too far away to see"; BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = deep ? -1 : 0; y <= (deep ? b.h : b.h - 1); y++) for (int z = -1; z <= b.l; z++) for (int x = -1; x <= b.w; x++) {
            BlockState s = l.getBlockState(m.set(o.getX() + x, o.getY() + y, o.getZ() + z)); if (s.isAir()) continue; if (!s.getFluidState().isEmpty()) return s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) ? "there's lava" : "there's water";
            if (x < 0 || y < 0 || z < 0 || x >= b.w || y >= b.h || z >= b.l) continue; BlockState w = b.get(x, y, z); if (w.is(Blocks.STRUCTURE_VOID) || w.getBlock() == s.getBlock()) continue; if (s.hasBlockEntity() || s.getBlock() instanceof SpawnerBlock || s.getDestroySpeed(l, m) < 0 || !deep && Inside.made(s)) return "something stands there"; }
        return null;
    }
    /** Why this plot can't be built on, or null */
    static String refuse(Level l, Grid g, Cell c) {
        if (g.plots.containsKey(c)) return "that plot is taken"; if (Math.abs(c.i) > FAR || Math.abs(c.j) > FAR) return "that's too far out";
        boolean by = false; for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { Plot q = g.plots.get(new Cell(c.i + d[0], c.j + d[1])); by |= q != null && q.done; } if (!by && !g.plots.isEmpty()) return "no road leads there yet";
        return blocked(l, print(l, g, c, "machines", ""), corner(g, c), g.deep);
    }
    /** The closest plot next to what's there already */
    static Cell free(Level l, Grid g) {
        Set<Cell> all = new HashSet<>(); g.plots.forEach((c, p) -> { if (p.done) for (int[] d : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) all.add(new Cell(c.i + d[0], c.j + d[1])); });
        return all.stream().filter(c -> !g.plots.containsKey(c)).sorted(Comparator.comparingInt(Cell::far).thenComparingInt(c -> -c.i).thenComparingInt(c -> -c.j)).filter(c -> refuse(l, g, c) == null).findFirst().orElse(null);
    }
    private static String why = "";
    /** A good place for a new grid, close to home: dry rock below and an open spot for the stairs, or flat land on top. */
    static Grid found(LocalPlayer p, boolean deep, int style) {
        Level l = p.level(); BlockPos h = Home.spot().pos(); String dim = Home.spot().dim(); Map<String, Integer> no = new TreeMap<>(); int big = 0;
        for (int r = 12; r <= 72; r += 4) for (int x = -r; x <= r; x += 4) for (int z = -r; z <= r; z += 4) {
            if (Math.max(Math.abs(x), Math.abs(z)) != r) continue; int cx = h.getX() + x, cz = h.getZ() + z; if (!l.hasChunk(cx >> 4, cz >> 4)) continue; int top = Loops.ground(l, cx, cz);
            if (top <= l.getMinBuildHeight() + 2) { no.merge("there's no ground", 1, Integer::sum); continue; } if (Math.abs(top - h.getY()) > 40) { no.merge("the ground is far below your home", 1, Integer::sum); continue; }
            int half = deep ? 3 : P / 2 + W, lo = top, hi = top; for (int a = -half; a <= half; a += deep ? 1 : 3) for (int b = -half; b <= half; b += deep ? 1 : 3) { if (!l.hasChunk(cx + a >> 4, cz + b >> 4)) { lo = -9999; break; } int q = Loops.ground(l, cx + a, cz + b); lo = Math.min(lo, q); hi = Math.max(hi, q); } if (hi - lo > (deep ? 1 : 3)) { no.merge("it isn't flat", 1, Integer::sum); continue; }
            Grid g = new Grid(dim, new BlockPos(cx - W - R / 2, deep ? lo - DEPTH : hi - 1, cz - W - R / 2), deep, deep ? lo : hi, style); if (deep && g.o.getY() <= l.getMinBuildHeight() + 6) { no.merge("the ground isn't deep enough", 1, Integer::sum); continue; }
            if (++big > 160) break; Cell c = new Cell(0, 0); String s = blocked(l, print(l, g, c, "hall", ""), corner(g, c), deep); if (s == null && deep) { Build.Print st = stairs(l, g); s = blocked(l, st, way(g), true); if (s == null) for (BlockPos q : BlockPos.betweenClosed(way(g).offset(-1, DEPTH - 1, -1), way(g).offset(5, DEPTH + 3, 5))) if (Inside.made(l.getBlockState(q))) { s = "something stands there"; break; } }
            if (s == null) return g; no.merge(s, 1, Integer::sum); }
        why = no.isEmpty() ? "it's too far away to see" : no.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey(); return null;
    }

    // ---------------------------------------------------------------- the job

    /** What's still to build, one after the other, and the plot somebody picked for it */
    private record Want(String kind, Cell at) {}
    private static final Deque<Want> next = new ArrayDeque<>(); private static String after = ""; private static long tried; private static boolean wrapping;
    static boolean waiting() { return !next.isEmpty(); }
    static void halt() { next.clear(); after = ""; wrapping = false; }
    /** Adds a room, and everything that has to come before it. Says what happens, or why it can't. */
    static String add(LocalPlayer p, String kind, Cell at, Boolean deep) {
        if (!Home.set() || Home.chests().isEmpty()) return "Set your home and add a chest on the Work page first."; if (BaritoneLink.guessing() || !BaritoneLink.installed()) return "Building needs the \"api\" version of Baritone.";
        if (!Home.spot().here(p) || !Home.spot().near(p, 120)) return "Come home first, so I can see the land around it."; if (Build.active() || Build.until > 0) { if (next.stream().anyMatch(w -> w.kind.equals(kind)) && at == null) return "That's on the list already."; if (grid() == null) return "I'm building something else. Stop that first."; next.add(new Want(kind, at)); return "After this one I'll build a " + name(kind).toLowerCase(Locale.ROOT) + "."; }
        Grid g = grid(); String s = "";
        if (g != null && !g.dim.equals(Home.spot().dim())) return "Your megabase is in another dimension.";
        if (g == null || g.plots.isEmpty() && !g.stairs) { // nothing is built yet, so it may still go somewhere else
            boolean d = deep != null ? deep : Fighter.MEGA_DEEP.get(); g = found(p, d, Fighter.MEGA_STYLE.get()); if (g == null) return "I found no good spot for the megabase around your home: " + why + "." + (d ? " You can also try it above ground." : " You can also try it underground."); grid = g; save(); s = "The megabase starts at " + way(g).offset(2, 0, 2).getX() + ", " + way(g).offset(2, 0, 2).getZ() + (d ? ", " + DEPTH + " blocks down. " : ". ");
            Waypoints.save("Vanta megabase", new Home.Spot(g.dim, new BlockPos(way(g).getX() + 2, g.ground, way(g).getZ() + 2)), 0x4AE0C0); }
        else if (at != null) { String no = refuse(p.level(), g, at); if (no != null) return "I can't build there: " + no + "."; } else if (hall(g) && free(p.level(), g) == null) return "I found no free plot next to your megabase. Around it there's water, lava or something else.";
        next.clear(); if (!g.stairs) next.add(new Want("stairs", null)); if (!hall(g)) next.add(new Want("hall", new Cell(0, 0))); next.add(new Want(kind, at)); tried = 0;
        if (Shift.on) { if (after.isEmpty()) Routine.quietly(() -> Shift.stop("Stopped, to build.")); } return s + "Building " + String.join(", then ", next.stream().map(w -> "the " + name(w.kind).toLowerCase(Locale.ROOT)).toList()) + ".";
    }
    private static boolean hall(Grid g) { Plot h = g.plots.get(new Cell(0, 0)); return h != null && h.done; }
    private static void begin(LocalPlayer p) {
        Grid g = grid(); Want w = next.peek(); if (g == null || w == null) { next.clear(); return; }
        try {
            Build.Print b; BlockPos o; String id;
            if (w.kind.equals("stairs")) { if (g.stairs) { next.poll(); return; } b = stairs(p.level(), g); o = way(g); id = "stairs"; }
            else { Cell c = w.at != null ? w.at : free(p.level(), g); boolean go = c != null && g.plots.containsKey(c) && !g.plots.get(c).done && g.plots.get(c).kind.equals(w.kind); if (c != null && g.plots.containsKey(c) && !go) { next.poll(); return; }
                if (c == null) { next.clear(); Fighter.say("I found no free plot next to your megabase."); resume(); return; }
                long n = g.plots.values().stream().filter(q -> q.kind.equals(w.kind)).count() + (go ? 0 : 1); if (go) g.plots.remove(c); b = print(p.level(), g, c, w.kind, name(w.kind) + (w.kind.equals("hall") ? "" : " " + n)); String no = go ? null : blocked(p.level(), b, corner(g, c), g.deep); if (no != null) { next.poll(); Fighter.say("I can't build the " + name(w.kind).toLowerCase(Locale.ROOT) + " there: " + no + "."); if (next.isEmpty()) resume(); return; }
                o = corner(g, c); id = w.kind + "_" + c.i + "_" + c.j; g.plots.put(c, new Plot(w.kind, false)); save(); }
            Path f = write(b, g, id); Build.Print r = Build.read(f, b.name); if (r == null) throw new IOException(Build.problem); next.poll(); Build.at(r, new Home.Spot(g.dim, o)); Routine.quietly(Shift::startBuild);
        } catch (IOException | RuntimeException e) { RunLog.trouble("the plan of the megabase", e); next.clear(); Fighter.say("I couldn't draw the plan for that room. It's in the report."); }
    }
    /** Called by Build when it's through with something */
    static void built(Home.Spot site, int left) {
        Grid g = grid(); if (g == null || site == null || !site.dim().equals(g.dim)) return; var p = Minecraft.getInstance().player; if (p == null) return; Base.Area a = null;
        if (!g.stairs && site.pos().equals(way(g))) { g.stairs = true; a = Base.Area.of(g.dim, way(g), way(g).offset(4, g.ground - g.o.getY() - 1, 4)); }
        else { Cell c = cell(g, site); if (c == null) return; Plot q = g.plots.get(c); if (q.done) return; q.done = true; BlockPos o = corner(g, c); a = Base.Area.of(g.dim, o, o.offset(SIDE - 1, H - 1, SIDE - 1)); if (q.kind.equals("storage")) chests(p, g, c); RunLog.add(name(q.kind) + " of the megabase is ready, plot " + c.i + ", " + c.j); }
        save(); if (a != null && !Base.plotted().contains(a)) { Base.add(a); Base.hide(); }
    }
    /** The new chests are home chests from now on. In the first storage room every one at the bottom is for something. */
    private static void chests(LocalPlayer p, Grid g, Cell c) {
        boolean first = g.plots.values().stream().filter(q -> q.kind.equals("storage") && q.done).count() == 1; BlockPos o = g.o.offset(c.i * P + W, 0, c.j * P + W); int n = 0, k = 1; List<String> l = new ArrayList<>(Fighter.CHESTS.get()); Set<BlockPos> have = new HashSet<>(); for (Home.Chest h : Home.all()) have.add(h.pos());
        for (int y = 1; y <= 2; y++) for (int b = 1; b < R - 1; b++) for (int a = 1; a < R - 1; a++) { BlockState s = room(g, "storage", a, y, b); if (!s.is(Blocks.CHEST) || s.getValue(ChestBlock.TYPE) != ChestType.LEFT) continue; BlockPos q = o.offset(a, y, b); BlockState is = p.level().getBlockState(q); if (!is.is(Blocks.CHEST) || have.contains(q)) continue;
            Direction f = is.getValue(ChestBlock.FACING); l.add(new Home.Chest(q, f, q.relative(f).below(y - 1)).write()); n++; Shelf.added(q); if (first && y == 1 && k < Shelf.KINDS.size() - 1) Shelf.label(q, Shelf.KINDS.get(k++)); }
        Fighter.put(Fighter.CHESTS, l); Fighter.say(n + " new double chests. I'll use them from now on." + (first ? " The ones at the bottom are sorted by kind." : ""));
    }
    private static void resume() {
        String k = after; after = ""; if (k.isEmpty()) return; Routine.quietly(() -> { switch (k) { case "mine" -> Shift.start(); case "hunt" -> Shift.startHunt(); case "loot" -> Shift.startLoot(); default -> { } } });
    }
    static void tick(LocalPlayer p) {
        if (p.tickCount % 20 != 7 || !p.isAlive()) return;
        if (!next.isEmpty() || !after.isEmpty()) {
            if (Shift.on || Shift.busy() || Trip.on() || Build.until > 0 || Shift.hauling()) return; wrapping = false; if (next.isEmpty()) { resume(); return; } if (!Craft.ready()) return;
            Home.Spot h = Home.spot(); if (h == null) { halt(); return; } if (!h.here(p) || !h.near(p, 120)) { if (System.currentTimeMillis() - tried < 120_000) return; if (tried != 0) { halt(); Fighter.say("I couldn't get home to build."); return; } tried = System.currentTimeMillis(); Shift.comeHome(); return; } tried = 0; begin(p); return; }
        if (p.tickCount % 200 != 7 || !Fighter.MEGA_AUTO.get() || Routine.running || !Shift.on || wrapping || Shift.craft || !Set.of("mine", "hunt", "loot").contains(Shift.kind())) return;
        Grid g = grid(); if (g == null || !hall(g) || Build.until > 0 || g.plots.values().stream().anyMatch(q -> !q.done)) return; int f = full(); if (f < Fighter.MEGA_FULL.get()) return;
        wrapping = true; after = Shift.kind(); next.add(new Want("storage", null)); Fighter.say("Your chests are " + f + "% full, so I'm building another storage room. After that I go on."); Routine.quietly(() -> Shift.wrapUp("Time for a new storage room."));
    }

    // ---------------------------------------------------------------- how full the chests are

    private static final Map<BlockPos, int[]> fill = new HashMap<>();
    static void newWorld() { fill.clear(); halt(); of = ""; grid = null; }
    /** A home chest that's open right now */
    static void saw(LocalPlayer p, BlockPos b) { int all = 0, used = 0; for (var s : p.containerMenu.slots) if (s.container != p.getInventory()) { all++; if (s.hasItem()) used++; } if (all > 0) fill.put(b.immutable(), new int[]{used, all}); }
    /** In percent, or -1 when it hasn't looked into enough of them yet */
    static int full() { int all = 0, used = 0, n = 0; List<Home.Chest> l = Home.chests(); for (Home.Chest c : l) { int[] f = fill.get(c.pos()); if (f == null) continue; n++; used += f[0]; all += f[1]; } return all == 0 || n * 10 < l.size() * 6 ? -1 : used * 100 / all; }
    static String status() {
        Grid g = grid(); if (g == null || g.plots.isEmpty() && !g.stairs) return "There's no megabase yet. Say \"build a megabase\" near your home."; int f = full(); long open = g.plots.values().stream().filter(q -> !q.done).count();
        return "Your megabase has " + g.rooms() + (g.rooms() == 1 ? " room" : " rooms") + (open > 0 ? " and " + open + " unfinished" : "") + ", and the stairs are at " + (way(g).getX() + 2) + ", " + (way(g).getZ() + 2) + "." + (f < 0 ? "" : " Your chests are " + f + "% full.") + (Fighter.MEGA_AUTO.get() ? " At " + Fighter.MEGA_FULL.get() + "% I add a storage room." : "");
    }
    /** Forgets the plan. What's built stays. */
    static void forget() { halt(); grid(); grid = null; save(); }
}
