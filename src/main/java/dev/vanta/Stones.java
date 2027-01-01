package dev.vanta;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Waystones: travels with the waystones the player has activated. Uses the mod's own screen and buttons, so its cost and cooldown count as always. */
final class Stones {
    /** One the player has been to. it = the mod's own object */
    record Stone(Object it, UUID id, String name, String dim, BlockPos pos) {
        boolean here(LocalPlayer p) { return p.level().dimension().location().toString().equals(dim); }
        double from(double x, double z) { return Math.hypot(pos.getX() + 0.5 - x, pos.getZ() + 0.5 - z); }
    }
    private static final String MOD = "net.blay09.mods.waystones.";
    /** Comes with the next update, once it has been through its test. */
    static boolean ready = Boolean.getBoolean("vanta.next");
    static boolean installed() { return ready && net.neoforged.fml.ModList.get().isLoaded("waystones"); }

    // ---------------------------------------------------------------- what the mod knows

    private static boolean looked; private static Class<?> player, way, mode, button; private static String broken = "";
    private static boolean ready() {
        if (!looked) { looked = true; if (installed()) try {
            player = Class.forName(MOD + "core.PlayerWaystoneManager"); way = Class.forName(MOD + "api.IWaystone"); mode = Class.forName(MOD + "core.WarpMode"); button = Class.forName(MOD + "client.gui.widget.WaystoneButton");
        } catch (ReflectiveOperationException | LinkageError e) { broken(e); } }
        return player != null && button != null;
    }
    private static void broken(Throwable e) { player = null; broken = "I can't use this version of Waystones."; RunLog.add("I can't use this version of Waystones: " + e); }
    static String problem() { ready(); return !installed() ? "Waystones isn't installed" : broken; }
    private static List<Stone> known = List.of(); private static long read;
    /** The activated ones, as the server told this game. */
    static List<Stone> all(LocalPlayer p) {
        if (!ready()) return List.of(); if (System.currentTimeMillis() - read < 2000) return known; read = System.currentTimeMillis();
        List<Stone> l = new ArrayList<>();
        try {
            for (Object w : (List<?>) player.getMethod("getWaystones", net.minecraft.world.entity.player.Player.class).invoke(null, p)) {
                if (w == null || !(Boolean) way.getMethod("isValid").invoke(w)) continue; String n = (String) way.getMethod("getName").invoke(w);
                l.add(new Stone(w, (UUID) way.getMethod("getWaystoneUid").invoke(w), n == null || n.isEmpty() ? "Waystone" : n, ((ResourceKey<?>) way.getMethod("getDimension").invoke(w)).location().toString(), (BlockPos) way.getMethod("getPos").invoke(w)));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { broken(e); }
        l.sort(Comparator.comparing((Stone s) -> !s.here(p)).thenComparingDouble(s -> s.from(p.getX(), p.getZ()))); return known = List.copyOf(l);
    }
    /** What the mod will ask for it, in levels, or -1 when there aren't enough. */
    private static int cost(LocalPlayer p, Stone to, String how, Stone from) {
        try {
            if (!(Boolean) player.getMethod("mayTeleportToWaystone", net.minecraft.world.entity.player.Player.class, way).invoke(null, p, to.it)) return -1;
            Object m = mode.getField(how).get(null); int n = (Integer) player.getMethod("predictExperienceLevelCost", net.minecraft.world.entity.Entity.class, way, mode, way).invoke(null, p, to.it, m, from == null ? null : from.it);
            return n > p.experienceLevel && !p.getAbilities().instabuild ? -1 : n;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return -1; }
    }
    private static Item item(String s) { return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("waystones", s)); }
    private static int slot(LocalPlayer p, Item i) { if (i != Items.AIR) for (int k = 0; k < 36; k++) if (p.getInventory().getItem(k).is(i)) return k; return -1; }
    private static boolean charged(LocalPlayer p, int at) { try { return (Boolean) player.getMethod("canUseWarpStone", net.minecraft.world.entity.player.Player.class, ItemStack.class).invoke(null, p, p.getInventory().getItem(at)); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return false; } }
    private static boolean levelled(LocalPlayer p, Stone s) { return s.here(p) && s.from(p.getX(), p.getZ()) <= 24 && Math.abs(s.pos.getY() - p.getY()) <= 16 && !failed.contains(s.id); }

    // ---------------------------------------------------------------- deciding

    private enum Step { NONE, WALK, CLICK, USE, CHOOSE, LAND }
    private static Step step = Step.NONE; private static Stone to, from; private static Item with; private static int time, tries, pages, was = -1, back = -1; private static BlockPos stand; private static Vec3 left = Vec3.ZERO; private static String leftDim = "";
    private static final Set<UUID> failed = new HashSet<>(); private static long failedAt; static int used;
    static boolean busy() { return step != Step.NONE; }
    static String describe() { return switch (step) { case WALK -> "walking to a waystone"; case USE -> "using a " + (with == null ? "warp stone" : Craft.name(with).toLowerCase(Locale.ROOT)); default -> "taking a waystone"; }; }

    /** Finds a way to get to this waystone. False when there's none right now. */
    private static boolean plan(LocalPlayer p, Stone s, boolean scroll) {
        if (System.currentTimeMillis() - failedAt > 300_000) failed.clear();
        from = null; with = null;
        for (Stone x : all(p)) if (!x.id.equals(s.id) && levelled(p, x) && cost(p, s, "WAYSTONE_TO_WAYSTONE", x) >= 0) { from = x; break; }
        if (from == null) {
            Item stone = item("warp_stone"), paper = item("warp_scroll"); int a = slot(p, stone), b = slot(p, paper);
            if (a >= 0 && charged(p, a) && cost(p, s, "WARP_STONE", null) >= 0) with = stone; else if (scroll && b >= 0 && cost(p, s, "WARP_SCROLL", null) >= 0) with = paper; else return false;
        }
        to = s; tries = pages = time = 0; stand = null; left = p.position(); leftDim = p.level().dimension().location().toString(); BaritoneLink.command("cancel"); step = from != null ? Step.WALK : Step.USE; return true;
    }
    /** For a trip: only when it saves a good bit of walking. */
    static boolean shortcut(LocalPlayer p, BlockPos goal) {
        if (!installed() || !Fighter.STONES.get() || busy() || !ready()) return false;
        double straight = Math.hypot(goal.getX() + 0.5 - p.getX(), goal.getZ() + 0.5 - p.getZ()); if (straight < 350) return false;
        Stone best = null; double top = straight - 300; for (Stone s : all(p)) if (s.here(p) && !failed.contains(s.id)) { double d = s.from(goal.getX() + 0.5, goal.getZ() + 0.5) + 24; if (d < top) { top = d; best = s; } }
        if (best == null || !plan(p, best, false)) return false;
        Fighter.say("Taking the waystone " + best.name + ", which saves " + (int) (straight - top) + " blocks."); return true;
    }
    /** The Go button on the Travel page. */
    static void go(LocalPlayer p, Stone s) {
        Trip.cancel(false); failed.clear(); if (Shift.on) Shift.stop("Stopped working.");
        if (plan(p, s, true)) { Fighter.say("Going to " + s.name + "."); return; }
        String no = "I need a waystone within 24 blocks, or a charged warp stone or a warp scroll, and enough levels.";
        if (!s.here(p)) { Fighter.say(s.name + " is in another dimension. " + no); return; }
        Fighter.say(no + " Walking instead."); Trip.start(new Waypoints.Point(s.name, s.pos, Set.of(s.dim)));
    }

    // ---------------------------------------------------------------- doing it

    /** One tick. True while it's using the player. */
    static boolean tick(LocalPlayer p) {
        if (step == Step.NONE) return false;
        try { work(p); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { RunLog.add("Waystone: " + e); fail(p, "something went wrong with it"); }
        return step != Step.NONE;
    }
    private static boolean screen(LocalPlayer p) { return p.containerMenu.getClass().getName().equals(MOD + "menu.WaystoneSelectionMenu") && Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>; }
    private static void next(Step s) { step = s; time = 0; }
    private static void work(LocalPlayer p) throws ReflectiveOperationException {
        time++;
        // whatever else the player opened comes first
        if (step != Step.CHOOSE && step != Step.LAND && p.containerMenu != p.inventoryMenu && !screen(p)) { if (time > 200) fail(p, "another screen was open"); return; }
        switch (step) {
            case WALK -> {
                Vec3 mid = Vec3.atCenterOf(from.pos); if (p.level().isLoaded(from.pos) && !BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(from.pos).getBlock()).getNamespace().equals("waystones")) { fail(p, "the waystone " + from.name + " is gone"); return; }
                if (p.getEyePosition().distanceTo(mid) < 3.6 && p.onGround() && clear(p, mid)) { BaritoneLink.command("cancel"); next(Step.CLICK); return; }
                if (time > 900) { fail(p, "I can't get to the waystone " + from.name); return; }
                if (stand == null) stand = beside(p); if (stand == null) { fail(p, "there's no room next to the waystone " + from.name); return; }
                if (time % 100 == 1) BaritoneLink.command("goto " + stand.getX() + " " + stand.getY() + " " + stand.getZ());
            }
            case CLICK -> {
                if (screen(p)) { next(Step.CHOOSE); return; }
                if (p.isShiftKeyDown() || time % (10 + 4 * Lag.gap()) != 1) return; if (++tries > 4) { fail(p, "the waystone " + from.name + " didn't open"); return; }
                hold(p); Vec3 at = Vec3.atCenterOf(from.pos); Fighter.look(p, at); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
                Vec3 d = p.getEyePosition().subtract(at); Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.getNearest(d.x, 0, d.z), from.pos, false)); p.swing(InteractionHand.MAIN_HAND);
            }
            case USE -> { // hold it until its screen comes, as a player would. A hit starts it over.
                var key = Minecraft.getInstance().options.keyUse;
                if (screen(p)) { key.setDown(false); next(Step.CHOOSE); return; }
                int at = slot(p, with); if (at < 0 || time > 400) { fail(p, "the " + Craft.name(with).toLowerCase(Locale.ROOT) + " didn't work"); return; }
                if (at >= 9) { if (Gear.handsFree(p) && time % 6 == 1) { back = at; Gear.click(p, p.inventoryMenu, at, 7, ClickType.SWAP); } return; }
                if (p.getInventory().selected != at) { if (was < 0) was = p.getInventory().selected; p.getInventory().selected = at; return; }
                if (p.isUsingItem() || time % 20 != 5 || !p.onGround()) return; if (++tries > 5) { fail(p, "the " + Craft.name(with).toLowerCase(Locale.ROOT) + " didn't work"); return; }
                p.setXRot(-60); Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND); key.setDown(true); // up, so that it can't click a block
            }
            case CHOOSE -> { // press the button with its name, on whichever page it is
                if (!screen(p)) { if (time > 20) fail(p, "its screen closed"); return; }
                if (time < 6 + 2 * Lag.gap() || time % 4 != 0) return; var s = Minecraft.getInstance().screen; Button more = null;
                for (var c : s.children()) {
                    if (!button.isInstance(c)) continue; Field f = button.getDeclaredField("waystone"); f.setAccessible(true);
                    if (!to.id.equals(way.getMethod("getWaystoneUid").invoke(f.get(c)))) continue;
                    if (!((Button) c).active) { fail(p, "not enough levels for " + to.name); return; }
                    ((Button) c).onPress(); next(Step.LAND); return;
                }
                for (Class<?> k = s.getClass(); k != null && more == null; k = k.getSuperclass()) try { Field f = k.getDeclaredField("btnNextPage"); f.setAccessible(true); more = (Button) f.get(s); } catch (NoSuchFieldException e) { /* further up */ }
                if (more == null || !more.active || ++pages > 60) { fail(p, to.name + " isn't on its list"); return; } more.onPress();
            }
            case LAND -> {
                boolean moved = to.here(p) && p.position().distanceTo(Vec3.atCenterOf(to.pos)) < 12 && (!leftDim.equals(to.dim) || p.position().distanceTo(left) > 12 || time > 40);
                if (moved && time > 10) { used++; RunLog.add("Took the waystone to " + to.name); String n = to.name; reset(p); if (Trip.on()) Trip.carryOn(); else Fighter.say("I'm at " + n + "."); return; }
                if (time > 160) fail(p, "it didn't take me there, maybe it's cooling down");
            }
            default -> { }
        }
    }
    /** Something harmless in the hand, not a shard or a scroll of the mod's own. */
    private static void hold(LocalPlayer p) { if (!BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).getNamespace().equals("waystones")) return; for (int i = 0; i < 9; i++) if (!BuiltInRegistries.ITEM.getKey(p.getInventory().getItem(i).getItem()).getNamespace().equals("waystones")) { if (was < 0) was = p.getInventory().selected; p.getInventory().selected = i; return; } }
    private static boolean clear(LocalPlayer p, Vec3 at) { var h = p.level().clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), at, net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p)); return h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(from.pos) || h.getBlockPos().equals(from.pos.above()); }
    private static BlockPos beside(LocalPlayer p) {
        BlockPos best = null; double top = 1e9; Level l = p.level();
        for (BlockPos q : BlockPos.betweenClosed(from.pos.offset(-2, -1, -2), from.pos.offset(2, 1, 2))) {
            if (q.getX() == from.pos.getX() && q.getZ() == from.pos.getZ() || !l.getBlockState(q).getCollisionShape(l, q).isEmpty() || !l.getBlockState(q.above()).getCollisionShape(l, q.above()).isEmpty() || !l.getFluidState(q).isEmpty() || l.getBlockState(q.below()).getCollisionShape(l, q.below()).isEmpty()) continue;
            double d = Math.sqrt(q.distSqr(from.pos)) * 3 + Math.sqrt(q.distToCenterSqr(p.position())); if (d < top) { top = d; best = q.immutable(); }
        }
        return best;
    }
    private static void reset(LocalPlayer p) {
        boolean using = step == Step.USE; step = Step.NONE; time = 0; if (using) Minecraft.getInstance().options.keyUse.setDown(false);
        if (p != null) { if (using && p.isUsingItem()) Minecraft.getInstance().gameMode.releaseUsingItem(p); if (screen(p)) p.closeContainer(); if (back >= 9 && Gear.handsFree(p)) Gear.click(p, p.inventoryMenu, back, 7, ClickType.SWAP); if (was >= 0) p.getInventory().selected = was; }
        back = was = -1;
    }
    /** No luck: the rest is on foot. */
    private static void fail(LocalPlayer p, String why) {
        if (from != null) failed.add(from.id); if (to != null) failed.add(to.id); failedAt = System.currentTimeMillis(); String n = to.name, dim = to.dim; BlockPos b = to.pos; boolean here = to.here(p); BaritoneLink.command("cancel"); reset(p);
        if (Trip.on()) { RunLog.add("No waystone this time: " + why); Trip.carryOn(); return; }
        Fighter.say("I couldn't take the waystone: " + why + "." + (here ? " Walking instead." : "")); if (here) Trip.start(new Waypoints.Point(n, b, Set.of(dim)));
    }
    /** Stops halfway. True when it was at it. */
    static boolean stop() { if (step == Step.NONE) return false; reset(Minecraft.getInstance().player); return true; }
    static void newWorld() { step = Step.NONE; back = was = -1; known = List.of(); read = 0; failed.clear(); }
}
