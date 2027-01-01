package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Guesses how far behind the server is, so clicks in chests wait for it. */
final class Lag {
    private static long lastGame = -1, atPacket;
    private static long nanos;
    private static int quiet;
    /** 1 = keeping up, 0.25 = a quarter of normal speed */
    static double speed = 1;

    /** The client counts game time by itself; the server corrects it about once a second. */
    static void tick(LocalPlayer p) {
        long g = p.level().getGameTime();
        if (g == lastGame) return; // a clock that stands still says nothing
        if (++quiet > 200) speed = Math.min(1, speed + 0.01); // no corrections means it has caught up
        if (lastGame >= 0 && g != lastGame + 1 && g != lastGame) {
            long now = System.nanoTime(); quiet = 0;
            if (nanos != 0) {
                double real = (now - nanos) / 5e7, game = g - atPacket;
                if (real > 5 && game >= 0 && game < 2000) speed = speed * 0.6 + 0.4 * Math.max(0.1, Math.min(1, game / real));
            }
            nanos = now; atPacket = g;
        }
        lastGame = g;
    }
    static void reset() { lastGame = -1; nanos = atPacket = 0; quiet = 0; speed = 1; }
    /** Ticks to leave between clicks. */
    static int gap() {
        var c = Minecraft.getInstance().getConnection();
        var i = c == null ? null : c.getPlayerInfo(Minecraft.getInstance().getUser().getProfileId());
        int ping = i == null ? 0 : Math.max(0, i.getLatency());
        return (int) Math.max(2, Math.min(20, Math.ceil((2 + ping / 100.0) / speed)));
    }
}
