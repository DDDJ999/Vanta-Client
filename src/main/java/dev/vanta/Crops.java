package dev.vanta;

import java.util.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.phys.*;

/** Picks ripe crops of any mod and plants them again. Only ever touches what's fully grown, and never jumps on farmland. */
final class Crops {
    /** What to do with a block: nothing, break it and plant it again, break it because the rest grows back, or pick it with a right click. */
    private static final int NO = 0, PLANT = 1, CUT = 2, PICK = 3;
    private record Seed(Block crop, Item item, int at) {}

    // ---------------------------------------------------------------- what's ripe

    /** Any block this knows how to farm, ripe or not */
    static boolean crop(Block b) { return b instanceof CropBlock || b instanceof NetherWartBlock || b instanceof SweetBerryBushBlock || b instanceof SugarCaneBlock || b instanceof CactusBlock || b instanceof BambooStalkBlock || b == Blocks.PUMPKIN || b == Blocks.MELON; }
    private static boolean tall(Block b) { return b instanceof SugarCaneBlock || b instanceof CactusBlock || b instanceof BambooStalkBlock; }
    static int how(BlockGetter l, BlockPos b, BlockState s) {
        Block k = s.getBlock(); if (!crop(k)) return NO;
        try {
            if (k instanceof CropBlock c) {
                if (!c.isMaxAge(s) || l.getBlockState(b.below()).is(k)) return NO;
                if (k.getClass().getSimpleName().startsWith("RicePanicle")) return CUT; // the plant below stays and grows a new one
                return seed(l, b, s) != null ? PLANT : PICK; // tomatoes on a rope and the like: breaking those would end them
            }
            if (k instanceof NetherWartBlock) return s.getValue(NetherWartBlock.AGE) >= 3 ? PLANT : NO;
            if (k instanceof SweetBerryBushBlock) return s.getValue(SweetBerryBushBlock.AGE) >= 3 ? PICK : NO;
            if (tall(k)) return l.getBlockState(b.below()).is(k) && !l.getBlockState(b.below(2)).is(k) && l.getBlockState(b.above()).is(k) ? CUT : NO; // the second block from the ground, everything above falls with it
            // a pumpkin or melon counts only with its stem next to it, so nobody's build gets eaten
            for (Direction d : Direction.Plane.HORIZONTAL) { BlockState o = l.getBlockState(b.relative(d)); if (o.getBlock() instanceof AttachedStemBlock && o.getValue(AttachedStemBlock.FACING) == d.getOpposite()) return CUT; }
        } catch (RuntimeException | LinkageError e) { /* somebody's odd crop: leave it alone */ }
        return NO;
    }
    /** What to plant to get the same crop again, or null when breaking it would lose it. */
    static Item seed(BlockGetter l, BlockPos b, BlockState s) {
        try { ItemStack x = s.getBlock().getCloneItemStack((LevelReader) l, b, s); return x.getItem() instanceof BlockItem i && i.getBlock() == s.getBlock() ? x.getItem() : null; } catch (RuntimeException | LinkageError e) { return null; }
    }
    static String id(Block b) { return BuiltInRegistries.BLOCK.getKey(b).toString(); }
    static boolean chosen(Block b) { return Fighter.CROPS.get().isEmpty() || Fighter.CROPS.get().contains(id(b)); }
    static void toggle(Block b) { List<String> l = new ArrayList<>(Fighter.CROPS.get()); if (!l.remove(id(b))) l.add(id(b)); Fighter.put(Fighter.CROPS, l); }

