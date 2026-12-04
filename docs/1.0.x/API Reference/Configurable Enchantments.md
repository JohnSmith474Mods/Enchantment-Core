---
description: "JSON wrapper schemas, Orphanage adoption rules, and datapack utility commands for Configurable Enchantments in 1.0.x."
---

# Configurable Enchantments

Enchantment Core intercepts Minecraft's core Enchantment codec to allow static properties to be substituted with dynamic [Config Overhauled](https://modrinth.com/mod/config-overhauled) wrappers.

## Supported Injection Targets

| JSON Key | Target Data Type | Wrapper Type |
| :--- | :--- | :--- |
| `max_level` | Primitive Integer | [Primitive Wrapper](#primitive-wrapper) |
| `weight` | Primitive Integer | [Primitive Wrapper](#primitive-wrapper) |
| `anvil_cost` | Primitive Integer | [Primitive Wrapper](#primitive-wrapper) |
| `min_cost` | Cost Object | [Cost Object Wrapper](#cost-object-wrapper) |
| `max_cost` | Cost Object | [Cost Object Wrapper](#cost-object-wrapper) |
| `supported_items` | Item Set | [Item Set Wrapper](#item-set-wrapper) |
| `primary_items` | Item Set | [Item Set Wrapper](#item-set-wrapper) |
| `slots` | Slot List | [Slot List Wrapper](#slot-list-wrapper) |

---

## Wrapper Schemas

### Primitive Wrapper

**Targets:** `max_level`, `weight`, `anvil_cost`

| Property | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `config` | [`ConfigDescription`](https://johnsmith474mods.gitbook.io/config-overhauled/1.0.x/api-reference#configdescription) | Yes | - | Runtime configuration target. |
| `fallback` | `Integer` | Yes | - | Static fallback value. |

{% code title="Template" %}
```json
{
  "config": {
    "mod_id": "target_mod",
    "category": "balance",
    "group": "enchantments",
    "property": "value"
  },
  "fallback": 5
}
```
{% endcode %}

### Cost Object Wrapper

**Targets:** `min_cost`, `max_cost`

| Property | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `base` | `Integer` OR [`Primitive Wrapper`](#primitive-wrapper) | Yes | - | Level 1 baseline cost. |
| `per_level_above_first` | `Integer` OR [`Primitive Wrapper`](#primitive-wrapper) | Yes | - | Incremental cost per level. |

{% code title="Template" %}
```json
{
  "base": {
    "config": {
      "mod_id": "target_mod",
      "category": "costs",
      "group": "enchantment_name",
      "property": "base_cost"
    },
    "fallback": 1
  },
  "per_level_above_first": {
    "config": {
      "mod_id": "target_mod",
      "category": "costs",
      "group": "enchantment_name",
      "property": "per_level_cost"
    },
    "fallback": 11
  }
}
```
{% endcode %}

### Item Set Wrapper

**Targets:** `supported_items`, `primary_items`

| Property | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `config` | [`ConfigDescription`](https://johnsmith474mods.gitbook.io/config-overhauled/1.0.x/api-reference#configdescription) | Yes | - | Runtime configuration target. |
| `fallback` | `String` OR `List<String>` | Yes | - | Static fallback item/tag identifiers. |

{% code title="Template" %}
```json
{
  "config": {
    "mod_id": "target_mod",
    "category": "equipment",
    "group": "enchantment_name",
    "property": "supported"
  },
  "fallback": [
    "#minecraft:swords",
    "minecraft:axe"
  ]
}
```
{% endcode %}

### Slot List Wrapper

**Targets:** `slots`

| Property | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `config` | [`ConfigDescription`](https://johnsmith474mods.gitbook.io/config-overhauled/1.0.x/api-reference#configdescription) | Yes | - | Runtime configuration target. |
| `fallback` | `String` OR `List<String>` | Yes | - | Static fallback equipment slot groups. |

{% code title="Template" %}
```json
{
  "config": {
    "mod_id": "target_mod",
    "category": "equipment",
    "group": "enchantment_name",
    "property": "active_slots"
  },
  "fallback": [
    "mainhand",
    "offhand"
  ]
}
```
{% endcode %}

---

## Orphaned Configurations

**Trigger:** Target `mod_id` is unloaded or lacks a registered `ConfigManager`.

**Behavior:** System adopts properties into Enchantment Core's configuration registry and alerts permission level 2+ operators in-game.

**Adoption Mapping:**

* **Mod ID:** `enchantment_core`
* **Category:** `orphans`
* **Group:** `<original_mod_id>.<original_category>`
* **Property:** `<original_group>.<original_property>`

**Example Transformation:**
`example_mod:balance.weapons.damage_multiplier` → `enchantment_core:orphans.example_mod.balance.weapons.damage_multiplier`

---

## Datapack Utility Commands

Enchantment Core provides in-game server commands (requiring permission level 2+) to automatically mass-convert enchantment JSON files, significantly speeding up datapack creation.

### Import Command

Automatically injects dynamic configuration wrappers into all enchantments within a specific namespace, mapping their properties to a target `ConfigManager`.

```text
/enchantment_core import <source_namespace> <target_namespace>
```

* **`source_namespace`**: The registry namespace of the enchantments you want to modify (e.g., `minecraft`, `my_mod`).
* **`target_namespace`**: The mod ID of the target configuration registry where the dynamic properties should be bound.
* **Output:** Generates fully configured JSON files in your server/client directory at: `enchantment_core/import/<source_namespace>/enchantment/`

### Export Command

Strips all dynamic configuration wrappers from enchantments within a specific namespace, flattening them back into pure, vanilla-compliant static JSON files based on their current runtime/fallback values.

```text
/enchantment_core export <source_namespace>
```

* **`source_namespace`**: The registry namespace of the enchantments you want to strip wrappers from.
* **Output:** Generates static vanilla JSON files in your server/client directory at: `enchantment_core/export/<source_namespace>/enchantment/`