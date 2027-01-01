package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** The Vanta button on the title screen and the pause screen, custom title screens included. */
final class Door extends AbstractButton {
    static final int WIDE = 72, TALL = 20;
    private final Screen from; private final long born = System.nanoTime(); private float hover;
    private Door(int x, int y, Screen from) { super(x, y, WIDE, TALL, Component.literal("Vanta")); this.from = from; setTooltip(Tooltip.create(Component.literal("Open Vanta (Right Shift)"))); }

    static boolean host(Screen s) { String n = s.getClass().getName().toLowerCase(java.util.Locale.ROOT); return s instanceof TitleScreen || s instanceof PauseScreen || n.contains("packmenu") && n.endsWith("extendedmenuscreen"); }
    static void add(ScreenEvent.Init.Post e) {
        Screen s = e.getScreen();
        if (!host(s)) return;
        // the first corner that nothing else is using
        int m = 6; int[][] spots = {{s.width - WIDE - m, m}, {m, m}, {s.width - WIDE - m, s.height - TALL - 16}, {m, s.height - TALL - 16}, {(s.width - WIDE) / 2, m}};
        for (int[] at : spots) {
            boolean free = true;
            for (var c : e.getListenersList()) if (c instanceof AbstractWidget w && w.getX() < at[0] + WIDE + 2 && w.getX() + w.getWidth() > at[0] - 2 && w.getY() < at[1] + TALL + 2 && w.getY() + w.getHeight() > at[1] - 2) free = false;
            if (free) { e.addListener(new Door(at[0], at[1], s)); return; }
        }
        e.addListener(new Door(spots[0][0], spots[0][1], s));
    }
    @Override public void onPress() { MenuScreen.show("work"); Minecraft.getInstance().setScreen(new MenuScreen(from)); }
    @Override protected void renderWidget(GuiGraphics g, int mx, int my, float dt) {
        try {
            float t = (System.nanoTime() - born) / 1e9f;
            hover = Mth.clamp(hover + (isHoveredOrFocused() ? 0.12f : -0.08f), 0, 1);
            int x = getX(), y = getY(), edge = (int) (90 + 165 * hover) << 24 | 0x9B5CFF;
            g.fill(x, y, x + width, y + height, 0xE00C0B12);
            g.fill(x, y, x + width, y + 1, edge); g.fill(x, y + height - 1, x + width, y + height, edge); g.fill(x, y, x + 1, y + height, edge); g.fill(x + width - 1, y, x + width, y + height, edge);
            float s = (width - 14) / Logo.TW;
            g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
            Logo.menu(g, x + 7, y + (height - Logo.TH * s) / 2, s, t);
            g.disableScissor();
        } catch (RuntimeException | LinkageError e) { visible = false; Report.crashed(e); }
    }
    @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput n) { defaultButtonNarrationText(n); }
}
