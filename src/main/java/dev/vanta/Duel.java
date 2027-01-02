package dev.vanta;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModLoadingContext;

/** Fighting other players, on the owner's own servers only. */
final class Duel {
    enum Who { OFF, BACK, ALL }
    static final ModConfigSpec SPEC; static final ModConfigSpec.EnumValue<Who> WHO; static final ModConfigSpec.ConfigValue<List<? extends String>> SERVERS, FRIENDS, OWN;
    static final ModConfigSpec.IntValue PUSH;
    static final ModConfigSpec.BooleanValue CRIT, TECH, COACH, WEB, MACE, CIRCLE, CHASE, ARMOR, APPLE, BOW, DODGE, CRYSTAL, ANCHOR, SHELL, PLAYERS, TAGS, MOBS, LINES, CHESTS, DROPS, ORES, PATH, EDGE, BRIDGE, SPRINT, SOFT, WATER, WINGS;
    static {
        var b = new ModConfigSpec.Builder(); WHO = b.comment("Which players it fights").defineEnum("fight", Who.OFF);
        SERVERS = b.comment("Servers that belong to the player. The PvP part works only there").defineListAllowEmpty(List.of("servers"), List::of, o -> o instanceof String); FRIENDS = b.comment("Never attacked").defineListAllowEmpty(List.of("friends"), List::of, o -> o instanceof String);
        OWN = b.comment("The player's other accounts, seen playing on this PC. Never attacked").defineListAllowEmpty(List.of("ownAccounts"), List::of, o -> o instanceof String);
        PUSH = b.comment("How much of a knock it takes, in percent").defineInRange("knockback", 100, 0, 100);
        CRIT = b.define("criticalHits", true); TECH = b.define("proMoves", true); COACH = b.comment("Change the way it fights to suit who it fights, with the local AI when there is one").define("coach", true); WEB = b.define("cobwebs", true); MACE = b.define("windChargeMace", true); CIRCLE = b.define("circle", true); CHASE = b.define("chase", false); ARMOR = b.define("autoArmor", true); APPLE = b.define("goldenApples", true); BOW = b.define("shoot", true); DODGE = b.define("dodgeArrows", false); CRYSTAL = b.define("crystals", false); ANCHOR = b.define("anchors", false); SHELL = b.define("shell", false);
        PLAYERS = b.define("seePlayers", false); TAGS = b.define("nameTags", false); MOBS = b.define("seeMobs", false); LINES = b.define("lines", false); CHESTS = b.define("seeChests", false); DROPS = b.define("seeItems", false); ORES = b.define("seeOres", false); PATH = b.define("arrowPath", false);
        EDGE = b.define("safeEdges", false); BRIDGE = b.define("bridge", false); SPRINT = b.define("alwaysSprint", false); SOFT = b.define("noFallDamage", false); WATER = b.define("walkOnWater", false); WINGS = b.define("elytraBoost", false);
        SPEC = b.build();
    }
    static final KeyMapping FIGHT = key("Vanta PvP: fight players"), FREE = key("Vanta PvP: free camera"), ZOOM = key("Vanta PvP: zoom (hold)"), BUILD = key("Vanta PvP: bridge");
    private static KeyMapping key(String s) { return new KeyMapping(s, com.mojang.blaze3d.platform.InputConstants.UNKNOWN.getValue(), "Vanta"); }
    static <T> void put(ModConfigSpec.ConfigValue<T> v, T x) { Fighter.put(v, x); }

