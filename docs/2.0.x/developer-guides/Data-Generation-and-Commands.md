---
description: "Single-source-of-truth MultiLoader data generation workflow, Java datagen export, and complete server/client /enchantment_core command reference for Enchantment Core 2.0.x."
---

# Data Generation & Commands

Enchantment Core 2.0.x supports two complementary authoring workflows—**code-first Java Data Generation** and **visual in-game authoring**—connected by a single scoped JSON transformation pipeline (`/enchantment_core import` and `/enchantment_core export`).

---

## Complete `/enchantment_core` Command Reference

All server commands require `Permissions.COMMANDS_ADMIN` (operator level 2+). All client commands open local authoring screens via `ClientPacketListenerMixin` and require no server permissions.

### Server Commands

| Command | Description |
| :--- | :--- |
| `/enchantment_core import <source_ns> pointer` | Wraps effect `LevelBasedValue` nodes from `<source_ns>` in `enchantment_core:pointer` **without** adding Config Overhauled wrappers. |
| `/enchantment_core import <source_ns> configurable <target_ns> [<target_config_id>]` | Wraps top-level definition fields and effect `LevelBasedValue` nodes in Config Overhauled 2.0 references targeting `<target_ns>` (and optional sub-config `<target_config_id>`), without adding pointers. |
| `/enchantment_core import <source_ns> full <target_ns> [<target_config_id>]` | Applies **both** configurable wrappers and `enchantment_core:pointer` wrappers (how `minecraft:default_enchantments` is built). |
| `/enchantment_core export <source_ns> <configurable\|pointer\|full>` | Strips the selected wrapper scope from `<source_ns>` enchantments, flattening exported `minecraft:constant` (and `configurable_constant` when `configurable` is included) nodes back to raw floats. |
| `/enchantment_core spellfield <targets> <level> <payload>` | Parses an inline JSON `SpellFieldComponent` payload and executes it immediately on `<targets>` at `<level>` (`>= 1`). |

* **Import output directory:** `enchantment_core/import/<source_namespace>/enchantment/<name>.json`
* **Export output directory:** `enchantment_core/export/<source_namespace>/enchantment/<name>.json`

### Client Commands

