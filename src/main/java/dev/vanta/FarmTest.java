package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: farming mobs for their drops. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class FarmTest {
    static int t = -1, phase, mark; static boolean made; static BlockPos o; static LivingEntity calf, named, pet, homeCow; static float low = 99;
    static void check(boolean b, String s) { PackTest.check(b, s); }
    static void next() { phase++; mark = t; }
    static <T extends Mob> T put(ServerLevel l, EntityType<T> k, int x, int z) { T m = k.spawn(l, o.offset(x, 0, z), MobSpawnType.COMMAND); return m; }
    static int stored(ServerLevel l, Item i) { return l.getChunkAt(o.offset(4, 0, 0)).getBlockEntity(o.offset(4, 0, 0)) instanceof Container c ? c.countItem(i) : -1; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.startsWith("farm")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("a" + System.currentTimeMillis(), new LevelSettings("a", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld(); low = Math.min(low, p.getHealth());
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' hp " + p.getHealth() + " kills " + (Fighter.kills - Hunt.startKills) + " got " + Hunt.collected(p) + " pos " + (o == null ? "" : p.blockPosition().subtract(o).toShortString()));
        if (phase == 1 && t % 20 == 0) { var c = p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Creeper.class, p.getBoundingBox().inflate(12)).stream().sorted(java.util.Comparator.comparingDouble(x -> x.distanceTo(p))).limit(3).map(x -> String.format("%.1f/%.0fhp/%.1f", x.distanceTo(p), x.getHealth(), x.getSwelling(1))).toList(); if (!c.isEmpty()) ShiftTest.log("creepers " + c + " " + Fighter.debug() + " paused " + Fighter.paused + " bari " + BaritoneLink.working() + " strength " + p.getAttackStrengthScale(0) + " v " + String.format("%.2f", p.getDeltaMovement().horizontalDistance())); }
        if (phase == 2 && ShiftTest.KIND.equals("farm1")) { ShiftTest.done(); return; }
        switch (phase) {
            case 0 -> { if (t == 40) { for (var c : List.of(Fighter.CHESTS, Fighter.MINE, Fighter.KEEP, Fighter.TOSS, Fighter.HUNT, Fighter.PREY)) Fighter.put((net.neoforged.neoforge.common.ModConfigSpec.ConfigValue) c, List.of()); Fighter.put(Fighter.GEAR, false); Fighter.put(Fighter.RADIUS, 0); Fighter.put(Fighter.HUNT_GOAL, 0); Fighter.put(Fighter.STAY, false); Fighter.put(Fighter.BIN, "");
                    srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv); l.setDayTime(18000); o = l.players().get(0).blockPosition(); ShiftTest.clearMobs(l); FightTest.outfit(l.players().get(0)); l.setBlockAndUpdate(o.offset(4, 0, 0), Blocks.CHEST.defaultBlockState()); }); }
                if (t == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(4, 0, 0), Direction.WEST, o.offset(3, 0, 0)).write())); MenuScreen.show("farm"); mc.setScreen(new MenuScreen(null)); LootTest.click(mc, "Start farming"); check(!Shift.on && MenuScreen.on("farm"), "asks what to farm first"); }
                if (t == 65) { Hunt.toggle(Hunt.WANTS.get(4)); Hunt.toggle(Hunt.WANTS.get(0)); mc.setScreen(new MenuScreen(null)); }
                if (t == 75) { ShiftTest.shot("g_farm"); mc.setScreen(null); srv.execute(() -> { l.players().get(0).teleportTo(o.getX() + 120.5, o.getY(), o.getZ() + .5);
                        for (int i = 0; i < 6; i++) put(l, EntityType.COW, 130 + i * 4, i % 3 * 6 - 6); for (int i = 0; i < 5; i++) put(l, EntityType.CREEPER, 135 + i * 5, 14); put(l, EntityType.PIG, 128, 2); put(l, EntityType.SHEEP, 126, -2);
                        calf = put(l, EntityType.COW, 125, 4); ((AgeableMob) calf).setBaby(true); named = put(l, EntityType.COW, 125, -4); named.setCustomName(net.minecraft.network.chat.Component.literal("Betsy")); homeCow = put(l, EntityType.COW, 8, 8); }); next(); } }
            case 1 -> { if (s == 60) { Fighter.put(Fighter.HUNT_GOAL, 0); Shift.startHunt(); low = 99; }
                if (s == 200) ShiftTest.shot("g_run");
                boolean all = s > 100 && l.getEntitiesOfClass(LivingEntity.class, net.minecraft.world.phys.AABB.encapsulatingFullBlocks(o.offset(110, -5, -40), o.offset(220, 10, 60)), x -> x.isAlive() && !(x instanceof net.minecraft.world.entity.player.Player) && (x.getType() == EntityType.CREEPER || x.getType() == EntityType.COW && !x.isBaby() && !x.hasCustomName())).isEmpty();
                if (all && l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(40)).isEmpty() || s > 3000) { check(all, "killed the cows and creepers, " + (Fighter.kills - Hunt.startKills)); check(p.getInventory().countItem(Items.BEEF) > 0 && p.getInventory().countItem(Items.GUNPOWDER) > 0, "picked up beef " + p.getInventory().countItem(Items.BEEF) + " and gunpowder " + p.getInventory().countItem(Items.GUNPOWDER)); check(calf.isAlive() && named.isAlive() && homeCow.isAlive(), "left the calf, Betsy and the cow at home alone"); check(l.getEntitiesOfClass(net.minecraft.world.entity.animal.Pig.class, net.minecraft.world.phys.AABB.encapsulatingFullBlocks(o.offset(80, -5, -60), o.offset(260, 10, 80))).size() == 1, "left the pig alone"); check(p.isAlive() && low > 6, "lowest health " + low); next(); } }
            case 2 -> { if (s == 5) { Fighter.put(Fighter.HUNT_GOAL, Hunt.collected(p) + 3); srv.execute(() -> { for (int i = 0; i < 6; i++) put(l, EntityType.COW, p.blockPosition().getX() - o.getX() + 70 + i * 3, p.blockPosition().getZ() - o.getZ()); }); }
                if (!Shift.on || s > 4000) { check(!Shift.on && stored(l, Items.BEEF) > 0 && stored(l, Items.GUNPOWDER) > 0, "walked on, found more, and took it all home: beef " + stored(l, Items.BEEF) + " gunpowder " + stored(l, Items.GUNPOWDER) + " | " + Shift.note); check(Home.spot().near(p, 30), "ended at home"); next(); } }
            case 3 -> { // a mob farm: zombies dropping in front of a spot
                if (s == 5) { Fighter.put(Fighter.STAY, true); Fighter.put(Fighter.HUNT, List.of("minecraft:rotten_flesh")); Fighter.put(Fighter.HUNT_GOAL, 0); srv.execute(() -> { FightTest.outfit(l.players().get(0)); l.players().get(0).teleportTo(o.getX() + 300.5, o.getY(), o.getZ() + .5); }); }
                if (s == 60) Shift.startHunt();
                if (s > 80 && s < 1000 && s % 80 == 0) srv.execute(() -> { put(l, EntityType.ZOMBIE, 303, 1); put(l, EntityType.ZOMBIE, 302, -2); });
                if (s == 1300) { check(Fighter.kills - Hunt.startKills >= 18, "killed what came, " + (Fighter.kills - Hunt.startKills)); check(p.blockPosition().distSqr(o.offset(300, 0, 0)) < 9, "still on its spot"); check(Hunt.collected(p) > 0, "collected " + Hunt.collected(p) + " rotten flesh"); check(Report.crashes == 0, "no bugs caught"); ShiftTest.done(); } }
            default -> { }
        }
    }
}
