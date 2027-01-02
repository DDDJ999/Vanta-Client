package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.*;

/** Thinks about mobs before they arrive: spots spawners, and walls the player in while there's digging to do. */
final class Guard {
    enum Spawners { AVOID, BREAK, IGNORE, TAKE }
    private static int rest, step, old = -1; private static final Deque<BlockPos> todo = new ArrayDeque<>();
    static int walls;

    static void reset() { mine.clear(); gone.clear(); leave = 0; todo.clear(); rest = 0; old = -1; }

    /** Mobs that could come for the player, seen or not. */
    static List<LivingEntity> near(LocalPlayer p, double r) { return p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r, r * 0.6, r), e -> e != p && Fighter.hostile(e)); }

    static List<BlockPos> spawners(LocalPlayer p, int r) {
        List<BlockPos> out = new ArrayList<>(); int c = (r >> 4) + 1;
        for (int x = -c; x <= c; x++) for (int z = -c; z <= c; z++) if (p.level().getChunkSource().getChunk((p.getBlockX() >> 4) + x, (p.getBlockZ() >> 4) + z, ChunkStatus.FULL, false) instanceof LevelChunk l)
            for (var e : l.getBlockEntities().entrySet()) if ((e.getValue() instanceof SpawnerBlockEntity || e.getValue().getBlockState().getBlock() instanceof SpawnerBlock) && e.getKey().distSqr(p.blockPosition()) <= r * r) out.add(e.getKey());
        return out;
    }

    static boolean busy() { return !todo.isEmpty(); }
    /** Closes the gaps around the player. True while it's placing blocks. */
    static boolean wall(LocalPlayer p) {
        if (!Fighter.WALL.get() || Base.held()) return false;
        if (rest > 0) rest--;
        if (todo.isEmpty()) {
            if (rest > 0 || p.tickCount % 5 != 0 || !p.onGround() || !Gear.handsFree(p) || Dig.digging() == null) return false; // only while it stands and digs
            var l = near(p, 9);
            boolean shooter = l.stream().anyMatch(e -> e instanceof net.minecraft.world.entity.monster.RangedAttackMob && p.hasLineOfSight(e));
            if (l.size() < 2 && !shooter || !spawners(p, 12).isEmpty() && l.isEmpty()) return false;
            plan(p);
            if (todo.isEmpty()) { rest = 60; return false; }
            if (blocks(p) < todo.size()) { todo.clear(); rest = 200; return false; }
            old = p.getInventory().selected; step = 0; rest = 160; walls++;
            RunLog.add("Walling in, " + l.size() + " mobs close by");
        }
        // one block every other tick, never into a mob
        if (step++ % 2 != 0) return true;
        int s = slot(p);
        if (s < 0) { done(p); return false; }
        if (p.getInventory().selected != s) { p.getInventory().selected = s; return true; }
        BlockPos b = todo.poll();
        put(p, b);
        if (todo.isEmpty()) done(p);
        return true;
    }
    // ---------------------------------------------------------------- a shelter for when nobody's at the keyboard

    private static boolean hiding; private static long hidAt; static int shelters;
    private static List<BlockPos> around(BlockPos f) { List<BlockPos> l = new ArrayList<>(); for (Direction d : Direction.Plane.HORIZONTAL) { l.add(f.relative(d)); l.add(f.relative(d).above()); } l.add(f.above(2)); l.add(f.below()); return l; }
    /** Blocks on every side, over the head and under the feet */
    static boolean closed(LocalPlayer p) { for (BlockPos b : around(p.blockPosition())) if (p.level().getBlockState(b).getCollisionShape(p.level(), b).isEmpty()) return false; return true; }
    static boolean hiding() { return hiding; }
    static void unhide() { hiding = false; }
    /** Too many at once, or hurt: blocks go up all around. True while it's putting them there. */
    static boolean shelter(LocalPlayer p) {
        List<LivingEntity> l = near(p, 9); boolean hurt = p.getHealth() < p.getMaxHealth() * 0.6f; long now = System.currentTimeMillis();
        if (!hiding) { if (l.size() < 3 && !(hurt && !l.isEmpty())) return false; if (now - hidAt < 4000 || Base.held()) return false; stock(p); if (blocks(p) < 3) return false; hiding = true; hidAt = now; shelters++; RunLog.add("Taking cover from " + l.size() + " mobs, " + (int) p.getHealth() + " health"); }
        if (l.isEmpty() && !hurt && now - hidAt > 3000) { hiding = false; hidAt = now; return false; }
        if (closed(p)) return false; if (!p.onGround() || !Gear.handsFree(p)) return false; stock(p); int s = slot(p); if (s < 0) { hiding = false; hidAt = now + 20_000; return false; }
        BlockPos best = null; double top = 1e9; for (BlockPos b : around(p.blockPosition())) { if (!p.level().getBlockState(b).canBeReplaced() || !p.level().getEntitiesOfClass(LivingEntity.class, new AABB(b)).isEmpty() || against(p, b) == null) continue; double d = 9; for (LivingEntity e : l) d = Math.min(d, e.position().distanceTo(Vec3.atBottomCenterOf(b))); if (b.getY() > p.getBlockY() + 1) d += 1; if (d < top) { top = d; best = b; } }
        if (best == null) return false; // something stands in the gap: that one has to go first
        if (p.tickCount % 2 != 0) return true; if (p.getInventory().selected != s) { p.getInventory().selected = s; return true; } put(p, best); return true;
    }
    static boolean DEBUG; private static int snapRest; private static float hp; static int snaps;
    /** Something was shot at the player: blocks go up on that side at once. True on the tick it does. */
    static boolean snap(LocalPlayer p) {
        float h = p.getHealth(), lost = hp - h; hp = h; if (snapRest > 0) snapRest--; stock(p);
        if (!Fighter.WALL.get() || Base.held() || snapRest > 0 || p.isInWater() || p.getAbilities().flying || p.isFallFlying() || p.isPassenger() || !todo.isEmpty()) return false;
        Vec3 from = null, me = p.getEyePosition().subtract(0, 0.5, 0);
        for (var e : p.level().getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class, p.getBoundingBox().inflate(16))) {
            Vec3 v = e.tickCount < 2 ? e.getDeltaMovement() : e.position().subtract(e.xo, e.yo, e.zo); if (e.getOwner() == p || v.lengthSqr() < 0.04) continue;
            Vec3 to = me.subtract(e.position()); if (to.lengthSqr() < 1 || v.normalize().dot(to.normalize()) < 0.93) continue;
            if (p.level().clip(new net.minecraft.world.level.ClipContext(e.position(), me, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.BLOCK) continue; // something is in its way already
            from = v.scale(-1); break;
        }
        if (from == null && lost > 0.4f && p.getLastDamageSource() != null && p.getLastDamageSource().is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE) && p.getLastDamageSource().getEntity() != null) from = p.getLastDamageSource().getEntity().position().subtract(p.position());
        if (from == null || from.horizontalDistance() < 0.05) return false;
        Direction a = Direction.getNearest(from.x, 0, from.z), b = null; double x = Math.abs(from.x), z = Math.abs(from.z);
        if (Math.min(x, z) > 0.35 * Math.max(x, z)) b = a.getAxis() == Direction.Axis.X ? from.z > 0 ? Direction.SOUTH : Direction.NORTH : from.x > 0 ? Direction.EAST : Direction.WEST; // from a corner: both sides
        BlockPos f = p.blockPosition(); List<BlockPos> l = new ArrayList<>(List.of(f.relative(a), f.relative(a).above())); if (b != null) { l.add(f.relative(b)); l.add(f.relative(b).above()); l.add(f.relative(a).relative(b)); l.add(f.relative(a).relative(b).above()); }
        if (from.y > from.horizontalDistance()) l.add(f.above(2));
        l.removeIf(q -> !p.level().getBlockState(q).canBeReplaced() || !p.level().getEntitiesOfClass(LivingEntity.class, new AABB(q)).isEmpty());
        int had = p.getInventory().selected, n = 0;
        for (BlockPos q : l) { int s = slot(p); if (s < 0) break; if (against(p, q) == null) continue; p.getInventory().selected = s; put(p, q); n++; }
        p.getInventory().selected = had; if (n == 0) return false;
        snapRest = 8; snaps++; if (DEBUG) System.out.println("[AUTOTEST] snap t" + p.tickCount + " at " + p.position() + " from " + from + " sides " + a + " " + b + " placed " + n + " of " + l + " lost " + lost); if (snaps % 10 == 1) RunLog.add("Shot at from the " + a.getName() + ", put up " + n + " blocks"); return true;
    }
    /** Keeps a stack of building blocks in the hotbar, taken from the rest of the bag. */
    private static void stock(LocalPlayer p) {
        if (!Fighter.WALL.get() || p.tickCount % 40 != 0 || blocks(p) >= 8 || !Gear.handsFree(p)) return; int to = -1;
        for (int i = 8; i >= 0; i--) { ItemStack s = p.getInventory().getItem(i); if (s.isEmpty() || Gear.BUILDING.contains(s.getItem())) { to = i; break; } } if (to < 0) return;
        for (int i = 9; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (Gear.BUILDING.contains(s.getItem()) && s.getCount() >= 8) { Gear.click(p, p.inventoryMenu, i, to, ClickType.SWAP); return; } }
    }
    /** Two blocks between the player and an archer it can't get to. True while placing them. */
    static boolean cover(LocalPlayer p, LivingEntity from) {
        if (todo.isEmpty()) {
            if (!Fighter.WALL.get() || Base.held() || rest > 0 || !p.onGround() || !Gear.handsFree(p) || blocks(p) < 2) { if (rest > 0) rest--; return false; }
            Direction d = Direction.getNearest(from.getX() - p.getX(), 0, from.getZ() - p.getZ()); BlockPos f = p.blockPosition();
            for (BlockPos b : new BlockPos[]{f.relative(d), f.relative(d).above()}) if (p.level().getBlockState(b).canBeReplaced()) todo.add(b);
            if (from.getY() > p.getY() + 4) todo.add(f.above(2));
            if (todo.isEmpty()) return false;
            old = p.getInventory().selected; step = 0; rest = 100; walls++;
        }
        if (step++ % 2 != 0) return true;
        int s = slot(p); if (s < 0) { done(p); return false; }
        if (p.getInventory().selected != s) { p.getInventory().selected = s; return true; }
        put(p, todo.poll()); if (todo.isEmpty()) { done(p); return false; }
        return true;
    }
    private static void done(LocalPlayer p) { todo.clear(); if (old >= 0) p.getInventory().selected = old; old = -1; }
    private static void plan(LocalPlayer p) {
        BlockPos f = p.blockPosition(), dig = Dig.digging();
        List<BlockPos> l = new ArrayList<>();
        for (Direction d : Direction.Plane.HORIZONTAL) { l.add(f.relative(d)); l.add(f.relative(d).above()); }
        l.add(f.above(2));
        for (BlockPos b : l) if (!b.equals(dig) && p.level().getBlockState(b).canBeReplaced() && p.level().getEntitiesOfClass(LivingEntity.class, new AABB(b)).isEmpty() && against(p, b) != null) todo.add(b);
    }
    private static Direction against(LocalPlayer p, BlockPos b) {
        for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP}) { BlockState s = p.level().getBlockState(b.relative(d)); if (!s.canBeReplaced() && !s.hasBlockEntity() && s.isFaceSturdy(p.level(), b.relative(d), d.getOpposite())) return d; }
        return null;
    }
    private static void put(LocalPlayer p, BlockPos b) {
        Direction d = against(p, b);
        if (d == null || !p.level().getBlockState(b).canBeReplaced()) return;
        BlockPos on = b.relative(d); Vec3 at = Vec3.atCenterOf(on).add(Vec3.atLowerCornerOf(d.getOpposite().getNormal()).scale(0.5));
        Fighter.look(p, at);
        p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(at, d.getOpposite(), on, false)); mine.add(b.immutable()); quiet = 0; spent = 0;
        p.swing(InteractionHand.MAIN_HAND);
    }
    private static int blocks(LocalPlayer p) { int n = 0; for (int i = 0; i < 9; i++) if (Gear.BUILDING.contains(p.getInventory().getItem(i).getItem())) n += p.getInventory().getItem(i).getCount(); return n; }
    private static int slot(LocalPlayer p) { for (int i = 0; i < 9; i++) if (Gear.BUILDING.contains(p.getInventory().getItem(i).getItem())) return i; return -1; }

    // ---------------------------------------------------------------- and away again

    /** The blocks it put up against arrows. Out in the open they'd stay there for good. */
    private static final Set<BlockPos> mine = new LinkedHashSet<>(); private static int quiet, spent; static int tidied; private static final Map<BlockPos, Long> gone = new HashMap<>(); private static long leave;
    /** What it climbed up on: once nothing it's after is left around here, that goes as well */
    private static void tower(LocalPlayer p) {
        long now = System.currentTimeMillis(); gone.values().removeIf(t -> now - t > 90_000); if (now < leave) return;
        for (BlockPos b : gone.keySet()) if (Gear.BUILDING.contains(p.level().getBlockState(b).getBlock().asItem())) { gone.clear(); mine.clear(); leave = now + 5 * 60_000; RunLog.add("Baritone still needs the blocks I was clearing away, so I'm leaving them"); return; } // or they'd put it there and take it away for ever
        if (BaritoneLink.path().stream().anyMatch(q -> q.closerThan(p.blockPosition(), 7) && q.getY() > p.getBlockY() + 1)) return; // it's still climbing
        List<BlockPos> l = new ArrayList<>(); for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-4, -4, -4), p.blockPosition().offset(4, 4, 4))) if (Base.own(b) && Gear.BUILDING.contains(p.level().getBlockState(b).getBlock().asItem())) l.add(b.immutable()); if (l.isEmpty()) return;
        List<net.minecraft.world.level.block.Block> want = Gear.blocks(Shift.list()); for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-7, -5, -7), p.blockPosition().offset(7, 9, 7))) if (want.contains(p.level().getBlockState(b).getBlock())) return;
        if (mine.isEmpty()) spent = 400; mine.addAll(l); // five seconds at most
    }
    static boolean tidy(LocalPlayer p) {
        if (p.tickCount % 20 == 0 && Shift.on && !Shift.build && !Shift.hunt) tower(p); if (mine.isEmpty()) return false; var l = p.level(); mine.removeIf(b -> l.getBlockState(b).canBeReplaced() || !Gear.BUILDING.contains(l.getBlockState(b).getBlock().asItem()) || b.distToCenterSqr(p.position()) > 144);
        if (mine.isEmpty()) return false; if (p.getBlockY() < Loops.ground(l, p.getBlockX(), p.getBlockZ()) - 8 || ++spent > 500) { mine.clear(); return false; } // nobody minds down in a cave
        BlockPos best = null; double top = 1e9; for (BlockPos b : mine) { double d = p.getEyePosition().distanceTo(Vec3.atCenterOf(b)); if (d < top) { top = d; best = b; } } if (top > 4.6) return false;
        if (!l.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(18, 8, 18), e -> e != p && Fighter.hostile(e)).isEmpty()) { quiet = 0; return false; } if (++quiet < 20) return true;
        BlockState s = l.getBlockState(best); int at = p.getInventory().selected; float v = p.getInventory().getItem(at).getDestroySpeed(s); for (int i = 0; i < 9; i++) { ItemStack x = p.getInventory().getItem(i); if (Gear.works(x) && x.getDestroySpeed(s) > v) { v = x.getDestroySpeed(s); at = i; } } if (p.getInventory().selected != at) { p.getInventory().selected = at; return true; }
        Base.allow(best); Fighter.look(p, Vec3.atCenterOf(best)); Minecraft.getInstance().gameMode.continueDestroyBlock(best, Direction.UP); p.swing(InteractionHand.MAIN_HAND); if (l.getBlockState(best).isAir()) { mine.remove(best); gone.put(best.immutable(), System.currentTimeMillis()); tidied++; } return true;
    }
}
