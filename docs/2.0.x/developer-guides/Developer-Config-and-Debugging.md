---
description: "Developer configuration and debugging guide for Enchantment Core 2.0.x: DebugTooltipFormatter, the F3+B 3D Spell Field Debug Renderer, simulate_dev_environment, and Orphanage recovery."
---

# Developer Config & Debugging

Enchantment Core 2.0.x separates diagnostic tooling into the dedicated **`debug`** sub-config (`config/enchantment_core/debug-client.toml`), pairs it with a **`simulate_dev_environment`** diagnostic toggle, and provides an automatic **`orphans`** sub-config safety net for broken cross-mod references.

---

## Debug Tooltip Formatter (`debug` → `debug.tooltip`)

When developing dynamic descriptions or inspecting which pointer keys an enchantment exposes, enable `DebugTooltipFormatter` (`enchantment_core:debug`):

| Property | Default | Description |
| :--- | :--- | :--- |
| `enable_debug_tooltip_formatter` | `false` | Enables `DebugTooltipFormatter` (requires `main.general.tooltip.formatting = true`). |
| `debug_tooltip_formatter_priority` | `2147483647` (`Integer.MAX_VALUE`) | Execution priority of `DebugTooltipFormatter`. Defaults to the highest possible value so it cleanly overrides `DefaultTooltipFormatter` and third-party formatters while debugging. |

When active, hovering over any enchanted item or enchanted book replaces the standard enchantment line with a diagnostic preview demonstrating prepended text (`[Test Pre-Text] Analyzing Enchantment:`), mutated enchantment styling (`>>> <Name> <<<`), and appended host item context (`[Test Post-Text] Hosted on: <Item>`).

`DebugTooltipFormatter` is also selectable directly inside the [Description Builder](../in-game-editor-suite/Description-Builder.md)'s **Formatter ▼** dropdown without flipping the global toggle.

---

## 3D Spell Field Debug Renderer

`SpellFieldDebugRenderer` implements Minecraft 26.1's `DebugRenderer.SimpleDebugRenderer` (`emitGizmos(...)`) to render active Spell Field geometry in-world using `Gizmos.cuboid(...)` and directional overlays.

**Activation Requirements:**
1. Set `debug` → `debug.renderer.enable_debug_renderer` to `true`.
2. Toggle entity hitboxes on in-game with **`F3 + B`** (`DebugScreenEntries.ENTITY_HITBOXES`).

<figure><img src="https://i.imgur.com/PfjnYHr.png" alt="3D Spell Field Debug Renderer In-World"><figcaption>Active Spell Field bounding boxes, topology planes, scalar falloff points, and directional vector arrows rendered in-world with F3+B.</figcaption></figure>

### Configurable Visual Properties

| Property | Format | Default | Visualizes |
| :--- | :--- | :--- | :--- |
| `enable_debug_renderer` | Boolean | `false` | Master toggle for the 3D debug renderer |
| `bounding_box_color` | ARGB | `0xFFFFFF00` | Volume `AABB` wireframe stroke |
| `origin_x_color` | RGB | `0xFF0000` | Epicenter crosshair X-axis |
| `origin_y_color` | RGB | `0x00FF00` | Epicenter crosshair Y-axis |
| `origin_z_color` | RGB | `0x0000FF` | Epicenter crosshair Z-axis |
| `axis_line_color` | RGB | `0xFFFF00` | Topology primary axis direction line |
| `topology_plane_color` | ARGB | `0x4000FFFF` | Topology axial boundary planes and cap intersections |
| `topology_sphere_color` | ARGB | `0x2000FFFF` | Omnidirectional spherical range wireframes |
| `field_point_high_color` | ARGB | `0xC8FF0000` | Volumetric sample points at scalar `1.0` |
| `field_point_low_color` | ARGB | `0x3200FF00` | Volumetric sample points at scalar `0.0` |
| `vector_stem_color` | ARGB | `0x96FFFFFF` | Directional `FieldAxis` vector stems |
| `vector_tip_color` | ARGB | `0xFFFFFF00` | Directional `FieldAxis` arrowheads |
| `render_retention_ticks` | Integer (`1–1200`) | `60` | How many ticks an instantaneous Spell Field snapshot stays visible after firing |

