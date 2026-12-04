---
description: "Flatten dynamic configurable LevelBasedValue codecs back into static vanilla JSON during /enchantment_core export in 1.1.x."
---

# Value Exporter Registry

The `ValueExporterRegistry` is the inverse of the Importer Registry. It manages the reverse transformation of dynamic, configurable `LevelBasedValue` objects back into standard, static vanilla JSON structures during the `/enchantment_core export` command phase.

If you registered a dynamic value codec (e.g., `my_mod:configurable_sine_wave`), you must provide an exporter so modpack creators can safely strip your configurations out and flatten the datapack.

## The Codec Exporter

Like the importer, you utilize `ValueExporterRegistry.bindCodecs()` to bridge the dynamic and static states seamlessly.

### Example: Flattening a Custom Configurable Curve

```java
import johnsmith.enchantmentcore.api.registry.ValueExporterRegistry;

public class MyModExporters {
    public static void init() {
        ValueExporterRegistry.register("my_mod:configurable_sine_wave", ValueExporterRegistry.bindCodecs(
            ConfigurableSineWaveValue.CODEC,
            SineWaveValue.CODEC,
            "my_mod:sine_wave",
            (source) -> {
                // 'source' is the dynamically configured object.
                // We extract its hardcoded default/fallback properties to construct a static version.

                return new SineWaveValue(source.getDefaultAmplitude());
            }
        ));
    }
}
```

When the `export` command runs, any `"type": "my_mod:configurable_sine_wave"` blocks will be cleanly reverted to `"type": "my_mod:sine_wave"` using the fallback defaults defined within the config wrappers.

{% hint style="info" %}
Built-in wrapper codecs such as [`enchantment_core:pointer`](../../API%20Reference/Level%20Based%20Values.md#pointer) are handled recursively—their inner `value` is flattened back to its static form while preserving the pointer `id`.
{% endhint %}