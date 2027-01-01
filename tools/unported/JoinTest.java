package dev.vanta;

import java.util.*;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: one client hosts, another joins over TCP, works, is thrown off, and comes back. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class JoinTest {
    static final String KIND = System.getProperty("vanta.shift", "");
    static int t, phase, mark; static boolean made;
    static final Path GO = Path.of("/tmp/vanta-join");
    static void order(String s) { try { Files.writeString(GO, s); } catch (Exception e) { } }
    static String order() { try { return Files.exists(GO) ? Files.readString(GO) : ""; } catch (Exception e) { return ""; } }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!KIND.equals("host") && !KIND.equals("join")) return;
        Minecraft mc = Minecraft.getInstance(); t++;
        if (KIND.equals("host")) { host(mc); return; }
        var p = mc.player;
        if (t % 200 == 0) ShiftTest.log("join t=" + t + " phase=" + phase + " screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()) + " on=" + Shift.on + " " + Shift.describe() + " mined=" + Dig.mined + " tries=" + Reconnect.tries + " gentle=" + Moves.gentle + (p == null ? "" : " pos=" + p.blockPosition().toShortString()));
        switch (phase) {
            case 0 -> { if (mc.getOverlay() == null && mc.screen != null && order().equals("ready")) { phase = 1; mc.options.renderDistance().set(5); mc.options.pauseOnLostFocus = false; ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString("127.0.0.1:25599"), new ServerData("t", "127.0.0.1:25599", false), false); } }
            case 1 -> { if (p != null) { phase = 2; mark = t; order("outfit"); } }
            case 2 -> { if (t == mark + 100) { Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore")); Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.PARKOUR, true); Fighter.put(Fighter.RECONNECT, true); Fighter.put(Fighter.WEBHOOK, ""); Home.here(p); Shift.start(); ShiftTest.check(Shift.on, "started on a server"); }
                if (t > mark + 200 && Dig.mined >= 6 || t > mark + 2500) { ShiftTest.check(Dig.mined >= 6, "mined over the network, " + Dig.mined); ShiftTest.check(!Moves.gentle, "the server never pulled it back"); phase = 3; mark = t; order("kick"); } }
            case 3 -> { if (Reconnect.wanted && Reconnect.tries == 0) { Reconnect.server = new ServerData("t", "127.0.0.1:25598", false); phase = 4; mark = t; ShiftTest.check(mc.screen instanceof DisconnectedScreen || mc.player == null, "thrown off"); }
                else if (t > mark + 600) { ShiftTest.check(false, "not thrown off"); ShiftTest.done(); } }
            case 4 -> { if (Reconnect.tries == 1 && mc.screen instanceof DisconnectedScreen) { ShiftTest.check(true, "the first try failed, as when the server is still starting"); Reconnect.server = new ServerData("t", "127.0.0.1:25599", false); phase = 5; } else if (t > mark + 2000) { ShiftTest.check(false, "never tried"); ShiftTest.done(); } }
            case 5 -> { if (p != null && Shift.on && Shift.state == Shift.State.WORK && Dig.mined >= 2) { ShiftTest.check(true, "came back and is mining again after " + Reconnect.tries + " tries, " + (t - mark) / 20 + " seconds"); phase = 6; mark = t; order("ban"); } else if (t > mark + 4000) { ShiftTest.check(false, "came back " + Shift.on + " " + Shift.describe()); ShiftTest.done(); } }
            case 6 -> { if (t > mark + 60 && !Reconnect.wanted && mc.player == null || t > mark + 1200) { ShiftTest.check(!Reconnect.wanted && mc.player == null, "stayed out after logging in from another place"); order("end"); ShiftTest.done(); } }
        }
    }
    static void host(Minecraft mc) {
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(5); mc.options.pauseOnLostFocus = false; order("");
            mc.createWorldOpenFlows().createFreshLevel("h" + System.currentTimeMillis(), new LevelSettings("h", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        if (mc.player == null) return;
        var s = mc.getSingleplayerServer();
        if (phase == 0) { phase = 1; mark = t; }
        if (phase == 1 && t == mark + 60) s.execute(() -> { s.setUsesAuthentication(false); boolean ok = s.publishServer(GameType.SURVIVAL, false, 25599); ShiftTest.log("host open " + ok); order("ready"); });
        if (t % 10 == 0 && phase == 1 && t > mark + 60) {
            String o = order(); ServerPlayer q = s.getPlayerList().getPlayers().stream().filter(x -> !x.getUUID().equals(mc.player.getUUID())).findFirst().orElse(null);
            if (o.equals("outfit") && q != null) { order("working"); s.execute(() -> { q.getInventory().clearContent(); q.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); q.getInventory().setItem(1, new ItemStack(Items.BREAD, 32)); BlockPos b = q.blockPosition(); ServerLevel l = q.serverLevel();
                for (int i = 0; i < 40; i++) l.setBlockAndUpdate(b.offset(4 + i * 2, i % 5 == 4 ? 0 : -1, i % 3 * 2), Blocks.IRON_ORE.defaultBlockState());
                for (int x = 12; x < 90; x++) for (int z = -6; z < 12; z++) if (l.getBlockState(b.offset(x, 0, z)).isAir()) l.setBlockAndUpdate(b.offset(x, 0, z), Blocks.STONE.defaultBlockState()); }); }
            if (o.equals("kick") && q != null) { order("kicked"); s.execute(() -> q.connection.disconnect(Component.literal("Server closed"))); }
            if (o.equals("ban") && q != null) { order("banned"); s.execute(() -> q.connection.disconnect(Component.translatable("multiplayer.disconnect.duplicate_login"))); }
            if (o.equals("end")) Runtime.getRuntime().halt(0);
        }
    }
}
