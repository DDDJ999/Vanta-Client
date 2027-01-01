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

/** Developer test: a place that hurts badly every time. It has to be left for good, not gone back to. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class LoopTest {
    static int t = -1, visits, mined0; static boolean made, in; static BlockPos o, bad;
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("loop")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("l" + System.currentTimeMillis(), new LevelSettings("l", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t == 40) { Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); Fighter.put(Fighter.ESCAPE, true); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.RADIUS, 0); Fighter.put(Fighter.GOAL, 0);
            srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv); l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, srv); ShiftTest.clearMobs(l); var q = l.players().get(0); o = q.blockPosition(); FightTest.outfit(q); q.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
                for (int i = 6; i < 40; i++) l.setBlockAndUpdate(o.offset(i * 9, -1, i % 5 * 3), Blocks.IRON_ORE.defaultBlockState()); bad = o.offset(170, 0, 6); }); }
        if (bad == null && t >= 59) t = 58; if (t < 60) return;
        if (t == 60) { Fighter.put(Fighter.HOME_POS, new Home.Spot("minecraft:overworld", o).write()); Shift.start(); ShiftTest.log("start on " + Shift.on + " foreign " + Home.foreign() + " where " + Home.where() + " saved " + Fighter.HOME_ON.get() + " bag " + p.getInventory().items.stream().filter(x -> !x.isEmpty()).toList()); if (!Shift.on) t = 59; }
        boolean now = p.blockPosition().distSqr(bad) < 20 * 20; if (now && !in) { visits++; ShiftTest.log("visit " + visits + " at t=" + t); } in = now;
        if (now && t % 10 == 0) srv.execute(() -> { var q = l.players().get(0); q.invulnerableTime = 0; q.hurt(l.damageSources().generic(), 7); });
        if (t % 200 == 0) ShiftTest.log("t=" + t + " " + Shift.state + " '" + Shift.describe() + "' hp " + p.getHealth() + " x " + (p.getBlockX() - o.getX()) + " mined " + Dig.mined + " escapes " + Shift.escapes);
        if (t == 6000) { PackTest.check(visits <= 3 && Shift.escapes <= 3, "stayed away: " + visits + " visits, " + Shift.escapes + " escapes"); PackTest.check(Dig.mined > 14 && Shift.on, "kept working: " + Dig.mined + " ore, on " + Shift.on); PackTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); }
    }
}
