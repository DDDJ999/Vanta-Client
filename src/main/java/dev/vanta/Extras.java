package dev.vanta;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.*;
import net.neoforged.fml.ModList;

/** Other mods put to use: FTB Ultimine for whole veins, Artifacts for the double jump and things to wear. Each only when it's installed. */
final class Extras {
    static boolean ultimine() { return ModList.get().isLoaded("ftbultimine"); }
    static boolean artifacts() { return ModList.get().isLoaded("artifacts"); }

    // ---------------------------------------------------------------- FTB Ultimine

    private static KeyMapping key; private static boolean looked, holding; private static Set<Block> list = Set.of(); static int veins;
    /** Holds Ultimine's key while the next thing to break is on the list. */
    static void tick(LocalPlayer p, boolean bot) {
        if (!looked) { looked = true; if (ultimine()) try { key = (KeyMapping) Class.forName("dev.ftb.mods.ftbultimine.client.FTBUltimineClient").getField("keyBindUltimine").get(null); } catch (ReflectiveOperationException | LinkageError e) { RunLog.add("I can't use this version of FTB Ultimine: " + e.getClass().getSimpleName()); } }
        if (key == null) return;
        boolean now = bot && Fighter.ULTIMINE.get() && vein(p);
        if (now) { if (!holding) veins++; holding = true; key.setDown(true); } else if (holding) { holding = false; key.setDown(false); }
    }
    static boolean holding() { return holding; }
    private static boolean vein(LocalPlayer p) {
        if (!Shift.on || Shift.loot && !Shift.craft || Shift.state != Shift.State.WORK || Fighter.fighting || p.getFoodData().getFoodLevel() < 8) return false;
        ItemStack s = p.getMainHandItem(); if (s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() < 90) return false; // a vein could use it up
        if (p.tickCount % 20 == 0 || list.isEmpty()) list = new HashSet<>(Gear.blocks(Shift.list()));
        BlockPos b = Dig.digging(); if (b == null && Minecraft.getInstance().hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) b = h.getBlockPos();
        if (b == null) return false; Block k = p.level().getBlockState(b).getBlock(); if (!list.contains(k)) return false;
        return Places.ore(k) || !Home.set() || !Home.spot().near(p, 48); // logs and stone close to home may be somebody's house
    }

    // ---------------------------------------------------------------- Cloud in a Bottle

