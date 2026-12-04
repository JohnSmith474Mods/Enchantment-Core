---
description: "Guide to Enchantment Core 2.0.x's three built-in server data packs: Configurable Default Enchantments, Vanilla Enchantment Tooltip Data, and Test Enchantments."
---

# Built-In Data Packs

Enchantment Core ships with **three built-in server data packs** registered identically across **Fabric**, **Forge**, and **NeoForge** (`PackType.SERVER_DATA`, pack format `101.1` for Minecraft 26.1+).

---

## Pack Overview

| Pack ID | Display Name | Default Activation | Purpose |
| :--- | :--- | :--- | :--- |
| `minecraft:default_enchantments` | **Configurable Default Enchantments** | Configurable (`OPTIONAL` by default) | Makes all 43 vanilla enchantments live-configurable in the `enchantments` sub-config **and** exposes dynamic tooltip pointers. |
| `minecraft:vanilla_tooltip_data` | **Vanilla Enchantment Tooltip Data** | Always `OPTIONAL` | Exposes dynamic tooltip pointers (`enchantment_core:pointer`) for vanilla enchantments **without** making their stats configurable. |
| `enchantment_core:test_enchantments` | **Enchantment Core Test Enchantments** | Always `OPTIONAL` | Five developer/QA enchantments validating configuration, 3D debug rendering, exporter stress cases, profiler stress, and transparency. |

---

## Choosing Between `default_enchantments` and `vanilla_tooltip_data`

In Enchantment Core 2.0.0, the built-in `DefaultTooltipFormatter` ships with localized descriptions for all 43 vanilla enchantments (including `breach`, `density`, `lunge`, and `wind_burst`), written with `<val:...>` placeholders. Because vanilla enchantment JSONs do not declare pointer keys on their own, you enable **one** of these two built-in packs to feed live numbers into those tooltips:

<figure><img src="https://i.imgur.com/fUWNeth.png" alt="Default Tooltip Formatter In-Game Preview"><figcaption>Dynamic vanilla enchantment descriptions rendered in-game by DefaultTooltipFormatter.</figcaption></figure>

{% tabs %}
{% tab title="Vanilla Tooltip Data (Recommended for Vanilla Balance)" %}
Enable **`Vanilla Enchantment Tooltip Data`** (`minecraft:vanilla_tooltip_data`) if you want rich, level-accurate dynamic descriptions on vanilla enchantments **while keeping vanilla balance completely static**.

* Leaves `weight`, `max_level`, `min_cost`, `max_cost`, `anvil_cost`, `supported_items`, `primary_items`, `slots`, and all `LevelBasedValue` formulas untouched.
* Wraps only effect `LevelBasedValue` nodes in `enchantment_core:pointer` (equivalent to running `/enchantment_core import minecraft pointer`).
* Adds **zero** entries to the `enchantments` sub-config.
{% endtab %}

{% tab title="Configurable Default Enchantments (Full Control)" %}
Enable **`Configurable Default Enchantments`** (`minecraft:default_enchantments`) if you want full live configuration of vanilla enchantments **plus** dynamic tooltips.

* Wraps all top-level definition fields and effect formulas in Config Overhauled 2.0 references targeting `enchantment_core` → `enchantments` **and** wraps effect values in `enchantment_core:pointer` (equivalent to running `/enchantment_core import minecraft full enchantment_core enchantments`).
* Populates `enchantments-level.toml` with live per-world controls for every vanilla enchantment (`cost`, `applicability`, and effect scaling).
* Automatically updates tooltip numbers the moment you tweak a value in the in-game config screen.
{% endtab %}
{% endtabs %}

{% hint style="warning" %}
**Pack Priority When Both Are Enabled:** Both packs override `data/minecraft/enchantment/*.json`. You only need one active at a time—if both are enabled, whichever pack sits higher in your world's data pack list wins. You do **not** need `vanilla_tooltip_data` when `default_enchantments` is already active, because `default_enchantments` already includes every tooltip pointer.
{% endhint %}

---

## Configuring Default Activation (`PackInclusionType`)

The activation behavior of **`Configurable Default Enchantments`** (`minecraft:default_enchantments`) is governed by `main` → `general.data.configurable_enchantment_resource_pack_activation_type`:

| Value | World Creation Behavior | Loader Mapping |
| :--- | :--- | :--- |
| `OPTIONAL` *(default)* | Appears in the **Available** column of the Data Packs screen; players opt in per world. | Fabric: `NORMAL` · Forge/NeoForge: optional `PackSelectionConfig` |
| `ACTIVE` | Pre-selected in the **Selected** column for new worlds, but can still be removed manually. | Fabric: `DEFAULT_ENABLED` · Forge/NeoForge: `required = false`, default-enabled |
| `REQUIRED` | Always active and locked on every world; cannot be disabled through the Data Packs screen. | Fabric: `ALWAYS_ENABLED` · Forge/NeoForge: `required = true` |

{% hint style="info" %}
**Restart Required:** Because data pack repository finders run during startup, changing `configurable_enchantment_resource_pack_activation_type` requires restarting the client or dedicated server before newly created worlds reflect the change.
{% endhint %}

---

## Enabling Built-In Packs

{% stepper %}
{% step %}
### Singleplayer (New World)

1. Click **Singleplayer** → **Create New World** → **More** → **Data Packs**.
2. Move **`Vanilla Enchantment Tooltip Data`** or **`Configurable Default Enchantments`** from the **Available** list to the **Selected** list.
3. Click **Done** and create the world.
{% endstep %}

{% step %}
### Singleplayer (Existing World) or Dedicated Server

Run `/datapack list available` to inspect the exact loader-prefixed pack ID, then enable the pack you want:

{% code title="In-Game / Server Console" %}
```text
# Option A: Dynamic tooltips only (vanilla balance unchanged)
/datapack enable "file/vanilla_tooltip_data"

# Option B: Full live configuration + dynamic tooltips
/datapack enable "file/default_enchantments"
```
{% endcode %}

*(On Fabric, built-in pack IDs typically use the `minecraft:vanilla_tooltip_data` / `minecraft:default_enchantments` format; run `/datapack list available` to copy the exact quoted identifier for your loader, then run `/reload` if needed.)*
{% endstep %}
{% endstepper %}

---

## Test Enchantments Pack (`enchantment_core:test_enchantments`)

Intended for mod developers, QA testing, and pack authors evaluating Enchantment Core features. It adds five standalone enchantments under the `enchantment_core` namespace:

| Enchantment ID | Purpose |
| :--- | :--- |
| `enchantment_core:configuration_test` | Exercises live Config Overhauled 2.0 wrappers across top-level definition fields (`weight`, `max_level`, `cost`, `applicability`) and configurable `LevelBasedValue` nodes. |
| `enchantment_core:debug_renderer_test` | Spawns multi-volume Spell Fields with directional axes and topologies to verify the F3+B 3D Spell Field Debug Renderer. |
| `enchantment_core:export_stress_test` | Combines nested `PointerValue`, `ConfigurableClampedValue`, `PolynomialValue`, and conditional effects to validate `/enchantment_core export` and `import` round-trips. |
| `enchantment_core:profiler_stress_test` | High-density volumetric Spell Field benchmark for profiling chunk-partitioned block iteration and entity targeting. |
| `enchantment_core:transparency_test` | Demonstrates `enchantment_core:transparency` alpha rendering and mob detection mitigation. |
