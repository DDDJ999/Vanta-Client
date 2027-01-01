package dev.vanta;

import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.*;
import net.minecraft.client.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test, left out of the released jar: a whole unattended shift. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class ShiftTest {
    static final String KIND = System.getProperty("vanta.shift", "");
    static int t = -1, phase, mark; static boolean made; static BlockPos o; static float low = 99; static int homeUses, fails; static long homeReady;
    static final Map<String, BlockPos> homes = new HashMap<>();
    static void log(String s) { System.out.println("[AUTOTEST] " + s); }
    static void done() { log(fails == 0 ? "ALL PASS" : fails + " FAILED"); Runtime.getRuntime().halt(0); }
    static void check(boolean b, String s) { if (!b) fails++; log((b ? "PASS " : "FAIL ") + s + " (tick " + t + ")"); }
    static void next() { phase++; mark = t; }
    static void shot(String n) { Screenshot.grab(new java.io.File("."), n + ".png", Minecraft.getInstance().getMainRenderTarget(), c -> {}); }

    /** Stands in for FTB Essentials: named homes, with a cooldown. */
    @SubscribeEvent public static void commands(RegisterCommandsEvent e) {
        if (!KIND.equals("player")) return;
        var str = com.mojang.brigadier.arguments.StringArgumentType.greedyString();
        com.mojang.brigadier.Command<net.minecraft.commands.CommandSourceStack> set = c -> { String n; try { n = c.getArgument("n", String.class); } catch (IllegalArgumentException x) { n = "home"; } homes.put(n, c.getSource().getPlayerOrException().blockPosition()); return 1; };
        com.mojang.brigadier.Command<net.minecraft.commands.CommandSourceStack> go = c -> { String n; try { n = c.getArgument("n", String.class); } catch (IllegalArgumentException x) { n = "home"; }
            var p = c.getSource().getPlayerOrException(); if (!homes.containsKey(n) || System.currentTimeMillis() < homeReady) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Can't teleport yet!")); return 0; }
            homeReady = System.currentTimeMillis() + 5000; homeUses++; var b = homes.get(n); p.teleportTo(b.getX() + .5, b.getY() + .1, b.getZ() + .5); return 1; };
        e.getDispatcher().register(Commands.literal("sethome").executes(set).then(Commands.argument("n", str).executes(set)));
        e.getDispatcher().register(Commands.literal("home").executes(go).then(Commands.argument("n", str).executes(go)));
    }
    static void foe(ServerLevel l, ServerPlayer p, EntityType<? extends Mob> k, double dmg, int dx) {
        Mob m = k.spawn(l, p.blockPosition().offset(dx, 0, 1), MobSpawnType.COMMAND); m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100); m.setHealth(100);
        if (m.getAttribute(Attributes.ATTACK_DAMAGE) != null) m.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg); m.setTarget(p); }
    static void field(ServerLevel l, BlockPos c) { for (int i = 0; i < 24; i++) l.setBlockAndUpdate(c.offset(i % 6 * 3, -1 - i / 6 % 2, i / 6 * 3), i % 3 == 0 ? Blocks.DIAMOND_ORE.defaultBlockState() : Blocks.IRON_ORE.defaultBlockState()); }
    static void clearMobs(ServerLevel l) { List<Entity> a = new ArrayList<>(); l.getAllEntities().forEach(a::add); for (Entity x : a) if (x instanceof Mob) x.discard(); }
    static int ores(ServerLevel l, BlockPos c) { int n = 0; for (BlockPos b : BlockPos.betweenClosed(c.offset(-1, -4, -1), c.offset(18, 1, 12))) if (l.getBlockState(b).is(Blocks.DIAMOND_ORE) || l.getBlockState(b).is(Blocks.IRON_ORE)) n++; return n; }
    static int near(ServerLevel l, Item i) { int n = 0; for (BlockPos b : BlockPos.betweenClosed(o.offset(-8, -1, -8), o.offset(10, 2, 8))) if (l.getChunkAt(b).getBlockEntity(b) instanceof ChestBlockEntity c) for (int k = 0; k < 27; k++) if (c.getItem(k).is(i)) n += c.getItem(k).getCount(); return n; }
    static int inChest(ServerLevel l, Item i) { int n = 0; var c = (ChestBlockEntity) l.getChunkAt(o.offset(6, 0, 0)).getBlockEntity(o.offset(6, 0, 0)); if (c == null) return -1; for (int k = 0; k < 27; k++) if (c.getItem(k).is(i)) n += c.getItem(k).getCount(); return n; }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!KIND.equals("admin") && !KIND.equals("player")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
                mc.createWorldOpenFlows().createFreshLevel("s" + System.currentTimeMillis(), new LevelSettings("s", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); }
            return;
        }
        if (mc.player == null) return;
        t++; mc.getToasts().clear();
        var srv = mc.getSingleplayerServer(); ServerLevel l = srv.overworld(); ServerPlayer sp = l.players().isEmpty() ? null : l.players().get(0); var p = mc.player;
        if (sp == null) return;
        if (phase > 1 && p.isAlive()) low = Math.min(low, p.getHealth());
        if (t % 300 == 0) log("t=" + t + " phase=" + phase + " " + Shift.state + " '" + Shift.describe() + "' pos=" + (o == null ? "" : p.blockPosition().subtract(o).toShortString()) + " hp=" + p.getHealth() + " free=" + Gear.free(p) + " food=" + p.getFoodData().getFoodLevel() + " hands=" + Gear.handsFree(p) + " cursor=" + p.inventoryMenu.getCarried() + " shift=" + Shift.opening() + " storage=" + Storage.opening() + " pack=" + Pack.busy() + " screen=" + p.containerMenu.getClass().getSimpleName() + " job=" + BaritoneLink.job + " working=" + BaritoneLink.working());
        BlockPos far = o == null ? null : o.offset(70, 0, 0);
        switch (phase) {
            case 0 -> { if (t == 40) { Home.noOp = KIND.equals("player"); Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.MINE, List.of()); Fighter.put(Fighter.PARKOUR, true); Fighter.put(Fighter.LOGOUT, false); Fighter.put(Fighter.ESCAPE, true); Fighter.put(Fighter.GEAR, true); Fighter.put(Fighter.JUNK, false); Fighter.put(Fighter.MAX_HOPS, 2); Fighter.put(Fighter.NEARBY, true); Fighter.put(Fighter.BRIGHT, false); Fighter.put(Fighter.FLEE_HEALTH, 9); Fighter.put(Fighter.EAT, true); Fighter.put(Fighter.TOTEM, true);
                    srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv); l.setDayTime(18000); o = sp.blockPosition();
                        clearMobs(l);
                        sp.getInventory().clearContent(); sp.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); sp.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD));
                        for (int i = 9; i < 30; i++) sp.getInventory().setItem(i, new ItemStack(i < 13 ? Items.COBBLESTONE : i < 25 ? Items.GRAVEL : Items.LAPIS_LAZULI, 64)); sp.getInventory().setItem(30, new ItemStack(Items.BREAD, 20)); for (int i = 31; i < 34; i++) sp.getInventory().setItem(i, new ItemStack(Items.OAK_LOG, 8)); for (int i = 2; i < 8; i++) sp.getInventory().setItem(i, new ItemStack(Items.SAND, 64)); sp.getInventory().setItem(8, new ItemStack(Items.FLINT, 64)); sp.getInventory().setItem(34, new ItemStack(Items.CLAY_BALL, 64));
                        l.setBlockAndUpdate(o.offset(6, 0, 0), Blocks.CHEST.defaultBlockState()); var c = (ChestBlockEntity) l.getBlockEntity(o.offset(6, 0, 0)); c.setItem(0, new ItemStack(Items.IRON_CHESTPLATE)); c.setItem(1, new ItemStack(Items.TOTEM_OF_UNDYING)); c.setItem(2, new ItemStack(Items.IRON_PICKAXE)); c.setItem(3, new ItemStack(Items.IRON_SWORD)); c.setItem(4, new ItemStack(Items.COOKED_BEEF, 64)); for (int i = 12; i < 27; i++) c.setItem(i, new ItemStack(Items.STICK, 64));
                        field(l, o.offset(70, 0, 0)); }); }
                if (t == 60) { Shift.start(); check(!Shift.on && Shift.state == Shift.State.WORK, "asks where home is instead of starting"); }
                if (t == 66) { shot("v_ask"); mc.setScreen(null); }
                if (t == 70) { Home.here(p); srv.execute(() -> sp.teleportTo(o.getX() + 3.5, o.getY(), o.getZ() + .5)); }
                if (t == 85) { p.setYRot(-90); p.setXRot(20); }
                if (t == 90) { log(Home.addChest(p)); check(Home.chests().size() == 1, "chest saved"); MenuScreen.show("blocks"); mc.setScreen(new MenuScreen(null)); }
                if (t == 100) { shot("v_blocks"); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore", "minecraft:diamond_ore")); MenuScreen.show("work"); mc.setScreen(new MenuScreen(null)); }
                if (t == 110) { shot("v_work"); MenuScreen.show("safety"); mc.setScreen(new MenuScreen(null)); }
                if (t == 118) { shot("v_safety"); MenuScreen.show("settings"); mc.setScreen(new MenuScreen(null)); }
                if (t == 126) { shot("v_settings"); mc.setScreen(null); }
                if (t == 130) { log("bag " + p.getInventory().items); Shift.start(); check(Shift.on, "started"); next(); } }
            case 1 -> { if (t == mark + 25) log("bag " + p.getInventory().items); // mine, bag fills up, goes home, unloads, comes back
                
                boolean ok = near(l, Items.LAPIS_LAZULI) >= 320;
                if (ok && Shift.state == Shift.State.WORK && Shift.trips >= 1 || t > mark + 5000) { check(ok, "unloaded: lapis in chests " + near(l, Items.LAPIS_LAZULI)); check(Shift.trips >= 1 && Shift.on, "went back to work, trips " + Shift.trips);
                    check(Home.chests().size() >= 2, "crafted and placed a chest when the first was full: " + Home.chests()); check(p.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "took and wore spare armor"); check(p.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "took a totem"); check(p.getInventory().countItem(Items.IRON_SWORD) > 0, "kept its sword"); next(); } }
            case 2 -> { // a fight it can't win
                if (t == mark + 55) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p));
                if (t > mark + 60 && mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) for (Entity x : mc.level.entitiesForRendering()) if (x instanceof net.minecraft.world.entity.monster.Husk m && m.getHealth() < 100) invHits = true;
                if (t == mark + 60) { homeReady = 0; log("ambush"); low = 99; srv.execute(() -> { foe(l, sp, EntityType.HUSK, 7, 2); foe(l, sp, EntityType.HUSK, 7, -2); foe(l, sp, EntityType.HUSK, 7, 1); }); }
                if (t > mark + 80 && Shift.escapes >= 1 && Shift.state == Shift.State.HOME && mark2 == 0) { mark2 = t; check(invHits, "fought back with the inventory open"); mc.setScreen(null); check(p.isAlive() && low > 0, "escaped alive, lowest health " + low); shot("v_home"); if (Waypoints.installed()) check(Waypoints.all().stream().anyMatch(w -> w.name().equals("Vanta danger")) && Waypoints.all().stream().anyMatch(w -> w.name().equals("Vanta home")) && Waypoints.all().stream().filter(w -> w.name().equals("Vanta work spot")).count() == 1, "spots saved in JourneyMap " + Waypoints.all()); srv.execute(() -> { clearMobs(l); }); }
                if (mark2 > 0 && Shift.state == Shift.State.WORK) { check(p.getHealth() >= p.getMaxHealth() * .85f, "healed before going back, " + p.getHealth()); next(); }
                if (t > mark + 5000) { check(false, "escape and return, state " + Shift.state + " escapes " + Shift.escapes + " hp " + p.getHealth()); next(); } }
            case 3 -> { // dies outright, twice through the totem
                if (t == mark + 40) { log("killing it"); died = Shift.escapes; srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(false, srv); sp.kill(); }); }
                if (t > mark + 100 && p.isAlive() && Shift.state == Shift.State.WORK && Shift.escapes > died) { check(KIND.equals("player") || p.getInventory().countItem(Items.IRON_SWORD) > 0 && p.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "came back after dying, with its gear " + p.getInventory().countItem(Items.IRON_SWORD) + " " + p.getItemBySlot(EquipmentSlot.CHEST)); next(); }
                else if (t > mark + 6000) { check(false, "after dying: " + Shift.state + " alive " + p.isAlive() + " on " + Shift.on + " " + Shift.note); if (!Shift.on) { phase = 5; mark = t; } else next(); }
                else if (t > mark + 200 && !Shift.on) { check(false, "stopped after dying: " + Shift.note); phase = 5; mark = t; } }
            case 4 -> { if (t == mark + 1) { Trouble.clear(); BaritoneLink.command("cancel"); srv.execute(() -> sp.teleportTo(far.getX() + .5, far.getY(), far.getZ() - 2.5)); }
                if (t == mark + 15) shot("v_mining"); if (t == mark + 20) { mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p)); dug = ores(l, far); }
                if (dug >= 0 && (t == mark + 900 || ores(l, far) < dug - 3)) { check(ores(l, far) < dug - 3, "mined with the inventory open, ore " + dug + " to " + ores(l, far)); dug = -1; mc.setScreen(null); }
                // finishes the ore, looks further, ends at home
                if (!Shift.on || t > mark + 9000) { check(ores(l, far) == 0, "ore left " + ores(l, far)); check(!Shift.on && Home.spot().near(p, 45), "finished at home: " + Shift.note + " | " + Shift.summary()); check(near(l, Items.DIAMOND) >= 1, "diamonds in chests " + near(l, Items.DIAMOND) + ", raw iron " + near(l, Items.RAW_IRON)); next(); } }
            case 5 -> { // the moves
                if (t == mark + 5) { Shift.reset(); BaritoneLink.command("cancel"); Trip.cancel(false); srv.execute(() -> { sp.setHealth(20); sp.teleportTo(o.getX() + .5, o.getY() + 60, o.getZ() - 20.5); }); }
                if (t == mark + 120) { check(p.isAlive() && p.getHealth() >= 19, "fell 60 blocks, health " + p.getHealth() + ", on ground " + p.onGround()); next(); } }
            case 6 -> { if (t == mark + 5) srv.execute(() -> { sp.setHealth(20); // a wide lava pit, with a pillar to start on
                        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) for (int y = -1; y >= -3; y--) l.setBlockAndUpdate(o.offset(x, y, z - 60), y == -3 ? Blocks.BEDROCK.defaultBlockState() : Blocks.LAVA.defaultBlockState());
                        for (int y = -2; y < 4; y++) l.setBlockAndUpdate(o.offset(0, y, -60), Blocks.STONE.defaultBlockState()); sp.teleportTo(o.getX() + .5, o.getY() + 4, o.getZ() - 59.5); });
                if (t == mark + 40) { Trip.guard = false; BaritoneLink.command("goto " + (o.getX() + 60) + " " + (o.getZ() - 60)); }
                if (t == mark + 50) { low = 99; p.setDeltaMovement(.35, .1, 0); log("pushed off, working=" + BaritoneLink.working()); }
                if (t == mark + 130) { check(p.isAlive() && low >= 19, "saved itself from lava, lowest " + low + " saves " + Moves.rescued + " y " + (p.getY() - o.getY())); BaritoneLink.command("cancel"); done(); } }
            default -> { }
        }
    }
    static int mark2, died, dug = -1; static boolean invHits;
}
