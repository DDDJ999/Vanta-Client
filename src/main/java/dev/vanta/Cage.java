package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** Takes spawners home with Silk Touch. Only when it's fit for it; lights the place up first, backs off when it gets hurt too much, and comes back once it has healed. */
final class Cage {
    private static BlockPos at; private static int time, tries, torch, drop, had; private static final Map<BlockPos, Long> skip = new HashMap<>(); private static final Map<BlockPos, Integer> went = new HashMap<>(); private static boolean told, gone; static int taken;
    static void newWorld() { at = null; skip.clear(); went.clear(); told = gone = false; }
    /** Whether spawners can be picked up in this pack at all */
    static boolean pack() { var l = net.neoforged.fml.ModList.get(); return Boolean.getBoolean("vanta.cage") || l.isLoaded("apothic_spawners") || l.isLoaded("apotheosis"); }
    private static int silk(LocalPlayer p) { for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (s.getItem() instanceof PickaxeItem && Gear.works(s) && Port.level(Enchantments.SILK_TOUCH, s) > 0) return i; } return -1; }
    private static int spawners(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(Items.SPAWNER)) n += s.getCount(); return n; }
    /** What's missing before it goes near one, or null */
    static String unfit(LocalPlayer p) {
        if (!pack()) return "this pack doesn't let anybody pick up a spawner"; if (silk(p) < 0) return "I have no pickaxe with Silk Touch"; int armor = 0; for (ItemStack a : p.getArmorSlots()) if (!a.isEmpty()) armor++;
        return p.getHealth() < p.getMaxHealth() * 0.7f ? "I have to heal first" : p.getFoodData().getFoodLevel() < 12 && Gear.food(p) == 0 ? "I have nothing to eat" : armor < 3 ? "I need more armor" : Gear.free(p) < 2 ? "my bag is full" : null;
    }
    /** True while it's after one. Everything else waits. */
    static boolean tick(LocalPlayer p, int tick) {
        if (Fighter.SPAWNERS.get() != Guard.Spawners.TAKE) return false; var l = p.level(); long now = System.currentTimeMillis();
        if (at == null) {
            if (tick % 40 != 20 || Base.near(p)) return false; BlockPos b = Guard.spawners(p, 24).stream().filter(x -> skip.getOrDefault(x, 0L) < now && !Base.inside(l, x)).min(Comparator.comparingDouble(x -> x.distSqr(p.blockPosition()))).orElse(null); if (b == null) return false;
            String no = unfit(p); if (no != null) { skip.put(b, now + 5 * 60_000); Waypoints.save("Spawner " + b.toShortString(), new Home.Spot(l.dimension().location().toString(), b), 0xFF8040); if (!told) { told = true; Fighter.say("There's a spawner, but " + no + ". I marked it on the map."); } return false; }
            at = b.immutable(); time = drop = 0; torch = 0; gone = false; had = spawners(p); BaritoneLink.command("cancel"); RunLog.add("Going for the spawner at " + b.toShortString()); if (went.merge(at, 1, Integer::sum) == 1) Fighter.say("There's a spawner. I'm taking it along."); }
        time++; Shift.note = "taking a spawner along";
        if (gone) { if (spawners(p) > had) { taken++; Fighter.say("Got the spawner."); return end(0); } if (++drop > 240) { Fighter.say("The spawner broke, but nothing came out of it. I leave them alone from now on."); Fighter.put(Fighter.SPAWNERS, Guard.Spawners.AVOID); return end(0); } Crops.drops(p); return true; }
        if (!(l.getBlockState(at).getBlock() instanceof SpawnerBlock)) { gone = true; drop = 0; Feet.stop(); return true; }
        if (p.getHealth() < p.getMaxHealth() * 0.45f || time > 2400) { boolean hurt = time <= 2400, last = went.getOrDefault(at, 0) >= 3; Waypoints.save("Spawner " + at.toShortString(), new Home.Spot(l.dimension().location().toString(), at), 0xFF8040); BlockPos b = at; end(last ? 60 * 60_000L : 90_000); if (hurt) Fighter.say(last ? "That spawner hits too hard. I marked it and leave it." : "That hurts too much. I back off, heal, and try again."); Shift.moveOn(p, hurt ? "Too many mobs at the spawner" : "I can't get to the spawner"); return true; }
        if (Fighter.fighting || !Gear.handsFree(p)) return true;
        if (p.getEyePosition().distanceTo(Vec3.atCenterOf(at)) > 4.2 || !p.onGround()) { if (Feet.go(p, at) < 0) { Terrain.lend("allowBreak", true); if (time % 100 == 1) BaritoneLink.command("goto " + at.getX() + " " + (at.getY() + 1) + " " + at.getZ()); } return true; }
        if (BaritoneLink.working()) BaritoneLink.command("cancel");
        // light first: then it stops making more of them
        if (torch < 4 && l.getBrightness(LightLayer.BLOCK, at.above()) < 8) { if (tick % (4 + Lag.gap()) != 0) return true; BlockPos t = spot(p); if (t != null && p.getInventory().countItem(Items.TORCH) > 0) { if (Crops.hold(p, s -> s.is(Items.TORCH))) { torch++; Crops.use(p, t.below(), Vec3.atBottomCenterOf(t), Direction.UP); } return true; } torch = 4; }
        int s = silk(p); if (s < 0) return end(30 * 60_000L); if (!Crops.hold(p, x -> x.getItem() instanceof PickaxeItem && Port.level(Enchantments.SILK_TOUCH, x) > 0 && Gear.works(x))) return true;
        Fighter.look(p, Vec3.atCenterOf(at)); Minecraft.getInstance().gameMode.continueDestroyBlock(at, Direction.UP); p.swing(InteractionHand.MAIN_HAND); return true;
    }
    private static BlockPos spot(LocalPlayer p) { var l = p.level(); BlockPos best = null; double top = 1e9; for (BlockPos b : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 1, 2))) { if (!l.getBlockState(b).canBeReplaced() || !l.getBlockState(b).getFluidState().isEmpty() || !l.getBlockState(b.below()).isFaceSturdy(l, b.below(), Direction.UP) || p.getBoundingBox().intersects(new AABB(b)) || p.getEyePosition().distanceTo(Vec3.atBottomCenterOf(b)) > 4 || !Feet.clear(p, p.getEyePosition(), b)) continue; double d = b.distSqr(at); if (d < top) { top = d; best = b.immutable(); } } return best; }
    private static boolean end(long wait) { if (at != null && wait > 0) skip.put(at, System.currentTimeMillis() + wait); at = null; gone = false; Feet.stop(); var p = Minecraft.getInstance().player; if (p != null) Shift.again(p); return true; }

    // ---------------------------------------------------------------- trial chambers

    /** The closest trial spawner, or null. Those can't be taken, and the rooms around them are full of mobs. */
    static BlockPos trial(LocalPlayer p, int r) {
        int c = (r >> 4) + 1; for (int x = -c; x <= c; x++) for (int z = -c; z <= c; z++) if (p.level().getChunkSource().getChunk((p.getBlockX() >> 4) + x, (p.getBlockZ() >> 4) + z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) instanceof net.minecraft.world.level.chunk.LevelChunk l)
            for (var e : l.getBlockEntities().entrySet()) if (e.getValue().getBlockState().getBlock() instanceof TrialSpawnerBlock && e.getKey().distSqr(p.blockPosition()) <= r * r) return e.getKey(); return null;
    }
}
