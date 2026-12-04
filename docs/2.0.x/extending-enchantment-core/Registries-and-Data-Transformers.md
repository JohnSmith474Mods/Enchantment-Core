---
description: "Guide to Enchantment Core 2.0.x thread-safe registries: DataTransformerRegistry, ValueImporterRegistry, ValueExporterRegistry, EnchantmentCoreRegistries, and SpellFieldRegistrar."
---

# Registries & Data Transformers

All transformation and extension registries in `johnsmith.enchantmentcore.api.registry` are **thread-safe** in 2.0.0 (`ConcurrentHashMap`, `CopyOnWriteArrayList`, `ThreadLocal`) and accept `net.minecraft.resources.Identifier` overloads alongside string IDs.

---

## `DataTransformerRegistry`

Drives `/enchantment_core import` and `/enchantment_core export`. Built-in transformers automatically handle:

* **Top-level fields (`FieldWrapperTransformer`):**
  * `max_level`, `weight` → `<enchantment>` group
  * `anvil_cost` → `<enchantment>.cost` (`FieldWrapperTransformer.SUBGROUP_COST`)
  * `supported_items`, `primary_items`, `slots` → `<enchantment>.applicability` (`FieldWrapperTransformer.SUBGROUP_APPLICABILITY`)
* **Cost ranges (`CostTransformer`):** `min_cost` and `max_cost` → `<enchantment>.cost` (`<key>_base`, `<key>_per_level`).
* **Effects (`EffectsTransformer`):** Recursively traverses `effects`, strips auto-generated `enchantment_core:description_args`, respects exclusions, disambiguates duplicate LBV keys (`key`, `key_2`, `key_3`, …), converts configurable values when `scope.includesConfigurable()`, and wraps in `enchantment_core:pointer` when `scope.includesPointer()`.

### Registering Custom Transformers, Effect Keys & Exclusions

{% code title="MyModCommon.java" %}
```java
import com.google.gson.JsonObject;
import johnsmith.enchantmentcore.api.registry.DataTransformerRegistry;
import johnsmith.enchantmentcore.api.registry.TransformationScope;
import net.minecraft.resources.Identifier;

public final class MyModCommon {
    public static void registerTransformers() {
        // 1. Register additional LevelBasedValue JSON property names (if not using LevelBasedKeyProvider)
        DataTransformerRegistry.registerEffectProperty("mana_cost");

        // 2. Exclude custom effect types or structural keys from import/export
        DataTransformerRegistry.registerTypeExclusion(
            Identifier.fromNamespaceAndPath("my_mod", "cosmetic_flare")
        );
        DataTransformerRegistry.registerStructuralExclusion("internal_metadata");

        // 3. Register a custom top-level field wrapper using Config Overhauled 2.0 sub-groups
        DataTransformerRegistry.register(
            new DataTransformerRegistry.FieldWrapperTransformer(
                "my_custom_cap",
                DataTransformerRegistry.SUBGROUP_COST,
                "custom_cap"
            )
        );

        // 4. Or implement DataTransformerRegistry.Transformer directly with scope awareness
        DataTransformerRegistry.register(new DataTransformerRegistry.Transformer() {
            @Override
            public void applyImport(JsonObject root, String targetNamespace, String name) {
                applyImport(root, targetNamespace, name, TransformationScope.FULL);
            }

            @Override
            public void applyImport(JsonObject root, String targetNamespace, String name, TransformationScope scope) {
                if (!scope.includesConfigurable()) return;
                // Custom scoped import logic
            }

            @Override
            public void applyExport(JsonObject root) {
                applyExport(root, TransformationScope.FULL);
            }

            @Override
            public void applyExport(JsonObject root, TransformationScope scope) {
                if (!scope.includesConfigurable()) return;
                // Custom scoped export logic
            }
        });
    }
}
```
{% endcode %}

---

## `ValueImporterRegistry`

Converts static `LevelBasedValue` JSON nodes into their live-configurable counterparts during `/enchantment_core import` (when `scope.includesConfigurable()` is `true`).

### Built-In Importers

| Source Type | Imported Result |
| :--- | :--- |
| `minecraft:constant` *(or raw float)* | `enchantment_core:configurable_constant` |
| `minecraft:linear` | `enchantment_core:configurable_linear` |
| `minecraft:levels_squared` | `enchantment_core:configurable_levels_squared` |
| `minecraft:clamped` | `enchantment_core:configurable_clamped` (recursively imports `value`) |
| `minecraft:fraction` | Recursively imports `numerator` and `denominator` |
| `minecraft:lookup` | Recursively imports `fallback` |
| `enchantment_core:negative` / `negate` | Recursively imports `value` |
| `enchantment_core:probabilistic` | Recursively imports `chance` |
| `enchantment_core:pointer` | Recursively imports inner `value` |
| `enchantment_core:diminishing_returns` | `enchantment_core:configurable_diminishing_returns` |
| `enchantment_core:polynomial` | `enchantment_core:configurable_polynomial` |

