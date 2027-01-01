package dev.vanta;

import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Small pictures of the world for the player's own AI: a good one when the work goes well, one when it doesn't, and one every few minutes
 * to compare with those. They're taken before the chat and the menus are drawn, and never leave this PC and the address the AI runs on.
 */
final class Eyes {
    static final int WIDTH = 448; private static final String MINE = "[a-z0-9]+-(good|trouble|look)-\\d{8}-\\d{6}\\.jpg";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final List<CompletableFuture<byte[]>> wanted = new ArrayList<>();
    private static long lookAt, goodAt, badAt, progressAt, beforeAt; private static int done = -1; private static String job = ""; private static Vec3 was = Vec3.ZERO; private static byte[] before; private static volatile boolean busy;
    static volatile String hint = ""; private static volatile long hintAt; static volatile int looks; private static final Deque<int[]> minute = new ArrayDeque<>();

    static Path dir() { return Report.folder().resolve("pictures"); }
    static boolean on() { return Brain.on() && Fighter.LOOK.get() > 0; }
    static String hint() { return System.currentTimeMillis() - hintAt < 300_000 ? hint : ""; }

    /** One picture from the next frame */
    static CompletableFuture<byte[]> picture() {
        CompletableFuture<byte[]> f = new CompletableFuture<>(); if (!on() || Minecraft.getInstance().level == null) { f.complete(null); return f; }
        wanted.add(f); return f.completeOnTimeout(null, 3, TimeUnit.SECONDS);
    }
    /** Once the world is drawn, and nothing on top of it yet */
    static void frame() {
        if (wanted.isEmpty()) return; List<CompletableFuture<byte[]>> l = List.copyOf(wanted); wanted.clear(); long at = Cost.start();
        try (NativeImage n = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            int w = Math.min(WIDTH, n.getWidth()), h = Math.max(1, (int) ((long) w * n.getHeight() / n.getWidth())); int[] rgb = new int[w * h]; double sx = (double) n.getWidth() / w, sy = (double) n.getHeight() / h;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int r = 0, g = 0, b = 0; for (int k = 0; k < 4; k++) { int c = n.getPixelRGBA(Math.min(n.getWidth() - 1, (int) ((x + 0.25 + 0.5 * (k & 1)) * sx)), Math.min(n.getHeight() - 1, (int) ((y + 0.25 + 0.5 * (k >> 1)) * sy))); r += c & 255; g += c >> 8 & 255; b += c >> 16 & 255; } rgb[y * w + x] = r / 4 << 16 | g / 4 << 8 | b / 4; }
            RunLog.OUT.execute(() -> { byte[] j = null; try { BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); i.setRGB(0, 0, w, h, rgb, 0, w); j = jpg(i); } catch (IOException | RuntimeException | LinkageError e) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("No picture", e); } byte[] p = j; l.forEach(f -> f.complete(p)); });
        } catch (RuntimeException | LinkageError e) { l.forEach(f -> f.complete(null)); org.slf4j.LoggerFactory.getLogger("Vanta").warn("No picture", e); }
        Cost.part("taking a picture", at);
    }
    private static byte[] jpg(BufferedImage i) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); if (!javax.imageio.ImageIO.write(i, "jpg", o)) throw new IOException("no way to write a jpg"); return o.toByteArray(); }

    static void reset() { done = -1; job = ""; minute.clear(); before = null; hint = ""; }
    /** What there is to show for it, whatever the job */
    private static int work() { return Dig.mined + Loot.taken + Loot.chests + Fighter.kills + Storage.stored; }
    static void tick(LocalPlayer p) {
        if (p.tickCount % 20 != 3) return; if (!Shift.on || !on()) { if (done >= 0) reset(); return; }
        long now = System.currentTimeMillis(); String k = Shift.kind(); if (!k.equals(job) || done < 0) { reset(); job = k; done = work(); progressAt = now; lookAt = now + Fighter.LOOK.get() * 60_000L; was = p.position(); return; }
        int w = work(); if (w != done) { progressAt = now; done = w; } minute.addLast(new int[]{w}); if (minute.size() > 60) minute.removeFirst(); if (p.position().distanceTo(was) > 8) { was = p.position(); if (k.equals("build") || k.startsWith("pots")) progressAt = now; }
        if (Shift.state != Shift.State.WORK || busy) return;
        if (minute.size() >= 60 && w - minute.peekFirst()[0] >= 4 && now - goodAt > 10 * 60_000 && p.getHealth() > p.getMaxHealth() * 0.7f) { goodAt = now; picture().thenAccept(b -> { if (b != null) keep(k, "good", b, "going well", ""); }); return; }
        if (now >= lookAt) { lookAt = now + Fighter.LOOK.get() * 60_000L; compare(p, k, now - progressAt); }
    }
    /** The problem solver got called: that's what trouble looks like. */
    static void trouble(byte[] b, String why) { long now = System.currentTimeMillis(); if (b == null || now - badAt < 60_000) return; badAt = now; String k = Shift.kind(); keep(k.isEmpty() ? "other" : k, "trouble", b, why, ""); }

    /** Shows the AI how it should look, how it was, and how it is now. */
    private static void compare(LocalPlayer p, String k, long idle) {
        busy = true; String how = "The bot is " + doing(k) + ". " + Solve.around(p) + " It got " + (idle > 90_000 ? "nothing done in the last " + idle / 1000 + " seconds." : "something done within the last minute or so."); byte[] old = System.currentTimeMillis() - beforeAt < 20 * 60_000 ? before : null; var level = p.level();
        picture().thenCompose(b -> {
            if (b == null) return CompletableFuture.completedFuture((String) null); before = b; beforeAt = System.currentTimeMillis(); byte[] good = example(k); List<byte[]> l = new ArrayList<>(); StringBuilder s = new StringBuilder(how).append(" You get ").append(1 + (good == null ? 0 : 1) + (old == null ? 0 : 1)).append(" picture(s) of what it sees, in this order:");
            if (good != null) { l.add(good); s.append(" an example of this job going well;"); } if (old != null) { l.add(old); s.append(" a few minutes ago;"); } l.add(b); s.append(" right now. Coloured lines and boxes only show the way it plans to go and the blocks it wants, so ignore them. Compare them. Does the picture of right now look like the job is going as it should?");
            return Brain.see(s.toString(), l, List.of("fine", "stuck", "in_a_hole", "in_water", "way_is_blocked", "wrong_place", "danger")).thenApply(a -> { if (a == null) return null; looks++; boolean bad = !a[0].equals("fine"); keep(k, bad && idle > 90_000 ? "trouble" : "look", b, a[0], a[1]); return bad ? a[0].replace('_', ' ') + (a[1].isEmpty() ? "" : ": " + a[1]) : ""; });
        }).whenComplete((s, x) -> { busy = false; if (x != null || s == null) return; Minecraft mc = Minecraft.getInstance(); mc.execute(() -> {
            if (s.isEmpty()) { hint = ""; return; } hint = s; hintAt = System.currentTimeMillis(); RunLog.add("The AI looked at a picture: " + s);
            // a picture alone is no reason to stop something that works: only when nothing got done either
            if (idle > 90_000 && mc.player != null && mc.level == level && Shift.on && Shift.state == Shift.State.WORK) Unstick.seen(mc.player); }); });
    }
    private static String doing(String k) { return switch (k) { case "mine" -> "mining"; case "loot" -> "looking for loot chests"; case "hunt" -> "hunting mobs"; case "build" -> "building"; case "crops" -> "harvesting crops"; case "herd" -> "looking after animals"; default -> "working at home"; }; }

    // ---------------------------------------------------------------- the pictures it keeps

    private static List<Path> list(Path d, String start) { if (!Files.isDirectory(d)) return List.of(); try (var s = Files.list(d)) { return s.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).startsWith(start) && f.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png)")).sorted(Comparator.comparing((Path f) -> f.getFileName().toString()).reversed()).limit(200).toList(); } catch (IOException e) { return List.of(); } }
    /** The player's own example for this job comes first, then the newest time it went well. */
    static byte[] example(String k) {
        for (Path f : list(dir().resolve("reference"), k)) try { if (Files.size(f) > 20_000_000) continue; BufferedImage i = javax.imageio.ImageIO.read(f.toFile()); if (i == null) continue; int w = Math.min(WIDTH, i.getWidth()), h = Math.max(1, w * i.getHeight() / i.getWidth()); BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); var g = o.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR); g.drawImage(i, 0, 0, w, h, null); g.dispose(); return jpg(o); } catch (IOException | RuntimeException | LinkageError e) { /* the next one */ }
        for (Path f : list(dir(), k + "-good-")) try { return Files.readAllBytes(f); } catch (IOException e) { /* the next one */ }
        return null;
    }
    /** Saves it, writes down what it was, and lets go of the oldest. Only files it made itself. */
    static void keep(String k, String kind, byte[] b, String verdict, String note) {
        String name = k.replaceAll("[^a-z0-9]", "") + "-" + kind + "-" + LocalDateTime.now().format(STAMP) + ".jpg"; RunLog.OUT.execute(() -> { try {
            Files.createDirectories(dir().resolve("reference")); Files.write(dir().resolve(name), b); JsonObject o = new JsonObject(); o.addProperty("time", LocalDateTime.now().withNano(0).toString()); o.addProperty("picture", name); o.addProperty("job", k); o.addProperty("kind", kind); o.addProperty("verdict", verdict); o.addProperty("note", note); o.addProperty("model", Brain.model());
            add(dir().resolve("index.jsonl"), o); int n = 0; for (Path f : list(dir(), k + "-" + kind + "-")) if (f.getFileName().toString().matches(MINE) && ++n > (kind.equals("look") ? 12 : 30)) Files.deleteIfExists(f);
        } catch (IOException e) { RunLog.trouble("a picture", e); } });
    }
    /** One line more, and only the newer half once it gets long */
    static void add(Path f, JsonObject o) throws IOException {
        Files.createDirectories(f.getParent()); if (Files.exists(f) && Files.size(f) > 2_000_000) { List<String> l = Files.readAllLines(f, StandardCharsets.UTF_8); RunLog.replace(f, l.subList(l.size() / 2, l.size())); }
        Files.writeString(f, o + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
