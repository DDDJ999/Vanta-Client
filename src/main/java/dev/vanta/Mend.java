package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

/** Puts two worn tools of the same kind together in the small crafting grid: what's left of both, plus 5%. Used before anything new is made. */
final class Mend {
    private static int step, wait, a, b, misses, rest; private static Item item; private static int left; static int mended;
    static boolean busy() { return step > 0; }
    static void reset() { step = misses = rest = 0; item = null; }

    static int left(ItemStack s) { return s.getMaxDamage() - s.getDamageValue(); }
    private static boolean tool(ItemStack s) { return s.is(ItemTags.PICKAXES) || s.is(ItemTags.AXES) || s.is(ItemTags.SHOVELS) || s.is(ItemTags.SWORDS) || s.is(ItemTags.HOES); }
    /** Worn, and nothing gets lost by putting it together with another one */
    static boolean fits(ItemStack s) { return !s.isEmpty() && s.isDamageableItem() && s.isDamaged() && s.isRepairable() && s.getMaxStackSize() == 1 && tool(s) && Worth.plain(s); }
    /** Two in the bag that make one without wasting any, or null. The two most worn first. */
    private static int[] pair(LocalPlayer p) {
        int[] best = null; int low = Integer.MAX_VALUE; var inv = p.getInventory();
        for (int i = 0; i < 36; i++) if (fits(inv.getItem(i))) for (int j = i + 1; j < 36; j++) if (inv.getItem(j).is(inv.getItem(i).getItem()) && fits(inv.getItem(j))) { int n = left(inv.getItem(i)) + left(inv.getItem(j)); if (n <= inv.getItem(i).getMaxDamage() && n < low) { low = n; best = new int[]{i, j}; } }
        return best;
    }
    static boolean could(LocalPlayer p) { return misses < 3 && pair(p) != null; }
    /** One of a pair that will become one tool: it stays in the bag. */
    static boolean paired(LocalPlayer p, ItemStack s) { if (misses >= 3 || !fits(s)) return false; for (ItemStack x : p.getInventory().items) if (x != s && x.is(s.getItem()) && fits(x) && left(x) + left(s) <= s.getMaxDamage()) return true; return false; }

    /** What the pickaxes in the bag still have in them, worn ones counted as if they were together already */
    private static int digs(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(ItemTags.PICKAXES)) { if (!s.isDamageableItem() && Gear.works(s)) return 1 << 20; if (Gear.works(s)) n += left(s) - 2; else if (paired(p, s)) n += left(s) + s.getMaxDamage() / 20; } return n; }
    /** A worn pickaxe in a chest at home that's worth taking: there's little left in the ones it carries. */
    static boolean wants(LocalPlayer p, ItemStack s) {
        if (!Fighter.GEAR.get() || misses >= 3 || !fits(s) || !s.is(ItemTags.PICKAXES) || Shift.loot && !Shift.craft || Gear.free(p) < 8) return false;
        if (!Gear.safely(() -> s.isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.DIAMOND_ORE.defaultBlockState()))) return false;
        return digs(p) < Math.min(1200, s.getMaxDamage() * 3 / 4) && p.getInventory().countItem(s.getItem()) < 18;
    }

    /** One tick. True while the grid is in use. */
    static boolean tick(LocalPlayer p) {
        if (step == 0) {
            if (rest > 0) rest--;
            if (rest > 0 || misses >= 3 || !Shift.on || p.containerMenu != p.inventoryMenu || !Gear.handsFree(p) || !Storage.idle() || Craft.busy() || Dig.digging() != null && Gear.best(p, 0) > 0) return false;
            if (p.tickCount % 20 != 0 && Gear.best(p, 0) > 0 && Shift.state != Shift.State.HOME) return false;
            for (int i = 1; i <= 4; i++) if (p.inventoryMenu.getSlot(i).hasItem()) return false; // the player is making something
            int[] two = pair(p); if (two == null) return false;
            a = two[0]; b = two[1]; item = p.getInventory().getItem(a).getItem(); left = left(p.getInventory().getItem(a)) + left(p.getInventory().getItem(b)); step = 1; wait = 0; return true;
        }
        if (p.containerMenu != p.inventoryMenu) { step = 6; wait = 0; return false; } // a screen opened: what is in the grid stays there, so tidy up once it closes
        if (++wait < Lag.gap()) return true;
        var m = p.inventoryMenu; ItemStack in = m.getCarried();
        switch (step) {
            case 1 -> { if (!p.getInventory().getItem(a).is(item) || !p.getInventory().getItem(b).is(item) || !in.isEmpty()) { back(p); return true; } click(p, slot(a)); step = 2; }
            case 2 -> { if (!in.is(item)) { back(p); return true; } click(p, 1); step = 3; }
            case 3 -> { if (!p.getInventory().getItem(b).is(item)) { back(p); return true; } click(p, slot(b)); step = 4; }
            case 4 -> { if (!in.is(item)) { back(p); return true; } click(p, 2); step = 5; }
            case 5 -> {
                ItemStack r = m.getSlot(0).getItem();
                if (r.is(item) && left(r) >= left) { int uses = left(r); Gear.click(p, m, 0, 0, ClickType.QUICK_MOVE); mended++; misses = 0; RunLog.add("Put two worn tools together: " + Craft.name(item) + " with " + uses + " uses left"); step = 0; rest = 3; return true; }
                if (wait < 30 + 4 * Lag.gap()) return true;
                misses++; rest = 200; if (misses == 3) RunLog.add("Worn tools can't be put together here"); back(p); return true;
            }
            case 6 -> { // hands and grid back to normal
                if (!in.isEmpty()) { int to = -1; for (int i = 0; i < 36 && to < 0; i++) if (p.getInventory().getItem(i).isEmpty()) to = i; if (to < 0) { wait = 0; return false; } click(p, slot(to)); return true; }
                for (int i = 1; i <= 4; i++) if (m.getSlot(i).hasItem()) { Gear.click(p, m, i, 0, ClickType.QUICK_MOVE); wait = 0; return true; }
                step = 0; rest = Math.max(rest, 20);
            }
            default -> step = 0;
        }
        return true;
    }
    private static int slot(int i) { return i < 9 ? i + 36 : i; }
    private static void click(LocalPlayer p, int slot) { Gear.click(p, p.inventoryMenu, slot, 0, ClickType.PICKUP); wait = 0; }
    /** Something was in the way. That counts as a try too, or it would go on like this forever, with Baritone standing still for it. */
    private static void back(LocalPlayer p) { if (step != 5) { misses++; rest = 200; if (misses == 3) RunLog.add("Putting worn tools together keeps going wrong, so I leave them as they are"); } step = 6; wait = 0; }
    /** Everything out of the grid at once, when all of it has to stop. */
    static void quit() {
        LocalPlayer p = Minecraft.getInstance().player; if (step == 0) return; step = 0; if (p == null || p.containerMenu != p.inventoryMenu) return;
        if (!p.inventoryMenu.getCarried().isEmpty()) for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) { Gear.click(p, p.inventoryMenu, slot(i), 0, ClickType.PICKUP); break; }
        for (int i = 1; i <= 4; i++) if (p.inventoryMenu.getSlot(i).hasItem()) Gear.click(p, p.inventoryMenu, i, 0, ClickType.QUICK_MOVE);
    }
}
