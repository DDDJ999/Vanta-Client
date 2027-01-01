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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: 32 iron plates take one hammer, not 32 ("hammer", with the library immersive). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class HammerTest {
    static int t = -1, at, phase; static boolean made; static BlockPos o;
    static Item it(String s) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("immersiveengineering", s)); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static ChestBlockEntity box() { return (ChestBlockEntity) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    static int all(Item i) { int n = box().countItem(i); return n + l().players().get(0).getInventory().countItem(i); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("hammer")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6); mc.createWorldOpenFlows().createFreshLevel("h" + System.currentTimeMillis(), new LevelSettings("h", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " on " + Shift.on + " '" + Shift.describe() + "'"); Item ham = it("hammer"), plate = it("plate_iron");
        try { switch (phase) {
            case 0 -> {
                if (at == 20) run(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(3, 0, 2), Blocks.CRAFTING_TABLE.defaultBlockState()); box().setItem(0, new ItemStack(Items.IRON_INGOT, 64)); box().setItem(1, new ItemStack(Items.IRON_INGOT, 64)); box().setItem(2, new ItemStack(Items.STRING, 40)); box().setItem(3, new ItemStack(Items.STICK, 64)); });
                if (at == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.GEAR, Fighter.KIT, Fighter.SMITH)) Fighter.put(c, false); }
                if (at >= 100 && Craft.ready() && Craft.pricedIn >= 0) { FightTest.check(Craft.life(ham) > 1, "a hammer lasts for " + Craft.life(ham) + " crafts, a bucket of water for " + Craft.life(Items.WATER_BUCKET)); Craft.order(plate, 32); Shift.startCraft(); phase = 1; at = 0; } }
            case 1 -> { if (at > 40 && !Shift.on || at > 2400) { ShiftTest.log("ended: " + Craft.result); FightTest.check(all(plate) == 32 && all(ham) == 1, all(plate) + " plates with " + all(ham) + " hammer in " + at + " ticks, " + all(Items.IRON_INGOT) + " iron left"); Craft.forget(); Craft.order(plate, 20); Shift.startCraft(); phase = 2; at = 0; } }
            case 2 -> { if (at > 40 && !Shift.on || at > 2400) { FightTest.check(all(plate) == 52 && all(ham) == 1, "20 more with the same used hammer: " + all(plate) + " plates, " + all(ham) + " hammer");
                run(() -> { var q = l().players().get(0).getInventory(); q.clearContent(); box().clearContent(); ItemStack h = new ItemStack(ham); h.setDamageValue(h.getMaxDamage() - 5); box().setItem(0, h); box().setItem(1, new ItemStack(Items.IRON_INGOT, 64)); box().setItem(2, new ItemStack(Items.STRING, 9)); box().setItem(3, new ItemStack(Items.STICK, 9)); }); phase = 3; at = 0; } }
            case 3 -> { if (at == 20) { Craft.forget(); Craft.order(plate, 16); Shift.startCraft(); }
                if (at > 60 && !Shift.on || at > 2400) { FightTest.check(all(plate) == 16 && all(ham) == 1, "one that breaks halfway gets replaced once: " + all(plate) + " plates, " + all(ham) + " hammer, " + Craft.result); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 4; } }
            default -> { }
        } } catch (Exception x) { FightTest.check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 4; }
    }
}
