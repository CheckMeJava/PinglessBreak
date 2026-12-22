# PinglessBreak

Ever started mining an ore, looked away for a moment or hit a lag spike, and wished the cracks stayed right where you left them just like on Hypixel SkyBlock?

PinglessBreak brings persistent block cracks, resumeable mining progress, and optional per player instanced ores to your server in one lightweight plugin with zero required dependencies.

## Features

* **Resumeable Mining Progress (`PROGRESS` mode, default)**
  Saves mining progress on the server so players can turn away and finish breaking the same block before the cracks expire. Uses the `block_break_speed` attribute on 1.20.5 and newer (no Mining Fatigue icon and normal hand swing speed), automatically falls back to temporary Mining Fatigue on older versions, restores vanilla style block chip particles on the mined face, supports copper tools, and removes the artificial break delay between blocks.

* **Visual Only Mode (`VISUAL` mode)**
  Leaves native client mining completely untouched for zero anticheat conflicts while freezing or fading the crack overlay after a player stops or looks away.

* **Optional Per Player Instanced Breaking**
  Turn mined ores into a temporary replacement block such as `BEDROCK` or `COBBLESTONE` only for the player who mined it. Grants drops with optional auto pickup, XP orbs, and tool durability damage, then visually restores the real ore after a configurable respawn timer while everyone else still sees the intact block.

* **Flexible Configuration**
  Adjust crack duration, `HOLD` or `FADE` decay mode, decay delay, packet refresh rate, mining particles, optional hit sounds, per player and global cracked block caps with automatic oldest block eviction, visibility (`PRIVATE`, `PUBLIC`, or `SHARED` co op progress), view distance, world filters, block filters (`ALL`, `WHITELIST`, `BLACKLIST`) with built in tags (`#ORES`, `#LOGS`, `#STONE`, `#DEEPSLATE`), and custom per block break times.

* **Protection Friendly and Clean**
  Respects cancelled events from protection plugins, ignores instant break blocks, uses zero idle CPU when nobody is mining, and clears stale cracks on block break, explosion, piston movement, burn, fade, player quit, and chunk unload.

## Supported Cores and Versions

* **Paper, Purpur, Pufferfish, Leaf** (1.17 through 1.21.x and 26.x) requires no extra dependencies and uses the native multi block API.
* **Folia** (1.19.4 through 1.21.x and 26.x) requires no extra dependencies with native Folia scheduler support.
* **Spigot** (1.16.5 through 1.21.x and 26.x) works best with PacketEvents for multi block cracks and low latency digging packets, with a single block fallback without it.

No client mod is required. Players join with a completely vanilla client. True local client prediction before server round trip time requires a client mod because server plugins cannot execute code inside the vanilla client.

## Commands and Permissions

* `/pingless toggle` toggles personal persistent cracks (permission `pingless.toggle`, default everyone).
* `/pingless stats` inspects backend, mode, and active crack counts (permission `pingless.admin`, default OP).
* `/pingless clear [player or all]` clears active cracks and instanced blocks (permission `pingless.admin`, default OP).
* `/pingless reload` reloads config and messages live (permission `pingless.admin`, default OP).
* `/pingless help` shows command help (available to everyone).

Additional permissions are `pingless.use` (default true) and `pingless.bypass` (default false).

## Optional Datapack Bundle

An optional datapack and lightweight resource pack bundle for Minecraft 1.21.4 through 1.21.8 is also available. Because vanilla datapacks cannot intercept arbitrary world digging packets or send block destruction packets, the datapack uses `item_display` crack overlays and `interaction` entities for configurable tagged ore nodes and map maker triggers. For mining natural ores across a normal survival world, use the plugin.

## Changelog 1.0.0

* Initial release with `PROGRESS` and `VISUAL` modes
* `HOLD` and `FADE` decay with configurable duration and delay
* Per player and global caps with automatic eviction
* `PRIVATE`, `PUBLIC`, and `SHARED` visibility modes
* Optional per player instanced breaking with auto pickup and respawn
* Vanilla style face mining particles and optional hit sound in `PROGRESS` mode
* Copper tool mining speed support and exact cross version crack stage mapping
* World and block filters with `#ORES`, `#LOGS`, `#STONE`, and `#DEEPSLATE` tags
* Optional PacketEvents support and full Folia compatibility
