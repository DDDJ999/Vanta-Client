package dev.vanta;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/** The VANTA v4 logo, drawn live: traced in light, charged, pulled into an orb, burst apart and put back together. */
final class Logo {
    private static final String[][] ART = {
        {"XX...XX", "XX...XX", "XX...XX", "XX...XX", "XX...XX", "XX...XX", ".XX.XX.", ".XXXXX.", "..XXX.."},
        {".XXXXX.", "XXXXXXX", "XX...XX", "XX...XX", "XXXXXXX", "XXXXXXX", "XX...XX", "XX...XX", "XX...XX"},
        {"XX...XX", "XXX..XX", "XXXX.XX", "XXXXXXX", "XX.XXXX", "XX..XXX", "XX...XX", "XX...XX", "XX...XX"},
        {"XXXXXXX", "XXXXXXX", "..XXX..", "..XXX..", "..XXX..", "..XXX..", "..XXX..", "..XXX..", "..XXX.."},
        {".XXXXX.", "XXXXXXX", "XX...XX", "XX...XX", "XXXXXXX", "XXXXXXX", "XX...XX", "XX...XX", "XX...XX"},
        {},
        {".......", ".......", ".......", "XX...XX", "XX...XX", "XX...XX", ".XX.XX.", ".XXXXX.", "..XXX.."},
        {"....XX.", "...XXX.", "..XXXX.", ".XX.XX.", "XX..XX.", "XXXXXXX", "XXXXXXX", "....XX.", "....XX."}};
    static final int W, H = 9;
    /** x, y, random, random */
    private static final float[][] CELLS;
    /** closed outlines around the letters, as corner points */
    private static final List<int[][]> LOOPS = new ArrayList<>();
    static {
        Set<Long> on = new LinkedHashSet<>(); int x = 0;
        for (String[] l : ART) { if (l.length == 0) { x += 3; continue; } for (int r = 0; r < l.length; r++) for (int c = 0; c < l[r].length(); c++) if (l[r].charAt(c) == 'X') on.add(key(x + c, r)); x += l[0].length() + 1; }
        W = x - 1;
        Random r = new Random(7);
        CELLS = on.stream().map(k -> new float[]{(int) (k >> 32), k.intValue(), r.nextFloat(), r.nextFloat()}).toArray(float[][]::new);
        Map<Long, Deque<int[]>> next = new LinkedHashMap<>(); // edges with the letter on the right
        for (float[] c : CELLS) { int a = (int) c[0], b = (int) c[1];
            if (!on.contains(key(a, b - 1))) edge(next, a, b, a + 1, b);
            if (!on.contains(key(a + 1, b))) edge(next, a + 1, b, a + 1, b + 1);
            if (!on.contains(key(a, b + 1))) edge(next, a + 1, b + 1, a, b + 1);
            if (!on.contains(key(a - 1, b))) edge(next, a, b + 1, a, b); }
        while (!next.isEmpty()) {
            long start = next.keySet().iterator().next(), at = start; List<int[]> loop = new ArrayList<>();
            do { loop.add(new int[]{(int) (at >> 32), (int) at}); var d = next.get(at); if (d == null) break; int[] e = d.poll(); if (d.isEmpty()) next.remove(at); at = key(e[0], e[1]); } while (at != start);
            LOOPS.add(loop.toArray(int[][]::new));
        }
    }
    private static long key(int x, int y) { return (long) x << 32 | y & 0xFFFFFFFFL; }
    private static void edge(Map<Long, Deque<int[]>> m, int a, int b, int c, int d) { m.computeIfAbsent(key(a, b), k -> new ArrayDeque<>()).add(new int[]{c, d}); }

    // ---------------------------------------------------------------- drawing, all of it in one or two batches

