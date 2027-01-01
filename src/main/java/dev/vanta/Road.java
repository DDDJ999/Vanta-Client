package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** Looks after itself away from home: puts down a table, makes what broke, takes the table along, and picks up wood it comes across. */
final class Road {
    private enum Step { NONE, PACK, TABLE, PLACE, OPEN, CRAFT, BREAK, COLLECT, WOOD }
    private static Step step = Step.NONE; private static BlockPos at; private static int time, rest, woodRest; private static boolean mine; private static BlockPos from; private static int had;

    static void reset() { step = Step.NONE; at = null; time = rest = woodRest = 0; mine = false; }
    static boolean opening() { return step == Step.PACK && Smith.pack != null || step == Step.OPEN || step == Step.CRAFT; }
    static boolean busy() { return step != Step.NONE; }
    private static void go(Step s) { step = s; time = 0; }
    private static void quit(LocalPlayer p, int wait) { if (p.containerMenu != p.inventoryMenu) p.closeContainer(); boolean wood = step == Step.WOOD; go(Step.NONE); at = null; mine = false; if (wood) woodRest = wait; else rest = wait; Fighter.setPause(false); Shift.again(p); }

    /** One tick. True while it's doing something, so that nothing else gets in between. */
    static boolean tick(LocalPlayer p) {
        if (rest > 0) rest--; if (woodRest > 0) woodRest--;
        if (step == Step.NONE) return !Shift.craft && !Shift.build && Fighter.ROAD.get() && !Base.near(p) && (begin(p) || wood(p));
        time++;
        if (step != Step.WOOD && time > 400) { if (step == Step.PACK) { Smith.pack = null; Pack.shut(p); quit(p, 6000); return true; } RunLog.add("Making gear took too long while at " + step); if (mine && step != Step.BREAK && step != Step.COLLECT) { if (p.containerMenu != p.inventoryMenu) p.closeContainer(); go(Step.BREAK); } else quit(p, 6000); return true; }
        switch (step) {
            case TABLE -> { Shift.note = "making a crafting table"; if (time % Lag.gap() == 0 && Smith.table(p)) { if (Gear.count(p, Items.CRAFTING_TABLE) > 0) go(Step.PLACE); else quit(p, 6000); } }
            case PACK -> { Shift.note = "making gear in my backpack"; if (Smith.pack == null) { var g = Pack.grid(p); if (g == null) return true; if (g.isEmpty()) { quit(p, 20); return true; } Smith.pack = g; return true; }
                if (p.containerMenu == p.inventoryMenu) { Pack.shut(p); Smith.pack = null; quit(p, 200); return true; } if (time > 6 && time % Lag.gap() == 0 && Smith.craft(p)) { Smith.pack = null; Pack.shut(p); quit(p, 200); } }
            case PLACE -> place(p);
            case OPEN -> open(p);
            case CRAFT -> {
                Shift.note = "making gear";
                if (!(p.containerMenu instanceof CraftingMenu)) { if (time > 20) go(mine ? Step.BREAK : Step.COLLECT); return true; }
                if (time > 6 && time % Lag.gap() == 0 && Smith.craft(p)) { p.closeContainer(); go(mine ? Step.BREAK : Step.COLLECT); }
            }
            case BREAK -> dig(p);
            case COLLECT -> { if (!mine || Gear.count(p, Items.CRAFTING_TABLE) > had || time > 60) quit(p, 200); }
            case WOOD -> chop(p);
            default -> { }
        }
        return true;
    }

