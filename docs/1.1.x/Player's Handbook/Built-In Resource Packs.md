---
description: "Overview and activation behavior of the built-in datapacks shipped with Enchantment Core."
---

# Built-In Resource Packs

Enchantment Core ships with several built-in resource packs (datapacks) that utilize the mod's features. These can be managed via the standard Minecraft data pack menu when creating a world, or via global configuration.

## Configurable Default Enchantments

By default, vanilla Minecraft enchantments have hardcoded maximum levels, weights, and costs. This resource pack completely replaces the vanilla enchantments with functionally identical versions powered by Enchantment Core's data-driven configuration system.

When this pack is active, you will be able to freely edit the maximum levels, anvil costs, rarity weights, and supported items of every standard vanilla enchantment directly from the in-game `Enchantment` configuration menu.

### Activation Behavior

The default behavior of this pack is controlled by the `configurable_enchantment_resource_pack_activation_type` setting in your `General` configuration menu. It accepts three values:

* **`OPTIONAL`:** The pack is available in the data pack menu but must be manually enabled by the player or modpack creator.
* **`ACTIVE`:** The pack is enabled by default for all new worlds, but players can still choose to disable it.
* **`REQUIRED`:** The pack is forced to be active on all worlds and cannot be disabled.

## Enchantment Core Test Enchantments

This pack contains a collection of highly volatile, localized test enchantments used by the developers to debug the complex mathematics of the Spell Field API (e.g., chaotic orbits, logarithmic falloff explosions).

{% hint style="warning" %}
This pack is strictly for development and testing purposes. The enchantments within it lack proper localization (translation names) and are generally unbalanced and chaotic. It is highly recommended that normal players leave this pack **disabled**.
{% endhint %}