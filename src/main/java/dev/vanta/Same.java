package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;

/** Many mods bring their own furnace, chest or tin ingot. Whatever does the same job counts as the same thing. */
final class Same {
    private static final Map<Item, String> kinds = new java.util.concurrent.ConcurrentHashMap<>();
    static void forget() { kinds.clear(); }
    /** What it's as good as, or its own name when nothing else is */
    static String kind(Item i) {
        return kinds.computeIfAbsent(i, k -> { String own = BuiltInRegistries.ITEM.getKey(k).toString();
            try {
                Block b = Block.byItem(k);
                if (b instanceof FurnaceBlock) return "furnace"; if (table(b)) return "crafting table"; if (b instanceof BarrelBlock) return "barrel"; if (b instanceof ChestBlock && !(b instanceof TrappedChestBlock) && !(b instanceof EnderChestBlock) && BuiltInRegistries.ITEM.getKey(k).getPath().endsWith("chest") && new ItemStack(k).is(net.neoforged.neoforge.common.Tags.Items.CHESTS_WOODEN)) return "chest";
                List<String> l = new ArrayList<>(); for (var t : (Iterable<net.minecraft.tags.TagKey<Item>>) BuiltInRegistries.ITEM.wrapAsHolder(k).tags()::iterator) if (t.location().getNamespace().equals("c") && t.location().getPath().matches("(ingots|gems|dusts|nuggets|plates|gears|rods|raw_materials|storage_blocks|wires)/[a-z0-9_]+")) l.add(t.location().getPath());
                if (l.size() == 1) return l.get(0);
            } catch (RuntimeException | LinkageError e) { /* an odd one: only itself */ }
            return own; });
    }
    static boolean same(Item a, Item b) { return a == b || kind(a).equals(kind(b)); }
    /** A plain crafting table, whoever made it. Smithing and fletching tables only look related. */
    static boolean table(Block b) { return b instanceof CraftingTableBlock && !(b instanceof SmithingTableBlock) && !(b instanceof FletchingTableBlock) && (b == Blocks.CRAFTING_TABLE || BuiltInRegistries.BLOCK.getKey(b).getPath().endsWith("crafting_table")); }
    /** One of these that's there, or null */
    static Item in(Map<Item, Integer> pool, Item want) { if (pool.getOrDefault(want, 0) > 0) return want; for (var e : pool.entrySet()) if (e.getValue() > 0 && same(e.getKey(), want)) return e.getKey(); return null; }
}
