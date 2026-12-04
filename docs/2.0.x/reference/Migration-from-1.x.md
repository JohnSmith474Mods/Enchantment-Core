---
description: "Step-by-step migration guide for upgrading mods and data packs from Enchantment Core 1.0.x / 1.1.x to Enchantment Core 2.0.0 on Minecraft 26.1 (Java 25)."
---

# Migration Guide (1.x to 2.0)

Enchantment Core **2.0.0** targets **Minecraft 26.1+**, **Java 25**, and **[Config Overhauled 2.0.0](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/migration-from-1.x)**. This page lists every breaking change, removed feature, and recommended upgrade path from `1.0.x` / `1.1.x`.

---

## 1. Platform & Dependency Upgrades

| Requirement | 1.1.x | 2.0.0 |
| :--- | :--- | :--- |
| **Minecraft** | `1.21.x` | **`26.1+`** (unobfuscated across all loaders) |
| **Java** | Java 21 | **Java 25** |
| **Config Overhauled** | `1.x` | **`2.0.0`** (`>=2.0.0 <3.0.0`) |
| **Modrinth Artifact** | `maven.modrinth:enchantment-core:<ver>` | `maven.modrinth:enchantment-core:2.0.0+26.1-<fabric\|forge\|neoforge>` |

---

## 2. `ResourceLocation` → `net.minecraft.resources.Identifier`

In line with Minecraft 26.1, every Enchantment Core public API method, registry key, codec, and entity visual config that previously used `ResourceLocation` now uses **`net.minecraft.resources.Identifier`**:

* `EnchantmentCoreRegistries`, `EnchantmentCoreEntities`, `SpellFieldRegistrar`
* `DataTransformerRegistry`, `ValueImporterRegistry`, `ValueExporterRegistry`
* `AnchorRendererRegistry`, `AnchorVisualConfig`
* `EnchantmentTooltipFormatter#getId()` and `#getDescriptionKey(Identifier)`
* `DamageTypes`, `ItemTags`
* Replace `ResourceKey#location()` calls with `ResourceKey#identifier()`.

---

## 3. Breaking Change: `AnchorModelRenderer` Signature

Custom 3D Spell Field Anchor renderers must migrate to Minecraft 26.1's `EntityRenderState` + `SubmitNodeCollector` pipeline:

{% tabs %}
{% tab title="Before (1.1.x)" %}
```java
@Override
public void render(
    Entity entity,
    float entityYaw,
    float partialTicks,
    PoseStack poseStack,
    MultiBufferSource bufferSource,
    int packedLight
) {
    // Immediate bufferSource rendering
}
```
{% endtab %}

{% tab title="After (2.0.0)" %}
```java
@Override
public void submit(
    SpellFieldAnchorRenderState state,
    PoseStack poseStack,
    SubmitNodeCollector nodeCollector,
    @Nullable CameraRenderState cameraRenderState
) {
    // Read extracted fields from state (visualScale, visualTint, ageInTicks, etc.)
    // and submit geometry via nodeCollector.submitCustomGeometry(...)
}
```
{% endtab %}
{% endtabs %}

See [Custom Anchor Rendering](../developer-guides/Custom-Anchor-Rendering.md) for a full working example and the `cameraRenderState == null` safety note.

---

## 4. Breaking Change: CLI Commands

### `/enchantment_core import` and `export` Require `TransformationScope`

| Command | Before (1.1.x) | After (2.0.0) |
| :--- | :--- | :--- |
| Import pointers only | *(not supported)* | `/enchantment_core import <source_ns> pointer` |
| Import configurable only | `/enchantment_core import <source_ns> <target_ns>` | `/enchantment_core import <source_ns> configurable <target_ns> [<target_config_id>]` |
| Import both | *(manual)* | `/enchantment_core import <source_ns> full <target_ns> [<target_config_id>]` |
| Export | `/enchantment_core export <source_ns>` | `/enchantment_core export <source_ns> <configurable\|pointer\|full>` |

### Removed Command: `/enchantment_core generate_description_keys`

`/enchantment_core generate_description_keys` has been removed across all loaders. Use the interactive **[Description Builder](../in-game-editor-suite/Description-Builder.md)** (`/enchantment_core describe <namespace> <enchantment>`) and **Save (`Ctrl + S`)** to merge verified translation keys directly into `enchantment_core/export/<namespace>/description_keys.json`.

