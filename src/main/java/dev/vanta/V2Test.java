package dev.vanta;

import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.*;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test for version 2, left out of the released jar. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class V2Test {
    static final String KIND = System.getProperty("vanta.shift", "");
    static int t = -1, phase, mark, taken, gravel, step; static boolean made, claim, hit; static BlockPos o; static Home.Spot first;
    static void log(String s) { ShiftTest.log(s); }
    static void check(boolean b, String s) { if (!b) ShiftTest.fails++; log((b ? "PASS " : "FAIL ") + s + " (tick " + t + ")"); }
    static void next() { phase++; mark = t; step = 0; hit = false; }
    static boolean said(String s) { return RunLog.recent.stream().anyMatch(l -> l.text().contains(s)); }

    @SubscribeEvent public static void commands(RegisterCommandsEvent e) {
        if (!KIND.equals("v2")) return;
        e.getDispatcher().register(Commands.literal("trashcan").executes(c -> { var bin = new SimpleContainer(36) { @Override public void stopOpen(net.minecraft.world.entity.player.Player p) { for (int i = 0; i < 36; i++) if (getItem(i).is(Items.GRAVEL)) gravel += getItem(i).getCount(); else if (!getItem(i).isEmpty()) log("FAIL trashed " + getItem(i)); } };
            c.getSource().getPlayerOrException().openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(net.minecraft.world.inventory.MenuType.GENERIC_9x4, id, inv, bin, 4), Component.literal("Trash Can"))); return 1; }));
    }
    @SubscribeEvent public static void breaks(BlockEvent.BreakEvent e) { if (claim) e.setCanceled(true); }
    /** A jukebox standing in for a drawer: takes diamonds by hand, has no screen. */
    @SubscribeEvent public static void drawer(PlayerInteractEvent.RightClickBlock e) {
        if (!KIND.equals("v2") || !e.getLevel().getBlockState(e.getPos()).is(Blocks.JUKEBOX) || e.getHand() != InteractionHand.MAIN_HAND) return;
        e.setCanceled(true); e.setCancellationResult(InteractionResult.SUCCESS);
        if (!e.getLevel().isClientSide && e.getItemStack().is(Items.DIAMOND)) { taken += e.getItemStack().getCount(); e.getEntity().setItemInHand(e.getHand(), ItemStack.EMPTY); }
    }
    static void begin(MinecraftServerRun r) { Minecraft.getInstance().getSingleplayerServer().execute(() -> { var s = Minecraft.getInstance().getSingleplayerServer(); r.run(s.overworld(), s.overworld().players().get(0)); }); }
    interface MinecraftServerRun { void run(ServerLevel l, ServerPlayer p); }
    static void at(ServerPlayer p, int dx) { p.teleportTo(o.getX() + dx + .5, o.getY(), o.getZ() + .5); }
    static void outfit(ServerPlayer p) { p.getInventory().clearContent(); p.removeAllEffects(); p.setHealth(20); p.getFoodData().setFoodLevel(20); p.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE)); p.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD)); p.getInventory().setItem(2, new ItemStack(Items.BREAD, 32)); p.getInventory().setItem(3, new ItemStack(Items.TOTEM_OF_UNDYING)); p.getInventory().setItem(4, new ItemStack(Items.DIRT, 64)); }
    static void again() { Fighter.panic(); Shift.start(); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!KIND.equals("v2")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(8);
                mc.createWorldOpenFlows().createFreshLevel("v" + System.currentTimeMillis(), new LevelSettings("v", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); }
            return;
        }
        var p = mc.player; if (p == null) return;
        t++; mc.getToasts().clear();
        if (t % 200 == 0) log("t=" + t + " phase=" + phase + " on=" + Shift.on + " " + Shift.state + " '" + Shift.describe() + "' pos=" + (o == null ? "" : p.blockPosition().subtract(o).toShortString()) + " hp=" + p.getHealth() + " " + (RunLog.recent.isEmpty() ? "" : RunLog.recent.peekFirst().text()));
        int s = t - mark;
        switch (phase) {
            case 0 -> { if (t == 40) { Fighter.put(Fighter.HOME_POS, ""); Fighter.put(Fighter.CHESTS, List.of()); Fighter.put(Fighter.MINE, List.of("minecraft:iron_ore", "minecraft:coal_ore")); Fighter.put(Fighter.JUNK, true); Fighter.put(Fighter.TRASH, true); Fighter.put(Fighter.PARKOUR, true); Fighter.put(Fighter.ESCAPE, true); Fighter.put(Fighter.MAX_HOPS, 4); Fighter.put(Fighter.RADIUS, 0); Fighter.put(Fighter.GEAR, false); Fighter.put(Fighter.BIN, "minecraft"); Fighter.put(Fighter.SPAWNERS, Guard.Spawners.AVOID); Fighter.put(Fighter.GOAL, 0); Fighter.put(Fighter.HOURS, 0); Fighter.put(Fighter.DEATHS, 3); Fighter.put(Fighter.NEARBY, false); Fighter.put(Fighter.BOSS_HEALTH, 150); Fighter.put(Fighter.WEBHOOK, "https://discord.com/api/webhooks/1/secretsecret");
                    begin((l, q) -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, l.getServer()); l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, l.getServer()); l.setDayTime(6000); o = q.blockPosition(); ShiftTest.clearMobs(l); outfit(q);
                        l.setBlockAndUpdate(o.offset(4, 0, 0), Blocks.JUKEBOX.defaultBlockState());
                        for (int k = 60; k < 700; k += 6) for (int z = -9; z <= 9; z += 3) l.setBlockAndUpdate(o.offset(k, -1, z), (k / 6 % 2 == 0 ? Blocks.IRON_ORE : Blocks.COAL_ORE).defaultBlockState()); }); }
                if (t == 70) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(4, 0, 0), net.minecraft.core.Direction.WEST, o.offset(2, 0, 0)).write())); next(); } }
            case 1 -> { // trash can, and armor
                if (s == 5) begin((l, q) -> { at(q, 100); for (int i = 9; i < 35; i++) q.getInventory().setItem(i, new ItemStack(Items.GRAVEL, 64)); q.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
                    ItemStack c = new ItemStack(Items.DIAMOND_HELMET); c.enchant(PackTest.sv(net.minecraft.world.item.enchantment.Enchantments.BINDING_CURSE), 1); q.getInventory().setItem(5, c); q.getInventory().setItem(6, new ItemStack(Items.IRON_CHESTPLATE)); q.getInventory().setItem(7, new ItemStack(Items.DIAMOND_ORE)); q.getInventory().setItem(8, new ItemStack(Items.WHITE_SHULKER_BOX)); });
                if (s == 160) again();
                if (s > 180 && gravel >= 26 * 64 || s == 1200) { check(gravel == 26 * 64, "all gravel went into the trash can: " + gravel); check(mc.level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(20), i -> i.getItem().is(Items.GRAVEL)).isEmpty(), "none on the ground"); next(); } }
            case 2 -> { if (s == 200) { check(p.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "swapped to better armor"); check(p.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "left the cursed helmet alone"); { var q = mc.getSingleplayerServer().overworld().players().get(0); check(q.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE) && q.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "the server agrees: armor on, totem in hand"); } check(p.getInventory().countItem(Items.LEATHER_CHESTPLATE) == 1, "kept the old piece " + p.getInventory().items + " on cursor " + p.inventoryMenu.getCarried()); check(Shift.on && Dig.mined > 0, "is mining, " + Dig.mined); ShiftTest.shot("w_hud"); next(); } }
            case 3 -> { // buried, with the inventory open
                if (s == 1) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p));
                if (s == 5) begin((l, q) -> { BlockPos b = q.blockPosition(); for (BlockPos k : BlockPos.betweenClosed(b.offset(-2, 1, -2), b.offset(2, 3, 2))) l.setBlockAndUpdate(k, Blocks.STONE.defaultBlockState()); });
                if (s > 8 && p.isInWall()) hit = true;
                if (s > 4 && s < 30 && s % 4 == 0) ShiftTest.log("bury s" + s + " " + p.position() + " pose " + p.getPose() + " eye block " + p.level().getBlockState(BlockPos.containing(p.getEyePosition())) + " wall " + p.isInWall() + " noPhysics " + p.noPhysics);
                if (s == 160) { check(said("I'm buried"), "noticed it was buried " + hit); check(!p.isInWall() && p.isAlive() && p.getHealth() > 8, "dug itself out, health " + p.getHealth()); mc.setScreen(null); next(); } }
            case 4 -> { // a claim
                if (s == 1) { begin((l, q) -> { outfit(q); at(q, 200); }); }
                if (s == 100) { claim = true; again(); first = Home.Spot.of(p); }
                if (said("keep coming back") && !hit) { hit = true; claim = false; step = t; log("noticed the claim after " + (s - 30)); }
                if (hit && t == step + 700 || s > 2500) { check(hit, "noticed the claim"); check(Math.sqrt(p.blockPosition().distSqr(first.pos())) > 45, "moved on, " + (int) Math.sqrt(p.blockPosition().distSqr(first.pos())) + " blocks"); claim = false; next(); } }
            case 5 -> { // deep dark, and diamonds into the drawer
                if (s == 1) { Fighter.panic(); begin((l, q) -> { outfit(q); at(q, 400); q.getInventory().setItem(10, new ItemStack(Items.DIAMOND, 64)); q.getInventory().setItem(11, new ItemStack(Items.DIAMOND, 40)); }); }
                if (s == 60) { again(); }
                if (s == 260) { first = Home.Spot.of(p); begin((l, q) -> q.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200))); }
                if (Shift.state == Shift.State.HOME && step == 0) { step = t; check(said("Warden may be coming"), "left the dark"); begin((l, q) -> q.removeAllEffects()); }
                if (step > 0 && Shift.state == Shift.State.WAIT) ShiftTest.shot("w_wait");
                if (step > 0 && Shift.state == Shift.State.WORK && t > step + 100) { check(taken == 104, "filled the drawer with " + taken); check(RunLog.haul.getOrDefault(Items.DIAMOND, 0) == 104, "haul " + Shift.haul()); double d = Math.sqrt(p.blockPosition().distSqr(first.pos())); log("back at distance " + d); check(d > 40 || said("wrong before") || said("is trouble"), "works somewhere else"); next(); }
                else if (s > 4000) { check(false, "deep dark " + Shift.state + " " + Shift.note); next(); } }
            case 6 -> { // ores it can't collect
                if (s == 1) { Fighter.panic(); begin((l, q) -> { outfit(q); q.getInventory().setItem(0, new ItemStack(Items.STONE_PICKAXE)); at(q, 500); for (int z = -2; z <= 2; z++) for (int y = 0; y < 3; y++) l.setBlockAndUpdate(o.offset(503, y, z), Blocks.DIAMOND_ORE.defaultBlockState()); }); }
                if (s == 40) again();
                if (s == 300) { check(Dig.guarded(Blocks.DIAMOND_ORE) && !Dig.guarded(Blocks.IRON_ORE), "guards diamond, not iron"); int[] n = {0}; for (int z = -2; z <= 2; z++) for (int y = 0; y < 3; y++) if (mc.level.getBlockState(o.offset(503, y, z)).is(Blocks.DIAMOND_ORE)) n[0]++; check(n[0] == 15, "left the diamonds, " + n[0] + " of 15"); check(said("better pickaxe"), "said so"); if (Waypoints.installed()) check(Waypoints.all().stream().anyMatch(w -> w.name().startsWith("Later: ")), "marked them on the map"); next(); } }
            case 7 -> { // three deaths
                if (s == 1) { begin((l, q) -> { outfit(q); q.getInventory().setItem(3, ItemStack.EMPTY); }); Fighter.put(Fighter.TOTEM, false); }
                if (s == 30) again();
                if (s > 60 && Shift.on && Shift.state == Shift.State.WORK && p.isAlive() && t > step + 100 && taken < 1003) { step = t; taken = Math.max(1000, taken) + 1; begin((l, q) -> q.kill()); }
                if (s > 60 && !Shift.on || s > 9000) { check(!Shift.on && said("I died 3 times"), "stayed home after three deaths: " + Shift.note); check(Report.latest != null, "wrote a report by itself"); check(p.getInventory().countItem(Items.IRON_PICKAXE) == 1, "kept its things"); check(!said("Fetching gear"), "made no trip for gear it still had"); next(); } }
            case 8 -> { // the panic key, with a screen open
                if (s == 1) begin((l, q) -> { outfit(q); at(q, 600); });
                if (s == 40) { Shift.start(); }
                if (s == 80) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p));
                if (s == 85) { check(Shift.on && BaritoneLink.working(), "working before the panic key"); mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), 284, 0, 1, 0); }
                if (s == 90) { check(!Shift.on && !BaritoneLink.working(), "the panic key stopped it with the inventory open"); mc.setScreen(null); next(); } }
            case 9 -> { if (s == 2) check(Fighter.JUNK.get() && !Fighter.TOTEM.get() && Fighter.MAX_HOPS.get() == 4, "settings stayed as they were set");
                if (s == 5) { Shift.start(); }
                if (s == 60) { Report.crashed(new IllegalStateException("test problem at 10.1.2.3:25565")); Path f = Report.write("test"); try { RunLog.OUT.submit(() -> { }).get(); String r = Files.readString(f); check(!r.contains("secretsecret") && !r.contains("10.1.2.3"), "nothing private in the report"); check(r.contains("test problem") && r.contains("workRadius") && r.contains("LAST TWO MINUTES") && r.contains("minecraft:iron_pickaxe") && r.contains("baritone"), "report is complete, " + r.length() + " letters"); Files.writeString(Path.of("/tmp/report.txt"), r); } catch (Exception x) { check(false, "" + x); }
                    MenuScreen.show("log"); mc.setScreen(new MenuScreen(null)); }
                if (s == 70) { ShiftTest.shot("w_log"); MenuScreen.show("rules"); mc.setScreen(new MenuScreen(null)); }
                if (s == 80) { ShiftTest.shot("w_rules"); MenuScreen.show("work"); mc.setScreen(new MenuScreen(null)); }
                if (s == 90) { ShiftTest.shot("w_work"); mc.setScreen(null); }
                if (s == 95) { Fighter.put(Fighter.WEBHOOK, ""); Fighter.put(Fighter.TOTEM, true); ShiftTest.done(); } }
            default -> { }
        }
    }
}
