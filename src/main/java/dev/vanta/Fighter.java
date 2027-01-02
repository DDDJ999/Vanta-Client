package dev.vanta;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;

final class Fighter {
    enum Mode { AUTO, ON, OFF }
    /** Where something goes that the player ordered: stays in the bag, gets put on, or into a chest */
    enum Made { BAG, WEAR, CHEST }
    static final ModConfigSpec.EnumValue<Made> MADE;

    static final ModConfigSpec SPEC;
    static final ModConfigSpec.EnumValue<Mode> MODE;
    static final ModConfigSpec.EnumValue<Guard.Spawners> SPAWNERS;
    static final ModConfigSpec.IntValue STOP_HEALTH, LOGOUT_HEALTH, FLEE_HEALTH, BOSS_HEALTH, MAX_HOPS, LOOK, RADIUS, GOAL, HOURS, DEATHS, LOOT_RANGE, HUNT_GOAL, SMITH_KEEP, POT_COUNT, APART, AWAY, KEEP_LEVELS, BASE_SIZE;
    static final ModConfigSpec.ConfigValue<String> AI_URL, AI_MODEL;
    static final ModConfigSpec.BooleanValue AI, AI_SOLVE, MEGA_AUTO, MEGA_DEEP, REPLANT, LOST, COLONY, ROUTINE_LOOP, CARRY_ON, CLEAN_AUTO, STOCK, COOKED, SWIM, INFUSE, STONES, EAT, TOTEM, ESCAPE, JUNK, NEARBY, BRIGHT, PARKOUR, DANGER, UNSTICK, BLOCKS, LOGOUT, ARRIVE_LOGOUT, HUD, RECONNECT, TRASH, LOOT_ANY, BACKPACK, BUILD_FIRST, BUILD_HOP, KIT_PACK, UNLOAD, GEAR, SMITH, KIT, ROAD, POTS, AURA, WALL, RANGED, STAY, EVEN, GRAB, TEAM, SHARE_LOOT, FETCH, SELF, SLEEP, RTP, FINDER, FIND_MARK, MAP_HOME, MAP_WORK, MAP_DANGER, MAP_SPAWNER, MAP_LATER, MAP_DIED, ULTIMINE, CLOUD, WEAR, FLY, MELT, PROTECT, DOORS;
    static final ModConfigSpec.EnumValue<Hunger.Keep> KEEP_INV;
    static final ModConfigSpec.ConfigValue<List<? extends String>> ALWAYS, NEVER, MINE, CHESTS, KEEP, TOSS, BRING, HUNT, PREY, KIT_LIST, STOCK_LIST, CLEAN_LIST, ROUTINE, MOVING, BEFORE, LOADOUTS;
    static final ModConfigSpec.ConfigValue<String> HOME_POS, HOME_CMD, BACK_CMD, CHECKPOINT, TRASH_CMD, WEBHOOK, BIN, KIT_BOX, HOME_ON, POT_SOIL, POT_PLANT;
    static final ModConfigSpec.IntValue MEGA_STYLE, MEGA_FULL, CROP_RANGE, HERD_KEEP;
    static final ModConfigSpec.BooleanValue CROP_STAY, HERD_BREED, HERD_TAKE, HERD_SHEAR, HERD_STAY, SUGGEST;
    static final ModConfigSpec.ConfigValue<List<? extends String>> CROPS, HERD, SUGGEST_NOT;
    static {
        var b = new ModConfigSpec.Builder();
        MODE = b.comment("AUTO = fight only while Baritone is working, ON = always, OFF = never").defineEnum("mode", Mode.AUTO);
        STOP_HEALTH = b.comment("Stop Baritone and warn you at this health or lower (20 = full). 0 turns this off").defineInRange("stopHealth", 8, 0, 1000);
        EAT = b.comment("Eat when hungry or hurt").define("autoEat", true);
        TOTEM = b.comment("Move a Totem of Undying to the off hand at low health").define("autoTotem", true);
        DANGER = b.comment("Stop Baritone within 400 blocks of a Chaos Island").define("avoidChaosIslands", true);
        UNSTICK = b.comment("Work out why Baritone is stuck and try to fix it").define("unstick", true);
        BLOCKS = b.comment("Teach Baritone which modded blocks are solid, such as huge lily pads and pipes").define("moddedBlocks", true);
        LOGOUT = b.comment("On a trip, leave the game before dying").define("tripLogout", false);
        LOGOUT_HEALTH = b.comment("Health at which a trip logs out").defineInRange("tripLogoutHealth", 7, 1, 1000);
        ARRIVE_LOGOUT = b.comment("Log out after arriving instead of standing guard").define("logoutOnArrival", false);
        HUD = b.comment("Show what Vanta is doing on screen").define("showStatus", true);
        ALWAYS = b.comment("Mobs to always attack, such as alexsmobs:guster").defineListAllowEmpty(List.of("alwaysAttack"), List::of, o -> o instanceof String);
        NEVER = b.comment("Mobs to never attack").defineListAllowEmpty(List.of("neverAttack"), List::of, o -> o instanceof String);
        ESCAPE = b.comment("In danger: mark the spot in JourneyMap, teleport home, heal, and go back").define("escapeHome", true);
        FLEE_HEALTH = b.comment("Go home at this health or lower (20 = full). It also leaves earlier when it's losing").defineInRange("escapeHealth", 9, 1, 1000);
        BOSS_HEALTH = b.comment("While working alone, go home when a hostile mob with this much health comes close. 0 turns this off").defineInRange("bossHealth", 150, 0, 100000);
        HOME_ON = b.comment("The server or world home is on, so it never goes to those coordinates anywhere else").define("homeServer", "");
        HOME_POS = b.comment("Where home is: dimension x y z").define("home", "");
        HOME_CMD = b.comment("Command that takes you home when you aren't an admin").define("homeCommand", "home");
        BACK_CMD = b.comment("Command that takes you back to work when you aren't an admin. A name starting with 'home ' is set by itself before leaving").define("backCommand", "home vanta");
        CHESTS = b.comment("Containers at home to unload into").defineListAllowEmpty(List.of("chests"), List::of, o -> o instanceof String);
        MINE = b.comment("Blocks to collect").defineListAllowEmpty(List.of("collect"), List::of, o -> o instanceof String);
        JUNK = b.comment("Throw out rubble such as cobblestone and gravel when the bag is full").define("dropRubble", true);
        NEARBY = b.comment("When your chests are full, use any chest or barrel within 8 blocks of home, and build a new one if those are full too").define("findOrBuildChests", true);
        CHECKPOINT = b.comment("Where it last worked").define("checkpoint", "");
        MAX_HOPS = b.comment("How many times to move 80 blocks on when nothing is left nearby").defineInRange("searchHops", 16, 0, 200);
        BRIGHT = b.comment("See in the dark").define("fullbright", false);
        PARKOUR = b.comment("Movement no normal player can do: big parkour, walking up full blocks, no fall damage. Only for servers that allow it").define("impossibleParkour", true);
        RADIUS = b.comment("Stay within this many blocks of where the shift started. 0 = no limit").defineInRange("workRadius", 0, 0, 100000);
        GOAL = b.comment("Stop once this many items are in the chests. 0 = never").defineInRange("stopAfterItems", 0, 0, 10000000);
        HOURS = b.comment("Stop after this many hours. 0 = never").defineInRange("stopAfterHours", 0, 0, 240);
        DEATHS = b.comment("Stay home after this many deaths within half an hour. 0 = never").defineInRange("stopAfterDeaths", 3, 0, 100);
        RECONNECT = b.comment("Join again and carry on when the server restarts during a shift").define("reconnect", true);
        TRASH = b.comment("Put rubble in the server's trash can instead of on the ground, if it has one").define("useTrashCan", true);
        TRASH_CMD = b.comment("Command that opens the trash can").define("trashCommand", "trashcan");
        WEBHOOK = b.comment("Your own Discord webhook link, for a message when it dies or stops. Empty = off. Keep it private").define("discordWebhook", "");
        HUNT = b.comment("What to farm mobs for").defineListAllowEmpty(List.of("farmItems"), List::of, o -> o instanceof String);
        PREY = b.comment("Other mobs to farm").defineListAllowEmpty(List.of("farmMobs"), List::of, o -> o instanceof String);
        HUNT_GOAL = b.comment("Stop farming at this many items. 0 = keep going").defineInRange("farmGoal", 0, 0, 1000000);
        STAY = b.comment("Farm from one spot, such as a mob farm, instead of walking after mobs").define("farmFromOneSpot", false);
        LOOT_RANGE = b.comment("How far to look for loot chests").defineInRange("lootRange", 64, 16, 160);
        LOOT_ANY = b.comment("With Lootr installed: also empty ordinary chests, which may belong to somebody").define("lootAnyChest", false);
        BUILD_HOP = b.comment("Teleport around the building site when you're an admin, instead of climbing").define("hopWhileBuilding", true);
        LOST = b.comment("After a death, offer to get what was lost").define("offerLostThings", true);
        LOADOUTS = b.comment("Saved loadouts").defineListAllowEmpty(List.of("loadouts"), List::of, o -> o instanceof String);
        REPLANT = b.comment("Plant a sapling where a tree was cut down").define("replantTrees", true);
        MEGA_AUTO = b.comment("Build another storage room in the megabase when the chests get full").define("megabaseGrows", true);
        MEGA_DEEP = b.comment("The megabase goes under the ground instead of on top").define("megabaseUnderground", true);
        MEGA_STYLE = b.comment("What the megabase is made of: 0 cobblestone, 1 stone bricks, 2 deepslate").defineInRange("megabaseStyle", 0, 0, 2);
        MEGA_FULL = b.comment("How full the chests get before it builds another storage room, in percent").defineInRange("megabaseFull", 85, 50, 100);
        BUILD_FIRST = b.comment("Collect everything for a building before the first block").define("collectBeforeBuilding", true);
        KIT_PACK = b.comment("Keep the road kit in the Sophisticated Backpack").define("kitInBackpack", true);
        BACKPACK = b.comment("Put things in your Sophisticated Backpack before going home").define("useBackpack", true);
        UNLOAD = b.comment("Also go home to unload when you typed a Baritone mine command yourself").define("unloadForBaritone", true);
        AURA = b.comment("Hit every hostile mob in reach with each swing").define("hitEverythingInReach", true);
        RANGED = b.comment("Shoot back at archers with a bow, run them down, or take cover").define("fightArchers", true);
        WALL = b.comment("While digging with mobs around, close the gaps with cobblestone or dirt from the hotbar").define("wallIn", true);
        SPAWNERS = b.comment("AVOID = leave when a spawner is making trouble, BREAK = mine spawners on sight, IGNORE = carry on, TAKE = bring them home with Silk Touch").defineEnum("spawners", Guard.Spawners.AVOID);
        SMITH = b.comment("Make a sword, armor and a pickaxe at home from the iron and diamonds in your chests, when that beats what it has").define("makeGear", true);
        SMITH_KEEP = b.comment("Iron and diamonds to always leave in the chests, this many of each").defineInRange("makeGearLeave", 16, 0, 100000);
        POTS = b.comment("Harvest ripe botany pots near home on every visit").define("tendBotanyPots", true);
        POT_COUNT = b.comment("How many pots to build in a line").defineInRange("potLine", 8, 1, 64);
        POT_SOIL = b.comment("What goes into the pots").define("potSoil", "minecraft:dirt");
        POT_PLANT = b.comment("What gets planted in them").define("potPlant", "minecraft:oak_sapling");
        KIT = b.comment("Take the road kit along from home").define("roadKit", true);
        KIT_LIST = b.comment("What's in the road kit, as item=amount. #minecraft:logs is any kind of log").defineListAllowEmpty(List.of("roadKitItems"), () -> List.of("minecraft:diamond=16", "minecraft:iron_ingot=16", "minecraft:stick=16", "#minecraft:logs=8", "minecraft:crafting_table=1"), o -> o instanceof String);
        KIT_BOX = b.comment("Your own chest with things for the road kit").define("roadKitChest", "");
        ROAD = b.comment("Make new tools, weapons and armor on the road when they break, and pick up wood found underground").define("makeGearOnTheRoad", true);
        MADE = b.comment("Where things go that you ordered, once they are made. BAG = they stay with you, WEAR = put on what can be worn, CHEST = into the chests at home").defineEnum("orderedThings", Made.BAG);
        GEAR = b.comment("Take armor, tools, weapons, food and totems out of your home chests when it needs them or they are better").define("gearFromHome", true);
        BRING = b.comment("Items to always bring a stack of from home").defineListAllowEmpty(List.of("bringItems"), List::of, o -> o instanceof String);
        KEEP = b.comment("Items to always keep").defineListAllowEmpty(List.of("keepItems"), List::of, o -> o instanceof String);
        TOSS = b.comment("Items to always throw away").defineListAllowEmpty(List.of("trashItems"), List::of, o -> o instanceof String);
        BIN = b.comment("Your own trash can block, near home").define("trashCan", "");
        EVEN = b.comment("With several ores on the list, leave one alone while it's far ahead of the others and there's something rarer around").define("evenOres", true);
        GRAB = b.comment("Also dig ores from the list that are in reach on the way").define("oresOnTheWay", true);
        TEAM = b.comment("Work together with other games on this PC that run Vanta on the same server").define("team", true);
        APART = b.comment("How far two miners keep apart, in blocks").defineInRange("teamDistance", 64, 16, 1000);
        SHARE_LOOT = b.comment("Leave loot chests that are closer to the other one. Not needed with Lootr, where everyone gets their own loot").define("teamSplitLoot", false);
        FETCH = b.comment("Go out for things the crafter is missing").define("crafterFetches", true);
        SELF = b.comment("Make its own tools and get its own food when there are none left").define("selfSufficient", true);
        SLEEP = b.comment("Sleep in a bed near home when it's there at night").define("sleepAtNight", false);
        AWAY = b.comment("Start working by itself after this many minutes without anyone at the keyboard. 0 = never").defineInRange("startWhenAway", 0, 0, 240);
        RTP = b.comment("When nothing is left around, use the server's random teleport if it has one").define("useRandomTeleport", true);
        FINDER = b.comment("Notice structures and bases in the land around").define("finder", true);
        FIND_MARK = b.comment("Mark bases it finds in JourneyMap").define("markBases", true);
        ULTIMINE = b.comment("Hold FTB Ultimine's key while digging something on the list, for the whole vein at once").define("useUltimine", true);
        CLOUD = b.comment("Use the double jump of Cloud in a Bottle to save itself from falls").define("useDoubleJump", true);
        WEAR = b.comment("Put on useful things from Artifacts when it finds them").define("wearArtifacts", true);
        MELT = b.comment("Smelt raw ores from the chests in the furnaces near home, and put the ingots back").define("smeltRawOres", true);
        INFUSE = b.comment("Enchant its own gear at an Enchanting Infuser near home when it has the levels").define("useInfuser", true);
        KEEP_LEVELS = b.comment("Levels the infuser never gets").defineInRange("keepLevels", 0, 0, 1000);
        COLONY = b.comment("Share one job board with the other games on this PC").define("colony", false);
        ROUTINE = b.comment("The daily routine, as job=minutes").defineListAllowEmpty(List.of("routine"), List::of, o -> o instanceof String);
        ROUTINE_LOOP = b.comment("Start the routine over when it's through").define("routineAgain", true);
        CARRY_ON = b.comment("After a crash or a closed game, go on with the last job without asking").define("carryOn", false);
        CLEAN_AUTO = b.comment("Clear what's on the clean-out list out of the chests between two trips, and don't bring more of it home").define("cleanChests", false);
        BEFORE = b.comment("The home before this one, and its chests").defineListAllowEmpty(List.of("homeBefore"), List::of, o -> o instanceof String);
        MOVING = b.comment("A move to a new base that isn't finished yet").defineListAllowEmpty(List.of("moving"), List::of, o -> o instanceof String);
        CLEAN_LIST = b.comment("What may be thrown out of the chests, as item=how many to keep").defineListAllowEmpty(List.of("cleanItems"), List::of, o -> o instanceof String);
        STOCK = b.comment("Keep the things on the stock list at home, and get more when they run low").define("keepStock", true);
        STOCK_LIST = b.comment("What to keep in stock, as item=amount").defineListAllowEmpty(List.of("stockItems"), List::of, o -> o instanceof String);
        COOKED = b.comment("Farming: meat should end up cooked, with Fire Aspect, flint and steel or the furnace at home").define("farmCooked", false);
        AI = b.comment("Ask your own local AI (Ollama) what you mean when plain words in chat aren't enough. Nothing goes to the internet").define("localAi", true);
        AI_SOLVE = b.comment("When stuck or about to give up, ask your own local AI which step to try next. It can only pick from a list").define("localAiSolves", true);
        LOOK = b.comment("Every how many minutes the local AI compares a small picture of the world with good examples. Needs a model that can see, such as qwen3.5:4b. 0 = no pictures").defineInRange("pictureMinutes", 2, 0, 120);
        AI_URL = b.comment("Where Ollama runs. Only this PC or an address in your own network").define("localAiAddress", "http://127.0.0.1:11434");
        AI_MODEL = b.comment("Which model to use, such as qwen3:8b. Empty: picks one").define("localAiModel", "");
        SWIM = b.comment("Swim properly over longer stretches of water, instead of paddling along on top").define("swim", true);
        STONES = b.comment("On long trips, use the waystones you activated when that saves a lot of walking").define("useWaystones", true);
        FLY = b.comment("Fly to far places when an item such as an Angel Ring allows it").define("useFlight", true);
        MAP_HOME = b.comment("Show home in JourneyMap").define("mapHome", true);
        MAP_WORK = b.comment("Show the work spot in JourneyMap").define("mapWork", true);
        MAP_DANGER = b.comment("Show where it got into trouble in JourneyMap").define("mapDanger", true);
        MAP_SPAWNER = b.comment("Show spawners in JourneyMap").define("mapSpawners", true);
        MAP_LATER = b.comment("Show ores it needs a better pickaxe for in JourneyMap").define("mapLater", false);
        MAP_DIED = b.comment("Show where it died in JourneyMap").define("mapDied", true);
        PROTECT = b.comment("Never dig or place blocks in your base. It uses the doors and walks out before it mines").define("protectBase", true);
        BASE_SIZE = b.comment("How far around home counts as your base, in blocks, on top of the areas you plot yourself. 0 = only those").defineInRange("baseSize", 32, 0, 256);
        DOORS = b.comment("Close doors, gates and trapdoors it opened").define("closeDoors", true);
        KEEP_INV = b.comment("Whether you keep your things when you die. AUTO = find out. If so, having no food never keeps it at home").defineEnum("keepInventory", Hunger.Keep.AUTO);
        CROPS = b.comment("Crops to pick, empty = all of them").defineListAllowEmpty(List.of("crops"), List::of, o -> o instanceof String);
        CROP_RANGE = b.comment("How far around the starting spot to pick crops").defineInRange("cropRange", 24, 4, 64);
        CROP_STAY = b.comment("Wait for the crops to grow back instead of stopping").define("cropsKeepGoing", true);
        HERD = b.comment("Animals to look after").defineListAllowEmpty(List.of("herdAnimals"), List::of, o -> o instanceof String);
        HERD_KEEP = b.comment("How many grown animals of each kind to keep").defineInRange("herdKeep", 6, 2, 64);
        HERD_BREED = b.comment("Feed them so there are more").define("herdBreed", true);
        HERD_TAKE = b.comment("Take the ones above that number for what they drop").define("herdTake", true);
        HERD_SHEAR = b.comment("Shear sheep instead when there are shears").define("herdShear", true);
        HERD_STAY = b.comment("Stay with the animals instead of stopping when there's nothing to do").define("herdKeepGoing", true);
        SUGGEST = b.comment("Suggest things to do after joining a world").define("suggestOnJoin", true);
        SUGGEST_NOT = b.comment("Suggestions the player never wants to see again").defineListAllowEmpty(List.of("suggestNever"), List::of, o -> o instanceof String);
        SPEC = b.build();
    }
    static final KeyMapping KEY = new KeyMapping("Vanta: change mode", InputConstants.UNKNOWN.getValue(), "Vanta");
    static final KeyMapping MENU = new KeyMapping("Vanta: open or close the menu", InputConstants.KEY_RSHIFT, "Vanta");
    static final KeyMapping LOOT = new KeyMapping("Vanta: loot nearby chests", InputConstants.KEY_RCONTROL, "Vanta");
    static final KeyMapping PAUSE = new KeyMapping("Vanta: pause or continue", InputConstants.KEY_RALT, "Vanta");
    static final KeyMapping RETREAT = new KeyMapping("Vanta: come home now", InputConstants.UNKNOWN.getValue(), "Vanta");
    static final KeyMapping WORK = new KeyMapping("Vanta: start or stop working", InputConstants.UNKNOWN.getValue(), "Vanta");
    static final KeyMapping PANIC = new KeyMapping("Vanta: stop everything", InputConstants.KEY_PAUSE, "Vanta");
    /** Stops all of it at once, whatever is going on. */
    static void panic() {
        LocalPlayer p = Minecraft.getInstance().player;
        Reconnect.forget(); held = false;
        Unstick.reset(); Ranged.stop(p);
        Shift.stop("Stopped everything."); Shift.reset(); guardUntil = 0;
        if (Eater.eating) Eater.stop(p);
        Unstick.release(); end(); stopAll(); Trip.clear();
        if (MODE.get() == Mode.ON) Fighter.put(MODE, Mode.AUTO);
        doing = "";
        say("Everything is stopped.");
    }
    /** Paused by the player: stands still, but still defends itself, eats and escapes. */
    static boolean held;
    static void hold() {
        boolean any = held || Shift.on || Shift.busy() || Trip.on() || paused || BaritoneLink.working();
        if (!any) { say("There's nothing to pause."); return; }
        held = !held;
        LocalPlayer p = Minecraft.getInstance().player;
        if (held && p != null && p.containerMenu != p.inventoryMenu) p.closeContainer();
        if (held) { if (Unstick.busy()) Unstick.release(); setPause(true); }
        say(held ? "Paused. Press the same key or button to go on." : "Going on.");
    }
    static boolean running() { return Shift.on || Shift.busy() || Trip.on() || paused || BaritoneLink.working(); }
    private static boolean openMenu;
    static void openMenu(String tab) { MenuScreen.show(tab); openMenu = true; }
    /** Whatever has hurt the player lately, so modded mobs count even if nothing marks them as monsters. */
    private static final Map<UUID, Long> attackers = new HashMap<>();
    private static Boolean oldLostFocus;

