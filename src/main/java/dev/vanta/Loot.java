package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.vehicle.AbstractMinecartContainer;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.*;

/** Walks from loot chest to loot chest and empties them. Only ever walks between them; teleports are for going home with a full bag. */
final class Loot {
    private record Target(BlockPos pos, int cart) {}
    private static final Set<String> done = new HashSet<>();
    /** Couldn't get at these. After a break they get another chance. */
    private static final Set<String> gaveUp = new HashSet<>();
    private static Target at; private static BlockPos stand;
    private static int time, used, slot, empty, best, nothing;
    private static double near;
    static int chests, taken, left;
    static int left() { return left; }
    static BlockPos target() { return at == null ? null : at.pos; }

    static void reset(boolean again) { at = null; nothing = 0; if (!again) { chests = taken = left = 0; done.clear(); } else done.removeAll(gaveUp); gaveUp.clear(); missed.clear(); }
    /** Chests that couldn't be reached once. They get a second try when there's nothing else left, since the way in may be clear by then. */
    private static final Set<String> missed = new HashSet<>();
    /** In the middle of a chest */
    static boolean open() { return at != null && used > 0; }
    static void drop(LocalPlayer p) { at = null; stand = null; used = 0; }

    private static String key(LocalPlayer p, Target t) { return t.cart != 0 ? "cart " + t.cart : p.level().dimension().location() + " " + t.pos.toShortString(); }
    /** Lootr also has its own sand to brush, pots to break and a trophy. */
    static boolean opens(String lootr) { return lootr.contains("chest") || lootr.contains("barrel") || lootr.contains("shulker") || lootr.contains("inventory"); }
    private static boolean lootr() { return net.neoforged.fml.ModList.get().isLoaded("lootr"); }

    /** A chest worth opening. Lootr's own blocks are always loot; ordinary chests could be a player's. */
    static boolean chest(BlockState s) {
        var id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if (id.getPath().contains("trapped")) return false;
        if (id.getNamespace().equals("lootr")) return opens(id.getPath());
        if (lootr() && !Fighter.LOOT_ANY.get()) return false;
        Block b = s.getBlock();
        return b instanceof ChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock || s.is(net.neoforged.neoforge.common.Tags.Blocks.CHESTS) && !(b instanceof EnderChestBlock);
    }
    private static boolean cart(Entity e) { return e instanceof AbstractMinecartContainer && e.isAlive() && (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("lootr") || !lootr() || Fighter.LOOT_ANY.get()); }

    /** Everything unopened within range in the loaded world, nearest first. Never anything near home. */
    static List<BlockPos> scan(LocalPlayer p) { return targets(p).stream().map(Target::pos).toList(); }
    private static List<Target> targets(LocalPlayer p) {
        int r = Fighter.LOOT_RANGE.get(), c = (r >> 4) + 1; double far = (double) r * r;
        List<Target> out = new ArrayList<>(); Home.Spot home = Home.spot(), o = Shift.origin(); String dim = p.level().dimension().location().toString();
        java.util.function.Predicate<BlockPos> ok = b -> b.distSqr(p.blockPosition()) <= far && (home == null || !home.here(p) || home.pos().distSqr(b) > 64 * 64) && !Trouble.bad(new Home.Spot(dim, b)) && !Team.theirs(p, b)
            && (Fighter.RADIUS.get() == 0 || o == null || Math.hypot(o.pos().getX() - b.getX(), o.pos().getZ() - b.getZ()) <= Fighter.RADIUS.get());
        for (int x = -c; x <= c; x++) for (int z = -c; z <= c; z++) if (p.level().getChunkSource().getChunk((p.getBlockX() >> 4) + x, (p.getBlockZ() >> 4) + z, ChunkStatus.FULL, false) instanceof LevelChunk l)
            for (BlockPos b : l.getBlockEntities().keySet()) { Target t = new Target(b.immutable(), 0); if (chest(l.getBlockState(b)) && ok.test(b) && !done.contains(key(p, t))) out.add(t); }
        for (Entity e : ((net.minecraft.client.multiplayer.ClientLevel) p.level()).entitiesForRendering()) if (cart(e) && ok.test(e.blockPosition())) { Target t = new Target(e.blockPosition(), e.getId()); if (!done.contains(key(p, t))) out.add(t); }
        if (!missed.isEmpty()) { List<Target> first = out.stream().filter(x -> !missed.contains(key(p, x))).toList(); if (!first.isEmpty()) out = new ArrayList<>(first); }
        out.sort(Comparator.comparingDouble(t -> { double dy = (t.pos.getY() - p.getY()) * 2; return Math.pow(t.pos.getX() - p.getX(), 2) + dy * dy + Math.pow(t.pos.getZ() - p.getZ(), 2); }));
        return out;
    }

