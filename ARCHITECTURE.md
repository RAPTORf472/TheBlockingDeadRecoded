# Blocking Dead

Paper 1.21.11 plugin (Java 21). Hypixel *The Blocking Dead*-style zombie survival. Package `com.hobby.blockingdead`.

## Ownership

This plugin owns the match clock, loot, zombies, difficulty, friendly-fire presentation, extraction, match sidebar, map picker GUI, and chest seeding.

**Not this plugin**

- Join / leave / countdown / spectators / map restore → BattleArena 4
- Guns → WeaponMechanics

BattleArena arena name is `BlockingDead`. Join command is `/bdgame`. Map YAML lives in `plugins/BattleArena/maps/blockingdead/`. BD setup data (chests, spawns, extracts) is `plugins/TheBlockingDead/arenas.yml`. Map keys must match the BA map `name`. Dynamic BA maps clone to `ba-dynamic-<uuid>` — edit the **template** world, not the live clone.

## Locked match rules

- Timeline: 0:00 spawn + kit + chests (`QUIET`, spawn i-frames) → 0:30 zombies (`SURVIVAL`) → extract announced → last stand → `max-duration`: alive **inside the chosen extract zone** wins.
- Mid-match leave / disconnect counts as death (`player.disconnect-is-death`). Match ends when no online alive players remain.
- Out of scope: stats DB, parties, achievements, cosmetics, zombie variants, leaderboards.

## Where to look

| Area | Classes |
|---|---|
| Match lifecycle | `GameManager`, `MatchSession`, `MatchTicker`, `GameState`, `BlockingDeadArena` |
| Players / PvP | `PlayerManager`, `MatchListener` |
| Loot fill | `LootManager`, `ChestScanner`, `WeaponService`, `loot.yml` |
| Chest setup | `ChestSeeder` (tick-sliced populate/scan), `/bd populatechests`, `/bd scanchests`, `/bd clearchests` |
| Zombies | `ZombieManager`, `SpawnValidator`, `DifficultyManager`, `zombies.yml` |
| Extract | `ExtractionManager`, `/bd setextract` |
| UI | `MapPicker` (`/bdmaps`, lobby compass), `MatchScoreboardManager` |
| Config | `ConfigService`, `PluginConfig`, `MapConfig`, `arenas.yml` |
| BA map files | `BattleArenaMaps` (world + bounds cuboid) |

Admin command is `/bd` (`blockingdead.admin`). Map picker is `/bdmaps` / `/bdplay` (no admin permission). Full usage: [COMMANDS.md](COMMANDS.md).

## Chests

- Match loot only **fills** existing containers. It does not place blocks.
- `/bd populatechests` is setup-time on the template map, clipped to BA `bounds`. Default **adds** chests. Place modes can be combined in one command or in `loot.seed.mode` (`rooms facade outdoor`) with a shared count. Spacing is per mode (`min-distance-by-mode`); mixed jobs only space a chest against the same mode. Indoor: `walls`, `corners`, `rooms`, `scatter`, `grid`. Outdoor: `outdoor` (open sky), `facade` (against an exterior wall). Floor/walls must be a full cube. `replace` removes YAML-marked chests; `replace-all` removes every loot container in bounds. Both need `/bd confirm`.
- `/bd setchest` is a manual marker (`auto: false`). Scan/populate autos are `auto: true`.
- `loot.chest-assignment`: `off` (saved categories), `relabel` (re-roll autos each match), `rescan` (find containers in the live world).
