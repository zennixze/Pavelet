# Changelog

All notable changes to **Pavelet** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.0.1] - 2027-01-02

Multi-version Fabric release supporting **Minecraft 26.1 (`26.1` to `26.1.2`), 26.2, 26.3, and 26.4 (`26.4` to `26.4.1`)** from a single Stonecutter codebase (Java 25+, Fabric Loader `>=0.19.3` on `26.1` to `26.3` and `>=0.20.1` on `26.4`), along with highest-durability tool selection and pause/auto-resume when tools run out or are dropped.

### Added
- **Multi-Version Support (Minecraft 26.1 to 26.4.1)**: Migrated the build pipeline to Stonecutter and added full compatibility across Minecraft `26.1` (`26.1`, `26.1.1`, `26.1.2`), `26.2`, `26.3`, and `26.4` (`26.4`, `26.4.1`), including client rendering, GUI screens, keybindings, commands, inventory helpers, and automated test suites.
- **Unified Multi-Version Release Pipeline**: Updated release workflows to test, build, and publish all four version JARs (`+26.1.x`, `+26.2`, `+26.3`, `+26.4.x`) from a single release tag, with optional automated store publishing wired for CurseForge and Modrinth.

### Changed
- **Mod Description**: Updated the mod metadata description in `fabric.mod.json` to match the Modrinth, CurseForge, and README tagline.
- **Highest-Durability In-Place Tool Selection**: Survival tool wear now selects the matching tool with the largest remaining durability in your inventory (including Copper tools and Unbreakable tools) and wears it directly in place without displacing the item in your main hand (such as your bound Wooden Shovel), while keeping the same tool active until it breaks or leaves inventory.
- **Pause & Auto-Resume for Missing Tools**: Dropping or breaking your last required tool mid-build now pauses construction with an Action Bar reminder (`Paused: Missing <Tool>`) and keeps the 3D build guide active, resuming automatically once you pick up or restock a matching tool.

### Fixed
- **Flexible Tool Durability Pooling (`requireCorrectToolType = false`)**: Fixed durability checks when `Require Correct Tool Type` is turned off so any digging or mining tool in your inventory (such as a Netherite Shovel or Diamond Pickaxe) counts toward the durability pool instead of restricting validation to the exact bound tool item (`wooden_shovel`).

## [1.0.0+26.2] - 2026-12-30

First stable release of Pavelet for **Minecraft 26.2** (Fabric Loader `>=0.19.3`, Fabric API, Java 25+), completing English and Indonesian message localization alongside Java 25 Mixin updates and codebase cleanup.

### Changed
- **Full Server & Client Localization**: Moved remaining server commands, chat feedback, Action Bar HUD prompts, bound-tool tooltips, and Blueprint status messages into `en_us` and `id_id` using `translatableWithFallback` and `ChatFormatting` styling. Vanilla clients still receive readable English fallbacks while Pavelet clients see translated text.
- **Java 25 Mixin Compatibility & Codebase Cleanup**: Updated the client Mixin compatibility level to `JAVA_25`, replaced inline fully qualified class names with imports across source and test suites, moved `PathBuildTask` construction to a builder, consolidated duplicated generator and undo/redo paths, and standardized UI punctuation.

## [1.0.0-beta.4+26.2] - 2026-12-25

Direct in-game menu access without Mod Menu, zero-packet Blueprint client commands, accidental-build protection, onboarding hints, and full English/Indonesian GUI localization.

### Added
- **In-Game Menu Shortcut (`/pvl menu` & `K` Keybind)**: Added the `Open Pavelet Menu` keybind (default `K`, works in all gamemodes) and `/pvl menu` (`/pavelet menu`) command so players can open the configuration and preset screen directly without installing Mod Menu.
- **Blueprint Mode Client Commands & `/pvl help`**: Added zero-packet client-side commands (`/pvl`, `toggle`, `on`, `off`, `clear`, `undo`, `redo`, `preset`, `radius`, `tool`, `status`, `config`, `help`, `menu`) when connected to vanilla or non-Pavelet servers, plus `/pvl help` with a clickable `[⚙ Open Menu]` button on both Pavelet and vanilla servers.
- **2-Step Auto-Build Confirmation (`confirmBeforeBuild`)**: Added a client-side `Confirm Before Build` toggle in the Visual & Controls tab (default `ON`). Pressing `Shift + Right Click` to auto-build now requires a second press within 3 seconds on the same route, reducing accidental builds when aiming for air undo. Blueprint stencil locking stays single-click, `/pvl confirm` remains immediate, and active-build overrides bypass the client step to use the server's 5-second override prompt.
- **Bound Tool Tooltip & Action Bar Hints**: Added a compact status and control line to the bound tool's item tooltip (`ON`/`OFF`, `Shift + LMB`, and the menu keybind or `/pvl menu`), along with short Action Bar plotting and ready-to-build hints.
- **Live Weight Share Tooltips**: Palette weight sliders now show each block's approximate share percentage in its target placement zone (`CORE`, `EDGE`, `BORDER`, or overall for `ANY`) and update live across all rows when weights or zones change.

### Changed
- **Full GUI Localization (English & Indonesian)**: Localized the remaining configuration screen labels, tooltips, status badges, confirmation dialogs, Material Checklist columns, and Block Picker modal across both `en_us` and `id_id`.
- **Vanilla Server Gameplay Tab Handling**: Separated vanilla remote servers (Blueprint Mode) from Pavelet servers in the Gameplay & Server tab, showing an accurate Blueprint banner while keeping auto-build-only server rules inactive and local Blueprint geometry limits (`Max Segment Length`, `Max Total Path Length`, and `Protect Core Zone`) editable.

