---
description: "Player-facing configuration guide for Enchantment Core 2.0.x covering the main, enchantments, debug, and orphans sub-configs, manifests, combat rules, tooltips, and shortcuts."
---

# Configuration & Sub-Configs

Enchantment Core 2.0.x uses **Config Overhauled 2.0.0** to organize settings into four focused containers (`main`, `enchantments`, `debug`, and `orphans`) backed by an interactive landing page and rich cross-linked [manifests](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/landing-page-and-manifests).

You can open the in-game configuration screen through Mod Menu (Fabric), the Mods list (Forge / NeoForge), or Config Overhauled's client command (`/config_overhauled open enchantment_core`).

---

## Sub-Config Layout

| Sub-Config ID | Display Icon | File Location & Scope | Purpose |
| :--- | :--- | :--- | :--- |
| `main` | Enchanting Table | `config/enchantment_core/main-global.toml` (`GLOBAL`) & `main-client.toml` (`CLIENT`) | Core mechanics, combat rules, tooltips, pack defaults, data transformer exclusions, accessibility colors, and editor shortcuts. |
| `enchantments` | Enchanted Book | `saves/<world>/serverconfig/enchantment_core/enchantments-level.toml` (`LEVEL`) | Dynamically populated per-world enchantment settings when `Configurable Default Enchantments` (or custom datapacks targeting `enchantment_core`) are enabled. |
| `debug` | Comparator | `config/enchantment_core/debug-client.toml` (`CLIENT`) | Developer diagnostics: `DebugTooltipFormatter` and the F3+B 3D Spell Field Debug Renderer. Covered in [Developer Config & Debugging](../developer-guides/Developer-Config-and-Debugging.md). |
| `orphans` | Name Tag | `saves/<world>/serverconfig/enchantment_core/orphans-level.toml` (`LEVEL`) | Automatic safety-net container for configurable enchantment references pointing to an uninstalled mod. |

<figure><img src="https://i.imgur.com/OR5tyGq.png" alt="Enchantment Core Config Landing Page"><figcaption>Enchantment Core's Config Overhauled 2.0 landing page displaying its sub-configs and interactive manifest.</figcaption></figure>

{% hint style="info" %}
**Interactive Manifests & Live Reloading:** Every container and static category (`main.general`, `main.client`, `enchantments.enchantment`, `debug.debug`) includes an interactive Config Overhauled 2.0 manifest with clickable cross-links to related groups and properties. All configuration changes apply immediately without restarting Minecraft; `LEVEL`-scoped settings automatically sync from the server to connected clients.
{% endhint %}

---

## General Settings (`main` → `general`)

The `general` category holds core server/global gameplay rules (`main-global.toml`) alongside client-side preferences for the built-in default tooltip formatter (`main-client.toml`).

### Combat Rules (`general.combat_rules`)

Minecraft's vanilla protection formula caps total Enchantment Protection Factor (EPF) at `20` and divides by `25` (yielding a maximum `80%` damage reduction). Enchantment Core exposes both constants via `CombatRulesMixin`:

| Property | Scope | Default | Bounds | Description |
| :--- | :--- | :--- | :--- | :--- |
| `protection_numerator` | `GLOBAL` | `20.0` | `1.0` – `32768.0` | Maximum effective EPF cap. Marked as a **`MirrorableProperty`** so dependent mods can mirror and supply their own default. |
| `protection_denominator` | `GLOBAL` | `25.0` | `protection_numerator + 0.01` – `32768.0` | Divisor applied to clamped EPF. Marked as a **`MirrorableProperty`** with `BoundConflictPolicy.PREFER_LOWER` so it always stays strictly above the numerator. |

{% hint style="info" %}
**Cross-Mod Property Mirroring:** Both combat rule properties opt into Config Overhauled 2.0's [Property Mirroring](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/property-mirroring). If an overhaul mod mirrors `protection_numerator` or `protection_denominator` into its own config screen, both entries read and write the exact same live value.
{% endhint %}

### Tooltip Formatting (`general.tooltip`)

| Property | Scope | Default | Description |
| :--- | :--- | :--- | :--- |
| `formatting` | `GLOBAL` | `true` | Master toggle controlling whether Enchantment Core intercepts enchantment tooltips via `TooltipFormatterRegistry`. |
| `enable_default_tooltip_formatter` | `CLIENT` | `true` | Enables Enchantment Core's built-in `DefaultTooltipFormatter`, which renders localized dynamic descriptions beneath each enchantment on items and enchanted books. Requires `formatting` to be `true`. |
| `default_tooltip_formatter_priority` | `CLIENT` | `-2147483648` (`Integer.MIN_VALUE`) | Execution priority of `DefaultTooltipFormatter`. Defaults to the lowest possible priority so dependent mods registering their own formatter automatically take precedence. |

### Spell Field (`general.spell_field`)

| Property | Scope | Default | Description |
| :--- | :--- | :--- | :--- |
| `block_blacklist` | `GLOBAL` | 10 indestructible / technical blocks | Blocks that block-based Spell Field effects are strictly prohibited from breaking, transmuting, or overwriting. |

Default blacklisted blocks: `minecraft:end_portal`, `minecraft:end_portal_frame`, `minecraft:bedrock`, `minecraft:command_block`, `minecraft:chain_command_block`, `minecraft:repeating_command_block`, `minecraft:structure_block`, `minecraft:structure_void`, `minecraft:barrier`, and `minecraft:light`.

### Built-In Data Pack Activation (`general.data`)

