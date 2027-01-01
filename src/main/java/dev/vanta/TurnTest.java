package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: a blueprint full of things that have to face the right way, and one with things nobody can place. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class TurnTest {
    static int t = -1, phase = 0, at = 0, began, stairs, since; static boolean made; static BlockPos o; static Build.Print b;
    static final BlockPos WRONG = new BlockPos(0, 1, 0);
    static final Set<String> FIRM = Set.of("facing", "axis", "half", "type", "face", "rotation", "delay", "mode", "note");
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return BuildTest.l(); }
    static void run(Runnable r) { BuildTest.run(r); }
    static Container box(int n) { return (Container) l().getChunkAt(o.offset(3, 0, n * 2)).getBlockEntity(o.offset(3, 0, n * 2)); }
    static void put(int x, int y, int z, BlockState s) { b.set(x, y, z, b.kind(s)); }
    static BlockState face(Block k, Direction d) { return k.defaultBlockState().setValue(BlockStateProperties.FACING, d); }
    static Build.Print machine() {
        b = new Build.Print("machine", 7, 4, 7); for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++) put(x, 0, z, Blocks.STONE.defaultBlockState());
        int i = 0; for (Direction d : List.of(Direction.UP, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.DOWN)) put(i++, 1, 0, face(Blocks.OBSERVER, d));
        put(0, 1, 2, face(Blocks.PISTON, Direction.UP)); put(1, 1, 2, face(Blocks.PISTON, Direction.WEST)); put(2, 1, 2, face(Blocks.PISTON, Direction.DOWN)); put(3, 1, 2, face(Blocks.STICKY_PISTON, Direction.NORTH)); put(4, 1, 2, face(Blocks.STICKY_PISTON, Direction.UP)); put(5, 1, 2, face(Blocks.STICKY_PISTON, Direction.EAST));
        BlockState h = Blocks.HOPPER.defaultBlockState(); put(0, 1, 4, h.setValue(HopperBlock.FACING, Direction.EAST)); put(1, 1, 4, h.setValue(HopperBlock.FACING, Direction.EAST)); put(2, 1, 4, face(Blocks.DROPPER, Direction.UP)); put(2, 2, 4, h.setValue(HopperBlock.FACING, Direction.DOWN));
        BlockState r = Blocks.REPEATER.defaultBlockState(); put(4, 1, 4, r.setValue(RepeaterBlock.FACING, Direction.NORTH)); put(5, 1, 4, r.setValue(RepeaterBlock.FACING, Direction.EAST).setValue(RepeaterBlock.DELAY, 3)); put(6, 1, 4, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.SOUTH).setValue(ComparatorBlock.MODE, ComparatorMode.SUBTRACT));
        put(0, 1, 6, Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.NOTE, 5)); put(1, 1, 6, Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        BlockState s = Blocks.OAK_STAIRS.defaultBlockState(); put(3, 1, 6, s.setValue(StairBlock.FACING, Direction.WEST)); put(4, 1, 6, s.setValue(StairBlock.FACING, Direction.NORTH).setValue(StairBlock.HALF, Half.TOP));
        put(6, 1, 6, Blocks.WATER.defaultBlockState()); put(5, 1, 6, Blocks.STONE.defaultBlockState()); put(6, 1, 5, Blocks.STONE.defaultBlockState()); return b;
    }
    /** A log lying where nothing is beside it, and a piston in mid-air */
    static Build.Print never() { b = new Build.Print("never", 5, 4, 3); for (int x = 0; x < 5; x++) put(x, 0, 1, Blocks.STONE.defaultBlockState()); put(1, 1, 1, Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X)); put(4, 3, 1, face(Blocks.PISTON, Direction.UP)); return b; }
    static boolean firm(BlockState a, BlockState w) { if (a.getBlock() != w.getBlock()) return false; for (Property<?> r : w.getProperties()) if (FIRM.contains(r.getName()) && !a.getValue(r).equals(w.getValue(r))) return false; return true; }
    static int wrong(boolean say) { int n = 0; BlockPos s = Build.site.pos(); for (int y = 0; y < b.h; y++) for (int z = 0; z < b.l; z++) for (int x = 0; x < b.w; x++) { BlockState w = b.get(x, y, z), a = l().getBlockState(s.offset(x, y, z)); if (w.isAir() || w.is(Blocks.WATER) || firm(a, w)) continue; n++; if (say) ShiftTest.log("wrong " + x + " " + y + " " + z + " wants " + w + " has " + a); } return n; }
    static void stock() { run(() -> { box(0).clearContent(); box(1).clearContent(); int[] n = {0}; Build.needs(b).forEach((i, c) -> { if (i != Items.OAK_STAIRS) box(0).setItem(n[0]++, new ItemStack(i, c + (i == Items.STONE ? 11 : i == Items.OBSERVER ? -1 : i == Items.HOPPER || i == Items.OAK_LOG ? 0 : 2))); }); box(1).setItem(1, new ItemStack(Items.BREAD, 20)); box(1).setItem(2, new ItemStack(Items.DIRT, 40)); var v = l().players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.IRON_PICKAXE)); v.setItem(1, new ItemStack(Items.IRON_SHOVEL)); v.setItem(2, new ItemStack(Items.IRON_AXE)); v.setItem(3, new ItemStack(Items.BREAD, 10)); }); Craft.forget(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("turn")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(12);
            mc.createWorldOpenFlows().createFreshLevel("t" + System.currentTimeMillis(), new LevelSettings("t", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' left " + Build.left + "/" + Build.total + " until " + Build.until + " at " + p.blockPosition().toShortString());
        try { switch (phase) {
            case 0 -> {
                if (at == 40) run(() -> { o = l().players().get(0).blockPosition(); for (int k = 0; k < 2; k++) l().setBlockAndUpdate(o.offset(3, 0, k * 2), Blocks.CHEST.defaultBlockState()); });
                if (at == 80) { machine(); Build.PAUSE = 20_000; Fighter.put(Fighter.FETCH, false); Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(3, 0, 2), Direction.WEST, o).write())); stock(); }
                if (at == 100) run(() -> { l().players().get(0).teleportTo(o.getX() + 20.5, o.getY(), o.getZ() + 0.5); l().setBlockAndUpdate(o.offset(20, 0, 0).offset(WRONG), face(Blocks.OBSERVER, Direction.SOUTH)); l().setBlockAndUpdate(o.offset(22, 1, 2), Blocks.DIRT.defaultBlockState()); });
                if (at == 160) { String no = Build.start(p, b); check(no == null && Shift.build && Build.site.pos().equals(o.offset(20, 0, 0)), "started without stairs: " + no); began = at; }
                if (at > 160 && began > 0 && l().getBlockState(Build.site.pos()).is(Blocks.STONE)) { check(at - began < 1200, "places the first blocks after " + (at - began) / 20 + " s"); began = -1; }
                if (at > 160 && stairs == 0 && (Build.until != 0 || at > 4000)) { stairs = at; ShiftTest.shot("tu_1"); check(wrong(true) == 2, "all but the 2 stairs after " + at + " ticks, " + wrong(false) + " open"); run(() -> box(1).setItem(3, new ItemStack(Items.OAK_STAIRS, 4))); Craft.forget(); }
                if (stairs > 0 && at > stairs + 100 && Build.until == 0 && !Shift.on || at > 6500) { ShiftTest.shot("tu_2"); check(began < 0 && wrong(true) == 0, "everything faces the right way after " + at + " ticks, " + wrong(false) + " wrong"); check(Shift.note.startsWith("Finished") && Shift.note.contains("1 water") && !Shift.note.contains("wrong way"), "says so: " + Shift.note); if (Shift.on) Shift.stop("test"); Build.until = 0; phase++; at = 0; }
            }
            case 1 -> {
                if (at == 20) { never(); stock(); run(() -> l().players().get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 20.5)); }
                if (at == 80) { String no = Build.start(p, b); check(no == null && Shift.build, "started the one that can't be done: " + no); }
                if (at > 100 && Build.until == 0 && !Shift.on || at > 5000) { check(Shift.note.startsWith("Finished") && Shift.note.contains("Oak Log") && Shift.note.contains("Piston"), "names what it can't place after " + at + " ticks, " + wrong(true) + " wrong: " + Shift.note); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 9; }
    }
}
