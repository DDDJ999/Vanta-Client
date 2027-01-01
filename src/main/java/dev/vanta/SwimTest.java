package dev.vanta;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: swimming across a long stretch of water, with and without, breathing and fighting on the way ("swim"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class SwimTest {
    static int t = -1, phase = 0, at = 0, slow, air = 999, swam; static boolean made; static BlockPos o; static double low; static net.minecraft.world.entity.monster.Zombie z;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; at = 0; air = 999; swam = 0; low = 999; }
    static void put(int x) { run(() -> { var q = l().players().get(0); q.connection.teleport(o.getX() + x + 0.5, o.getY() + 4, o.getZ() + 0.5, -90, 0); q.setHealth(20); q.getFoodData().setFoodLevel(20); q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD)); q.getInventory().setItem(1, new ItemStack(Items.BREAD, 20)); }); }
    static void go(int x) { BaritoneLink.command("goto " + (o.getX() + x) + " " + (o.getY() + 4) + " " + o.getZ()); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("swim")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(12);
            mc.createWorldOpenFlows().createFreshLevel("w" + System.currentTimeMillis(), new LevelSettings("w", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; air = Math.min(air, p.getAirSupply()); if (Swim.busy()) swam++; if (p.isInWater()) low = Math.min(low, p.getY() - (o == null ? 0 : o.getY()));
        if (t % 100 == 0) ShiftTest.log("t=" + t + " phase " + phase + " swim " + Swim.busy() + " pose " + p.getPose() + " air " + p.getAirSupply() + " at " + (o == null ? "" : String.format("%.1f %.1f %.1f", p.getX() - o.getX(), p.getY() - o.getY(), p.getZ() - o.getZ())) + " " + BaritoneLink.working());
        try { switch (phase) {
            case 0 -> {
                if (at == 40) run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setDayTime(6000); o = l().players().get(0).blockPosition().offset(10, 0, 0); });
                if (at == 60) run(() -> { for (int x = -6; x < 126; x++) for (int z = -9; z < 10; z++) for (int y = 0; y < 4; y++) { boolean rim = x < 0 || x >= 120 || Math.abs(z) > 7 || y == 0; l().setBlock(o.offset(x, y, z), rim ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.WATER.defaultBlockState(), 2); }
                    for (int x = -6; x < 126; x++) for (int z = -9; z < 10; z++) if (Math.abs(z) > 7 || x == -6 || x == 125) for (int y = 0; y < 9; y++) l().setBlock(o.offset(x, y, z), Blocks.BARRIER.defaultBlockState(), 2);
                    for (int y = 1; y < 4; y++) for (int z = -3; z < 4; z++) l().setBlock(o.offset(60, y, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2); l().setBlock(o.offset(60, 4, 0), Blocks.SMOOTH_STONE.defaultBlockState(), 2); }); // a rock in the way
                if (at == 120) { put(-3); Fighter.put(Fighter.PARKOUR, false); Fighter.put(Fighter.SWIM, false); next(); } }
            case 1 -> { if (at == 60) go(122); if (at > 100 && p.getX() > o.getX() + 120.5 || at > 2400) { slow = at - 60; ShiftTest.log("paddling: " + slow + " ticks"); check(swam == 0, "switched off it leaves it to Baritone"); BaritoneLink.command("cancel"); put(-3); Fighter.put(Fighter.SWIM, true); next(); } }
            case 2 -> { if (at == 60) go(122); if (at == 260) ShiftTest.shot("swim"); if (at > 100 && p.getX() > o.getX() + 120.5 || at > 2400) { int n = at - 60; check(n < slow * 0.7 && at < 2400, "swims 120 blocks in " + n / 20 + " s instead of " + slow / 20 + " s, " + swam + " ticks of it swimming"); check(air > 40 && p.getHealth() == 20, "comes up for air, least left " + air); check(!Swim.busy() && !mc.options.keyShift.isDown() && !mc.options.keySprint.isDown() && !mc.options.keyJump.isDown(), "and lets go of the keys on land"); BaritoneLink.command("cancel"); put(-3); next(); } }
            case 3 -> { // something in the water on the way
                if (at == 60) go(122); if (at == 160) run(() -> { z = net.minecraft.world.entity.EntityType.DROWNED.create(l()); z.setPos(o.getX() + 45, o.getY() + 2, o.getZ() + 0.5); z.setPersistenceRequired(); l().addFreshEntity(z); });
                if (at > 200 && p.getX() > o.getX() + 120.5 || at > 2400) { check(at < 2400 && z != null && !z.isAlive(), "kills a drowned on the way and swims on, " + (at - 60) / 20 + " s"); check(p.isAlive() && air > 40, "without drowning, least air left " + air); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; } }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