| Command | Opens |
| :--- | :--- |
| `/enchantment_core describe <target_ns> <target_enchantment>` | [Description Builder](../in-game-editor-suite/Description-Builder.md) |
| `/enchantment_core create enchantment <new_id> [<target_ns>]` | [Enchantment Editor](../in-game-editor-suite/Enchantment-and-Spell-Field-Editors.md#enchantment-editor-enchantmentdesignerscreen) (blank/template draft; default namespace `enchantment_core`) |
| `/enchantment_core edit enchantment <namespace> <id>` | Enchantment Editor (loads saved draft or active registry entry) |
| `/enchantment_core create spell_field <new_id> [<target_ns>]` | [3D Spell Field Editor](../in-game-editor-suite/Enchantment-and-Spell-Field-Editors.md#3d-spell-field-editor-spellfielddesignerscreen) |
| `/enchantment_core edit spell_field <namespace> <id>` | 3D Spell Field Editor (loads `enchantment_core/design/<ns>/spell_field/<id>.json`) |

{% hint style="warning" %}
**Removed in 2.0.0:** `/enchantment_core generate_description_keys` has been removed and replaced by `/enchantment_core describe <namespace> <enchantment>`, which provides live previews and merges keys directly into `enchantment_core/export/<namespace>/description_keys.json`.
{% endhint %}

---

## Understanding `TransformationScope`

Every `import` and `export` command now takes an explicit `TransformationScope` (`johnsmith.enchantmentcore.api.registry.TransformationScope`):

| Scope | `includesConfigurable()` | `includesPointer()` | Typical Use Case |
| :--- | :--- | :--- | :--- |
| `pointer` | `false` | `true` | Build tooltip-only packs like `minecraft:vanilla_tooltip_data` (or strip pointers during export). |
| `configurable` | `true` | `false` | Add live Config Overhauled 2.0 wrappers without modifying tooltip pointers (or strip config wrappers while keeping pointers). |
| `full` | `true` | `true` | Build full live-configurable + dynamic-tooltip packs like `minecraft:default_enchantments`, or export completely clean vanilla-compatible JSON. |

---

## Single-Source-of-Truth MultiLoader Datagen Workflow

In a MultiLoader project (`:common`, `:fabric`, `:forge`, `:neoforge`), keep all enchantment data inside `common/src/main/resources/data/<mod_id>/enchantment/` by running datagen from a single loader (typically `:neoforge` or `:fabric`) aimed at `:common`'s resources—or prototype visually in-game and paste the generated Java bootstrap code into your datagen provider.

{% stepper %}
{% step %}
### Step 1: Author Clean Enchantments (in Java or In-Game)

Write standard enchantment definitions using Mojmap's `BootstrapContext<Enchantment>` and `Enchantment.enchantment(Enchantment.definition(...))` (using vanilla or Enchantment Core effect components and `LevelBasedValue` formulas—no need to hand-write verbose Config Overhauled JSON wrappers).

Alternatively, prototype your enchantment or Spell Field in-game with `/enchantment_core create enchantment` / `create spell_field`, then open **Export → Java Datagen** to copy or save a ready-to-compile Mojmap builder class (`<PascalCaseId>EnchantmentDatagen.java` or `<PascalCaseId>SpellField.java`).
{% endstep %}

{% step %}
### Step 2: Register Your Sub-Config Target (Optional)

If your mod stores dynamic enchantment settings inside a Config Overhauled 2.0 sub-config (such as `"enchantments"`), register that ID once in common initialization:

{% code title="MyModCommon.java" %}
```java
ValueImporterRegistry.registerTargetConfigId("my_mod", "enchantments");
```
{% endcode %}

When running `/enchantment_core import`, you can also override the container explicitly via the optional `<target_config_id>` argument. Resolution precedence in `ValueImporterRegistry.resolveConfigId(modId)` is:

1. Scoped override from `ValueImporterRegistry.withTargetConfigId(...)` (used by `<target_config_id>` in `/enchantment_core import`).
2. Explicit registration via `ValueImporterRegistry.registerTargetConfigId(modId, configId)`.
3. Auto-inspection of `ConfigRegistry.getManager(modId)` (first container containing an `"enchantment"` category, else a container named `"enchantments"`).
4. Fallback to `"main"` (`ConfigContainer.MAIN_ID`, omitted in serialized JSON).
{% endstep %}

{% step %}
### Step 3: Run Scoped `/enchantment_core import`

Launch a dev world with your datapack loaded and run:

{% code title="In-Game Chat" %}
```text
# Generate both live Config Overhauled wrappers and tooltip pointers:
/enchantment_core import my_mod full my_mod enchantments
```
{% endcode %}

The transformer pipeline automatically:
* Groups `anvil_cost`, `min_cost`, and `max_cost` under `<enchantment>.cost`.
* Groups `supported_items`, `primary_items`, and `slots` under `<enchantment>.applicability`.
* Converts `LevelBasedValue` nodes via `ValueImporterRegistry` and wraps them in `enchantment_core:pointer` with deterministic disambiguation (`chance`, `chance_2`, `chance_3`, …).
* Strips stale `enchantment_core:description_args` (re-derived automatically on load by `EnchantmentCodecMixin`).
* Skips excluded effect types (`minecraft:play_sound`, `minecraft:spawn_particles`, plus user `type_exclusions`) and excluded nodes (`requirements`, plus user `structural_exclusions`), and verifies `isLevelBasedValueNode(...)` so non-LBV objects such as `SpatialVector` under `"offset"` are never misclassified.
{% endstep %}

{% step %}
### Step 4: Copy Imported JSON & Author Descriptions

1. Click the cyan output path in chat (`enchantment_core/import/my_mod/enchantment/`) and copy the transformed JSON files into your pack's `data/my_mod/enchantment/` directory.
2. Reload (`/reload`) and run `/enchantment_core describe my_mod <enchantment_id>` for each enchantment to author localized descriptions with live previews and merge them into `enchantment_core/export/my_mod/description_keys.json`.
3. Copy the merged keys into `assets/my_mod/lang/en_us.json` (and provide translations for any config property keys created in your `enchantments` sub-config—see [Config Overhauled Localization](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/config-screen-and-localization#localization-architecture-configtextresolver)).
{% endstep %}
{% endstepper %}

---

## Testing Spell Fields Live with `/enchantment_core spellfield`

You do not need to reload a datapack or enchant an item to test a Spell Field JSON payload. Pass any valid `SpellFieldComponent` JSON directly as a greedy string argument:

{% code title="In-Game Chat" %}
```text
/enchantment_core spellfield @s 3 {"volumes":[{"shape":{"type":"enchantment_core:cube","radius":4.0},"topology":{"origin_range":4.0,"origin_scaling":{"type":"enchantment_core:linear"}}}],"entity_effects":[{"type":"enchantment_core:impulse","strength":1.5,"direction":"radial"}],"visual_effects":[{"type":"enchantment_core:ambient_field","particle":{"type":"minecraft:flame"},"count":40,"speed":0.05,"distribution":{"sampling_attempts":20}}]}
```
{% endcode %}

If you have the [3D Spell Field Debug Renderer](Developer-Config-and-Debugging.md#3d-spell-field-debug-renderer) enabled (`F3 + B`), the executed volume bounds, topology planes, and vector arrows appear immediately in-world.
