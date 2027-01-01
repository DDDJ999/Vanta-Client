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

/** Developer test: the filters on the Blocks page. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class FilterTest {
    static int t = -1; static boolean made;
    static void page(String shot) { Minecraft mc = Minecraft.getInstance(); MenuScreen.show("blocks"); long a = System.nanoTime(); mc.setScreen(new MenuScreen(null)); ShiftTest.log(shot + ": " + MenuScreen.shown + " buttons in " + (System.nanoTime() - a) / 1000000 + " ms"); }
    static void press(String s) { for (var c : List.copyOf(Minecraft.getInstance().screen.children())) if (c instanceof net.minecraft.client.gui.components.AbstractButton x && x.getMessage().getString().equals(s) && x.active) { x.onPress(); return; } FightTest.check(false, "no button " + s); }
    static Block b(String s) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(s)); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("filter")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6);
            mc.createWorldOpenFlows().createFreshLevel("i" + System.currentTimeMillis(), new LevelSettings("i", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(3L, true, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        if (mc.player == null) return; t++; mc.getToasts().clear();
        if (t == 20) { Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.MINE, List.of("minecraft:diamond_ore")); }
        if (t == 200) { FightTest.check(Places.of(Blocks.SPONGE).contains(Places.NETHER) && Places.of(Blocks.WET_SPONGE).contains(Places.END) && !Places.of(Blocks.GLASS).contains(Places.NETHER), "reads the mods' files: " + Places.known() + " " + Places.of(Blocks.SPONGE)); MenuScreen.filter("here", Places.Kind.ORE, "", true); page("ores here"); FightTest.check(Places.of(Blocks.DIAMOND_ORE).equals(Set.of(Places.OVER)) && Places.of(Blocks.NETHER_QUARTZ_ORE).equals(Set.of(Places.NETHER)) && Places.of(Blocks.ANCIENT_DEBRIS).equals(Set.of(Places.NETHER)), "ores are where they belong"); FightTest.check(Places.metal(Blocks.GOLD_ORE).equals(Places.metal(Blocks.DEEPSLATE_GOLD_ORE)) && Places.metal(Blocks.GOLD_ORE).equals(Places.metal(Blocks.NETHER_GOLD_ORE)), "gold is gold: " + Places.metal(Blocks.GOLD_ORE)); }
        if (t == 215) { ShiftTest.shot("x_here"); FightTest.check(MenuScreen.shown > 6 && MenuScreen.shown < 60, "a short list"); MenuScreen.filter(Places.NETHER, Places.Kind.ORE, "", false); page("nether"); }
        if (t == 230) { ShiftTest.shot("x_nether"); for (var k : Places.Kind.values()) for (String w : List.of("here", "", Places.END)) for (boolean one : new boolean[]{true, false}) { MenuScreen.filter(w, k, "", one); page(k + " " + w + " " + one); } }
        if (t == 240) { MenuScreen.filter("", Places.Kind.ORE, "", true); page("mods"); for (var c : List.copyOf(mc.screen.children())) if (c instanceof net.minecraft.client.gui.components.AbstractButton x && x.getMessage().getString().equals("Any mod")) { x.onPress(); break; } }
        if (t == 255) { ShiftTest.shot("x_mods"); MenuScreen.filter("", Places.Kind.ALL, "", true); page("all"); }
        if (t == 300) { mc.setScreen(null); MenuScreen.show("farm"); mc.setScreen(new MenuScreen(null)); }
        if (t == 310) { press("Mobs"); press("Choose mobs"); } if (t == 325) { FightTest.check(MenuScreen.on("mobs"), "opened the mob list from Farm"); ShiftTest.shot("x_mobs"); press(">"); } if (t == 330) press("Back"); if (t == 335) FightTest.check(MenuScreen.on("farm"), "Back goes to Farm");
        if (t == 340) press("Pots"); if (t == 345) mc.screen.keyPressed(256, 0, 0); if (t == 350) FightTest.check(mc.screen instanceof MenuScreen && MenuScreen.on("farm"), "Esc leaves the inner page first");
        if (t == 355) press("Loot"); if (t == 360) press("Settings"); if (t == 365) press("Back"); if (t == 370) { FightTest.check(MenuScreen.on("loot"), "Back from a side tab"); press("Back"); } if (t == 375) FightTest.check(MenuScreen.on("farm"), "and back again");
        if (t == 380) { mc.screen.keyPressed(256, 0, 0); FightTest.check(mc.screen == null, "Esc closes the menu"); }
        if (t == 700) { ShiftTest.log("seen here: " + Places.of(Blocks.COAL_ORE) + " dims " + Places.dims()); Places.save(); FightTest.check(java.nio.file.Files.exists(Report.folder().resolve("blocks-seen.txt")), "remembers what it has seen"); FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); }
    }
}
