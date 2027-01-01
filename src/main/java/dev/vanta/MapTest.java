package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: the buttons on the JourneyMap map. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class MapTest {
    static int t = -1, at; static boolean made; static BlockPos o, to; static net.minecraft.client.gui.screens.Screen map; static int px, py; static net.minecraft.client.gui.components.AbstractWidget go;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run2() { Minecraft.getInstance().getSingleplayerServer().execute(() -> l().players().get(0).teleportTo(o.getX() + 70.5, o.getY(), o.getZ() + 0.5)); }
    static long marks(String s) { return Waypoints.all().stream().filter(w -> w.name().startsWith(s)).count(); }
    static void full() throws Exception { Class<?> c = Class.forName("journeymap.client.ui.UIManager"); c.getMethod("getOrOpenFullscreenMap").invoke(c.getField("INSTANCE").get(null)); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("map")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("j" + System.currentTimeMillis(), new LevelSettings("j", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; var w = mc.getWindow();
        try {
            if (t == 60) { o = p.blockPosition(); Home.here(p); check(MapLink.linked, "JourneyMap takes the buttons"); var d = p.level().dimension().location().toString(); Waypoints.save("Vanta danger", new Home.Spot(d, o.offset(9, 0, 9)), 0xFF4040); Fighter.put(Fighter.MAP_LATER, true); for (int i = 0; i < 5; i++) Waypoints.save("Later: Arcane Debris " + i, new Home.Spot(d, o.offset(20 + i * 8, 0, 9)), 0xFFC040); Waypoints.save("My own place", new Home.Spot(d, o.offset(0, 0, 30)), 0xFFFFFF); }
            if (t == 80) { check(marks("Later: ") == 5, "old markers are there: " + marks("Later: ")); Fighter.put(Fighter.MAP_LATER, false); }
            if (t == 330) check(marks("Later: ") == 0 && marks("My own place") == 1 && marks("Vanta danger") == 1 && marks("Vanta home") == 1, "cleaned up its own old ones and nothing else: " + Waypoints.all().stream().map(Waypoints.Point::name).toList());
            if (t == 335) run2(); if (t == 340) full(); if (t == 380) mc.setScreen(null); if (t == 390) full();
            if (t == 420) { map = mc.screen; ShiftTest.log("screen " + map); px = w.getGuiScaledWidth() / 2 - 50; py = w.getGuiScaledHeight() / 2 - 20; map.mouseMoved(px, py); org.lwjgl.glfw.GLFW.glfwSetCursorPos(w.getWindow(), px * w.getGuiScale(), py * w.getGuiScale()); }
            if (t == 440) { ShiftTest.shot("j_menu"); for (var f : map.getClass().getFields()) if (f.getName().equals("popupMenu")) { Object m = f.get(map); for (Class<?> c = m.getClass(); c != Object.class; c = c.getSuperclass()) for (var g : c.getDeclaredFields()) if (List.class.isAssignableFrom(g.getType())) { g.setAccessible(true); for (Object b : (List<?>) g.get(m)) if (b instanceof net.minecraft.client.gui.components.AbstractWidget a) if (a.getMessage().getString().equals("Vanta: go here")) { go = a; px = a.getX() + 20; py = a.getY() + 5; org.lwjgl.glfw.GLFW.glfwSetCursorPos(w.getWindow(), px * w.getGuiScale(), py * w.getGuiScale()); } else ShiftTest.log("item '" + a.getMessage().getString() + "' " + a.getX() + " " + a.getY() + " " + a.getWidth() + " " + a.getHeight()); } }
                for (var c : map.children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget a && a.getMessage().getString().contains("Vanta")) { ShiftTest.log("child '" + a.getMessage().getString() + "' " + a.getX() + " " + a.getY() + " " + a.getWidth() + " " + a.getHeight()); if (a.getMessage().getString().contains("go here")) { px = a.getX() + 8; py = a.getY() + 5; org.lwjgl.glfw.GLFW.glfwSetCursorPos(w.getWindow(), px * w.getGuiScale(), py * w.getGuiScale()); } } }
            if (t >= 421 && t <= 430 || t >= 446 && t <= 454) { var h = mc.mouseHandler; for (String n : new String[]{"xpos", "ypos"}) { var f = net.minecraft.client.MouseHandler.class.getDeclaredField(n); f.setAccessible(true); f.setDouble(h, (n.equals("xpos") ? px : py) * w.getGuiScale()); } }
            if (t == 425 || t == 427 || t == 450 || t == 452) { var m = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onPress", long.class, int.class, int.class, int.class); m.setAccessible(true); ShiftTest.log("real click on " + mc.screen + " at " + px + " " + py); m.invoke(mc.mouseHandler, w.getWindow(), t < 440 ? 1 : 0, t == 425 || t == 450 ? 1 : 0, 0); }
            if (t == 470) { check(Trip.on(), "clicked it, and it's walking: " + (Trip.goal == null ? "no" : Trip.goal.name())); if (!Trip.on()) { mc.setScreen(null); MapLink.go(o.offset(120, 0, 10)); } to = Trip.goal.pos(); }
            if (t > 480 && t < 1500 && !Trip.on()) { check(Math.hypot(p.getX() - to.getX(), p.getZ() - to.getZ()) < 5, "arrived where the click was"); t = 1500; MapLink.go(new BlockPos(o.getX() + 400, 64, o.getZ())); check(Trip.on(), "heads for land that isn't loaded"); }
            if (t == 1700) { check(Trip.on() && p.getX() > to.getX() + 20, "and is on its way, x " + p.getBlockX()); Trip.cancel(false); MapLink.settings(); }
            if (t == 1715) ShiftTest.shot("j_settings");
            if (t == 1720) { mc.setScreen(null); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); }
        } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
