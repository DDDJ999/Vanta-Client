package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/** Walking to and fro on the same few blocks looks busy, but gets nothing done. Standing still is Unstick's business, this is for the rest. */
final class Rut {
    static int WINDOW = 45; static int times; private static long last; private static final Deque<BlockPos> been = new ArrayDeque<>(); private static int had, digs;
    static void reset() { been.clear(); digs = 0; }
    static void newWorld() { reset(); times = 0; }
    /** What counts as getting something done: a kill, or anything more or less in the bag */
    private static int done(LocalPlayer p) { int n = Fighter.kills * 1000; boolean rubble = Gear.blocks(Shift.list()).stream().anyMatch(b -> Gear.BUILDING.contains(b.asItem()) || b == net.minecraft.world.level.block.Blocks.DEEPSLATE || b == net.minecraft.world.level.block.Blocks.GRASS_BLOCK); /* dirt put down and picked up again is no progress */ for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (Gear.BUILDING.contains(s.getItem()) && !rubble) s = ItemStack.EMPTY; n = n * 31 + (s.isEmpty() ? 0 : s.getItem().hashCode() * 7 + s.getCount()); } return n; }
    static boolean tick(LocalPlayer p) {
        if (!Shift.on || Shift.state != Shift.State.WORK || Shift.build && !Shift.craft || Shift.yard > 0 || Fighter.held || Hunt.waits() || Shift.pots > 0) { reset(); return false; }
        if (p.tickCount % 20 != 7) return false; int now = done(p); if (now != had || Fighter.fighting) { had = now; reset(); return false; }
        if (Dig.digging() != null && ++digs > WINDOW / 3) { reset(); return false; } // hard rock takes its time
        been.addLast(p.blockPosition()); if (been.size() < WINDOW) return false; if (been.size() > WINDOW) been.removeFirst();
        int x0 = 1 << 30, x1 = -x0, y0 = x0, y1 = -x0, z0 = x0, z1 = -x0; for (BlockPos b : been) { x0 = Math.min(x0, b.getX()); x1 = Math.max(x1, b.getX()); y0 = Math.min(y0, b.getY()); y1 = Math.max(y1, b.getY()); z0 = Math.min(z0, b.getZ()); z1 = Math.max(z1, b.getZ()); }
        if (x1 - x0 > 6 || z1 - z0 > 6 || y1 - y0 > 8) return false;
        reset(); if (System.currentTimeMillis() - last > 600_000) times = 0; last = System.currentTimeMillis(); times++; RunLog.add("I've been on the same few blocks for " + WINDOW + " seconds and got nothing done (" + times + ")");
        BaritoneLink.command("cancel"); if (times >= 3 && Shift.rescue(p, "I keep going round in circles")) { times = 0; return true; } if (Shift.hunt) Hunt.elsewhere(); else Shift.moveOn(p, "This leads nowhere"); return true;
    }
}
