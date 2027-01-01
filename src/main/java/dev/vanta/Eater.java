package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.*;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;

/** Eats when hungry or hurt, and moves a totem to the off hand when health gets low. */
final class Eater {
    static boolean eating;
    private static int time, cooldown, oldSlot, slot0;
    /** Nothing is going on: ordinary food will do, golden apples stay where they are */
    static boolean calm;
    private static boolean warned;

    static boolean wants(LocalPlayer p) {
        if (eating) return true;
        if (!Fighter.EAT.get()) return false;
        if (gold(p)) return true; // also with a full stomach, and without waiting
        if (cooldown > 0) { cooldown--; return false; }
        int food = p.getFoodData().getFoodLevel();
        boolean top = !calm && Shift.state == Shift.State.HOME && (food < 15 || p.getHealth() < p.getMaxHealth()); // fill right up before going back out
        if (food > 19 || !top && food > 14 && p.getHealth() >= p.getMaxHealth() * 0.7f) { warned = false; return false; }
        if (find(p) >= 0) return true;
        if (food <= 14 && !warned && Hunger.cakes(p) == 0) { warned = true; Fighter.say("You're hungry and I can't find safe food."); }
        cooldown = 100;
        return false;
    }

    /** Badly hurt, with a golden apple to spare and none at work yet. */
    private static boolean gold(LocalPlayer p) {
        if (calm || p.getHealth() >= p.getMaxHealth() * 0.5f || p.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION)) return false;
        int i = find(p); return i >= 0 && (p.getInventory().getItem(i).is(Items.GOLDEN_APPLE) || p.getInventory().getItem(i).is(Items.ENCHANTED_GOLDEN_APPLE));
    }
    static void tick(LocalPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        if (!eating) {
            int slot = find(p);
            if (slot < 0) { cooldown = 100; return; }
            oldSlot = p.getInventory().selected;
            if (slot >= 9) { // bring it to the hotbar, into an empty space if there is one
                int to = 8;
                for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).isEmpty()) { to = i; break; }
                mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, slot, to, ClickType.SWAP, p);
                slot = to;
            }
            p.getInventory().selected = slot0 = slot;
            eating = true;
            time = 0;
            return;
        }
        time++;
        if (time == 2) mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        if (time >= 2) mc.options.keyUse.setDown(true);
        if (time > 4 && !p.isUsingItem() || time > 120) stop(p);
    }

    static void stop(LocalPlayer p) {
        if (!eating) return;
        eating = false;
        cooldown = 10;
        Minecraft.getInstance().options.keyUse.setDown(false);
        if (p != null) {
            if (p.isUsingItem()) Minecraft.getInstance().gameMode.releaseUsingItem(p);
            if (p.getInventory().selected == slot0) p.getInventory().selected = oldSlot; // unless the player picked something else meanwhile
        }
    }

    /** Edible, and does nothing bad or surprising. */
    static boolean safe(LocalPlayer p, ItemStack s) {
        if (s.isEmpty() || !Port.edible(s) || s.is(Items.CHORUS_FRUIT) || s.is(Items.SUSPICIOUS_STEW)) return false;
        if (Hunt.wanted(s) && p.getFoodData().getFoodLevel() > 8) return false; // starving next to a bag of beef helps nobody
        FoodProperties f = s.getFoodProperties(p);
        if (f == null) return false;
        if (p.getFoodData().getFoodLevel() <= 6 && (s.is(Items.ROTTEN_FLESH) || s.is(Items.CHICKEN))) return true; // better than nothing at all
        for (var e : f.effects()) if (e.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL) return false;
        return true;
    }

    static boolean has(LocalPlayer p) { return find(p) >= 0; }
    /** Inventory slot of the best safe food, hotbar first. Saves golden apples for emergencies. */
    private static int find(LocalPlayer p) {
        int best = -1;
        double top = 0;
        boolean hurt = p.getHealth() < p.getMaxHealth() * 0.5f;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!safe(p, s)) continue;
            FoodProperties f = s.getFoodProperties(p);
            if (!p.canEat(f.canAlwaysEat())) continue;
            boolean gold = s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE);
            if (gold && (!hurt || calm)) continue;
            double v = s.is(Items.ROTTEN_FLESH) || s.is(Items.CHICKEN) ? 0.1 : (gold ? s.is(Items.GOLDEN_APPLE) ? 100 : 90 : f.nutrition() + f.saturation()) + (i < 9 ? 3 : 0);
            if (v > top) { top = v; best = i; }
        }
        return best;
    }

    private static long clicked; private static boolean told; private static int held;
    /** One click a second at most: the server may put it back, and then it's tried again. */
    static void totem(LocalPlayer p) {
        if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) { if (++held > 40) told = false; return; } // it's really there. When it's used up, the next one is news again
        held = 0; if (p.getHealth() > p.getMaxHealth() * 0.6f) { told = false; return; }
        Minecraft mc = Minecraft.getInstance(); long now = System.currentTimeMillis();
        if (!Fighter.TOTEM.get() || now - clicked < 1000 || mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen || !Gear.handsFree(p)) return;
        for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) {
            clicked = now; mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i < 9 ? i + 36 : i, 40, ClickType.SWAP, p);
            if (!told) { told = true; Fighter.say("Low health, so I put a totem in your off hand."); }
            return;
        }
    }
}
