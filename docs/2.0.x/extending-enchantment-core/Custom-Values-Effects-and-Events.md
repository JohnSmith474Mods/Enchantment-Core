---
description: "Guide to extending Enchantment Core 2.0.x with custom LevelBasedValues, custom Effect Components (LevelBasedKeyProvider), SpellFieldEventDispatcher interceptors, tags, and entity state accessors."
---

# Custom Values, Effects & Events

This guide covers four common extension patterns for dependent mods: custom `LevelBasedValue` formulas, custom enchantment effect components that participate in `/enchantment_core import` and `export`, global **Spell Field event interception** (new in 2.0.0), and Enchantment Core's public tags and entity accessors.

---

## 1. Custom `LevelBasedValue` Integration

To make a custom `LevelBasedValue` formula fully live-configurable, pair your static formula with a `Configurable*` record backed by `ConfigReference<Float>` (or `ConfigReference<List<Float>>`), register both codecs with `BuiltInRegistries.ENCHANTMENT_LEVEL_BASED_VALUE_TYPE`, and bind them in `ValueImporterRegistry` and `ValueExporterRegistry`:

{% code title="ConfigurableSqrtValue.java" %}
```java
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import johnsmith.configoverhauled.api.data.ConfigDescription;
import johnsmith.configoverhauled.api.data.DynamicPropertyTypeRegistry;
import johnsmith.configoverhauled.api.property.Property;
import johnsmith.enchantmentcore.api.config.ConfigReference;
import net.minecraft.world.item.enchantment.LevelBasedValue;

public record ConfigurableSqrtValue(
    ConfigReference<Float> scaleConfig,
    float scaleFallback
) implements LevelBasedValue {

    public static final MapCodec<ConfigurableSqrtValue> CODEC = RecordCodecBuilder.mapCodec(instance ->
        instance.group(
            ConfigReference.CODEC.fieldOf("scale_config").forGetter(ConfigurableSqrtValue::scaleConfig),
            Codec.FLOAT.fieldOf("scale_fallback").forGetter(ConfigurableSqrtValue::scaleFallback)
        ).apply(instance, ConfigurableSqrtValue::new)
    );

    @Override
    public float calculate(int level) {
        ConfigDescription resolved = scaleConfig.resolve();
        Property<Float> prop = resolved.getOrCreate(DynamicPropertyTypeRegistry.FLOAT, scaleFallback);
        float scale = prop != null ? prop.get() : scaleFallback;
        return (float) (scale * Math.sqrt(Math.max(0, level)));
    }

    @Override
    public MapCodec<? extends LevelBasedValue> codec() {
        return CODEC;
    }
}
```
{% endcode %}

