package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/**
 * Empties the bag at home. Uses the chests the player picked, then any other chest or barrel close by,
 * and builds a new chest when all of them are full. Also takes food, totems, tools and armor it needs.
 */
final class Storage {
    private enum Job { OPEN, BIN, DRAWER, TABLE, CRAFT, PLACE, FETCH, SMITH, KIT, USE }
    private static final int REACH = 8, MAX_NEW = 3;
    private static final Set<BlockPos> seen = new HashSet<>();
    private static final Deque<int[]> clicks = new ArrayDeque<>();
    private static Job job;
    private static Home.Chest at;
    private static boolean walking, used;
    private static int waited, slotAt, takeAt, built, time;
    private static Item placing;
    static int stored;
    static String note = "unloading";

    private static boolean looked;
    static int missed;
    static void begin() { crafts = 0; missed = 0; Smith.begin(); Kit.begin(); again.clear(); later.clear(); looked = false; dressed = dressAt = 0; binned = false; smithed = tabled = twice = false; seen.clear(); clicks.clear(); job = null; at = null; walking = used = lent = false; waited = built = 0; }
    /** Walks to a block and opens it, for the crafter. 1 = open, 0 = on the way, -1 = can't. */
    private static boolean lent;
    static int use(LocalPlayer p, BlockPos b) {
        time++;
        if (job != null && (job != Job.USE || !at.pos().equals(b))) { drop(p); return 0; }
        if (job == null) { Home.Chest c = null; for (Home.Chest x : Home.chests()) if (x.pos().equals(b)) c = x; if (c == null) c = stand(p, b); if (c == null) return -1; start(Job.USE, c); lent = true; return 0; }
        if (!(used && p.containerMenu != p.inventoryMenu) && ++waited > 700) { drop(p); return -1; }
        if (!reach(p)) return 0;
        boolean o = opened(p); return o ? 1 : job == null ? -1 : 0;
    }
    static void dropUse(LocalPlayer p) { if (job == Job.USE) drop(p); }
    /** The crafter took back what was brought in before: that doesn't count as stored any more. */
    static void tookOut(Item i, int n) { int h = RunLog.haul.getOrDefault(i, 0), d = Math.min(n, h); if (d <= 0) return; stored = Math.max(0, stored - d); if (h == d) RunLog.haul.remove(i); else RunLog.haul.put(i, h - d); }
    /** Where the last one went */
    static BlockPos put;
    /** Puts down a block from the bag near home. */
    static int put(LocalPlayer p, Item i) {
        time++;
        if (job != null && job != Job.PLACE) { drop(p); return 0; }
        if (job == null) { placing = i; BlockPos b = spot(p, nearby(p)); if (b == null) return -1; Home.Chest c = stand(p, b); if (c == null) return -1; start(Job.PLACE, c); lent = true; return 0; }
        BlockPos b = put = at.pos(); if (++waited > 500) { drop(p); return -1; }
        place(p); return p.level().getBlockState(b).is(Block.byItem(i)) ? 1 : job == null ? -1 : 0;
    }
    static void drop(LocalPlayer p) { if (p.containerMenu != p.inventoryMenu) p.closeContainer(); clicks.clear(); job = null; at = null; walking = used = lent = false; }

    /** Runs every tick at home. True once there's nothing more it can do. */
    static boolean done(LocalPlayer p, Set<Item> own) {
        if (lent) return true; // the crafter is at a chest or a table
        time++;
        if (job == null) { // new armor goes on between two chests, so that the old pieces still get put away on this visit
            if (time < dressAt) return false;
            if (dressed < 12 && (Gear.wear(p) || Gear.arm(p))) { dressed++; dressAt = time + Lag.gap() + 2; return false; }
            return !choose(p, own);
        }
        if (++waited > (used || stuckFor == 0 ? 1200 : 400)) { // no way there: don't lose time on it on every single visit
            int n = lost.merge(at.pos(), 1, Integer::sum); lostAt.put(at.pos(), System.currentTimeMillis());
            Fighter.say("I can't get to the chest at " + at.pos().toShortString() + (n >= 2 ? ", so I'll leave it alone for half an hour. Is something in the way?" : ", so I'm skipping it."));
            missed++; BaritoneLink.command("cancel"); drop(p); return false;
        }
        switch (job) {
            case OPEN -> { if (reach(p) && opened(p)) move(p, own); }
            case BIN -> { if (reach(p) && opened(p)) bin(p); }
            case DRAWER -> drawer(p, own);
            case TABLE, CRAFT -> craft(p);
            case PLACE -> place(p);
            case FETCH -> { if (reach(p) && opened(p) && time % Lag.gap() == 0 && Smith.take(p, at.pos())) drop(p); }
            case KIT -> { if (reach(p) && opened(p) && time % Lag.gap() == 0 && Kit.take(p, at.pos())) drop(p); }
            case SMITH -> { if (reach(p) && opened(p) && time % Lag.gap() == 0 && Smith.craft(p)) drop(p); }
        }
        return false;
    }

