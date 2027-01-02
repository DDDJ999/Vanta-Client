package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Cuts down a tree, plants a new one: a sapling of the same sort goes where the trunk stood. Saplings come along with the kit. */
final class Replant {
    private static final Map<BlockPos, Item> stumps = new LinkedHashMap<>(); private static BlockPos at; private static int tries; static int planted;
    static void newWorld() { stumps.clear(); at = null; }
    /** The sapling for a log, or null */
    static Item sapling(Block log) {
        ResourceLocation r = BuiltInRegistries.BLOCK.getKey(log); String n = r.getPath(); if (!n.endsWith("_log") || n.startsWith("stripped_")) return null; String t = n.substring(0, n.length() - 4);
        for (String s : List.of(t + "_sapling", t + "_propagule")) { ResourceLocation q = ResourceLocation.fromNamespaceAndPath(r.getNamespace(), s); if (BuiltInRegistries.ITEM.containsKey(q)) return BuiltInRegistries.ITEM.get(q); } return null;
    }
    static boolean active() { return Fighter.REPLANT.get() && Shift.on && !Shift.build && !Shift.hunt && !Shift.loot && Shift.pots == 0 && Shift.yard == 0; }
    private static boolean held(Item i) { var p = net.minecraft.client.Minecraft.getInstance().player; return p != null && p.getInventory().countItem(i) > 0; }
    /** What to take along: a few of each sort that's being cut */
    static List<Kit.Entry> kit() { List<Kit.Entry> l = new ArrayList<>(); if (!active() || Shift.craft) return l; Set<Item> had = new HashSet<>(); for (Block b : Gear.blocks(Shift.list())) { Item i = sapling(b); if (i != null && had.add(i) && l.size() < 3 && (Craft.stock(i) > 0 || held(i))) l.add(new Kit.Entry(BuiltInRegistries.ITEM.getKey(i).toString(), 16)); } return l; }
    /** True while it's planting, and everything else should wait */
    static boolean tick(LocalPlayer p) {
        if (!active() || Shift.state != Shift.State.WORK) return false; var l = p.level();
        if (at != null) {
            Item s = stumps.get(at); if (s == null || l.getBlockState(at).is(Block.byItem(s)) || ++tries > 400 || p.getInventory().countItem(s) == 0) { if (s != null && l.getBlockState(at).is(Block.byItem(s))) planted++; stumps.remove(at); at = null; Feet.stop(); return false; }
            Shift.note = "planting a new tree"; if (p.getEyePosition().distanceTo(Vec3.atBottomCenterOf(at)) > 4 || !p.onGround() || p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(at))) { if (Feet.go(p, at) < 0) { stumps.remove(at); at = null; } return true; }
            if (!Gear.handsFree(p)) return false; if (p.tickCount % (3 + Lag.gap()) != 0) return true; if (Crops.hold(p, x -> x.is(s))) Crops.use(p, at.below(), Vec3.atBottomCenterOf(at), net.minecraft.core.Direction.UP); return true;
        }
        if (p.tickCount % 5 != 2) return false; BlockPos c = p.blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(c.offset(-5, -3, -5), c.offset(5, 2, 5))) { BlockState s = l.getBlockState(b); if (s.is(BlockTags.LOGS) && l.getBlockState(b.below()).is(BlockTags.DIRT) && !stumps.containsKey(b)) { Item i = sapling(s.getBlock()); if (i != null && stumps.size() < 200 && !Base.inside(l, b)) stumps.put(b.immutable(), i); } }
        for (Iterator<Map.Entry<BlockPos, Item>> i = stumps.entrySet().iterator(); i.hasNext(); ) { var e = i.next(); BlockPos b = e.getKey(); double d = p.getEyePosition().distanceTo(Vec3.atBottomCenterOf(b)); if (d > 40) { i.remove(); continue; } if (d > 14 || !p.onGround() || Math.abs(b.getY() - p.getBlockY()) > 3 || !l.getBlockState(b).canBeReplaced() || !l.getBlockState(b).getFluidState().isEmpty() || l.getBlockState(b.above()).is(BlockTags.LOGS) || p.getInventory().countItem(e.getValue()) == 0 || !(Block.byItem(e.getValue()).defaultBlockState().canSurvive(l, b))) continue; at = b; tries = 0; if (BaritoneLink.working()) BaritoneLink.command("cancel"); return true; }
        return false;
    }
}
