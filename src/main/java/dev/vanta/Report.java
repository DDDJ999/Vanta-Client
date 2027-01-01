package dev.vanta;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Writes one text file with everything needed to find out what went wrong. Made on request, and by itself when something breaks. */
final class Report {
    /** Snapshots of the last two minutes, like a flight recorder. */
    private static final Deque<String> box = new ArrayDeque<>();
    private static final Deque<String> errors = new ArrayDeque<>();
    private static int tick; static int crashes;
    private static long lastAuto;
    static Path latest;

    static Path folder() { return Minecraft.getInstance().gameDirectory.toPath().resolve("vanta"); }

    static void tick(LocalPlayer p, String doing) {
        if (tick++ % 10 != 0) return;
        var s = Minecraft.getInstance().screen;
        box.addLast(String.format(Locale.ROOT, "%tT %s | %s | %s | hp %.1f/%.0f food %d air %d | %.1f %.1f %.1f | free %d hand %s | baritone %s%s job '%s' | mobs %d | screen %s | server %d%%",
            System.currentTimeMillis(), Shift.on ? "ON" : "off", Shift.state, doing.isEmpty() ? "-" : doing, p.getHealth(), p.getMaxHealth(), p.getFoodData().getFoodLevel(), p.getAirSupply(), p.getX(), p.getY(), p.getZ(),
            Gear.free(p), BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).getPath(), BaritoneLink.working() ? "busy" : "idle", Fighter.paused ? " paused" : "", cut(BaritoneLink.job, 60) + (Gear.handsFree(p) ? "" : " HANDS BUSY " + p.inventoryMenu.getCarried() + Shift.opening() + Storage.opening() + Pack.busy()),
            p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(10), e -> e != p && Fighter.hostile(e)).size(), s == null ? "none" : s.getClass().getSimpleName(), Math.round(Lag.speed * 100)));
        while (box.size() > 240) box.removeFirst();
    }
    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "..."; }

    /** A bug in Vanta must never crash the game. */
    static void crashed(Throwable t) {
        StringWriter w = new StringWriter(); t.printStackTrace(new PrintWriter(w));
        errors.addLast(LocalDateTime.now().withNano(0) + "\n" + w); while (errors.size() > 5) errors.removeFirst();
        org.slf4j.LoggerFactory.getLogger("Vanta").error("Vanta hit a problem", t);
        if (++crashes == 1 || crashes % 100 == 0) { write("a bug in Vanta: " + t); Fighter.say("I hit a bug and wrote a report. Type /vanta report to open the folder, and send me the newest file."); }
        if (crashes == 20) Fighter.panic();
    }
    /** At most one every five minutes, unless asked for. */
    static void auto(String because) {
        if (System.currentTimeMillis() - lastAuto < 300_000) return;
        lastAuto = System.currentTimeMillis();
        write(because);
    }
    static Path write(String because) {
        StringBuilder b = new StringBuilder();
        try { fill(b, because); } catch (Throwable t) { b.append("\nThe report itself stopped here: ").append(t).append('\n'); }
        Path f = folder().resolve("report-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss")) + ".txt");
        latest = f; var srv = Minecraft.getInstance().getCurrentServer(); String ip = srv == null ? "" : srv.ip;
        RunLog.OUT.execute(() -> save(b, f, ip, because));
        return f;
    }
    /** Reading the game's log and writing files can take a while, so it happens next to the game instead of in it. */
    private static void save(StringBuilder b, Path f, String ip, String because) {
        try {
            gameLog(b);
            Files.createDirectories(folder());
            Files.writeString(f, clean(b.toString(), ip) + mods(), StandardCharsets.UTF_8);
            try (var all = Files.list(folder())) { // keep the newest 20
                var l = all.filter(x -> x.getFileName().toString().matches("report-[0-9-]+\\.txt")).sorted(Comparator.reverseOrder()).toList();
                for (int i = 20; i < l.size(); i++) Files.deleteIfExists(l.get(i));
            }
            RunLog.add("Report written: " + f.getFileName() + " (" + because + ")");
        } catch (IOException | RuntimeException e) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't write a report", e); RunLog.add("Couldn't write the report: " + e); }
    }
    /** No Discord links, server addresses or computer user names in a file that gets passed around. */
    static String clean(String s) { var srv = Minecraft.getInstance().getCurrentServer(); return clean(s, srv == null ? "" : srv.ip); }
    private static String clean(String s, String ip) {
        s = s.replaceAll("https?://(?:[a-z]+\\.)?discord(?:app)?\\.com/\\S*", "(Discord link hidden)"); String own = Vanta.version(); s = java.util.regex.Pattern.compile("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b(?::\\d+)?").matcher(s).replaceAll(m -> m.group().equals(own) ? own : "(address hidden)"); // a version with four numbers looks like an address
        if (ip.length() > 3) s = s.replace(ip, "(server hidden)").replace(ip.toLowerCase(Locale.ROOT), "(server hidden)");
        String host = ip.isEmpty() ? "" : ip.split(":")[0]; if (host.length() > 3) s = s.replace(host, "(server hidden)");
        String home = System.getProperty("user.home", ""), user = System.getProperty("user.name", "");
        if (home.length() > 3) s = s.replace(home, "(home)");
        return user.length() > 2 ? s.replaceAll("(?i)([\\\\/]Users[\\\\/])" + java.util.regex.Pattern.quote(user), "$1(user)") : s;
    }

    private static void head(StringBuilder b, String t) { b.append("\n==== ").append(t).append(" ====\n"); }
    private static void fill(StringBuilder b, String because) {
        var mc = Minecraft.getInstance(); var p = mc.player;
        var mods = net.neoforged.fml.ModList.get();
        b.append("VANTA REPORT  ").append(LocalDateTime.now().withNano(0)).append("\nWhy: ").append(because).append('\n');
        b.append("Vanta ").append(ver(mods, "vanta")).append(", NeoForge ").append(ver(mods, "neoforge")).append(", Java ").append(Runtime.version().feature()).append(", ").append(System.getProperty("os.name")).append(", ").append(mods.size()).append(" mods, ").append(mc.fpsString.split(" ")[0]).append(" fps\n");
        b.append("Baritone: ").append(BaritoneLink.kind()).append("  JourneyMap: ").append(ver(mods, "journeymap")).append(' ').append(Waypoints.problem).append('\n');
        b.append(Cost.text()).append('\n').append(Cost.slowest());
        head(b, "NOW");
        b.append("Shift ").append(Shift.on ? "on" : "off").append(", ").append(Shift.on || Shift.busy() ? Shift.state + ", " + Shift.describe() : "nothing running. Last result: " + Craft.result).append("\n").append(Shift.summary()).append("  Haul: ").append(Shift.haul()).append("\n");
        b.append("Looting ").append(Shift.loot).append(", chests ").append(Loot.chests).append(", items ").append(Loot.taken).append(", in backpack ").append(Pack.stashed).append(", no backpack ").append(Pack.none).append("\nMined ").append(Dig.mined).append(", trouble spots ").append(Trouble.count()).append(", stuck fixes ").append(Unstick.fixes).append(", last stuck: ").append(Unstick.last).append(", moving gently: ").append(Moves.gentle).append(", rejoin tries ").append(Reconnect.tries).append('\n');
        if (p != null) {
            b.append("Admin: ").append(Home.admin(p)).append(", world ").append(p.level().dimension().location()).append(", singleplayer ").append(mc.hasSingleplayerServer()).append('\n');
            b.append("Effects: ").append(p.getActiveEffects()).append("\nWearing: "); for (ItemStack s : p.getArmorSlots()) b.append(item(s)).append("; ");
            b.append("off hand ").append(item(p.getOffhandItem())).append("\nBag:\n");
            for (int i = 0; i < 36; i++) if (!p.getInventory().getItem(i).isEmpty()) b.append("  ").append(i).append(": ").append(item(p.getInventory().getItem(i))).append(Gear.precious(p.getInventory().getItem(i)) ? "  (kept)" : "").append('\n');
        }
        if (p != null) {
            head(b, "BLOCKS AROUND ME, FROM THE FLOOR UP");
            b.append(String.format(Locale.ROOT, "step height %.2f, on ground %s, against a wall %s, step ahead %s, hops %d, digging %s%n", p.maxUpStep(), p.onGround(), p.horizontalCollision, Moves.step(p), Moves.hops, Dig.digging()));
            for (int y = -1; y <= 3; y++) { b.append("y ").append(p.getBlockY() + y).append('\n'); for (int z = -1; z <= 1; z++) { b.append("  "); for (int x = -1; x <= 1; x++) { var s = p.level().getBlockState(p.blockPosition().offset(x, y, z)); b.append(BuiltInRegistries.BLOCK.getKey(s.getBlock())).append(x < 1 ? " | " : "\n"); } } }
        }
        head(b, "ERRORS VANTA CAUGHT THIS SESSION (not the same as things going wrong): " + crashes);
        errors.forEach(e -> b.append(e).append('\n'));
        head(b, "SETTINGS");
        settings(b, Fighter.SPEC.getValues().valueMap());
        head(b, "WHAT HAPPENED, NEWEST FIRST");
        RunLog.recent.forEach(l -> b.append(l.time()).append("  ").append(l.text()).append('\n'));
        head(b, "LAST TWO MINUTES, TWICE A SECOND");
        box.forEach(l -> b.append(l).append('\n'));
    }
    private static void gameLog(StringBuilder b) {
        var mc = Minecraft.getInstance(); head(b, "GAME LOG LINES ABOUT VANTA OR BARITONE");
        try (var in = new BufferedReader(new InputStreamReader(Files.newInputStream(mc.gameDirectory.toPath().resolve("logs/latest.log")), StandardCharsets.UTF_8))) {
            Deque<String> keep = new ArrayDeque<>(); String l; int more = 0;
            while ((l = in.readLine()) != null) {
                if (l.contains("[CHAT]") && !l.contains("[Vanta]") && !l.contains("[Baritone]")) { more = 0; continue; } // other people's chat stays private
                String low = l.toLowerCase(Locale.ROOT);
                if (low.contains("vanta") || low.contains("baritone")) more = l.contains("ERROR") || l.contains("WARN") ? 12 : 1;
                if (more-- > 0) { keep.addLast(cut(l, 400)); if (keep.size() > 300) keep.removeFirst(); }
            }
            keep.forEach(x -> b.append(x).append('\n'));
        } catch (IOException e) { b.append("couldn't read it: ").append(e).append('\n'); }
    }
    private static String mods() { StringJoiner j = new StringJoiner(", ", "\n==== MODS ====\n", "\n"); net.neoforged.fml.ModList.get().getMods().forEach(m -> j.add(m.getModId() + " " + m.getVersion())); return j.toString(); }
    private static String ver(net.neoforged.fml.ModList m, String id) { return m.getModContainerById(id).map(c -> c.getModInfo().getVersion().toString()).orElse("not found"); }
    private static String item(ItemStack s) { return s.isEmpty() ? "nothing" : s.getCount() + " " + BuiltInRegistries.ITEM.getKey(s.getItem()) + (s.isDamageableItem() ? " " + (s.getMaxDamage() - s.getDamageValue()) + "/" + s.getMaxDamage() : ""); }
    private static void settings(StringBuilder b, Map<String, Object> m) {
        m.forEach((k, v) -> { if (v instanceof net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<?> c) b.append(k).append(" = ").append(k.equals("homeServer") ? (Home.foreign() ? "another server" : "this server") : k.equals("discordWebhook") ? (Fighter.WEBHOOK.get().isBlank() ? "off" : "set") : cut(String.valueOf(c.get()), 1500)).append('\n'); });
    }
}
