---
description: "Complete JSON schema reference for Enchantment Core 2.0.x configurable enchantments, Config Overhauled 2.0 5-field ConfigDescriptions, conditional ConfigReferences, and ItemOrItems."
---

# Configurable Enchantments Schema

`EnchantmentCodecMixin` wraps Minecraft's `Enchantment.DIRECT_CODEC` so every top-level definition field in `data/<namespace>/enchantment/<id>.json` accepts **either** its normal vanilla literal **or** a live Config Overhauled 2.0 wrapper object `{ "config": <ConfigReference>, "fallback": <VanillaValue> }`.

---

## `ConfigDescription` (Config Overhauled 2.0 Coordinates)

Every configurable wrapper points to a dynamic property using [Config Overhauled 2.0's 5-field `ConfigDescription`](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/dynamic-properties-and-datapacks#hierarchical-coordinates-configdescription):

| Field | Type | Required | Description |
| :--- | :--- | :--- | :--- |
| `mod_id` | `String` | Yes | Target mod's `ConfigManager` ID (e.g., `"enchantment_core"`). |
| `config_id` | `String` | No *(default `"main"`)* | Target sub-config container ID (e.g., `"enchantments"`). Omit when targeting `"main"`. |
| `category` | `String` | Yes | Config category ID (e.g., `"enchantment"`). |
| `group` | `String` | Yes | Dot-delimited group/sub-group path (e.g., `"sharpness"`, `"sharpness.cost"`, `"sharpness.applicability"`). |
| `property` | `String` | Yes | Leaf property ID (e.g., `"max_level"`, `"min_cost_base"`). |

---

## Conditional Config References

Every `"config"` slot accepts a `ConfigReference` (`johnsmith.enchantmentcore.api.config.ConfigReference`), which can be **either**:

* **Direct `ConfigDescription`:** Always resolves to that `ConfigDescription` (if `mod_id` has no registered `ConfigManager`, `Orphanage` adopts it into `enchantment_core:orphans`).
* **Conditional `try_config` / `else_config`:** Checks `ModLoadEvaluator.Provider.get().isLoaded(try_config.mod_id)`. If that mod is installed, uses `try_config`; otherwise falls back cleanly to `else_config` without creating an orphan.

{% code title="Conditional ConfigReference JSON" %}
```json
{
  "config": {
    "try_config": {
      "mod_id": "enchanting_overhauled",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness",
      "property": "max_level"
    },
    "else_config": {
      "mod_id": "enchantment_core",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness",
      "property": "max_level"
    }
  },
  "fallback": 5
}
```
{% endcode %}

---

## Configurable Top-Level Enchantment Fields

| Top-Level Field | Dynamic Property Type | Bounds / Format | Default Sub-Group on `/import` |
| :--- | :--- | :--- | :--- |
| `max_level` | `config_overhauled:integer` | `1` – `255` | `<ench>` |
| `weight` | `config_overhauled:integer` | `1` – `1024` | `<ench>` |
| `anvil_cost` | `config_overhauled:integer` | `0` – `Integer.MAX_VALUE` | `<ench>.cost` |
| `min_cost.base` / `per_level_above_first` | `config_overhauled:integer` | `0` – `Integer.MAX_VALUE` | `<ench>.cost` (`min_cost_base`, `min_cost_per_level`) |
| `max_cost.base` / `per_level_above_first` | `config_overhauled:integer` | `0` – `Integer.MAX_VALUE` | `<ench>.cost` (`max_cost_base`, `max_cost_per_level`) |
| `supported_items` | `enchantment_core:enchantable_item_list` | `ItemOrItems` (single string or list of `"namespace:item"` / `"#namespace:tag"`) | `<ench>.applicability` |
| `primary_items` *(optional)* | `enchantment_core:enchantable_item_list` | `ItemOrItems` (single string or list) | `<ench>.applicability` |
| `slots` | `enchantment_core:slot_list` | List of vanilla `EquipmentSlotGroup` names (`any`, `mainhand`, `offhand`, `hand`, `feet`, `legs`, `chest`, `head`, `armor`, `body`, `saddle`) | `<ench>.applicability` |

---

## Complete Annotated Example

{% code title="data/minecraft/enchantment/sharpness.json (full scope)" %}
```json
{
  "description": { "translate": "enchantment.minecraft.sharpness" },
  "exclusive_set": "#minecraft:exclusive_set/damage",
  "weight": {
    "config": {
      "mod_id": "enchantment_core",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness",
      "property": "weight"
    },
    "fallback": 10
  },
  "max_level": {
    "config": {
      "mod_id": "enchantment_core",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness",
      "property": "max_level"
    },
    "fallback": 5
  },
  "anvil_cost": {
    "config": {
      "mod_id": "enchantment_core",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness.cost",
      "property": "anvil_cost"
    },
    "fallback": 1
  },
  "min_cost": {
    "base": {
      "config": {
        "mod_id": "enchantment_core",
        "config_id": "enchantments",
        "category": "enchantment",
        "group": "sharpness.cost",
        "property": "min_cost_base"
      },
      "fallback": 1
    },
    "per_level_above_first": {
      "config": {
        "mod_id": "enchantment_core",
        "config_id": "enchantments",
        "category": "enchantment",
        "group": "sharpness.cost",
        "property": "min_cost_per_level"
      },
      "fallback": 11
    }
  },
  "max_cost": {
    "base": {
      "config": {
        "mod_id": "enchantment_core",
        "config_id": "enchantments",
        "category": "enchantment",
        "group": "sharpness.cost",
        "property": "max_cost_base"
      },
      "fallback": 21
    },
    "per_level_above_first": {
      "config": {
        "mod_id": "enchantment_core",
        "config_id": "enchantments",
        "category": "enchantment",
        "group": "sharpness.cost",
        "property": "max_cost_per_level"
      },
      "fallback": 11
    }
  },
  "supported_items": {
    "config": {
      "mod_id": "enchantment_core",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness.applicability",
      "property": "supported_items"
    },
    "fallback": "#minecraft:enchantable/sharp_weapon"
  },
  "primary_items": {
    "config": {
      "mod_id": "enchantment_core",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness.applicability",
      "property": "primary_items"
    },
    "fallback": "#minecraft:enchantable/sword"
  },
  "slots": {
    "config": {
      "mod_id": "enchantment_core",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "sharpness.applicability",
      "property": "slots"
    },
    "fallback": ["mainhand"]
  },
  "effects": {
    "minecraft:damage": [
      {
        "effect": {
          "type": "minecraft:add",
          "value": {
            "type": "enchantment_core:pointer",
            "id": "value",
            "value": {
              "type": "enchantment_core:configurable_linear",
              "base": {
                "config": {
                  "mod_id": "enchantment_core",
                  "config_id": "enchantments",
                  "category": "enchantment",
                  "group": "sharpness",
                  "property": "value_base"
                },
                "fallback": 1.0
              },
              "per_level_above_first": {
                "config": {
                  "mod_id": "enchantment_core",
                  "config_id": "enchantments",
                  "category": "enchantment",
                  "group": "sharpness",
                  "property": "value_per_level"
                },
                "fallback": 0.5
              }
            }
          }
        }
      }
    ]
  }
}
```
{% endcode %}
