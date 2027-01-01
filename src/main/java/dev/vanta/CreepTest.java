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

/** Developer test: the same creeper fight many times, with and without running from them. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class CreepTest {
    static int t = -1, n, mark, blown; static boolean made; static BlockPos o; static float low = 99; static final List<LivingEntity> foes = new ArrayList<>(); static final float[] sum = new float[2], worst = {99, 99}; static final int[] boom = new int[2], runs = new int[2], died = new int[2];
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("creep")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(5);
            mc.createWorldOpenFlows().createFreshLevel("c" + System.currentTimeMillis(), new LevelSettings("c", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t == 40) { Fighter.put(Fighter.MODE, Fighter.Mode.ON); srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv); l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, srv); l.getGameRules().getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, srv); l.setDayTime(18000); o = l.players().get(0).blockPosition(); }); }
        if (t < 60) { mark = t; return; }
        int w = n % 2;
        if (s == 2) { srv.execute(() -> { ShiftTest.clearMobs(l); foes.clear(); var q = l.players().get(0); FightTest.outfit(q); q.teleportTo(o.getX() + 60.5 * n, o.getY(), o.getZ() + .5); }); }
        if (s == 30) { low = 99; srv.execute(() -> { var q = l.players().get(0); FightTest.foes.clear(); FightTest.foe(l, q, EntityType.CREEPER, 6, 0); if (w == 0) { FightTest.foe(l, q, EntityType.HUSK, 5, 1); FightTest.foe(l, q, EntityType.CREEPER, -7, 2); } foes.addAll(FightTest.foes); }); }
        if (n < 2 && s > 75 && s > 32 && s % 3 == 0) { StringBuilder b = new StringBuilder("s" + s + " hp " + p.getHealth() + " " + Fighter.debug() + " str " + p.getAttackStrengthScale(0) + " slot " + p.getInventory().selected); for (var c : mc.level.getEntitiesOfClass(net.minecraft.world.entity.monster.Creeper.class, p.getBoundingBox().inflate(12))) b.append(String.format(" | d %.1f hp %.1f sw %.2f %d", c.distanceTo(p), c.getHealth(), c.getSwelling(1), c.getSwellDir())); ShiftTest.log(b.toString()); }
        if (s > 32) { low = Math.min(low, p.getHealth()); }
        if (s > 40 && foes.size() == (w == 0 ? 3 : 1) && foes.stream().noneMatch(LivingEntity::isAlive) || s > 500) {
            int b = 0; for (LivingEntity f : foes) if (f instanceof net.minecraft.world.entity.monster.Creeper c && c.getHealth() > 0) b++;
            runs[w]++; sum[w] += low; worst[w] = Math.min(worst[w], low); boom[w] += b; if (low <= 0) died[w]++;
            ShiftTest.log((w == 0 ? "two and a husk " : "one creeper    ") + "lowest " + low + " blown " + b + " ticks " + s); n++; mark = t;
            if (n == 4) { for (int i = 0; i < 2; i++) ShiftTest.log((i == 0 ? "TWO " : "ONE ") + runs[i] + " fights, average lowest " + sum[i] / runs[i] + ", worst " + worst[i] + ", blown up " + boom[i] + ", died " + died[i]); ShiftTest.done(); }
        }
    }
}
