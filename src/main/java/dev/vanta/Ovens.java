package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;

/** Knows its way around furnaces: the ordinary one, and those from Iron Furnaces, with or without the factory augment. */
final class Ovens {
    /** What the open furnace looks like. fuel = its slot, or -1 when it runs on power. ticks = a guess per item, on the slow side. */
    record Look(boolean ok, String why, int[] in, int fuel, int[] out, RecipeType<? extends AbstractCookingRecipe> type, int ticks) {
        /** Can it smelt this? A furnace with a blasting or smoking augment only does its own sort. */
        boolean cooks(LocalPlayer p, Item i) { return ok && p.level().getRecipeManager().getRecipeFor(type, new SingleRecipeInput(new ItemStack(i)), p.level()).isPresent(); }
        boolean empty(AbstractContainerMenu m) { for (int s : in) if (m.getSlot(s).hasItem()) return false; for (int s : out) if (m.getSlot(s).hasItem()) return false; return true; }
    }
    private static final Look NO = new Look(false, "not a furnace", new int[0], -1, new int[0], RecipeType.SMELTING, 200);
    private static final Map<Block, Boolean> kinds = new HashMap<>();
    static boolean is(Block b) {
        if (b instanceof FurnaceBlock) return true;
        return kinds.computeIfAbsent(b, k -> { for (Class<?> c = k.getClass(); c != null; c = c.getSuperclass()) if (c.getName().equals("ironfurnaces.blocks.furnaces.BlockIronFurnaceBase")) return true; return false; });
    }
    /** Furnaces seen to run on power, so nobody brings coal for them */
    private static final Map<BlockPos, Integer> powered = new HashMap<>();
    static int columns(BlockPos b) { return powered.getOrDefault(b, 1); }
    static boolean needsFuel(Collection<BlockPos> l) { for (BlockPos b : l) if (!powered.containsKey(b)) return true; return l.isEmpty(); }
    static void forget() { powered.clear(); }

    /** A slot of the player's bag. Iron Furnaces wraps the inventory in its own way, so there it goes by the place in the screen. */
    static boolean bag(LocalPlayer p, AbstractContainerMenu m, Slot q) { return q.container == p.getInventory() || m.getClass().getName().startsWith("ironfurnaces.container.furnaces.") && q.index >= m.slots.size() - 36; }
    private static Object ask(Object o, String m) { try { return o.getClass().getMethod(m).invoke(o); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return null; } }
    private static String augment(AbstractContainerMenu m, int slot) { return m.getSlot(slot).hasItem() ? m.getSlot(slot).getItem().getItem().getClass().getSimpleName() : ""; }
    static Look look(AbstractContainerMenu m, BlockPos at) {
        if (m instanceof FurnaceMenu) { powered.remove(at); return new Look(true, "", new int[]{0}, 1, new int[]{2}, RecipeType.SMELTING, 200); }
        if (!m.getClass().getName().startsWith("ironfurnaces.container.furnaces.") || m.slots.size() < 55) return NO;
        // slots: 0 in, 1 fuel, 2 out, 3 to 5 augments, 6 generator, 7 to 12 factory in, 13 to 18 factory out
        String red = augment(m, 3), blue = augment(m, 5);
        RecipeType<? extends AbstractCookingRecipe> type = red.contains("Blasting") ? RecipeType.BLASTING : red.contains("Smoking") ? RecipeType.SMOKING : RecipeType.SMELTING;
        if (blue.contains("Generator")) return new Look(false, "it makes power", new int[0], -1, new int[0], type, 200);
        if (!blue.contains("Factory")) { powered.remove(at); return new Look(true, "", new int[]{0}, 1, new int[]{2}, type, 200); }
        int tier = ask(m, "getTier") instanceof Integer i ? i : 0, power = ask(m, "getEnergy") instanceof Integer i ? i : 0, from = tier <= 0 ? 9 : tier == 1 ? 8 : 7, n = tier <= 0 ? 2 : tier == 1 ? 4 : 6;
        int[] in = new int[n], out = new int[n]; for (int k = 0; k < n; k++) { in[k] = from + k; out[k] = from + k + 6; }
        powered.put(at.immutable(), n);
        return new Look(power > 0, power > 0 ? "" : "it has no power", in, -1, out, type, 200);
    }
}
