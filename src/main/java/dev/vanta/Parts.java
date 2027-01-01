package dev.vanta;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.player.LocalPlayer;

/** Where an extra part of the mod hooks in. The PvP part is one: without its classes in the file, Vanta runs just the same. */
final class Parts {
    /** One switch on the PvP page. value: what stands on the right, or null for a plain on/off. */
    record Opt(String group, String name, String tip, BooleanSupplier on, Supplier<String> value, IntConsumer press) {}
    static final List<Opt> opts = new ArrayList<>();
    /** Fights something the rest doesn't know about. True while it has the player. */
    static Predicate<LocalPlayer> fight; static boolean eating; static String doing = "";
    /** Why the part is switched off here, or null. mark: the player says this server is theirs. */
    static Supplier<String> gate; static Supplier<String> mark;
    static void load() {
        try { Class.forName("dev.vanta.Duel").getDeclaredMethod("init").invoke(null); } catch (ClassNotFoundException e) { /* not in this file */ } catch (ReflectiveOperationException | LinkageError e) { opts.clear(); fight = null; RunLog.add("The PvP part doesn't work here: " + (e.getCause() == null ? e : e.getCause())); }
    }
    /** The player is looking around with the camera away from the body: nothing may turn it, move it or press anything. */
    static BooleanSupplier away = () -> false;
    /** Who's never attacked */
    static Supplier<List<String>> friends = List::of; static Consumer<String> friend = n -> { };
    static boolean here() { return !opts.isEmpty(); }
}