    private static boolean begin(LocalPlayer p) {
        if (rest > 0 || p.tickCount % 20 != 0 || !p.onGround() || p.isInWater() || !Gear.handsFree(p) || Shift.hurting() || Gear.free(p) < 1) return false;
        if (!Smith.planRoad(p) || !Pack.crafts(p) && near(p) == null && Gear.count(p, Items.CRAFTING_TABLE) == 0 && Pack.kit(p, s -> s.is(Items.CRAFTING_TABLE) || s.is(net.minecraft.tags.ItemTags.LOGS)) > 0) { if (Smith.planRoad(p, true)) { Pack.fetch(); rest = 40; } else rest = 100; return false; }
        at = near(p); mine = at == null; if (mine && Pack.crafts(p)) { mine = false; BaritoneLink.command("cancel"); go(Step.PACK); return true; }
        if (mine && Gear.count(p, Items.CRAFTING_TABLE) == 0 && Kit.wood(p) < 4) { rest = 1200; RunLog.add("I could make gear here, but I have no crafting table and no wood"); return false; }
        BaritoneLink.command("cancel");
        go(!mine ? Step.OPEN : Gear.count(p, Items.CRAFTING_TABLE) > 0 ? Step.PLACE : Step.TABLE);
        return true;
    }
    private static int hoping;
    /** No tools left, but it can make one here in a moment, so there's no need to go home. */
    static boolean soon(LocalPlayer p) {
        if (!Fighter.ROAD.get() || rest > 100 || hoping > 30 || !Smith.planRoad(p, true) || !Pack.crafts(p) && near(p) == null && Gear.count(p, Items.CRAFTING_TABLE) + Pack.kit(p, s -> s.is(Items.CRAFTING_TABLE)) == 0 && Kit.wood(p) < 4) { hoping = 0; return false; }
        hoping++; rest = 0; return true;
    }
    private static boolean clear(LocalPlayer p, Vec3 to, BlockPos want) { var h = p.level().clip(new ClipContext(p.getEyePosition(), to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)); return h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(want); }
    /** Places right here where a block can go, with room to open it */
    static List<BlockPos> free(LocalPlayer p) {
        List<BlockPos> l = new ArrayList<>(); for (BlockPos b : BlockPos.withinManhattan(p.blockPosition(), 2, 1, 2)) {
            var under = b.below(); var l0 = p.level(); if (!l0.getBlockState(b).canBeReplaced() || !l0.getFluidState(b).isEmpty() || !l0.getBlockState(b.above()).getCollisionShape(l0, b.above()).isEmpty() || !l0.getBlockState(under).isFaceSturdy(l0, under, Direction.UP) || l0.getBlockState(under).hasBlockEntity() || p.getBoundingBox().inflate(0.05).intersects(new AABB(b)) || !clear(p, Vec3.atBottomCenterOf(b), under)) continue;
            if (l0.getEntities(p, new AABB(b), e -> e.blocksBuilding).isEmpty()) l.add(b.immutable()); } return l;
    }
    static BlockPos near(LocalPlayer p) {
        for (BlockPos b : BlockPos.withinManhattan(p.blockPosition(), 3, 2, 3)) if (p.level().getBlockState(b).is(Blocks.CRAFTING_TABLE) && clear(p, Vec3.atCenterOf(b), b)) return b.immutable();
        return null;
    }

