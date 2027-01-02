package dev.vanta;

import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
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

/** Developer test: blueprints in every format, building one from raw materials, and a hill in the way. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class BuildTest {
    static boolean kept; static int since; static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o; static Build.Print hut;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Container box(int n) { return (Container) l().getChunkAt(o.offset(3, 0, n * 2)).getBlockEntity(o.offset(3, 0, n * 2)); }
    static void next() { phase++; at = 0; }
    static Build.Print hut() {
        Build.Print b = new Build.Print("hut", 6, 5, 7); int c = b.kind(Blocks.COBBLESTONE.defaultBlockState()), k = b.kind(Blocks.OAK_PLANKS.defaultBlockState());
        for (int y = 0; y < 4; y++) for (int z = 0; z < 7; z++) for (int x = 0; x < 6; x++) if (y == 3 || x == 0 || z == 0 || x == 5 || z == 6) b.set(x, y, z, y == 3 ? k : c);
        BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH); b.set(2, 0, 0, b.kind(d)); b.set(2, 1, 0, b.kind(d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)));
        for (int x = 0; x < 6; x++) b.set(x, 4, 3, b.kind(Blocks.OAK_SLAB.defaultBlockState())); return b;
    }
    static CompoundTag xyz(int x, int y, int z) { CompoundTag c = new CompoundTag(); c.putInt("x", x); c.putInt("y", y); c.putInt("z", z); return c; }
    static void save(Build.Print b, Path dir) throws Exception {
        Files.createDirectories(dir); int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(b.kinds.size() - 1)); long[] d = new long[(b.at.length * bits + 63) / 64];
        for (int i = 0; i < b.at.length; i++) { long p = (long) i * bits; int a = (int) (p >> 6), s = (int) (p & 63); d[a] |= (long) b.at[i] << s; if (s + bits > 64) d[a + 1] |= (long) b.at[i] >>> 64 - s; }
        ListTag pal = new ListTag(); b.kinds.forEach(s -> pal.add(NbtUtils.writeBlockState(s)));
        CompoundTag r = new CompoundTag(); r.put("Position", xyz(5, 0, 6)); r.put("Size", xyz(-b.w, b.h, -b.l)); r.put("BlockStatePalette", pal); r.putLongArray("BlockStates", d); CompoundTag rs = new CompoundTag(); rs.put("main", r); CompoundTag t = new CompoundTag(); t.put("Regions", rs); t.putInt("Version", 6); NbtIo.writeCompressed(t, dir.resolve("hut.litematic"));
        CompoundTag s = new CompoundTag(), sp = new CompoundTag(); for (int i = 0; i < b.kinds.size(); i++) sp.putInt(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(b.kinds.get(i)), i); byte[] by = new byte[b.at.length]; for (int i = 0; i < by.length; i++) by[i] = (byte) b.at[i];
        s.putShort("Width", (short) b.w); s.putShort("Height", (short) b.h); s.putShort("Length", (short) b.l); s.put("Palette", sp); s.putByteArray("BlockData", by); NbtIo.writeCompressed(s, dir.resolve("hut.schem"));
        CompoundTag n = new CompoundTag(); ListTag z = new ListTag(), bl = new ListTag(); for (int v : new int[]{b.w, b.h, b.l}) z.add(IntTag.valueOf(v)); n.put("size", z); n.put("palette", pal); for (int y = 0; y < b.h; y++) for (int q = 0; q < b.l; q++) for (int x = 0; x < b.w; x++) { CompoundTag c = new CompoundTag(); ListTag p = new ListTag(); p.add(IntTag.valueOf(x)); p.add(IntTag.valueOf(y)); p.add(IntTag.valueOf(q)); c.put("pos", p); c.putInt("state", b.at[(y * b.l + q) * b.w + x]); bl.add(c); } n.put("blocks", bl); NbtIo.writeCompressed(n, dir.resolve("hut.nbt"));
    }
    static String extra() { int n = 0; BlockPos s = Build.site.pos(); for (int y = 0; y < hut.h; y++) for (int z = 0; z < hut.l; z++) for (int x = 0; x < hut.w; x++) if (hut.get(x, y, z).isAir() && !l().getBlockState(s.offset(x, y, z)).isAir()) n++; return ", " + n + " left lying around, door " + l().getBlockState(s.offset(2, 0, 0)); }
    static int wrong() { int n = 0; BlockPos s = Build.site.pos(); for (int y = 0; y < hut.h; y++) for (int z = 0; z < hut.l; z++) for (int x = 0; x < hut.w; x++) { var w = hut.get(x, y, z); if (!w.isAir() && !w.is(Blocks.STRUCTURE_VOID) && !l().getBlockState(s.offset(x, y, z)).is(w.getBlock())) { n++; ShiftTest.log("wrong " + x + " " + y + " " + z + " wants " + w + " has " + l().getBlockState(s.offset(x, y, z))); } } return n; }
    static void stock() { run(() -> { box(0).clearContent(); box(1).clearContent(); for (int i = 0; i < 3; i++) box(0).setItem(i, new ItemStack(Items.COBBLESTONE, 64)); box(1).setItem(0, new ItemStack(Items.OAK_LOG, 40)); box(1).setItem(1, new ItemStack(Items.BREAD, 20)); var v = l().players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.IRON_PICKAXE)); v.setItem(1, new ItemStack(Items.IRON_SHOVEL)); v.setItem(2, new ItemStack(Items.BREAD, 10)); }); Craft.forget(); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("build") && !ShiftTest.KIND.equals("wait") && !ShiftTest.KIND.equals("house")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(12);
            mc.createWorldOpenFlows().createFreshLevel("b" + System.currentTimeMillis(), new LevelSettings("b", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' left " + Build.left + "/" + Build.total + " order " + Craft.line(p) + " eta " + Eta.line() + " at " + p.blockPosition().toShortString() + "\n[AUTOTEST]    " + Storage.debug(p));
        try { switch (phase) {
            case 0 -> {
                if (at == 40) { hut = hut(); Path d = Build.folder(); save(hut, d); check(Build.files().size() >= 3, "sees the files"); for (String f : List.of("hut.litematic", "hut.schem", "hut.nbt")) { Build.Print b = Build.read(d.resolve(f)); check(b != null && b.w == 6 && b.h == 5 && b.l == 7 && same(b), "reads " + f + " " + Build.problem); }
                    Files.write(d.resolve("broken.schem"), new byte[]{1, 2, 3}); check(Build.read(d.resolve("broken.schem")) == null && !Build.problem.isEmpty(), "a broken file: " + Build.problem); Files.delete(d.resolve("broken.schem"));
                    ShiftTest.log("needs " + Build.needs(hut));
                    run(() -> { o = l().players().get(0).blockPosition(); for (int k = 0; k < 2; k++) l().setBlockAndUpdate(o.offset(3, 0, k * 2), Blocks.CHEST.defaultBlockState()); }); }
                if (at == 80) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(3, 0, 2), Direction.WEST, o).write())); stock(); }
                if (at == 95 && ShiftTest.KIND.equals("house")) { phase = 20; at = 0; return; }
                if (at == 95 && ShiftTest.KIND.equals("wait")) { phase = 2; at = 0; return; }
                if (at == 100) run(() -> l().players().get(0).teleportTo(o.getX() + 40.5, o.getY(), o.getZ() + 0.5));
                if (at == 140) { Build.read(Build.folder().resolve("hut.nbt")); String no = Build.start(p, hut); check(no == null && Shift.build, "started: " + no); }
                if (at == 900 && Shift.build) { Shift.stop("test"); Build.forget(); Build.print = null; Build.site = null; run(() -> l().players().get(0).teleportTo(o.getX() + 20.5, o.getY(), o.getZ() + 3.5)); } // something else was started, which drops the other note
                if (at == 925) { p.setYRot(90); p.setXRot(0); check(Build.looked(p) == null && Build.pick(p) != null, "looking the other way is no answer, but it knows the closest"); MenuScreen.show("build"); mc.setScreen(new MenuScreen(null)); } if (at == 937) { ShiftTest.shot("bu_goon"); mc.setScreen(null); } if (at == 939) { p.setYRot(-90); p.setXRot(0); check(Build.looked(p) != null, "sees which one it looks at: " + Build.looked(p)); } if (at == 940) { Home.Spot was = new Home.Spot(p.level().dimension().location().toString(), o.offset(40, 0, 0)); p.setYRot(-90); String said = Talk.hear(p, "continue"); ShiftTest.log("said " + said); check(Shift.build && Build.print != null && Build.site != null && was.pos().equals(Build.site.pos()), "Resume knows the build after a restart: " + (Build.site == null ? "no" : Build.site.nice())); }
                if (at == 2000 || at == 3000 || at == 4000) ShiftTest.shot("bu_" + at);
                if (at > 1000 && !Shift.on || at > 7000) { ShiftTest.shot("bu_2"); check(wrong() == 0, "hut from cobblestone and logs after " + at + " ticks, " + wrong() + " blocks wrong: " + Shift.finish + extra()); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 1 -> { // a hill in the way, and nobody answers
                if (at == 20) { stock(); run(() -> { for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) for (int y = 0; y < 6; y++) l().setBlockAndUpdate(o.offset(-60 + x, y, z), Blocks.STONE.defaultBlockState()); l().players().get(0).teleportTo(o.getX() - 60.5, o.getY(), o.getZ() + 0.5); }); }
                if (at == 80) { String no = Build.start(p, hut); check(no == null && !Shift.build, "asks first instead of digging: " + no); }
                if (at == 120) ShiftTest.shot("bu_ask");
                if (at == 300) { boolean[] ran = {false}; check(Ideas.clicked(net.minecraft.network.chat.Style.EMPTY.withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/vanta eta"))), "buttons in chat never go to the server"); }
                if (at == 1200) check(!Shift.build, "still waiting for an answer after 55 s");
                if (at == 1500) check(Shift.build && Build.way(p, hut, Build.site.pos()) == null, "no answer, so it found its own spot: " + Build.site.nice());
                if (at > 1500 && !Shift.on || at > 9000) { check(wrong() == 0 && l().getBlockState(o.offset(-55, 2, 5)).is(Blocks.STONE), "built it there after " + at + " ticks, " + wrong() + " wrong, and the hill still stands: " + Shift.finish); next(); }
            }
            case 20 -> { // a big one from the collection, everything is in the chests
                String id = System.getProperty("vanta.house", "house_improved_spruce");
                if (at == 2) { for (String g : Houses.GROUPS) for (Houses.House h : Houses.of(g)) if (h.id().equals(id)) { hut = Houses.print(h); } Fighter.put(Fighter.BUILD_HOP, !Boolean.getBoolean("vanta.nohop")); Map<Item, Integer> m = Build.needs(hut); ShiftTest.log("house " + hut.name + " needs " + m); List<String> c = new ArrayList<>(); for (int k = 0; k < 10; k++) c.add(new Home.Chest(o.offset(3, 0, k * 2), Direction.WEST, o).write()); Fighter.put(Fighter.CHESTS, c);
                    run(() -> { for (int k = 0; k < 10; k++) l().setBlockAndUpdate(o.offset(3, 0, k * 2), Blocks.CHEST.defaultBlockState()); for (int k = 0; k < 10; k++) box(k).clearContent(); int slot = 0; for (var g : m.entrySet()) for (int n = g.getValue() + 8; n > 0; ) { ItemStack s = new ItemStack(g.getKey()); int c2 = Math.min(n, s.getMaxStackSize()); s.setCount(c2); n -= c2; if (slot < 270) box(slot / 27).setItem(slot % 27, s); slot++; }
                        var v = l().players().get(0).getInventory(); v.clearContent(); v.add(new ItemStack(Items.DIAMOND_PICKAXE)); v.add(new ItemStack(Items.DIAMOND_AXE)); v.add(new ItemStack(Items.DIAMOND_SHOVEL)); v.add(new ItemStack(Items.BREAD, 64));
                        for (int x = 0; x < 6; x++) for (int y = 0; y < 5; y++) l().setBlockAndUpdate(o.offset(60 + x, y, 10), Blocks.DIRT.defaultBlockState()); l().players().get(0).teleportTo(o.getX() + 50.5, o.getY(), o.getZ() + 0.5); }); } // and a bit of a hill
                if (at == 59 && Integer.getInteger("vanta.from", 0) > 0) { BlockPos s = p.blockPosition().below(hut.sink); run(() -> { for (int k = 0; k < 2; k++) for (int y = 0; y < Integer.getInteger("vanta.from"); y++) for (int z = 0; z < hut.l; z++) for (int x = 0; x < hut.w; x++) { BlockState b = hut.get(x, y, z); if (!b.is(Blocks.STRUCTURE_VOID) && !(b.isAir() && y == 0)) l().setBlock(s.offset(x, y, z), b, 2 | 16); } }); }
                if (at == 59 && Boolean.getBoolean("vanta.mess")) { BlockPos s = p.blockPosition().below(hut.sink); run(() -> { var r = new java.util.Random(4); for (int y = 0; y < hut.h; y++) for (int z = 0; z < hut.l; z++) for (int x = 0; x < hut.w; x++) { BlockState b = hut.get(x, y, z); if (b.is(Blocks.SPRUCE_PLANKS)) l().setBlock(s.offset(x, y, z), b, 2 | 16); else if (b.isAir() && y > 0 && r.nextInt(150) == 0) l().setBlock(s.offset(x, y, z), Blocks.COBBLESTONE.defaultBlockState(), 2 | 16); } }); }
                if (at == 90 || at == 60 && Integer.getInteger("vanta.from", 0) == 0 && !Boolean.getBoolean("vanta.mess")) { Build.DEBUG = true; String no = Build.start(p, hut); ShiftTest.log("start: " + no); } if (at == 110 && !Shift.build) { Build.answer(p, true); }
                if (at % 1000 == 0) { ShiftTest.shot("house_" + at); ShiftTest.log("house at " + at + ": left " + Build.left + " hops " + Build.hopsMade + " " + Shift.state + " " + p.blockPosition().toShortString()); }
                if (at > 500 && !Shift.on || at > 29000) { ShiftTest.shot("house_end"); int w = wrong(); check(w < 12, id + " after " + at + " ticks with " + Build.hopsMade + " hops, " + w + " wrong: " + Shift.finish + extra()); ShiftTest.done(); phase = 99; }
            }
            case 2 -> { // the wood isn't there, so it builds what it can, waits, and finishes when there is some
                if (at == 20) { Build.PAUSE = 60_000; Fighter.put(Fighter.FETCH, false); stock(); run(() -> { for (int x = 0; x < 14; x++) for (int z = 0; z < 14; z++) for (int y = 0; y < 6; y++) l().setBlockAndUpdate(o.offset(-60 + x, y, z), Blocks.AIR.defaultBlockState()); l().players().get(0).teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 40.5); }); }
                if (at == 30) { // what's switched off while building must not stay off
                    Terrain.giveBack(); Base.gentle(false); boolean a = Boolean.TRUE.equals(Terrain.flag("allowBreak")); Terrain.lend("allowBreak", false); Base.gentle(true); Terrain.giveBack("allowBreak"); Base.gentle(false); boolean b = Boolean.TRUE.equals(Terrain.flag("allowBreak")); Terrain.lend("allowBreak", false); Base.gentle(true); Base.gentle(false); Terrain.giveBack("allowBreak"); boolean c = Boolean.TRUE.equals(Terrain.flag("allowBreak")); Base.gentle(true); Terrain.lend("allowBreak", true); Base.gentle(false); Terrain.giveBack("allowBreak"); boolean d = Boolean.TRUE.equals(Terrain.flag("allowBreak")); check(a && b && c && d, "digging is always on again after building: " + a + " " + b + " " + c + " " + d); }
                if (at == 40) run(() -> box(1).removeItemNoUpdate(0)); if (at == 90) { String no = Build.start(p, hut); check(no == null && Shift.build, "started without wood: " + no); }
                if (at > 90 && !kept && Build.until != 0) { kept = true; since = at; check(wrong() > 0 && wrong() < 60 && Build.site != null, "built the stone part, then waits: " + wrong() + " left after " + at); check(!Shift.build, "not on the build meanwhile"); run(() -> box(1).setItem(3, new ItemStack(Items.OAK_LOG, 40))); }
                if (kept && at == since + 20) { MenuScreen.show("build"); mc.setScreen(new MenuScreen(null)); } if (kept && at == since + 60) { ShiftTest.shot("bu_list"); mc.setScreen(null); }
                if (kept && at > since + 200 && Build.until == 0 && !Shift.on && at % 100 == 0 && wrong() == 0 || at > 12000) { check(kept && wrong() == 0, "came back by itself and finished after " + at + " ticks, " + wrong() + " wrong: " + Shift.finish); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 9; }
    }
    static boolean same(Build.Print b) { for (int y = 0; y < b.h; y++) for (int z = 0; z < b.l; z++) for (int x = 0; x < b.w; x++) if (b.get(x, y, z) != hut.get(x, y, z)) return false; return true; }
}
