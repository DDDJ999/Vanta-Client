package dev.vanta;

import com.mojang.brigadier.tree.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;

/** The server's own commands. It tells every player which ones they may use, so nothing is shown that isn't there. */
final class Cmds {
    record Known(String name, String label, String tip, boolean plain) {}
    /** Useful ones from all sorts of packs. Only those this server really has are offered. */
    static final List<Known> KNOWN = List.of(
        new Known("home", "Home", "Your home on this server", true), new Known("homes", "Homes", "Lists your homes", true), new Known("sethome", "Set home", "Makes this spot your home on the server", true), new Known("rtp", "Random place", "Somewhere new, far away", true),
        new Known("wild", "Random place", "Somewhere new, far away", true), new Known("back", "Back", "Where you were before the last teleport, or where you died", true), new Known("spawn", "Spawn", "The server's spawn", true), new Known("warps", "Warps", "Lists the warps", true), new Known("warp", "Warp to...", "A public place", false),
        new Known("tpa", "Ask to teleport...", "Asks another player", false), new Known("tpaccept", "Accept", "Lets the player who asked come", true), new Known("trashcan", "Trash can", "Opens a trash can", true), new Known("enderchest", "Ender chest", "Opens your ender chest", true), new Known("craft", "Crafting", "Opens a crafting table", true),
        new Known("backpack", "Backpack", "Opens your backpack", true), new Known("kit", "Kit...", "Gives a kit", false), new Known("heal", "Heal", "Heals you", true), new Known("feed", "Feed", "Fills your hunger", true), new Known("fly", "Fly", "Flying on or off", true), new Known("repair", "Repair", "Repairs what you hold", true),
        new Known("night", "Night", "Makes it night", true), new Known("day", "Day", "Makes it day", true), new Known("claim", "Claim", "Claims the land you're on", true), new Known("shop", "Shop", "Opens the shop", true), new Known("ftbquests", "Quests...", "Quest commands", false), new Known("leaderboard", "Leaderboard...", "Who's ahead", false));

    private static RootCommandNode<SharedSuggestionProvider> root() { var c = Minecraft.getInstance().getConnection(); return c == null ? null : c.getCommands().getRoot(); }
    static boolean has(String name) { var r = root(); return r != null && r.getChild(name) != null; }
    /** Whether it does something typed just like that */
    static boolean plain(String name) { var r = root(); if (r == null) return false; CommandNode<SharedSuggestionProvider> n = r.getChild(name); return n != null && (n.getCommand() != null || n.getRedirect() != null); }
    static List<Known> here() { List<Known> l = new ArrayList<>(); Set<String> seen = new HashSet<>(); for (Known k : KNOWN) if (has(k.name) && seen.add(k.label)) l.add(k); return l; }
    /** Everything else the player may use, by name. */
    static List<String> all() { var r = root(); if (r == null) return List.of(); List<String> l = new ArrayList<>(); for (var n : r.getChildren()) if (!n.getName().contains(":")) l.add(n.getName()); Collections.sort(l); return l; }

    /** The command that goes home: the one from the settings, or whatever this server calls it. Empty when there is none. */
    static String home() {
        String s = Home.command(), w = s.split(" ")[0]; if (root() == null || has(w)) return s;
        for (String x : new String[]{"home", "h", "homes"}) if (has(x) && plain(x)) return x; return "";
    }
    /** A command that goes somewhere new, or null. */
    static String far() { for (String s : new String[]{"rtp", "wild", "randomtp", "randomteleport"}) if (plain(s)) return s; return null; }

    /** What the server would complete after this text, such as every structure after "locate structure ". */
    static CompletableFuture<List<String>> complete(String text) {
        var c = Minecraft.getInstance().getConnection(); if (c == null) return CompletableFuture.completedFuture(List.of());
        try { var parse = c.getCommands().parse(text, c.getSuggestionsProvider()); return c.getCommands().getCompletionSuggestions(parse).thenApply(s -> s.getList().stream().map(x -> x.getText()).toList()); }
        catch (RuntimeException e) { return CompletableFuture.completedFuture(List.of()); }
    }
    static void run(LocalPlayer p, String s) { RunLog.add("Typed /" + s); p.connection.sendCommand(s); }
}
