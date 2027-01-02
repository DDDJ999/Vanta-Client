package dev.vanta;

import java.util.*;
import java.util.regex.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.*;

/** Knows what kind of land something comes from, asks the server where the nearest is, and goes there. For players who may use /locate and teleport. */
final class Go {
    /** Something that comes from the ground or a field, and what to ask the server for. b: a biome, s: a structure */
    private static final Map<String, String> LAND = new LinkedHashMap<>();
    static {
        String[][] l = {{"spruce_log spruce_sapling sweet_berries", "b #minecraft:is_taiga"}, {"acacia_log acacia_sapling", "b #minecraft:is_savanna"}, {"birch_log birch_sapling", "b minecraft:birch_forest"}, {"jungle_log jungle_sapling cocoa_beans melon_slice melon", "b #minecraft:is_jungle"},
            {"dark_oak_log dark_oak_sapling brown_mushroom red_mushroom", "b minecraft:dark_forest"}, {"mangrove_log", "b minecraft:mangrove_swamp"}, {"cherry_log cherry_sapling pink_petals", "b minecraft:cherry_grove"}, {"oak_log oak_sapling", "b #minecraft:is_forest"}, {"bamboo", "b minecraft:bamboo_jungle"},
            {"crimson_stem crimson_fungus", "b minecraft:crimson_forest"}, {"warped_stem warped_fungus", "b minecraft:warped_forest"}, {"soul_sand soul_soil", "b minecraft:soul_sand_valley"}, {"basalt blackstone magma_block", "b minecraft:basalt_deltas"},
            {"carrot potato beetroot beetroot_seeds wheat", "s #minecraft:village"}, {"nether_wart", "s minecraft:fortress"}, {"sand cactus sandstone", "b minecraft:desert"}, {"red_sand", "b #minecraft:is_badlands"}, {"ice snowball snow_block", "b minecraft:snowy_plains"}, {"sugar_cane clay_ball clay", "b #minecraft:is_river"}, {"moss_block", "b minecraft:lush_caves"}, {"lily_pad", "b minecraft:swamp"}, {"wheat_seeds pumpkin dandelion poppy", "b minecraft:plains"}, {"azure_bluet oxeye_daisy cornflower allium red_tulip orange_tulip white_tulip pink_tulip lily_of_the_valley rose_bush lilac peony", "b minecraft:flower_forest"}, {"blue_orchid", "b minecraft:swamp"}, {"sunflower", "b minecraft:sunflower_plains"}};
        for (String[] x : l) for (String i : x[0].split(" ")) LAND.put(i, x[1]);
    }
    static String land(Item i) { var id = BuiltInRegistries.ITEM.getKey(i); return id.getNamespace().equals("minecraft") ? LAND.getOrDefault(id.getPath(), "") : ""; }
    static String nice(String land) { return land.replaceFirst("^. #?[a-z_]+:(is_)?", "").replace('_', ' '); }

    private static String dim, land = ""; private static int time, step, tries; private static BlockPos at; private static long asked; private static boolean none; private static final Map<String, Integer> visits = new HashMap<>(); private static final Map<Item, Home.Spot> good = new HashMap<>();
    /** The world and the kind of land the next trip goes to */
    static void plan(String d, String l) { dim = d; land = l; time = step = tries = 0; asked = 0; at = start = null; held = 0; none = false; visits.merge(d + l, 1, (a, b) -> a >= 24 ? 1 : a + b); }
    static boolean may(LocalPlayer p) { return Home.admin(p) && Cmds.has("locate") && Cmds.has("spreadplayers"); }
    static void newWorld() { visits.clear(); good.clear(); at = start = null; asked = 0; land = ""; }
    private static BlockPos start; private static boolean spread; private static int held;
    /** Where it found some of this before */
    static Home.Spot known(Item i) { Home.Spot s = good.remove(i); return s == null || Trouble.bad(s) ? null : s; }
    static void found(Item i, Home.Spot s) { good.put(i, s); }
    static String note() { return "going to " + (land.isEmpty() ? "the " + Places.label(dim) : land.startsWith("s ") ? "a " + nice(land) : "a place with " + nice(land)); }

