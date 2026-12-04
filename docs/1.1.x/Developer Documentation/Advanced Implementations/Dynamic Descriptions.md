---
description: "Tag LevelBasedValue curves with PointerValue and interpolate live, richly formatted values into enchantment tooltips in Enchantment Core 1.1.x."
---

# Dynamic Descriptions

Hardcoding numerical stats into enchantment localization files (e.g., `"Deals 2.5 bonus damage per level"`) quickly breaks whenever a modpack creator or player tweaks enchantment formulas via datapacks or `Config Overhauled`.

Enchantment Core's **Dynamic Description System** solves this by letting you tag mathematical curves (`LevelBasedValue`) directly inside your enchantment JSONs, automatically wiring them for runtime lookup, and interpolating—and richly formatting—their live evaluated values directly into translation strings.

---

## Architecture Overview

The pipeline spans four lightweight stages:

1. **Tagging (`PointerValue`):** Wrap any `LevelBasedValue` inside an enchantment's `effects` tree with `enchantment_core:pointer` and assign it a unique string `id`.
2. **Auto-Wiring (`EnchantmentCodecMixin`):** At data-load time, `EnchantmentCodecMixin` recursively scans the enchantment's `effects` map for `enchantment_core:pointer` nodes and automatically populates the root `enchantment_core:description_args` effect component (`EnchantmentEffectComponents.DESCRIPTION_ARGS`) for O(1) runtime lookup.
3. **Interpolation (`DynamicDescriptionParser`):** Replaces `<val:key>` and `<array:key>` placeholders in localized strings with live evaluated values from `DESCRIPTION_ARGS`.
4. **Rich Formatting (`DynamicDescriptionFormatter`):** Optionally evaluates nested mathematical `ValueModifier`s (e.g., `<percent:...>`, `<fixed:2:...>`) and stack-based rich text `StyleModifier`s (e.g., `<rgb=#FF5555:...>`, `<obf:...>`) into a styled Minecraft `MutableComponent`.

---

## 1. Tagging Values with `PointerValue`

To expose a curve to your enchantment's description, wrap any `LevelBasedValue` with `enchantment_core:pointer`:

```json
{
  "effects": {
    "minecraft:post_attack": [
      {
        "enchanted": "attacker",
        "affected": "victim",
        "effect": {
          "type": "enchantment_core:set_fire_duration",
          "duration": {
            "type": "enchantment_core:pointer",
            "id": "burn_time",
            "value": {
              "type": "minecraft:linear",
              "base": 4.0,
              "per_level_above_first": 2.0
            }
          }
        }
      }
    ]
  }
}
```

### Runtime Behavior & Auto-Wiring

* **Zero Overhead Delegation:** `PointerValue.calculate(int level)` delegates directly to its inner `value`, so gameplay mechanics evaluate identically—including when `value` is a dynamic `Config Overhauled` codec (such as `enchantment_core:configurable_linear`).
* **Automatic Extraction:** During JSON/NBT decoding, `EnchantmentCodecMixin` traverses the entire `effects` tree (through nested objects and arrays), extracts every `enchantment_core:pointer`, and binds `id -> value` into `effects["enchantment_core:description_args"]`. You do **not** need to duplicate formulas manually in `description_args`.
* **Import / Export Compatibility:** Both `ValueImporterRegistry` and `ValueExporterRegistry` natively recurse into `enchantment_core:pointer`'s inner `value` while preserving the pointer `id`. Meanwhile, `DataTransformerRegistry` automatically strips auto-wired `enchantment_core:description_args` blocks during `/enchantment_core import` and `/enchantment_core export` so your datapack JSON stays clean and non-redundant.

---

## 2. Placeholder Syntax (`DynamicDescriptionParser`)

`DynamicDescriptionParser` (`johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionParser`) supports two placeholder tags inside your language file strings:

| Placeholder | Behavior | Example Output (Level 2, Max Level 3) |
| :--- | :--- | :--- |
| `<val:key>` | Evaluates the bound `LevelBasedValue` at `currentLevel`. | `6` |
| `<array:key>` | Evaluates the bound `LevelBasedValue` for every level from `1` to `maxLevel` as a bracketed progression list. | `[4, 6, 8]` |

* **Clean Number Formatting:** Whole-number floats are rendered without `.0` suffixes (e.g., `4.0` → `4`), and unnecessary trailing zeroes are stripped (e.g., `2.50` → `2.5`).

