---
description: "Register effect properties, exclusions, and custom JSON transformers for /enchantment_core import and export in 1.1.x."
---

# Data Transformer Registry

The `DataTransformerRegistry` (`johnsmith.enchantmentcore.api.registry.DataTransformerRegistry`) is the centralized engine that manages the bidirectional transformation of enchantment JSON data. When you run the `/enchantment_core import` or `export` commands, this registry dictates which JSON properties are dynamically wrapped and which are ignored.

If your mod introduces custom enchantment effects containing `LevelBasedValue` parameters, those JSON keys **must** be registered here so the import command knows to wrap them.

{% hint style="info" %}
During both `import` and `export`, the built-in `EffectsTransformer` automatically strips any root `enchantment_core:description_args` block from `effects`, since `EnchantmentCodecMixin` dynamically re-wires it from [`enchantment_core:pointer`](../../API%20Reference/Level%20Based%20Values.md#pointer) markers at load time.
{% endhint %}

## Best Practices for Property Registration

While you can technically call `DataTransformerRegistry.registerEffectProperty("my_key")` anywhere during initialization, doing so loosely leads to disorganized code and missing keys.

{% hint style="success" %}
**Recommended Best Practice:** Couple your transformer registrations directly to your Effect Component registration. By defining a `LevelBasedKeyProvider` inside your custom effect record and processing it via a helper method during registry initialization, you ensure that every `LevelBasedValue` you define is automatically tracked by the transformer.

For a complete code example of this architecture, see the [Custom Effect Component Integration](../Advanced%20Implementations/Custom%20Effect%20Component%20Integration.md) guide.
{% endhint %}

## Exclusions

Sometimes you have JSON structures that coincidentally share names with registered effect properties, or complex vanilla effects that crash if forced into dynamic `LevelBasedValue` configurations (e.g., effects utilizing restricted `FloatProvider`s).

### Type Exclusions

Bypass transformation for an entire effect component based on its `type` identifier. This prevents the DataFixerUpper from crashing if a component uses strict primitive parsing instead of flexible codecs.

```java
// Prevents any properties inside "minecraft:play_sound" from being dynamically wrapped
DataTransformerRegistry.registerTypeExclusion("minecraft:play_sound");
```

### Structural Exclusions

Bypass transformation for a specific JSON structural node, isolating it during recursive tree traversal. This prevents the transformer from entering specific arrays or objects where key names might overlap with effect keys.

```java
// Prevents the transformer from entering any "requirements" JSON object arrays
DataTransformerRegistry.registerStructuralExclusion("requirements");
```

## Custom Transformers

For extreme edge-cases where standard primitive wrapping is insufficient (e.g., composite objects like minimum/maximum costs), you can register a custom `Transformer` implementation to execute bespoke JSON mutation logic during the import/export phases.

```java
DataTransformerRegistry.registerTransformer(new DataTransformerRegistry.Transformer() {
    @Override
    public void applyImport(JsonObject root, String targetNamespace, String enchantmentName) {
        // Custom JSON wrapping logic
    }

    @Override
    public void applyExport(JsonObject root) {
        // Custom JSON flattening logic
    }
});
```