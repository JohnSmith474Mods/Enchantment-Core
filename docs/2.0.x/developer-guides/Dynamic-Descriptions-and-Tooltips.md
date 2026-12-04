---
description: "Complete developer guide to Enchantment Core 2.0.x dynamic descriptions, PointerValue auto-wiring, all built-in value and style modifiers, DefaultTooltipFormatter, and custom EnchantmentTooltipFormatters."
---

# Dynamic Descriptions & Tooltips

Enchantment Core provides a complete pipeline for turning live `LevelBasedValue` formulas into formatted, level-accurate, rich-styled enchantment tooltips on items and enchanted books.

<figure><img src="https://i.imgur.com/fUWNeth.png" alt="Default Tooltip Formatter In-Game Preview"><figcaption>Dynamic enchantment descriptions rendered in-game by Enchantment Core's DefaultTooltipFormatter.</figcaption></figure>

---

## Pipeline Architecture

1. **Declare Pointers in Data (`PointerValue`):** Wrap any `LevelBasedValue` in an enchantment JSON with `"type": "enchantment_core:pointer"` and a unique `"id"` (automatically done by `/enchantment_core import <ns> pointer|full`).
2. **Automatic Map Extraction (`EnchantmentCodecMixin`):** When the enchantment decodes, `EnchantmentCodecMixin` recursively walks `effects` and populates `EnchantmentEffectComponents.DESCRIPTION_ARGS` (`enchantment_core:description_args`, `Map<String, LevelBasedValue>`) without duplicating formulas in JSON.
3. **Tooltip Interception (`ItemStackMixin` → `TooltipFormatterRegistry`):** Whenever `Config.TOOLTIP_FORMATTING.get()` is `true`, `ItemStackMixin` intercepts `DataComponents.ENCHANTMENTS` and `DataComponents.STORED_ENCHANTMENTS` on `ItemStack#addToTooltip` and dispatches each enchantment through `TooltipFormatterRegistry.getFormatted(...)` in descending priority order.
4. **3-Pass Dynamic Formatting (`DynamicDescriptionParser` → `DynamicDescriptionFormatter`):**
   * **Pass 1 (Pointer Interpolation):** Replaces `<val:key>` (evaluated at the active level) and `<array:key>` (`[v1, v2, ..., vMax]`) from `DESCRIPTION_ARGS`.
   * **Pass 2 (Value Modifiers):** Evaluates innermost-first numeric transforms (`<int:...>`, `<percent:...>`, `<div:20:...>`, etc.), supporting both scalars and `[a, b, c]` arrays element-wise.
   * **Pass 3 (Style Modifiers):** Converts `<obf:...>`, `<sga:...>`, `<rgb=#RRGGBB:...>`, `<argb=#AARRGGBB:...>`, and formatter-specific `ContextStyle` tags into rich Minecraft `Component` trees, wrapped cleanly with `DynamicDescriptionFormatter.wrapRich(...)`.

---

## Wiring Pointers (`enchantment_core:pointer`)

{% code title="data/my_mod/enchantment/frost_edge.json (excerpt)" %}
```json
{
  "effects": {
    "minecraft:damage": [
      {
        "effect": {
          "type": "minecraft:add",
          "value": {
            "type": "enchantment_core:pointer",
            "id": "bonus_damage",
            "value": {
              "type": "minecraft:linear",
              "base": 1.5,
              "per_level_above_first": 0.75
            }
          }
        }
      }
    ]
  }
}
```
{% endcode %}

In your language file (`assets/my_mod/lang/en_us.json`), reference the pointer using the default canonical key `enchantment.<namespace>.<path>.enchantment_core.description`:

{% code title="assets/my_mod/lang/en_us.json" %}
```json
{
  "enchantment.my_mod.frost_edge": "Frost Edge",
  "enchantment.my_mod.frost_edge.enchantment_core.description": "Deals <rgb=#55FFFF:+<fixed:1:<val:bonus_damage>>> bonus frost damage."
}
```
{% endcode %}

At Level II, this renders in-game as: `Deals +2.3 bonus frost damage.` with `+2.3` colored `#55FFFF`.

---

## Built-In Modifiers (`DynamicDescriptionFormatter`)

### Value Modifiers (8 Built-In)

All value modifiers accept either a scalar float or a bracketed array `[a, b, c]` (applied element-wise) and can be arbitrarily nested inside one another (e.g., `<percent:<div:2:<val:chance>>>`).

