package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;

/** Loadouts: what the player carries, saved under a name. One click gets the whole set out of the chests and puts it back into the same places of the hotbar. */
final class Sets {
    record One(int slot, Item item, int n) {}
    record Set_(String name, List<One> all) { Item icon() { return all.isEmpty() ? Items.CHEST : all.stream().min(Comparator.comparingInt(One::slot)).get().item; } int kinds() { return (int) all.stream().map(One::item).distinct().count(); } }
    private static List<? extends String> from; private static List<Set_> list = List.of();
    private static String id(Item i) { return BuiltInRegistries.ITEM.getKey(i).toString(); }
    static List<Set_> list() {
        var raw = Fighter.LOADOUTS.get(); if (raw == from) return list; from = raw; List<Set_> l = new ArrayList<>();
        for (String s : raw) try { int cut = s.indexOf('|'); List<One> all = new ArrayList<>(); for (String x : s.substring(cut + 1).split(";")) { String[] a = x.split("[=*]"); if (a.length != 3) continue; ResourceLocation r = ResourceLocation.tryParse(a[1]); if (r != null && BuiltInRegistries.ITEM.containsKey(r)) all.add(new One(Integer.parseInt(a[0]), BuiltInRegistries.ITEM.get(r), Integer.parseInt(a[2]))); } if (cut > 0) l.add(new Set_(s.substring(0, cut), List.copyOf(all))); } catch (RuntimeException e) { /* one odd line */ }
        return list = l;
    }
    private static void put(List<Set_> l) { Fighter.put(Fighter.LOADOUTS, l.stream().map(s -> { StringJoiner j = new StringJoiner(";"); for (One o : s.all) j.add(o.slot + "=" + id(o.item) + "*" + o.n); return s.name + "|" + j; }).toList()); }
    /** What's carried right now. The same name again replaces the old one. */
    static String save(LocalPlayer p, String name) {
        String n = name.replaceAll("[|;\\p{Cntrl}]", "").trim(); if (n.isEmpty()) return "Give it a name first."; if (n.length() > 24) n = n.substring(0, 24); List<One> all = new ArrayList<>();
        for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (!s.isEmpty()) all.add(new One(i, s.getItem(), s.getCount())); } ItemStack o = p.getOffhandItem(); if (!o.isEmpty()) all.add(new One(40, o.getItem(), o.getCount())); if (all.isEmpty()) return "Your bag is empty, so there's nothing to save.";
        List<Set_> l = new ArrayList<>(list()); String k = n; boolean was = l.removeIf(s -> s.name.equalsIgnoreCase(k)); if (l.size() >= 30) return "That's enough of them. Remove one first."; l.add(new Set_(n, all)); put(l); return (was ? "Changed \"" : "Saved \"") + n + "\": " + all.size() + " stacks.";
    }
    static void remove(String name) { List<Set_> l = new ArrayList<>(list()); l.removeIf(s -> s.name.equals(name)); put(l); }
    static Set_ find(String words) { String w = words.toLowerCase(Locale.ROOT).replaceAll("^(?:the|my) ", "").replaceAll(" (?:loadout|set|kit|gear)$", "").trim(); for (Set_ s : list()) if (s.name.equalsIgnoreCase(w)) return s; for (Set_ s : list()) if (!w.isEmpty() && s.name.toLowerCase(Locale.ROOT).contains(w)) return s; return null; }

    private static Set_ now; private static int wait, tries; private static boolean went; private static List<Kit.Entry> shopping;
    static boolean busy() { return now != null; }
    static void stop() { if (shopping != null && Pots.shopping == shopping) Pots.shopping = null; shopping = null; now = null; }
    private static Map<Item, Integer> needs(Set_ s) { Map<Item, Integer> m = new LinkedHashMap<>(); for (One o : s.all) m.merge(o.item, o.n, Integer::sum); return m; }
    private static int has(LocalPlayer p, Item i) { int n = 0; for (ItemStack s : p.getInventory().items) if (s.is(i)) n += s.getCount(); return n + (p.getOffhandItem().is(i) ? p.getOffhandItem().getCount() : 0); }
    static List<String> lacks(LocalPlayer p, Set_ s) { List<String> l = new ArrayList<>(); needs(s).forEach((i, n) -> { int h = has(p, i); if (h < n) l.add((n - h > 1 ? n - h + " " : "") + Craft.name(i)); }); return l; }
    static String get(LocalPlayer p, Set_ s) {
        if (now != null) return "I'm getting a loadout already."; if (Shift.build || Shift.craft) return "I'm in the middle of something. Say stop first."; now = s; went = false; wait = tries = 0;
        if (lacks(p, s).isEmpty()) return "You have all of \"" + s.name + "\" on you. I'm putting it in order.";
        if (!Home.set() || Home.chests().isEmpty()) { now = null; return "Set your home and add a chest first, so I know where to get it."; }
        List<Kit.Entry> l = new ArrayList<>(); needs(s).forEach((i, n) -> l.add(new Kit.Entry(id(i), n))); Pots.shopping = shopping = l; Shift.gearUp(); if (!Shift.busy()) { stop(); return "I can't go home right now."; } went = true; return "Getting \"" + s.name + "\" from home.";
    }
    static void tick(LocalPlayer p) {
        if (now == null) return; if (!p.isAlive()) { stop(); return; } if (went && Shift.busy()) { if (++wait > 6000) stop(); return; } if (went) { went = false; wait = 0; if (Pots.shopping == shopping) Pots.shopping = null; shopping = null; }
        if (++wait % (3 + Lag.gap()) != 0 || !Gear.handsFree(p)) return; var v = p.getInventory();
        if (++tries < 40) for (One o : now.all) { if (o.slot > 8 && o.slot != 40) continue; ItemStack at = v.getItem(o.slot); if (at.is(o.item)) continue;
            for (int k = 35; k >= 0; k--) { int q = k; if (!v.getItem(k).is(o.item) || k < 9 && now.all.stream().anyMatch(x -> x.slot == q && x.item == o.item)) continue; Gear.click(p, p.inventoryMenu, k < 9 ? k + 36 : k, o.slot, ClickType.SWAP); return; } }
        List<String> l = lacks(p, now); Fighter.say(l.isEmpty() ? "Ready: " + now.name + "." : "Ready: " + now.name + ". Your chests don't have " + String.join(", ", l.stream().limit(5).toList()) + (l.size() > 5 ? " and " + (l.size() - 5) + " more" : "") + "."); stop();
    }
}
