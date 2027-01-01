package dev.vanta;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;

/** Looks after animals in a pen: feeds pairs so there are more, takes only the ones above the number to keep, and shears sheep. */
final class Herd {
    /** What the menu always offers, whatever else walks around */
    static final List<String> USUAL = List.of("minecraft:cow", "minecraft:sheep", "minecraft:pig", "minecraft:chicken", "minecraft:rabbit", "minecraft:mooshroom", "minecraft:goat");
    static final int RANGE = 24;
    private enum Do { FEED, TAKE, SHEAR }

    static EntityType<?> type(String id) { ResourceLocation r = ResourceLocation.tryParse(id); return r == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(r) ? null : BuiltInRegistries.ENTITY_TYPE.get(r); }
    static ItemStack icon(String id) { EntityType<?> t = type(id); SpawnEggItem e = t == null ? null : SpawnEggItem.byId(t); return new ItemStack(e == null ? Items.LEAD : e); }
    static boolean chosen(String id) { return Fighter.HERD.get().contains(id); }
    static void toggle(String id) { List<String> l = new ArrayList<>(Fighter.HERD.get()); if (!l.remove(id)) l.add(id); Fighter.put(Fighter.HERD, l); }
    /** The usual ones, what's chosen, and modded ones standing around */
    static List<String> kinds(LocalPlayer p) {
        Set<String> s = new LinkedHashSet<>(Fighter.HERD.get()); s.addAll(USUAL);
        if (p != null) for (Animal a : p.level().getEntitiesOfClass(Animal.class, p.getBoundingBox().inflate(32), a -> !(a instanceof TamableAnimal) && !(a instanceof net.minecraft.world.entity.animal.horse.AbstractHorse))) s.add(Fighter.id(a.getType()));
        return new ArrayList<>(s);
    }
    /** Nobody's pet, and nothing the player marked in some way */
    private static boolean ours(Animal a) { return a.isAlive() && chosen(Fighter.id(a.getType())) && !a.hasCustomName() && !a.isLeashed() && !a.isNoAi() && !(a instanceof TamableAnimal t && t.isTame()) && !(a instanceof OwnableEntity o && o.getOwnerUUID() != null) && !a.isVehicle() && !a.isPassenger(); }
    static List<Animal> around(LocalPlayer p) { BlockPos c = center == null ? p.blockPosition() : center; return p.level().getEntitiesOfClass(Animal.class, new AABB(c).inflate(RANGE, 8, RANGE), Herd::ours); }

    private static BlockPos center; private static int time, pause, slow, had, next; private static Animal at; private static Do what; private static double best; private static ItemStack food = ItemStack.EMPTY; private static long unloaded; private static Animal last;
    /** When each was fed, and when to leave one alone until */
    private static final Map<Integer, Integer> fed = new HashMap<>(), skip = new HashMap<>(); private static final Map<Item, Boolean> eats = new HashMap<>();
    static int taken, pairs, sheared;
    static void begin(LocalPlayer p) { center = p.blockPosition(); time = pause = slow = next = 0; at = null; unloaded = 0; fed.clear(); skip.clear(); eats.clear(); mated.clear(); last = null; taken = pairs = sheared = 0; Feet.stop(); }
    static String line() { return pairs + " fed   " + taken + " taken" + (sheared > 0 ? "   " + sheared + " sheared" : ""); }
    /** Food for one of the chosen animals. Remembered while none of them is in sight, such as at the chests. */
    static boolean feed(ItemStack s) {
        if (s.isEmpty() || !Fighter.HERD_BREED.get()) return false; Boolean k = eats.get(s.getItem()); if (k != null && time % 200 != 0) return k;
        var p = Minecraft.getInstance().player; if (p == null) return false; List<Animal> l = around(p); if (l.isEmpty()) return Boolean.TRUE.equals(k);
        Set<EntityType<?>> seen = new HashSet<>(); boolean yes = false; for (Animal a : l) if (seen.add(a.getType())) yes |= Gear.safely(() -> a.isFood(s)); eats.put(s.getItem(), yes); return yes;
    }

