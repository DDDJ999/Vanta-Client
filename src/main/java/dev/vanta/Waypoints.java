package dev.vanta;

import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Reads JourneyMap's waypoints. Works with 5.x (what ATM9 ships) and 6.x, and copes with it being absent. */
final class Waypoints {
    record Point(String name, BlockPos pos, Set<String> dims) {
        boolean here() {
            var l = Minecraft.getInstance().level;
            return l != null && (dims.isEmpty() || dims.contains(l.dimension().location().toString()));
        }
        int distance() {
            var p = Minecraft.getInstance().player;
            return p == null ? 0 : (int) Math.hypot(p.getX() - pos.getX(), p.getZ() - pos.getZ());
        }
    }

    static String problem = "";

    static boolean installed() { return net.neoforged.fml.ModList.get().isLoaded("journeymap"); }

    static List<Point> all() {
        List<Point> out = new ArrayList<>();
        problem = "";
        if (!installed()) { problem = "JourneyMap isn't installed."; return out; }
        try {
            Object store;
            Class<?> c;
            try {
                c = Class.forName("journeymap.client.waypoint.WaypointStore");
                store = c.getField("INSTANCE").get(null);
            } catch (ClassNotFoundException | NoSuchFieldException e) {
                c = Class.forName("journeymap.common.waypoint.WaypointStore");
                store = c.getMethod("getInstance").invoke(null);
            }
            for (Object w : new ArrayList<>((Collection<?>) c.getMethod("getAll").invoke(store))) {
                Set<String> dims = new TreeSet<>();
                if (get(w, "getDimensions") instanceof Collection<?> d) for (Object o : d) dims.add(String.valueOf(o));
                out.add(new Point(String.valueOf(get(w, "getName")), new BlockPos((Integer) get(w, "getX"), (Integer) get(w, "getY"), (Integer) get(w, "getZ")), dims));
            }
        } catch (Throwable t) { problem = "I couldn't read JourneyMap's waypoints (" + t.getClass().getSimpleName() + ")."; }
        out.sort(Comparator.comparing((Point p) -> !p.here()).thenComparingInt(Point::distance));
        return out;
    }

    /** Saves a waypoint, replacing an older one of the same name. Does nothing without JourneyMap. */
    static boolean save(String name, Home.Spot at, int color) { if (!MapLink.wanted(name)) return false; long t = System.nanoTime(); try { return keep(name, at, color); } finally { Cost.part("saving a JourneyMap marker", t); } }
    /** Takes off the markers whose name fits. Returns how many. */
    static int remove(java.util.function.Predicate<String> no) {
        if (!installed()) return 0; int k = 0;
        try {
            Object store; Class<?> c; boolean old = true;
            try { c = Class.forName("journeymap.client.waypoint.WaypointStore"); store = c.getField("INSTANCE").get(null); }
            catch (ClassNotFoundException | NoSuchFieldException e) { c = Class.forName("journeymap.common.waypoint.WaypointStore"); store = c.getMethod("getInstance").invoke(null); old = false; }
            Method remove = null, save = null; for (Method m : c.getMethods()) { if (m.getParameterCount() != (old ? 2 : 3)) continue; if (m.getName().equals("save")) save = m; if (m.getName().equals("remove") && (old || !m.getParameterTypes()[0].getSimpleName().equals("WaypointGroup"))) remove = m; }
            Object scope = old ? null : save.getParameterTypes()[2].getMethod("self").invoke(null);
            for (Object w : new ArrayList<>((Collection<?>) c.getMethod("getAll").invoke(store))) if (no.test(String.valueOf(get(w, "getName")))) { if (old) remove.invoke(store, w, true); else remove.invoke(store, w, true, scope); k++; }
        } catch (Throwable t) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't take markers off the map", t); }
        return k;
    }
    private static boolean keep(String name, Home.Spot at, int color) {
        if (!installed()) return false;
        try {
            Object store; Class<?> c; boolean old = true;
            try { c = Class.forName("journeymap.client.waypoint.WaypointStore"); store = c.getField("INSTANCE").get(null); }
            catch (ClassNotFoundException | NoSuchFieldException e) { c = Class.forName("journeymap.common.waypoint.WaypointStore"); store = c.getMethod("getInstance").invoke(null); old = false; }
            Object scope = null;
            Method save = null, remove = null;
            for (Method m : c.getMethods()) {
                int n = m.getParameterCount();
                if (n != (old ? 2 : 3)) continue;
                if (m.getName().equals("save")) save = m;
                if (m.getName().equals("remove") && (old || !m.getParameterTypes()[0].getSimpleName().equals("WaypointGroup"))) remove = m;
            }
            if (!old) scope = save.getParameterTypes()[2].getMethod("self").invoke(null);
            for (Object w : new ArrayList<>((Collection<?>) c.getMethod("getAll").invoke(store))) if (name.equals(String.valueOf(get(w, "getName")))) { if (old) remove.invoke(store, w, true); else remove.invoke(store, w, true, scope); }
            Object wp = null;
            if (old) {
                Class<?> w = Class.forName("journeymap.client.waypoint.Waypoint"), ty = Class.forName("journeymap.client.waypoint.Waypoint$Type");
                wp = w.getConstructor(String.class, BlockPos.class, java.awt.Color.class, ty, String.class, boolean.class)
                    .newInstance(name, at.pos(), new java.awt.Color(color), ty.getEnumConstants()[0], at.dim(), true);
                save.invoke(store, wp, true);
            } else {
                for (Method m : Class.forName("journeymap.api.v2.common.waypoint.WaypointFactory").getMethods()) if (m.getName().equals("createWaypoint") && m.getParameterCount() == 5 && m.getParameterTypes()[3] == String.class) {
                    Object[] a = new Object[5]; int str = 0;
                    for (int i = 0; i < 5; i++) { Class<?> t = m.getParameterTypes()[i]; a[i] = t == String.class ? new String[]{"journeymap", name, at.dim()}[str++] : t == BlockPos.class ? at.pos() : t == boolean.class ? (Object) true : null; }
                    wp = m.invoke(null, a);
                    break;
                }
                try { wp.getClass().getMethod("setColor", Integer.TYPE).invoke(wp, color); } catch (NoSuchMethodException e) { /* another version picks its own */ }
                save.invoke(store, wp, true, scope);
            }
            return true;
        } catch (Throwable t) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't save a JourneyMap waypoint", t); return false; }
    }

    private static Object get(Object o, String name) throws ReflectiveOperationException {
        Method m = o.getClass().getMethod(name);
        m.setAccessible(true);
        return m.invoke(o);
    }
}
