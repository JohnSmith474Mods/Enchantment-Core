---
description: "Guide to the in-game Description Builder (/enchantment_core describe) in Enchantment Core 2.0.x: live tooltip previews, autocomplete, diagnostics, and description_keys.json merging."
---

# Description Builder

The **Description Builder** (`DescriptionBuilderScreen`) is an interactive tooltip authoring environment for Enchantment Core's dynamic description system. It replaces the legacy `1.1.x` `/enchantment_core generate_description_keys` server command with live previews, token autocomplete, inline parser validation, and direct `description_keys.json` merging.

Open it in-game for any loaded enchantment:

{% code title="In-Game Chat" %}
```text
/enchantment_core describe <target_namespace> <target_enchantment>
```
{% endcode %}

*(You can also launch the Description Builder directly from an unsaved draft inside the [Enchantment Editor](Enchantment-and-Spell-Field-Editors.md#integrated-sub-editors) to preview pointers before saving to disk.)*

---

## Screen Layout

The Description Builder uses the shared Master-Detail shell (`DesignerShellScreen`) with a vertically split right pane:

<figure><img src="https://i.imgur.com/vkhgpUx.png" alt="In-Game Description Builder"><figcaption>The Description Builder with its Tokens outline, live Minecraft tooltip preview card, and syntax-highlighted template editor.</figcaption></figure>

### 1. Left `Tokens` Outline

Browse, filter (`Ctrl+F`), and click any token to insert it at your cursor:

* **Pointers → Values & Arrays:** Every key discovered in the enchantment's `enchantment_core:description_args` map (auto-wired from `enchantment_core:pointer` nodes), listed as both `<val:key>` (scalar at current preview level) and `<array:key>` (bracketed array across levels `1..maxLevel`).
* **Modifiers:** All registered `ValueModifier`s (`int`, `percent`, `roman`, `div`, `add`, `ceil`, `floor`, `fixed`, plus any modded modifiers registered via `DynamicDescriptionFormatter`), rendered with their configured item icons (fallback: Comparator).
* **Styles:** All global `StyleModifier`s (`obf`, `sga`, `rgb`, `argb`) **plus** context-specific `ContextStyle` modifiers exposed by the currently selected `EnchantmentTooltipFormatter` (fallback icon: Glow Ink Sac).
* **Diagnostics:** Real-time errors and warnings emitted by `DynamicDescriptionParser.validate(...)`. Clicking any diagnostic row immediately moves the editor cursor to the offending character range.

### 2. Top-Right Live Tooltip Preview Card

Renders an authentic purple-bordered Minecraft tooltip updating on every keystroke, controlled by three live selectors:

* **`Formatter ▼`:** Switch between every registered `EnchantmentTooltipFormatter` (including `Enchantment Core Default`, `Enchantment Core Debug`, and any third-party mod formatters) or `Standard Preview`. Changing the active formatter also updates the active translation key (`formatter.getDescriptionKey(id)`) and context-specific style tokens.
* **`Host ▼`:** Preview how the tooltip looks on up to 10 items matching the enchantment's `supported_items`, plus an **Enchanted Book** (`minecraft:enchanted_book`).
* **`- Lv N/Max +`:** Step through enchantment levels from `1` up to `max(maxLevel, 10)` to verify how `LevelBasedValue` formulas and value modifiers scale.

### 3. Bottom-Right Syntax-Highlighted Template Editor

Powered by `DescriptionTextArea`, the multiline editor highlights `<val:...>`, `<array:...>`, value modifiers, style modifiers, and malformed ranges in real time:

* **Trigger Autocomplete:** Type `<` or press **`Ctrl + Space`** (`designer_shortcuts.trigger_autocomplete`) to open the floating suggestion popup categorized into `[VAL]`, `[ARR]`, `[MOD]`, and `[STY]` entries.
* **Toolbar Actions:** Quick **Insert** and **Clear** buttons, plus live error/warning count badges.

---

## Inline Validation Diagnostics

`DynamicDescriptionParser.validate(...)` inspects your draft continuously and flags issues before you ever export a language file:

| Diagnostic | Severity | Cause |
| :--- | :--- | :--- |
| Unbalanced `<` / `>` brackets | `ERROR` | Missing closing `>` or stray closing bracket. |
| Unknown pointer `<val:foo>` / `<array:foo>` | `ERROR` | Key `foo` does not exist in `enchantment_core:description_args` (message lists available pointer keys). |
| `=` used on a value modifier | `ERROR` | Value modifiers require `:` syntax (`<div:20:...>`), not `=` (`<rgb=#FF5555:...>` is for styles). |
| Invalid `rgb` / `argb` color or out-of-range channel | `ERROR` | Malformed hex (`#RRGGBB` / `#AARRGGBB`) or RGB channel outside `0–255`. |
| Missing/non-numeric argument or division by zero | `ERROR` | `div` / `add` missing numeric arg, `div:0:...`, or negative/non-integer precision on `ceil` / `floor` / `fixed`. |
| Unknown modifier tag | `WARNING` | Tag name does not match any registered value, global style, or active formatter context style. |

---

## Saving & Exporting Language Keys

Use the **File ▼** menu or footer actions to save your work into your mod's resource pack or datagen workflow:

| Action | Shortcut | Output / Behavior |
| :--- | :--- | :--- |
| **Save (Merge `description_keys`)** | `Ctrl + S` | Reads `enchantment_core/export/<namespace>/description_keys.json` if it exists, inserts or updates the active formatter's translation key (`"enchantment.<ns>.<id>.enchantment_core.description"` by default), and writes pretty-printed UTF-8 JSON without HTML escaping (`<` and `>` stay literal). |
| **Export Timestamped Lang JSON** | — | Writes a snapshot file to `enchantment_core/export/<namespace>/lang/en_us_<yyyyMMdd_HHmmss>.json`. |
| **Copy JSON Entry** | — | Copies `"<translation_key>": "<draft>"` directly to your clipboard for pasting into `en_us.json`. |
| **Copy Template Text** | — | Copies the raw template string to your clipboard. |
| **Reload Formatter Translation** | — | Reloads the currently loaded `Language.getInstance()` string for the active formatter's translation key. |
| **Open Exports Folder** | — | Opens `enchantment_core/export/<namespace>/` in your OS file explorer. |

{% hint style="info" %}
**Upgrading from 1.1.x?** The `/enchantment_core generate_description_keys` server command was removed in 2.0.0. Use `/enchantment_core describe <namespace> <enchantment>` and **Save (`Ctrl+S`)** to build and merge `description_keys.json` with instant preview verification instead.
{% endhint %}
