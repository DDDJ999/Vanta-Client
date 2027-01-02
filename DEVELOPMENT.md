# Working on Vanta

## Where things are (`src/main/java/dev/vanta`)

| Area | Files |
|---|---|
| Start, settings, keys, events | `Vanta`, `Fighter` |
| The job itself: work, go home, return | `Shift`, `Storage`, `Home`, `Trip`, `Go` |
| Getting unstuck, water | `Unstick`, `Inside`, `Shore`, `Swim`, `Moves` |
| Crafting, furnaces, stock | `Craft`, `Melt`, `Ovens`, `Smith`, `Mend`, `Stock`, `Starter` |
| Food and healing | `Care`, `Eater`, `Hunger`, `Cook`, `Heal` |
| Chat commands | `Talk` |
| Local AI (Ollama): asking it, solving problems, pictures | `Brain`, `Solve`, `Eyes` |
| Log, Discord, reports | `RunLog`, `Report`, `Night` |
| Two games on one PC | `Team`, `Colony`, `Pal` |
| Building | `Build`, `Houses`, `Mega`, `Lights` |
| Keeping order | `Shelf`, `Sorter`, `Stock`, `Sets`, `Ledger`, `Clean` |
| Menu | `MenuScreen` |
| PvP, own servers only | `Duel*`, `Parts` |

## Rules

- No mixins, no server part, and no hard dependency on other mods. They're reached by class name.
- It compiles against NeoForge 21.1.100 on purpose, so the jar runs on that version and newer.
- Keep the mod id `vanta` and the existing setting names, so settings survive an update.
- Reports must keep hiding webhooks, server addresses and the computer's user name.
- Anything from an AI or another program is untrusted. Only an approved list of actions may run, as in `Brain.act`.
- Never block the game thread.
- No anti-cheat evasion, duping or server crashing. PvP stays limited to servers marked as the player's own.

## Files other programs can read

Both are in the game's `vanta` folder, with one JSON object on each line. Treat the text in them as untrusted.

- `pictures/index.jsonl`: `time`, `picture` (a file in the same folder), `job`, `kind` (`good`, `trouble` or `look`), `verdict`, `note`, `model`
- `lessons.jsonl`: `time`, `kind`, `job`, `question`, `steps`, `step`, `reason`, `model`, `helped`

A picture in `pictures/reference/` whose name starts with a job, such as `mine1.png`, is the player's own example and comes before all others. Jobs are `mine`, `loot`, `hunt`, `build`, `crops`, `herd` and `craft`.

## Tests

Classes ending in `Test` play through a job in a real game. They're left out of the normal build. `game.sh`, `many.sh`, `jc.sh`, `jct.sh` and `jar.sh` are the runners for one particular Linux machine and need their paths changed elsewhere.

## Branches

Work on a branch of your own and open a pull request into `main`.

## New in 4.1

- `Mega`: the whole grid follows from one function, `at()`. A room's blueprint is a piece cut out of it (`print()`), so neighbours always fit. The plan is in `.vanta/megabase-<server>.txt`, shared by both games. `Build` does the work; a print with `deep` is dug from the side that's open already (`junk()`), and `picks()` packs enough pickaxes.
- `Lights`: a blueprint made only of torches. `Pal`: going along with somebody. `Handy`: lost things. `Sets`: loadouts, fetched as `Pots.shopping`. `Ledger`: snapshots of the chests. `Cage`: spawners. `Replant`. `Coach`: sets `DuelTech.style` and the distances, never anything that keeps the player alive.
- `Pack.smelt()`: slots 0, 1 and 2 of the smelting upgrade are input, fuel and output.
- `MenuScreen`: the side list is `GROUPS`. A new page needs an entry in `TABS`, one in `groups()` and a case in `build()`. The search goes through all pages once (`scan()`), so new buttons are found by themselves.
- Tests: `game.sh mega` (`-Dvanta.top=true`, `-Dvanta.nohop=true`, `-Dvanta.worn=true`, `-Dvanta.seed=N`), `game.sh small`, `making` phase 16, `ui` takes a picture of every page.

## New in 4.0.2.11

- `Build.hops()`: admins build everything by hand in `hand()`, lowest layer first; `hop()`, `place()`, `beside()` and `land()` move them. `clear()` takes away what's in the way, `prop()` puts a helper block next to sideways logs. Everybody else still uses Baritone's builder.
- `game.sh house` builds a big house: `-Dvanta.from=13` sets up the lower layers, `-Dvanta.mess=true` starts from a half-built mess.

## New in 4.0.2.10

- `Craft.enough()` decides when it has seen enough chests. It plans with `noScoop`, because a recipe that's always possible (scooping) would end the search after the first chest.
- `Scoop`: `watch()` remembers pools in `vanta/lava-<server>.txt`, and with permission to teleport the depth doesn't count.
- `Routine`: a step may be `do:<text>=<minutes>`, which goes through `Talk.hear`. The lists such a job changes are put back afterwards.
- `DuelTech`: the fighting itself. Other players glide three ticks behind on screen, so it aims at `lerpTarget` plus one step. Changing weapons empties the charge, so it holds on to one. `PvpTest` phase 20 lets it spar with a partner that fights back and prints damage given and taken (`-Dvanta.phase=20`, `-Dvanta.round=N` starts at a round).
- `Guard.shelter()` and `Trip.stay()`: protecting. It doesn't walk back to its spot while there's still a fight.
- `Quests`: FTB Quests through reflection. `value()` has its own numbers for rare things, `Craft.cost()` only knows how hard something is to dig.
- `Build.home()`: with `BUILD_FIRST` the whole plan is counted and ordered before the first load (`collected`). `checked()` compares every block at the end.
- `Pack.kit()` keeps the kit in the backpack, `Pack.grid()` gives the squares of its crafting upgrade to `Smith`.
- `tools/quests` is a small quest book for the test (`game.sh making`, phase 15).

## New in 4.0.2.9

- `Move.java`: a small state machine that runs as `Shift.yard == 3`. Of a double chest it empties and takes one half at a time. What's still to fetch is kept in the config (`moving`), so it can go on after a restart.
- `Houses.java`: the buildings in `assets/vanta/houses` (`list.txt`, one `.nbt` and one `.png` each). `structure_void` means "leave the ground as it is", and the number `sink` says how many layers belong below the floor.
- `Craft`: a plan has a fixed number of tries. Whatever is left over afterwards gets tries of its own (`once`). `other()` tries every recipe and then asks the local AI, `now()` works out what can be made right now.
- `Scoop.java`: lava and water as if they were recipes (`vanta:scoop/...`).
- `Trip.protect()`: watching over the player.
- `Talk.question()`: a question never starts anything, whatever the AI makes of it.
- `Pack`: what it put into the backpack is saved in `vanta/backpack-<player>-<server>.txt`.
- `Level.getBlockEntity` on a server level answers null from any other thread. Tests have to ask with `server.submit(...)`.

## New in 4.0.2.8

- `Loops.java`: counts how often each helper pauses Baritone. Eight times in 45 seconds on the same few blocks and that helper is left out for 5 minutes (never eating, fighting or putting out fire). `story()` tells the last minutes without places, for `vanta why`, `vanta ask why ...` and `Solve`.
- Heights: the server never sends `MOTION_BLOCKING_NO_LEAVES`, so that always reads as the bottom of the world on a client. Use `Loops.ground()`.
- `Guard.tower()` no longer clears away blocks Baritone puts back or is still climbing on.
- Hay, logs, crops and flowers are looked for from the surface, not from deep caves.