    static String tick(LocalPlayer p) {
        time++; Feet.soft();
        if (!Gear.handsFree(p)) return null;
        if (pause > 0) { pause--; return null; }
        if (at != null) { work(p); return null; }
        if (Crops.drops(p) != null) { Shift.note = "picking up"; return null; }
        if (time < next) return null; next = time + 20;
        Map<EntityType<?>, List<Animal>> kinds = new LinkedHashMap<>(); for (Animal a : around(p)) kinds.computeIfAbsent(a.getType(), k -> new ArrayList<>()).add(a);
        int keep = Fighter.HERD_KEEP.get(); boolean shears = Fighter.HERD_SHEAR.get() && p.getInventory().items.stream().anyMatch(s -> s.getItem() instanceof ShearsItem);
        Comparator<Animal> close = Comparator.comparingDouble(a -> a.distanceToSqr(p));
        for (List<Animal> l : kinds.values()) {
            List<Animal> old = l.stream().filter(a -> !a.isBaby() && skip.getOrDefault(a.getId(), 0) < time).sorted(close).toList(); if (old.isEmpty()) continue;
            boolean wool = shears && old.get(0) instanceof Sheep;
            if (wool) for (Animal a : old) if (((Sheep) a).readyForShearing()) { go(a, Do.SHEAR); return null; }
            long grown = l.stream().filter(a -> !a.isBaby()).count();
            if (Fighter.HERD_TAKE.get() && !wool && grown > keep && Gear.free(p) > 1) for (Animal a : old) if (time - fed.getOrDefault(a.getId(), -9999) > 400) { go(a, Do.TAKE); return null; } // not one that's about to have a calf
            if (Fighter.HERD_BREED.get() && l.size() < Math.max(keep + 2, keep * 2)) {
                List<Animal> hungry = old.stream().filter(a -> time - fed.getOrDefault(a.getId(), -9999) > 6200).toList(), waiting = old.stream().filter(a -> time - fed.getOrDefault(a.getId(), -9999) < 400 && !mated.contains(a.getId())).toList();
                if (hungry.size() + waiting.size() < 2 || hungry.isEmpty()) continue; Animal a = waiting.isEmpty() ? hungry.get(0) : hungry.stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(waiting.get(0)))).get(); food = food(p, a); if (food.isEmpty()) continue; mated.remove(a.getId());
                go(a, Do.FEED); return null;
            }
        }
        Shift.note = kinds.isEmpty() ? "seeing none of your animals" : "watching the animals";
        if (!Fighter.HERD_STAY.get() || kinds.isEmpty() && time > 200) return kinds.isEmpty() && taken + pairs + sheared == 0 ? "I see none of the animals you picked within " + RANGE + " blocks." : "I'm done with the animals: " + line().replace("   ", ", ") + ".";
        next = time + 100;
        if (System.currentTimeMillis() - unloaded > 300_000 && Home.set() && !Home.chests().isEmpty() && (!Gear.spare(p, Shift.own()).isEmpty() || Fighter.HERD_BREED.get() && kinds.values().stream().anyMatch(l -> food(p, l.get(0)).isEmpty()))) { unloaded = System.currentTimeMillis(); return "unload"; }
        return null;
    }
    private static final Set<Integer> mated = new HashSet<>();
    private static ItemStack food(LocalPlayer p, Animal a) { for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && s.isComponentsPatchEmpty() && !s.is(Items.GOLDEN_CARROT) && !s.is(Items.GOLDEN_APPLE) && Gear.safely(() -> a.isFood(s))) return s; return ItemStack.EMPTY; }
    private static void go(Animal a, Do d) { at = a; what = d; slow = 0; best = 1e9; followed = null; had = -1; }
    private static Animal followed;
    private static void done(boolean ok) { if (!ok && at != null) skip.put(at.getId(), time + 1200); at = null; followed = null; if (BaritoneLink.working()) BaritoneLink.command("cancel"); }
    /** Goes up to it and does what it came for. Reaches over a fence rather than opening the gate when it can. */
    private static void work(LocalPlayer p) {
        String n = at.getType().getDescription().getString().toLowerCase(Locale.ROOT); Shift.note = (what == Do.FEED ? "feeding a " : what == Do.TAKE ? "taking a " : "shearing a ") + n;
        if (!at.isAlive() || at.isRemoved()) { if (what == Do.TAKE) taken++; done(true); pause = 5; return; }
        if (!ours(at) || at.isBaby()) { done(true); return; }
        if (had >= 0) { // did it take the food?
            int now = p.getInventory().countItem(food.getItem()); boolean yes = now < had; had = -1;
            fed.put(at.getId(), yes ? time : time - 5000); // it had young lately: ask again in a minute
            if (yes) { if (last != null && last != at && last.isAlive() && last.getType() == at.getType() && time - fed.getOrDefault(last.getId(), -9999) < 500 && !mated.contains(last.getId())) { mated.add(last.getId()); mated.add(at.getId()); pairs += 2; last = null; } else { mated.remove(at.getId()); last = at; } }
            done(true); return;
        }
        AABB b = at.getBoundingBox(); Vec3 eye = p.getEyePosition(); double d = eye.distanceTo(new Vec3(net.minecraft.util.Mth.clamp(eye.x, b.minX, b.maxX), net.minecraft.util.Mth.clamp(eye.y, b.minY, b.maxY), net.minecraft.util.Mth.clamp(eye.z, b.minZ, b.maxZ)));
        if (d > 2.8 || !p.hasLineOfSight(at)) {
            if (d < best - 0.5) { best = d; slow = 0; } else if (++slow > 240) { RunLog.add("I can't get to the " + n + " at " + at.blockPosition().toShortString()); done(false); return; }
            if (followed != at || !BaritoneLink.working() && time % 40 == 0) { Terrain.lend("followRadius", 1); followed = at; if (!BaritoneLink.follow(at)) BaritoneLink.command("goto " + at.getBlockX() + " " + (int) Math.floor(at.getY() + 0.55) + " " + at.getBlockZ()); }
            return;
        }
        if (++slow > 400) { done(false); return; }
        if (what != Do.TAKE && BaritoneLink.working()) { BaritoneLink.command("cancel"); followed = null; }
        switch (what) {
            case SHEAR -> { if (!((Sheep) at).readyForShearing()) { sheared++; done(true); pause = 4; return; } if (!Crops.hold(p, s -> s.getItem() instanceof ShearsItem)) { pause = 2 + Lag.gap(); return; } click(p); pause = 6 + 2 * Lag.gap(); }
            case FEED -> { ItemStack f = food(p, at); if (f.isEmpty()) { done(true); return; } food = f.copy(); if (!Crops.hold(p, s -> s.isComponentsPatchEmpty() && s.is(food.getItem()))) { pause = 2 + Lag.gap(); return; } had = p.getInventory().countItem(food.getItem()); click(p); pause = 8 + 3 * Lag.gap(); }
            case TAKE -> {
                int w = Fighter.bestWeapon(p, at); if (p.getInventory().selected != w) { p.getInventory().selected = w; return; }
                Vec3 to = b.getCenter(); Fighter.look(p, to); if (p.getAttackStrengthScale(0.5f) < 1) return;
                // a running hit never sweeps, so the ones around it don't get hurt
                var c = p.connection; c.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround())); c.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_SPRINTING));
                Minecraft.getInstance().gameMode.attack(p, at); p.swing(InteractionHand.MAIN_HAND);
                c.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.STOP_SPRINTING)); slow = Math.max(0, slow - 60);
            }
        }
    }
    private static void click(LocalPlayer p) {
        Fighter.look(p, at.getBoundingBox().getCenter()); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
        Minecraft.getInstance().gameMode.interact(p, at, InteractionHand.MAIN_HAND); p.swing(InteractionHand.MAIN_HAND);
    }
}
