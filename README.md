# PinglessBreak

Hypixel SkyBlock-style **persistent block cracks**, **resumeable mining progress**, and optional **per-player client-side instanced blocks** — in one lightweight, zero-bloat JAR.

## Highlights

- **Resumeable Mining Progress (`PROGRESS` mode — default):** Players can turn away from an ore, mine something else, and return to finish breaking the block before the cracks expire. Uses the `block_break_speed` attribute on 1.20.5+ (no Mining Fatigue icon, no slowed hand swing) and gracefully falls back to temporary Mining Fatigue V on older versions.
- **Persistent Block Cracks (`VISUAL` mode):** Keep native client-side mining completely untouched (zero anticheat conflicts!). When a player stops mining or looks away from a tracked block, the crack overlay stays visible and either holds or smoothly fades out over a configurable duration (default `3.0s`).
- **Per-Player Client-Side Breaking (`client-side-break`):** Optionally turn mined ores into a temporary replacement block (e.g., `BEDROCK` or `COBBLESTONE`) *only for the player who mined it*, give auto-pickup drops/XP/tool damage, and visually restore the real block after `respawn-seconds` — while everyone else still sees the real ore.
- **Fully Configurable:** Duration, `HOLD` / `FADE` decay modes, decay delay, max cracked blocks per player and globally (LRU eviction), `PRIVATE` / `PUBLIC` / `SHARED` visibility, view distance, worlds filter, block whitelist/blacklist with built-in tags (`#ORES`, `#LOGS`, `#STONE`, `#DEEPSLATE`), and optional per-block custom break times.
- **Broad Server Core Support:**
  - **Paper / Purpur / Pufferfish / Leaf (1.17 – 1.21.x / 26.x):** Zero required dependencies! Uses native multi-block `sendBlockDamage`.
  - **Folia:** `folia-supported: true` with region/entity scheduler routing.
  - **Spigot (1.16.5 – 1.21.x / 26.x):** Full multi-block cracks and packet-level digging tracking when [PacketEvents](https://modrinth.com/plugin/packetevents) is installed (falls back to single-block Bukkit API without it).

## Installation

1. Drop `PinglessBreak-1.0.0.jar` into your server's `plugins/` folder.
2. *(Optional, recommended for Spigot or high-ping servers)* Install **PacketEvents 2.x** for packet-level digging detection and multi-block cracks on Spigot.
3. Restart the server and edit `plugins/PinglessBreak/config.yml` and `messages.yml` as needed.
4. Run `/pingless reload` to apply changes live.

## Commands & Permissions

| Command | Description | Permission | Default |
|---|---|---|---|
| `/pingless toggle` | Toggle personal persistent cracks on/off | `pingless.toggle` | Everyone |
| `/pingless stats` | View active backend, mode, and crack counts | `pingless.admin` | OP |
| `/pingless clear [player\|all]` | Clear active cracks (and instanced blocks) | `pingless.admin` | OP |
| `/pingless reload` | Reload `config.yml` and `messages.yml` | `pingless.admin` | OP |
| `/pingless help` | Display help menu | — | Everyone |

Extra permissions:
- `pingless.use` *(default: true)* — Allows PinglessBreak to operate for the player (controlled by `limits.require-permission`).
- `pingless.bypass` *(default: false)* — Disables PinglessBreak for the player.

## Companion Datapack + Resource Pack (Vanilla 1.21.4+)

Because vanilla Minecraft datapacks cannot intercept arbitrary world-block digging packets or send `BLOCK_DESTRUCTION` packets, the included `datapack/` bundle provides:
- **`PinglessBreak-Datapack`**: Configurable persistent crack nodes (`duration_ticks`, `decay_mode`, `decay_delay`, `max_blocks`, editable `#pingless_cracks:tracked_blocks` tag) using `item_display` + `interaction` entities.
- **`PinglessBreak-ResourcePack`**: Lightweight resource pack mapping `pingless_cracks:crack_0..9` directly to vanilla's `minecraft:block/destroy_stage_0..9` textures (zero custom PNGs needed!).

Place the resource pack in `.minecraft/resourcepacks/` (or your server resource pack), drop the datapack in `world/datapacks/`, and run `/reload`, then `/function pingless_cracks:help`.

## Building from Source

```bash
mvn clean package
```

Requires **JDK 21+** (builds Java 17 bytecode compatible with 1.17 – 26.x servers) and **Maven 3.8+**. Output JAR: `target/PinglessBreak-1.0.0.jar`.

## License

LGPL-3.0-only — GNU Lesser General Public License v3.0 only.
