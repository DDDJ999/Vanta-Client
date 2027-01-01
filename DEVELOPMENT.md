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
| Two games on one PC | `Team`, `Colony` |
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

## New in 4.0.2.8

- `Loops.java`: counts how often each helper pauses Baritone. Eight times in 45 seconds on the same few blocks and that helper is left out for 5 minutes (never eating, fighting or putting out fire). `story()` tells the last minutes without places, for `vanta why`, `vanta ask why ...` and `Solve`.
- Heights: the server never sends `MOTION_BLOCKING_NO_LEAVES`, so that always reads as the bottom of the world on a client. Use `Loops.ground()`.
- `Guard.tower()` no longer clears away blocks Baritone puts back or is still climbing on.
- Hay, logs, crops and flowers are looked for from the surface, not from deep caves.
