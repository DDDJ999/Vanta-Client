package dev.vanta;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;

/** Things Minecraft 1.21.1 does differently from 1.20.1, so the other classes can stay close to the Forge version. */
final class Port {
    /** An item's own bonuses for one attribute, added up. */
    static double bonus(ItemStack s, EquipmentSlot e, Holder<Attribute> a) {
        double[] v = {0}; s.getAttributeModifiers().forEach(e, (k, m) -> { if (k.is(a)) v[0] += m.amount(); }); return v[0];
    }
    /** Enchantments come from the server now, so they can only be looked up while in a world. */
    static int level(ResourceKey<Enchantment> k, ItemStack s) {
        var l = Minecraft.getInstance().level; if (l == null || s.isEmpty()) return 0;
        return l.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(k).map(s::getEnchantmentLevel).orElse(0);
    }
    /**
     * Extra damage from enchantments. The game only works this out on the server now, so this adds up the unconditional ones and the three vanilla ones for certain mobs. t may be null.
     * TODO: other mods' enchantments that only count against some targets are left out, because their conditions need the server.
     */
    static double damage(ItemStack s, LivingEntity t) {
        double d = 0;
        for (var e : s.getEnchantments().entrySet()) {
            int n = e.getIntValue();
            for (var c : e.getKey().value().getEffects(EnchantmentEffectComponents.DAMAGE))
                if (c.requirements().isEmpty()) d = c.effect().process(n, net.minecraft.util.RandomSource.create(0), (float) d);
        }
        if (t == null) return d;
        if (t.getType().is(EntityTypeTags.SENSITIVE_TO_SMITE)) d += 2.5 * level(Enchantments.SMITE, s);
        if (t.getType().is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) d += 2.5 * level(Enchantments.BANE_OF_ARTHROPODS, s);
        if (t.getType().is(EntityTypeTags.SENSITIVE_TO_IMPALING)) d += 2.5 * level(Enchantments.IMPALING, s);
        return d;
    }
    static boolean binding(ItemStack s) { return EnchantmentHelper.has(s, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE); }
    static EquipmentSlot slot(ItemStack s) {
        EquipmentSlot e = s.getEquipmentSlot(); if (e != null) return e;
        Equipable q = Equipable.get(s); return q == null ? EquipmentSlot.MAINHAND : q.getEquipmentSlot();
    }
    static boolean edible(ItemStack s) { return s.getFoodProperties(null) != null; }
    /** Step height without what boots and the like add. It's an attribute now. */
    static float step(Player p) { var a = p.getAttribute(Attributes.STEP_HEIGHT); return a == null ? 0.6f : (float) a.getBaseValue(); }
    static void step(Player p, float v) { var a = p.getAttribute(Attributes.STEP_HEIGHT); if (a != null) a.setBaseValue(v); }
    // Enchantments are data now, so all of this needs a world
    private static net.minecraft.core.Registry<Enchantment> registry() { var l = Minecraft.getInstance().level; return l == null ? null : l.registryAccess().registryOrThrow(Registries.ENCHANTMENT); }
    static Enchantment ench(String s) { var r = registry(); return r == null ? null : r.get(net.minecraft.resources.ResourceLocation.parse(s)); }
    static java.util.List<Enchantment> enchantments() { var r = registry(); return r == null ? java.util.List.of() : r.stream().toList(); }
    static Holder<Enchantment> holder(Enchantment e) { return registry().wrapAsHolder(e); }
    static boolean curse(Enchantment e) { return holder(e).is(net.minecraft.tags.EnchantmentTags.CURSE); }
    static boolean together(Enchantment a, Enchantment b) { return a == b || Enchantment.areCompatible(holder(a), holder(b)); }
    static String name(Enchantment e, int n) { return Enchantment.getFullname(holder(e), n).getString(); }
    static java.util.Map<Enchantment, Integer> enchants(ItemStack s) { java.util.Map<Enchantment, Integer> m = new java.util.LinkedHashMap<>(); for (var e : EnchantmentHelper.getEnchantmentsForCrafting(s).entrySet()) m.put(e.getKey().value(), e.getIntValue()); return m; }
    /** All kinds of protection on it, added up */
    static int protection(ItemStack s) { return level(Enchantments.PROTECTION, s) + level(Enchantments.BLAST_PROTECTION, s) + level(Enchantments.PROJECTILE_PROTECTION, s) + level(Enchantments.FIRE_PROTECTION, s); }
    /** What armor enchantments take off an explosion */
    static float blast(LivingEntity e) { float n = 0; for (ItemStack s : e.getArmorSlots()) n += level(Enchantments.PROTECTION, s) + 2 * level(Enchantments.BLAST_PROTECTION, s); return Math.min(20, n); }
    static Holder<Enchantment> holder(ResourceKey<Enchantment> k) { return registry().getHolderOrThrow(k); }
}
