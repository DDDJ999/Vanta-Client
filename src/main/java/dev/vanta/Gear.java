package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;

/** What's in the bag: which tools still work, what to keep, what to put away, what to throw out. */
final class Gear {
    static final Set<Item> BUILDING = Set.of(Items.DIRT, Items.COBBLESTONE, Items.NETHERRACK, Items.STONE, Items.END_STONE,
        Items.COBBLED_DEEPSLATE, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF, Items.BASALT, Items.BLACKSTONE);
    private static final Set<Item> JUNK = Set.of(Items.GRAVEL, Items.CALCITE, Items.SMOOTH_BASALT, Items.DEEPSLATE, Items.ROTTEN_FLESH, Items.POISONOUS_POTATO, Items.POINTED_DRIPSTONE, Items.DRIPSTONE_BLOCK);

    static boolean rubble(ItemStack s) { return common(s.getItem()); }
    /** Plain tools are used up all the way, to be put together with another worn one. With something enchanted or named in the hotbar the last 15 uses of every tool are saved, because Baritone knows only one number for all. */
    static int least = 2;
    static void saving(LocalPlayer p) {
        int n = 2; for (int i = 0; i < 9; i++) { ItemStack s = p.getInventory().getItem(i); if (dear(s)) n = 15; }
        for (int i = 9; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (s.getItem() instanceof DiggerItem && dear(s)) n = 15; } // Baritone may fetch those into the hotbar
        least = n; if (told != n) { told = n; if (!Terrain.lend("itemSaverThreshold", n)) BaritoneLink.command("set itemSaverThreshold " + n); }
    }
    /** A tool or weapon with something on it that would be a pity to lose. Odds and ends of other mods, such as a saw or a wrench with data of its own, don't count: Baritone never wears those out. */
    private static boolean dear(ItemStack s) { return s.isDamageableItem() && (s.isEnchanted() || s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) || (s.getItem() instanceof TieredItem || s.getItem() instanceof TridentItem || s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem) && !Worth.plain(s)); }
    static int told = -1;
    /** Has enough durability or charge left to be worth using. */
    static boolean works(ItemStack s) {
        if (s.isEmpty()) return false;
        if (s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= (s.getItem() instanceof ArmorItem ? 15 : least)) return false;
        var e = s.getCapability(Capabilities.EnergyStorage.ITEM);
        return e == null || e.getMaxEnergyStored() <= 0 || e.getEnergyStored() > e.getMaxEnergyStored() / 20;
    }
    /** Hardness, or -1 for blocks that can't be dug or that throw an error when asked, as some multi-part machines do. */
    static float hardness(BlockState s, net.minecraft.world.level.BlockGetter l, net.minecraft.core.BlockPos b) { try { return s.getDestroySpeed(l, b); } catch (RuntimeException | LinkageError e) { return -1; } }
    /** Asks a mod's block or item something, and takes no for an answer when it breaks. */
    static boolean safely(java.util.function.BooleanSupplier q) { try { return q.getAsBoolean(); } catch (RuntimeException | LinkageError e) { return false; } }
    static boolean canMine(ItemStack s, BlockState b) { return works(s) && s.isCorrectToolForDrops(b); }

    static List<Block> blocks(Collection<? extends String> ids) {
        List<Block> l = new ArrayList<>();
        for (String s : ids) { var id = ResourceLocation.tryParse(s); if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) l.add(BuiltInRegistries.BLOCK.get(id)); }
        return l;
    }
    /** The part of the list the player's tools can mine. */
    static List<Block> mineable(LocalPlayer p, List<Block> list) {
        List<ItemStack> tools = p.getInventory().items.stream().filter(Gear::works).toList();
        return list.stream().filter(b -> { BlockState s = b.defaultBlockState(); return !s.requiresCorrectToolForDrops() || tools.stream().anyMatch(t -> safely(() -> t.isCorrectToolForDrops(s))); }).toList();
    }

    /** True when items can be moved around: no chest screen open and nothing on the cursor. The player's own inventory is fine. */
    // While a screen is on its way the server already has it open, and quietly ignores anything done to the bag
    static boolean handsFree(LocalPlayer p) { return !Shift.opening() && !Craft.busy() && !Mend.busy() && !Road.opening() && !Storage.opening() && !Pack.busy() && p.containerMenu == p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty(); }
    private static final java.util.regex.Pattern PRECIOUS = java.util.regex.Pattern.compile("backpack|shulker_box|warp_|wireless|terminal|satchel|pouch|dank|magnet|charm|amulet|grave_key|portable|key_ring|jetpack|remote|linker");
    /** Bags, warp stones, terminals and other things nobody wants to find in a random chest. */
    static boolean precious(ItemStack s) { return s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) || PRECIOUS.matcher(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()).find(); }
    static boolean gear(ItemStack s) {
        return precious(s) || s.getMaxStackSize() == 1 && !(s.getItem() instanceof BlockItem) || s.isDamageableItem() || s.is(Items.TOTEM_OF_UNDYING) || s.is(Items.TORCH) || s.is(Items.ARROW) || s.is(Items.WATER_BUCKET);
    }
    static int food(LocalPlayer p) { int n = Hunger.cakes(p) * 7 + (Pack.feeds(p) ? 32 : 0); for (ItemStack s : p.getInventory().items) if (Eater.safe(p, s)) n += s.getCount(); return n; }
    static int count(LocalPlayer p, Item i) { int n = p.getOffhandItem().is(i) ? p.getOffhandItem().getCount() : 0; for (ItemStack s : p.getInventory().items) if (s.is(i)) n += s.getCount(); return n; }

    /** Bag slots (0 to 35) whose contents should go into the chest. Keeps gear, 64 food and 128 building blocks. */
    static List<Integer> spare(LocalPlayer p, Set<Item> own) {
        List<Integer> out = new ArrayList<>();
        int food = 0, cakes = 0; Set<Integer> rest = blocks(p); Map<Object, Integer> kit = new HashMap<>(); Set<Integer> keep = keep(p); Map<Item, Integer> held = new HashMap<>(), order = new HashMap<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && Craft.due(s.getItem()) > order.getOrDefault(s.getItem(), 0) && !(keep.contains(i) && s.isDamageableItem())) { order.merge(s.getItem(), s.getCount(), Integer::sum); if (!Shift.keeps()) out.add(i); continue; } // the player ordered this
            if (!s.isEmpty() && (Shift.order() || Shift.bringing()) && held.merge(s.getItem(), s.getCount(), Integer::sum) <= Shift.mine.getOrDefault(s.getItem(), 0)) continue; // it was in the bag before
            int k = Kit.amount(s); if (k > 0 && kit.getOrDefault(Kit.key(s), 0) + s.getCount() <= k) { kit.merge(Kit.key(s), s.getCount(), Integer::sum); continue; }
            if (s.isEmpty() || keep.contains(i) || Shift.yard > 0 && Crops.keeps(p, i)) continue;
            if (gear(s)) { out.add(i); continue; } // found on the way: loot like anything else
            if (own.contains(s.getItem()) && held.merge(s.getItem(), s.getCount(), Integer::sum) <= Math.max(Shift.mine.getOrDefault(s.getItem(), 0), s.getMaxStackSize())) continue;
            if (Hunger.cake(s) && cakes < 2) { cakes += s.getCount(); continue; }
            if (Eater.safe(p, s) && food < 64) { food += s.getCount(); continue; }
            if (BUILDING.contains(s.getItem()) && rest.contains(i)) continue;
            out.add(i);
        }
        return out;
    }
    /** The gear that stays in the bag: what the player set out with, the best of each tool, and armor worth putting on. */
    private static Set<Integer> keep(LocalPlayer p) {
        Set<Integer> k = new HashSet<>(); Map<Item, Integer> n = new HashMap<>(), brought = new HashMap<>(); var inv = p.getInventory(); int totems = 0, arrows = 0, torches = 0, water = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i); if (s.isEmpty()) continue;
            int c = choice(s.getItem());
            if (c == 1 || c == 3 && (gear(s) || brought.merge(s.getItem(), s.getCount(), Integer::sum) <= s.getMaxStackSize())) { k.add(i); continue; }
            if (!gear(s)) continue;
            if (Mend.paired(p, s) || Extras.wants(p, s, true)) { k.add(i); continue; }
            if (s.is(Items.TOTEM_OF_UNDYING)) { if (totems++ < 3) k.add(i); continue; }
            if (s.is(Items.ARROW)) { if ((arrows += s.getCount()) <= 192) k.add(i); continue; }
            if (s.is(Items.TORCH)) { if ((torches += s.getCount()) <= 128) k.add(i); continue; }
            if (s.is(Items.WATER_BUCKET)) { if (water++ < 1) k.add(i); continue; }
            if (n.merge(s.getItem(), s.getCount(), Integer::sum) <= Shift.mine.getOrDefault(s.getItem(), 0)) k.add(i);
        }
        for (int t = 0; t < TOOLS.size(); t++) { int at = -1; double top = 0; for (int i = 0; i < 36; i++) { ItemStack s = inv.getItem(i); if (!s.is(TOOLS.get(t))) continue; double v = grade(s, t) + (k.contains(i) ? 0.01 : 0); if (v > top) { top = v; at = i; } } if (at >= 0) k.add(at); }
        int bow = -1; for (int i = 0; i < 36; i++) if (inv.getItem(i).getItem() instanceof BowItem && works(inv.getItem(i)) && (bow < 0 || k.contains(i))) bow = i; if (bow >= 0) k.add(bow);
        for (EquipmentSlot e : EquipmentSlot.values()) if (e.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
            int at = -1; double top = armor(p.getItemBySlot(e), e) + (p.getItemBySlot(e).isEmpty() ? 0 : 0.75);
            for (int i = 0; i < 36; i++) { ItemStack s = inv.getItem(i); if (s.getItem() instanceof ArmorItem && Port.slot(s) == e && armor(s, e) > top) { top = armor(s, e); at = i; } }
            if (at >= 0) k.add(at);
        }
        return k;
    }
    static boolean has(LocalPlayer p, EquipmentSlot e) { for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof ArmorItem && Port.slot(s) == e) return true; return false; }
    static int free(LocalPlayer p) { int n = 0; for (ItemStack s : p.getInventory().items) if (s.isEmpty()) n++; return n; }

    /** Throws out one stack of plain rubble. Returns false when there is none to spare. */
    static boolean dropJunk(LocalPlayer p, Set<Item> own, Set<Item> wanted) {
        var l = junk(p, own, wanted);
        if (l.isEmpty()) return false;
        int i = l.get(0);
        click(p, p.inventoryMenu, i < 9 ? i + 36 : i, 1, ClickType.THROW);
        return true;
    }
    /** How well a piece protects. 0 for pieces that shouldn't be worn. */
    static double armor(ItemStack s, EquipmentSlot e) {
        if (!(s.getItem() instanceof ArmorItem) || !works(s) || Port.binding(s)) return 0;
        double v = Port.bonus(s, e, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR)
            + Port.bonus(s, e, net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS) * 0.6;
        return v + Port.level(net.minecraft.world.item.enchantment.Enchantments.PROTECTION, s) * 0.8 + 0.01;
    }
    /** Puts on better armor from the bag, one piece a call. Never cursed pieces, and never over something that can't come off. */
    static boolean wear(LocalPlayer p) {
        if (!handsFree(p)) return false;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!(s.getItem() instanceof ArmorItem)) continue;
            EquipmentSlot e = Port.slot(s);
            if (e.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) continue;
            ItemStack on = p.getItemBySlot(e);
            double v = armor(s, e);
            if (v <= 0 || Port.binding(on)) continue;
            int slot = i < 9 ? i + 36 : i;
            if (on.isEmpty()) { click(p, p.inventoryMenu, slot, 0, ClickType.QUICK_MOVE); return true; }
            // things like jetpacks and worn backpacks aren't ordinary armor, so leave them on
            if (!(on.getItem() instanceof ArmorItem) || precious(on) || v < armor(on, e) + 0.75) continue;
            int body = 8 - e.getIndex();
            click(p, p.inventoryMenu, slot, 0, ClickType.PICKUP); click(p, p.inventoryMenu, body, 0, ClickType.PICKUP); click(p, p.inventoryMenu, slot, 0, ClickType.PICKUP);
            return true;
        }
        return false;
    }
    private static final java.util.regex.Pattern STONE = java.util.regex.Pattern.compile("(cobbled_|coarse_|rooted_)?(limestone|shale|rhyolite|schist|gneiss|gabbro|slate|dolomite|siltstone|mudstone|dacite|dirt|tuff|andesite|diorite|granite|deepslate|stone|cobblestone|gravel|netherrack|calcite|basalt|blackstone)");
    /** 0 = decided by itself, 1 = always keep, 2 = always throw away, 3 = keep, and bring a stack from home */
    static int choice(Item i) { String id = BuiltInRegistries.ITEM.getKey(i).toString(); return Fighter.BRING.get().contains(id) ? 3 : Fighter.KEEP.get().contains(id) ? 1 : Fighter.TOSS.get().contains(id) ? 2 : 0; }
    static void choice(Item i, int c) {
        String id = BuiltInRegistries.ITEM.getKey(i).toString(); List<String> k = new ArrayList<>(Fighter.KEEP.get()), t = new ArrayList<>(Fighter.TOSS.get()), w = new ArrayList<>(Fighter.BRING.get());
        k.remove(id); t.remove(id); w.remove(id); if (c == 3) w.add(id); Fighter.put(Fighter.BRING, w); if (c == 1) k.add(id); else if (c == 2) t.add(id);
        Fighter.put(Fighter.KEEP, k); Fighter.put(Fighter.TOSS, t);
    }
    /** Common stone, dirt and the like: nobody misses it. */
    static boolean common(Item i) { return JUNK.contains(i) || Worth.junk(i) || BUILDING.contains(i) || i instanceof BlockItem && STONE.matcher(BuiltInRegistries.ITEM.getKey(i).getPath()).matches(); }
    /** Something to throw away. Never anything named, enchanted, filled or worn, and never what the player marked to keep. */
    static boolean bad(ItemStack s, Set<Item> own, Set<Item> wanted) {
        if (s.isEmpty() || precious(s) || own.contains(s.getItem()) || wanted.contains(s.getItem()) || Hunt.wanted(s)) return false;
        int c = choice(s.getItem());
        if (c == 0 && !Shift.mine.containsKey(s.getItem()) && Worth.scrap(net.minecraft.client.Minecraft.getInstance().player, s)) return true;
        if (!s.isComponentsPatchEmpty()) return false; if (c != 1 && Clean.full(s.getItem())) return true;
        return c == 2 || c == 0 && common(s.getItem());
    }
    /** The kinds of tool worth having one of */
    private static final List<net.minecraft.tags.TagKey<Item>> TOOLS = List.of(net.minecraft.tags.ItemTags.PICKAXES, net.minecraft.tags.ItemTags.SWORDS, net.minecraft.tags.ItemTags.AXES, net.minecraft.tags.ItemTags.SHOVELS);
    private static double grade(ItemStack s, int kind) {
        if (!works(s)) return 0;
        if (kind == 1) return Fighter.score(s);
        BlockState b = (kind == 0 ? Blocks.STONE : kind == 2 ? Blocks.OAK_LOG : Blocks.DIRT).defaultBlockState();
        double v = s.getDestroySpeed(b) + Port.level(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY, s) * 2;
        if (kind == 0) { if (s.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState())) v += 20; else if (s.isCorrectToolForDrops(Blocks.DIAMOND_ORE.defaultBlockState())) v += 10; }
        return v;
    }
    static double best(LocalPlayer p, int kind) { double v = 0; for (ItemStack s : p.getInventory().items) if (s.is(TOOLS.get(kind))) v = Math.max(v, grade(s, kind)); return v; }
    /** Goes without armor, a pickaxe or a weapon */
    static boolean lacking(LocalPlayer p) {
        for (EquipmentSlot e : EquipmentSlot.values()) if (e.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && p.getItemBySlot(e).isEmpty() && !has(p, e)) return true;
        return best(p, 0) == 0 && !Shift.loot && !p.getInventory().items.stream().anyMatch(s -> works(s) && s.isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState())) || !armed(p);
    }
    static boolean armed(LocalPlayer p) { for (ItemStack s : p.getInventory().items) if (!(s.getItem() instanceof ShovelItem || s.getItem() instanceof PickaxeItem || s.getItem() instanceof HoeItem) && Fighter.score(s) > 4) return true; return false; }
    /** Something in a home chest that beats what the player has: armor, a pickaxe, sword, axe or shovel, or an item marked to bring. */
    /** Of several better pieces for the same place only the best one is taken, or it would put them on one after the other and carry the rest to the next chest. */
    static boolean top(LocalPlayer p, AbstractContainerMenu m, ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem)) return true; EquipmentSlot e = Port.slot(s); double v = armor(s, e);
        for (Slot x : m.slots) if (x.container != p.getInventory() && x.getItem() != s && x.getItem().getItem() instanceof ArmorItem && Port.slot(x.getItem()) == e && armor(x.getItem(), e) > v + 0.01 && x.mayPickup(p) && upgrade(p, x.getItem())) return false;
        for (Item i : Craft.there()) if (i instanceof ArmorItem && i != s.getItem()) { ItemStack k = new ItemStack(i); if (Port.slot(k) == e && armor(k, e) > v + 0.75 && upgrade(p, k)) return false; } return true;
    }
    static boolean upgrade(LocalPlayer p, ItemStack s) {
        if (choice(s.getItem()) == 3 && count(p, s.getItem()) < s.getMaxStackSize()) return true;
        if (!Fighter.GEAR.get()) return false;
        if (s.getItem() instanceof ArmorItem) {
            EquipmentSlot e = Port.slot(s); ItemStack on = p.getItemBySlot(e);
            if (e.getType() != EquipmentSlot.Type.HUMANOID_ARMOR || !on.isEmpty() && (!(on.getItem() instanceof ArmorItem) || precious(on) || Port.binding(on))) return false;
            double have = armor(on, e); for (ItemStack i : p.getInventory().items) if (i.getItem() instanceof ArmorItem && Port.slot(i) == e) have = Math.max(have, armor(i, e));
            return armor(s, e) > (have == 0 ? 0 : have + 0.75);
        }
        for (int k = 0; k < TOOLS.size(); k++) if (s.is(TOOLS.get(k))) { double have = best(p, k), v = grade(s, k); return v > 1 && (k < 2 ? v > have * 1.15 + 0.1 : have == 0); }
        return false;
    }
    /** Brings a better weapon from the bag to the hotbar, where the fighting looks for one. */
    static boolean arm(LocalPlayer p) {
        if (!handsFree(p)) return false;
        double hot = 0; for (int i = 0; i < 9; i++) hot = Math.max(hot, Fighter.score(p.getInventory().getItem(i)));
        int from = -1; double top = Math.max(4, hot * 1.15); for (int i = 9; i < 36; i++) { double v = Fighter.score(p.getInventory().getItem(i)); if (v > top) { top = v; from = i; } }
        if (from < 0) return false;
        // the first slot is Baritone's for the pickaxe and the last for blocks: it would take them right back
        int to = -1; for (int i = 1; i < 8 && to < 0; i++) if (p.getInventory().getItem(i).isEmpty()) to = i;
        for (int i = 1; i < 8 && to < 0; i++) if (p.getInventory().getItem(i).is(net.minecraft.tags.ItemTags.SWORDS)) to = i;
        for (int i = 7; i > 0 && to < 0; i--) if (!gear(p.getInventory().getItem(i)) && !Port.edible(p.getInventory().getItem(i))) to = i;
        if (to < 0) return false;
        click(p, p.inventoryMenu, from, to, ClickType.SWAP);
        return true;
    }
    /** The stacks of building blocks that stay for bridges: the fullest ones, two at most, so that scraps never take up places. */
    static Set<Integer> blocks(LocalPlayer p) {
        List<Integer> l = new ArrayList<>(); for (int i = 0; i < 36; i++) if (BUILDING.contains(p.getInventory().getItem(i).getItem())) l.add(i); l.sort(Comparator.comparingInt((Integer i) -> -p.getInventory().getItem(i).getCount()));
        Set<Integer> k = new HashSet<>(); int n = 0; for (int i : l) { if (n >= 100 || k.size() >= 3) break; k.add(i); n += p.getInventory().getItem(i).getCount(); } return k;
    }
    private static int tidyAt;
    /** Puts two halves of the same thing together. One pair at a time, with nothing open and nothing on the cursor. True when it did. */
    static boolean merge(LocalPlayer p) {
        if (p.containerMenu != p.inventoryMenu || !p.inventoryMenu.getCarried().isEmpty() || p.tickCount - tidyAt < 10 + 4 * Lag.gap() && p.tickCount >= tidyAt || !handsFree(p)) return false; tidyAt = p.tickCount;
        for (int a = 35; a >= 0; a--) { ItemStack s = p.getInventory().getItem(a); if (s.isEmpty() || !s.isStackable() || s.getCount() >= s.getMaxStackSize() || a == p.getInventory().selected) continue;
            for (int b = 0; b < a; b++) { ItemStack t = p.getInventory().getItem(b); if (t.getCount() >= t.getMaxStackSize() || !ItemStack.isSameItemSameComponents(s, t)) continue; var m = p.inventoryMenu; int x = a < 9 ? a + 36 : a, y = b < 9 ? b + 36 : b;
                click(p, m, x, 0, ClickType.PICKUP); click(p, m, y, 0, ClickType.PICKUP); if (!m.getCarried().isEmpty()) click(p, m, x, 0, ClickType.PICKUP); return true; } }
        return false;
    }
    /** Bag slots holding rubbish that can go. Two stacks of building blocks stay, for bridges. */
    static List<Integer> junk(LocalPlayer p, Set<Item> own, Set<Item> wanted) {
        List<Integer> out = new ArrayList<>(); Set<Integer> keep = null;
        Set<Integer> rest = blocks(p);
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!bad(s, own, wanted) || Kit.amount(s) > 0) continue;
            if (gear(s) && choice(s.getItem()) == 0) { if (keep == null) keep = keep(p); if (keep.contains(i)) continue; } // the best of each kind stays, poor as it may be
            if (BUILDING.contains(s.getItem()) && choice(s.getItem()) == 0 && rest.contains(i)) continue;
            out.add(i);
        }
        return out;
    }
    static void click(LocalPlayer p, AbstractContainerMenu m, int slot, int button, ClickType t) { Minecraft.getInstance().gameMode.handleInventoryMouseClick(m.containerId, slot, button, t, p); }
}
