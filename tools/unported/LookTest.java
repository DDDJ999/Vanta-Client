package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: the title screen, its button, and the menu outside a world. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class LookTest {
    static int t; static long at; static int shot; static final double[] WHEN = {0.7, 1.5, 2.6, 3.3, 4.2, 4.85, 5.3, 6.8, 9.5};
    @SubscribeEvent public static void tick(TickEvent.RenderTickEvent e) {
        if (!ShiftTest.KIND.equals("look")) return;
        Minecraft mc = Minecraft.getInstance(); if (mc.getOverlay() != null || mc.screen == null) return;
        if (mc.screen instanceof AccessibilityOnboardingScreen) { mc.setScreen(new TitleScreen()); return; }
        if (t++ == 0) at = System.nanoTime();
        double s = (System.nanoTime() - at) / 1e9;
        if (shot == 0 && s > 6) { ShiftTest.shot("l_title"); boolean b = mc.screen.children().stream().anyMatch(c -> c instanceof Door); PackTest.check(b, "button on " + mc.screen.getClass().getName()); for (var c : java.util.List.copyOf(mc.screen.children())) if (c instanceof Door d) d.onPress(); shot = 1; at = System.nanoTime(); }
        else if (shot > 0 && shot <= WHEN.length && s > WHEN[shot - 1]) ShiftTest.shot("l_" + shot++);
        else if (shot == 10) { shot++; ShiftTest.log("fps " + mc.fpsString); for (String n : new String[]{"Log", "Blocks", "Rules", "Travel", "Safety", "Mobs", "Settings"}) { MenuScreen.show(n); mc.setScreen(new MenuScreen(new TitleScreen())); } MenuScreen.show("blocks"); mc.setScreen(new MenuScreen(new TitleScreen())); at = System.nanoTime(); }
        else if (shot == 11 && s > 1.5) { ShiftTest.shot("l_blocks"); PackTest.check(Report.crashes == 0, "every tab opens outside a world"); shot++; at = System.nanoTime(); mc.setScreen(new Screen(net.minecraft.network.chat.Component.empty()) { @Override public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float dt) { g.fill(0, 0, width, height, 0xFF40603A); float q = (System.nanoTime() - at) / 1e9f; Logo.menu(g, 20, 20, 4, q); Logo.quiet(g, 20, 120, 2, q, 0x9B5CFF, 1); Logo.quiet(g, 200, 120, 2 / 3f, q, 0x9B5CFF, 1); } }); }
        else if (shot >= 12 && shot < 21 && s > new double[]{0.15, 0.3, 0.45, 0.6, 0.75, 0.9, 1.1, 3.1, 5.5}[shot - 12]) ShiftTest.shot("m_" + (shot++ - 12));
        else if (shot == 21 && s > 7) ShiftTest.done();
    }
}
