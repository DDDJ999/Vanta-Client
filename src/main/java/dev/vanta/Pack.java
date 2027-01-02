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
        var p = net.minecraft.client.Minecraft.getInstance().player; if (p == null) return; StringBuilder b = new StringBuilder(); ours.forEach((k, n) -> { try { ItemStack s = new ItemStack(k.item); s.applyComponents(k.tag); b.append(n).append(' ').append(s.save(p.registryAccess())).append('\n'); } catch (RuntimeException e) { /* can't be written down */ } }); kit.forEach((k, n) -> { try { ItemStack s = new ItemStack(k.item); s.applyComponents(k.tag); b.append(-n).append(' ').append(s.save(p.registryAccess())).append('\n'); } catch (RuntimeException e) { /* can't be written down */ } });
        if (b.toString().equals(saved)) return; saved = b.toString(); try { java.nio.file.Files.createDirectories(file().getParent()); java.nio.file.Files.writeString(file(), saved); } catch (java.io.IOException e) { /* then only in memory */ }
    }
    private static void load() {
        var p = net.minecraft.client.Minecraft.getInstance().player; if (p == null || (p.getGameProfile().getName() + Where.key()).equals(savedFor)) return; savedFor = p.getGameProfile().getName() + Where.key(); ours.clear(); kit.clear();
        try { saved = java.nio.file.Files.exists(file()) ? java.nio.file.Files.readString(file()) : ""; for (String l : saved.split("\n")) try { int at = l.indexOf(' '); if (at < 1) continue; ItemStack s = ItemStack.parseOptional(p.registryAccess(), net.minecraft.nbt.TagParser.parseTag(l.substring(at + 1))); int n = Integer.parseInt(l.substring(0, at)); if (!s.isEmpty()) (n < 0 ? kit : ours).merge(Key.of(s), Math.abs(n), Integer::sum); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) { /* one odd line */ } } catch (java.io.IOException e) { saved = ""; }
        if (!ours.isEmpty()) RunLog.add("There's still loot of mine in the backpack: " + ours.values().stream().mapToInt(i -> i).sum() + " items");
    }
    static void forget() { savedFor = ""; }
    /** For tests: as if everything in there were the player's own */
    static void wipe() { ours.clear(); kit.clear(); save(); }
    private static boolean storage(Slot x) { String c = x.getClass().getName().toLowerCase(Locale.ROOT); return !(c.contains("upgrade") || c.contains("craft") || c.contains("result") || c.contains("filter")); }

    static void reset() { heating = heatRest = 0; heatAt = -1000; load(); clicks.clear(); skip.clear(); tries = 0; last = null; none = full = asked = out = false; mode = kitRest = 0; wornAt = craftAt = -1000; noGrid = false; stashed = 0; wait = 0; }
    static void abort() { heating = 0; mode = 0; out = false; asked = false; wait = 0; clicks.clear(); last = null; }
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

    // ---------------------------------------------------------------- the road kit, which lives in there

    /** Kit it put into the backpack. It stays there, also at home, until it's needed. */
    private static final Map<Key, Integer> kit = new LinkedHashMap<>(); private static int mode, kitRest, wornAt = -1000; private static boolean has, out;
    /** One of these backpacks is on the back or in the bag */
    static boolean carries(LocalPlayer p) { if (Math.abs(p.tickCount - wornAt) >= 60) { wornAt = p.tickCount; has = false; if (net.neoforged.fml.ModList.get().isLoaded("sophisticatedbackpacks")) { List<ItemStack> l = new ArrayList<>(p.getInventory().items); l.addAll(p.getInventory().armor); l.add(p.getOffhandItem()); l.addAll(Extras.worn(p, "back")); for (ItemStack s : l) has |= !s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("sophisticatedbackpacks") && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith("backpack"); } } return has; }
    static int kit(LocalPlayer p, java.util.function.Predicate<ItemStack> f) { load(); if (kit.isEmpty() || !carries(p)) return 0; int n = 0; for (var e : kit.entrySet()) if (f.test(new ItemStack(e.getKey().item))) n += e.getValue(); return n; }
    /** What's needed the moment something happens stays in the bag: food, totems, torches, blocks and whatever can be worn or swung. One stack of it, the rest can go. */
    private static boolean handy(ItemStack s) { return s.isDamageableItem() || s.has(net.minecraft.core.component.DataComponents.FOOD) || s.getItem() instanceof BlockItem && !s.is(net.minecraft.world.item.Items.CRAFTING_TABLE) && !s.is(net.minecraft.tags.ItemTags.LOGS) || s.getMaxStackSize() == 1 || s.getItem() instanceof ArrowItem || s.is(Items.ENDER_PEARL) || s.is(Items.WIND_CHARGE) || s.is(Items.TOTEM_OF_UNDYING) || s.is(Items.EXPERIENCE_BOTTLE); }
    /** A slot of the bag that holds kit for the backpack, or -1 */
    private static int spareKit(LocalPlayer p) {
        Map<Object, Integer> first = new HashMap<>(); for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); int k = Kit.amount(s); if (k <= 0 || skip.contains(Key.of(s))) continue; boolean h = handy(s); if (h && (s.isDamageableItem() || s.getMaxStackSize() == 1 || first.merge(Kit.key(s), 1, Integer::sum) == 1)) continue; if (i < 9 && h) continue;
            Object e = Kit.key(s); if (kit(p, x -> e.equals(Kit.key(x))) + s.getCount() <= k) return i; } return -1;
    }
    /** Handy kit the bag has run out of while there's more in the backpack */
    private static boolean low(LocalPlayer p) { for (var e : kit.entrySet()) { ItemStack s = new ItemStack(e.getKey().item); if (handy(s) && count(p, e.getKey()) == 0) return true; } return false; }
    /** Everything out: it's about to make something with it */
    static void fetch() { out = true; kitRest = 0; }
    static boolean fetching() { return out || mode == 2; }
    /** Keeps the kit in the backpack and brings it out when it's needed. True while it's at it. */
    static boolean kit(LocalPlayer p) {
        if (mode == 0) { if (kitRest > 0 && !out) { kitRest--; return false; } if (none || asked || !Fighter.KIT_PACK.get() || !Fighter.KIT.get() || !Fighter.BACKPACK.get() || Shift.craft || !carries(p)) { out = false; return false; } load(); if (!Gear.handsFree(p)) return false; kitRest = 60;
            mode = (out || low(p)) && !kit.isEmpty() && Gear.free(p) > 1 ? 2 : !out && spareKit(p) >= 0 ? 1 : 0; if (mode == 0) { out = false; return false; } skip.clear(); last = null; }
        if (!opened(p)) { if (none) { mode = 0; out = false; } return !none; } if (++step % Lag.gap() != 0) return true;
        if (step <= 2 * Lag.gap()) for (var e : List.copyOf(kit.entrySet())) { int n = 0; for (Slot x : p.containerMenu.slots) if (x.container != p.getInventory() && storage(x) && e.getKey().is(x.getItem())) n += x.getItem().getCount(); if (n < e.getValue()) { if (n == 0) kit.remove(e.getKey()); else kit.put(e.getKey(), n); save(); } } // taken out by hand
        if (last != null) { int n = count(p, last) - was; if (n == 0) skip.add(last); else { int now = kit.getOrDefault(last, 0) - n; if (now > 0) kit.put(last, now); else kit.remove(last); save(); moved += Math.abs(n); } last = null; }
        if (mode == 1) { int i = spareKit(p); if (i >= 0) for (Slot x : p.containerMenu.slots) if (x.container == p.getInventory() && x.getContainerSlot() == i) { last = Key.of(x.getItem()); was = count(p, last); Gear.click(p, p.containerMenu, x.index, 0, ClickType.QUICK_MOVE); return true; } }
        else if (Gear.free(p) > 1) for (Slot x : p.containerMenu.slots) { ItemStack s = x.getItem(); if (s.isEmpty() || x.container == p.getInventory() || !storage(x) || !kit.containsKey(Key.of(s)) || skip.contains(Key.of(s)) || !x.mayPickup(p) || !out && (!handy(s) || count(p, Key.of(s)) > 0)) continue; last = Key.of(s); was = count(p, last); Gear.click(p, p.containerMenu, x.index, 0, ClickType.QUICK_MOVE); return true; }
        if (done++ < 3) return true; RunLog.add(mode == 1 ? "Kit is in the backpack" : "Took kit out of the backpack"); kitRest = mode == 1 ? 200 : 600; mode = 0; out = false; skip.clear(); close(p); return false;
    }

    // ---------------------------------------------------------------- the crafting upgrade: a crafting table it always has along

    private static int craftAt = -1000; private static boolean crafts, noGrid;
    private static boolean crafting(ItemStack s) { if (s.isEmpty() || !BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("sophisticatedbackpacks")) return false; for (var c : s.getComponents()) if (String.valueOf(c.value()).contains("sophisticatedbackpacks:crafting_upgrade")) return true; return false; }
    static boolean crafts(LocalPlayer p) { if (Math.abs(p.tickCount - craftAt) >= 60) { craftAt = p.tickCount; crafts = false; if (Fighter.BACKPACK.get() && !noGrid && carries(p)) { List<ItemStack> l = new ArrayList<>(p.getInventory().items); l.addAll(p.getInventory().armor); l.addAll(Extras.worn(p, "back")); for (ItemStack s : l) crafts |= crafting(s); } } return crafts && !none; }
    /** Opens the backpack for crafting. The result first, then the nine squares. Null while it opens, empty when it can't. */
    static List<Slot> grid(LocalPlayer p) {
        if (!opened(p)) return none ? List.of() : null;
        try { var m = p.containerMenu; for (Object c : ((Map<?, ?>) m.getClass().getMethod("getUpgradeContainers").invoke(m)).values()) if (c.getClass().getSimpleName().equals("CraftingUpgradeContainer")) { List<?> l = (List<?>) c.getClass().getMethod("getSlots").invoke(c); if (l.size() < 10) continue; List<Slot> out = new ArrayList<>(); out.add((Slot) l.get(l.size() - 1)); for (int i = 0; i < 9; i++) out.add((Slot) l.get(i)); return out; } }
        catch (ReflectiveOperationException | ClassCastException e) { RunLog.add("Couldn't use the crafting upgrade: " + e); }
        noGrid = true; crafts = false; close(p); return List.of();
    }
    static void shut(LocalPlayer p) { close(p); }

    // ---------------------------------------------------------------- the smelting upgrade: a furnace that works while it digs

    private static int heatAt = -1000, heatRest, heating, tried; private static boolean heats, hot; private static long hotAt; private static Item melting; static int smelted;
    private static boolean heater(ItemStack s) { if (s.isEmpty() || !BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("sophisticatedbackpacks")) return false; for (var c : s.getComponents()) if (String.valueOf(c.value()).matches("(?s).*sophisticatedbackpacks:(?:auto_)?(?:smelting|blasting)_upgrade.*")) return true; return false; }
    static boolean heats(LocalPlayer p) { if (Math.abs(p.tickCount - heatAt) >= 60) { heatAt = p.tickCount; heats = false; if (Fighter.BACKPACK.get() && carries(p)) { List<ItemStack> l = new ArrayList<>(p.getInventory().items); l.addAll(p.getInventory().armor); l.addAll(Extras.worn(p, "back")); for (ItemStack s : l) heats |= heater(s); } } return heats && !none; }
    /** The raw ore there's most of in the bag. Not while it's collecting that for something. */
    private static Item raw(LocalPlayer p) { Item best = null; int top = 7; for (int i = 0; i < 36; i++) { Item x = p.getInventory().getItem(i).getItem(); if (!Worth.raw(x) || Fighter.KEEP.get().contains(BuiltInRegistries.ITEM.getKey(x).toString())) continue; int n = p.getInventory().countItem(x); if (n > top) { top = n; best = x; } } return best; }
    /** Input, fuel and output of every furnace in there */
    private static List<List<Slot>> heaters(LocalPlayer p) {
        List<List<Slot>> out = new ArrayList<>(); try { var m = p.containerMenu; for (Object c : ((Map<?, ?>) m.getClass().getMethod("getUpgradeContainers").invoke(m)).values()) { if (!c.getClass().getSimpleName().contains("CookingUpgradeContainer")) continue; Object g; try { g = c.getClass().getMethod("getSmeltingLogicContainer").invoke(c); } catch (NoSuchMethodException e) { g = c.getClass().getMethod("getCookingLogicContainer").invoke(c); } List<Slot> l = new ArrayList<>(); for (Object s : (List<?>) g.getClass().getMethod("getCookingSlots").invoke(g)) l.add((Slot) s); if (l.size() >= 3) out.add(l); } }
        catch (ReflectiveOperationException | ClassCastException e) { RunLog.add("Couldn't use the smelting upgrade: " + e); } return out;
    }
    private static Slot bag(LocalPlayer p, java.util.function.Predicate<ItemStack> f) { for (Slot x : p.containerMenu.slots) if (x.container == p.getInventory() && x.getContainerSlot() < 36 && f.test(x.getItem())) return x; return null; }
    /** Puts raw ore and fuel in, and takes out what's done. True while it's at it. */
    static boolean smelt(LocalPlayer p) {
        if (heating == 0) { if (heatRest > 0) { heatRest--; return false; } heatRest = 40; if (asked || none || !Fighter.MELT.get() || Shift.craft || !Worth.ready() || !Gear.handsFree(p) || Gear.free(p) < 2 || !heats(p)) return false;
            boolean due = hot && System.currentTimeMillis() - hotAt > 60_000; if (!due && (hot || raw(p) == null || Craft.fuelInBag(p) == null)) return false; heating = 1; tried = 0; }
        if (!opened(p)) { if (none) { heating = 0; none = false; heatRest = 6000; } return heating != 0; } if (++step % Lag.gap() != 0) return true; var m = p.containerMenu; ItemStack held = m.getCarried();
        List<List<Slot>> all = heaters(p); if (all.isEmpty() || ++tried > 80) { if (held.isEmpty() || tried > 120) { heating = 0; heatRest = 6000; close(p); return false; } }
        if (!held.isEmpty()) { Slot to = bag(p, s -> ItemStack.isSameItemSameComponents(s, held) && s.getCount() + held.getCount() <= s.getMaxStackSize()); if (to == null) to = bag(p, ItemStack::isEmpty); if (to != null) Gear.click(p, m, to.index, 0, ClickType.PICKUP); return true; }
        boolean busy = false; for (List<Slot> f : all) { Slot in = f.get(0), fuel = f.get(1), out = f.get(2);
            if (out.hasItem() && bag(p, ItemStack::isEmpty) != null) { smelted += out.getItem().getCount(); Gear.click(p, m, out.index, 0, ClickType.PICKUP); return true; }
            Item r = in.hasItem() ? in.getItem().getItem() : raw(p); if (r != null && (!in.hasItem() || in.getItem().getCount() <= 32)) { Slot from = bag(p, s -> s.is(r)); if (from != null && in.mayPlace(from.getItem()) && (in.hasItem() || p.getInventory().countItem(r) > 7)) { lift(p, from, in); hot = busy = true; return true; } }
            if (in.hasItem() && (!fuel.hasItem() || fuel.getItem().getCount() < 2)) { Item c = Craft.fuelInBag(p); Slot from = c == null || fuel.hasItem() && !fuel.getItem().is(c) ? null : bag(p, s -> s.is(c)); if (from != null) { int need = (int) Math.ceil(in.getItem().getCount() / Math.max(0.1, Craft.burns(c))); Gear.click(p, m, from.index, 0, ClickType.PICKUP); for (int i = 0; i < Math.min(8, Math.min(need, m.getCarried().getCount())); i++) Gear.click(p, m, fuel.index, 1, ClickType.PICKUP); return true; } }
            busy |= in.hasItem(); }
        hot = busy; hotAt = System.currentTimeMillis(); heating = 0; heatRest = 200; close(p); return false;
    }
    /** For the test */
    static String why(LocalPlayer p) { return "heating " + heating + " rest " + heatRest + " asked " + asked + " none " + none + " ready " + Worth.ready() + " free " + Gear.handsFree(p) + " raw " + raw(p) + " fuel " + Craft.fuelInBag(p) + " hot " + hot + " craft " + Shift.craft + " tried " + tried + " " + p.containerMenu.getClass().getSimpleName(); }
    private static void lift(LocalPlayer p, Slot from, Slot to) { Gear.click(p, p.containerMenu, from.index, 0, ClickType.PICKUP); Gear.click(p, p.containerMenu, to.index, 0, ClickType.PICKUP); }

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
        if (Gear.free(p) > 1) { ours.clear(); if (all) kit.clear(); all = false; save(); } // whatever isn't there any more was taken out by someone else
        full = false; skip.clear(); close(p);
        return false;
    }
}