*(Tip: Enable the built-in `enchantment_core:test_enchantments` pack and test `enchantment_core:debug_renderer_test`, or fire ad-hoc JSON payloads via `/enchantment_core spellfield`.)*

---

## Simulating a Development Environment

During normal IDE runs, `Common.isDevelopmentEnvironment()` automatically evaluates to `true` across all loaders:

* **Fabric:** `FabricLoader.getInstance().isDevelopmentEnvironment()`
* **Forge:** `!FMLEnvironment.production`
* **NeoForge:** `!FMLEnvironment.isProduction()`

When testing modpacks or data packs in a **production** Minecraft launcher, set **`main` → `general.development.simulate_dev_environment`** to `true` to force `Common.isDevelopmentEnvironment()` to return `true`.

### What Dev Diagnostics Surface

While `Common.isDevelopmentEnvironment()` is `true`:
* `DefaultTooltipFormatter` detects missing `<val:...>` / `<array:...>` pointers (`DynamicDescriptionParser.findMissingPointers(...)`) and formatting exceptions.
* Each unique failure is deduplicated per session (reset automatically on server join / command sync via `DefaultTooltipFormatter.clearReportedWarnings()`), logged via `Constants.LOG.warn(...)`, and printed to in-game operator chat (`Permissions.COMMANDS_ADMIN`) in `main.client.accessibility.alert_color`.
* In production without `simulate_dev_environment`, `DefaultTooltipFormatter` fails silently and returns `Optional.empty()` so players never see raw broken tags or chat spam.

---

## Orphan Adoption (`orphans` Sub-Config)

Whenever a configurable enchantment JSON references a `ConfigDescription` whose `mod_id` has no registered `ConfigManager` (and provides no `else_config` fallback in `ConfigReference`), Enchantment Core's `Orphanage` (`johnsmith.enchantmentcore.config.Orphanage`) adopts the property into the **`orphans`** sub-config (`saves/<world>/serverconfig/enchantment_core/orphans-level.toml`).

### Deterministic Remapping Rule

An orphaned `ConfigDescription(modId, configId, category, group, property)` is remapped into:

* **Target mod:** `"enchantment_core"`
* **Target sub-config:** `"orphans"`
* **Category:** `<orphan.modId>`
* **Group:**
  * If `orphan.configId` is `"main"`: `<orphan.category>.<orphan.group>`
  * Otherwise: `<orphan.configId>.<orphan.category>.<orphan.group>`
* **Property:** `<orphan.property>`

### Operator Notifications

1. Each unique adopted property logs an error once to the server log and queues into `UNNOTIFIED_ORPHANS`.
2. When an operator (`Permissions.COMMANDS_ADMIN`) joins the world, `Orphanage.notifyPlayerIfPrivileged(ServerPlayer)` sends a chat warning styled with `alert_color` showing the orphan count and pointing to **Orphaned Configuration Values** (with a clickable copy-to-clipboard `logs` directory link in `log_directory_link_color` on integrated servers, or `"Check server logs."` on dedicated servers).

{% hint style="info" %}
**Preventing Orphans in Optional-Dependency Packs:** Use a conditional `ConfigReference` (`{"try_config": ..., "else_config": ...}`) in your enchantment JSON whenever targeting a mod that might not be installed. See [Configurable Enchantments Schema](../reference/Configurable-Enchantments-Schema.md#conditional-config-references).
{% endhint %}

---

## Data Transformer User Exclusions (`main` → `general.data_transformer`)

Pack authors working with third-party mods that introduce non-configurable effect types or structural JSON blocks can exclude them from `/enchantment_core import` and `export` without writing Java code:

* `type_exclusions` — Effect `"type"` IDs whose entire JSON subtree is ignored (in addition to built-in `"minecraft:play_sound"` and `"minecraft:spawn_particles"`).
* `structural_exclusions` — Property keys skipped during recursive traversal (in addition to built-in `"requirements"`).

Both lists are registered dynamically with `DataTransformerRegistry` during `Common.initialize(...)`, so edits take effect immediately on the next command execution.