## [1.0.0-beta.3+26.2] - 2026-12-25

Smoother biome blending across all built-in presets, two new biome presets (Taiga and Snowy), snow block protection, and Ko-fi support links.

### Added
- **Taiga & Snowy Built-In Presets**: Added `Taiga Forest Trail` (`pavelet:taiga_forest_trail`) and `Snowy Frost Path` (`pavelet:snowy_frost_path`) as built-in presets with English (`en_us`) and Indonesian (`id_id`) translations. Missing built-in preset files are now seeded into `config/pavelet/presets/` on startup without overwriting existing files.
- **Support Links (Ko-fi)**: Added Ko-fi support links in `.github/FUNDING.yml`, `README.md`, Mod Menu (`modmenu.kofi`), and a `♥ Ko-fi` button with a native URL confirmation dialog in the Pavelet configuration screen.

### Changed
- **Unbiased Palette Sampling & Smooth Radial Blending**: Added CDF-equalized noise sampling for palette selection and outer-edge dithering so blocks at the end of a palette (especially `BORDER` blocks) appear at their configured weights while keeping organic Simplex clustering. Added smooth radial falloff across `CORE`, `EDGE`, and `BORDER` zones so path edges fade gradually into surrounding terrain.
- **Rebalanced Built-In Presets**: Updated all four original built-in presets (`Rustic Dirt Path`, `Stone & Cobble Road`, `Gravel Trail`, and `Desert Sandstone Path`) for smoother color transitions against surrounding biomes, including earthy outer borders on dirt and stone roads and dusty `packed_mud` + `sand` borders on desert paths. Existing installations keep edited config files intact and can click **Reset** in the preset editor to apply the new defaults.

### Fixed
- **Solid Snow Block Protection**: Narrowed foliage clearing and downward terrain descent to thin snow layers (`minecraft:snow`) instead of the full `#minecraft:snow` tag, preventing solid snow blocks (`minecraft:snow_block`) above or beside paths from being cleared as foliage or treated as open ceilings.
- **Tinted Ghost Mode Colors**: Added dedicated tint colors for all built-in preset blocks (including `snow_block`, `calcite`, `diorite`, `podzol`, `packed_mud`, `smooth_sandstone`, `cut_sandstone`, and `mossy_cobblestone`) so shader-safe Tinted previews no longer fall back to cyan.
- **Noise Guard & Pickaxe Fallback**: Added safe handling for non-finite (`NaN`/`Infinity`) noise inputs and added `packed_mud` to the offline pickaxe tool resolver fallback.

## [1.0.0-beta.2+26.2] - 2026-12-24

Multiplayer personal presets, stricter terrain tag safety, and a clearer in-game preset ground selector.

> **Compatibility Note:** Both clients and servers should update to `1.0.0-beta.2+26.2` together due to updated server config sync and custom preset network payloads.

### Added
- **Multiplayer Personal Player Presets**: Players on Pavelet servers can now create, copy, edit, and delete their own local personal presets (`config/pavelet/presets/`) while server presets remain read-only. Server-side validation strictly checks allowed blocks, whitelisted terrain tags, bounds, and enforces strict terrain-only scanning so personal presets cannot overwrite non-terrain player structures.
- **Server Control & Permissions for Personal Presets**: Added `allowCustomPlayerPresets` (`config/pavelet.json`, default `true`, synced read-only in the Gameplay tab) and optional Fabric Permissions API node `pavelet.custom_preset` (default open to all players). Visual Blueprint Mode (`allowSurvivalAutoBuild = false` in Survival) always preserves personal preset editing for local hologram guidance.

### Changed
- **Safer Natural Terrain Block Tags**: Removed crafted/building blocks (`stone_bricks`, `mossy_stone_bricks`, `cracked_stone_bricks`, `smooth_stone`, `cobblestone`, `mossy_cobblestone`, `cobbled_deepslate`, `smooth_sandstone`, `cut_sandstone`, `smooth_red_sandstone`, `cut_red_sandstone`, `glowstone`) and active `farmland` from terrain replacement tags (`#c:stones`, `#c:soils`, `#pavelet:natural_terrains`) and protected `farmland` unconditionally so paths never erode player stone buildings or crop fields (keeping `#c:stones` aligned with Fabric convention tags).
- **Clearer Preset Ground Selector**: Renamed the preset editor's `Tag:` button to `Ground:` with 5 non-redundant, player-friendly options (`Natural`, `Soils`, `Stones`, `Sands`, `Gravels`) and descriptive tooltips while keeping `#c:soils` backwards-compatible for existing preset JSON files.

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

[Unreleased]: https://github.com/zennixze/Pavelet/compare/v1.0.1...HEAD
[1.0.1]: https://github.com/zennixze/Pavelet/compare/v1.0.0+26.2...v1.0.1
[1.0.0+26.2]: https://github.com/zennixze/Pavelet/compare/v1.0.0-beta.4+26.2...v1.0.0+26.2
[1.0.0-beta.4+26.2]: https://github.com/zennixze/Pavelet/compare/v1.0.0-beta.3+26.2...v1.0.0-beta.4+26.2
[1.0.0-beta.3+26.2]: https://github.com/zennixze/Pavelet/compare/v1.0.0-beta.2+26.2...v1.0.0-beta.3+26.2
[1.0.0-beta.2+26.2]: https://github.com/zennixze/Pavelet/compare/v1.0.0-beta.1+26.2...v1.0.0-beta.2+26.2
[1.0.0-beta.1+26.2]: https://github.com/zennixze/Pavelet/releases/tag/v1.0.0-beta.1+26.2