    /** One tick of looting. Returns why it's finished, or null. */
    static String tick(LocalPlayer p) {
        if (at == null) {
            if (p.containerMenu != p.inventoryMenu) return null; // the player is looking at something
            if (nothing % 10 != 0) { nothing++; return null; } // nothing in sight: twice a second is enough
            var l = targets(p); left = l.size();
            if (l.isEmpty()) { if (++nothing < 40) return null; return chests == 0 ? "I can't see any loot chests within " + Fighter.LOOT_RANGE.get() + " blocks." : "I emptied " + chests + (chests == 1 ? " chest" : " chests") + " and there are no more within " + Fighter.LOOT_RANGE.get() + " blocks."; }
            nothing = 0; prying = 0; at = l.get(0); time = used = slot = empty = best = 0; near = 1e9; stand = null; skip = false;
            Shift.note = "walking to a chest, " + left + " to go"; walk(p);
            return null;
        }
        time++;
        Entity cart = at.cart == 0 ? null : p.level().getEntity(at.cart);
        if (at.cart != 0 ? cart == null : !chest(p.level().getBlockState(at.pos))) { finish(p, false); return null; }
        Vec3 mid = cart != null ? cart.getBoundingBox().getCenter() : aim(p);
        if (used == 0) {
            double d = p.getEyePosition().distanceTo(mid);
            if (d < near - 1) { near = d; best = time; }
            if (d < 4.2 && p.onGround() && sees(p, mid)) {
                BlockPos lid = cart != null ? null : lid(p);
                if (lid != null) return pry(p, lid);
                BaritoneLink.command("cancel");
                if (!Gear.handsFree(p) || p.isShiftKeyDown()) return null;
                Fighter.look(p, mid);
                p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
                var g = Minecraft.getInstance().gameMode;
                if (cart != null) g.interact(p, cart, InteractionHand.MAIN_HAND);
                else { Direction s = Direction.getNearest(p.getEyePosition().x - mid.x, p.getEyePosition().y - mid.y, p.getEyePosition().z - mid.z); g.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(mid, s, at.pos, false)); }
                p.swing(InteractionHand.MAIN_HAND);
                used = time; Shift.note = "opening a chest";
                return null;
            }
            // no closer for a while: try again, then leave it
            if (time - best > 500) { RunLog.add("Couldn't get to the chest at " + at.pos.toShortString()); finish(p, false); return null; }
            if (time % 40 == 0 && !BaritoneLink.working() || time % 300 == 0) walk(p);
            return null;
        }
        if (p.containerMenu == p.inventoryMenu) { if (time - used > 40 + 5 * Lag.gap()) { RunLog.add("The chest at " + at.pos.toShortString() + " won't open"); finish(p, false); } return null; }
        Shift.note = "emptying a chest";
        if (!Storage.ready(p)) return null;
        if (time % Lag.gap() != 0) return null;
        var m = p.containerMenu;
        for (; slot < m.slots.size(); slot++) {
            Slot s = m.slots.get(slot); ItemStack i = s.getItem();
            if (s.container == p.getInventory() || i.isEmpty() || !s.mayPickup(p) || Shift.bad(i)) continue;
            if (!fits(p, i)) { p.closeContainer(); drop(p); return "full"; }
            int n = i.getCount();
            Gear.click(p, m, s.index, 0, ClickType.QUICK_MOVE);
            taken += Math.max(0, n - s.getItem().getCount());
            slot++; empty = 0;
            return null;
        }
        // the server may still be filling the screen, so look once more before leaving
        if (empty++ < 5) { slot = 0; return null; }
        finish(p, true);
        return null;
    }
    private static boolean fits(LocalPlayer p, ItemStack i) { if (Gear.free(p) > 1) return true; for (ItemStack s : p.getInventory().items) if (ItemStack.isSameItemSameComponents(s, i) && s.getCount() < s.getMaxStackSize()) return true; return false; }
    private static void finish(LocalPlayer p, boolean ok) {
        if (ok || skip || !missed.add(key(p, at))) { done.add(key(p, at)); if (!ok) gaveUp.add(key(p, at)); } if (ok) { chests++; RunLog.add("Emptied the chest at " + at.pos.toShortString()); }
        if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        BaritoneLink.command("cancel"); drop(p);
    }
    /** The part of the chest that can be seen from here, or else its middle */
    private static Vec3 aim(LocalPlayer p) {
        Vec3 c = Vec3.atCenterOf(at.pos);
        if (sees(p, c)) return c;
        for (Vec3 o : new Vec3[]{new Vec3(0, 0.36, 0), new Vec3(0.42, 0, 0), new Vec3(-0.42, 0, 0), new Vec3(0, 0, 0.42), new Vec3(0, 0, -0.42), new Vec3(0.3, 0.36, 0.3), new Vec3(-0.3, 0.36, -0.3), new Vec3(0.3, 0.36, -0.3), new Vec3(-0.3, 0.36, 0.3)}) if (sees(p, c.add(o))) return c.add(o);
        return c;
    }
    private static boolean sees(LocalPlayer p, Vec3 v) { var h = p.level().clip(new ClipContext(p.getEyePosition(), v, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)); return h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(at.pos) || at.cart != 0 && h.getLocation().distanceTo(v) < 1; }
    private static void walk(LocalPlayer p) {
        BlockPos b = at.pos, go = null;
        for (Direction d : Direction.Plane.HORIZONTAL) for (int down = 0; down < 2 && go == null; down++) { BlockPos s = b.relative(d).below(down); if (open(p, s) && open(p, s.above()) && p.level().getBlockState(s.below()).isFaceSturdy(p.level(), s.below(), Direction.UP)) go = s; }
        if (go == null && at.cart == 0 && effort(p, b.above()) > 100) { // buried under a spawner or something hard: dig in from the easiest side
            double least = 1e8;
            for (Direction d : Direction.Plane.HORIZONTAL) { BlockPos s = b.relative(d); if (!p.level().getBlockState(s.below()).isFaceSturdy(p.level(), s.below(), Direction.UP)) continue; double e = effort(p, s) + effort(p, s.above()) + Math.sqrt(s.distSqr(p.blockPosition())); if (e < least) { least = e; go = s; } }
        }
        if (go == null) go = at.cart != 0 ? b : b.above(); // buried: dig down to it
        stand = go;
        BaritoneLink.command("goto " + go.getX() + " " + go.getY() + " " + go.getZ());
    }
    /** How many ticks it takes to dig a block with the best tool in the bag. Huge for what can't or shouldn't be dug on the way in. */
    private static double effort(LocalPlayer p, BlockPos b) {
        BlockState s = p.level().getBlockState(b); if (open(p, b)) return 0;
        float hard = s.getDestroySpeed(p.level(), b); if (hard < 0 || s.getBlock() instanceof SpawnerBlock || s.hasBlockEntity() || !p.level().getFluidState(b).isEmpty()) return 1e9;
        return speed(p, s, hard, tool(p, s));
    }
    private static double speed(LocalPlayer p, BlockState s, float hard, int slot) { ItemStack i = slot < 0 ? ItemStack.EMPTY : p.getInventory().getItem(slot); boolean right = !s.requiresCorrectToolForDrops() || i.isCorrectToolForDrops(s); return hard * (right ? 30 : 100) / Math.max(1, i.getDestroySpeed(s)); }
    /** The hotbar slot with the fastest working tool for it, or -1 */
    private static int tool(LocalPlayer p, BlockState s) { int at = -1; double top = 1; for (int i = 0; i < 9; i++) { ItemStack x = p.getInventory().getItem(i); if (!x.isDamageableItem() || !Gear.works(x)) continue; double v = x.getDestroySpeed(s) + (x.isCorrectToolForDrops(s) ? 0.5 : 0); if (v > top) { top = v; at = i; } } return at; }
    /** The solid block that keeps the lid of a chest shut, over either half of it, or null. Barrels and shulker boxes don't mind. */
    private static BlockPos lid(LocalPlayer p) {
        BlockState s = p.level().getBlockState(at.pos); if (!(s.getBlock() instanceof ChestBlock)) return null;
        List<BlockPos> over = new ArrayList<>(List.of(at.pos.above())); if (s.hasProperty(ChestBlock.TYPE) && s.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) over.add(at.pos.relative(ChestBlock.getConnectedDirection(s)).above());
        for (BlockPos b : over) if (p.level().getBlockState(b).isRedstoneConductor(p.level(), b)) return b;
        return null;
    }
    private static int prying; private static boolean skip; // no use trying again
    /** Digs away what lies on the lid. */
    private static String pry(LocalPlayer p, BlockPos b) {
        BlockState s = p.level().getBlockState(b); float hard = s.getDestroySpeed(p.level(), b); int slot = tool(p, s); Vec3 c = Vec3.atCenterOf(b); var h = p.level().clip(new ClipContext(p.getEyePosition(), c, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        if (hard < 0 || speed(p, s, hard, slot) > 600 || ++prying > 900 || !(s.getBlock() instanceof SpawnerBlock) && s.hasBlockEntity()) { RunLog.add("The chest at " + at.pos.toShortString() + " can't open: " + s.getBlock().getName().getString() + " is on top of it"); skip = true; finish(p, false); return null; }
        if (h.getType() == HitResult.Type.BLOCK && !h.getBlockPos().equals(b)) { if (time % 40 == 0) { BlockPos g = stand != null ? stand : at.pos; BaritoneLink.command("goto " + g.getX() + " " + g.getY() + " " + g.getZ()); } return null; }
        if (prying == 1 || BaritoneLink.working()) BaritoneLink.command("cancel");
        if (!Gear.handsFree(p)) return null;
        Shift.note = "clearing the lid of a chest"; best = time;
        if (slot >= 0) p.getInventory().selected = slot;
        Fighter.look(p, h.getLocation());
        Minecraft.getInstance().gameMode.continueDestroyBlock(b, h.getType() == HitResult.Type.BLOCK ? h.getDirection() : Direction.UP); p.swing(InteractionHand.MAIN_HAND);
        return null;
    }
    private static boolean open(LocalPlayer p, BlockPos b) { return p.level().getBlockState(b).getCollisionShape(p.level(), b).isEmpty() && p.level().getFluidState(b).isEmpty(); }
}