| Property | Scope | Default | Options | Description |
| :--- | :--- | :--- | :--- | :--- |
| `configurable_enchantment_resource_pack_activation_type` | `GLOBAL` | `OPTIONAL` | `OPTIONAL`, `ACTIVE`, `REQUIRED` | Controls how the built-in **`Configurable Default Enchantments`** (`minecraft:default_enchantments`) data pack is registered during world creation. Changes require a game restart to take effect. |

See [Built-In Data Packs](Built-In-Data-Packs.md) for details on all three bundled server data packs.

### Explosions (`general.explosion`)

| Property | Scope | Default | Description |
| :--- | :--- | :--- | :--- |
| `enhance_block_explosion` | `GLOBAL` | `false` | Nullifies the blast resistance of the non-fluid epicenter block (with resistance `< 1200.0`) inside `ExplosionDamageCalculatorMixin`, allowing blast enchantments to reliably break the struck target block. |

### Data Transformer & Development (`general.data_transformer` & `general.development`)

| Group | Property | Scope | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `data_transformer` | `type_exclusions` | `GLOBAL` | `[]` | List of effect `"type"` IDs (e.g., `"minecraft:play_sound"`) skipped during `/enchantment_core import` and `export`. |
| `data_transformer` | `structural_exclusions` | `GLOBAL` | `[]` | List of JSON property names (e.g., `"requirements"`) skipped during `/enchantment_core import` and `export`. |
| `development` | `simulate_dev_environment` | `GLOBAL` | `false` | Forces `Common.isDevelopmentEnvironment()` to `true` in production packs, surfacing deduplicated tooltip pointer and datapack diagnostics in logs and operator chat. See [Developer Config & Debugging](../developer-guides/Developer-Config-and-Debugging.md#simulating-a-development-environment). |

---

## Client Settings (`main` → `client`)

All properties in `main.client` are strictly `CLIENT`-scoped (`main-client.toml`) and apply only to your local game.

### Accessibility (`client.accessibility`)

| Property | Widget | Default | Description |
| :--- | :--- | :--- | :--- |
| `alert_color` | RGB Color | `#FF5555` | Chat color used for administrative alerts (orphaned values and dev-environment tooltip warnings). |
| `log_directory_link_color` | RGB Color | `#55FFFF` | Chat color used for clickable log and import/export directory links. |

### Editor Layout & Key Bindings (`client.designer`, `client.designer_shortcuts`, `client.viewport_shortcuts`)

| Group | Property / Contents | Default | Description |
| :--- | :--- | :--- | :--- |
| `designer` | `spell_field_wide_mode` | `false` | Persists whether the 3D Spell Field Editor opens in 3-pane Widescreen mode (`Outline \| Form/JSON \| 3D Viewport`) whenever the window is at least `660px` wide. |
| `designer_shortcuts` | 10 `KeyBind` properties | `Ctrl+S`, `Ctrl+Z`, `Ctrl+Y`, `Ctrl+Shift+Z`, `Ctrl+F`, `F6`, `Shift+F6`, `Ctrl+Shift+W`, `Ctrl+Space`, `Ctrl+Enter` | Re-bindable shortcuts for the In-Game Editor Suite (Save, Undo/Redo, Search, Pane Cycling, Wide Mode, Autocomplete, Apply Modal). |
| `viewport_shortcuts` | 17 `KeyBind` properties | Numpad keys (`KP_1`–`KP_8`, `KP_0`, `KP_+`/`-`/`*`/`/`) | Focus-independent 3D camera orbit, pan, zoom, orthographic snaps, World/Local toggle, and preview level adjustment. |

Every shortcut uses Config Overhauled 2.0's [Client-Side Key Bindings](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/key-bindings) with `.disallowMouse().disallowModifierOnly()` guards. For the full keybinding tables, see [Editor Overview & Accessibility](../in-game-editor-suite/In-Game-Editor-Suite.md#configurable-shortcuts).

---

## Enchantments Sub-Config (`enchantments` → `enchantment`)

When a data pack defines configurable enchantments targeting `mod_id = "enchantment_core"` and `config_id = "enchantments"` (such as the built-in `Configurable Default Enchantments` pack), Enchantment Core dynamically populates the `enchantments` sub-config on world load.

Each enchantment gets its own group (`enchantment.<enchantment_name>`) organized into clean Config Overhauled 2.0 sub-groups:

* **Root (`<enchantment_name>`)**: `weight`, `max_level`, and every configurable effect value (e.g., `value_base`, `value_per_level`).
* **Cost (`<enchantment_name>.cost`)**: `anvil_cost`, `min_cost_base`, `min_cost_per_level`, `max_cost_base`, `max_cost_per_level`.
* **Applicability (`<enchantment_name>.applicability`)**:
  * `supported_items` and `primary_items` — edited via Enchantment Core's custom **Enchantable Item List** selector (`EnchantableItemListProperty`), supporting both `#enchantable/*` item tags and individual enchantable items with live search and tag-member preview tooltips.
  * `slots` — edited via the custom **Equipment Slot List** selector (`SlotListProperty`), presenting icon-backed checkboxes for every vanilla `EquipmentSlotGroup`.

---

## Orphaned Values (`orphans`)

If a world loads a data pack whose configurable enchantments reference a `mod_id` that is not currently installed (and has no `else_config` fallback), Enchantment Core automatically adopts those properties into the `orphans` sub-config instead of crashing or silently losing configurability.

Operators joining the world receive a color-coded chat alert (using `alert_color`) summarizing how many orphaned properties were adopted and linking to the logs. See [Orphan Adoption & Recovery](../developer-guides/Developer-Config-and-Debugging.md#orphan-adoption-orphans-sub-config) for the exact remapping rules.
