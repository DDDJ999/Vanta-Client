package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;

/** Goes back for what was lost in a death. */
final class Handy {
    // ---------------------------------------------------------------- what was lost

    private static Home.Spot died; private static long diedAt; private static boolean dead, told, on, there; private static int time, still, before; private static final Set<BlockPos> tried = new HashSet<>();
    static boolean fetching() { return on; }
    static void stop() { if (on) { on = false; Trip.guard = false; Feet.release(); if (BaritoneLink.working()) BaritoneLink.command("cancel"); } }
    static void newWorld() { stop(); died = null; dead = told = false; }
    private static int bag(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) n += s.getCount(); return n; }
    static String fetch(LocalPlayer p) {
        if (died == null) return "I don't know where you died. I only see it while the game is running."; if (on) return "I'm on my way already."; if (!BaritoneLink.installed()) return "I need Baritone for this."; boolean here = died.here(p), may = Home.admin(p);
        if (!here && !may) return "That was in another dimension, at " + died.nice() + ". Go there first, then say it again."; if (Shift.on) Shift.stop("Stopped, to get your things."); on = true; there = false; time = still = 0; before = bag(p); tried.clear(); if (Fighter.MODE.get() == Fighter.Mode.OFF) Fighter.put(Fighter.MODE, Fighter.Mode.AUTO);
        if (may && !died.near(p, 24)) Home.teleport(p, died); else if (!died.near(p, 3)) BaritoneLink.command("goto " + died.pos().getX() + " " + died.pos().getY() + " " + died.pos().getZ()); return "Going back to " + died.nice() + " for your things.";
    }
    private static void run(LocalPlayer p) {
        Trip.guard = true; time++; if (Shift.on) { on = false; return; } if (!died.here(p)) { if (time > 200) { stop(); Fighter.say("I couldn't get to where you died."); } return; } if (Fighter.fighting) return;
        if (!there) { if (died.near(p, 5)) { there = true; time = 0; BaritoneLink.command("cancel"); } else if (time > 6000 || time > 100 && !BaritoneLink.working() && time % 100 == 0 && ++still > 6) { stop(); Fighter.say("I can't get to where you died, at " + died.nice() + "."); } else if (time % 100 == 99 && !BaritoneLink.working()) BaritoneLink.command("goto " + died.pos().getX() + " " + died.pos().getY() + " " + died.pos().getZ()); return; }
        if (p.containerMenu != p.inventoryMenu) { if (time % 20 == 0) p.closeContainer(); return; } if (Gear.handsFree(p) && Crops.drops(p) != null) { still = 0; return; }
        if (time % 10 == 0) for (BlockPos b : BlockPos.withinManhattan(died.pos(), 5, 5, 5)) { var s = p.level().getBlockState(b); if (s.isAir() || tried.contains(b) || !BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().matches(".*(grave|tomb|corpse|death_?chest).*")) continue; still = 0; if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > 4) { if (Feet.go(p, b.immutable()) < 0) tried.add(b.immutable()); return; } tried.add(b.immutable()); Crops.use(p, b.immutable(), Vec3.atCenterOf(b), Direction.UP); return; }
        if (++still > 60 || time > 2400) { int n = bag(p) - before; on = false; Trip.guard = false; Feet.release(); Fighter.say(n > 0 ? "Got " + n + " of your things back." + (Gear.free(p) == 0 ? " My bag is full, so there may be more lying here." : "") : "There's nothing here any more. Things on the ground are gone after five minutes."); if (n > 0) died = null; }
    }
    static void tick(LocalPlayer p) {
        if (p.isDeadOrDying()) { if (!dead) { dead = true; died = Home.Spot.of(p); diedAt = System.currentTimeMillis(); told = false; stop(); } return; }
        if (dead) { dead = false; still = 0; time = -60; } if (on) { run(p); return; }
        if (died != null && !told && ++time > 0) { told = true; if (!Shift.on && Hunger.keeps() != Boolean.TRUE && Fighter.LOST.get()) p.displayClientMessage(Component.literal("[Vanta] You died at " + died.nice() + ". ").append(Component.literal("[Get my stuff]").withStyle(s -> s.withColor(0x7BE0A0).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vanta stuff")))), false); }
    }
}