| Tag | Syntax | Requires Arg | Builder Icon | Behavior & Example |
| :--- | :--- | :--- | :--- | :--- |
| `int` | `<int:value>` | No | Iron Nugget | Rounds to nearest integer (`Math.round`) — `<int:2.6>` → `3` |
| `percent` | `<percent:value>` | No | Gold Nugget | Multiplies by `100`, rounds, appends `%` — `<percent:0.25>` → `25%` |
| `roman` | `<roman:value>` | No | Name Tag | Converts rounded int (`1–3999`) via `RomanNumeralConverter` — `<roman:4>` → `IV` |
| `div` | `<div:divisor:value>` | Yes | Clock | Divides by `divisor` and strips trailing zeros — `<div:20:60>` → `3`, `<div:-1:-0.15>` → `0.15` |
| `add` | `<add:offset:value>` | Yes | Redstone | Adds `offset` and strips trailing zeros — `<add:1:4>` → `5` |
| `ceil` | `<ceil[:decimals]:value>` | No | Piston | Rounds up to `decimals` places (default `0`) — `<ceil:1:2.31>` → `2.4` |
| `floor` | `<floor[:decimals]:value>` | No | Sticky Piston | Rounds down to `decimals` places (default `0`) — `<floor:1:2.39>` → `2.3` |
| `fixed` | `<fixed:decimals:value>` | No | Spyglass | Formats with fixed decimal count (default `0`, `Locale.US`) — `<fixed:2:3.5>` → `3.50` |

### Global Style Modifiers (4 Built-In)

| Tag | Syntax | Requires Arg | Builder Icon | Behavior & Example |
| :--- | :--- | :--- | :--- | :--- |
| `obf` | `<obf:text>` | No | Eye of Ender | Obfuscated text (`style.withObfuscated(true)`) — `<obf:secret>` |
| `sga` | `<sga:text>` | No | Enchanting Table | Standard Galactic Alphabet font (`minecraft:alt`) — `<sga:runes>` |
| `rgb` | `<rgb=#RRGGBB:text>` | Yes | Painting | Hex `#RRGGBB` or decimal `r,g,b` (`0–255`) — `<rgb=#FF5555:Fire>`, `<rgb=255,170,0:Gold>` |
| `argb` | `<argb=#AARRGGBB:text>` | Yes | Amethyst Shard | 8-digit hex `#AARRGGBB` — `<argb=#FFFF5555:Alert>` |

---

## Registering Custom Modifiers (With Icons & Autocomplete Metadata)

In 2.0.0, `DynamicDescriptionFormatter.ModifierMetadata` includes a fluent `Builder` and optional MC 26.1-safe lazy `ItemLike` icon support so custom modifiers appear with rich hints, snippets, and icons inside the [Description Builder](../in-game-editor-suite/Description-Builder.md).

{% code title="MyModClient.java" %}
```java
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter.ModifierMetadata;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionParser;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.Items;

public final class MyModClient {
    public static void registerCustomModifiers() {
        // Custom ValueModifier: converts ticks to seconds with "s" suffix
        DynamicDescriptionFormatter.registerValueModifier(
            ModifierMetadata.value("sec")
                .syntax("<sec:ticks>")
                .description("Converts ticks to seconds and appends 's'.")
                .snippet("<sec:>", 1)
                .icon(Items.CLOCK)
                .build(),
            (arg, value) -> DynamicDescriptionParser.formatNumber(value / 20.0f) + "s"
        );

        // Custom global StyleModifier: italicized gold emphasis
        DynamicDescriptionFormatter.registerStyleModifier(
            ModifierMetadata.style("highlight")
                .syntax("<highlight:text>")
                .description("Renders text in italicized gold.")
                .snippet("<highlight:>", 1)
                .icon(Items.GOLD_INGOT)
                .build(),
            (style, arg) -> style.withColor(ChatFormatting.GOLD).withItalic(true)
        );
    }
}
```
{% endcode %}

{% hint style="info" %}
**MC 26.1+ Lazy Icon Safety:** Pass a lambda `() -> Items.FOO` (which satisfies `ItemLike` directly via `asItem()`) if you construct `ModifierMetadata` in a static field before Minecraft's `Items` registry finishes bootstrapping.
{% endhint %}

---

## Implementing a Custom `EnchantmentTooltipFormatter`

Enchantment Core ships with **`DefaultTooltipFormatter`** (priority `Integer.MIN_VALUE`) and **`DebugTooltipFormatter`** (priority `Integer.MAX_VALUE`). Because `DefaultTooltipFormatter` runs at the lowest possible priority, registering your own formatter with any higher priority (e.g., `0` or `100`) automatically overrides the default formatting while leaving `DefaultTooltipFormatter` as a clean fallback whenever your formatter returns `Optional.empty()`.

In 2.0.0, `EnchantmentTooltipFormatter` adds client introspection (`getId()`, `getDisplayName()`, `getDescriptionKey(Identifier)`, `formatPreview(...)`) and unified `ContextStyle` declarations so your formatter plugs seamlessly into the Description Builder:

