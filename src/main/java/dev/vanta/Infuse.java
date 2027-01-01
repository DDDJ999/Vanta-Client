package dev.vanta;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.neoforged.fml.ModList;

/** Enchants its gear at an Enchanting Infuser near home, with the mod's own buttons. The infuser keeps an item when its screen closes, so what's in there is remembered until it's back in the bag. */
final class Infuse {
    static boolean here() { return ModList.get().isLoaded("enchantinginfuser"); }

    // ---------------------------------------------------------------- the mod

    private static final String MENU = "fuzs.enchantinginfuser.world.inventory.InfuserMenu";
    private static boolean looked; private static Method level, most, cost, valid, send; private static Object more, less;
    private static boolean ready() {
        if (looked) return send != null; looked = true; if (!here()) return false;
        try {
            Class<?> m = Class.forName(MENU), op = Class.forName("fuzs.enchantinginfuser.network.client.ServerboundEnchantmentLevelMessage$Operation"); send = m.getMethod("clickClientEnchantmentLevelButton", net.minecraft.core.Holder.class, int.class, op);
            most = m.getMethod("getAvailableEnchantmentLevel", net.minecraft.core.Holder.class); cost = m.getMethod("getEnchantingCost"); valid = m.getMethod("getAllEnchantments"); level = m.getMethod("getItemEnchantments"); more = op.getField("ADD").get(null); less = op.getField("REMOVE").get(null);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { send = null; RunLog.add("I can't use this version of the Enchanting Infuser: " + e); }
        return send != null;
    }
    private static boolean menu(AbstractContainerMenu m) { return m.getClass().getName().equals(MENU); }
    /** One level up or down, the way the arrows on the screen do it: in the open menu first, then told to the server. -1 when it says no. */
    private static int click(LocalPlayer p, Enchantment e, boolean up) throws ReflectiveOperationException {
        int was = offered(p).getOrDefault(e, 0), n = was + (up ? 1 : -1); if (n < 0) return -1; send.invoke(p.containerMenu, Port.holder(e), was, up ? more : less); return offered(p).getOrDefault(e, 0) == n ? n : -1; // the mod tells the server itself
    }
    /** Everything the infuser could put on it, and the level it's at right now */
    @SuppressWarnings("unchecked") private static Map<Enchantment, Integer> offered(LocalPlayer p) throws ReflectiveOperationException {
        var now = (net.minecraft.world.item.enchantment.ItemEnchantments) level.invoke(p.containerMenu); Map<Enchantment, Integer> m = new LinkedHashMap<>(); for (var h : (Set<net.minecraft.core.Holder<Enchantment>>) valid.invoke(p.containerMenu)) m.put(h.value(), now.getLevel(h)); return m;
    }
    private static int top(LocalPlayer p, Enchantment e) throws ReflectiveOperationException { return (Integer) most.invoke(p.containerMenu, Port.holder(e)); }

    // ---------------------------------------------------------------- where it stands

    private static BlockPos spot; private static boolean advanced; private static long scanned;
    private static boolean infuser(BlockState s) { for (Class<?> c = s.getBlock().getClass(); c != null; c = c.getSuperclass()) if (c.getName().equals("fuzs.enchantinginfuser.world.level.block.InfuserBlock")) return true; return false; }
    private static boolean better(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains("advanced"); }
    /** An infuser within 40 blocks of home, the advanced one first. */
    static BlockPos find(LocalPlayer p) {
        if (System.currentTimeMillis() - scanned < 5000) return spot; Home.Spot h = Home.spot(); if (h == null || !here() || !h.near(p, 64)) return null; scanned = System.currentTimeMillis(); spot = null; advanced = false; double best = 1e9;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (p.level().getChunk((h.pos().getX() >> 4) + x, (h.pos().getZ() >> 4) + z, ChunkStatus.FULL, false) instanceof LevelChunk c)
            for (var b : c.getBlockEntities().values()) { double d = b.getBlockPos().distSqr(h.pos()); if (d > 40 * 40 || !infuser(b.getBlockState())) continue; boolean a = better(b.getBlockState()); if (a) d -= 1e4; if (d < best) { best = d; spot = b.getBlockPos().immutable(); advanced = a; } }
        return spot;
    }

    // ---------------------------------------------------------------- what to put on what

    private static final String[][] WISH = {
        {"efficiency", "unbreaking", "fortune", "mending"}, {"sharpness", "looting", "unbreaking", "mending", "sweeping_edge", "fire_aspect", "ensorcellation:leech", "apotheosis:scavenger"},
        {"protection", "unbreaking", "mending", "ensorcellation:vitality"}, {"protection", "unbreaking", "mending"}, {"protection", "unbreaking", "respiration", "mending", "aqua_affinity"}, {"protection", "feather_falling", "unbreaking", "mending", "depth_strider", "apotheosis:stable_footing"},
        {"efficiency", "unbreaking", "mending", "apotheosis:chainsaw"}, {"efficiency", "unbreaking", "mending"}, {"power", "unbreaking", "flame", "punch", "infinity"}};
    /** Pickaxe, sword, chest, legs, head, feet, axe, shovel, bow: in this order. -1 for anything else. */
    private static int kind(ItemStack s) {
        if (s.getItem() instanceof ArmorItem a) return switch (a.getEquipmentSlot()) { case CHEST -> 2; case LEGS -> 3; case HEAD -> 4; case FEET -> 5; default -> -1; };
        return s.is(net.minecraft.tags.ItemTags.PICKAXES) ? 0 : s.is(net.minecraft.tags.ItemTags.SWORDS) ? 1 : s.is(net.minecraft.tags.ItemTags.AXES) ? 6 : s.is(net.minecraft.tags.ItemTags.SHOVELS) ? 7 : s.getItem() instanceof BowItem ? 8 : -1;
    }
    private static Enchantment ench(String s) { return Port.ench(s); }
    /** Good enough to spend levels on: iron or better, not worn, not named, and its owner's. */
    private static boolean worthy(ItemStack s) {
        if (s.isEmpty() || !Gear.works(s) || s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) || !s.isEnchantable() && !s.isEnchanted() || Gear.precious(s)) return false;
        if (s.isDamageableItem() && s.getDamageValue() * 2 > s.getMaxDamage()) return false;
        if (s.getItem() instanceof TieredItem t && (t.getTier() == Tiers.WOOD || t.getTier() == Tiers.STONE || t.getTier() == Tiers.GOLD)) return false;
        return !(s.getItem() instanceof ArmorItem a) || a.getMaterial() != ArmorMaterials.LEATHER && a.getMaterial() != ArmorMaterials.GOLD && a.getMaterial() != ArmorMaterials.CHAIN;
    }
    private static final Map<String, Long> tried = new HashMap<>();
    private static String key(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()) + " " + s.getEnchantments(); }
    /** The place in the inventory of what it would enchant next: 0 to 35 in the bag, 36 to 39 worn, -1 for nothing. */
    static int next(LocalPlayer p) {
        long now = System.currentTimeMillis();
        for (int k = 0; k < WISH.length; k++) {
            int at = -1; double top = -1;
            for (int i = 0; i < 40; i++) { ItemStack s = p.getInventory().getItem(i); if (kind(s) != k || i < 36 && k >= 2 && k <= 5 || !worthy(s)) continue; double v = s.getMaxDamage() * (s.isEnchanted() ? 1.5 : 1) - s.getDamageValue(); if (v > top) { top = v; at = i; } } // armor only when it's worn
            if (at < 0) continue; ItemStack s = p.getInventory().getItem(at); if (now - tried.getOrDefault(key(s), 0L) < 3_600_000) continue;
            if (s.isEnchanted()) { if (!advanced) continue; var has = Port.enchants(s); int miss = 0; for (int w = 0; w < Math.min(3, WISH[k].length); w++) if (!has.containsKey(ench(WISH[k][w]))) miss++; if (miss == 0) continue; }
            return at;
        }
        return -1;
    }
    static int budget(LocalPlayer p) { return p.getAbilities().instabuild ? 1000 : Math.max(0, p.experienceLevel - Fighter.KEEP_LEVELS.get()); }
    static final int LEAST = 10;
    /** For the menu */
    static String line(LocalPlayer p) {
        if (!here()) return "The Enchanting Infuser isn't installed."; if (!Home.set()) return "Set home first."; if (!pending().isEmpty()) return "Your " + pending() + " is still in the infuser. I get it on the next visit."; BlockPos b = find(p); if (b == null) return Home.spot().near(p, 64) ? "I see no infuser within 40 blocks of home." : "Come home, so I can look for the infuser.";
        int n = next(p); return (advanced ? "Advanced infuser at " : "Infuser at ") + b.toShortString() + ". " + (n < 0 ? "Nothing to enchant." : "Next: " + p.getInventory().getItem(n).getHoverName().getString() + (budget(p) < LEAST ? ", from " + (LEAST + Fighter.KEEP_LEVELS.get()) + " levels on" : ""));
    }

    // ---------------------------------------------------------------- what's in there right now

    private static BlockPos inAt; private static Item in; private static String inDim = ""; private static boolean read; private static int from = -1;
    private static java.nio.file.Path file() { return Team.DIR.resolveSibling("infuser-" + Integer.toHexString((Home.where() + Minecraft.getInstance().getUser().getName()).hashCode()) + ".txt"); }
    private static void remember(LocalPlayer p, Item i) {
        in = i; inAt = i == null ? null : at; inDim = p.level().dimension().location().toString(); String s = i == null ? "" : inDim + " " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + BuiltInRegistries.ITEM.getKey(i); var f = file();
        RunLog.OUT.execute(() -> { try { java.nio.file.Files.createDirectories(f.getParent()); if (s.isEmpty()) java.nio.file.Files.deleteIfExists(f); else java.nio.file.Files.writeString(f, s); } catch (java.io.IOException e) { /* it still knows until the game closes */ } });
    }
    private static void recall() {
        if (read || Home.where() == null) return; read = true; if (in != null) return;
        try { if (java.nio.file.Files.exists(file())) { String[] a = java.nio.file.Files.readString(file()).trim().split(" "); if (a.length == 5) { inDim = a[0]; inAt = new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])); in = BuiltInRegistries.ITEM.get(ResourceLocation.parse(a[4])); from = -1; } } } catch (java.io.IOException | RuntimeException e) { /* nothing to fetch then */ }
    }
    static String pending() { recall(); return in == null ? "" : Craft.name(in); }
    /** Right before the screen closes or it gives up: whatever is in there goes back into the bag first. */
    static void rescue(LocalPlayer p) {
        if (p == null || in == null || !menu(p.containerMenu)) return; AbstractContainerMenu m = p.containerMenu;
        ItemStack c = m.getCarried(); if (!c.isEmpty()) for (Slot q : m.slots) if (q.index > 4 && q.index < 41 && !q.hasItem()) { Gear.click(p, m, q.index, 0, ClickType.PICKUP); break; }
        if (m.getSlot(0).getItem().is(in)) Gear.click(p, m, 0, 0, ClickType.QUICK_MOVE); if (!m.getSlot(0).hasItem() && m.getCarried().isEmpty()) remember(p, null);
    }

    // ---------------------------------------------------------------- a visit

    private enum Step { NEXT, OPEN, PUT, CHOOSE, SURE, ENCHANT, TAKE }
    private static Step step = Step.NEXT; private static boolean running, custom, changed, once; private static BlockPos at; private static int wait, total, fails, turn; private static ItemStack item = ItemStack.EMPTY; private static String said = "";
    private static final Map<Enchantment, Integer> wish = new LinkedHashMap<>(); private static final Map<Enchantment, Integer> chosen = new LinkedHashMap<>(); private static final Set<Enchantment> full = new HashSet<>();
    static int done;
    /** What the player asked for by hand: this item, these enchantments */
    private static ItemStack order = ItemStack.EMPTY; private static final Map<Enchantment, Integer> orderOf = new LinkedHashMap<>();
    static boolean busy() { return running; }
    static void begin() { running = false; step = Step.NEXT; wait = total = fails = 0; }
    static void quit(LocalPlayer p) { if (!running) return; running = false; rescue(p); if (p != null) Storage.dropUse(p); if (in != null) Fighter.say("Your " + Craft.name(in) + " is still in the infuser at " + inAt.toShortString() + ". I'll get it on the next visit."); step = Step.NEXT; order = ItemStack.EMPTY; }
    static void newWorld() { running = false; step = Step.NEXT; in = null; inAt = null; read = false; tried.clear(); spot = null; scanned = 0; order = ItemStack.EMPTY; }

    /** Why it can't go there now, or null */
    static String check(LocalPlayer p) { return !here() ? "The Enchanting Infuser isn't installed." : !Home.set() || Home.foreign() ? "Set home first." : !Home.spot().near(p, 64) ? "Come home first." : find(p) == null && pending().isEmpty() ? "I see no infuser within 40 blocks of home." : !ready() ? "I can't use this version of the Enchanting Infuser." : null; }
    static void ask(ItemStack s, Map<Enchantment, Integer> w) { order = s.copy(); orderOf.clear(); w.forEach((e, n) -> { if (n > 0) orderOf.put(e, n); }); }
    static void ask() { order = ItemStack.EMPTY; tried.clear(); }

    /** By itself, on a visit home. True when there's nothing left to do. */
    static boolean home(LocalPlayer p) {
        recall(); if (!running && (in == null && (!Fighter.INFUSE.get() || budget(p) < LEAST) || find(p) == null && in == null || !ready() || in == null && next(p) < 0)) return true;
        return run(p) != null;
    }
    /** When the player asked for it. Null while it's at it, then what came of it. */
    static String visit(LocalPlayer p) { String s = run(p); return s; }

    private static String run(LocalPlayer p) {
        if (!running) { running = true; once = false; total = fails = 0; step = Step.NEXT; said = ""; }
        if (++total > 2400) { rescue(p); return finish(p, "The infuser took too long."); }
        wait++; Shift.note = "at the infuser";
        try { return tick(p); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e) { rescue(p); RunLog.add("The infuser didn't work: " + e); send = null; if (e instanceof RuntimeException || e instanceof LinkageError) Report.crashed(e); return finish(p, "I can't use this version of the Enchanting Infuser."); }
    }
    private static String finish(LocalPlayer p, String s) { running = false; Storage.dropUse(p); order = ItemStack.EMPTY; step = Step.NEXT; return said.isEmpty() ? s : said; }
    private static void to(Step s) { step = s; wait = 0; }
    /** 1 = the screen is there and it's time for the next click */
    private static int open(LocalPlayer p) {
        int r = Storage.use(p, at); if (r < 0) { fails++; return -1; } if (r == 0) return 0;
        if (!menu(p.containerMenu)) { fails = 99; return -1; } return p.tickCount % Lag.gap() == 0 ? 1 : 0;
    }

    private static String tick(LocalPlayer p) throws ReflectiveOperationException {
        AbstractContainerMenu m = p.containerMenu;
        if (fails > 4) { if (in != null && !menu(m)) RunLog.add("I can't get to the infuser at " + inAt.toShortString()); rescue(p); return finish(p, "I can't get to the infuser."); }
        // its screen went away with the item still inside: open it again and take it out
        if (in != null && step != Step.NEXT && step != Step.OPEN && step != Step.TAKE && !menu(m)) { to(Step.TAKE); }
        switch (step) {
            case NEXT -> {
                Storage.dropUse(p); custom = false; changed = false; wish.clear(); chosen.clear(); full.clear(); turn = 0; item = ItemStack.EMPTY;
                if (in != null) { if (!inDim.equals(p.level().dimension().location().toString())) return finish(p, ""); if (!p.level().isLoaded(inAt) || !infuser(p.level().getBlockState(inAt))) { remember(p, null); return null; } at = inAt; to(Step.TAKE); return null; }
                if (once) return finish(p, ""); // only what was asked for
                at = find(p); if (at == null) return finish(p, "I see no infuser within 40 blocks of home.");
                int i = -1;
                if (!order.isEmpty()) { for (int k = 0; k < 40 && i < 0; k++) if (ItemStack.isSameItemSameComponents(p.getInventory().getItem(k), order)) i = k; if (i < 0) return finish(p, "I don't have that item any more."); custom = once = true; wish.putAll(orderOf); order = ItemStack.EMPTY; }
                else { if (!Fighter.INFUSE.get() && !said.isEmpty()) return finish(p, ""); i = budget(p) < LEAST ? -1 : next(p); if (i < 0) return finish(p, budget(p) < LEAST ? "I need " + (LEAST + Fighter.KEEP_LEVELS.get()) + " levels for the infuser and have " + p.experienceLevel + "." : "Nothing to enchant right now."); for (String s : WISH[kind(p.getInventory().getItem(i))]) { Enchantment e = ench(s); if (e != null) wish.put(e, 99); } }
                from = i; item = p.getInventory().getItem(i).copy(); if (!custom) tried.put(key(item), System.currentTimeMillis()); to(Step.OPEN);
            }
            case OPEN -> {
                if (open(p) <= 0) return null;
                if (m.getSlot(0).hasItem()) return finish(p, "Somebody's " + m.getSlot(0).getItem().getHoverName().getString() + " is in the infuser."); // never touch that
                int s = slot(m, p, from); if (s < 0 || !ItemStack.isSameItemSameComponents(m.getSlot(s).getItem(), item)) { to(Step.NEXT); if (++fails > 4) return null; return null; }
                if (item.getCount() > 1) return finish(p, "That's a whole stack. Hold a single one.");
                remember(p, item.getItem()); Gear.click(p, m, s, 0, ClickType.QUICK_MOVE); to(Step.PUT);
            }
            case PUT -> { // the server answers with what it can put on
                if (open(p) <= 0) return null; if (!m.getSlot(0).hasItem()) { if (wait > 40) { remember(p, null); to(Step.NEXT); fails++; } return null; }
                if (offered(p).isEmpty()) { if (wait < 50 + 5 * Lag.gap()) return null; note(item.getHoverName().getString() + ": the infuser offers nothing for it."); to(Step.TAKE); return null; }
                if (wait < 6) return null; to(Step.CHOOSE);
            }
            case CHOOSE -> { // one level each in turn, the first ones first, as long as the levels last
                if (open(p) <= 0) return null; var now = offered(p); int clicks = 0;
                while (clicks < 3) {
                    Enchantment e = null; List<Enchantment> l = new ArrayList<>(wish.keySet());
                    for (int k = 0; k < l.size() && e == null; k++) { Enchantment x = l.get((turn + k) % l.size()); if (full.contains(x)) continue; if (!now.containsKey(x) || clash(x, now)) { full.add(x); continue; } if (now.get(x) >= Math.min(wish.get(x), top(p, x))) { full.add(x); continue; } e = x; turn = (turn + k + 1) % l.size(); }
                    if (e == null) { to(Step.SURE); return null; }
                    int n = click(p, e, true); clicks++; if (n < 0) { full.add(e); continue; }
                    if ((Integer) cost.invoke(m) > budget(p)) { click(p, e, false); clicks++; full.add(e); } else { changed = true; chosen.put(e, n); }
                    now = offered(p);
                }
            }
            case SURE -> {
                if (open(p) <= 0 || wait < 6 + 2 * Lag.gap()) return null; int c = (Integer) cost.invoke(m);
                // an ordinary infuser enchants a thing only once: better to come back with more levels than to waste that on a single point
                Enchantment first = null; for (Enchantment e : wish.keySet()) if (offered(p).containsKey(e) && top(p, e) > 0) { first = e; break; }
                boolean poor = !custom && (first == null || chosen.getOrDefault(first, offered(p).getOrDefault(first, 0)) * 2 < first.getMaxLevel());
                if (!changed || poor || c > budget(p) || !m.clickMenuButton(p, 0)) { note(item.getHoverName().getString() + ": " + (!changed ? custom ? "the infuser can't put any of that on it, or it costs too much." : "nothing better on offer." : "that takes more levels, or more bookshelves around the infuser.")); to(Step.TAKE); return null; }
                Minecraft.getInstance().gameMode.handleInventoryButtonClick(m.containerId, 0); to(Step.ENCHANT);
            }
            case ENCHANT -> {
                if (open(p) <= 0) return null; ItemStack s = m.getSlot(0).getItem(); boolean on = !s.isEmpty() && !Objects.equals(s.getEnchantments(), item.getEnchantments());
                if (!on && wait < 60 + 5 * Lag.gap()) return null;
                if (on) { done++; StringJoiner j = new StringJoiner(", "); chosen.forEach((e, n) -> j.add(Port.name(e, n))); note("Enchanted " + s.getItem().getDescription().getString() + ": " + j + "."); Fighter.say(said); } else note("The infuser didn't take the levels.");
                to(Step.TAKE);
            }
            case TAKE -> {
                if (open(p) <= 0) return null; m = p.containerMenu;
                if (!m.getCarried().isEmpty()) { int s = from >= 0 ? slot(m, p, from) : -1; if (s >= 0 && !m.getSlot(s).hasItem()) Gear.click(p, m, s, 0, ClickType.PICKUP); else rescue(p); wait = 0; return null; }
                ItemStack s = m.getSlot(0).getItem();
                if (s.isEmpty()) { if (wait < 10) return null; remember(p, null); to(Step.NEXT); return null; } // back in the bag
                if (!s.is(in)) { RunLog.add("There's something else in the infuser now"); remember(p, null); return finish(p, "There's something else in the infuser now."); }
                int back = from >= 0 ? slot(m, p, from) : -1;
                if (back >= 0 && !m.getSlot(back).hasItem() && m.getSlot(back).mayPlace(s)) { Gear.click(p, m, 0, 0, ClickType.PICKUP); Gear.click(p, m, back, 0, ClickType.PICKUP); }
                else Gear.click(p, m, 0, 0, ClickType.QUICK_MOVE);
                if (m.getSlot(0).hasItem() && ++fails > 4) { Fighter.say("My bag is full, so your " + Craft.name(in) + " is still in the infuser."); return finish(p, ""); }
            }
        }
        return null;
    }
    private static void note(String s) { said = s; RunLog.add(s); }
    private static boolean clash(Enchantment x, Map<Enchantment, Integer> now) { for (var e : now.entrySet()) if (e.getValue() > 0 && e.getKey() != x && !Port.together(e.getKey(), x)) return true; return false; }
    /** The screen's slot for a place in the inventory */
    private static int slot(AbstractContainerMenu m, LocalPlayer p, int i) { for (Slot q : m.slots) if (q.container == p.getInventory() && q.getContainerSlot() == i) return q.index; return -1; }

    // ---------------------------------------------------------------- picking by hand

    /** What could go on this item, for the menu. The infuser has the last word. */
    static List<Enchantment> choices(ItemStack s) {
        List<Enchantment> l = new ArrayList<>(); if (s.isEmpty()) return l; int k = kind(s); List<Enchantment> first = new ArrayList<>(); if (k >= 0) for (String x : WISH[k]) first.add(ench(x));
        for (Enchantment e : Port.enchantments()) if (Gear.safely(() -> !Port.curse(e) && (e.canEnchant(s) || s.supportsEnchantment(Port.holder(e))))) l.add(e);
        l.sort(Comparator.comparingInt((Enchantment e) -> first.indexOf(e) < 0 ? 99 : first.indexOf(e)).thenComparing(e -> e.description().getString())); return l;
    }
}
