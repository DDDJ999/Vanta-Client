package dev.vanta;

import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

/** Puts finds in the player's Sophisticated Backpack, and takes out again only what it put in. */
final class Pack {
    /** What Vanta put in, so the player's own things stay where they are. */
    private static final Map<Key, Integer> ours = new LinkedHashMap<>();
    /** A named or enchanted thing isn't the same as a plain one. */
    private record Key(Item item, net.minecraft.core.component.DataComponentPatch tag) { static Key of(ItemStack s) { return new Key(s.getItem(), s.getComponentsPatch()); } boolean is(ItemStack s) { return s.is(item) && Objects.equals(tag, s.getComponentsPatch()); } }
    private static int count(LocalPlayer p, Key k) { int n = 0; for (ItemStack s : p.getInventory().items) if (k.is(s)) n += s.getCount(); return n; }
    private static final Deque<int[]> clicks = new ArrayDeque<>();
    private static Method open;
    private static int wait, step, moved, tries, was;
    private static Key last;
    static boolean none, full; static int stashed;
    private static boolean asked; private static int done;

    private static boolean feeds; private static int fedAt = -1000;
    private static boolean feeding(ItemStack s) { if (s.isEmpty() || !BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("sophisticatedbackpacks")) return false; for (var c : s.getComponents()) if (String.valueOf(c.value()).contains("feeding_upgrade")) return true; return false; }
    /** The player carries or wears a backpack with a feeding upgrade. It eats by itself from what's in there, which nobody outside can see: as long as the player isn't hungry there's food in it. */
    static boolean feeds(LocalPlayer p) {
        if (Math.abs(p.tickCount - fedAt) >= 100) { fedAt = p.tickCount; feeds = false; if (net.neoforged.fml.ModList.get().isLoaded("sophisticatedbackpacks")) { for (ItemStack s : p.getInventory().items) feeds |= feeding(s); for (ItemStack s : p.getInventory().armor) feeds |= feeding(s); feeds |= feeding(p.getOffhandItem()); for (ItemStack s : Extras.worn(p, "back")) feeds |= feeding(s); } }
        return feeds && p.getFoodData().getFoodLevel() > 8;
    }

    /** Once: everything out, the player's own things too */
    static boolean all; private static String saved = "", savedFor = "";
    private static java.nio.file.Path file() { var p = net.minecraft.client.Minecraft.getInstance().player; return p == null ? null : Report.folder().resolve("backpack-" + p.getGameProfile().getName() + "-" + Where.key() + ".txt"); }
    /** What it put in is written down: after a crash or a lost connection it still has to come out again. */
    static void save() {
        var p = net.minecraft.client.Minecraft.getInstance().player; if (p == null) return; StringBuilder b = new StringBuilder(); ours.forEach((k, n) -> { try { ItemStack s = new ItemStack(k.item); s.applyComponents(k.tag); b.append(n).append(' ').append(s.save(p.registryAccess())).append('\n'); } catch (RuntimeException e) { /* can't be written down */ } });
        if (b.toString().equals(saved)) return; saved = b.toString(); try { java.nio.file.Files.createDirectories(file().getParent()); java.nio.file.Files.writeString(file(), saved); } catch (java.io.IOException e) { /* then only in memory */ }
    }
    private static void load() {
        var p = net.minecraft.client.Minecraft.getInstance().player; if (p == null || (p.getGameProfile().getName() + Where.key()).equals(savedFor)) return; savedFor = p.getGameProfile().getName() + Where.key(); ours.clear();
        try { saved = java.nio.file.Files.exists(file()) ? java.nio.file.Files.readString(file()) : ""; for (String l : saved.split("\n")) try { int at = l.indexOf(' '); if (at < 1) continue; ItemStack s = ItemStack.parseOptional(p.registryAccess(), net.minecraft.nbt.TagParser.parseTag(l.substring(at + 1))); if (!s.isEmpty()) ours.merge(Key.of(s), Integer.parseInt(l.substring(0, at)), Integer::sum); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) { /* one odd line */ } } catch (java.io.IOException e) { saved = ""; }
        if (!ours.isEmpty()) RunLog.add("There's still loot of mine in the backpack: " + ours.values().stream().mapToInt(i -> i).sum() + " items");
    }
    static void forget() { savedFor = ""; }
    private static boolean storage(Slot x) { String c = x.getClass().getName().toLowerCase(Locale.ROOT); return !(c.contains("upgrade") || c.contains("craft") || c.contains("result") || c.contains("filter")); }

    static void reset() { load(); clicks.clear(); skip.clear(); tries = 0; last = null; none = full = asked = false; stashed = 0; wait = 0; }
    static void abort() { asked = false; wait = 0; clicks.clear(); last = null; }
    static boolean busy() { return asked; }
    static int held(Item i) { int n = 0; for (var e : ours.entrySet()) if (e.getKey().item == i) n += e.getValue(); return n; }
    static boolean holding() { load(); return !none && (all || !ours.isEmpty()); }
    static boolean usable() { return Fighter.BACKPACK.get() && !none && !full && net.neoforged.fml.ModList.get().isLoaded("sophisticatedbackpacks"); }
    private static boolean mine(LocalPlayer p) { return p.containerMenu.getClass().getName().contains("sophisticatedbackpacks"); }

