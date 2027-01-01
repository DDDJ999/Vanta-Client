package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

/** Developer test: totem, eating and guarding while nothing is running ("safe"). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class SafeTest {
    static int t = -1, phase = 0, at = 0; static boolean made; static Zombie z; static net.minecraft.world.phys.Vec3 stood;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static ServerPlayer sp() { return l().players().get(0); }
    static void run(Runnable r) { Minecraft.getInstance().getSingleplayerServer().execute(r); }
    static void next() { phase++; at = 0; }
    static ItemStack is(Item i, int n) { return new ItemStack(i, n); }
    /** Everything out of the bag, these in these slots (40 = off hand), and this hurt and hungry */
    static void set(float health, int food, Object... slotAndStack) {
        run(() -> { var v = sp().getInventory(); v.clearContent(); for (int i = 0; i < slotAndStack.length; i += 2) v.setItem((Integer) slotAndStack[i], (ItemStack) slotAndStack[i + 1]); sp().removeAllEffects(); sp().setHealth(health); sp().getFoodData().setFoodLevel(food); sp().getFoodData().setSaturation(0); sp().invulnerableTime = 0; sp().inventoryMenu.broadcastFullState(); });
        Minecraft.getInstance().player.getInventory().selected = 1; Fighter.unguard();
    }
    static void regen(boolean on) { run(() -> l().getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(on, l().getServer())); }
    static boolean totem() { return sp().getOffhandItem().is(Items.TOTEM_OF_UNDYING); }
    static void hurt(float n) { run(() -> { sp().invulnerableTime = 0; sp().hurt(sp().damageSources().generic(), n); }); }
    static void zombie() { run(() -> { z = EntityType.ZOMBIE.create(l()); z.moveTo(sp().getX() + 2, sp().getY(), sp().getZ()); z.setPersistenceRequired(); l().addFreshEntity(z); }); }
    static int w() { return Minecraft.getInstance().options.keyUp.getKey().getValue(); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("safe")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(6); mc.options.pauseOnLostFocus = false;
            mc.createWorldOpenFlows().createFreshLevel("sa" + System.currentTimeMillis(), new LevelSettings("sa", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; mc.getToasts().clear();
        if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " health " + p.getHealth() + " food " + p.getFoodData().getFoodLevel() + " " + Fighter.debug());
        try { switch (phase) {
            case 0 -> { if (at == 40) { for (var c : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.TEAM, Fighter.LOGOUT, Fighter.SELF)) Fighter.put(c, false); Fighter.put(Fighter.TOTEM, true); Fighter.put(Fighter.EAT, true); Fighter.put(Fighter.MODE, Fighter.Mode.ON);
                    run(() -> { var g = l().getGameRules(); var s = l().getServer(); g.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s); g.getRule(GameRules.RULE_DAYLIGHT).set(false, s); g.getRule(GameRules.RULE_KEEPINVENTORY).set(true, s); l().setDayTime(18000); for (var m : l().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, sp().getBoundingBox().inflate(100))) m.discard(); }); regen(false); }
                if (at == 80) { if (mc.screen != null) mc.setScreen(null); next(); } }
            case 1 -> { // nothing running, mode On, totem in the hotbar
                if (at == 2) set(6, 20, 2, is(Items.TOTEM_OF_UNDYING, 1), 1, is(Items.IRON_SWORD, 1));
                if (at == 60) { check(!Shift.on && totem() && sp().getInventory().getItem(2).isEmpty(), "LIVE-01 a totem from the hotbar while idle"); hurt(100); }
                if (at == 80) { check(p.isAlive() && sp().getHealth() > 0 && !totem(), "LIVE-01 and it survives a deadly hit: " + sp().getHealth()); next(); }
            }
            case 2 -> { // from the bag, with a shield in the way
                if (at == 2) set(6, 20, 20, is(Items.TOTEM_OF_UNDYING, 1), 40, is(Items.SHIELD, 1));
                if (at == 60) { check(totem() && sp().getInventory().countItem(Items.SHIELD) == 1, "LIVE-01 a totem from the bag, the shield is kept"); hurt(100); }
                if (at == 80) { check(sp().getHealth() > 0, "LIVE-01 and that one works as well"); next(); }
            }
            case 3 -> { // off means off, and in Auto nothing happens while the player is just standing there
                if (at == 2) { Fighter.put(Fighter.MODE, Fighter.Mode.OFF); set(6, 16, 2, is(Items.TOTEM_OF_UNDYING, 1), 4, is(Items.COOKED_BEEF, 16)); }
                if (at == 150) { check(!totem() && sp().getInventory().countItem(Items.COOKED_BEEF) == 16, "Off: no totem and no eating"); Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); }
                if (at == 300) { check(!totem() && sp().getInventory().countItem(Items.COOKED_BEEF) == 16, "Auto with nothing running: the same"); next(); }
            }
            case 4 -> { // eats and gets better
                if (at == 2) { regen(true); Fighter.put(Fighter.MODE, Fighter.Mode.ON); set(6, 16, 1, is(Items.IRON_SWORD, 1), 4, is(Items.COOKED_BEEF, 16), 5, is(Items.GOLDEN_APPLE, 1)); }
                if (at == 200) { int n = sp().getInventory().countItem(Items.COOKED_BEEF); check(n < 16 && n >= 14 && sp().getFoodData().getFoodLevel() >= 18, "LIVE-02 eats at 6 health while idle: " + n + " steaks left, food " + sp().getFoodData().getFoodLevel()); check(p.getInventory().selected == 1 && !Eater.eating, "LIVE-02 the sword is back in its hand"); check(sp().getInventory().countItem(Items.GOLDEN_APPLE) == 1, "LIVE-02 the golden apple is kept"); }
                if (at == 400) { check(sp().getHealth() > 7, "LIVE-02 and it heals: " + sp().getHealth()); next(); }
            }
            case 5 -> { // the player is walking around
                if (at == 2) { regen(false); set(12, 16, 4, is(Items.COOKED_BEEF, 16)); Fighter.key(w(), 0, -1, 1); }
                if (at == 120) { check(sp().getInventory().countItem(Items.COOKED_BEEF) == 16 && p.getInventory().selected == 1, "doesn't take over while the player is playing"); Fighter.key(w(), 0, -1, 0); }
                if (at == 300) { check(sp().getInventory().countItem(Items.COOKED_BEEF) < 16, "eats once the player lets go"); next(); }
            }
            case 6 -> { // stopped in Auto with something near
                if (at == 2) { Fighter.put(Fighter.MODE, Fighter.Mode.AUTO); Fighter.put(Fighter.MINE, List.of("minecraft:coal_ore")); set(11, 16, 0, is(Items.IRON_PICKAXE, 1), 1, is(Items.DIAMOND_SWORD, 1), 3, is(Items.TOTEM_OF_UNDYING, 1), 4, is(Items.COOKED_BEEF, 16)); }
                if (at == 12) Home.here(p); if (at == 20) { Shift.start(); ShiftTest.log("on: " + Shift.on); }
                if (at == 40) { check(Shift.on, "working"); Shift.stop("Stopped."); check(Fighter.guarding(), "LIVE-08 Stop leaves the guard on"); }
                if (at == 60) { stood = p.position(); zombie(); }
                if (at == 260) { check(z.isDeadOrDying() || z.isRemoved(), "LIVE-08 kills the zombie after Stop: " + z.getHealth()); check(!BaritoneLink.working() && !Shift.on && p.position().distanceTo(stood) < 6, "LIVE-08 without going anywhere: " + p.position().distanceTo(stood)); check(totem(), "LIVE-08 with a totem"); }
                if (at == 500) check(sp().getInventory().countItem(Items.COOKED_BEEF) < 16, "LIVE-08 and eats");
                if (at == 700) { check(!Fighter.guarding(), "LIVE-08 after half a minute it's over"); zombie(); }
                if (at == 740) { check(z.getHealth() >= 20, "LIVE-08 and then it leaves the fighting to the player"); run(() -> z.discard());
                    Fighter.guardOn(); check(Fighter.guarding(), "guards again"); Shift.stop("Stopped."); check(!Fighter.guarding(), "Stop once more ends it");
                    Fighter.guardOn(); Fighter.key(w(), 0, -1, 1); Fighter.key(w(), 0, -1, 0); check(!Fighter.guarding(), "so does taking a step");
                    Fighter.guardOn(); Fighter.put(Fighter.MODE, Fighter.Mode.OFF); check(!Fighter.guarding(), "and so does Off"); Fighter.guardOn(); check(!Fighter.guarding(), "Off never guards"); }
                if (at == 760) { check(Report.crashes == 0, "no bugs"); ShiftTest.done(); phase = 99; }
            }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 99; }
    }
}
