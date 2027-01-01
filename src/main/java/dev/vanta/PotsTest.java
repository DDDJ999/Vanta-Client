package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: builds a line of real botany pots with real pipes, and harvests ordinary pots. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class PotsTest {
    static int t = -1, phase, mark; static boolean made; static BlockPos o;
    static net.minecraft.world.level.block.entity.BlockEntity be(ServerLevel l, BlockPos b) { return l.getChunkAt(b).getBlockEntity(b); }
    static Item it(String s) { return Pots.item(s); }
    static void grow(ServerLevel l, BlockPos b) { try { var e = be(l, b); e.getClass().getMethod("addGrowth", int.class).invoke(e, 100000); } catch (ReflectiveOperationException x) { ShiftTest.log("grow " + x); } }
    static Container box(ServerLevel l) { return (Container) be(l, o.offset(6, 0, 0)); }
    static Object ask(net.minecraft.world.level.block.entity.BlockEntity e, String m) { try { return e == null ? null : e.getClass().getMethod(m).invoke(e); } catch (ReflectiveOperationException x) { return null; } }
static boolean pulls(ServerLevel l, BlockPos b) { try { var e = be(l, b); return e != null && (Boolean) e.getClass().getMethod("isExtracting", Direction.class).invoke(e, Direction.UP); } catch (ReflectiveOperationException x) { return false; } }
    static String count(ServerLevel l, int n) { int pi = 0, po = 0, pu = 0, pl = 0; for (int i = 1; i <= n; i++) { BlockPos b = o.offset(6 + i, 0, 0); if (l.getBlockState(b).is(it("pipez:item_pipe") instanceof BlockItem x ? x.getBlock() : Blocks.AIR)) pi++; var e = be(l, b.above()); if (Pots.pot(e)) po++; if (pi > 0 && !l.getBlockState(b).isAir() && pulls(l, b)) pu++; if (ask(e, "getCrop") != null && ask(e, "getSoil") != null) pl++; } return "pipes " + pi + " pots " + po + " pulling " + pu + " planted " + pl; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("pots")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("o" + System.currentTimeMillis(), new LevelSettings("o", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "'" + (o == null ? "" : " " + count(l, 5)));
        switch (phase) {
            case 0 -> { if (t == 40) { Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.POT_COUNT, 5); Fighter.put(Fighter.POT_SOIL, "minecraft:dirt"); Fighter.put(Fighter.POT_PLANT, "minecraft:oak_sapling");
                    srv.execute(() -> { l.setDayTime(1000); l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, srv); var q = l.players().get(0); o = q.blockPosition(); for (BlockPos b : new BlockPos[]{o.offset(6, 0, 0), o.offset(0, 0, 6)}) l.setBlockAndUpdate(b, Blocks.BARREL.defaultBlockState()); q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); q.getInventory().setItem(3, new ItemStack(it("botanypots:terracotta_hopper_botany_pot"), 2)); q.getInventory().setItem(4, new ItemStack(Items.IRON_HOE)); q.getInventory().setItem(9, new ItemStack(Items.BREAD, 16)); q.teleportTo(l, o.getX() + 9.5, o.getY(), o.getZ() + .5, 90, 25); }); }
                if (t == 80) { srv.execute(() -> { var c = (Container) be(l, o.offset(0, 0, 6)); int i = 0; for (ItemStack x : new ItemStack[]{new ItemStack(it("botanypots:terracotta_hopper_botany_pot"), 10), new ItemStack(it("pipez:item_pipe"), 40), new ItemStack(it("pipez:wrench")), new ItemStack(Items.DIRT, 64), new ItemStack(Items.OAK_SAPLING, 20)}) c.setItem(i++, x); });
                    FightTest.check(Pots.aim(p).isEmpty(), "aimed at the chest: " + Pots.where()); Fighter.put(Fighter.HOME_POS, new Home.Spot("minecraft:overworld", o).write()); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(0, 0, 6), Direction.NORTH, o.offset(0, 0, 4)).write())); MenuScreen.showPots(); mc.setScreen(new MenuScreen(null)); }
                if (t == 110) { ShiftTest.shot("b_page"); } if (t == 120) { mc.setScreen(null); Shift.buildPots(); FightTest.check(Shift.on, "started building"); phase = 1; mark = t; } }
            case 1 -> { if (!Shift.on || s > 3600) { String c = count(l, 5); FightTest.check(c.equals("pipes 5 pots 5 pulling 5 planted 5"), "built the line after " + s + ": " + c + " | " + Shift.describe()); FightTest.check(!p.isShiftKeyDown() && l.players().stream().noneMatch(net.minecraft.world.entity.Entity::isShiftKeyDown), "not sneaking any more"); srv.execute(() -> l.players().get(0).teleportTo(l, o.getX() + 9.5, o.getY(), o.getZ() + 5.5, 180, 25)); phase = 2; mark = t; } }
            case 2 -> { if (s == 20) ShiftTest.shot("b_line"); if (s == 30) srv.execute(() -> { for (int i = 1; i <= 5; i++) if (Pots.pot(be(l, o.offset(6 + i, 1, 0)))) grow(l, o.offset(6 + i, 1, 0)); });
                if (s > 60 && box(l).countItem(Items.OAK_LOG) >= 5 || s == 800) { FightTest.check(box(l).countItem(Items.OAK_LOG) >= 5, "the crop reached the chest by itself: " + box(l).countItem(Items.OAK_LOG) + " logs after " + s); phase = 3; mark = t; } }
            case 3 -> { // building again changes nothing
                if (s == 5) Shift.buildPots(); if (s > 40 && !Shift.on || s == 1200) { FightTest.check(count(l, 5).equals("pipes 5 pots 5 pulling 5 planted 5") && s < 1200, "a finished line is left alone, after " + s); phase = 4; mark = t; } }
            case 4 -> { // ordinary pots
                if (s == 5) srv.execute(() -> { var q = l.players().get(0); for (int i = 0; i < 6; i++) { BlockPos b = o.offset(-4 - i % 3, 0, -5 - i / 3 * 2); l.setBlockAndUpdate(b, ((BlockItem) it("botanypots:terracotta_botany_pot")).getBlock().defaultBlockState()); var c = (Container) be(l, b); c.setItem(0, new ItemStack(Items.DIRT)); c.setItem(1, new ItemStack(Items.WHEAT_SEEDS)); } });
                if (s == 40) srv.execute(() -> { for (int i = 0; i < 6; i++) grow(l, o.offset(-4 - i % 3, 0, -5 - i / 3 * 2)); }); if (s == 60) Shift.startPots();
                var c = (Container) be(l, o.offset(0, 0, 6)); if (s > 80 && c.countItem(Items.WHEAT) >= 6 || s == 2000) { FightTest.check(Pots.harvested >= 6 && c.countItem(Items.WHEAT) >= 6, "harvested ordinary pots " + Pots.harvested + ", wheat in the chest " + c.countItem(Items.WHEAT) + " after " + s); FightTest.check(count(l, 5).equals("pipes 5 pots 5 pulling 5 planted 5"), "and left the line alone"); phase = 5; mark = t; } }
            case 5 -> { if (s == 100) { FightTest.check(Shift.on && Shift.describe().contains("waiting"), "waits for them to grow again: " + Shift.describe()); Fighter.panic(); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
            default -> { }
        }
    }
}