    /** Asks for the worn backpack, the way its own key does. True once its screen is open. */
    private static boolean opened(LocalPlayer p) {
        if (asked && mine(p)) return Storage.ready(p);
        if (!asked) {
            if (!Gear.handsFree(p)) { if (++tries > 600) { tries = 0; if (p.containerMenu != p.inventoryMenu) p.closeContainer(); } return false; }
            try {
                if (open == null) { open = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.client.KeybindHandler").getDeclaredMethod("sendBackpackOpenOrCloseMessage"); open.setAccessible(true); }
                // the mod's own key only works without a screen open
                var mc = net.minecraft.client.Minecraft.getInstance();
                if (mc.screen != null) { if (mc.screen instanceof MenuScreen || ++tries < 600) return false; mc.setScreen(null); }
                open.invoke(null);
            } catch (Throwable t) { none = true; RunLog.add("Couldn't use the backpack: " + t); return false; }
            asked = true; wait = tries = step = moved = done = 0; last = null;
            return false;
        }
        if (++wait > 30 + 5 * Lag.gap()) { asked = false; none = true; RunLog.add("No backpack to use"); if (p.containerMenu != p.inventoryMenu) p.closeContainer(); }
        return false;
    }
    private static void close(LocalPlayer p) { asked = false; if (p.containerMenu != p.inventoryMenu) p.closeContainer(); }

    /** Moves spare things from the bag into the backpack. True while it's at it. */
    static boolean stash(LocalPlayer p, Set<Item> own) {
        if (none) return false;
        if (!opened(p)) return !none;
        if (++step % Lag.gap() != 0) return true;
        note(p);
        for (int i : Gear.spare(p, own)) {
            ItemStack s = p.getInventory().getItem(i);
            if (Shift.bad(s) || skip.contains(Key.of(s))) continue;
            for (Slot x : p.containerMenu.slots) if (x.container == p.getInventory() && x.getContainerSlot() == i) {
                last = Key.of(s); was = count(p, last);
                Gear.click(p, p.containerMenu, x.index, 0, ClickType.QUICK_MOVE);
                return true;
            }
        }
        if (done++ < 3) return true; // let the last one arrive
        if (moved == 0) full = true;
        skip.clear(); close(p);
        return false;
    }
    private static final Set<Key> skip = new HashSet<>();
    private static void note(LocalPlayer p) {
        if (last == null) return;
        int n = was - count(p, last);
        if (n > 0) { ours.merge(last, n, Integer::sum); save(); moved += n; stashed += n; } else skip.add(last);
        last = null;
    }

    /** Takes exactly this many out of a stack. */
    private static boolean share(LocalPlayer p, Slot x, int n) {
        int stack = Math.min(x.getItem().getCount(), x.getItem().getMaxStackSize()), to = -1; n = Math.min(n, stack);
        for (Slot q : p.containerMenu.slots) if (q.container == p.getInventory() && q.getContainerSlot() < 36 && !q.hasItem()) to = q.index;
        if (to < 0) return false;
        clicks.add(new int[]{x.index, 0});
        if (n <= stack / 2) { for (int i = 0; i < n; i++) clicks.add(new int[]{to, 1}); clicks.add(new int[]{x.index, 0}); }
        else { for (int i = 0; i < stack - n; i++) clicks.add(new int[]{x.index, 1}); clicks.add(new int[]{to, 0}); }
        return true;
    }

    /** Takes back what it put in, as much as fits. True while it's at it. */
    static boolean unload(LocalPlayer p) {
        if (none || !asked && ours.isEmpty() && !all) { if (none) all = false; return false; }
        if (!opened(p)) return !none;
        if (++step % Lag.gap() != 0) return true;
        if (!clicks.isEmpty()) { int[] c = clicks.poll(); Gear.click(p, p.containerMenu, c[0], c[1], ClickType.PICKUP); return true; }
        if (last != null) {
            int n = count(p, last) - was;
            if (n <= 0) skip.add(last); else { int left = ours.getOrDefault(last, 0) - n; if (left > 0) ours.put(last, left); else ours.remove(last); save(); }
            last = null;
        }
        if (all && Gear.free(p) > 1) { boolean feeds = feeds(p) || Extras.worn(p, "back").stream().anyMatch(Pack::feeding); for (Slot x : p.containerMenu.slots) { ItemStack s = x.getItem();
            if (s.isEmpty() || x.container == p.getInventory() || !storage(x) || !x.mayPickup(p) || skip.contains(Key.of(s)) || feeds && s.has(net.minecraft.core.component.DataComponents.FOOD)) continue;
            last = Key.of(s); was = count(p, last); Gear.click(p, p.containerMenu, x.index, 0, ClickType.QUICK_MOVE); return true; } }
        // stacks that are all Vanta's first, then its share of the ones that also hold the player's own
        if (Gear.free(p) > 1) for (int part = 0; part < 2; part++) for (Slot x : p.containerMenu.slots) {
            ItemStack s = x.getItem();
            if (s.isEmpty() || x.container == p.getInventory() || !ours.containsKey(Key.of(s)) || skip.contains(Key.of(s)) || !x.mayPickup(p) || !storage(x)) continue;
            int owed = ours.get(Key.of(s)), has = s.getCount();
            if (part == 0 && has > owed) continue;
            last = Key.of(s); was = count(p, last);
            if (has > owed) { if (!share(p, x, owed)) { skip.add(last); last = null; continue; } return true; }
            Gear.click(p, p.containerMenu, x.index, 0, ClickType.QUICK_MOVE);
            return true;
        }
        if (done++ < 3) return true;
        if (Gear.free(p) > 1) { ours.clear(); all = false; save(); } // whatever isn't there any more was taken out by someone else
        full = false; skip.clear(); close(p);
        return false;
    }
}
