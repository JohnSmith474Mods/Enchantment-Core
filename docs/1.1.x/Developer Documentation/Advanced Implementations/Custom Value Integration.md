---
description: "Register custom LevelBasedValue codecs into Minecraft and connect them to Enchantment Core's import/export pipeline."
---

# Custom Value Integration

If you need to introduce entirely new mathematical formulas or specialized configuration-aware logic (e.g., retrieving a value from a completely different mod's API), you can register custom `LevelBasedValue` codecs.

Because `LevelBasedValue` is a native Vanilla Minecraft concept, you register your custom implementations directly into `BuiltInRegistries.ENCHANTMENT_LEVEL_BASED_VALUE_TYPE`.

## Example Registration

Assume you have written a custom `SineWaveValue` record that implements `LevelBasedValue`.

```java
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

public class MyModValueRegistry {

    public static void initialize() {
        Registry.register(
            BuiltInRegistries.ENCHANTMENT_LEVEL_BASED_VALUE_TYPE,
            ResourceLocation.fromNamespaceAndPath("my_mod", "sine_wave"),
            SineWaveValue.CODEC
        );
    }
}
```

## Import/Export Integration

If your custom `LevelBasedValue` represents a static mathematical curve, and you want to allow players to configure its parameters dynamically via `Config Overhauled`, you must also pair it with a configurable equivalent codec.

Refer to the guides for the [Value Importer Registry](../Registries%20&%20API%20Integration/Value%20Importer%20Registry.md) and [Value Exporter Registry](../Registries%20&%20API%20Integration/Value%20Exporter%20Registry.md) to learn how to create dynamic equivalents that support the in-game datapack `/enchantment_core` transformation commands.