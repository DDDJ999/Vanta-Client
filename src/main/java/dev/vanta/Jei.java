package dev.vanta;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Recipe;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A small V next to every recipe on JEI's page: hands exactly that recipe to Vanta. JEI has no place for such a button, so it's drawn on top, and without JEI nothing happens. */
final class Jei {
    private static final int SIZE = 13;
    private record Spot(int x, int y, Item item, ResourceLocation id, boolean can) { boolean on(double mx, double my) { return mx >= x && my >= y && mx < x + SIZE && my < y + SIZE; } }
    private static List<Spot> spots = List.of(); private static boolean broken;
    static void hook() {
        if (!net.neoforged.fml.ModList.get().isLoaded("jei")) return;
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post e) -> { if (mine(e.getScreen())) draw(e.getGuiGraphics(), e.getScreen(), e.getMouseX(), e.getMouseY()); });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.MouseButtonPressed.Pre e) -> { if (e.getButton() == 0 && mine(e.getScreen())) for (Spot s : spots) if (s.on(e.getMouseX(), e.getMouseY())) { e.setCanceled(true); press(s); return; } });
    }
    private static boolean mine(Screen s) { return !broken && s != null && s.getClass().getName().equals("mezz.jei.gui.recipes.RecipesGui") && Craft.ready(); }
    private static Object get(Object o, String f) throws ReflectiveOperationException { Field x = o.getClass().getDeclaredField(f); x.setAccessible(true); return x.get(o); }
    private static Object call(Object o, Class<?> c, String m) throws ReflectiveOperationException { return c.getMethod(m).invoke(o); }
    private static List<Spot> look(Screen s) throws ReflectiveOperationException {
        List<Spot> l = new ArrayList<>(); Class<?> api = Class.forName("mezz.jei.api.gui.IRecipeLayoutDrawable");
        for (Object o : (List<?>) get(get(s, "layouts"), "recipeLayoutsWithButtons")) {
            Object lay = get(o, "recipeLayout"); if (!(call(lay, api, "getRecipe") instanceof net.minecraft.world.item.crafting.RecipeHolder<?> held)) continue; Recipe<?> r = held.value(); Craft.Way w = Craft.way(held.id());
            Rect2i box = (Rect2i) call(lay, api, "getRectWithBorder"); boolean low = box.getHeight() < 3 * SIZE + 2; // two buttons of JEI's own stand at the bottom of that column
            Item out = w != null ? w.out() : r.getResultItem(Minecraft.getInstance().level.registryAccess()).getItem(); if (out == net.minecraft.world.item.Items.AIR) continue;
            l.add(new Spot(box.getX() + box.getWidth() + (low ? 4 + SIZE : 3), low ? box.getY() + box.getHeight() - SIZE : box.getY(), out, held.id(), w != null));
        }
        return l;
    }
    private static void draw(GuiGraphics g, Screen s, int mx, int my) {
        try { spots = look(s); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { broken = true; spots = List.of(); RunLog.add("This JEI is built differently, so there's no Vanta button on its pages: " + e); return; }
        Font f = Minecraft.getInstance().font; g.pose().pushPose(); g.pose().translate(0, 0, 200);
        for (Spot b : spots) { boolean over = b.on(mx, my); g.fill(b.x, b.y, b.x + SIZE, b.y + SIZE, b.can ? over ? 0xFFB58CFF : 0xFF7C4DFF : 0xFF55555F); g.fill(b.x + 1, b.y + 1, b.x + SIZE - 1, b.y + SIZE - 1, b.can ? over ? 0xFF3A2A66 : 0xFF1B1428 : 0xFF2A2A30); g.drawString(f, "V", b.x + 4, b.y + 3, b.can ? 0xFFE9DDFF : 0xFF8A8A94, false); }
        for (Spot b : spots) if (b.on(mx, my)) g.renderTooltip(f, Component.literal(b.can ? "Make with Vanta" : "Vanta can't use this machine yet"), mx, my); g.pose().popPose();
    }
    private static void press(Spot s) { if (!s.can) { Fighter.say("I can't use that machine yet, so I can't make " + Craft.name(s.item) + " that way."); return; } Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f)); MenuScreen.make(s.item, s.id); }
    static int shown() { return spots.size(); }
}
