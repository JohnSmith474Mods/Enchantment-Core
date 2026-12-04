---
description: "Transform static LevelBasedValue JSON nodes into dynamic configurable codecs during /enchantment_core import in 1.1.x."
---

# Value Importer Registry

The `ValueImporterRegistry` manages the forward transformation of static `LevelBasedValue` JSON nodes into dynamic, configuration-bound structures during the `/enchantment_core import` command phase.

If your mod introduces entirely custom `LevelBasedValue` formulas (e.g., `my_mod:sine_wave`) and you want those formulas to become configurable via `Config Overhauled`, you must register a custom importer.

## The Codec Importer

The most reliable way to register an importer is by using `ValueImporterRegistry.bindCodecs()`. This method takes your static formula's Codec, your dynamic formula's Codec, and a translation interface, automatically generating the JSON logic.

### Example: Making a Custom Math Curve Configurable

Assume you have a `SineWaveValue` (static) and a `ConfigurableSineWaveValue` (dynamic).

```java
import johnsmith.enchantmentcore.api.registry.ValueImporterRegistry;
import johnsmith.enchantmentcore.api.config.ConfigReference;
import johnsmith.configoverhauled.api.data.ConfigDescription;
import java.util.Optional;

public class MyModImporters {
    public static void init() {
        ValueImporterRegistry.register("my_mod:sine_wave", ValueImporterRegistry.bindCodecs(
            SineWaveValue.CODEC,
            ConfigurableSineWaveValue.CODEC,
            "my_mod:configurable_sine_wave",
            (source, modId, group, prefix) -> {
                // 'source' is the parsed static SineWaveValue object
                // We construct the new dynamic object, binding its parameters to config references

                ConfigReference amplitudeRef = new ConfigReference(
                    new ConfigDescription(modId, "enchantment", group, prefix + "_amplitude"),
                    Optional.empty()
                );

                return new ConfigurableSineWaveValue(amplitudeRef, source.getDefaultAmplitude());
            }
        ));
    }
}
```

Whenever the `import` command encounters a `"type": "my_mod:sine_wave"` JSON block, it will automatically execute your lambda, converting it to `"type": "my_mod:configurable_sine_wave"` and pointing its properties to your mod's config menu.

{% hint style="info" %}
Built-in wrapper codecs such as [`enchantment_core:pointer`](../../API%20Reference/Level%20Based%20Values.md#pointer) are handled recursively—their inner `value` is automatically imported while preserving the outer pointer `id` for [Dynamic Descriptions](../Advanced%20Implementations/Dynamic%20Descriptions.md).
{% endhint %}