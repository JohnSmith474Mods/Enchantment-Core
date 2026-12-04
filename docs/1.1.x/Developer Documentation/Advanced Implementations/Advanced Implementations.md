---
description: "Developer-facing Java registries and pipelines for custom effects, values, anchor renderers, dynamic descriptions, and tooltips in Enchantment Core 1.1.x."
---

# Advanced Implementations

While the vast majority of Enchantment Core's power lies in its declarative, data-driven JSON systems, true mod compatibility and complex behaviors often require diving back into Java.

This section covers the developer-facing Java registries and pipelines designed for deep customization, allowing you to seamlessly hook your own custom logic, visuals, and math into the core ecosystem.

## [Custom Effect Component Integration](Custom%20Effect%20Component%20Integration.md)

While the library provides a massive suite of built-in effects, you will inevitably need to create your own unique interaction payloads. Learn the architectural best practices for registering custom `EnchantmentEntityEffect` components to Minecraft while guaranteeing they remain fully compatible with Enchantment Core's dynamic configuration wrappers.

## [Custom Value Integration](Custom%20Value%20Integration.md)

If standard linear curves or polynomial math fall short, you can inject your own logic directly into the ecosystem. Learn how to create and register entirely new mathematical formulas or API-aware variables into the vanilla `LevelBasedValue` registry.

## [Custom Anchor Rendering](Custom%20Anchor%20Rendering.md)

The `SpellFieldAnchorEntity` is invisible by default, and its standard visual configuration only supports 2D sprites. Learn how to utilize the `AnchorRendererRegistry`'s delegation pipeline to bypass default rendering entirely, allowing you to attach complex 3D geometry (like spinning crystals) or bespoke shaders to your localized spell fields.

## [Dynamic Descriptions](Dynamic%20Descriptions.md)

Hardcoding numerical stats into localization files breaks whenever enchantments are rebalanced via datapacks or runtime configs. Learn how to tag mathematical curves with `enchantment_core:pointer`, rely on automatic load-time wiring into `enchantment_core:description_args`, and evaluate live values with `DynamicDescriptionParser` and `DynamicDescriptionFormatter` (including nested `ValueModifier`s and rich `StyleModifier`s).

## [Tooltip Formatting](Tooltip%20Formatting.md)

Vanilla Minecraft rigidly enforces how enchantment tooltips are displayed (`Name + Roman Numeral Level`). If you are building an RPG-styled progression system or a heavy magic overhaul, this default formatting often falls short. Learn how to use the `TooltipFormatterRegistry` to intercept, rewrite, and beautifully format enchantment tooltips to support custom lore and dynamic descriptions.