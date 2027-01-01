package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.Tags;

/** Keeps an eye on digging: progress, blocks that come back, and ores the tools can't collect. */
final class Dig {
    private record Broken(BlockPos pos, BlockState was, int at) {}
    static int mined, sinceMined;
    private static int tick, returned, lastReturn;
    private static BlockPos at;
    private static BlockState was;
    private static BlockPos on; private static float done; private static boolean fresh; private static int hand;
    private static final Deque<Broken> broken = new ArrayDeque<>();
    private static final Set<Block> guarded = new HashSet<>();
    private record Mark(Home.Spot at, String name) {}
    private static final List<Mark> marked = new ArrayList<>();
    private static List<Block> ores;

    private static BlockPos touched; private static int touchedAt = -9;
    /** Every bit of digging passes through this event. Baritone digs without moving the crosshair and hides that it's digging, so nothing else can be trusted. */
    static void touch(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) {
        try {
        if (e.getAction() == net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.START) fresh = true;
        if (e.getEntity() == Minecraft.getInstance().player) { touched = e.getPos().immutable(); touchedAt = tick; }
        if (touched != null && touched.equals(e.getPos()) && !e.getLevel().getBlockState(touched).isAir()) { at = touched; was = e.getLevel().getBlockState(touched); }
        } catch (RuntimeException | LinkageError x) { Report.crashed(x); }
    }
    /** The block being dug right now, or null. */
    static BlockPos digging() { return tick - touchedAt <= 2 ? touched : null; }
    static boolean comingBack() { return returned > 0; }

    static void reset() { mined = sinceMined = returned = 0; at = touched = on = null; touchedAt = -9; done = 0; broken.clear(); marked.clear(); }
    static void newWorld() { reset(); guarded.clear(); hole = null; progress = 0; fresh = false; lastReturn = 0; was = null; }

    static void tick(LocalPlayer p) {
        tick++; sinceMined++;
        if (at != null && p.level().getBlockState(at) != was) {
            if (p.level().getBlockState(at).isAir()) { mined++; sinceMined = 0; if (Shift.on && Places.ore(was.getBlock()) && !was.is(net.minecraft.tags.BlockTags.COAL_ORES) && !was.is(net.minecraft.tags.BlockTags.IRON_ORES) && !was.is(net.minecraft.tags.BlockTags.COPPER_ORES) && !was.is(net.minecraft.tags.BlockTags.REDSTONE_ORES) && !was.is(net.minecraft.tags.BlockTags.LAPIS_ORES) && !was.is(net.minecraft.tags.BlockTags.GOLD_ORES)) Mood.rare(); broken.addLast(new Broken(at, was, tick)); }
            at = null;
        }
        // the client has dug all the way through, yet the block is still there
        if (at != null && tick - touchedAt <= 1) {
            if (!at.equals(on) || done < 0.95f && (fresh || p.getInventory().selected != hand)) { on = at; done = 0; } // starting over isn't the same as coming back
            else if (fresh && done >= 0.95f || done > 1.6f) { done = 0; returned++; lastReturn = tick; }
            done += Math.min(1, was.getDestroyProgress(p, p.level(), at)); hand = p.getInventory().selected;
        }
        else if (on != null && p.level().getBlockState(on).isAir()) { on = null; done = 0; }
        fresh = false;
        while (!broken.isEmpty() && tick - broken.peekFirst().at > 80) broken.removeFirst();
        for (var i = broken.iterator(); i.hasNext(); ) { Broken b = i.next(); if (Base.own(b.pos)) { if (tick - b.at > 4) i.remove(); continue; } if (tick - b.at > 4 && p.level().getBlockState(b.pos) == b.was) { i.remove(); returned++; lastReturn = tick; mined--; } }
        if (tick - lastReturn > 1200) returned = 0;
    }
    /** Several blocks in a row came back after breaking, as they do in somebody's claim. */
    static boolean claimed() { if (returned < 4) return false; returned = 0; return true; }

