package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Joins again after the server restarts or drops the connection, but only during a shift. Leaving on purpose is respected. */
final class Reconnect {
    static ServerData server;
    /** The shift was running when the connection went. */
    static boolean wanted;
    static int tries;
    private static int wait, settle;
    static final int MAX = 60;

    /** Called when the player is taken out of the world. */
    static void left(boolean working) {
        if (working && Fighter.RECONNECT.get() && server != null) { wanted = true; tries = 0; wait = 300; }
        if (!wanted) Craft.orders.clear();
        settle = 0;
    }
    static void forget() { Craft.orders.clear(); wanted = false; tries = 0; settle = 0; }

    /** Every tick, in a world or not. */
    static void tick(Minecraft mc) {
        if (mc.player != null && mc.level != null) {
            var s = mc.getCurrentServer();
            if (Fighter.HOME_ON.get().isEmpty() && Home.set()) Home.adopt();
            if (wanted && !(s != null && server != null && s.ip.trim().equalsIgnoreCase(server.ip.trim()))) { RunLog.add("This is another server, so I'm not carrying on here"); forget(); }
            if (Shift.on && s != null) server = s;
            if (wanted) { wanted = false; settle = 300; RunLog.add("Back on the server"); }
            // a quarter of a minute for chunks and mods to arrive
            if (settle > 0 && --settle == 0) { Fighter.say("Back after " + Math.max(1, tries) + (tries > 1 ? " tries" : " try") + ", carrying on."); RunLog.discord("Back on the server and working again."); Shift.resumeLast(true); }
            return;
        }
        if (!wanted) return;
        if (!(mc.screen instanceof DisconnectedScreen)) { // the title or server list: the player chose to leave
            if (mc.screen instanceof TitleScreen || mc.screen instanceof JoinMultiplayerScreen) { if (++idle > 40) forget(); } else idle = 0;
            return;
        }
        idle = 0;
        String said = "";
        for (var c : mc.screen.children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w) said += w.getMessage().getString().toLowerCase(java.util.Locale.ROOT) + " ";
        for (var c : ((net.minecraft.client.gui.screens.Screen) mc.screen).renderables) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w) said += w.getMessage().getString().toLowerCase(java.util.Locale.ROOT) + " ";
        // never argue with a ban, a kick, or the player joining from another computer
        if (NO.matcher(said).find()) { RunLog.add("Not joining again: " + said.trim()); RunLog.discord("The server put me out, so I'm staying out."); forget(); return; }
        if (--wait > 0) return;
        if (++tries > MAX) { RunLog.add("Gave up joining again"); RunLog.discord("I lost the server and couldn't get back in after " + MAX + " tries."); forget(); return; }
        wait = Math.min(1200, 300 + tries * 60);
        RunLog.add("Joining again, try " + tries);
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), mc, ServerAddress.parseString(server.ip), server, false, null);
    }
    private static final java.util.regex.Pattern NO = java.util.regex.Pattern.compile("banned|white-?list|kicked by|another location|not authenticated|mod rejections");
    private static int idle;
}
