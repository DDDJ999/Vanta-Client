package dev.vanta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;

/** What things are called, asked once each. A big pack has tens of thousands of them, and searching used to ask for all of them at every letter. */
final class Names {
    private static final Map<Object, String> name = new ConcurrentHashMap<>(), find = new ConcurrentHashMap<>(), plain = new ConcurrentHashMap<>(); private static volatile Object in;
    private static void fresh() { Object l = Language.getInstance(); if (l != in) { in = l; name.clear(); find.clear(); plain.clear(); } }
    static String of(Item i) { fresh(); String s = name.get(i); if (s == null) name.put(i, s = new ItemStack(i).getHoverName().getString()); return s; }
    static String of(Block b) { fresh(); String s = name.get(b); if (s == null) name.put(b, s = b.getName().getString()); return s; }
    static String low(Item i) { fresh(); String s = find.get(i); if (s == null) find.put(i, s = of(i).toLowerCase(Locale.ROOT) + "\n" + BuiltInRegistries.ITEM.getKey(i)); return s; }
    /** By its name or its id. Both are small letters already, and so is q. */
    static boolean has(Item i, String q) { return low(i).contains(q); }
    static boolean has(Block b, String q) { fresh(); String s = find.get(b); if (s == null) find.put(b, s = of(b).toLowerCase(Locale.ROOT) + "\n" + BuiltInRegistries.BLOCK.getKey(b)); return s.contains(q); }
    static String plain(Item i) { fresh(); String s = plain.get(i); if (s == null) plain.put(i, s = Talk.plain(of(i)) + "\n" + Talk.plain(BuiltInRegistries.ITEM.getKey(i).toString())); return s; }
}