    private static boolean jumped; private static Object cloud; private static Method worn, hop, send; private static Constructor<?> packet; private static boolean asked;
    private static void find() {
        asked = true; if (!artifacts()) return;
        try {
            Object ability = ((java.util.function.Supplier<?>) Class.forName("artifacts.registry.ModDataComponents").getField("DOUBLE_JUMP").get(null)).get();
            worn = Class.forName("artifacts.equipment.EquipmentHelper").getMethod("hasAbilityActive", net.minecraft.core.component.DataComponentType.class, net.minecraft.world.entity.LivingEntity.class, boolean.class);
            hop = Class.forName("artifacts.component.ability.DoubleJump").getMethod("jump", net.minecraft.world.entity.player.Player.class);
            send = Class.forName("artifacts.network.NetworkHandler").getMethod("sendToServer", net.minecraft.network.protocol.common.custom.CustomPacketPayload.class); packet = Class.forName("artifacts.network.DoubleJumpPacket").getConstructor();
            cloud = ability;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { RunLog.add("I can't use this version of Artifacts: " + e); cloud = null; }
    }
    static void landed() { jumped = false; }
    static boolean canJump(LocalPlayer p) { if (!asked) find(); if (cloud == null || jumped || !Fighter.CLOUD.get()) return false; try { return (Boolean) worn.invoke(null, cloud, p, true); } catch (ReflectiveOperationException e) { cloud = null; return false; } }
    /** The mod's own double jump, told to the server the way the mod does it. */
    static boolean jump(LocalPlayer p) {
        if (!canJump(p)) return false; jumped = true;
        try { send.invoke(null, packet.newInstance()); hop.invoke(null, p); p.fallDistance = 0; jumps++; return true; } catch (ReflectiveOperationException | RuntimeException e) { cloud = null; return false; }
    }
    static int jumps;

    // ---------------------------------------------------------------- things to wear

    /** What helps while working, the best for each place first. Only goes into empty places. */
    private static final List<String> GOOD = List.of("pickaxe_heater", "digging_claws", "power_glove", "cloud_in_a_bottle", "crystal_heart", "obsidian_skull", "universal_attractor", "antidote_vessel", "lucky_scarf", "cross_necklace", "bunny_hoppers", "running_shoes", "steadfast_spikes", "kitty_slippers", "superstitious_hat", "night_vision_goggles", "snorkel", "feral_claws", "golden_hook", "vampiric_glove", "panic_necklace", "shock_pendant", "flame_pendant", "thorn_pendant", "helium_flamingo", "aqua_dashers", "flippers", "snowshoes", "villager_hat", "onion_ring");
    private static final Map<Item, Integer> tried = new HashMap<>(); private static int step, back = -1, was; private static Item now;
    private static List<Item> good; private static List<Item> good() { if (good == null) { List<Item> l = new ArrayList<>(); for (String g : GOOD) { Item i = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("artifacts", g)); if (i != Items.AIR) l.add(i); } good = l; } return good; }
    /** Worth putting on, not worn yet, and there's a place for it. bag = asks about one that's in the bag already. */
    static boolean wants(LocalPlayer p, ItemStack s, boolean bag) {
        if (!artifacts() || !Fighter.WEAR.get() || !BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("artifacts") || !good().contains(s.getItem()) || tried.getOrDefault(s.getItem(), 0) >= 1) return false;
        return p.getInventory().countItem(s.getItem()) <= (bag ? 1 : 0) && room(p, s.getItem()) && (bag || better(p, s.getItem()));
    }
    /** Nothing in the bag that goes before it into the same last place */
    private static boolean better(LocalPlayer p, Item i) { for (Item g : good()) { if (g == i) return true; if (p.getInventory().countItem(g) > 0 && Objects.equals(slot(g), slot(i)) && free(p, slot(i)) <= 1) return false; } return true; }
    private static final String[] PLACES = {"hands", "head", "necklace", "feet", "belt"};
    private static String slot(Item i) { ItemStack s = new ItemStack(i); for (String x : PLACES) if (s.is(net.minecraft.tags.ItemTags.create(ResourceLocation.fromNamespaceAndPath("curios", x)))) return x; return null; }
    private static Method inventory, curios, stacks; private static boolean lost;
    /** The Curios places of this kind, or null when that can't be found out */
    private static net.neoforged.neoforge.items.IItemHandler places(LocalPlayer p, String kind) {
        if (lost || kind == null) return null;
        try {
            if (inventory == null) { inventory = Class.forName("top.theillusivec4.curios.api.CuriosApi").getMethod("getCuriosInventory", net.minecraft.world.entity.LivingEntity.class); curios = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler").getMethod("getCurios"); stacks = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler").getMethod("getStacks"); }
            Object h = ((java.util.Optional<?>) inventory.invoke(null, p)).orElse(null); Object x = h == null ? null : ((Map<?, ?>) curios.invoke(h)).get(kind);
            return x == null ? null : (net.neoforged.neoforge.items.IItemHandler) stacks.invoke(x);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { lost = true; RunLog.add("I can't look into the Curios places: " + e); return null; }
    }
    private static int free(LocalPlayer p, String kind) { var h = places(p, kind); if (h == null) return 0; int n = 0; for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).isEmpty()) n++; return n; }
    /** What's in the Curios places of this kind */
    static List<ItemStack> worn(LocalPlayer p, String kind) { if (!ModList.get().isLoaded("curios")) return List.of(); var h = places(p, kind); List<ItemStack> l = new ArrayList<>(); if (h != null) for (int i = 0; i < h.getSlots(); i++) l.add(h.getStackInSlot(i)); return l; }
    /** An empty place, and not one of these on already. When Curios can't be asked, trying is fine: once each. */
    private static boolean room(LocalPlayer p, Item i) { String k = slot(i); var h = places(p, k); if (h == null) return lost; for (int n = 0; n < h.getSlots(); n++) if (h.getStackInSlot(n).is(i)) return false; return free(p, k) > 0; }
    private static Item heat; private static int heatAt = -99; private static boolean hot;
    /** Wearing the Pickaxe Heater: ores come out of the rock as ingots. */
    static boolean heater(LocalPlayer p) {
        if (!artifacts()) return false; if (Math.abs(p.tickCount - heatAt) < 40) return hot; heatAt = p.tickCount;
        if (heat == null) heat = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("artifacts", "pickaxe_heater")); hot = false; var h = heat == Items.AIR ? null : places(p, "hands"); if (h != null) for (int i = 0; i < h.getSlots(); i++) hot |= h.getStackInSlot(i).is(heat); return hot;
    }
    static void reset() { tried.clear(); now = null; back = -1; step = 0; }
    /** Puts on one thing from the bag. True while it's at it. */
    static boolean wear(LocalPlayer p) {
        if (now == null) {
            if (p.tickCount % 60 != 0 || !artifacts() || !Fighter.WEAR.get() || !Gear.handsFree(p) || Dig.digging() != null) return false;
            for (String g : GOOD) { Item i = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("artifacts", g)); if (i == Items.AIR || tried.getOrDefault(i, 0) >= 1 || p.getInventory().countItem(i) == 0 || !room(p, i)) continue; now = i; break; }
            if (now == null) return false; tried.merge(now, 1, Integer::sum); step = 0; back = -1; was = p.getInventory().selected;
        }
        if (!Gear.handsFree(p) || ++step > 40) { done(p); return false; }
        if (step % 4 != 1) return true;
        int at = -1; for (int i = 0; i < 36 && at < 0; i++) if (p.getInventory().getItem(i).is(now)) at = i;
        if (at < 0) { RunLog.add("Put on " + Craft.name(now)); done(p); return true; }
        if (step > 12) { done(p); return false; } // no free place for it
        if (at >= 9) { back = at; Gear.click(p, p.inventoryMenu, at, 8, ClickType.SWAP); return true; }
        if (p.getInventory().selected != at) { p.getInventory().selected = at; return true; }
        Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND); return true;
    }
    private static void done(LocalPlayer p) { if (back >= 9 && Gear.handsFree(p)) Gear.click(p, p.inventoryMenu, back, 8, ClickType.SWAP); p.getInventory().selected = was; now = null; back = -1; }
}
