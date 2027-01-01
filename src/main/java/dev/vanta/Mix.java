package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.*;

/** Keeps the haul even: leaves alone what it has plenty of while there's something rarer around, and takes any ore on the list that's in reach on the way. */
final class Mix {
    /** What the listed blocks are called when they belong together: every kind of redstone ore is "redstone". */
    static String group(Block b) { return Places.ore(b) ? last(Places.metal(b)) : BuiltInRegistries.BLOCK.getKey(b).toString(); }
    private static String last(String s) { return s.substring(s.lastIndexOf('/') + 1); }
    private static final Set<String> PLAIN = Set.of("raw", "ore", "ores", "ingot", "gem", "dust", "crystal", "shard", "lazuli", "chunk", "cluster", "crushed", "fragment", "deepslate", "nether", "end", "certus", "debris", "ancient", "gems", "piece", "resonating");
    /** An ore's own drop: raw_iron and iron_ore for iron, but not an iron door. */
    static boolean drop(Item i, String group) {
        var id = BuiltInRegistries.ITEM.getKey(i); if (group.indexOf(':') >= 0) return id.toString().equals(group);
        String path = id.getPath(); if (!("_" + path + "_").contains("_" + group + "_")) return false;
        String rest = ("_" + path + "_").replaceFirst("_" + java.util.regex.Pattern.quote(group) + "_", "_");
        for (String w : rest.split("_")) if (!w.isEmpty() && !PLAIN.contains(w)) return false;
        return true;
    }