    private static void opt(String group, String name, String tip, ModConfigSpec.BooleanValue v) { Parts.opts.add(new Parts.Opt(group, name, tip, v::get, null, d -> put(v, !v.get()))); }
    static void init() {
        Vanta.bus.addListener((net.neoforged.fml.event.config.ModConfigEvent.Loading e) -> { if (e.getConfig().getSpec() == SPEC) Fighter.unwatch(e.getConfig().getFullPath()); });
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.CLIENT, SPEC, "vanta-pvp.toml");
        Vanta.bus.addListener((RegisterKeyMappingsEvent e) -> { e.register(FIGHT); e.register(FREE); e.register(ZOOM); e.register(BUILD); });
        Parts.fight = Duel::tick; Parts.away = DuelSight::free; Parts.gate = () -> { var p = Minecraft.getInstance().player; return p == null ? "Join a world first." : allowed(p) ? null : "This part only works on servers that are yours, so nobody gets cheated on and your account doesn't get banned."; }; Parts.mark = Duel::mark; Parts.friends = () -> List.copyOf(FRIENDS.get()); Parts.friend = Duel::friend;
        Parts.opts.add(new Parts.Opt("Fight", "Fight players", "When hit: only those who hurt you in the last half minute. Everyone: whoever comes close. Friends, your team and your other account are never attacked.", () -> WHO.get() != Who.OFF, () -> switch (WHO.get()) { case OFF -> "Off"; case BACK -> "When hit"; case ALL -> "Everyone"; }, d -> put(WHO, Who.values()[Math.floorMod(WHO.get().ordinal() + d, 3)])));
        Parts.opts.add(new Parts.Opt("Fight", "Knockback", "How much of a knock you take. 100% is normal.", () -> PUSH.get() < 100, () -> PUSH.get() + "%", d -> put(PUSH, Math.floorMod(PUSH.get() / 25 - d, 5) * 25)));
        opt("Fight", "Pro moves", "Fights like good players do: a full hit, let go of W, step back out of their reach, go in again. Opens shields with an axe, blocks between hits and jumps when it gets hit. Off: the old way.", TECH); opt("Fight", "Cobwebs", "Puts a cobweb from the hotbar at the feet of somebody who's losing and runs away.", WEB); opt("Fight", "Mace from above", "Goes up on a wind charge and comes down with the mace. Needs both in the hotbar.", MACE);
        opt("Fight", "AI coach", "Watches how the other one fights and changes its own way to suit, every few seconds. It asks the AI on your PC when that's on, and otherwise goes by what worked before. What it learns about each player is kept.", COACH);
        opt("Fight", "Critical hits", "Jumps in time and hits on the way down, for half as much damage again.", CRIT); opt("Fight", "Circle them", "Keeps moving around whoever it fights, as long as you don't press a key yourself. Never off an edge or into lava.", CIRCLE);
        opt("Fight", "Go after them", "Runs to them when the way is clear. Off: it only fights who comes to you.", CHASE); opt("Fight", "Shoot", "Bow or crossbow at a distance, aimed ahead of somebody who's moving.", BOW);
        opt("Fight", "Dodge arrows", "Steps out of the way of arrows that would hit.", DODGE); opt("Fight", "Best armor", "Puts on better armor from your bag while fighting.", ARMOR);
        opt("Fight", "Golden apples", "Eats one when your health is under half in a fight.", APPLE); opt("Fight", "End crystals", "Places and blows them up when it hurts them a lot and you little. Brings its own obsidian from the hotbar. Never in your base.", CRYSTAL);
        opt("Fight", "Respawn anchors", "The same with anchors and glowstone, outside the Nether. Never in your base.", ANCHOR); opt("Fight", "Obsidian shell", "Four blocks of obsidian around your feet while crystals are about.", SHELL);
        opt("Sight", "Players", "A box around players, also through walls. Friends are green.", PLAYERS); opt("Sight", "Name tags", "Name, health, distance and what they hold, readable from far away.", TAGS);
        opt("Sight", "Mobs", "A box around mobs: red for hostile, blue for the rest.", MOBS); opt("Sight", "Lines to players", "A line from you to every player.", LINES);
        opt("Sight", "Chests", "A box around chests, barrels and shulker boxes.", CHESTS); opt("Sight", "Dropped items", "A box around things lying on the ground.", DROPS);
        opt("Sight", "Ores", "Shows the ores on your block list and the rare ones through the rock, up to 40 blocks away.", ORES); opt("Sight", "Arrow path", "Where your arrow, pearl or snowball will land.", PATH);
        Parts.opts.add(new Parts.Opt("Sight", "Free camera", "Look around without moving. Your character stays where it is. There's a key for it in the controls.", DuelSight::free, null, d -> { DuelSight.free(!DuelSight.free()); Minecraft.getInstance().setScreen(null); }));
        opt("Move", "Safe edges", "You don't fall off an edge while walking.", EDGE); opt("Move", "Bridge", "Puts blocks from your hotbar under your feet as you walk. Hold jump to go up. There's a key for it in the controls.", BRIDGE);
        opt("Move", "Always sprint", "Runs whenever you go forward.", SPRINT); opt("Move", "No fall damage", "Any height.", SOFT);
        opt("Move", "Walk on water", "Stay on top. Sneak to dive.", WATER); opt("Move", "Elytra boost", "Holds the speed up while you press forward, without rockets.", WINGS);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> safely(Duel::always)); NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> { var p = Minecraft.getInstance().player; if (p != null) speed = p.getDeltaMovement(); });
        NeoForge.EVENT_BUS.addListener((MovementInputUpdateEvent e) -> { if (e.getEntity() == Minecraft.getInstance().player) safely(() -> steer(Minecraft.getInstance().player, e.getInput())); });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> newWorld());
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> e.getDispatcher().register(Commands.literal("vanta").then(Commands.literal("friend").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> { String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name"); Fighter.say(friend(n)); return 1; })))));
        DuelSight.hook();
    }
    static void safely(Runnable r) { try { r.run(); } catch (RuntimeException | LinkageError x) { Report.crashed(x); } }
    static void newWorld() { foe = null; angry.clear(); DuelSight.newWorld(); DuelBoom.newWorld(); DuelBow.reset(); DuelMove.reset(); clear(); }

    // ---------------------------------------------------------------- where, and against whom

    private static String server() { var mc = Minecraft.getInstance(); return mc.getCurrentServer() == null ? "" : mc.getCurrentServer().ip.toLowerCase(Locale.ROOT); }
    /** In a world of its own, or on a server the player marked while being an operator there. */
    static boolean allowed(LocalPlayer p) { return p != null && (Minecraft.getInstance().hasSingleplayerServer() || !server().isEmpty() && SERVERS.get().contains(server())); }
    static String mark() {
        var p = Minecraft.getInstance().player; if (p == null || server().isEmpty()) return "Join your server first.";
        if (!p.hasPermissions(2)) return "You're not an operator here, so I can't tell that it's yours. Use /op on the server console first.";
        List<String> l = new ArrayList<>(SERVERS.get()); if (!l.contains(server())) l.add(server()); put(SERVERS, l); return "Done. The PvP part works on this server from now on.";
    }
    static boolean friendly(LocalPlayer p, Player q) { String n = q.getGameProfile().getName(); return FRIENDS.get().stream().anyMatch(n::equalsIgnoreCase) || OWN.get().stream().anyMatch(n::equalsIgnoreCase) || Team.mates.stream().anyMatch(m -> m.name().equalsIgnoreCase(n)) || p.isAlliedTo(q); }
    static String friend(String n) { List<String> l = new ArrayList<>(FRIENDS.get()); boolean was = l.removeIf(n::equalsIgnoreCase); if (!was) l.add(n); put(FRIENDS, l); if (foe != null && foe.getGameProfile().getName().equalsIgnoreCase(n)) foe = null; return was ? n + " isn't a friend any more." : n + " is a friend now. I won't touch them."; }
    static boolean valid(LocalPlayer p, Player q) { return q != p && q.isAlive() && !q.isSpectator() && !q.isCreative() && !friendly(p, q); }
    /** Who hurt the player lately, and when */
    private static final Map<UUID, Integer> angry = new HashMap<>(); static Player foe;
    private static void hurt(LocalPlayer p) { if (p.hurtTime == 0 || p.hurtTime != p.hurtDuration) return; var s = p.getLastDamageSource(); if (s != null && s.getEntity() instanceof Player q && q != p) angry.put(q.getUUID(), p.tickCount); }
    private static Player find(LocalPlayer p) {
        Player out = null; double top = 1e9; double far = BOW.get() && DuelBow.slot(p) >= 0 ? 40 : CHASE.get() ? 24 : 9;
        for (Player q : p.level().players()) {
            if (!valid(p, q) || q.distanceTo(p) > far) continue; Integer a = angry.get(q.getUUID()); boolean mad = a != null && p.tickCount - a >= 0 && p.tickCount - a < 600; if (WHO.get() == Who.BACK && !mad) continue;
            double v = q.distanceTo(p) + q.getHealth() * 0.2 - (q == foe ? 4 : 0) - (mad ? 3 : 0) + (p.hasLineOfSight(q) ? 0 : 12); if (v < top) { top = v; out = q; }
        }
        return out;
    }

    // ---------------------------------------------------------------- the fight

    private static float forward, side; private static boolean jump, steering, run; private static int way = 1, waited, ate, turned;
    static int hits, crits; private static Vec3 speed = Vec3.ZERO;
    private static void clear() { forward = side = 0; jump = steering = run = false; }
    /** True while there's somebody to fight. The normal fighting code waits meanwhile. */
    static boolean tick(LocalPlayer p) {
        clear(); Parts.eating = false; if (WHO.get() == Who.OFF || !allowed(p) || DuelSight.free() || p.isDeadOrDying()) { if (foe != null) DuelTech.reset(); foe = null; DuelBow.stop(p); return false; }
        hurt(p); Player was = foe; foe = find(p); if (foe != was) DuelTech.reset(); if (foe == null) { if (was != null) Coach.reset(); DuelBow.stop(p); DuelBoom.idle(); return false; }
        Player t = foe; double d = gap(p, t); boolean sees = p.hasLineOfSight(t); Parts.doing = "fighting " + t.getGameProfile().getName() + ", " + (int) Math.ceil(t.getHealth() + t.getAbsorptionAmount()) + " health";
        Eater.totem(p); if (ARMOR.get()) armor(p);
        if (apple(p)) { DuelTech.lower(); Parts.eating = true; DuelBow.stop(p); steering = true; if (d < 6) { Fighter.look(p, t.getEyePosition()); forward = safe(p, -1, 0) ? -1 : 0; } return true; }
        if (!sees && d > 4) { DuelBow.stop(p); return angry.containsKey(t.getUUID()) && d < 8; }
        if (SHELL.get() && DuelBoom.shell(p)) return true;
        if ((CRYSTAL.get() || ANCHOR.get()) && d < 9 && DuelBoom.tick(p, t)) { move(p, t, d); return true; }
        if (d > 5 && BOW.get() && DuelBow.tick(p, t)) { steering = true; side = CIRCLE.get() && safe(p, 0, way) ? way * 0.6f : 0; if (side == 0) way = -way; return true; }
        DuelBow.stop(p); if (d > 9 && !CHASE.get()) return false;
        if (TECH.get()) { steering = true; Coach.tick(p, t, d); DuelTech.tick(p, t, d); forward = DuelTech.forward; side = DuelTech.strafe; jump = DuelTech.jump; run = DuelTech.sprint; return true; }
        melee(p, t, d); move(p, t, d); return true;
    }
    /** From the eyes to the nearest point of the other one: that's what the reach is measured to */
    static double gap(LocalPlayer p, Entity t) { Vec3 e = p.getEyePosition(); AABB b = t.getBoundingBox(); return e.distanceTo(new Vec3(Mth.clamp(e.x, b.minX, b.maxX), Mth.clamp(e.y, b.minY, b.maxY), Mth.clamp(e.z, b.minZ, b.maxZ))); }
    private static int weapon(LocalPlayer p, Player t) {
        if (t.isBlocking()) for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).getItem() instanceof AxeItem && Gear.works(p.getInventory().getItem(i))) return i; // an axe knocks the shield away
        return Fighter.bestWeapon(p, t);
    }
    private static void melee(LocalPlayer p, Player t, double d) {
        int s = weapon(p, t); if (p.getInventory().selected != s) { p.getInventory().selected = s; waited = 0; }
        Fighter.look(p, t.getBoundingBox().getCenter().add(0, t.getBbHeight() * 0.2, 0)); if (d > p.entityInteractionRange() || p.isUsingItem()) { waited = 0; return; }
        float full = p.getAttackStrengthScale(0.5f), delay = p.getCurrentItemAttackStrengthDelay();
        boolean could = CRIT.get() && !p.isInWater() && !p.onClimbable() && !p.isPassenger() && !p.getAbilities().flying && !t.isBlocking() && p.level().noCollision(p, p.getBoundingBox().move(0, 0.6, 0));
        if (could && p.onGround() && full >= Math.max(0, 1 - 6 / delay)) { jump = true; steering = true; }
        if (full < 0.95f) return; boolean falls = !p.onGround() && p.fallDistance > 0;
        if (could && !falls && ++waited < 14) return; waited = 0; // the way down comes in a moment
        if (falls && p.isSprinting()) { p.setSprinting(false); p.connection.send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING)); } // a sprinting hit is never a critical one
        Fighter.hit(Minecraft.getInstance(), p, t); p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); hits++; if (falls) crits++;
    }
    private static void move(LocalPlayer p, Player t, double d) {
        steering = true; if (d > 2.6) { boolean go = CHASE.get() || d < 4.5; forward = go && safe(p, 1, 0) ? 1 : 0; if (forward > 0 && p.horizontalCollision && p.onGround()) jump = true; } else if (d < 1.2 && safe(p, -1, 0)) forward = -0.6f;
        if (!CIRCLE.get() || d > 5) return; if (p.horizontalCollision && p.tickCount - turned > 10 || !safe(p, 0, way) || p.tickCount - turned > 45) { way = -way; turned = p.tickCount; } side = safe(p, 0, way) ? way : 0;
    }
    /** Is there floor a step ahead in this direction, and no fire or lava? */
    static boolean safe(LocalPlayer p, float f, float s) {
        float y = p.getYRot() * Mth.DEG_TO_RAD; Vec3 v = new Vec3(-Mth.sin(y) * f + Mth.cos(y) * s, 0, Mth.cos(y) * f + Mth.sin(y) * s).normalize().scale(1.1); var l = p.level();
        for (int i = 1; i <= 2; i++) { BlockPos b = BlockPos.containing(p.position().add(v.scale(i * 0.6)).add(0, 0.2, 0)); boolean floor = false; for (int k = 0; k <= 3 && !floor; k++) { BlockPos q = b.below(k); var x = l.getBlockState(q); if (!x.getFluidState().isEmpty() && x.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) || x.is(net.minecraft.world.level.block.Blocks.FIRE) || x.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) return false; floor = !x.getCollisionShape(l, q).isEmpty() || !x.getFluidState().isEmpty(); } if (!floor) return false; }
        return true;
    }
    private static boolean apple(LocalPlayer p) {
        if (!APPLE.get() || !Gear.handsFree(p)) return false; if (Eater.eating) { Eater.tick(p); if (!Eater.eating) ate = p.tickCount; return Eater.eating; }
        if (p.getHealth() >= p.getMaxHealth() * 0.5f || p.tickCount - ate < 60 && p.tickCount >= ate || !p.getInventory().contains(new ItemStack(Items.GOLDEN_APPLE)) && !p.getInventory().contains(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE))) return false;
        Eater.tick(p); return Eater.eating;
    }
    static double worth(ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem a) || !Gear.works(s)) return 0; double v = a.getDefense() + a.getToughness() * 0.6 + 0.1;
        return v + 0.7 * Port.protection(s);
    }
    /** Better armor out of the bag, one piece at a time */
    private static void armor(LocalPlayer p) {
        if (p.tickCount % 8 != 0 || !Gear.handsFree(p) || p.containerMenu != p.inventoryMenu) return;
        for (int k = 0; k < 4; k++) {
            ItemStack on = p.getInventory().armor.get(k); if (on.is(Items.ELYTRA) || Port.binding(on)) continue; int best = -1; double top = worth(on) + 0.05; EquipmentSlot e = new EquipmentSlot[]{EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD}[k];
            for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (!(s.getItem() instanceof ArmorItem a) || a.getEquipmentSlot() != e || Port.binding(s)) continue; double v = worth(s); if (v > top) { top = v; best = i; } }
            if (best < 0) continue; int from = best < 9 ? best + 36 : best, to = 8 - k; var m = p.inventoryMenu;
            if (on.isEmpty()) Gear.click(p, m, from, 0, ClickType.QUICK_MOVE); else { Gear.click(p, m, from, 0, ClickType.PICKUP); Gear.click(p, m, to, 0, ClickType.PICKUP); Gear.click(p, m, from, 0, ClickType.PICKUP); } return;
        }
    }

    // ---------------------------------------------------------------- every tick, fight or not

    private static void always() {
        var mc = Minecraft.getInstance(); var p = mc.player; if (p == null) return;
        while (FIGHT.consumeClick()) { put(WHO, WHO.get() == Who.OFF ? Who.BACK : WHO.get() == Who.BACK ? Who.ALL : Who.OFF); Fighter.say(!allowed(p) ? "That only works on your own servers. Mark this one on the PvP page." : switch (WHO.get()) { case OFF -> "I leave players alone."; case BACK -> "I fight players who hit you."; case ALL -> "I fight every player who comes close, except friends."; }); }
        while (FREE.consumeClick()) if (allowed(p)) DuelSight.free(!DuelSight.free()); while (BUILD.consumeClick()) if (allowed(p)) { put(BRIDGE, !BRIDGE.get()); Fighter.say(BRIDGE.get() ? "Bridging." : "No more bridging."); }
        if (!allowed(p)) { if (DuelSight.free()) DuelSight.free(false); return; }
        for (Team.Mate m : Team.mates) if (OWN.get().stream().noneMatch(m.name()::equalsIgnoreCase)) { List<String> l = new ArrayList<>(OWN.get()); l.add(m.name()); put(OWN, l); } // remembered, for when that game freezes or leaves
        if (PUSH.get() < 100 && p.hurtTime > p.hurtDuration - 4 && !p.isPassenger()) { Vec3 v = p.getDeltaMovement(), d = v.subtract(speed); if (d.lengthSqr() > 0.0025) p.setDeltaMovement(speed.add(d.scale(PUSH.get() / 100.0))); } // whatever changed between two ticks came from the server
        DuelSight.tick(p); DuelMove.tick(p);
    }
    /** Turns what it wants into key presses, unless the player steers. */
    private static void steer(LocalPlayer p, net.minecraft.client.player.Input in) {
        if (!allowed(p) || DuelSight.free()) return; boolean own = in.forwardImpulse != 0 || in.leftImpulse != 0;
        if (steering && foe != null) { if (!own) { in.forwardImpulse = forward; in.leftImpulse = -side; in.up = forward > 0; if (run || forward > 0.9f && gap(p, foe) > 3.5) p.setSprinting(true); } if (jump) in.jumping = true; }
        if (DODGE.get() && !own) DuelBow.dodge(p, in); DuelMove.steer(p, in);
    }

    // ---------------------------------------------------------------- hands

    /** Puts a block there, against any neighbour that carries it. True when it was sent. */
    static boolean place(LocalPlayer p, BlockPos b, int slot) {
        var l = p.level(); if (slot < 0 || !l.getBlockState(b).canBeReplaced() || p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > p.blockInteractionRange()) return false;
        for (var d : net.minecraft.core.Direction.values()) { BlockPos n = b.relative(d); var s = l.getBlockState(n); if (s.canBeReplaced() || s.hasBlockEntity() || s.getCollisionShape(l, n).isEmpty() || s.getMenuProvider(l, n) != null) continue; return use(p, new BlockHitResult(Vec3.atCenterOf(n).add(Vec3.atLowerCornerOf(d.getOpposite().getNormal()).scale(0.5)), d.getOpposite(), n, false), slot); }
        return false;
    }
    static boolean use(LocalPlayer p, BlockHitResult h, int slot) {
        int old = p.getInventory().selected; p.getInventory().selected = slot; boolean ok = Minecraft.getInstance().gameMode.useItemOn(p, net.minecraft.world.InteractionHand.MAIN_HAND, h).consumesAction(); if (ok) p.swing(net.minecraft.world.InteractionHand.MAIN_HAND); p.getInventory().selected = old; return ok;
    }
    static int hotbar(LocalPlayer p, Predicate<ItemStack> f) { for (int i = 0; i < 9; i++) if (f.test(p.getInventory().getItem(i))) return i; return -1; }
}
