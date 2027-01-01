package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: two real waystones 600 blocks apart, activated by hand, then used by a trip, by the menu and with a warp stone. Libs waystones,balm */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class StoneTest {
    static int t = -1, phase, at, lvl; static boolean made; static BlockPos o, a, b;
    static void check(boolean x, String s) { FightTest.check(x, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static net.minecraft.server.level.ServerPlayer q() { return l().players().get(0); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Item item(String s) { return BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("waystones", s)); }
    static void give(ItemStack... s) { run(() -> { q().getInventory().clearContent(); for (int i = 0; i < s.length; i++) q().getInventory().setItem(i == 0 ? 0 : 19 + i, s[i]); }); }
    static void go(BlockPos p) { run(() -> q().teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5)); }
    static void click(BlockPos f, Direction side) { var p = Minecraft.getInstance().player; Vec3 v = Vec3.atCenterOf(f); Fighter.look(p, v); Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(v, side, f, false)); }
    static void close() { var p = Minecraft.getInstance().player; if (p.containerMenu != p.inventoryMenu) p.closeContainer(); Minecraft.getInstance().setScreen(null); }
    static double off(BlockPos x) { return Minecraft.getInstance().player.position().distanceTo(Vec3.atCenterOf(x)); }
    static void next() { phase++; at = 0; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("stone")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("s" + System.currentTimeMillis(), new LevelSettings("s", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " trip " + Trip.on() + " stones " + Stones.busy() + " '" + Stones.describe() + "' used " + Stones.used + " levels " + p.experienceLevel + " screen " + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()) + " at " + p.blockPosition().toShortString());
        try { switch (phase) {
            case 0 -> { // put both down the way a player does, which names and activates them
                if (at == 40) { o = p.blockPosition(); a = o.offset(4, 0, 0); b = o.offset(604, 0, 0); give(new ItemStack(item("waystone"), 2)); run(() -> q().giveExperienceLevels(30)); check(Stones.installed() && Stones.problem().isEmpty(), "found Waystones"); }
                if (at == 70) { go(a.west(2)); } if (at == 90) click(a.below(), Direction.UP); if (at == 120) close();
                if (at == 130) { click(a, Direction.WEST); } if (at == 160) close(); if (at == 170) go(b.west(2));
                if (at == 260) click(b.below(), Direction.UP); if (at == 290) close(); if (at == 300) click(b, Direction.WEST); if (at == 330) close();
                if (at == 390) { var s = Stones.all(p); ShiftTest.log("known " + s); check(s.size() == 2, "knows both waystones: " + s.size()); check(s.stream().anyMatch(x -> x.pos().distManhattan(a) <= 1) && s.stream().anyMatch(x -> x.pos().distManhattan(b) <= 1), "at the right places"); go(o.offset(-6, 0, 3)); next(); }
            }
            case 1 -> { // a long trip takes it by itself
                if (at == 80) { lvl = p.experienceLevel; Stones.all(p); Trip.start(new Waypoints.Point("far", b.offset(20, 0, 10), Set.of())); check(Stones.busy(), "takes the waystone for a 600 block trip"); }
                if (at > 80 && !Trip.on() || at > 1500) { check(Stones.used == 1 && Math.hypot(p.getX() - b.getX() - 20, p.getZ() - b.getZ() - 10) < 6 && at < 900, "arrived after " + (at - 80) + " ticks, used " + Stones.used + ", levels " + lvl + " to " + p.experienceLevel); check(mc.screen == null, "no screen left open"); Trip.clear(); next(); }
            }
            case 2 -> { // a short trip doesn't
                if (at == 20) { Trip.start(new Waypoints.Point("near", b.offset(60, 0, 0), Set.of())); check(!Stones.busy(), "walks a short trip"); Trip.cancel(false); MenuScreen.show("travel"); mc.setScreen(new MenuScreen(null)); }
                if (at == 30) AutoTest.press(mc, "Waystones"); if (at == 45) { ShiftTest.shot("s_page"); mc.setScreen(null); go(b.offset(5, 0, 4)); }
                if (at == 100) { var s = Stones.all(p).stream().filter(x -> x.pos().distManhattan(a) <= 1).findFirst().orElse(null); Stones.go(p, s); check(Stones.busy(), "Go in the menu starts it"); }
                if (at > 100 && !Stones.busy() || at > 900) { check(off(a) < 12, "went back to the first one, " + (int) off(a) + " away, " + Stones.used + " used"); next(); }
            }
            case 3 -> { // a warp stone from the bag, far from any waystone
                if (at == 5) { give(ItemStack.EMPTY, new ItemStack(item("warp_stone"))); go(o.offset(200, 0, 0)); }
                if (at == 80) { Stones.go(p, Stones.all(p).stream().filter(x -> x.pos().distManhattan(b) <= 1).findFirst().orElse(null)); check(Stones.busy(), "uses the warp stone"); }
                if (at > 80 && !Stones.busy() || at > 900) { check(off(b) < 12, "the warp stone took it there, " + (int) off(b) + " away after " + (at - 80)); check(!mc.options.keyUse.isDown(), "let go of the button"); Trip.clear(); next(); }
            }
            case 4 -> { // no levels left: nothing is taken for free, it walks
                if (at == 5) { run(() -> q().setExperienceLevels(0)); go(a.west(3)); }
                if (at == 80) { int n = Stones.used; Trip.start(new Waypoints.Point("far", b.offset(20, 0, 10), Set.of())); lvl = n; ShiftTest.log("without levels: stones " + Stones.busy() + " trip " + Trip.on()); }
                if (at == 300) { check(Trip.on(), "the trip goes on either way, used " + (Stones.used - lvl)); Trip.cancel(false); check(!Stones.busy() && Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
