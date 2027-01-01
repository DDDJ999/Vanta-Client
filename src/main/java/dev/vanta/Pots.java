package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;

/** Botany Pots: harvests the ordinary ones, and builds lines of hopper pots that empty into a chest through Pipez pipes. */
final class Pots {
    private static final String POT = "net.darkhax.botanypots.common.impl.block.entity.BotanyPotBlockEntity";
    static boolean here() { return net.neoforged.fml.ModList.get().isLoaded("botanypots"); }
    static boolean pipes() { return net.neoforged.fml.ModList.get().isLoaded("pipez"); }
    private static Object ask(Object o, String m) { try { return o.getClass().getMethod(m).invoke(o); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return null; } }
    private static boolean yes(Object o, String m) { return Boolean.TRUE.equals(ask(o, m)); }
    static boolean pot(BlockEntity b) { return b != null && b.getClass().getName().equals(POT); }
    private static boolean has(Object o, String m) { return ask(o, m) instanceof ItemStack s && !s.isEmpty(); }
    /** Whether the pot takes this in that place. Its screen has to be open. */
    private static boolean suits(AbstractContainerMenu m, int k, ItemStack s) { return k < m.slots.size() && m.getSlot(k).mayPlace(s); }
    static Item item(String id) { var r = ResourceLocation.tryParse(id); return r == null ? Items.AIR : BuiltInRegistries.ITEM.get(r); }
    static Item soil() { return item(Fighter.POT_SOIL.get()); }
    static Item plant() { return item(Fighter.POT_PLANT.get()); }
    static boolean hopperPot(ItemStack s) { var k = BuiltInRegistries.ITEM.getKey(s.getItem()); return k.getNamespace().equals("botanypots") && k.getPath().endsWith("hopper_botany_pot"); }
    private static final net.minecraft.tags.TagKey<Item> W1 = net.minecraft.tags.ItemTags.create(ResourceLocation.parse("c:tools/wrench")), W2 = net.minecraft.tags.ItemTags.create(ResourceLocation.parse("c:wrenches"));
    static boolean wrench(ItemStack s) { return !s.isEmpty() && (s.is(W1) || s.is(W2)); }
    static boolean pipe(ItemStack s) { return s.is(item("pipez:item_pipe")) && !s.isEmpty(); }

    // ---------------------------------------------------------------- hands and feet