    static boolean fighting, paused, warned;
    static int calm, oldSlot, kills;
    private static float oldYaw, oldPitch;
    private static LivingEntity last;

    /** Changes a setting. */
    static <T> void put(ModConfigSpec.ConfigValue<T> c, T v) { if (!v.equals(c.get())) { long at = System.nanoTime(); c.set(v); c.save(); Cost.part("saving a setting", at); } }
    /** Forge watches the file and reloads it on another thread whenever it's written, sometimes halfway through, and then resets what it can't read. Nobody else changes this file, so stop watching it. */
    private static void loaded(net.neoforged.fml.event.config.ModConfigEvent.Loading e) {
        if (e.getConfig().getSpec() == SPEC) unwatch(e.getConfig().getFullPath()); // NeoForge starts watching only after this event, so wait for the first tick
    }
    private static final java.util.Queue<java.nio.file.Path> watched = new java.util.concurrent.ConcurrentLinkedQueue<>();
    static void unwatch(java.nio.file.Path f) { watched.add(f); }
    private static void unwatch() {
        var f = watched.poll(); if (f == null) return;
        try { com.electronwill.nightconfig.core.file.FileWatcher.defaultInstance().removeWatch(f); }
        catch (RuntimeException | LinkageError x) { org.slf4j.LoggerFactory.getLogger("Vanta").warn("Couldn't stop watching the settings file", x); }
    }

