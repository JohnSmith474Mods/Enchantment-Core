---
description: "Complete JSON schema and codec reference for Configurable Enchantments, Level Based Values, Effect Components, and Spell Fields in 1.1.x."
---

# API Reference

Welcome to the API Reference for Enchantment Core. This section provides comprehensive, technical documentation for the data-driven systems, custom codecs, and strict JSON schemas that power the library.

Whether you are writing raw JSON files by hand or utilizing the Data Generation (Datagen) framework, this reference acts as your definitive guide to the exact parameters, defaults, and functional behaviors of every component in the Enchantment Core ecosystem.

The API Reference is divided into three primary categories:

## [Configurable Enchantments](Configurable%20Enchantments.md)

Learn how `EnchantmentCore` intercepts Minecraft's standard enchantment codec. This section details the wrapper schemas required to substitute static vanilla properties (such as `max_level`, `weight`, and `anvil_cost`) with dynamic `Config Overhauled` properties, automatic load-time pointer wiring for [Dynamic Descriptions](../Developer%20Documentation/Advanced%20Implementations/Dynamic%20Descriptions.md), and datapack utility commands (`import`, `export`, and `generate_description_keys`).

## [Level Based Values](Level%20Based%20Values.md)

Explore the extensive library of custom mathematical formulas and configuration-aware codecs injected into the vanilla `LevelBasedValue` registry. This section covers everything from `polynomial`, `diminishing_returns`, and `pointer` markers for dynamic descriptions to complex `config_aware` delegates that shift their logic based on active runtime states.

## [Effect Components](Effect%20Components.md)

The core dictionary of operational payloads. This section catalogs the data-driven properties for:

* **[Server-Side Entity Effects](Effect%20Components.md#server-side-entity-effects):** Advanced interactions such as targeted explosions, multi-jumps, and damage streaks.
* **[Item-Based Components](Effect%20Components.md#item-based-effect-components):** Mechanics governing tool/weapon behaviors like projectile homing, fluid walking, and auto-smelting.
* **[Standalone & Utility Components](Effect%20Components.md#standalone-utility-effect-components):** Direct marker and metadata components such as `powder_snow_walkable` and `description_args`.
* **[The Spell Field API](Spell%20Field.md):** The highly modular, spatial evaluation engine used to construct complex Area of Effect (AoE) topologies and volumetric spell logic natively in JSON.