{% hint style="info" %}
**Debug Safety:** If a `<val:key>` or `<array:key>` references a key not present in `args`, the raw placeholder token is left intact in the output string so missing pointers are immediately visible in-game.
{% endhint %}

```java
import johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionParser;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import java.util.Map;

Map<String, LevelBasedValue> args = enchantment.value().effects().get(EnchantmentEffectComponents.DESCRIPTION_ARGS);
String raw = "Sets targets ablaze for <val:burn_time>s (scaling: <array:burn_time>s).";

String evaluated = DynamicDescriptionParser.parse(
    raw,
    level,
    enchantment.value().getMaxLevel(),
    args
);
```

---

## 3. Rich Formatting Pipeline (`DynamicDescriptionFormatter`)

For tooltips that need unit conversions, rounding, percentages, or inline rich text styling, use `DynamicDescriptionFormatter` (`johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter`).

Calling `DynamicDescriptionFormatter.parseAndFormat(...)` evaluates a translation string in **three sequential passes**:

1. **Pointer Interpolation:** Resolves all `<val:key>` and `<array:key>` placeholders via `DynamicDescriptionParser`.
2. **Inside-Out Value Modifiers:** Recursively resolves nested `<modifier:value>` and `<modifier:arg:value>` tags from innermost to outermost.
3. **Stack-Based Style Modifiers:** Applies `<modifier:content>` and `<modifier=arg:content>` rich text tags to produce a styled `MutableComponent`.

### Built-In Value Modifiers

Value modifiers accept either a single number or a bracketed `[a, b, c]` array produced by `<array:key>` (applying the transformation element-wise to every entry in the array).

| Tag Syntax | Description | Example | Result |
| :--- | :--- | :--- | :--- |
| `<int:value>` | Rounds to the nearest integer. | `<int:2.6>` | `3` |
| `<percent:value>` | Multiplies by 100, rounds, and appends `%`. | `<percent:0.25>` | `25%` |
| `<roman:value>` | Rounds and converts to a Roman numeral via `RomanNumeralConverter`. | `<roman:4>` | `IV` |
| `<div:divisor:value>` | Divides `value` by `divisor`. | `<div:20:60>` | `3` |
| `<add:offset:value>` | Adds `offset` to `value` (supports negative offsets). | `<add:1:4>` | `5` |
| `<ceil:value>` / `<ceil:decimals:value>` | Rounds up to `decimals` decimal places (default `0`). | `<ceil:1:2.31>` | `2.4` |
| `<floor:value>` / `<floor:decimals:value>` | Rounds down to `decimals` decimal places (default `0`). | `<floor:1:2.39>` | `2.3` |
| `<fixed:value>` / `<fixed:decimals:value>` | Formats to an exact number of decimal places (default `0`, `Locale.US`). | `<fixed:2:3.5>` | `3.50` |

**Nesting Example:**

```json
{
  "enchantment.my_mod.ignite.desc": "Ignites targets for <fixed:1:<div:20:<val:burn_ticks>>>s (<percent:<array:chance>> chance)."
}
```

If `burn_ticks` evaluates to `46` and `chance` evaluates to `[0.25, 0.5, 0.75]`, this renders as:
`Ignites targets for 2.3s ([25%, 50%, 75%] chance).`

### Built-In Style Modifiers

Style modifiers wrap text segments and can be freely nested—child tags inherit the parent style from the stack and restore it when closed with `>`.

| Tag Syntax | Description | Example |
| :--- | :--- | :--- |
| `<obf:content>` | Applies obfuscated (`§k`) text formatting. | `<obf:forbidden>` |
| `<sga:content>` | Switches font to the Standard Galactic Alphabet (`minecraft:alt`). | `<sga:runes>` |
| `<rgb=#RRGGBB:content>` | Sets text color using a 6-digit hex code. | `<rgb=#FF5555:Fire>` |
| `<rgb=r,g,b:content>` | Sets text color using comma-separated 0–255 RGB channels. | `<rgb=255,170,0:Gold>` |
| `<argb=#AARRGGBB:content>` | Sets text color using an 8-digit ARGB hex value. | `<argb=#FFFF5555:Alert>` |

### Registering Custom Modifiers

Mods can register global modifiers during initialization, or pass context-specific `StyleModifier` overrides per call via `contextStyles`:

