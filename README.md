# Vanta-Client

Minecraft client-side automation and assistance mod.

Vanta plays on while you're away: it mines with Baritone, fights, eats, crafts, unloads at home and gets itself out of trouble. You can talk to it in plain words, such as `vanta get me 20 pistons`.

## What this is

| | |
|---|---|
| Version | 4.0.2.6 |
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.100 or newer |
| Java | 21 |
| Made for | All the Mods 10 |
| Needs | [Baritone](https://github.com/cabaletta/baritone) for NeoForge, for everything that walks or mines |

It's client-only, so the server doesn't need it. JourneyMap, JEI, FTB Ultimine, Sophisticated Storage and Backpacks, Artifacts, Iron Furnaces, Waystones and others are used when they're there.

## Status

In development. 4.0.2.6 passed most of its tests in a small test game and hasn't been played in the full modpack yet.

"Impossible parkour", which also prevents fall damage, is **on** by default. Turn it off on servers that don't allow it, and only use Vanta where automation is allowed.

## Keys

| Key | What it does |
|---|---|
| Right Shift | Menu |
| Right Ctrl | Loot nearby chests |
| Right Alt | Pause or continue |
| Pause | Stop everything |

## What it sends

Nothing leaves your PC unless you set it up. A Discord webhook is off until you enter one. The local AI only talks to Ollama on your own PC or home network.

## Building

`./gradlew build` with a JDK 21. On Windows:

```
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain build
```

The jar lands in `build/libs`. See [DEVELOPMENT.md](DEVELOPMENT.md) for how the code is laid out.
