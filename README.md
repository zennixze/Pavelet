<div align="center">

<img src="src/main/resources/assets/pavelet/icon.png" alt="Pavelet" width="128" />

# Pavelet

[![Build](https://github.com/zennixze/Pavelet/actions/workflows/build.yml/badge.svg)](https://github.com/zennixze/Pavelet/actions/workflows/build.yml)
[![License: LGPL-3.0](https://img.shields.io/badge/License-LGPL--3.0-blue.svg)](COPYING.LESSER)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.2-62B47A.svg)](https://www.minecraft.net/)
[![Mod Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4.svg)](https://fabricmc.net/)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support-FF5E5B?logo=ko-fi&logoColor=white)](https://ko-fi.com/zennixze)

**Build natural, winding paths and roads with vanilla tools, smooth waypoint curves, and live 3D previews.**

<br />

<img width="800" height="450" alt="Plotting waypoints, previewing 3D block holograms, and building a winding path with Pavelet" src="https://github.com/user-attachments/assets/71762481-90aa-43a6-a7e0-697fd43f4b98" />

*Plot waypoints, preview textured 3D holograms, and build organic winding paths in seconds.*

</div>

Pavelet makes building roads and trails effortless. Hold a wooden shovel to plot smooth, curved pathways with live 3D block previews. It naturally blends dirt, gravel, cobblestone, and surrounding terrain—giving your worlds organic, hand-crafted paths without placing every block by hand.

---

## ✨ Features

- **Vanilla-Friendly Tool**: Uses a standard vanilla tool (Wooden Shovel by default) that you toggle ON or OFF whenever you want—no custom mod items required. Rebind to any item with `/pavelet tool`.
- **Smooth, Organic Pathways**: Place `2–100` waypoints to generate gently meandering curved roads with natural width variation, blended edges, and radial block zoning (main path in the center, stone/gravel accents along the shoulders, soft transitions at the border).
- **Live 3D Previews & Block Holograms**:
  - See glowing waypoint markers, a centerline, boundary guides (blue when you have enough supplies, orange-red when you're short), and a dashed preview line to your crosshair.
  - Preview the exact blocks in 3D using semi-transparent textures that honor your resource packs, biome colors, and modded blocks. Choose between **Textured** (default), **Tinted**, and **Wireframe** styles with adjustable opacity (`20%–85%`).
- **Works Across All Biomes & Terrain**: Conforms naturally to hills, steep slopes, caves, and bridges across the Overworld, Nether, and The End, clearing grass, flowers, snow, and tall plants along the way while automatically protecting player structures, farmland, chests, and ores.
- **Fair Survival Mode**:
  - Checks your inventory, Shulker Boxes, and Bundles before starting, then builds progressively as you walk nearby—deducting materials one block at a time and applying vanilla tool durability (with automatic spare tool swapping).
  - Keeps a 3D build guide visible while you walk so you can watch blocks fill in one by one, pauses cleanly if you run out of materials mid-build, and lets you cancel anytime via `/pavelet cancel`.
  - Flattening convertible soils into Dirt Path uses your shovel (no blocks needed), while paving over stone, sand, or gravel uses Dirt automatically.
- **Creative Mode Undo & Redo**: Builds paths instantly with no range limit or item cost, plus up to 10 undo/redo steps (`/pavelet undo path` and `/pavelet redo path`).
- **Blueprint Mode for Vanilla Servers**: Works seamlessly on unmodded servers as a pure client-side visual guide. Lock your stencil with `Shift + Right Click` to build by hand with zero-packet hotbar slot hints, optional Auto-Pick (off by default for strict anti-cheat servers), and automatic completion once the path is finished.
- **Multiplayer & Co-Op Previews**: Nearby teammates (or nearby players if you aren't on a team) can see your planned routes (lavender) and active builds (amber) within 48 blocks. Vanilla clients on a Pavelet server can still plot and build paths with their tool and commands.
- **In-Game Config & Preset Editor**: Open the 4-tab settings screen through **Mod Menu** (even from the Title Screen) to adjust visuals, review gameplay rules, check a live Survival material list, or build custom road palettes using a searchable visual Block Picker—no manual JSON editing needed.

<div align="center">

<img width="800" height="450" alt="Progressive Survival mode path building with Pavelet's live 3D build guide" src="https://github.com/user-attachments/assets/15c0e381-736b-4b48-a918-2727b48beede" />

*Fair Survival mode: walk along the 3D build guide while Pavelet places blocks progressively and deducts materials one by one.*

</div>

---

## 🚀 Quick Start

1. Hold a **Wooden Shovel** and press **Shift + Left Click** (or run `/pavelet`) to enable Pavelet.
2. **Right Click** along the ground to place 2 or more waypoints.
3. Use **Shift + Mouse Wheel** to switch road presets (*Rustic Dirt Path*, *Stone & Cobble Road*, *Gravel Trail*, *Desert Sandstone Path*, or your own) and **R + Mouse Wheel** to adjust path width (`1–5`).
4. Press **Shift + Right Click** on the ground to start building—or to lock/unlock the Blueprint stencil on vanilla and blueprint-only servers.

---

## 🎮 Controls & Shortcuts

When holding your bound tool with Pavelet enabled:

| Action | Description | Default Input |
| :--- | :--- | :--- |
| **Toggle Pavelet** | Turn Pavelet ON / OFF | **Shift + Left Click** / `Toggle Pavelet ON/OFF` keybind |
| **Add Waypoint** | Place the next path point | **Right Click (Ground)** |
| **Build Path** | Confirm and build the planned path | **Shift + Right Click (Ground)** / `/pavelet confirm` |
| **Lock / Unlock Blueprint** | Lock or unlock the stencil (vanilla / blueprint-only servers) | **Shift + Right Click (Ground)** |
| **Undo Waypoint** | Remove the last waypoint | **Shift + Right Click (Air)** / `Undo Waypoint` keybind / `/pavelet undo` |
| **Redo Waypoint** | Restore the last undone waypoint | `Redo Waypoint` keybind / `/pavelet redo` |
| **Clear Waypoints** | Clear all waypoints and unlock stencil | `Clear Waypoints` keybind / `/pavelet clear` |
| **Cancel Build** | Stop an in-progress build | `/pavelet cancel` / clickable chat `[✖ Cancel Build]` |
| **Cycle Preset** | Switch between path presets | **Shift + Mouse Wheel** / `Next/Previous Preset` keybinds |
| **Adjust Width** | Change path radius (`1–5`) | **R + Mouse Wheel** / `Increase/Decrease Radius` keybinds |

All 9 keybinds can be customized in Minecraft's Controls menu under **Pavelet** (or via **Configure Key Binds...** in the **Visual & Controls** tab).

---

## 💻 Commands (`/pavelet` or `/pvl`)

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
| `/pavelet config defaultTool <item>` | Set the server's default tool *(Admin / OP 2+, console-capable)* |
| `/pavelet reload` | Reload config and presets and sync connected clients *(Admin / OP 2+, console-capable)* |

---

## 🎨 Custom Presets

Pavelet includes 4 built-in presets (*Rustic Dirt Path*, *Stone & Cobble Road*, *Gravel Trail*, and *Desert Sandstone Path*) and automatically creates `config/pavelet/presets/` on first launch.

You can create, copy, edit, or reset presets directly in-game via **Mod Menu → Pavelet → Path Presets**, or add JSON files to `config/pavelet/presets/` (or a datapack under `data/<namespace>/pavelet_presets/`). On multiplayer servers that allow custom player presets (enabled by default), server presets remain read-only while you can create, copy, and edit your own personal presets stored locally on your client—validated safely by the server before building:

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
    { "block": "minecraft:coarse_dirt", "weight": 30.0, "zone": "any" },
    { "block": "minecraft:cobblestone", "weight": 25.0, "zone": "edge" },
    { "block": "minecraft:stone",       "weight": 15.0, "zone": "edge" },
    { "block": "minecraft:gravel",      "weight": 20.0, "zone": "edge" },
    { "block": "minecraft:rooted_dirt", "weight": 15.0, "zone": "border" }
  ]
}
```

Palette zones control where each block appears across the width of the path: `core` (center), `edge` (sides), `border` (outer rim), and `any` (everywhere).

---

## ⚙️ Server Administration & Compatibility

- **Server Settings (`config/pavelet.json`)**: Customize Survival material/durability rules, proximity build speed and reach, path length limits, `allowSurvivalAutoBuild` (turn OFF to keep synced presets and co-op previews while limiting Survival players to manual Blueprint mode), and `allowCustomPlayerPresets` (controls whether players can use personal client presets for server builds). Remote servers automatically sync their rules and lock server-only settings and server presets in the client GUI.
- **Permissions**: Regular players can use Pavelet and personal presets out of the box, while admin commands require OP level 2+. Optional Fabric Permissions API nodes: `pavelet.use`, `pavelet.waypoint.use`, `pavelet.custom_preset`, and `pavelet.admin`.
- **Safety & Protection**: Respects vanilla spawn protection, blocks Spectator mode everywhere (and Adventure mode on servers), and exposes `PaveletBlockEditCallback` for land-claim mod integrations.
- **Vanilla Clients**: Players without the mod installed can still join a Pavelet server safely and build paths using their bound tool and commands.
- **Languages**: Available in English (`en_us`) and Indonesian (`id_id`).

---

## 🛠 Requirements

- **Minecraft**: `26.2`
- **Fabric Loader**: `>=0.19.3`
- **Fabric API**: For Minecraft 26.2
- **Java**: `25` or higher
- **Optional**: [Mod Menu](https://modrinth.com/mod/modmenu) (for in-game GUI access) and Fabric Permissions API

---

## 🔨 Building from Source

```bash
git clone https://github.com/zennixze/Pavelet.git
cd Pavelet

# Build the mod JAR (output: build/libs/pavelet-1.0.0-beta.2+26.2.jar)
./gradlew build

# Run unit tests
./gradlew test

# Run Fabric Client GameTest suite
./gradlew runClientGameTest
```

---

## ❤️ Support

Pavelet is free and open-source. If it helps bring your worlds to life, you can optionally support development on [Ko-fi](https://ko-fi.com/zennixze).

---

## 📜 License

This project is licensed under the **GNU Lesser General Public License v3.0 (`LGPL-3.0-only`)** — see [COPYING.LESSER](COPYING.LESSER) and [COPYING](COPYING) for details.