    private static final int VIOLET = 0x9B5CFF, PALE = 0xE4D6FF, WHITE = 0xFFFFFF, EMBER = 0xFF9A3C;
    private static BufferBuilder b; private static Matrix4f m;
    private static void begin(GuiGraphics g, boolean glow) {
        g.flush();
        m = g.pose().last().pose();
        RenderSystem.enableBlend(); RenderSystem.disableDepthTest(); RenderSystem.disableCull();
        if (glow) RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE); else RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
    }
    private static void end() { MeshData d = b.build(); if (d != null) BufferUploader.drawWithShader(d); RenderSystem.defaultBlendFunc(); RenderSystem.enableCull(); RenderSystem.enableDepthTest(); }
    private static void v(float x, float y, int c, float a) { b.addVertex(m, x, y, 0).setColor(c >> 16 & 255, c >> 8 & 255, c & 255, (int) (Mth.clamp(a, 0, 1) * 255)); }
    private static void quad(float x0, float y0, float x1, float y1, int c, float a, int c2, float a2) { v(x0, y0, c, a); v(x0, y1, c2, a2); v(x1, y1, c2, a2); v(x0, y0, c, a); v(x1, y1, c2, a2); v(x1, y0, c, a); }
    private static void box(float x, float y, float s, int c, float a) { quad(x, y, x + s, y + s, c, a, c, a); }
    private static void disc(float x, float y, float r, int c, float a) { disc(x, y, r, r, c, a); }
    private static void disc(float x, float y, float rx, float ry, int c, float a) {
        int n = 24; if (a <= 0.003f) return;
        for (int i = 0; i < n; i++) { float p = Mth.TWO_PI * i / n, q = Mth.TWO_PI * (i + 1) / n; v(x, y, c, a); v(x + Mth.cos(p) * rx, y + Mth.sin(p) * ry, c, 0); v(x + Mth.cos(q) * rx, y + Mth.sin(q) * ry, c, 0); }
    }
    private static void line(float x0, float y0, float x1, float y1, float w, int c, float a, float a2) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy); if (l < 1e-4f) return;
        float nx = -dy / l * w / 2, ny = dx / l * w / 2;
        v(x0 + nx, y0 + ny, c, a); v(x0 - nx, y0 - ny, c, a); v(x1 - nx, y1 - ny, c, a2); v(x0 + nx, y0 + ny, c, a); v(x1 - nx, y1 - ny, c, a2); v(x1 + nx, y1 + ny, c, a2);
    }
    /** A line with a soft halo */
    private static void beam(float x0, float y0, float x1, float y1, float w, float a, float a2) { line(x0, y0, x1, y1, w * 4, VIOLET, a * 0.18f, a2 * 0.18f); line(x0, y0, x1, y1, w * 2, VIOLET, a * 0.45f, a2 * 0.45f); line(x0, y0, x1, y1, w * 0.8f, PALE, a, a2); }
    /** A jagged bolt that jumps to a new shape a few times a second */
    private static void bolt(float x0, float y0, float x1, float y1, float wild, float w, float a, long seed) {
        if (a <= 0.01f) return;
        Random r = new Random(seed); int n = 9; float px = x0, py = y0, dx = x1 - x0, dy = y1 - y0, l = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dy * dy));
        for (int i = 1; i <= n; i++) { float k = i / (float) n, o = i == n ? 0 : (r.nextFloat() - 0.5f) * 2 * wild, x = x0 + dx * k - dy / l * o, y = y0 + dy * k + dx / l * o; beam(px, py, x, y, w, a, a); if (r.nextInt(5) == 0) beam(x, y, x + (r.nextFloat() - 0.5f) * wild * 3, y + (r.nextFloat() - 0.5f) * wild * 3, w * 0.6f, a * 0.7f, 0); px = x; py = y; }
    }
    private static float smooth(float x) { x = Mth.clamp(x, 0, 1); return x * x * (3 - 2 * x); }
    private static float part(float t, float from, float to) { return Mth.clamp((t - from) / (to - from), 0, 1); }

    /** Letters with a lit top and a deeper bottom */
    private static void cell(float x, float y, float s, int row, float a, float light) {
        int c = mix(0xDCCBFF, 0x8E63E0, row / 8f); c = mix(c, WHITE, light);
        quad(x, y, x + s, y + s, c, a, mix(c, 0x6B3FC4, 0.25f), a);
    }
    private static int mix(int a, int b, float k) { k = Mth.clamp(k, 0, 1); int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255), l = (int) Mth.lerp(k, a & 255, b & 255); return r << 16 | g << 8 | l; }

    /** Lights running along the outlines. done: how much of each outline is lit so far. */
    private static void outlines(float x, float y, float s, float w, float done, float base, float t, float speed, float run) {
        for (int[][] loop : LOOPS) {
            int n = loop.length; float head = (t * speed + loop[0][0] * 1.7f) % n;
            for (int i = 0; i < n; i++) {
                int[] p = loop[i], q = loop[(i + 1) % n];
                float back = (head - i + n) % n, trail = Math.max(0, 1 - back / 9f) * run, lit = Math.max(i < done * n ? base : 0, trail);
                if (lit > 0.02f) beam(x + p[0] * s, y + p[1] * s, x + q[0] * s, y + q[1] * s, w * (trail > 0.2f ? 1.3f : 1), lit, lit);
            }
        }
    }

    /** Drifting sparks behind everything */
    static void embers(GuiGraphics g, float x, float y, float w, float h, float t, int n, float strength) {
        begin(g, true);
        Random r = new Random(11);
        for (int i = 0; i < n; i++) {
            float sx = r.nextFloat(), sy = r.nextFloat(), sp = 0.012f + r.nextFloat() * 0.03f, big = r.nextFloat(), ph = r.nextFloat() * 6.28f;
            float px = x + w * Mth.frac(sx + t * sp * 0.4f + Mth.sin(t * 0.3f + ph) * 0.01f), py = y + h * (1 - Mth.frac(sy + t * sp)), a = (0.35f + 0.3f * Mth.sin(t * 1.7f + ph)) * strength;
            int c = i % 3 == 0 ? EMBER : VIOLET; float z = 0.6f + big * big * 1.6f;
            disc(px, py, z * 3, c, a * 0.5f); box(px - z / 2, py - z / 2, z, mix(c, WHITE, 0.4f), a);
        }
        end();
    }

    static final float SHOW = 8.2f;
    /** The full show, centred. t in seconds; after SHOW it rests, with a glint and a spark now and then. s = size of one letter pixel. */
    static void show(GuiGraphics g, float cx, float cy, float s, float t) {
        float x = cx - W * s / 2, y = cy - H * s / 2, w = W * s, h = H * s, line = Math.max(0.5f, s * 0.22f);
        float gone = part(t, 2.1f, 3.7f), back = part(t, 4.75f, 6.1f), charge = smooth(part(t, 0.9f, 1.7f)) * (1 - smooth(part(t, 3.6f, 4.6f)));
        // light behind and on the floor
        begin(g, true);
        float rest = t > 6 ? 0.16f + 0.05f * Mth.sin(t * 1.6f) : 0, floor = Math.max(charge * 0.5f, rest);
        disc(cx, cy, w * 0.75f, h * 2.6f, VIOLET, charge * 0.30f + rest * 0.6f);
        disc(cx, cy + h * 1.55f, w * 0.7f, h * 0.35f, VIOLET, floor * 0.55f);
        for (int i = 0; i < 7; i++) { float a = Mth.sin(t * 0.7f + i * 2.1f) * 0.25f + (i - 3) * 0.3f, k = charge * (0.10f + 0.05f * Mth.sin(t * 5 + i)); float ex = cx + Mth.sin(a) * w * 0.8f; v(cx, cy, VIOLET, k); v(ex - s * 4, cy - h * 3, VIOLET, 0); v(ex + s * 4, cy - h * 3, VIOLET, 0); }
        end();
        // the letters
        begin(g, false);
        float dark = smooth(part(t, 0, 0.5f)), glint = t < SHOW ? part(t, 6.4f, 7.3f) : part((t - SHOW) % 6, 3f, 3.9f), gx = -8 + glint * (W + 16);
        for (float[] c : CELLS) {
            float px = x + c[0] * s, py = y + c[1] * s, mid = Math.abs(c[0] - W / 2f) / (W / 2f);
            if (t < 4.7f) {
                float out = smooth(part(gone, mid * 0.65f + c[2] * 0.15f, mid * 0.65f + c[2] * 0.15f + 0.2f));
                if (t < 1.6f) box(px, py, s, 0x17121F, dark * 0.95f);
                float fill = smooth(part(t, 1.1f, 2.0f));
                if (fill > 0) cell(px, py, s, (int) c[1], fill * (1 - out) * 0.95f, 0.15f * charge);
                if (out > 0 && out < 1) { float q = out * out; box(Mth.lerp(q, px, cx), Mth.lerp(q, py, cy) + Mth.sin(c[3] * 40 + t * 6) * s * 2 * (1 - q), s * (1 - q * 0.6f), PALE, 0.9f * (1 - q)); }
            } else {
                float k = part(back, c[2] * 0.45f, c[2] * 0.45f + 0.5f), e = 1 - (1 - k) * (1 - k) * (1 - k);
                if (k <= 0) continue;
                float swirl = (1 - e) * (2 + c[3] * 2), dx = px + s / 2 - cx, dy = py + s / 2 - cy, co = Mth.cos(swirl), si = Mth.sin(swirl);
                float fx = cx + (dx * co - dy * si) * e, fy = cy + (dx * si + dy * co) * e, z = s * (0.35f + 0.65f * e);
                float shine = Math.max(1 - e, glint > 0 && glint < 1 ? Math.max(0, 1 - Math.abs(c[0] + (8 - c[1]) * 0.5f - gx) / 4f) : 0);
                cell(fx - z / 2, fy - z / 2, z + (e >= 1 ? 0.02f : 0), (int) c[1], Math.min(1, k * 3), shine);
            }
        }
        end();
        begin(g, true);
        if (t < 3.2f) outlines(x, y, s, line, smooth(part(t, 0.1f, 1.3f)), 0.35f + 0.65f * charge, t, 26, (1 - part(t, 2.0f, 3.0f)) * 0.99f);
        else if (t > 6) outlines(x, y, s, line * 0.8f, 1, 0.10f, t, 9, 0.35f * smooth(part(t, 6, 7)));
        long beat = (long) (t * 13);
        // lightning across the letters
        if (t > 0.9f && t < 2.5f) for (int i = 0; i < 3; i++) { Random r = new Random(beat * 31 + i); if (r.nextFloat() < 0.75f) bolt(x + r.nextFloat() * w * 0.4f, cy + (r.nextFloat() - 0.5f) * h, x + w * (0.6f + r.nextFloat() * 0.4f), cy + (r.nextFloat() - 0.5f) * h, h * 0.16f, line, charge, beat * 77 + i); }
        // ribbons winding in
        float wind = part(t, 1.9f, 4.4f);
        if (wind > 0 && wind < 1) for (int i = 0; i < 7; i++) {
            float far = Mth.lerp(smooth(wind), 1.15f, 0.12f) * w * (0.36f + 0.03f * i), a0 = i * 0.9f + t * (3.2f + i * 0.25f), side = i % 2 == 0 ? 1 : -1, a = Mth.sin(wind * Mth.PI) * 0.8f, px = 0, py = 0;
            float ox = cx + side * (1 - smooth(wind)) * w * 0.32f;
            for (int k = 0; k <= 26; k++) { float f = k / 26f, an = a0 + side * f * 3.4f, r = far * (0.55f + 0.45f * f) * (1 + 0.12f * Mth.sin(f * 9 + t * 4 + i)), nx = ox + Mth.cos(an) * r, ny = cy + Mth.sin(an) * r * 0.55f; if (k > 0) beam(px, py, nx, ny, line * (0.5f + 1.4f * (1 - f)), a * (1 - f), a * (1 - f - 1 / 26f)); px = nx; py = ny; }
        }
        // the orb
        float orb = smooth(part(t, 3.0f, 4.2f)) * (1 - part(t, 4.6f, 4.75f));
        if (orb > 0) {
            float r = h * (0.42f + 0.05f * Mth.sin(t * 22)) * orb;
            disc(cx, cy, r * 4, VIOLET, 0.55f * orb); disc(cx, cy, r * 1.8f, PALE, 0.8f * orb); disc(cx, cy, r, WHITE, orb);
            for (int i = 0; i < 6; i++) { Random q = new Random(beat * 17 + i); float an = i * Mth.TWO_PI / 6 + q.nextFloat(), l = h * (1.0f + q.nextFloat() * 1.4f) * orb; if (q.nextFloat() < 0.8f) bolt(cx, cy, cx + Mth.cos(an) * l, cy + Mth.sin(an) * l, h * 0.14f, line * 0.9f, orb, beat * 5 + i * 99); }
        }
        // the burst
        float boom = part(t, 4.65f, 7.4f);
        if (boom > 0 && boom < 1) {
            float flash = 1 - part(t, 4.65f, 5.05f), ring = 1 - (float) Math.pow(1 - boom, 4);
            disc(cx, cy, w * 0.9f * (0.4f + ring), h * 4 * (0.4f + ring), PALE, flash * 0.8f);
            Random r = new Random(3);
            for (int i = 0; i < 260; i++) {
                float an = r.nextFloat() * Mth.TWO_PI, sp = 0.25f + r.nextFloat() * 1.0f, d = ring * sp * w * 0.62f, d0 = Math.max(0, d - (1 - boom) * (1 - boom) * w * 0.10f), a = (1 - boom) * (0.5f + 0.5f * Mth.sin(t * 14 + i));
                float ex = Mth.cos(an), ey = Mth.sin(an) * 0.62f, fall = boom * boom * h * 0.8f;
                line(cx + ex * d0, cy + ey * d0 + fall, cx + ex * d, cy + ey * d + fall, s * 0.32f, i % 9 == 0 ? EMBER : i % 3 == 0 ? PALE : VIOLET, a * 0.3f, a); }
        }
        // the glint's flare, and a stray spark while resting
        if (glint > 0 && glint < 1) { float fx = x + (gx - 2) * s, k = Mth.sin(glint * Mth.PI); disc(fx, y + h * 0.35f, h * 1.1f, VIOLET, 0.5f * k); disc(fx, y + h * 0.35f, w * 0.35f, s * 0.7f, PALE, 0.8f * k); disc(fx, y + h * 0.35f, h * 0.35f, WHITE, k); }
        if (t > SHOW) { float q = (t - SHOW) % 6; if (q > 5.2f && q < 5.6f) bolt(x + W * s * 0.12f, y + h * 0.9f, x + w * 0.62f, y + h * 0.1f, h * 0.2f, line * 0.8f, 0.8f, beat); }
        end();
    }

    // ---------------------------------------------------------------- the two tiles, for the menu and the corner of the screen

    /** Size of the tile logo in letter pixels */
    static final float TW = 50.2f, TH = 13;
    private static float back(float k) { k = Mth.clamp(k, 0, 1) - 1; return 1 + 2.2f * k * k * k + 1.2f * k * k; } // goes a little too far, then settles

    /** A white tile with the V drops in, a purple one with the 3 comes up, they knock a corner off and slide apart, and the name appears between them. */
    private static void tiles(float x, float y, float s, float t, int tint, float a, float glint) {
        float drop = back(part(t, 0, 0.38f)), open = smooth(part(t, 0.62f, 1.0f)), white = (1 - drop) * -16, purple = (1 - drop) * 16, px = Mth.lerp(open, 9.6f, 41);
        float seen = a * smooth(part(t, 0, 0.12f));
        float wy = y + (white + 0) * s, py = y + purple * s;
        // the name, only where the tiles have moved out of the way
        for (float[] c : CELLS) if (c[0] >= 8 && c[0] < 40 && c[0] + 2.4f < px) { float in = Math.max(Mth.clamp((px - c[0] - 2.4f) / 6, 0, 1), smooth(part(open, 0.75f, 1))), g = Math.max(0, 1 - Math.abs(c[0] + (8 - c[1]) * 0.5f - glint) / 4f); int k = mix(0xF4EFFF, tint, 0.10f + c[1] / 8f * 0.30f); box(x + (c[0] + 1.6f) * s, y + (c[1] + 2) * s, s + 0.02f, mix(k, WHITE, g), a * in); }
        quad(x, wy, x + 9 * s, wy + TH * s, WHITE, seen, 0xEDE6FA, seen);
        // the purple tile, with its corner missing after the knock
        float l = x + px * s, r = l + 9 * s, d = py + TH * s, cut = t > 0.4f ? 2.6f * s : 0; int deep = mix(tint, 0x000000, 0.18f);
        quad(l, py, r, d - cut, tint, seen, deep, seen); quad(l, d - cut, r - cut, d, deep, seen, deep, seen);
        if (cut > 0) { v(r - cut, d - cut, deep, seen); v(r - cut, d, deep, seen); v(r, d - cut, deep, seen); }
        float chip = part(t, 0.4f, 0.85f);
        if (chip > 0 && chip < 1) { float ox = chip * 9 * s, oy = (-3 * chip + 7 * chip * chip) * s, z = 2.6f * s * (1 - chip * 0.4f), q = seen * (1 - chip); v(r + ox, d - z + oy, tint, q); v(r + ox - z, d + oy, tint, q); v(r + ox, d + oy, tint, q); }
        for (float[] c : CELLS) {
            if (c[0] < 7) box(x + (c[0] + 1) * s, wy + (c[1] + 2) * s, s + 0.02f, 0x140F1E, seen);
            else if (c[0] >= 51) box(l + (c[0] - 51 + 1) * s, py + (c[1] + 2) * s, s + 0.02f, 0x140F1E, seen);
        }
    }
    /** Simple: for the corner of the screen while playing */
    static void quiet(GuiGraphics g, float x, float y, float s, float t, int tint, float a) {
        begin(g, false);
        tiles(x, y, s, t, tint, a, t < 1.2f ? -99 : (t % 7) / 1.1f * 46);
        end();
    }
    /** Richer: for the menu and the title screen button. x, y = top left. */
    static void menu(GuiGraphics g, float x, float y, float s, float t) {
        float w = TW * s, h = TH * s, beat = t % 6, hit = Math.max(0, 1 - Math.abs(t - 0.42f) * 5), open = smooth(part(t, 0.62f, 1.0f)), px = x + Mth.lerp(open, 9.6f, 41) * s;
        begin(g, true);
        disc(x + w / 2, y + h / 2, w * 0.62f, h * 1.5f, VIOLET, (0.18f + 0.05f * Mth.sin(t * 2)) * part(t, 0.4f, 1.2f));
        disc(x + 9.3f * s, y + h / 2, h * 2.2f, h * 1.6f, VIOLET, hit * 0.9f);
        end();
        begin(g, false); tiles(x, y, s, t, net.minecraft.client.Minecraft.getInstance().player == null ? VIOLET : Mood.color(net.minecraft.client.Minecraft.getInstance().player), 1, t < 1.2f ? -99 : -6 + part(beat, 2.6f, 3.5f) * 56); end();
        begin(g, true);
        float thin = Math.max(0.35f, s * 0.35f);
        // sparks from the knock
        Random r = new Random(9);
        float fly = part(t, 0.38f, 1.1f);
        if (fly > 0 && fly < 1) for (int i = 0; i < 26; i++) { float an = r.nextFloat() * Mth.TWO_PI, d = (1 - (1 - fly) * (1 - fly)) * h * (0.7f + r.nextFloat() * 1.6f), cx = x + 9.3f * s, cy = y + h / 2, ex = Mth.cos(an), ey = Mth.sin(an); line(cx + ex * d * 0.7f, cy + ey * d * 0.7f, cx + ex * d, cy + ey * d, thin, i % 5 == 0 ? EMBER : PALE, 0, 1 - fly); }
        // lightning joins the tiles while they part, and jumps between them now and then
        if (t > 0.6f && t < 1.25f || beat > 5.3f && beat < 5.7f) for (int i = 0; i < 2; i++) bolt(x + 9 * s, y + h * (0.3f + 0.4f * i), px, y + h * (0.65f - 0.3f * i), h * 0.22f, thin, 0.85f, (long) (t * 15) * 7 + i);
        if (t > 1) {
            // a light circling the purple tile
            float k = Mth.frac(t * 0.3f) * 44;
            for (int i = 0; i < 14; i++) { float q = (k - i * 0.8f + 44) % 44, qx = q < 9 ? q : q < 22 ? 9 : q < 31 ? 31 - q : 0, qy = q < 9 ? 0 : q < 22 ? q - 9 : q < 31 ? 13 : 44 - q; if (qx + qy > 19.4f) continue; float z = s * 1.1f, f = (1 - i / 14f) * 0.8f; box(px + qx * s - z / 2, y + qy * s - z / 2, z, PALE, f); disc(px + qx * s, y + qy * s, s * 3, VIOLET, f * 0.35f); }
            for (int i = 0; i < 10; i++) { float q = Mth.frac(t * (0.16f + r.nextFloat() * 0.2f) + r.nextFloat()), sx = x + w * r.nextFloat() + Mth.sin(q * 5 + i) * s * 2, sy = y + h * 1.05f - q * h * 1.4f; box(sx, sy, Math.max(0.5f, s * 0.45f), i % 4 == 0 ? EMBER : PALE, Mth.sin(q * Mth.PI) * 0.6f); }
        }
        end();
    }
}
