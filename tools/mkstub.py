import os
B='tools/stub/'
def w(n,s):
    p=B+n.replace('.','/')+'.java'; os.makedirs(os.path.dirname(p),exist_ok=True); pk,c=n.rsplit('.',1); open(p,'w').write('package '+pk+';\n'+s)
w('baritone.api.IBaritoneProvider','public interface IBaritoneProvider { IBaritone getPrimaryBaritone(); }')
w('baritone.api.IBaritone','public interface IBaritone { baritone.api.behavior.IPathingBehavior getPathingBehavior(); baritone.api.pathing.calc.IPathingControlManager getPathingControlManager(); baritone.api.command.manager.ICommandManager getCommandManager(); }')
w('baritone.api.behavior.IPathingBehavior','public interface IPathingBehavior { Object getGoal(); boolean isPathing(); java.util.Optional<baritone.api.pathing.calc.IPath> getPath(); }')
w('baritone.api.pathing.calc.IPath','public interface IPath { java.util.List<?> positions(); }')
w('baritone.api.pathing.calc.IPathingControlManager','public interface IPathingControlManager { java.util.Optional<baritone.api.process.IBaritoneProcess> mostRecentInControl(); }')
w('baritone.api.process.IBaritoneProcess','public interface IBaritoneProcess { boolean isActive(); String displayName0(); }')
w('baritone.api.command.manager.ICommandManager','public interface ICommandManager { boolean execute(String s); }')
w('baritone.api.BaritoneAPI','''import java.util.*; import net.minecraft.client.Minecraft; import net.minecraft.core.BlockPos;
/** Only for tests without the real thing: walks to where it's told, a third of a block a tick, by the server's hand. No mining, no path finding. */
public class BaritoneAPI implements IBaritoneProvider, IBaritone, baritone.api.behavior.IPathingBehavior, baritone.api.pathing.calc.IPathingControlManager, baritone.api.process.IBaritoneProcess, baritone.api.command.manager.ICommandManager {
    static final BaritoneAPI ME = new BaritoneAPI(); static BlockPos to; static boolean paused, hooked;
    public static IBaritoneProvider getProvider() { return ME; }
    public IBaritone getPrimaryBaritone() { return this; } public baritone.api.behavior.IPathingBehavior getPathingBehavior() { return this; } public baritone.api.pathing.calc.IPathingControlManager getPathingControlManager() { return this; } public baritone.api.command.manager.ICommandManager getCommandManager() { return this; }
    public Object getGoal() { return to; } public boolean isPathing() { return to != null && !paused; } public Optional<baritone.api.pathing.calc.IPath> getPath() { return Optional.empty(); }
    public Optional<baritone.api.process.IBaritoneProcess> mostRecentInControl() { return to == null ? Optional.empty() : Optional.of(this); } public boolean isActive() { return to != null; } public String displayName0() { return paused ? "Pause" : "goto"; }
    public boolean execute(String s) {
        String[] a = s.trim().split(" "); System.out.println("[STUB] " + s); if (!hooked) { hooked = true; net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> step()); }
        switch (a[0]) { case "goto" -> { var p = Minecraft.getInstance().player; to = a.length == 4 ? new BlockPos(n(a[1]), n(a[2]), n(a[3])) : a.length == 3 ? new BlockPos(n(a[1]), p.getBlockY(), n(a[2])) : null; paused = false; } case "cancel", "stop", "forcecancel" -> { to = null; paused = false; } case "pause", "p" -> paused = true; case "resume", "r" -> paused = false; default -> { } } return true;
    }
    static int n(String s) { return (int) Math.floor(Double.parseDouble(s)); }
    static void step() {
        var mc = Minecraft.getInstance(); var p = mc.player; if (p == null || to == null || paused || mc.getSingleplayerServer() == null || mc.screen != null) return; double dx = to.getX() + 0.5 - p.getX(), dy = to.getY() - p.getY(), dz = to.getZ() + 0.5 - p.getZ(), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 0.3) { to = null; return; } double k = Math.min(1, 0.35 / d); double x = p.getX() + dx * k, y = p.getY() + dy * k, z = p.getZ() + dz * k; p.setPos(x, y, z);
    }
}''')
