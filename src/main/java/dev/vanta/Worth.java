package dev.vanta;

import java.util.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.common.Tags;

/** Is this worth carrying home? Looks at what the pack's recipes can do with it. When it isn't sure, the answer is yes. */
final class Worth {
    /** In how many recipes each item is an ingredient, and what it smelts into. Filled once per server on the recipe thread. */
    private static volatile Map<Item, Integer> uses = Map.of(); private static volatile Map<Item, ItemStack> melts = Map.of(); private static volatile Map<Item, Boolean> verdict = new java.util.concurrent.ConcurrentHashMap<>();
    static void index(List<Recipe<?>> all, RegistryAccess access) {
        Map<Item, Integer> u = new HashMap<>(); Map<Item, ItemStack> s = new HashMap<>();
        for (Recipe<?> r : all) try {
            Set<Item> in = new HashSet<>(); for (Ingredient g : r.getIngredients()) for (ItemStack x : g.getItems()) in.add(x.getItem());
            for (Item i : in) u.merge(i, 1, Integer::sum);
            if (r.getType() == RecipeType.SMELTING) { ItemStack out = r.getResultItem(access); if (!out.isEmpty()) for (Item i : in) s.putIfAbsent(i, out); }
        } catch (RuntimeException | LinkageError e) { /* one odd recipe doesn't matter */ }
        uses = u; melts = s; verdict = new java.util.concurrent.ConcurrentHashMap<>();
    }
    static boolean ready() { return !uses.isEmpty(); }
    static int uses(Item i) { return uses.getOrDefault(i, 0); }

    // ---------------------------------------------------------------- ores and what they smelt into

    private static final TagKey<Item> RAW = ItemTags.create(ResourceLocation.fromNamespaceAndPath("c", "raw_materials"));
    /** A raw ore, or an ore block picked up whole */
    static boolean raw(Item i) { ItemStack s = new ItemStack(i); return (s.is(RAW) || s.is(Tags.Items.ORES)) && melts.containsKey(i); }
    /** What a furnace makes of one, or an empty stack */
    static ItemStack melted(Item i) { return melts.getOrDefault(i, ItemStack.EMPTY); }

    // ---------------------------------------------------------------- rubbish

    /** No recipe asks for these, or not one that matters, and still they're good to have */
    private static final Set<Item> GOOD = Set.of(Items.NAME_TAG, Items.SADDLE, Items.LEAD, Items.SPONGE, Items.WET_SPONGE, Items.COBWEB, Items.BELL, Items.ENDER_PEARL, Items.EXPERIENCE_BOTTLE, Items.TOTEM_OF_UNDYING, Items.LILY_PAD, Items.TURTLE_SCUTE, Items.TURTLE_EGG, Items.SNIFFER_EGG, Items.EGG, Items.MAP, Items.FILLED_MAP, Items.BUNDLE, Items.SPYGLASS, Items.FIREWORK_ROCKET, Items.FIREWORK_STAR, Items.BONE_MEAL, Items.FIRE_CHARGE);
    private static final Set<Item> BAD = Set.of(Items.ROTTEN_FLESH, Items.POISONOUS_POTATO, Items.DEAD_BUSH, Items.SHORT_GRASS, Items.TALL_GRASS, Items.FERN, Items.LARGE_FERN, Items.SEAGRASS);
    /** Rubbish whoever carries it. Only what Minecraft itself brings: a mod's item may be good for something recipes don't show. */
    static boolean junk(Item i) {
        if (!ready()) return BAD.contains(i);
        return verdict.computeIfAbsent(i, Worth::judge);
    }
    private static boolean judge(Item i) {
        try {
            if (BAD.contains(i)) return true;
            if (!BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("minecraft") || GOOD.contains(i)) return false;
            ItemStack s = new ItemStack(i);
            if (s.is(ItemTags.DECORATED_POT_INGREDIENTS) || s.is(ItemTags.TRIM_TEMPLATES) || s.is(ItemTags.TRIM_MATERIALS) || s.is(Tags.Items.SEEDS) || (net.minecraft.client.Minecraft.getInstance().level != null && net.minecraft.client.Minecraft.getInstance().level.potionBrewing().isIngredient(s)) || i instanceof ItemNameBlockItem || i instanceof SmithingTemplateItem || i == Items.PHANTOM_MEMBRANE || i == Items.RABBIT_FOOT) return false; // brewing, pots, trims and seeds aren't in ordinary recipes
            if (s.is(ItemTags.BANNERS)) return true;
            // small wild plants nothing is made of. Everything else stays: brewing, pottery and a mod's machines ask for things no recipe book shows
            return i instanceof BlockItem b && b.getBlock() instanceof BushBlock && !(b.getBlock() instanceof CropBlock) && !(b.getBlock() instanceof SaplingBlock) && !(b.getBlock() instanceof NetherWartBlock) && !(b.getBlock() instanceof StemBlock) && !(b.getBlock() instanceof SweetBerryBushBlock) && uses(i) == 0 && !Port.edible(s);
        } catch (RuntimeException | LinkageError e) { return false; }
    }
    /** Leather, gold, chain, wood, stone and iron: what mobs drop. Wood, stone and leather go in any state, the others once they're worn. */
    private static int grade(Item i) {
        if (i instanceof ArmorItem a) { var m = a.getMaterial(); return m == ArmorMaterials.LEATHER ? 1 : m == ArmorMaterials.GOLD || m == ArmorMaterials.CHAIN || m == ArmorMaterials.IRON ? 2 : 0; }
        if (i instanceof TieredItem t) { var m = t.getTier(); return m == Tiers.WOOD || m == Tiers.STONE ? 1 : m == Tiers.GOLD || m == Tiers.IRON ? 2 : 0; }
        return i == Items.BOW || i == Items.CROSSBOW || i == Items.FISHING_ROD ? 2 : 0;
    }
    static boolean lowGear(Item i) { return BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("minecraft") && grade(i) > 0; }
    /** Nothing on it but wear */
    static boolean plain(ItemStack s) { return !s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) && !s.isEnchanted() && (s.isComponentsPatchEmpty() || s.getComponentsPatch().size() == (s.isDamaged() ? 1 : 0)); }
    /** Worn or poor gear that isn't better than what this player has. */
    static boolean scrap(net.minecraft.client.player.LocalPlayer p, ItemStack s) {
        if (!lowGear(s.getItem()) || !plain(s) || s.getMaxStackSize() > 1) return false;
        if (grade(s.getItem()) == 2 && (!s.isDamaged() || s.getItem() instanceof PickaxeItem && s.getItem() != Items.GOLDEN_PICKAXE)) return false; // an iron pickaxe can still be used up or mended
        return p != null && !Gear.upgrade(p, s) && !(s.getItem() instanceof BowItem && p.getInventory().countItem(s.getItem()) < 2);
    }
}
