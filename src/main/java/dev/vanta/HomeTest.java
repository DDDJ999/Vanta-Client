package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Developer test: moving to a new base ("moving"), and the buildings to choose from ("houses"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class HomeTest {
    static int t = -1, phase, mark, n; static boolean made; static BlockPos o; static Map<Item, Integer> all = Map.of(); static Build.Print hut; static BlockPos mark2; static boolean packing;
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void check(boolean b, String s) { ShiftTest.check(b, s); }
    static void next() { phase++; mark = t; }
    static BaseContainerBlockEntity box(BlockPos b) { return l().getBlockEntity(b) instanceof BaseContainerBlockEntity c ? c : null; }
    /** Everything in containers within reach of a spot, and in the bag */
    static Map<Item, Integer> count(BlockPos c, boolean bag) { return Minecraft.getInstance().getSingleplayerServer().submit(() -> counted(c, bag)).join(); } // the world only tells its own thread what's in a chest
    static Map<Item, Integer> counted(BlockPos c, boolean bag) { Map<Item, Integer> m = new HashMap<>(); for (BlockPos b : BlockPos.betweenClosed(c.offset(-14, -4, -14), c.offset(14, 4, 14))) { var e = box(b); if (e != null) for (int i = 0; i < e.getContainerSize(); i++) if (!e.getItem(i).isEmpty()) m.merge(e.getItem(i).getItem(), e.getItem(i).getCount(), Integer::sum); } if (bag) for (ItemStack s : l().players().get(0).getInventory().items) if (!s.isEmpty()) m.merge(s.getItem(), s.getCount(), Integer::sum); return m; }
    static int blocks(BlockPos c, Block k) { int n = 0; for (BlockPos b : BlockPos.betweenClosed(c.offset(-14, -4, -14), c.offset(14, 4, 14))) if (l().getBlockState(b).is(k)) n++; return n; }
    static void base(BlockPos b) {
        for (int x = -12; x < 13; x++) for (int z = -12; z < 13; z++) for (int y = 0; y < 5; y++) l().setBlock(b.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        BlockState c = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST); l().setBlock(b.offset(4, 0, 0), c.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2); l().setBlock(b.offset(4, 0, 1), c.setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
        l().setBlock(b.offset(4, 0, 4), c, 3); l().setBlock(b.offset(0, 0, 5), Blocks.BARREL.defaultBlockState(), 3); l().setBlock(b.offset(-4, 0, 0), Blocks.FURNACE.defaultBlockState(), 3); l().setBlock(b.offset(-4, 0, 2), Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
        Item[] k = {Items.IRON_INGOT, Items.DIAMOND, Items.COBBLESTONE, Items.OAK_LOG, Items.GOLD_INGOT, Items.BREAD, Items.REDSTONE, Items.DIRT, Items.EMERALD}; int i = 0;
        for (BlockPos q : List.of(b.offset(4, 0, 0), b.offset(4, 0, 1), b.offset(4, 0, 4), b.offset(0, 0, 5))) for (int j = 0; j < 27; j++) box(q).setItem(j, new ItemStack(k[i++ % k.length], 64));
        box(b.offset(-4, 0, 0)).setItem(0, new ItemStack(Items.RAW_IRON, 7)); var v = l().players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); v.setItem(1, new ItemStack(Items.IRON_AXE)); v.setItem(2, new ItemStack(Items.BREAD, 20));
    }
    static void old(net.minecraft.client.player.LocalPlayer p, BlockPos b) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(b.offset(4, 0, 0), Direction.WEST, b.offset(3, 0, 0)).write(), new Home.Chest(b.offset(4, 0, 4), Direction.WEST, b.offset(3, 0, 4)).write(), new Home.Chest(b.offset(0, 0, 5), Direction.NORTH, b.offset(0, 0, 4)).write())); }
    static void to(BlockPos b) { run(() -> l().players().get(0).teleportTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5)); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        String k = ShiftTest.KIND; if (!Set.of("moving", "houses", "making").contains(k)) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("m" + System.currentTimeMillis(), new LevelSettings("m", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; mc.getToasts().clear(); int s = t - mark;
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' " + (k.equals("moving") ? Move.line() : Build.left + " left") + " at " + p.blockPosition().toShortString() + " free " + Gear.free(p));
        if (t == 40) { Move.DEBUG = true; for (var x : List.of(Fighter.KIT, Fighter.SMITH, Fighter.NEARBY, Fighter.AI, Fighter.SUGGEST)) Fighter.put(x, false); o = p.blockPosition(); run(() -> { l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, l().getServer()); l().setDayTime(5000); }); }
        if (t < 60) return; if (t == 60) { mark = 60; s = 0; phase = Integer.getInteger("vanta.phase", 0); } if (k.equals("moving")) moving(mc, p, s); else if (k.equals("making")) making(mc, p, s); else houses(mc, p, s);
    }
    static void moving(Minecraft mc, net.minecraft.client.player.LocalPlayer p, int s) {
        BlockPos b = phase == 0 ? o : phase == 1 ? o.offset(0, 0, 60) : o.offset(0, 0, 160), to = phase == 0 ? o.offset(90, 0, 0) : phase == 1 ? o.offset(45, 0, 60) : o.offset(60, 0, 160);
        switch (phase) {
            case 0, 1, 2 -> { // everything with teleports, everything on foot, and only the valuables
                if (s == 5) { Home.noOp = phase == 1; run(() -> base(b)); to(b); }
                if (s == 100) { old(p, b); if (phase == 0) check(Move.missing(p) != null, "won't move to where it is: " + Move.missing(p)); all = count(b, true); to(to); } if (s == 120 && phase == 2) { check(String.valueOf(Move.start(p, true)).startsWith("Put down a chest"), "asks for a chest when there is none"); run(() -> { l().setBlock(to.offset(2, 0, 2), Blocks.CHEST.defaultBlockState(), 3); l().setBlock(to.offset(2, 0, -2), Blocks.CHEST.defaultBlockState(), 3); l().setBlock(to.offset(-2, 0, -2), Blocks.CHEST.defaultBlockState(), 3); }); }
                if (s == 110 && phase == 0) { MenuScreen.show("move"); mc.setScreen(new MenuScreen(null)); } if (s == 125 && phase == 0) { ShiftTest.shot("hm_move"); mc.setScreen(null); }
                if (s == 140) { String no = Move.start(p, phase == 2); check(no == null && Move.on(), "starts: " + no); }
                if (s > 200 && !Shift.on || s > 9000) {
                    Map<Item, Integer> here = count(to, true), there = count(b, false); ShiftTest.log("here " + here + " there " + there + " " + RunLog.recent.peekFirst());
                    if (phase < 2) { Map<Item, Integer> want = all; check(want.entrySet().stream().allMatch(x -> here.getOrDefault(x.getKey(), 0) + (x.getKey() == Items.CHEST ? 9 : 0) >= x.getValue()) && there.isEmpty(), "everything came along, nothing lost, after " + s / 20 + " s");
                        check(blocks(b, Blocks.CHEST) + blocks(b, Blocks.BARREL) + blocks(b, Blocks.FURNACE) + blocks(b, Blocks.CRAFTING_TABLE) == 0 && blocks(to, Blocks.CHEST) == 3 && blocks(to, Blocks.BARREL) == 1 && blocks(to, Blocks.FURNACE) == 1 && blocks(to, Blocks.CRAFTING_TABLE) == 1, "the chests, furnace and table stand at the new place: " + blocks(to, Blocks.CHEST) + " " + blocks(to, Blocks.BARREL) + " " + blocks(to, Blocks.FURNACE) + " " + blocks(to, Blocks.CRAFTING_TABLE));
                        check(p.getInventory().countItem(Items.DIAMOND_PICKAXE) == 1 && p.getInventory().countItem(Items.IRON_AXE) == 1, "kept its own tools"); }
                    else check(here.getOrDefault(Items.DIAMOND, 0) == (int) all.get(Items.DIAMOND) && here.getOrDefault(Items.IRON_INGOT, 0) == (int) all.get(Items.IRON_INGOT) && here.getOrDefault(Items.COBBLESTONE, 0) == 0 && there.getOrDefault(Items.COBBLESTONE, 0) == (int) all.get(Items.COBBLESTONE), "only the good things, the rest stays: " + there.keySet());
                    check(!Move.unfinished() && Home.spot().near(p, 20) && Report.crashes == 0, "done, and this is home now"); ShiftTest.shot("hm_moved" + phase); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 3 -> { // home was set at the new place already, and nobody knows the old chests any more
                BlockPos x = o.offset(0, 0, 260), y = o.offset(70, 0, 260);
                if (s == 5) { Home.noOp = false; run(() -> base(x)); to(x); } if (s == 100) { old(p, x); all = count(x, true); to(y); } if (s == 140) { Home.here(p); check(Move.from(p).pos().equals(x) && Move.known(p) == 3, "remembers the home before this one: " + Move.from(p).nice()); Fighter.put(Fighter.BEFORE, List.of()); String r = Talk.hear(p, "move base from " + x.getX() + " " + x.getY() + " " + x.getZ()); check(Move.on(), "from a spot that was typed in: " + r); }
                if (s > 200 && !Shift.on || s > 6000) { Map<Item, Integer> here = count(y, true); check(all.entrySet().stream().allMatch(q -> here.getOrDefault(q.getKey(), 0) >= q.getValue()) && blocks(y, Blocks.CHEST) == 3, "found those chests and moved all of it, " + blocks(y, Blocks.CHEST) + " chests: " + RunLog.recent.peekFirst()); next(); } }
            default -> { Home.noOp = false; Base.shown = System.currentTimeMillis(); boolean a = Base.showing(); Base.hide(); check(a && !Base.showing(), "lines on and off"); ShiftTest.done(); phase = 99; }
        }
    }
    static void houses(Minecraft mc, net.minecraft.client.player.LocalPlayer p, int s) {
        switch (phase) {
            case 0 -> {
                if (s == 70) { int bad = 0; StringBuilder x = new StringBuilder(); Set<String> odd = new TreeSet<>(); for (Houses.House h : Houses.all()) { Build.Print b = Houses.print(h); if (b == null || !Build.unknown.isEmpty() || Build.needs(b).isEmpty() || mc.getResourceManager().getResource(h.picture()).isEmpty()) { bad++; x.append(h.id()).append(' ').append(Build.problem).append(Build.unknown).append("; "); } else for (Item i : Build.needs(b).keySet()) if (!Craft.canGet(i) && !Craft.makes(i)) odd.add(i.toString()); } check(Houses.all().size() == 98 && bad == 0, "all 98 buildings can be read and have a picture: " + x); ShiftTest.log("can't get by itself: " + odd); }
                if (s == 80) { MenuScreen.show("build"); mc.setScreen(new MenuScreen(null)); } if (s == 100) { ShiftTest.shot("hm_house"); mc.setScreen(null); next(); } }
            case 1 -> { // put a few down in one go, to look at them
                String[] w = {"Basic house", "Cabin", "Hobbit hole", "Modern house 2", "Spruce house", "Ranch"}; int i = s / 60; if (i >= w.length) { next(); return; }
                if (s % 60 == 0) { Build.Print b = Houses.print(Houses.find(w[i])); BlockPos at = o.offset(100 * (i + 1), -b.sink, 60); run(() -> { l().players().get(0).teleportTo(l(), at.getX() + b.w / 2.0, at.getY() + b.sink + b.h * 0.75 + 4, at.getZ() + b.l + Math.max(b.w, b.h) * 0.9 + 3, 180, 32); l().players().get(0).getAbilities().mayfly = l().players().get(0).getAbilities().flying = true; l().players().get(0).onUpdateAbilities(); });  n = 0; }
                if (s % 60 == 20) { Build.Print b = Houses.print(Houses.find(w[i])); BlockPos at = o.offset(100 * (i + 1), -b.sink, 60); run(() -> { for (int y = 0; y < b.h; y++) for (int z = 0; z < b.l; z++) for (int x = 0; x < b.w; x++) { BlockState q = b.get(x, y, z); if (!q.is(Blocks.STRUCTURE_VOID)) l().setBlock(at.offset(x, y, z), q, 18); } }); }
                if (s % 60 == 55) ShiftTest.shot("hm_h" + i); }
            case 2 -> { // the tiny hut, built by itself from what's in the chests
                if (s == 5) { hut = Houses.print(Houses.find("Tiny hut")); run(() -> { l().players().get(0).getAbilities().flying = l().players().get(0).getAbilities().mayfly = false; l().players().get(0).onUpdateAbilities(); for (int z : new int[]{0, 2}) l().setBlock(o.offset(3, 0, z), Blocks.CHEST.defaultBlockState(), 3); int q = 0; for (var e : Build.needs(hut).entrySet()) { box(o.offset(3, 0, 0)).setItem(q++, new ItemStack(e.getKey(), Math.min(64, e.getValue()))); } box(o.offset(3, 0, 2)).setItem(0, new ItemStack(Items.DIRT, 64)); var v = l().players().get(0).getInventory(); v.clearContent(); v.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); v.setItem(1, new ItemStack(Items.DIAMOND_SHOVEL)); v.setItem(2, new ItemStack(Items.BREAD, 30)); }); to(o); }
                if (s == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o.offset(2, 0, 0)).write(), new Home.Chest(o.offset(3, 0, 2), Direction.WEST, o.offset(2, 0, 2)).write())); }
                if (s == 100) { String r = Houses.start(p, Houses.find("Tiny hut")); check(Shift.build && Build.site != null && Build.site.pos().getY() == o.getY() - hut.sink, "starts with its floor in the ground: '" + r + "' " + (Build.site == null ? "" : Build.site.nice())); }
                if (s > 200 && !Shift.on || s > 9000) { int wrong = 0, dug = 0; BlockPos at = Build.site.pos(); for (int y = 0; y < hut.h; y++) for (int z = 0; z < hut.l; z++) for (int x = 0; x < hut.w; x++) { BlockState q = hut.get(x, y, z), is = l().getBlockState(at.offset(x, y, z)); if (q.is(Blocks.STRUCTURE_VOID)) { if (is.isAir()) dug++; } else if (Build.item(q) != null && is.getBlock() != q.getBlock()) { wrong++; ShiftTest.log("wrong " + q + " is " + is); } }
                    BlockPos c = at.offset(2, hut.sink, hut.l + 6); run(() -> l().players().get(0).teleportTo(l(), c.getX() + 3, c.getY() + 3, c.getZ(), 160, 20)); check(wrong <= 2 && dug == 0, "built the hut in " + s / 20 + " s, " + wrong + " wrong, " + dug + " holes: " + RunLog.recent.peekFirst()); if (Shift.on) Shift.stop("test"); next(); } }
            case 3 -> { if (s == 40) { ShiftTest.shot("hm_built"); check(Houses.find("cabin") != null && Houses.find("nonsense") == null, "finds them by name"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
            default -> { }
        }
    }

    static void set(String field, Object v) { try { var f = MenuScreen.class.getDeclaredField(field); f.setAccessible(true); f.set(null, v); } catch (Exception x) { check(false, "field " + x); } }
    static void page(Minecraft mc, String q, boolean ready, boolean choosing, String mod) { MenuScreen.show("craft"); set("search", q); set("ready", ready); set("choosing", choosing); set("onlyMod", mod); mc.setScreen(new MenuScreen(null)); }
    static Item item(String id) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)); }
    /** The Make page by mod, where made things go, one piece of armor only, and food in a backpack that feeds. Needs Sophisticated Backpacks and AllTheOres. */
    static void making(Minecraft mc, net.minecraft.client.player.LocalPlayer p, int s) {
        BlockPos b = o.offset(0, 0, 30);
        switch (phase) {
            case 0 -> {
                if (s == 5) { run(() -> { base(b); var v = l().players().get(0).getInventory(); v.clearContent(); for (Item i : List.of(Items.REDSTONE, Items.STICK, Items.STONE, Items.OAK_PLANKS)) v.add(new ItemStack(i, 64)); for (int c = 0; c < 27; c++) box(b.offset(4, 0, 4)).setItem(c, ItemStack.EMPTY); for (int c = 0; c < 3; c++) { box(b.offset(4, 0, 4)).setItem(c, new ItemStack(Items.IRON_CHESTPLATE)); box(b.offset(4, 0, 4)).setItem(c + 5, new ItemStack(Items.LEATHER_CHESTPLATE)); } }); to(b); }
                if (s == 60) old(p, b); if (s == 100) page(mc, "redstone", false, false, ""); if (s == 120) { ShiftTest.shot("mk_all"); page(mc, "@sophisticated", false, false, ""); } if (s == 140) { ShiftTest.shot("mk_at"); page(mc, "i", false, true, ""); } if (s == 160) { ShiftTest.shot("mk_mods"); page(mc, "redstone", false, false, "minecraft"); } if (s == 180) { ShiftTest.shot("mk_one"); page(mc, "", true, false, ""); }
                if (s == 250) { Fighter.Made was = Fighter.MADE.get(); String r = Talk.hear(p, "how do i make a repeater"); check(r.contains("3 Stone") && !Shift.on, "only answers: " + r); check(Talk.question("how do i make iron farm") && Talk.question("why are you stuck") && !Talk.question("can you make me a chest?") && !Talk.question("mine iron"), "knows a question from an order");
                    List<?> l0 = List.copyOf(Fighter.MINE.get()); r = Brain.act(p, "{\"commands\":[\"mine iron and gold\"],\"answer\":\"You need iron.\"}", "no", true); check(r.equals("You need iron.") && !Shift.on && l0.equals(List.copyOf(Fighter.MINE.get())), "the AI starts nothing on a question: " + r); }
                if (s == 260) { ShiftTest.shot("mk_ready"); var n = Craft.now(p); check(n.contains(Items.REDSTONE_TORCH) && n.contains(Items.REPEATER) && n.contains(Items.CHEST) && !n.contains(Items.BEACON), "can make now: " + n.size() + " things, " + n.contains(Items.REDSTONE_TORCH) + n.contains(Items.REPEATER) + n.contains(Items.CHEST) + n.contains(Items.BEACON)); page(mc, "", false, false, ""); mc.setScreen(null); StringBuilder x = new StringBuilder(); boolean good = true; for (int k : new int[]{1500, 8, 5, 3}) { Craft.TRIES = k; var q = Craft.preview(p, Items.REPEATER, 1); x.append(k).append(" tries: ").append(Craft.lacking(q)).append("; "); good &= q.lack.isEmpty() || k < 4; } Craft.TRIES = 1500; check(good, "a part left over gets tries of its own: " + x); next(); }
            }
            case 1, 2, 3 -> { // into the bag, on the body, into the chests
                Item i = phase == 2 ? Items.IRON_HELMET : Items.REPEATER; if (s == 5) { Fighter.put(Fighter.MADE, phase == 1 ? Fighter.Made.BAG : phase == 2 ? Fighter.Made.WEAR : Fighter.Made.CHEST); n = p.getInventory().countItem(i); all = count(b, false); Craft.order(i, 1); Shift.startCraft(); }
                if (s > 60 && !Shift.on || s > 3000) { int bag = p.getInventory().countItem(i); Map<Item, Integer> now = count(b, false); boolean in = now.getOrDefault(i, 0) > all.getOrDefault(i, 0); ShiftTest.log(phase + ": " + s + " ticks, " + RunLog.recent.peekFirst() + " wearing " + p.getInventory().armor + " bag " + p.getInventory().items);
                    if (phase == 1) check(bag == n + 1 && !in, "stays in the bag"); if (phase == 2) check(p.getInventory().armor.get(3).is(i), "puts it on"); if (phase == 3) check(in, "into the chests");
                    if (phase == 1) { int plates = now.getOrDefault(Items.IRON_CHESTPLATE, 0) + now.getOrDefault(Items.LEATHER_CHESTPLATE, 0); check(plates >= 5 && p.getInventory().countItem(Items.IRON_CHESTPLATE) + p.getInventory().countItem(Items.LEATHER_CHESTPLATE) <= 1, "takes one chestplate at most, " + plates + " of 6 still there"); } if (Shift.on) Shift.stop("test"); next(); }
            }
            case 4, 5 -> { // a bucket of lava from a pool, and water
                Item i = phase == 4 ? Items.LAVA_BUCKET : Items.WATER_BUCKET; BlockPos c = b.offset(phase == 4 ? 28 : -25, -1, 3);
                if (s == 2) run(() -> { for (BlockPos q : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 0, 1))) l().setBlock(q, (i == Items.LAVA_BUCKET ? Blocks.LAVA : Blocks.WATER).defaultBlockState(), 3); });
                if (s == 30) { Fighter.put(Fighter.MADE, Fighter.Made.BAG); Craft.order(i, 1); Shift.startCraft(); } if (s > 90 && !Shift.on || s > 3000) { check(p.getInventory().countItem(i) >= 1 && p.blockPosition().closerThan(b, 14) && p.getHealth() > 15, "scooped " + i + " after " + s + " ticks, back at " + p.blockPosition().toShortString() + ": " + RunLog.recent.peekFirst()); if (Shift.on) Shift.stop("test"); next(); }
            }
            case 6 -> {
                if (s == 5) { check(!Pack.feeds(p), "no backpack, no food"); run(() -> { var t = new net.minecraft.nbt.CompoundTag(); var u = new net.minecraft.nbt.ListTag(); u.add(new ItemStack(item("sophisticatedbackpacks:feeding_upgrade")).save(l().registryAccess())); t.put("upgradeItems", u); ItemStack k = new ItemStack(item("sophisticatedbackpacks:backpack")); @SuppressWarnings("unchecked") var c = (net.minecraft.core.component.DataComponentType<net.minecraft.world.item.component.CustomData>) net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.get(net.minecraft.resources.ResourceLocation.parse("sophisticatedcore:render_info_tag")); check(c != null, "the mod still keeps its upgrades there"); k.set(c, net.minecraft.world.item.component.CustomData.of(t)); l().players().get(0).getInventory().setItem(20, k); }); }
                if (s == 220) { check(Pack.feeds(p), "a backpack with a feeding upgrade is food: " + p.getInventory().getItem(20).getComponentsPatch()); next(); }
            }
            case 7 -> { // nobody there: fights, goes back to its spot, ends with a step
                if (s == 5) { run(() -> { var q = l().players().get(0); q.getServer().setDifficulty(Difficulty.NORMAL, true); q.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD)); l().setDayTime(18000); }); Trip.protect(p); mark2 = p.blockPosition(); n = Fighter.kills; check(Trip.protect, "watches over the player"); }
                if (s == 30) { MenuScreen.show("work"); mc.setScreen(new MenuScreen(null)); } if (s == 45) { ShiftTest.shot("mk_protect"); mc.setScreen(null); }
                if (s == 60 || s == 200) run(() -> { var z = EntityType.ZOMBIE.create(l()); z.moveTo(mark2.getX() + 5, mark2.getY(), mark2.getZ() + 0.5); l().addFreshEntity(z); l().players().get(0).push(-0.9, 0.3, 0); l().players().get(0).hurtMarked = true; });
                if (s == 700) { check(Fighter.kills >= n + 2 && Trip.protect && p.blockPosition().closerThan(mark2, 2.3) && p.getHealth() > 12, "killed " + (Fighter.kills - n) + ", back at its spot, " + p.blockPosition().subtract(mark2)); Fighter.key(org.lwjgl.glfw.GLFW.GLFW_KEY_W, 0, -1, 1); Fighter.key(org.lwjgl.glfw.GLFW.GLFW_KEY_W, 0, -1, 0); check(!Trip.protect && !Trip.guard, "a step ends it"); next(); }
            }
            case 8 -> { // the backpack still gets emptied when the game went down in between
                if (s == 2) { Shift.reset(); Home.here(p); old(p, b); run(() -> { for (int c = 0; c < 27; c++) { box(b.offset(4, 0, 0)).setItem(c, ItemStack.EMPTY); box(b.offset(4, 0, 4)).setItem(c, ItemStack.EMPTY); } var v = l().players().get(0).getInventory(); v.clearContent(); v.setItem(20, new ItemStack(item("sophisticatedbackpacks:backpack"))); v.setItem(21, new ItemStack(Items.ECHO_SHARD, 30)); v.setItem(22, new ItemStack(Items.NETHER_STAR, 3)); }); to(b); }
                if (s == 60) { all = count(b, false); packing = true; Pack.none = false; } if (s >= 60 && s < 200 && packing && !Pack.stash(p, Set.of())) packing = false;
                if (s == 200) { check(p.getInventory().countItem(Items.ECHO_SHARD) == 0 && Pack.held(Items.ECHO_SHARD) == 30, "the finds are in the backpack: " + Pack.held(Items.ECHO_SHARD)); Pack.forget(); check(Pack.holding() && Pack.held(Items.ECHO_SHARD) == 30 && Pack.held(Items.NETHER_STAR) == 3, "knows it after a restart"); Shift.dump(); check(Shift.busy() || Shift.on, "on its way"); }
                if (s > 260 && !Shift.busy() && !Shift.on || s > 2400) { Map<Item, Integer> now = count(b, false); check(now.getOrDefault(Items.ECHO_SHARD, 0) == all.getOrDefault(Items.ECHO_SHARD, 0) + 30 && now.getOrDefault(Items.NETHER_STAR, 0) == 3 && !Pack.holding(), "emptied into the chests after " + s + " ticks: " + now.getOrDefault(Items.ECHO_SHARD, 0) + " of " + (all.getOrDefault(Items.ECHO_SHARD, 0) + 30)); next(); }
            }
            default -> { check(Report.crashes == 0, "no errors"); ShiftTest.done(); phase = 99; }
        }
    }
}
