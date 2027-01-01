package dev.vanta;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.*;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;

/** Offers one or two useful things to do after joining a world, judged from what's really there. The player answers with a click in chat. */
final class Ideas {
    record Idea(String id, String ask, Runnable go) {}
    /** Set by whoever can sort the chests at home. Without it that idea is never offered. */
    static Runnable sort;
    private static int wait = -1; static final List<String> offered = new ArrayList<>();

    static void hook() {
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> { wait = 420; offered.clear(); Memo.joined(); Night.joined(); });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { wait = -1; Memo.left(); });
        // clicking a command in chat goes straight to the server, which doesn't know this one
        NeoForge.EVENT_BUS.addListener((ScreenEvent.MouseButtonPressed.Pre e) -> {
            if (!(e.getScreen() instanceof ChatScreen) || e.getButton() != 0) return;
            if (clicked(Minecraft.getInstance().gui.getChat().getClickedComponentStyleAt(e.getMouseX(), e.getMouseY()))) e.setCanceled(true);
        });
    }
    static boolean clicked(Style s) {
        ClickEvent c = s == null ? null : s.getClickEvent(); if (c == null || c.getAction() != ClickEvent.Action.RUN_COMMAND || !c.getValue().startsWith("/vanta ")) return false;
        Minecraft.getInstance().setScreen(null); try { if (c.getValue().startsWith("/vanta do ")) run(c.getValue().substring(10).trim()); else net.neoforged.neoforge.client.ClientCommandHandler.runCommand(c.getValue().substring(1)); } catch (RuntimeException | LinkageError x) { Report.crashed(x); } return true;
    }

    private static boolean busy(LocalPlayer p) { return Starter.busy() || Shift.on || Shift.busy() || Trip.on() || Fighter.held || BaritoneLink.working() || !p.isAlive() || p.isSpectator(); }
    static void tick(LocalPlayer p) {
        if (wait < 0 || --wait > 0) return;
        if (!Fighter.SUGGEST.get() || Memo.open() != null || busy(p)) { wait = -1; return; } // something is going on, or it's carrying on after a restart
        if (Minecraft.getInstance().screen != null) { wait = 100; return; } // nobody reads the chat behind a menu
        wait = -1; int n = 0;
        for (Idea i : all(p)) if (!Fighter.SUGGEST_NOT.get().contains(i.id)) { offer(p, i); if (++n == 2) break; }
    }
    private static void offer(LocalPlayer p, Idea i) {
        offered.add(i.id);
        p.displayClientMessage(Component.literal("[Vanta] " + i.ask + " ").append(button("[Yes]", i.id, ChatFormatting.GREEN, "Click to start")).append(" ").append(button("[Not now]", "later", ChatFormatting.GRAY, "Fine")).append(" ").append(button("[Don't ask again]", "never-" + i.id, ChatFormatting.DARK_GRAY, "I won't suggest this one any more")), false);
    }
    static void ask(LocalPlayer p, String id, String s, String yes) { p.displayClientMessage(Component.literal("[Vanta] " + s + " ").append(button(yes, id, ChatFormatting.GREEN, "Click to start")).append(" ").append(button("[Not now]", "later", ChatFormatting.GRAY, "Resume on the Work page still does it later")), false); }
    private static Component button(String s, String id, ChatFormatting c, String tip) { return Component.literal(s).withStyle(x -> x.withColor(c).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vanta do " + id)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(tip)))); }

    /** An answer, from a click or typed. */
    static void run(String id) {
        var p = Minecraft.getInstance().player; if (p == null) return;
        if (id.equals("later")) { Fighter.say("Alright."); return; }
        if (id.startsWith("never-")) { List<String> l = new ArrayList<>(Fighter.SUGGEST_NOT.get()); if (!l.contains(id.substring(6))) l.add(id.substring(6)); Fighter.put(Fighter.SUGGEST_NOT, l); Fighter.say("I won't suggest that again."); return; }
        if (id.equals("report")) { Night.open(); return; } // only something to look at
        if (busy(p)) { Fighter.say("I'm already busy. Stop me first."); return; }
        if (id.equals("resume")) { if (!Memo.resume()) Fighter.say("There's nothing to carry on with any more."); return; }
        for (Idea i : all(p)) if (i.id.equals(id)) { i.go.run(); return; }
        Fighter.say("That isn't needed any more.");
    }

    private static boolean has(LocalPlayer p, java.util.function.Predicate<ItemStack> f) { return p.getInventory().items.stream().anyMatch(f); }
    private static boolean pick(LocalPlayer p) { return has(p, s -> Gear.works(s) && s.isCorrectToolForDrops(Blocks.STONE.defaultBlockState())); }
    /** Everything that would make sense right now, the most useful first. */
    static List<Idea> all(LocalPlayer p) {
        List<Idea> l = new ArrayList<>(); if (!BaritoneLink.installed()) return l;
        boolean home = Home.set() && !Home.foreign(), chests = home && !Home.chests().isEmpty(); int wood = Kit.wood(p);
        if (Gear.food(p) == 0 && Hunger.cakes(p) == 0 && p.getFoodData().getFoodLevel() <= 14) {
            if (chests) l.add(new Idea("food", "You're hungry and have no food. Should I get some?", () -> { Fighter.say("Getting something to eat."); Craft.need(Items.COOKED_BEEF, 8, "getting food"); Shift.startCraft(); }));
            else l.add(new Idea("food", "You're hungry and have no food. Should I hunt some cows?", () -> { if (!Fighter.HUNT.get().contains("minecraft:beef")) Hunt.toggle(Hunt.WANTS.stream().filter(w -> w.icon() == Items.BEEF).findFirst().orElseThrow()); Shift.startHunt(); }));
        }
        boolean bare = !Home.set() && !Home.foreign(); if (bare) l.add(new Idea("house", "You have no base here yet. Should I gather everything and build you a house? You can also pick one of " + Houses.all().size() + " buildings in the menu under Build.", () -> Fighter.say(Houses.start(p, Houses.find("Basic house"))))); if (bare) l.add(new Idea("starter", "Nothing is set up here yet. Should I chop some wood, make a chest, and make this your home?", () -> Fighter.say(Starter.start(p))));
        if (!home) l.add(new Idea("home", Home.foreign() ? "Your home is saved for another server. Should I make this spot your home here?" : "I don't know where home is. Should I make this spot your home?", () -> Home.here(p)));
        else if (chests && Shift.missing(p, false) == null && !Fighter.CHECKPOINT.get().isEmpty()) { Home.Spot s = Home.Spot.read(Fighter.CHECKPOINT.get()); if (s != null) l.add(new Idea("carry-on", "Last time I worked at " + s.nice() + ". Should I carry on there?", () -> Shift.resumeLast())); }
        if (!bare && wood == 0 && !chests && !Base.near(p)) l.add(new Idea("wood", "You have no wood. Should I go chop some?", () -> { StringBuilder b = new StringBuilder("mine 24"); for (Block k : trees(p)) b.append(' ').append(BuiltInRegistries.BLOCK.getKey(k)); Fighter.say("Getting some wood."); BaritoneLink.command(b.toString()); }));
        if (home && !chests) l.add(new Idea("chest", "I have no chest to unload into. Should I show you how to add one?", () -> { Fighter.openMenu("work"); MenuScreen.say("Close this, look at a chest, open the menu again and press Add this chest."); }));
        if (chests && !pick(p) && !Shift.loot && Craft.ready()) l.add(new Idea("pickaxe", "You have no working pickaxe. Should I get or make one?", () -> { if (Craft.stock(Items.IRON_INGOT) >= 3) Craft.order(Items.IRON_PICKAXE, 1); else Craft.order(Items.STONE_PICKAXE, 1); Shift.startCraft(); }));
        int ripe = Crops.ripe(p, p.blockPosition(), Fighter.CROP_RANGE.get()).size(); if (ripe >= 8) l.add(new Idea("crops", ripe + " crops are ripe around here. Should I pick them and plant new ones?", Shift::startCrops));
        if (sort != null && chests && Home.chests().size() > 1 && Home.spot().near(p, 48)) l.add(new Idea("sort", "Should I sort your " + Home.chests().size() + " home chests?", sort));
        return l;
    }
    /** The kinds of tree standing around, or all ordinary ones. */
    static List<Block> trees(LocalPlayer p) {
        Set<Block> s = new LinkedHashSet<>(); for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-32, -8, -32), p.blockPosition().offset(32, 16, 32))) { Block k = p.level().getBlockState(b).getBlock(); if (new ItemStack(k).is(ItemTags.LOGS) && !BuiltInRegistries.BLOCK.getKey(k).getPath().startsWith("stripped") && !BuiltInRegistries.BLOCK.getKey(k).getPath().endsWith("_wood")) s.add(k); }
        if (s.isEmpty()) s.addAll(List.of(Blocks.OAK_LOG, Blocks.BIRCH_LOG, Blocks.SPRUCE_LOG, Blocks.JUNGLE_LOG, Blocks.ACACIA_LOG, Blocks.DARK_OAK_LOG, Blocks.MANGROVE_LOG, Blocks.CHERRY_LOG)); return new ArrayList<>(s);
    }
}
