package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;

/** Farms mobs for what they drop: goes after the chosen kinds, picks up what falls, and looks further when there are none left. */
final class Hunt {
    /** Something to collect and who drops it */
    record Want(String item, String... mobs) { Item icon() { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)); } }
    static final List<Want> WANTS = List.of(
        new Want("minecraft:gunpowder", "minecraft:creeper"), new Want("minecraft:rotten_flesh", "minecraft:zombie", "minecraft:husk", "minecraft:drowned"),
        new Want("minecraft:bone", "minecraft:skeleton", "minecraft:stray"), new Want("minecraft:string", "minecraft:spider", "minecraft:cave_spider"),
        new Want("minecraft:beef", "minecraft:cow", "minecraft:mooshroom"), new Want("minecraft:leather", "minecraft:cow", "minecraft:mooshroom"),
        new Want("minecraft:porkchop", "minecraft:pig"), new Want("minecraft:chicken", "minecraft:chicken"),
        new Want("minecraft:mutton", "minecraft:sheep"), new Want("minecraft:feather", "minecraft:chicken"),
        new Want("minecraft:ender_pearl", "minecraft:enderman"), new Want("minecraft:slime_ball", "minecraft:slime"),
        new Want("minecraft:blaze_rod", "minecraft:blaze"), new Want("minecraft:magma_cream", "minecraft:magma_cube"),
        new Want("minecraft:ink_sac", "minecraft:squid"), new Want("minecraft:redstone", "minecraft:witch"));

    /** What's chosen on the Farm page: the usual things, and anything else a mob drops */
    private static List<Want> picked = List.of(); private static List<String> pickedFrom; private static int pickedAt = -1;
    static List<Want> chosen() {
        List<String> l = new ArrayList<>(Fighter.HUNT.get()); if (l.equals(pickedFrom) && pickedAt == Drops.version) return picked; List<Want> w = new ArrayList<>(); for (String s : l) { Want x = want(s); if (x != null) w.add(x); }
        pickedFrom = l; pickedAt = Drops.version; return picked = List.copyOf(w);
    }
    static Want want(String item) { for (Want w : WANTS) if (w.item.equals(item)) return w; ResourceLocation r = ResourceLocation.tryParse(item); if (r == null || !BuiltInRegistries.ITEM.containsKey(r)) return null; List<String> m = Drops.mobs(BuiltInRegistries.ITEM.get(r)); return m.isEmpty() ? null : new Want(item, m.toArray(String[]::new)); }
    private static List<Want> now() { if (only == null) return chosen(); List<Want> l = new ArrayList<>(); for (Want w : WANTS) if (on(w)) l.add(w); if (l.isEmpty() && only != Hunger.MEAT) l.add(only); return l; }

    private static LivingEntity at; private static BlockPos goal, spot; private static int time, slow, legs, none, dropFor; private static double best; private static boolean walking;
    private static final Map<Integer, Integer> skip = new HashMap<>();
    static int kills, startKills;

    static void reset(LocalPlayer p) { at = null; goal = null; spot = p.blockPosition(); time = slow = legs = none = dropFor = 0; walking = false; skip.clear(); startKills = Fighter.kills; Cook.drop(); }
    /** Where they live, for /locate. "" when they turn up anywhere */
    static String land(Want w) {
        if (w == null || w == Hunger.MEAT) return w == null ? "" : "b minecraft:plains"; Set<String> m = Set.of(w.mobs); for (String[] x : new String[][]{{"slime", "b minecraft:swamp"}, {"witch", "b minecraft:swamp"}, {"blaze", "s minecraft:fortress"}, {"wither_skeleton", "s minecraft:fortress"}, {"magma_cube", "b minecraft:basalt_deltas"}, {"ghast", "b minecraft:soul_sand_valley"}, {"hoglin", "b minecraft:crimson_forest"}, {"enderman", "b minecraft:warped_forest"}, {"sheep", "b minecraft:plains"}, {"cow", "b minecraft:plains"}, {"pig", "b minecraft:plains"}, {"chicken", "b minecraft:plains"}, {"rabbit", "b minecraft:desert"}}) if (m.contains("minecraft:" + x[0])) return x[1]; return "";
    }
    static String realm(Want w) { String l = land(w); return Set.of("s minecraft:fortress", "b minecraft:basalt_deltas", "b minecraft:soul_sand_valley", "b minecraft:crimson_forest", "b minecraft:warped_forest").contains(l) ? Places.NETHER : Home.spot().dim(); }
    /** Since when nothing of what the crafter wants has come in */
    private static long gainAt, outAt; private static int had, first; static long PATIENCE = 5 * 60_000;
    static void out(LocalPlayer p) { gainAt = outAt = System.currentTimeMillis(); had = first = collected(p); }
    static boolean fruitless(LocalPlayer p) { if (only == null) return false; int n = collected(p); if (n > had) { had = n; gainAt = System.currentTimeMillis(); } return System.currentTimeMillis() - gainAt > PATIENCE; }
    /** Seconds for the rest at the pace so far, -1 as long as none has come in */
    static double eta(LocalPlayer p) { int n = collected(p) - first; double t = (System.currentTimeMillis() - outAt) / 1000.0; return n <= 0 || t < 30 ? -1 : Math.max(0, need - collected(p)) * t / n; }
    static String search(LocalPlayer p) { return only == null ? "" : "Looking for " + Math.max(0, need - collected(p)) + " " + (only == Hunger.MEAT ? "meat" : Craft.name(only.icon())) + ", " + Eta.nice((System.currentTimeMillis() - outAt) / 1000.0) + " so far"; }
    static boolean waits() { return Shift.hunt && only == null && Fighter.STAY.get(); }
    /** Leaves this one alone and goes on to the next place */
    static void elsewhere() { if (at != null) skip.put(at.getId(), Integer.MAX_VALUE); at = null; chased = null; goal = null; none = 900; }
    static void drop() { chased = null; close = 0; at = null; goal = null; walking = false; }
    static boolean active() { return Shift.on && Shift.hunt && Shift.state == Shift.State.WORK && !Fighter.held; }

    /** Hunting for one thing the crafter needs, whatever is chosen on the Farm page */
    static Want only; static int need;
    static boolean on(Want w) { if (only != null) return w == only || only == Hunger.MEAT && w != null && isMeat(w); return Fighter.HUNT.get().contains(w.item); }
    static void toggle(Want w) { List<String> l = new ArrayList<>(Fighter.HUNT.get()); if (!l.remove(w.item)) l.add(w.item); Fighter.put(Fighter.HUNT, l); }
    static boolean chosen(String mob) { return Fighter.PREY.get().contains(mob); }
    static void toggle(String mob) { List<String> l = new ArrayList<>(Fighter.PREY.get()); if (!l.remove(mob)) l.add(mob); Fighter.put(Fighter.PREY, l); }
    static Set<String> mobs() { Set<String> s = new LinkedHashSet<>(only != null ? List.of() : Fighter.PREY.get()); for (Want w : now()) s.addAll(List.of(w.mobs)); if (only != null) s.addAll(List.of(only.mobs)); return s; }

    /** How many of the wanted items came in: what's in the bag, the backpack and already at home. Null when there's nothing to count. */
    private static boolean isMeat(Want w) { for (Item[] m : Hunger.MEATS) if (w.icon() == m[1]) return true; return false; }
    static int collected(LocalPlayer p) { if (only == Hunger.MEAT) return Hunger.meat(p); if (only != null) return p.getInventory().countItem(only.icon()); int n = 0; for (Want w : now()) n += p.getInventory().countItem(w.icon()) + RunLog.haul.getOrDefault(w.icon(), 0) + Pack.held(w.icon()); List<Item> had = new ArrayList<>(); for (Want w : now()) had.add(w.icon()); for (var e : Cook.list().entrySet()) for (Item i : List.of(e.getKey(), e.getValue())) if (!had.contains(i)) n += p.getInventory().countItem(i) + RunLog.haul.getOrDefault(i, 0) + Pack.held(i); return n; }

    /** Something being collected right now, so it's never eaten, thrown out or left behind. */
    static boolean wanted(ItemStack s) { if (!Shift.hunt || s.isEmpty()) return false; for (Want w : now()) if (s.is(w.icon())) return true; return Cook.part(s); }

    /** One of the kinds to farm. Never babies, pets, named or leashed animals, or anything kept at home. */
    static boolean prey(LivingEntity e) {
        if (!active() || !e.isAlive() || e instanceof Player || !mobs().contains(Fighter.id(e.getType()))) return false;
        if (e.isBaby() || e.hasCustomName() || e instanceof Mob m && (m.isLeashed() || m.isNoAi()) || e instanceof OwnableEntity o && o.getOwnerUUID() != null || e instanceof TamableAnimal t && t.isTame()) return false;
        Home.Spot h = Home.spot();
        return h == null || only == null && Fighter.STAY.get() || !h.dim().equals(e.level().dimension().location().toString()) || h.pos().distSqr(e.blockPosition()) > 64 * 64;
    }
    private static LivingEntity find(LocalPlayer p) {
        LivingEntity out = null; double top = 1e9; int r = only == null && Fighter.STAY.get() ? 5 : 64;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r, r * 0.4, r), Hunt::prey)) {
            if (skip.getOrDefault(e.getId(), 0) > p.tickCount || !inside(e.blockPosition())) continue;
            double d = e.distanceTo(p) + Math.abs(e.getY() - p.getY()) * 2 + (p.hasLineOfSight(e) ? 0 : 10);
            if (d < top) { top = d; out = e; }
        }
        return out;
    }
    private static boolean inside(BlockPos b) { int r = Fighter.RADIUS.get() == 0 ? 256 : Fighter.RADIUS.get(); return spot == null || Math.hypot(b.getX() - spot.getX(), b.getZ() - spot.getZ()) <= r; }

    /** One tick of farming, when nothing is in reach. Returns why it's finished, or null. */
    static String tick(LocalPlayer p) {
        time++;
        int want = only != null ? need : Fighter.HUNT_GOAL.get(); boolean stay = only == null && Fighter.STAY.get();
        if (want > 0 && time % 20 == 0 && collected(p) >= want) return "I have " + collected(p) + " of what you wanted.";
        // what fell comes first
        if (time % 5 == 0 || dropFor > 0) {
            ItemEntity i = p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(stay ? 6 : 10, 3, stay ? 6 : 10), x -> x.getAge() > 5 && skip.getOrDefault(x.getId(), 0) < p.tickCount && !Shift.bad(x.getItem()) && (only == null || only == Hunger.MEAT || x.getItem().is(only.icon()) || x.distanceTo(p) < 3)).stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
            if (i != null && Gear.free(p) > 0) {
                Shift.note = "picking up"; at = null;
                if (goal == null || !goal.equals(feet(i)) || dropFor % 40 == 0) go(feet(i));
                if (++dropFor > 160) { skip.put(i.getId(), p.tickCount + 1200); dropFor = 0; }
                return null;
            }
            if (dropFor > 0) { dropFor = 0; halt(); }
        }
        if (stay) { // at a mob farm: back to the spot, and let them come
            if (p.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(spot)) > 1.2) { Shift.note = "back to my spot"; if (goal == null || time % 60 == 0) go(spot); }
            else { if (walking) halt(); Shift.note = "waiting for mobs"; }
            return null;
        }
        if (at != null && (!at.isAlive() || at.isRemoved() || !prey(at))) { at = null; halt(); }
        if (at == null || time % 40 == 0) { LivingEntity n = find(p); if (n != null && (at == null || n.distanceTo(p) < at.distanceTo(p) - 6)) { at = n; slow = 0; best = 1e9; goal = null; none = 0; legs = 0; } }
        if (at != null) {
            // weapon in hand before getting there: a hit right after changing still counts as the old tool
            if (at.distanceTo(p) < 12 && Dig.digging() == null && Gear.handsFree(p) && p.tickCount % 10 == 0) p.getInventory().selected = Fighter.bestWeapon(p, at);
            double d = at.distanceTo(p); Shift.note = "going for a " + at.getType().getDescription().getString().toLowerCase(Locale.ROOT);
            if (d < best - 1) { best = d; slow = 0; }
            else if (++slow > 300) { skip.put(at.getId(), p.tickCount + 1200); at = null; halt(); return null; }
            // close by and still not hitting it: something is in between, so get closer, and closer again
            close = d < 5 ? close + 1 : 0; int r = close > 120 ? 0 : close > 50 ? 1 : 2;
            if (chased != at || r != near || !BaritoneLink.working() && time % 40 == 0) {
                Terrain.lend("followRadius", r); goal = feet(at); walking = true;
                if (BaritoneLink.follow(at)) { chased = at; near = r; } else if (chased != at || time % 40 == 0) { chased = at; near = r; go(goal); }
            }
            return null;
        }
        // none around: walk a widening square
        Shift.note = "looking for more";
        if (goal != null && walking && Math.hypot(p.getX() - goal.getX(), p.getZ() - goal.getZ()) > 4 && ++none < 900) { if (none % 200 == 0) go(new BlockPos(goal.getX(), Integer.MIN_VALUE, goal.getZ())); return null; }
        none = 0;
        for (int k = 0; k < 40; k++) { BlockPos b = Shift.hop(spot, ++legs).offset(0, 0, 0); if (inside(b)) { go(new BlockPos(b.getX(), Integer.MIN_VALUE, b.getZ())); return null; } }
        legs = 0; // been all round: start over, new ones will have come
        return null;
    }
    private static void go(BlockPos b) { goal = b.getY() == Integer.MIN_VALUE ? new BlockPos(b.getX(), 0, b.getZ()) : b; walking = true; BaritoneLink.command("goto " + b.getX() + (b.getY() == Integer.MIN_VALUE ? "" : " " + b.getY()) + " " + b.getZ()); }
    /** Farming: the weapon stays in hand between two fights. */
    static boolean armed() { return Shift.on && Shift.hunt && Shift.state == Shift.State.WORK; }
    private static LivingEntity chased; private static int near, close;
    /** Dirt paths, farmland and slabs are lower than a block: standing on them is not standing in them. */
    private static BlockPos feet(Entity e) { return BlockPos.containing(e.getX(), e.getY() + 0.55, e.getZ()); }
    /** Can't get to this one: leaves it alone for a minute and goes for another. False when it wasn't after anything. */
    static boolean lost(LocalPlayer p) {
        if (at == null) return false; RunLog.add("I can't get to the " + at.getType().getDescription().getString() + " at " + at.blockPosition().toShortString() + ", so I'm trying another one");
        skip.put(at.getId(), p.tickCount + 1200); at = null; halt(); return true;
    }
    private static void halt() { chased = null; close = 0; goal = null; walking = false; BaritoneLink.command("cancel"); }
}
