package dev.vanta;

import java.io.IOException;
import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Finds every dark spot around home where a mob could turn up, and puts torches there. The torches are one big blueprint, so Build makes, brings and places them. */
final class Lights {
    private static BlockPos center; private static String dim = ""; private static int range, round, placed; private static boolean on, began;
    static boolean waiting() { return on; }
    static void stop() { on = false; }

    /** Places somebody can walk to from here, out to r blocks. Closed-off caves below don't count. */
    private static List<BlockPos> walk(Level l, BlockPos c, int r) {
        List<BlockPos> out = new ArrayList<>(); Deque<BlockPos> q = new ArrayDeque<>(); Set<BlockPos> had = new HashSet<>(); for (BlockPos b : BlockPos.betweenClosed(c.offset(-2, -2, -2), c.offset(2, 2, 2))) if (stands(l, b)) { q.add(b.immutable()); had.add(b.immutable()); }
        while (!q.isEmpty() && out.size() < 40_000) { BlockPos b = q.poll(); out.add(b); for (Direction d : Direction.Plane.HORIZONTAL) for (int y = 1; y >= -3; y--) { BlockPos n = b.relative(d).above(y); if (Math.abs(n.getX() - c.getX()) > r || Math.abs(n.getZ() - c.getZ()) > r || Math.abs(n.getY() - c.getY()) > 24 || !l.isLoaded(n)) continue; if (had.contains(n)) break; if (!stands(l, n)) continue; had.add(n); q.add(n); break; } }
        return out;
    }
    private static boolean open(Level l, BlockPos b) { BlockState s = l.getBlockState(b); return s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock || s.getCollisionShape(l, b).isEmpty() && s.getFluidState().isEmpty(); }
    private static boolean stands(Level l, BlockPos b) { return open(l, b) && open(l, b.above()) && !l.getBlockState(b.below()).getCollisionShape(l, b.below()).isEmpty(); }
    private static boolean dark(Level l, BlockPos b) { BlockPos u = b.below(); BlockState s = l.getBlockState(b); return l.getBrightness(LightLayer.BLOCK, b) == 0 && l.getBlockState(u).isValidSpawn(l, u, EntityType.ZOMBIE) && !s.isSignalSource() && !(s.getBlock() instanceof BaseRailBlock) && !(s.getBlock() instanceof DoorBlock); }
    static List<BlockPos> dark(Level l, BlockPos c, int r) { return walk(l, c, r).stream().filter(b -> dark(l, b)).toList(); }
    private static boolean fits(Level l, BlockPos b) {
        BlockState s = l.getBlockState(b); if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty()) || !Blocks.TORCH.defaultBlockState().canSurvive(l, b)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) if (l.getBlockState(b.relative(d)).getBlock() instanceof DoorBlock) return false; return true;
    }
    /** Where the torches go: each one where it reaches the most dark spots that are still left */
    static List<BlockPos> torches(Level l, List<BlockPos> dark) {
        Set<BlockPos> left = new LinkedHashSet<>(dark); List<BlockPos> out = new ArrayList<>(); int reach = 9;
        while (!left.isEmpty() && out.size() < 400) { BlockPos a = left.iterator().next(), best = null; int top = 0;
            for (BlockPos b : left) { if (b.distManhattan(a) > 5 || !fits(l, b)) continue; int n = 0; for (BlockPos q : left) if (q.distManhattan(b) <= reach) n++; if (n > top) { top = n; best = b; } }
            if (best == null) { left.remove(a); continue; } out.add(best); BlockPos t = best; left.removeIf(q -> q.distManhattan(t) <= reach); }
        return out;
    }
    static String start(LocalPlayer p, int r) {
        if (!Home.set() || Home.chests().isEmpty()) return "Set your home and add a chest on the Work page first."; if (BaritoneLink.guessing() || !BaritoneLink.installed()) return "I need the \"api\" version of Baritone for this.";
        if (Build.active() || Build.until > 0) return "I'm building something. Stop that first."; if (!Home.spot().here(p) || !Home.spot().near(p, 100)) return "Come home first, so I can see what's dark.";
        center = p.blockPosition(); dim = p.level().dimension().location().toString(); range = Math.max(8, Math.min(64, r)); round = placed = 0; List<BlockPos> d = dark(p.level(), center, range); if (d.isEmpty()) return "There's no dark spot within " + range + " blocks that I can walk to."; on = true; began = false;
        if (Shift.on) Routine.quietly(() -> Shift.stop("Stopped, to put up lights.")); return "I see " + d.size() + " dark spots within " + range + " blocks. " + torches(p.level(), d).size() + " torches should do.";
    }
    static void tick(LocalPlayer p) {
        if (!on || p.tickCount % 20 != 13 || Shift.on || Shift.busy() || Trip.on() || Build.until > 0 || !p.isAlive() || !Craft.ready()) return;
        if (!p.level().dimension().location().toString().equals(dim) || !p.level().isLoaded(center)) { on = false; return; }
        List<BlockPos> d = dark(p.level(), center, range), t = torches(p.level(), d);
        if (t.isEmpty() || round >= 4) { on = false; Fighter.say(d.isEmpty() ? "Nothing is dark any more within " + range + " blocks. " + placed + " torches." : placed + " torches are up. " + d.size() + (d.size() == 1 ? " dark spot is" : " dark spots are") + " left where no torch fits."); return; }
        round++; placed += t.size(); BlockPos lo = t.get(0), hi = lo; for (BlockPos b : t) { lo = new BlockPos(Math.min(lo.getX(), b.getX()), Math.min(lo.getY(), b.getY()), Math.min(lo.getZ(), b.getZ())); hi = new BlockPos(Math.max(hi.getX(), b.getX()), Math.max(hi.getY(), b.getY()), Math.max(hi.getZ(), b.getZ())); }
        Build.Print b = new Build.Print("the lights", hi.getX() - lo.getX() + 1, hi.getY() - lo.getY() + 1, hi.getZ() - lo.getZ() + 1); Arrays.fill(b.at, b.kind(Blocks.STRUCTURE_VOID.defaultBlockState())); int k = b.kind(Blocks.TORCH.defaultBlockState()); for (BlockPos q : t) b.set(q.getX() - lo.getX(), q.getY() - lo.getY(), q.getZ() - lo.getZ(), k); b.sink = Math.max(0, Math.min(b.h - 1, center.getY() - lo.getY()));
        try { Build.Print r = Build.read(Mega.write(b, Report.folder().resolve("lights").resolve("lights.nbt")), b.name); if (r == null) throw new IOException(Build.problem); Build.at(r, new Home.Spot(dim, lo)); Routine.quietly(Shift::startBuild); if (!Shift.build) on = false; }
        catch (IOException | RuntimeException e) { on = false; RunLog.trouble("the plan for the lights", e); Fighter.say("I couldn't plan the lights. It's in the report."); }
    }
}