### Sub-Config Targeting & Custom Importers

{% code title="MyValueRegistration.java" %}
```java
import johnsmith.enchantmentcore.api.registry.ValueImporterRegistry;
import net.minecraft.resources.Identifier;

// Route all imports targeting "my_mod" into its "enchantments" sub-config
ValueImporterRegistry.registerTargetConfigId("my_mod", "enchantments");

// Register a custom static -> configurable LevelBasedValue importer via typed codecs
ValueImporterRegistry.bindCodecs(
    MyCurveValue.CODEC,
    ConfigurableMyCurveValue.CODEC,
    Identifier.fromNamespaceAndPath("my_mod", "my_curve"),
    (source, targetNs, enchantmentName, propertyName) -> {
        String configId = ValueImporterRegistry.resolveConfigId(targetNs);
        return ConfigurableMyCurveValue.fromStatic(source, targetNs, configId, enchantmentName, propertyName);
    }
);
```
{% endcode %}

For raw JSON importers, use `ValueImporterRegistry.buildConfigObject(targetNamespace, configId, enchantmentName, propertyName)`—it automatically emits the Config Overhauled 2.0 `config_id` key whenever `configId` is non-null and not `"main"`.

---

## `ValueExporterRegistry`

Mirrors `ValueImporterRegistry`, recursively stripping configurable wrappers and/or `enchantment_core:pointer` wrappers according to the active `TransformationScope` (`exportLevelBasedValue(JsonElement, TransformationScope)`).

{% code title="MyValueExporterRegistration.java" %}
```java
import johnsmith.enchantmentcore.api.registry.ValueExporterRegistry;
import net.minecraft.resources.Identifier;

ValueExporterRegistry.bindCodecs(
    ConfigurableMyCurveValue.CODEC,
    MyCurveValue.CODEC,
    Identifier.fromNamespaceAndPath("my_mod", "configurable_my_curve"),
    ConfigurableMyCurveValue::toStaticFallback
);
```
{% endcode %}

---

## Custom Spell Field Registries (`EnchantmentCoreRegistries`)

Enchantment Core defines three custom `BuiltInRegistries` entries (`ResourceKey<Registry<MapCodec<? extends ...>>>`):

| `ResourceKey` Constant | Registry ID | Element Supertype |
| :--- | :--- | :--- |
| `EnchantmentCoreRegistries.DISTANCE_SCALING_FUNCTION_KEY` | `enchantment_core:distance_scaling_function` | `MapCodec<? extends DistanceScalingFunction>` |
| `EnchantmentCoreRegistries.SPELL_FIELD_SHAPE_KEY` | `enchantment_core:spell_field_shape` | `MapCodec<? extends SpellFieldShape>` |
| `EnchantmentCoreRegistries.SPELL_FIELD_EFFECT_KEY` | `enchantment_core:spell_field_effect` | `MapCodec<? extends SpellFieldEffect>` |

Register third-party Spell Field shapes, distance scaling functions, or effects on each loader using its native registry hook (and register any custom `LevelBasedValue` JSON keys via `DataTransformerRegistry.registerEffectProperty(...)` if they aren't standard vanilla keys):

{% tabs %}
{% tab title="Fabric" %}
{% code title="MyModFabric.java" %}
```java
import johnsmith.enchantmentcore.api.registry.EnchantmentCoreRegistries;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

public final class MyModFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(
            EnchantmentCoreRegistries.SPELL_FIELD_EFFECTS.get(),
            Identifier.fromNamespaceAndPath("my_mod", "freeze_entity"),
            FreezeEntityEffect.CODEC
        );
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="Forge" %}
{% code title="MyModForge.java" %}
```java
import johnsmith.enchantmentcore.api.registry.EnchantmentCoreRegistries;
import net.minecraft.resources.Identifier;
import net.minecraftforge.registries.RegisterEvent;

public final class MyModForge {
    public static void onRegister(RegisterEvent event) {
        event.register(
            EnchantmentCoreRegistries.SPELL_FIELD_EFFECT_KEY,
            helper -> helper.register(
                Identifier.fromNamespaceAndPath("my_mod", "freeze_entity"),
                FreezeEntityEffect.CODEC
            )
        );
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="NeoForge" %}
{% code title="MyModNeoForge.java" %}
```java
import johnsmith.enchantmentcore.api.registry.EnchantmentCoreRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class MyModNeoForge {
    public static void onRegister(RegisterEvent event) {
        if (event.getRegistryKey().equals(EnchantmentCoreRegistries.SPELL_FIELD_EFFECT_KEY)) {
            Registry.register(
                EnchantmentCoreRegistries.SPELL_FIELD_EFFECTS.get(),
                Identifier.fromNamespaceAndPath("my_mod", "freeze_entity"),
                FreezeEntityEffect.CODEC
            );
        }
    }
}
```
{% endcode %}
{% endtab %}
{% endtabs %}
