# Changelog

All notable changes to **Pavelet** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.0.0-beta.1+26.2] - 2026-12-23

Initial public beta release of Pavelet for **Minecraft 26.2** (Fabric Loader `>=0.19.3`, Fabric API, Java 25+).

### Added
- **Vanilla-Friendly Bound Tool Workflow**: Toggle Pavelet ON/OFF via `/pavelet`, `/pvl`, `Shift + Left Click`, or keybind using a standard vanilla tool (`minecraft:wooden_shovel` by default, rebindable per player or server-wide).
- **Smooth Organic Waypoint Splines**: Plot `2–100` waypoints with lateral meandering, width variation, outer edge dithering, and radial placement zoning (`core`, `edge`, `border`, `any`), conforming across hills, steep slopes, bridges, and caves.
- **Semi-Transparent 3D Block Holograms & Gizmos**: Live waypoint beacons, centerline, material/durability sufficiency boundary rails, dashed target tracer, and 1:1 block holograms supporting **Textured** (resource-pack, modded-block & biome-tint aware), shader-safe **Tinted**, and **Wireframe** styles with `20%–85%` opacity.
- **Multi-Biome Terrain Engine & Safety Gate**: Automatically adapts to natural surfaces across Overworld, Nether, and The End while protecting player structures, containers, and ores, clearing overhead flora cleanly.
- **Fair Survival Mode & Progressive Deduction**: Deep Shulker Box and Bundle scanning (depth 3), upfront validation, progressive 1-by-1 material deduction with automatic mid-build pause on shortage, tool durability pooling across 4 tool types with automatic spare tool swapping, persistent 3D active build guide, live Action Bar progress bar, `/pavelet cancel`, and two-step build override confirmation.
- **Creative Mode Undo & Redo**: Instant path building with up to 10 claim-, spawn-, chunk-, and dimension-checked undo/redo history entries (`/pavelet undo path` / `/pavelet redo path`).
- **Safe-by-Default Blueprint Mode**: Works client-side on vanilla/non-Pavelet servers (and on Pavelet servers with `allowSurvivalAutoBuild = false` in Survival) with `Shift + Right Click` Lock/Unlock toggling, zero-packet hotbar slot hints, opt-in Smart Hotbar Auto-Pick (off by default), dug-out air hole targeting, and automatic completion at 100%.
- **Multiplayer Co-Op & Vanilla Client Support**: Nearby teammates (or nearby players if teamless) see planned routes (lavender) and active builds (amber) within 48 blocks with floating nametags and synchronized audio; Vanilla clients can safely plot and build paths using their bound tool and commands.
- **Native 4-Tab In-Game GUI & Block Picker**: Mod Menu configuration screen (`Path Presets`, `Visual & Controls`, `Gameplay & Server Defaults`, `Materials`) with in-memory drafts (`Save & Apply` / `Cancel`), 4 built-in presets, a searchable 36-slot visual Block Picker, and remote-server read-only locks.
- **Server Administration, Permissions & Localization**: `config/pavelet.json`, `/pavelet reload`, optional Fabric Permissions API (`pavelet.use`, `pavelet.waypoint.use`, `pavelet.admin`), `PaveletBlockEditCallback` API for land-claim mods, and English (`en_us`) + Indonesian (`id_id`) translations.

[Unreleased]: https://github.com/zennixze/Pavelet/compare/v1.0.0-beta.1+26.2...HEAD
[1.0.0-beta.1+26.2]: https://github.com/zennixze/Pavelet/releases/tag/v1.0.0-beta.1+26.2