---

## 5. Configuration & Sub-Config Changes (Config Overhauled 2.0.0)

* **Split into 4 Sub-Configs:** Settings are now organized into `main`, `enchantments`, `debug`, and `orphans` containers instead of a single flat config file.
  * Dynamic vanilla enchantments now live in `saves/<world>/serverconfig/enchantment_core/enchantments-level.toml` (`config_id: "enchantments"`).
  * `DebugTooltipFormatter` and `SpellFieldDebugRenderer` moved to `config/enchantment_core/debug-client.toml` (`config_id: "debug"`).
  * Adopted orphans moved to `saves/<world>/serverconfig/enchantment_core/orphans-level.toml` (`config_id: "orphans"`).
* **Removed Config Property:** `base_enchantability` has been removed from `Config`.
* **New Sub-Groups on Import:** `/enchantment_core import` now places `anvil_cost`, `min_cost`, and `max_cost` under `<enchantment>.cost` (`FieldWrapperTransformer.SUBGROUP_COST`), and `supported_items`, `primary_items`, and `slots` under `<enchantment>.applicability` (`FieldWrapperTransformer.SUBGROUP_APPLICABILITY`).
* **Sub-Config Routing for Dependent Mods:** If your mod moves its dynamic enchantments into a sub-config (e.g., `"enchantments"`), register it during common init:
  ```java
  ValueImporterRegistry.registerTargetConfigId("my_mod", "enchantments");
  ```
* **Property Mirroring:** `main.general.combat_rules.protection_numerator` and `protection_denominator` are now `MirrorableProperty<Float>` instances—dependent mods can mirror them via Config Overhauled 2.0 instead of duplicating settings.

---

## 6. Deferred Entity Registration (`EnchantmentCoreEntities`)

`EnchantmentCoreEntities.SPELL_FIELD_ANCHOR` is now non-final and populated lazily during each loader's registration phase, and `EnchantmentCoreEntities.getEntities()` now returns `Map<String, Supplier<EntityType<?>>>` instead of eager `EntityType<?>` instances so `BuiltInRegistries` is never mutated during class loading.

---

## 7. Tooltip Formatter Upgrades (Backwards-Compatible Enhancements)

Existing `EnchantmentTooltipFormatter` implementations remain compatible, with optional 2.0.0 upgrades that unlock full Description Builder integration:

* **`DefaultTooltipFormatter` Runs at `Integer.MIN_VALUE`:** Your mod's custom formatter automatically takes priority over Enchantment Core's built-in default formatter without any priority changes, as long as your `getPriority()` is higher than `Integer.MIN_VALUE`.
* **Unified `ContextStyle`:** Replace separate `getContextStyleModifiers()` + metadata overrides with a single `getContextStyles()` returning `List<ContextStyle>` (built with `ModifierMetadata.style(...).icon(() -> Items.FOO).build()`).
* **Introspection & Live Previews:** Override `getId()`, `getDisplayName()`, and `formatPreview(...)` so pack authors can select your formatter inside `/enchantment_core describe`.

---

## 8. Opt-In 2.0.0 Features Worth Adopting

* **In-Game Editor Support:** Register your custom effect components, conditions, Spell Field effects/shapes/scaling functions, and `LevelBasedValue` curves in [`DesignerRegistry`](../extending-enchantment-core/Editor-and-Java-Datagen-API.md#registering-custom-inspectors-designerregistry) and constant classes in [`JavaDatagenRegistry`](../extending-enchantment-core/Editor-and-Java-Datagen-API.md#extending-java-datagen-export-javadatagenregistry).
* **Spell Field Interception:** Replace any custom mixins targeting Spell Fields with [`SpellFieldEventDispatcher`](../extending-enchantment-core/Custom-Values-Effects-and-Events.md#3-intercepting-spell-fields-spellfieldeventdispatcher).
* **Volume-Sampled Entity Summoning:** `enchantment_core:summon_entity` now works inside `volume_effects` with an optional `distribution` (`ProbabilityDistribution`), in addition to `entity_effects`.
