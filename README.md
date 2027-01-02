# Vanta-Client

Minecraft client-side automation and assistance mod.

Vanta plays on while you're away: it mines with Baritone, fights, eats, crafts, unloads at home and gets itself out of trouble. You can talk to it in plain words, such as `vanta get me 20 pistons`.

## What this is

| | |
|---|---|
| Version | 4.1 |
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.100 or newer |
| Java | 21 |
| Made for | All the Mods 10 |
| Needs | [Baritone](https://github.com/cabaletta/baritone) for NeoForge, for everything that walks or mines |

It's client-only, so the server doesn't need it. JourneyMap, JEI, FTB Ultimine, Sophisticated Storage and Backpacks, Artifacts, Iron Furnaces, Waystones and others are used when they're there.

## Status

In development. 4.1 passed its tests in a small test game and hasn't been played in the full modpack yet. Not tested there: looting with Lootr, picking up spawners with the real mod, and the fight coach with a real AI.

New in 4.1:

- **Megabase**: rooms on a grid with roads between them, dug into the rock or on flat land. Storage rooms, workshops and machine halls. When the chests are 85% full it builds the next storage room by itself. `vanta build a megabase`, `vanta add a workshop`, or click a plot on the map under Build.
- **New menu**: eight groups that open up, a start page with the things you do most, and a search for any button or setting.
- **Loadouts**: save what you carry under a name and get the whole set back with one click. `vanta get my mining set`.
- **Base overview**: how full the chests are, what runs low and when it's gone, what piles up, what takes the most room.
- **Light up**: finds every dark spot you can walk to and puts torches there. `vanta light up my base`.
- **Follow me**: your other account comes along, fights, picks things up and takes them home when its bag is full.
- **Get my stuff**: goes back to where you died and picks up your things.
- **Fight coach** (own servers only): picks one of five ways to fight, with the AI on your own PC or by what worked before.
- **Spawners**: "Take along" brings them home with Silk Touch in packs that allow it. It keeps away from trial chambers.
- Plants a sapling where it cut a tree, smelts raw ore in a backpack with a smelting upgrade, and can go and get flowers.
- `vanta again` repeats your last order.

New in 4.0.2.10:

- It looks into every chest at home before it goes out to scoop lava or water, also into barrels from other mods.
- Lava is found at any depth, also from a base high up in the sky. It remembers the lava it comes past while mining.
- **Custom jobs** in the daily routine: type them the way you'd say them in chat.
- **Fighting players** (only on servers you marked as your own) follows how good players do it: full hits, letting go of W, stepping back out of reach, opening shields with an axe, blocking between hits, and the mace from above with a wind charge.
- **Protect me** puts your armor and shield on, builds a shelter of blocks around you against a crowd and clears it away afterwards.
- **Quest rewards** (FTB Quests): `vanta claim my quests`, or as a step of the daily routine. Where there's a choice it takes the most valuable thing.
- **Collect first**: a building only starts once everything it needs is there, and is checked against the plan at the end.
- **Kit in the backpack**: spare materials wait in the Sophisticated Backpack. With a crafting upgrade in it, gear is made right in there, without a table.
- **Building** (4.0.2.11) goes layer by layer. An admin hops straight to where it can stand instead of climbing, and leftover scaffolding gets cleared.
- **`vanta continue`** (4.0.2.11) goes on with the building you look at. Unfinished buildings are remembered.
- `vanta log` opens the log and `vanta report` saves a report.

New in 4.0.2.9:

- **Move base** takes everything, or only the valuables, from your old base to where you're standing. Chests, furnaces and tables come along.
- **98 buildings** to pick from with pictures, and a small one to start with in a new world. They come from the mod [Prefab](https://www.curseforge.com/minecraft/mc-mods/prefab) by WuestMan and Kaojinn (MIT license, see `assets/vanta/houses/LICENSE.txt`).
- **Protect me** stays on your spot while you're away: fights what attacks, eats, and goes home or logs out when it gets dangerous.
- The Make page filters by mod (`@create gear` works too), shows what you can make right now, and lets you say where finished things go.
- A question in chat only gets an answer, and "how do I make ..." shows the real recipe.
- It scoops lava and water, counts food in a backpack with a feeding upgrade, and remembers what it put in your backpack after a crash or a lost connection.
- Parts of a big recipe aren't called impossible any more when they're easy by themselves. Before it gives up on a recipe it asks the AI on your own PC.

New in 4.0.2.8:

- When it's stuck or about to give up, it asks the AI on your own PC (Ollama) which step to try next. The AI can only pick from a list of steps that are possible right then.
- Every few minutes that AI compares a small picture of the world with good examples. A model that can see is needed, such as `qwen3.5:4b`.
- It remembers what helped.
- It bakes bread from hay, makes a new pickaxe instead of digging by hand, finds room for a furnace on a slope, and leaves your base on the right side.

"Impossible parkour", which also prevents fall damage, is **on** by default. Turn it off on servers that don't allow it, and only use Vanta where automation is allowed.

## Keys

| Key | What it does |
|---|---|
| Right Shift | Menu |
| Right Ctrl | Loot nearby chests |
| Right Alt | Pause or continue |
| Pause | Stop everything |

## What it sends

Nothing leaves your PC unless you set it up. A Discord webhook is off until you enter one. The local AI only talks to Ollama on your own PC or home network. It gets how things stand in the game and small pictures of the world, without chat or menus. Both stay in the game's `vanta` folder.

## Building

`./gradlew build` with a JDK 21. On Windows:

```
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain build
```

The jar lands in `build/libs`. See [DEVELOPMENT.md](DEVELOPMENT.md) for how the code is laid out.
