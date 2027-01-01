package dev.vanta;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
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

/** Developer test: a new world with nothing ("new"), a pause that was left over, the player's own AI ("ai"), and rivers with vines and steep banks ("wet"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class NewTest {
    static int t = -1, phase, mark, got; static boolean made; static BlockPos o; static List<String> bodies = Collections.synchronizedList(new ArrayList<>()); static volatile String reply = ""; static volatile int code = 200; static HttpServer web;
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void check(boolean b, String s) { ShiftTest.check(b, s); }
    static void next() { phase++; mark = t; }
    static void tree(BlockPos b) { for (int x = -2; x < 3; x++) for (int z = -2; z < 3; z++) for (int y = 3; y < 6; y++) l().setBlock(b.offset(x, y, z), Blocks.OAK_LEAVES.defaultBlockState(), 2); for (int y = 0; y < 5; y++) l().setBlock(b.above(y), Blocks.OAK_LOG.defaultBlockState(), 2); }
    static void put(double x, double y, double z) { run(() -> { var q = l().players().get(0); q.connection.teleport(o.getX() + x, o.getY() + y, o.getZ() + z, 0, 0); q.setHealth(20); q.getFoodData().setFoodLevel(20); }); }
    static String chat() { StringBuilder b = new StringBuilder(); try { var f = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages"); f.setAccessible(true); for (Object m : (List<?>) f.get(Minecraft.getInstance().gui.getChat())) b.append(((GuiMessageText) () -> ((net.minecraft.client.GuiMessage) m).content().getString()).get()).append("\n"); } catch (Exception e) { b.append(e); } return b.toString(); }
    interface GuiMessageText { String get(); }
    static void wipe() { Minecraft.getInstance().gui.getChat().clearMessages(false); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        String k = ShiftTest.KIND; if (!k.equals("new") && !k.equals("ai") && !k.equals("wet")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("n" + System.currentTimeMillis(), new LevelSettings("n", GameType.SURVIVAL, false, k.equals("new") ? Difficulty.NORMAL : Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; mc.getToasts().clear(); int s = t - mark;
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " starter " + Starter.step + " " + Shift.state + " '" + Shift.describe() + "' at " + (o == null ? "" : p.blockPosition().subtract(o).toShortString()) + " wood " + Kit.wood(p) + " " + Unstick.last + " | " + BaritoneLink.goal());
        if (k.equals("wet") && t % 40 == 0 && phase > 0) ShiftTest.log("shore " + Shore.state() + " y " + p.getY() + " water " + p.isInWater() + " doing " + BaritoneLink.working() + " saved " + Shore.rescued);
        try { if (k.equals("new")) fresh(mc, p, s); else if (k.equals("ai")) ai(mc, p, s); else wet(mc, p, s); } catch (Exception x) { x.printStackTrace(); check(false, "" + x); ShiftTest.done(); }
    }

    static void fresh(Minecraft mc, net.minecraft.client.player.LocalPlayer p, int s) {
        switch (phase) {
            case 0 -> { if (s == 40) run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setDayTime(1000); o = l().players().get(0).blockPosition(); ShiftTest.clearMobs(l()); for (int i = 0; i < 9; i++) tree(o.offset(14 + i % 3 * 7, 0, -8 + i / 3 * 8));
                    for (int x = 0; x < 10; x++) for (int z = 0; z < 10; z++) for (int y = 0; y < 4; y++) l().setBlock(o.offset(-30 + x, y, z), (x == 9 && z % 3 == 1 && y == 1 ? Blocks.COAL_ORE : Blocks.STONE).defaultBlockState(), 2); for (int i = 0; i < 24; i++) { var c = EntityType.COW.create(l()); c.setPos(o.getX() - 6 - i % 3 * 3, o.getY(), o.getZ() + 30 + i); c.setPersistenceRequired(); l().addFreshEntity(c); } });
                if (s == 60) { Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.HOME_ON, ""); Fighter.put(Fighter.CHESTS, List.of()); run(() -> l().players().get(0).getInventory().clearContent()); }
                if (s == 80) { List<String> i = Ideas.all(p).stream().map(Ideas.Idea::id).toList(); check(i.contains("starter"), "offers to set up a first home: " + i); MenuScreen.show("work"); mc.setScreen(new MenuScreen(null)); } if (s == 90) { ShiftTest.shot("n_work"); mc.setScreen(null); BaritoneLink.command("pause"); }
                if (s == 110) { check(BaritoneLink.onPause(), "Baritone is on pause from before"); }
                if (s == 130) { check(Talk.hear(p, "start from nothing").startsWith("Starting"), "starts when it's told"); next(); } }
            case 1 -> { if (s == 10) check(!BaritoneLink.onPause(), "switched Baritone back on by itself"); if (s == 1200) ShiftTest.shot("n_run");
                if (!Home.chests().isEmpty() || s > 5000) { check(Home.set() && Home.chests().size() == 1 && l().getBlockState(Home.chests().get(0).pos()).getBlock() instanceof ChestBlock, "chest and home after " + s / 20 + " s"); check(p.getInventory().items.stream().noneMatch(x -> x.is(Items.CHEST)), "nothing left over"); next(); } }
            case 2 -> { if (s > 40 && !Shift.on && !Shift.busy() || s > 9000) { var box = (Container) l().getChunkAt(Home.chests().get(0).pos()).getBlockEntity(Home.chests().get(0).pos()); StringJoiner j = new StringJoiner(", "); p.getInventory().items.stream().filter(x -> !x.isEmpty()).forEach(x -> j.add(x.toString())); j.add("chest:"); for (int i = 0; i < 27; i++) if (!box.getItem(i).isEmpty()) j.add(box.getItem(i).toString());
                    for (Item i : new Item[]{Items.STONE_PICKAXE, Items.STONE_SWORD, Items.STONE_AXE}) check(p.getInventory().countItem(i) + box.countItem(i) > 0, "has a " + i); check(p.getInventory().countItem(Items.COOKED_BEEF) + box.countItem(Items.COOKED_BEEF) >= 8, "and something to eat"); ShiftTest.log("after " + s / 20 + " s: " + j); check(Report.crashes == 0, "no bugs"); next(); } }
            case 3 -> { // killed in the middle of a pause
                if (s == 10) Fighter.put(Fighter.MINE, List.of("minecraft:stone")); if (s == 30) BaritoneLink.command("goto 900 900"); if (s == 60) { Fighter.held = true; Fighter.setPause(true); check(Fighter.paused, "paused"); run(() -> l().players().get(0).kill()); } if (s == 90) { p.respawn(); Fighter.held = false; } if (s == 130) { check(!BaritoneLink.onPause(), "dying doesn't leave Baritone on pause"); Fighter.halt(); }
                if (s == 150) { BaritoneLink.player("#pause"); BaritoneLink.command("pause"); check(!Fighter.held, "a pause of the player's own is theirs"); } if (s == 170) check(BaritoneLink.onPause(), "stays on pause while nothing goes on"); if (s == 175) Shift.start(); if (s == 200) { check(!BaritoneLink.onPause() && Shift.on, "a new job switches it on"); BaritoneLink.player("#pause"); BaritoneLink.command("pause"); } if (s == 260) { check(Fighter.held && BaritoneLink.onPause(), "but a pause typed at work holds"); BaritoneLink.player("#resume"); BaritoneLink.command("resume"); }
                if (s == 290) { check(!Fighter.held && !BaritoneLink.onPause(), "until it's told to go on"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
            default -> { }
        }
    }

    static void ai(Minecraft mc, net.minecraft.client.player.LocalPlayer p, int s) throws Exception {
        if (web == null) { web = HttpServer.create(new InetSocketAddress("127.0.0.1", 11999), 0); web.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
            web.createContext("/api/tags", x -> { byte[] b = "{\"models\":[{\"name\":\"nomic-embed-text:latest\"},{\"name\":\"qwen3:14b\"},{\"name\":\"qwen3:8b\"}]}".getBytes(); x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); });
            web.createContext("/api/chat", x -> { bodies.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)); try { Thread.sleep(700); } catch (InterruptedException i) { } var m = new com.google.gson.JsonObject(); var c = new com.google.gson.JsonObject(); c.addProperty("content", reply); m.add("message", c); byte[] b = m.toString().getBytes(StandardCharsets.UTF_8); x.sendResponseHeaders(code, b.length); x.getResponseBody().write(b); x.close(); }); web.start(); }
        String[][] say = {
            {"vanta could I bother you for a few sticks and stuff to light my cave", "{\"commands\":[\"get me 16 sticks\",\"get me 32 torches\"],\"answer\":\"\"}", "Getting"},
            {"vanta why is the sky blue", "<think>hm { }</think>{\"commands\":[],\"answer\":\"I only know this game.\"}", "I only know this game."},
            {"vanta blow it all away please", "{\"commands\":[\"/op bob\",\"clean out everything\",\"tell bob to x\"],\"answer\":\"I can't do that.\"}", "I can't do that."},
            {"vanta ask what now", "no json at all", "no local AI"}, {"vanta gibberish here", "", "didn't get that"}};
        if (phase == 0 && s == 60) { Fighter.put(Fighter.AI_URL, "http://127.0.0.1:11999/"); run(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(3, 0, 2), Blocks.CRAFTING_TABLE.defaultBlockState()); }); }
        if (phase == 0 && s == 90) { Home.here(p); Home.addChest(p, o.offset(3, 0, 0), Direction.WEST); for (String bad : new String[]{"https://127.0.0.1:1", "http://example.com:11434", "http://8.8.8.8:11434", "http://me@127.0.0.1:1", "http://127.0.0.1.evil.com:80", "nonsense"}) { Fighter.put(Fighter.AI_URL, bad); check(Brain.base() == null, "won't use " + bad); } for (String good : new String[]{"http://192.168.4.20:11434", "http://localhost:11434", "http://127.0.0.1:11999"}) { Fighter.put(Fighter.AI_URL, good); check(Brain.base() != null, "may use " + good); }
            check(Brain.choose(List.of("a-embed", "zz:1"), "").equals("zz:1") && Brain.choose(List.of("qwen3:14b", "qwen3:8b"), "qwen3:14b").equals("qwen3:14b") && Brain.choose(List.of(), "").isEmpty(), "picks a model"); }
        if (phase == 0 && s > 100 && Craft.ready()) { MenuScreen.show("other"); mc.setScreen(new MenuScreen(null)); next(); return; }
        if (phase == 1) { if (s == 120) { check(Brain.status.contains("qwen3:8b"), "finds it, takes the smaller one: " + Brain.status); ShiftTest.shot("n_settings"); mc.setScreen(null); } if (s == 130) { wipe(); check(Talk.typed("vanta how many iron ingots") && bodies.isEmpty() && !chat().contains("Let me think"), "what it knows itself needs no AI"); next(); } return; }
        int i = phase - 2; if (i >= 0 && i < say.length) {
            if (s == 5) { if (Shift.on) Fighter.halt(); wipe(); reply = say[i][1]; got = bodies.size(); if (i == 4) code = 500; Talk.typed(say[i][0]); } if (s == 8 && i == 0) check(Talk.typed("vanta another strange thing") && chat().contains("still thinking"), "one at a time");
            if (s == 60) { String c = chat(); check(bodies.size() == got + 1 && (c.contains(say[i][2]) || i == 3), "'" + say[i][0] + "' -> " + c.replace("\n", " / ")); if (i == 0) { check(Craft.orders.size() == 2, "both orders are on the list"); check(bodies.get(0).contains("\"stream\":false") && !bodies.get(0).contains(p.getName().getString()), "sends no name"); } if (i == 2) check(!Shift.on && !c.contains("bob"), "nothing it isn't allowed to"); next(); } return; }
        if (phase == 7) { if (s == 5) { web.stop(0); Fighter.put(Fighter.AI_URL, "http://127.0.0.1:11998"); wipe(); try { var f = Brain.class.getDeclaredField("model"); f.setAccessible(true); f.set(null, ""); f = Brain.class.getDeclaredField("looked"); f.setAccessible(true); f.set(null, 0L); } catch (ReflectiveOperationException x) { check(false, "" + x); } Talk.typed("vanta gibberish again"); } if (s == 100) { check(chat().contains("didn't get that") && !chat().contains("think."), "without Ollama it's as before: " + chat().replace("\n", " / ")); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
    }

    /** A river with vines hanging over it and banks two blocks high, crossed with bare hands and then with a pickaxe. */
    static void wet(Minecraft mc, net.minecraft.client.player.LocalPlayer p, int s) {
        switch (phase) {
            case 0 -> { if (s == 40) run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setDayTime(1000); o = l().players().get(0).blockPosition().offset(6, 0, 0); ShiftTest.clearMobs(l()); var rnd = new Random(5);
                    for (int x = -10; x < 60; x++) for (int z = -30; z < 31; z++) { boolean river = x >= 0 && x < 40; for (int y = 0; y < 7; y++) l().setBlock(o.offset(x, y, z), (river ? y < 1 ? Blocks.DIRT : y < 5 ? Blocks.WATER : Blocks.AIR : y < 6 ? Blocks.DIRT : Blocks.GRASS_BLOCK).defaultBlockState(), 2);
                        if (river) { if (rnd.nextInt(3) == 0) l().setBlock(o.offset(x, 9, z), Blocks.MANGROVE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), 2); if (rnd.nextInt(4) == 0) for (int y = 8; y > 4; y--) l().setBlock(o.offset(x, y, z), Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true).setValue(VineBlock.EAST, true).setValue(VineBlock.SOUTH, true).setValue(VineBlock.WEST, true), 18); if (rnd.nextInt(30) == 0) for (int y = 1; y < 9; y++) l().setBlock(o.offset(x, y, z), Blocks.MANGROVE_LOG.defaultBlockState(), 2); } } tree(o.offset(52, 7, 0)); });
                if (s == 80) { put(-4, 7, 0.5); Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.CHESTS, List.of()); run(() -> l().players().get(0).getInventory().clearContent()); } if (s == 110) { Unstick.fixes = 0; BaritoneLink.command("goto " + (o.getX() + 50) + " " + (o.getZ() - 6)); next(); } }
            case 1 -> { if (s == 200) ShiftTest.shot("n_wet"); if (p.getX() > o.getX() + 48 && s > 40 || s > 2400) { check(s <= 2400, "crossed the river with bare hands in " + s / 20 + " s, stuck " + Unstick.fixes + " times: " + Unstick.last); BaritoneLink.command("cancel"); put(20.5, 5, 3.5); Unstick.fixes = 0; next(); } }
            case 2 -> { if (s == 40) BaritoneLink.command("mine 6 minecraft:oak_log"); if (Kit.wood(p) >= 20 || s > 2400) { check(s <= 2400, "from the middle of the river to a tree in " + s / 20 + " s, stuck " + Unstick.fixes + " times: " + Unstick.last); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
            default -> { }
        }
    }
}
