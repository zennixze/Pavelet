<div align="center">

<img src="src/main/resources/assets/pavelet/icon.png" alt="Pavelet" width="128" />

# Pavelet

[![Build](https://github.com/zennixze/Pavelet/actions/workflows/build.yml/badge.svg)](https://github.com/zennixze/Pavelet/actions/workflows/build.yml)
[![License: LGPL-3.0](https://img.shields.io/badge/License-LGPL--3.0-blue.svg)](COPYING.LESSER)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.1--26.4.1-62B47A.svg)](https://www.minecraft.net/)
[![Mod Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4.svg)](https://fabricmc.net/)
[![CurseForge Downloads](https://img.shields.io/curseforge/dt/1918851?logo=curseforge&label=CurseForge&color=F16436)](https://www.curseforge.com/minecraft/mc-mods/pavelet)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support-FF5E5B?logo=ko-fi&logoColor=white)](https://ko-fi.com/zennixze)

**Build natural, curved roads and trails. Plot waypoints with a wooden shovel, preview in 3D, and lay paths in Survival or Blueprint Mode.**

<br />

<img width="800" height="450" alt="Plotting waypoints, previewing 3D block holograms, and building a winding path with Pavelet" src="https://raw.githubusercontent.com/zennixze/Pavelet/assets/pavelet-hero.webp" />

*Plot waypoints, preview textured 3D holograms, and build winding paths.*

</div>

Pavelet is a Minecraft Fabric mod that works as a path generator and road builder for laying natural, curved trails without placing every block by hand. Hold a wooden shovel to plot waypoints, check the live 3D block preview, and blend dirt, gravel, stone, sand, podzol, or snow into the surrounding terrain.

## Features

- **Vanilla-Friendly Tool**: Uses a standard vanilla tool (Wooden Shovel by default) that you toggle ON or OFF whenever you want, without adding custom mod items. Rebind to any item with `/pavelet tool`.
- **Smooth, Natural Pathways**: Place 2 to 100 waypoints to generate gently meandering curved roads with varied widths, feathered edges, and smooth radial block zoning (main path in the center, stone or gravel accents on the shoulders, and biome-matched border blocks at the outer rim).
- **Live 3D Previews & Block Holograms**:
  - See glowing waypoint markers, a centerline, boundary guides (blue when you have enough supplies, orange-red when you are short), and a dashed preview line to your crosshair.
  - Preview the exact blocks in 3D using semi-transparent textures that follow your resource packs, biome colors, and modded blocks. Choose between **Textured** (default), **Tinted**, and **Wireframe** styles with adjustable opacity (20% to 85%).
- **Works Across All Biomes & Terrain**: Follows hills, steep slopes, caves, and bridges across the Overworld, Nether, and The End. Clears grass, flowers, thin snow layers, and tall plants along the path while protecting player structures, solid snow blocks, farmland, chests, and ores.
- **Fair Survival Mode**:
  - Checks your inventory, Shulker Boxes, and Bundles before starting, then builds progressively as you walk nearby. It deducts materials one block at a time, applies vanilla tool durability, and swaps in spare tools automatically.
  - Keeps a 3D build guide visible while you walk so you can watch blocks fill in one by one, pauses cleanly if you run out of materials mid-build, and lets you cancel anytime via `/pavelet cancel`.
  - Flattening convertible soils into Dirt Path uses your shovel (no blocks needed), while paving over stone, sand, or gravel uses Dirt automatically.
- **Creative Mode Undo & Redo**: Builds paths instantly with no range limit or item cost, with up to 10 undo/redo steps (`/pavelet undo path` and `/pavelet redo path`).
- **Blueprint Mode for Vanilla Servers**: Works on unmodded servers as a client-side visual guide with local `/pvl` commands (`toggle`, `preset`, `radius`, `tool`, `undo`, `redo`, `clear`, `status`, `help`, `menu`) that send zero packets to the server. Lock your stencil with `Shift + Right Click` to build by hand with zero-packet hotbar slot hints, optional Auto-Pick (off by default for strict anti-cheat servers), and automatic completion once the path is finished.
- **Multiplayer & Co-Op Previews**: Nearby teammates (or nearby players if you are not on a team) can see your planned routes (lavender) and active builds (amber) within 48 blocks. Vanilla clients on a Pavelet server can still plot and build paths with their tool and commands.
- **In-Game Config & Preset Editor**: Press **K** or run `/pvl menu` anywhere in-game (no Mod Menu required; **Mod Menu** adds Title Screen access) to open the 4-tab settings screen. Adjust visuals, review gameplay rules, check a live Survival material list, or build custom road palettes with live zone percentage tooltips and a searchable visual Block Picker without editing JSON files by hand.

<div align="center">

<img width="800" height="450" alt="Progressive Survival mode path building with Pavelet's live 3D build guide" src="https://raw.githubusercontent.com/zennixze/Pavelet/assets/pavelet-survival.webp" />

*Fair Survival mode: walk along the 3D build guide while Pavelet places blocks progressively and deducts materials one by one.*

</div>

## Download & Installation

Download the latest release from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/pavelet) or [GitHub Releases](https://github.com/zennixze/Pavelet/releases). Each release includes four JAR files covering all supported patches:

| Minecraft Versions | File Suffix | Fabric Loader |
| :--- | :--- | :--- |
| `26.4`, `26.4.1` | `+26.4.x.jar` | `>=0.20.1` |
| `26.3` | `+26.3.jar` | `>=0.19.3` |
| `26.2` | `+26.2.jar` | `>=0.19.3` |
| `26.1`, `26.1.1`, `26.1.2` | `+26.1.x.jar` | `>=0.19.3` |

1. Install **Fabric Loader** and **Fabric API** for your game version.
2. Put the matching `pavelet-*.jar` file into your `mods/` folder.
3. Launch the game or server. Installing Pavelet on both sides enables all features. Client-only installs run in Blueprint Mode on vanilla servers, and server-only installs still work for vanilla clients with tools and commands.

## Quick Start

1. Hold a **Wooden Shovel** (hovering it shows Pavelet's status and shortcuts) and press **Shift + Left Click** (or run `/pavelet`) to enable Pavelet.
2. **Right Click** along the ground to place 2 or more waypoints.
3. Use **Shift + Mouse Wheel** to switch road presets (*Rustic Dirt Path*, *Stone & Cobble Road*, *Gravel Trail*, *Desert Sandstone Path*, *Taiga Forest Trail*, *Snowy Frost Path*, or your own) and **R + Mouse Wheel** to adjust path width (1 to 5). Press **K** or run `/pvl menu` anytime to open settings, or `/pvl help` for a quick guide.
4. Press **Shift + Right Click** on the ground twice within 3 seconds to confirm and start auto-building (2-step confirmation can be turned off under *Visual & Controls*), or once to lock or unlock the Blueprint stencil on vanilla and blueprint-only servers.

## Controls & Shortcuts

When holding your bound tool with Pavelet enabled:

| Action | Description | Default Input |
| :--- | :--- | :--- |
| **Open Menu** | Open Pavelet configuration and preset editor | **K** / `/pvl menu` |
| **Toggle Pavelet** | Turn Pavelet ON / OFF | **Shift + Left Click** / `Toggle Pavelet ON/OFF` keybind |
| **Add Waypoint** | Place the next path point | **Right Click (Ground)** |
| **Build Path** | Confirm and build the planned path | **Shift + Right Click (Ground)** (2x within 3s by default) / `/pavelet confirm` |
| **Lock / Unlock Blueprint** | Lock or unlock the stencil (vanilla / blueprint-only servers) | **Shift + Right Click (Ground)** |
| **Undo Waypoint** | Remove the last waypoint | **Shift + Right Click (Air)** / `Undo Waypoint` keybind / `/pavelet undo` |
| **Redo Waypoint** | Restore the last undone waypoint | `Redo Waypoint` keybind / `/pavelet redo` |
| **Clear Waypoints** | Clear all waypoints and unlock stencil | `Clear Waypoints` keybind / `/pavelet clear` |
| **Cancel Build** | Stop an in-progress build | `/pavelet cancel` / clickable chat `[✖ Cancel Build]` |
| **Cycle Preset** | Switch between path presets | **Shift + Mouse Wheel** / `Next/Previous Preset` keybinds |
| **Adjust Width** | Change path radius (1 to 5) | **R + Mouse Wheel** / `Increase/Decrease Radius` keybinds |

All 10 keybinds can be customized in Minecraft's Controls menu under **Pavelet** (or via **Configure Key Binds...** in the **Visual & Controls** tab).

## Commands (`/pavelet` or `/pvl`)

| Command | Description |
| :--- | :--- |
| `/pavelet` / `/pvl` / `/pavelet toggle` | Toggle Pavelet ON/OFF |
| `/pavelet on` / `off` | Enable or disable Pavelet |
| `/pavelet confirm` | Confirm path construction (or confirm replacing an active build) |
| `/pavelet cancel` | Cancel an active path build |
| `/pavelet preset <id>` | Select a path preset |
| `/pavelet radius <1..5>` | Set path width radius |
| `/pavelet tool` | Show your currently bound tool |
| `/pavelet tool <item\|hand\|reset>` | Bind a custom tool item or reset to default |
| `/pavelet undo [waypoint\|path]` | Undo last waypoint, or revert last built path (Creative only) |
| `/pavelet redo [waypoint\|path]` | Redo last waypoint, or re-apply last undone path (Creative only) |
| `/pavelet clear` | Clear all active waypoints |
| `/pavelet status` / `config` | View your current Pavelet settings and waypoint count |
| `/pavelet menu` | Open the in-game configuration and preset editor |
| `/pavelet help` | Print a quick control guide with a clickable `[⚙ Open Menu]` button |
| `/pavelet config defaultTool <item>` | Set the server's default tool *(Admin / OP 2+, console-capable)* |
| `/pavelet reload` | Reload config and presets and sync connected clients *(Admin / OP 2+, console-capable)* |

On vanilla or non-Pavelet servers, Blueprint Mode handles `/pvl` (`toggle`, `on`, `off`, `preset`, `radius`, `tool`, `undo`, `redo`, `clear`, `status`, `config`, `help`, and `menu`) locally on the client without sending packets to the server.

## Custom Presets

Pavelet includes 6 built-in presets (*Rustic Dirt Path*, *Stone & Cobble Road*, *Gravel Trail*, *Desert Sandstone Path*, *Taiga Forest Trail*, and *Snowy Frost Path*) and seeds missing default files into `config/pavelet/presets/` on startup.

You can create, copy, edit, or reset presets directly in-game by pressing **K** (or running `/pvl menu`, or opening **Mod Menu → Pavelet → Path Presets**), or add JSON files to `config/pavelet/presets/` (or a datapack under `data/<namespace>/pavelet_presets/`). On multiplayer servers that allow custom player presets (enabled by default), server presets stay read-only while you can create, copy, and edit personal presets stored locally on your client. The server validates those personal presets before building:

```json
{
  "format_version": 1,
  "name": "Rustic Dirt Path",
  "translation_key": "preset.pavelet.rustic_dirt_path",
  "seed": 42,
  "default_radius": 3,
  "noise_scale": 0.15,
  "edge_jitter": 0.40,
  "replaceable_tag": "#pavelet:natural_terrains",
  "fill_block": "minecraft:dirt",
  "terraform_steep_sections": true,
  "clear_foliage": true,
  "palette": [
    { "block": "minecraft:dirt_path",   "weight": 70.0, "zone": "core" },
    { "block": "minecraft:coarse_dirt", "weight": 25.0, "zone": "any" },
    { "block": "minecraft:gravel",      "weight": 18.0, "zone": "edge" },
    { "block": "minecraft:cobblestone", "weight": 12.0, "zone": "edge" },
    { "block": "minecraft:rooted_dirt", "weight": 45.0, "zone": "border" }
  ]
}
```

Palette zones control where each block appears across the width of the path: `core` (center), `edge` (shoulders), `border` (outer rim), and `any` (everywhere).

## Server Administration & Compatibility

- **Server Settings (`config/pavelet.json`)**: Customize Survival material and durability rules, proximity build speed and reach, path length limits, `allowSurvivalAutoBuild` (turn OFF to keep synced presets and co-op previews while limiting Survival players to manual Blueprint mode), and `allowCustomPlayerPresets` (controls whether players can use personal client presets for server builds). Remote servers sync their rules automatically and lock server-only settings and server presets in the client GUI.
- **Permissions**: Regular players can use Pavelet and personal presets out of the box, while admin commands require OP level 2+. Optional Fabric Permissions API nodes: `pavelet.use`, `pavelet.waypoint.use`, `pavelet.custom_preset`, and `pavelet.admin`.
- **Safety & Protection**: Respects vanilla spawn protection, blocks Spectator mode everywhere (and Adventure mode on servers), and exposes `PaveletBlockEditCallback` for land-claim mod integrations.
- **Vanilla Clients**: Players without the mod installed can join a Pavelet server safely and build paths using their bound tool and commands.
- **Languages**: Available in English (`en_us`) and Indonesian (`id_id`).

## FAQ

**Does Pavelet work on vanilla servers?**
Yes. On unmodded servers, Pavelet runs in client-side Blueprint Mode with local `/pvl` commands that send zero packets to the server. Lock a stencil with `Shift + Right Click` and place blocks by hand using hotbar slot hints.

**Do I need Mod Menu installed?**
No. Press **K** or run `/pvl menu` anywhere in-game to open the configuration and preset editor. Mod Menu is optional and only adds access from the Title Screen.

**Does it work with shaders and resource packs?**
Yes. The default **Textured** preview renders your active resource pack and biome colors, and **Tinted** uses flat translucent boxes meant for shaderpacks.

**How does Survival mode stay fair?**
Pavelet checks your inventory, Shulker Boxes, and Bundles upfront, then places blocks progressively as you walk nearby. It deducts one item per placed block, consumes normal tool durability, and pauses automatically if you run out of materials.

## Requirements

- **Minecraft**: `26.1` to `26.4.1` (Fabric only; see the version table under **Download & Installation**)
- **Fabric Loader**: `>=0.19.3` (`26.1` to `26.3`) or `>=0.20.1` (`26.4` to `26.4.1`)
- **Fabric API**: Matching release for your game version
- **Java**: `25` or higher
- **Optional**: [Mod Menu](https://modrinth.com/mod/modmenu) (adds Title Screen config access; the in-game menu also works via `K` or `/pvl menu` without it) and Fabric Permissions API

## Building from Source

Pavelet uses [Stonecutter](https://stonecutter.kikugie.dev/) to build all supported Minecraft targets from one codebase:

```bash
git clone https://github.com/zennixze/Pavelet.git
cd Pavelet

# Build all supported versions into build/libs/
./gradlew chiseledBuild

# Run unit tests across all supported versions
./gradlew chiseledTest

# Run Fabric Client GameTest suite for a specific target (e.g. 26.4.1)
./gradlew :26.4.1:runClientGameTest
```

## Community & Support

- **Bug reports & feature requests:** [GitHub Issues](https://github.com/zennixze/Pavelet/issues)
- **Questions & custom preset sharing:** [GitHub Discussions](https://github.com/zennixze/Pavelet/discussions)
- **Donations:** Pavelet is free and open source. If you find it useful, you can support development on [Ko-fi](https://ko-fi.com/zennixze).

## License

This project is licensed under the **GNU Lesser General Public License v3.0 (`LGPL-3.0-only`)**. See [COPYING.LESSER](COPYING.LESSER) and [COPYING](COPYING) for details.
