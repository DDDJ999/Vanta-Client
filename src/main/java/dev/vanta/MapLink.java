package dev.vanta;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.ModList;

/** Vanta on JourneyMap's big map: go or work where you right-click, and a button for what it marks. Uses JourneyMap's own way for mods to add things, and does nothing without it. */
final class MapLink {
    static boolean linked; private static final String API = "journeymap.api.v2.client.";
    private static void hear(String field, Consumer<Object> c) throws ReflectiveOperationException {
        Object event = Class.forName("journeymap.api.v2.common.event.ClientEventRegistry").getField(field).get(null);
        Class.forName("journeymap.api.v2.common.event.impl.Event").getMethod("subscribe", String.class, Consumer.class).invoke(event, "vanta", c);
    }
    static void hook() {
        if (!ModList.get().isLoaded("journeymap")) return;
        try {
            hear("FULLSCREEN_POPUP_MENU_EVENT", e -> safely(() -> menu(e)));
            hear("ADDON_BUTTON_DISPLAY_EVENT", e -> safely(() -> button(e)));
            linked = true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { RunLog.add("This JourneyMap has no room for map buttons: " + e.getClass().getSimpleName()); }
    }
    private interface Work { void run() throws ReflectiveOperationException; }
    private static void safely(Work w) { try { w.run(); } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { if (linked) RunLog.add("JourneyMap didn't take Vanta's buttons: " + e); linked = false; } }

    private static Object call(Object o, String type, String name, Object... a) throws ReflectiveOperationException { for (Method m : Class.forName(API + type).getMethods()) if (m.getName().equals(name) && m.getParameterCount() == a.length) return m.invoke(o, a); throw new NoSuchMethodException(name); }
    private static Object act(String type, Consumer<Object> c) throws ReflectiveOperationException {
        Class<?> t = Class.forName(API + type);
        return Proxy.newProxyInstance(t.getClassLoader(), new Class<?>[]{t}, (self, m, a) -> switch (m.getName()) { case "doAction" -> { try { c.accept(a[0]); } catch (RuntimeException e) { Report.crashed(e); } yield null; } case "equals" -> self == a[0]; case "hashCode" -> System.identityHashCode(self); case "toString" -> "Vanta"; default -> null; });
    }
    private static void item(Object menu, String label, Consumer<BlockPos> c) throws ReflectiveOperationException { call(menu, "fullscreen.ModPopupMenu", "addMenuItem", label, act("fullscreen.ModPopupMenu$Action", b -> Minecraft.getInstance().execute(() -> { Minecraft.getInstance().setScreen(null); c.accept((BlockPos) b); }))); }
    private static void menu(Object e) throws ReflectiveOperationException {
        Object m = call(e, "event.PopupMenuEvent", "getPopupMenu");
        item(m, "Vanta: go here", MapLink::go);
        Object more = call(m, "fullscreen.ModPopupMenu", "createSubItemList", "Vanta: more");
        item(more, "Mine here", b -> then(b, "mine", Shift::start));
        item(more, "Look for loot here", b -> then(b, "look for loot", Shift::startLoot));
        item(more, "Stay away from here", b -> { var p = Minecraft.getInstance().player; if (p == null) return; Home.Spot s = new Home.Spot(p.level().dimension().location().toString(), ground(b)); Trouble.hear(s); Waypoints.save("Vanta danger", s, 0xFF4040); Fighter.say("I'll stay away from there for an hour."); });
        item(more, "What to show on the map", b -> settings());
    }
    private static final net.minecraft.resources.ResourceLocation ICON = net.minecraft.resources.ResourceLocation.parse("vanta:textures/gui/vanta_button.png");
    private static void button(Object e) throws ReflectiveOperationException {
        Object d = call(e, "event.FullscreenDisplayEvent", "getThemeButtonDisplay");
        for (Method m : Class.forName(API + "fullscreen.ThemeButtonDisplay").getMethods()) if (m.getName().equals("addThemeButton") && m.getParameterCount() == 3 && m.getParameterTypes()[1] == net.minecraft.resources.ResourceLocation.class) { m.invoke(d, "Vanta", ICON, act("fullscreen.IThemeButton$Action", b -> settings())); return; }
    }
    static void settings() { MenuScreen.show("map"); Minecraft.getInstance().setScreen(new MenuScreen(null)); }

    /** The height only counts where the land has loaded. */
    private static BlockPos ground(BlockPos b) {
        var p = Minecraft.getInstance().player; if (!p.level().hasChunk(b.getX() >> 4, b.getZ() >> 4)) return new BlockPos(b.getX(), p.getBlockY(), b.getZ());
        return p.level().dimensionType().hasCeiling() ? new BlockPos(b.getX(), p.getBlockY(), b.getZ()) : p.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b);
    }
    static void go(BlockPos b) {
        var p = Minecraft.getInstance().player; if (p == null) return;
        if (Shift.on) Shift.stop("Stopped, to go where you clicked.");
        BlockPos g = ground(b); Trip.start(new Waypoints.Point(g.getX() + ", " + g.getZ(), g, Set.of(p.level().dimension().location().toString()))); Trip.anyHeight = true;
    }
    private static void then(BlockPos b, String what, Runnable r) { go(b); if (Trip.on()) { Trip.after = r; Fighter.say("I'll " + what + " once I'm there."); } }

    // ---------------------------------------------------------------- what's on the map

    /** The switch for a marker of this name, or null for one the player asked for. */
    static net.neoforged.neoforge.common.ModConfigSpec.BooleanValue kind(String n) {
        return n.matches("Later: .* (\\d+|-?\\d+, -?\\d+, -?\\d+)") ? Fighter.MAP_LATER : n.matches("Spawner -?\\d+, -?\\d+, -?\\d+") ? Fighter.MAP_SPAWNER : n.matches("Base -?\\d+, -?\\d+") ? Fighter.FIND_MARK : switch (n) { case "Vanta home" -> Fighter.MAP_HOME; case "Vanta work spot" -> Fighter.MAP_WORK; case "Vanta danger" -> Fighter.MAP_DANGER; case "Vanta died here" -> Fighter.MAP_DIED; case "Vanta build" -> Fighter.MAP_WORK; default -> null; };
    }
    static boolean wanted(String n) { var v = kind(n); return v == null || v.get(); }
    /** Takes off every marker whose switch is off. */
    static int tidy() { if (!Fighter.MAP_LATER.get()) for (Waypoints.Point w : Waypoints.all()) if (kind(w.name()) == Fighter.MAP_LATER) for (String d : w.dims()) Find.later(new Home.Spot(d, w.pos()), w.name().substring(7).replaceAll(" (\\d+|-?\\d+, -?\\d+, -?\\d+)$", "")); return Waypoints.remove(n -> !wanted(n)); }
    private static String where = ""; private static int wait;
    /** Clears up old markers once after joining. */
    static void tick() { String w = Home.where(); if (w == null) return; if (!w.equals(where)) { where = w; wait = 200; } if (wait > 0 && --wait == 0) { int n = tidy(); if (n > 0) RunLog.add("Took " + n + " old markers off the map"); } }
}
