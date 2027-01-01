package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: worn tools, Iron Furnaces, artifacts from the chest and rubbish. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class ItemsTest {
    static int t = -1, phase, at; static boolean made; static BlockPos o;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static net.minecraft.server.level.ServerPlayer q() { return l().players().get(0); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static Item item(String s) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(s)); }
    static Container box(int dx, int dz) { return (Container) l().getChunkAt(o.offset(dx, 0, dz)).getBlockEntity(o.offset(dx, 0, dz)); }
    static ItemStack worn(Item i, int left) { ItemStack s = new ItemStack(i); s.setDamageValue(s.getMaxDamage() - left); return s; }
    static void next() { if (Shift.on) Shift.stop("test"); phase++; at = 0; }
    static int all(Item i) { return box(3, 0).countItem(i) + Minecraft.getInstance().player.getInventory().countItem(i); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("items")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("i" + System.currentTimeMillis(), new LevelSettings("i", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++;
        if (phase == 0 && at > 100 && t % 20 == 0) try { var pk = Melt.class.getDeclaredMethod("pick", net.minecraft.client.player.LocalPlayer.class); pk.setAccessible(true); ShiftTest.log("home t" + t + " " + Shift.state + " note " + Shift.note + " worth " + Worth.ready() + " ovens " + Craft.furnaces(p) + " pick " + pk.invoke(null, p) + " raw " + Craft.stock(Items.RAW_IRON) + " heater " + Craft.stock(item("artifacts:pickaxe_heater")) + " menu " + p.containerMenu.getClass().getSimpleName()); } catch (Exception x) { x.printStackTrace(); }
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.state + " '" + Shift.describe() + "' mended " + Mend.mended + " melted " + Melt.melted + " busy " + Melt.busy() + " free " + Gear.free(p) + " iron " + p.getInventory().countItem(Items.IRON_INGOT) + " raw " + p.getInventory().countItem(Items.RAW_IRON) + " mined " + Dig.mined + " hand " + p.getMainHandItem() + " left " + Mend.left(p.getMainHandItem()) + " paused " + Fighter.paused + " at " + p.blockPosition().subtract(o == null ? BlockPos.ZERO : o).toShortString() + " " + BaritoneLink.goal());
        try { switch (phase) {
            case 0 -> { // a chest with 16 worn diamond pickaxes, a heater and raw iron, an ordinary furnace of the mod and one with the factory augment
                if (at == 40) { Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.KIT, false); Fighter.put(Fighter.SMITH_KEEP, 16); Fighter.put(Fighter.TRASH, false);
                    run(() -> { o = q().blockPosition(); l().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l().getServer()); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(3, 0, 3), Blocks.CRAFTING_TABLE.defaultBlockState());
                        l().setBlockAndUpdate(o.offset(-3, 0, 0), Block.byItem(item("ironfurnaces:iron_furnace")).defaultBlockState()); l().setBlockAndUpdate(o.offset(-3, 0, 3), Block.byItem(item("ironfurnaces:gold_furnace")).defaultBlockState());
                        for (int i = 0; i < 60; i++) l().setBlockAndUpdate(o.offset(80 + i % 20 * 2, -1, i / 20 * 3), Blocks.IRON_ORE.defaultBlockState()); }); }
                if (at == 60) run(() -> { var c = box(3, 0); for (int i = 0; i < 16; i++) c.setItem(i, worn(Items.DIAMOND_PICKAXE, 15)); c.setItem(17, new ItemStack(item("artifacts:pickaxe_heater"))); c.setItem(18, new ItemStack(Items.RAW_IRON, 64)); c.setItem(19, new ItemStack(Items.RAW_GOLD, 40)); c.setItem(20, new ItemStack(Items.COAL, 32)); c.setItem(21, new ItemStack(Items.BREAD, 20)); c.setItem(22, new ItemStack(Items.DIAMOND, 12));
                    var f = box(-3, 3); f.setItem(5, new ItemStack(item("ironfurnaces:augment_factory"))); try { f.getClass().getMethod("setMaxEnergy", int.class).invoke(f, 100000); f.getClass().getMethod("setEnergy", int.class).invoke(f, 100000); } catch (Exception x) { x.printStackTrace(); }
                    q().getInventory().clearContent(); q().getInventory().setItem(0, new ItemStack(Items.BREAD, 10)); });
                if (at == 100) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o.offset(2, 0, 0)).write())); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); Fighter.put(Fighter.CHECKPOINT, "");
                    check(Ovens.is(l().getBlockState(o.offset(-3, 0, 0)).getBlock()) && Craft.furnaces(p).size() == 2, "sees both furnaces: " + Craft.furnaces(p)); Shift.start(); check(Shift.on, "started without a pickaxe"); }
                if (at > 200 && Shift.state == Shift.State.WORK || at > 3500) {
                    int picks = 0, left = 0; for (ItemStack s : p.getInventory().items) if (s.is(Items.DIAMOND_PICKAXE)) { picks++; left = Math.max(left, Mend.left(s)); }
                    check(Mend.mended >= 7 && left > 200, "put the worn pickaxes together: " + Mend.mended + " times, " + picks + " in the bag, the best has " + left + " uses"); check(all(Items.DIAMOND) == 12, "without using a diamond"); check(Extras.heater(p), "wears the Pickaxe Heater from the chest");
                    ItemStack a = box(-3, 0).getItem(0); int fac = 0; for (int s = 7; s <= 18; s++) fac += box(-3, 3).getItem(s).getCount(); check(a.getCount() + box(-3, 0).getItem(2).getCount() + fac >= 40, "filled the furnaces: " + a + ", factory " + fac); ShiftTest.shot("i_start"); phase = 1; at = 0; }
            }
            case 1 -> { // with the heater on it digs ingots, and what the furnaces made comes home on the next visit
                if (at > 60 && p.getInventory().countItem(Items.IRON_INGOT) >= 8 || at > 2000) { check(p.getInventory().countItem(Items.IRON_INGOT) >= 8, "digs iron ingots: " + p.getInventory().countItem(Items.IRON_INGOT)); Mix.tick(p); phase = 2; at = 0; }
            }
            case 2 -> {
                if (at == 600) Shift.comeHome();
                if (at > 700 && Shift.state == Shift.State.WORK || at > 5000) { check(Melt.melted >= 40, "emptied the furnaces: " + Melt.melted); check(box(3, 0).countItem(Items.IRON_INGOT) >= 20 && box(3, 0).countItem(Items.GOLD_INGOT) >= 20, "ingots are in the chest: " + box(3, 0).countItem(Items.IRON_INGOT) + " iron, " + box(3, 0).countItem(Items.GOLD_INGOT) + " gold"); check(box(-3, 3).getItem(5).getCount() == 1, "the augment is still in there"); next(); }
            }
            case 3 -> { // somebody else's furnace, and one that makes power
                if (at == 5) run(() -> { for (int s : new int[]{0, 1, 2}) box(-3, 0).setItem(s, ItemStack.EMPTY); for (int s = 7; s <= 18; s++) box(-3, 3).setItem(s, ItemStack.EMPTY); box(-3, 0).setItem(0, new ItemStack(Items.SAND, 20)); box(-3, 3).setItem(5, new ItemStack(item("ironfurnaces:augment_generator"))); box(3, 0).setItem(26, new ItemStack(Items.RAW_COPPER, 64)); q().teleportTo(o.getX() + 0.5, o.getY(), o.getZ() + 0.5); Melt.forget(); });
                if (at == 40) Shift.start(); if (at == 100) Shift.comeHome();
                if (at > 300 && Shift.state == Shift.State.WORK || at > 3000) { check(box(-3, 0).getItem(0).is(Items.SAND) && box(-3, 3).getItem(6).isEmpty() && box(3, 0).countItem(Items.RAW_COPPER) == 64, "left the other furnaces alone: " + box(-3, 0).getItem(0) + ", raw copper " + box(3, 0).countItem(Items.RAW_COPPER)); next(); }
            }
            case 4 -> { // rubbish
                if (at == 5) run(() -> { var v = q().getInventory(); v.setItem(20, worn(Items.IRON_SWORD, 40)); v.setItem(21, worn(Items.LEATHER_BOOTS, 20)); v.setItem(22, new ItemStack(Items.WHITE_BANNER)); v.setItem(23, new ItemStack(Items.ROTTEN_FLESH, 12)); v.setItem(24, new ItemStack(Items.STRING, 9)); v.setItem(25, new ItemStack(Items.SADDLE)); v.setItem(26, new ItemStack(item("artifacts:snorkel"))); ItemStack n = worn(Items.IRON_SWORD, 40); n.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine")); v.setItem(27, n); v.setItem(1, new ItemStack(Items.DIAMOND_SWORD)); });
                if (at == 40) { Set<Item> none = Set.of(); var v = p.getInventory(); Shift.mine.clear(); long n = System.nanoTime(); boolean bad = true; for (int i = 20; i < 24; i++) { boolean b = Gear.bad(v.getItem(i), none, none); if (!b) ShiftTest.log("kept " + v.getItem(i)); bad &= b; } check(bad, "worn iron, leather, a banner and rotten flesh are rubbish, " + (System.nanoTime() - n) / 1000 + " us");
                    boolean good = true; for (int i = 24; i < 28; i++) if (Gear.bad(v.getItem(i), none, none)) { good = false; ShiftTest.log("would throw out " + v.getItem(i)); } check(good, "string, a saddle, an artifact and a named sword aren't");
                    StringJoiner j = new StringJoiner(", "); for (Item i : BuiltInRegistries.ITEM) if (Worth.junk(i)) j.add(BuiltInRegistries.ITEM.getKey(i).toString()); ShiftTest.log("rubbish: " + j);
                    check(Gear.works(worn(Items.DIAMOND_PICKAXE, 5)) && !Gear.works(worn(Items.DIAMOND_PICKAXE, 2)), "plain tools get used up"); ItemStack ench = worn(Items.DIAMOND_PICKAXE, 10); ench.enchant(PackTest.sv(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 3); v.setItem(5, ench); Gear.saving(p); check(!Gear.works(ench) && Gear.least == 15, "enchanted ones are saved"); v.setItem(5, ItemStack.EMPTY); check(!Mend.fits(ench), "and never put together");
                    mc.setScreen(null); MenuScreen.show("mods"); mc.setScreen(new MenuScreen(null)); }
                if (at == 60) { ShiftTest.shot("i_mods"); }
                if (at == 70) { check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 9; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); }
    }
}
