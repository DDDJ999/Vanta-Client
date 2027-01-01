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

/** Developer test: what Vanta costs while idle, showing its panel, mining, fighting and farming. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class CostTest {
    static int t = -1, phase = -1, mark, fr; static long at; static boolean made; static BlockPos o; static final List<Integer> times = new ArrayList<>(); static long lastFrame;
    static final String[] NAMES = {"panel off, not working", "panel on, not working", "panel off, not working (again)", "panel on, not working (again)", "mining with Baritone", "fighting, 40 mobs around", "farming mobs", "menu open"};
    @SubscribeEvent public static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) { if (ShiftTest.KIND.equals("cost") && t - mark > 100) { long n = System.nanoTime(); if (lastFrame != 0) times.add((int) ((n - lastFrame) / 1000)); lastFrame = n; } }
    static void start(Minecraft mc, ServerLevel l) {
        phase++; mark = t; var srv = mc.getSingleplayerServer();
        Fighter.panic(); mc.setScreen(null); Fighter.put(Fighter.HUD, phase != 0 && phase != 2); Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); Fighter.put(Fighter.MINE, List.of("minecraft:stone", "minecraft:coal_ore")); Fighter.put(Fighter.HUNT, List.of("minecraft:rotten_flesh")); Fighter.put(Fighter.STAY, false); Fighter.put(Fighter.CHESTS, List.of());
        srv.execute(() -> { ShiftTest.clearMobs(l); var q = l.players().get(0); FightTest.outfit(q); q.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 99999, 4)); q.setYRot(30); q.setXRot(10); });
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("cost")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6); mc.options.framerateLimit().set(260); mc.options.enableVsync().set(false);
            mc.createWorldOpenFlows().createFreshLevel("k" + System.currentTimeMillis(), new LevelSettings("k", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(5L, true, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t == 40) { srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv); l.setDayTime(18000); }); var b = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean(); Cost.mem = b::getCurrentThreadAllocatedBytes; }
        if (t < 900) return; // let the world finish loading
        if (phase < 0) { start(mc, l); return; }
        if (s == 40) { o = p.blockPosition(); Fighter.put(Fighter.HOME_POS, new Home.Spot("minecraft:overworld", o).write()); if (phase == 4) Shift.start(); if (phase == 6) Shift.startHunt(); if (phase == 7) { MenuScreen.show("work"); mc.setScreen(new MenuScreen(null)); } }
        if (phase == 5 && s > 30 && s % 100 == 50 || phase == 6 && s > 20 && s % 200 == 30) srv.execute(() -> { var q = l.players().get(0); if (phase == 5) { Fighter.put(Fighter.MODE, Fighter.Mode.ON); ShiftTest.clearMobs(l); } for (int i = 0; i < 40; i++) { int x = q.getBlockX() + l.random.nextInt(30) - 15, z = q.getBlockZ() + l.random.nextInt(30) - 15; EntityType.ZOMBIE.spawn(l, new BlockPos(x, l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), z), MobSpawnType.COMMAND); } });
        if (s == 100) { Cost.reset(); times.clear(); lastFrame = 0; }
        if (s == 700) {
            var c = new ArrayList<>(times); Collections.sort(c); double avg = c.stream().mapToInt(x -> x).average().orElse(1);
            ShiftTest.log(String.format(Locale.ROOT, "COST %-32s fps %.0f slowest1%% %.0f | %s | %.1f KB made per tick | state %s '%s'", NAMES[phase], 1e6 / avg, 1e6 / c.get((int) (c.size() * 0.99)), Cost.text().substring(18), Cost.made / 1024.0 / Math.max(1, Cost.ticks), Shift.state, Shift.describe()));
            if (phase == 7) {
                try { long pid = ProcessHandle.current().pid(); var pr = new ProcessBuilder("jcmd", "" + pid, "GC.class_histogram").start(); long sum = 0, all = 0; int n = 0; for (String x : new String(pr.getInputStream().readAllBytes()).split("\n")) { String[] q = x.trim().split("\\s+"); if (q.length < 4 || !q[0].endsWith(":")) continue; long b = Long.parseLong(q[2]); all += b; if (q[3].contains("dev.vanta")) { sum += b; n++; } } ShiftTest.log("MEMORY Vanta's own objects " + sum / 1024 + " KB in " + n + " classes, whole game " + all / 1048576 + " MB"); } catch (Exception x) { ShiftTest.log("no memory reading " + x); }
                PackTest.check(Report.crashes == 0, "no bugs caught"); ShiftTest.done();
            }
            start(mc, l);
        }
    }
}
