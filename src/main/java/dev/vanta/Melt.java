package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

/** Smelts the raw ores that lie around at home. Loads the furnaces and gets on with the day; what came out goes into the chests on the next visit. */
final class Melt {
    private record Load(String dim, Item in, Item out, long ready, int looks) {}
    /** Furnaces it filled itself */
    private static final Map<BlockPos, Load> mine = new HashMap<>();
    /** Somebody else is using these: left alone for ten minutes */
    private static final Map<BlockPos, Long> others = new HashMap<>();
    private enum Step { NEXT, OPEN, FETCH, LOAD, FUEL, CLOSE }
    private static Step step = Step.NEXT; private static final Deque<BlockPos> todo = new ArrayDeque<>(); private static BlockPos at; private static Item raw; private static int n, column, wait, total, cols, fails; private static boolean fuel, running; private static Ovens.Look look; private static final Set<Item> skip = new HashSet<>();
    /** Something came out of a furnace or was left over, so the chests need another round */
    static boolean carried; static int melted;

    static boolean owns(BlockPos b) { return mine.containsKey(b); }
    static void lose(BlockPos b) { mine.remove(b); }
    static boolean busy() { return running; }
    static void forget() { mine.clear(); others.clear(); running = false; read = false; wrote = ""; }
    /** What it left in the furnaces outlives a restart of the game, or nobody would ever empty them. */
    private static boolean read; private static String wrote = "";
    private static java.nio.file.Path file() { String w = Home.where(); return Team.DIR.resolveSibling("furnaces-" + Integer.toHexString((w + net.minecraft.client.Minecraft.getInstance().getUser().getName()).hashCode()) + ".txt"); }
    private static void keep() {
        StringBuilder b = new StringBuilder(); var r = net.minecraft.core.registries.BuiltInRegistries.ITEM; mine.forEach((k, l) -> b.append(k.getX()).append(' ').append(k.getY()).append(' ').append(k.getZ()).append(' ').append(l.dim).append(' ').append(r.getKey(l.in)).append(' ').append(r.getKey(l.out)).append(' ').append(l.ready).append('\n'));
        String s = b.toString(); if (s.equals(wrote)) return; wrote = s; var f = file(); RunLog.OUT.execute(() -> { try { java.nio.file.Files.createDirectories(f.getParent()); java.nio.file.Files.writeString(f, s); } catch (java.io.IOException e) { /* it only forgets a furnace */ } });
    }
    private static void recall() {
        if (read) return; read = true; var r = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        try { if (java.nio.file.Files.exists(file())) for (String s : java.nio.file.Files.readAllLines(file())) { String[] a = s.split(" "); if (a.length == 7) mine.putIfAbsent(new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])), new Load(a[3], r.get(net.minecraft.resources.ResourceLocation.parse(a[4])), r.get(net.minecraft.resources.ResourceLocation.parse(a[5])), Long.parseLong(a[6]), 0)); } } catch (java.io.IOException | RuntimeException e) { /* start fresh */ }
    }
    static void begin() { running = false; carried = false; total = fails = 0; todo.clear(); at = null; skip.clear(); step = Step.NEXT; }
    static void quit(LocalPlayer p) { if (running) Storage.dropUse(p); running = false; todo.clear(); at = null; keep(); }

    /** One tick at home, once the bag is empty. True when there's nothing left to do on this visit. */
    static boolean home(LocalPlayer p) {
        recall(); keep();
        if (!running) {
            if (!Fighter.MELT.get() || !Worth.ready() || Craft.furnaces(p).isEmpty() || total > 0) return true;
            String d = p.level().dimension().location().toString(); long now = p.level().getGameTime();
            for (BlockPos b : Craft.furnaces(p)) { Load l = mine.get(b); if (l != null && !l.dim.equals(d)) l = null; if (l == null ? others.getOrDefault(b, 0L) < System.currentTimeMillis() - 600_000 : now >= l.ready) todo.add(b); }
            if (todo.isEmpty() || todo.stream().noneMatch(mine::containsKey) && pick(p) == null) { todo.clear(); return true; }
            running = true; Craft.clean();
        }
        if (++total > 2400) { quit(p); return true; }
        wait++;
        switch (step) {
            case NEXT -> {
                at = todo.poll(); raw = null; wait = 0; if (at == null) { running = false; Storage.dropUse(p); keep(); return true; }
                if (!mine.containsKey(at) && pick(p) == null) return false;
                step = Step.OPEN;
            }
            case OPEN -> { // what's in there?
                Load l = mine.get(at); Shift.note = l == null ? "looking into the furnace" : "emptying the furnace"; int r = open(p); if (r <= 0) return false;
                AbstractContainerMenu m = p.containerMenu; look = Ovens.look(m, at);
                if (l == null && (!look.ok() || !look.empty(m))) { others.put(at, System.currentTimeMillis()); next(p); return false; }
                if (l != null) {
                    if (look.in().length == 0) { mine.remove(at); next(p); return false; }
                    for (int s : look.out()) if (m.getSlot(s).getItem().is(l.out)) { if (Gear.free(p) < 2) { next(p); return false; } int c = m.getSlot(s).getItem().getCount(); Gear.click(p, m, s, 0, ClickType.QUICK_MOVE); if (m.getSlot(s).getItem().getCount() < c) { melted += c - m.getSlot(s).getItem().getCount(); carried = true; } else if (++fails > 8) { next(p); } return false; }
                    int left = 0; boolean strange = false; for (int s : look.in()) { ItemStack x = m.getSlot(s).getItem(); if (x.is(l.in)) left = Math.max(left, x.getCount()); else strange |= !x.isEmpty(); } for (int s : look.out()) strange |= m.getSlot(s).hasItem();
                    if (strange) { mine.remove(at); others.put(at, System.currentTimeMillis()); next(p); return false; } // somebody took it over
                    if (left > 0) { // still at it, or out of fuel or power
                        if (l.looks < 3) { mine.put(at, new Load(l.dim, l.in, l.out, p.level().getGameTime() + left * 200L, l.looks + 1)); next(p); return false; }
                        for (int s : look.in()) if (m.getSlot(s).hasItem()) { Gear.click(p, m, s, 0, ClickType.QUICK_MOVE); carried = true; return false; }
                    }
                    mine.remove(at); if (!look.ok()) { next(p); return false; }
                }
                raw = pick(p); if (raw == null || !look.cooks(p, raw)) { if (raw != null) { Item was = raw; raw = other(p, was); } if (raw == null) { next(p); return false; } }
                cols = look.in().length; n = Math.min(Craft.stock(raw), 64 * cols); if (Gear.free(p) < cols + 2) n = Math.min(n, 64 * Math.max(1, Gear.free(p) - 2));
                fuel = look.fuel() >= 0 && !p.containerMenu.getSlot(look.fuel()).hasItem(); Storage.dropUse(p); wait = 0; step = Step.FETCH;
            }
            case FETCH -> {
                Shift.note = "getting raw ore to smelt"; Map<Item, Integer> need = new LinkedHashMap<>(); need.put(raw, n);
                if (fuel) { Item f = Craft.fuelFor(p, n); if (f == null) { skip.add(raw); others.put(at, System.currentTimeMillis()); next(p); return false; } need.put(f, (int) Math.ceil(n / Craft.burns(f))); }
                int r = Craft.bring(p, need); if (r == 0) return false; carried = true;
                if (r < 0 || Craft.bag(p, raw) == 0) { skip.add(raw); next(p); return false; }
                n = Math.min(n, Craft.bag(p, raw)); column = 0; wait = 0; step = Step.LOAD;
            }
            case LOAD -> {
                Shift.note = "filling the furnace"; if (open(p) <= 0) return false; if (Craft.pump(p)) { wait = 0; return false; } if (wait < 3) return false;
                AbstractContainerMenu m = p.containerMenu; look = Ovens.look(m, at);
                if (column == 0 && (!look.ok() || !look.empty(m))) { others.put(at, System.currentTimeMillis()); next(p); return false; }
                if (column < look.in().length) { int per = Math.min(64, (n + look.in().length - 1) / look.in().length), have = Craft.bag(p, raw); if (have > 0) Craft.into(p, m, raw, look.in()[column], Math.min(per, have)); column++; wait = 0; return false; }
                step = look.fuel() < 0 ? Step.CLOSE : Step.FUEL; wait = 0;
            }
            case FUEL -> {
                if (open(p) <= 0) return false; if (Craft.pump(p)) { wait = 0; return false; } if (wait < 3) return false; AbstractContainerMenu m = p.containerMenu;
                int c = m.getSlot(look.in()[0]).getItem().getCount(); ItemStack f = m.getSlot(look.fuel()).getItem(); Item i = !f.isEmpty() ? f.getItem() : Craft.fuelInBag(p);
                if (i != null && Craft.burns(i) > 0) Craft.into(p, m, i, look.fuel(), Math.min((int) Math.ceil(c / Craft.burns(i)) - f.getCount(), Craft.bag(p, i)));
                wait = 0; step = Step.CLOSE;
            }
            case CLOSE -> {
                if (open(p) <= 0) return false; if (Craft.pump(p)) { wait = 0; return false; } if (wait < 4) return false;
                int most = 0, all = 0; for (int s : look.in()) if (p.containerMenu.getSlot(s).getItem().is(raw)) { int c = p.containerMenu.getSlot(s).getItem().getCount(); most = Math.max(most, c); all += c; }
                Item out = Worth.melted(raw).getItem(); if (all > 0) { mine.put(at.immutable(), new Load(p.level().dimension().location().toString(), raw, out, p.level().getGameTime() + (long) most * look.ticks() * 3 / 4, 0)); RunLog.add("Smelting " + all + " " + Craft.name(raw)); }
                next(p);
            }
        }
        return false;
    }
    private static void next(LocalPlayer p) { Storage.dropUse(p); Craft.clean(); step = Step.NEXT; wait = 0; }
    private static int open(LocalPlayer p) { int r = Storage.use(p, at); if (r < 0) { if (++fails > 3) { others.put(at, System.currentTimeMillis()); mine.remove(at); fails = 0; next(p); } return -1; } return r == 1 && p.tickCount % Lag.gap() == 0 ? 1 : 0; }
    /** The raw ore there's most of in the chests, when it's worth the fuel */
    private static Item pick(LocalPlayer p) { return other(p, null); }
    private static Item other(LocalPlayer p, Item not) {
        Item best = null; int most = 7; for (Item i : Craft.stocked()) if (i != not && !skip.contains(i) && Worth.raw(i) && !Fighter.KEEP.get().contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).toString())) { if (not != null && !look.cooks(p, i)) continue; int c = Craft.stock(i); if (c > most) { most = c; best = i; } }
        return best;
    }
}