*(Want your custom formula to also display an interactive form and live curve preview inside the In-Game Editor Suite? Register it with [`DesignerRegistry.registerLevelBasedValue(...)`](Editor-and-Java-Datagen-API.md#registering-custom-levelbasedvalue-formulas).)*

---

## 2. Custom Effect Component Integration (`LevelBasedKeyProvider`)

When your mod adds custom enchantment effect components or Spell Field effects containing `LevelBasedValue` fields, implement **`LevelBasedKeyProvider`** (`johnsmith.enchantmentcore.api.registry.LevelBasedKeyProvider`) or register your JSON field names with `DataTransformerRegistry.registerEffectProperty(...)` so `/enchantment_core import` and `export` automatically discover and transform them:

{% code title="FrostShieldEffect.java" %}
```java
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import johnsmith.enchantmentcore.api.registry.LevelBasedKeyProvider;
import net.minecraft.world.item.enchantment.LevelBasedValue;

import java.util.Set;

public record FrostShieldEffect(
    LevelBasedValue absorptionAmount,
    LevelBasedValue chillDuration
) implements LevelBasedKeyProvider {

    public static final Set<String> LBV_KEYS = Set.of("absorption_amount", "chill_duration");

    public static final MapCodec<FrostShieldEffect> CODEC = RecordCodecBuilder.mapCodec(instance ->
        instance.group(
            LevelBasedValue.CODEC.fieldOf("absorption_amount").forGetter(FrostShieldEffect::absorptionAmount),
            LevelBasedValue.CODEC.fieldOf("chill_duration").forGetter(FrostShieldEffect::chillDuration)
        ).apply(instance, FrostShieldEffect::new)
    );

    @Override
    public Set<String> getLevelBasedKeys() {
        return LBV_KEYS;
    }
}
```
{% endcode %}

During common initialization, register those keys:

{% code title="MyModCommon.java" %}
```java
FrostShieldEffect.LBV_KEYS.forEach(DataTransformerRegistry::registerEffectProperty);
```
{% endcode %}

Because `EffectsTransformer` inspects `DataTransformerRegistry.getEffectProperties()` and verifies `isLevelBasedValueNode(node)`, both `"absorption_amount"` and `"chill_duration"` will automatically convert into configurable wrappers and `enchantment_core:pointer` nodes on import—and automatically populate `enchantment_core:description_args` for tooltips!

---

## 3. Intercepting Spell Fields (`SpellFieldEventDispatcher`)

New in **2.0.0**, `johnsmith.enchantmentcore.api.enchantment.spellfield.event.SpellFieldEventDispatcher` is a thread-safe (`CopyOnWriteArrayList`) global event bus allowing claim, party, PvP, or boss-resistance mods to cancel or attenuate Spell Fields without mixins.

### Three Interceptor Types

| Interceptor | Signature | Return Contract |
| :--- | :--- | :--- |
| `ApplyInterceptor` | `boolean onApply(ServerLevel level, int enchantmentLevel, EnchantedItemInUse context, Entity target, Vec3 epicenter)` | Return `false` to cancel the entire Spell Field before any effects run. |
| `EntityTargetInterceptor` | `float onEntityTarget(ServerLevel level, int enchantmentLevel, EnchantedItemInUse context, Entity target, Entity victim, float currentScalar)` | Return a modified scalar in `[0.0, 1.0]`. Returning `<= 0.0001F` excludes `victim` completely. |
| `BlockTargetInterceptor` | `float onBlockTarget(ServerLevel level, int enchantmentLevel, EnchantedItemInUse context, Entity target, BlockPos pos, float currentScalar)` | Return a modified scalar in `[0.0, 1.0]`. Returning `<= 0.0001F` protects the block at `pos`. |

### Example: Party Protection & Claim Guard

{% code title="ClaimProtectionBridge.java" %}
```java
import johnsmith.enchantmentcore.api.enchantment.spellfield.event.SpellFieldEventDispatcher;

public final class ClaimProtectionBridge {
    public static void register() {
        // 1. Protect party allies from hostile Spell Field entity effects
        SpellFieldEventDispatcher.registerEntityTargetInterceptor(
            (level, enchLevel, context, target, victim, scalar) -> {
                if (context.owner() != null && areInSameParty(context.owner(), victim)) {
                    return 0.0F; // Excluded (<= 0.0001F)
                }
                return scalar;
            }
        );

        // 2. Prevent block-modifying Spell Fields inside claimed chunks
        SpellFieldEventDispatcher.registerBlockTargetInterceptor(
            (level, enchLevel, context, target, pos, scalar) -> {
                if (isProtectedClaim(level, pos, context.owner())) {
                    return 0.0F; // Skip block
                }
                return scalar;
            }
        );
    }
}
```
{% endcode %}

---

## 4. Public Tags & Entity State Accessors

### Built-In Tags (`johnsmith.enchantmentcore.api.tag`)

| Class & Constant | Tag ID | Registry |
| :--- | :--- | :--- |
| `DamageTypes.IS_PHYSICAL_DAMAGE` | `#enchantment_core:is_physical_damage` | `Registries.DAMAGE_TYPE` |
| `DamageTypes.IS_MAGIC_DAMAGE` | `#enchantment_core:is_magic_damage` | `Registries.DAMAGE_TYPE` |
| `ItemTags.ENCHANTABLE_ALL_MELEE` | `#enchantment_core:enchantable/all_melee` | `Registries.ITEM` |
| `ItemTags.ENCHANTABLE_ALL_RANGED` | `#enchantment_core:enchantable/all_ranged` | `Registries.ITEM` |

### Entity State Accessors (`johnsmith.enchantmentcore.api.entity.accessor`)

Enchantment Core injects duck interfaces onto vanilla entities so dependent mods can inspect or adjust active enchantment runtime state without writing their own mixins:

* **`EntityStateAccessor`** (on `Entity`): `enchantment_core$getGravityMultiplier()` / `enchantment_core$setGravityMultiplier(double)`.
* **`FireDurationAccessor`** (on `Entity`): `enchantment_core$getFireDuration()` / `enchantment_core$setFireDuration(float seconds)`.
* **`LivingEntityStateAccessor`** (on `LivingEntity`): `enchantment_core$getActiveFluidWalkers()`.
* **`StreakStateAccessor`** (on `LivingEntity`): `enchantment_core$getStreakCount(String targetId)` / `enchantment_core$incrementStreak(String targetId, int maxStreak, int timeoutTicks)`.
* **`ProjectileStateAccessor`** (on `Projectile`, extends `EntityStateAccessor`): getters and setters for projectile drag, homing, ricochet bounces/retention, magnetic pull, shrapnel generations/spread/retention/triggers, and `isCalculated()`.
* **`ItemRenderStateAlphaAccessor`** (`api.client.render`, on `ItemStackRenderState`): `enchantment_core$getAlpha()` / `enchantment_core$setAlpha(float)` for client transparency rendering.
