package dev.vanta;

import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.neoforged.neoforge.common.Tags;

/**
 * Teaches Baritone about modded blocks. It asks Minecraft "can you path through this?", and any block that isn't a
 * full cube answers yes unless its author said otherwise. Huge lily pads, pipes and machines therefore look like
 * open air, and Baritone walks into them forever. This finds those blocks and puts them on Baritone's avoid list.
 */
final class Terrain {
    static List<Block> solid, machines;
    private static final Set<Block> told = new LinkedHashSet<>();
    private static final Set<Block> ores = new LinkedHashSet<>();
    private static boolean done;
    private static int timer;
    private static boolean holding;

    static void newWorld() { done = false; told.clear(); ores.clear(); }

    /** Looks passable to Baritone but would stop the player. */
    static boolean fake(Block b, BlockState s) {
        if (s.is(Tags.Blocks.ORES) || BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals("minecraft") && !(b instanceof AbstractCandleBlock || b instanceof LanternBlock || b instanceof FlowerPotBlock || b instanceof AbstractSkullBlock || b instanceof RodBlock || b instanceof ChainBlock || b instanceof SeaPickleBlock || b instanceof TurtleEggBlock || b instanceof BellBlock || b instanceof BrewingStandBlock || b instanceof ConduitBlock)) return false;
        try {
            var shape = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (shape.isEmpty() || Block.isShapeFullBlock(shape) || !s.isPathfindable(PathComputationType.LAND)) return false;
            return b instanceof BushBlock || shape.max(net.minecraft.core.Direction.Axis.Y) > 0.1; // carpets are fine to step on
        } catch (Throwable t) { return false; }
    }

    private static void find() {
        if (solid != null) return;
        List<Block> f = new ArrayList<>(), m = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (fake(b, b.defaultBlockState())) f.add(b);
            if (b instanceof EntityBlock && !BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals("minecraft") && !b.defaultBlockState().is(Tags.Blocks.ORES)) m.add(b);
        }
        solid = f;
        machines = m;
    }

    static int ready() { find(); return solid.size() + machines.size(); }

    static void tick(LocalPlayer p) {
        if (!Fighter.BLOCKS.get() || !BaritoneLink.installed()) return;
        find();
        if (!done && !BaritoneLink.guessing()) {
            done = true;
            if (add("blocksToAvoid", solid) & add("blocksToDisallowBreaking", machines)) return;
        }
        // The standalone build only takes typed settings, so tell it about blocks as they come into view
        if (!BaritoneLink.guessing() || ++timer % 20 != 0) return;
        boolean fresh = false;
        for (BlockPos q : BlockPos.withinManhattan(p.blockPosition(), 12, 5, 12)) {
            BlockState s = p.level().getBlockState(q);
            if (!s.isAir() && !told.contains(s.getBlock()) && solid.contains(s.getBlock())) { told.add(s.getBlock()); fresh = true; }
        }
        fresh |= ores.removeIf(b -> !Dig.guarded(b));
        for (Block b : Dig.mark(p)) if (ores.add(b)) fresh = true;
        if (!fresh) return;
        if (!told.isEmpty()) BaritoneLink.command("set blocksToAvoid " + join(told));
        List<Block> hold = new ArrayList<>(told.stream().filter(machines::contains).toList()); hold.addAll(ores);
        String keep = join(hold); boolean held = holding; holding = !keep.isEmpty();
        if (!keep.isEmpty() || held) BaritoneLink.command("set blocksToDisallowBreaking " + keep);
        Unstick.restartSoon();
    }

    private static String join(Collection<Block> c) {
        StringJoiner j = new StringJoiner(",");
        for (Block b : c) j.add(BuiltInRegistries.BLOCK.getKey(b).toString());
        return j.toString();
    }

    /** Changes the setting in memory only, so nothing is written to the player's Baritone files. */
    @SuppressWarnings("unchecked")
    static <T> boolean add(String name, Collection<T> blocks) {
        try {
            Object all = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null);
            Object setting = all.getClass().getField(name).get(all);
            Field value = setting.getClass().getField("value");
            Set<T> s = new LinkedHashSet<>((List<T>) value.get(setting)); Set<Object> mine = added.computeIfAbsent(name, k -> new HashSet<>());
            for (T b : blocks) if (s.add(b)) mine.add(b); // what was there already is the player's
            value.set(setting, new ArrayList<>(s));
            return true;
        } catch (Throwable t) { return false; }
    }

    @SuppressWarnings("unchecked")
    static <T> void remove(String name, Collection<T> blocks) {
        if (blocks.isEmpty()) return;
        try {
            Object all = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null);
            Object setting = all.getClass().getField(name).get(all);
            Field value = setting.getClass().getField("value");
            List<T> s = new ArrayList<>((List<T>) value.get(setting));
            Set<Object> mine = added.getOrDefault(name, Set.of()); s.removeIf(b -> blocks.contains(b) && mine.remove(b));
            value.set(setting, s);
        } catch (Throwable ignored) { }
    }

    /** What Vanta put in each of Baritone's lists, so it never takes out the player's own */
    private static final Map<String, Set<Object>> added = new HashMap<>();
    /** What a setting was before a shift, and what the shift made of it */
    private static final Map<String, Object[]> before = new HashMap<>();
    /** Changes a setting until the shift ends. */
    static boolean lend(String name, Object to) {
        try {
            Object all = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null), setting = all.getClass().getField(name).get(all); Field v = setting.getClass().getField("value");
            Object was = v.get(setting); if (was.equals(to)) return true; Boolean own = Base.real(name); if (own != null && !before.containsKey(name)) was = own; // switched off for the base: that's not the player's own setting
            Object old = was; before.merge(name, new Object[]{was, to}, (a, b) -> new Object[]{a[1].equals(old) ? a[0] : old, to}); v.set(setting, to); return true;
        } catch (Throwable t) { return false; }
    }
    /** What it was before Vanta lent it, or null */
    static Boolean lent(String name) { Object[] o = before.get(name); return o != null && o[0] instanceof Boolean b && o[1].equals(flag(name)) ? b : null; }
    /** Puts these back already, in the middle of a shift */
    static void giveBack(String... names) { for (String n : names) { Object[] o = before.remove(n); if (o == null) continue; try { Object all = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null), s = all.getClass().getField(n).get(all); Field v = s.getClass().getField("value"); if (o[1].equals(v.get(s))) v.set(s, o[0]); } catch (Throwable ignored) { } } }
    /** Puts back what was lent, except where the player changed it meanwhile. */
    static void giveBack() {
        if (before.isEmpty()) return;
        try {
            Object all = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null);
            for (var e : before.entrySet()) { Object setting = all.getClass().getField(e.getKey()).get(all); Field v = setting.getClass().getField("value"); if (e.getValue()[1].equals(v.get(setting))) v.set(setting, e.getValue()[0]); }
        } catch (Throwable ignored) { }
        before.clear();
    }

    /** A setting that's on or off, or null when this Baritone can't be asked. */
    static Boolean flag(String name) { try { Object all = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null), s = all.getClass().getField(name).get(all); return (Boolean) s.getClass().getField("value").get(s); } catch (Throwable t) { return null; } }
    static boolean setFalse(String name) { return setValue(name, false); }
    static boolean setValue(String name, Object to) {
        try {
            Object all = Class.forName("baritone.api.BaritoneAPI").getMethod("getSettings").invoke(null);
            Object setting = all.getClass().getField(name).get(all);
            setting.getClass().getField("value").set(setting, to);
            return true;
        } catch (Throwable t) { return false; }
    }
}