    /** Goes through the land around a spot. Sections without any crop are skipped by their short list of kinds, so it's quick. */
    private static void scan(Level l, BlockPos c, int r, java.util.function.BiConsumer<BlockPos, BlockState> to) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int cx = c.getX() - r >> 4; cx <= c.getX() + r >> 4; cx++) for (int cz = c.getZ() - r >> 4; cz <= c.getZ() + r >> 4; cz++) {
            ChunkAccess k = l.getChunk(cx, cz, ChunkStatus.FULL, false); if (k == null) continue;
            LevelChunkSection[] all = k.getSections();
            for (int i = 0; i < all.length; i++) {
                int y0 = k.getSectionYFromSectionIndex(i) << 4; if (y0 > c.getY() + 10 || y0 + 15 < c.getY() - 10 || all[i].hasOnlyAir() || !all[i].getStates().maybeHas(s -> crop(s.getBlock()))) continue;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) { int X = (cx << 4) + x, Z = (cz << 4) + z; if (Math.abs(X - c.getX()) > r || Math.abs(Z - c.getZ()) > r) continue;
                    for (int y = 0; y < 16; y++) { if (Math.abs(y0 + y - c.getY()) > 10) continue; BlockState s = all[i].getBlockState(x, y, z); if (crop(s.getBlock())) to.accept(q.set(X, y0 + y, Z), s); } }
            }
        }
    }
    /** The kinds growing around here, for the menu */
    static List<Block> kinds(LocalPlayer p) { Map<Block, Integer> n = new HashMap<>(); scan(p.level(), p.blockPosition(), Fighter.CROP_RANGE.get(), (b, s) -> n.merge(s.getBlock(), 1, Integer::sum)); List<Block> l = new ArrayList<>(n.keySet()); l.sort(Comparator.comparingInt((Block b) -> -n.get(b)).thenComparing(Crops::id)); return l; }
    static List<BlockPos> ripe(LocalPlayer p, BlockPos c, int r) { List<BlockPos> l = new ArrayList<>(); scan(p.level(), c, r, (b, s) -> { if (l.size() < 4000 && chosen(s.getBlock()) && how(p.level(), b, s) != NO) l.add(b.immutable()); }); return l; }

    // ---------------------------------------------------------------- the round

    private static BlockPos center, dig, planting; private static BlockState was; private static Item again;
    private static int time, digFor, pause, scanAt, dropFor, plantTry; private static long unloaded;
    private static final List<BlockPos> todo = new ArrayList<>(); private static final Map<BlockPos, Seed> empty = new LinkedHashMap<>();
    private static final Map<BlockPos, Integer> skip = new HashMap<>(), tried = new HashMap<>(); private static final Map<Integer, Integer> skipDrop = new HashMap<>(); private static final Set<Item> seeds = new HashSet<>();
    static int picked, planted;

    static void begin(LocalPlayer p) { center = p.blockPosition(); dig = planting = null; time = digFor = pause = scanAt = dropFor = plantTry = 0; unloaded = 0; todo.clear(); empty.clear(); skip.clear(); tried.clear(); skipDrop.clear(); seeds.clear(); picked = planted = 0; Feet.stop(); }
    static String line() { return picked + " picked   " + planted + " planted"; }

    /** One tick of farming. Null while it's at it, "unload" to take things home, otherwise why it's finished. */
    static String tick(LocalPlayer p) {
        time++; Feet.soft();
        if (!Gear.handsFree(p)) return null;
        if (pause > 0) { pause--; return null; }
        if (dig != null) { digging(p); return null; }
        if (plant(p)) return null;
        // everything in reach before taking another step
        BlockPos near = null; double top = 1e9;
        for (Iterator<BlockPos> i = todo.iterator(); i.hasNext(); ) { BlockPos b = i.next(); double d = p.getEyePosition().distanceToSqr(Vec3.atCenterOf(b)); if (d > 4.1 * 4.1) continue; if (!good(p, b)) { i.remove(); continue; } if (d < top && Feet.clear(p, p.getEyePosition(), b)) { top = d; near = b; } }
        if (near != null && p.onGround()) { Feet.stop(); start(p, near); return null; }
        Item from = drops(p); if (from != null) { Shift.note = "picking up the harvest"; return null; }
        // then to a bare spot it has a seed for, then to the next ripe one
        for (var e : empty.entrySet()) if (p.getInventory().countItem(e.getValue().item) > 0 && free(e.getKey())) { Shift.note = "going back to plant"; if (Feet.go(p, e.getKey()) < 0) skip.put(e.getKey(), time + 1200); return null; }
        BlockPos next = null; top = 1e9; for (BlockPos b : todo) if (free(b)) { double d = b.distSqr(p.blockPosition()); if (d < top) { top = d; next = b; } }
        if (next != null) { Shift.note = "going to the next crop"; if (Feet.go(p, next) < 0) { skip.put(next, time + 1200); RunLog.add("I can't get to the " + p.level().getBlockState(next).getBlock().getName().getString() + " at " + next.toShortString()); } return null; }
        if (time >= scanAt) { scanAt = time + 60; todo.clear(); for (BlockPos b : ripe(p, center, Fighter.CROP_RANGE.get())) if (free(b)) todo.add(b); if (!todo.isEmpty()) return null; }
        else return null;
        // nothing ripe any more
        if (Fighter.CROP_STAY.get()) {
            Shift.note = "waiting for the crops to grow"; scanAt = time + 200;
            if (System.currentTimeMillis() - unloaded > 180_000 && Home.set() && !Home.chests().isEmpty() && !Gear.spare(p, Shift.own()).isEmpty()) { unloaded = System.currentTimeMillis(); return "unload"; }
            return null;
        }
        return picked == 0 ? "I see no ripe crops within " + Fighter.CROP_RANGE.get() + " blocks." : "I picked " + picked + " crops and planted " + planted + " again.";
    }
    private static boolean free(BlockPos b) { return skip.getOrDefault(b, 0) <= time; }
    private static boolean good(LocalPlayer p, BlockPos b) { BlockState s = p.level().getBlockState(b); return free(b) && chosen(s.getBlock()) && how(p.level(), b, s) != NO; }

    private static void start(LocalPlayer p, BlockPos b) {
        BlockState s = p.level().getBlockState(b); int h = how(p.level(), b, s);
        if (tried.merge(b, 1, Integer::sum) > 3) { tried.remove(b); skip.put(b, time + 6000); return; } // it comes back every time, or a click does nothing
        if (h == PICK) { // with something harmless in the hand: bone meal would only make it grow
            Shift.note = "picking " + name(s); if (!harmless(p)) return;
            use(p, b, Vec3.atCenterOf(b), Direction.UP); picked++; pause = 6 + 2 * Lag.gap(); return;
        }
        dig = b; was = s; digFor = 0; again = h == PLANT ? seed(p.level(), b, s) : null; if (again != null) seeds.add(again);
        Shift.note = "harvesting " + name(s); digging(p);
    }
    private static String name(BlockState s) { return s.getBlock().getName().getString().toLowerCase(Locale.ROOT); }
    private static void digging(LocalPlayer p) {
        BlockState s = p.level().getBlockState(dig);
        if (!s.is(was.getBlock())) { picked++; if (again != null) empty.put(dig, new Seed(was.getBlock(), again, time)); todo.remove(dig); dig = null; pause = 1; return; }
        // it changed under its hands, so it isn't ripe any more
        if (how(p.level(), dig, s) == NO || ++digFor > 120 || p.getEyePosition().distanceTo(Vec3.atCenterOf(dig)) > 4.6) { Minecraft.getInstance().gameMode.stopDestroyBlock(); todo.remove(dig); dig = null; return; }
        if (s.getDestroySpeed(p.level(), dig) > 0) { int at = p.getInventory().selected; float v = p.getInventory().getItem(at).getDestroySpeed(s); for (int i = 0; i < 9; i++) { ItemStack x = p.getInventory().getItem(i); if (Gear.works(x) && x.getDestroySpeed(s) > v) { v = x.getDestroySpeed(s); at = i; } } if (p.getInventory().selected != at) { p.getInventory().selected = at; return; } }
        Base.allow(dig); Fighter.look(p, Vec3.atCenterOf(dig));
        Minecraft.getInstance().gameMode.continueDestroyBlock(dig, Direction.UP); p.swing(InteractionHand.MAIN_HAND);
    }
    /** Puts the seed back where a crop was. True while it's at it. */
    private static boolean plant(LocalPlayer p) {
        if (planting != null) {
            Seed s = empty.get(planting); BlockState now = p.level().getBlockState(planting);
            if (s == null || now.is(s.crop)) { if (s != null) planted++; empty.remove(planting); tried.remove(planting); planting = null; plantTry = 0; return false; }
            if (p.getInventory().countItem(s.item) == 0) { planting = null; plantTry = 0; return false; }
            if (++plantTry > 4) { RunLog.add("I couldn't plant " + Craft.name(s.item) + " at " + planting.toShortString()); empty.remove(planting); planting = null; plantTry = 0; return false; }
        } else for (Iterator<Map.Entry<BlockPos, Seed>> i = empty.entrySet().iterator(); i.hasNext(); ) {
            var e = i.next(); BlockState now = p.level().getBlockState(e.getKey());
            if (now.is(e.getValue().crop)) { i.remove(); planted++; continue; } // something else planted it already
            if (!now.canBeReplaced() || time - e.getValue().at > 12000) { i.remove(); continue; }
            if (p.getInventory().countItem(e.getValue().item) == 0 || p.getEyePosition().distanceTo(Vec3.atBottomCenterOf(e.getKey())) > 4.2) continue;
            planting = e.getKey(); break;
        }
        if (planting == null) return false;
        Seed s = empty.get(planting); Shift.note = "planting " + Craft.name(s.item).toLowerCase(Locale.ROOT); Feet.stop();
        if (!hold(p, x -> x.is(s.item))) { plantTry--; return true; }
        use(p, planting.below(), Vec3.atBottomCenterOf(planting), Direction.UP); pause = 2 + Lag.gap(); return true;
    }

    // ---------------------------------------------------------------- hands, shared with the animals

    static void use(LocalPlayer p, BlockPos b, Vec3 to, Direction side) {
        Fighter.look(p, to); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(to, side, b, false)); p.swing(InteractionHand.MAIN_HAND);
    }
    /** Puts something from the bag into the hand. True once it's there. */
    static boolean hold(LocalPlayer p, java.util.function.Predicate<ItemStack> f) {
        if (f.test(p.getMainHandItem())) return true;
        for (int i = 0; i < 9; i++) if (f.test(p.getInventory().getItem(i))) { p.getInventory().selected = i; pause = 1; return false; }
        for (int i = 9; i < 36; i++) if (f.test(p.getInventory().getItem(i))) { Gear.click(p, p.inventoryMenu, i, 7, ClickType.SWAP); p.getInventory().selected = 7; pause = 2 + Lag.gap(); return false; }
        return false;
    }
    private static boolean harmless(LocalPlayer p) {
        java.util.function.Predicate<ItemStack> ok = s -> s.isEmpty() || s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.PICKAXES); if (ok.test(p.getMainHandItem())) return true;
        for (int i = 0; i < 9; i++) if (ok.test(p.getInventory().getItem(i))) { p.getInventory().selected = i; pause = 1; return false; }
        return !(p.getMainHandItem().is(Items.BONE_MEAL));
    }
    private static int dropId;
    /** Walks to something lying around. Null when there's nothing. */
    static Item drops(LocalPlayer p) {
        if (Gear.free(p) == 0) return null; int now = p.tickCount;
        ItemEntity i = p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(7, 2, 7), x -> x.getAge() > 8 && x.onGround() && skipDrop.getOrDefault(x.getId(), 0) < now && !Shift.bad(x.getItem())).stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
        if (i == null) { dropFor = 0; return null; }
        if (i.getId() != dropId) { dropId = i.getId(); dropFor = 0; } // each one gets its own time
        if (++dropFor < 100 && Feet.steer(p, i.position())) return i.getItem().getItem();
        if (Feet.to(p, BlockPos.containing(i.getX(), i.getY() + 0.3, i.getZ())) < 0 || ++dropFor > 120) { dropFor = 0; skipDrop.put(i.getId(), now + 1200); return drops(p); }
        return i.getItem().getItem();
    }

    /** A stack of every seed it needs stays in the bag, and a couple of stacks of feed for the animals. */
    static boolean keeps(LocalPlayer p, int slot) {
        ItemStack s = p.getInventory().getItem(slot); boolean mine = Shift.yard == 1 ? seeds.contains(s.getItem()) : Shift.yard == 2 && (Herd.feed(s) || s.getItem() instanceof ShearsItem && Fighter.HERD_SHEAR.get()); if (!mine) return false;
        int before = 0; for (int i = 0; i < slot; i++) if (p.getInventory().getItem(i).is(s.getItem())) before++; return before < (Shift.yard == 2 && !(s.getItem() instanceof ShearsItem) ? 2 : 1);
    }
    /** Something it should bring back from the chests at home */
    static boolean brings(LocalPlayer p, ItemStack s) {
        if (Shift.yard == 1) return empty.values().stream().anyMatch(x -> s.is(x.item)) && p.getInventory().countItem(s.getItem()) == 0;
        return Shift.yard == 2 && (Herd.feed(s) && p.getInventory().countItem(s.getItem()) < 32 || s.getItem() instanceof ShearsItem && Fighter.HERD_SHEAR.get() && Fighter.HERD.get().contains("minecraft:sheep") && p.getInventory().items.stream().noneMatch(x -> x.getItem() instanceof ShearsItem));
    }
}
