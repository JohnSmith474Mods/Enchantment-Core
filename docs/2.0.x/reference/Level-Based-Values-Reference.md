---
description: "Complete JSON schema and formula reference for all 12 Enchantment Core 2.0.x LevelBasedValue codecs registered in EnchantmentValueRegistry."
---

# Level-Based Values Reference

Enchantment Core registers **12 `LevelBasedValue` codecs** (`EnchantmentValueRegistry`) with `BuiltInRegistries.ENCHANTMENT_LEVEL_BASED_VALUE_TYPE`: 4 mathematical/utility curves, 1 tooltip pointer wrapper, and 7 Config Overhauled 2.0-backed configurable values.

Every `ConfigReference<T>` field accepts either a direct `ConfigDescription` (`mod_id`, optional `config_id`, `category`, `group`, `property`) or a conditional `{"try_config": ..., "else_config": ...}` object wrapped in `{"config": ..., "fallback": ...}`.

---

## Standard & Utility Values (5)

### `enchantment_core:diminishing_returns`

Asymptotically approaches `max_value`, reaching half of `max_value` when `level == half_life`.

$$f(L) = \text{max\_value} \cdot \frac{L}{L + \text{half\_life}}$$

| Field | Type | Required | Description |
| :--- | :--- | :--- | :--- |
| `max_value` | `float` | Yes | Upper asymptote approached as level grows |
| `half_life` | `float` | Yes | Level at which the output reaches `50%` of `max_value` |

{% code title="enchantment_core:diminishing_returns" %}
```json
{
  "type": "enchantment_core:diminishing_returns",
  "max_value": 0.8,
  "half_life": 3.0
}
```
{% endcode %}

---

### `enchantment_core:polynomial`

Evaluates a polynomial $\sum_{i=0}^{n-1} c_i \cdot L^i$ where `coefficients[i]` is the coefficient for $L^i$.

| Field | Type | Required | Description |
| :--- | :--- | :--- | :--- |
| `coefficients` | `List<float>` | Yes | Ordered `[c0, c1, c2, ...]` polynomial coefficients |

{% code title="enchantment_core:polynomial" %}
```json
{
  "type": "enchantment_core:polynomial",
  "coefficients": [1.0, 0.5, 0.1]
}
```
{% endcode %}

---

### `enchantment_core:probabilistic`

Rolls a random float in `[0.0, 1.0)` on each evaluation; if `< chance(L)`, returns `success_value(L)`, otherwise returns `failure_value(L)`.

| Field | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `chance` | `LevelBasedValue` | Yes | — | Probability threshold (`0.0` – `1.0`) |
| `success_value` | `LevelBasedValue` | Yes | — | Value returned on a successful roll |
| `failure_value` | `LevelBasedValue` | No | `0.0` | Value returned on a failed roll |

{% code title="enchantment_core:probabilistic" %}
```json
{
  "type": "enchantment_core:probabilistic",
  "chance": { "type": "minecraft:linear", "base": 0.15, "per_level_above_first": 0.1 },
  "success_value": 2.0,
  "failure_value": 0.0
}
```
{% endcode %}

---

### `enchantment_core:negative`

Negates any nested `LevelBasedValue`: $-v(L)$. *(Note: `ValueImporterRegistry` and `ValueExporterRegistry` also accept the legacy alias `enchantment_core:negate`.)*

| Field | Type | Required | Description |
| :--- | :--- | :--- | :--- |
| `value` | `LevelBasedValue` | Yes | Inner formula to negate |

{% code title="enchantment_core:negative" %}
```json
{
  "type": "enchantment_core:negative",
  "value": { "type": "minecraft:linear", "base": 0.1, "per_level_above_first": 0.05 }
}
```
{% endcode %}

---

### `enchantment_core:pointer`

Transparently evaluates `value(L)` at runtime while instructing `EnchantmentCodecMixin` to bind `id → value` inside `enchantment_core:description_args` for `<val:id>` and `<array:id>` tooltip placeholders.

| Field | Type | Required | Description |
| :--- | :--- | :--- | :--- |
| `id` | `String` | Yes | Unique placeholder key used in dynamic description strings |
| `value` | `LevelBasedValue` | Yes | Wrapped `LevelBasedValue` (can itself be any vanilla or configurable LBV) |

{% code title="enchantment_core:pointer" %}
```json
{
  "type": "enchantment_core:pointer",
  "id": "damage_bonus",
  "value": { "type": "minecraft:linear", "base": 1.0, "per_level_above_first": 0.5 }
}
```
{% endcode %}

---

## Configurable Values (7)

### `enchantment_core:config_aware`

Switches between two `LevelBasedValue` branches based on a live boolean Config Overhauled property (defaults to `true` if the config property cannot be resolved).

| Field | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `config` | `ConfigDescription` | Yes | — | Target boolean property coordinates |
| `true_value` | `LevelBasedValue` | Yes | — | Evaluated when the boolean property is `true` |
| `false_value` | `LevelBasedValue` | No | `0.0` | Evaluated when the boolean property is `false` |

{% code title="enchantment_core:config_aware" %}
```json
{
  "type": "enchantment_core:config_aware",
  "config": {
    "mod_id": "my_mod",
    "config_id": "enchantments",
    "category": "enchantment",
    "group": "frost_edge",
    "property": "enable_bonus_damage"
  },
  "true_value": { "type": "minecraft:linear", "base": 2.0, "per_level_above_first": 1.0 },
  "false_value": 0.0
}
```
{% endcode %}

---

### Summary of All 6 `configurable_*` Formula Types

Each field listed below expects a `{"config": <ConfigReference>, "fallback": <T>}` wrapper (except `configurable_clamped.value`, which is any `LevelBasedValue`):

| Type ID (`enchantment_core:...`) | Fields | Formula |
| :--- | :--- | :--- |
| `configurable_constant` | `value` (`ConfigReference<Float>`) | `value` |
| `configurable_linear` | `base` (`ConfigReference<Float>`), `per_level_above_first` (`ConfigReference<Float>`) | `base + per_level_above_first * (L - 1)` |
| `configurable_levels_squared` | `added` (`ConfigReference<Float>`) | `L * L + added` |
| `configurable_clamped` | `value` (`LevelBasedValue`), `min` (`ConfigReference<Float>`), `max` (`ConfigReference<Float>`) | `clamp(value(L), min, max)` |
| `configurable_diminishing_returns` | `max_value` (`ConfigReference<Float>`), `half_life` (`ConfigReference<Float>`) | `max_value * (L / (L + half_life))` |
| `configurable_polynomial` | `coefficients` (`ConfigReference<List<Float>>`) | `sum(c_i * L^i)` |

{% code title="Example: enchantment_core:configurable_clamped" %}
```json
{
  "type": "enchantment_core:configurable_clamped",
  "value": { "type": "minecraft:linear", "base": 0.2, "per_level_above_first": 0.15 },
  "min": {
    "config": {
      "mod_id": "my_mod",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "evasion",
      "property": "chance_min"
    },
    "fallback": 0.05
  },
  "max": {
    "config": {
      "mod_id": "my_mod",
      "config_id": "enchantments",
      "category": "enchantment",
      "group": "evasion",
      "property": "chance_max"
    },
    "fallback": 0.75
  }
}
```
{% endcode %}
