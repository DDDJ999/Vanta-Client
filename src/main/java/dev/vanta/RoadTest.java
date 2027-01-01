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

/** Developer test: packs the kit, repairs itself on the road, and picks up wood underground. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class RoadTest {
    static int t = -1, phase, mark; static boolean made; static BlockPos o; static int mined;
    static Container box(ServerLevel l, int z) { return (Container) l.getChunkAt(o.offset(5, 0, z)).getBlockEntity(o.offset(5, 0, z)); }
    static int n(net.minecraft.world.entity.player.Player p, Item i) { return p.getInventory().countItem(i); }
    static int tables(ServerLevel l) { int n = 0; for (BlockPos b : BlockPos.betweenClosed(o.offset(50, -3, -20), o.offset(320, 6, 40))) if (l.isLoaded(b) && l.getBlockState(b).is(Blocks.CRAFTING_TABLE)) n++; return n; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("road")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("r" + System.currentTimeMillis(), new LevelSettings("r", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t % 100 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' mined " + Dig.mined + " wood " + Kit.wood(p));
        switch (phase) {
            case 0 -> { if (t == 40) { Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); for (var v : List.of(Fighter.GEAR, Fighter.SMITH, Fighter.KIT, Fighter.ROAD)) Fighter.put(v, true); Fighter.put(Fighter.SMITH_KEEP, 16); Fighter.put(Fighter.KIT_LIST, List.of("minecraft:diamond=16", "minecraft:iron_ingot=16", "minecraft:stick=16", "#minecraft:logs=8", "minecraft:crafting_table=1")); Fighter.put(Fighter.RADIUS, 0);
                srv.execute(() -> { o = l.players().get(0).blockPosition(); for (int z : new int[]{0, 3, 6}) l.setBlockAndUpdate(o.offset(5, 0, z), Blocks.BARREL.defaultBlockState()); l.setBlockAndUpdate(o.offset(5, 0, -3), Blocks.CRAFTING_TABLE.defaultBlockState()); for (int i = 0; i < 60; i++) l.setBlockAndUpdate(o.offset(70 + i * 4, -1, i % 3 * 3), Blocks.IRON_ORE.defaultBlockState()); }); }
                if (t == 100) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(5, 0, 0), Direction.WEST, o.offset(3, 0, 0)).write(), new Home.Chest(o.offset(5, 0, 3), Direction.WEST, o.offset(3, 0, 3)).write())); Fighter.put(Fighter.KIT_BOX, new Home.Chest(o.offset(5, 0, 6), Direction.WEST, o.offset(3, 0, 6)).write()); MenuScreen.show("kit"); mc.setScreen(new MenuScreen(null));
                    srv.execute(() -> { var q = l.players().get(0); q.getInventory().clearContent(); FightTest.outfit(q); box(l, 0).setItem(3, new ItemStack(Items.DIAMOND, 40)); box(l, 3).setItem(5, new ItemStack(Items.IRON_INGOT, 64)); box(l, 0).setItem(9, new ItemStack(Items.BIRCH_LOG, 64)); box(l, 6).setItem(2, new ItemStack(Items.STICK, 64)); box(l, 6).setItem(4, new ItemStack(Items.DIAMOND, 5)); box(l, 6).setItem(5, new ItemStack(Items.CRAFTING_TABLE, 3)); q.teleportTo(o.getX() + 70.5, o.getY(), o.getZ() + .5); }); }
                if (t == 130) ShiftTest.shot("k_kit"); if (t == 135) { MenuScreen.search("x"); MenuScreen.show("kit"); mc.setScreen(new MenuScreen(null)); }
                if (t == 160) { mc.setScreen(null); Shift.start(); phase = 1; mark = t; } }
            case 1 -> { if (s == 40 && Shift.state == Shift.State.WORK) Shift.comeHome();
                if (s > 60 && Shift.state == Shift.State.WORK && Shift.trips > 0 || s == 2400) {
                    FightTest.check((n(p, Items.DIAMOND) == 5 || n(p, Items.DIAMOND) == 2 && n(p, Items.DIAMOND_PICKAXE) == 1) && n(p, Items.IRON_INGOT) == 16 && n(p, Items.STICK) == 16 && n(p, Items.BIRCH_LOG) == 8 && n(p, Items.CRAFTING_TABLE) == 1, "packed: diamonds " + n(p, Items.DIAMOND) + " iron " + n(p, Items.IRON_INGOT) + " sticks " + n(p, Items.STICK) + " logs " + n(p, Items.BIRCH_LOG) + " table " + n(p, Items.CRAFTING_TABLE));
                    FightTest.check(box(l, 0).countItem(Items.DIAMOND) + box(l, 6).countItem(Items.DIAMOND) >= 5 && box(l, 6).countItem(Items.STICK) >= 32 && !box(l, 6).hasAnyOf(Set.of(Items.IRON_ORE, Items.RAW_IRON)), "kit chest first, sticks left " + box(l, 6).countItem(Items.STICK)); phase = 2; mark = t; } }
            case 2 -> { // everything breaks
                if (s == 40) srv.execute(() -> { var q = l.players().get(0); for (int i = 0; i < 36; i++) { var x = q.getInventory().getItem(i); if (x.is(net.minecraft.tags.ItemTags.PICKAXES) || x.is(net.minecraft.tags.ItemTags.SWORDS)) q.getInventory().setItem(i, ItemStack.EMPTY); } q.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY); q.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY); });
                if (s == 41) mined = Dig.mined; if (s > 60 && mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen && s % 10 == 0) ShiftTest.shot("k_road");
                if (s == 90) FightTest.check(Road.busy() || !Smith.made.isEmpty(), "started making gear right there: " + Shift.describe()); if (s > 100 && Dig.mined > mined + 8 || s == 1800) { ShiftTest.log("after " + s + " made " + Smith.made + " wears " + SmithTest.wears(p) + " " + p.getInventory().items.stream().filter(x -> !x.isEmpty()).toList());
                    FightTest.check(p.getInventory().items.stream().anyMatch(x -> x.is(net.minecraft.tags.ItemTags.PICKAXES)) && p.getInventory().items.stream().anyMatch(x -> x.is(net.minecraft.tags.ItemTags.SWORDS)) && !p.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "made what broke on the road");
                    FightTest.check(n(p, Items.CRAFTING_TABLE) == 1 && tables(l) == 0, "took the table along, left behind " + tables(l)); FightTest.check(Dig.mined > mined + 8 && Shift.trips == 1, "without going home, trips " + Shift.trips + ", and went on mining"); phase = 3; mark = t; } }
            case 3 -> { // a cellar with wood, no wood in the bag
                if (s == 5) { Shift.stop("test"); srv.execute(() -> { var q = l.players().get(0); BlockPos c = o.offset(300, 0, 0); for (BlockPos b : BlockPos.betweenClosed(c.offset(-14, 5, -14), c.offset(14, 5, 14))) l.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()); for (int i = 0; i < 12; i++) l.setBlockAndUpdate(c.offset(5 + i % 2, i % 3, i / 2), Blocks.OAK_LOG.defaultBlockState()); for (int i = 0; i < 10; i++) l.setBlockAndUpdate(c.offset(-12 + i * 2, -1, -8), Blocks.IRON_ORE.defaultBlockState());
                    for (int i = 0; i < 36; i++) if (Kit.wood(p) > 0 && (q.getInventory().getItem(i).is(net.minecraft.tags.ItemTags.LOGS) || q.getInventory().getItem(i).is(net.minecraft.tags.ItemTags.PLANKS))) q.getInventory().setItem(i, ItemStack.EMPTY); q.teleportTo(c.getX() + .5, c.getY(), c.getZ() + .5); }); }
                if (s == 60) Shift.start();
                if (s > 80 && Kit.wood(p) >= 32 || s == 1500) { FightTest.check(Kit.wood(p) >= 32, "picked up wood underground: " + Kit.wood(p) / 4 + " logs after " + s); mined = Dig.mined; phase = 4; mark = t; } }
            case 4 -> { if (s == 300) { FightTest.check(!Road.busy() && Shift.on, "back to work after that: " + Shift.describe()); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); } }
            default -> { }
        }
    }
}
