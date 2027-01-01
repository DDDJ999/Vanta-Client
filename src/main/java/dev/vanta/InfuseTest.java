package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: gear goes into the Enchanting Infuser and always comes back. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class InfuseTest {
    static int t = -1, phase, at, had; static boolean made, seen; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static net.minecraft.server.level.ServerPlayer q() { return l().players().get(0); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Block mod(String s) { return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("enchantinginfuser", s)); }
    static BlockPos spot() { return o.offset(6, 0, 0); }
    static ItemStack inside() { return l().getChunkAt(spot()).getBlockEntity(spot()) instanceof Container c ? c.getItem(0) : ItemStack.EMPTY; }
    static void place(String s) { l().setBlockAndUpdate(spot(), Blocks.AIR.defaultBlockState()); l().setBlockAndUpdate(spot(), mod(s).defaultBlockState()); for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y < 2; y++) if ((Math.abs(x) == 2 || Math.abs(z) == 2) && !(x == -2 && Math.abs(z) < 2)) l().setBlockAndUpdate(spot().offset(x, y, z), Blocks.BOOKSHELF.defaultBlockState()); }
    static int lv(ItemStack s, net.minecraft.resources.ResourceKey<Enchantment> e) { return Port.level(e, s); }
    static Enchantment en(net.minecraft.resources.ResourceKey<Enchantment> k) { return Port.holder(k).value(); }
    static void next() { if (Shift.on) Shift.stop("test"); phase++; at = 0; seen = false; }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("infuse")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("n" + System.currentTimeMillis(), new LevelSettings("n", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; var v = p.getInventory();
        if (System.getProperty("vanta.dbg") != null && t % 4 == 0 && p.containerMenu.getClass().getName().contains("InfuserMenu")) try { var c = p.containerMenu; var sm = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).containerMenu; var g = c.getClass().getMethod("getEnchantingCost"); var h = c.getClass().getMethod("getItemEnchantments"); ShiftTest.log("DBG client " + g.invoke(c) + " " + h.invoke(c) + " | server " + sm.getClass().getSimpleName() + " " + (sm.getClass() == c.getClass() ? g.invoke(sm) + " " + h.invoke(sm) : "")); } catch (Exception x) { ShiftTest.log("DBG " + x); }
        if (t % 100 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' level " + p.experienceLevel + " done " + Infuse.done + " in there " + (o == null ? "" : inside()) + " pending '" + Infuse.pending() + "' at " + p.blockPosition().toShortString() + " " + Storage.debug(p));
        try { switch (phase) {
            case 0 -> { // by itself on a visit home: the pickaxe, the sword and the worn chestplate
                if (at == 40) { Fighter.put(Fighter.SUGGEST, false); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.SMITH, false); Fighter.put(Fighter.JUNK, false); Fighter.put(Fighter.MELT, false);
                    run(() -> { o = q().blockPosition(); l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); place("advanced_enchanting_infuser"); l().setBlockAndUpdate(o.offset(0, 0, 5), Blocks.CHEST.defaultBlockState()); for (int i = 0; i < 40; i++) l().setBlockAndUpdate(o.offset(80 + i % 20 * 2, -1, i / 20 * 3), Blocks.IRON_ORE.defaultBlockState());
                        var i = q().getInventory(); i.clearContent(); i.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE)); i.setItem(1, new ItemStack(Items.DIAMOND_SWORD)); i.setItem(2, new ItemStack(Items.BREAD, 20)); i.setItem(3, new ItemStack(Items.STONE_AXE)); ItemStack n = new ItemStack(Items.DIAMOND_SHOVEL); n.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine")); i.setItem(4, n); i.setItem(38, new ItemStack(Items.DIAMOND_CHESTPLATE)); q().setExperienceLevels(100); }); }
                if (at == 90) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(0, 0, 5), Direction.NORTH, o.offset(0, 0, 4)).write())); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); check(Infuse.find(p) != null, "found it: " + Infuse.line(p)); Shift.start(); }
                if (at == 120) Shift.comeHome();
                if (Infuse.busy() && !seen && mc.screen != null) { seen = true; ShiftTest.shot("n_infuser"); }
                if (at > 300 && Shift.state != Shift.State.HOME || at > 2600) { ItemStack a = v.getItem(0), b = v.getItem(1), c = v.getItem(38);
                    check(a.is(Items.DIAMOND_PICKAXE) && lv(a, Enchantments.EFFICIENCY) >= 3 && lv(a, Enchantments.UNBREAKING) >= 1, "pickaxe, back in its place: " + a.getEnchantments()); check(b.is(Items.DIAMOND_SWORD) && b.isEnchanted(), "sword: " + b.getEnchantments()); check(c.is(Items.DIAMOND_CHESTPLATE), "wears its chestplate: " + c.getEnchantments());
                    check(!v.getItem(3).isEnchanted() && !v.getItem(4).isEnchanted(), "left the stone axe and the named shovel alone"); check(p.experienceLevel < 100 && inside().isEmpty() && Infuse.pending().isEmpty(), "paid, level " + p.experienceLevel + ", nothing left inside"); next(); }
            }
            case 1 -> { // picked by hand, an ordinary infuser, and levels it has to keep
                if (at == 5) { Fighter.put(Fighter.KEEP_LEVELS, 20); run(() -> { place("enchanting_infuser"); q().teleportTo(o.getX() + .5, o.getY(), o.getZ() + .5); q().setExperienceLevels(60); q().getInventory().setItem(5, new ItemStack(Items.DIAMOND_AXE)); }); }
                if (at == 120) { v.selected = 5; MenuScreen.show("enchant"); mc.setScreen(new MenuScreen(null)); } if (at == 140) { ShiftTest.shot("n_page"); mc.setScreen(null); }
                if (at == 150) { Infuse.ask(v.getItem(5), Map.of(en(Enchantments.FORTUNE), 2, en(Enchantments.UNBREAKING), 1)); Shift.startInfuse(); check(Shift.on, "started"); }
                if (at > 170 && !Shift.on || at > 1500) { ItemStack a = v.getItem(5); check(a.is(Items.DIAMOND_AXE) && lv(a, Enchantments.UNBREAKING) == 1 && lv(a, Enchantments.FORTUNE) >= 1 && lv(a, Enchantments.EFFICIENCY) == 0, "put just that on it: " + a.getEnchantments()); check(p.experienceLevel >= 20, "kept 20 levels: " + p.experienceLevel); check(!v.getItem(4).isEnchanted(), "and nothing else"); next(); }
            }
            case 2 -> { // the screen gets closed with the item inside, then it's told to stop
                if (at == 5) { Fighter.put(Fighter.KEEP_LEVELS, 0); run(() -> { place("advanced_enchanting_infuser"); q().setExperienceLevels(60); q().getInventory().setItem(6, new ItemStack(Items.DIAMOND_HELMET)); }); }
                if (at == 120) { Infuse.ask(v.getItem(6), Map.of(en(Enchantments.PROTECTION), 3)); Shift.startInfuse(); }
                if (at > 120 && !seen && v.getItem(6).isEmpty() && !inside().isEmpty()) { seen = true; had = at; p.closeContainer(); }
                if (at > 200 && !Shift.on || at > 1500) { check(seen, "closed it halfway"); check(v.countItem(Items.DIAMOND_HELMET) == 1 && inside().isEmpty(), "got the helmet back, " + (at - had) + " ticks later"); next(); }
            }
            case 3 -> { // stopped by the player in the middle
                if (at == 20) { Infuse.ask(v.items.stream().filter(s -> s.is(Items.DIAMOND_HELMET)).findFirst().orElse(ItemStack.EMPTY), Map.of(en(Enchantments.UNBREAKING), 3)); Shift.startInfuse(); }
                if (at > 20 && !seen && v.countItem(Items.DIAMOND_HELMET) == 0 && !inside().isEmpty()) { seen = true; Fighter.panic(); had = at; }
                if (seen && at > had + 40 || at > 1000) { check(seen && v.countItem(Items.DIAMOND_HELMET) == 1 && inside().isEmpty(), "stopping gives it back first"); next(); }
            }
            case 4 -> { // somebody else's thing in the infuser
                if (at == 5) run(() -> ((Container) l().getChunkAt(spot()).getBlockEntity(spot())).setItem(0, new ItemStack(Items.NETHERITE_SWORD)));
                if (at == 20) { Infuse.ask(v.getItem(0), Map.of(en(Enchantments.MENDING), 1, en(Enchantments.EFFICIENCY), 5)); Shift.startInfuse(); }
                if (at > 40 && !Shift.on || at > 1000) { check(inside().is(Items.NETHERITE_SWORD) && v.countItem(Items.NETHERITE_SWORD) == 0, "never touched somebody else's sword"); check(v.getItem(0).is(Items.DIAMOND_PICKAXE), "kept the pickaxe"); check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
