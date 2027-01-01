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

/** Developer test: farming anything a mob drops ("drops"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class DropsTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void page(String q) throws Exception { MenuScreen.showFarm(0); var f = MenuScreen.class.getDeclaredField("search"); f.setAccessible(true); f.set(null, q); Minecraft.getInstance().setScreen(new MenuScreen(null)); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("drops")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("p" + System.currentTimeMillis(), new LevelSettings("p", GameType.SURVIVAL, false, Difficulty.EASY, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' hp " + p.getHealth() + " totems " + p.getInventory().countItem(Items.TOTEM_OF_UNDYING));
        try {
            if (phase == 0 && at == 20) run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); o = l().players().get(0).blockPosition(); });
            if (phase == 0 && at > 100 && (Drops.ready() || at > 1200)) {
                check(Drops.ready(), "knows what " + Drops.items().size() + " things come from"); Object[][] w = {{Items.TOTEM_OF_UNDYING, "minecraft:evoker"}, {Items.WITHER_SKELETON_SKULL, "minecraft:wither_skeleton"}, {Items.PHANTOM_MEMBRANE, "minecraft:phantom"}, {Items.WHITE_WOOL, "minecraft:sheep"}, {Items.SHULKER_SHELL, "minecraft:shulker"}, {Items.NETHER_STAR, "minecraft:wither"}, {Items.GHAST_TEAR, "minecraft:ghast"}, {Items.PRISMARINE_SHARD, "minecraft:guardian"}, {Items.EMERALD, "minecraft:vindicator"}, {Items.IRON_INGOT, "minecraft:zombie"}};
                for (Object[] x : w) check(Drops.mobs((Item) x[0]).contains(x[1]), Craft.name((Item) x[0]) + " from " + Drops.mobs((Item) x[0])); check(!Drops.mobs(Items.IRON_INGOT).contains("minecraft:iron_golem"), "leaves iron golems alone");
                int mod = 0; StringBuilder s = new StringBuilder(); for (Item i : Drops.items()) { String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).toString(); if (!id.startsWith("minecraft:") && mod++ < 12) s.append(id).append(" from ").append(Drops.mobs(i)).append("; "); } check(mod > 5, mod + " modded drops: " + s);
                Fighter.put(Fighter.HUNT, List.of()); Fighter.put(Fighter.PREY, List.of()); page(""); phase = 1; at = 0; }
            if (phase == 1) { if (at == 20) { ShiftTest.shot("drops_all"); page("totem"); } if (at == 40) ShiftTest.shot("drops_totem"); if (at == 45) page("xyzzy"); if (at == 60) { ShiftTest.shot("drops_none"); mc.setScreen(null); Hunt.toggle(Hunt.want("minecraft:totem_of_undying")); Fighter.put(Fighter.HUNT_GOAL, 2); check(Hunt.mobs().equals(Set.of("minecraft:evoker")), "goes for " + Hunt.mobs());
                run(() -> { var v = l().players().get(0); v.getInventory().clearContent(); v.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD)); v.getInventory().setItem(1, new ItemStack(Items.COOKED_BEEF, 32)); Item[] a = {Items.NETHERITE_BOOTS, Items.NETHERITE_LEGGINGS, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_HELMET}; for (int i = 0; i < 4; i++) v.getInventory().armor.set(i, new ItemStack(a[i]));
                    for (int i = 0; i < 3; i++) { var m = net.minecraft.world.entity.EntityType.EVOKER.create(l()); m.setPos(o.getX() + 30 + i * 12, o.getY(), o.getZ()); m.setPersistenceRequired(); l().addFreshEntity(m); } var c = net.minecraft.world.entity.EntityType.COW.create(l()); c.setPos(o.getX() + 12, o.getY(), o.getZ()); l().addFreshEntity(c); }); }
                if (at == 100) { Shift.startHunt(); check(Shift.on, "starts farming totems"); phase = 2; at = 0; } }
            if (phase == 2 && (at > 40 && !Shift.on || at > 4000)) { int n = p.getInventory().countItem(Items.TOTEM_OF_UNDYING); check(n >= 2, "got " + n + " totems from evokers after " + at + ": " + RunLog.recent.stream().limit(2).map(RunLog.Line::text).toList()); check(!l().getEntitiesOfClass(net.minecraft.world.entity.animal.Cow.class, p.getBoundingBox().inflate(80)).isEmpty(), "and left the cow alone"); check(p.isAlive() && Report.crashes == 0, "alive, no bugs"); ShiftTest.done(); phase = 9; }
        } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 9; }
    }
}
