# Command guide

Permission `blockingdead.admin` (default op) is required for `/bd`. `/bdmaps` has no extra permission.

Stand in the **template map world** for setup commands that use your location. Do not set spawns or extract on a live `ba-dynamic-*` clone.

Map names (`hospital`, `wastewater`, …) must match the BattleArena map `name` and `plugins/BattleArena/maps/blockingdead/<map>.yml`.

---

## Players

### `/bdmaps` · `/bdplay`

Opens the 27-slot map picker. Lime wool = waiting. Yellow wool = countdown (`Starting in Xs`). Red wool = in game, ending, or full. Click lime or yellow to run `/bdgame join <map>`. Refreshes every second while open.

Lobby players also get a compass (not in-match). Right-click opens this menu. Dropping it is blocked.

No admin permission. If DeluxeMenus still owns `/bdmaps`, unregister it.

### `/bdgame` (BattleArena, not this plugin)

Typical usage: `/bdgame join [map]`, `/bdgame leave`, `/bdgame create`. This plugin does not implement those.

---

## `/bd` — admin

Bare `/bd` prints the subcommand list. Console can only use `reload` and `debug`. Everything else is in-game.

Setup commands that omit a map name (`setspawn`, `setzspawn`, `setchest`, `setextract`, `listextract`) write to the BD map for **the world you are standing in**, creating `arenas.yml` entries if needed.

### `/bd setspawn`

Adds a player match spawn at your feet (yaw/pitch included). Add several so teams do not stack. Used when the match world is bound.

### `/bd setzspawn [weight] [zone]`

Adds a zombie spawn at your feet.

| Arg | Default | Meaning |
|---|---|---|
| `weight` | `10` | Relative pick chance vs other spots |
| `zone` | `default` | Label only (for your organization) |

Example: `/bd setzspawn 20 courtyard`

### `/bd setchest <category>`

Look at a chest, trapped chest, or barrel within 6 blocks. Registers that block as a **manual** loot marker (`auto: false`). Categories come from `loot.yml` tables:

`generic`, `supplies`, `ammo`, `light`, `standard`, `special`, `medical`

Aliases still accepted: `residential` → generic, `police` → light, `military` → standard.

Manual markers are kept across populate/scan unless you use `replace` / `replace-all` (populate) or `keep-manual: false`.

---

## Chests — scan, populate, clear

These take an explicit `<map>` and use BattleArena **bounds** + **world** from that map’s YAML. The world must be loaded. A match using that world, or another seed job, will block them.

Jobs are tick-sliced. Progress prints about once a second. Stop with `/bd cancelseed`.

### `/bd scanchests <map> [replace]`

Indexes existing chests/barrels in bounds into `arenas.yml` as `auto: true`. Does **not** place or break blocks.

- Without `replace`: adds newly found containers; existing markers stay.
- With `replace`: drops previous **auto** YAML entries, then re-indexes. Manual `/bd setchest` stays. Does not delete blocks.

Example: `/bd scanchests hospital replace`

### `/bd populatechests <map> [mode...] [count] [replace|replace-all]`

Places chests on the **template** map (except `scan`, which only indexes). Default is **additive**: existing containers stay.

Omitted `mode` / `count` come from `loot.seed` in `config.yml` (defaults `walls` / `40`). Config `mode` can be several values (`walls outdoor` or a YAML list).

You can list **several place modes in one command**. They share one `count`. Each mode uses its own `loot.seed.min-distance-by-mode` (fallback `min-distance`). Mixed jobs only space a chest against others of the **same mode**. `scan` cannot mix with place modes.

**Indoor modes** (require a ceiling within `indoor-ceiling`, default 5)

| Mode | Placement |
|---|---|
| `scan` | Same as `/bd scanchests` (no blocks placed) |
| `walls` | Against an interior wall, not a hallway |
| `corners` | Two perpendicular walls |
| `rooms` | Enclosed rooms (hallways skipped), up to `per-room` each |
| `scatter` | Any indoor floor, min distance |
| `grid` | Indoor lattice using that mode's min-distance as spacing |

**Outdoor modes** (require sky / no nearby ceiling)

| Mode | Placement |
|---|---|
| `outdoor` | Open-sky walkable floor |
| `facade` | Open sky, against an exterior wall that has a roof behind it |

Always clipped to BA bounds. Floor and walls must be a **full cube** (no slabs, stairs, fences, panes). Skips player spawns (3 blocks), extract zones, and spots that would merge into a double chest. Categories roll from `auto-chest-weights` (`weighted` or `spread` in config).

**Wipe flags** (place modes only; not `scan`)

| Flag | Effect |
|---|---|
| *(none)* | Only add chests |
| `replace` | Break YAML-marked chests, then place. Unlisted schematic chests stay. Needs confirm. |
| `replace-all` | Break **every** chest/barrel in bounds, then place. Needs confirm. |

After `replace` / `replace-all`, chat shows a count. Click **[Confirm]** or type `/bd confirm` within **15 seconds**. Nothing is deleted until then.

Examples:

```text
/bd populatechests hospital walls 40
/bd populatechests hospital facade 12
/bd populatechests wastewater outdoor 20
/bd populatechests hospital rooms 32 replace
/bd populatechests hospital rooms facade outdoor 40
```

Typical setup: combine indoor + outdoor in one job, for example `rooms facade outdoor`.

### `/bd confirm`

Runs the pending populate wipe. Only valid for 15s after a `replace` / `replace-all` prompt.

### `/bd cancelseed`

Stops the running populate/scan job. Partial work already done (for example a `replace-all` wipe in progress) is not undone.

### `/bd clearchests <map> [blocks]`

Removes auto markers from `arenas.yml` (manuals kept if `loot.seed.keep-manual` is true).

- Without `blocks`: YAML only. Containers stay in the world.
- With `blocks`: also breaks those marked containers.

This does **not** use the confirm prompt. Prefer `populatechests … replace` if you want a confirm + reseed.

---

## Extraction

At least one zone per map is required or the match will not start.

### `/bd extractpos <1|2>`

Saves a cuboid corner at your block. Both corners must be in the same world.

### `/bd setextract <name> [radius|cuboid]`

- `/bd setextract helipad` — sphere, radius 10, centered on you.
- `/bd setextract helipad 15` — sphere, radius 15.
- `/bd setextract helipad cuboid` — uses the two `extractpos` corners.

Re-running the same name overwrites that zone. The match picks one zone at random when extract is announced.

### `/bd listextract`

Lists extract zones for the map of the world you are in.

---

## Ops

### `/bd reload`

Reloads `config.yml`, `loot.yml`, `zombies.yml`, and `arenas.yml`. Refused while a match is running or a chest seed job is active.

Live `plugins/TheBlockingDead/*.yml` is not overwritten on restart; missing keys use code defaults.

### `/bd debug [on|off]`

Toggles verbose console logs (world bind, spawn skips, cancelled zombies). No arg flips the current value. Also stored in `config.yml` as `debug`. Console may use this.

### `/bd info`

Match debug for the player: state, elapsed time, bound world, zombie count vs target, debug on/off. Only works inside a Blocking Dead match.
