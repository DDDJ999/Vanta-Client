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

/** Developer test: crowds, creepers, weapons, walls and spawners. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class FightTest {
    static LivingEntity ghost;
    static int t = -1, phase, mark, kills; static boolean made; static BlockPos o; static float low; static final List<LivingEntity> foes = new ArrayList<>(); static float[] res = new float[4];
    static void check(boolean b, String s) { PackTest.check(b, s); }
    static void next() { phase++; mark = t; foes.clear(); }
    static void outfit(ServerPlayer q) { q.getInventory().clearContent(); q.removeAllEffects(); q.setHealth(20); q.getFoodData().setFoodLevel(20); var inv = q.getInventory(); inv.setItem(0, new ItemStack(Items.IRON_PICKAXE)); inv.setItem(1, new ItemStack(Items.DIAMOND_SWORD)); inv.setItem(2, new ItemStack(Items.BREAD, 32)); inv.setItem(3, new ItemStack(Items.COBBLESTONE, 64)); ItemStack sm = new ItemStack(Items.IRON_SWORD); sm.enchant(PackTest.sv(net.minecraft.world.item.enchantment.Enchantments.SMITE), 5); inv.setItem(4, sm); for (var s : new Object[][]{{EquipmentSlot.HEAD, Items.IRON_HELMET}, {EquipmentSlot.CHEST, Items.IRON_CHESTPLATE}, {EquipmentSlot.LEGS, Items.IRON_LEGGINGS}, {EquipmentSlot.FEET, Items.IRON_BOOTS}}) q.setItemSlot((EquipmentSlot) s[0], new ItemStack((Item) s[1])); }
    static void foe(ServerLevel l, ServerPlayer p, EntityType<? extends Mob> k, double x, double z) { Mob m = k.spawn(l, p.blockPosition().offset((int) x, 0, (int) z), MobSpawnType.COMMAND); m.setTarget(p); m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); foes.add(m); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("fight")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("f" + System.currentTimeMillis(), new LevelSettings("f", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        low = Math.min(low, p.getHealth());
        if (t % (phase == 60 ? 40 : 200) == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' hp " + p.getHealth() + " foes " + foes.stream().filter(LivingEntity::isAlive).count() + " walls " + Guard.walls + " mined " + Dig.mined + " archer " + Ranged.debug() + " pos " + (o == null ? "" : p.blockPosition().subtract(o).toShortString()));
        switch (phase) {
            case 0 -> { if (t == 40) { Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.MINE, List.of("minecraft:obsidian")); Fighter.put(Fighter.WALL, false); Fighter.put(Fighter.ESCAPE, true); Fighter.put(Fighter.SPAWNERS, Guard.Spawners.AVOID); Fighter.put(Fighter.MODE, Fighter.Mode.ON); Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.PARKOUR, true);
                    srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv); l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, srv); l.setDayTime(18000); o = l.players().get(0).blockPosition(); ShiftTest.clearMobs(l); }); }
                if (t == 60) next(); }
            case 1, 2 -> { // the same crowd, first one at a time, then with every swing hitting all of them
                if (s == 5) { Fighter.put(Fighter.AURA, phase == 2); srv.execute(() -> { ShiftTest.clearMobs(l); foes.clear(); var q = l.players().get(0); outfit(q); q.teleportTo(o.getX() + .5, o.getY(), o.getZ() + .5); }); }
                if (s == 30) { low = 99; kills = Fighter.kills; srv.execute(() -> { var q = l.players().get(0); for (int[] d : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {3, 3}, {-3, -3}}) foe(l, q, EntityType.HUSK, d[0], d[1]); }); }
                if (s == 60 && phase == 1) { check(p.getInventory().selected == 4, "takes the Smite sword against husks, slot " + p.getInventory().selected); if (phase == 2) ShiftTest.shot("f_crowd"); }
                if (s > 40 && foes.size() == 6 && foes.stream().noneMatch(LivingEntity::isAlive) || s > 900) { res[phase * 2 - 2] = s - 30; res[phase * 2 - 1] = low; ShiftTest.log("crowd of 6 gone in " + (s - 30) + " ticks, lowest health " + low); if (phase == 2) { check(res[2] <= res[0] && res[3] > 0, "hitting everyone is faster: " + res[2] + " against " + res[0] + " ticks, health " + res[3] + " against " + res[1]); check(Fighter.kills - kills >= 5, "counted the kills, " + (Fighter.kills - kills)); } next(); } }
            case 3 -> { // creepers
                if (s == 5) srv.execute(() -> { ShiftTest.clearMobs(l); foes.clear(); outfit(l.players().get(0)); });
                if (s == 30) { low = 99; srv.execute(() -> { var q = l.players().get(0); foe(l, q, EntityType.CREEPER, 6, 0); foe(l, q, EntityType.HUSK, 5, 1); foe(l, q, EntityType.CREEPER, -7, 2); }); }
                if (s == 900) { srv.execute(() -> { var q = l.players().get(0); foe(l, q, EntityType.ZOMBIE, 1, 1); LivingEntity g = foes.remove(foes.size() - 1); g.setInvulnerable(true); ghost = g; }); }
                if (s > 60 && foes.size() == 3 && foes.stream().noneMatch(LivingEntity::isAlive) && s < 690 || s == 700) { check(p.isAlive() && low > 8, "two creepers and a husk, lowest health " + low); mark = t - 899; }
                if (s > 1000 && s % 20 == 0) srv.execute(() -> l.players().get(0).setHealth(20));
                if (s == 1300) { check(RunLog.recent.stream().noneMatch(x -> false) && mc.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(6), x -> x != p && Fighter.hostile(x)).isEmpty() && ghost.isAlive(), "ignores a mob that can't be hurt"); next(); } }
            case 4 -> { // digging with a crowd coming
                if (s == 5) { Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); Fighter.put(Fighter.WALL, true); srv.execute(() -> { ShiftTest.clearMobs(l); foes.clear(); var q = l.players().get(0); outfit(q); q.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); q.teleportTo(o.getX() + 100.5, o.getY(), o.getZ() + .5); for (int i = 0; i < 5; i++) l.setBlockAndUpdate(o.offset(103 + i, 0, 0), Blocks.OBSIDIAN.defaultBlockState()); }); Home.here(p); }
                if (s == 50) { Fighter.put(Fighter.HOME_POS, new Home.Spot("minecraft:overworld", o).write()); Shift.start(); low = 99; }
                if (s == 110) srv.execute(() -> { var q = l.players().get(0); for (int[] d : new int[][]{{-7, 0}, {-7, 3}, {-6, -4}, {-8, 1}}) foe(l, q, EntityType.HUSK, d[0], d[1]); });
                if (s == 170) ShiftTest.shot("f_wall");
                if (s > 200 && Dig.mined >= 3 || s > 1800) { check(Guard.walls > 0, "walled itself in " + Guard.walls + " times"); check(Dig.mined >= 3 && low > 9, "kept digging with 4 mobs around: " + Dig.mined + " obsidian, lowest health " + low + ", escapes " + Shift.escapes); next(); } }
            case 5 -> { // a spawner next to the ore
                if (s == 5) { Fighter.panic(); srv.execute(() -> { ShiftTest.clearMobs(l); foes.clear(); var q = l.players().get(0); outfit(q); q.teleportTo(o.getX() + 300.5, o.getY(), o.getZ() + .5); for (int i = 0; i < 12; i++) { l.setBlockAndUpdate(o.offset(304 + i % 4, -1, i / 4 * 2), Blocks.IRON_ORE.defaultBlockState()); l.setBlockAndUpdate(o.offset(420 + i * 2, -1, 0), Blocks.IRON_ORE.defaultBlockState()); }
                        l.setBlockAndUpdate(o.offset(306, 0, 6), Blocks.SPAWNER.defaultBlockState()); ((SpawnerBlockEntity) l.getBlockEntity(o.offset(306, 0, 6))).setEntityId(EntityType.HUSK, l.random); }); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); }
                if (s == 50) { Shift.start(); low = 99; Dig.mined = 0; }
                if (s > 60 && p.getX() > o.getX() + 400 && Dig.mined >= 2 || s > 3500) { check(RunLog.recent.stream().anyMatch(x -> x.text().contains("spawner")) || low > 15, "left the spawner or beat it easily"); check(p.getX() > o.getX() + 360 || p.blockPosition().distSqr(o.offset(306, 0, 6)) > 50 * 50, "works away from it, " + (int) Math.sqrt(p.blockPosition().distSqr(o.offset(306, 0, 6))) + " blocks"); check(p.isAlive() && low > 0, "lowest health " + low); next(); } }
            case 6, 7 -> { // archers: without a bow, then with one
                if (s == 5) { Fighter.panic(); Fighter.put(Fighter.MODE, Fighter.Mode.ON); srv.execute(() -> { ShiftTest.clearMobs(l); foes.clear(); var q = l.players().get(0); outfit(q); if (phase == 7) { q.getInventory().setItem(20, new ItemStack(Items.BOW)); q.getInventory().setItem(21, new ItemStack(Items.ARROW, 64)); } q.teleportTo(o.getX() - 100.5, o.getY(), o.getZ() + .5); }); }
                if (s == 30) { low = 99; Ranged.shots = 0; srv.execute(() -> { var q = l.players().get(0); foe(l, q, EntityType.SKELETON, 14, 0); foe(l, q, EntityType.SKELETON, -12, 5); foe(l, q, EntityType.STRAY, 2, 15); for (LivingEntity f : foes) f.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW)); }); }
                if (s == 90) ShiftTest.shot("f_bow" + phase);
                if (s > 60 && foes.size() == 3 && foes.stream().noneMatch(LivingEntity::isAlive) || s > 1200) { check(foes.stream().noneMatch(LivingEntity::isAlive) && p.isAlive(), (phase == 6 ? "ran down" : "shot") + " three archers in " + (s - 30) + " ticks, lowest health " + low + ", shots " + Ranged.shots); next(); } }
            case 8 -> { // better armor on the ground while working
                if (s == 5) { Fighter.panic(); Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); srv.execute(() -> { ShiftTest.clearMobs(l); var q = l.players().get(0); outfit(q); q.teleportTo(o.getX() + 420.5, o.getY(), o.getZ() + .5); for (int i = 0; i < 20; i++) l.setBlockAndUpdate(o.offset(425 + i * 3, -1, 4), Blocks.IRON_ORE.defaultBlockState()); }); }
                if (s == 50) { Shift.start(); srv.execute(() -> { var d = new net.minecraft.world.entity.item.ItemEntity(l, o.getX() + 420, o.getY() + 1, o.getZ() - 9, new ItemStack(Items.DIAMOND_CHESTPLATE)); d.setDeltaMovement(0, 0, 0); l.addFreshEntity(d); }); }
                if (s > 60 && p.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE) || s == 900) { check(p.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), "picked up better armor and wears it"); check(Report.crashes == 0, "no bugs caught"); ShiftTest.done(); } }
            default -> { }
        }
    }
}
