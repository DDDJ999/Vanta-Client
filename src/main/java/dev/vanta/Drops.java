package dev.vanta;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;

/** Which mobs drop what, read from the files of the game and of every mod in the pack. A server can change it, but the server doesn't tell. */
final class Drops {
    /** Item to the mobs that drop it, the easiest first */
    private static volatile Map<Item, List<String>> from = Map.of(); static volatile int version;
    static boolean ready() { return !from.isEmpty(); }
    static Set<Item> items() { return from.keySet(); }
    static List<String> mobs(Item i) { return from.getOrDefault(i, List.of()); }

    /** Gentle or useful ones. Only when nothing else drops it. */
    private static final Set<String> KIND = Set.of("villager", "wandering_trader", "iron_golem", "snow_golem", "allay", "cat", "ocelot", "wolf", "parrot", "horse", "donkey", "mule", "llama", "trader_llama", "camel", "fox", "panda", "dolphin", "turtle", "polar_bear", "skeleton_horse", "zombie_horse", "strider", "axolotl", "bee", "frog", "goat");
    /** Not in any list, the game does these in its own way */
    private static final String[][] OWN = {{"minecraft:nether_star", "minecraft:wither"}, {"minecraft:trident", "minecraft:drowned"}, {"minecraft:egg", "minecraft:chicken"}};

    /** On the thread that reads the mods' files. id: the loot table, without "entities/" */
    static void read(Map<String, JsonObject> tables) {
        Map<Item, Set<String>> m = new HashMap<>();
        for (String id : tables.keySet()) {
            int c = id.indexOf(':'), s = id.indexOf('/', c); String mob = s < 0 ? id : id.substring(0, s); ResourceLocation r = ResourceLocation.tryParse(mob); if (r == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(r) || mob.equals("minecraft:player") || mob.equals("minecraft:armor_stand")) continue;
            Set<Item> out = new HashSet<>(); table(tables, id, out, 0); for (Item i : out) m.computeIfAbsent(i, k -> new LinkedHashSet<>()).add(mob);
        }
        for (String[] o : OWN) m.computeIfAbsent(BuiltInRegistries.ITEM.get(ResourceLocation.parse(o[0])), k -> new LinkedHashSet<>()).add(o[1]);
        for (Item[] x : Hunger.MEATS) if (m.containsKey(x[1])) m.computeIfAbsent(x[0], k -> new LinkedHashSet<>()).addAll(m.get(x[1])); // cooked, that's done on the way
        Map<Item, List<String>> f = new HashMap<>(); m.forEach((i, l) -> f.put(i, choose(l))); from = f; version++;
    }
    /** The ones worth going after. Bosses and gentle animals stay out of it as long as something else drops it too. */
    private static List<String> choose(Set<String> l) {
        List<String> a = new ArrayList<>(l); a.sort(Comparator.comparingDouble(Drops::hard).thenComparing(x -> !x.startsWith("minecraft:")).thenComparing(x -> x));
        List<String> easy = a.stream().filter(x -> hard(x) < 1000).toList(); return easy.isEmpty() ? List.of(a.get(0)) : List.copyOf(easy);
    }
    static double hard(String mob) { return (KIND.contains(mob.substring(mob.indexOf(':') + 1)) ? 1000 : 0) + (health(mob) > 100 ? 2000 : 0); }
    static double health(String mob) {
        try { EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(mob)); if (!DefaultAttributes.hasSupplier(t)) return 20; @SuppressWarnings("unchecked") AttributeSupplier s = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) t); return s.hasAttribute(Attributes.MAX_HEALTH) ? s.getBaseValue(Attributes.MAX_HEALTH) : 20; }
        catch (RuntimeException | LinkageError e) { return 20; }
    }
    private static void table(Map<String, JsonObject> all, String id, Set<Item> out, int deep) { JsonObject j = all.get(id); if (j != null && deep < 6 && j.has("pools")) entries(all, j.get("pools"), out, deep); }
    private static void entries(Map<String, JsonObject> all, JsonElement e, Set<Item> out, int deep) {
        if (e == null) return; if (e.isJsonArray()) { for (JsonElement x : e.getAsJsonArray()) entries(all, x, out, deep); return; } if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject(); entries(all, o.get("entries"), out, deep); entries(all, o.get("children"), out, deep);
        if (!o.has("type") || !o.has("name") || !o.get("name").isJsonPrimitive()) return; String t = o.get("type").getAsString(), n = o.get("name").getAsString(); t = t.substring(t.indexOf(':') + 1); if (n.indexOf(':') < 0) n = "minecraft:" + n; ResourceLocation r = ResourceLocation.tryParse(n); if (r == null) return;
        if (t.equals("item")) { if (BuiltInRegistries.ITEM.containsKey(r) && BuiltInRegistries.ITEM.get(r) != Items.AIR) out.add(BuiltInRegistries.ITEM.get(r)); }
        else if (t.equals("loot_table")) { int c = n.indexOf(':'); if (n.startsWith("entities/", c + 1)) table(all, n.substring(0, c + 1) + n.substring(c + 10), out, deep + 1); }
        else if (t.equals("tag") && !n.contains("creeper_drop")) for (var h : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, r))) out.add(h.value());
    }
}