    // ---------------------------------------------------------------- what next

    private static boolean start(Job j, Home.Chest c) { Kit.halt(); Smith.halt(); job = j; at = c; waited = stuckFor = 0; walking = used = false; slotAt = takeAt = 0; if (c != null) seen.add(c.pos()); return true; }

    private static int crafts;
    private static boolean choose(LocalPlayer p, Set<Item> own) {
        if (!binned && !Shift.craft && !Shift.fetching() && Fighter.JUNK.get() && can() != null && !Shift.rubbish(p).isEmpty()) { binned = true; note = "taking out the trash"; return start(Job.BIN, can()); }
        boolean full = !Shift.fetching() && !Gear.spare(p, own).isEmpty();
        boolean needs = Shift.yard > 0 || Fighter.KIT.get() || Fighter.GEAR.get() || !Fighter.BRING.get().isEmpty() || Gear.food(p) < 16 || Fighter.TOTEM.get() && Gear.count(p, Items.TOTEM_OF_UNDYING) < 1 || Shift.noTool(p) || Shift.pickGone(p);
        if (!later.isEmpty() && Gear.free(p) > 2) { seen.removeAll(later); later.clear(); }
        if (!full && !needs) return false;
        for (Home.Chest c : Home.chests()) if (!seen.contains(c.pos()) && !gone(c.pos())) { note = "unloading"; return start(Job.OPEN, c); }
        if (Smith.wanted() && smith(p)) return true;
        if (!full && !Craft.handing()) { Home.Chest k = Kit.source(p); if (k != null) { note = "packing the road kit"; return start(Job.KIT, k); } }
        // something was left over after packing and crafting: the home chests get a second look before they're called full
        if (full && !twice) { twice = true; for (Home.Chest c : Home.chests()) seen.remove(c.pos()); return choose(p, own); }
        if (!full || !Fighter.NEARBY.get()) return false;
        List<Home.Chest> near = nearby(p);
        for (Home.Chest c : near) if (!seen.contains(c.pos()) && !gone(c.pos()) && (Kit.box() == null || !Kit.box().pos().equals(c.pos()))) { note = "looking for a chest with room"; return start(Job.OPEN, c); }
        if (built >= MAX_NEW) return false;
        // all full: put down a chest, crafting one if there's wood
        if (chestItem(p) != null) { placing = chestItem(p); BlockPos b = spot(p, near); if (b == null) return false; note = "placing a new chest"; return start(Job.PLACE, stand(p, b)); }
        if (Gear.free(p) > 0 && crafts < 3 && (planks(p) >= 0 || logs(p) >= 0)) {
            Home.Chest t = table(p);
            if (t != null) { note = "crafting a chest"; crafts++; return start(Job.CRAFT, t); }
            if (has(p, Items.CRAFTING_TABLE)) { placing = Items.CRAFTING_TABLE; BlockPos b = spot(p, near); if (b == null) return false; note = "placing a crafting table"; return start(Job.PLACE, stand(p, b)); }
            if (tries++ > 3) { tries = 0; return false; }
            note = "making a crafting table";
            return start(Job.TABLE, null);
        }
        return false;
    }
    private static int tries;
    /** Next step towards new gear: fetch the metal, get to a table, craft, put the rest back. */
    private static boolean smith(LocalPlayer p) {
        BlockPos from = Smith.source(p);
        if (from != null) for (Home.Chest c : Home.chests()) if (c.pos().equals(from)) { note = "getting things to craft with"; return start(Job.FETCH, c); }
        if (Smith.ready()) {
            Home.Chest t = table(p);
            if (t != null && !smithed) { smithed = true; note = "making gear"; return start(Job.SMITH, t); }
            if (t == null && has(p, Items.CRAFTING_TABLE) && !tabled) { tabled = true; placing = Items.CRAFTING_TABLE; BlockPos b = spot(p, nearby(p)); if (b != null) { note = "placing a crafting table"; return start(Job.PLACE, stand(p, b)); } }
            if (t == null) Fighter.say("I could make myself better gear, but there's no crafting table near home.");
            Smith.giveUp();
        }
        if (!Smith.leftovers()) return false;
        for (Home.Chest c : Home.chests()) seen.remove(c.pos());
        return choose(p, Shift.own());
    }
    private static boolean smithed, tabled, twice; private static int dressed, dressAt;

