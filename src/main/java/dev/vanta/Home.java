package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.phys.*;

/** Where home is, how to get there, and which containers to empty the bag into. */
final class Home {
    /** A place that can exist in some world, modded ones included. Anything else is a damaged file. */
    static boolean real(BlockPos b) { return Math.abs((long) b.getX()) <= 30_000_000 && Math.abs((long) b.getZ()) <= 30_000_000 && Math.abs((long) b.getY()) <= 4096; }
    /** A spot in a world. */
    record Spot(String dim, BlockPos pos) {
        static Spot of(LocalPlayer p) { return new Spot(p.level().dimension().location().toString(), p.blockPosition()); }
        static Spot read(String s) {
            try { String[] a = s.trim().split("\\s+"); BlockPos b = new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])); return a.length == 4 && a[0].indexOf(':') > 0 && net.minecraft.resources.ResourceLocation.tryParse(a[0]) != null && real(b) ? new Spot(a[0], b) : null; }
            catch (RuntimeException e) { return null; }
        }
        String write() { return dim + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ(); }
        boolean here(LocalPlayer p) { return p.level().dimension().location().toString().equals(dim); }
        boolean near(LocalPlayer p, double r) { return here(p) && p.position().distanceTo(Vec3.atBottomCenterOf(pos)) <= r; }
        String nice() { return pos.getX() + ", " + pos.getY() + ", " + pos.getZ(); }
    }
    /** A container, the side that was clicked, and where the player stood. */
    record Chest(BlockPos pos, Direction side, BlockPos stand) {
        static Chest read(String s) {
            try { String[] a = s.trim().split("\\s+"); int[] n = new int[6]; for (int i = 0; i < 6; i++) n[i] = Integer.parseInt(a[i < 3 ? i : i + 1]);
                BlockPos b = new BlockPos(n[0], n[1], n[2]), at = new BlockPos(n[3], n[4], n[5]); return a.length == 7 && real(b) && real(at) ? new Chest(b, Objects.requireNonNull(Direction.byName(a[3])), at) : null; }
            catch (RuntimeException e) { return null; }
        }
        String write() { return pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + side.getName() + " " + stand.getX() + " " + stand.getY() + " " + stand.getZ(); }
    }

    /** Which world or server the player is in, or null. */
    static String where() { var mc = Minecraft.getInstance(); if (mc.level == null) return null; if (mc.getSingleplayerServer() != null) return "world " + mc.getSingleplayerServer().getWorldData().getLevelName(); var s = mc.getCurrentServer(); return s == null ? null : s.ip.trim().toLowerCase(Locale.ROOT); }
    /** Home was saved on another server: its coordinates mean nothing here. */
    static boolean foreign() { String on = Fighter.HOME_ON.get(); if (on.isEmpty() || Fighter.HOME_POS.get().isEmpty()) return false; String w = where(); return w != null && !w.equals(on); }
    static void adopt() { String w = where(); if (w != null) Fighter.put(Fighter.HOME_ON, w); }
    static Spot spot() { return foreign() ? null : Spot.read(Fighter.HOME_POS.get()); }
    static boolean set() { return spot() != null; }
    static List<Chest> chests() { return foreign() ? List.of() : Shelf.open(); }
    /** Also the ones it has to leave alone */
    static List<Chest> all() { return foreign() ? List.of() : Shelf.all(); }
    /** The chest that was added last, or null when that didn't work */
    static BlockPos added;

    /** For tests: act as if the account isn't an admin. */
    static boolean noOp;
    static boolean admin(LocalPlayer p) { return !noOp && p.hasPermissions(2); }

    static void here(LocalPlayer p) {
        Spot old = spot(), now = Spot.of(p);
        boolean moved = old == null || old.pos().distSqr(now.pos()) > 32 * 32 || !old.dim().equals(now.dim());
        if (moved && old != null && !foreign()) Move.remember(old);
        Fighter.put(Fighter.HOME_POS, now.write()); Fighter.put(Fighter.HOME_ON, where() == null ? "" : where());
        int n = Fighter.CHESTS.get().size();
        if (moved) { Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.KIT_BOX, ""); Fighter.put(Fighter.BIN, ""); if (n > 0) Fighter.say("That's a new place, so add your chests again."); }
        String c = command();
        if (!admin(p) && (c.equals("home") || c.startsWith("home "))) p.connection.sendCommand("set" + c);
        Waypoints.save("Vanta home", now, 0x9B5CFF);
        Fighter.say("Home is here, at " + now.nice() + ".");
    }
    static String command() { return clean(Fighter.HOME_CMD.get()); }
    static String clean(String s) { s = s.trim(); return s.startsWith("/") ? s.substring(1).trim() : s; }

    static String addChest(LocalPlayer p, BlockPos b, Direction side) {
        List<String> l = new ArrayList<>(Fighter.CHESTS.get()); l.add(new Chest(b.immutable(), side, p.blockPosition()).write()); Fighter.put(Fighter.CHESTS, l); added = b.immutable(); Shelf.added(added); return p.level().getBlockState(b).getBlock().getName().getString() + " added. I'll unload there.";
    }
    /** Adds the container under the crosshair. Returns what happened. */
    static String addChest(LocalPlayer p) {
        Spot h = spot(); added = null;
        if (h == null) return "Set home first.";
        if (!h.near(p, 48)) return "That's too far from home. It has to be within 48 blocks.";
        if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK) return "Look at a chest, then try again.";
        var s = p.level().getBlockState(b.getBlockPos());
        if (!s.hasBlockEntity()) return "That's " + s.getBlock().getName().getString() + ". Look at a chest or other storage.";
        List<String> l = new ArrayList<>(Fighter.CHESTS.get());
        l.removeIf(x -> { Chest c = Chest.read(x); return c == null || c.pos().equals(b.getBlockPos()); });
        l.add(new Chest(b.getBlockPos(), b.getDirection(), p.blockPosition()).write());
        Fighter.put(Fighter.CHESTS, l); added = b.getBlockPos().immutable(); Shelf.added(added);
        return s.getBlock().getName().getString() + " added. I'll unload there.";
    }

    static boolean bin(net.minecraft.world.level.block.state.BlockState s) { String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); return id.contains("trash") || id.contains("void") || id.contains("incinerat"); }
    /** Marks the block under the crosshair as the trash can. */
    static String addBin(LocalPlayer p) {
        Spot h = spot();
        if (h == null) return "Set home first.";
        if (!h.near(p, 48)) return "That's too far from home. It has to be within 48 blocks.";
        if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK || !p.level().getBlockState(b.getBlockPos()).hasBlockEntity()) return "Look at your trash can, then try again.";
        if (!bin(p.level().getBlockState(b.getBlockPos()))) return "That doesn't look like a trash can: " + p.level().getBlockState(b.getBlockPos()).getBlock().getName().getString();
        Fighter.put(Fighter.BIN, new Chest(b.getBlockPos().immutable(), b.getDirection(), p.blockPosition()).write());
        return "Got it. Rubbish goes in there.";
    }
    static String addKitBox(LocalPlayer p) {
        Spot h = spot();
        if (h == null) return "Set home first.";
        if (!h.near(p, 48)) return "That's too far from home. It has to be within 48 blocks.";
        if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK || !p.level().getBlockState(b.getBlockPos()).hasBlockEntity()) return "Look at a chest before you open this menu.";
        Fighter.put(Fighter.KIT_BOX, new Chest(b.getBlockPos().immutable(), b.getDirection(), p.blockPosition()).write());
        return "Got it. The kit comes from there first.";
    }
    static void teleport(LocalPlayer p, Spot to) {
        p.connection.sendCommand("execute in " + to.dim() + " run tp @s " + (to.pos().getX() + 0.5) + " " + to.pos().getY() + " " + (to.pos().getZ() + 0.5));
    }
}
