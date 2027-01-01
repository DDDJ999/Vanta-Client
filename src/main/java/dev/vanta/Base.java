package dev.vanta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** The player's base. Nothing gets dug, bridged or walled in there: Baritone has to use the doors, and walks out before it mines. */
final class Base {
    record Area(String dim, BlockPos a, BlockPos b) {
        static Area of(String dim, BlockPos p, BlockPos q) { return new Area(dim, new BlockPos(Math.min(p.getX(), q.getX()), Math.min(p.getY(), q.getY()), Math.min(p.getZ(), q.getZ())), new BlockPos(Math.max(p.getX(), q.getX()), Math.max(p.getY(), q.getY()), Math.max(p.getZ(), q.getZ()))); }
        static Area read(String s) { try { String[] x = s.trim().split("\\s+"); int[] n = new int[6]; for (int i = 0; i < 6; i++) n[i] = Integer.parseInt(x[i + 1]); return of(x[0], new BlockPos(n[0], n[1], n[2]), new BlockPos(n[3], n[4], n[5])); } catch (RuntimeException e) { return null; } }
        String write() { return dim + " " + a.getX() + " " + a.getY() + " " + a.getZ() + " " + b.getX() + " " + b.getY() + " " + b.getZ(); }
        boolean has(String d, double x, double y, double z, int more) { return d.equals(dim) && x >= a.getX() - more && x < b.getX() + 1 + more && y >= a.getY() - more && y < b.getY() + 1 + more && z >= a.getZ() - more && z < b.getZ() + 1 + more; }
        String nice() { return (b.getX() - a.getX() + 1) + " x " + (b.getZ() - a.getZ() + 1) + ", " + (b.getY() - a.getY() + 1) + " high, at " + a.getX() + ", " + a.getZ(); }
    }
    /** What the player plotted, for the server they're on. Both games on this PC share it. */
    private static volatile List<Area> plotted = List.of(); private static volatile String of = ""; private static long looked;
    private static final ExecutorService DISK = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(8), r -> { Thread t = new Thread(r, "Vanta base"); t.setDaemon(true); return t; }, new ThreadPoolExecutor.DiscardOldestPolicy());
    private static Path file(String where) { return Team.DIR.resolveSibling("base-" + Integer.toHexString(where.hashCode()) + ".txt"); }
    private static List<Area> load(String w) { List<Area> l = new ArrayList<>(); try { if (Files.exists(file(w))) for (String s : Files.readAllLines(file(w), StandardCharsets.UTF_8)) { Area a = Area.read(s); if (a != null) l.add(a); } } catch (IOException | RuntimeException e) { return plotted; } return List.copyOf(l); }
    private static void refresh() {
        String w = Home.where(); if (w == null) return;
        if (!w.equals(of)) { of = w; plotted = load(w); looked = System.currentTimeMillis(); }
        else if (System.currentTimeMillis() - looked > 5000) { looked = System.currentTimeMillis(); DISK.execute(() -> { List<Area> l = load(w); if (w.equals(of)) plotted = l; }); }
    }
    private static void save(List<Area> l) {
        String w = Home.where(); if (w == null) return; of = w; plotted = List.copyOf(l); looked = System.currentTimeMillis() + 3000; List<String> out = l.stream().map(Area::write).toList();
        DISK.execute(() -> { try { Files.createDirectories(Team.DIR); Path f = file(w), t = f.resolveSibling(f.getFileName() + "." + ProcessHandle.current().pid() + ".new"); Files.write(t, out, StandardCharsets.UTF_8); Files.move(t, f, StandardCopyOption.REPLACE_EXISTING); } catch (IOException | RuntimeException e) { RunLog.add("Couldn't save the base: " + e); } });
    }
    static List<Area> plotted() { refresh(); return plotted; }
    static void add(Area a) { refresh(); List<Area> l = new ArrayList<>(plotted); l.add(a); save(l); shown = System.currentTimeMillis(); }
    static void remove(Area a) { refresh(); List<Area> l = new ArrayList<>(plotted); l.remove(a); save(l); shown = System.currentTimeMillis(); }

    private static Area round(Home.Spot h) { int r = Fighter.BASE_SIZE.get(); return new Area(h.dim(), h.pos().offset(-r, -Math.min(r, 16), -r), h.pos().offset(r, Math.min(r, 24), r)); }
    /** Everything that's protected right now: what was plotted, and the surroundings of home. */
    static List<Area> areas() {
        if (!Fighter.PROTECT.get()) return List.of(); refresh();
        Home.Spot h = Home.spot(); if (h == null || Fighter.BASE_SIZE.get() == 0) return plotted;
        List<Area> l = new ArrayList<>(plotted); l.add(round(h)); if (Move.guards() != null) l.add(round(Move.guards())); return l;
    }
    private static final Map<BlockPos, Integer> fine = new HashMap<>(); private static int tick;
    /** This one may be broken in the next few seconds, such as a ripe crop. */
    static void allow(BlockPos b) { fine.put(b.immutable(), tick + 100); }
    static boolean inside(Level l, BlockPos b) { return inside(l, b, 0); }
    static boolean inside(Level l, BlockPos b, int more) { String d = l.dimension().location().toString(); refresh(); if (!Fighter.PROTECT.get()) return false; for (Area a : plotted) if (a.has(d, b.getX(), b.getY(), b.getZ(), more)) return true; Home.Spot h = Home.spot(); return h != null && Fighter.BASE_SIZE.get() > 0 && round(h).has(d, b.getX(), b.getY(), b.getZ(), more) && Inside.built(l, b, 8 + more) || Move.guards() != null && Fighter.BASE_SIZE.get() > 0 && round(Move.guards()).has(d, b.getX(), b.getY(), b.getZ(), more) && Inside.built(l, b, 8 + more); }
    /** The whole land around home, built on or not */
    static boolean area(Level l, BlockPos b) { String d = l.dimension().location().toString(); for (Area a : areas()) if (a.has(d, b.getX(), b.getY(), b.getZ(), 0)) return true; return false; }
    /** Close enough to reach into it */
    static boolean near(LocalPlayer p) { return !exempt() && inside(p.level(), p.blockPosition(), 6); }
    /** Things the player started to change the base itself: a blueprint, or their own Baritone build and tunnel commands. */
    private static boolean exempt() { if (Shift.build && !Shift.craft && Shift.state == Shift.State.WORK && site()) return true; if (Shift.on || Shift.busy() || Trip.on()) return false; String j = BaritoneLink.job; return j.startsWith("build") || j.startsWith("litematica") || j.startsWith("sel") || j.startsWith("tunnel"); }

    /** At the blueprint itself. On its way there and back it has to use the doors like always. */
    private static boolean site() {
        var p = Minecraft.getInstance().player; Home.Spot s = Build.site; Build.Print b = Build.print; if (p == null || s == null || b == null || !s.here(p)) return false; BlockPos q = p.blockPosition(), o = s.pos();
        return q.getX() >= o.getX() - 6 && q.getX() <= o.getX() + b.w + 6 && q.getZ() >= o.getZ() - 6 && q.getZ() <= o.getZ() + b.l + 6 && q.getY() >= o.getY() - 8 && q.getY() <= o.getY() + b.h + 8;
    }
    /** Baritone plans its way before the next tick, so this has to be right before it gets a job. */
    static void before() { apply(Minecraft.getInstance().player, true); }

    // ---------------------------------------------------------------- hands off

    private static boolean held, want, told; private static final Map<String, Boolean> was = new HashMap<>();
    /** The pots have their own reason to keep Baritone from digging. */
    static void gentle(boolean on) { want = on; apply(Minecraft.getInstance().player, true); }
    private static void apply(LocalPlayer p, boolean busy) {
        boolean now = want || busy && p != null && near(p); // nothing running: the player gets their own settings back
        for (String s : new String[]{"allowBreak", "allowPlace"}) {
            if (now) { Boolean v = Terrain.flag(s), own = Terrain.lent(s); if (!held) was.put(s, own != null ? own : v == null || v); if (v == null ? !held : v) if (!Terrain.setValue(s, false)) BaritoneLink.command("set " + s + " false"); }
            else if (held) { boolean back = was.getOrDefault(s, true); if (!Terrain.setValue(s, back)) BaritoneLink.command("set " + s + " " + back); }
        }
        held = now;
    }
    static boolean held() { return held; }
    /** The player's own setting while the base keeps it off, otherwise null */
    static Boolean real(String s) { return held ? was.get(s) : null; }
    static void tick(LocalPlayer p) {
        tick++; if (tick % 100 == 0) fine.values().removeIf(t -> t < tick);
        if (!BaritoneLink.installed()) return;
        boolean busy = Shift.on || Shift.busy() || Trip.on() || BaritoneLink.working();
        if (busy || held) apply(p, busy);
        BlockPos b = Dig.digging(); // it got to a block in there after all: stop that at once
        if (b != null && busy && refuse(p, b)) { stopped++; if (tick - lastStop > 100) { lastStop = tick; RunLog.add("Kept Baritone from breaking " + p.level().getBlockState(b).getBlock().getName().getString() + " in your base at " + b.toShortString()); } }
        if (!Shift.on && !told && held && BaritoneLink.job.startsWith("mine") && busy) { told = true; Fighter.say("This is your base, so Baritone can't dig here. You can change that under Base in the menu."); }
    }
    /** What the bot put down itself, such as something to stand on while building */
    private static final Set<BlockPos> placed = Collections.newSetFromMap(new LinkedHashMap<>() { @Override protected boolean removeEldestEntry(Map.Entry<BlockPos, Boolean> e) { return size() > 20_000; } });
    static void put(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) { if (Shift.on && e.getLevel().isClientSide && e.getEntity() == Minecraft.getInstance().player && e.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem) placed.add((e.getLevel().getBlockState(e.getPos()).canBeReplaced() || e.getFace() == null ? e.getPos() : e.getPos().relative(e.getFace())).immutable()); }
    static boolean own(BlockPos b) { return placed.contains(b); }
    static int stopped; private static int lastStop = -999;
    /** Whether a block must stay. The player's own mouse is never stopped. */
    static boolean refuse(LocalPlayer p, BlockPos b) { return (!exempt() || Shift.build && !Build.covers(b) && !placed.contains(b)) && !Minecraft.getInstance().options.keyAttack.isDown() && fine.getOrDefault(b, -1) < tick && inside(p.level(), b); }
    /** For Baritone's search, which runs next to the game: ore and wood in the base aren't targets */
    static boolean keeps(BlockPos b) { try { Level l = Minecraft.getInstance().level; return l != null && (Shift.on || Shift.busy()) && !exempt() && inside(l, b); } catch (RuntimeException e) { return false; } }
    static void click(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) {
        var p = Minecraft.getInstance().player; if (p == null || e.getEntity() != p || !(Shift.on || Shift.busy() || Trip.on() || BaritoneLink.working())) return;
        try { if (refuse(p, e.getPos())) e.setCanceled(true); } catch (RuntimeException | LinkageError x) { Report.crashed(x); }
    }

    // ---------------------------------------------------------------- out of the door

    static int tries; private static long triedAt;
    /** Somewhere outside to walk to before digging, another side on every try and further off each time it's drawn back. */
    /** The closest of these blocks outside the base, in the land that's loaded. So it leaves on the right side, and the way there doesn't lead back in. */
    static BlockPos goal(LocalPlayer p, Set<Block> want) {
        if (want.isEmpty()) return null; Level l = p.level(); ChunkPos c = p.chunkPosition(); BlockPos best = null; double near = 96 * 96; int looked = 0;
        for (int r = 0; r <= 6; r++) { if (best != null && near < Math.pow((r - 1) * 16, 2)) break; for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) { if (Math.max(Math.abs(x), Math.abs(z)) != r) continue; var k = l.getChunk(c.x + x, c.z + z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false); if (k == null) continue;
            for (int i = 0; i < k.getSections().length; i++) { var s = k.getSections()[i]; if (s.hasOnlyAir() || !s.getStates().maybeHas(b -> want.contains(b.getBlock())) || ++looked > 200) continue; int y0 = net.minecraft.core.SectionPos.sectionToBlockCoord(k.getSectionYFromSectionIndex(i)), x0 = k.getPos().getMinBlockX(), z0 = k.getPos().getMinBlockZ();
                for (int n = 0; n < 4096; n++) { int a = n & 15, b = n >> 4 & 15, y = n >> 8; if (!want.contains(s.getBlockState(a, y, b).getBlock())) continue; double d = Math.pow(x0 + a - p.getX(), 2) + Math.pow(z0 + b - p.getZ(), 2); if (d >= near) continue; BlockPos q = new BlockPos(x0 + a, y0 + y, z0 + b); if (!inside(l, q, 7)) { near = d; best = q; } } } } }
        return best;
    }
    /** The way out that ends closest to this spot */
    static BlockPos toward(LocalPlayer p, BlockPos to) {
        double x = to.getX() - p.getX(), z = to.getZ() - p.getZ(), d = Math.max(1, Math.hypot(x, z)); for (double r = 4; r < d; r += 2) { BlockPos q = BlockPos.containing(p.getX() + x / d * r, p.getY(), p.getZ() + z / d * r); if (!inside(p.level(), q, 7)) return BlockPos.containing(p.getX() + x / d * Math.min(d, r + 6), p.getY(), p.getZ() + z / d * Math.min(d, r + 6)); } return to;
    }
    static BlockPos out(LocalPlayer p, Home.Spot toward) {
        if (System.currentTimeMillis() - triedAt > 300_000) tries = 0; triedAt = System.currentTimeMillis();
        String d = p.level().dimension().location().toString(); int n = tries++, far = 14 + 40 * (n / 4); List<BlockPos> l = new ArrayList<>();
        for (int k = 0; k < 8; k++) { double a = Math.PI / 4 * k; for (int r = 4; r < 600; r += 4) { double x = p.getX() + Math.cos(a) * r, z = p.getZ() + Math.sin(a) * r; boolean in = false; for (Area q : plotted()) in |= q.has(d, x, (q.a.getY() + q.b.getY()) / 2.0, z, 8); in |= inside(p.level(), BlockPos.containing(x, p.getY(), z), 7); if (!in) { l.add(BlockPos.containing(p.getX() + Math.cos(a) * (r + far), p.getY(), p.getZ() + Math.sin(a) * (r + far))); break; } } }
        if (l.isEmpty()) return p.blockPosition().offset(120, 0, 0);
        l.sort(Comparator.comparingDouble(b -> { double v = Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ()); if (toward != null && toward.dim().equals(d) && !toward.near(p, 40)) v += 0.6 * Math.hypot(b.getX() - toward.pos().getX(), b.getZ() - toward.pos().getZ()); return v; }));
        return l.get(n % l.size());
    }
    /** An admin can step outside when there's no way on foot: onto the ground above that place. */
    static void jump(LocalPlayer p, BlockPos b) { p.connection.sendCommand("execute positioned " + b.getX() + " 0 " + b.getZ() + " positioned over motion_blocking_no_leaves run tp @s ~0.5 ~ ~0.5"); }

    // ---------------------------------------------------------------- doors

    /** Doors, gates and trapdoors it opened, to close once it's through */
    private static final Map<BlockPos, Integer> open = new HashMap<>(); private static final Map<BlockPos, Boolean> state = new HashMap<>(); static int closed;
    private static Boolean isOpen(net.minecraft.world.level.block.state.BlockState s) { return (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof TrapDoorBlock) && s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN) ? s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN) : null; }
    static void doors(LocalPlayer p) {
        if (!Fighter.DOORS.get()) { open.clear(); state.clear(); return; }
        boolean bot = Shift.on || Shift.busy() || Trip.on() || BaritoneLink.working(); if (!bot && open.isEmpty()) { state.clear(); return; }
        if (bot) {
            Map<BlockPos, Boolean> now = new HashMap<>();
            for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-5, -1, -5), p.blockPosition().offset(5, 2, 5))) {
                var s = p.level().getBlockState(q); Boolean o = isOpen(s); if (o == null || s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) continue;
                BlockPos b = q.immutable(); now.put(b, o); if (o && Boolean.FALSE.equals(state.get(b)) && !(s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED) && s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED))) open.put(b, tick);
            }
            state.clear(); state.putAll(now);
        }
        if (open.isEmpty() || p.containerMenu != p.inventoryMenu || p.isUsingItem()) return;
        for (var i = open.entrySet().iterator(); i.hasNext(); ) {
            var e = i.next(); BlockPos b = e.getKey(); Boolean o = isOpen(p.level().getBlockState(b)); int age = tick - e.getValue();
            if (o == null || !o || age > 1200) { i.remove(); continue; }
            AABB box = new AABB(b).expandTowards(0, 1, 0); double d = p.getEyePosition().distanceTo(Vec3.atCenterOf(b));
            if (age < 6 || p.getBoundingBox().intersects(box.inflate(0.35, 0, 0.35)) || d > 4.4) continue;
            // still on the way to it: wait until it's behind, or it was opened for nothing
            Vec3 v = p.getDeltaMovement().multiply(1, 0, 1), to = Vec3.atCenterOf(b).subtract(p.position()).multiply(1, 0, 1); if (v.lengthSqr() > 0.002 && v.dot(to) > 0 && age < 60 || v.lengthSqr() <= 0.002 && age < 40) continue;
            if (!p.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box, x -> x != p).isEmpty()) continue; // somebody else is coming through
            Vec3 at = p.level().getBlockState(b).getShape(p.level(), b).isEmpty() ? Vec3.atCenterOf(b) : p.level().getBlockState(b).getShape(p.level(), b).bounds().getCenter().add(Vec3.atLowerCornerOf(b));
            Vec3 n = p.getEyePosition().subtract(at); boolean sneak = p.isShiftKeyDown(); if (sneak && !p.getMainHandItem().isEmpty()) continue;
            Minecraft.getInstance().gameMode.useItemOn(p, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(at, net.minecraft.core.Direction.getNearest(n.x, n.y, n.z), b, false)); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            state.put(b, false); i.remove(); closed++; return;
        }
    }
    static void newWorld() { if (held) { held = true; want = false; apply(null, false); } held = want = told = false; fine.clear(); placed.clear(); Inside.reset(); open.clear(); state.clear(); tries = 0; corner = null; }

    // ---------------------------------------------------------------- plotting

    static BlockPos corner; private static String cornerDim = ""; static long shown;
    static boolean showing() { return corner != null || System.currentTimeMillis() - shown < 60_000; }
    /** No more lines, and a first corner that was waiting for the second one is off again */
    static void hide() { shown = 0; corner = null; }
    /** First press: one corner. Second press: the opposite one. */
    static String corner(LocalPlayer p) {
        String d = p.level().dimension().location().toString(); shown = System.currentTimeMillis();
        if (corner == null || !d.equals(cornerDim)) { corner = p.blockPosition(); cornerDim = d; return "First corner is here. Walk to the opposite corner and press it again."; }
        BlockPos a = corner, b = p.blockPosition(); corner = null; Area x = Area.of(d, a, b);
        x = new Area(d, x.a().below(4), x.b().above(8)); add(x); return "Saved: " + x.nice() + ". I won't dig in there.";
    }
    static String around(LocalPlayer p) { String d = p.level().dimension().location().toString(); add(new Area(d, p.blockPosition().offset(-12, -5, -12), p.blockPosition().offset(12, 9, 12))); return "Added the 25 blocks around you."; }
    static void draw(net.neoforged.neoforge.client.event.RenderLevelStageEvent e) {
        var mc = Minecraft.getInstance(); var p = mc.player; if (p == null || e.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || System.currentTimeMillis() - shown > 60_000 && corner == null) return;
        String d = p.level().dimension().location().toString(); var c = e.getCamera().getPosition(); var src = mc.renderBuffers().bufferSource(); var pose = e.getPoseStack(); pose.pushPose(); pose.translate(-c.x, -c.y, -c.z); var v = src.getBuffer(net.minecraft.client.renderer.RenderType.lines());
        for (Area a : areas()) if (a.dim.equals(d)) net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, v, a.a.getX(), a.a.getY(), a.a.getZ(), a.b.getX() + 1, a.b.getY() + 1, a.b.getZ() + 1, 0.61f, 0.36f, 1, 1);
        if (corner != null && d.equals(cornerDim)) { Area a = Area.of(d, corner, p.blockPosition()); net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, v, a.a.getX(), a.a.getY() - 4, a.a.getZ(), a.b.getX() + 1, a.b.getY() + 9, a.b.getZ() + 1, 1, 0.82f, 0.5f, 1); }
        pose.popPose(); src.endBatch(net.minecraft.client.renderer.RenderType.lines());
    }
}
