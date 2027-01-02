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

/** Developer test: a photo of every page, in a normal and in a small window, and a list of words that get cut off. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class UiTest {
    static int t = -1, n; static boolean made;
    static final String[] PAGES = {"start", "overview", "loadouts", "work", "work>Chests", "routine", "stock", "clean", "where", "move", "goal", "base", "colony", "report", "enchant", "pvp", "loot", "farm", "farm>Mobs", "farm>Crops", "farm>Animals", "farm>Pots", "log", "blocks", "blocks>Any mod", "items", "kit", "rules", "travel", "safety", "mobs", "other", "craft", "find", "team", "build", "map", "mods", "settings", "blocks>Suggest"};
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("ui")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(4);
            mc.createWorldOpenFlows().createFreshLevel("u" + System.currentTimeMillis(), new LevelSettings("u", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(3L, true, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        if (mc.player == null) return; t++; mc.getToasts().clear();
        if (t == 20) { mc.mouseHandler.releaseMouse(); mc.player.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); }
        if (t == 40) { Home.here(mc.player); var o = mc.player.blockPosition(); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(2, 0, 0), Direction.WEST, o).write(), new Home.Chest(o.offset(2, 0, 2), Direction.WEST, o).write())); mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().overworld().setBlockAndUpdate(o.offset(2, 0, 0), Blocks.CHEST.defaultBlockState())); }
        if (t < 60) return; int s = (t - 60) % 24;
        if (n >= PAGES.length) { FightTest.check(Report.crashes == 0, "no bugs"); ShiftTest.done(); return; }
        String[] q = PAGES[n].split(">");
        if (s == 0) { mc.setScreen(null); MenuScreen.show(q[0]); mc.setScreen(new MenuScreen(null)); }
        if (n == 0 && s == 2) { HomeTest.set("search", "torch"); mc.setScreen(new MenuScreen(null)); } if (n == 0 && s == 18) { ShiftTest.shot("u_search"); HomeTest.set("search", ""); mc.setScreen(new MenuScreen(null)); } if (s == 3 && q.length > 1) FilterTest.press(q[1]);
        if (s == 20) { for (var c : mc.screen.children()) if (c instanceof net.minecraft.client.gui.components.AbstractButton b) { String m = b.getMessage().getString(); String[] p = m.split("\t"); int w = mc.font.width(p[0].stripLeading()) + (m.startsWith("     ") ? 20 : 0) + (p.length > 1 ? mc.font.width(p[1]) + 10 : 0), room = b.getWidth() - 14; if (w > room) ShiftTest.log("TIGHT " + PAGES[n] + ": '" + m.trim().replace("\t", " | ") + "' needs " + w + " has " + room); if (b.getX() < 0 || b.getY() < 0 || b.getX() + b.getWidth() > mc.screen.width || b.getY() + b.getHeight() > mc.screen.height) ShiftTest.log("OUTSIDE " + PAGES[n] + ": " + m); }
            var l = mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget).map(c -> (net.minecraft.client.gui.components.AbstractWidget) c).toList();
            for (int i = 0; i < l.size(); i++) for (int j = i + 1; j < l.size(); j++) { var a = l.get(i); var b = l.get(j); if (a.getX() < b.getX() + b.getWidth() && b.getX() < a.getX() + a.getWidth() && a.getY() < b.getY() + b.getHeight() && b.getY() < a.getY() + a.getHeight()) ShiftTest.log("OVERLAP " + PAGES[n] + ": '" + a.getMessage().getString() + "' and '" + b.getMessage().getString() + "'"); }
            ShiftTest.shot("u_" + String.format("%02d", n)); }
        if (s == 23) n++;
    }
}
