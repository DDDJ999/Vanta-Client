package dev.vanta;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Buildings to choose from, with a picture of each. They're from the mod Prefab by WuestMan and Kaojinn (MIT, see assets/vanta/houses/LICENSE.txt).
 * With empty hands it first gets a chest and tools, then everything the building takes, and then builds it.
 */
final class Houses {
    record House(String id, String name, String group, int blocks, String size) { net.minecraft.resources.ResourceLocation picture() { return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("vanta", "houses/" + id + ".png"); } }
    static final String[] GROUPS = {"House", "Farm", "Other"}; static final int PW = 176, PH = 132;
    private static List<House> all;
    static List<House> all() {
        if (all != null) return all; List<House> l = new ArrayList<>();
        try (InputStream in = open("list.txt")) { for (String s : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) { String[] a = s.trim().split("\t"); if (a.length == 5) l.add(new House(a[0], a[1], a[2], Integer.parseInt(a[3]), a[4])); } } catch (IOException | RuntimeException e) { RunLog.trouble("the list of houses", e instanceof Exception x ? x : null); }
        l.sort(Comparator.comparingInt(House::blocks)); return all = List.copyOf(l);
    }
    static List<House> of(String group) { return all().stream().filter(h -> h.group.equals(group)).toList(); }
    private static InputStream open(String f) throws IOException { InputStream in = Houses.class.getResourceAsStream("/assets/vanta/houses/" + f); if (in == null) throw new FileNotFoundException(f); return in; }
    static House find(String words) {
        String w = words.toLowerCase(Locale.ROOT).trim(); for (House h : all()) if (h.name.equalsIgnoreCase(w) || h.id.equals(w.replace(' ', '_'))) return h;
        for (House h : all()) if (h.name.toLowerCase(Locale.ROOT).contains(w)) return h; return null;
    }
    /** The blueprint, or null. It goes to a file first: after a restart the build is picked up from there. */
    static Build.Print print(House h) {
        try { Path f = Report.folder().resolve("houses").resolve(h.id + ".nbt"); byte[] b; try (InputStream in = open(h.id + ".nbt")) { b = in.readAllBytes(); } if (!Files.exists(f) || !Arrays.equals(Files.readAllBytes(f), b)) { Files.createDirectories(f.getParent()); Files.write(f, b); } return Build.read(f, h.name); }
        catch (IOException | RuntimeException e) { RunLog.trouble("the blueprint of " + h.name, e instanceof Exception x ? x : null); return null; }
    }

    // ---------------------------------------------------------------- from nothing to a house

    private static House next; private static long since, asked; private static boolean began;
    static boolean waiting() { return next != null; }
    static void stop() { next = null; }
    static String note() { return next == null ? "" : "getting ready to build the " + next.name.toLowerCase(Locale.ROOT); }
    /** Says what happens, or why it can't. */
    static String start(LocalPlayer p, House h) {
        if (!BaritoneLink.installed()) return "I need Baritone for this."; if (Home.foreign()) return "Your home is saved for another server. Press Same server or Home is here on the Work page first."; if (Shift.build) return "I'm building already. Stop that first.";
        if (Shift.on) Shift.stop("Stopped."); next = h; since = System.currentTimeMillis(); began = false;
        if (Home.set() && !Home.chests().isEmpty()) return begin(p);
        String s = Starter.start(p); if (!Starter.busy()) { next = null; return s; } return "First a chest and some tools, then the " + h.name.toLowerCase(Locale.ROOT) + ": " + h.blocks + " blocks. " + s;
    }
    private static String begin(LocalPlayer p) {
        House h = next; next = null; Build.Print b = print(h); if (b == null) return "I can't read the blueprint of the " + h.name + ".";
        Home.Spot home = Home.spot(); if (!home.near(p, 120) && !home.here(p)) return "Come to your home's world first.";
        String no = Build.near(p, b); return no != null ? no : "";
    }
    /** Once the starter is through with the chest and the first tools. */
    static void tick(LocalPlayer p) {
        if (next == null || p.tickCount % 20 != 11) return; if (Starter.busy() || Shift.on || Shift.busy()) { began = true; asked = System.currentTimeMillis(); return; }
        if (!Home.set() || Home.chests().isEmpty()) { if (began || System.currentTimeMillis() - since > 20_000) { Fighter.say("I couldn't set up a first chest, so I can't build the " + next.name.toLowerCase(Locale.ROOT) + " yet."); next = null; } return; }
        if (!Craft.ready() || System.currentTimeMillis() - asked < 3000) return; String s = begin(p); if (!s.isEmpty()) Fighter.say(s);
    }
}
