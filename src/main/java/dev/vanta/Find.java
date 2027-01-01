package dev.vanta;

import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Notices structures and bases in the land that has loaded, and asks the server where structures are when the player is an admin. */
final class Find {
    enum Kind { BASE("Base"), STRUCTURE("Structure"), SPAWNER("Spawner"), LOOT("Loot chests"), PORTAL("Portal"), LOCATED("Located"), LATER("For later"); final String label; Kind(String l) { label = l; } }
    static final class Thing { final Kind kind; final String dim; BlockPos pos; String name; int size; long seen; Thing(Kind k, String d, BlockPos p, String n, int s) { kind = k; dim = d; pos = p; name = n; size = s; seen = System.currentTimeMillis(); } }
    static final List<Thing> things = new ArrayList<>(); private static int step; private static String where = "";
    static void reset() { things.clear(); step = 0; }

    /** One chunk every other tick. */
    static void tick(LocalPlayer p) {
        String on = Home.where(); if (on != null && !on.equals(where)) { where = on; reset(); load(); }
        if (!Fighter.FINDER.get() || p.tickCount % 2 != 0) return;
        int r = 10, w = 2 * r + 1; step = (step + 1) % (w * w); int x = p.chunkPosition().x + step % w - r, z = p.chunkPosition().z + step / w - r;
        if (p.level().getChunkSource().getChunk(x, z, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) instanceof LevelChunk c && !c.getBlockEntities().isEmpty()) chunk(p, c);
    }
    private static void chunk(LocalPlayer p, LevelChunk c) {
        String dim = p.level().dimension().location().toString(); int made = 0, loot = 0; BlockPos a = null, l = null; Set<Block> kinds = new HashSet<>();
        for (var e : c.getBlockEntities().entrySet()) {
            BlockPos b = e.getKey(); BlockState s = c.getBlockState(b); String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
            if (s.getBlock() instanceof SpawnerBlock) { add(Kind.SPAWNER, dim, b.immutable(), "Spawner", 1, 6); continue; }
            if (s.getBlock() instanceof EndPortalBlock || id.contains("portal") || id.contains("stargate")) { add(Kind.PORTAL, dim, b.immutable(), s.getBlock().getName().getString(), 1, 24); continue; }
            if (id.startsWith("lootr:") && Loot.opens(id.substring(6))) { loot++; if (l == null) l = b.immutable(); continue; }
            if (natural(s.getBlock(), id)) continue;
            made++; kinds.add(s.getBlock()); if (a == null) a = b.immutable();
        }
        if (loot > 0) add(Kind.LOOT, dim, l, "Loot chests", loot, 40);
        // machines, chests and signs of several kinds close together were put there by somebody
        if (made >= 6 && kinds.size() >= 3) { Home.Spot h = Home.spot(); boolean own = h != null && h.dim().equals(dim) && Math.hypot(h.pos().getX() - a.getX(), h.pos().getZ() - a.getZ()) < 96; if (!own) add(Kind.BASE, dim, a, "Somebody's base", made, 64); }
    }
    /** Ore it can't mine yet, kept here instead of all over the map */
    static void later(Home.Spot s, String n) { Thing last = things.isEmpty() ? null : things.get(things.size() - 1); add(Kind.LATER, s.dim(), s.pos(), n, 1, 40); if (things.get(things.size() - 1) != last) keep(); }
    private static int later() { int n = 0; for (Thing t : things) if (t.kind == Kind.LATER) n++; return n; }
    private static java.nio.file.Path file() { return Report.folder().resolve("ores-for-later.txt"); }
    /** One line each: where it's played, the spot, the name */
    private static void keep() {
        String on = where; List<String> mine = new ArrayList<>(); for (Thing t : things) if (t.kind == Kind.LATER) mine.add(on + "\t" + new Home.Spot(t.dim, t.pos).write() + "\t" + t.name); java.nio.file.Path f = file();
        RunLog.OUT.execute(() -> { try {
            List<String> l = new ArrayList<>(); if (java.nio.file.Files.exists(f)) for (String x : java.nio.file.Files.readAllLines(f)) if (!x.startsWith(on + "\t") && l.size() < 20_000) l.add(x);
            l.addAll(mine); RunLog.replace(f, l);
        } catch (java.io.IOException | RuntimeException e) { RunLog.trouble("the ores for later", e); } });
    }
    private static void load() { try { if (java.nio.file.Files.exists(file())) for (String x : java.nio.file.Files.readAllLines(file())) { String[] a = x.split("\t"); Home.Spot s = a.length == 3 && a[0].equals(where) ? Home.Spot.read(a[1]) : null; if (s != null) add(Kind.LATER, s.dim(), s.pos(), a[2], 1, 40); } } catch (java.io.IOException e) { /* none then */ } }
    /** Found in structures and caves as well, so it says nothing about players */
    private static boolean natural(Block b, String id) { return b instanceof BellBlock || b instanceof BrushableBlock || b instanceof SculkSensorBlock || b instanceof SculkCatalystBlock || b instanceof SculkShriekerBlock || b instanceof BeehiveBlock || b instanceof SkullBlock || b instanceof WallSkullBlock || b instanceof DecoratedPotBlock || b instanceof CampfireBlock || b instanceof BedBlock || b instanceof BannerBlock || b instanceof WallBannerBlock || id.contains("vase") || id.contains("pot") || id.contains("grave"); }
    private static Thing add(Kind k, String dim, BlockPos b, String name, int size, int join) {
        for (Thing t : things) if (t.kind == k && t.dim.equals(dim) && t.name.equals(name) && Math.hypot(t.pos.getX() - b.getX(), t.pos.getZ() - b.getZ()) <= join && Math.abs(t.pos.getY() - b.getY()) < Math.max(12, join)) { t.seen = System.currentTimeMillis(); t.size = Math.max(t.size, size); return t; }
        if (k == Kind.LATER) { int n = 0; for (Thing t : things) if (t.kind == k) n++; if (n >= 500) { Map<String, Integer> c = new HashMap<>(); for (Thing t : things) if (t.kind == k) c.merge(t.name, 1, Integer::sum); String most = Collections.max(c.entrySet(), Map.Entry.comparingByValue()).getKey(); if (c.size() > 1 && c.get(most) < 2) most = name; for (Iterator<Thing> i = things.iterator(); i.hasNext(); ) { Thing t = i.next(); if (t.kind == k && t.name.equals(most)) { i.remove(); break; } } } } // the most common one makes room, never the only diamond
        else if (things.size() - later() >= 400) for (Iterator<Thing> i = things.iterator(); i.hasNext(); ) if (i.next().kind != Kind.LATER) { i.remove(); break; } // what it only came across goes first, never the ores it noted down
        Thing t = new Thing(k, dim, b, name, size); things.add(t);
        if (k == Kind.BASE) { RunLog.add("Saw a base at " + b.toShortString() + ", " + size + " machines and chests"); if (Fighter.FIND_MARK.get()) Waypoints.save("Base " + b.getX() + ", " + b.getZ(), new Home.Spot(dim, b), 0x5CF0FF); }
        return t;
    }