    static void init(IEventBus bus, ModContainer mod) {
        bus.addListener(Fighter::loaded);
        mod.registerConfig(ModConfig.Type.CLIENT, SPEC);
        bus.addListener((RegisterKeyMappingsEvent e) -> { e.register(KEY); e.register(MENU); e.register(RETREAT); e.register(WORK); e.register(PANIC); e.register(LOOT); e.register(PAUSE); });
        mod.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class, (c, parent) -> new MenuScreen(parent));
        MapLink.hook();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RecipesUpdatedEvent e) -> Craft.reread());
        NeoForge.EVENT_BUS.addListener(Fighter::hud); NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (RenderGuiEvent.Pre e) -> Eyes.frame());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ScreenEvent.Init.Post e) -> { try { Door.add(e); } catch (RuntimeException | LinkageError x) { Report.crashed(x); } });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.class, e -> { if (e.getLevel().isClientSide) Dig.touch(e); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.class, e -> { if (e.getLevel().isClientSide) Base.click(e); });
        if (net.neoforged.fml.ModList.get().isLoaded("battlebuddy")) NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> say("Battle Buddy is still installed. Delete its jar, because Vanta replaces it and they get in each other's way."));
        // Baritone swallows # commands before Forge's chat event, so read the chat box as Enter is pressed
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ScreenEvent.KeyPressed.Pre e) -> {
            if (e.getScreen() instanceof ChatScreen && (e.getKeyCode() == InputConstants.KEY_RETURN || e.getKeyCode() == InputConstants.KEY_NUMPADENTER))
                for (var c : e.getScreen().children()) if (c instanceof net.minecraft.client.gui.components.EditBox b) BaritoneLink.player(b.getValue().trim());
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ScreenEvent.KeyPressed.Pre e) -> {
            boolean typing = e.getScreen().getFocused() instanceof net.minecraft.client.gui.components.EditBox && e.getKeyCode() < 256;
            if (!typing && Door.host(e.getScreen()) && MENU.matches(e.getKeyCode(), e.getScanCode())) { MenuScreen.show("work"); Minecraft.getInstance().setScreen(new MenuScreen(e.getScreen())); e.setCanceled(true); return; }
            if (!typing && Minecraft.getInstance().player != null && PANIC.matches(e.getKeyCode(), e.getScanCode()) && !(e.getScreen() instanceof net.minecraft.client.gui.screens.options.controls.KeyBindsScreen)) { panic(); e.setCanceled(true); }
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> { guardUntil = 0; if (e.getPlayer() != null) { Shift.disconnected(e.getPlayer()); Reconnect.left(Shift.on); } Night.left(); Where.left(); Colony.left(); Routine.end("left the game"); Build.until = 0; Mega.newWorld(); Lights.stop(); Pal.stop(); Handy.stop(); Sets.stop(); Replant.newWorld(); Cage.newWorld(); Handy.newWorld(); Ledger.newWorld(); Go.newWorld(); Douse.newWorld(); Rut.newWorld(); Team.left(); Base.newWorld(); Stones.newWorld(); Stacks.newWorld(); Hunger.drop(); Craft.quit(); Craft.forget(); Melt.forget(); Infuse.newWorld(); Mend.reset(); Lag.reset(); Dig.newWorld(); Swim.newWorld(); Shore.newWorld(); Shift.reset(); Moves.newWorld(); fighting = paused = warned = held = false; last = null; Eater.eating = false; attackers.clear(); immune.clear(); immuneKinds.clear(); Ranged.reset(); Guard.reset(); hurt.clear(); Trip.clear(); Unstick.newWorld(); Terrain.newWorld(); focus(false); BaritoneLink.reset(); });
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> { try { Build.draw(e); Base.draw(e); Where.draw(e); } catch (RuntimeException | LinkageError x) { Build.showing = false; Report.crashed(x); } });
        Parts.load(); Jei.hook(); Ideas.hook(); Ideas.sort = Shift::startSort;
        NeoForge.EVENT_BUS.addListener(Fighter::commands); NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> { try { Base.put(e); } catch (RuntimeException | LinkageError x) { Report.crashed(x); } }); NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> Where.click(e));
        NeoForge.EVENT_BUS.addListener((InputEvent.Key e) -> key(e.getKey(), e.getScanCode(), -1, e.getAction())); NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Pre e) -> key(-1, -1, e.getButton(), e.getAction()));
        NeoForge.EVENT_BUS.addListener((InputEvent.Key e) -> Care.touched()); NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Pre e) -> Care.touched()); NeoForge.EVENT_BUS.addListener((ScreenEvent.KeyPressed.Pre e) -> Care.touched());
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientChatEvent e) -> { if (Talk.typed(e.getOriginalMessage())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent e) -> { var q = Minecraft.getInstance().player; if (q != null) try { if (Build.quiet(e.getMessage()) || Hunger.heard(e.getMessage()) || Go.heard(e.getMessage())) { e.setCanceled(true); return; } Find.heard(q, e.getMessage()); } catch (RuntimeException | LinkageError x) { Report.crashed(x); } });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> { unwatch(); ticked(true); }); NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> ticked(false)); NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ClientTickEvent.Post e) -> Glow.tick());
    }
    private static void ticked(boolean start) { Minecraft mc = Minecraft.getInstance(); long at = Cost.start();
            if (start) { try { Reconnect.tick(mc); Goal.tick(mc.player); if (mc.player != null) { Memo.tick(mc.player); Memo.auto(); Heal.tick(mc.player); Night.tick(mc.player); Eyes.tick(mc.player); Solve.tick(); Where.tick(mc.player); Routine.tick(mc.player); Quests.tick(mc.player); Build.waiting(mc.player); Colony.tick(mc.player); } tick(); if (mc.player != null) Report.tick(mc.player, doing); } catch (RuntimeException | LinkageError x) { Report.crashed(x); } } else Moves.after(mc.player); Cost.part("a whole tick while " + Shift.state, at); Cost.tick(at, start);
    }

    private static void commands(RegisterClientCommandsEvent e) {
        for (String name : new String[]{"vanta", "fight"}) {
        var root = Commands.literal(name).executes(c -> { status(); return 1; });
        for (Mode m : Mode.values()) root.then(Commands.literal(m.name().toLowerCase(Locale.ROOT)).executes(c -> { set(m); return 1; }));
        root.then(Commands.literal("stophealth").then(Commands.argument("health", IntegerArgumentType.integer(0, 1000)).executes(c -> {
            Fighter.put(STOP_HEALTH, IntegerArgumentType.getInteger(c, "health"));
            say(STOP_HEALTH.get() == 0 ? "Low health stop is off." : "I'll stop Baritone at " + STOP_HEALTH.get() + " health.");
            return 1;
        })));
        root.then(Commands.literal("menu").executes(c -> { openMenu = true; return 1; }));
        root.then(Commands.literal("stop").executes(c -> { halt(); return 1; }));
        root.then(Commands.literal("start").executes(c -> { Shift.start(); return 1; }));
        root.then(Commands.literal("sethome").executes(c -> { Home.here(Minecraft.getInstance().player); return 1; }));
        root.then(Commands.literal("chest").executes(c -> { say(Home.addChest(Minecraft.getInstance().player)); return 1; }));
        root.then(Commands.literal("starter").executes(c -> { say(Starter.start(Minecraft.getInstance().player)); return 1; }));
        root.then(Commands.literal("home").executes(c -> { Shift.comeHome(); return 1; }));
        root.then(Commands.literal("resume").executes(c -> { Shift.resumeLast(); return 1; }));
        root.then(Commands.literal("pause").executes(c -> { hold(); return 1; }));
        root.then(Commands.literal("loot").executes(c -> { Shift.startLoot(); return 1; }));
        root.then(Commands.literal("pots").executes(c -> { Shift.startPots(); return 1; }));
        root.then(Commands.literal("crops").executes(c -> { Shift.startCrops(); return 1; })); root.then(Commands.literal("herd").executes(c -> { Shift.startHerd(); return 1; }));
        root.then(Commands.literal("do").then(Commands.argument("what", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> { Ideas.run(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "what")); return 1; })));
        root.then(Commands.literal("infuse").executes(c -> { Infuse.ask(); Shift.startInfuse(); return 1; }));
        root.then(Commands.literal("quests").executes(c -> { var q = Minecraft.getInstance().player; String no = Quests.start(q); say(no == null ? "Collecting your quest rewards." : no); return 1; }));
        root.then(Commands.literal("sort").executes(c -> { Shift.startSort(); return 1; }));
        root.then(Commands.literal("farm").executes(c -> { Shift.startHunt(); return 1; }));
        root.then(Commands.literal("gear").executes(c -> { Shift.gearUp(); return 1; }));
        root.then(Commands.literal("craft").then(Commands.argument("item", net.minecraft.commands.arguments.ResourceLocationArgument.id()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggestResource(Craft.makeable().stream().map(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i)), b))
            .executes(c -> craft(c, 1)).then(Commands.argument("amount", IntegerArgumentType.integer(1, 100000)).executes(c -> craft(c, IntegerArgumentType.getInteger(c, "amount"))))));
        root.then(Commands.literal("stuff").executes(c -> { var q = Minecraft.getInstance().player; if (q != null) say(Handy.fetch(q)); return 1; }));
        root.then(Commands.literal("clear").then(Commands.literal("yes").executes(c -> { Build.answer(Minecraft.getInstance().player, true); return 1; })).then(Commands.literal("no").executes(c -> { Build.answer(Minecraft.getInstance().player, false); return 1; })));
        root.then(Commands.literal("eta").executes(c -> { say(Eta.line().isEmpty() ? "I'm not working right now." : Eta.line() + ". " + Eta.tip()); return 1; }));
        root.then(Commands.literal("team").executes(c -> { say(Team.mates.isEmpty() ? "Nobody else on this PC runs Vanta on this server right now." : String.join(", ", Team.mates.stream().map(m -> m.name() + ": " + m.doing()).toList())); return 1; }));
        root.then(Commands.literal("panic").executes(c -> { panic(); return 1; }));
        root.then(Commands.literal("log").executes(c -> { openMenu("log"); say("Full log: " + RunLog.file()); return 1; }));
        root.then(Commands.literal("report").executes(c -> { report(); return 1; }));
        root.then(Commands.literal("why").executes(c -> {
            LocalPlayer p = Minecraft.getInstance().player;
            if (Shift.on || Shift.busy()) say("I'm " + Shift.describe() + "." + (RunLog.recent.isEmpty() ? "" : " Last: " + RunLog.recent.peekFirst().text()));
            say(!BaritoneLink.working() && !paused ? "Baritone isn't doing anything right now." : "Best guess if it's stuck: " + Unstick.explain(p, Unstick.cause(p)) + ".");
            if (Brain.on()) Brain.ask(p, "Why does it look like you are stuck or going round in circles, and what would help?", "My AI can't be asked right now: " + Brain.status + ".");
            return 1;
        }));
        root.then(Commands.literal("goto").then(Commands.argument("waypoint", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
            .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Waypoints.all().stream().filter(Waypoints.Point::here).map(Waypoints.Point::name), b))
            .executes(c -> {
                String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "waypoint").trim();
                var all = Waypoints.all();
                var hit = all.stream().filter(w -> w.name().equalsIgnoreCase(n)).findFirst();
                if (hit.isPresent()) Trip.start(hit.get());
                else say(!Waypoints.problem.isEmpty() ? Waypoints.problem : "I can't find a waypoint called " + n + ".");
                return 1;
            })));
        // anything else is plain words
        root.then(Commands.argument("words", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> { var q = Minecraft.getInstance().player; if (q != null) say(Talk.hear(q, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "words"))); return 1; }));
        e.getDispatcher().register(root);
        }
    }

    static void halt() { Houses.stop(); Mega.halt(); Lights.stop(); Pal.stop(); Handy.stop(); Sets.stop(); boolean later = Memo.calm() | Routine.running | Build.until > 0; Routine.end("stopped"); if (Build.until > 0) { Build.until = 0; Memo.done(); } Build.cancelAsk(); if (later && !Shift.on) say("Alright, I won't carry on."); if (Shift.on || Shift.busy()) Shift.stop("Stopped."); else if (guarding()) { unguard(); say("Stopped guarding too."); } else { boolean was = Trip.on() || BaritoneLink.working(); Trip.cancel(true); if (was) guardOn(); } }
    private static int craft(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, int n) {
        var id = c.getArgument("item", net.minecraft.resources.ResourceLocation.class); Item i = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
        if (i == Items.AIR || !Craft.makes(i)) { say("I know no recipe for " + id + "."); return 0; }
        Craft.order(i, n); say("Making " + n + " " + Craft.name(i) + "."); Shift.startCraft(); return 1;
    }
    static void report() {
        var f = Report.write("asked for");
        say("Report saved as " + f.getFileName() + " in the vanta folder. Send that file over to get things fixed.");
        net.minecraft.Util.getPlatform().openFile(Report.folder().toFile());
    }
    private static void set(Mode m) {
        Fighter.put(MODE, m);
        guardUntil = 0; if (m == Mode.OFF) { end(); if (Eater.eating) Eater.stop(Minecraft.getInstance().player); }
        say(switch (m) { case AUTO -> "Auto: I fight only while Baritone is working."; case ON -> "On: I fight anything hostile in reach."; case OFF -> "Off."; });
    }

    private static void status() {
        say("Mode: " + MODE.get().name().toLowerCase(Locale.ROOT) + " | Baritone: " + BaritoneLink.kind() + " | kills: " + kills);
        say("/vanta start, loot, farm, gear, pause, stop, resume, sethome, chest, home, menu, goto <waypoint>, why, log, report, panic, auto | on | off");
    }

    static void say(String s) {
        if (Shift.on || Shift.busy()) RunLog.add(s);
        var p = Minecraft.getInstance().player;
        if (p != null) p.displayClientMessage(Component.literal("[Vanta] " + s), false);
    }

    static void setPause(boolean want) {
        if (want == paused) return;
        if (want) { if (!BaritoneLink.working()) return; paused = true; Loops.cut(Minecraft.getInstance().player, doing); BaritoneLink.command("pause"); }
        else { paused = false; BaritoneLink.command("resume"); }
    }

    /** Stops the pause menu popping up when the window loses focus, but only while something is running. */
    private static void focus(boolean running) {
        var o = Minecraft.getInstance().options;
        if (running && oldLostFocus == null) { oldLostFocus = o.pauseOnLostFocus; o.pauseOnLostFocus = false; }
        else if (!running && oldLostFocus != null) { o.pauseOnLostFocus = oldLostFocus; oldLostFocus = null; }
    }

    static String doing = "";

    // ---------------------------------------------------------------- when nothing is running

    private static long guardUntil, byHand; private static boolean guardSaid, still;
    private static final Set<Integer> down = new HashSet<>();
    /** The player's own keys and buttons. The mod and Baritone press theirs without going through here. */
    static void key(int code, int scan, int button, int action) {
        var o = Minecraft.getInstance().options; int id = button >= 0 ? -1 - button : code != -1 ? code : 10_000 + scan; if (action == 0) { down.remove(id); return; }
        if (Minecraft.getInstance().screen != null) return;
        boolean walk = false, use = false; for (KeyMapping k : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift}) walk |= button >= 0 ? k.matchesMouse(button) : k.matches(code, scan);
        List<KeyMapping> l = new ArrayList<>(List.of(o.keyAttack, o.keyUse, o.keyPickItem, o.keyDrop, o.keySwapOffhand)); l.addAll(List.of(o.keyHotbarSlots)); for (KeyMapping k : l) use |= button >= 0 ? k.matchesMouse(button) : k.matches(code, scan);
        if (walk) { guardUntil = 0; Trip.hands(); } if (walk || use) { down.add(id); byHand = System.currentTimeMillis(); }
    }
    /** Playing by hand right now, or up to three seconds ago */
    private static boolean playing() { return !down.isEmpty() || System.currentTimeMillis() - byHand < 3000 || Minecraft.getInstance().screen != null; }
    /** After the player pressed Stop in Auto: whatever is around then doesn't stop. Half a minute, without taking a step. */
    static void guardOn() { if (MODE.get() == Mode.AUTO) { guardUntil = System.currentTimeMillis() + 30_000; guardSaid = false; } }
    static void unguard() { guardUntil = 0; }
    static boolean guarding() { if (guardUntil != 0 && (MODE.get() != Mode.AUTO || System.currentTimeMillis() > guardUntil)) guardUntil = 0; return guardUntil != 0; }
    /** Eats a bite when nothing is going on, without getting in the player's way. True while it does. */
    private static boolean snack(LocalPlayer p, boolean blocked, boolean may) {
        boolean bad = p.getHealth() < p.getMaxHealth() * 0.5f; Eater.calm = true;
        try {
            if (!may || blocked || p.isCreative() || playing() && !bad || Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen) { if (Eater.eating) Eater.stop(p); return false; }
            if (!Eater.eating && (!Eater.has(p) || !Eater.wants(p))) return false;
            Eater.tick(p); return Eater.eating;
        } finally { Eater.calm = false; }
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) return;
        while (PANIC.consumeClick()) panic();
        if (p.tickCount % 100 == 33 && Shift.on && Shift.state == Shift.State.WORK && !Shift.build) Scoop.watch(p); Lag.tick(p); Dig.tick(p); Places.tick(p); Craft.read(p); Team.tick(p); Find.tick(p); MapLink.tick(); Eta.tick(p); Build.tick(p); Houses.tick(p); Mega.tick(p); Lights.tick(p); Pal.tick(p); Handy.tick(p); Sets.tick(p); Ledger.tick(p); Care.tick(p); Ideas.tick(p); Hunger.tick(p); Shelf.tick(p); Base.tick(p); Base.doors(p);
        while (KEY.consumeClick()) set(Mode.values()[(MODE.get().ordinal() + 1) % 3]);
        while (RETREAT.consumeClick()) Shift.comeHome();
        while (LOOT.consumeClick()) { if (Shift.on && Shift.loot) Shift.stop("Stopped looting."); else Shift.startLoot(); }
        while (PAUSE.consumeClick()) hold();
        while (WORK.consumeClick()) { if (Shift.on) Shift.stop("Stopped."); else Shift.start(); }
        while (MENU.consumeClick()) if (mc.screen == null) openMenu = true;
        if (openMenu && mc.screen == null) { openMenu = false; mc.setScreen(new MenuScreen(null)); }
        sinceHit++; Swim.watch(p); Shore.watch(p);
        if (!hurt.isEmpty()) hurt.values().removeIf(x -> { if (x.isDeadOrDying()) { kills++; return true; } if (x.isRemoved() && x.distanceTo(p) < 8) { kills++; return true; } return x.isRemoved() || x.distanceTo(p) > 40; });
        if (last != null && (last.isDeadOrDying() || last.isRemoved())) last = null;
        if (!p.isAlive() || p.isSpectator()) {
            if (Trip.on()) say("You died, so the trip is over.");
            letKeys(); Eater.stop(p); Hunger.drop(); Unstick.release(); Trip.clear(); fighting = false; if (paused) { paused = false; BaritoneLink.command("resume"); } Starter.stop(); guardUntil = 0;
            if (!p.isSpectator()) Shift.dead(p); else Shift.reset();
            return;
        }
        if (Parts.away.getAsBoolean()) { if (Eater.eating) Eater.stop(p); if (Ranged.busy()) Ranged.stop(p); if (Unstick.busy()) Unstick.release(); letKeys(); doing = "looking around"; return; }
        boolean working = paused || BaritoneLink.working();
        boolean shift = Shift.on || Shift.busy();
        if (p.tickCount % 20 == 7 && (shift || Trip.on() || Starter.busy())) BaritoneLink.wake(); // nobody asked for that pause
        focus(working || Trip.on() || Trip.guard || shift || Starter.busy());
        bright(p);
        Moves.tick(p, !held && (working || Trip.on() || shift));
        Extras.tick(p, !held && !paused && working);
        if (!shift && !held && UNLOAD.get() && working && p.tickCount % 20 == 0) Shift.unloadFor(p);
        if (Trip.safety(p)) return;
        if (working || Trip.on()) Terrain.tick(p);
        noteAttacker(p);
        Shift.watch(p, working);
        shift = Shift.on || Shift.busy();
        if (shift) guardUntil = 0; // back at work
        boolean guard = guarding(), alone = !working && !Trip.on() && !Trip.guard && !shift && !Stones.busy() && !Starter.busy(); still = guard && alone;
        if (MODE.get() == Mode.ON || !alone || MODE.get() == Mode.AUTO && (fighting || guard)) Eater.totem(p); // at work it goes on even when fighting is off
        if (guard && !guardSaid && p.tickCount % 10 == 0 && !p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(12, 5, 12), x -> x.isAlive() && hostile(x)).isEmpty()) { guardSaid = true; say("There's something near, so I'll keep guarding you for half a minute, or until you move."); }
        if ((working || shift || Trip.on()) && Dig.digOut(p)) { doing = "digging out"; if (Eater.eating) Eater.stop(p); setPause(true); return; }

        if (DANGER.get() && working && Trip.chaosIsland(mc.level, p.getX(), p.getZ())) {
            stopAll();
            say("That's close to a Chaos Island, so I stopped Baritone. You can turn this off in the menu.");
            return;
        }
        if (p.getHealth() > STOP_HEALTH.get() + 4) warned = false;
        if (!warned && !Trip.on() && !shift && !(ESCAPE.get() && Home.set()) && STOP_HEALTH.get() > 0 && p.getHealth() <= STOP_HEALTH.get() && working) {
            warned = true;
            stopAll();
            say("Low health! I stopped Baritone.");
        }

        boolean active = MODE.get() == Mode.ON || MODE.get() == Mode.AUTO && (fighting || working || Trip.on() || Stones.busy() || Starter.busy() || Trip.guard || shift || guard);
        // Open screens don't matter for fighting. Eating has to move items, which a chest screen or a held stack would get in the way of
        boolean blocked = p.isSleeping() || !Gear.handsFree(p);
        if (active && !p.isSleeping() && !held && Douse.tick(p)) { doing = "putting out the fire"; if (Eater.eating) Eater.stop(p); if (Unstick.busy()) Unstick.release(); setPause(!(BaritoneLink.job.startsWith("goto") && Douse.walking())); return; }
        if (Trip.protect && active && !p.isSleeping() && !held && !shift && !Trip.on() && Guard.shelter(p)) { doing = "taking cover"; if (Eater.eating) Eater.stop(p); calm = 0; if (!fighting) begin(p); return; }
        boolean shut = Trip.protect && Guard.hiding() && Guard.closed(p);
        if (active && !still && !shut && !p.isSleeping() && bolt(p)) { doing = "backing off"; if (!fighting) begin(p); calm = 0; return; }
        if (active && !blocked && !held && !Ranged.busy() && (shift && Shift.state == Shift.State.WORK && !Shift.loot || working && !shift || Trip.on()) && Guard.snap(p)) { doing = "putting up a wall"; if (Eater.eating) Eater.stop(p); return; }
        if (Parts.fight != null && !p.isSleeping() && !held && Parts.fight.test(p)) { // another player: that comes before any mob
            doing = Parts.doing; if (Ranged.busy()) Ranged.stop(p); if (Eater.eating && !Parts.eating) Eater.stop(p); if (Unstick.busy()) Unstick.release(); calm = 0; if (!fighting) begin(p); return;
        }
        Entity t = active && !p.isSleeping() ? target(p) : null;
        if (t != null) {
            doing = "fighting";
            if (Ranged.busy()) Ranged.stop(p);
            if (Eater.eating) Eater.stop(p);
            if (Unstick.busy()) Unstick.release();
            calm = 0;
            if (!fighting) begin(p);
            strike(mc, p, t); Swim.afloat(p);
            return;
        }
        if (active && !blocked) { Entity ball = Ranged.fireball(p); if (ball != null) { look(p, ball.getBoundingBox().getCenter()); hit(mc, p, ball); p.swing(InteractionHand.MAIN_HAND); } }
        if (active && !still && !shut && !blocked && !Eater.eating && !held && Shift.state == Shift.State.WORK && (p.getHealth() > p.getMaxHealth() * 0.5f || !Eater.wants(p)) && Ranged.tick(p)) { doing = "fighting an archer"; fighting = false; calm = 0; return; }
        if (Ranged.busy()) Ranged.stop(p);
        if (fighting) { if (++calm > 8) end(); return; }

        // Everything below only runs while Baritone, or a trip, is on
        if (!working && !Trip.on() && !Trip.guard && !shift && !Unstick.jogs() && !Stones.busy() && !Starter.busy()) { doing = snack(p, blocked, MODE.get() == Mode.ON || guard) ? "eating" : guard ? "guarding you" : ""; return; }
        if (!blocked && Eater.wants(p)) {
            doing = "eating";
            if (Unstick.busy()) Unstick.release();
            setPause(true);
            Eater.tick(p);
            if (!Eater.eating) setPause(false);
            return;
        }
        if (!blocked && !held && Hunger.cake(p)) { doing = "eating cake"; setPause(true); return; }
        if (!held && shift && Shift.state == Shift.State.WORK && !Shift.loot && !blocked && Loops.may("walling in") && Guard.wall(p)) { doing = "walling in"; setPause(true); return; }
        if (held) {
            if (!working && !Trip.on() && !shift) held = false;
            else { doing = "paused"; if (BaritoneLink.working()) setPause(true); return; }
        }
        if (!held && !blocked && Shift.on && Shift.state == Shift.State.WORK && !Shift.build && Loops.may("tidying up") && Guard.tidy(p)) { doing = "tidying up"; setPause(true); return; }
        if (!held && !blocked && Shift.on && Shift.state == Shift.State.WORK && !fighting && Gear.free(p) < 14 && Gear.merge(p)) { doing = "tidying the bag"; return; }
        if (!held && Shift.on && Shift.yard != 3 && Loops.may("putting worn tools together") && Mend.tick(p)) { doing = "putting worn tools together"; setPause(true); return; }
        if (!blocked && Shift.on && Shift.yard != 3 && Loops.may("putting something on") && Extras.wear(p)) { doing = "putting something on"; setPause(true); return; }
        if (Trip.wantsRest(p)) { doing = "resting"; setPause(true); return; }
        if (!blocked && Swim.tick(p)) { doing = "swimming"; setPause(true); return; }
        if (!blocked && !held && UNSTICK.get() && Loops.may("swimming to the bank") && Shore.tick(p)) { doing = "swimming to the bank"; setPause(true); return; }
        if (paused && !Unstick.busy() && !Mix.busy()) setPause(false);
        if (Starter.busy() && Starter.tick(p)) { doing = Starter.describe(); if (Starter.step == Starter.Step.WOOD) Unstick.tick(p); return; }
        if (Stones.busy() && Stones.tick(p)) { doing = Stones.describe(); return; }
        if (Rut.tick(p)) return;
        if (Shift.tick(p)) { doing = Shift.describe(); if (BaritoneLink.working()) Unstick.tick(p); return; }
        doing = Shift.on ? Shift.describe() : Trip.on() ? "walking" : Handy.fetching() ? "getting your things" : Pal.on() ? Pal.line() : Trip.protect ? shut ? "under cover" : "protecting you" : Trip.guard ? "standing guard" : "watching";
        if (Trip.on() || Trip.protect) Trip.tick(p);
        Unstick.tick(p);
    }

    /** Stops Baritone but remembers nothing else, so the caller can start it again. */
    static void dropJob() {
        if (Unstick.busy()) Unstick.release();
        if (paused) { paused = false; BaritoneLink.command("resume"); }
        fighting = false; calm = 0;
        BaritoneLink.command("cancel");
    }
    private static void bright(LocalPlayer p) {
        var e = p.getEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        boolean ours = e != null && e.isAmbient() && !e.isVisible() && e.getAmplifier() == 77;
        if (BRIGHT.get() && e == null) p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, -1, 77, true, false, false));
        else if (!BRIGHT.get() && ours) p.removeEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
    }
    /** Hurt the player in the last few seconds. */
    static boolean attacked(LivingEntity e) { Long t = attackers.get(e.getUUID()); return t != null && e.isAlive() && e.level().getGameTime() - t < 80 && hostile(e); }

    static void stopAll() {
        Starter.stop();
        if (paused) { paused = false; BaritoneLink.command("resume"); } // cancel only clears a job that isn't paused
        Trip.clear();
        BaritoneLink.command("cancel");
        BaritoneLink.reset();
    }

    private static void noteAttacker(LocalPlayer p) {
        long now = p.level().getGameTime();
        var src = p.getLastDamageSource();
        if (src != null && src.getEntity() instanceof LivingEntity l && !(l instanceof Player)) attackers.put(l.getUUID(), now);
        immune.values().removeIf(x -> System.currentTimeMillis() - x > 600_000);
        attackers.values().removeIf(t -> now - t > 600);
    }

    /** Can't be hurt by hitting them, so they might as well not be there */
    private static final Set<String> GHOSTS = Set.of("evilcraft:vengeance_spirit", "evilcraft:controlled_zombie");
    private static final Map<UUID, Long> immune = new HashMap<>();
    private static final Map<String, Integer> immuneKinds = new HashMap<>();
    private static UUID tried; private static float triedHealth; private static int useless;
    /** After five good hits that did nothing at all, stop bothering with that mob. */
    private static void judge(LivingEntity t) {
        if (t == null) return;
        if (!t.getUUID().equals(tried) || t.getHealth() < triedHealth - 0.01f || t.hurtTime > 0) { tried = t.getUUID(); triedHealth = t.getHealth(); useless = 0; return; }
        triedHealth = t.getHealth();
        if (++useless < 5) return;
        useless = 0; immune.put(t.getUUID(), System.currentTimeMillis()); String id = id(t.getType()); immuneKinds.merge(id, 1, Integer::sum);
        say("I can't hurt " + t.getName().getString() + ", so I'm ignoring it.");
        if (Shift.on && Shift.state == Shift.State.WORK && !Shift.loot && attacked(t)) Shift.moveOn(Minecraft.getInstance().player, "Something here can't be killed");
    }
    private static int sinceHit = 99;
    /** The server counts the swing timer in its own ticks, so on a slow server a hit needs longer to be at full strength. */
    private static boolean ready(LocalPlayer p) { return p.getAttackStrengthScale(0.5f) >= 1f && sinceHit >= p.getCurrentItemAttackStrengthDelay() / Math.max(0.3, Lag.speed) - 0.5; }
    private static void strike(Minecraft mc, LocalPlayer p, Entity t) {
        LivingEntity body = body(t);
        if (body != null && Cook.busy(p, body)) return;
        int slot = bestWeapon(p, body);
        if (p.getInventory().selected != slot) p.getInventory().selected = slot;
        face(p, t);
        back(p, body);
        if (!ready(p)) return;
        // A sprinting hit never sweeps, which protects calm endermen, pets and livestock standing close by
        boolean careful = !p.level().getEntitiesOfClass(LivingEntity.class, t.getBoundingBox().inflate(1.5, 0.5, 1.5), o -> o != body && o != p && !hostile(o)).isEmpty();
        // it also knocks further, which puts a creeper out like a match
        // but only when it lives through this hit and there's no time to finish it: far away creepers blow up and drop nothing
        if (body instanceof Creeper c && (noBolt || !finish)) careful = true;
        if (careful) p.connection.send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        judge(body);
        hit(mc, p, t);
        // everyone else in reach gets hit in the same swing: less damage, but it knocks them back and breaks up a crowd
        if (AURA.get()) { int n = 0; for (Entity o : targets(p)) if (body(o) != body && n++ < 5) hit(mc, p, o); }
        if (careful) p.connection.send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
        p.swing(InteractionHand.MAIN_HAND);
        last = body; sinceHit = 0;
    }
    static void hit(Minecraft mc, LocalPlayer p, Entity t) {
        // the server measures from where the player looks and stands, so turn to each one first
        look(p, t.getBoundingBox().getCenter()); p.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(p.getYRot(), p.getXRot(), p.onGround()));
        mc.gameMode.attack(p, t);
        LivingEntity b = body(t); if (b != null) { hurt.put(b.getUUID(), b); for (LivingEntity o : p.level().getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(1, 0.25, 1), Fighter::hostile)) hurt.put(o.getUUID(), o); }
    }
    /** Everything hit lately, to count what died */
    private static final Map<UUID, LivingEntity> hurt = new HashMap<>();
    static boolean noBolt; // for the developer test
    private static boolean finish = true;
    private static boolean bolting; private static int boltFor;
    /** Runs from a creeper that's well on its way to blowing up, unless one hit ends it. True while running. */
    private static boolean bolt(LocalPlayer p) {
        Creeper c = null; boolean go = false; double need = p.getCurrentItemAttackStrengthDelay() * (1 - p.getAttackStrengthScale(0)) + 3;
        if (bolting) {
            for (Creeper x : p.level().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(7.5), x -> x.isAlive() && x.getSwelling(1) > 0.05f)) if (c == null || x.distanceTo(p) < c.distanceTo(p)) c = x;
            go = c != null && ++boltFor < 60; if (boltFor >= 60) boltFor = -40; // cornered or chased: fight on for a bit
        } else if (boltFor < 0) boltFor++;
        else if (!noBolt) {
            finish = true;
            // a lit creeper takes a second and a half. If the hits it takes don't fit in that, get out of its way
            var lit = p.level().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(4.5), x -> x.isAlive() && (x.getSwellDir() > 0 || x.isIgnited()));
            lit.sort(Comparator.comparingDouble(x -> -x.getSwelling(1)));
            for (Creeper x : lit) {
                double one = Math.max(0.5, damage(p, p.getInventory().getItem(bestWeapon(p, x)), x));
                need += (Math.ceil(x.getHealth() / one) - 1) * p.getCurrentItemAttackStrengthDelay() + (x.distanceTo(p) > 3.2 ? 4 : 0);
                if (need > 28 * (1 - x.getSwelling(1))) { go = true; finish = false; c = x; break; }
                need += p.getCurrentItemAttackStrengthDelay();
            }
        }
        // one shove on the way out, so it lands further off
        if (go && !bolting && c.distanceTo(p) < 3.2 && ready(p)) return false;
        if (go != bolting) {
            boltFor = Math.min(boltFor, 0); bolting = go; closing = false; var o = Minecraft.getInstance().options; o.keyUp.setDown(go); o.keySprint.setDown(go); if (backing) { backing = false; o.keyDown.setDown(false); } }
        if (!go) return false;
        if (Eater.eating) Eater.stop(p);
        setPause(true);
        // away from every creeper around, the closest counting most
        Vec3 away = Vec3.ZERO; for (Creeper x : p.level().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(8), LivingEntity::isAlive)) { Vec3 d = p.position().subtract(x.position()).multiply(1, 0, 1); away = away.add(d.scale(1 / Math.max(0.5, d.lengthSqr()))); }
        away = away.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : away.normalize();
        // the first direction with floor under it, straight away from the creeper if possible
        for (double turn : new double[]{0, 0.7, -0.7, 1.4, -1.4}) {
            Vec3 d = away.yRot((float) turn); var b = net.minecraft.core.BlockPos.containing(p.position().add(d.scale(2)));
            boolean floor = false; for (int i = 0; i < 3; i++) floor |= !p.level().getBlockState(b.below(i + 1)).getCollisionShape(p.level(), b.below(i + 1)).isEmpty();
            if (floor && p.level().getBlockState(b.above()).getCollisionShape(p.level(), b.above()).isEmpty()) { look(p, p.getEyePosition().add(d.scale(5))); break; }
        }
        if (p.horizontalCollision && p.onGround()) p.jumpFromGround();
        return true;
    }
    private static boolean backing, closing;
    static String debug() { return "bolt " + bolting + " close " + closing + " fight " + fighting; }
    /** Steps away from a creeper that's about to go off and won't die in one hit. */
    private static void back(LocalPlayer p, LivingEntity t) {
        boolean go = t instanceof Creeper c && !ready(p) && t.distanceTo(p) < 5 && damage(p, p.getMainHandItem(), t) < t.getHealth() + 0.1;
        // stay on a lit creeper that can still be finished in time
        boolean on = !still && !noBolt && t instanceof Creeper c2 && t.distanceTo(p) > 2.3 && (c2.getSwellDir() > 0 || c2.getHealth() < c2.getMaxHealth()) && t.distanceTo(p) < 5;
        if (!noBolt) go = false;
        if (on != closing) { closing = on; Minecraft.getInstance().options.keyUp.setDown(on); }
        if (on) look(p, t.getBoundingBox().getCenter());
        if (go == backing) return;
        backing = go; Minecraft.getInstance().options.keyDown.setDown(go);
    }
    /** What a full hit does to this mob, armor and enchantments counted, the way the game works it out. */
    static double damage(LocalPlayer p, ItemStack s, LivingEntity t) {
        if (s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= 5) return 1;
        double d = p.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE);
        var str = p.getEffect(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST); if (str != null) d += 3 * (str.getAmplifier() + 1);
        var weak = p.getEffect(net.minecraft.world.effect.MobEffects.WEAKNESS); if (weak != null) d -= 4 * (weak.getAmplifier() + 1);
        d += Port.damage(s, t);
        double tough = t.getAttribute(Attributes.ARMOR_TOUGHNESS) == null ? 0 : t.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        return net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(t, (float) Math.max(0, d), p.damageSources().playerAttack(p), t.getArmorValue(), (float) tough);
    }

    private static void begin(LocalPlayer p) {
        fighting = true;
        oldSlot = p.getInventory().selected;
        oldYaw = p.getYRot();
        oldPitch = p.getXRot();
        setPause(true);
    }

    private static void letKeys() {
        var o = Minecraft.getInstance().options;
        if (bolting) { bolting = false; o.keyUp.setDown(false); o.keySprint.setDown(false); }
        if (backing) { backing = false; o.keyDown.setDown(false); }
        if (closing) { closing = false; o.keyUp.setDown(false); }
    }
    private static void end() {
        letKeys();
        if (!fighting) return;
        fighting = false;
        calm = 0;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) { if (!Hunt.armed()) p.getInventory().selected = oldSlot; p.setYRot(oldYaw); p.setXRot(oldPitch); }
        setPause(false);
    }

    private static void hud(RenderGuiEvent.Post e) { long at = Cost.start(); try { drawHud(e); Cost.frame(at); } catch (RuntimeException | LinkageError x) { put(HUD, false); Report.crashed(x); } }
    private static boolean pausedSeen; private static long pausedAt;
    private static boolean pausedNow() { long now = System.currentTimeMillis(); if (now - pausedAt > 1000) { pausedAt = now; pausedSeen = BaritoneLink.onPause(); } return pausedSeen; }
    private static String shown = ""; private static long shownAt, wroteAt, hidAt;
    /** The panel in the corner. Its logo pops in, and it grows and shrinks with what it has to say. */
    private static void drawHud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!HUD.get() || mc.player == null || mc.getDebugOverlay().showDebugScreen() || mc.options.hideGui) return;
        long now = System.nanoTime();
        String doing = Fighter.doing.isEmpty() ? pausedNow() ? "Baritone is paused, type #resume" : "ready" : Fighter.doing; // always there, also when it has nothing to do
        if (!doing.isEmpty()) {
            if (shown.isEmpty()) { shownAt = now; wroteAt = now + 700_000_000L; }
            hidAt = 0;
            String s = Character.toUpperCase(doing.charAt(0)) + doing.substring(1) + (Trip.on() ? ", " + (int) Trip.distance(mc.player) + " blocks to go" : "");
            if (!s.replaceAll("[0-9]+", "").equals(shown.replaceAll("[0-9]+", "")) && !shown.isEmpty()) wroteAt = now;
            shown = s;
        } else if (shown.isEmpty()) return;
        else if (hidAt == 0) hidAt = now;
        float fade = hidAt == 0 ? 1 : 1 - (now - hidAt) / 4e8f;
        if (fade <= 0) { shown = ""; hidAt = 0; return; }

        var g = e.getGuiGraphics();
        double gs = mc.getWindow().getGuiScale();
        float k = 0.72f, s = (float) (Math.max(1, Math.round(gs * 0.5)) / gs) / k; // whole screen pixels, so the letters stay sharp
        int tint = Mood.color(mc.player); String eta = Eta.line();
        long min = (System.currentTimeMillis() - Shift.startedAt) / 60000;
        String more = Shift.on ? (min >= 60 ? min / 60 + "h " : "") + min % 60 + "m   " + Storage.stored + " stored   " + Dig.mined + " mined" : "";
        var best = Shift.on ? RunLog.best(4) : List.<Map.Entry<Item, Integer>>of();
        float logo = Logo.TW * s, row = Logo.TH * s, icons = 0;
        for (var x : best) icons += 20 + mc.font.width(short_(x.getValue()));
        if (Shift.on && Shift.hunt) more = (min >= 60 ? min / 60 + "h " : "") + min % 60 + "m   " + (kills - Hunt.startKills) + " kills   " + Hunt.collected(mc.player) + (HUNT_GOAL.get() > 0 ? " of " + HUNT_GOAL.get() : " collected");
        else if (Shift.on && Shift.loot) more = (min >= 60 ? min / 60 + "h " : "") + min % 60 + "m   " + Loot.chests + " chests   " + Loot.taken + " items";
        if (Shift.yard > 0) more = (min >= 60 ? min / 60 + "h " : "") + min % 60 + "m   " + (Shift.yard == 3 ? Move.line() : Shift.yard == 1 ? Crops.line() : Herd.line());
        if (Craft.active()) more = Craft.line(mc.player);
        float w = Math.max(eta.isEmpty() ? 0 : mc.font.width(eta) + 12, Math.max(6 + logo + 6 + mc.font.width(shown) + 6, Math.max(more.isEmpty() ? 0 : mc.font.width(more) + 12, icons + 10))), h = row + 6 + (eta.isEmpty() ? 0 : 11) + (more.isEmpty() ? 0 : 11) + (best.isEmpty() ? 0 : 18);
        float since = (now - shownAt) / 1e9f, dt = Mth.clamp((now - drewAt) / 1e9f, 0, 0.1f); drewAt = now;
        if (since < 0.62f) { w = 6 + 19 * s + 6; h = row + 6; wide = w; tall = h; } // only the two tiles so far
        wide += (w - wide) * Math.min(1, dt * 12); tall += (h - tall) * Math.min(1, dt * 12);
        g.pose().pushPose(); g.pose().translate(4, 4, 0); g.pose().scale(k, k, 1);
        int bg = (int) (0xC0 * fade * Math.min(1, since * 5));
        g.fill(0, 0, Math.round(wide), Math.round(tall), bg << 24 | 0x101018); g.fill(0, 0, 2, Math.round(tall), (int) (255 * fade) << 24 | tint);
        g.enableScissor(4, 4, (int) Math.ceil(4 + wide * k), (int) Math.ceil(4 + tall * k));
        Logo.quiet(g, 6, 3, s, since, tint, fade);
        float in = Mth.clamp((now - wroteAt) / 2.2e8f, 0, 1); in = 1 - (1 - in) * (1 - in);
        int a = (int) (255 * in * fade), b = (int) (255 * fade * Mth.clamp((since - 0.9f) * 4, 0, 1));
        g.pose().pushPose(); g.pose().translate(6 + logo + 6 - (1 - in) * 7, 3 + row / 2 - 3.5f, 0);
        if (a > 8) g.drawString(mc.font, shown, 0, 0, a << 24 | 0xF1ECFF, false);
        g.pose().popPose();
        int y = Math.round(row + 7);
        if (b > 8 && !more.isEmpty()) { g.drawString(mc.font, more, 6, y, b << 24 | 0x8E8AA0, false); y += 10; }
        if (b > 8 && !eta.isEmpty()) { g.drawString(mc.font, eta, 6, y, b << 24 | 0xB58CFF, false); y += 10; }
        if (b > 120) { int x = 5; for (var i : best) { g.renderItem(new ItemStack(i.getKey()), x, y); g.drawString(mc.font, short_(i.getValue()), x + 17, y + 5, b << 24 | 0xE8E6F0, false); x += 20 + mc.font.width(short_(i.getValue())); } }
        g.disableScissor();
        g.pose().popPose();
    }
    private static float wide, tall; private static long drewAt;
    static String short_(int n) { return n < 10000 ? "" + n : n / 1000 + "k"; }

    /** Dragons, hydras and other giants are made of parts; this finds who a part belongs to. */
    private static LivingEntity body(Entity e) {
        if (e instanceof LivingEntity l) return l;
        return e instanceof net.neoforged.neoforge.entity.PartEntity<?> part && part.getParent() instanceof LivingEntity l ? l : null;
    }

    /** Hostile mobs the player could hit by hand right now, the most pressing first. Never players, pets or calm neutral mobs. */
    private static List<Entity> targets(LocalPlayer p) {
        double reach = Math.min(p.entityInteractionRange(), 6);
        Map<LivingEntity, Entity> out = new LinkedHashMap<>(); Map<LivingEntity, Double> rank = new HashMap<>();
        Vec3 eye = p.getEyePosition();
        for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(reach + 2))) {
            LivingEntity l = body(e);
            if (l == null || !hostile(l) && !Hunt.prey(l)) continue;
            AABB b = e.getBoundingBox();
            double d = eye.distanceTo(new Vec3(Mth.clamp(eye.x, b.minX, b.maxX), Mth.clamp(eye.y, b.minY, b.maxY), Mth.clamp(eye.z, b.minZ, b.maxZ)));
            if (d > reach || !p.hasLineOfSight(e)) continue;
            double v = d + (Hunt.prey(l) && !hostile(l) ? 3 : 0);
            if (l instanceof Creeper c) v -= c.getSwellDir() > 0 || c.isIgnited() ? 20 : 4;
            if (attacked(l)) v -= 2;
            if (damage(p, p.getInventory().getItem(bestWeapon(p, l)), l) >= l.getHealth()) v -= 3; // one hit and it's gone
            if (l.hurtTime > 5) v += 2; // still flinching, so a hit now does little
            if (!rank.containsKey(l) || v < rank.get(l)) { rank.put(l, v); out.put(l, e); }
        }
        List<LivingEntity> order = new ArrayList<>(out.keySet()); order.sort(Comparator.comparingDouble(rank::get));
        return order.stream().map(out::get).toList();
    }
    private static Entity target(LocalPlayer p) { var l = targets(p); return l.isEmpty() ? null : l.get(0); }

    static boolean hostile(LivingEntity e) {
        if (!e.isAlive() || e.isDeadOrDying() || e instanceof Player || e instanceof net.minecraft.world.entity.decoration.ArmorStand) return false;
        String id = id(e.getType());
        if (id.startsWith("prismdefense:")) return false; // Ultraviolet's defenders are on our side
        if (NEVER.get().contains(id)) return false;
        if (!ALWAYS.get().contains(id) && (GHOSTS.contains(id) || immune.containsKey(e.getUUID()) || immuneKinds.getOrDefault(id, 0) >= 2)) return false;
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (ALWAYS.get().contains(id)) return true;
        if (attackers.containsKey(e.getUUID())) return true;
        if (e instanceof Mob m && m.isNoAi() || e.isInvisible()) return false; // Helper Bots and decorative mobs
        if (e instanceof EnderMan m) return m.isCreepy();
        if (e instanceof NeutralMob) return e instanceof Mob m && m.isAggressive();
        return e instanceof Enemy || e.getType().getCategory() == MobCategory.MONSTER;
    }

    static String id(EntityType<?> t) { return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(t).toString(); }

    /** 0 = automatic, 1 = always, 2 = never */
    static int rule(String id) { return ALWAYS.get().contains(id) ? 1 : NEVER.get().contains(id) ? 2 : 0; }

    static void rule(String id, int r) {
        List<String> a = new ArrayList<>(ALWAYS.get()), n = new ArrayList<>(NEVER.get());
        a.remove(id); n.remove(id);
        if (r == 1) a.add(id); else if (r == 2) n.add(id);
        Fighter.put(ALWAYS, a); Fighter.put(NEVER, n);
    }

    /** The hotbar item that kills this mob soonest. Keeps the current one if nothing beats it. */
    static int bestWeapon(LocalPlayer p, LivingEntity t) {
        int hot = Cook.weapon(p, t); if (hot >= 0) return hot;
        int best = p.getInventory().selected; double top = soon(p, p.getInventory().getItem(best), t) * 0.98;
        for (int i = 0; i < 9; i++) { double s = soon(p, p.getInventory().getItem(i), t); if (s < top) { top = s; best = i; } }
        return best;
    }
    /** Seconds to kill it. Mobs can only be hurt about twice a second. */
    private static double soon(LocalPlayer p, ItemStack s, LivingEntity t) {
        double speed = 4 + Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_SPEED);
        double hits = Math.ceil(t.getHealth() / Math.max(0.1, damage(p, s, t)));
        if (damage(p, s, t) < 2) return hits;
        int loot = Hunt.active() ? Port.level(net.minecraft.world.item.enchantment.Enchantments.LOOTING, s) : 0;
        return -loot * 0.8 + (hits - 1) / Mth.clamp(speed, 0.1, 2) + 0.1 / Math.max(0.1, speed) + (s.isEmpty() ? 0.01 : 0);
    }

    static double score(ItemStack s) {
        if (s.isEmpty() || s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= 5) return 0;
        double dmg = 1 + Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE)
            + Port.damage(s, null);
        double speed = 4 + Port.bonus(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_SPEED);
        return dmg * Mth.clamp(speed, 0.1, 2); // mobs can only be hurt about twice a second
    }

    static void look(LocalPlayer p, Vec3 at) {
        Vec3 d = at.subtract(p.getEyePosition());
        p.setYRot((float) (Mth.atan2(d.z, d.x) * (180 / Math.PI)) - 90f);
        p.setXRot(Mth.clamp((float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * (180 / Math.PI)), -90, 90));
    }
    private static void face(LocalPlayer p, Entity t) {
        // Aim at the legs: looking down avoids eye contact with endermen in the background
        Vec3 d = t.position().add(0, t.getBbHeight() * 0.2, 0).subtract(p.getEyePosition());
        p.setYRot((float) (Mth.atan2(d.z, d.x) * (180 / Math.PI)) - 90f);
        p.setXRot(Mth.clamp((float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * (180 / Math.PI)), -90, 90));
    }
}