{% code title="MyTooltipFormatter.java" %}
```java
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter.ModifierMetadata;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionParser;
import johnsmith.enchantmentcore.api.tooltip.EnchantmentTooltipFormatter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class MyTooltipFormatter implements EnchantmentTooltipFormatter {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("my_mod", "custom_tooltip");

    @Override
    public Identifier getId() {
        return ID;
    }

    @Override
    public Component getDisplayName() {
        return Component.literal("My Mod Tooltip");
    }

    @Override
    public int getPriority() {
        return 100; // Higher than DefaultTooltipFormatter (Integer.MIN_VALUE)
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public List<ContextStyle> getContextStyles() {
        return List.of(
            ContextStyle.of(
                ModifierMetadata.style("stat")
                    .syntax("<stat:text>")
                    .description("Highlights numeric enchantment stats in aqua.")
                    .snippet("<stat:>", 1)
                    .icon(Items.DIAMOND)
                    .build(),
                (style, arg) -> style.withColor(ChatFormatting.AQUA)
            )
        );
    }

    @Override
    public Optional<List<Component>> format(Holder<Enchantment> enchantment, int level, ItemStack stack) {
        String key = getDescriptionKey(enchantment);
        if (!I18n.exists(key)) {
            return Optional.empty(); // Fall through to lower-priority formatters
        }
        String raw = I18n.get(key);
        if (raw.isBlank() || raw.equals(key)) {
            return Optional.empty();
        }
        return Optional.of(formatPreview(enchantment, level, stack, raw));
    }

    @Override
    public List<Component> formatPreview(Holder<Enchantment> enchantment, int level, ItemStack stack, String rawOverride) {
        List<Component> lines = new ArrayList<>();
        lines.add(Enchantment.getFullname(enchantment, level));

        Style baseStyle = Style.EMPTY.withColor(ChatFormatting.GRAY);
        for (String paragraph : rawOverride.split("\\R", -1)) {
            String parsed = DynamicDescriptionParser.parse(paragraph, enchantment.value(), level);
            Component formatted = DynamicDescriptionFormatter.format(parsed, baseStyle, getContextStyleModifiers());
            lines.addAll(DynamicDescriptionFormatter.wrapRich(formatted, 42, 1));
        }
        return lines;
    }
}
```
{% endcode %}

Register your formatter on the client during initialization:

{% tabs %}
{% tab title="Fabric" %}
{% code title="MyModFabricClient.java" %}
```java
import johnsmith.enchantmentcore.api.tooltip.TooltipFormatterRegistry;
import net.fabricmc.api.ClientModInitializer;

public final class MyModFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        TooltipFormatterRegistry.registerFormatter(new MyTooltipFormatter());
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="Forge" %}
{% code title="MyModForgeClient.java" %}
```java
import johnsmith.enchantmentcore.api.tooltip.TooltipFormatterRegistry;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

public final class MyModForgeClient {
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> TooltipFormatterRegistry.registerFormatter(new MyTooltipFormatter()));
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="NeoForge" %}
{% code title="MyModNeoForgeClient.java" %}
```java
import johnsmith.enchantmentcore.api.tooltip.TooltipFormatterRegistry;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class MyModNeoForgeClient {
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> TooltipFormatterRegistry.registerFormatter(new MyTooltipFormatter()));
    }
}
```
{% endcode %}
{% endtab %}
{% endtabs %}

{% hint style="success" %}
**Dynamic Priority Resilience:** `TooltipFormatterRegistry` caches a volatile priority-sorted snapshot and automatically re-sorts whenever any formatter's `getPriority()` changes at runtime (for example, when a player edits `default_tooltip_formatter_priority` or `debug_tooltip_formatter_priority` in-game).
{% endhint %}

---

## Utility Classes (`johnsmith.enchantmentcore.api.util`)

* **`RomanNumeralConverter`:**
  * `toRoman(int number)` — converts `[1, 3999]` to classical Roman numerals (`I`–`MMMCMXCIX`); returns `String.valueOf(number)` outside range.
  * `parse(String romanNumeral)` — case-insensitive parse of `[1, 3999]`; returns `-1` if null, blank, invalid, or `> 3999`.
* **`TooltipLineWrapper`:**
  * `wrap(Component description, int lineLength)` and `wrap(Component description, int lineLength, int nestingDepth)` — word-wraps plain or uniformly styled `Component`s with `"  " × nestingDepth` indentation. For multi-styled output produced by `DynamicDescriptionFormatter.format(...)`, prefer **`DynamicDescriptionFormatter.wrapRich(Component, int lineLength, int indentSpaces)`** so inline color/font spans stay intact across line breaks.