    private static final Map<String, Integer> got = new LinkedHashMap<>(), before = new HashMap<>();
    private static final Set<String> skip = new HashSet<>(); private static String told = ""; private static long until;
    static Map<String, Integer> got() { return got; }
    static Set<String> skipping() { return skip; }
    static void reset(LocalPlayer p) { got.clear(); before.clear(); skip.clear(); told = ""; until = 0; reach = null; grabbed.clear(); for (String g : groups()) before.put(g, bag(p, g)); }
    private static Set<String> groups() { Set<String> s = new LinkedHashSet<>(); for (Block b : Gear.blocks(Shift.list())) s.add(group(b)); return s; }
    private static int bag(LocalPlayer p, String g) { int n = 0; for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && drop(s.getItem(), g)) n += s.getCount(); return n; }

    /** Counts what came in for each kind, stored things included. */
    private static void count(LocalPlayer p) {
        got.clear();
        for (String g : groups()) {
            int n = bag(p, g) - before.getOrDefault(g, 0);
            for (var e : RunLog.haul.entrySet()) if (drop(e.getKey(), g)) n += e.getValue();
            got.put(g, Math.max(0, n));
        }
    }
    /** Far ahead of the others: more than 128, and more than twice what the rest brought in on average. */
    static boolean ahead(Map<String, Integer> all, String g, boolean already) {
        int n = all.getOrDefault(g, 0); if (all.size() < 2 || n <= 128) return false;
        double rest = 0; for (var e : all.entrySet()) if (!e.getKey().equals(g)) rest += Math.min(e.getValue(), n); rest /= all.size() - 1;
        return n > (already ? 1.5 : 2) * rest + 64;
    }

    /** Looks every ten seconds whether the balance changed. Returns true when Baritone needs a new list. */
    static boolean tick(LocalPlayer p) {
        if (Shift.loot || p.tickCount % 200 != 3) return false;
        count(p);
        Set<String> now = new HashSet<>();
        if (Fighter.EVEN.get() && Shift.quest == null && System.currentTimeMillis() > until) {
            for (String g : got.keySet()) if (ahead(got, g, skip.contains(g))) now.add(g);
            if (now.size() == got.size() || !now.isEmpty() && !around(p, now)) now.clear(); // nothing rarer in sight: better redstone than nothing
        }
        if (now.equals(skip)) return false;
        skip.clear(); skip.addAll(now);
        String s = String.join(", ", now);
        if (!s.equals(told)) { told = s; RunLog.add(now.isEmpty() ? "Taking everything on the list again" : "Plenty of " + s + ", so I'm going for the rest first " + got); }
        return true;
    }
    /** Baritone found nothing else: take everything for five minutes. */
    static boolean relax() { if (skip.isEmpty()) return false; skip.clear(); told = ""; until = System.currentTimeMillis() + 300_000; return true; }
    static boolean skipped(Block b) { return !skip.isEmpty() && skip.contains(group(b)); }

    /** Any of the other listed ores in the chunks around? Reads only each section's short list of kinds, so it's quick. */
    private static boolean around(LocalPlayer p, Set<String> no) {
        Set<Block> want = new HashSet<>(); for (Block b : Gear.mineable(p, Gear.blocks(Shift.list()))) if (!no.contains(group(b))) want.add(b);
        if (want.isEmpty()) return false;
        int r = Math.min(6, Minecraft.getInstance().options.getEffectiveRenderDistance());
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            ChunkAccess c = p.level().getChunk(p.chunkPosition().x + x, p.chunkPosition().z + z, ChunkStatus.FULL, false); if (c == null) continue;
            LevelChunkSection[] s = c.getSections();
            for (int i = 0; i < s.length; i++) if (!s[i].hasOnlyAir() && Math.abs(c.getSectionYFromSectionIndex(i) * 16 + 8 - p.getY()) < 72 && s[i].getStates().maybeHas(b -> want.contains(b.getBlock()))) return true;
        }
        return false;
    }

    /** Hundreds of sorts of wood make Baritone slow. Of the logs, only the sorts that grow around here and the ordinary ones. */
    static List<Block> woods(LocalPlayer p, List<Block> l) {
        Set<Block> logs = new HashSet<>(); for (Block b : l) if (b.defaultBlockState().is(net.minecraft.tags.BlockTags.LOGS)) logs.add(b); if (logs.size() < 40) return l;
        Set<Block> here = new HashSet<>(); int r = Math.min(6, Minecraft.getInstance().options.getEffectiveRenderDistance());
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            ChunkAccess c = p.level().getChunk(p.chunkPosition().x + x, p.chunkPosition().z + z, ChunkStatus.FULL, false); if (c == null) continue;
            for (LevelChunkSection s : c.getSections()) if (!s.hasOnlyAir()) s.getStates().maybeHas(b -> { if (logs.contains(b.getBlock())) here.add(b.getBlock()); return false; });
        }
        List<Block> k = new ArrayList<>(l); k.removeIf(b -> logs.contains(b) && !here.contains(b) && !BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals("minecraft")); return k;
    }

    // ---------------------------------------------------------------- on the way

    private static BlockPos reach; private static int reachFor; private static final Set<BlockPos> grabbed = new HashSet<>();
    /** Digs a listed ore that can be reached from right here, without going out of the way for it. True while it's at it. */
    static boolean grab(LocalPlayer p) {
        if (reach == null) {
            if (Shift.loot || !Fighter.GRAB.get() || p.tickCount % 4 != 0 || !p.onGround() || Gear.free(p) < 2 || !Gear.handsFree(p)) return false;
            Set<Block> want = null; double top = 1e9; if (grabbed.size() > 300) grabbed.clear();
            for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-3, -1, -3), p.blockPosition().offset(3, 4, 3))) {
                BlockState s = p.level().getBlockState(b); if (s.isAir() || !Places.ore(s.getBlock()) || b.equals(Dig.digging())) continue;
                if (want == null) want = new HashSet<>(Gear.mineable(p, Gear.blocks(Shift.list())));
                if (!want.contains(s.getBlock()) || !skipped(s.getBlock()) || grabbed.contains(b) || Base.inside(p.level(), b) || b.getY() < p.getBlockY() || !sees(p, b)) continue; // what isn't skipped is Baritone's own job
                double d = b.distToCenterSqr(p.getEyePosition()); if (d < top && d < 4.2 * 4.2) { top = d; reach = b.immutable(); }
            }
            if (reach == null) return false;
            reachFor = 0;
        }
        BlockState s = p.level().getBlockState(reach); int slot = best(p, s);
        if (s.isAir() || ++reachFor > 200 || slot < 0 || p.getEyePosition().distanceTo(Vec3.atCenterOf(reach)) > 4.6) { grabbed.add(reach); reach = null; Fighter.setPause(false); return false; }
        Fighter.setPause(true); Shift.note = "taking ore on the way";
        p.getInventory().selected = slot; Fighter.look(p, Vec3.atCenterOf(reach));
        var h = p.level().clip(new ClipContext(p.getEyePosition(), Vec3.atCenterOf(reach), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        Minecraft.getInstance().gameMode.continueDestroyBlock(reach, h.getType() == HitResult.Type.BLOCK ? h.getDirection() : Direction.UP); p.swing(InteractionHand.MAIN_HAND);
        return true;
    }
    static void drop() { reach = null; }
    /** In the middle of digging one: Baritone has to wait. */
    static boolean busy() { return reach != null && Shift.on && Shift.state == Shift.State.WORK; }
    private static boolean sees(LocalPlayer p, BlockPos b) { var h = p.level().clip(new ClipContext(p.getEyePosition(), Vec3.atCenterOf(b), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)); return h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(b); }
    static int best(LocalPlayer p, BlockState s) { int at = -1; double top = 0; for (int i = 0; i < 9; i++) { ItemStack x = p.getInventory().getItem(i); if (!Gear.canMine(x, s)) continue; double v = x.getDestroySpeed(s); if (v > top) { top = v; at = i; } } return at; }
}
