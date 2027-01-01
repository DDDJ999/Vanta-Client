# Vanta-Client

Minecraft client-side automation and assistance mod.

Vanta plays on while you're away: it mines with Baritone, fights, eats, crafts, unloads at home and gets itself out of trouble. You can talk to it in plain words, such as `vanta get me 20 pistons`.

## What this is

| | |
|---|---|
| Version | 4.0.2.8 |
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.100 or newer |
| Java | 21 |
| Made for | All the Mods 10 |
| Needs | [Baritone](https://github.com/cabaletta/baritone) for NeoForge, for everything that walks or mines |

It's client-only, so the server doesn't need it. JourneyMap, JEI, FTB Ultimine, Sophisticated Storage and Backpacks, Artifacts, Iron Furnaces, Waystones and others are used when they're there.

## Status

In development. 4.0.2.8 passed most of its tests in a small test game and hasn't been played in the full modpack yet.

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
