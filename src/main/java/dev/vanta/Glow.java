package dev.vanta;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import java.lang.reflect.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.lighting.*;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/** CoFH Core (Thermal) lights up particles, and remembers where. After a teleport that land is gone, it asks for its light all the same, and the game crashes. This makes it forget those places first. */
final class Glow {
    private static boolean looked; private static Field before, engine, storage; private static Method lit; static int saved;
    /** At the end of every client tick, ahead of CoFH's own turn */
    static void tick() {
        if (!looked) { looked = true; try {
            Field b = Class.forName("cofh.core.common.TransientLightManager").getDeclaredField("PREVIOUS"); b.setAccessible(true);
            engine = ObfuscationReflectionHelper.findField(LevelLightEngine.class, "f_75802_"); storage = ObfuscationReflectionHelper.findField(LightEngine.class, "f_283849_"); lit = ObfuscationReflectionHelper.findMethod(LayerLightSectionStorage.class, "m_75791_", long.class); before = b;
        } catch (ClassNotFoundException e) { /* not in this pack */ } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { RunLog.add("Couldn't guard against the light crash: " + e); } }
        if (before == null) return; var l = Minecraft.getInstance().level;
        try {
            Long2ByteMap m = (Long2ByteMap) before.get(null); if (m == null || m.isEmpty()) return; if (l == null) { m.clear(); return; } Object e = engine.get(l.getLightEngine()); if (e == null) return; Object s = storage.get(e); int n = m.size();
            for (var i = m.keySet().iterator(); i.hasNext(); ) if (!(boolean) lit.invoke(s, SectionPos.blockToSection(i.nextLong()))) i.remove();
            if (m.size() < n && saved++ == 0) RunLog.add("Kept CoFH's particle light from crashing the game");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { before = null; RunLog.add("The guard against the light crash is off: " + e); }
    }
}