    // ---------------------------------------------------------------- asking the server, admins only

    static List<String> kinds = List.of(); private static String asked = ""; private static long askedAt; static String said = "";
    static void ask(LocalPlayer p, String id) { asked = id; askedAt = System.currentTimeMillis(); said = "Asking the server..."; p.connection.sendCommand("locate structure " + id); }
    static void names() { Cmds.complete("locate structure ").thenAccept(l -> net.minecraft.client.Minecraft.getInstance().execute(() -> kinds = l)); }
    /** Reads the answer to /locate out of the chat. */
    static void heard(LocalPlayer p, Component c) {
        if (asked.isEmpty() || System.currentTimeMillis() - askedAt > 60_000 || !(c.getContents() instanceof TranslatableContents t)) return;
        if (t.getKey().startsWith("commands.locate.structure.success")) {
            var m = java.util.regex.Pattern.compile("(-?\\d+), (~|-?\\d+), (-?\\d+)").matcher(c.getString()); if (!m.find()) return;
            BlockPos b = new BlockPos(Integer.parseInt(m.group(1)), m.group(2).equals("~") ? p.getBlockY() : Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            String n = nice(asked); Thing th = add(Kind.LOCATED, p.level().dimension().location().toString(), b, n, 1, 8); th.name = n; said = n + ": " + b.getX() + ", " + b.getZ(); Waypoints.save(n + " " + b.getX() + ", " + b.getZ(), new Home.Spot(th.dim, b), 0xFFD84A); asked = "";
        } else if (t.getKey().startsWith("commands.locate.structure")) { said = "There's no " + nice(asked) + " close enough in this dimension."; asked = ""; }
    }
    static String nice(String id) { StringBuilder b = new StringBuilder(); for (String w : id.substring(Math.max(id.indexOf(':'), id.lastIndexOf('/')) + 1).split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); return b.toString(); }
}
