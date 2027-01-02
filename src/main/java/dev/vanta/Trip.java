package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Walks to a waypoint with Baritone, nudging it when it stalls, and leaves the game before the player would die. */
final class Trip {
    static Waypoints.Point goal;
    /** Keep fighting after arriving, until the player takes over. */
    static boolean guard;
    /** Watches over the player while nobody's there: stays on one spot, defends itself, eats, and goes home or leaves the game when it gets bad. */
    static boolean protect; private static BlockPos post; private static boolean fled; private static long since; private static int before;
    static void protect(LocalPlayer p) {
        if (protect) { protect = guard = false; Feet.release(); Fighter.say("Not guarding any more." + tally()); return; }
        if (Shift.on || Shift.busy() || on() || Starter.busy() || BaritoneLink.working()) Fighter.halt(); if (Fighter.MODE.get() == Fighter.Mode.OFF) Fighter.put(Fighter.MODE, Fighter.Mode.AUTO);
        protect = guard = true; fled = false; Guard.unhide(); post = p.blockPosition(); since = System.currentTimeMillis(); before = Fighter.kills; Fighter.say("I'm watching over you. I stay here, fight what attacks, and eat. Move to take over again.");
    }
    private static String tally() { int k = Fighter.kills - before; long m = (System.currentTimeMillis() - since) / 60000; return " " + m + (m == 1 ? " minute, " : " minutes, ") + k + (k == 1 ? " mob" : " mobs") + " killed."; }
    /** The player took a step: theirs again */
    static void hands() { if (protect) { protect = guard = false; Feet.release(); Fighter.say("You're back in control." + tally() + (Guard.hiding() ? " I put blocks around you, just dig out." : "")); Guard.unhide(); } }
    static boolean shield(LocalPlayer p) {
        if (!p.getOffhandItem().isEmpty()) return false; for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).getItem() instanceof net.minecraft.world.item.ShieldItem) { Gear.click(p, p.inventoryMenu, i < 9 ? i + 36 : i, 40, net.minecraft.world.inventory.ClickType.SWAP); return true; } return false;
    }
    private static void stay(LocalPlayer p) {
        if (Shift.on || Shift.busy()) return; if (fled) { fled = false; post = p.blockPosition(); } guard = true;
        if (p.getHealth() < p.getMaxHealth() * 0.4f && sinceHurt < 60 && Home.set() && Home.spot().here(p) && !Home.spot().near(p, 24)) { fled = true; Feet.release(); Fighter.say("This is getting dangerous, I'm taking you home."); Shift.comeHome(); return; }
        boolean calm = sinceHurt > 100 && Guard.near(p, 14).isEmpty(); if (!calm || Guard.hiding()) { if (BaritoneLink.working()) Feet.stop(); return; } // never with its back to them
        if (Gear.handsFree(p) && p.tickCount % 10 == 0 && (Gear.wear(p) || shield(p) || Extras.wear(p))) return; if (Guard.tidy(p)) return;
        if (Math.hypot(p.getX() - post.getX() - 0.5, p.getZ() - post.getZ() - 0.5) > 1.6 && p.onGround()) Feet.to(p, post); else if (BaritoneLink.working()) Feet.stop();
    }
    /** Clicked on the map: any height will do. */
    static boolean anyHeight; static Runnable after;
    private static boolean exact;
    private static int idle, slow, strikes, resting, sinceHurt, exactTicks;
    private static double best;
    private static float lastHealth;

    static boolean on() { return goal != null; }

    static void start(Waypoints.Point p) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!BaritoneLink.installed()) { Fighter.say("I need Baritone to walk anywhere."); return; }
        if (!p.here()) { Fighter.say(p.name() + " is in another dimension."); return; }
        if (Fighter.DANGER.get() && chaosIsland(mc.level, p.pos().getX(), p.pos().getZ())) { Fighter.say(p.name() + " is next to a Chaos Island, so I won't go there."); return; }
        cancel(false);
        goal = p;
        guard = exact = anyHeight = false; after = null;
        idle = slow = strikes = resting = exactTicks = 0;
        sinceHurt = 999;
        best = Double.MAX_VALUE;
        lastHealth = mc.player.getHealth();
        if (!Stones.shortcut(mc.player, p.pos())) go();
        Fighter.say((Stones.busy() ? "On my way to " : "Walking to ") + p.name() + ", " + p.distance() + " blocks away. Use /vanta stop to cancel.");
    }

    static void cancel(boolean tell) {
        boolean stone = Stones.stop(); if (stone && !on()) BaritoneLink.command("cancel"); if (stone && !on() && !guard) { if (tell) Fighter.say("Stopped."); return; }
        if (!on() && !guard) { if (tell) Fighter.say("I'm not going anywhere."); return; }
        boolean was = on(); after = null; land();
        goal = null;
        guard = protect = false;
        if (was) { Fighter.setPause(false); BaritoneLink.command("cancel"); }
        if (tell) Fighter.say("Stopped.");
    }

    private static void land() { if (!flying) return; flying = false; var p = Minecraft.getInstance().player; if (p != null && p.getAbilities().flying) { p.getAbilities().flying = false; p.onUpdateAbilities(); } }
    static void clear() { Stones.stop(); land(); after = null; goal = null; guard = protect = false; }

    private static void go() {
        BlockPos b = goal.pos();
        BaritoneLink.command(exact ? "goto " + b.getX() + " " + b.getY() + " " + b.getZ() : "goto " + b.getX() + " " + b.getZ());
        idle = 0;
    }

    /** Walks the rest, after a waystone. */
    static void carryOn() { best = Double.MAX_VALUE; slow = strikes = 0; go(); }
    static void again() { BaritoneLink.command("cancel"); go(); }

    static void stuck(LocalPlayer p, String why) {
        String n = goal.name();
        int d = (int) distance(p);
        BaritoneLink.command("cancel");
        goal = null;
        guard = true;
        if (Fighter.ARRIVE_LOGOUT.get()) leave(p, "Vanta got stuck " + d + " blocks from " + n + " (" + why + ") and logged you out safely.");
        else Fighter.say("I'm " + d + " blocks from " + n + ". Standing guard here.");
    }

    static double distance(LocalPlayer p) { return Math.hypot(p.getX() - goal.pos().getX() - .5, p.getZ() - goal.pos().getZ() - .5); }

    /** Chaos Islands sit at multiples of 10,000 in the End. */
    static boolean chaosIsland(Level l, double x, double z) {
        if (l == null || l.dimension() != Level.END) return false;
        double cx = Math.round(x / 10000) * 10000.0, cz = Math.round(z / 10000) * 10000.0;
        return (cx != 0 || cz != 0) && Math.hypot(x - cx, z - cz) < 400;
    }

    /** Runs every tick, before fighting. Returns true if it left the game. */
    static boolean safety(LocalPlayer p) {
        float h = p.getHealth();
        if (h < lastHealth - 0.01f) sinceHurt = 0; else sinceHurt++;
        lastHealth = h;
        if ((on() || guard) && Fighter.LOGOUT.get() && h > 0 && h <= Fighter.LOGOUT_HEALTH.get()) {
            leave(p, "Vanta logged you out at " + Math.round(h) + " health so you wouldn't die."
                + (on() ? " You were " + (int) distance(p) + " blocks from " + goal.name() + "." : ""));
            return true;
        }
        var o = Minecraft.getInstance().options;
        if (guard && !protect && !Pal.on() && !Handy.fetching() && !on() && (o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown())) {
            guard = false;
            Fighter.say("You're back in control.");
        }
        return false;
    }

    static void leave(LocalPlayer p, String why) {
        clear();
        BaritoneLink.command("cancel");
        p.connection.getConnection().disconnect(Component.literal(why));
    }

    /** True while it should stand still to heal: only when nothing has hurt the player lately. */
    static boolean wantsRest(LocalPlayer p) {
        // at home there are better ways to heal, and standing still would hold up the chests and the food
        if (!on() && !(Shift.on && Shift.state == Shift.State.WORK)) { resting = 0; return false; }
        float enough = Math.min(p.getMaxHealth() * 0.85f, p.getMaxHealth() - 1);
        if (resting > 0) { if (p.getHealth() >= enough || sinceHurt < 20 || --resting == 0) resting = 0; }
        else if (p.getHealth() < p.getMaxHealth() * 0.55f && sinceHurt > 100 && p.getFoodData().getFoodLevel() >= 18) resting = 1200;
        return resting > 0;
    }

    /** Runs only on ticks when the player is free to walk. */
    static void tick(LocalPlayer p) {
        if (!on()) { if (protect) stay(p); return; }
        double d = distance(p);
        if (fly(p, d)) return;
        int dy = Math.abs(p.getBlockY() - goal.pos().getY());
        if (d < 3 && (exact || anyHeight || dy <= 3)) { arrive(p, ""); return; }
        if (d < 3 && !exact) { exact = true; exactTicks = 0; go(); return; } // right column, wrong height
        if (exact && ++exactTicks > 2400) { arrive(p, " I couldn't get to its exact height."); return; }

        if (BaritoneLink.working() && !BaritoneLink.guessing()) idle = 0;
        else if (++idle > (BaritoneLink.guessing() ? 1200 : 60)) go();

        if (d < best - 5) { best = d; slow = strikes = 0; }
        else if (++slow > 1200) {
            slow = 0;
            if (++strikes >= 6) {
                Fighter.say("I can't get any closer.");
                stuck(p, "couldn't get any closer");
                return;
            }
            again();
        }
    }

    private static boolean flying;
    /** With an Angel Ring or the like: up, across, and down again. Only what the server allows, at the usual speed. */
    private static boolean fly(LocalPlayer p, double d) {
        var a = p.getAbilities(); var l = p.level();
        if (!Fighter.FLY.get() || !a.mayfly || l.dimensionType().hasCeiling() || !flying && (d < 48 || !l.canSeeSky(p.blockPosition()))) { if (flying) { flying = false; if (a.flying) { a.flying = false; p.onUpdateAbilities(); } go(); } return false; }
        if (!flying) { flying = true; BaritoneLink.command("cancel"); RunLog.add("Flying to " + goal.name()); }
        if (!a.flying) { a.flying = true; p.onUpdateAbilities(); }
        double x = goal.pos().getX() + 0.5 - p.getX(), z = goal.pos().getZ() + 0.5 - p.getZ(); Vec3 v = d < 0.1 ? Vec3.ZERO : new Vec3(x / d, 0, z / d);
        if (d < 1.5) { // down
            int g = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ()); boolean wet = !l.getFluidState(new BlockPos(p.getBlockX(), g - 1, p.getBlockZ())).isEmpty();
            p.setDeltaMovement(x * 0.2, wet && p.getY() < g + 2 ? 0 : -Math.min(0.6, Math.max(0.12, (p.getY() - g) * 0.15)), z * 0.2);
            if (p.onGround() || p.getY() - g < 0.15 || wet && p.getY() < g + 3) {
                boolean lava = l.getFluidState(new BlockPos(p.getBlockX(), g - 1, p.getBlockZ())).is(net.minecraft.tags.FluidTags.LAVA);
                flying = false; if (!lava) { a.flying = false; p.onUpdateAbilities(); }
                if (!anyHeight && !lava && Math.abs(p.getBlockY() - goal.pos().getY()) > 3) { exact = true; exactTicks = 0; go(); return true; } // the rest is down below
                arrive(p, "");
            }
            return true;
        }
        double top = l.getMinBuildHeight(); boolean known = true; for (int i = 0; i <= Math.min(64, d); i += 4) { int bx = Mth.floor(p.getX() + v.x * i), bz = Mth.floor(p.getZ() + v.z * i); if (!l.hasChunk(bx >> 4, bz >> 4)) { if (i < 24) known = false; break; } top = Math.max(top, l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz)); }
        double want = Math.min(top + 10, l.getMaxBuildHeight() + 20), up = Mth.clamp((want - p.getY()) * 0.15, -0.5, 0.7), go = !known || p.getY() < want - 6 ? 0 : Math.min(1.0, Math.max(0.15, d * 0.1));
        if (p.horizontalCollision) up = 0.6;
        p.setYRot((float) (Mth.atan2(v.z, v.x) * (180 / Math.PI)) - 90f); p.setDeltaMovement(v.x * go, up, v.z * go);
        if (d < best - 5) { best = d; slow = strikes = 0; } else if (++slow > 1200) { flying = false; a.flying = false; p.onUpdateAbilities(); stuck(p, "couldn't get any closer"); }
        return true;
    }
    private static void arrive(LocalPlayer p, String extra) {
        String n = goal.name();
        BaritoneLink.command("cancel");
        goal = null;
        if (after != null) { Runnable r = after; after = null; Fighter.say("I'm there."); r.run(); return; }
        guard = true;
        Fighter.say("Arrived at " + n + "." + extra + " I'll stand guard until you move.");
        if (Fighter.ARRIVE_LOGOUT.get()) leave(p, "Vanta arrived at " + n + " and logged you out safely.");
    }
}
