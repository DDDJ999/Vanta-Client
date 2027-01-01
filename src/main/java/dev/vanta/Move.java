package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** Moves house: carries what's in the old chests to the new home, load by load, and the chests, furnaces and tables after them. Only what the player marked as home chests, never anything else. */
final class Move {
    /** The home it's leaving, the chests there, and whether only the good things come along. Saved, so it can go on after a restart. */
    static Home.Spot old; private static final LinkedHashMap<BlockPos, Home.Chest> todo = new LinkedHashMap<>(); static boolean good; private static final Map<Item, Integer> kept = new HashMap<>(); static int moved, trips, boxes, tables; static final List<String> left = new ArrayList<>();
    private enum Do { GO_OLD, LOAD, BREAK, PICK, GO_NEW, UNLOAD, PLACE }
    private static Do doing = Do.GO_OLD; private static int time, sent, tries, still, slot, settle, got, placed, set; private static boolean noRoom, look; private static BlockPos at, spot; private static final Set<BlockPos> full = new HashSet<>(), seen = new HashSet<>(), scraps = new HashSet<>(); private static List<ItemStack> keep = List.of(); private static double near; private static boolean more;

    static boolean DEBUG;
    static boolean on() { return Shift.on && Shift.yard == 3; }
    static boolean unfinished() { read(); return old != null && !Home.foreign() && Home.set(); }
    private static String id(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }
    private static void save() {
        List<String> l = new ArrayList<>(); if (old != null) { l.add("from " + old.write()); l.add(good ? "good" : "all"); if (look) l.add("look"); l.add("done " + moved + " " + trips + " " + boxes); todo.values().forEach(c -> l.add("chest " + c.write())); kept.forEach((i, n) -> l.add("keep " + id(i) + " " + n)); } Fighter.put(Fighter.MOVING, l);
    }
    private static final Set<BlockPos> through = new HashSet<>(); // stays where it is and has nothing more to give
    private static boolean was; private static void read() {
        if (was) return; was = true; old = null; todo.clear(); kept.clear();
        for (String s : Fighter.MOVING.get()) try { String[] a = s.split(" ", 2); switch (a[0]) { case "from" -> old = Home.Spot.read(a[1]); case "good" -> good = true; case "all" -> good = false; case "look" -> look = true; case "done" -> { String[] n = a[1].split(" "); moved = Integer.parseInt(n[0]); trips = Integer.parseInt(n[1]); boxes = Integer.parseInt(n[2]); } case "chest" -> { Home.Chest c = Home.Chest.read(a[1]); if (c != null) todo.put(c.pos(), c); } case "keep" -> { String[] n = a[1].split(" "); kept.put(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(n[0])), Integer.parseInt(n[1])); } default -> { } } } catch (RuntimeException e) { /* one odd line */ }
    }
    static void newWorld() { was = false; }
    static void forget() { read(); old = null; todo.clear(); kept.clear(); save(); }

    /** The home before this one, for when "Home is here" was pressed at the new place already. The chests there are the ones on its list, or what stands around when nobody knows any more. */
    private static Home.Spot before(LocalPlayer p) { Home.Spot h = Home.spot(); if (h == null || !h.near(p, 24)) return h; List<? extends String> l = Fighter.BEFORE.get(); Home.Spot b = l.isEmpty() ? null : Home.Spot.read(l.get(0)); return b == null || b.near(p, 24) ? h : b; }
    static Home.Spot from(LocalPlayer p) { return before(p); }
    static void remember(Home.Spot h) { if (h == null) return; List<String> l = new ArrayList<>(); l.add(h.write()); l.addAll(Fighter.CHESTS.get()); Fighter.put(Fighter.BEFORE, l); }
    private static List<Home.Chest> listed(Home.Spot h) { if (h.equals(Home.spot())) return Home.chests(); List<Home.Chest> l = new ArrayList<>(); List<? extends String> b = Fighter.BEFORE.get(); for (int i = 1; i < b.size(); i++) { Home.Chest c = Home.Chest.read(b.get(i)); if (c != null) l.add(c); } return l; }
    static int known(LocalPlayer p) { Home.Spot h = before(p); return h == null ? 0 : listed(h).size(); }
    /** From a spot the player names: the chests and barrels within 8 blocks of it */
    static String from(LocalPlayer p, BlockPos b, boolean only) { Fighter.put(Fighter.BEFORE, List.of(new Home.Spot(Home.Spot.of(p).dim(), b).write())); if (Home.spot() == null || !Home.spot().near(p, 24)) Home.here(p); return start(p, only); }

    /** What's in the way of starting, or null. */
    static String missing(LocalPlayer p) {
        if (!BaritoneLink.installed()) return "I need Baritone for this."; if (Home.foreign() || !Home.set()) return "I don't know your old home. Set it on the Work page first.";
        Home.Spot h = before(p); if (h.equals(Home.spot()) && !h.near(p, 24) && Home.chests().isEmpty()) return "There are no chests on your list, so there's nothing to take. Add them on the Work page at the old base.";
        if (h.near(p, 24)) return "You're still at the old base. Go to where the new one should be, then press this."; if (!h.here(p) && !Home.admin(p)) return "The new place is in another dimension. I can only do that on an account that's allowed to teleport."; if (!p.onGround()) return "Stand on the ground first."; if (Gear.free(p) < 30 && p.getInventory().items.stream().noneMatch(Move::boxItem)) return "I need 30 empty places in the bag for the first load. Put some things away first, or take one empty chest along."; return null;
    }
    /** From here on this is home, and what's at the old one gets fetched. */
    static String start(LocalPlayer p, boolean only) {
        String no = missing(p); if (no != null) return no; List<Home.Chest> round = new ArrayList<>(); if (only) { // the old chests stay where they are, so there have to be some here
            for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-7, -3, -7), p.blockPosition().offset(7, 4, 7))) if (box(p.level().getBlockState(q))) { Home.Chest c = Storage.stand(p, q.immutable()); if (c != null) round.add(c); }
            if (round.isEmpty() && Home.chests().stream().noneMatch(c -> c.pos().closerThan(p.blockPosition(), 24))) return "Put down a chest here first, so there's somewhere to put the valuables. Then press this again."; }
        if (Shift.on) Shift.stop("Stopped."); read();
        Home.Spot now = Home.spot(); old = before(p); boolean here = !old.equals(now); good = only; todo.clear(); look = listed(old).isEmpty(); for (Home.Chest c : listed(old)) { todo.put(c.pos(), c); BlockPos o = Shelf.other(p.level(), c.pos()); if (!o.equals(c.pos())) todo.putIfAbsent(o, new Home.Chest(o, c.side(), c.stand())); } tables = placed = set = 0; moved = trips = boxes = 0; left.clear(); kept.clear(); for (ItemStack s : p.getInventory().items) if (!s.isEmpty()) kept.merge(s.getItem(), s.getCount(), Integer::sum);
        if (!here) { int leave = (int) Home.all().stream().filter(c -> !todo.containsKey(c.pos())).count(); if (leave > 0) left.add(leave + " marked \"Leave alone\""); remember(old); var b = Fighter.BEFORE.get(); Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.KIT_BOX, ""); Fighter.put(Fighter.BIN, ""); Home.here(p); Fighter.put(Fighter.BEFORE, b); } for (Home.Chest c : round) if (Home.chests().stream().noneMatch(x -> x.pos().equals(c.pos()) || Shelf.other(p.level(), x.pos()).equals(c.pos()))) Home.addChest(p, c.pos(), c.side()); save();
        Fighter.say("This is the new home. I'm getting " + (only ? "the valuables" : "everything") + " from " + (look ? "the chests" : todo.size() + (todo.size() == 1 ? " chest" : " chests")) + " at the old one, at " + old.nice() + "."); return go(p);
    }
    static String go(LocalPlayer p) {
        read(); if (!unfinished()) return "There's no move to go on with."; if (Shift.on) Shift.stop("Stopped.");
        keep = p.getInventory().items.stream().filter(s -> !s.isEmpty()).map(ItemStack::copy).toList(); full.clear(); seen.clear(); through.clear(); noRoom = false; spot = null; set(spare(p).isEmpty() ? Do.GO_OLD : Do.GO_NEW); Shift.startMove(); return null;
    }
    static String line() { return moved + " items moved   " + (todo.isEmpty() ? "last load" : todo.size() + (todo.size() == 1 ? " chest" : " chests") + " to go"); }
    private static void set(Do d) { doing = d; time = sent = tries = still = slot = settle = 0; near = 1e9; }

    // ---------------------------------------------------------------- what comes along

    /** Boxes it can take down once they're empty, without losing anything. */
    static boolean box(BlockState s) { Block b = s.getBlock(); String id = BuiltInRegistries.BLOCK.getKey(b).toString(); return b instanceof ChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock || id.matches("(sophisticatedstorage|ironchest|ironchests|metalbarrels|quark):.*(chest|barrel|shulker).*"); }
    private static boolean boxItem(ItemStack s) { return s.getItem() instanceof BlockItem b && box(b.getBlock().defaultBlockState()) && (s.isComponentsPatchEmpty() || !s.has(net.minecraft.core.component.DataComponents.CONTAINER)); }
    /** Worth carrying when only the good things come along: nothing common, nothing that's made in a minute. When it isn't sure, it takes it. */
    static boolean valuable(LocalPlayer p, ItemStack s) {
        if (Gear.precious(s) || s.isEnchanted() || !Worth.plain(s) && s.has(net.minecraft.core.component.DataComponents.CONTAINER) || boxItem(s)) return true; Item i = s.getItem(); if (Gear.common(i) || Worth.junk(i) || Worth.scrap(p, s) || Worth.lowGear(i) && !s.is(ItemTags.PICKAXES)) return false;
        if (!BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("minecraft")) return true; if (s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS) || s.is(ItemTags.WOOL) || s.is(ItemTags.LEAVES) || s.is(ItemTags.SAPLINGS) || s.is(ItemTags.FLOWERS) || s.is(net.neoforged.neoforge.common.Tags.Items.SEEDS)) return false; return Craft.cost(i) >= 2;
    }
    /** Slots with cargo: everything but what was in the bag when it began. */
    static List<Integer> spare(LocalPlayer p) {
        Map<Item, Integer> n = new HashMap<>(kept); List<Integer> out = new ArrayList<>(); boolean[] mine = new boolean[36];
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (s.isEmpty() || mine[i]) continue; int k = n.getOrDefault(s.getItem(), 0); if (k <= 0 || pass == 0 && keep.stream().noneMatch(x -> ItemStack.isSameItemSameComponents(x, s))) continue; mine[i] = true; n.put(s.getItem(), k - s.getCount()); }
        for (int i = 0; i < 36; i++) if (!mine[i] && !p.getInventory().getItem(i).isEmpty()) out.add(i); return out;
    }

    // ---------------------------------------------------------------- one tick

    /** Null while it's at it, otherwise why it's finished. */
    static String tick(LocalPlayer p) {
        Home.Spot home = Home.spot(); if (old == null || home == null) return "There's no move to go on with."; time++;
        switch (doing) {
            case GO_OLD -> { if (todo.isEmpty() && scraps.isEmpty() && !look) return finish(p); Shift.note = "going to the old base"; String r = travel(p, old); if (r != null) return r.isEmpty() ? null : r; seen.clear(); set(Do.LOAD); at = null; }
            case GO_NEW -> { Shift.note = "bringing a load to the new base"; String r = travel(p, home); if (r != null) return r.isEmpty() ? null : r; trips++; full.clear(); set(Do.UNLOAD); at = null; save(); }
            case LOAD -> { return load(p); }
            case BREAK -> dig(p);
            case PICK -> pick(p);
            case UNLOAD -> { return unload(p); }
            case PLACE -> { return place(p); }
        }
        return null;
    }
    /** Null when it's there, "" on the way, otherwise why it can't get there. */
    private static String travel(LocalPlayer p, Home.Spot to) {
        if (to.near(p, 7)) { if (BaritoneLink.working()) BaritoneLink.command("cancel"); return ++still > 30 + 2 * Lag.gap() ? null : ""; } still = 0; // a moment for the land to load
        if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); return ""; }
        if (Home.admin(p) && tries < 8) { if (time % 40 == 1) { tries++; BaritoneLink.command("cancel"); Home.teleport(p, to); } return ""; }
        if (!to.here(p)) return "I can't get to the other dimension by myself. Bring me there and press Go on."; double d = Math.sqrt(to.pos().distSqr(p.blockPosition())); if (d < near - 4) { near = d; sent = time; } if (time - sent > 20 * 120) return "I can't find a way between the two bases. I got to " + p.blockPosition().toShortString() + ". Nothing is lost: press Go on when the way is clear.";
        if (time % 200 == 1 || !BaritoneLink.working() && time % 40 == 1) BaritoneLink.command("goto " + to.pos().getX() + " " + to.pos().getY() + " " + to.pos().getZ()); return "";
    }

    // ---------------------------------------------------------------- at the old base

    private static int space(LocalPlayer p) { return Gear.free(p); }
    /** Of a double chest the half that comes first in its screen: that one can be emptied and taken down while the other keeps its things. */
    private static BlockPos half(LocalPlayer p, BlockPos b) { BlockPos o = Shelf.other(p.level(), b); return o.equals(b) || p.level().getBlockState(b).getValue(ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.RIGHT ? b : o; }
    private static int end(LocalPlayer p, AbstractContainerMenu m) { return !good && m instanceof ChestMenu c && c.getRowCount() == 6 && p.level().getBlockState(at).getBlock() instanceof ChestBlock && !Shelf.other(p.level(), at).equals(at) ? 27 : m.slots.size(); }
    private static String load(LocalPlayer p) {
        Shift.note = "packing at the old base"; if (at == null) {
            if (look) { look = false; for (BlockPos q : BlockPos.betweenClosed(old.pos().offset(-8, -5, -8), old.pos().offset(8, 5, 8))) { BlockState st = p.level().getBlockState(q); if (!box(st)) continue; Home.Chest c = Storage.stand(p, q.immutable()); todo.putIfAbsent(q.immutable(), c == null ? new Home.Chest(q.immutable(), Direction.UP, q.above()) : c); } save(); RunLog.add("Moving: found " + todo.size() + " chests at the old base"); }
            Storage.drop(p); if (space(p) <= 2) { set(Do.GO_NEW); return null; }
            todo.keySet().removeIf(b -> p.level().isLoaded(b) && !p.level().getBlockState(b).hasBlockEntity()); double top = 1e9; // the smallest heap first: its chest is the first one at the new place
            for (Home.Chest c : List.copyOf(todo.values())) { BlockPos o = Shelf.other(p.level(), c.pos()); if (!o.equals(c.pos()) && !through.contains(o)) todo.putIfAbsent(o, new Home.Chest(o, c.side(), c.stand())); }
            for (BlockPos b : todo.keySet()) { if (seen.contains(b)) continue; double d = b.distSqr(p.blockPosition()) + (p.level().getBlockState(b).getBlock() instanceof ChestBlock && Shelf.other(p.level(), b).equals(b) ? 0 : 400) + (box(p.level().getBlockState(b)) ? 0 : 2000); if (d < top) { top = d; at = b; } }
            if (at == null) { if (!stations(p)) { if (!spare(p).isEmpty()) set(Do.GO_NEW); else if (todo.isEmpty()) return finish(p); else { for (BlockPos b : todo.keySet()) left.add(p.level().getBlockState(b).getBlock().getName().getString() + " at " + b.toShortString()); return finish(p); } } return null; }
            at = half(p, at); if (DEBUG) System.out.println("[AUTOTEST] next " + at + " " + p.level().getBlockState(at) + " of " + todo.keySet()); time = slot = settle = 0; more = false; return null;
        }
        int r = Storage.use(p, at); if (r < 0 || time > 1200) { Storage.drop(p); seen.add(at); RunLog.add("Moving: I can't open the " + p.level().getBlockState(at).getBlock().getName().getString() + " at " + at.toShortString()); at = null; return null; } if (r == 0 || time % Lag.gap() != 0) return null;
        var m = p.containerMenu; int end = end(p, m); while (slot < end) {
            Slot s = m.slots.get(slot); if (s.container == p.getInventory() || !s.hasItem() || !s.mayPickup(p)) { slot++; continue; } if (good && !valuable(p, s.getItem())) { more = true; slot++; continue; }
            if (space(p) <= 2) { Storage.drop(p); set(Do.GO_NEW); at = null; return null; } // room for the chest itself
            int had = s.getItem().getCount(); Gear.click(p, m, slot, 0, ClickType.QUICK_MOVE); int n = had - s.getItem().getCount(); if (n <= 0) { more = true; slot++; } else { moved += n; } return null;
        }
        if (settle++ < 4) return null; boolean again = false; for (Slot s : m.slots.subList(0, end)) if (s.container != p.getInventory() && s.hasItem() && s.mayPickup(p) && (!good || valuable(p, s.getItem()))) again = true; if (again && tries++ < 3) { slot = settle = 0; return null; }
        boolean any = m.slots.subList(0, end).stream().anyMatch(s -> s.container != p.getInventory() && s.hasItem()); BlockPos b = at; Storage.drop(p); BlockState st = p.level().getBlockState(b); tries = 0;
        if (any && !good) { seen.add(b); at = null; return null; }
        if (any || !box(st) && !(st.getBlock() instanceof AbstractFurnaceBlock)) { todo.remove(b); through.add(b); BlockPos two = Shelf.other(p.level(), b); todo.remove(two); through.add(two); if (!good && !(st.getBlock() instanceof AbstractFurnaceBlock)) left.add(st.getBlock().getName().getString() + ", empty"); at = null; save(); return null; }
        set(Do.BREAK); return null;
    }
    /** Furnaces and crafting tables next to the old home, after the chests. */
    private static boolean stations(LocalPlayer p) {
        if (good) return false; BlockPos best = null; double top = 1e9; for (BlockPos q : BlockPos.betweenClosed(old.pos().offset(-8, -4, -8), old.pos().offset(8, 4, 8))) { Block b = p.level().getBlockState(q).getBlock(); if (!(b instanceof AbstractFurnaceBlock || b instanceof CraftingTableBlock || b instanceof AnvilBlock) || seen.contains(q)) continue; double d = q.distSqr(p.blockPosition()); if (d < top) { top = d; best = q.immutable(); } }
        if (best == null) return false; at = best; if (p.level().getBlockState(best).getBlock() instanceof AbstractFurnaceBlock) { time = slot = settle = 0; } else set(Do.BREAK); return true;
    }
    /** Takes down the empty chest. */
    private static void dig(LocalPlayer p) {
        Shift.note = "taking the chests along"; BlockState s = p.level().getBlockState(at); if (s.isAir() || s.canBeReplaced()) { if (++still < 8 + 2 * Lag.gap()) return; if (DEBUG) System.out.println("[AUTOTEST] dug " + at.toShortString() + " items " + p.level().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(6)) + " bag " + spare(p).size()); if (todo.remove(at) != null) boxes++; else tables++; scraps.add(at); BaritoneLink.command("cancel"); save(); set(Do.PICK); return; }
        still = 0; // the server can put it back
        if (time > 600) { seen.add(at); todo.remove(at); left.add(s.getBlock().getName().getString() + " at " + at.toShortString()); at = null; save(); set(Do.LOAD); return; }
        if (p.getEyePosition().distanceTo(Vec3.atCenterOf(at)) > 4.2) { if (time % 60 == 1) { Home.Chest c = Storage.stand(p, at); BlockPos b = c == null ? at : c.stand(); BaritoneLink.command("goto " + b.getX() + " " + b.getY() + " " + b.getZ()); } return; } if (BaritoneLink.working()) { BaritoneLink.command("cancel"); return; }
        int k = p.getInventory().selected; float v = p.getInventory().getItem(k).getDestroySpeed(s); for (int i = 0; i < 9; i++) { ItemStack x = p.getInventory().getItem(i); if (Gear.works(x) && x.getDestroySpeed(s) > v + (x.isCorrectToolForDrops(s) ? 0 : 0.5f)) { v = x.getDestroySpeed(s); k = i; } }
        if (s.requiresCorrectToolForDrops() && !p.getInventory().getItem(k).isCorrectToolForDrops(s)) { int t = -1; for (int i = 9; i < 36; i++) if (p.getInventory().getItem(i).isCorrectToolForDrops(s)) t = i; if (t < 0) { seen.add(at); todo.remove(at); left.add(s.getBlock().getName().getString() + ", no pickaxe for it"); at = null; set(Do.LOAD); return; } Gear.click(p, p.inventoryMenu, t, p.getInventory().selected, ClickType.SWAP); return; }
        if (p.getInventory().selected != k) { p.getInventory().selected = k; return; } Base.allow(at); Fighter.look(p, Vec3.atCenterOf(at)); Minecraft.getInstance().gameMode.continueDestroyBlock(at, Direction.UP); p.swing(InteractionHand.MAIN_HAND);
    }
    /** And picks up what fell out. */
    private static void pick(LocalPlayer p) {
        ItemEntity best = null; double top = 1e9; for (BlockPos b : scraps) for (ItemEntity e : p.level().getEntitiesOfClass(ItemEntity.class, new AABB(b).inflate(4), ItemEntity::isAlive)) { double d = e.distanceToSqr(p); if (d < top) { top = d; best = e; } }
        if (DEBUG && time % 20 == 0) System.out.println("[AUTOTEST] pick " + time + " " + best + " at " + p.position());
        if (best == null && time > 15 + 2 * Lag.gap() || time > 300) { scraps.clear(); BaritoneLink.command("cancel"); at = null; set(Do.LOAD); return; } if (best == null) return;
        if (space(p) == 0) { at = null; set(Do.GO_NEW); return; } if (time % 20 != 1) return; BlockPos b = best.blockPosition(); // on top of a chest or in a corner nobody can stand: right next to it will do
        if (!stands(p, b)) { BlockPos to = null; double far = 1e9; for (BlockPos q : BlockPos.betweenClosed(b.offset(-1, -1, -1), b.offset(1, 0, 1))) { double d = Vec3.atBottomCenterOf(q).subtract(best.position()).horizontalDistance(); if (stands(p, q) && d < Math.min(far, 1.3)) { far = d; to = q.immutable(); } } if (to != null) b = to; }
        if (!p.blockPosition().equals(b)) BaritoneLink.command("goto " + b.getX() + " " + b.getY() + " " + b.getZ()); else if (!BaritoneLink.working()) Feet.steer(p, new Vec3(best.getX(), p.getY(), best.getZ()));
    }

    private static boolean stands(LocalPlayer p, BlockPos b) { var l = p.level(); return l.getBlockState(b).getCollisionShape(l, b).isEmpty() && l.getBlockState(b.above()).getCollisionShape(l, b.above()).isEmpty() && l.getBlockState(b.below()).isCollisionShapeFullBlock(l, b.below()); }

    // ---------------------------------------------------------------- at the new one

    private static String unload(LocalPlayer p) {
        Shift.note = "unpacking at the new base"; Home.Spot h = Home.spot(); List<Integer> cargo = spare(p);
        if (at == null) {
            Storage.drop(p); boolean boxesOnly = cargo.stream().allMatch(i -> puts(p.getInventory().getItem(i))); if (cargo.isEmpty()) { set(Do.GO_OLD); return null; }
            for (Home.Chest c : Home.chests()) if (!full.contains(c.pos()) && c.pos().closerThan(h.pos(), 48) && !todo.containsKey(c.pos()) && p.level().getBlockState(c.pos()).hasBlockEntity()) { at = c.pos(); break; }
            if (at == null || boxesOnly) { if (boxesOnly || !noRoom && cargo.stream().anyMatch(i -> boxItem(p.getInventory().getItem(i)) || puts(p.getInventory().getItem(i)))) { at = null; set(Do.PLACE); return null; } if (!todo.isEmpty() && space(p) > 8) { set(Do.GO_OLD); return null; } if (todo.isEmpty()) return finish(p) + " The chests here are full, so " + cargo.size() + (cargo.size() == 1 ? " stack is" : " stacks are") + " still in your bag."; return noRoom ? "I found no more room for chests within 6 blocks of the new home, and the ones here are full. Make some flat space and press Go on. Everything else is in my bag." : "The chests here are full and there's none left to put down. Put down one more, add it on the Work page, and press Go on. Everything else is in my bag."; }
            time = slot = settle = got = tries = 0; return null;
        }
        int r = Storage.use(p, at); if (r < 0 || time > 1200) { Storage.drop(p); full.add(at); at = null; return null; } if (r == 0 || time % Lag.gap() != 0) return null; var m = p.containerMenu;
        for (Slot s : m.slots) { if (s.container != p.getInventory() || !cargo.contains(s.getContainerSlot()) || s.getContainerSlot() < slot) continue; slot = s.getContainerSlot(); if (puts(s.getItem())) { slot++; continue; } int had = s.getItem().getCount(); ItemStack what = s.getItem().copy(); Gear.click(p, m, s.index, 0, ClickType.QUICK_MOVE); int n = had - s.getItem().getCount(); if (n > 0) { got += n; Craft.stored(what.getItem(), n); Storage.stored += n; } slot++; return null; }
        // the menu has the hotbar last, and a server can undo a click: again from the start until nothing goes in any more
        if (got > 0 && tries++ < 6) { slot = got = 0; return null; } if (settle++ < 3) return null;
        Craft.look(p, at); Storage.drop(p); full.add(at); tries = 0; at = null; return null;
    }
    /** One that stood at the old base and gets a place here as well, instead of going into a chest */
    private static boolean puts(ItemStack s) { return !noRoom && (boxItem(s) && boxes > placed || tables > set && s.getItem() instanceof BlockItem b && (b.getBlock() instanceof AbstractFurnaceBlock || b.getBlock() instanceof CraftingTableBlock || b.getBlock() instanceof AnvilBlock)); }
    private static String place(LocalPlayer p) {
        Shift.note = "putting the chests down";
        if (spot != null) { // it's down; a moment for the server to agree
            if (++still < 10 + 2 * Lag.gap()) return null; BlockPos b = spot; spot = null; still = 0; BlockState st = p.level().getBlockState(b); if (st.canBeReplaced()) return null; boolean chest = box(st); if (chest) placed++; else set++;
            if (chest && Home.chests().stream().noneMatch(c -> c.pos().equals(b))) { Home.Chest c = Storage.stand(p, b); Home.addChest(p, b, c == null ? Direction.UP : c.side()); } full.clear(); set(Do.UNLOAD); at = null; return null;
        }
        Item i = null; for (int k : spare(p)) { ItemStack s = p.getInventory().getItem(k); if (boxItem(s)) { i = s.getItem(); break; } if (puts(s) && i == null) i = s.getItem(); } if (i == null) { set(Do.UNLOAD); at = null; return null; }
        int r = Storage.put(p, i); if (r == 1 && Storage.put != null) { spot = Storage.put; still = 0; Storage.drop(p); return null; } if (r == 0 && time < 700) return null;
        Storage.drop(p); noRoom = true; RunLog.add("Moving: no room for more chests around the new home"); set(Do.UNLOAD); at = null; return null;
    }
    private static String finish(LocalPlayer p) {
        String s = "Moved in: " + moved + " items and " + boxes + (boxes == 1 ? " box" : " boxes") + " in " + trips + (trips == 1 ? " trip." : " trips.") + (left.isEmpty() ? "" : " Still at the old base: " + String.join(", ", left.stream().distinct().limit(5).toList()) + "."); old = null; todo.clear(); kept.clear(); save(); return s;
    }
    static void quit(LocalPlayer p) { if (p != null) Storage.drop(p); at = null; save(); }
    /** The old base stays protected until everything is out. */
    static Home.Spot guards() { return on() ? old : null; }
}
