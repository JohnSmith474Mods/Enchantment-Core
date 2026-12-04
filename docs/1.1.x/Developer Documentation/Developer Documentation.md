---
description: "Developer guide for building multi-loader data-driven enchantments, Spell Fields, Dynamic Descriptions, and API integrations with Enchantment Core 1.1.x."
---

# Developer Documentation

Welcome to the Developer Documentation for Enchantment Core! This chapter is written specifically for modders, datapack creators, and server administrators who want to build custom, data-driven content using the library's advanced features.

Enchantment Core is designed to significantly reduce the friction of creating complex, highly configurable enchantments across multi-loader environments. It provides native integration with `Config Overhauled`, a powerful spatial evaluation engine (the Spell Field API), and extensive Data Generation support.

This chapter covers the following core topics:

## [Developer Config](Developer%20Config.md)

Learn about the specialized configuration categories designed for developers.

* **[Debug & Spell Field Renderer](Developer%20Config.md#debug-spell-field-renderer):** How to enable and customize the in-game visualizer for testing complex spatial topologies and bounding volumes.
* **[The Orphanage](Developer%20Config.md#the-orphanage):** Understanding the failsafe mechanism that protects your datapacks from crashing when dynamic configuration dependencies are missing.

## [Data Generation](Data%20Generation.md)

A comprehensive, step-by-step guide to generating your enchantments programmatically.

This section covers how to establish a **Single Source of Truth** for a multi-loader workspace (Fabric, Forge, NeoForge), how to structure your enchantment definitions cleanly in Java, and the specific workflow required to inject dynamic `Config Overhauled` wrappers into your generated output.

## [Spell Fields](Spell%20Fields.md)

The definitive guide to the **Spell Field API**. This system abstracts complex Area of Effect (AoE) logic, spatial mathematics, and multi-target evaluation into a declarative JSON structure.

Explore how to define spatial [Volumes and Topologies](../API%20Reference/Spell%20Field.md#spellfieldvolume), and discover the extensive libraries of modular [Entity](../API%20Reference/Spell%20Field.md#entity-effects), [Block](../API%20Reference/Spell%20Field.md#block-effects), [Volume](../API%20Reference/Spell%20Field.md#volume-effects), and [Visual](../API%20Reference/Spell%20Field.md#visual-effects) effects that you can piece together to create anything from simple explosions to localized black holes and healing auras.

## [Spell Field Anchors](Spell%20Field%20Anchors.md)

Learn how to decouple your spell fields from instant, single-tick execution. This section explains the `SpellFieldAnchorEntity`, the invisible backbone used to create lingering Areas of Effect. Discover how to configure precise temporal lifecycles, including activation delays, tick rates, and oscillating active/rest phases for complex pulsing magic.

## [Advanced Implementations](Advanced%20Implementations/Advanced%20Implementations.md)

Dive into the developer-facing Java registries designed for deep client-side customization.

* **[Custom Anchor Rendering](Advanced%20Implementations/Custom%20Anchor%20Rendering.md):** Learn the delegation pipeline used to bypass default 2D sprites and attach complex 3D geometry or custom shaders to your spell field anchors.
* **[Dynamic Descriptions](Advanced%20Implementations/Dynamic%20Descriptions.md):** Tag `LevelBasedValue` curves with `enchantment_core:pointer` to auto-wire live mathematical values, unit conversions, and rich text styles directly into enchantment translation strings.
* **[Tooltip Formatting](Advanced%20Implementations/Tooltip%20Formatting.md):** Bypass rigid vanilla tooltip limitations. Use the `TooltipFormatterRegistry` to intercept, rewrite, and format enchantment tooltips to support custom lore and RPG-style progression visuals.

## [Registries & API Integration](Registries%20&%20API%20Integration/Registries%20&%20API%20Integration.md)

Hook directly into Enchantment Core's data-transformation pipeline (`DataTransformerRegistry`, `ValueImporterRegistry`, `ValueExporterRegistry`) and the modular `SpellFieldRegistrar` so your custom components share first-class configurability.