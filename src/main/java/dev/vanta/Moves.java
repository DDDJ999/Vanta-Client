package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

/** Movement a normal player can't do. Meant for your own server: others may see it as cheating. */
final class Moves {
    private static Vec3 ground = Vec3.ZERO;
    private static double lastY, fallen;
    private static int saves;
    private static boolean stepped, told;
    static int rescued;
    private static Vec3 after; private static int pulled, pulledFor; static boolean gentle;
    /** End of the tick: whatever moves the player before the next one is the server. */
    static void after(LocalPlayer p) { after = p == null ? null : p.position(); }
    private static void pulledBack(LocalPlayer p) {
        if (Go.moving() || Build.hopping()) return; // it asked for that itself
        if (pulledFor > 0 && --pulledFor == 0) pulled = 0;
        double d = after == null ? 0 : after.distanceTo(p.position());
        if (d < 0.05 || d > 8 || p.isPassenger() || Dig.comingBack()) return; // blocks that come back push the player around too
        pulledFor = 200;
        if (++pulled >= 6 && !gentle && Fighter.PARKOUR.get()) { gentle = true; told = false; tell(false); Fighter.say("The server keeps pulling me back, so I'm moving normally from here on."); }
    }

    static void newWorld() { ground = Vec3.ZERO; lastY = 0; pushing = 0; told = false; stepped = false; gentle = false; pulled = 0; after = null; pulledFor = 0; fallen = 0; saves = 0; }

    /** Lets Baritone plan jumps it normally avoids. Runs once, and again when the setting changes. */
    static void tell(boolean on) {
        for (String s : new String[]{"allowParkour", "allowParkourPlace", "allowParkourAscend", "allowDiagonalAscend", "allowDiagonalDescend"})
            if (!Terrain.setValue(s, on)) BaritoneLink.command("set " + s + " " + on);
        // Baritone must keep jumping by itself: other mods can take the higher step away at any moment
        if (!Terrain.setValue("assumeStep", false)) BaritoneLink.command("set assumeStep false");
        if (!Terrain.setValue("maxFallHeightNoWater", on ? 30 : 3)) BaritoneLink.command("set maxFallHeightNoWater " + (on ? 30 : 3));
    }

    static void tick(LocalPlayer p, boolean bot) {
        pulledBack(p);
        boolean on = Fighter.PARKOUR.get() && !gentle;
        if (bot && BaritoneLink.installed() && told != on) { told = on; tell(on); }
        boolean step = on && bot;
        if (step ? Port.step(p) != 1.05f : stepped) Port.step(p, step ? 1.05f : 0.6f); // dying gives a new player, so check every time
        stepped = step;
        if (bot) ledge(p); else pushing = 0;
        double y = p.getY(), dy = y - lastY;
        lastY = y;
        if (p.onGround() || p.isInWater() || p.onClimbable()) Extras.landed();
        else if (bot && p.getDeltaMovement().y < -0.35 && !p.getAbilities().flying && !p.isFallFlying() && Extras.canJump(p)) { // the real thing first: the double jump from Cloud in a Bottle
            boolean dead = deadly(p); if (dead || p.fallDistance > 3.5f && floor(p) < 2.2) { Extras.jump(p); if (dead) { Vec3 d = ground.subtract(p.position()).multiply(1, 0, 1); double n = d.length(); if (n > 0.01) { d = d.scale(Math.min(0.5, n * 0.2) / n); p.setDeltaMovement(d.x, p.getDeltaMovement().y, d.z); } } return; }
        }
        if (p.onGround() || p.isInWater() || p.onClimbable() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying()) {
            fallen = 0;
            if (p.onGround()) { ground = p.position(); saves = 0; }
            return;
        }
        if (!on || Math.abs(dy) > 20) { fallen = 0; return; }
        // Touching down in the server's eyes every two blocks keeps a fall from ever adding up
        if (dy < 0) fallen -= dy; else fallen = 0;
        if (fallen > 1.8 && !DuelTech.diving(p)) { fallen = 0; p.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true)); p.fallDistance = 0; }

        if (!bot) return;
        if (p.getDeltaMovement().y < -0.35 && saves < 12 && deadly(p)) {
            if (saves++ == 0) rescued++;
            Vec3 d = ground.subtract(p.position()).multiply(1, 0, 1);
            double n = d.length(), s = Math.min(0.45, n * 0.2);
            if (n > 0.01) d = d.scale(s / n);
            p.setDeltaMovement(d.x, y < ground.y + 0.5 ? 0.62 : 0.3, d.z);
        }
    }
    private static int pushing;
    static int hops;
    /** Jumps when it has been walking into a one block step for a moment. */
    private static void ledge(LocalPlayer p) {
        boolean trying = p.input != null && (p.input.forwardImpulse != 0 || p.input.leftImpulse != 0);
        if (!p.onGround() || !p.horizontalCollision || !trying || Fighter.fighting) { pushing = 0; return; }
        if (++pushing < 8 || !step(p)) return;
        pushing = -6; hops++;
        p.jumpFromGround();
    }
    /** Touching a step that's too high to walk up, with room to stand on top. */
    static boolean step(LocalPlayer p) {
        var l = p.level(); var box = p.getBoundingBox().deflate(0.01, 0, 0.01).move(0, 0.01, 0);
        if (!l.noCollision(p, box.move(0, 1.2, 0))) return false;
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) { double x = d.getStepX() * 0.1, z = d.getStepZ() * 0.1; if (!l.noCollision(p, box.move(x, 0, z)) && l.noCollision(p, box.move(x, 1.2, z))) return true; }
        return false;
    }
    /** How far down the next solid block is, up to 4 */
    private static double floor(LocalPlayer p) { for (int i = 0; i < 4; i++) { BlockPos b = BlockPos.containing(p.getX(), p.getY() - i - 0.01, p.getZ()); if (!p.level().getBlockState(b).getCollisionShape(p.level(), b).isEmpty()) return p.getY() - b.getY() - 1; } return 4; }
    /** Lava or nothing at all in the column below, before any floor. */
    private static boolean deadly(LocalPlayer p) {
        BlockPos.MutableBlockPos b = p.blockPosition().mutable();
        int low = p.level().getMinBuildHeight();
        for (int i = 0; i < 12; i++, b.move(0, -1, 0)) {
            if (b.getY() < low) return true;
            var s = p.level().getBlockState(b);
            if (s.getFluidState().is(FluidTags.LAVA)) return !p.fireImmune();
            if (s.getFluidState().is(FluidTags.WATER) || !s.getCollisionShape(p.level(), b).isEmpty()) return false;
        }
        for (int y = b.getY(); y >= low; y--) { b.setY(y); if (!p.level().getBlockState(b).isAir()) return false; }
        return true;
    }
}
