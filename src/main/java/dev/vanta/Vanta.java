package dev.vanta;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/** Does nothing on a dedicated server, so putting it there by mistake is harmless. */
@Mod(value = "vanta", dist = Dist.CLIENT)
public class Vanta {
    static String version() { return net.neoforged.fml.ModList.get().getModContainerById("vanta").map(m -> m.getModInfo().getVersion().toString()).orElse("?"); }
    static IEventBus bus;
    public Vanta(IEventBus b, ModContainer mod) { bus = b; Fighter.init(b, mod); }
}
