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
    static int t = -1, phase, mark, got; static boolean made; static BlockPos o; static List<String> bodies = Collections.synchronizedList(new ArrayList<>()); static List<String> views = Collections.synchronizedList(new ArrayList<>()); static volatile String reply = ""; static volatile int code = 200; static HttpServer web;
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
        String k = ShiftTest.KIND; if (!k.equals("new") && !k.equals("ai") && !k.equals("wet") && !k.equals("solve")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("n" + System.currentTimeMillis(), new LevelSettings("n", GameType.SURVIVAL, false, k.equals("new") || k.equals("solve") ? Difficulty.EASY : Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; mc.getToasts().clear(); int s = t - mark;
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " starter " + Starter.step + " " + Shift.state + " '" + Shift.describe() + "' at " + (o == null ? "" : p.blockPosition().subtract(o).toShortString()) + " wood " + Kit.wood(p) + " " + Unstick.last + " | " + BaritoneLink.goal());
        if (k.equals("wet") && t % 40 == 0 && phase > 0) ShiftTest.log("shore " + Shore.state() + " y " + p.getY() + " water " + p.isInWater() + " doing " + BaritoneLink.working() + " saved " + Shore.rescued);
        try { if (k.equals("new")) fresh(mc, p, s); else if (k.equals("ai")) ai(mc, p, s); else if (k.equals("solve")) solve(mc, p, s); else wet(mc, p, s); } catch (Exception x) { x.printStackTrace(); check(false, "" + x); ShiftTest.done(); }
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

    static void set(Class<?> c, String n, Object v) { try { var f = c.getDeclaredField(n); f.setAccessible(true); f.set(null, v); } catch (ReflectiveOperationException x) { check(false, "" + x); } }
    static Container chest() { return (Container) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    /** Empties everything, then hungry at home with just this in the chest */
    static void hungry(int health, int food, ItemStack... in) { run(() -> { var q = l().players().get(0); q.connection.teleport(o.getX() + 0.5, o.getY(), o.getZ() + 0.5, 0, 0); q.getInventory().clearContent(); q.getInventory().setItem(1, new ItemStack(Items.STONE_PICKAXE)); q.getInventory().setItem(2, new ItemStack(Items.STONE_SWORD)); q.setHealth(health); q.getFoodData().setFoodLevel(food); q.getFoodData().setSaturation(0); var c = chest(); c.clearContent(); for (int i = 0; i < in.length; i++) c.setItem(i, in[i]); }); }
    static int bread(net.minecraft.client.player.LocalPlayer p) { return p.getInventory().countItem(Items.BREAD) + chest().countItem(Items.BREAD); }
    /** What went wrong in the real pack on 30 December: no room for a furnace on a slope, hay in the chest and still starving, digging by hand, and the AI that helps out. */
    static void solve(Minecraft mc, net.minecraft.client.player.LocalPlayer p, int s) throws Exception {
        if (web == null) { web = HttpServer.create(new InetSocketAddress("127.0.0.1", 11997), 0); web.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
            web.createContext("/api/tags", x -> { byte[] b = "{\"models\":[{\"name\":\"qwen2.5-coder:14b\"},{\"name\":\"qwen3.5:4b\"}]}".getBytes(); x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); });
            web.createContext("/api/show", x -> { byte[] b = "{\"capabilities\":[\"completion\",\"vision\"]}".getBytes(); x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); });
            web.createContext("/api/chat", x -> { String in = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8); boolean look = in.contains("way_is_blocked"); (look ? views : bodies).add(in); try { Thread.sleep(900); } catch (InterruptedException i) { } var m = new com.google.gson.JsonObject(); var c = new com.google.gson.JsonObject(); c.addProperty("content", look ? "{\"reason\":\"It stands in front of a wall.\",\"step\":\"way_is_blocked\"}" : reply); m.add("message", c); byte[] b = m.toString().getBytes(StandardCharsets.UTF_8); x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); }); web.start(); }
        switch (phase) {
            case 0 -> { if (s == 20) { try (var w = java.nio.file.Files.walk(Eyes.dir())) { w.sorted(Comparator.reverseOrder()).forEach(q -> q.toFile().delete()); } catch (java.io.IOException q) { } Report.folder().resolve("lessons.jsonl").toFile().delete(); } if (s == 40) run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setDayTime(1000); ShiftTest.clearMobs(l()); BlockPos g = l().players().get(0).blockPosition(); o = g.above(3); // home on a knoll, with nothing flat at its own height
                    for (int x = -2; x < 5; x++) for (int z = -2; z < 3; z++) for (int y = 0; y < 3; y++) l().setBlock(g.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2); for (int y = 0; y < 2; y++) for (int z = -2; z < 3; z++) l().setBlock(g.offset(-3 - (1 - y), y, z), Blocks.STONE.defaultBlockState(), 2); for (int z = -2; z < 3; z++) { l().setBlock(g.offset(-3, 0, z), Blocks.STONE.defaultBlockState(), 2); l().setBlock(g.offset(-3, 1, z), Blocks.STONE.defaultBlockState(), 2); l().setBlock(g.offset(-4, 1, z), Blocks.AIR.defaultBlockState(), 2); }
                    l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(3, 0, 2), Blocks.CRAFTING_TABLE.defaultBlockState()); for (int i = 0; i < 40; i++) l().setBlock(g.offset(60 + i % 10 * 2, -1, i / 10 * 3), Blocks.COAL_ORE.defaultBlockState(), 2); l().players().get(0).connection.teleport(o.getX() + 0.5, o.getY(), o.getZ() + 0.5, 0, 0); });
                if (s == 80) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o.offset(2, 0, 0)).write())); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); Fighter.put(Fighter.AI, false); Fighter.put(Fighter.BASE_SIZE, 16);
                    var m = Storage.class.getDeclaredMethod("nearby", net.minecraft.client.player.LocalPlayer.class); m.setAccessible(true); var q = Storage.class.getDeclaredMethod("spot", net.minecraft.client.player.LocalPlayer.class, List.class); q.setAccessible(true); Object at = q.invoke(null, p, m.invoke(null, p)); check(at != null, "finds room for a furnace on a slope: " + at);
                    for (net.minecraft.world.level.block.Block z : new net.minecraft.world.level.block.Block[]{Blocks.CANDLE, Blocks.LANTERN, Blocks.STONE, Blocks.WHITE_CARPET}) ShiftTest.log("fake " + z + " " + Terrain.fake(z, z.defaultBlockState()) + " path " + z.defaultBlockState().isPathfindable(net.minecraft.world.level.pathfinder.PathComputationType.LAND)); check(Terrain.fake(Blocks.CANDLE, Blocks.CANDLE.defaultBlockState()) && Terrain.fake(Blocks.POTTED_FERN, Blocks.POTTED_FERN.defaultBlockState()) | !Blocks.POTTED_FERN.defaultBlockState().isPathfindable(net.minecraft.world.level.pathfinder.PathComputationType.LAND) && !Terrain.fake(Blocks.STONE, Blocks.STONE.defaultBlockState()) && !Terrain.fake(Blocks.WHITE_CARPET, Blocks.WHITE_CARPET.defaultBlockState()), "knows that candles and pots are in the way");
                    String v = Vanta.version(), c = Report.clean("Vanta " + v + " at 10.1.2.3:25565"); check(c.contains(v) && !c.contains("10.1.2.3"), "reports show the version and hide the address: " + c);
                    ItemStack odd = new ItemStack(Items.SHEARS); odd.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(new net.minecraft.nbt.CompoundTag())); odd.set(net.minecraft.core.component.DataComponents.RARITY, Rarity.EPIC); p.getInventory().setItem(4, odd); Gear.saving(p); check(Gear.least == 2, "an odd tool of some mod doesn't spare the pickaxes: " + Gear.least); p.getInventory().setItem(4, ItemStack.EMPTY);
                    check(Brain.choose(List.of("qwen2.5-coder:14b", "qwen3.5:4b"), "").equals("qwen3.5:4b"), "prefers the small new model"); }
                if (s > 100 && Craft.ready()) { hungry(8, 6, new ItemStack(Items.CHICKEN, 3), new ItemStack(Items.HAY_BLOCK, 5)); next(); } }
            case 1 -> { if (s == 20) { wipe(); Shift.start(); } if (s > 60 && bread(p) >= 4 || s > 2400) { check(bread(p) >= 4 && !chat().contains("no room"), "bakes bread from hay: " + bread(p) + " after " + s / 20 + " s"); next(); } }
            case 2 -> { if (s == 1) Fighter.halt(); // and with everything of its own tried
                if (s == 20) hungry(8, 4, new ItemStack(Items.HAY_BLOCK, 5)); if (s == 40) { Fighter.put(Fighter.AI, true); Fighter.put(Fighter.AI_URL, "http://127.0.0.1:11997"); reply = "{\"reason\":\"It has hay, and bread needs no furnace.\",\"step\":\"bake_bread\"}"; bodies.clear(); wipe(); Shift.start(); set(Care.class, "meals", 99); set(Care.class, "mealsAt", System.currentTimeMillis()); Shift.comeHome(); }
                if (s > 60 && s < 2400) { set(Care.class, "meals", 99); set(Care.class, "mealsAt", System.currentTimeMillis()); }
                if (s > 60 && bread(p) >= 4 || s > 2400) { String b = bodies.isEmpty() ? "" : bodies.get(0); check(bread(p) >= 4 && chat().contains("My AI says"), "the AI gets it to bake: " + bread(p) + " after " + s / 20 + " s, " + bodies.size() + " questions, " + chat().replace("\n", " / ")); check(b.contains("\"images\":[\"/9j/"), "a picture goes along"); check(b.contains("\"enum\"") && b.contains("bake_bread") && b.contains("qwen3.5:4b") && !b.contains(p.getName().getString()) && !b.contains(o.getX() + " " + o.getY()) && !b.contains(o.getX() + ", " + o.getY()), "sends the steps, no name and no place: " + b); next(); } }
            case 3 -> { if (s == 1) Fighter.halt(); if (s == 20) hungry(8, 4, new ItemStack(Items.HAY_BLOCK, 5)); // an answer that isn't on the list
                if (s == 40) { reply = "{\"reason\":\"x\",\"step\":\"/op bob\"}"; bodies.clear(); wipe(); Shift.start(); Shift.comeHome(); } if (s > 40) { set(Care.class, "meals", 99); set(Care.class, "mealsAt", System.currentTimeMillis()); }
                if (s > 60 && !Shift.on || s > 1200) { check(!Shift.on && chat().contains("no food") && !chat().contains("My AI says") && bodies.size() == 1, "nonsense changes nothing, it stops like before: " + bodies.size()); next(); } }
            case 4 -> { if (s == 1) set(Care.class, "meals", 0); if (s == 20) { hungry(20, 20, new ItemStack(Items.BREAD, 20)); put(40, -3, 0); } if (s == 60) { Shift.start(); reply = "{\"reason\":\"Other spots are easier.\",\"step\":\"move_on\"}"; bodies.clear(); wipe(); }
                if (s == 100) { check(Shift.on && Shift.state == Shift.State.WORK, "at work: " + Shift.state); Unstick.last = "it can't find a way from here"; set(Unstick.class, "strikes", 3); set(Unstick.class, "stuck", Home.Spot.of(p)); BaritoneLink.command("cancel"); }
                if (s == 200) { check(chat().contains("My AI says") && chat().contains("Moving on"), "stuck: the AI sends it somewhere else: " + chat().replace("\n", " / ")); wipe(); // nothing done for a while, and a look at a picture
                    try (var w = java.nio.file.Files.list(Eyes.dir())) { Eyes.keep("mine", "good", java.nio.file.Files.readAllBytes(w.filter(q -> q.toString().endsWith(".jpg")).findFirst().get()), "going well", ""); } }
                if (s == 260) { check(Shift.on && Shift.kind().equals("mine"), "still mining: " + Shift.kind() + " " + Shift.state); views.clear(); set(Eyes.class, "progressAt", System.currentTimeMillis() - 200_000); set(Eyes.class, "lookAt", 0L); }
                if (s == 340) { String v = views.isEmpty() ? "" : views.get(0); int at = v.indexOf("\"images\":["), n = at < 0 ? 0 : v.substring(at, v.indexOf("]", at)).split(",").length; check(n >= 2, "shows it a good example and what it sees now: " + n + " pictures"); check(Eyes.hint().contains("way is blocked"), "takes in what it saw: " + Eyes.hint());
                    String x = java.nio.file.Files.readString(Eyes.dir().resolve("index.jsonl")); check(x.contains("\"verdict\":\"way_is_blocked\"") && x.contains("\"kind\":\"trouble\"") && !x.contains(p.getName().getString()), "and writes it down: " + x.lines().toList());
                    set(Solve.class, "trying", null); Solve.learn("x", "move_on", true); Solve.learn("x", "move_on", false); String q = Solve.learned("x", List.of(new Solve.Way("move_on", "", () -> true))); check(q.equals("move_on helped 1 of 2 times"), "learns what helps: " + q); Fighter.halt(); next(); } }
            case 5 -> { // a worn-out pickaxe, hay behind stone, and only deepslate at home
                if (s == 20) { Fighter.put(Fighter.AI, false); hungry(20, 20, new ItemStack(Items.BREAD, 20), new ItemStack(Items.COBBLED_DEEPSLATE, 11), new ItemStack(Items.STICK, 8)); run(() -> { for (int x = 30; x < 41; x++) for (int z = -5; z < 6; z++) for (int y = -3; y < 3; y++) l().setBlock(o.offset(x, y, z), (x == 35 && z == 0 && y < 0 ? Blocks.HAY_BLOCK : Blocks.DEEPSLATE).defaultBlockState(), 2); var q = l().players().get(0); ItemStack w = new ItemStack(Items.STONE_PICKAXE); w.setDamageValue(w.getMaxDamage() - 1); q.getInventory().setItem(1, w); }); put(26, -3, 0.5); }
                if (s == 60) { Fighter.put(Fighter.MINE, List.of("minecraft:hay_block")); Fighter.put(Fighter.GEAR, true); wipe(); Shift.start(); }
                boolean got = p.getInventory().items.stream().anyMatch(x -> x.is(Items.STONE_PICKAXE) && Gear.works(x)); if (s > 80 && got && p.getInventory().countItem(Items.HAY_BLOCK) > 0 || s > 4000) { check(got && p.getInventory().countItem(Items.HAY_BLOCK) > 0, "makes a pickaxe from deepslate instead of digging by hand, " + s / 20 + " s: " + chat().replace("\n", " / ")); check(Report.crashes == 0, "no bugs"); web.stop(0); ShiftTest.done(); } }
            default -> { }
        }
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
