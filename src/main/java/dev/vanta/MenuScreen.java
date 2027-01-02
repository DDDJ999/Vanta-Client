package dev.vanta;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.Tags;

/** The dark panel: work, blocks, travel, safety, mobs and other settings. */
public class MenuScreen extends Screen {
    private static final int BG = 0xF4100F17, SIDE = 0xFF0B0A11, CARD = 0xFF1C1A27, HOVER = 0xFF2A2639, ACCENT = 0xFF9B5CFF, TEXT = 0xFFE8E6F0, DIM = 0xFF8E8AA0, GOOD = 0xFF7BE0A0, BAD = 0xFFFF7A8A;
    private static final String[] TABS = {"Work", "Loot", "Farm", "Log", "Blocks", "Items", "Kit", "Rules", "Travel", "Safety", "Mobs", "Other", "Craft", "Build", "Find", "Team", "Map", "Mods", "Base", "Enchant", "Settings", "Stock", "Goal", "Clean", "Report", "Routine", "Where", "Colony", "PvP", "Move", "Start", "Loadouts", "Overview"};
    /** The groups on the side. The one that's open shows its pages below it. mode: a page inside a page, see go(). */
    private record Nav(String name, String tab, int mode) { Nav(String n, String t) { this(n, t, 0); } }
    private record Group(String name, Item icon, Nav... pages) {}
    private static final int PLAIN = 0, CHESTS = 1, HOUSES = 2, MEGA = 3, FILES = 4, HELPERS = 5;
    private static final List<Group> GROUPS = groups();
    private static List<Group> groups() {
        List<Nav> team = new ArrayList<>(List.of(new Nav("Team", "Team"), new Nav("Job board", "Colony"))); if (Parts.here()) team.add(new Nav("PvP", "PvP"));
        List<Group> l = List.of(new Group("Start", Items.NETHER_STAR, new Nav("Start", "Start")), new Group("Work", Items.DIAMOND_PICKAXE, new Nav("Mining", "Work"), new Nav("Blocks", "Blocks"), new Nav("Loot", "Loot"), new Nav("Farm", "Farm"), new Nav("Daily routine", "Routine")),
            new Group("Base", Items.CHEST, new Nav("Overview", "Overview"), new Nav("Chests", "Work", CHESTS), new Nav("Where is it?", "Where"), new Nav("Loadouts", "Loadouts"), new Nav("Clean out", "Clean"), new Nav("Protection", "Base")),
            new Group("Make", Items.CRAFTING_TABLE, new Nav("Make things", "Craft"), new Nav("Keep in stock", "Stock"), new Nav("Big goal", "Goal")), new Group("Build", Items.BRICKS, new Nav("Houses", "Build", HOUSES), new Nav("Megabase", "Build", MEGA), new Nav("My files", "Build", FILES)),
            new Group("Explore", Items.COMPASS, new Nav("Found places", "Find"), new Nav("Travel", "Travel"), new Nav("Map", "Map")), new Group("Team", Items.DIAMOND_SWORD, team.toArray(new Nav[0])), new Group("Settings", Items.REDSTONE, new Nav("Settings", "Settings"), new Nav("Log", "Log"), new Nav("While away", "Report")));
        return List.copyOf(l);
    }
    private static boolean lit(Nav n) { if (!TABS[tab].equals(n.tab)) return false; return n.tab.equals("Work") ? (n.mode == CHESTS) == boxing : !n.tab.equals("Build") || (mega ? n.mode == MEGA : gallery ? n.mode == HOUSES : n.mode == FILES); }
    private static Group group() { for (Group g : GROUPS) for (Nav n : g.pages) if (lit(n)) return g; for (Group g : GROUPS) for (Nav n : g.pages) if (TABS[tab].equals(n.tab)) return g; if (TABS[tab].equals("Move")) return GROUPS.get(2); return GROUPS.get(GROUPS.size() - 1); }
    private static Nav nav() { for (Nav n : group().pages) if (lit(n)) return n; return null; }
    private void go(Nav n) { set(n); rebuildWidgets(); }
    private static void set(Nav n) { inner(); tab = index(n.tab); page = 0; search = ""; said = ""; handy = n.mode == HELPERS; if (n.tab.equals("Build")) { mega = n.mode == MEGA; gallery = n.mode != FILES; } if (n.mode == CHESTS) boxing = true; }
    private static final String[][] MORE = {{"Safety", "When to flee"}, {"Rules", "Stops, trash"}, {"Items", "Keep or throw"}, {"Kit", "What it packs"}, {"Mobs", "Attack or spare"}, {"Map", "JourneyMap"}, {"Mods", "Ultimine etc."}, {"Other", "Moving, sight"}, {"Enchant", "Infuser"}};
    private static int index(String t) { for (int i = 0; i < TABS.length; i++) if (TABS[i].equals(t)) return i; return 0; }
    /** The page something belongs to when that isn't Settings */
    private static String parent(int t) { return switch (TABS[t]) { case "Clean", "Where", "Move" -> "Base"; case "Stock", "Goal" -> "Craft"; case "Report" -> "Log"; case "Routine" -> "Work"; case "Colony" -> "Team"; default -> null; }; }
    private static String title(String s) { return switch (s) { case "Clean" -> "Clean out"; case "Stock" -> "Keep in stock"; case "Where" -> "Where is it?"; case "Move" -> "Move base"; case "Report" -> "While you were away"; case "Routine" -> "Daily routine"; case "Colony" -> "Job board"; default -> s; }; }
    private static boolean side(int t) { for (Group g : GROUPS) for (Nav n : g.pages) if (n.tab.equals(TABS[t])) return true; return false; }
    private static int tab = 30, page;
    private static String search = "", said = "";
    private final Screen parent;
    private final List<Label> labels = new ArrayList<>();
    private EditBox box;
    private record Label(Supplier<String> text, int x, int y, int color) {}
    private record Kind(String id, String name, boolean hostile) {}
    private static List<Kind> kinds, ores;
    private static List<Block> digs;
    private int x0, y0, w, h, cx, cw;

    MenuScreen(Screen parent) { super(Component.literal("Vanta")); this.parent = parent; if (System.nanoTime() - opened > 2e9) opened = System.nanoTime(); stageAt = System.nanoTime(); }
    private static long opened = System.nanoTime() - 100_000_000_000L;
    private long stageAt; private boolean stage;
    private float now0() { return (System.nanoTime() - stageAt) / 1e9f; }
    /** Ore, also before a world has told the game which blocks those are. */
    private static boolean ore(Block b) { return b.defaultBlockState().is(Tags.Blocks.ORES) || BuiltInRegistries.BLOCK.getKey(b).getPath().matches("(.*_)?ore(_.*)?"); }
    static void search(String s) { show("blocks"); search = s; }
    static boolean on(String t) { return TABS[tab].equalsIgnoreCase(t); }
    /** A message for the page that opens next */
    static void say(String s) { said = s; }
    /** Starts right away and goes back to the game, or shows on the spot what's still missing. */
    private void launch(boolean loot) {
        String[] miss = Shift.missing(minecraft.player, loot);
        if (miss != null) { show(miss[0]); said = miss[1]; rebuildWidgets(); return; }
        said = ""; minecraft.setScreen(null);
        if (loot) Shift.startLoot(); else Shift.start();
    }
    private static boolean boxing;
    /** Out of every page inside a page */
    private static void inner() { if (picking) mobSort = 1; picking = mods = potting = boxing = hinting = stoning = false; naming = null; sure = ""; }
    /** Opens the page to make this, with the recipe the player picked in JEI. */
    static void make(Item i, net.minecraft.resources.ResourceLocation id) { Craft.Way w = Craft.way(id); if (Craft.orders.isEmpty()) Craft.picked.clear(); if (w != null) Craft.picked.put(i, w); show("craft"); making = i; amount = w == null ? 1 : w.n(); plan = null; net.minecraft.client.Minecraft.getInstance().setScreen(new MenuScreen(null)); }
    static void show(String t) { inner(); for (int i = 0; i < TABS.length; i++) if (TABS[i].equalsIgnoreCase(t)) { tab = i; page = 0; search = ""; said = ""; } }

    // ---------------------------------------------------------------- parts

