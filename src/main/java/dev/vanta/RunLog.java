package dev.vanta;

import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.*;

/** Writes down what the bot did and why, so a night can be read back in the morning. */
final class RunLog {
    record Line(String time, String text) {}
    /** Newest first, for the menu. */
    static final Deque<Line> recent = new ArrayDeque<>();
    /** What went into the chests this shift. */
    static final Map<Item, Integer> haul = new HashMap<>();
    private static List<Map.Entry<Item, Integer>> top = List.of(); private static long topAt; private static int topN;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");
    /** One thread each for the file and for Discord, so a slow Discord never holds up the log. When far behind, the oldest waiting ones go. */
    private static ExecutorService line(String name, int most) { return new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(most), r -> { Thread t = new Thread(r, name); t.setDaemon(true); return t; }, new ThreadPoolExecutor.DiscardOldestPolicy()); }
    /** The file thread never throws work away: reports and saved lists go through it too. Only plain log lines are held back when it's far behind. */
    static final ExecutorService OUT = line("Vanta log", Integer.MAX_VALUE), POST = line("Vanta Discord", 20);
    private static HttpClient web;
    static String lastSent = "";

    static Path file() { return Report.folder().resolve("log-" + LocalDate.now() + ".txt"); }

    static void add(String text) {
        if (!Minecraft.getInstance().isSameThread()) { Minecraft.getInstance().execute(() -> add(text)); return; }
        var p = Minecraft.getInstance().player;
        Night.heard(text); String now = LocalTime.now().format(CLOCK);
        recent.addFirst(new Line(now, text));
        while (recent.size() > 60) recent.removeLast();
        String line = now + "  " + text + (p == null ? "" : String.format(Locale.ROOT, "   [%.0f/%.0f health, %d %d %d, %s]", p.getHealth(), p.getMaxHealth(), p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location()));
        Path f = file(); if (waiting.get() >= 2000) { lost.incrementAndGet(); return; } waiting.incrementAndGet();
        OUT.execute(() -> {
            waiting.decrementAndGet(); int gone = lost.getAndSet(0); String text2 = gone == 0 ? line : "(" + gone + " lines left out here, the disk was too slow)" + System.lineSeparator() + line;
            try { Files.createDirectories(f.getParent()); Files.writeString(f, text2 + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND); }
            catch (Exception e) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't write the run log", e); }
        });
    }
    static final java.util.concurrent.atomic.AtomicInteger waiting = new java.util.concurrent.atomic.AtomicInteger(), lost = new java.util.concurrent.atomic.AtomicInteger();
    /** Writes a file next to the old one and then swaps them, so it's never half written. */
    static void replace(Path f, List<String> l) throws java.io.IOException {
        Files.createDirectories(f.getParent()); Path n = f.resolveSibling(f.getFileName() + "." + ProcessHandle.current().pid() + ".new"); Files.write(n, l, java.nio.charset.StandardCharsets.UTF_8);
        try { Files.move(n, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } catch (java.io.IOException e) { Files.move(n, f, StandardCopyOption.REPLACE_EXISTING); }
    }
    static void trouble(String what, Exception e) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't save {}", what, e); }
    static void stored(ItemStack s, int n) { if (n > 0) { haul.merge(s.getItem(), n, Integer::sum); Night.got(s.getItem(), n); Learn.stored(s.getItem(), n); } }
    /** Asked for on every frame, so it's only sorted twice a second. */
    static List<Map.Entry<Item, Integer>> best(int n) {
        long now = System.nanoTime(); if (n == topN && now - topAt < 500_000_000L && !haul.isEmpty()) return top;
        topN = n; topAt = now; return top = haul.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(n).toList();
    }

    private static final java.util.regex.Pattern HOOK = java.util.regex.Pattern.compile("https://(?:canary\\.|ptb\\.)?discord(?:app)?\\.com/api/(?:v\\d{1,2}/)?webhooks/\\d{1,22}/[A-Za-z0-9_-]{8,120}(?:\\?thread_id=\\d{1,22})?");
    static boolean webhookOk(String url) { return HOOK.matcher(url).matches(); }
    /** Tells the player's own Discord channel, if they gave a webhook link. Only Discord's address is ever used. */
    static void discord(String text) {
        String url = Fighter.WEBHOOK.get().trim();
        if (!webhookOk(url)) return;
        var p = Minecraft.getInstance().getUser().getName();
        var o = new com.google.gson.JsonObject();
        o.addProperty("username", "VANTA");
        o.addProperty("content", "**" + p + "**: " + text);
        o.add("allowed_mentions", com.google.gson.JsonParser.parseString("{\"parse\":[]}"));
        lastSent = o.toString();
        POST.execute(() -> {
            try {
                if (web == null) web = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
                int code = web.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(o.toString())).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
                if (code == 429) Thread.sleep(5000); else if (code >= 300) add("Discord said no to a message (" + code + ")");
            } catch (Exception e) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't reach Discord: {}", e.getClass().getSimpleName()); }
        });
    }
}