    static boolean container(LocalPlayer p, BlockPos b) {
        BlockState s = p.level().getBlockState(b);
        return s.getBlock() instanceof ChestBlock || s.getBlock() instanceof BarrelBlock || s.is(net.neoforged.neoforge.common.Tags.Blocks.BARRELS) && s.hasBlockEntity() || s.is(net.neoforged.neoforge.common.Tags.Blocks.CHESTS) && !(s.getBlock() instanceof EnderChestBlock) && s.hasBlockEntity();
    }
    private static List<Home.Chest> nearby(LocalPlayer p) {
        if (!Home.set()) return new ArrayList<>(); BlockPos h = Home.spot().pos();
        List<Home.Chest> l = new ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(h.offset(-REACH, -3, -REACH), h.offset(REACH, 4, REACH))) if (container(p, b) && !Shelf.leave(b)) { Home.Chest c = stand(p, b.immutable()); if (c != null) l.add(c); }
        l.sort(Comparator.comparingDouble(c -> c.pos().distSqr(h)));
        return l;
    }
    static Home.Chest table(LocalPlayer p) {
        if (!Home.set()) return null; BlockPos h = Home.spot().pos();
        for (BlockPos b : BlockPos.withinManhattan(h, REACH, 3, REACH)) if (Same.table(p.level().getBlockState(b).getBlock())) { Home.Chest c = stand(p, b.immutable()); if (c != null) return c; }
        return null;
    }
    private static boolean open(LocalPlayer p, BlockPos b) { return p.level().getBlockState(b).getCollisionShape(p.level(), b).isEmpty() && p.level().getFluidState(b).isEmpty(); }
    private static boolean floor(LocalPlayer p, BlockPos b) { return p.level().getBlockState(b).isFaceSturdy(p.level(), b, Direction.UP); }
    /** A side to use a block from, with room to stand there. */
    static Home.Chest stand(LocalPlayer p, BlockPos b) {
        for (int down = 0; down < 3; down++) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos s = b.relative(d).below(down);
            if (open(p, s) && open(p, s.above()) && open(p, b.relative(d)) && floor(p, s.below())) return new Home.Chest(b, d, s);
        }
        // set into the floor: open it from above, standing next to it or on top
        if (open(p, b.above())) {
            for (Direction d : Direction.Plane.HORIZONTAL) { BlockPos s = b.above().relative(d); if (open(p, s) && open(p, s.above()) && !open(p, s.below())) return new Home.Chest(b, Direction.UP, s); }
            if (open(p, b.above(2))) return new Home.Chest(b, Direction.UP, b.above());
        }
        return null;
    }
    /** Left and right of a chest. One that's opened from above or below has no left and right, so every side will do. */
    static List<Direction> beside(Direction side) { return side.getAxis().isVertical() ? List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST) : List.of(side.getClockWise(), side.getCounterClockWise()); }
    /** An empty spot in line with the chests that are already there, or else a few steps from home. */
    private static BlockPos spot(LocalPlayer p, List<Home.Chest> near) {
        BlockPos h = Home.spot().pos();
        List<BlockPos> tries = new ArrayList<>();
        for (int n = 1; n <= 3; n++) for (Home.Chest c : near) for (Direction d : beside(c.side())) { BlockPos b = c.pos().relative(d, n); if (!tries.contains(b)) tries.add(b); }
        for (int r = 3; r <= 6; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (Math.max(Math.abs(x), Math.abs(z)) == r) tries.add(h.offset(x, 0, z));
        for (int y : new int[]{-1, 1, -2, 2, -3, 3}) for (int r = 2; r <= 6; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (Math.max(Math.abs(x), Math.abs(z)) == r) tries.add(h.offset(x, y, z)); // home on a slope or in a hollow
        Set<BlockPos> keep = new HashSet<>(); // never in front of another chest
        for (var list : List.of(near, Home.chests())) for (Home.Chest c : list) for (int n = 1; n <= 2; n++) { keep.add(c.pos().relative(c.side(), n)); keep.add(c.stand()); }
        for (BlockPos b : tries) {
            if (keep.contains(b) || b.distManhattan(h) < 3 || b.distSqr(h) > 100 || !p.level().getBlockState(b).canBeReplaced() || !p.level().getFluidState(b).isEmpty() || !open(p, b.above()) || !floor(p, b.below())) continue;
            boolean door = false; // keep doorways clear
            for (BlockPos q : BlockPos.betweenClosed(b.offset(-1, 0, -1), b.offset(1, 1, 1))) if (p.level().getBlockState(q).getBlock() instanceof DoorBlock) door = true;
            if (!door && stand(p, b) != null) return b;
        }
        return null;
    }

    // ---------------------------------------------------------------- getting there and opening

    private static Vec3 face() { return Vec3.atCenterOf(at.pos()).add(Vec3.atLowerCornerOf(at.side().getNormal()).scale(0.45)); }
    private static boolean sees(LocalPlayer p, Vec3 v, BlockPos want) {
        Vec3 eye = p.getEyePosition();
        var h = p.level().clip(new ClipContext(eye, v.add(v.subtract(eye).normalize().scale(0.3)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        return h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(want) || p.level().getBlockState(h.getBlockPos()).getBlock() instanceof SignBlock && h.getBlockPos().distManhattan(want) == 1; // the label on the chest itself
    }
    private static final Map<BlockPos, Integer> lost = new HashMap<>(); private static final Map<BlockPos, Long> lostAt = new HashMap<>(); private static int stuckFor;
    /** Couldn't be reached twice, and that was less than half an hour ago */
    private static boolean gone(BlockPos b) { if (lost.getOrDefault(b, 0) < 2) return false; if (System.currentTimeMillis() - lostAt.getOrDefault(b, 0L) > 30 * 60_000) { lost.remove(b); return false; } return true; }
    static boolean trouble(BlockPos b) { return lost.getOrDefault(b, 0) > 0; }
    private static boolean reach(LocalPlayer p) {
        if (used) return true;
        // standing still without being there: on your own server it can just step over
        stuckFor = walking && !BaritoneLink.working() ? stuckFor + 1 : BaritoneLink.working() && waited < 300 ? 0 : stuckFor;
        if (waited == 260 && Home.admin(p)) { Home.Chest c = stand(p, at.pos()); if (c != null) { at = c; BaritoneLink.command("cancel"); walking = false; Home.teleport(p, new Home.Spot(p.level().dimension().location().toString(), c.stand())); return false; } }
        if (p.getEyePosition().distanceTo(face()) <= 4 && sees(p, face(), at.pos()) && (!walking || p.onGround())) { if (walking) { walking = false; BaritoneLink.command("cancel"); } lost.remove(at.pos()); return true; }
        if (waited == 200 || waited == 80 && !BaritoneLink.working()) { Home.Chest other = stand(p, at.pos()); if (other != null) { at = other; walking = false; } } // that side is blocked now
        if (!walking || waited % 300 == 0) { walking = true; BlockPos s = at.stand(); BaritoneLink.command("goto " + s.getX() + " " + s.getY() + " " + s.getZ()); }
        return false;
    }
    private static int openFor; private static Object openMenu;
    /** The chest whose screen is open right now, or null */
    static BlockPos open() { var p = Minecraft.getInstance().player; return job == null || !used || at == null || p == null || p.containerMenu == p.inventoryMenu ? null : at.pos(); }
    /** Its contents have had time to arrive */
    static boolean settled() { return openFor >= 8 + 2 * Lag.gap(); }
    /** What of this may go into the chest it's at */
    private static List<Integer> fit(LocalPlayer p, List<Integer> l) { if (l.isEmpty()) return l; var f = Shelf.goes(at.pos(), x -> seen.contains(x) || gone(x)); return l.stream().filter(i -> f.test(p.getInventory().getItem(i))).toList(); }
    /** The screen appears before the server has sent what's in it. Wait for that, and never less than half a second. */
    static boolean ready(LocalPlayer p) {
        if (openMenu != p.containerMenu) { openMenu = p.containerMenu; openFor = 0; }
        openFor++;
        boolean something = p.containerMenu.slots.stream().anyMatch(s -> s.container != p.getInventory() && s.hasItem());
        return openFor >= (something ? 8 : 16) + 2 * Lag.gap();
    }
    /** Clicks the block and waits for its screen. */
    private static boolean opened(LocalPlayer p) {
        if (p.containerMenu != p.inventoryMenu) return ready(p);
        if (used) {
            if (++slotAt > 30 + 5 * Lag.gap()) { // no screen: either it's stuck, or it takes items by hand like a drawer
                if (job == Job.OPEN && Home.chests().stream().anyMatch(c -> c.pos().equals(at.pos())) && !container(p, at.pos())) { job = Job.DRAWER; refused.clear(); held = -1; aim = 0; slotAt = 0; }
                else drop(p);
            }
            return false;
        }
        if (time % 8 != 0) return false;
        if (job == Job.OPEN && isDrawer(p)) { job = Job.DRAWER; refused.clear(); held = -1; aim = 0; return false; }
        if (!emptyHand(p)) return false;
        click(p, face());
        used = true; slotAt = 0; usedAt = p.tickCount;
        return false;
    }

    // ---------------------------------------------------------------- moving items

    private static void move(LocalPlayer p, Set<Item> own) {
        var m = p.containerMenu;
        if (time % Lag.gap() != 0) return;
        if (!clicks.isEmpty()) { int[] c = clicks.poll(); Gear.click(p, m, c[0], c[1], ClickType.values()[c[2]]); return; }
        if (takeAt == 0) { slotAt = 0; takeAt = 1; passes = settle = moved = linger = looks = 0; }
        List<Integer> spare = Shift.fetching() ? List.of() : fit(p, Gear.spare(p, own));
        while (slotAt < 36 && !spare.contains(slotAt)) slotAt++;
        if (slotAt < 36) {
            for (Slot s : m.slots) if (s.container == p.getInventory() && s.getContainerSlot() == slotAt) {
                ItemStack was = s.getItem().copy();
                Shelf.put(p, m, s);
                int n = Math.max(0, was.getCount() - s.getItem().getCount());
                stored += n; moved += n; RunLog.stored(was, n); Craft.stored(was.getItem(), n);
                break;
            }
            slotAt++;
            return;
        }
        // the server can undo a click it didn't agree with, so look again before moving on
        if (settle++ < 4) return;
        if (moved > 0 && !spare.isEmpty() && passes++ < 3) { slotAt = settle = moved = 0; return; }
        while (takeAt <= m.slots.size()) {
            Slot s = m.slots.get(takeAt++ - 1);
            ItemStack i = s.getItem();
            if (s.container == p.getInventory() || i.isEmpty() || !s.mayPickup(p)) continue;
            if (Mend.wants(p, i) && Shelf.free(p, m, s) > 0) { takeAt--; if (Kit.split(p, m, s, 1, clicks)) { linger = 0; return; } takeAt++; }
            int can = Shelf.free(p, m, s); if (can < i.getCount()) { // a kept place: all but the last one, or food and totems in there would never be taken
                if (can > 0 && wants(p, i) && Gear.top(p, m, i) && Gear.free(p) > 0) { takeAt--; if (Kit.split(p, m, s, Math.min(can, 16), clicks)) { linger = 0; return; } takeAt++; } continue; }
            if (wants(p, i) && Gear.top(p, m, i) && Gear.free(p) > 0) { if (Gear.upgrade(p, i)) RunLog.add("Taking " + i.getHoverName().getString() + " from home"); Gear.click(p, m, s.index, 0, ClickType.QUICK_MOVE); linger = 0; return; }
        }
        // a moment for the last things to arrive, then one more look at everything before closing
        if (linger++ < 4) return;
        if (looks++ < 3 && Gear.free(p) > 0) for (Slot s : m.slots) if (s.container != p.getInventory() && s.hasItem() && s.mayPickup(p) && wants(p, s.getItem()) && Gear.top(p, m, s.getItem())) { takeAt = 1; linger = 0; return; }
        if (Gear.free(p) == 0 && again.add(at.pos())) for (Slot s : m.slots) if (s.container != p.getInventory() && s.hasItem() && wants(p, s.getItem()) && Gear.top(p, m, s.getItem())) { later.add(at.pos()); break; }
        Smith.look(p, at.pos()); Kit.look(p, at.pos()); Craft.look(p, at.pos()); Stacks.look(p, at.pos()); Mega.saw(p, at.pos());
        drop(p);
    }
    private static final Set<BlockPos> again = new HashSet<>(), later = new HashSet<>();
    private static int linger, looks;
    private static boolean binned;
    /** The marked trash can, or null if there is none or it isn't there any more. */
    static Home.Chest can() {
        Home.Chest c = Fighter.BIN.get().isBlank() || Home.foreign() ? null : Home.Chest.read(Fighter.BIN.get());
        var p = Minecraft.getInstance().player;
        return c == null || p == null || p.level().isLoaded(c.pos()) && !Home.bin(p.level().getBlockState(c.pos())) ? null : c;
    }
    /** Only the rubbish goes into the player's trash can. */
    private static void bin(LocalPlayer p) {
        if (time % Lag.gap() != 0) return;
        if (takeAt == 0) { takeAt = 1; slotAt = 0; passes = 0; }
        for (int i : Shift.rubbish(p)) { if (i < slotAt) continue; for (Slot s : p.containerMenu.slots) if (s.container == p.getInventory() && s.getContainerSlot() == i) { int n = s.getItem().getCount(); Gear.click(p, p.containerMenu, s.index, 0, ClickType.QUICK_MOVE); if (s.getItem().getCount() < n) Shift.trashed++; break; } slotAt = i + 1; return; }
        if (passes++ < 3) { slotAt = 0; return; }
        drop(p);
    }
    private static int passes, settle, moved, held;
    private static final Set<Integer> refused = new HashSet<>();
    /** Drawers have no screen: hold a stack and click the front. An empty drawer takes whatever is in hand, tools too, so only ever do this with things to put away. */
    private static void drawer(LocalPlayer p, Set<Item> own) {
        note = "filling drawers";
        if (time % (Lag.gap() * 2) != 0) return;
        if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); return; } // hit the frame between two drawers
        if (!Gear.handsFree(p)) return;
        if (held >= 0) { // did it take the stack?
            ItemStack now = p.getInventory().getItem(8);
            int n = heldCount - (now.is(heldItem.getItem()) ? now.getCount() : 0);
            if (n > 0) { stored += n; RunLog.stored(heldItem, n); Craft.stored(heldItem.getItem(), n); if (!now.isEmpty()) refused.add(id(heldItem)); aim = 0; }
            else if (++aim >= AIMS.length) { refused.add(id(heldItem)); aim = 0; }
            held = -1;
            return;
        }
        List<Integer> spare = new ArrayList<>(fit(p, Gear.spare(p, own)));
        spare.sort(Comparator.comparing(i -> i != 8)); // finish what's in hand first, or two stacks keep trading places
        for (int i : spare) {
            ItemStack s = p.getInventory().getItem(i);
            int fits = refused.contains(id(s)) ? 0 : holds(p, s);
            if (fits == 0 || fits == 1 && (Gear.BUILDING.contains(s.getItem()) || Gear.rubble(s))) continue; // never claim an empty drawer for rubble
            if (i != 8) { Gear.click(p, p.inventoryMenu, i < 9 ? i + 36 : i, 8, ClickType.SWAP); return; }
            if (p.getInventory().selected != 8) { p.getInventory().selected = 8; return; }
            heldItem = s.copy(); heldCount = s.getCount(); held = i;
            boolean flat = at.side().getAxis().isVertical(); Vec3 side = Vec3.atLowerCornerOf(beside(at.side()).get(flat ? 1 : 0).getNormal()); // seen from above, up and down is north and south
            click(p, face().add(side.scale(AIMS[aim][0])).add(0, flat ? 0 : AIMS[aim][1], flat ? AIMS[aim][1] : 0));
            return;
        }
        drop(p);
    }
    private static final double[][] AIMS = {{0, 0}, {-0.25, 0.25}, {0.25, 0.25}, {-0.25, -0.25}, {0.25, -0.25}};
    private static int aim;
    private static int id(ItemStack s) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(s.getItem()); }
    /** 2 = the drawer already holds this, 1 = there's an empty one or nobody knows, 0 = it's for other things. */
    private static int holds(LocalPlayer p, ItemStack s) {
        try {
            var e = p.level().getBlockEntity(at.pos());
            var h = e == null ? null : p.level().getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, at.pos(), at.side()); if (h == null && e != null) h = p.level().getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, at.pos(), null);
            if (h == null || h.getSlots() == 0) return 1;
            boolean empty = false;
            for (int i = 0; i < Math.min(64, h.getSlots()); i++) { ItemStack x = h.getStackInSlot(i); if (x.is(s.getItem())) return 2; empty |= x.isEmpty(); }
            return empty ? 1 : 0;
        } catch (RuntimeException | LinkageError e) { return 1; }
    }
    static String debug(LocalPlayer p) { return "job " + job + " at " + at + " used " + used + " walking " + walking + " waited " + waited + " slotAt " + slotAt + " takeAt " + takeAt + " settle " + settle + " passes " + passes + " linger " + linger + " looks " + looks + " gap " + Lag.gap() + " speed " + Lag.speed + " menu " + p.containerMenu.getClass().getSimpleName() + " carried " + p.containerMenu.getCarried() + " baritone " + BaritoneLink.working() + " seen " + seen.size() + " later " + later.size(); }
    static boolean idle() { return job == null; }
    private static int usedAt;
    static boolean opening() { var p = Minecraft.getInstance().player; return used && p != null && Math.abs(p.tickCount - usedAt) < 60 + 10 * Lag.gap() && (job == Job.OPEN || job == Job.CRAFT || job == Job.BIN || job == Job.USE); }
    private static boolean isDrawer(LocalPlayer p) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(at.pos()).getBlock()).toString().contains("drawer") || p.level().getBlockState(at.pos()).getBlock().getClass().getName().contains("Drawer"); }
    /** Some blocks look at where the player is facing on the server, so tell it before clicking. */
    private static void click(LocalPlayer p, Vec3 where) {
        Fighter.look(p, where);
        p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(where, at.side(), at.pos(), false));
        p.swing(InteractionHand.MAIN_HAND);
    }
    /** An empty hand, so that nothing gets put into a block by accident. */
    private static boolean emptyHand(LocalPlayer p) {
        if (p.getMainHandItem().isEmpty() || container(p, at.pos()) || Same.table(p.level().getBlockState(at.pos()).getBlock())) return true;
        // no room for an empty hand: hold rubbish or a plain block instead of a tool
        if (Gear.free(p) == 0) {
            if (Shift.bad(p.getMainHandItem()) || !Gear.gear(p.getMainHandItem())) return true;
            for (int i = 0; i < 9; i++) if (Shift.bad(p.getInventory().getItem(i))) { p.getInventory().selected = i; return false; }
            for (int i = 0; i < 9; i++) if (!Gear.gear(p.getInventory().getItem(i))) { p.getInventory().selected = i; return false; }
        }
        // Baritone keeps putting building blocks back into the hand, so after a few tries those will do
        if (waited > 80 && !Gear.gear(p.getMainHandItem())) return true;
        if (!Gear.handsFree(p)) return false;
        for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).isEmpty()) { p.getInventory().selected = i; return false; }
        for (int i = 9; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) { Gear.click(p, p.inventoryMenu, i, 8, ClickType.SWAP); p.getInventory().selected = 8; return false; }
        return container(p, at.pos()) || at.pos() != null && Same.table(p.level().getBlockState(at.pos()).getBlock()); // completely full: only things known to open
    }
    private static ItemStack heldItem = ItemStack.EMPTY;
    private static int heldCount;
    private static boolean wants(LocalPlayer p, ItemStack i) {
        if (Shift.yard > 0 && Crops.brings(p, i)) return true;
        if (Hunger.cake(i)) return Hunger.cakes(p) < 2 && Gear.food(p) < 24;
        if (Eater.safe(p, i)) return Gear.food(p) < 32;
        if (i.is(Items.WATER_BUCKET)) return Gear.count(p, Items.WATER_BUCKET) + Gear.count(p, Items.BUCKET) == 0; // for when it burns
        if (i.is(Items.TOTEM_OF_UNDYING)) return Gear.count(p, Items.TOTEM_OF_UNDYING) < 3;
        if (Gear.upgrade(p, i) || Extras.wants(p, i, false)) return true;
        if (i.getItem() instanceof ArmorItem) { var e = Port.slot(i); return Gear.armor(i, e) > 0 && p.getItemBySlot(e).isEmpty() && !Gear.has(p, e); }
        if (i.is(net.minecraft.tags.ItemTags.PICKAXES) && Gear.works(i) && Shift.pickGone(p)) return true;
        return Gear.works(i) && Shift.noTool(p) && Gear.blocks(Shift.list()).stream().anyMatch(b -> Gear.safely(() -> i.isCorrectToolForDrops(b.defaultBlockState())));
    }

    // ---------------------------------------------------------------- making a chest

    private static boolean has(LocalPlayer p, Item i) { return p.getInventory().items.stream().anyMatch(s -> s.is(i)); }
    private static Item chestItem(LocalPlayer p) { for (ItemStack s : p.getInventory().items) if (Block.byItem(s.getItem()) instanceof ChestBlock b && !(b instanceof TrappedChestBlock)) return s.getItem(); return null; }
    private static int slot(LocalPlayer p, java.util.function.Predicate<ItemStack> f) { for (int i = 0; i < 36; i++) if (f.test(p.getInventory().getItem(i))) return i; return -1; }
    private static int planks(LocalPlayer p) { return slot(p, s -> s.is(ItemTags.PLANKS) && s.getCount() >= 8); }
    private static int logs(LocalPlayer p) { return slot(p, s -> s.is(ItemTags.LOGS) && s.getCount() >= 3); }
    private static int inMenu(LocalPlayer p, int inv) { for (Slot s : p.containerMenu.slots) if (s.container == p.getInventory() && s.getContainerSlot() == inv) return s.index; return -1; }

    private static void craft(LocalPlayer p) {
        if (job == Job.CRAFT && !(reach(p) && opened(p))) return;
        if (time % (Lag.gap() + 1) != 0) return;
        if (!clicks.isEmpty()) { int[] c = clicks.poll(); Gear.click(p, p.containerMenu, c[0], c[1], ClickType.values()[c[2]]); return; }
        int pick = ClickType.PICKUP.ordinal(), quick = ClickType.QUICK_MOVE.ordinal();
        if (takeAt == 9) { drop(p); return; } // finished on the last pass
        int plank = planks(p), log = logs(p);
        if (plank < 0) {
            if (log < 0) { drop(p); return; }
            int s = inMenu(p, log); // logs into the grid, planks out
            clicks.add(new int[]{s, 0, pick}); clicks.add(new int[]{1, 1, pick}); clicks.add(new int[]{1, 1, pick}); clicks.add(new int[]{s, 0, pick}); clicks.add(new int[]{0, 0, quick}); clicks.add(new int[]{1, 0, quick}); // only as many as it takes
            return;
        }
        int s = inMenu(p, plank);
        int[] grid = job == Job.CRAFT ? new int[]{1, 2, 3, 4, 6, 7, 8, 9} : new int[]{1, 2, 3, 4};
        clicks.add(new int[]{s, 0, pick});
        for (int g : grid) clicks.add(new int[]{g, 1, pick});
        clicks.add(new int[]{s, 0, pick}); clicks.add(new int[]{0, 0, quick});
        takeAt = 9;
    }

    private static void place(LocalPlayer p) {
        BlockPos b = at.pos();
        if (p.level().getBlockState(b).is(Block.byItem(placing))) {
            if (Block.byItem(placing) instanceof ChestBlock) {
                built++;
                List<String> l = new ArrayList<>(Fighter.CHESTS.get()); l.add(at.write()); Fighter.put(Fighter.CHESTS, l); Shelf.added(b);
                Fighter.say("The chests were full, so I put down a new one at " + b.toShortString() + ".");
                seen.remove(b);
            }
            drop(p); return;
        }
        Vec3 top = Vec3.atBottomCenterOf(b);
        if (!used) {
            if (p.getEyePosition().distanceTo(top) > 4 || !sees(p, top, b.below()) || p.getBoundingBox().intersects(new AABB(b))) { if (!walking || waited % 300 == 0) { walking = true; BlockPos s = at.stand(); BaritoneLink.command("goto " + s.getX() + " " + s.getY() + " " + s.getZ()); } return; }
            if (walking) { walking = false; BaritoneLink.command("cancel"); return; }
            if (time % 8 != 0) return;
            int s = slot(p, i -> i.is(placing));
            if (s < 0) { drop(p); return; }
            if (s >= 9) { Gear.click(p, p.inventoryMenu, s, 8, ClickType.SWAP); return; }
            p.getInventory().selected = s;
            Fighter.look(p, top);
            Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(top, Direction.UP, b.below(), false));
            p.swing(InteractionHand.MAIN_HAND);
            used = true; slotAt = 0;
        } else if (++slotAt > 40) drop(p);
    }
}
