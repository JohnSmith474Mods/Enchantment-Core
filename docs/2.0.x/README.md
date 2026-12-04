---
description: "Official documentation for Enchantment Core 2.0.x — a MultiLoader Minecraft 26.1+ enchantment library featuring live configuration, Spell Fields, dynamic tooltips, and an Interactive In-Game Editor Suite."
---

# Welcome to Enchantment Understood

<figure><img src="https://i.imgur.com/JkWeTGH.png" alt="Enchantment Understood Banner"><figcaption></figcaption></figure>

**Enchantment Core** is a MultiLoader library mod for **Minecraft 26.1+** (Java 25) supporting **Fabric**, **Forge**, and **NeoForge**. Built on top of [Config Overhauled 2.0](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x), it extends vanilla's data-driven enchantment system with live-configurable enchantment definitions, volumetric **Spell Fields**, rich **Dynamic Tooltip Descriptions**, automated datapack transformation pipelines, and a complete **Interactive In-Game Editor Suite**.

---

## What's New in 2.0.0

* **Interactive In-Game Editor Suite** — Author enchantments, 3D Spell Fields, and dynamic tooltip descriptions directly in-game via `/enchantment_core create`, `/enchantment_core edit`, and `/enchantment_core describe`, backed by a shared Master-Detail shell (`DesignerShellScreen`) with outline filtering, 64-step undo/redo, live Raw JSON editing, and Java datagen export.
* **3D Spell Field Editor** — Interactive dimetric/orthographic 3D viewport with Translate, Scale, and Rotate gizmos, World vs. Caster-Local coordinates, a draggable Caster Dummy, orthographic camera snaps, `3D / Form / JSON` mode switching, and a width-guarded 3-pane Widescreen layout.
* **Description Builder & Built-In `DefaultTooltipFormatter`** — Live tooltip previews across host items, levels, and registered formatters, paired with a built-in low-priority `DefaultTooltipFormatter`, 43 bundled vanilla enchantment descriptions, and the new **`minecraft:vanilla_tooltip_data`** built-in server data pack.
* **Config Overhauled 2.0.0 Architecture** — Split into dedicated sub-configs (`main`, `enchantments`, `debug`, `orphans`) with interactive landing-page manifests, `MirrorableProperty` combat rules, re-bindable `KeyBind` shortcuts (10 editor shortcuts + 17 Numpad-default 3D viewport shortcuts), and pure-API custom widgets (`EnchantableItemListProperty`, `SlotListProperty`).
* **Scoped Data Transformation & New Public APIs** — `TransformationScope` (`configurable`, `pointer`, `full`) on `/enchantment_core import` and `/enchantment_core export`, a thread-safe `SpellFieldEventDispatcher`, and public client extensibility APIs (`DesignerRegistry` and `JavaDatagenRegistry`) for third-party mods.
* **Minecraft 26.1 & Java 25 Native** — Full migration to `net.minecraft.resources.Identifier`, MC 26.1 `EntityRenderState` + `SubmitNodeCollector` anchor rendering, chunk-partitioned relative-tick `TransientBlockTracker`, and thread-safe registries across all loaders.

---

## Documentation Guide

* **Player's Handbook**
  * [Configuration & Sub-Configs](players-handbook/Configuration-and-Sub-Configs.md) — Explore the `main`, `enchantments`, `debug`, and `orphans` sub-configs, combat rules, tooltip controls, and editor shortcuts.
  * [Built-In Data Packs](players-handbook/Built-In-Data-Packs.md) — Compare `Configurable Default Enchantments`, `Vanilla Enchantment Tooltip Data`, and `Test Enchantments`.
* **In-Game Editor Suite**
  * [Editor Overview & Accessibility](in-game-editor-suite/In-Game-Editor-Suite.md) — Master the shared shell, smart filter queries, undo/redo, keyboard navigation, Narrator support, and all 27 configurable shortcuts.
  * [Enchantment & 3D Spell Field Editors](in-game-editor-suite/Enchantment-and-Spell-Field-Editors.md) — Author enchantments visually, sculpt 3D Spell Field volumes with live gizmos, and export datapack JSON or Java datagen classes.
  * [Description Builder](in-game-editor-suite/Description-Builder.md) — Build dynamic tooltip templates with `<val:...>` autocomplete, inline parser diagnostics, live previews, and `description_keys.json` merging.
* **Developer Guides**
  * [Getting Started & Setup](developer-guides/Getting-Started.md) — Configure MultiLoader Gradle dependencies for Fabric, Forge, and NeoForge on Minecraft 26.1 / Java 25.
  * [Data Generation & Commands](developer-guides/Data-Generation-and-Commands.md) — Combine single-source-of-truth datagen with scoped `/enchantment_core import`, `export`, and `spellfield` commands.
  * [Dynamic Descriptions & Tooltips](developer-guides/Dynamic-Descriptions-and-Tooltips.md) — Wire `PointerValue` nodes, build custom `EnchantmentTooltipFormatter`s, and register custom value/style modifiers with icons.
  * [Spell Fields & Anchors](developer-guides/Spell-Fields-and-Anchors.md) & [Custom Anchor Rendering](developer-guides/Custom-Anchor-Rendering.md) — Design volumetric AoE effects, persistent anchors, and 2D/3D custom anchor renderers.
  * [Developer Config & Debugging](developer-guides/Developer-Config-and-Debugging.md) — Use `DebugTooltipFormatter`, the F3+B 3D Spell Field Debug Renderer, `simulate_dev_environment`, and the Orphanage.
* **Extending Enchantment Core**
  * [Registries & Data Transformers](extending-enchantment-core/Registries-and-Data-Transformers.md) — Extend `DataTransformerRegistry`, `ValueImporterRegistry`, `ValueExporterRegistry`, and `SpellFieldRegistrar`.
  * [Custom Values, Effects & Events](extending-enchantment-core/Custom-Values-Effects-and-Events.md) — Implement custom `LevelBasedValue`s, `LevelBasedKeyProvider`s, and `SpellFieldEventDispatcher` interceptors.
  * [Editor & Java Datagen API](extending-enchantment-core/Editor-and-Java-Datagen-API.md) — Register custom node inspectors, live formula evaluators, Java code emitters, and constant holder classes.
* **Schemas & Reference**
  * [Configurable Enchantments Schema](reference/Configurable-Enchantments-Schema.md) | [Level-Based Values Reference](reference/Level-Based-Values-Reference.md) | [Effect Components Reference](reference/Effect-Components-Reference.md) | [Spell Field Schema Reference](reference/Spell-Field-Schema-Reference.md) | [API Reference](reference/API-Reference.md) | [Migration Guide (1.x to 2.0)](reference/Migration-from-1.x.md)

{% hint style="info" %}
**Looking for Config Overhauled documentation?** Enchantment Core 2.0.x builds directly on **Config Overhauled 2.0.0** for live sub-configs, manifests, property mirroring, dynamic properties, and key bindings. Visit [Config Understood (2.0.x)](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x) for the companion configuration library documentation.
{% endhint %}
