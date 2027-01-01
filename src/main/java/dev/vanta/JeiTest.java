package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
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

/** Developer test: the button on JEI's recipe page ("jei", with the library jei). */
@net.neoforged.fml.common.EventBusSubscriber(modid = "vanta", value = Dist.CLIENT)
public class JeiTest {
    static int t = -1, phase, at; static boolean made; static BlockPos o; static Object runtime;
    static void check(boolean b, String s) { FightTest.check(b, s); }
    static net.minecraft.server.level.ServerLevel l() { return Minecraft.getInstance().getSingleplayerServer().overworld(); }
    static ChestBlockEntity box() { return (ChestBlockEntity) l().getChunkAt(o.offset(3, 0, 0)).getBlockEntity(o.offset(3, 0, 0)); }
    static void open(Item i) throws Exception { // what a click on an item does, by JEI's own way in
        Class<?> in = Class.forName("mezz.jei.common.Internal"); Object rt = in.getMethod("getJeiRuntime").invoke(null); Class<?> api = Class.forName("mezz.jei.api.runtime.IJeiRuntime"); Object gui = api.getMethod("getRecipesGui").invoke(rt), help = api.getMethod("getJeiHelpers").invoke(rt);
        Object ff = Class.forName("mezz.jei.api.helpers.IJeiHelpers").getMethod("getFocusFactory").invoke(help); Object type = Class.forName("mezz.jei.api.constants.VanillaTypes").getField("ITEM_STACK").get(null); Class<?> role = Class.forName("mezz.jei.api.recipe.RecipeIngredientRole");
        Object f = Class.forName("mezz.jei.api.recipe.IFocusFactory").getMethod("createFocus", role, Class.forName("mezz.jei.api.ingredients.IIngredientType"), Object.class).invoke(ff, role.getField("OUTPUT").get(null), type, new ItemStack(i));
        Class.forName("mezz.jei.api.runtime.IRecipesGui").getMethod("show", List.class).invoke(gui, List.of(f)); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!ShiftTest.KIND.equals("jei")) return; Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { if (!made && mc.getOverlay() == null && mc.screen != null) { made = true; mc.options.renderDistance().set(5); mc.createWorldOpenFlows().createFreshLevel("j" + System.currentTimeMillis(), new LevelSettings("j", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen()); } return; }
        var p = mc.player; if (p == null) return; t++; at++; if (t % 200 == 0) ShiftTest.log("t=" + t + " phase " + phase + " " + Shift.describe() + " " + Craft.result);
        try { switch (phase) {
            case 0 -> {
                if (at == 20) mc.getSingleplayerServer().execute(() -> { o = l().players().get(0).blockPosition(); l().setBlockAndUpdate(o.offset(3, 0, 0), Blocks.CHEST.defaultBlockState()); l().setBlockAndUpdate(o.offset(-2, 0, 2), Blocks.CRAFTING_TABLE.defaultBlockState()); box().setItem(0, new ItemStack(Items.BAMBOO, 8)); box().setItem(1, new ItemStack(Items.OAK_PLANKS, 16)); });
                if (at == 60) { Home.here(p); Fighter.put(Fighter.CHESTS, List.of(new Home.Chest(o.offset(3, 0, 0), Direction.WEST, o).write())); for (var x : List.of(Fighter.NEARBY, Fighter.SUGGEST, Fighter.GEAR, Fighter.KIT, Fighter.SMITH, Fighter.MELT)) Fighter.put(x, false); }
                if (at >= 160 && Craft.ready() && Craft.pricedIn >= 0) { open(Items.NETHERITE_PICKAXE); phase = 1; at = 0; } }
            case 1 -> { if (at == 30) { ShiftTest.shot("jei_smithing"); check(Jei.shown() == 0, "nothing on the anvil page: " + Jei.shown()); mc.setScreen(null); open(Items.STICK); }
                if (at == 60) { ShiftTest.shot("jei_sticks"); check(Jei.shown() >= 2, "a button on each way to make sticks: " + Jei.shown());
                    var f = Jei.class.getDeclaredField("spots"); f.setAccessible(true); double x = 0, y = 0; for (Object s : (List<?>) f.get(null)) if (s.toString().contains("bamboo")) { var a = s.getClass().getDeclaredMethod("x"); var b = s.getClass().getDeclaredMethod("y"); a.setAccessible(true); b.setAccessible(true); x = (int) a.invoke(s) + 5; y = (int) b.invoke(s) + 5; }
                    check(x > 0, "the bamboo one is there"); net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(mc.screen, x, y, 0); }
                if (at == 80) { ShiftTest.shot("jei_make"); check(mc.screen instanceof MenuScreen && Craft.picked.containsKey(Items.STICK), "opens the page to make it, with that recipe"); mc.setScreen(null); Craft.order(Items.STICK, 2); Shift.startCraft(); phase = 2; at = 0; } }
            case 2 -> { if (at > 60 && !Shift.on || at > 1600) { check(box().countItem(Items.BAMBOO) == 4 && box().countItem(Items.OAK_PLANKS) == 16, "sticks from bamboo and not from planks: " + box().countItem(Items.BAMBOO) + " bamboo, " + box().countItem(Items.OAK_PLANKS) + " planks, " + Craft.result); check(Craft.picked.isEmpty() && Report.crashes == 0, "and that's over with the order"); phase = 4; at = 0; } }
            case 4 -> { // the Home button, 25 blocks away
                if (at == 20) mc.getSingleplayerServer().execute(() -> { var q = l().players().get(0); q.connection.teleport(o.getX() + 25.5, o.getY(), o.getZ() + .5, 0, 0); });
                if (at == 60) { check(p.blockPosition().distManhattan(o) > 20, "25 blocks from home"); Shift.comeHome(); }
                if (at == 200) { check(Home.spot().near(p, 6), "Home brings me there: " + p.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(Home.spot().pos()))); ShiftTest.done(); phase = 3; } }
            default -> { }
        } } catch (Exception x) { check(false, "" + x); x.printStackTrace(); ShiftTest.done(); phase = 3; }
    }
}
