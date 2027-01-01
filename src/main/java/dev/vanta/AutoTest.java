package dev.vanta;

import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Difficulty;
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

/** Developer test, left out of the released jar: a full trip across lily pads with modded ambushes. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class AutoTest {
    static final List<LivingEntity> foes = new ArrayList<>();
    static int t = -1, phase = 0, mark, wave, ate;
    static boolean made; static int f0, lastFix = 99999999;
    static BlockPos o;
    static LivingEntity cow;

    static void log(String s) { System.out.println("[AUTOTEST] " + s); }
    static void done(String s) { log(s); Runtime.getRuntime().halt(0); }
    static void next() { phase++; mark = t; }
    static void shot(String n) { Screenshot.grab(new java.io.File("."), n + ".png", Minecraft.getInstance().getMainRenderTarget(), c -> {}); }
    static void press(Minecraft mc, String text) {
        for (var c : mc.screen.children()) if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals(text) && b.active) { b.onPress(); return; }
        log("no button " + text);
    }
    static void waypoint(String name, BlockPos p) {
        try {
            try {
                Class<?> w = Class.forName("journeymap.client.waypoint.Waypoint"), ty = Class.forName("journeymap.client.waypoint.Waypoint$Type"), st = Class.forName("journeymap.client.waypoint.WaypointStore");
                Object wp = w.getConstructor(String.class, BlockPos.class, java.awt.Color.class, ty, String.class, boolean.class).newInstance(name, p, java.awt.Color.RED, ty.getEnumConstants()[0], "minecraft:overworld", true);
                st.getMethod("save", w, boolean.class).invoke(st.getField("INSTANCE").get(null), wp, true);
            } catch (ClassNotFoundException e) {
                Object wp = null;
                for (var m : Class.forName("journeymap.api.v2.common.waypoint.WaypointFactory").getMethods()) if (m.getName().equals("createWaypoint") && m.getParameterCount() == 5 && m.getParameterTypes()[3] == String.class) {
                    Object[] a = new Object[m.getParameterCount()]; int str = 0;
                    for (int i = 0; i < a.length; i++) { Class<?> c = m.getParameterTypes()[i];
                        a[i] = c == String.class ? new String[]{"journeymap", name, "minecraft:overworld"}[str++] : c == BlockPos.class ? p : c == boolean.class ? (Object) true : c == net.minecraft.resources.ResourceKey.class ? Level.OVERWORLD : null; }
                    log("factory " + m + " " + Arrays.toString(a));
                    wp = m.invoke(null, a); break;
                }
                Class<?> st = Class.forName("journeymap.common.waypoint.WaypointStore"); Object s = st.getMethod("getInstance").invoke(null);
                for (var m : st.getMethods()) if (m.getName().equals("save") && m.getParameterCount() == 3) m.invoke(s, wp, true, m.getParameterTypes()[2].getMethod("self").invoke(null));
            }
        } catch (Throwable e) { e.printStackTrace(); }
    }

    static void mobs(Minecraft mc) {
        Map<String, int[]> n = new TreeMap<>(); List<String> odd = new ArrayList<>();
        for (EntityType<?> ty : BuiltInRegistries.ENTITY_TYPE) try {
            if (!(ty.create(mc.level) instanceof LivingEntity e)) continue;
            boolean auto = e instanceof net.minecraft.world.entity.monster.Enemy || ty.getCategory() == MobCategory.MONSTER;
            int[] c = n.computeIfAbsent(Fighter.id(ty).split(":")[0], k -> new int[2]); c[0]++; if (auto) c[1]++;
            if (!auto && !Fighter.id(ty).startsWith("minecraft") && e.getAttributes().hasAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) odd.add(Fighter.id(ty));
        } catch (Throwable ignored) { }
        n.forEach((k, c) -> log("mobs " + k + ": " + c[0] + " living, " + c[1] + " attacked on sight"));
        log("fight back only: " + odd);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!Boolean.getBoolean("vanta.autotest")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (phase == 7) { t++; if (t > mark + 40) { shot("logout"); done("PASS logout, screen=" + mc.screen.getClass().getSimpleName()); } return; }
            if (!made && mc.getOverlay() == null && mc.screen != null) {
                made = true;
                mc.options.renderDistance().set(8);
                mc.createWorldOpenFlows().createFreshLevel("t" + System.currentTimeMillis(),
                    new LevelSettings("t", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen());
            }
            return;
        }
        if (mc.player == null) return;
        t++;
        var srv = mc.getSingleplayerServer(); ServerLevel l = srv.overworld();
        boolean nofix = Boolean.getBoolean("vanta.nofix");
        if (phase == 0 && t == 60) {
            Fighter.put(Fighter.LOGOUT, true); Fighter.put(Fighter.PARKOUR, false); Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.BLOCKS, !nofix); Fighter.put(Fighter.UNSTICK, !nofix);
            srv.execute(() -> {
                l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv);
                l.setDayTime(18000);
                ServerPlayer p = l.players().get(0);
                p.getInventory().clearContent();
                p.getInventory().setItem(0, new ItemStack(Items.NETHERITE_PICKAXE));
                p.getInventory().setItem(3, new ItemStack(Items.NETHERITE_SWORD));
                p.getInventory().setItem(20, new ItemStack(Items.ROTTEN_FLESH, 64));
                p.getInventory().setItem(21, new ItemStack(Items.BREAD, 32));
                for (EquipmentSlot s : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET))
                    p.setItemSlot(s, new ItemStack(switch (s) { case HEAD -> Items.NETHERITE_HELMET; case CHEST -> Items.NETHERITE_CHESTPLATE; case LEGS -> Items.NETHERITE_LEGGINGS; default -> Items.NETHERITE_BOOTS; }));
                p.getFoodData().setFoodLevel(12); p.getFoodData().setSaturation(0);
                o = p.blockPosition();
                Block pad = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("biomesoplenty:huge_lily_pad"));
                for (int x = 25; x <= 32; x++) for (int z = -40; z <= 39; z++) {
                    for (int y = 1; y <= 3; y++) l.setBlock(o.offset(x, -y, z), Blocks.WATER.defaultBlockState(), 18);
                    var st = pad.defaultBlockState();
                    for (var pr : st.getProperties()) if (pr.getName().equals("quarter")) { // match the 2x2 shape
                        for (Object v : pr.getPossibleValues()) { String q = v.toString().toLowerCase(Locale.ROOT); boolean south = (z & 1) == 1, east = (x & 1) == 0; if (q.contains(south ? "south" : "north") && q.contains(east ? "east" : "west")) st = set(st, pr, v); }
                    }
                    l.setBlock(o.offset(x, 0, z), st, 18);
                }
            });
        }
        if (phase == 0 && t == 100) { mobs(mc); waypoint("Home Base", o); waypoint("Night Trip", o.offset(110, 0, 3)); log("waypoints: " + Waypoints.all() + " " + Waypoints.problem); mc.player.connection.sendCommand("time query day"); mc.setScreen(new MenuScreen(null)); }
        if (phase == 0 && t == 110) shot("menu1");
        if (phase == 0 && t == 112) { MenuScreen.show("mobs"); mc.setScreen(new MenuScreen(null)); }
        if (phase == 0 && t == 120) shot("menu3");
        if (phase == 0 && t == 122) { MenuScreen.show("travel"); mc.setScreen(new MenuScreen(null)); }
        if (phase == 0 && t == 130) shot("menu2");
        if (phase == 0 && t == 135) {
            srv.execute(() -> cow = EntityType.COW.spawn(l, o.offset(40, 0, 1), MobSpawnType.COMMAND));
            var w = Waypoints.all().stream().filter(x -> x.name().equals("Night Trip")).findFirst().orElse(null);
            if (w == null) { done("FAIL no waypoint"); return; }
            srv.execute(() -> { for (int i = 1; i < 5; i++) l.setBlockAndUpdate(o.offset(i * 3, 0, -8), Blocks.IRON_ORE.defaultBlockState());
                for (int i = 0; i < 2; i++) foes.add(EntityType.HUSK.spawn(l, o.offset(3, 0, -4 + i), MobSpawnType.COMMAND)); });
            mc.setScreen(new ChatScreen("#mine iron_ore")); mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), 257, 0, 1, 0); phase = 30; mark = t; return;
        }
        if (phase == 30 && t > mark + 40) {
            boolean left = false; for (int i = 1; i < 5; i++) left |= l.getBlockState(o.offset(i * 3, 0, -8)).is(Blocks.IRON_ORE);
            if (left && t < mark + 1500) return;
            log((left ? "FAIL" : "PASS") + " mining, took " + (t - mark) + " kills=" + Fighter.kills);
            BaritoneLink.command("cancel");
            var w = Waypoints.all().stream().filter(x -> x.name().equals("Night Trip")).findFirst().orElse(null);
            phase = 0; Trip.start(w); next();
            log("modded blocks fixed: " + (Terrain.solid == null ? "later" : Terrain.solid.size()));
        }
        if (phase == 1) {
            if (Eater.eating) ate++;
            double x = mc.player.getX() - o.getX();
            if (!nofix && (wave == 0 && x > 8 || wave == 1 && x > 55 || wave == 2 && x > 80)) {
                String[] who = {"minecraft:husk", System.getProperty("bb.a", "minecraft:spider"), System.getProperty("bb.b", "minecraft:zombie")}; String id = who[wave++];
                srv.execute(() -> { for (int i = 0; i < 3; i++) { var en = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(id)).spawn(l, l.players().get(0).blockPosition().offset(3, 0, i - 1), MobSpawnType.COMMAND); if (en instanceof LivingEntity v) foes.add(v); else log("no spawn " + id); } });
            }
            if (t % 200 == 0) log("t=" + t + " x=" + (int) x + " y=" + (mc.player.getBlockY() - o.getY()) + " z=" + (int) (mc.player.getZ() - o.getZ()) + " hp=" + mc.player.getHealth() + " food=" + mc.player.getFoodData().getFoodLevel() + " foes=" + foes.stream().filter(LivingEntity::isAlive).count() + "/" + foes.size() + " work=" + BaritoneLink.working() + " fixes=" + Unstick.fixes + (Terrain.solid == null ? "" : " solid=" + Terrain.solid.size() + "/" + Terrain.machines.size()));
            if (t == mark + 150) shot("trip");
            if (!Trip.on()) { log("trip ended at x=" + (int) x + " after " + (t - mark) + " ticks, guard=" + Trip.guard + " kills=" + Fighter.kills + " foes alive=" + foes.stream().filter(LivingEntity::isAlive).map(Object::toString).toList() + " ate=" + ate + " food=" + mc.player.getFoodData().getFoodLevel() + " cow=" + cow.getHealth() + " fixes=" + Unstick.fixes); if (x < 100) { done("FAIL trip"); return; } next(); }
            else if (t > mark + (nofix ? 1600 : 6000)) { log("fixes " + Unstick.fixes + " " + Unstick.last); done(nofix ? "BASELINE did not arrive, x=" + (int) x : "FAIL timeout"); }
        }
        if (phase == 2 && t == mark + 20) { srv.execute(() -> foes.add(EntityType.HUSK.spawn(l, l.players().get(0).blockPosition().offset(2, 0, 1), MobSpawnType.COMMAND))); next(); }
        if (phase == 3 && t == mark + 160) { boolean ok = foes.stream().noneMatch(LivingEntity::isAlive); log(ok ? "PASS guard and fights" : "FAIL guard " + foes); next(); }
        if (phase == 4 && t == mark + 5) { // something nothing marks as a monster, that hurts the player
            srv.execute(() -> { var g = EntityType.IRON_GOLEM.spawn(l, l.players().get(0).blockPosition().offset(2, 0, 0), MobSpawnType.COMMAND); g.setHealth(6); l.players().get(0).setHealth(20); g.setTarget(l.players().get(0)); g.setPlayerCreated(false); foes.clear(); foes.add(g); }); next(); }
        if (phase == 5 && t == mark + 200 && mark > 0) { log((foes.get(0).isAlive() ? "FAIL" : "PASS") + " fights back against a neutral mob"); f0 = Unstick.fixes;
            srv.execute(() -> { ServerPlayer p = l.players().get(0); for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-3, -1, -3), p.blockPosition().offset(3, 4, 3)))
                { BlockPos r = b.subtract(p.blockPosition()); if (Math.abs(r.getX()) == 3 || Math.abs(r.getZ()) == 3 || r.getY() == -1 || r.getY() == 4) l.setBlock(b, Blocks.BEDROCK.defaultBlockState(), 2); } p.setHealth(20); });
            phase = 20; mark = t; }
        if (phase == 20 && lastFix == 99999999 && Unstick.fixes > f0) lastFix = t;
        if (phase == 20 && t == mark + 20) Trip.start(Waypoints.all().stream().filter(x -> x.name().equals("Home Base")).findFirst().get());
        if (phase == 20 && t > mark + 60 && !Trip.on() || phase == 20 && t > mark + 2400) {
            log((!Trip.on() && Trip.guard && Unstick.fixes >= f0 + 5 ? "PASS" : "FAIL") + " trapped: gave up after " + (t - mark) + " ticks, " + (Unstick.fixes - f0) + " tries: " + Unstick.last);
            Trip.cancel(false); phase = 5;
            Trip.start(Waypoints.all().stream().filter(x -> x.name().equals("Home Base")).findFirst().get()); next(); }
        if (phase == 6 && t == mark + 60) { srv.execute(() -> l.players().get(0).setHealth(5)); next(); }
        if (phase == 7 && t > mark + 100) done("FAIL still online, hp=" + mc.player.getHealth());
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static net.minecraft.world.level.block.state.BlockState set(net.minecraft.world.level.block.state.BlockState s, net.minecraft.world.level.block.state.properties.Property p, Object v) { return s.setValue(p, (Comparable) v); }
}
