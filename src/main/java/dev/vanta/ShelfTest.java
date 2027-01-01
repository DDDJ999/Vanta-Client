package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: labels, signs, kept places and sorting the base ("shelf"), and stack upgrades with the real Sophisticated Storage ("stackup"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class ShelfTest {
    static int t = -1, phase, at; static boolean made; static BlockPos o; static Map<Item, Integer> sum = Map.of();
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static BlockPos spot(int n) { return o.offset(5, 0, n * 3 - 6); }
    static Container box(int n) { return (Container) l().getChunkAt(spot(n)).getBlockEntity(spot(n)); }
    static void fill(int n, ItemStack... s) { box(n).clearContent(); for (int i = 0; i < s.length; i++) box(n).setItem(i, s[i]); }
    static void bag(ItemStack... s) { var v = l().players().get(0).getInventory(); v.clearContent(); for (int i = 0; i < s.length; i++) v.setItem(9 + i, s[i]); v.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); }
    static String chest(int n) { return new Home.Chest(spot(n), Direction.WEST, spot(n).west()).write(); }
    static Map<Item, Integer> count() { Map<Item, Integer> m = new HashMap<>(); for (int n = 0; n < 6; n++) for (int i = 0; i < box(n).getContainerSize(); i++) add(m, box(n).getItem(i)); var v = l().players().get(0).getInventory(); for (int i = 0; i < 36; i++) add(m, v.getItem(i)); return m; }
    static void add(Map<Item, Integer> m, ItemStack s) { if (!s.isEmpty()) m.merge(s.getItem(), s.getCount(), Integer::sum); }
    static ItemStack is(Item i, int n) { return new ItemStack(i, n); }
    static void next() { phase++; at = 0; }
    static boolean only(int n, Item... ok) { for (int i = 0; i < box(n).getContainerSize(); i++) if (!box(n).getItem(i).isEmpty() && !List.of(ok).contains(box(n).getItem(i).getItem())) return false; return true; }
    static String in(int n) { Map<Item, Integer> m = new TreeMap<>(Comparator.comparing(Object::toString)); for (int i = 0; i < box(n).getContainerSize(); i++) add(m, box(n).getItem(i)); return n + "=" + m; }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        boolean up = ShiftTest.KIND.equals("stackup"); if (!up && !ShiftTest.KIND.equals("shelf")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6); mc.options.pauseOnLostFocus = false; String w = "sh" + System.currentTimeMillis();
            mc.createWorldOpenFlows().createFreshLevel(w, new LevelSettings(w, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' free " + Gear.free(p) + " " + Storage.debug(p));
        try { if (up) upgrades(mc, p); else shelf(mc, p); } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); }
    }

    static void shelf(Minecraft mc, net.minecraft.client.player.LocalPlayer p) throws Exception {
        switch (phase) {
            case 0 -> { // the words
                if (at != 60) return;
                Object[][] w = {{"only redstone", Items.REDSTONE, true}, {"only redstone", Items.REPEATER, true}, {"ONLY REDSTONE", Items.HOPPER, true}, {"only redstone", Items.DIAMOND, false}, {"Redstone", Items.STICKY_PISTON, true}, {"diamonds and gold", Items.DIAMOND, true}, {"diamonds and gold", Items.RAW_GOLD, true}, {"diamonds and gold", Items.GOLD_INGOT, true}, {"diamonds and gold", Items.IRON_INGOT, false}, {"diamonds", Items.DIAMOND_PICKAXE, false},
                    {"no cobble", Items.COBBLESTONE, false}, {"no cobble", Items.DIAMOND, true}, {"everything but cobble, dirt", Items.DIRT, false}, {"everything but cobble, dirt", Items.STONE, true}, {"iron ingots", Items.IRON_INGOT, true}, {"iron ingots", Items.GOLD_INGOT, false}, {"Food", Items.CAKE, true}, {"Food", Items.BREAD, true}, {"Food", Items.ROTTEN_FLESH, false}, {"mob drops", Items.STRING, true}, {"Ores and metals", Items.RAW_IRON, true}, {"Ores and metals", Items.STRING, false},
                    {"Wood", Items.SPRUCE_LOG, true}, {"Tools and armor", Items.IRON_HELMET, true}, {"Farming", Items.WHEAT_SEEDS, true}, {"Building blocks", Items.STONE_BRICKS, true}, {"Leave alone", Items.STONE, false}, {"Everything", Items.STONE, true}, {"dont touch!", Items.STONE, false}};
                for (Object[] x : w) { boolean m = Shelf.matches((String) x[0], new ItemStack((Item) x[1])); if (m != (Boolean) x[2]) check(false, "'" + x[0] + "' and " + x[1] + ": " + m); }
                check(ShiftTest.fails == 0, "understands " + w.length + " labels"); next();
            }
            case 1 -> { // 0 everything, 1 a sign for redstone, 2 food from the menu, 3 leave alone, 4 a barrel nobody listed, 5 a sign on top
                if (at == 5) { o = p.blockPosition(); run(() -> { l().setDayTime(1000); for (int n = 0; n < 6; n++) l().setBlockAndUpdate(spot(n), n == 4 ? Blocks.BARREL.defaultBlockState() : Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST));
                    l().setBlockAndUpdate(spot(1).west(), Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.WEST)); sign(spot(1).west(), "Only", "redstone"); l().setBlockAndUpdate(spot(5).above(), Blocks.OAK_SIGN.defaultBlockState()); sign(spot(5).above(), "diamonds", "& gold"); }); }
                if (at == 30) { Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.SMITH, false); Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.JUNK, false); Fighter.put(Fighter.SELF, false); Fighter.put(Fighter.GEAR, false); Home.here(p); Fighter.put(Fighter.CHESTS, List.of(chest(0), chest(1), chest(2), chest(3))); Shelf.wipe(); Shelf.label(spot(2), "Food"); Shelf.label(spot(3), "Leave alone"); }
                if (at == 70) { check("Only redstone".equals(Shelf.sign(spot(1))) && Shelf.sign(spot(5)) != null && Shelf.sign(spot(5)).startsWith("diamonds"), "read the signs: " + Shelf.sign(spot(1)) + " | " + Shelf.sign(spot(5))); check(Home.chests().size() == 3 && Home.all().size() == 4, "leaves one of " + Home.all().size() + " alone");
                    java.nio.file.Path f = Team.DIR.resolveSibling("chests").resolve(Integer.toHexString(Home.where().hashCode()) + "-Zzz.txt"); java.nio.file.Files.createDirectories(f.getParent()); java.nio.file.Files.write(f, List.of(new Home.Spot("minecraft:overworld", o.offset(1, 0, 0)).write(), chest(5), chest(0))); }
                if (at == 260) check(Home.chests().size() == 4, "knows the other account's chest too: " + Home.chests().size());
                if (at == 270) run(() -> bag(is(Items.REDSTONE, 64), is(Items.REPEATER, 20), is(Items.CAKE, 1), is(Items.APPLE, 64), is(Items.APPLE, 64), is(Items.STRING, 40), is(Items.STONE_BRICKS, 64), is(Items.DIAMOND, 30), is(Items.GOLD_INGOT, 30), is(Items.PISTON, 9)));
                if (at == 300) Shift.startLoot();
                if (at > 360 && !Shift.on || at > 3000) { String all = in(0) + " " + in(1) + " " + in(2) + " " + in(5); check(only(1, Items.REDSTONE, Items.REPEATER, Items.PISTON) && box(1).countItem(Items.REDSTONE) == 64 && box(1).countItem(Items.PISTON) == 9, "redstone chest: " + in(1)); check(only(2, Items.CAKE, Items.APPLE) && box(2).countItem(Items.APPLE) >= 60, "food chest: " + in(2)); check(only(5, Items.DIAMOND, Items.GOLD_INGOT) && box(5).countItem(Items.DIAMOND) == 30, "diamonds and gold: " + in(5)); check(only(0, Items.STRING, Items.STONE_BRICKS) && box(0).countItem(Items.STRING) == 40, "the rest: " + in(0)); check(box(3).isEmpty(), "never touched the one to leave alone"); ShiftTest.log(all); next(); }
            }
            case 2 -> { // single diamonds that keep places
                if (at == 5) { Fighter.put(Fighter.KIT, true); Fighter.put(Fighter.KIT_LIST, List.of("minecraft:diamond=16")); Fighter.put(Fighter.SMITH_KEEP, 0); Fighter.put(Fighter.GEAR, true); Fighter.put(Fighter.SMITH, true); run(() -> { ItemStack[] d = new ItemStack[12]; Arrays.fill(d, 0, 11, ItemStack.EMPTY); for (int i = 0; i < 11; i++) d[i] = is(Items.DIAMOND, 1); d[11] = is(Items.DIAMOND, 8); fill(5, d); fill(0, is(Items.STICK, 10)); bag(is(Items.STRING, 5)); }); Craft.forget(); }
                if (at == 40) Shift.startLoot();
                if (at > 100 && !Shift.on || at > 3000) { int slots = 0; for (int i = 0; i < 27; i++) if (box(5).getItem(i).is(Items.DIAMOND)) slots++; check(slots == 12, "all 12 places still hold a diamond, " + slots + ": " + in(5)); check(p.getInventory().countItem(Items.DIAMOND) == 7, "took the 7 spare ones for the kit, has " + p.getInventory().countItem(Items.DIAMOND)); check(Craft.stock(Items.DIAMOND) == 0, "kept places aren't stock: " + Craft.stock(Items.DIAMOND)); next(); }
            }
            case 3 -> { // a mess
                if (at == 5) { Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.GEAR, false); Fighter.put(Fighter.SMITH, false); run(() -> {
                    fill(0, is(Items.REDSTONE, 64), is(Items.BREAD, 30), is(Items.STRING, 10), is(Items.STONE, 64), is(Items.STONE, 64), is(Items.IRON_SWORD, 1)); fill(1, is(Items.STONE, 20), is(Items.APPLE, 12), is(Items.COMPARATOR, 5), is(Items.STRING, 9)); fill(2, is(Items.DIAMOND, 5), is(Items.BREAD, 3), is(Items.OAK_LOG, 40)); fill(3, is(Items.REDSTONE, 7)); fill(4, is(Items.STRING, 30), is(Items.STONE, 5), is(Items.REDSTONE, 11), is(Items.SADDLE, 1)); ItemStack[] d = new ItemStack[8]; for (int i = 0; i < 8; i++) d[i] = is(Items.DIAMOND, 1); d[7] = is(Items.COOKED_BEEF, 6); fill(5, d); bag(is(Items.LEATHER, 3)); }); }
                if (at == 40) { sum = count(); ShiftTest.log("before: " + sum); Shift.startSort(); check(Shift.on && Shift.pots == 3, "started sorting"); }
                if (at > 100 && !Shift.on || at > 6000) { StringBuilder s = new StringBuilder(); for (int n = 0; n < 6; n++) s.append(in(n)).append("  "); ShiftTest.log("after " + at + ": " + s + " '" + Sorter.result + "'"); check(count().equals(sum), "nothing lost: " + count());
                    check(only(1, Items.REDSTONE, Items.COMPARATOR) && box(1).countItem(Items.REDSTONE) == 75, "all redstone together"); check(only(2, Items.BREAD, Items.APPLE, Items.COOKED_BEEF) && box(2).countItem(Items.BREAD) == 33, "all food together"); check(only(5, Items.DIAMOND) && box(5).countItem(Items.DIAMOND) == 12, "diamonds where the sign says"); check(box(3).countItem(Items.REDSTONE) == 7, "left one alone"); check(box(0).countItem(Items.STONE) == 153 || box(4).countItem(Items.STONE) == 153, "split stone brought together"); check(Math.max(box(0).countItem(Items.STRING), box(4).countItem(Items.STRING)) == 49, "and the string"); check(p.getInventory().countItem(Items.LEATHER) == 3, "its own things stayed in the bag"); ShiftTest.shot("s_sorted"); next(); }
            }
            case 4 -> { // the right chest is full, and stopping halfway
                if (at == 5) run(() -> { ItemStack[] f = new ItemStack[27]; Arrays.setAll(f, i -> is(Items.BREAD, 64)); fill(2, f); ItemStack[] s = new ItemStack[20]; Arrays.setAll(s, i -> i % 2 == 0 ? is(Items.APPLE, 64) : is(Items.REPEATER, 64)); fill(0, s); fill(1); });
                if (at == 40) { sum = count(); Shift.startSort(); }
                if (at > 100 && !Shift.on || at > 6000) { check(count().equals(sum), "full chest: nothing lost, '" + Sorter.result + "' after " + at); check(box(1).countItem(Items.REPEATER) == 640, "the repeaters still got home"); check(box(0).countItem(Items.APPLE) + box(4).countItem(Items.APPLE) == 640, "apples stayed with the everything chests"); check(Sorter.result.contains("no room for 640 Apple") && RunLog.recent.stream().anyMatch(x -> x.text().contains("no room for")), "names the full chest: " + Sorter.result); check(Sorter.trips <= 2, "doesn't carry the apples back and forth: " + Sorter.trips + " trips"); next(); }
            }
            case 5 -> { // two chests that hold each other's things, both without a free place
                if (at == 5) run(() -> { ItemStack[] f = new ItemStack[27], q = new ItemStack[27]; Arrays.setAll(f, i -> is(Items.BREAD, 64)); Arrays.setAll(q, i -> is(Items.REPEATER, 64)); fill(1, f); fill(2, q); fill(0); });
                if (at == 40) { sum = count(); Shift.startSort(); }
                if (at > 100 && !Shift.on || at > 6000) { check(count().equals(sum), "swapped chests: nothing lost"); check(box(1).countItem(Items.REPEATER) == 1728 && box(2).countItem(Items.BREAD) == 1728, "both got theirs, " + box(1).countItem(Items.REPEATER) + " and " + box(2).countItem(Items.BREAD) + " in " + Sorter.trips + " trips, " + at + " ticks: " + Sorter.result); next(); }
            }
            case 6 -> {
                if (at == 5) run(() -> { ItemStack[] s = new ItemStack[20]; Arrays.setAll(s, i -> is(Items.REPEATER, 64)); fill(0, s); fill(1); });
                if (at == 40) { sum = count(); Shift.startSort(); }
                if (at > 60 && Gear.free(p) < 30 && at < 4000) { Shift.stop("test"); at = 4000; } if (at == 4100 || at == 3999) { check(count().equals(sum), "stopped halfway: nothing lost"); check(p.containerMenu.getCarried().isEmpty() && !Shift.on, "hands are free"); mc.setScreen(new MenuScreen(null)); MenuScreen.show("work"); check(Report.crashes == 0, "no bugs"); at = 4100; }
                if (at == 4140) { ShiftTest.shot("s_menu"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        }
    }
    static void sign(BlockPos b, String... s) { if (l().getBlockEntity(b) instanceof SignBlockEntity x) { SignText y = new SignText(); for (int i = 0; i < s.length; i++) y = y.setMessage(i + 1, Component.literal(s[i])); x.setText(y, true); x.setChanged(); l().sendBlockUpdated(b, x.getBlockState(), x.getBlockState(), 3); } }

    // ---------------------------------------------------------------- stack upgrades

    static Item sop(String n) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("sophisticatedstorage", n)); }
    static String fitted(int n) throws Exception { Object w = l().getChunkAt(spot(n)).getBlockEntity(spot(n)).getClass().getMethod("getStorageWrapper").invoke(l().getChunkAt(spot(n)).getBlockEntity(spot(n))); var h = (net.neoforged.neoforge.items.IItemHandler) w.getClass().getMethod("getUpgradeHandler").invoke(w); StringJoiner j = new StringJoiner(","); for (int i = 0; i < h.getSlots(); i++) j.add(h.getStackInSlot(i).getItem().toString()); return j.toString(); }
    static void crowd(int n) { crowd(n, 64, "chest"); }
    static void crowd(int n, int many, String id) { PackTest.put(l(), spot(n), "sophisticatedstorage:" + id); java.util.Optional.ofNullable(PackTest.items(l(), spot(n), null)).ifPresent(h -> { int i = 0; for (Item x : BuiltInRegistries.ITEM) { if (i >= h.getSlots() - 2) break; if (x != Items.AIR && BuiltInRegistries.ITEM.getKey(x).getNamespace().equals("minecraft") && new ItemStack(x).getMaxStackSize() == 64 && !Shelf.matches("Wood", new ItemStack(x))) h.insertItem(i++, new ItemStack(x, many), false); } }); }
    static int s0, trips;
    static void junk(int n) { PackTest.put(l(), spot(n), "sophisticatedstorage:iron_chest"); java.util.Optional.ofNullable(PackTest.items(l(), spot(n), null)).ifPresent(h -> { Item[] k = {Items.IRON_SWORD, Items.BOW, Items.DIAMOND_BOOTS, Items.IRON_HELMET, Items.ENCHANTED_BOOK}; for (int i = 0; i < h.getSlots() - 1; i++) { ItemStack s = i % 6 == 5 ? is(Items.STICK, 9) : new ItemStack(k[i % 5]); if (i % 6 != 5) s.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("n" + i)); h.insertItem(i, s, false); } }); }
    static int left() { int n = Minecraft.getInstance().player.getInventory().countItem(sop("stack_upgrade_tier_2")) + box(0).countItem(sop("stack_upgrade_tier_2")); for (int c : new int[]{2, 4}) { var h = PackTest.items(l(), spot(c), null); for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(sop("stack_upgrade_tier_2"))) n += h.getStackInSlot(i).getCount(); } return n; }
    static void fit(int n, String u) { try { var e = l().getChunkAt(spot(n)).getBlockEntity(spot(n)); Object w = e.getClass().getMethod("getStorageWrapper").invoke(e); ((net.neoforged.neoforge.items.IItemHandlerModifiable) w.getClass().getMethod("getUpgradeHandler").invoke(w)).setStackInSlot(0, is(sop(u), 1)); } catch (ReflectiveOperationException x) { throw new RuntimeException(x); } }
    static void upgrades(Minecraft mc, net.minecraft.client.player.LocalPlayer p) throws Exception {
        switch (phase) {
            case 0 -> {
                if (at == 60) { o = p.blockPosition(); run(() -> { l().setDayTime(1000); crowd(1); crowd(3); l().setBlockAndUpdate(spot(0), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST)); l().setBlockAndUpdate(o.offset(0, 0, 5), Blocks.CRAFTING_TABLE.defaultBlockState()); fill(0, is(sop("stack_upgrade_tier_2"), 1)); bag(is(Items.STRING, 9)); }); }
                if (at == 100) { Shelf.wipe(); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.SMITH, false); Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.JUNK, false); Home.here(p); Fighter.put(Fighter.CHESTS, List.of(chest(0), chest(1))); check(Craft.ready() && Craft.makes(sop("stack_upgrade_tier_1")), "knows the recipe"); Shift.startLoot(); }
                if (at > 160 && !Shift.on || at > 4000) { String f = fitted(1); check(f.contains("stack_upgrade_tier_2"), "put the upgrade from the chest into the full one: " + f + " after " + at); check(p.getInventory().countItem(sop("stack_upgrade_tier_2")) == 0 && box(0).countItem(sop("stack_upgrade_tier_2")) == 0, "and it's nowhere else"); next(); }
            }
            case 1 -> { // made from what's there
                if (at == 5) { Fighter.put(Fighter.CHESTS, List.of(chest(0), chest(3))); run(() -> { fill(0, is(sop("upgrade_base"), 1), is(Items.OAK_LOG, 8)); bag(is(Items.STRING, 9)); }); }
                if (at == 40) Shift.startLoot();
                if (at > 100 && !Shift.on || at > 5000) { String f = fitted(3); check(f.contains("stack_upgrade_tier_1"), "made one and put it in: " + f + " after " + at + ", " + Craft.result); check(!Shift.craft && Report.crashes == 0, "no bugs"); next(); }
            }
            case 2 -> { // nothing to make it from: no error, no trip
                if (at == 5) { Stacks.newWorld(); run(() -> { crowd(5); fill(0); bag(is(Items.STRING, 9)); }); Fighter.put(Fighter.CHESTS, List.of(chest(0), chest(5))); }
                if (at == 40) Shift.startLoot();
                if (at > 100 && !Shift.on || at > 3000) { check(!fitted(5).contains("stack_upgrade") && Craft.orders.isEmpty() && at < 3000, "without materials it leaves it at that, after " + at); next(); }
            }
            case 3 -> { // a filter in one chest, one of everything in the other, and plenty of upgrades lying around
                if (at == 5) { Stacks.newWorld(); s0 = Stacks.fitted; run(() -> { crowd(2, 64, "iron_chest"); junk(4); fit(2, "advanced_filter_upgrade"); fill(0, is(sop("stack_upgrade_tier_2"), 6)); bag(is(Items.STRING, 9)); }); Fighter.put(Fighter.CHESTS, List.of(chest(0), chest(2), chest(4))); }
                if (at == 40 || at > 100 && !Shift.on && trips < 3) { trips++; at = 41; run(() -> bag(is(Items.STRING, 9))); Shift.startLoot(); }
                if (at > 100 && !Shift.on && trips == 3 || at > 4000) { String a = fitted(2), b = fitted(4); int in = a.split("stack_upgrade_tier_2", -1).length - 1, left = left(); check(in >= 1 && in == Stacks.fitted - s0 && left == 6 - in, "three times home: " + in + " in the chest, " + (Stacks.fitted - s0) + " reported, " + left + " left. " + a); check(!b.contains("stack_upgrade"), "and none for the chest with swords and books: " + b); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        }
    }
}