    private static BlockPos stand, goal; private static int walk, pause; private static boolean gentle;
    private static final Map<BlockPos, Integer> skip = new HashMap<>();
    /** No digging and no bridging while it walks around at home. */
    private static void gentle(boolean on) {
        if (gentle == on) return; gentle = on; Base.gentle(on);
    }
    static void release() { gentle(false); sneak(false); goal = null; stand = null; }
    private static boolean crouch;
    /** Tells the server directly, so a sneak key set to toggle can't get stuck. */
    static void sneak(boolean on) {
        var p = Minecraft.getInstance().player; if (crouch == on) return; crouch = on; if (p == null) return;
        p.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p, on ? net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY : net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
    }
    private static boolean open(LocalPlayer p, BlockPos b) { var s = p.level().getBlockState(b); return s.getCollisionShape(p.level(), b).isEmpty() && s.getFluidState().isEmpty(); }
    private static boolean clear(LocalPlayer p, Vec3 eye, Vec3 to, BlockPos want) { var h = p.level().clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)); return h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(want); }
    /** Gets somewhere it can reach this point from. 1 = there, 0 = on the way, -1 = no way. */
    private static int idle; private static final Set<BlockPos> useless = new HashSet<>();
    private static double drop; // how much lower the eyes will be once it sneaks
    private static int near(LocalPlayer p, BlockPos b, Vec3 to, double reach, boolean look, Set<BlockPos> keep) {
        double eye = p.getEyeHeight() - drop; Vec3 now = p.getEyePosition().subtract(0, drop, 0);
        if (!b.equals(goal)) { goal = b; stand = null; walk = idle = 0; useless.clear(); }
        boolean fine = p.onGround() && (look ? now : p.position()).distanceTo(to) <= reach && !keep.contains(p.blockPosition()) && !keep.contains(p.blockPosition().above()) && (!look || clear(p, now, to, b));
        if (fine && (stand == null || !BaritoneLink.working() || p.blockPosition().equals(stand))) { if (BaritoneLink.working()) BaritoneLink.command("cancel"); return 1; }
        if (stand == null) {
            double top = 1e9; int r = look ? 3 : 1; BlockPos c = BlockPos.containing(to);
            for (BlockPos s : BlockPos.betweenClosed(c.offset(-r, look ? -3 : -1, -r), c.offset(r, 1, r))) {
                if (keep.contains(s) || keep.contains(s.above()) || !open(p, s) || !open(p, s.above()) || open(p, s.below())) continue;
                Vec3 at = Vec3.atBottomCenterOf(s), from = at.add(0, look ? eye : 0, 0);
                if (useless.contains(s) || from.distanceTo(to) > reach - 0.2) continue;
                // it rarely stops right in the middle, so the view has to be good from all over the block
                boolean see = true; if (look) for (double[] d : new double[][]{{0, 0}, {.3, .3}, {-.3, .3}, {.3, -.3}, {-.3, -.3}}) see &= clear(p, from.add(d[0], 0, d[1]), to, b);
                if (!see) continue;
                double v = at.distanceTo(p.position()) + from.distanceTo(to) * 0.7; if (v < top) { top = v; stand = s.immutable(); }
            }
            if (stand == null) return -1;
            gentle(true); walk = 0;
        }
        // there, and still can't do it from here: try another place
        idle = BaritoneLink.working() ? 0 : idle + 1;
        if (idle > 25 && walk > 5) { useless.add(stand); stand = null; idle = 0; return useless.size() > 8 ? -1 : 0; }
        if (walk++ % 100 == 0) BaritoneLink.command("goto " + stand.getX() + " " + stand.getY() + " " + stand.getZ());
        return walk > 500 ? -1 : 0;
    }
    /** Puts something from the bag in the hand. True once it's there. */
    private static boolean hold(LocalPlayer p, java.util.function.Predicate<ItemStack> f) {
        if (f.test(p.getMainHandItem())) return true;
        for (int i = 1; i < 8; i++) if (f.test(p.getInventory().getItem(i))) { p.getInventory().selected = i; pause = 3; return false; }
        for (int i = 0; i < 36; i++) if (f.test(p.getInventory().getItem(i))) { Gear.click(p, p.inventoryMenu, i < 9 ? i + 36 : i, 6, ClickType.SWAP); p.getInventory().selected = 6; pause = 4 + Lag.gap(); return false; }
        return false;
    }
    private static void use(LocalPlayer p, Vec3 to, BlockPos b, Direction side) {
        Fighter.look(p, to); turned(p, to, b, side);
    }
    /** Clicks without turning first. */
    private static void turned(LocalPlayer p, Vec3 to, BlockPos b, Direction side) {
        p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(to, side, b, false)); p.swing(InteractionHand.MAIN_HAND);
        pause = 6 + 2 * Lag.gap();
    }

    // ---------------------------------------------------------------- harvesting

    private static final Set<BlockPos> picked = new HashSet<>(); private static int round, gather; static int harvested;
    static void begin() { round = gather = 0; picked.clear(); skip.clear(); pause = 0; }
    static List<BlockEntity> all(LocalPlayer p) {
        List<BlockEntity> l = new ArrayList<>(); Home.Spot h = Home.spot(); if (h == null || !here()) return l;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) { var c = p.level().getChunk((h.pos().getX() >> 4) + x, (h.pos().getZ() >> 4) + z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false); if (c instanceof net.minecraft.world.level.chunk.LevelChunk k) for (BlockEntity b : k.getBlockEntities().values()) if (pot(b) && b.getBlockPos().distSqr(h.pos()) < 24 * 24) l.add(b); }
        return l;
    }
    static boolean ripe(BlockEntity b) { return !yes(b, "isHopper") && yes(b, "canHarvest") && has(b, "getSeedItem"); }
    static boolean hopper(BlockEntity b) { return yes(b, "isHopper"); }
    /** Picks every ripe pot once. True when there's nothing left to do. */
    static boolean harvest(LocalPlayer p) {
        if (++round > 6000) { release(); return true; }
        if (pause > 0) { pause--; return false; }
        if (gather == 0) {
            BlockEntity best = null; double top = 1e9;
            if (Gear.free(p) > 1) for (BlockEntity b : all(p)) if (ripe(b) && skip.getOrDefault(b.getBlockPos(), 0) < 3) { double d = b.getBlockPos().distToCenterSqr(p.position()); if (d < top) { top = d; best = b; } }
            if (best == null) { if (picked.isEmpty()) { release(); return true; } gather = 1; goal = null; return false; }
            BlockPos b = best.getBlockPos(); Vec3 to = Vec3.atLowerCornerWithOffset(b, 0.5, 0.35, 0.5); int r = near(p, b, to, 4.2, true, Set.of());
            if (r < 0) { skip.put(b.immutable(), 9); goal = null; } if (r <= 0) return false;
            // a hoe, a shovel or bone meal would do something to the pot instead
            if (!safe(p.getMainHandItem())) { for (int i = 0; i < 9; i++) if (safe(p.getInventory().getItem(i))) { p.getInventory().selected = i; pause = 3; return false; } }
            if (p.isShiftKeyDown()) return false;
            use(p, to, b, Direction.UP); skip.merge(b.immutable(), 1, Integer::sum); if (picked.add(b.immutable())) harvested++;
            return false;
        }
        if (++gather > 900) { release(); return true; }
        ItemEntity i = null; double top = 1e9;
        for (ItemEntity e : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(24, 5, 24))) { boolean ours = false; for (BlockPos b : picked) if (b.distToCenterSqr(e.position()) < 9) { ours = true; break; } if (ours && skip.getOrDefault(e.blockPosition(), 0) < 9) { double d = e.distanceToSqr(p); if (d < top) { top = d; i = e; } } }
        if (i == null || Gear.free(p) == 0) { release(); return true; }
        int r = near(p, i.blockPosition(), i.position(), 1.25, false, Set.of());
        if (r < 0 || r > 0 && gather % 40 == 39) { skip.put(i.blockPosition(), 9); goal = null; }
        return false;
    }
    private static boolean safe(ItemStack s) { return s.isEmpty() || s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.PICKAXES) || Port.edible(s) || Gear.BUILDING.contains(s.getItem()); }

    // ---------------------------------------------------------------- building a line

    private static BlockPos chest; private static Direction way; private static int at, tries, count; private static boolean fetched; private static String problem; private static final Set<BlockPos> planted = new HashSet<>(); private static final Set<BlockPos> line = new HashSet<>();
    static List<Kit.Entry> shopping; // what the chests at home should add to the bag, while building
    record Need(ItemStack icon, String name, int want, java.util.function.Predicate<ItemStack> is) {}
    static List<Need> needs(int n) {
        List<Need> l = new ArrayList<>(); Item pot = item("botanypots:terracotta_hopper_botany_pot");
        l.add(new Need(new ItemStack(pot), "Hopper pots", n, Pots::hopperPot)); l.add(new Need(new ItemStack(item("pipez:item_pipe")), "Item pipes", n, Pots::pipe));
        l.add(new Need(new ItemStack(soil()), "Soil", n, s -> s.is(soil()))); l.add(new Need(new ItemStack(plant()), "Plants", n, s -> s.is(plant()))); l.add(new Need(new ItemStack(item("pipez:wrench")), "Wrench", 1, Pots::wrench));
        return l;
    }
    static int have(LocalPlayer p, Need n) { int c = 0; for (ItemStack s : p.getInventory().items) if (n.is.test(s)) c += s.getCount(); return c; }
    /** Marks the chest being looked at, and the side it's looked at from. */
    static String aim(LocalPlayer p) {
        if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK || !p.level().getBlockState(b.getBlockPos()).hasBlockEntity() || b.getDirection().getAxis() == Direction.Axis.Y) return "Look at the side of the chest where the line should start, then open this menu.";
        chest = b.getBlockPos().immutable(); way = b.getDirection(); return "";
    }
    static String where() { return chest == null ? null : "From the chest at " + chest.toShortString() + " going " + way.getName(); }
    /** Why it can't be built, or null when it can. */
    static String check(LocalPlayer p) {
        if (!here() || !pipes()) return "This needs Botany Pots and Pipez.";
        if (chest == null) return "Look at the side of the chest where the line should start, then open this menu.";
        if (Home.spot() == null) return "Set home first.";
        if (!Home.spot().near(p, 64)) return "Come home first. It has to be within 64 blocks.";
        if (soil() == Items.AIR) return "Pick the soil first."; if (plant() == Items.AIR) return "Pick what to plant first.";
        int n = Fighter.POT_COUNT.get(), wrong = 0; BlockPos bad = null;
        for (int i = 1; i <= n; i++) { BlockPos b = chest.relative(way, i); if (!room(p, b, true) || !room(p, b.above(), false)) { wrong++; if (bad == null) bad = b; } }
        return wrong > 0 ? "No room at " + bad.toShortString() + ". It needs a clear strip, 2 high and " + n + " long." : null;
    }
    private static boolean isPipe(LocalPlayer p, BlockPos b) { return BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(b).getBlock()).toString().equals("pipez:item_pipe"); }
    private static boolean room(LocalPlayer p, BlockPos b, boolean pipe) { return p.level().getBlockState(b).canBeReplaced() && p.level().getFluidState(b).isEmpty() || (pipe ? isPipe(p, b) : pot(p.level().getBlockEntity(b)) && hopper(p.level().getBlockEntity(b))); }
    static void startBuild(LocalPlayer p) {
        count = Fighter.POT_COUNT.get(); at = 1; tries = pause = 0; fetched = false; problem = null; planted.clear(); skip.clear(); goal = null;
        line.clear(); for (int i = 1; i <= count; i++) { line.add(chest.relative(way, i)); line.add(chest.relative(way, i).above()); }
        shopping = new ArrayList<>(); int n = count;
        // whatever colors are in the bag already count, and stay in the bag
        Map<String, Integer> l = new LinkedHashMap<>(); int pots = 0;
        for (ItemStack x : p.getInventory().items) if (hopperPot(x) || wrench(x)) { l.merge(BuiltInRegistries.ITEM.getKey(x.getItem()).toString(), x.getCount(), Integer::sum); if (hopperPot(x)) pots += x.getCount(); }
        if (pots < n) l.merge("botanypots:terracotta_hopper_botany_pot", n - pots, Integer::sum);
        for (String x : new String[]{"pipez:item_pipe", Fighter.POT_SOIL.get(), Fighter.POT_PLANT.get()}) l.merge(x, n, Integer::sum);
        l.forEach((k, v) -> shopping.add(new Kit.Entry(k, v)));
        if (p.getInventory().items.stream().noneMatch(Pots::wrench)) shopping.add(new Kit.Entry("pipez:wrench", 1));
    }
    static void endBuild() { shopping = null; release(); }
    static String progress() { return "pot " + Math.min(at, count) + " of " + count; }
    private static boolean pulls(LocalPlayer p, BlockPos b) { Block k = p.level().getBlockState(b).getBlock(); try { return Boolean.TRUE.equals(k.getClass().getMethod("isExtracting", LevelAccessor.class, BlockPos.class, Direction.class).invoke(k, p.level(), b, Direction.UP)); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return false; } }
    private static String fail(String s) { return s + " I stopped at " + progress() + "."; }

    /** One step of building. Everything is read back from the world, so it can stop and carry on at any point. Returns why it's finished, or null. */
    static String build(LocalPlayer p) {
        if (!fetched) { fetched = true; for (Need n : needs(1)) if (have(p, n) == 0) return "I have no " + n.name.toLowerCase(Locale.ROOT) + ". Put some in my chests or your bag."; }
        if (pause > 0) { pause--; return null; }
        if (at > count) return "The line is done: " + count + " pots, emptying into the chest at " + chest.toShortString() + ".";
        if (tries > 8) return fail(problem == null ? "Something keeps going wrong." : problem);
        BlockPos b = chest.relative(way, at), t = b.above(); BlockEntity e = p.level().getBlockEntity(t);
        boolean menu = p.containerMenu != p.inventoryMenu;
        if (!isPipe(p, b)) {
            Shift.note = "placing a pipe, " + progress(); problem = "I can't place the pipe at " + b.toShortString() + ".";
            if (have(p, needs(1).get(1)) == 0) return fail("I'm out of pipes.");
            boolean floor = !open(p, b.below()); BlockPos on = floor ? b.below() : b.relative(way.getOpposite()); Direction side = floor ? Direction.UP : way;
            Vec3 to = Vec3.atCenterOf(on).add(Vec3.atLowerCornerOf(side.getNormal()).scale(0.5));
            return put(p, on, to, side, Pots::pipe);
        }
        if (!pot(e)) {
            Shift.note = "placing a pot, " + progress(); problem = "I can't place the pot at " + t.toShortString() + ".";
            if (have(p, needs(1).get(0)) == 0) return fail("I'm out of hopper pots.");
            return put(p, b, Vec3.atLowerCornerWithOffset(b, 0.5, 0.95, 0.5), Direction.UP, Pots::hopperPot);
        }
        if (!pulls(p, b)) {
            Shift.note = "setting the pipe to pull, " + progress(); problem = "I can't switch the pipe at " + b.toShortString() + " to pull.";
            Vec3 to = Vec3.atLowerCornerWithOffset(b, 0.5, 0.76, 0.5);
            // low enough to look in under the pot
            drop = p.getEyeHeight() - p.getEyeHeight(net.minecraft.world.entity.Pose.CROUCHING);
            int r = near(p, b, to, 3.6, true, line); drop = 0; if (r < 0) return fail("I can't get to the pipe at " + b.toShortString() + "."); if (r == 0) return null;
            if (!hold(p, Pots::wrench)) { if (have(p, needs(1).get(4)) == 0) return fail("I have no wrench."); return null; }
            if (!crouch) { sneak(true); pause = 6 + Lag.gap(); Fighter.look(p, to); return null; }
            // the pipe looks along the eyes to see which arm is meant, and sneaking eyes are lower
            Fighter.look(p, to.add(0, p.getEyeHeight() - p.getEyeHeight(net.minecraft.world.entity.Pose.CROUCHING), 0));
            tries++; turned(p, to, b, way.getClockWise()); return null;
        }
        if (crouch) { sneak(false); pause = 5; return null; }
        if (!planted.contains(t) && (!has(e, "getSoilItem") || !has(e, "getSeedItem"))) {
            Shift.note = "planting, " + progress(); problem = "I can't open the pot at " + t.toShortString() + ".";
            if (!menu) {
                Vec3 to = Vec3.atLowerCornerWithOffset(t, 0.5, 0.35, 0.5); int r = near(p, t, to, 4.2, true, line); if (r < 0) return fail("I can't get to the pot at " + t.toShortString() + "."); if (r == 0) return null;
                if (!safe(p.getMainHandItem())) { for (int i = 0; i < 9; i++) if (safe(p.getInventory().getItem(i))) { p.getInventory().selected = i; pause = 3; return null; } }
                tries++; use(p, to, t, way.getClockWise()); pause += 6; return null;
            }
            for (int k = 0; k < 2; k++) {
                Item want = k == 0 ? soil() : plant(); Slot s = p.containerMenu.getSlot(k); if (s.hasItem()) continue;
                if (!suits(p.containerMenu, k, new ItemStack(want))) { p.closeContainer(); return fail(new ItemStack(want).getHoverName().getString() + (k == 0 ? " isn't soil for these pots." : " doesn't grow in these pots.")); }
                int from = -1; for (Slot q : p.containerMenu.slots) if (q.container == p.getInventory() && q.getItem().is(want)) from = q.index;
                if (from < 0) { p.closeContainer(); return fail("I'm out of " + new ItemStack(want).getHoverName().getString() + "."); }
                Gear.click(p, p.containerMenu, from, 0, ClickType.PICKUP); Gear.click(p, p.containerMenu, k, 1, ClickType.PICKUP); Gear.click(p, p.containerMenu, from, 0, ClickType.PICKUP); pause = 6 + 2 * Lag.gap(); tries++; return null;
            }
            // soil decides what will grow, so a plant that's refused here would never have grown
            planted.add(t); p.closeContainer(); pause = 4; return null;
        }
        if (menu) { p.closeContainer(); pause = 3; return null; }
        at++; tries = 0; goal = null; return null;
    }
    private static String put(LocalPlayer p, BlockPos on, Vec3 to, Direction side, java.util.function.Predicate<ItemStack> what) {
        BlockPos b = on.relative(side); int r = near(p, b, Vec3.atCenterOf(b), 3.8, true, line);
        if (r < 0) return fail("I can't get close enough to " + b.toShortString() + "."); if (r == 0) return null;
        if (!hold(p, what)) return null;
        tries++; use(p, to, on, side); return null;
    }
}
