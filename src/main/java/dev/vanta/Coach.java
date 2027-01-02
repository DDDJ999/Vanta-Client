package dev.vanta;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;

/**
 * Watches how somebody fights and picks one of five ways to answer that. Every ten seconds of a fight are scored, by the damage given and taken, and kept per player.
 * The player's own AI chooses between them when it's there and quick enough; the scores choose when it isn't. What keeps Vanta alive (eating, totems, edges) is never up to either.
 */
final class Coach {
    record Play(String id, String about, int style, double space, boolean press, boolean guard) {}
    static final List<Play> PLAYS = List.of(new Play("balanced", "full hits, steps out of reach between them, blocks with the shield", 2, 0, false, true), new Play("pressure", "stays close and keeps hitting; good against somebody who backs off, eats or is low", 1, -0.5, true, false),
        new Play("patient", "keeps more distance and blocks longer; good against somebody who rushes in and hits hard", 2, 0.6, false, true), new Play("knockback", "sprint hits on the ground that push them away; good against somebody who jumps a lot", 0, 0.2, false, true), new Play("criticals", "jumps for hits from above; good against somebody slow or hiding behind armor", 2, -0.2, true, true));
    private static final int WINDOW = 200; static Play now = PLAYS.get(0); private static String who = ""; private static int ticks, jumps, blocks, back, far, eats; private static float mine, theirs, dealt, taken; private static boolean thinking; private static long asked; private static int round;
    static int asks, changes; private static int lost;
    /** name, then play, then {seconds, given, taken} */
    private static final Map<String, Map<String, double[]>> book = new HashMap<>(); private static boolean read;
    private static Path file() { return Report.folder().resolve("fights.txt"); }
    private static void load() { if (read) return; read = true; try { if (Files.exists(file())) for (String s : Files.readAllLines(file())) { String[] a = s.split(" "); if (a.length == 5) book.computeIfAbsent(a[0], k -> new HashMap<>()).put(a[1], new double[]{Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4])}); } } catch (IOException | RuntimeException e) { /* then it learns again */ } }
    private static void save() { List<String> l = new ArrayList<>(); book.forEach((n, m) -> m.forEach((k, v) -> l.add(n + " " + k + String.format(Locale.ROOT, " %.0f %.1f %.1f", v[0], v[1], v[2])))); Path f = file(); RunLog.OUT.execute(() -> { try { Files.createDirectories(f.getParent()); Files.write(f, l); } catch (IOException e) { /* only the scores */ } }); }
    /** Damage given minus taken per ten seconds. A play that was hardly tried counts as a little better than even, so it gets its turn. */
    static double score(String n, String play) { double[] v = book.getOrDefault(n, Map.of()).get(play); return v == null ? 1 : (v[1] - v[2] + 2) * 10 / (v[0] + 20); }
    static Play best(String n) { Play b = PLAYS.get(0); for (Play x : PLAYS) if (score(n, x.id) > score(n, b.id)) b = x; return b; }
    static void reset() { if (!who.isEmpty() && ticks > 60) count(); who = ""; round++; thinking = false; use(PLAYS.get(0)); }
    private static void use(Play x) { if (x != now) changes++; now = x; if (Duel.COACH.get()) DuelTech.style = x.style; }
    private static void count() { double[] v = book.computeIfAbsent(who, k -> new HashMap<>()).computeIfAbsent(now.id, k -> new double[3]); if (v[0] > 300) for (int i = 0; i < 3; i++) v[i] /= 2; v[0] += ticks / 20.0; v[1] += dealt; v[2] += taken; if (book.size() < 200) save(); }

    static void tick(LocalPlayer p, Player t, double d) {
        if (!Duel.COACH.get()) { if (now != PLAYS.get(0)) now = PLAYS.get(0); return; } load(); String n = t.getGameProfile().getName();
        if (!n.equals(who)) { if (!who.isEmpty() && ticks > 60) count(); who = n; clear(p, t); lost = 0; use(best(n)); round++; thinking = false; asked = 0; }
        ticks++; float a = p.getHealth() + p.getAbsorptionAmount(), b = t.getHealth() + t.getAbsorptionAmount(); if (a < mine) taken += mine - a; if (b < theirs) dealt += theirs - b; mine = a; theirs = b;
        if (!t.onGround()) jumps++; if (t.isBlocking()) blocks++; if (d > 5) far++; if (t.isUsingItem() && !t.isBlocking()) eats++; Vec3 v = t.getDeltaMovement(), to = p.position().subtract(t.position()); if (v.x * to.x + v.z * to.z < -0.02) back++;
        if (p.getHealth() < p.getMaxHealth() * 0.3f && now.press) { count(); clear(p, t); use(PLAYS.get(2)); return; } // never on the attack when it's about to die
        if (ticks < WINDOW) return; String seen = seen(p, t), had = now.id; count(); lost = taken > dealt * 1.3f + 3 ? lost + 1 : 0; clear(p, t); if (lost >= 2) { lost = 0; use(best(n)); } // one bad round happens to everybody
        if (!Brain.on() || thinking || System.currentTimeMillis() - asked < 8000) return; thinking = true; asked = System.currentTimeMillis(); int mine = ++round; asks++;
        StringBuilder q = new StringBuilder("You coach a fighter in a Minecraft sword fight against one other player. Pick the way to fight for the next ten seconds.\n").append(seen).append("\nIt fought this way: ").append(had).append(".\nWays to fight:"); for (Play x : PLAYS) q.append("\n- ").append(x.id).append(": ").append(x.about).append(String.format(Locale.ROOT, ". Score against this player so far %.1f", score(n, x.id)));
        Brain.pick(q.toString(), PLAYS.stream().map(Play::id).toList(), List.of()).whenComplete((r, x) -> Minecraft.getInstance().execute(() -> { if (mine != round) return; thinking = false; var me = Minecraft.getInstance().player; if (x != null || r == null || me == null || !who.equals(n)) return; for (Play y : PLAYS) if (y.id.equals(r[0]) && y != now && !(y.press && me.getHealth() < me.getMaxHealth() * 0.4f)) { if (ticks > 60) count(); var foe = Duel.foe; if (foe != null) clear(me, foe); use(y); RunLog.add("The AI coach says " + y.id + (r[1].isEmpty() ? "" : ": " + r[1])); } }));
    }
    private static void clear(LocalPlayer p, Player t) { ticks = jumps = blocks = back = far = eats = 0; dealt = taken = 0; mine = p.getHealth() + p.getAbsorptionAmount(); theirs = t.getHealth() + t.getAbsorptionAmount(); }
    private static String share(int n) { return Math.round(100f * n / Math.max(1, ticks)) + "%"; }
    private static String seen(LocalPlayer p, Player t) {
        Item w = t.getMainHandItem().getItem(); return String.format(Locale.ROOT, "Last ten seconds: gave %.0f damage and took %.0f. ", dealt, taken) + "Own health " + (int) mine + ", theirs " + (int) theirs + ", their armor " + t.getArmorValue() + " of 20. They hold " + (w instanceof SwordItem ? "a sword" : w instanceof AxeItem ? "an axe" : w instanceof BowItem || w instanceof CrossbowItem ? "a bow" : w == Items.MACE ? "a mace" : "something else")
            + ". They were in the air " + share(jumps) + " of the time, behind a shield " + share(blocks) + ", backing off " + share(back) + ", eating or drawing a bow " + share(eats) + ", more than 5 blocks away " + share(far) + ".";
    }
    static String line() { return who.isEmpty() || !Duel.COACH.get() ? "" : now.id; }
}
