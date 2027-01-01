package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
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

/** Developer test: arrows, Ultimine, the double jump, things to wear and flying. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class ExtraTest {
    static int t = -1, phase, at, had; static boolean made; static BlockPos o; static double low; static float hp;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static net.minecraft.server.level.ServerPlayer q() { return l().players().get(0); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Item art(String s) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("artifacts", s)); }
    static void next() { phase++; at = 0; }
    static void bag(ItemStack... s) { run(() -> { q().getInventory().clearContent(); for (int i = 0; i < s.length; i++) q().getInventory().setItem(i, s[i]); }); }
    static void arrow(double dx, double dz) { var p = q(); var a = new net.minecraft.world.entity.projectile.Arrow(l(), p.getX() + dx, p.getEyeY() + 0.3, p.getZ() + dz, new ItemStack(Items.ARROW), null); a.shoot(-dx, 0.6, -dz, 1.4f, 0); l().addFreshEntity(a); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("extra")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(10); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("x" + System.currentTimeMillis(), new LevelSettings("x", GameType.SURVIVAL, false, Difficulty.EASY, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' mined " + Dig.mined + " veins " + Extras.veins + " snaps " + Guard.snaps + " jumps " + Extras.jumps + " at " + p.blockPosition().toShortString());
        if (phase == 1 && p.hurtTime == 9) ShiftTest.log("hit t" + p.tickCount + " at " + p.position() + " health " + p.getHealth() + " by " + p.getLastDamageSource());
        if (phase == 1) Guard.DEBUG = true;
        try { switch (phase) {
            case 0 -> { // veins of 12, far enough apart
                if (at == 40) { Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.JUNK, false); Fighter.put(Fighter.SELF, false); run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setDayTime(1000); o = q().blockPosition(); for (int v = 0; v < 6; v++) for (int i = 0; i < 12; i++) l().setBlockAndUpdate(o.offset(12 + v * 9 + i % 3, -1 - i / 9, i / 3 % 3), Blocks.IRON_ORE.defaultBlockState()); }); }
                if (at == 60) bag(new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.BREAD, 30), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(art("cloud_in_a_bottle")), new ItemStack(art("digging_claws")), new ItemStack(art("lucky_scarf")));
                if (at == 80) { Home.here(p); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); Fighter.put(Fighter.CHECKPOINT, ""); Shift.start(); check(Shift.on && Extras.ultimine() && Extras.artifacts(), "started, Ultimine " + Extras.ultimine() + ", Artifacts " + Extras.artifacts()); }
                if (at > 100 && p.getInventory().countItem(Items.RAW_IRON) >= 60 || at > 2500) { check(p.getInventory().countItem(Items.RAW_IRON) >= 60 && Dig.mined < 40, "whole veins with Ultimine: " + p.getInventory().countItem(Items.RAW_IRON) + " iron in " + at + " ticks, only " + Dig.mined + " dug by hand"); check(p.getInventory().countItem(art("digging_claws")) == 0 && p.getInventory().countItem(art("cloud_in_a_bottle")) == 0 && p.getInventory().countItem(art("lucky_scarf")) == 0 && Extras.canJump(p), "put on the claws, the scarf and the bottle"); check(!Extras.holding() || Dig.digging() != null, "lets go of the key"); next(); }
            }
            case 1 -> { // shot at while mining
                if (at == 5) { run(() -> { q().getInventory().setItem(20, new ItemStack(Items.COBBLESTONE, 64)); for (int i = 0; i < 200; i++) l().setBlockAndUpdate(o.offset(80 + i % 40, -1, 20 + i / 40 * 2), Blocks.IRON_ORE.defaultBlockState()); q().teleportTo(o.getX() + 80.5, o.getY(), o.getZ() + 18.5); q().setHealth(20); }); }
                if (at == 200) { had = Guard.snaps; hp = p.getHealth(); }
                if (at >= 200 && at < 700 && at % 50 == 0) run(() -> { int k = at / 50 % 4; arrow(k == 0 ? 11 : k == 1 ? -11 : k == 2 ? 8 : 0, k == 3 ? 11 : k == 2 ? 8 : 0); });
                if (at > 205 && Guard.snaps == had + 1 && low == 0) { low = 1; ShiftTest.shot("x_wall"); }
                if (at == 760) { check(Guard.snaps - had >= 6, "put up a wall for " + (Guard.snaps - had) + " of 10 arrows"); check(hp - p.getHealth() <= 6, "health " + hp + " before, " + p.getHealth() + " after"); int m = Dig.mined; check(Shift.on && Shift.state == Shift.State.WORK, "still working, " + m + " mined"); had = Dig.mined; }
                if (at == 1100) { check(Dig.mined > had, "and goes on digging, " + (Dig.mined - had) + " more"); Shift.stop("test"); next(); }
            }
            case 2 -> { // falls, without the client tricks
                if (at == 5) { Fighter.put(Fighter.PARKOUR, false); run(() -> { q().setHealth(20); for (int x = -2; x < 3; x++) for (int z = -2; z < 3; z++) l().setBlockAndUpdate(o.offset(x, 12, -40 + z), Blocks.STONE.defaultBlockState()); q().teleportTo(o.getX() + 0.5, o.getY() + 13, o.getZ() - 39.5); }); }
                if (at == 60) { had = Extras.jumps; hp = p.getHealth(); Trip.start(new Waypoints.Point("down", o.offset(30, 0, -40), Set.of())); Trip.anyHeight = true; }
                if (at == 65) { run(() -> q().teleportTo(o.getX() + 4.5, o.getY() + 13, o.getZ() - 39.5)); }
                if (at >= 60 && at % 10 == 0) ShiftTest.log("fall at " + at + ": " + p.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(o)) + " v " + p.getDeltaMovement() + " fly " + p.getAbilities().flying + " trip " + Trip.on());
                if (at == 160) { check(Extras.jumps > had && p.getY() < o.getY() + 3, "used the double jump, now " + (p.getY() - o.getY()) + " up"); check(hp - p.getHealth() < 5, "a 12 block fall took " + (hp - p.getHealth()) + " health instead of 9"); Trip.cancel(false); next(); }
            }
            case 3 -> { // flying, as with an Angel Ring
                if (at == 5) run(() -> { q().getAbilities().mayfly = true; q().onUpdateAbilities(); q().teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); for (int y = 0; y < 30; y++) for (int z = -20; z < 20; z++) l().setBlockAndUpdate(o.offset(90, y, z), Blocks.STONE.defaultBlockState()); });
                if (at == 60) { had = t; Trip.start(new Waypoints.Point("far", o.offset(300, 0, 20), Set.of())); }
                if (at == 160) ShiftTest.shot("x_fly");
                if (at > 60 && !Trip.on() || at > 1500) { double d = Math.hypot(p.getX() - o.getX() - 300, p.getZ() - o.getZ() - 20); check(d < 5 && p.onGround(), "flew 300 blocks over a wall in " + (t - had) / 20 + " s, " + (int) d + " off"); check(!p.getAbilities().flying, "and landed"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