    /** Ores no carried tool can collect. Baritone mustn't dig through those on its way. */
    static void protect(LocalPlayer p) {
        if (ores == null) { ores = new ArrayList<>(); for (Block b : BuiltInRegistries.BLOCK) if (b.defaultBlockState().is(Tags.Blocks.ORES)) ores.add(b); }
        Set<Block> no = new HashSet<>(ores);
        Gear.mineable(p, ores).forEach(no::remove);
        if (!BaritoneLink.guessing()) {
            if (no.equals(guarded)) return;
            Set<Block> free = new HashSet<>(guarded); free.removeAll(no);
            Terrain.remove("blocksToDisallowBreaking", free);
            Terrain.add("blocksToDisallowBreaking", no);
        }
        guarded.clear(); guarded.addAll(no);
    }
    static boolean guarded(Block b) { return guarded.contains(b); }

    /** Marks such an ore on the map when it comes close, to come back with a better pickaxe. */
    static Set<Block> mark(LocalPlayer p) {
        Set<Block> seen = new HashSet<>();
        if (guarded.isEmpty()) return seen;
        for (BlockPos q : BlockPos.withinManhattan(p.blockPosition(), 8, 6, 8)) {
            BlockState s = p.level().getBlockState(q);
            if (s.isAir() || !guarded.contains(s.getBlock())) continue;
            seen.add(s.getBlock());
            Home.Spot here = new Home.Spot(p.level().dimension().location().toString(), q.immutable());
            String n = s.getBlock().getName().getString();
            if (marked.size() >= 40 || marked.stream().anyMatch(m -> m.name.equals(n) && m.at.dim().equals(here.dim()) && m.at.pos().distSqr(here.pos()) < 40 * 40)) continue;
            marked.add(new Mark(here, n));
            Waypoints.save("Later: " + n + " " + marked.size(), here, 0xFFC040); Find.later(here, n);
            RunLog.add("Needs a better pickaxe: " + n + " at " + here.nice()); if (marked.size() == 1) Fighter.say("I need a better pickaxe for " + n + ". I'll remember where I see some, under Find.");
        }
        return seen;
    }

    // ---------------------------------------------------------------- buried

    private static BlockPos hole; private static float progress;
    /** Digs out the block the player's head is stuck in. Talks to the server directly, so it works with a screen open or the window in the background. */
    static boolean digOut(LocalPlayer p) {
        BlockPos head = BlockPos.containing(p.getEyePosition());
        BlockState s = p.level().getBlockState(head);
        boolean stay = Base.inside(p.level(), head) && !(s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock); // the walls are made of stone too
        if (stay || !p.isInWall() || s.isAir() || s.hasBlockEntity() || Gear.hardness(s, p.level(), head) < 0 || !Gear.handsFree(p)) { if (hole != null) { hole = null; p.getInventory().selected = slotWas; } return false; }
        int best = p.getInventory().selected; float top = p.getInventory().getItem(best).getDestroySpeed(s);
        for (int i = 0; i < 9; i++) { float v = p.getInventory().getItem(i).getDestroySpeed(s); if (v > top && Gear.works(p.getInventory().getItem(i))) { top = v; best = i; } }
        if (!head.equals(hole)) {
            if (hole == null) { slotWas = p.getInventory().selected; Fighter.say("I'm buried in " + s.getBlock().getName().getString() + ", digging out."); }
            hole = head; progress = -1; p.getInventory().selected = best;
            return true;
        }
        if (p.getInventory().selected != best) { p.getInventory().selected = best; return true; }
        var act = net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK;
        if (progress < 0) { progress = 0; p.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(act, head, net.minecraft.core.Direction.UP)); return true; }
        progress += s.getDestroyProgress(p, p.level(), head);
        if (progress >= 1.1f) { p.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, head, net.minecraft.core.Direction.UP)); progress = -1; }
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        return true;
    }
    private static int slotWas;
}