    private static void place(LocalPlayer p) {
        Shift.note = "putting down a crafting table";
        if (at != null && p.level().getBlockState(at).is(Blocks.CRAFTING_TABLE)) { go(Step.OPEN); return; }
        if (time % 10 != 5) return;
        int s = -1; for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(Items.CRAFTING_TABLE)) { s = i; break; }
        if (s < 0) { quit(p, 1200); return; }
        if (s > 8) { Gear.click(p, p.inventoryMenu, s, 7, ClickType.SWAP); return; } // the server needs a moment, so place it next time round
        BlockPos spot = null; Vec3 top = null;
        for (BlockPos b : BlockPos.withinManhattan(p.blockPosition(), 2, 1, 2)) {
            var under = b.below(); Vec3 v = Vec3.atBottomCenterOf(b);
            if (!p.level().getBlockState(b).canBeReplaced() || !p.level().getFluidState(b).isEmpty() || !p.level().getBlockState(under).isFaceSturdy(p.level(), under, Direction.UP) || p.level().getBlockState(under).hasBlockEntity() || p.getBoundingBox().intersects(new AABB(b)) || !clear(p, v, under)) continue;
            if (!p.level().getEntities(p, new AABB(b), e -> e.blocksBuilding).isEmpty()) continue;
            spot = b.immutable(); top = v; break;
        }
        if (spot == null) { quit(p, 200); return; } // no room here: try again a little further on
        at = spot; had = Gear.count(p, Items.CRAFTING_TABLE) - 1;
        p.getInventory().selected = s; Fighter.look(p, top);
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(top, Direction.UP, at.below(), false)); p.swing(InteractionHand.MAIN_HAND);
    }
    private static void open(LocalPlayer p) {
        if (p.containerMenu instanceof CraftingMenu) { go(Step.CRAFT); return; }
        if (!p.level().getBlockState(at).is(Blocks.CRAFTING_TABLE)) { quit(p, 200); return; }
        if (time % 20 != 4) return;
        Vec3 c = Vec3.atCenterOf(at); Fighter.look(p, c); Vec3 d = p.getEyePosition().subtract(c);
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(c, Direction.getNearest(d.x, d.y, d.z), at, false));
    }
    private static void dig(LocalPlayer p) {
        Shift.note = "taking the table along";
        if (!p.level().getBlockState(at).is(Blocks.CRAFTING_TABLE)) { go(Step.COLLECT); return; }
        if (time < 4) return;
        if (time == 4) { int best = p.getInventory().selected; float v = 0; for (int i = 0; i < 9; i++) { float f = p.getInventory().getItem(i).getDestroySpeed(Blocks.CRAFTING_TABLE.defaultBlockState()); if (f > v) { v = f; best = i; } } p.getInventory().selected = best; }
        Vec3 c = Vec3.atCenterOf(at); Fighter.look(p, c); Vec3 d = p.getEyePosition().subtract(c);
        Minecraft.getInstance().gameMode.continueDestroyBlock(at, Direction.getNearest(d.x, d.y, d.z)); p.swing(InteractionHand.MAIN_HAND);
    }

    // ---------------------------------------------------------------- wood

    /** Logs or planks close by, underground, away from home and not part of anything lived in. */
    private static BlockPos timber(LocalPlayer p, int r) {
        BlockPos found = null;
        for (BlockPos b : BlockPos.withinManhattan(p.blockPosition(), r, 5, r)) {
            var s = p.level().getBlockState(b);
            if (found == null && (s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS)) && !Dig.guarded(s.getBlock())) found = b.immutable();
            if (s.getBlock() instanceof BedBlock || s.getBlock() instanceof DoorBlock || s.getBlock() instanceof AbstractFurnaceBlock || s.is(Blocks.CRAFTING_TABLE)) return null;
        }
        return found;
    }
    private static boolean wood(LocalPlayer p) {
        int want = Kit.woodWanted();
        if (want == 0 || woodRest > 0 || p.tickCount % 60 != 0 || Kit.wood(p) * 2 >= want || Gear.free(p) < 3 || Shift.hurting() || p.level().canSeeSky(p.blockPosition().above())) return false;
        Home.Spot h = Home.spot(); if (h != null && h.near(p, 64)) return false;
        BlockPos b = timber(p, 9); if (b == null) return false;
        var block = p.level().getBlockState(b).getBlock(); from = p.blockPosition(); had = Kit.wood(p);
        boolean log = p.level().getBlockState(b).is(BlockTags.LOGS);
        int have = p.getInventory().countItem(block.asItem()), more = Math.max(1, (want - Kit.wood(p)) / (log ? 4 : 1));
        Shift.note = "getting some wood"; go(Step.WOOD);
        BaritoneLink.command("mine " + Math.min(have + more, 64) + " " + BuiltInRegistries.BLOCK.getKey(block));
        return true;
    }
    private static void chop(LocalPlayer p) {
        Shift.note = "getting some wood";
        boolean enough = Kit.wood(p) >= Kit.woodWanted(), done = time > 60 && !BaritoneLink.working() || time > 900 || from.distSqr(p.blockPosition()) > 24 * 24 || time % 40 == 0 && timber(p, 12) == null;
        if (!enough && !done) return;
        if (Kit.wood(p) > had) RunLog.add("Picked up some wood on the way, enough for " + Kit.wood(p) + " planks");
        BaritoneLink.command("cancel"); quit(p, Kit.wood(p) > had ? 600 : 3600);
    }
}