    /** One tick. 0 = on the way, 1 = there, -1 = that didn't work. */
    static int tick(LocalPlayer p) {
        moved = System.currentTimeMillis();
        String here = p.level().dimension().location().toString(); Home.Spot h = Home.spot(); boolean nether = dim.equals(Places.NETHER); time++;
        int scale = nether && !h.dim().equals(Places.NETHER) ? 8 : 1, n = visits.getOrDefault(dim + land, 1) - 1 + tries;
        BlockPos from = new BlockPos(Math.floorDiv(h.pos().getX(), scale), 64, Math.floorDiv(h.pos().getZ(), scale)); if (n > 0) { BlockPos o = Shift.hop(BlockPos.ZERO, n); from = from.offset(o.getX() * (land.isEmpty() ? 2 : 8), 0, o.getZ() * (land.isEmpty() ? 2 : 8)); }
        switch (step) {
            case 0 -> { // where is it?
                if (land.isEmpty()) { at = from; step = 1; time = 0; return 0; }
                if (time == 1) { none = false; asked = System.currentTimeMillis(); p.connection.sendCommand("execute in " + dim + " positioned " + from.getX() + " 64 " + from.getZ() + " run locate " + (land.startsWith("s ") ? "structure " : "biome ") + land.substring(2)); }
                if (at != null) { if (Trouble.bad(new Home.Spot(dim, at)) && ++tries < 6) { at = null; time = 0; return 0; } step = 1; time = 0; RunLog.add("The server knows " + (land.startsWith("s ") ? "a " : "") + nice(land) + " at " + at.getX() + " " + at.getZ()); }
                else if (none || time > 600) return -1;
            }
            case 1 -> { // into the right world: on top of the Nether's roof there's always something to stand on
                if (here.equals(dim)) { step = 2; time = 0; return 0; }
                if (time % 100 == 1) { if (++tries > 6) return -1; if (!Cmds.has("spreadplayers")) return -1; if (Cmds.has("effect")) p.connection.sendCommand("effect give @s minecraft:slow_falling 40 0 true"); p.connection.sendCommand("execute in " + dim + " run tp @s " + (at.getX() + 0.5) + " " + (nether ? 128 : 320) + " " + (at.getZ() + 0.5)); }
            }
            case 2 -> { // the server finds a safe floor
                if (start == null) start = p.blockPosition(); if (time == 1) spread = false; if (!spread && time > Math.min(30, Lag.gap() * 4)) { spread = true; p.connection.sendCommand("spreadplayers " + at.getX() + " " + at.getZ() + " 0 " + (24 + tries * 24) + (nether ? " under 115" : "") + " false @s"); }
                if (++held < 700 && spread && (p.getY() < p.level().getMinBuildHeight() || !p.onGround() && time > 40 || !p.level().hasChunkAt(p.blockPosition()))) { time = Math.min(time, 50 + Lag.gap() * 10); return 0; } // a slow server: the land isn't here yet
                if (time < 60 + Lag.gap() * 10) return 0; double off = Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ());
                int reach = 24 + tries * 24 + 12; if (!start.closerThan(p.blockPosition(), 4) && off < reach * 1.5 && (!nether || p.getY() < 120) && p.onGround() && dry(p)) return 1; if (++tries > 5) return -1; time = 0;
            }
        }
        return 0;
    }
    private static long moved;
    /** Being teleported by its own command right now */
    static boolean moving() { return System.currentTimeMillis() - moved < 5000; }
    /** Something solid under the feet, and no lava or water around them */
    private static boolean dry(LocalPlayer p) { for (BlockPos q : BlockPos.betweenClosed(p.blockPosition().offset(-1, -1, -1), p.blockPosition().offset(1, 1, 1))) if (p.level().getFluidState(q).is(net.minecraft.tags.FluidTags.LAVA)) return false; return !p.isInWater() && !p.level().getBlockState(p.blockPosition().below()).isAir(); }
    /** Reads the server's answer. True when it was for this. */
    static boolean heard(Component c) {
        if (step != 0 || land.isEmpty() || at != null || System.currentTimeMillis() - asked > 40_000 || !(c.getContents() instanceof TranslatableContents t) || !t.getKey().startsWith("commands.locate.")) return false;
        if (!t.getKey().contains(land.startsWith("s ") ? ".structure." : ".biome.") || t.getArgs().length == 0 || !(t.getArgs()[0] instanceof Component x ? x.getString() : "" + t.getArgs()[0]).contains(land.substring(2))) return false; // an answer to somebody else's question
        if (!t.getKey().contains(".success")) { none = true; return true; }
        Matcher m = Pattern.compile("(-?\\d+), (~|-?\\d+), (-?\\d+)").matcher(c.getString()); if (!m.find()) { none = true; return true; } try { int x = Integer.parseInt(m.group(1)), z = Integer.parseInt(m.group(3)); if (Math.abs((long) x) > 29_000_000 || Math.abs((long) z) > 29_000_000) none = true; else at = new BlockPos(x, 64, z); } catch (NumberFormatException e) { none = true; } return true;
    }
}
