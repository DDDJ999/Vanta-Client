package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: tries to break the game with random clicks, odd text, resizing, dying, leaving and changing worlds. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class BreakTest {
    static int t = -1, clicks, wait, world; static boolean making; static final Random r = new Random(Long.getLong("vseed", System.nanoTime() % 1000)); static String last = "";
    static final String[] TEXT = {"", "((", "[a-z", "\\", "%s%d", "ore", "minecraft:", "a".repeat(200), "\u00a7k\u00a7l", "ÆØÅ漢字", "-1", "/", "home  x", "https://discord.com/api/webhooks/x y", "\t\t"};
    static final String[] CMD = {"start", "stop", "resume", "home", "sethome", "chest", "why", "log", "panic", "goto nowhere", "goto ((", "auto", "on", "off", "farm", "loot", "pause", "gear", "farm", "stophealth 0", "stophealth 1000", "menu", ""};
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("break")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        try { go(mc); } catch (Throwable x) { ShiftTest.log("CRASH after " + last + ": " + x); x.printStackTrace(); ShiftTest.fails++; if (ShiftTest.fails > 8) ShiftTest.done(); }
    }
    static void go(Minecraft mc) {
        t++;
        if (t % 400 == 0) ShiftTest.log("t=" + t + " clicks " + clicks + " worlds " + world + " caught " + Report.crashes + " screen " + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()));
        if (t == 7000) { PackTest.check(Report.crashes == 0 && ShiftTest.fails == 0, clicks + " random actions, " + world + " worlds, problems caught by Vanta: " + Report.crashes); ShiftTest.done(); return; }
        if (mc.level == null) {
            if (making) return;
            if (!(mc.screen instanceof TitleScreen) && !(mc.screen instanceof MenuScreen)) { mc.setScreen(new TitleScreen()); return; }
            if (t % 700 < 300) { poke(mc); return; } // the menu outside a world
            making = true; world++;
            mc.createWorldOpenFlows().createFreshLevel("b" + System.currentTimeMillis(), new LevelSettings("b", r.nextInt(4) == 0 ? GameType.CREATIVE : GameType.SURVIVAL, false, Difficulty.HARD, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(world, true, false), g -> g.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(world % 2 == 0 ? WorldPresets.FLAT : WorldPresets.NORMAL).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen());
            return;
        }
        making = false; if (mc.player == null) return;
        poke(mc);
        var srv = mc.getSingleplayerServer(); if (srv == null) return;
        int k = r.nextInt(500);
        if (k == 0) { last = "kill"; srv.execute(() -> srv.getPlayerList().getPlayers().forEach(p -> p.kill())); }
        if (k == 1) { last = "nether"; srv.execute(() -> srv.getPlayerList().getPlayers().forEach(p -> p.teleportTo(srv.getLevel(p.level().dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER), 0, 90, 0, 0, 0))); }
        if (k == 2) { last = "creative or not"; srv.execute(() -> srv.getPlayerList().getPlayers().forEach(p -> p.setGameMode(GameType.values()[r.nextInt(4)]))); }
        if (k < 8 && k > 4) srv.execute(() -> srv.getPlayerList().getPlayers().forEach(p -> { var all = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().toList(); for (int i = 0; i < 36; i++) p.getInventory().setItem(i, new ItemStack(all.get(r.nextInt(all.size())), 1 + r.nextInt(64))); }));
        if (k == 9 && t % 3 == 0) { last = "leave world"; mc.level.disconnect(); mc.disconnect(new TitleScreen()); }
    }
    static void poke(Minecraft mc) {
        if (mc.screen instanceof MenuScreen m) {
            for (int n = 0; n < 3; n++) {
                clicks++; int k = r.nextInt(30);
                if (k == 0) { last = "resize"; int w = 120 + r.nextInt(800), h = 90 + r.nextInt(500); m.resize(mc, w, h); }
                else if (k == 1) { last = "close"; m.onClose(); return; }
                else if (k < 6) for (var c : List.copyOf(m.children())) { if (c instanceof EditBox b && r.nextBoolean()) { last = "type"; b.setValue(TEXT[r.nextInt(TEXT.length)]); b.keyPressed(259, 0, 0); break; } }
                else if (k < 8) { last = "key"; m.keyPressed(new int[]{257, 258, 259, 262, 263, 264, 265, 284, 269}[r.nextInt(9)], 0, r.nextInt(3)); }
                else { var b = m.children().stream().filter(c -> c instanceof AbstractButton).map(c -> (AbstractButton) c).toList(); if (b.isEmpty()) return; var x = b.get(r.nextInt(b.size())); String s = x.getMessage().getString(); if (s.equals("Make a report") || s.equals("Test")) continue; last = "click " + s; m.mouseClicked(x.getX() + 2, x.getY() + 2, r.nextInt(3)); }
                if (mc.screen != m) return;
            }
        } else if (r.nextInt(6) == 0) { last = "open menu"; mc.setScreen(mc.player != null && r.nextInt(5) == 0 ? new PauseScreen(true) : new MenuScreen(mc.level == null ? new TitleScreen() : null)); }
        if (mc.player != null && r.nextInt(12) == 0) { String c = CMD[r.nextInt(CMD.length)]; last = "/vanta " + c; clicks++; net.neoforged.neoforge.client.ClientCommandHandler.runCommand(("vanta " + c).trim()); }
        if (mc.screen instanceof PauseScreen && r.nextInt(5) == 0) for (var c : List.copyOf(mc.screen.children())) if (c instanceof Door d) { last = "pause screen button"; d.onPress(); break; }
    }
}
