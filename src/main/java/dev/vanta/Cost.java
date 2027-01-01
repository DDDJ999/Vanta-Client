package dev.vanta;

import java.util.Locale;

/** Keeps track of how much time Vanta itself takes, so "is it making me lag" has an answer in numbers. */
final class Cost {
    static long ticks, tickTime, tickWorst, frames, frameTime, frameWorst;
    static java.util.function.LongSupplier mem; static long made, memAt; // only filled in by the developer test
    static long start() { if (mem != null) memAt = mem.getAsLong(); return System.nanoTime(); }
    private static void after() { if (mem != null) made += mem.getAsLong() - memAt; }
    private static long half; static long startWorst, startFrame;
    /** Called twice a tick, at its start and its end. Both halves count as one. The first five seconds are shown apart, since everything is slow then. */
    static void tick(long at, boolean first) { long d = System.nanoTime() - at; after(); tickTime += d; if (first) { ticks++; half = d; return; } d += half; half = 0; if (ticks > 100) tickWorst = Math.max(tickWorst, d); else startWorst = Math.max(startWorst, d); }
    static void frame(long at) { long d = System.nanoTime() - at; after(); frames++; frameTime += d; if (frames > 100) frameWorst = Math.max(frameWorst, d); else startFrame = Math.max(startFrame, d); }
    /** The slowest single things, by name, so a hitch can be traced to what caused it. */
    private static final java.util.Map<String, long[]> parts = new java.util.HashMap<>();
    static void part(String name, long at) { long d = System.nanoTime() - at; if (d < 5_000_000) return; long[] v = parts.computeIfAbsent(name, k -> new long[2]); v[0] = Math.max(v[0], d); v[1]++; }
    static String slowest() { StringBuilder b = new StringBuilder("Slow moments (5 ms or more): "); if (parts.isEmpty()) b.append("none"); parts.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue()[0], x.getValue()[0])).limit(12).forEach(e -> b.append(String.format(Locale.ROOT, "%s %.0f ms (%d times); ", e.getKey(), e.getValue()[0] / 1e6, e.getValue()[1]))); return b.append('\n').toString(); }
    static void reset() { parts.clear(); startWorst = startFrame = 0; ticks = tickTime = tickWorst = frames = frameTime = frameWorst = made = 0; }
    static double perTick() { return ticks == 0 ? 0 : tickTime / 1e6 / ticks; }
    static double perFrame() { return frames == 0 ? 0 : frameTime / 1e6 / frames; }
    static String text() { return String.format(Locale.ROOT, "Vanta's own cost: %.3f ms per game tick (worst %.1f, while starting up %.1f), %.3f ms per frame for the corner panel (worst %.1f, while starting up %.1f)", perTick(), tickWorst / 1e6, startWorst / 1e6, perFrame(), frameWorst / 1e6, startFrame / 1e6); }
}
