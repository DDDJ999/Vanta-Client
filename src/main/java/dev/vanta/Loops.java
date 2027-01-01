package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;

/**
 * Notices when Vanta gets in its own way: one of its helpers stops Baritone again and again on the same few blocks. That helper is then left out
 * for a while. Also tells the story of the last minutes, for the player and for the player's own AI.
 */
final class Loops {
    private record Cut(String by, long at, BlockPos pos) {}
    private static final Deque<Cut> cuts = new ArrayDeque<>(); private static final Map<String, Long> off = new HashMap<>();
    static int MANY = 8, WITHIN = 45_000, REST = 5 * 60_000; static int found; static String last = "";
    /** These save its life, so they're never left out */
    private static final Set<String> KEEP = Set.of("eating", "fighting", "backing off", "putting out the fire", "paused", "");

    static void reset() { cuts.clear(); off.clear(); last = ""; }
    /** A helper has just stopped Baritone to do something itself. */
    static void cut(LocalPlayer p, String by) {
        if (!Shift.on || p == null) return; long now = System.currentTimeMillis(); cuts.addLast(new Cut(by, now, p.blockPosition())); while (cuts.size() > 60 || !cuts.isEmpty() && now - cuts.peekFirst().at > 120_000) cuts.removeFirst();
        if (KEEP.contains(by) || off.containsKey(by)) return; int n = 0; for (Cut c : cuts) if (c.by.equals(by) && now - c.at < WITHIN && c.pos.closerThan(p.blockPosition(), 8)) n++; if (n < MANY) return;
        off.put(by, now + REST); found++; last = by + " stopped Baritone " + n + " times in " + WITHIN / 1000 + " seconds on the same few blocks"; cuts.removeIf(c -> c.by.equals(by));
        Fighter.say("I was going round in circles: " + last + ". I'm leaving that out for " + Math.max(1, REST / 60_000) + " minutes.");
    }
    /** False while this helper is left out because it only got in the way */
    static boolean may(String what) { Long t = off.get(what); if (t == null) return true; if (System.currentTimeMillis() < t) return false; off.remove(what); return true; }

    private static final java.util.regex.Pattern SPOT = java.util.regex.Pattern.compile("-?\\d+(?:\\.\\d+)?,? -?\\d+(?:\\.\\d+)?,? -?\\d+(?:\\.\\d+)?|[xyz]=-?\\d+(?:,[yz]=-?\\d+)*");
    static String noSpots(String s) { return SPOT.matcher(s).replaceAll("(a spot)"); }
    /** What has been going on, oldest first, without saying where */
    static String story(LocalPlayer p, int lines) {
        StringBuilder b = new StringBuilder(); List<RunLog.Line> l = new ArrayList<>(RunLog.recent); List<String> out = new ArrayList<>(); String had = ""; int same = 1;
        for (RunLog.Line x : l) { String t = noSpots(x.text()); if (t.startsWith("The local AI picked") || t.startsWith("My AI says") || t.startsWith("Needs a better pickaxe") || t.equals("Let me think.")) continue; if (t.length() > 130) t = t.substring(0, 130); if (t.equals(had)) { same++; out.set(out.size() - 1, x.time() + " " + t + " (" + same + " times)"); continue; } if (out.size() >= lines) break; had = t; same = 1; out.add(x.time() + " " + t); }
        Collections.reverse(out); if (!out.isEmpty()) b.append("What happened, oldest first: ").append(String.join(" | ", out)).append(". ");
        Map<String, Integer> n = new LinkedHashMap<>(); for (Cut c : cuts) n.merge(c.by, 1, Integer::sum); n.values().removeIf(k -> k < 3); if (!n.isEmpty()) { StringJoiner j = new StringJoiner(", "); n.forEach((k, v) -> j.add(k + " " + v + " times")); b.append("In the last two minutes these stopped Baritone: ").append(j).append(". "); }
        if (!last.isEmpty()) b.append("A loop it found itself: ").append(last).append(". ");
        if (Shift.on) { b.append("It's collecting: ").append(String.join(", ", Shift.list().stream().limit(8).map(x -> x.replaceFirst("^minecraft:", "")).toList())).append(". "); if (onTop() && depth(p) > 12) b.append("Those are found on the surface, but it's ").append(depth(p)).append(" blocks below it. "); if (BaritoneLink.working()) b.append("If it's stuck, then because ").append(Unstick.explain(p, Unstick.cause(p))).append(". "); }
        return b.toString();
    }

    // ---------------------------------------------------------------- things that are found on the surface

    /** Plants, trees, hay and the like: nothing of it grows in a cave */
    static boolean onTop(Block b) {
        var s = b.defaultBlockState(); return b instanceof HayBlock || b == Blocks.PUMPKIN || b == Blocks.CARVED_PUMPKIN || b == Blocks.MELON || b == Blocks.SUGAR_CANE || b == Blocks.BAMBOO || b == Blocks.CACTUS || b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS || b == Blocks.SWEET_BERRY_BUSH || b == Blocks.BEE_NEST
            || s.is(BlockTags.LOGS) && !BuiltInRegistries.BLOCK.getKey(b).getPath().matches(".*(crimson|warped).*") || s.is(BlockTags.LEAVES) || s.is(BlockTags.CROPS) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS);
    }
    static boolean onTop() { List<Block> l = Gear.blocks(Shift.list()); return !l.isEmpty() && l.stream().allMatch(Loops::onTop); }
    /** The ground under the open sky. The server only sends the heights with leaves, so trees are left out here. */
    static int ground(net.minecraft.world.level.Level l, int x, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(x, l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), z); int least = l.getMinBuildHeight(), y = q.getY();
        for (int k = 0; k < 48 && y > least; k++) { var s = l.getBlockState(q.setY(y - 1)); if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && (!s.canBeReplaced() || !s.getFluidState().isEmpty())) break; y--; } return y;
    }
    static int depth(LocalPlayer p) { var d = p.level().dimensionType(); return !d.hasSkyLight() || d.hasCeiling() ? 0 : Math.max(0, ground(p.level(), p.getBlockX(), p.getBlockZ()) - p.getBlockY()); }
    private static long upAt;
    /** Deep down, looking for something that only the surface has. True when it's on its way up. */
    static boolean up(LocalPlayer p) {
        long now = System.currentTimeMillis(); if (now - upAt < 120_000 || !onTop() || depth(p) < 14) return false; upAt = now; List<Block> want = Gear.blocks(Shift.list());
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-12, -8, -12), p.blockPosition().offset(12, 8, 12))) if (want.contains(p.level().getBlockState(b).getBlock())) return false; // there's some right here after all
        if (!Shift.surface(p)) return false; RunLog.add("What I'm after is found on the surface, so I'm going up there"); return true;
    }
    static void fresh() { upAt = 0; }
}
