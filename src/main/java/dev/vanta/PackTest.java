package dev.vanta;

import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test with the real mods from the pack. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class PackTest {
    static int t = -1, phase, mark, tab; static boolean made; static BlockPos o;
    static void check(boolean b, String s) { if (!b) ShiftTest.fails++; ShiftTest.log((b ? "PASS " : "FAIL ") + s); }
    static Item item(String s) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(s)); }
    static void put(Level l, BlockPos b, String id) { var s = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState(); for (var p : s.getProperties()) if (p instanceof DirectionProperty d && d.getPossibleValues().contains(Direction.WEST)) s = s.setValue(d, Direction.WEST); l.setBlockAndUpdate(b, s); if (s.isAir()) check(false, "no block " + id); }
    static int count(Level l, BlockPos b, Item i) { var e = l.getChunkAt(b).getBlockEntity(b); if (e == null) return -1; for (Direction d : new Direction[]{null, Direction.UP, Direction.WEST}) { var h = items(l, b, d); if (h != null) { int n = 0; for (int k = 0; k < h.getSlots(); k++) if (h.getStackInSlot(k).is(i)) n += h.getStackInSlot(k).getCount(); if (n > 0) return n; } } return 0; }
    /** The server's own copy of an enchantment: its registries are not the client's */
    static net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> sv(net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> k) { return Minecraft.getInstance().getSingleplayerServer().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getHolderOrThrow(k); }
    static boolean noStep;
    @SubscribeEvent public static void other(net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre e) { if (noStep) Port.step(e.getEntity(), 0.6f); }
    static net.neoforged.neoforge.items.IItemHandler items(Level l, BlockPos b, Direction d) { return net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK.getCapability(l, b, l.getChunkAt(b).getBlockState(b), l.getChunkAt(b).getBlockEntity(b), d); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("pack")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(5);
            mc.createWorldOpenFlows().createFreshLevel("k" + System.currentTimeMillis(), new LevelSettings("k", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " " + Shift.describe() + " screen " + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName() + " '" + mc.screen.getTitle().getString() + "'"));
        switch (phase) {
            case 0 -> { if (t == 60) { Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); Fighter.put(Fighter.JUNK, true); Fighter.put(Fighter.GEAR, false); Fighter.put(Fighter.TRASH, true); Fighter.put(Fighter.MAX_HOPS, 2); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.RADIUS, 0); phase = 9; mark = t; tab = 0; } }
            case 9 -> { for (int i = 0; i < 40; i++) { Fighter.put(Fighter.GOAL, s * 100 + i); Fighter.put(Fighter.CHESTS, List.of("" + s * 100 + i)); Fighter.put(Fighter.JUNK, i % 2 == 0); }
                if (s == 60) { Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.GOAL, 0); Fighter.put(Fighter.JUNK, true); }
                if (s >= 60) { phase = 10; mark = t; } }
            case 10 -> { if (s == 60) { check(Fighter.MINE.get().equals(List.of("minecraft:iron_ore")) && Fighter.GOAL.get() == 0 && Fighter.JUNK.get() && Fighter.CHESTS.get().isEmpty(), "7200 quick setting changes and nothing lost"); phase = 1; mark = t; } }
            case 1 -> { // every tab and every page
                if (s % 4 == 1) { String[] all = {"Work", "Log", "Blocks", "Rules", "Travel", "Safety", "Mobs", "Settings"}; if (tab < all.length) { MenuScreen.show(all[tab]); mc.setScreen(new MenuScreen(null)); } }
                if (s % 4 == 3 && tab < 8) { if (tab == 2) ShiftTest.shot("p_blocks"); int n = 0; boolean more = true;
                    while (more && n++ < 400) { more = false; for (var c : List.copyOf(mc.screen.children())) if (c instanceof net.minecraft.client.gui.components.AbstractButton b && b.active && b.getMessage().getString().equals(">")) { b.onPress(); more = true; break; } }
                    ShiftTest.log("tab " + tab + " pages " + n + " crashes " + Report.crashes); if (++tab == 8) { MenuScreen.search("stargate"); mc.setScreen(new MenuScreen(null)); } }
                if (tab >= 8) { check(Report.crashes == 0, "opened every tab and page with the real mods"); ShiftTest.shot("p_search"); if (mc.screen != null) mc.screen.onClose(); check(Terrain.ready() > 0, "sorted every block in the pack, " + Terrain.ready()); phase = 2; mark = t; } }
            case 2 -> {
                if (s == 5) srv.execute(() -> { var q = l.players().get(0); o = q.blockPosition(); q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); q.getInventory().setItem(1, new ItemStack(Items.BREAD, 32)); q.getInventory().setItem(2, new ItemStack(item("sophisticatedbackpacks:backpack")));
                    for (int i = 3; i < 9; i++) q.getInventory().setItem(i, new ItemStack(Items.GRAVEL, 64)); for (int i = 9; i < 13; i++) q.getInventory().setItem(i, new ItemStack(Items.DIAMOND, 64)); for (int i = 13; i < 17; i++) q.getInventory().setItem(i, new ItemStack(Items.LAPIS_LAZULI, 64)); for (int i = 17; i < 35; i++) q.getInventory().setItem(i, new ItemStack(Items.GRAVEL, 64));
                    put(l, o.offset(5, 0, 0), "functionalstorage:oak_4"); put(l, o.offset(5, 0, 3), "sophisticatedstorage:chest");
                    for (int i = 0; i < 40; i++) l.setBlockAndUpdate(o.offset(50 + i * 3, -1, i % 3 * 3), Blocks.IRON_ORE.defaultBlockState()); });
                if (s == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(5, 0, 0), Direction.WEST, o.offset(3, 0, 0)).write(), new Home.Chest(o.offset(5, 0, 3), Direction.WEST, o.offset(3, 0, 3)).write())); srv.execute(() -> l.players().get(0).teleportTo(o.getX() + 50.5, o.getY(), o.getZ() + .5)); }
                if (s == 100) { Shift.start(); } if (s == 103 || s == 112 || s == 118) ShiftTest.shot("h_" + s);
                if (s > 120 && Shift.trashed > 0 || s == 900) { check(p.getInventory().countItem(Items.GRAVEL) == 0 && Shift.trashed > 0, "the real /trashcan took the gravel, times used " + Shift.trashed); check(p.getInventory().countItem(Items.DIAMOND) == 256, "and nothing else"); phase = 3; mark = t; } }
            case 3 -> { if (s == 20) { Shift.comeHome(); }
                if (s > 60 && Shift.state == Shift.State.WORK && Shift.trips > 0 || s == 2500) { int d = count(l, o.offset(5, 0, 0), Items.DIAMOND), d2 = count(l, o.offset(5, 0, 3), Items.DIAMOND), z = count(l, o.offset(5, 0, 0), Items.LAPIS_LAZULI), z2 = count(l, o.offset(5, 0, 3), Items.LAPIS_LAZULI);
                    check(d + d2 == 256 && z + z2 == 256, "put it all away: drawer " + d + " diamonds " + z + " lapis, Sophisticated chest " + d2 + " diamonds " + z2 + " lapis"); check(Math.max(d, z) > 0, "used the real drawer"); check(p.getInventory().countItem(Items.IRON_PICKAXE) == 1 && count(l, o.offset(5, 0, 0), Items.IRON_PICKAXE) == 0, "kept its pickaxe: bag " + p.getInventory().items.stream().filter(x -> x.is(Items.IRON_PICKAXE)).map(x -> "worn " + x.getDamageValue()).toList() + " chest " + count(l, o.offset(5, 0, 0), Items.IRON_PICKAXE)); ShiftTest.shot("p_home"); check(p.getInventory().countItem(item("sophisticatedbackpacks:backpack")) == 1, "kept the backpack"); check(Report.crashes == 0, "no bugs caught, " + Report.crashes); phase = 4; mark = t; } }
            case 4 -> { // climbs stairs of full blocks while another mod keeps taking the higher step away
                if (s == 2) { Fighter.panic(); noStep = true; srv.execute(() -> { var q = l.players().get(0); for (int i = 0; i < 12; i++) for (int z = -2; z <= 2; z++) for (int y = 0; y <= i; y++) l.setBlockAndUpdate(o.offset(-10 - i, y, z), Blocks.BEDROCK.defaultBlockState()); q.teleportTo(o.getX() - 5.5, o.getY(), o.getZ() + .5); }); }
                if (s == 60) BaritoneLink.command("goto " + (o.getX() - 21) + " " + (o.getY() + 12) + " " + o.getZ());
                if (s == 400 || s > 80 && p.getY() >= o.getY() + 12) { check(p.getY() >= o.getY() + 11.9, "climbed 12 blocks without the higher step, height " + (p.getY() - o.getY()) + " after " + (s - 60) + " ticks, hops " + Moves.hops); BaritoneLink.command("cancel"); phase = 5; mark = t; } }
            case 5 -> { // Vanta's own jump, if Baritone still won't
                if (s == 2) srv.execute(() -> l.players().get(0).teleportTo(o.getX() - 8.5, o.getY(), o.getZ() + .5));
                if (s == 40) { Moves.tell(true); Terrain.setValue("assumeStep", true); BaritoneLink.command("goto " + (o.getX() - 21) + " " + (o.getY() + 12) + " " + o.getZ()); }
                if (s == 700 || s > 60 && p.getY() >= o.getY() + 12) { check(p.getY() >= o.getY() + 11.9 && Moves.hops > 0, "and climbs even when Baritone refuses to jump, height " + (p.getY() - o.getY()) + ", hops " + Moves.hops); ShiftTest.done(); } }
            default -> { }
        }
    }
}
