package dev.vanta;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: another player to fight, then the sight and movement parts. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class PvpTest {
    static int t = -1, phase, mark, h0, k0; static boolean made; static BlockPos o; static ServerPlayer foe; static EmbeddedChannel ch; static float low, start; static double y0; static volatile float left = 20;
    static void check(boolean b, String s) { PackTest.check(b, s); }
    static void next() { phase++; mark = t; }
    static void join(net.minecraft.server.MinecraftServer srv, ServerLevel l) { foe = new ServerPlayer(srv, l, new GameProfile(new UUID(7, 7), "Rival"), net.minecraft.server.level.ClientInformation.createDefault()); Connection c = new Connection(PacketFlow.SERVERBOUND); ch = new EmbeddedChannel(c); srv.getPlayerList().placeNewPlayer(c, foe, net.minecraft.server.network.CommonListenerCookie.createInitial(foe.getGameProfile(), false)); foe.setGameMode(GameType.SURVIVAL); }
    static void put(double x, double z) { foe.moveTo(o.getX() + x, o.getY(), o.getZ() + z); foe.setHealth(20); foe.getFoodData().setFoodLevel(10); foe.removeAllEffects(); }
    static void dress(ServerPlayer q, Item... hot) { q.getInventory().clearContent(); q.removeAllEffects(); q.setHealth(20); q.getFoodData().setFoodLevel(17); int i = 0; for (Item x : hot) q.getInventory().setItem(i++, new ItemStack(x, x.getDefaultMaxStackSize())); }
    static void base(ServerPlayer q, double x, double z) { q.connection.teleport(o.getX() + x, o.getY(), o.getZ() + z, 0, 0); }
    static void off() { for (var v : new net.neoforged.neoforge.common.ModConfigSpec.BooleanValue[]{Duel.CRYSTAL, Duel.ANCHOR, Duel.SHELL, Duel.CHASE, Duel.EDGE, Duel.BRIDGE, Duel.SOFT, Duel.WATER, Duel.WINGS, Duel.PLAYERS, Duel.TAGS, Duel.MOBS, Duel.CHESTS, Duel.DROPS, Duel.ORES, Duel.PATH, Duel.LINES}) Duel.put(v, false); Duel.put(Duel.WHO, Duel.Who.OFF); Duel.put(Duel.PUSH, 100); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("pvp")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6); mc.createWorldOpenFlows().createFreshLevel("v" + System.currentTimeMillis(), new LevelSettings("v", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; mc.getToasts().clear(); int s = t - mark; var srv = mc.getSingleplayerServer(); var l = srv.overworld(); low = Math.min(low, p.getHealth());
        if (phase != 20) srv.execute(() -> { if (ch != null) { ch.outboundMessages().clear(); left = Math.min(left, foe.getHealth()); } });
        if (t % 100 == 0) ShiftTest.log("t=" + t + " phase " + phase + " doing '" + Parts.doing + "' hits " + Duel.hits + " crits " + Duel.crits + " shots " + DuelBow.shots + " blown " + DuelBoom.blown + " dodged " + DuelBow.dodged + " hp " + p.getHealth() + " foe " + left + " pos " + (o == null ? "" : p.position().subtract(Vec3.atLowerCornerOf(o))));
        var o_ = mc.options;
        switch (phase) {
            case 0 -> { if (t == 40) { off(); Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); srv.execute(() -> { l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, srv); l.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, srv); l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, srv); l.setDayTime(6000); o = l.players().get(0).blockPosition(); ShiftTest.clearMobs(l); join(srv, l); put(3, 0); dress(l.players().get(0), Items.DIAMOND_SWORD); }); } if (t == 120) { if (Integer.getInteger("vanta.phase", 0) > 0) { phase = Integer.getInteger("vanta.phase"); mark = t; } else next(); } }
            case 1 -> { // friends and people who did nothing
                if (s == 1) { Duel.put(Duel.FRIENDS, List.of("rival")); Duel.put(Duel.WHO, Duel.Who.ALL); h0 = Duel.hits; }
                if (s == 60) { check(Duel.hits == h0, "a friend isn't touched"); Duel.put(Duel.FRIENDS, List.of()); Duel.put(Duel.WHO, Duel.Who.BACK); }
                if (s == 110) { check(Duel.hits == h0, "nobody is attacked who did nothing"); srv.execute(() -> foe.attack(l.players().get(0))); }
                if (s == 170) { check(Duel.hits > h0, "hits back: " + (Duel.hits - h0) + " hits"); next(); } }
            case 2 -> { // sword fight
                if (s == 1) { Duel.put(Duel.WHO, Duel.Who.ALL); srv.execute(() -> { put(3, 0); foe.setAbsorptionAmount(40); left = 20; foe.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE)); foe.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS)); base(l.players().get(0), .5, .5); }); h0 = Duel.hits; k0 = Duel.crits; start = p.getYRot(); }
                if (s == 40) ShiftTest.shot("v_melee");
                if (s > 5 && (left <= 0 || s > 400)) { int n = Duel.hits - h0, c = Duel.crits - k0; check(left <= 0, "beats somebody in diamond in " + s + " ticks, " + n + " hits"); check(c * 2 > n, "most hits are critical: " + c + " of " + n); next(); srv.execute(() -> { srv.getPlayerList().remove(foe); foe.remove(Entity.RemovalReason.KILLED); join(srv, l); }); } }
            case 3 -> { // the bow
                if (s == 40) { srv.execute(() -> { base(l.players().get(0), .5, .5); dress(l.players().get(0), Items.DIAMOND_SWORD, Items.BOW); l.players().get(0).getInventory().setItem(9, new ItemStack(Items.ARROW, 64)); put(0, 22); left = 20; }); h0 = DuelBow.shots; }
                if (s > 60) { int k = s; srv.execute(() -> { double x = Math.abs((k % 160) - 80) * 0.2 - 8; foe.moveTo(o.getX() + x, o.getY(), o.getZ() + 22); if (foe.getHealth() < 20) { y0 += 1; foe.setHealth(20); } foe.invulnerableTime = 0; }); }
                if (s == 61) y0 = 0; if (s == 100) ShiftTest.shot("v_bow");
                if (s == 460) { int n = DuelBow.shots - h0; check(n >= 8 && y0 >= n * 0.5, (int) y0 + " of " + n + " arrows hit somebody walking 22 blocks away"); phase = 12; mark = t; } }
            case 20 -> spar(s, p, l);
            case 12 -> { if (s == 330) Duel.put(Duel.DODGE, true); // the crossbow, and taking a hit
                if (s == 1) srv.execute(() -> { dress(l.players().get(0), Items.DIAMOND_SWORD, Items.CROSSBOW); l.players().get(0).getInventory().setItem(9, new ItemStack(Items.ARROW, 64)); put(0, 18); y0 = 0; });
                if (s == 2) h0 = DuelBow.shots; if (s > 2) srv.execute(() -> { if (foe.getHealth() < 20) { y0++; foe.setHealth(20); } foe.invulnerableTime = 0; });
                if (s == 200) { int n = DuelBow.shots - h0; check(n >= 4 && y0 >= n * 0.7, "crossbow: " + (int) y0 + " of " + n + " hit"); Duel.put(Duel.WHO, Duel.Who.OFF); srv.execute(() -> { put(1.5, 0); base(l.players().get(0), .5, .5); }); }
                if (s == 260 || s == 300) { Duel.put(Duel.PUSH, s == 260 ? 100 : 0); start = 0; o_.keyUp.setDown(false); srv.execute(() -> { base(l.players().get(0), .5, .5); }); } if (s == 270 || s == 310) srv.execute(() -> foe.attack(l.players().get(0)));
                if (s > 262 && s < 299 || s > 302) start = Math.max(start, (float) p.position().subtract(Vec3.atLowerCornerOf(o)).subtract(.5, 0, .5).length()); if (s == 298) k0 = (int) (start * 100);
                if (s == 340) { check(k0 > 40 && start < 0.1, "a hit pushed me " + k0 / 100f + " blocks, with knockback off " + start); off(); phase = 4; mark = t; } }
            case 4 -> { // arrows coming in
                if (s == 1) { Duel.put(Duel.WHO, Duel.Who.OFF); srv.execute(() -> { put(60, 60); base(l.players().get(0), .5, .5); dress(l.players().get(0), Items.DIAMOND_SWORD); }); }
                if (s > 40 && s <= 340 && s % 30 == 0) srv.execute(() -> { var q = l.players().get(0); Vec3 a = q.position().add(18, 1.5, 0); Arrow w = new Arrow(l, a.x, a.y, a.z, new ItemStack(Items.ARROW), null); w.shoot(-18, 1.2, 0, 1.6f, 0); w.setOwner(foe); w.setBaseDamage(1); l.addFreshEntity(w); });
                if (s == 41) { low = 99; h0 = DuelBow.dodged; k0 = 0; } if (s > 41 && p.hurtTime == 9) k0++;
                if (s == 390) { check(DuelBow.dodged > h0 && k0 <= 3, "10 arrows shot at me, " + k0 + " hit"); next(); } }
            case 5 -> { // crystals
                if (s == 1) { off(); srv.execute(() -> { var q = l.players().get(0); base(q, .5, .5); dress(q, Items.DIAMOND_SWORD, Items.END_CRYSTAL, Items.OBSIDIAN); suit(q); put(4, 0); kit(foe, false); left = 20; }); h0 = DuelBoom.blown; }
                if (s == 60) { low = 99; Duel.put(Duel.WHO, Duel.Who.ALL); Duel.put(Duel.CRYSTAL, true); Duel.put(Duel.SHELL, true); } if (s == 70) ShiftTest.shot("v_crystal");
                if (s >= 58 && s < 100) ShiftTest.log("boom " + s + ": foe " + left + " at " + foe.distanceTo(p) + " hits " + Duel.hits + " blown " + DuelBoom.blown + " hp " + p.getHealth() + " crystals " + p.level().getEntitiesOfClass(net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, p.getBoundingBox().inflate(8)).size() + " obsidian " + p.getInventory().countItem(Items.OBSIDIAN) + " armor " + foe.getArmorValue());
                if (s > 60 && (left <= 0 || s > 300)) { check(DuelBoom.blown > h0 && left < 12, "crystals: " + (DuelBoom.blown - h0) + " blown up, they had " + left + " left after " + (s - 60) + " ticks"); check(p.isAlive() && low > 5, "and I kept " + low + " health"); next(); srv.execute(() -> { srv.getPlayerList().remove(foe); foe.remove(Entity.RemovalReason.KILLED); join(srv, l); put(300, 300); }); } }
            case 6 -> { // anchors
                if (s == 1) { off(); srv.execute(() -> { var q = l.players().get(0); q.setHealth(20); o = o.offset(100, 0, 0); base(q, .5, .5); dress(q, Items.DIAMOND_SWORD, Items.RESPAWN_ANCHOR, Items.GLOWSTONE); suit(q); }); h0 = DuelBoom.blown; }
                if (s == 60) srv.execute(() -> { put(4, 0); left = 20; });
                if (s == 90) { low = 99; Duel.put(Duel.WHO, Duel.Who.ALL); Duel.put(Duel.ANCHOR, true); }
                if (s > 90 && (left <= 0 || s > 330)) { check(DuelBoom.blown > h0 && left < 12, "anchors: " + (DuelBoom.blown - h0) + " blown up, they had " + left + " left"); check(p.isAlive() && low > 5, "and I kept " + low + " health"); next(); srv.execute(() -> { srv.getPlayerList().remove(foe); foe.remove(Entity.RemovalReason.KILLED); join(srv, l); put(300, 300); }); } }
            case 7 -> { // armor and apples
                if (s == 1) { off(); srv.execute(() -> { var q = l.players().get(0); o = o.offset(100, 0, 0); base(q, .5, .5); dress(q, Items.DIAMOND_SWORD); q.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE)); q.getInventory().setItem(12, new ItemStack(Items.DIAMOND_CHESTPLATE)); q.getInventory().setItem(13, new ItemStack(Items.IRON_HELMET)); q.getInventory().setItem(5, new ItemStack(Items.GOLDEN_APPLE, 5)); }); }
                if (s == 60) { srv.execute(() -> { put(3.5, 0); foe.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE)); l.players().get(0).setHealth(7); }); Duel.put(Duel.WHO, Duel.Who.ALL); }
                if (s == 200) { check(p.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE) && p.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "put on the better armor: " + p.getItemBySlot(EquipmentSlot.CHEST) + ", " + p.getItemBySlot(EquipmentSlot.HEAD)); check(p.getInventory().countItem(Items.GOLDEN_APPLE) < 5, "ate a golden apple, " + p.getInventory().countItem(Items.GOLDEN_APPLE) + " left"); next(); } }
            case 8 -> { // sight
                if (s == 1) { off(); srv.execute(() -> { var q = l.players().get(0); srv.getPlayerList().remove(foe); foe.remove(Entity.RemovalReason.KILLED); join(srv, l); base(q, .5, .5); dress(q, Items.ENDER_PEARL); put(3, 14); foe.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET)); foe.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_AXE)); l.players().get(0).connection.send(new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(foe.getId(), List.of(com.mojang.datafixers.util.Pair.of(EquipmentSlot.MAINHAND, foe.getMainHandItem())))); for (int x = -4; x <= 6; x++) for (int y = 0; y < 4; y++) l.setBlockAndUpdate(o.offset(x, y, 10), Blocks.STONE.defaultBlockState()); l.setBlockAndUpdate(o.offset(-3, 0, 12), Blocks.CHEST.defaultBlockState()); l.setBlockAndUpdate(o.offset(0, 1, 12), Blocks.DIAMOND_ORE.defaultBlockState()); l.setBlockAndUpdate(o.offset(1, 1, 12), Blocks.ANCIENT_DEBRIS.defaultBlockState()); for (int i = 0; i < 2; i++) { var z = (i == 0 ? EntityType.HUSK : EntityType.COW).spawn(l, o.offset(-1 - i * 3, 0, 15), MobSpawnType.COMMAND); z.setNoAi(true); } }); for (var v : new net.neoforged.neoforge.common.ModConfigSpec.BooleanValue[]{Duel.PLAYERS, Duel.TAGS, Duel.MOBS, Duel.CHESTS, Duel.DROPS, Duel.ORES, Duel.PATH, Duel.LINES}) Duel.put(v, true); }
                if (s > 5 && s < 120) { p.setYRot(0); p.setXRot(-3); p.getInventory().selected = 0; }
                if (s == 100) { check(DuelSight.ores() >= 2 && DuelSight.chests() >= 1 && DuelSight.drawn >= 6, "sees " + DuelSight.ores() + " ores, " + DuelSight.chests() + " chest, drew " + DuelSight.drawn); ShiftTest.shot("v_sight"); }
                if (s == 120) { DuelSight.free(true); o_.keyUp.setDown(true); y0 = p.getZ(); } if (s == 150) { o_.keyUp.setDown(false); Vec3 c = mc.gameRenderer.getMainCamera().getPosition(); check(DuelSight.free() && Math.abs(p.getZ() - y0) < 0.01 && c.z - y0 > 10, "the camera flew " + (int) (c.z - y0) + " blocks, the body didn't move"); ShiftTest.shot("v_free"); }
                if (s == 155) { DuelSight.free(false); check(mc.getCameraEntity() == p, "and it comes back"); srv.execute(() -> put(300, 300)); next(); } }
            case 9 -> { // edges and bridges
                if (s == 1) { off(); srv.execute(() -> { var q = l.players().get(0); o = o.offset(60, 0, 0); for (int x = -6; x <= 6; x++) for (int z = -8; z <= 0; z++) l.setBlockAndUpdate(o.offset(x, 12, z), Blocks.STONE.defaultBlockState()); q.connection.teleport(o.getX() + .5, o.getY() + 13, o.getZ() - 5.5, 0, 0); dress(q, Items.DIAMOND_SWORD, Items.COBBLESTONE); }); Duel.put(Duel.EDGE, true); }
                if (s > 30 && s < 400) { p.setYRot(0); p.setXRot(20); } if (s == 40) { y0 = p.getY(); o_.keyUp.setDown(true); }
                if (s == 120) { check(p.getY() > y0 - 0.1 && p.getZ() - o.getZ() < 1.4, "stops at the edge, z " + (p.getZ() - o.getZ())); Duel.put(Duel.BRIDGE, true); h0 = DuelMove.placed; }
                if (s == 260) { ShiftTest.shot("v_bridge"); check(p.getY() > y0 - 0.1 && p.getZ() - o.getZ() > 8, "bridged " + (int) (p.getZ() - o.getZ()) + " blocks out, " + (DuelMove.placed - h0) + " placed"); o_.keyUp.setDown(false); o_.keyJump.setDown(true); y0 = p.getY(); }
                if (s == 360) { check(p.getY() > y0 + 3, "went up " + (int) (p.getY() - y0)); o_.keyJump.setDown(false); off(); next(); } }
            case 10 -> { // falls, water, wings
                if (s == 1) { Duel.put(Duel.SOFT, true); srv.execute(() -> { var q = l.players().get(0); q.setHealth(20); q.connection.teleport(o.getX() + 20.5, o.getY() + 40, o.getZ() + .5, 0, 0); for (int x = 30; x < 36; x++) for (int z = -2; z < 20; z++) for (int y = -2; y < 0; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.WATER.defaultBlockState()); }); } if (s == 5) low = 99;
                if (s == 120) { check(p.onGround() && low >= 19, "fell 40 blocks, lowest health " + low); Duel.put(Duel.WATER, true); srv.execute(() -> base(l.players().get(0), 33, 0)); }
                if (s == 140) { p.setYRot(0); o_.keyUp.setDown(true); } if (s == 190) { check(p.getY() > o.getY() - 0.4 && p.getZ() - o.getZ() > 4, "walked over water, y " + (p.getY() - o.getY()) + " z " + (p.getZ() - o.getZ())); o_.keyUp.setDown(false); off(); Duel.put(Duel.WINGS, true); srv.execute(() -> { var q = l.players().get(0); q.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA)); q.connection.teleport(o.getX() + 50.5, o.getY() + 60, o.getZ() + .5, 0, 0); }); }
                if (s == 210) { p.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)); p.startFallFlying(); o_.keyUp.setDown(true); } if (s == 260) y0 = p.getY(); if (s > 210 && s < 330) { p.setYRot(0); p.setXRot(-5); }
                if (s == 310) { check(p.isFallFlying() && p.getY() > y0 - 2 && p.getDeltaMovement().length() > 1, "flies level without rockets, speed " + p.getDeltaMovement().length() + ", height " + (p.getY() - y0)); o_.keyUp.setDown(false); Duel.put(Duel.WINGS, false); srv.execute(() -> { base(l.players().get(0), .5, .5); }); }
                if (s == 340) next(); }
            case 11 -> { // the menu
                if (s == 1) { off(); page("Fight"); } if (s == 20) ShiftTest.shot("v_menu1"); if (s == 25) page("Sight"); if (s == 40) ShiftTest.shot("v_menu2"); if (s == 45) page("Move"); if (s == 60) ShiftTest.shot("v_menu3"); if (s == 65) page("Friends"); if (s == 80) ShiftTest.shot("v_menu4");
                if (s == 90) gateOff(); if (s == 100) ShiftTest.shot("v_menu5"); if (s == 110) { mc.setScreen(null); ShiftTest.done(); phase = 99; } }
            default -> { }
        }
    }
    // ---- a sparring partner that fights back: runs at you, strafes, hits at full charge, blocks between hits when it has a shield
    static int round, mine, theirs, air; static volatile float dealt, taken; static final String[] NAME = {"old, sword", "new, sword", "old, against a shield", "new, against a shield", "new, own shield", "new, cobweb", "new, mace and wind charges", "new, sprint hits only", "new, critical when close", "with the coach"}; static final float[] D = new float[10], T = new float[10]; static boolean live;
    static void kit(ServerPlayer q, boolean shield) { q.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET)); q.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE)); q.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS)); q.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS)); q.setItemSlot(EquipmentSlot.OFFHAND, shield ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY); }
    static void foeTick(ServerPlayer me, boolean shield) {
        for (Object x; (x = ch.outboundMessages().poll()) != null; ) { if (x instanceof net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket m && m.getId() == foe.getId()) foe.setDeltaMovement(m.getXa(), m.getYa(), m.getZa()); }
        float h = foe.getHealth(); if (h < 20) { dealt += 20 - h; foe.setHealth(20); } h = me.getHealth(); if (h < 20) { taken += 20 - h; me.setHealth(20); } me.getFoodData().setFoodLevel(18);
        Vec3 d = me.getEyePosition().subtract(foe.getEyePosition()); float yaw = (float) (net.minecraft.util.Mth.atan2(d.z, d.x) * 57.29578) - 90; foe.setYRot(yaw); foe.setYHeadRot(yaw); foe.setXRot(0);
        Vec3 e = foe.getEyePosition(); var b = me.getBoundingBox(); double g = e.distanceTo(new Vec3(net.minecraft.util.Mth.clamp(e.x, b.minX, b.maxX), net.minecraft.util.Mth.clamp(e.y, b.minY, b.maxY), net.minecraft.util.Mth.clamp(e.z, b.minZ, b.maxZ)));
        boolean block = shield && !foe.getCooldowns().isOnCooldown(Items.SHIELD) && foe.getAttackStrengthScale(0) < 0.8f && g < 5; if (block && !foe.isUsingItem()) foe.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND); if (!block && foe.isUsingItem()) foe.stopUsingItem();
        foe.zza = block ? 0.2f : g > 1.5 ? 1 : 0; foe.xxa = (foe.tickCount / 17 % 2 == 0 ? 0.6f : -0.6f) * (block ? 0.2f : 1); foe.setSprinting(!block && g > 1.5); foe.setJumping(false);
        if (!block && g < 3 && foe.getAttackStrengthScale(0.5f) >= 0.95f) { foe.attack(me); foe.swing(net.minecraft.world.InteractionHand.MAIN_HAND); theirs++; }
        foe.doTick(); if (!foe.onGround()) air++;
    }
    static void spar(int s, net.minecraft.client.player.LocalPlayer p, ServerLevel l) {
        var srv = l.getServer(); int k = s % 700, n = s / 700 + Integer.getInteger("vanta.round", 0); if (n >= NAME.length) { if (phase == 20) { for (int i = 0; i < NAME.length; i++) ShiftTest.log("spar " + NAME[i] + ": gave " + D[i] + ", took " + T[i]);
            check(D[1] / Math.max(1, T[1]) > 1.5f * D[0] / Math.max(1, T[0]), "the new way trades better: " + D[1] + ":" + T[1] + " against " + D[0] + ":" + T[0]); check(D[3] / Math.max(1, T[3]) > D[2] / Math.max(1, T[2]), "and against a shield: " + D[3] + ":" + T[3] + " against " + D[2] + ":" + T[2]); off(); ShiftTest.done(); phase = 99; } return; }
        boolean sh = n == 2 || n == 3; if (k == 2) { Duel.put(Duel.COACH, n == NAME.length - 1); Coach.reset(); }
        if (k == 1) { live = false; Duel.put(Duel.WHO, Duel.Who.OFF); srv.execute(() -> { var me = l.players().stream().filter(q -> q != foe).findFirst().get(); for (BlockPos q : BlockPos.betweenClosed(o.offset(-30, 0, -30), o.offset(30, 2, 30))) if (!l.getBlockState(q).isAir()) l.setBlockAndUpdate(q, Blocks.AIR.defaultBlockState());
            Item[] hot = n == 3 ? new Item[]{Items.DIAMOND_SWORD, Items.DIAMOND_AXE} : n == 2 ? new Item[]{Items.DIAMOND_SWORD, Items.DIAMOND_AXE} : n == 5 ? new Item[]{Items.DIAMOND_SWORD, Items.COBWEB} : n == 6 ? new Item[]{Items.DIAMOND_SWORD, Items.MACE, Items.WIND_CHARGE} : new Item[]{Items.DIAMOND_SWORD};
            dress(me, hot); kit(me, n == 4); base(me, .5, .5); put(0.5, 7); dress(foe, Items.DIAMOND_SWORD); kit(foe, sh); foe.getInventory().selected = 0; foe.setDeltaMovement(Vec3.ZERO); foe.setOnGround(true); }); }
        if (k == 40) { Duel.put(Duel.TECH, n != 0 && n != 2); DuelTech.style = n == 7 ? 0 : n == 8 ? 1 : 2; Duel.put(Duel.CHASE, true); Duel.put(Duel.WHO, Duel.Who.ALL); dealt = taken = 0; mine = Duel.hits; theirs = 0; live = true; DuelTech.log = true; ShiftTest.log("spar starts: " + NAME[n]); }
        if (live && k > 40 && k < 660) srv.execute(() -> { var me = l.players().stream().filter(q -> q != foe).findFirst().get(); if (me.isAlive()) foeTick(me, sh); });
        if (k == 200 || k == 207 || k == 214) ShiftTest.shot("spar_" + n + "_" + k);
        if (k == 660) { live = false; D[n] = dealt; T[n] = taken; ShiftTest.log("spar " + NAME[n] + ": gave " + dealt + " in " + (Duel.hits - mine) + " hits, took " + taken + " in " + theirs + " swings; sprint " + DuelTech.sprints + " crit " + Duel.crits + " upper " + DuelTech.ups + " breaks " + DuelTech.breaks + " blocks " + DuelTech.blocks + " resets " + DuelTech.resets + " webs " + DuelTech.webs + " smashes " + DuelTech.smashes + " from " + DuelTech.fell + " lost " + DuelTech.lost + " techcrits " + DuelTech.crits); Duel.put(Duel.WHO, Duel.Who.OFF); }
    }
    static void gateOff() { Parts.gate = () -> "This part only works on servers that are yours, so nobody gets cheated on and your account doesn't get banned."; page("Fight"); }
    static void page(String s) { MenuScreen.part = s; MenuScreen.show("pvp"); Minecraft.getInstance().setScreen(new MenuScreen(null)); }
    static void suit(ServerPlayer q) { ItemStack[] a = {new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS)}; for (var x : a) { x.enchant(PackTest.sv(net.minecraft.world.item.enchantment.Enchantments.BLAST_PROTECTION), 4); q.setItemSlot(Port.slot(x), x); } }
}