    /** A flat button. The label and the lit state are looked up every frame, so they never go stale. */
    private class Flat extends AbstractButton {
        final Supplier<String> label; final BooleanSupplier lit; final IntConsumer press; final int style;
        Flat(int x, int y, int w, int h, int style, Supplier<String> label, BooleanSupplier lit, IntConsumer press) { super(x, y, w, h, Component.literal(label.get())); this.label = label; this.lit = lit; this.press = press; this.style = style; }
        @Override public void onPress() { run(1); }
        private void run(int d) { flush(); try { press.accept(d); } catch (RuntimeException | LinkageError e) { Report.crashed(e); } }
        @Override public boolean mouseClicked(double mx, double my, int b) {
            if (b == 1 && active && visible && clicked(mx, my)) { playDownSound(net.minecraft.client.Minecraft.getInstance().getSoundManager()); run(-1); return true; }
            return super.mouseClicked(mx, my, b);
        }
        ItemStack icon; String tip, sub; private float hov, lid = -1, down; private long seen;
        @Override public void onClick(double mx, double my) { down = 1; super.onClick(mx, my); }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float t) {
            boolean on = lit.getAsBoolean(), hot = active && isHoveredOrFocused(); long ns = System.nanoTime(); float dt = seen == 0 ? 0 : Math.min(0.1f, (ns - seen) / 1e9f); seen = ns; hov = near(hov, hot ? 1 : 0, dt * 14); lid = lid < 0 ? on ? 1 : 0 : near(lid, on ? 1 : 0, dt * 12); down = near(down, 0, dt * 9);
            setMessage(Component.literal(label.get())); String text = label.get(); int x = getX(), y = getY(), mid = y + (height - 8) / 2;
            boolean moves = style != 0 && style != 5 && !(y > y0 + h - 26 && x < x0 + SIDEW); g.pose().pushPose(); if (moves) g.pose().translate(slide(y), 0, 0); if (down > 0.01f && style != 0) { float z = 1 - 0.05f * down; g.pose().translate(x + width / 2f, y + height / 2f, 0); g.pose().scale(z, z, 1); g.pose().translate(-x - width / 2f, -y - height / 2f, 0); }
            if (style == 0) { // a group on the side
                if (lid > 0.01f) { g.fillGradient(x, y, x + width, y + height, mix(0x009B5CFF, 0x559B5CFF, lid), mix(0x005A3CC8, 0x225A3CC8, lid)); g.fill(x, y, x + 2, y + height, mix(0x009B5CFF, ACCENT, lid)); glow(g, x, y, 2, height, lid * 0.8f); }
                if (hov > 0.01f) g.fill(x, y, x + width, y + height, mix(0x00FFFFFF, 0x12FFFFFF, hov));
                float push = 2 * Math.max(hov, lid); if (icon != null) { float z = 0.62f + 0.08f * hov; g.pose().pushPose(); g.pose().translate(x + 13 + push, y + height / 2f, 0); g.pose().scale(z, z, 1); g.renderItem(icon, -8, -8); g.pose().popPose(); }
                g.pose().pushPose(); g.pose().translate(x + 22 + push, mid, 200); g.drawString(font, text, 0, 0, mix(DIM, 0xFFFFFFFF, Math.max(lid, hov * 0.7f)), false); g.pose().popPose();
            } else if (style == 5) { // a page below it
                if (hov > 0.01f) g.fill(x + 12, y, x + width, y + height, mix(0x00FFFFFF, 0x12FFFFFF, hov)); g.fill(x + 13, y, x + 14, y + height, mix(0x40FFFFFF, ACCENT, lid)); if (lid > 0.01f) { int c = y + height / 2; g.fill(x + 12, c - 1, x + 15, c + 2, mix(0x009B5CFF, 0xFFD3B8FF, lid)); }
                float z = 0.85f; int room = (int) ((width - 21) / z); String q = font.plainSubstrByWidth(text, room); g.pose().translate(x + 19 + hov * 1.5f, y + (height - 8 * z) / 2f + 0.5f, 0); g.pose().scale(z, z, 1); g.drawString(font, q, 0, 0, mix(DIM, 0xFFFFFFFF, Math.max(lid, hov * 0.7f)), false);
            } else if (style == 1) { // action
                int top = !active ? 0xFF1E1D28 : mix(mix(0xFF332F45, 0xFF453E62, hov), mix(0xFFA56BFF, 0xFFBE92FF, hov), lid), low = !active ? 0xFF1A1923 : mix(mix(0xFF262334, 0xFF332D4A, hov), mix(0xFF7438E0, 0xFF8A50F2, hov), lid);
                if (active && Math.max(hov * 0.6f, lid * 0.5f) > 0.02f) glow(g, x, y, width, height, Math.max(hov * 0.6f, lid * 0.5f)); round(g, x, y, width, height, top, low); if (active) g.fill(x + 1, y, x + width - 1, y + 1, mix(0x18FFFFFF, 0x50FFFFFF, Math.max(hov, lid * 0.6f))); sheen(g, x, y, width, height, hov);
                float z = Math.max(0.6f, Math.min(1, (width - 6f) / Math.max(1, font.width(text)))); String t0 = font.plainSubstrByWidth(text, (int) ((width - 5) / z));
                g.pose().translate(x + (width - font.width(t0) * z) / 2f, y + (height - 8 * z) / 2f, 0); g.pose().scale(z, z, 1); g.drawString(font, t0, 0, 0, active ? 0xFFFFFFFF : 0xFF5C5870, active);
            } else if (style == 3) { // small tile with a picture
                if (hov > 0.02f) glow(g, x, y, width, height, hov * 0.35f); round(g, x, y, width, height, mix(mix(CARD, HOVER, hov), 0xFF53338F, lid), mix(mix(0xFF171521, CARD, hov), 0xFF3B2468, lid)); if (lid > 0.01f) g.fill(x + 1, y + height - 2, x + 1 + (int) ((width - 2) * lid), y + height - 1, ACCENT);
                // long names get smaller letters instead of losing their end
                float z = Math.max(0.6f, Math.min(1, (width - 23f) / Math.max(1, font.width(text)))); g.pose().translate(x + 20, y + (height - 8 * z) / 2f, 0); g.pose().scale(z, z, 1);
                g.drawString(font, font.plainSubstrByWidth(text, (int) ((width - 21) / z)), 0, 0, mix(TEXT, 0xFFFFFFFF, lid), false);
            } else if (style == 6) { // big tile on the start page
                glow(g, x, y, width, height, hov * 0.7f + lid * 0.4f); round(g, x, y, width, height, mix(mix(0xFF262336, 0xFF3A3160, hov), 0xFF6A3FC4, lid), mix(mix(0xFF181622, 0xFF231D38, hov), 0xFF3C2380, lid)); g.fill(x + 1, y, x + width - 1, y + 1, mix(0x14FFFFFF, 0x60C9A8FF, hov)); g.fill(x, y + 2, x + 2, y + height - 2, mix(mix(0x309B5CFF, ACCENT, hov), 0xFFFFFFFF, lid * 0.5f)); sheen(g, x, y, width, height, hov);
                if (icon != null) { float z = 1 + 0.18f * hov; g.pose().pushPose(); g.pose().translate(x + 15, y + height / 2f - hov, 0); g.pose().scale(z, z, 1); g.renderItem(icon, -8, -8); g.pose().popPose(); }
                float z = Math.max(0.7f, Math.min(1, (width - 30f) / Math.max(1, font.width(text)))); boolean two = sub != null && height >= 24; g.pose().pushPose(); g.pose().translate(x + 27, y + height / 2f - (two ? 8 : 4 * z), 200); g.pose().scale(z, z, 1); g.drawString(font, text, 0, 0, 0xFFFFFFFF, false); g.pose().popPose();
                if (two) { float q = Mth.clamp((width - 31f) / Math.max(1, font.width(sub)), 0.55f, 0.7f); g.pose().pushPose(); g.pose().translate(x + 27, y + height / 2f + 3, 200); g.pose().scale(q, q, 1); g.drawString(font, font.plainSubstrByWidth(sub, (int) ((width - 30) / q)), 0, 0, mix(DIM, 0xFFCFC4E8, hov), false); g.pose().popPose(); }
            } else { // switch or value row
                round(g, x, y, width, height, mix(CARD, HOVER, hov), mix(0xFF171521, 0xFF221F2F, hov)); if (hov > 0.01f) { int q = (int) ((height - 6) * hov / 2); g.fill(x, y + height / 2 - q, x + 2, y + height / 2 + q, ACCENT); }
                String[] r = text.split("\t"); g.drawString(font, font.plainSubstrByWidth(r[0], width - 40), x + 7, mid, mix(TEXT, 0xFFFFFFFF, hov), false);
                if (r.length > 1) g.drawString(font, r[1], x + width - 7 - font.width(r[1]), mid, mix(0xFFB58CFF, 0xFFD8C2FF, hov), false);
                else { int sx = x + width - 27, sy = y + height / 2 - 5; if (lid > 0.02f) glow(g, sx, sy, 20, 10, lid * 0.45f); round(g, sx, sy, 20, 10, mix(0xFF353245, 0xFFB07BFF, lid), mix(0xFF2A2838, 0xFF7C3FE8, lid)); float kx = sx + 1 + 10 * ease(lid); g.pose().translate(kx, 0, 0); round(g, 0, sy + 1, 8, 8, 0xFFFFFFFF, mix(0xFFC9C6D6, 0xFFE9DDFF, lid)); }
            }
            g.pose().popPose();
            if (mark != null && style != 0 && style != 5 && text.split("\t")[0].trim().equals(mark)) { float q = (System.nanoTime() - markAt) / 1e9f; if (q > 5) mark = null; else glow(g, x, y, width, height, 0.6f + 0.6f * Mth.sin(q * 7)); }
        }
        @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput n) { defaultButtonNarrationText(n); }
    }
    // ---------------------------------------------------------------- how things move and shine

    private static String mark; private static long markAt, turned = System.nanoTime();
    private static float ease(float x) { x = Mth.clamp(x, 0, 1); return 1 - (1 - x) * (1 - x) * (1 - x); }
    private static float near(float a, float b, float step) { return a + (b - a) * Math.min(1, step); }
    private static int mix(int a, int b, float t) { t = Mth.clamp(t, 0, 1); int r = 0; for (int i = 0; i < 32; i += 8) r |= (int) (((a >>> i) & 255) * (1 - t) + ((b >>> i) & 255) * t) << i; return r; }
    /** A page slides in from the right, the top of it a little ahead of the rest */
    private float slide(int y) { float q = (System.nanoTime() - turned) / 1e9f; return q > 0.6f ? 0 : 18 * (1 - ease((q - 0.10f * (y - y0) / Math.max(1, h)) / 0.28f)); }
    /** With the corners off, lighter at the top */
    private static void round(GuiGraphics g, int x, int y, int w, int h, int top, int low) { g.fillGradient(x + 1, y, x + w - 1, y + h, top, low); g.fillGradient(x, y + 1, x + 1, y + h - 1, top, low); g.fillGradient(x + w - 1, y + 1, x + w, y + h - 1, top, low); }
    private static void glow(GuiGraphics g, int x, int y, int w, int h, float s) { if (s <= 0.02f) return; for (int i = 1; i <= 4; i++) { int c = (int) (70 * s * (1 - i / 5f)) << 24 | 0x9B5CFF; g.fill(x - i + 1, y - i, x + w + i - 1, y - i + 1, c); g.fill(x - i + 1, y + h + i - 1, x + w + i - 1, y + h + i, c); g.fill(x - i, y - i + 1, x - i + 1, y + h + i - 1, c); g.fill(x + w + i - 1, y - i + 1, x + w + i, y + h + i - 1, c); } }
    /** A streak of light that runs across while the mouse is on it */
    private static void sheen(GuiGraphics g, int x, int y, int w, int h, float s) { if (s <= 0.05f) return; float q = (System.nanoTime() / 1_000_000 % 1600) / 1600f; int at = (int) (x - 20 + (w + 40) * q); for (int i = 0; i < 12; i++) { int a = Math.max(x + 1, at + i), c = (int) (34 * s * (1 - Math.abs(i - 6) / 6f)); if (a < x + w - 1 && c > 0) g.fill(a, y + 1, a + 1, y + h - 1, c << 24 | 0xFFFFFF); } }
    private Flat add(Flat f, String tip) { f.tip = tip; if (tip != null) f.setTooltip(Tooltip.create(Component.literal(tip))); return addRenderableWidget(f); }
    private void label(String s, int x, int y, int c) { labels.add(new Label(() -> s, x, y, c)); }
    private void live(Supplier<String> s, int x, int y, int c) { labels.add(new Label(s, x, y, c)); }
    private Flat action(String s, int x, int y, int w, boolean strong, String tip, Runnable r) { return add(new Flat(x, y, w, 18, 1, () -> s, () -> strong, d -> r.run()), tip); }
    private static String sure = "";
    /** For things that can't be undone: the first click only asks. */
    private Flat careful(String s, int x, int y, int w, String tip, Runnable r) { return add(new Flat(x, y, w, 18, 1, () -> sure.equals(s) ? "Sure?" : s, () -> sure.equals(s), d -> { if (!sure.equals(s)) { sure = s; return; } sure = ""; r.run(); rebuildWidgets(); }), tip + " Click twice."); }
    private int col(int c) { return cx + c * (cw / 2 + 2); }
    private int half() { return cw / 2 - 2; }
    private void toggle(int c, int row, String name, String tip, ModConfigSpec.BooleanValue v) { add(new Flat(col(c), y0 + 26 + row * 21, half(), 18, 2, () -> name, v::get, d -> Fighter.put(v, !v.get())), tip); }
    private void number(int c, int row, String name, String tip, ModConfigSpec.IntValue v, int step, int min, int max) {
        add(new Flat(col(c), y0 + 26 + row * 21, half(), 18, 2, () -> name + "\t" + (v.get() == 0 && min == 0 ? "Off" : v.get()), () -> true, d -> { int n = v.get() + d * step; Fighter.put(v, n > max ? min : n < min ? max : n); }), tip + " Click: up. Right-click: down.");
    }
    /** A number to click and type in, with buttons that go one at a time, and faster when they're held down */
    private void number(int x, int y, int w, int v, int min, int max, java.util.function.IntConsumer set) {
        EditBox e = new EditBox(font, x + 5, y + 5, w - 8, 12, Component.literal("How many")); e.setBordered(false); e.setMaxLength(7); e.setFilter(t -> t.matches("\\d*")); e.setValue("" + v); e.setTextColor(0xFFFFFF); cards.add(new int[]{x, y, w, 18});
        e.setTooltip(Tooltip.create(Component.literal("Click and type how many. Enter when you're done."))); e.setResponder(t -> { if (!t.isEmpty()) try { int n = Mth.clamp(Integer.parseInt(t), min, max); if (Integer.parseInt(t) >= min) { set.accept(n); typed = true; } } catch (NumberFormatException q) { /* still typing */ } }); addRenderableWidget(e); numbers.add(e);
        for (int d : new int[]{-1, 1}) add(new Flat(x + w + (d < 0 ? 2 : 24), y, 20, 18, 1, () -> d < 0 ? "-" : "+", () -> false, r -> { hold = () -> { int now; try { now = Integer.parseInt(e.getValue()); } catch (NumberFormatException q) { now = min; } int by = held < 30 ? 1 : held < 70 ? 4 : held < 120 ? 16 : 64; if (hasShiftDown()) by = Math.max(by, 10); e.setValue("" + Mth.clamp(now + d * by, min, max)); }; held = 0; hold.run(); }), (d < 0 ? "One fewer." : "One more.") + " Hold it down to go faster, or hold Shift for ten.");
    }
    private final List<EditBox> numbers = new ArrayList<>(); private Runnable hold; private int held; private boolean typed;
    /** What depends on a number is worked out again once it's settled */
    private void settle() { hold = null; if (typed && getFocused() instanceof EditBox b && numbers.contains(b)) return; if (typed) { typed = false; plan = null; rebuildWidgets(); } }
    @Override public boolean mouseReleased(double x, double y, int b) { boolean r = super.mouseReleased(x, y, b); if (hold != null) { setFocused(null); settle(); } return r; }
    @Override public boolean mouseClicked(double x, double y, int b) { boolean was = getFocused() instanceof EditBox e && numbers.contains(e); boolean r = super.mouseClicked(x, y, b); if (was && typed && hold == null && !(getFocused() instanceof EditBox e && numbers.contains(e))) settle(); return r; }
    private EditBox field(int x, int y, int w, String hint, String value, Consumer<String> set) {
        EditBox e = new EditBox(font, x + 5, y + 5, w - 10, 12, Component.literal(hint));
        e.setBordered(false); e.setMaxLength(200); e.setHint(Component.literal(hint).withStyle(s -> s.withColor(0x6A667C))); e.setValue(value); e.setResponder(set); e.setTextColor(0xE8E6F0);
        cards.add(new int[]{x, y, w, 18});
        // the game hides the hint while the box is selected, and then it just looks empty
        live(() -> e.getValue().isEmpty() && e.isFocused() ? hint : "", x + 11, y + 5, 0xFF6A667C);
        return addRenderableWidget(e);
    }
    private final List<int[]> cards = new ArrayList<>();

    // ---------------------------------------------------------------- pages

    /** A page that breaks, usually because of another mod, shows a message instead of closing the game. */
    @Override protected void init() {
        try { build(); }
        catch (RuntimeException | LinkageError e) {
            Report.crashed(e);
            clearWidgets(); labels.clear(); numbers.clear(); hold = null; cards.clear(); icons.clear(); hovers.clear();
            tabs();
            label("This page hit a problem, probably with another mod.", cx, y0 + 34, 0xFFFFD080);
            label("I wrote a report into the vanta folder.", cx, y0 + 48, TEXT);
        }
    }
    private void tabs() {
        Group open = group(); int room = h - 62, subs = open.pages.length > 1 ? open.pages.length : 0, sh = subs == 0 ? 0 : Mth.clamp((room - GROUPS.size() * 14) / subs, 9, 13), gh = Math.min(20, (room - subs * sh) / GROUPS.size()), y = y0 + 31;
        for (Group g : GROUPS) { Flat f = new Flat(x0, y, SIDEW, gh - 1, 0, () -> g.name, () -> g == open, d -> go(g.pages[0])); f.icon = new ItemStack(g.icon); add(f, null); y += gh; if (g == open && subs > 0) for (Nav n : g.pages) { add(new Flat(x0, y, SIDEW, sh, 5, () -> n.name, () -> lit(n), d -> go(n)), null); y += sh; } }
        add(new Flat(x0 + 5, y0 + h - 22, 36, 16, 1, () -> "Back", () -> false, d -> back()), "To the page before this one.").active = canGoBack();
        add(new Flat(x0 + 43, y0 + h - 22, 36, 16, 1, () -> "Close", () -> false, d -> onClose()), "Back to the game.");
        Nav n = nav(); crumb = on("move") ? "Base" : side(tab) && open.pages.length > 1 ? open.name : side(tab) ? "" : "Settings";
        label(picking && on("mobs") ? "Which mobs should I farm?" : potting ? "Botany pots" : on("farm") && farm > 0 ? "Farm: " + FARMS[farm] : hinting ? "Suggestions" : boxing ? naming != null ? "What goes in here?" : "Home chests" : mods ? "Choose a mod" : n != null ? n.name : title(TABS[tab]), cx, y0 + 11, 0xFFFFFFFF);
        if (picking && on("mobs")) action("Done", cx + cw - 60, y0 + 5, 60, true, null, () -> back());
    }
    private static final int SIDEW = 84; private String crumb = "";
    /** Every page visited since the menu was opened, so there's always a way back. */
    private record Spot(int tab, int page, String search, boolean picking, boolean mods, boolean potting, boolean boxing, boolean hinting, int farm, int more) { boolean same(Spot o) { return o != null && more == o.more && farm == o.farm && tab == o.tab && picking == o.picking && mods == o.mods && potting == o.potting && boxing == o.boxing && hinting == o.hinting; } }
    private static int more() { return !TABS[tab].equals("Build") ? handy ? 4 : 0 : mega ? 1 : gallery ? 0 : 2; }
    private static void more(int m) { handy = m == 4; if (TABS[tab].equals("Build")) { mega = m == 1; gallery = m != 2; } }
    private final Deque<Spot> been = new ArrayDeque<>(); private Spot now;
    private void remember() {
        if (scanning) return;
        Spot s = new Spot(tab, page, search, picking, mods, potting, boxing, hinting, farm, more());
        // opened straight into an inner page: there still has to be a way out
        if (now == null && (picking || mods || potting || boxing || hinting)) been.addLast(new Spot(picking ? 2 : tab, 0, "", false, false, false, false, false, picking ? 1 : farm, 0));
        else if (now == null && !side(tab)) been.addLast(new Spot(index("Settings"), 0, "", false, false, false, false, false, farm, 0));
        if (now != null && !s.same(now)) { been.addLast(now); if (been.size() > 40) been.removeFirst(); }
        if (!s.same(now)) turned = System.nanoTime(); now = s;
    }
    boolean canGoBack() { return !been.isEmpty(); }
    void back() {
        if (naming != null) { naming = null; said = ""; rebuildWidgets(); return; }
        Spot s = been.pollLast(); if (s == null) { onClose(); return; }
        tab = s.tab; page = s.page; search = s.search; picking = s.picking; mods = s.mods; potting = s.potting; boxing = s.boxing; hinting = s.hinting; farm = s.farm; more(s.more); said = ""; now = s; turned = System.nanoTime(); rebuildWidgets();
    }
    private void build() {
        stage = false; remember();
        numbers.clear(); hold = null; labels.clear(); cards.clear(); bars = null; box = null; pages = 1; framed = null; plots.clear(); tags.clear(); waitFor = false;
        w = Math.min(width - 12, 450); h = Math.min(height - 12, 246); x0 = (width - w) / 2; y0 = (height - h) / 2; cx = x0 + SIDEW + 7; cw = w - SIDEW - 14;
        tabs();
        switch (tab) { case 0 -> work(); case 1 -> loot(); case 2 -> hunt(); case 3 -> log(); case 4 -> blocks(); case 5 -> items(); case 6 -> kit(); case 7 -> rules(); case 8 -> travel(); case 9 -> safety(); case 10 -> mobs(); case 11 -> settings(); case 12 -> craft(); case 13 -> build_(); case 14 -> find(); case 15 -> team(); case 16 -> map(); case 17 -> extras(); case 18 -> base(); case 19 -> enchant(); case 21 -> stock(); case 22 -> goal(); case 23 -> clean(); case 24 -> report(); case 25 -> routine(); case 26 -> where(); case 27 -> colony(); case 28 -> pvp(); case 29 -> move(); case 30 -> start(); case 31 -> loadouts(); case 32 -> overview(); default -> hub(); }
    }

    /** The chests at home, one by one. */
    private void boxes() {
        var p = minecraft.player; List<Home.Chest> all = Home.all();
        live(() -> !said.isEmpty() ? said : all.isEmpty() ? "No chests yet." : Shift.on && Shift.pots == 3 ? "Now: " + Shift.describe() : "Click a label to say what goes in there.", cx, y0 + 30, said.isEmpty() ? DIM : 0xFFFFD080);
        action(Shift.on && Shift.pots == 3 ? "Stop sorting" : "Sort my base", cx + cw - 90, y0 + 5, 90, true, "Looks into every chest and barrel in your base, puts everything where the labels and signs say, and brings split items together. Leaves chests marked \"Leave alone\" and ones with a hopper underneath.", () -> { if (Shift.on && Shift.pots == 3) { Shift.stop("Stopped sorting. What I was carrying is in my bag."); rebuildWidgets(); return; } said = ""; Shift.startSort(); if (Shift.on) onClose(); else rebuildWidgets(); });
        int rows = rows(46); pager(all.size(), rows);
        for (int i = 0; i < rows && page * rows + i < all.size(); i++) {
            Home.Chest c = all.get(page * rows + i); int y = y0 + 46 + i * 20; boolean near = p != null && p.level().isLoaded(c.pos()); Block b = near ? p.level().getBlockState(c.pos()).getBlock() : null; boolean there = !near || p.level().getBlockState(c.pos()).hasBlockEntity();
            icons.add(new Icon(new ItemStack(b == null || !there ? net.minecraft.world.level.block.Blocks.CHEST : b), cx + 3, y + 1));
            String state = !there ? "Gone" : Storage.trouble(c.pos()) ? "Can't get to it" : "", place = c.pos().getX() + ", " + c.pos().getY() + ", " + c.pos().getZ();
            add(new Flat(cx, y, cw - 126, 18, 2, () -> "     " + (b == null || !there ? "Chest" : name(b)) + "\t" + (state.isEmpty() ? "" : state + "   ") + place, () -> true, d -> { }), !there ? "There's no chest here any more. Take it off the list." : state.isEmpty() ? "Works." : "It couldn't reach this one lately. Clear the way, or take it off the list and add it again.");
            action("x", cx + cw - 20, y, 20, false, "Take it off the list. The chest itself stays.", () -> { Shelf.takeOff(c.pos()); rebuildWidgets(); });
            add(new Flat(cx + cw - 122, y, 98, 18, 1, () -> Shelf.shown(c.pos()), () -> Shelf.label(c.pos()) != null, d -> { naming = c.pos(); words = ""; said = ""; rebuildWidgets(); }), "What goes in here: " + Shelf.shown(c.pos()) + "\nClick to change it.");
        }
        if (!all.isEmpty()) careful("Take all off", cx + cw - 90, y0 + h - 23, 90, "Empties the list. The chests themselves stay.", () -> { for (Home.Chest c : all) Shelf.takeOff(c.pos()); });
    }
    /** The chest that's getting a label, and the player's own words for it */
    private static net.minecraft.core.BlockPos naming; private static String words = "";
    private void names() {
        var b = naming; String sign = Shelf.sign(b), now = Shelf.chosen(b);
        live(() -> !said.isEmpty() ? said : "Chest at " + b.getX() + ", " + b.getY() + ", " + b.getZ() + ". Now: " + Shelf.shown(b), cx, y0 + 28, DIM);
        for (int i = 0; i < Shelf.KINDS.size(); i++) { String k = Shelf.KINDS.get(i); add(new Flat(col(i % 2), y0 + 42 + i / 2 * 20, half(), 18, 2, () -> k, () -> k.equalsIgnoreCase(Shelf.label(b) == null ? Shelf.ALL : Shelf.label(b)), d -> named(k)), k.equals(Shelf.LEAVE) ? "It never opens this one." : k.equals(Shelf.ALL) ? "Takes whatever has no better place." : "Only this goes in here. What doesn't fit goes into the other chests."); }
        if (sign != null) add(new Flat(col(1), y0 + 142, half(), 18, 2, () -> "What the sign says", () -> now == null, d -> named(null)), "The sign says: " + sign);
        label("Custom: type what goes in here", cx, y0 + 170, TEXT);
        EditBox e = field(cx, y0 + 181, cw - 64, "diamonds and gold, no cobble", words.isEmpty() && now != null && !Shelf.KINDS.contains(now) ? now : words, x -> words = x);
        action("Save", cx + cw - 60, y0 + 181, 60, true, "Names of items, materials or mods. \"Only redstone\", \"iron ingots\", \"mekanism\" and \"no cobble\" all work.", () -> { if (e.getValue().isBlank()) { said = "Type something first."; rebuildWidgets(); } else named(e.getValue()); });
    }
    private void named(String s) { Shelf.label(naming, s); said = ""; words = ""; naming = null; page = 0; rebuildWidgets(); }
    private void work() {
        var p = minecraft.player;
        if (boxing && p != null) { if (naming != null) names(); else boxes(); return; }
        if (p == null) { // the title screen: put on a show
            stage = true;
            label("Join a world to start. You can set up everything else from here.", cx, y0 + h - 32, DIM);
            action("Play again", cx, y0 + h - 20, 70, false, null, () -> stageAt = System.nanoTime());
            action("Pick blocks", cx + cw - 70, y0 + h - 20, 70, true, null, () -> { show("blocks"); rebuildWidgets(); });
            return;
        }
        add(new Flat(cx + cw - 86, y0 + 5, 86, 18, 1, () -> Trip.protect ? "Protecting" : "Protect me", () -> Trip.protect, d -> { boolean was = Trip.protect; if (!was) minecraft.setScreen(null); Trip.protect(p); if (was) rebuildWidgets(); }), "For when you're away and nothing is running. Stays on this spot, fights what attacks, eats, and goes home or logs out when it gets dangerous. Ends when you move.");
        int y = y0 + 26;
        // 1. home
        cards.add(new int[]{cx, y, cw, 58});
        live(() -> Home.foreign() ? "Your home is saved for another server." : Home.set() ? "Home: " + Home.spot().nice() : "Where is home?", cx + 7, y + 6, Home.set() ? TEXT : 0xFFFFD080);
        live(() -> Home.set() ? Home.chests().size() + (Home.chests().size() == 1 ? " chest to unload into" : " chests to unload into") : Home.foreign() ? "Set a new one. New address? Press Same server." : "Stand there, then press the button.", cx + 7, y + 18, DIM);
        action("Home is here", cx + 7, y + 33, 92, !Home.set(), "Saves where you're standing as home, and marks it in JourneyMap.", () -> { Home.here(p); said = ""; rebuildWidgets(); });
        if (Home.foreign()) action("Same server", cx + 103, y + 33, 92, false, "Use the home, chests and kit you already saved.", () -> { Home.adopt(); said = ""; rebuildWidgets(); });
        else action("Add this chest", cx + 103, y + 33, 92, Home.set() && Home.chests().isEmpty(), "Look at a chest before you open this menu. Works with modded storage that has a normal screen.", () -> { said = Home.addChest(p); if (Home.added != null) { inner(); boxing = true; naming = Home.added; words = ""; page = 0; } rebuildWidgets(); }).active = Home.set();
        if (!Home.foreign() && Home.chests().isEmpty()) action("Start from nothing", cx + 199, y + 33, cw - 206, !Home.set(), "For a new world: chops wood, makes a table and a chest, puts them down here, sets home, and makes your first tools and some food.", () -> { minecraft.setScreen(null); Fighter.say(Starter.start(p)); });
        else { action("Get gear", cx + cw - 61, y + 33, 54, false, "Goes home for better armor, tools, weapons, food and totems from your chests, puts them on, and comes back.", () -> { minecraft.setScreen(null); Shift.gearUp(); }).active = !Home.chests().isEmpty();
        action("Chests", cx + 199, y + 33, 48, false, "Your home chests: say what goes into each, sort the whole base, or take one off the list.", () -> { boxing = true; page = 0; said = ""; rebuildWidgets(); }).active = Home.set() && !Home.foreign(); }
        // 2. what to collect
        y += 62;
        cards.add(new int[]{cx, y, cw, 24});
        int n = Fighter.MINE.get().size();
        label(n == 0 ? "What should I collect?" : "Collecting " + n + (n == 1 ? " kind of block" : " kinds of blocks"), cx + 7, y + 8, n == 0 ? 0xFFFFD080 : TEXT);
        action("Choose", cx + cw - 67, y + 3, 60, n == 0, null, () -> { show("blocks"); rebuildWidgets(); });
        // 3. go
        y += 28;
        add(new Flat(cx, y, cw - 210, 24, 1, () -> Shift.on ? "Stop" : "Start working", () -> true, d -> { if (Shift.on) { Shift.stop("Stopped."); rebuildWidgets(); } else launch(false); }), "Works until you stop it. The Pause key on your keyboard stops everything at once.");
        add(new Flat(cx + cw - 206, y + 3, 62, 18, 1, () -> Fighter.held ? "Continue" : "Pause", () -> Fighter.held, d -> Fighter.hold()), "Stands still until you continue. It still defends itself and eats. Key: Right Alt.");
        action("Come home", cx + cw - 140, y + 3, 64, false, Shift.on ? "Unloads at home, then goes back to work." : "Takes you home: teleports as an admin, otherwise with the server's home command, and walks if neither works.", () -> { minecraft.setScreen(null); Shift.comeHome(); });
        action("Last spot", cx + cw - 72, y + 3, 72, false, "Goes back to where it last worked, and carries on.", () -> { String[] miss = Shift.missing(minecraft.player, false); if (miss != null) { show(miss[0]); said = miss[1]; rebuildWidgets(); } else { minecraft.setScreen(null); Shift.resumeLast(); } }).active = !Shift.on && !Fighter.CHECKPOINT.get().isEmpty();
        y += 30;
        live(() -> Shift.on ? "Now: " + (Fighter.held ? "paused" : Shift.describe()) : !said.isEmpty() ? said : Shift.note, cx, y, 0xFFFFD080);
        live(() -> Shift.startedAt == 0 ? "" : (System.currentTimeMillis() - Shift.startedAt) / 60000 + " min  |  " + Shift.summary(), cx, y + 12, DIM);
        live(() -> Shift.on ? Eta.line() : "", cx, y + 36, 0xFFB58CFF);
        live(() -> Shift.on && Eta.need >= 0 ? Eta.tip() + (Eta.perHour() > 0 ? "  About " + Eta.perHour() + " items an hour." : "") : "", cx, y + 48, DIM);
        live(() -> Shift.on || Fighter.AWAY.get() == 0 ? "" : "Starts by itself after " + Fighter.AWAY.get() + " minutes without you.", cx, y + 36, DIM);
        live(() -> Home.admin(p) ? "Teleport: admin, no cooldown" : (Cmds.home().isEmpty() ? "No home command here, so it walks. Op this account to teleport." : "Teleport: /" + Cmds.home() + ", which may have a cooldown. Op this account to avoid it."), cx, y + 24, Home.admin(p) ? GOOD : DIM);
    }

    /** What counts as the base, where nothing gets dug. */
    private void base() {
        var p = minecraft.player; action("Move base", cx + cw - 70, y0 + 5, 70, false, "Takes what's in your old base to where you're standing now.", () -> { show("move"); rebuildWidgets(); });
        toggle(0, 0, "Protect my base", "Never digs, bridges or walls inside your base. It uses the doors, and walks out before it starts mining. Only your own clicks and a blueprint you start yourself can change anything in there.", Fighter.PROTECT);
        number(1, 0, "Around home", "How many blocks around home count as your base by themselves, in every direction. Off = only the areas below.", Fighter.BASE_SIZE, 8, 0, 256);
        toggle(0, 1, "Close doors", "Closes doors, gates and trapdoors behind itself when it was the one who opened them.", Fighter.DOORS);
        add(new Flat(col(1), y0 + 47, half(), 18, 2, () -> "Keep items on death\t" + switch (Fighter.KEEP_INV.get()) { case AUTO -> Hunger.keeps() == null ? "Auto" : Hunger.keeps() ? "Auto: yes" : "Auto: no"; case YES -> "Yes"; case NO -> "No"; }, () -> true, d -> Fighter.put(Fighter.KEEP_INV, Hunger.Keep.values()[Math.floorMod(Fighter.KEEP_INV.get().ordinal() + d, 3)])), "With kept items, having no food never keeps it waiting at home: it goes on working or gets food, even when it's hurt. Auto asks the server.");
        if (p == null) { label("Join a world to plot your base.", cx, y0 + 76, DIM); return; }
        live(() -> !said.isEmpty() ? said : Base.corner != null ? "Walk to the opposite corner, then press Second corner." : "Plot more of your base: press at one corner, then at the opposite one.", cx, y0 + 73, said.isEmpty() ? DIM : 0xFFFFD080);
        add(new Flat(cx, y0 + 85, 104, 18, 1, () -> Base.corner == null ? "First corner here" : "Second corner here", () -> true, d -> { said = Base.corner(p); rebuildWidgets(); }), "From 4 blocks below the lower corner to 8 above the higher one. A yellow box shows it while you walk.");
        action("Add around me", cx + 108, y0 + 85, 90, false, "Protects the 25 by 25 blocks around where you stand. Handy for tunnels and side rooms.", () -> { said = Base.around(p); rebuildWidgets(); });
        add(new Flat(cx + 202, y0 + 85, 60, 18, 1, () -> Base.showing() ? "Hide lines" : "Show it", Base::showing, d -> { if (Base.showing()) { Base.hide(); said = ""; rebuildWidgets(); } else { Base.shown = System.currentTimeMillis(); minecraft.setScreen(null); } }), "Draws purple lines around everything that's protected, for a minute. Press it again to hide them, and to forget a first corner. The protection stays either way.");
        action("Light up", cx + 266, y0 + 85, Math.min(64, cw - 266), false, "Puts torches wherever it's dark enough for mobs, out to 32 blocks from where you stand. It makes the torches itself.", () -> { String r = Lights.start(p, 32); if (Lights.waiting()) { Fighter.say(r); onClose(); } else { said = r; rebuildWidgets(); } });
        List<Base.Area> l = Base.plotted(); int rows = rows(108); pager(l.size(), rows); if (l.isEmpty()) label(Fighter.BASE_SIZE.get() > 0 && Home.set() ? "Protected now: " + Fighter.BASE_SIZE.get() + " blocks around home. Both games share this page." : "Nothing is protected yet.", cx, y0 + 112, TEXT);
        for (int i = 0; i < rows && page * rows + i < l.size(); i++) { Base.Area a = l.get(page * rows + i); int y = y0 + 108 + i * 20; cards.add(new int[]{cx, y, cw - 24, 18}); label(a.nice(), cx + 7, y + 5, TEXT); action("x", cx + cw - 20, y, 20, false, "Take this area off the list.", () -> { Base.remove(a); rebuildWidgets(); }); }
    }
    private List<net.minecraft.core.BlockPos> seen = List.of(); private long scanned;
    private void loot() {
        var p = minecraft.player;
        number(0, 0, "Search range", "How far to look for chests, in blocks. Only land that has loaded around you can be searched.", Fighter.LOOT_RANGE, 16, 16, 160);
        toggle(1, 0, "Use my backpack", "Fills your Sophisticated Backpack before going home. At home it only takes out what it put in.", Fighter.BACKPACK);
        toggle(0, 1, "Ordinary chests too", "Off: only Lootr's loot chests, which are never a player's. On: every chest and barrel it finds, so keep it away from your friends' bases. It never touches anything within 64 blocks of home.", Fighter.LOOT_ANY);
        action("Empty my backpack", cx + cw - 118, y0 + 5, 118, false, "Takes everything in your backpack to your home chests, your own things too. Food stays in when it has a feeding upgrade.", () -> { minecraft.setScreen(null); Shift.dump(); });
        if (Quests.there()) action("Collect quest rewards", cx + cw - 250, y0 + 5, 128, false, "Collects what your finished quests give and puts it in your chests. Where there's a choice it takes the most valuable thing.", () -> { minecraft.setScreen(null); String no = p == null ? "Join a world first." : Quests.start(p); Fighter.say(no == null ? "Collecting your quest rewards." : no); });
        action("What to throw away", col(1), y0 + 47, half(), false, "Rubbish stays in the chest it's in, or goes into the trash can.", () -> { show("items"); rebuildWidgets(); });
        cards.add(new int[]{cx, y0 + 74, cw, 40});
        if (p == null) { label("Join a world to look for chests.", cx + 7, y0 + 80, DIM); return; }
        live(() -> { if (System.currentTimeMillis() - scanned > 1500) { scanned = System.currentTimeMillis(); seen = Loot.scan(p); } return seen.isEmpty() ? "No loot chests in sight." : seen.size() + (seen.size() == 1 ? " chest" : " chests") + " to empty"; }, cx + 7, y0 + 81, TEXT);
        live(() -> seen.isEmpty() ? "Get closer to a structure, or raise the range." : "Nearest: " + seen.get(0).toShortString() + ", " + (int) Math.sqrt(seen.get(0).distSqr(p.blockPosition())) + " blocks away", cx + 7, y0 + 95, DIM);
        add(new Flat(cx, y0 + 122, cw - 70, 24, 1, () -> Shift.on && Shift.loot ? "Stop looting" : "Loot nearby chests", () -> true, d -> { if (Shift.on && Shift.loot) { Shift.stop("Stopped looting."); rebuildWidgets(); } else { if (Shift.on) Shift.stop("Stopped working."); launch(true); } }), "Walks to every chest and takes what's good. When it's full it goes home, unloads, and comes back. Key: Right Ctrl.");
        add(new Flat(cx + cw - 66, y0 + 125, 66, 18, 1, () -> Fighter.held ? "Continue" : "Pause", () -> Fighter.held, d -> Fighter.hold()), "Key: Right Alt.");
        live(() -> Shift.on && Shift.loot ? "Now: " + (Fighter.held ? "paused" : Shift.describe()) : Loot.chests > 0 ? "Last time: " + Loot.chests + " chests, " + Loot.taken + " items" : "", cx, y0 + 154, 0xFFFFD080);
        live(() -> Home.set() && !Home.chests().isEmpty() ? "Full bags go to your home chest." : "No home chest set, so it stops when it's full.", cx, y0 + 168, DIM);
    }

    private static boolean potting;
    /** Building and tending botany pots, opened from the Farm page. */
    private void pots() {
        var p = minecraft.player;
        farms();
        if (!Pots.here()) { label("Botany Pots isn't installed.", cx, y0 + 52, TEXT); return; }
        if (p != null && Pots.where() == null) Pots.aim(p);
        live(() -> !said.isEmpty() ? said : Pots.where() == null ? "Look at the side of a chest first, then open this." : Pots.where(), cx, y0 + 50, said.isEmpty() && Pots.where() != null ? DIM : 0xFFFFD080);
        amount(0, y0 + 63, "Pots in the line", "How many pots to build. An unfinished line is carried on, and a longer number makes it longer.", Fighter.POT_COUNT, 1, 1, 64);
        add(new Flat(col(1), y0 + 63, half(), 18, 1, () -> "Use the chest I look at", () -> false, d -> { said = p == null ? "Join a world first." : Pots.aim(p); rebuildWidgets(); }), "Look at the side of the chest where the line should start before you open this menu. The line runs straight out from that side.");
        pick(0, "Soil", Pots.soil(), Fighter.POT_SOIL); pick(1, "Plant", Pots.plant(), Fighter.POT_PLANT);
        int y = y0 + 106, n = Fighter.POT_COUNT.get(), i = 0;
        for (Pots.Need d : Pots.needs(n)) { int x = col(i % 2), yy = y + i / 2 * 20; i++; icons.add(new Icon(d.icon(), x + 3, yy + 1)); int have = p == null ? 0 : Pots.have(p, d); add(new Flat(x, yy, half(), 18, 2, () -> "     " + d.name() + "\t" + have + " of " + d.want(), () -> true, z -> { }), "In your bag. It fetches the rest from its chests at home."); }
        add(new Flat(cx, y + 62, cw, 18, 2, () -> "Harvest normal pots when it's home", Fighter.POTS::get, d -> Fighter.put(Fighter.POTS, !Fighter.POTS.get())), "Right-clicks every ripe pot within 24 blocks of home and puts the crop in the chests. Hopper pots do that by themselves.");
        if (p == null) return;
        add(new Flat(cx, y + 84, half(), 20, 1, () -> Shift.on && Shift.pots == 2 ? "Stop building" : "Build the line", () -> true, d -> { if (Shift.on && Shift.pots == 2) { Shift.stop("Stopped building."); rebuildWidgets(); return; } said = ""; Shift.buildPots(); if (Shift.on) onClose(); else rebuildWidgets(); }), "Pipe, pot, pipe set to pull, soil and plant, then the next one.");
        add(new Flat(col(1), y + 84, half(), 20, 1, () -> Shift.on && Shift.pots == 1 ? "Stop harvesting" : "Keep harvesting", () -> false, d -> { if (Shift.on && Shift.pots == 1) { Shift.stop("Stopped harvesting."); rebuildWidgets(); return; } said = ""; Shift.startPots(); if (Shift.on) onClose(); else rebuildWidgets(); }), "Stays home and harvests the normal pots again and again until you stop it.");
    }
    private void pick(int c, String what, Item now, ModConfigSpec.ConfigValue<String> v) {
        icons.add(new Icon(new ItemStack(now), col(c) + 3, y0 + 85));
        add(new Flat(col(c), y0 + 84, half(), 18, 2, () -> "     " + what + "\t" + new ItemStack(now).getHoverName().getString(), () -> true, d -> { var p = minecraft.player; if (p == null || p.getMainHandItem().isEmpty()) said = "Hold the " + what.toLowerCase(Locale.ROOT) + " you want, then open this and click here."; else { Fighter.put(v, BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).toString()); said = ""; } rebuildWidgets(); }), "Click to use what's in your hand.");
    }
    static void showPots() { show("farm"); potting = true; }
    private static final String[] FARMS = {"Items", "Mobs", "Crops", "Animals", "Pots"}; private static int farm;
    /** Opens one of the farm pages, for tests and other pages. */
    static void showFarm(int n) { show("farm"); if (n == 4) potting = true; else farm = n; }
    /** The five kinds of farming, across the top of each page. */
    private void farms() {
        String[] tips = {"Things mobs drop", "Any mob you pick, and mob farms", "Picks ripe crops and plants them again", "Breeds animals in a pen and takes what's too many", "Botany pots"};
        int w5 = (cw - 8) / 5; for (int i = 0; i < 5; i++) { int n = i; add(new Flat(cx + i * (w5 + 2), y0 + 26, w5, 18, 1, () -> FARMS[n], () -> n == 4 ? potting : !potting && farm == n, d -> { potting = n == 4; if (n < 4) farm = n; page = 0; said = ""; rebuildWidgets(); }), tips[i]); }
    }
    private void amount(int c, int y, String name, String tip, ModConfigSpec.IntValue v, int step, int min, int max) { add(new Flat(col(c), y, half(), 18, 2, () -> name + "\t" + v.get(), () -> true, d -> { int n = v.get() + d * step; Fighter.put(v, n > max ? min : n < min ? max : n); }), tip + " Click: up. Right-click: down."); }
    private void flip(int c, int y, String name, String tip, ModConfigSpec.BooleanValue v) { add(new Flat(col(c), y, half(), 18, 2, () -> name, v::get, d -> Fighter.put(v, !v.get())), tip); }
    private void go(int y, String start, String stop, java.util.function.BooleanSupplier on, String tip, Runnable r) {
        if (minecraft.player == null) { label("Join a world to start.", cx, y + 7, DIM); return; }
        add(new Flat(cx, y, cw - 70, 22, 1, () -> on.getAsBoolean() ? stop : start, () -> true, d -> { if (on.getAsBoolean()) { Shift.stop("Stopped farming."); rebuildWidgets(); return; } said = ""; r.run(); if (Shift.on) onClose(); else rebuildWidgets(); }), tip);
        add(new Flat(cx + cw - 66, y + 2, 66, 18, 1, () -> Fighter.held ? "Continue" : "Pause", () -> Fighter.held, d -> Fighter.hold()), "Key: Right Alt.");
    }
    private void hunt() {
        if (potting) { pots(); return; }
        farms(); if (farm == 1) prey(); else if (farm == 2) crops(); else if (farm == 3) herd(); else goods_();
    }
    private void hunting(int y) {
        go(y, "Start farming", "Stop farming", () -> Shift.on && Shift.hunt, "Goes after them, picks up what drops, and unloads at home. Leaves babies, pets, named animals and everything within 64 blocks of home alone.",
            () -> { if (Shift.on) Shift.stop("Stopped."); if (Hunt.mobs().isEmpty()) { said = farm == 1 ? "Pick a mob first, then press Start." : "Pick what you need, then press Start."; return; } Shift.startHunt(); });
    }
    /** What mobs drop */
    private void goods_() {
        EditBox box = field(cx, y0 + 46, cw, "Search anything a mob drops: totem, wither skull, phantom", search, this::typing); if (!search.isEmpty()) setInitialFocus(box);
        String q = search.trim().toLowerCase(Locale.ROOT); List<Hunt.Want> l = new ArrayList<>(Hunt.chosen());
        if (q.isEmpty()) { for (Hunt.Want w : Hunt.WANTS) if (!l.contains(w)) l.add(w); }
        else { l.clear(); Set<Item> all = new HashSet<>(Drops.items()); for (Hunt.Want w : Hunt.WANTS) all.add(w.icon());
            all.stream().filter(i -> Craft.name(i).toLowerCase(Locale.ROOT).contains(q) || BuiltInRegistries.ITEM.getKey(i).toString().contains(q)).sorted(Comparator.comparingInt((Item i) -> { String x = Craft.name(i).toLowerCase(Locale.ROOT); return x.equals(q) ? 0 : x.startsWith(q) ? 1 : 2; }).thenComparingInt(i -> Craft.name(i).length()).thenComparing(i -> BuiltInRegistries.ITEM.getKey(i).toString())).map(i -> Hunt.want(BuiltInRegistries.ITEM.getKey(i).toString())).filter(Objects::nonNull).forEach(l::add); }
        if (l.isEmpty()) label(Drops.ready() ? "No mob here drops that, as far as I know. Craft or Blocks may have it." : "Still reading what the mobs drop...", cx, y0 + 72, DIM);
        int n = 0, w4 = (cw - 6) / 4;
        for (Hunt.Want w : l) {
            if (n >= 16) break; int x = cx + n % 4 * (w4 + 2), y = y0 + 67 + n / 4 * 20; n++;
            icons.add(new Icon(new ItemStack(w.icon()), x + 2, y + 1));
            String name = new ItemStack(w.icon()).getHoverName().getString(); List<String> who = java.util.Arrays.stream(w.mobs()).map(m -> BuiltInRegistries.ENTITY_TYPE.get(net.minecraft.resources.ResourceLocation.parse(m)).getDescription().getString()).distinct().toList();
            boolean boss = java.util.Arrays.stream(w.mobs()).allMatch(m -> Drops.health(m) > 100);
            add(new Flat(x, y, w4, 18, 3, () -> name, () -> Hunt.on(w), d -> Hunt.toggle(w)), name + "\nFrom: " + String.join(", ", who.size() > 6 ? who.subList(0, 6) : who) + (who.size() > 6 ? " and " + (who.size() - 6) + " more" : "") + (boss ? "\nOnly from a strong one, so be careful with this." : ""));
        }
        int y = y0 + 149, more = l.size() - n;
        add(new Flat(col(1), y, half(), 18, 2, () -> "Cooked meat", Fighter.COOKED::get, d -> Fighter.put(Fighter.COOKED, !Fighter.COOKED.get())), "Meat comes home cooked. Uses a Fire Aspect weapon if you carry one, or flint and steel where nothing can burn. Without either it goes into the furnace at home.");
        add(new Flat(col(0), y, half(), 18, 2, () -> "How many\t" + (Fighter.HUNT_GOAL.get() == 0 ? "No limit" : Fighter.HUNT_GOAL.get()), () -> true, d -> { int v = Fighter.HUNT_GOAL.get(), s = v + d >= 512 ? 256 : 64; v += d * s; Fighter.put(Fighter.HUNT_GOAL, v < 0 ? 0 : Math.min(v, 100000)); }), "Goes home when it has this many. Click: up. Right-click: down.");
        hunting(y + 22);
        live(() -> !said.isEmpty() ? said : more > 0 && !q.isEmpty() ? more + " more like that, type a bit more of the name." : "", cx, y + 60, said.isEmpty() ? DIM : 0xFFFFD080);
        label(Fighter.PREY.get().isEmpty() ? "" : "It also goes for the " + Fighter.PREY.get().size() + " on the Mobs page.", cx, y + 50, DIM);
    }
    /** Mobs picked by name, and mob farms */
    private void prey() {
        List<String> l = new ArrayList<>(Fighter.PREY.get());
        live(() -> !said.isEmpty() ? said : l.isEmpty() ? "Pick any mob in the pack." : "Farming these. Click one to take it off.", cx, y0 + 49, said.isEmpty() ? DIM : 0xFFFFD080);
        int max = 8; for (int i = 0; i < Math.min(max, l.size()); i++) { String id = l.get(i); EntityType<?> t = Herd.type(id); String name = t == null ? id : t.getDescription().getString(); int x = col(i % 2), y = y0 + 61 + i / 2 * 20; icons.add(new Icon(Herd.icon(id), x + 2, y + 1)); add(new Flat(x, y, half(), 18, 3, () -> name, () -> true, d -> { Hunt.toggle(id); rebuildWidgets(); }), name + "\n" + id + "\nClick to take it off."); }
        int y = y0 + 145;
        action(l.size() > max ? "Choose mobs (" + (l.size() - max) + " more)" : "Choose mobs", cx, y, half(), l.isEmpty(), "Every mob in the pack, with search.", () -> { show("mobs"); picking = true; mobSort = 0; rebuildWidgets(); });
        add(new Flat(col(1), y, half(), 18, 2, () -> "Stay in this spot", Fighter.STAY::get, d -> Fighter.put(Fighter.STAY, !Fighter.STAY.get())), "For a mob farm or a spawner room: stands where you started it, hits what comes in reach, picks up the drops and goes back to its spot.");
        hunting(y + 22); int n = Fighter.HUNT.get().size();
        label(n == 0 ? "" : "It also collects the " + n + (n == 1 ? " thing" : " things") + " on the Items page.", cx, y + 50, DIM);
    }
    private static List<Block> grown = List.of(); private static long grownAt;
    private void crops() {
        var p = minecraft.player; if (p != null && System.currentTimeMillis() - grownAt > 3000) { grownAt = System.currentTimeMillis(); grown = Crops.kinds(p); }
        List<Block> l = new ArrayList<>(grown); for (Block b : Gear.blocks(Fighter.CROPS.get())) if (!l.contains(b)) l.add(b);
        amount(0, y0 + 47, "Search range", "How far around the spot where you start it, in blocks.", Fighter.CROP_RANGE, 8, 8, 64);
        flip(1, y0 + 47, "Keep going", "Waits for the crops to grow back and picks them again, until you stop it. It brings the harvest home in between. Off: one round, then it stops.", Fighter.CROP_STAY);
        go(y0 + 68, "Start picking", "Stop picking", () -> Shift.on && Shift.yard == 1, "Stand at your field and press this. Picks only what's fully grown, plants it again, and never breaks anything else. Works for crops of any mod, also inside your base.", Shift::startCrops);
        live(() -> !said.isEmpty() ? said : l.isEmpty() ? "No crops around you. Stand at your field." : Fighter.CROPS.get().isEmpty() ? "It picks all of these. Click one to pick only that." : "It picks only the ones that are switched on.", cx, y0 + 95, said.isEmpty() ? DIM : 0xFFFFD080);
        int rows = rows(107); pager(l.size(), rows * 2);
        action("All crops", cx + cw - 64, y0 + h - 23, 64, false, "Picks every kind again.", () -> { Fighter.put(Fighter.CROPS, List.of()); rebuildWidgets(); }).active = !Fighter.CROPS.get().isEmpty();
        for (int i = 0; i < rows * 2 && page * rows * 2 + i < l.size(); i++) { Block b = l.get(page * rows * 2 + i); int x = col(i % 2), y = y0 + 107 + i / 2 * 20; ItemStack icon = p == null ? new ItemStack(b) : cropIcon(p, b); icons.add(new Icon(icon, x + 3, y + 1)); add(new Flat(x, y, half(), 18, 2, () -> "     " + name(b), () -> Crops.chosen(b), d -> { Crops.toggle(b); rebuildWidgets(); }), name(b) + "\n" + modName(mod(b))); }
    }
    private static ItemStack cropIcon(net.minecraft.client.player.LocalPlayer p, Block b) { try { ItemStack s = b.getCloneItemStack(p.level(), p.blockPosition(), b.defaultBlockState()); if (!s.isEmpty()) return s; } catch (RuntimeException | LinkageError e) { /* no picture then */ } return new ItemStack(b); }
    private void herd() {
        List<String> l = Herd.kinds(minecraft.player); int w4 = (cw - 6) / 4;
        live(() -> !said.isEmpty() ? said : "Which animals? Stand at their pen.", cx, y0 + 49, said.isEmpty() ? DIM : 0xFFFFD080);
        for (int i = 0; i < Math.min(12, l.size()); i++) { String id = l.get(i); EntityType<?> t = Herd.type(id); if (t == null) continue; String name = t.getDescription().getString(); int x = cx + i % 4 * (w4 + 2), y = y0 + 61 + i / 4 * 20; icons.add(new Icon(Herd.icon(id), x + 2, y + 1)); add(new Flat(x, y, w4, 18, 3, () -> name, () -> Herd.chosen(id), d -> Herd.toggle(id)), name + "\n" + id); }
        int y = y0 + 124;
        amount(0, y, "Keep", "How many grown animals of each kind always stay. Only the ones above that are taken.", Fighter.HERD_KEEP, 1, 2, 64);
        flip(1, y, "Keep going", "Stays with them until you stop it. Off: one round, then it stops.", Fighter.HERD_STAY);
        flip(0, y + 20, "Breed them", "Feeds two at a time with what they like, from its bag or from your home chests.", Fighter.HERD_BREED);
        flip(1, y + 20, "Take the rest", "For meat, leather and feathers. Never babies, pets, named or leashed animals.", Fighter.HERD_TAKE);
        flip(0, y + 40, "Shear sheep", "With shears in the bag or in a home chest, it takes the wool and lets the sheep live.", Fighter.HERD_SHEAR);
        label("Within " + Herd.RANGE + " blocks", col(1) + 7, y + 45, DIM);
        go(y + 62, "Look after them", "Stop", () -> Shift.on && Shift.yard == 2, "Unlike the Items page, this also works on animals close to your home. It only touches the kinds you picked, near where you start it.", Shift::startHerd);
    }
    private static boolean picking;

    private static List<Item> goods;
    private static List<Item> goods() { if (goods == null) { List<Item> all = new ArrayList<>(); for (Item i : BuiltInRegistries.ITEM) if (i != Items.AIR && Gear.safely(() -> !Names.of(i).isEmpty())) all.add(i); goods = all; } return goods; }
    private static int more(int n, int d) { int s = n + (d < 0 ? -1 : 0) >= 64 ? 16 : n + (d < 0 ? -1 : 0) >= 16 ? 8 : n + (d < 0 ? -1 : 0) >= 4 ? 4 : 1; return Mth.clamp(n + d * s, 0, 640); }
    /** What goes along from home, how much of each, and which chest it comes from. */
    private void kit() {
        var p = minecraft.player;
        toggle(0, 0, "Take a kit along", "Tops these up whenever it's home, and never puts them away. They're part of the bag, so they also cover repairs on the road.", Fighter.KIT);
        toggle(1, 0, "Make gear on the road", "When its pickaxe, sword or armor is gone, it puts down a crafting table, makes a new one from the kit and takes the table along. Low on logs, it also mines wood it finds underground, more than 64 blocks from home.", Fighter.ROAD);
        toggle(0, 1, "Keep it in the backpack", "Spare materials of the kit wait in your Sophisticated Backpack, out of the way. It takes them out when it needs them. Food, totems, torches and tools stay in the bag.", Fighter.KIT_PACK);
        toggle(1, 1, "Plant trees again", "Where it cut down a tree it puts a sapling of the same sort. It takes 16 along from your chests when it goes for wood.", Fighter.REPLANT);
        box = field(cx, y0 + 68, half(), "Search an item to add", search, this::typing); if (!search.isEmpty()) setInitialFocus(box);
        String q = search.toLowerCase(Locale.ROOT).trim();
        add(new Flat(col(1), y0 + 68, half(), 18, 2, () -> "Comes from\t" + (Kit.box() == null ? "Any chest" : Kit.box().pos().toShortString()), () -> true, d -> { if (Kit.box() != null) { Fighter.put(Fighter.KIT_BOX, ""); said = "It takes the kit from any of its chests."; } else said = p == null ? "Join a world first." : Home.addKitBox(p); rebuildWidgets(); }),
            "Your own chest for the kit. Look at it before you open this menu, then click here. It's used first, and nothing else is put into it. Click again for any chest.");
        live(() -> !said.isEmpty() ? said : q.isEmpty() ? "Change the amounts with - and +." : "Click one to add it.", cx, y0 + 91, said.isEmpty() ? DIM : 0xFFFFD080);
        int rows = rows(104);
        if (!q.isEmpty()) {
            if ("logs, any kind".contains(q) && Kit.list().stream().noneMatch(e -> e.id().equals(Kit.LOGS))) { action("Add logs, any kind", cx + cw - 130, y0 + h - 23, 130, true, "Counts every sort of log.", () -> { Kit.set(Kit.LOGS, 8); search = ""; page = 0; rebuildWidgets(); }); }
            List<Item> hits = goods().stream().filter(i -> Names.has(i, q)).toList(); pager(hits.size(), rows);
            for (int n = 0; n < rows && page * rows + n < hits.size(); n++) {
                Item i = hits.get(page * rows + n); int y = y0 + 104 + n * 20; icons.add(new Icon(new ItemStack(i), cx + 3, y + 1));
                add(new Flat(cx, y, cw, 18, 2, () -> "     " + Names.of(i) + "\tAdd", () -> false, d -> { Kit.set(BuiltInRegistries.ITEM.getKey(i).toString(), Math.min(16, new ItemStack(i).getMaxStackSize())); search = ""; page = 0; rebuildWidgets(); }), BuiltInRegistries.ITEM.getKey(i).toString());
            }
            return;
        }
        List<Kit.Entry> all = List.copyOf(Kit.list()); pager(all.size(), rows);
        careful("Start over", cx + cw - 80, y0 + h - 23, 80, "Puts the kit back to how it came.", () -> Fighter.put(Fighter.KIT_LIST, new ArrayList<>(Fighter.KIT_LIST.getDefault())));
        for (int n = 0; n < rows && page * rows + n < all.size(); n++) {
            Kit.Entry e = all.get(page * rows + n); int y = y0 + 104 + n * 20; icons.add(new Icon(new ItemStack(e.item()), cx + 3, y + 1));
            add(new Flat(cx, y, cw - 116, 18, 2, () -> "     " + e.name() + "\t" + (p == null ? "" : Kit.carried(p, e) + " of"), () -> true, d -> { }), "How many it carries now, and how many it takes along."); number(cx + cw - 114, y, 48, e.n(), 1, 2304, k -> Kit.set(e.id(), k));
            action("x", cx + cw - 20, y, 20, false, "Take it off the list", () -> { Kit.set(e.id(), -1); rebuildWidgets(); });
        }
    }
    private void items() {
        var p = minecraft.player;
        String q = searchBox(cw - 100, "Search any item");
        action("Enchant", cx + cw - 70, y0 + 5, 70, false, "The Enchanting Infuser: for its own gear, or for what you hold.", () -> { show("enchant"); rebuildWidgets(); });
        action("Use trash can", cx + cw - 96, y0 + 26, 96, false, "Look at your trash can before you open this menu. Without one, it uses the server's /trashcan.", () -> { said = p == null ? "Join a world first." : Home.addBin(p); rebuildWidgets(); });
        goods();
        Set<Item> bag = new LinkedHashSet<>(); if (p != null) for (ItemStack s : p.getInventory().items) if (!s.isEmpty()) bag.add(s.getItem());
        List<Item> hits = q.isEmpty() ? java.util.stream.Stream.concat(bag.stream(), goods.stream().filter(i -> !bag.contains(i) && Gear.choice(i) != 0)).toList()
            : goods.stream().filter(i -> Names.has(i, q)).toList();
        live(() -> !said.isEmpty() ? said : q.isEmpty() ? "In your bag, and what you've set. Click an item to change it." : hits.size() + " found", cx, y0 + 49, said.isEmpty() ? DIM : 0xFFFFD080);
        int rows = rows(62); pager(hits.size(), rows);
        for (int n = 0; n < rows && page * rows + n < hits.size(); n++) {
            Item i = hits.get(page * rows + n); int y = y0 + 62 + n * 20;
            icons.add(new Icon(new ItemStack(i), cx + 3, y + 1));
            String name = Names.of(i);
            add(new Flat(cx, y, cw, 18, 2, () -> "     " + name + "\t" + switch (Gear.choice(i)) { case 1 -> "Always keep"; case 2 -> "Throw away"; case 3 -> "Bring from home"; default -> Gear.common(i) && !Fighter.MINE.get().contains(BuiltInRegistries.ITEM.getKey(i).toString()) ? "Automatic: throw away" : Worth.lowGear(i) ? "Automatic: throw away if poor" : "Automatic: keep"; }, () -> false,
                d -> Gear.choice(i, Math.floorMod(Gear.choice(i) + d, 4))), BuiltInRegistries.ITEM.getKey(i) + "\nBring from home: takes a stack along whenever it's home.\nAnything named, enchanted or filled is always kept.");
        }
    }

    private void log() {
        action("While you were away", cx + cw - 124, y0 + 5, 124, false, "What it did, what came in, and what needs you.", () -> { show("report"); rebuildWidgets(); });
        cards.add(new int[]{cx, y0 + 26, cw, 40});
        label("Haul this shift", cx + 7, y0 + 31, DIM);
        live(() -> !RunLog.haul.isEmpty() ? "" : Sorter.moved > 0 ? "Sorted " + Sorter.moved + " items into the right chests." : "Nothing in the chests yet.", cx + 7, y0 + 47, TEXT);
        int x = cx + 6;
        for (var e : RunLog.best(8)) { icons.add(new Icon(new ItemStack(e.getKey()), x, y0 + 43)); String n = Fighter.short_(e.getValue()); label(n, x + 18, y0 + 48, TEXT); x += 24 + font.width(n); if (x > cx + cw - 30) break; }
        live(() -> Report.latest == null ? "" : "Saved in the vanta folder", cx + 165, y0 + h - 18, DIM);
        action("Make a report", cx + cw - 84, y0 + 28, 80, true, "Writes one text file with everything needed to fix a problem, and opens the vanta folder in your Minecraft folder. Your Discord link and server address are left out.", Fighter::report);
        List<RunLog.Line> all = List.copyOf(RunLog.recent);
        if (all.isEmpty()) { label("What I do and why shows up here.", cx, y0 + 76, DIM); return; }
        int rows = Mth.clamp((h - 72 - 28) / 11, 1, 20);
        pager(all.size(), rows);
        for (int i = 0; i < rows && page * rows + i < all.size(); i++) {
            var l = all.get(page * rows + i);
            boolean bad = l.text().startsWith("Danger") || l.text().startsWith("I died");
            label(l.time(), cx, y0 + 72 + i * 11, DIM); if (font.width(l.text()) > cw - 52) hovers.add(new Hover(l.text(), y0 + 72 + i * 11));
            label(l.text(), cx + 50, y0 + 72 + i * 11, bad ? BAD : l.text().startsWith("----") ? 0xFFB58CFF : TEXT);
        }
    }

    private void rules() {
        number(0, 0, "Work radius", "Stay within this many blocks of where the shift started, so it doesn't explore new land all night. Off = no limit.", Fighter.RADIUS, 64, 0, 4096);
        number(1, 0, "Stop after hours", "Unloads, then stays home.", Fighter.HOURS, 1, 0, 24);
        number(0, 1, "Stop after items", "Stays home once this many items are in the chests.", Fighter.GOAL, 500, 0, 100000);
        number(1, 1, "Stop after deaths", "Stays home after this many deaths within half an hour.", Fighter.DEATHS, 1, 0, 20);
        toggle(1, 4, "Carry on after a crash", "When the game was closed or crashed in the middle of a job, it goes on by itself after you join. Off: it asks first.", Fighter.CARRY_ON);
        toggle(0, 2, "Rejoin after restart", "When the server restarts during a shift, joins again and carries on. Never after a kick, a ban, or when you log in somewhere else.", Fighter.RECONNECT);
        toggle(1, 2, "Use the trash can", "Puts rubbish in your trash can or the server's /trashcan, also before unloading at home. Falls back to dropping it.", Fighter.TRASH);
        toggle(0, 3, "Gear from home", "Takes better armor, tools, weapons, food and totems out of your home chests, and checks them first when it starts without gear.", Fighter.GEAR);
        toggle(1, 3, "Make gear", "At home, makes a sword, armor and a pickaxe out of the iron and diamonds in your chests, when that beats what it has. Needs a crafting table near home and Gear from home switched on.", Fighter.SMITH);
        number(0, 4, "Leave in chests", "Iron and diamonds to leave at home. Making gear and packing the kit leave this many of each in your chests. Only a missing pickaxe may use them.", Fighter.SMITH_KEEP, 8, 0, 100000);
        label("Trash can command", cx, y0 + 136, TEXT);
        field(cx + 110, y0 + 131, cw - 110, "trashcan", Fighter.TRASH_CMD.get(), s -> Fighter.put(Fighter.TRASH_CMD, s));
        cards.add(new int[]{cx, y0 + 157, cw, 66});
        label("Discord message when it dies or stops", cx + 7, y0 + 163, TEXT);
        label("Paste a webhook link from your own channel. Keep it private.", cx + 7, y0 + 175, DIM);
        EditBox b = field(cx + 6, y0 + 188, cw - 72, "https://discord.com/api/webhooks/...", Fighter.WEBHOOK.get(), s -> Fighter.put(Fighter.WEBHOOK, s.trim()));
        b.setFormatter((s, i) -> net.minecraft.util.FormattedCharSequence.forward(s.length() > 0 && RunLog.webhookOk(Fighter.WEBHOOK.get()) ? "*".repeat(s.length()) : s, net.minecraft.network.chat.Style.EMPTY));
        action("Test", cx + cw - 60, y0 + 188, 54, false, "Sends one message to your channel.", () -> RunLog.discord("Hello! I'll write here when I die or stop."));
        live(() -> Fighter.WEBHOOK.get().isBlank() ? "Off" : RunLog.webhookOk(Fighter.WEBHOOK.get()) ? "On" : "That isn't a Discord webhook link.", cx + 7, y0 + 212, DIM);
    }

    private static String name(Block b) { return Names.of(b); }
    private net.minecraft.world.entity.player.Player p() { return minecraft.player; }
    private static boolean digsFromWorld;
    /** Gets the slow part done before the page is opened. */
    static void warm() { for (Block b : digs()) { name(b); Places.kind(b); } }
    private static synchronized List<Block> digs() {
        boolean world = net.minecraft.client.Minecraft.getInstance().level != null;
        if (digs == null || world && !digsFromWorld) {
            digsFromWorld = world;
            List<Block> all = new ArrayList<>();
            for (Block b : BuiltInRegistries.BLOCK) if (Gear.safely(() -> !b.defaultBlockState().isAir() && b.asItem() != Items.AIR && !name(b).isEmpty()) && Gear.hardness(b.defaultBlockState(), net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO) >= 0) all.add(b);
            all.sort(Comparator.comparing((Block b) -> !ore(b)).thenComparing(b -> name(b).toLowerCase(Locale.ROOT)));
            digs = all;
        }
        return digs;
    }
    private static String bid(Block b) { return BuiltInRegistries.BLOCK.getKey(b).toString(); }
    private static void choose(Collection<Block> c, boolean in) {
        Set<String> s = new LinkedHashSet<>(Fighter.MINE.get());
        for (Block b : c) if (in) s.add(bid(b)); else s.remove(bid(b));
        Fighter.put(Fighter.MINE, new ArrayList<>(s));
    }
    /** Where, what sort and which mod, on the Blocks page. Kept while the game runs. */
    private static String where = "here", from = ""; private static Places.Kind sort = Places.Kind.ORE; private static boolean single = true, mods;
    static void filter(String w, Places.Kind k, String mod, boolean one) { where = w; sort = k; from = mod; single = one; mods = false; page = 0; }
    static int shown;
    private static String mod(Block b) { return BuiltInRegistries.BLOCK.getKey(b).getNamespace(); }
    private static String modName(String id) { return net.neoforged.fml.ModList.get().getModContainerById(id).map(m -> m.getModInfo().getDisplayName()).orElse(id); }
    private static String dim() { return where.equals("here") ? Places.here() : where.isEmpty() ? null : where; }
    private static boolean picked(Block b) { return Fighter.MINE.get().contains(bid(b)); }
    private static boolean fits(Block b, String q, boolean anyMod) {
        if (sort == Places.Kind.CHOSEN ? !picked(b) : sort != Places.Kind.ALL && Places.kind(b) != sort) return false;
        if (!anyMod && !from.isEmpty() && !mod(b).equals(from)) return false;
        String d = dim(); if (d != null && sort != Places.Kind.CHOSEN && !Places.of(b).contains(d)) return false;
        return q.isEmpty() || Names.has(b, q);
    }
    private static String metalName(String m) { StringBuilder b = new StringBuilder(); for (String w : m.substring(m.lastIndexOf('/') + 1).split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); return b.toString(); }
    private void blocks() {
        if (mods) { mods(); return; }
        if (hinting) { hints(); return; }
        String q = searchBox(cw, "Search a block: diamond, log, allthemodium");
        int y1 = y0 + 48, q4 = (cw - 6) / 4;
        List<String> dims = new ArrayList<>(List.of("here", "")); dims.addAll(Places.dims());
        add(new Flat(cx, y1, q4, 18, 1, () -> where.equals("here") ? Places.here() == null ? "Anywhere" : "Here: " + Places.label(Places.here()) : where.isEmpty() ? "Anywhere" : Places.label(where), () -> !where.isEmpty(), d -> { where = dims.get(Math.floorMod(dims.indexOf(where) + d, dims.size())); page = 0; rebuildWidgets(); }), "Where it's found. Click for the next one, right-click to go back.");
        add(new Flat(cx + q4 + 2, y1, q4, 18, 1, () -> sort.label, () -> sort != Places.Kind.ALL, d -> { var v = Places.Kind.values(); sort = v[Math.floorMod(sort.ordinal() + d, v.length)]; page = 0; rebuildWidgets(); }), "What sort of block. Click for the next one, right-click to go back.");
        add(new Flat(cx + 2 * (q4 + 2), y1, q4, 18, 1, () -> from.isEmpty() ? "Any mod" : modName(from), () -> !from.isEmpty(), d -> { if (d < 0) from = ""; else mods = true; page = 0; rebuildWidgets(); }), "Which mod it comes from. Click to choose, right-click for any mod.");
        add(new Flat(cx + 3 * (q4 + 2), y1, q4, 18, 1, () -> single ? "One per ore" : "Every version", () -> single, d -> { single = !single; page = 0; rebuildWidgets(); }), "One per ore puts the stone, deepslate, nether and other versions of an ore under one button.");
        List<Block> hits = digs().stream().filter(b -> fits(b, q, false)).toList();
        Map<String, List<Block>> group = new LinkedHashMap<>();
        for (Block b : hits) group.computeIfAbsent(single && Places.ore(b) ? "ore " + Places.metal(b) : bid(b), k -> new ArrayList<>()).add(b);
        List<List<Block>> tiles = new ArrayList<>(group.values()); tiles.sort(Comparator.comparing((List<Block> l) -> l.stream().noneMatch(MenuScreen::picked))); shown = tiles.size();
        action("Suggest", cx + cw - 104, y0 + 70, 52, false, "Shows the ores worth getting in this pack: what you always went for, and what the most recipes ask for.", () -> { hinting = true; page = 0; rebuildWidgets(); }).active = Craft.ready();
        action("Add all " + hits.size(), cx, y0 + 70, 84, false, "Adds everything that matches the filters.", () -> { choose(hits, true); rebuildWidgets(); }).active = !hits.isEmpty();
        careful("Remove all", cx + 88, y0 + 70, 70, "Empties your list.", () -> Fighter.put(Fighter.MINE, List.of())).active = !Fighter.MINE.get().isEmpty();
        if (p() != null) add(new Flat(cx + cw - 50, y0 + 70, 50, 18, 1, () -> Shift.on ? "Stop" : "Start", () -> true, d -> { if (Shift.on) { Shift.stop("Stopped."); rebuildWidgets(); } else launch(false); }), "Starts working on this list.");
        live(() -> Fighter.MINE.get().size() + " chosen", cx + 162, y0 + 75, DIM);
        live(() -> Fighter.MINE.get().isEmpty() ? said : "", cx + 60, y0 + 10, 0xFFFFD080);
        int rows = rows(92), cols = 2; pager(tiles.size(), rows * cols);
        long lost = dim() == null || sort == Places.Kind.CHOSEN ? 0 : digs().stream().filter(b -> Places.of(b).isEmpty() && (sort == Places.Kind.ALL || Places.kind(b) == sort) && (from.isEmpty() || mod(b).equals(from)) && (q.isEmpty() || Names.has(b, q))).count();
        if (lost > 0) action(lost + " more, place unknown", cx + cw - 130, y0 + h - 23, 130, false, "I can't tell yet where these are found. Click to search everywhere, which shows them too.", () -> { where = ""; page = 0; rebuildWidgets(); });
        if (tiles.isEmpty()) { label("Nothing matches here.", cx, y0 + 98, TEXT); action("Look everywhere", cx, y0 + 112, 110, true, "Turns the place and mod filters off.", () -> { where = ""; from = ""; if (!q.isEmpty()) sort = Places.Kind.ALL; page = 0; rebuildWidgets(); }); return; }
        for (int i = 0; i < rows * cols && page * rows * cols + i < tiles.size(); i++) {
            List<Block> l = tiles.get(page * rows * cols + i); Block b = l.get(0); int x = col(i % 2), y = y0 + 92 + i / 2 * 20; boolean many = l.size() > 1;
            icons.add(new Icon(new ItemStack(b), x + 3, y + 1));
            StringBuilder tip = new StringBuilder(many ? "Click for all of these:" : name(b)); if (many) for (int n = 0; n < Math.min(8, l.size()); n++) tip.append("\n").append(name(l.get(n))).append("  (").append(modName(mod(l.get(n)))).append(")"); else tip.append("\n").append(modName(mod(b)));
            if (l.size() > 8) tip.append("\nand ").append(l.size() - 8).append(" more");
            Set<String> in = new LinkedHashSet<>(); for (Block o : l) for (String d : Places.of(o)) in.add(Places.label(d)); tip.append(in.isEmpty() ? "\nI don't know yet where it's found" : "\nFound in: " + String.join(", ", in));
            String title = many ? metalName(Places.metal(b)) + "  x" + l.size() : name(b);
            add(new Flat(x, y, half(), 18, 2, () -> "     " + title, () -> l.stream().allMatch(MenuScreen::picked), d -> choose(l, !l.stream().allMatch(MenuScreen::picked))), tip.toString());
        }
    }
    /** The mods that have something for the other filters, the biggest first. */
    private void mods() {
        String q = searchBox(cw - 64, "Search a mod");
        action("Any mod", cx + cw - 60, y0 + 26, 60, true, "No mod filter.", () -> { from = ""; mods = false; search = ""; page = 0; rebuildWidgets(); });
        Map<String, Integer> n = new TreeMap<>(); for (Block b : digs()) if (fits(b, "", true)) n.merge(mod(b), 1, Integer::sum);
        List<Map.Entry<String, Integer>> l = n.entrySet().stream().filter(e -> q.isEmpty() || e.getKey().contains(q) || modName(e.getKey()).toLowerCase(Locale.ROOT).contains(q)).sorted(Comparator.comparing((Map.Entry<String, Integer> e) -> -e.getValue())).toList();
        label(sort.label + (dim() == null ? "" : " in the " + Places.label(dim())), cx, y0 + 50, DIM);
        int rows = rows(62); pager(l.size(), rows * 2);
        for (int i = 0; i < rows * 2 && page * rows * 2 + i < l.size(); i++) { var e = l.get(page * rows * 2 + i); add(new Flat(col(i % 2), y0 + 62 + i / 2 * 20, half(), 18, 2, () -> modName(e.getKey()) + "\t" + e.getValue(), () -> from.equals(e.getKey()), d -> { from = e.getKey(); mods = false; search = ""; page = 0; rebuildWidgets(); }), e.getKey()); }
    }
    private record Hover(String text, int y) {}
    private final List<Hover> hovers = new ArrayList<>();
    private record Icon(ItemStack s, int x, int y) {}
    private final List<Icon> icons = new ArrayList<>();

    /** The letters show at once, the list follows when the typing pauses for a moment. Whatever is clicked meanwhile counts for what's typed. */
    private String coming; private long due; static int rebuilt; static long took;
    private void typing(String s) { if (s.equals(search)) { coming = null; return; } coming = s; due = System.currentTimeMillis() + 120; }
    private void flush() { if (coming != null) { search = coming; coming = null; page = 0; } }
    private void settled() {
        if (coming == null || System.currentTimeMillis() < due) return; EditBox was = getFocused() instanceof EditBox b ? b : null; int at = was == null ? 0 : was.getCursorPosition(); flush(); long t = System.nanoTime(); rebuildWidgets(); took = System.nanoTime() - t; rebuilt++;
        if (was != null) for (var c : children()) if (c instanceof EditBox b && b.getValue().equals(search)) { setFocused(b); b.moveCursorTo(at, false); break; }
    }
    private String searchBox(int width, String hint) {
        box = field(cx, y0 + 26, width, hint, search, this::typing);
        setInitialFocus(box);
        return search.toLowerCase(Locale.ROOT).trim();
    }
    private int rows(int from) { return Mth.clamp((h - from - 26) / 20, 1, 12); }
    private int pages = 1;
    @Override public boolean mouseScrolled(double x, double y, double side, double d) {
        if (pages > 1 && d != 0) { page = Mth.clamp(page + (d < 0 ? 1 : -1), 0, pages - 1); rebuildWidgets(); return true; }
        return super.mouseScrolled(x, y, side, d);
    }
    private void pager(int total, int per) { per = Math.max(1, per);
        pages = Math.max(1, (total + per - 1) / per);
        page = Mth.clamp(page, 0, pages - 1);
        int y = y0 + h - 23;
        action("<", cx, y, 20, false, null, () -> { page--; rebuildWidgets(); }).active = page > 0;
        action(">", cx + 24, y, 20, false, null, () -> { page++; rebuildWidgets(); }).active = page < pages - 1;
        label("Page " + (page + 1) + " of " + pages + (pages > 1 && cw > 300 ? ", or scroll" : ""), cx + 52, y + 5, DIM);
    }

    private static boolean stoning;
    /** The waystones the player has been to. */
    private void stones() {
        var p = minecraft.player; List<Stones.Stone> l = Stones.all(p);
        label(!Stones.problem().isEmpty() ? Stones.problem() : l.isEmpty() ? "None yet. Right-click a waystone once to activate it." : "Uses one within 24 blocks, a warp stone or a warp scroll.", cx, y0 + 30, DIM);
        int rows = rows(46); pager(l.size(), rows);
        for (int i = 0; i < rows && page * rows + i < l.size(); i++) {
            Stones.Stone s = l.get(page * rows + i); int y = y0 + 46 + i * 20; boolean here = s.here(p); cards.add(new int[]{cx, y, cw - 56, 18});
            label(font.plainSubstrByWidth(s.name(), 150), cx + 7, y + 5, here ? TEXT : DIM); label(here ? (int) s.from(p.getX(), p.getZ()) + " blocks" : Places.label(s.dim()), cx + 165, y + 5, DIM);
            action("Go", cx + cw - 52, y, 52, false, "Costs what the mod normally asks. Without a way to use one it walks there.", () -> { minecraft.setScreen(null); Stones.go(p, s); });
        }
    }
    private void travel() {
        if (minecraft.level == null) { label("Join a world to see your waypoints.", cx, y0 + 34, TEXT); return; }
        if (Stones.installed()) action(stoning ? "Waypoints" : "Waystones", cx + cw - 80, y0 + 5, 80, false, stoning ? "Back to your waypoints." : "The waystones you've activated.", () -> { stoning = !stoning; page = 0; rebuildWidgets(); });
        if (stoning && Stones.installed()) { stones(); return; }
        List<Waypoints.Point> all = Waypoints.all();
        int from = 26;
        if (Trip.on()) {
            cards.add(new int[]{cx, y0 + 26, cw, 20});
            live(() -> Trip.on() ? "Walking to " + Trip.goal.name() + ", " + (int) Trip.distance(minecraft.player) + " blocks left" : "", cx + 7, y0 + 32, 0xFFFFD080);
            action("Stop", cx + cw - 52, y0 + 27, 50, false, null, () -> { Trip.cancel(true); rebuildWidgets(); });
            from = 50;
        }
        List<Cmds.Known> cmds = Cmds.here();
        if (!cmds.isEmpty()) { int x = cx, y = y0 + from; for (Cmds.Known k : cmds) { int bw = font.width(k.label()) + 14; if (x + bw > cx + cw) { x = cx; y += 20; if (y > y0 + from + 21) break; } action(k.label(), x, y, bw, false, "/" + k.name() + "\n" + k.tip(), () -> { if (k.plain() && Cmds.plain(k.name())) { minecraft.setScreen(null); Cmds.run(minecraft.player, k.name()); } else minecraft.setScreen(new net.minecraft.client.gui.screens.ChatScreen("/" + k.name() + " ")); }); x += bw + 3; } from = y - y0 + 22; }
        if (all.isEmpty()) { label(Waypoints.problem.isEmpty() ? "No waypoints yet. Make one in JourneyMap." : Waypoints.problem, cx, y0 + from + 8, TEXT); return; }
        int rows = rows(from);
        pager(all.size(), rows);
        for (int i = 0; i < rows && page * rows + i < all.size(); i++) {
            var p = all.get(page * rows + i);
            int y = y0 + from + i * 20;
            cards.add(new int[]{cx, y, cw, 18});
            label(font.plainSubstrByWidth(p.name(), 150), cx + 7, y + 5, p.here() ? TEXT : DIM);
            label(p.here() ? p.distance() + " blocks" : "other dimension", cx + 165, y + 5, DIM);
            action("Go", cx + cw - 52, y, 52, false, null, () -> { minecraft.setScreen(null); if (Shift.on) Shift.stop("Stopped working."); Trip.start(p); }).active = p.here();
        }
    }

    private void safety() {
        int hp = minecraft.player == null ? 40 : Math.max(20, (int) minecraft.player.getMaxHealth());
        toggle(0, 0, "Escape home", "In danger: marks the spot in JourneyMap, teleports home, heals, and goes back.", Fighter.ESCAPE);
        number(1, 0, "Escape at health", "Goes home at this health, or at 40% if that's more. It leaves sooner when it's losing fast. 20 is ten hearts.", Fighter.FLEE_HEALTH, 1, 1, hp);
        toggle(0, 1, "Auto-eat", "Eats safe food when you're hungry or hurt.", Fighter.EAT);
        toggle(1, 1, "Auto-totem", "Puts a Totem of Undying in your off hand. While working it stays there.", Fighter.TOTEM);
        toggle(0, 4, "Hit everything in reach", "Every swing also hits the other hostile mobs around you. The main target gets the full damage.", Fighter.AURA);
        toggle(1, 4, "Wall in while digging", "With two or more mobs or an archer close by, closes the gaps around you with cobblestone or dirt from your hotbar, then keeps digging.", Fighter.WALL);
        add(new Flat(col(0), y0 + 26 + 5 * 21, half(), 18, 2, () -> "Spawners\t" + switch (Fighter.SPAWNERS.get()) { case AVOID -> "Avoid"; case BREAK -> "Break"; case IGNORE -> "Ignore"; case TAKE -> "Take along"; }, () -> false, d -> Fighter.put(Fighter.SPAWNERS, Guard.Spawners.values()[Math.floorMod(Fighter.SPAWNERS.get().ordinal() + d, 3)])), "Avoid: marks it on the map and works somewhere else. Break: mines spawners it finds, so turn that off if you want to keep them for farms. Take along: brings them home with a Silk Touch pickaxe, when it has armor, food and health for it.");
        toggle(1, 5, "Fight archers", "Shoots back when you carry a bow and arrows. Without one it runs archers down, or puts blocks in between when it can't reach them.", Fighter.RANGED);
        number(0, 2, "Avoid mobs with health", "While working alone, goes home when a hostile mob this strong comes close.", Fighter.BOSS_HEALTH, 50, 0, 1000);
        toggle(1, 2, "Avoid Chaos Islands", "Stops Baritone within 400 blocks of a Chaos Island.", Fighter.DANGER);
        number(0, 3, "Stop mining at health", "Only used when Escape home is off or home isn't set.", Fighter.STOP_HEALTH, 1, 0, hp);
        toggle(1, 3, "Log out if dying", "On trips only: leaves the server instead of dying. Off unless you want it.", Fighter.LOGOUT);
        label("Not an admin? Go home with", cx, y0 + 160, DIM); field(cx + 150, y0 + 155, (cw - 150) / 2 - 2, "home", Fighter.HOME_CMD.get(), s -> Fighter.put(Fighter.HOME_CMD, s)); field(cx + 152 + (cw - 150) / 2, y0 + 155, (cw - 150) / 2 - 2, "home vanta", Fighter.BACK_CMD.get(), s -> Fighter.put(Fighter.BACK_CMD, s));
        label("and back with the second. Admins teleport directly.", cx, y0 + 178, DIM);
    }

    static List<String> kindIds() { return kinds().stream().map(Kind::id).toList(); }
    private static List<Kind> kinds() {
        if (kinds == null) {
            List<Kind> all = new ArrayList<>();
            for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE)
                if (Gear.safely(() -> !t.getDescription().getString().isEmpty()) && net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(t) && t != EntityType.PLAYER && t != EntityType.ARMOR_STAND)
                    all.add(new Kind(Fighter.id(t), t.getDescription().getString(), t.getCategory() == net.minecraft.world.entity.MobCategory.MONSTER));
            all.sort(Comparator.comparing((Kind k) -> k.name.toLowerCase(Locale.ROOT)));
            kinds = all;
        }
        return kinds;
    }
    private static final String[] SORTS = {"All mobs", "Hostile", "Near me", "Animals", "Changed by me"}; private static int mobSort = 1;
    private void mobs() {
        String q = searchBox(cw - 104, "Search a mob or mod");
        add(new Flat(cx + cw - 100, y0 + 26, 100, 18, 1, () -> SORTS[mobSort], () -> mobSort != 0, d -> { mobSort = Math.floorMod(mobSort + d, SORTS.length); page = 0; rebuildWidgets(); }), "Which mobs to list. Click for the next, right-click to go back.");
        Set<String> close = new HashSet<>(); if (mobSort == 2 && minecraft.player != null) for (var e : minecraft.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, minecraft.player.getBoundingBox().inflate(64))) close.add(Fighter.id(e.getType()));
        java.util.function.Predicate<Kind> set = k -> picking ? Hunt.chosen(k.id) : Fighter.rule(k.id) != 0;
        java.util.function.Predicate<Kind> fits = k -> switch (mobSort) { case 1 -> k.hostile; case 2 -> close.contains(k.id); case 3 -> !k.hostile; case 4 -> set.test(k); default -> true; };
        List<Kind> hits = kinds().stream().filter(k -> (k.name.toLowerCase(Locale.ROOT).contains(q) || k.id.contains(q)) && (!q.isEmpty() || fits.test(k))).sorted(Comparator.comparing((Kind k) -> !set.test(k))).toList();
        if (hits.isEmpty()) label(mobSort == 2 ? "No mobs near you right now." : "Nothing matches here.", cx, y0 + 56, TEXT);
        int rows = rows(50);
        pager(hits.size(), rows);
        for (int i = 0; i < rows && page * rows + i < hits.size(); i++) {
            Kind k = hits.get(page * rows + i);
            if (picking) { add(new Flat(cx, y0 + 50 + i * 20, cw, 18, 2, () -> k.name + "  (" + k.id.split(":")[0] + ")", () -> Hunt.chosen(k.id), d -> Hunt.toggle(k.id)), "Farm this mob"); continue; }
            add(new Flat(cx, y0 + 50 + i * 20, cw, 18, 2, () -> k.name + "  (" + k.id.split(":")[0] + ")\t" + switch (Fighter.rule(k.id)) { case 1 -> "Always attack"; case 2 -> "Never attack"; default -> "Automatic"; }, () -> false,
                d -> Fighter.rule(k.id, Math.floorMod(Fighter.rule(k.id) + d, 3))), "Automatic: attacks hostile mobs and anything that hurts you.");
        }
    }

    private static boolean hinting;
    /** The ores worth getting in this pack. */
    private void hints() {
        List<String> l = Learn.suggest(digs()); String d = Places.here();
        label("What you always go for, and what this pack uses most.", cx, y0 + 30, DIM);
        int rows = rows(46); pager(l.size(), rows * 2);
        for (int i = 0; i < rows * 2 && page * rows * 2 + i < l.size(); i++) {
            String g = l.get(page * rows * 2 + i); List<Block> b = digs().stream().filter(x -> Places.ore(x) && Mix.group(x).equals(g)).toList(); if (b.isEmpty()) continue; int x = col(i % 2), y = y0 + 46 + i / 2 * 20;
            boolean here = d == null || b.stream().anyMatch(k -> Places.of(k).contains(d)); icons.add(new Icon(new ItemStack(b.get(0)), x + 3, y + 1));
            add(new Flat(x, y, half(), 18, 2, () -> "     " + metalName(g), () -> b.stream().allMatch(MenuScreen::picked), z -> choose(b, !b.stream().allMatch(MenuScreen::picked))), metalName(g) + "\n" + Learn.why(g) + (here ? "\nFound in this dimension" : "\nNot known in this dimension"));
        }
        List<Block> here = new ArrayList<>(); for (String g : l) for (Block b : digs()) if (Places.ore(b) && Mix.group(b).equals(g) && (d == null || Places.of(b).contains(d))) here.add(b);
        action("Take all found here", cx + cw - 110, y0 + h - 23, 110, true, "Adds every suggestion that's found in this dimension.", () -> { choose(here, true); rebuildWidgets(); }).active = !here.isEmpty();
    }

    static String part = "Fight";
    /** Fighting players, seeing more, moving better. Comes from its own part of the mod. */
    private void pvp() {
        String no = Parts.gate.get(); if (no != null) { int y = y0 + 34; for (var l : font.split(Component.literal(no), cw - 8)) { StringBuilder b = new StringBuilder(); l.accept((i, st, c) -> { b.appendCodePoint(c); return true; }); label(b.toString(), cx, y, TEXT); y += 11; } if (minecraft.player != null) action("This is my server", cx, y + 6, 110, true, "Only works while you're an operator here.", () -> { said = Parts.mark.get(); rebuildWidgets(); }); live(() -> said, cx, y + 32, 0xFFFFD080); return; }
        String[] g = {"Fight", "Sight", "Move", "Friends"}; for (int i = 0; i < 4; i++) { int n = i, bw = (cw - 6) / 4; add(new Flat(cx + i * (bw + 2), y0 + 26, bw, 18, 1, () -> g[n], () -> part.equals(g[n]), d -> { part = g[n]; page = 0; rebuildWidgets(); }), null); }
        int k = 0; if (!part.equals("Friends")) { for (Parts.Opt o : Parts.opts) if (o.group().equals(part)) { add(new Flat(col(k % 2), y0 + 50 + k / 2 * 21, half(), 18, 2, () -> o.name() + (o.value() == null ? "" : "\t" + o.value().get()), o.on(), d -> o.press().accept(d)), o.tip()); k++; } return; }
        label("Friends are never attacked. Your team and your other account always count.", cx, y0 + 50, DIM); List<String> l = new ArrayList<>(Parts.friends.get()); int own = l.size(); if (minecraft.getConnection() != null) for (var q : minecraft.getConnection().getOnlinePlayers()) { String n = q.getProfile().getName(); if (!n.equals(minecraft.player.getGameProfile().getName()) && l.stream().noneMatch(n::equalsIgnoreCase)) l.add(n); }
        for (String n : l.subList(0, Math.min(14, l.size()))) { boolean is = k < own; add(new Flat(col(k % 2), y0 + 64 + k / 2 * 21, half(), 18, 2, () -> n + "\t" + (is ? "Friend" : "Not a friend"), () -> is, d -> { Parts.friend.accept(n); rebuildWidgets(); }), null); k++; } if (l.isEmpty()) label("Nobody else is here right now. You can also type /vanta friend Name.", cx, y0 + 68, TEXT);
    }
    /** Settings, one button per page. */
    private Consumer<GuiGraphics> bars;
    /** A bar that fills up, with a little light on its end */
    private void bar(GuiGraphics g, int x, int y, int w, int h, float v, int color) { x += Math.round(slide(y)); round(g, x, y, w, h, 0xFF0E0C15, 0xFF15131E); int n = (int) ((w - 2) * Mth.clamp(v, 0, 1) * ease((System.nanoTime() - turned) / 1e9f / 0.9f)); if (n < 1) return; g.fillGradient(x + 1, y + 1, x + 1 + n, y + h - 1, mix(color, 0xFFFFFFFF, 0.25f), color); g.fill(x + n, y + 1, x + 1 + n, y + h - 1, 0xC0FFFFFF); }
    private Flat tile(int x, int y, int w, int h, Item icon, String name, String sub, String tip, BooleanSupplier lit, Runnable r) { Flat f = new Flat(x, y, w, h, 6, () -> name, lit, d -> r.run()); f.icon = new ItemStack(icon); f.sub = sub; return add(f, tip); }
    private void then(String r, boolean ok) { if (ok) { Fighter.say(r); said = ""; onClose(); } else { said = r; rebuildWidgets(); } }

    // ---------------------------------------------------------------- the first page

    private void start() {
        var p = minecraft.player; if (p == null) { work(); return; } String q = searchBox(cw, "Find anything: torch, backpack, heal, chest..."); if (!q.isEmpty()) { results(q); return; }
        boolean busy = Shift.on || Shift.busy() || Trip.on() || Trip.protect || Pal.on() || Handy.fetching() || BaritoneLink.working(); cards.add(new int[]{cx, y0 + 48, cw, 30}); live(() -> Shift.on || Shift.busy() ? Character.toUpperCase(Shift.describe().charAt(0)) + Shift.describe().substring(1) : Fighter.doing.isEmpty() || !busy ? "Ready. What should I do?" : Character.toUpperCase(Fighter.doing.charAt(0)) + Fighter.doing.substring(1), cx + 8, y0 + 53, busy ? 0xFFFFD080 : 0xFFFFFFFF);
        live(() -> !said.isEmpty() ? said : busy ? Eta.line().isEmpty() ? "Working on it." : Eta.line() : "Or type in chat: vanta get me 20 pistons", cx + 8, y0 + 65, said.isEmpty() ? DIM : 0xFFFFD080);
        if (busy) { action("Stop", cx + cw - 46, y0 + 54, 40, true, "Stops everything.", () -> { Fighter.halt(); rebuildWidgets(); }); if (Shift.on) add(new Flat(cx + cw - 100, y0 + 54, 50, 18, 1, () -> Fighter.held ? "Continue" : "Pause", () -> Fighter.held, d -> Fighter.hold()), "Key: Right Alt."); }
        int th = Mth.clamp((h - 82 - 8) / 5 - 3, 18, 28), tw = (cw - 6) / 3, y = y0 + 82; int[] n = {0}; BiConsumer<Flat, Integer> none = null;
        Object[][] t = {{Items.IRON_PICKAXE, "Mine", "the blocks you picked", "Mines what's on your list and takes it home.", (Runnable) () -> launch(false)}, {Items.ENDER_CHEST, "Loot", "chests around here", "Walks from loot chest to loot chest.", (Runnable) () -> launch(true)}, {Items.ROTTEN_FLESH, "Farm", "mobs, crops, animals", "Mobs for their drops, ripe crops, or animals in a pen.", (Runnable) () -> go(at("Farm", 0))},
            {Items.CRAFTING_TABLE, "Make", "anything you need", "Crafts it, and gets what's missing.", (Runnable) () -> go(at("Craft", 0))}, {Items.OAK_DOOR, "Build a house", "98 to choose from", "Pick one with a picture. It gets the blocks and builds it.", (Runnable) () -> go(at("Build", HOUSES))}, {Items.STONE_BRICKS, "Megabase", "rooms on a grid", "A base with roads that grows by itself.", (Runnable) () -> go(at("Build", MEGA))},
            {Items.TORCH, "Light up", "no more mobs at home", "Puts torches wherever it's dark enough for mobs, out to 32 blocks from here.", (Runnable) () -> { String r = Lights.start(p, 32); then(r, Lights.waiting()); }}, {Items.HOPPER, "Sort chests", "everything in its place", "Puts everything where the labels and signs say.", (Runnable) () -> { Shift.startSort(); if (Shift.on) onClose(); else rebuildWidgets(); }}, {Items.BUNDLE, "Loadouts", "your gear in one click", "Save what you carry, and get the whole set back later.", (Runnable) () -> go(at("Loadouts", 0))},
            {Items.RED_BED, "Go home", "and unload", "Takes you home and puts your loot away.", (Runnable) () -> { onClose(); Shift.comeHome(); }}, {Items.SHIELD, "Protect me", "while I'm away", "Stays here, fights what attacks, eats, and gets you out when it's bad. Ends when you move.", (Runnable) () -> { onClose(); Trip.protect(p); }}, {Items.LEAD, "Follow me", Team.mates.isEmpty() ? "needs your 2nd account" : Team.mates.get(0).name(), "Your other account comes along, fights and carries.", (Runnable) () -> then(Talk.hear(p, "follow me"), !Team.mates.isEmpty())},
            {Items.EXPERIENCE_BOTTLE, "Quest rewards", "collect them all", "Takes what your finished quests give, the best where there's a choice.", (Runnable) () -> { String r = Quests.start(p); then(r == null ? "Collecting your quest rewards." : r, r == null); }}, {Items.CLOCK, "Daily routine", "one after another", "Set it once, and it goes down the list.", (Runnable) () -> go(at("Routine", 0))}, {Items.RECOVERY_COMPASS, "Get my stuff", "after you died", "Goes back to where you died and picks up your things.", (Runnable) () -> { String r = Handy.fetch(p); then(r, Handy.fetching()); }}};
        for (int i = 0; i < t.length; i++) { Object[] o = t[i]; String name = (String) o[1]; tile(cx + i % 3 * (tw + 3), y + i / 3 * (th + 3), tw, th, (Item) o[0], name, (String) o[2], (String) o[3], () -> name.equals("Protect me") && Trip.protect || name.equals("Mine") && Shift.kind().equals("mine") || name.equals("Loot") && Shift.kind().equals("loot"), (Runnable) o[4]); }
    }
    private static Nav at(String tab, int mode) { for (Group g : GROUPS) for (Nav n : g.pages) if (n.tab.equals(tab) && n.mode == mode) return n; return new Nav(tab, tab, mode); }

    // ---------------------------------------------------------------- finding any button or setting

    private record Hit(Spot spot, String name, String tip, String where) {}
    private static List<Hit> hits; private static boolean scanning;
    /** Goes through every page once and remembers what's on it */
    private void scan() {
        Spot was = new Spot(tab, page, search, picking, mods, potting, boxing, hinting, farm, more()); String s0 = said; boolean m0 = mega, g0 = gallery, h0 = handy; scanning = true; Map<String, Hit> all = new LinkedHashMap<>();
        List<Nav> l = new ArrayList<>(); for (Group g : GROUPS) if (!g.name.equals("Start")) l.addAll(List.of(g.pages)); for (String[] m : MORE) l.add(new Nav(m[0], m[0])); l.add(new Nav("Small helpers", "Other", HELPERS));
        try { for (Nav n : l) for (int f = 0; f < (n.tab.equals("Farm") ? FARMS.length : 1); f++) try { set(n); farm = f; clearWidgets(); build(); String where = n.tab.equals("Farm") ? "Farm: " + FARMS[f] : n.name; Spot at = new Spot(tab, 0, "", picking, mods, potting, boxing, hinting, farm, more()); all.putIfAbsent(n.name + "|", new Hit(at, n.name, "Open this page.", group().name));
            for (var c : children()) if (c instanceof Flat b && b.tip != null && (b.style == 1 || b.style == 2) && b.active) { String t = b.label.get().split("\t")[0].trim(); if (t.length() > 2 && t.length() < 40 && !t.matches("Back|Open|Close|[<>x+-]|\\d.*")) all.putIfAbsent(t + "|" + where, new Hit(at, t, b.tip, where)); } } catch (RuntimeException | LinkageError e) { /* that page just isn't in the search */ } }
        finally { tab = was.tab; page = was.page; search = was.search; picking = was.picking; mods = was.mods; potting = was.potting; boxing = was.boxing; hinting = was.hinting; farm = was.farm; mega = m0; gallery = g0; handy = h0; said = s0; scanning = false; hits = List.copyOf(all.values()); }
    }
    private void results(String q) {
        if (hits == null) { String keep = search; scan(); search = keep; clearWidgets(); icons.clear(); hovers.clear(); build(); return; } List<String> w = List.of(q.split("\\s+"));
        ToIntFunction<Hit> v = x -> { String a = x.name.toLowerCase(Locale.ROOT), b = (x.tip + " " + x.where).toLowerCase(Locale.ROOT); int n = 0; for (String s : w) n += a.startsWith(s) ? 12 : a.contains(" " + s) ? 9 : a.contains(s) ? 6 : b.contains(s) ? 2 : -100; return n; };
        List<Hit> l = hits.stream().filter(x -> v.applyAsInt(x) > 0).sorted(Comparator.comparingInt((Hit x) -> -v.applyAsInt(x))).toList(); int rows = Math.max(1, (h - 48 - 28) / 26); pager(l.size(), rows); if (l.isEmpty()) { label("Nothing with \"" + q + "\". Try another word.", cx, y0 + 54, DIM); return; }
        for (int i = 0; i < rows && page * rows + i < l.size(); i++) { Hit x = l.get(page * rows + i); Flat f = tile(cx, y0 + 48 + i * 26, cw, 24, icon(x), x.name, x.where + "  -  " + x.tip.split("\n")[0], x.tip, () -> false, () -> { Spot s = x.spot; inner(); tab = s.tab; page = 0; search = ""; picking = s.picking; mods = s.mods; potting = s.potting; boxing = s.boxing; hinting = s.hinting; farm = s.farm; more(s.more); mark = x.name; markAt = System.nanoTime(); rebuildWidgets(); }); }
    }
    private static Item icon(Hit x) { int t = tab; try { tab = x.spot.tab; return group().icon; } finally { tab = t; } }

    // ---------------------------------------------------------------- loadouts and the overview

    private static String naming2 = "";
    private void loadouts() {
        var p = minecraft.player; if (p == null) { label("Join a world first.", cx, y0 + 34, TEXT); return; } box = field(cx, y0 + 26, cw - 104, "Name: mining, boss fight...", naming2, x -> naming2 = x);
        action("Save what I carry", cx + cw - 100, y0 + 26, 100, true, "Everything in your bag and hotbar right now, and where it is. The same name again replaces the old one.", () -> { said = Sets.save(p, naming2); if (said.startsWith("Saved") || said.startsWith("Changed")) naming2 = ""; rebuildWidgets(); });
        List<Sets.Set_> l = Sets.list(); live(() -> !said.isEmpty() ? said : l.isEmpty() ? "Nothing saved yet. Get dressed for a job, give it a name, and press Save." : "Click one and I get it from your chests. In chat: vanta get my mining set.", cx, y0 + 50, said.isEmpty() ? DIM : 0xFFFFD080); int rows = Math.max(1, (h - 62 - 28) / 30); pager(l.size(), rows);
        for (int i = 0; i < rows && page * rows + i < l.size(); i++) { Sets.Set_ s = l.get(page * rows + i); int y = y0 + 62 + i * 30, lack = Sets.lacks(p, s).size(); tile(cx, y, cw - 24, 27, s.icon(), s.name(), s.all().size() + " stacks, " + s.kinds() + " kinds" + (lack == 0 ? ", all on you" : ", " + lack + " to get"), "Gets what's missing and puts your hotbar in the same order.", () -> lack == 0, () -> { String r = Sets.get(p, s); then(r, Sets.busy()); });
            for (int k = 0; k < Math.min(5, s.all().size()); k++) { icons.add(new Icon(new ItemStack(s.all().get(k).item()), cx + cw - 32 - (k + 1) * 17, y + 6)); } careful("x", cx + cw - 20, y + 4, 20, "Forgets this loadout.", () -> Sets.remove(s.name())); }
    }
    private void overview() {
        var p = minecraft.player; if (p == null) { label("Join a world first.", cx, y0 + 34, TEXT); return; } Ledger.View v = Ledger.view(); int f = Mega.full(); cards.add(new int[]{cx, y0 + 26, cw, 34});
        label(v.kinds() == 0 ? "I haven't looked into your chests yet. Press Sort chests, or send me home once." : String.format(Locale.US, "%,d items of %d kinds in %d chests", v.items(), v.kinds(), Home.chests().size()), cx + 8, y0 + 31, TEXT); label(f < 0 ? "How full they are I know after my next visit." : f + "% full", cx + 8, y0 + 46, f < 0 ? DIM : f >= 85 ? BAD : f >= 70 ? 0xFFFFD080 : GOOD); if (f >= 0) bars = g -> bar(g, cx + 62, y0 + 46, cw - 72, 8, f / 100f, f >= 85 ? 0xFFFF6A7C : f >= 70 ? 0xFFFFB84A : 0xFF58D68D);
        if (v.kinds() == 0) { action("Sort chests", cx, y0 + 66, 90, true, null, () -> { Shift.startSort(); if (Shift.on) onClose(); else rebuildWidgets(); }); return; }
        int y = y0 + 66, rows = Mth.clamp((h - 66 - 14 - 22) / 19, 1, 7), third = (cw - 6) / 3; String[] head = {"Running low", "Piling up", "Takes the most room"}; for (int c = 0; c < 3; c++) label(head[c], cx + c * (third + 3) + 2, y, c == 0 ? 0xFFFF9AA6 : c == 1 ? GOOD : 0xFFB58CFF);
        for (int i = 0; i < rows; i++) { int yy = y + 12 + i * 19; if (i < v.down().size()) { Ledger.Move m = v.down().get(i); row(cx, yy, third, m.item(), m.now() == 0 ? "gone" : m.now() + ", " + Ledger.span(Math.min(9999, m.left())), Craft.name(m.item()) + ": " + m.now() + " left, " + m.change() + " in " + Ledger.span(v.hours()) + ". At this pace it's gone in " + Ledger.span(Math.min(9999, m.left())) + ".\nClick to keep it in stock.", () -> { Stock.set(BuiltInRegistries.ITEM.getKey(m.item()).toString(), 64); go(at("Stock", 0)); }); }
            if (i < v.up().size()) { Ledger.Move m = v.up().get(i); row(cx + third + 3, yy, third, m.item(), "+" + m.change(), Craft.name(m.item()) + ": " + m.now() + " now, " + m.change() + " more than " + Ledger.span(v.hours()) + " ago.\nClick to see where it is.", () -> { String r = Where.show(m.item()); then(r, true); }); }
            if (i < v.big().size()) { var e = v.big().get(i); row(cx + 2 * (third + 3), yy, third, e.getKey(), e.getValue() + " st.", Craft.name(e.getKey()) + " fills " + e.getValue() + " stacks.\nClick to clean out what you don't need.", () -> go(at("Clean", 0))); } }
        if (v.hours() == 0) label("I just started keeping track. What goes up and down shows after 15 minutes.", cx, y0 + h - 18, DIM); else label("Compared with " + Ledger.span(v.hours()) + " ago. Hover for more, click to do something about it.", cx, y0 + h - 18, DIM);
    }
    private void row(int x, int y, int w, Item i, String right, String tip, Runnable r) { icons.add(new Icon(new ItemStack(i), x + 2, y + 1)); int room = w - 30 - font.width(right); String n = Craft.name(i); add(new Flat(x, y, w, 18, 2, () -> "    " + font.plainSubstrByWidth(n, Math.max(20, room)) + "\t" + right, () -> true, d -> r.run()), tip); }

    private void hub() {
        label("Everything works out of the box. Can't find something? Search for it on the Start page.", cx, y0 + 28, DIM); Item[] pic = {Items.TOTEM_OF_UNDYING, Items.BARRIER, Items.BUNDLE, Items.CHEST_MINECART, Items.ZOMBIE_HEAD, Items.FILLED_MAP, Items.COMPARATOR, Items.ELYTRA, Items.ENCHANTED_BOOK}; int tw = (cw - 6) / 3;
        for (int i = 0; i < MORE.length; i++) { String[] m = MORE[i]; tile(cx + i % 3 * (tw + 3), y0 + 42 + i / 3 * 31, tw, 28, pic[i], m[0], m[1], null, () -> false, () -> { show(m[0].toLowerCase(Locale.ROOT)); rebuildWidgets(); }); }
        int y = y0 + 140;
        add(new Flat(col(0), y, half(), 18, 2, () -> "Takes care of itself", Fighter.SELF::get, d -> Fighter.put(Fighter.SELF, !Fighter.SELF.get())), "Out of tools or food, it makes or gets its own instead of stopping: from the chests, or from nothing if it has to.");
        add(new Flat(col(1), y, half(), 18, 2, () -> "Start when I'm away\t" + (Fighter.AWAY.get() == 0 ? "Never" : Fighter.AWAY.get() + " min"), () -> true, d -> { int[] v = {0, 3, 5, 10, 15, 30, 60}; int k = 0; for (int i = 0; i < v.length; i++) if (v[i] <= Fighter.AWAY.get()) k = i; Fighter.put(Fighter.AWAY, v[Math.floorMod(k + d, v.length)]); }), "Starts working by itself when nobody touches the mouse or keyboard for this long. It counts down 15 seconds first, and stops when you're back.");
        add(new Flat(col(0), y + 21, half(), 18, 2, () -> "Even ores", Fighter.EVEN::get, d -> Fighter.put(Fighter.EVEN, !Fighter.EVEN.get())), "With several ores on your list, it leaves one alone while it's far ahead of the others and there's something rarer around. What it passes on the way it still takes.");
        add(new Flat(col(1), y + 21, half(), 18, 2, () -> "Sleep at night", Fighter.SLEEP::get, d -> Fighter.put(Fighter.SLEEP, !Fighter.SLEEP.get())), "Sleeps in a bed near home when it's there at night.");
        add(new Flat(col(0), y + 42, half(), 18, 2, () -> "Random teleport", Fighter.RTP::get, d -> Fighter.put(Fighter.RTP, !Fighter.RTP.get())), "When nothing is left to mine around, uses the server's /rtp to find fresh land, if it has one.");
        add(new Flat(col(1), y + 42, half(), 18, 2, () -> "Status in the corner", Fighter.HUD::get, d -> Fighter.put(Fighter.HUD, !Fighter.HUD.get())), "The panel with the logo. Its color shows what's going on: orange on fire, red when hurt, green when poisoned, blue when it found something rare.");
    }

    // ---------------------------------------------------------------- crafter

    private static Item making; private static int amount = 1; private static Craft.Plan plan; private static long planned;
    private void craft() {
        var p = minecraft.player;
        if (p == null) { label("Join a world to craft.", cx, y0 + 34, TEXT); return; }
        if (!Craft.ready()) { label("Reading this pack's recipes...", cx, y0 + 34, TEXT); if (System.currentTimeMillis() - planned > 1000) planned = System.currentTimeMillis(); return; }
        add(new Flat(cx + cw - 138, y0 + 5, 138, 18, 1, () -> "When done: " + switch (Fighter.MADE.get()) { case BAG -> "in my bag"; case WEAR -> "wear it"; case CHEST -> "into a chest"; }, () -> false, d -> Fighter.put(Fighter.MADE, Fighter.Made.values()[Math.floorMod(Fighter.MADE.get().ordinal() + d, 3)])), "Where things go that you order here or in chat. Wear it: armor and backpacks go straight on when that place is empty, the rest stays in your bag.");
        if (making != null) { recipe(p); return; }
        String q = searchBox(cw - 142, "What should I make? pipe"); action("Goal", cx + cw - 138, y0 + 26, 44, !Goal.wants().isEmpty(), "Something big, like an ATM Star or full diamond gear. I work out everything it takes and do what I can by myself.", () -> { show("goal"); rebuildWidgets(); }); action("Keep in stock", cx + cw - 90, y0 + 26, 90, false, "A list of things that should always be at home. When one runs low I get more.", () -> { show("stock"); rebuildWidgets(); });
        live(() -> Craft.active() ? "Now: " + Shift.describe() + "  " + Craft.line(p) : !said.isEmpty() ? said : Craft.result.isEmpty() ? "I know " + Craft.recipes + " recipes. What's missing I go and get." : Craft.result, cx, y0 + 50, Craft.active() ? 0xFFFFD080 : DIM);
        int from = 62;
        if (!Craft.orders.isEmpty()) {
            int k = 0; for (Craft.Order o : List.copyOf(Craft.orders)) { if (k > 2) break; int y = y0 + from + k * 20; k++; icons.add(new Icon(new ItemStack(o.item), cx + 3, y + 1)); cards.add(new int[]{cx, y, cw - 24, 18}); live(() -> "     " + o.made + " of " + o.n + "  " + Craft.name(o.item) + (o.quiet ? "  (" + o.why + ")" : ""), cx + 7, y + 5, TEXT);
                action("x", cx + cw - 20, y, 20, false, "Cancel this order.", () -> { Craft.orders.remove(o); Craft.quit(); if (Craft.orders.isEmpty() && Shift.craft) Shift.stop("Order cancelled."); rebuildWidgets(); }); }
            from += k * 20 + 4;
        }
        // "@create redstone" is that mod only, the way JEI does it
        String at = "", w = q; if (q.startsWith("@")) { String[] z = q.substring(1).split(" ", 2); at = z[0]; w = z.length > 1 ? z[1].trim() : ""; } String by = at, word = w; boolean all = !word.isEmpty() || !by.isEmpty() || !onlyMod.isEmpty() || ready;
        List<Item> found = goods().stream().filter(i -> Craft.makes(i) && (!all ? Craft.recent.contains(i) : (word.isEmpty() || Names.has(i, word)) && (by.isEmpty() || mod(i).contains(by) || modName(mod(i)).toLowerCase(Locale.ROOT).replace(" ", "").contains(by))) && (!ready || Craft.now(p).contains(i))).toList();
        Map<String, Integer> mods = new TreeMap<>(Comparator.comparing((String x) -> !x.equals("minecraft")).thenComparing(x -> modName(x).toLowerCase(Locale.ROOT)).thenComparing(x -> x)); for (Item i : found) mods.merge(mod(i), 1, Integer::sum); if (!onlyMod.isEmpty() && !mods.containsKey(onlyMod) && !choosing) mods.put(onlyMod, 0);
        int third = cw / 2 - 2; add(new Flat(cx, y0 + from, third, 18, 2, () -> "Mod\t" + (onlyMod.isEmpty() ? "All " + mods.size() : modName(onlyMod)), () -> true, d -> { choosing = !choosing; page = 0; if (d < 0) { onlyMod = ""; choosing = false; } rebuildWidgets(); }), "Shows only the things of one mod. Right-click: all mods again. You can also type @create or @mekanism in front.");
        add(new Flat(col(1), y0 + from, third, 18, 2, () -> "Can make now", () -> ready, d -> { ready = !ready; page = 0; rebuildWidgets(); }), "Only what your chests and your bag have everything for."); from += 22;
        if (ready && !Craft.nowReady()) { label("Looking at what you have...", cx, y0 + from + 6, DIM); waitFor = true; return; }
        if (choosing) { List<String> ms = new ArrayList<>(mods.keySet()); ms.add(0, ""); int rows = rows(from); pager(ms.size(), rows * 2); for (int i = 0; i < rows * 2 && page * rows * 2 + i < ms.size(); i++) { String m = ms.get(page * rows * 2 + i); add(new Flat(col(i % 2), y0 + from + i / 2 * 20, half(), 18, 2, () -> m.isEmpty() ? "All mods\t" + found.size() : modName(m) + "\t" + mods.get(m), () -> onlyMod.equals(m), d -> { onlyMod = m; choosing = false; page = 0; rebuildWidgets(); }), m.isEmpty() ? "Everything that fits." : m); } return; }
        List<Item> hits = found.stream().filter(i -> onlyMod.isEmpty() || mod(i).equals(onlyMod))
            .sorted(Comparator.comparingInt((Item i) -> { String n = Names.of(i).toLowerCase(Locale.ROOT); return word.isEmpty() ? 1 : n.equals(word) ? 0 : 1; }).thenComparing(i -> !mod(i).equals("minecraft")).thenComparing(i -> modName(mod(i)).toLowerCase(Locale.ROOT)).thenComparing(i -> !Names.of(i).toLowerCase(Locale.ROOT).startsWith(word)).thenComparingInt(i -> Names.of(i).length()).thenComparing(Names::of)).toList();
        if (hits.isEmpty()) { label(q.isEmpty() ? "Type what you want." : "Nothing here can be made with a crafting table or furnace.", cx, y0 + from + 6, DIM); return; }
        int rows = rows(from); pager(hits.size(), rows * 2);
        for (int i = 0; i < rows * 2 && page * rows * 2 + i < hits.size(); i++) { Item it = hits.get(page * rows * 2 + i); int x = col(i % 2), y = y0 + from + i / 2 * 20; icons.add(new Icon(new ItemStack(it), x + 2, y + 1)); boolean tell = onlyMod.isEmpty() && !mod(it).equals("minecraft"); if (tell) { String m = font.plainSubstrByWidth(modName(mod(it)), (int) (half() * 0.34)); tags.add(new Tag(m, x + half() - 4, y + 5)); } add(new Flat(x, y, tell ? half() - 6 - (int) (font.width(font.plainSubstrByWidth(modName(mod(it)), (int) (half() * 0.34))) * 0.75f) : half(), 18, 3, () -> Craft.name(it), () -> false, d -> { making = it; amount = 1; plan = null; rebuildWidgets(); }), Craft.name(it) + "\n" + modName(BuiltInRegistries.ITEM.getKey(it).getNamespace())); }
    }
    private static String onlyMod = ""; private static boolean ready, choosing; private boolean waitFor; private record Tag(String text, int right, int y) {} private final List<Tag> tags = new ArrayList<>();
    private static String mod(Item i) { return BuiltInRegistries.ITEM.getKey(i).getNamespace(); }
    private static boolean mine;
    /** One big wish and everything it takes */
    private void goal() {
        var p = minecraft.player; if (p == null) { label("Join a world first.", cx, y0 + 34, TEXT); return; }
        boolean going = Shift.on && Shift.pots == 6, none = Goal.wants().isEmpty(); Goal.read(p); Goal.refresh(p); String q = search.toLowerCase(Locale.ROOT).trim();
        action(going ? "Stop" : "Start", col(0), y0 + 26, half(), !going, "I stay on it: mine, hunt, smelt and craft everything I can, and wait at home when I need something from you.", () -> { if (going) { Shift.stop("Stopped."); rebuildWidgets(); return; } said = ""; Goal.start(); if (Shift.on) onClose(); else rebuildWidgets(); }).active = !none;
        add(new Flat(col(1), y0 + 26, half(), 18, 2, () -> "Also between trips", Goal::between, d -> Goal.between(!Goal.between())), "Also does one step for the goal at every visit home during its other work.");
        box = field(cx, y0 + 47, cw, "Set a goal: atm star, full diamond gear", search, this::typing); if (!search.isEmpty()) setInitialFocus(box);
        if (!q.isEmpty()) {
            List<Goal.Want> set = Goal.gear(q); int rows = rows(83), more = set.isEmpty() ? 0 : 1; live(() -> "Click one to add it to the goal.", cx, y0 + 70, DIM);
            List<Item> hits = goods().stream().filter(i -> Craft.name(i).toLowerCase(Locale.ROOT).contains(q) || BuiltInRegistries.ITEM.getKey(i).toString().contains(q)).sorted(Comparator.comparingInt((Item i) -> { String x = Craft.name(i).toLowerCase(Locale.ROOT); return x.equals(q) ? 0 : x.startsWith(q) ? 1 : 2; }).thenComparingInt(i -> Craft.name(i).length())).toList(); pager(hits.size() + more, rows);
            for (int n = 0; n < rows && page * rows + n < hits.size() + more; n++) { int k = page * rows + n - more, y = y0 + 83 + n * 20; if (k < 0) { icons.add(new Icon(new ItemStack(set.get(0).item()), cx + 3, y + 1)); add(new Flat(cx, y, cw, 18, 2, () -> "     All " + set.size() + " pieces\tAdd", () -> false, d -> { for (Goal.Want w : set) Goal.change(w.item(), 1); search = ""; page = 0; rebuildWidgets(); }), Goal.names(set)); continue; }
                Item i = hits.get(k); icons.add(new Icon(new ItemStack(i), cx + 3, y + 1)); add(new Flat(cx, y, cw, 18, 2, () -> "     " + Craft.name(i) + "\tAdd", () -> false, d -> { Goal.change(i, 1); search = ""; page = 0; rebuildWidgets(); }), BuiltInRegistries.ITEM.getKey(i).toString()); }
            return;
        }
        Goal.Plan pl = Goal.plan; int yours = Goal.yours().size();
        live(() -> { Goal.refresh(p); Goal.Plan x = Goal.plan; return !said.isEmpty() ? said : none ? "No goal yet. Search for what you want above." : x == null ? Goal.ready() ? "Working out what it takes..." : "Looking through all recipes..." : x.percent + "% done" + (Shift.on && Shift.pots == 6 ? ", " + Shift.describe() : ""); }, cx, y0 + 70, said.isEmpty() ? DIM : 0xFFFFD080); if (none) return;
        addRenderableOnly((g, mx, my, t) -> { Goal.Plan x = Goal.plan; g.fill(cx, y0 + 81, cx + cw, y0 + 85, CARD); if (x != null) g.fill(cx, y0 + 81, cx + cw * x.percent / 100, y0 + 85, ACCENT); if (x != pl && (x == null) != (pl == null)) minecraft.tell(() -> { if (minecraft.screen == this) rebuildWidgets(); }); });
        add(new Flat(col(0), y0 + 89, half(), 18, 1, () -> "Everything", () -> !mine, d -> { mine = false; page = 0; rebuildWidgets(); }), "All that's still to do, in order."); add(new Flat(col(1), y0 + 89, half(), 18, 1, () -> "From you" + (yours > 0 ? " (" + yours + ")" : ""), () -> mine, d -> { mine = true; page = 0; rebuildWidgets(); }), "What I can't get by myself, mostly things made in machines. Put them in a chest at home and I go on.");
        careful("Forget", cx + cw - 50, y0 + h - 23, 50, "Drops the whole goal.", Goal::forgetIt);
        List<Object> list = new ArrayList<>(); if (!mine) list.addAll(Goal.wants()); if (pl != null) for (Goal.Kind k : Goal.Kind.values()) { if (mine && k != Goal.Kind.YOU && k != Goal.Kind.MACHINE) continue; var l = pl.todo(k); if (!l.isEmpty()) { list.add(k.title + " (" + l.size() + ")"); list.addAll(l); } } if (mine && list.isEmpty()) { label("Nothing right now.", cx, y0 + 116, DIM); return; }
        int rows = rows(111); pager(list.size(), rows);
        for (int n = 0; n < rows && page * rows + n < list.size(); n++) {
            Object o = list.get(page * rows + n); int y = y0 + 111 + n * 20; if (o instanceof String s) { label(s, cx + 2, y + 6, 0xFFB58CFF); continue; }
            if (o instanceof Goal.Want w) { icons.add(new Icon(new ItemStack(w.item()), cx + 3, y + 1)); add(new Flat(cx, y, cw - 116, 18, 2, () -> "     " + Craft.name(w.item()) + "\t" + Math.min(w.n(), Goal.have(p, w.item())) + " of", () -> true, d -> { }), "The goal: how many there are, and how many you want."); number(cx + cw - 114, y, 48, w.n(), 1, 100_000, k -> Goal.change(w.item(), k)); action("x", cx + cw - 20, y, 20, false, "Take it off", () -> { Goal.change(w.item(), 0); rebuildWidgets(); }); continue; }
            Goal.Line l = (Goal.Line) o; String bad = Goal.trouble(l.item); icons.add(new Icon(new ItemStack(l.item), cx + 3, y + 1)); add(new Flat(cx, y, cw, 18, 2, () -> "     " + Craft.name(l.item) + "\t" + l.have() + " of " + l.need + (bad.isEmpty() ? "" : " !"), () -> true, d -> { }), Goal.how(l) + (bad.isEmpty() ? "" : "\nDidn't work: " + bad));
        }
    }
    private void report() {
        Night.Tale t = Night.now; action("Start over", cx + cw - 70, y0 + 5, 70, false, "Forgets all this and counts from now on.", () -> { Night.clear(); rebuildWidgets(); });
        if (t.empty()) { label("Nothing yet. This fills up while I work.", cx, y0 + 34, TEXT); return; }
        cards.add(new int[]{cx, y0 + 26, cw, 30}); label("Worked " + Night.time(t.worked) + "   " + t.trips + " trips home   " + t.escapes + " escapes   " + (t.deaths == 0 ? "no deaths" : t.deaths + (t.deaths == 1 ? " death" : " deaths")), cx + 7, y0 + 32, TEXT); label(t.from == 0 ? "" : "Since " + java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(t.from), java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ROOT)), cx + 7, y0 + 44, DIM);
        int y = y0 + 62; for (int k = 0; k < 2; k++) { Map<Item, Integer> m = k == 0 ? t.got : t.made; if (m.isEmpty()) continue; label(k == 0 ? "Came in" : "Made", cx, y, DIM); int x = cx; y += 10; for (var e : Night.best(m, 12)) { String n = Fighter.short_(e.getValue()); if (x + 26 + font.width(n) > cx + cw) break; icons.add(new Icon(new ItemStack(e.getKey()), x, y)); label(n, x + 18, y + 5, TEXT); x += 26 + font.width(n); } y += 22; }
        List<String> l = new ArrayList<>(); t.needs.forEach(l::add); t.died.forEach(l::add); if (l.isEmpty()) { label("Nothing needs you.", cx, y + 2, 0xFF7BE0A0); return; }
        label("Needs you, or went wrong", cx, y, 0xFFFFD080); y += 12; int rows = Math.max(1, (y0 + h - 26 - y) / 12); pager(l.size(), rows); for (int n = 0; n < rows && page * rows + n < l.size(); n++) { String x = l.get(page * rows + n); label(font.width(x) > cw ? font.plainSubstrByWidth(x, cw - 8) + "..." : x, cx, y + n * 12, TEXT); if (font.width(x) > cw) hovers.add(new Hover(x, y + n * 12)); }
    }
    private boolean adding; private static String wish;
    private void routine() {
        List<Routine.Step> l = new ArrayList<>(Routine.steps());
        if (wish != null) { label("What should I do? Type it the way you'd say it in chat.", cx, y0 + 30, TEXT); box = field(cx, y0 + 44, cw - 66, "make 16 torches", wish, x -> wish = x); setInitialFocus(box);
            Runnable done = () -> { String no = Routine.refuse(wish); if (no != null) { said = no; rebuildWidgets(); return; } l.add(new Routine.Step("do:" + wish.trim(), 30)); Routine.put(l); wish = null; adding = false; said = ""; rebuildWidgets(); }; action("Add", cx + cw - 60, y0 + 44, 60, true, "Puts it at the end of your routine.", done);
            live(() -> said, cx, y0 + 68, 0xFFFFD080); label("For example:", cx, y0 + 84, DIM); int e = 0; for (String x : new String[]{"make 16 torches", "mine 32 diamonds", "farm ender pearls", "get me 20 pistons", "mine iron and gold", "empty my backpack"}) { action(x, col(e % 2), y0 + 96 + e / 2 * 21, half(), false, "Click to use this one.", () -> { wish = x; rebuildWidgets(); }); e++; }
            action("Back", cx, y0 + h - 23, 60, false, null, () -> { wish = null; said = ""; rebuildWidgets(); }); return; }
        if (adding) { label("What should come next?", cx, y0 + 30, TEXT); for (int i = 0; i < Routine.KINDS.size(); i++) { String k = Routine.KINDS.get(i); action(Routine.name(k), col(i % 2), y0 + 44 + i / 2 * 21, half(), false, null, () -> { l.add(new Routine.Step(k, 30)); Routine.put(l); adding = false; rebuildWidgets(); }); } int z = Routine.KINDS.size(); action("Custom...", col(z % 2), y0 + 44 + z / 2 * 21, half(), true, "Type any job yourself, like: make 16 torches.", () -> { wish = ""; said = ""; rebuildWidgets(); }); action("Back", cx, y0 + h - 23, 60, false, null, () -> { adding = false; rebuildWidgets(); }); return; }
        toggle(0, 0, "Start over at the end", "Goes round and round until you stop it.", Fighter.ROUTINE_LOOP);
        action(Routine.running ? "Stop" : "Start", col(1), y0 + 26, half(), !Routine.running, "Goes down the list from the top. Anything that can't start is skipped.", () -> { if (Routine.running) { Routine.end("stopped"); if (Shift.on) Shift.stop("Stopped."); rebuildWidgets(); return; } said = Routine.start(); if (Routine.running) onClose(); else rebuildWidgets(); });
        live(() -> !said.isEmpty() ? said : Routine.running ? "Now: " + Routine.status() : l.isEmpty() ? "Nothing on it yet. Add your first job." : "Top to bottom. Click a job to change the minutes.", cx, y0 + 50, said.isEmpty() ? DIM : 0xFFFFD080);
        int rows = rows(63); pager(l.size(), rows); int[] steps = {5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240, 360, 480};
        for (int n = 0; n < rows && page * rows + n < l.size(); n++) { int k = page * rows + n, y = y0 + 63 + n * 20; Routine.Step s = l.get(k); boolean timed = Routine.timed(s.kind());
            add(new Flat(cx, y, cw - 66, 18, 2, () -> (k + 1) + ". " + Routine.name(s.kind()) + "\t" + (timed ? s.minutes() >= 60 ? s.minutes() / 60 + "h" + (s.minutes() % 60 == 0 ? "" : " " + s.minutes() % 60 + "m") : s.minutes() + " min" : "until done"), () -> Routine.at() == k, d -> { if (!timed) return; int q = 0; while (q < steps.length - 1 && steps[q] < s.minutes()) q++; l.set(k, new Routine.Step(s.kind(), steps[Mth.clamp(q + d, 0, steps.length - 1)])); Routine.put(l); rebuildWidgets(); }), timed ? "Click: longer. Right-click: shorter." : "Goes on when this is done.");
            action("^", cx + cw - 64, y, 20, false, "Earlier", () -> { if (k > 0) { Collections.swap(l, k, k - 1); Routine.put(l); rebuildWidgets(); } }); action("v", cx + cw - 42, y, 20, false, "Later", () -> { if (k < l.size() - 1) { Collections.swap(l, k, k + 1); Routine.put(l); rebuildWidgets(); } }); action("x", cx + cw - 20, y, 20, false, "Take it off", () -> { l.remove(k); Routine.put(l); rebuildWidgets(); }); }
        action("Add a job", cx + cw - 80, y0 + h - 23, 80, true, null, () -> { adding = true; rebuildWidgets(); });
    }
    /** Which chest is it in? */
    private void where() {
        box = field(cx, y0 + 26, cw, "Search your chests: diamond, redstone, piston", search, this::typing); if (!search.isEmpty()) setInitialFocus(box); String q = Talk.plain(search); Map<Item, Integer> all = Where.all();
        List<Item> l = all.keySet().stream().filter(i -> q.isEmpty() || Names.plain(i).contains(q)).sorted(Comparator.comparingInt((Item i) -> -all.get(i))).toList();
        live(() -> all.isEmpty() ? "I haven't seen the inside of your chests yet. Open one, or let me sort or craft." : l.isEmpty() ? "Nothing like that in the " + Where.known() + " chests I know." : "Click one and its chest lights up, through walls. " + Where.known() + " chests known.", cx, y0 + 50, DIM);
        int rows = rows(63); pager(l.size(), rows); for (int n = 0; n < rows && page * rows + n < l.size(); n++) { Item i = l.get(page * rows + n); int y = y0 + 63 + n * 20; var h = Where.holding(i); icons.add(new Icon(new ItemStack(i), cx + 3, y + 1)); var b = h.get(0); String at = b.getKey().getX() + " " + b.getKey().getY() + " " + b.getKey().getZ() + (h.size() > 1 ? " +" + (h.size() - 1) : ""); add(new Flat(cx, y, cw, 18, 2, () -> "     " + all.get(i) + " " + Craft.name(i) + "\t" + at, () -> false, d -> { Fighter.say(Where.show(i)); onClose(); }), "Last looked " + Where.age(b.getValue().time()) + "."); }
    }
    private static String wantJob = "";
    private void colony() {
        toggle(0, 0, "Colony mode", "Both games share this board. Each one takes the jobs that suit it, between two trips of its own work.", Fighter.COLONY); boolean run = Shift.on && Shift.pots == 8;
        action(run ? "Stop" : "Only do jobs", col(1), y0 + 26, half(), !run, "Stays home and does nothing but jobs from the board.", () -> { if (run) { Shift.stop("Stopped."); rebuildWidgets(); return; } said = ""; Shift.startColony(); if (Shift.on) onClose(); else rebuildWidgets(); });
        field(cx, y0 + 47, cw - 64, "20 pistons", wantJob, s -> wantJob = s); action("Post it", cx + cw - 60, y0 + 47, 60, true, "Puts it on the board. What has to be gathered becomes jobs of its own.", () -> { Talk.Amount a = Talk.amount(wantJob); Talk.Found f = Talk.find(a.rest()); said = f.item() == null ? "I don't know anything called that." : Colony.post(f.item(), a.of(f.item(), 1)); if (f.item() != null) wantJob = ""; rebuildWidgets(); });
        live(() -> !said.isEmpty() ? said : !Colony.on() ? Fighter.TEAM.get() ? "Off. Switch it on in both games." : "Work as a team has to be on too." : Colony.board().isEmpty() ? "The board is empty." : Colony.board().size() + " on the board, " + Colony.done + " done by me", cx, y0 + 70, said.isEmpty() ? DIM : 0xFFFFD080);
        List<Colony.Job> l = Colony.board(); int rows = rows(83); pager(l.size(), rows); for (int n = 0; n < rows && page * rows + n < l.size(); n++) { Colony.Job j = l.get(page * rows + n); int y = y0 + 83 + n * 20; icons.add(new Icon(new ItemStack(j.item()), cx + 3, y + 1)); boolean waits = j.after().stream().anyMatch(a -> l.stream().anyMatch(x -> x.id().equals(a))); add(new Flat(cx, y, cw - 24, 18, 2, () -> "     " + j.n() + " " + Craft.name(j.item()) + "\t" + (!j.by().isEmpty() ? j.by() : waits ? "waits for the parts" : "free"), () -> !j.by().isEmpty(), d -> { }), "Asked for by " + j.from() + "."); if (j.by().isEmpty()) action("x", cx + cw - 20, y, 20, false, "Take it off the board", () -> { Colony.remove(j); rebuildWidgets(); }); }
    }
    private boolean certain; private long certainAt;
    /** Junk in the chests */
    private void clean() {
        var p = minecraft.player; if (p == null) { label("Join a world first.", cx, y0 + 34, TEXT); return; } boolean run = Shift.on && Shift.pots == 7, seen = Craft.seen(p); int all = Clean.total();
        toggle(0, 0, "Keep it clean by itself", "Clears out what's over your limits between two trips, and doesn't bring more of it home.", Fighter.CLEAN_AUTO);
        action(run ? "Stop" : seen ? "Look again" : "Look into chests", col(1), y0 + 26, half(), !run && !seen, "Looks into every chest in your base and lists the junk. Takes nothing out.", () -> { if (run) { Shift.stop("Stopped."); rebuildWidgets(); return; } said = ""; Shift.startClean(true); if (Shift.on) onClose(); else rebuildWidgets(); });
        live(() -> !said.isEmpty() ? said : run ? "Now: " + Shift.note : !seen ? "I haven't looked into all chests yet." : Clean.list().isEmpty() ? "Click what may go. Then set how much of it stays." : "In your chests, and how much of it stays.", cx, y0 + 50, said.isEmpty() ? DIM : 0xFFFFD080);
        List<Item> l = new ArrayList<>(Clean.list().keySet()); int own = l.size(); l.addAll(Clean.usual()); int rows = Math.max(1, rows(63) - 1); pager(l.size(), rows);
        if (l.isEmpty() && seen) label("No junk in your chests.", cx, y0 + 68, TEXT);
        for (int n = 0; n < rows && page * rows + n < l.size(); n++) {
            int k = page * rows + n, y = y0 + 63 + n * 20; Item i = l.get(k); icons.add(new Icon(new ItemStack(i), cx + 3, y + 1));
            if (k >= own) { add(new Flat(cx, y, cw, 18, 2, () -> "     " + Craft.name(i) + "\t" + Craft.stock(i) + "   Add", () -> false, d -> { Clean.set(i, 0); certain = false; rebuildWidgets(); }), "Click to put it on the list. Nothing is thrown away yet."); continue; }
            String no = Clean.needed(i); int keep = Clean.list().get(i);
            add(new Flat(cx, y, cw - 116, 18, 2, () -> "     " + Craft.name(i) + "\t" + Craft.stock(i) + (no != null ? ", stays" : ", keep"), () -> no == null && Clean.over(i) > 0, d -> { }), no != null ? "This stays, it's " + no + "." : Clean.over(i) + " of them would go. The number is how many stay."); number(cx + cw - 114, y, 48, keep, 0, 100_000, v -> { Clean.set(i, v); certain = false; });
            action("x", cx + cw - 20, y, 20, false, "Take it off the list, so all of it stays", () -> { Clean.set(i, -1); certain = false; rebuildWidgets(); });
        }
        if (all > 0 && !run) add(new Flat(cx + 128, y0 + h - 25, cw - 128, 20, 1, () -> certain ? "Sure? " + all + " are gone for good" : "Throw away " + all + " items", () -> true, d -> { if (!certain || System.currentTimeMillis() - certainAt < 600) { if (!certain) certainAt = System.currentTimeMillis(); certain = true; rebuildWidgets(); return; } certain = false; said = ""; Shift.startClean(false); if (Shift.on) onClose(); else rebuildWidgets(); }), "Nothing with a name, an enchantment or something inside is ever touched, and neither are chests set to be left alone.");
    }
    /** What should always be there */
    private void stock() {
        var p = minecraft.player; if (p == null) { label("Join a world first.", cx, y0 + 34, TEXT); return; }
        toggle(0, 0, "Keep in stock", "Also between two trips of its normal work: when something on this list is under half, it gets more before going back out.", Fighter.STOCK);
        action(Shift.on && Shift.pots == 5 ? "Stop" : "Only do this", col(1), y0 + 26, half(), !(Shift.on && Shift.pots == 5), "Stays at home and does nothing but keep this list full.", () -> { if (Shift.on && Shift.pots == 5) { Shift.stop("Stopped."); rebuildWidgets(); return; } said = ""; if (!Fighter.STOCK.get()) Fighter.put(Fighter.STOCK, true); Shift.startStock(); if (Shift.on) onClose(); else rebuildWidgets(); });
        box = field(cx, y0 + 47, cw, "Search an item to keep in stock", search, this::typing); if (!search.isEmpty()) setInitialFocus(box);
        String q = search.toLowerCase(Locale.ROOT).trim(); List<Stock.Entry> all = Stock.list();
        live(() -> !said.isEmpty() ? said : !q.isEmpty() ? "Click one to add it." : all.isEmpty() ? "Nothing yet. Search for something, steak or torches for example." : "In your chests, and what should be there.", cx, y0 + 70, said.isEmpty() ? DIM : 0xFFFFD080);
        int rows = rows(83);
        if (!q.isEmpty()) {
            List<Item> hits = goods().stream().filter(i -> Craft.name(i).toLowerCase(Locale.ROOT).contains(q) || BuiltInRegistries.ITEM.getKey(i).toString().contains(q)).sorted(Comparator.comparingInt((Item i) -> { String x = Craft.name(i).toLowerCase(Locale.ROOT); return x.equals(q) ? 0 : x.startsWith(q) ? 1 : 2; }).thenComparingInt(i -> Craft.name(i).length())).toList(); pager(hits.size(), rows);
            for (int n = 0; n < rows && page * rows + n < hits.size(); n++) { Item i = hits.get(page * rows + n); int y = y0 + 83 + n * 20; String id = BuiltInRegistries.ITEM.getKey(i).toString(); icons.add(new Icon(new ItemStack(i), cx + 3, y + 1));
                boolean way = Stock.can(i); add(new Flat(cx, y, cw, 18, 2, () -> "     " + Craft.name(i) + "\t" + (way ? "Add" : "Can't get it myself"), () -> false, d -> { Stock.set(id, Math.min(64, new ItemStack(i).getMaxStackSize())); search = ""; page = 0; rebuildWidgets(); }), id + (way ? "" : "\nI don't know how to mine, hunt or craft this. I can only tell you when it runs low.")); }
            return;
        }
        pager(all.size(), rows);
        for (int n = 0; n < rows && page * rows + n < all.size(); n++) {
            Stock.Entry e = all.get(page * rows + n); int y = y0 + 83 + n * 20; icons.add(new Icon(new ItemStack(e.item()), cx + 3, y + 1)); String bad = Stock.trouble(e.id());
            add(new Flat(cx, y, cw - 116, 18, 2, () -> "     " + Craft.name(e.item()) + "\t" + (Stock.trouble(e.id()).isEmpty() ? "" : "! ") + (Craft.seen(p) ? Craft.stock(e.item()) + " of" : "keep"), () -> Craft.seen(p) && !Stock.low(e), d -> { }), bad.isEmpty() ? "How many there are, and how many it keeps in stock." : bad); number(cx + cw - 114, y, 48, e.n(), 1, 9999, k -> Stock.set(e.id(), k));
            action("x", cx + cw - 20, y, 20, false, "Take it off the list", () -> { Stock.set(e.id(), 0); rebuildWidgets(); });
        }
    }
    /** One thing to make: how many, what it takes, what's missing. */
    private void recipe(net.minecraft.client.player.LocalPlayer p) {
        Item it = making; if (plan == null) plan = Craft.preview(p, it, amount); Craft.Plan pl = plan;
        icons.add(new Icon(new ItemStack(it), cx + 3, y0 + 28)); label(Craft.name(it), cx + 24, y0 + 32, TEXT);
        action("Other item", cx + cw - 70, y0 + 27, 70, false, null, () -> { making = null; if (Craft.orders.isEmpty()) Craft.picked.clear(); rebuildWidgets(); });
        label("How many", cx, y0 + 55, DIM); number(cx + 56, y0 + 50, 56, amount, 1, 6400, n -> amount = n); int x = cx + 162; for (int by : new int[]{16, 64}) { action("" + by, x, y0 + 50, 30, false, null, () -> { amount = by; plan = null; rebuildWidgets(); }); x += 32; }
        boolean fine = pl.lack.keySet().stream().allMatch(Craft::canGet);
        label(pl.lack.isEmpty() ? Craft.seen(p) ? "Everything it takes is there." : "It takes nothing you don't have, as far as I know." : fine ? "I still have to get:" : "I can't get everything myself. Red has to be in a chest:", cx, y0 + 74, pl.lack.isEmpty() ? GOOD : fine ? 0xFFFFD080 : BAD);
        int n = 0, y = y0 + 86; var lack = Craft.needs(pl); for (Craft.Need e : lack) { if (n >= 6) { label("and " + (lack.size() - 6) + " more", cx, y + 60, DIM); break; } int a = col(n % 2), b = y + n / 2 * 20; n++; cards.add(new int[]{a, b, half(), 18}); icons.add(new Icon(new ItemStack(e.icon()), a + 2, b + 1)); label(font.plainSubstrByWidth(e.n() + " " + e.name(), half() - 28), a + 22, b + 5, e.can() ? TEXT : BAD); }
        y += (n + 1) / 2 * 20 + 6; StringJoiner j = new StringJoiner(", then "); int k = 0; for (Craft.Step s : pl.steps) { if (++k > 4) { j.add("..."); break; } j.add((s.way().smelt() ? "smelt " : "") + s.nice()); }
        if (!pl.steps.isEmpty()) { String t = "Steps: " + j; for (var line : font.split(Component.literal(t), cw)) { if (y > y0 + h - 44) break; StringBuilder sb = new StringBuilder(); line.accept((i, st, c) -> { sb.appendCodePoint(c); return true; }); label(sb.toString(), cx, y, DIM); y += 10; } }
        if (!said.isEmpty()) label(said, cx, y0 + h - 40, 0xFFFFD080);
        add(new Flat(cx, y0 + h - 26, cw, 22, 1, () -> "Make " + amount, () -> true, d -> { Craft.recent.remove(it); Craft.recent.add(0, it); Craft.order(it, amount); making = null; said = ""; Shift.startCraft(); if (Shift.craft) onClose(); else rebuildWidgets(); }), "Takes what's in your chests at home, gets the rest, crafts and smelts it. Where it goes then is set at the top. A job that's running is picked up again afterwards.").active = Home.set() && !Home.chests().isEmpty();
        if (!Home.set() || Home.chests().isEmpty()) label("Set your home and add a chest on the Work page first.", cx, y0 + h - 40, 0xFFFFD080);
    }

    // ---------------------------------------------------------------- builder

    private static java.nio.file.Path chosen; private static Build.Print print; private static Map<Item, Integer> takes = Map.of();
    /** Everything to the new place, or only what's worth carrying */
    private void move() {
        var p = minecraft.player; if (p == null) { label("Join a world first.", cx, y0 + 34, TEXT); return; } Home.Spot h = Move.from(p); boolean run = Move.on(), rest = Move.unfinished();
        live(() -> !said.isEmpty() ? said : Move.on() ? "Now: " + Shift.note + "   " + Move.line() : rest ? "The last move isn't finished: " + Move.line() : "Stand where the new base should be, then pick one.", cx, y0 + 30, 0xFFFFD080);
        if (run) { action("Stop", cx, y0 + 44, half(), true, "What's in the bag stays there. You can go on later.", () -> { Shift.stop("Stopped."); rebuildWidgets(); }); return; }
        if (rest) { action("Go on", cx, y0 + 44, half(), true, "Goes on with the rest.", () -> moves(Move.go(p))); careful("Leave the rest", col(1), y0 + 44, half(), "The old chests and what's in them stay where they are.", () -> { Move.forget(); said = ""; }); return; }
        action("Take everything", cx, y0 + 44, half(), true, "Every item in your home chests, then the chests themselves, and the furnaces, anvils and crafting tables next to your old home.", () -> moves(Move.start(p, false)));
        action("Take valuables", col(1), y0 + 44, half(), true, "Only what's worth carrying: ores, metals, gems, enchanted and named things, good tools and everything from mods. Cobblestone, wood, seeds and junk stay there.", () -> moves(Move.start(p, true)));
        String[] t = {h == null ? "No old home is set." : "Old home: " + h.nice() + ", " + (Move.known(p) == 0 ? "whatever chests stand there" : Move.known(p) + " chests"), "New home: here, at " + p.blockPosition().toShortString(), "", "It goes back and forth until the old chests are empty,", "and puts the chests up again here.", "It only touches the chests on your Work page, never others.", "Walls, beds, machines and drawers stay. Those are yours to move.", Home.admin(p) ? "It teleports between the two." : "It walks between the two, so that can take a while."};
        for (int i = 0; i < t.length; i++) label(t[i], cx, y0 + 72 + i * 12, i < 2 ? TEXT : DIM);
    }
    private void moves(String no) { if (no == null) { said = ""; onClose(); } else { said = no; rebuildWidgets(); } }

    private static boolean gallery = true; private static int group, pick; private Houses.House framed;
    /** One building at a time, with its picture */
    private void houses() {
        var p = minecraft.player; List<Houses.House> l = Houses.of(Houses.GROUPS[group]); String[] names = {"Houses", "Farms", "Other"};
        for (int i = 0; i < 3; i++) { int k = i; add(new Flat(cx + i * 62, y0 + 26, 60, 18, 1, () -> names[k], () -> group == k, d -> { group = k; pick = 0; said = ""; rebuildWidgets(); }), Houses.of(Houses.GROUPS[i]).size() + " to choose from"); }
        action("My files", cx + cw - 72, y0 + 26, 72, false, "Your own blueprints: .litematic, .schem or .nbt files.", () -> { gallery = false; page = 0; said = ""; rebuildWidgets(); }); if (l.isEmpty()) return;
        Build.Saved open = p == null ? null : Build.pick(p); if (open != null) action("Go on", cx + 188, y0 + 26, Math.min(70, cw - 72 - 192), true, "Goes on with " + open.name() + ", " + (int) open.box().getCenter().distanceTo(p.position()) + " blocks away. With several unfinished ones it takes the one you look at, or the closest.", () -> { onClose(); Fighter.say(Build.goOn(p, open)); });
        pick = Math.floorMod(pick, l.size()); Houses.House h = l.get(pick); framed = h; int x = cx + Houses.PW + 10, y = y0 + 50, bw = cw - Houses.PW - 10;
        label(h.name(), x, y, 0xFFFFFFFF); label(h.size().replace("x", " x "), x, y + 13, DIM); label(h.blocks() + " blocks", x, y + 25, DIM); label(h.blocks() < 300 ? "Quick" : h.blocks() < 1200 ? "Takes a while" : h.blocks() < 3000 ? "A big job" : "A huge job", x, y + 37, h.blocks() < 300 ? GOOD : h.blocks() < 1200 ? TEXT : 0xFFFFD080);
        if (p != null) { add(new Flat(x, y + 54, bw, 22, 1, () -> "Build it", () -> true, d -> { String s = Houses.start(p, h); if (Shift.build || Houses.waiting()) { Fighter.say(s.isEmpty() ? "On it." : s); said = ""; onClose(); } else { said = s.isEmpty() ? "I found no flat spot around here." : s; rebuildWidgets(); } }), "Finds a flat spot near you, gets everything it takes, and builds it. Starting with nothing? Then it makes a chest and tools first.");
            action("Materials", x, y + 80, bw, false, "What it takes, and where you can choose the exact spot yourself.", () -> { Build.Print b = Houses.print(h); chosen = Report.folder().resolve("houses").resolve(h.id() + ".nbt"); print = b; takes = b == null ? Map.of() : Build.needs(b); Build.shown = b; Build.showing = b != null; page = 0; said = ""; rebuildWidgets(); }); }
        action("<", x, y + 112, 22, false, null, () -> { pick--; said = ""; rebuildWidgets(); }); action(">", x + bw - 22, y + 112, 22, false, null, () -> { pick++; said = ""; rebuildWidgets(); }); label((pick + 1) + " of " + l.size(), x + bw / 2 - 16, y + 117, DIM);
        live(() -> !said.isEmpty() ? said : "Buildings by WuestMan and Kaojinn, from the mod Prefab.", cx, y0 + h() - 20, said.isEmpty() ? DIM : 0xFFFFD080);
    }
    private int h() { return h; }

    private static boolean mega; private static String roomKind = "storage";
    /** The grid from above: click a plot and the room goes there */
    private void mega() {
        var p = minecraft.player; Mega.Grid g = Mega.grid(); int s = Mth.clamp((h - 56) / 7 - 3, 14, 24), x = cx, y = y0 + 28;
        for (int j = -3; j <= 3; j++) for (int i = -3; i <= 3; i++) {
            Mega.Cell c = new Mega.Cell(i, j); Mega.Plot q = g == null ? null : g.plots.get(c); boolean by = false; if (g != null && q == null) for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { Mega.Plot z = g.plots.get(new Mega.Cell(i + d[0], j + d[1])); by |= z != null && z.done; } if (g == null && i == 0 && j == 0) by = true;
            String t = q == null ? by ? "+" : "" : switch (q.kind) { case "hall" -> g.deep ? "\u2193" : "H"; case "storage" -> "S"; case "workshop" -> "W"; default -> "M"; }; if (q == null && !by) { plots.add(new int[]{x + (i + 3) * (s + 3), y + (j + 3) * (s + 3), s}); continue; }
            add(new Flat(x + (i + 3) * (s + 3), y + (j + 3) * (s + 3), s, s, 1, () -> t, () -> q != null && q.done, d -> { if (q != null || p == null) return; String r = Mega.add(p, roomKind, g == null ? null : c, null); if (Mega.waiting()) { Fighter.say(r); said = ""; onClose(); } else { said = r; rebuildWidgets(); } }), q == null ? "Build a " + Mega.name(roomKind).toLowerCase(Locale.ROOT) + " here." : Mega.name(q.kind) + (q.done ? "" : ", not finished yet"));
        }
        int rx = x + 7 * (s + 3) + 10, rw = cx + cw - rx, n = 0; label("What goes there", rx, y, DIM); for (String k : Mega.KINDS) { add(new Flat(rx, y + 12 + n++ * 20, rw, 18, 1, () -> Mega.name(k), () -> roomKind.equals(k), d -> { roomKind = k; rebuildWidgets(); }), switch (k) { case "storage" -> "16 double chests along the walls."; case "workshop" -> "12 furnaces, two crafting tables and a chest."; default -> "Empty and lit, for your machines."; }); }
        y += 76; add(new Flat(rx, y, rw, 18, 2, () -> "Grows by itself\t" + (Fighter.MEGA_AUTO.get() ? Fighter.MEGA_FULL.get() + "%" : "Off"), Fighter.MEGA_AUTO::get, d -> Fighter.put(Fighter.MEGA_AUTO, !Fighter.MEGA_AUTO.get())), "While it mines, farms or loots: when the chests are this full, it builds another storage room and then goes on.");
        if (g == null) { add(new Flat(rx, y + 20, rw, 18, 2, () -> "Under the ground", Fighter.MEGA_DEEP::get, d -> Fighter.put(Fighter.MEGA_DEEP, !Fighter.MEGA_DEEP.get())), "On: dug out of the rock, with stairs down. Off: on top of flat land."); add(new Flat(rx, y + 40, rw, 18, 2, () -> "Made of\t" + Mega.STYLES[Fighter.MEGA_STYLE.get()], () -> true, d -> Fighter.put(Fighter.MEGA_STYLE, (Fighter.MEGA_STYLE.get() + 1) % 3)), "Cobblestone is the quickest, it mostly comes out of the hole. The others have to be smelted first."); }
        else { int f = Mega.full(); label(g.rooms() + (g.rooms() == 1 ? " room" : " rooms") + (f < 0 ? "" : ", chests " + f + "% full"), rx, y + 26, TEXT); }
        live(() -> !said.isEmpty() ? said : g == null ? "Click + to start it near your home." : "Click + to build there. North is up.", cx, y0 + h - 20, said.isEmpty() ? DIM : 0xFFFFD080);
    }
    private final List<int[]> plots = new ArrayList<>();

    private void build_() {
        var p = minecraft.player; plots.clear();
        if ((Shift.build || Build.until > 0) && Build.print != null && p != null) {
            label(Build.print.name, cx, y0 + 30, TEXT); live(() -> Build.until > 0 ? "Waiting. Tries again in " + Eta.nice(Math.max(0, Build.until - System.currentTimeMillis()) / 1000.0) : !Build.collecting().isEmpty() ? Build.collecting() : "Now: " + Shift.describe(), cx, y0 + 42, 0xFFFFD080); live(() -> Build.left < 0 ? "" : Build.left + " of " + Build.total + " blocks left   " + Eta.line(), cx, y0 + 54, DIM);
            action("Stop building", cx + cw - 90, y0 + 26, 90, true, "What's built stays. Start the same blueprint at the same spot to go on.", () -> { Fighter.halt(); rebuildWidgets(); });
            if (Build.until > 0) action("Try now", cx + cw - 152, y0 + 26, 58, false, "Doesn't wait any longer.", () -> { Build.until = 1; onClose(); });
            var all = Build.open(); List<Map.Entry<Item, Integer>> l = all.entrySet().stream().sorted(Comparator.comparingInt((Map.Entry<Item, Integer> e) -> { int n = e.getValue(); return n == 0 ? 3 : Craft.stock(e.getKey()) + Craft.bag(p, e.getKey()) >= n ? 2 : Build.without(e.getKey()) ? 0 : 1; }).thenComparing(e -> -e.getValue())).toList();
            int rows = Mth.clamp((h - 68 - 26) / 20, 1, 9); pager(l.size(), rows * 2);
            for (int i = 0; i < rows * 2 && page * rows * 2 + i < l.size(); i++) { Item it = l.get(page * rows * 2 + i).getKey(); int x = col(i % 2), y = y0 + 68 + i / 2 * 20; icons.add(new Icon(new ItemStack(it), x + 2, y + 1));
                add(new Flat(x, y, half(), 18, 2, () -> { int n = Build.open().getOrDefault(it, 0), have = Craft.stock(it) + Craft.bag(p, it); return "     " + Craft.name(it) + "\t" + (n == 0 ? "\u2714 placed" : have >= n ? "\u2714 " + n : (Build.without(it) ? "! " : "") + have + "/" + n); }, () -> { int n = Build.open().getOrDefault(it, 0); return n == 0 || Craft.stock(it) + Craft.bag(p, it) >= n; }, d -> { said = Build.about(p, it); }), "How many are in your chests and its bag, and how many still have to be placed. ! means it couldn't get it so far and tries again later. Click it to see what's still needed for it."); }
            live(() -> said, cx, y0 + h - 22, 0xFFB58CFF); return;
        }
        if (chosen != null) {
            if (print == null) { label(Build.problem, cx, y0 + 50, BAD); action("Back", cx, y0 + 66, 60, false, null, () -> { chosen = null; rebuildWidgets(); }); return; }
            label(print.name, cx, y0 + 30, TEXT); label(print.w + " wide, " + print.l + " long, " + print.h + " high, " + takes.values().stream().mapToInt(i -> i).sum() + " blocks", cx, y0 + 42, DIM); action("Other file", cx + cw - 64, y0 + 26, 64, false, null, () -> { chosen = null; Build.showing = false; rebuildWidgets(); });
            List<Map.Entry<Item, Integer>> l = takes.entrySet().stream().sorted(Comparator.comparing((Map.Entry<Item, Integer> e) -> -e.getValue())).toList(); int rows = Mth.clamp((h - 56 - 52) / 20, 1, 8); pager(l.size(), rows * 2);
            for (int i = 0; i < rows * 2 && page * rows * 2 + i < l.size(); i++) { var e = l.get(page * rows * 2 + i); int have = Craft.stock(e.getKey()) + (p == null ? 0 : Craft.bag(p, e.getKey())), x = col(i % 2), y = y0 + 56 + i / 2 * 20; boolean get = have >= e.getValue() || Craft.canGet(e.getKey()) || Craft.makes(e.getKey()); icons.add(new Icon(new ItemStack(e.getKey()), x + 2, y + 1)); add(new Flat(x, y, half(), 18, 2, () -> "     " + Craft.name(e.getKey()) + "\t" + have + "/" + e.getValue(), () -> true, d -> { }), (get ? "It gets or makes what's missing." : "It can't get this by itself. Put it in a chest at home, or it's left out.")); }
            if (p != null) { live(() -> !said.isEmpty() ? said : !Build.unknown.isEmpty() ? "Not in this pack, left out: " + String.join(", ", Build.unknown.stream().limit(3).toList()) : "Starts at your feet and goes south-east. The box shows where.", cx, y0 + h - 48, said.isEmpty() ? DIM : 0xFFFFD080); add(new Flat(cx + cw - 110, y0 + h - 34, 110, 22, 1, () -> "Build it here", () -> true, d -> { String no = Build.start(p, print); if (no != null) { said = no; rebuildWidgets(); } else onClose(); }), "Beta. Brings the blocks in loads. If something's in the way it asks you first, and looks for a better spot when you don't answer."); }
            return;
        }
        if (mega) { mega(); return; } if (gallery) { houses(); return; } action("Houses", cx + cw - 148, y0 + 5, 72, false, "Buildings to choose from, with pictures.", () -> { gallery = true; page = 0; rebuildWidgets(); });
        label("Beta. Put .litematic, .schem or .nbt files in the folder.", cx, y0 + 30, DIM);
        action("Open folder", cx + cw - 72, y0 + 5, 72, false, null, () -> { try { java.nio.file.Files.createDirectories(Build.folder()); } catch (java.io.IOException e) { return; } net.minecraft.Util.getPlatform().openFile(Build.folder().toFile()); });
        add(new Flat(cx + cw - 130, y0 + h - 23, 130, 18, 2, () -> "Collect first", Fighter.BUILD_FIRST::get, d -> Fighter.put(Fighter.BUILD_FIRST, !Fighter.BUILD_FIRST.get())), "Makes and fetches everything a building needs before the first block. Off: starts with what's there and gets the rest in between.");
        List<java.nio.file.Path> f = Build.files(); if (f.isEmpty()) { label("Nothing in there yet.", cx, y0 + 50, TEXT); return; }
        int rows = rows(46); pager(f.size(), rows * 2);
        for (int i = 0; i < rows * 2 && page * rows * 2 + i < f.size(); i++) { var x = f.get(page * rows * 2 + i); String n = x.getFileName().toString(); action(n, col(i % 2), y0 + 46 + i / 2 * 20, half(), false, null, () -> { chosen = x; page = 0; said = ""; print = Build.read(x); takes = print == null ? Map.of() : Build.needs(print); Build.shown = print; Build.showing = print != null; rebuildWidgets(); }); }
    }

    // ---------------------------------------------------------------- finder

    private static int sorted; private static String wantStructure = "";
    private void find() {
        var p = minecraft.player; if (p == null) { label("Join a world first.", cx, y0 + 34, TEXT); return; }
        String[] names = {"All", "Bases", "Structures", "Spawners", "Loot", "Portals", "For later"};
        add(new Flat(cx, y0 + 26, 90, 18, 1, () -> names[sorted], () -> sorted != 0, d -> { sorted = Math.floorMod(sorted + d, names.length); page = 0; rebuildWidgets(); }), "What to list. Click for the next, right-click to go back.");
        add(new Flat(cx + 94, y0 + 26, 112, 18, 2, () -> "Look around", Fighter.FINDER::get, d -> Fighter.put(Fighter.FINDER, !Fighter.FINDER.get())), "Notices bases, spawners, loot and portals in the land that has loaded around you.");
        add(new Flat(cx + 210, y0 + 26, cw - 210, 18, 2, () -> "On the map", Fighter.FIND_MARK::get, d -> { Fighter.put(Fighter.FIND_MARK, !Fighter.FIND_MARK.get()); MapLink.tidy(); }), "Adds a JourneyMap waypoint for each base it finds.");
        int from = 48;
        if (Home.admin(p)) { // the server knows where every structure is
            if (Find.kinds.isEmpty()) Find.names();
            EditBox e = field(cx, y0 + 48, cw - 64, "Find a structure: village, ancient_city, stronghold", wantStructure, x -> { wantStructure = x; });
            action("Find it", cx + cw - 60, y0 + 48, 60, true, "Asks the server for the closest one, and marks it. Works because this account is an admin.", () -> { String w = wantStructure.toLowerCase(Locale.ROOT).trim().replace(' ', '_'); if (w.isEmpty()) return; String best = null; for (String k : Find.kinds) if (k.endsWith(w) && (best == null || k.length() < best.length())) best = k; if (best == null) for (String k : Find.kinds) if (k.contains(w) && (best == null || k.length() < best.length())) best = k; Find.ask(p, best == null ? w : best); });
            live(() -> !Find.said.isEmpty() ? Find.said : Find.kinds.isEmpty() ? "" : Find.kinds.size() + " kinds of structures on this server", cx, y0 + 70, Find.said.isEmpty() ? DIM : 0xFFFFD080); from = 82;
        }
        String dim = p.level().dimension().location().toString(); List<Find.Thing> l = Find.things.stream().filter(t -> t.dim.equals(dim) && switch (sorted) { case 1 -> t.kind == Find.Kind.BASE; case 2 -> t.kind == Find.Kind.LOCATED || t.kind == Find.Kind.STRUCTURE; case 3 -> t.kind == Find.Kind.SPAWNER; case 4 -> t.kind == Find.Kind.LOOT; case 5 -> t.kind == Find.Kind.PORTAL; case 6 -> t.kind == Find.Kind.LATER; default -> t.kind != Find.Kind.LATER;  }).sorted(Comparator.comparingDouble(t -> t.pos.distSqr(p.blockPosition()))).toList();
        if (l.isEmpty()) { label("Nothing found yet. It looks around while you play.", cx, y0 + from + 6, DIM); return; }
        int rows = rows(from); pager(l.size(), rows);
        for (int i = 0; i < rows && page * rows + i < l.size(); i++) { Find.Thing t = l.get(page * rows + i); int y = y0 + from + i * 20; cards.add(new int[]{cx, y, cw - 92, 18}); label(t.name + (t.size > 1 ? "  x" + t.size : ""), cx + 7, y + 5, t.kind == Find.Kind.BASE ? 0xFF5CF0FF : TEXT); String far = (int) Math.sqrt(t.pos.distSqr(p.blockPosition())) + " blocks"; label(far, cx + cw - 98 - font.width(far), y + 5, DIM);
            action("Mark", cx + cw - 88, y, 42, false, "Adds a JourneyMap waypoint.", () -> { Waypoints.save("Mark: " + t.name + " " + t.pos.getX() + ", " + t.pos.getZ(), new Home.Spot(t.dim, t.pos), 0xFFD84A); said = "Marked."; });
            action("Go", cx + cw - 42, y, 42, false, "Walks there. Takes care of itself on the way.", () -> { minecraft.setScreen(null); if (Shift.on) Shift.stop("Stopped working."); Trip.start(new Waypoints.Point(t.name, t.pos, Set.of(t.dim))); }); }
    }

    // ---------------------------------------------------------------- team

    private void extras() {
        Object[][] m = {{"Ultimine veins", Fighter.ULTIMINE, "Holds FTB Ultimine's key while it digs something on your list, so the whole vein comes out at once. Lets go when it's hungry or the pickaxe is nearly used up.", Extras.ultimine() ? "Found. " + Extras.veins + (Extras.veins == 1 ? " vein" : " veins") + " dug so far" : "FTB Ultimine isn't installed"}, {"Double jump", Fighter.CLOUD, "Wearing a Cloud in a Bottle, it jumps again in the air to save itself from a fall.", Extras.artifacts() ? "" : "Artifacts isn't installed"},
            {"Wear artifacts", Fighter.WEAR, "Puts on useful things it finds or has in the chests at home, such as a Pickaxe Heater, Digging Claws, a Lucky Scarf or a Cloud in a Bottle. Never takes off what you're wearing.", Extras.artifacts() ? "" : "Artifacts isn't installed"}, {"Fly when allowed", Fighter.FLY, "With an Angel Ring or anything else that lets you fly, it flies to far places instead of walking.", ""}, {"Smelt raw ores at home", Fighter.MELT, "On every visit it puts raw ores from the chests into the furnaces near home, and what's done back into the chests. Works with Iron Furnaces, the factory augment too. Furnaces somebody else is using are left alone.", Craft.ready() && minecraft.player != null ? Melt.melted + " smelted so far" : ""}, {"Use waystones", Fighter.STONES, "On a trip it takes a waystone you've activated when that saves more than 300 blocks and there's one close by, or you carry a charged warp stone. It costs the usual levels and cooldown. You can also pick one yourself on the Travel page.", Stones.problem().isEmpty() ? Stones.used == 0 ? "Found" : Stones.used + " taken so far" : Stones.problem()}};
        action("Enchant", cx + cw - 70, y0 + 5, 70, false, "The Enchanting Infuser: for its own gear, or for what you hold.", () -> { show("enchant"); rebuildWidgets(); });
        label("Other mods Vanta can make use of.", cx, y0 + 28, DIM);
        for (int i = 0; i < m.length; i++) { var v = (net.neoforged.neoforge.common.ModConfigSpec.BooleanValue) m[i][1]; String n = (String) m[i][0]; int y = y0 + 42 + i * 24; add(new Flat(cx, y, half(), 18, 2, () -> n, v::get, d -> Fighter.put(v, !v.get())), (String) m[i][2]); label((String) m[i][3], cx + half() + 8, y + 5, DIM); }
    }
    private static final Map<net.minecraft.world.item.enchantment.Enchantment, Integer> spells = new LinkedHashMap<>(); private static Item spellFor;
    /** The Enchanting Infuser: what it does by itself, and a list to pick from for the item in the hand. */
    private void enchant() {
        var p = minecraft.player;
        add(new Flat(col(0), y0 + 26, half(), 18, 2, () -> "Use the Infuser", Fighter.INFUSE::get, d -> Fighter.put(Fighter.INFUSE, !Fighter.INFUSE.get())), "With 10 levels or more it enchants its own pickaxe, sword, armor, axe, shovel and bow at the Enchanting Infuser near home, the most useful first. Never anything named, worn out or somebody else's.");
        number(1, 0, "Keep levels", "Levels it never spends.", Fighter.KEEP_LEVELS, 5, 0, 1000);
        if (p == null) { label("Join a world to enchant.", cx, y0 + 52, DIM); return; }
        live(() -> !said.isEmpty() ? said : Infuse.line(p), cx, y0 + 50, said.isEmpty() ? DIM : 0xFFFFD080);
        ItemStack held = p.getMainHandItem().copy(); if (spellFor != held.getItem()) { spellFor = held.getItem(); spells.clear(); }
        action("Enchant my gear", cx + cw - 100, y0 + 62, 100, false, "Goes to the infuser now and enchants what's worth it.", () -> { Infuse.ask(); Shift.startInfuse(); if (Shift.on) onClose(); else rebuildWidgets(); }).active = Infuse.here();
        List<net.minecraft.world.item.enchantment.Enchantment> l = Infuse.choices(held);
        if (held.isEmpty() || l.isEmpty()) { label(held.isEmpty() ? "Hold an item to pick enchantments for it." : "Nothing can go on what you're holding.", cx, y0 + 67, TEXT); return; }
        icons.add(new Icon(held, cx, y0 + 63)); label(held.getHoverName().getString(), cx + 20, y0 + 67, TEXT);
        int rows = rows(84); pager(l.size(), rows * 2);
        for (int i = 0; i < rows * 2 && page * rows * 2 + i < l.size(); i++) { var e = l.get(page * rows * 2 + i); String n = e.description().getString(); int max = Math.max(1, e.getMaxLevel());
            add(new Flat(col(i % 2), y0 + 84 + i / 2 * 20, half(), 18, 2, () -> n + "\t" + (spells.getOrDefault(e, 0) == 0 ? "-" : Component.translatable("enchantment.level." + spells.get(e)).getString()), () -> true, d -> { int v = Math.floorMod(spells.getOrDefault(e, 0) + (spells.containsKey(e) || d < 0 ? d : max), max + 1); if (v == 0) spells.remove(e); else { spells.keySet().removeIf(o -> o != e && !Port.together(o, e)); spells.put(e, v); } }), "Click: the highest level, then one up. Right-click: one down. Two that don't go together replace each other."); }
        action("Put these on it", cx + cw - 110, y0 + h - 23, 110, true, "Takes the item in your hand to the infuser, puts these on it as far as the infuser and your levels allow, and gives it back.", () -> { if (spells.isEmpty()) { said = "Pick at least one."; rebuildWidgets(); return; } Infuse.ask(held, spells); Shift.startInfuse(); if (Shift.on) onClose(); else rebuildWidgets(); }).active = Infuse.here();
    }
    private void map() {
        if (!Waypoints.installed()) { label("JourneyMap isn't installed.", cx, y0 + 34, TEXT); return; }
        label("What Vanta marks in JourneyMap. Off takes the markers away.", cx, y0 + 28, DIM);
        Object[][] m = {{"Home", Fighter.MAP_HOME, "Your home."}, {"Work spot", Fighter.MAP_WORK, "Where it's working, and where it builds."}, {"Danger", Fighter.MAP_DANGER, "Where it last had to run."}, {"Spawners", Fighter.MAP_SPAWNER, "Spawners it came across."}, {"Bases", Fighter.FIND_MARK, "Bases it noticed."}, {"Where I died", Fighter.MAP_DIED, "The last place it died."}, {"Ores for later", Fighter.MAP_LATER, "Every ore it saw that needs a better pickaxe. They're always listed under Find, so the map can stay clean."}};
        for (int i = 0; i < m.length; i++) { var v = (net.neoforged.neoforge.common.ModConfigSpec.BooleanValue) m[i][1]; String n = (String) m[i][0]; add(new Flat(col(i % 2), y0 + 42 + i / 2 * 21, half(), 18, 2, () -> n, v::get, d -> { Fighter.put(v, !v.get()); if (v.get()) { if (v == Fighter.MAP_LATER) for (Find.Thing t : Find.things) if (t.kind == Find.Kind.LATER) Waypoints.save("Later: " + t.name + " " + t.pos.toShortString(), new Home.Spot(t.dim, t.pos), 0xFFC040); if (v == Fighter.MAP_HOME && Home.set()) Waypoints.save("Vanta home", Home.spot(), 0x9B5CFF); } else MapLink.tidy(); }), (String) m[i][2]); }
        label(MapLink.linked ? "Right-click the big map for \"Vanta: go here\", mine or loot there," : "This version of JourneyMap doesn't let me add", cx, y0 + 134, MapLink.linked ? TEXT : DIM); label(MapLink.linked ? "and to mark a place it should stay away from." : "right-click buttons.", cx, y0 + 146, MapLink.linked ? TEXT : DIM);
    }
    private void team() {
        var p = minecraft.player; action("Job board", cx + cw - 76, y0 + 5, 76, false, "Colony mode: both games share one list of jobs and split up the work.", () -> { show("colony"); rebuildWidgets(); });
        toggle(0, 0, "Work as a team", "Two games on this PC, on the same server, see where the other one is and what it does. They do it through a small folder on your PC, so nothing is sent anywhere.", Fighter.TEAM);
        number(1, 0, "Keep apart", "Two miners keep at least this many blocks between them, so they never go for the same ore.", Fighter.APART, 16, 16, 512);
        toggle(0, 1, "Split loot chests", "Leaves chests that are closer to the other one. Off is fine with Lootr, where everyone gets their own loot from the same chest.", Fighter.SHARE_LOOT);
        if (p == null) return;
        List<Team.Mate> l = Team.mates; live(() -> Team.mates.size() != l.size() ? "Something changed, open this page again." : l.isEmpty() ? "Nobody else with Vanta is here right now." : "Also running Vanta here:", cx, y0 + 74, DIM);
        if (l.isEmpty()) label("Start your second game on this PC and join the same server.", cx, y0 + 88, DIM);
        for (int i = 0; i < Math.min(3, l.size()); i++) { String n = l.get(i).name(); int y = y0 + 86 + i * 42; cards.add(new int[]{cx, y, cw, 40});
            java.util.function.Supplier<Team.Mate> m = () -> Team.mates.stream().filter(x -> x.name().equals(n)).findFirst().orElse(null);
            live(() -> n + (m.get() == null ? ", gone" : ", Vanta " + m.get().version() + (m.get().from(p) > 1e8 ? ", in another dimension" : ", " + (int) m.get().from(p) + " blocks away")), cx + 7, y + 5, TEXT);
            live(() -> m.get() == null ? "" : m.get().doing(), cx + 7, y + 17, 0xFFFFD080);
            int x = cx + cw - 263; String[][] b = {{"Follow", "say follow me", "Comes along with you: fights, picks up what's lying around, and takes it home when its bag is full."}, {"Start", "start", "Starts working on its list."}, {"Stop", "stop", "Stops what it's doing."}, {"Home", "home", "Comes home."}, {"My list", "", "Gives it the same blocks to collect as you."}};
            for (String[] c : b) { action(c[0], x, y + 19, c[0].length() > 5 ? 56 : 48, false, c[2], () -> { if (c[1].isEmpty()) Team.sendList(n); else Team.send(n, c[1]); said = "Told " + n + "."; }); x += 51; } }
    }
    private static boolean handy;
    private void settings() {
        action(handy ? "Back" : "Small helpers", cx + cw - 90, y0 + 5, 90, false, handy ? null : "For when you play yourself.", () -> { handy = !handy; rebuildWidgets(); });
        if (handy) { toggle(0, 0, "Offer my things back", "After you died: a button in chat that sends it back to pick up what you lost.", Fighter.LOST); label("In chat: \"vanta get my stuff\" and \"vanta again\", which repeats your last order.", cx, y0 + 54, DIM); return; }
        add(new Flat(col(0), y0 + 26, half(), 18, 2, () -> "Fight\t" + switch (Fighter.MODE.get()) { case AUTO -> "With Baritone"; case ON -> "Always"; case OFF -> "Never"; }, () -> false,
            d -> Fighter.put(Fighter.MODE, Fighter.Mode.values()[Math.floorMod(Fighter.MODE.get().ordinal() + d, 3)])), "With Baritone: fights only while it's working. Always: fights while you play too, and eats or puts a totem on when you're badly hurt. After Stop it guards you for half a minute, unless you move.");
        toggle(1, 0, "Impossible parkour", "Big jumps, walking up full blocks, no fall damage, and saving itself from lava and the void. Only for servers that allow it.", Fighter.PARKOUR);
        toggle(0, 1, "Fullbright", "See in the dark.", Fighter.BRIGHT);
        toggle(0, 2, "Throw out rubbish", "Common stone, dirt, gravel and whatever you mark in Items. Keeps 128 blocks for building.", Fighter.JUNK);
        number(1, 2, "Search further", "How far to look when nothing is left nearby, in steps of 80 blocks.", Fighter.MAX_HOPS, 4, 0, 200);
        toggle(0, 3, "Fix stuck Baritone", "Works out why Baritone stopped moving, tells you, and tries to fix it.", Fighter.UNSTICK);
        toggle(1, 3, "Learn modded blocks", "Tells Baritone that huge lily pads, pipes and machines are solid, and not to break machines.", Fighter.BLOCKS);
        toggle(1, 1, "Find or build chests", "When your chests are full: uses any chest or barrel within 8 blocks of home, then crafts and places a new one if you have wood.", Fighter.NEARBY);
        toggle(0, 5, "Unload for #mine", "When you typed a Baritone mine command yourself and the bag is full: unloads at home and goes back.", Fighter.UNLOAD);
        toggle(1, 5, "Suggest things", "A few seconds after you join a world, offers one or two things to do in chat.", Fighter.SUGGEST);
        toggle(0, 4, "Show status", "The line in the corner.", Fighter.HUD);
        toggle(1, 4, "Log out on arrival", "When a trip to a waypoint ends.", Fighter.ARRIVE_LOGOUT);
        toggle(0, 6, "Swim", "Swims properly over longer stretches of water and comes up for air, instead of paddling along on top.", Fighter.SWIM);
        toggle(1, 6, "Use my local AI", "When you write \"vanta ...\" in chat and it doesn't understand, it asks the AI on your own PC (Ollama). Nothing goes to the internet.", Fighter.AI); Brain.look();
        toggle(0, 7, "AI solves problems", "When it's stuck, keeps getting hurt or is about to give up, it asks your own AI what to try next. The AI can only pick from a list of steps that are possible right then.", Fighter.AI_SOLVE);
        number(1, 7, "Picture every (min)", "Every so many minutes the AI on your PC compares a small picture of the world with good examples. Pictures stay in the vanta folder. Put your own examples into pictures/reference, such as mine1.png or build1.png.", Fighter.LOOK, 1, 0, 120);
        live(() -> "Baritone: " + BaritoneLink.kind() + "    Local AI: " + Brain.status, cx, y0 + 196, DIM);
        label("JourneyMap: " + (Waypoints.installed() ? "found" : "not found") + "    Kills: " + Fighter.kills + "    Server speed: " + Math.round(Lag.speed * 100) + "%", cx, y0 + 207, DIM);
        if (!Unstick.last.isEmpty()) label(font.plainSubstrByWidth("Last stuck: " + Unstick.last, cw), cx, y0 + 218, 0xFFFFD080);
    }

    @Override protected void rebuildWidgets() { icons.clear(); hovers.clear(); super.rebuildWidgets(); }
    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        if (minecraft.level == null) { g.fillGradient(0, 0, width, height, 0xFF07060B, 0xFF120D1D); Logo.embers(g, 0, 0, width, height, (System.nanoTime() - opened) / 1e9f, 46, 1); }
        else renderTransparentBackground(g);
        float now = (System.nanoTime() - opened) / 1e9f, in = ease(now / 0.35f), size = 62f / Logo.TW, turn = ease((System.nanoTime() - turned) / 1e9f / 0.3f); g.pose().pushPose(); if (in < 1) { float z = 0.94f + 0.06f * in; g.pose().translate(width / 2f, height / 2f, 0); g.pose().scale(z, z, 1); g.pose().translate(-width / 2f, -height / 2f, 0); }
        for (int i = 1; i <= 7; i++) g.fill(x0 - i, y0 - i, x0 + w + i, y0 + h + i, (int) (26 * in * (1 - i / 8f)) << 24 | 0x1A0B33); // a soft shadow
        round(g, x0, y0, w, h, 0xF6171425, BG); g.fillGradient(x0, y0 + 1, x0 + SIDEW, y0 + h - 1, 0xFF13101F, SIDE); g.fillGradient(x0 + SIDEW, y0, x0 + SIDEW + 1, y0 + h, 0x809B5CFF, 0x109B5CFF);
        g.fillGradient(x0 + SIDEW + 1, y0, x0 + w, y0 + 24, 0x2A9B5CFF, 0x009B5CFF); g.fill(x0 + 1, y0, x0 + w - 1, y0 + 1, ACCENT); float run = now * 0.22f % 1; for (int i = 0; i < 60; i++) { int a = x0 + 1 + (int) ((w - 2) * ((run + i / 400f) % 1)); g.fill(a, y0, a + 2, y0 + 1, (int) (255 * Mth.sin(i / 60f * 3.14f)) << 24 | 0xE8D8FF); }
        g.enableScissor(x0, y0, x0 + w, y0 + h); Logo.embers(g, x0, y0, SIDEW, h, now, 9, 0.55f); Logo.embers(g, x0 + SIDEW, y0 + h - 70, w - SIDEW, 70, now, 7, 0.28f); g.disableScissor();
        Logo.menu(g, x0 + 11, y0 + 8, size, now); if (!crumb.isEmpty()) { g.pose().pushPose(); g.pose().translate(cx, y0 + 4, 0); g.pose().scale(0.6f, 0.6f, 1); g.drawString(font, crumb.toUpperCase(Locale.ROOT), 0, 0, 0xFFB58CFF, false); g.pose().popPose(); }
        if (stage) { g.fill(cx, y0 + 26, cx + cw, y0 + h - 40, 0xFF08070D); g.enableScissor(cx, y0 + 26, cx + cw, y0 + h - 40); Logo.embers(g, cx, y0 + 26, cw, h - 66, now0(), 26, 1); Logo.show(g, cx + cw / 2f, y0 + 26 + (h - 66) * 0.46f, cw * 0.7f / Logo.W, now0()); g.disableScissor(); }
        for (int[] c : cards) { int d = Math.round(slide(c[1])); round(g, c[0] + d, c[1], c[2], c[3], 0xFF211E2E, 0xFF171521); g.fill(c[0] + d + 1, c[1], c[0] + d + c[2] - 1, c[1] + 1, 0x12FFFFFF); }
        for (int[] q : plots) g.fill(q[0], q[1], q[0] + q[2], q[1] + q[2], 0x14FFFFFF);
        if (framed != null) { g.fill(cx - 1, y0 + 49, cx + Houses.PW + 1, y0 + 51 + Houses.PH, CARD); g.blit(framed.picture(), cx, y0 + 50, 0, 0, Houses.PW, Houses.PH, Houses.PW, Houses.PH); }
        super.render(g, mx, my, dt);
        for (Tag t : tags) { g.pose().pushPose(); g.pose().translate(t.right - font.width(t.text) * 0.75f, t.y + 1, 0); g.pose().scale(0.75f, 0.75f, 1); g.drawString(font, t.text, 0, 0, 0xFF6F6A85, false); g.pose().popPose(); }
        if (waitFor && Craft.nowReady()) { waitFor = false; rebuildWidgets(); }
        for (Label l : labels) { // never into the button next to it: smaller letters first, then cut off
            String s = l.text.get(); if (s.isEmpty()) continue; int end = x0 + w - 4;
            for (var c : children()) if (c instanceof AbstractWidget b && b.visible && b.getX() > l.x && b.getX() - 3 < end && b.getY() < l.y + 8 && b.getY() + b.getHeight() > l.y) end = b.getX() - 3;
            int room = Math.max(10, end - l.x), wide = font.width(s); float z = wide <= room ? 1 : Math.max(0.7f, room / (float) wide); if (wide * z > room + 1) s = font.plainSubstrByWidth(s, (int) (room / z) - 6) + "...";
            float d = l.y < y0 + 20 ? 0 : slide(l.y); g.pose().pushPose(); g.pose().translate(l.x + d, l.y + 4 * (1 - z), 0); g.pose().scale(z, z, 1); g.drawString(font, s, 0, 0, l.color, false); g.pose().popPose();
        }
        for (Icon i : icons) try { g.renderItem(i.s, i.x + Math.round(slide(i.y)), i.y); } catch (RuntimeException | LinkageError e) { icons.remove(i); Report.crashed(e); break; }
        if (bars != null) bars.accept(g); if (turn < 1) { g.pose().pushPose(); g.pose().translate(0, 0, 300); g.fill(x0 + SIDEW + 1, y0 + 24, x0 + w - 1, y0 + h - 1, mix(0xFF100F17, 0x00100F17, turn)); g.pose().popPose(); } g.pose().popPose();
        for (Hover v : hovers) if (mx > cx && mx < cx + cw && my >= v.y && my < v.y + 11) g.renderTooltip(font, font.split(Component.literal(v.text), 260), mx, my);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && getFocused() instanceof EditBox b && numbers.contains(b)) { setFocused(null); settle(); return true; }
        // the key that opens the menu closes it too, all the way back to the game
        if (Fighter.MENU.matches(key, scan) && !(getFocused() instanceof EditBox b && !b.getValue().isEmpty())) { if (minecraft.level != null) minecraft.setScreen(null); else onClose(); return true; }
        if (key == 256 && (picking || MenuScreen.mods || potting || boxing || hinting || !side(tab)) && canGoBack()) { back(); return true; } // out of the inner page first
        return super.keyPressed(key, scan, mods);
    }
    /** The game now draws a blurred background from super.render, which would cover the panel. render() draws its own. */
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float dt) { }
    @Override public void tick() { settled(); if (hold != null && ++held > 8) hold.run(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