```java
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter;
import net.minecraft.ChatFormatting;

// Global ValueModifier: converts half-hearts (damage points) to full hearts
DynamicDescriptionFormatter.registerValueModifier("hearts", (arg, val) -> {
    float hearts = val / 2.0f;
    return hearts == (long) hearts ? String.valueOf((long) hearts) : String.valueOf(hearts);
});

// Global StyleModifier: shorthand for bold gold highlights
DynamicDescriptionFormatter.registerStyleModifier("highlight", (style, arg) ->
    style.withColor(ChatFormatting.GOLD).withBold(true)
);
```

Both functional interfaces live in `johnsmith.enchantmentcore.api.tooltip.formatting`:

* `ValueModifier`: `String apply(String arg, float value)`
* `StyleModifier`: `Style apply(Style currentStyle, String arg)`

### Rich Text Line Wrapping (`wrapRich`)

When displaying formatted descriptions inside item tooltips, use `DynamicDescriptionFormatter.wrapRich(...)` instead of plain-text wrapping so inline styles (colors, fonts, obfuscation) are preserved cleanly across line breaks:

```java
List<Component> lines = DynamicDescriptionFormatter.wrapRich(formattedComponent, 36, 2);
```

* `root`: The styled `Component` produced by `parseAndFormat(...)`.
* `maxChars`: Maximum character count per line.
* `nestingDepth`: Number of leading spaces prepended to each wrapped line.

---

## 4. Integration with `EnchantmentTooltipFormatter`

Below is a complete example showing how to combine `EnchantmentEffectComponents.DESCRIPTION_ARGS`, `DynamicDescriptionFormatter`, and [`TooltipFormatterRegistry`](Tooltip%20Formatting.md):

```java
import johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter;
import johnsmith.enchantmentcore.api.tooltip.EnchantmentTooltipFormatter;
import johnsmith.enchantmentcore.api.tooltip.formatting.StyleModifier;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.LevelBasedValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class DynamicDescTooltipFormatter implements EnchantmentTooltipFormatter {

    private static final Map<String, StyleModifier> CONTEXT_STYLES = Map.of(
        "stat", (style, arg) -> style.withColor(ChatFormatting.AQUA)
    );

    @Override
    public Optional<List<Component>> format(Holder<Enchantment> enchantment, int level, ItemStack stack) {
        Identifier id = enchantment.unwrapKey().map(key -> key.identifier()).orElse(null);
        if (id == null) return Optional.empty();

        String descKey = "enchantment." + id.getNamespace() + "." + id.getPath() + ".desc";
        String rawDesc = Component.translatable(descKey).getString();
        if (rawDesc.equals(descKey)) return Optional.empty();

        Map<String, LevelBasedValue> args = enchantment.value().effects()
                .get(EnchantmentEffectComponents.DESCRIPTION_ARGS);

        MutableComponent formattedDesc = DynamicDescriptionFormatter.parseAndFormat(
                rawDesc,
                level,
                enchantment.value().getMaxLevel(),
                args,
                Style.EMPTY.withColor(ChatFormatting.GRAY),
                CONTEXT_STYLES
        );

        List<Component> lines = new ArrayList<>();
        lines.add(Enchantment.getFullname(enchantment, level));
        lines.addAll(DynamicDescriptionFormatter.wrapRich(formattedDesc, 36, 2));
        return Optional.of(lines);
    }

    @Override
    public int getPriority() {
        return 50;
    }
}
```

---

## 5. Generating Description Key Templates

Writing out localization keys and pointer names by hand across dozens of enchantments can be tedious. Enchantment Core includes an operator command (**Permission Level 2+**) to scaffold a translation template automatically:

```text
/enchantment_core generate_description_keys <target_namespace>
```

* **`target_namespace`:** The registry namespace of the enchantments to scan (e.g., `minecraft`, `my_mod`).
* **Behavior:** Iterates over every loaded enchantment in `<target_namespace>` that contains a non-empty `enchantment_core:description_args` component and generates an entry mapping `"enchantment.<namespace>.<path>.desc"` to its space-separated `<val:key>` tokens.
* **Output:** Writes `enchantment_core/export/<target_namespace>/description_keys.json` inside your game/server run directory and prints a clickable path link in chat.

{% code title="description_keys.json" %}
```json
{
  "enchantment.my_mod.ignite.desc": "<val:burn_time> <val:chance>",
  "enchantment.my_mod.explosive_strike.desc": "<val:blast_radius>"
}
```
{% endcode %}
