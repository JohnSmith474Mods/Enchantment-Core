---
description: "Complete public API package map and class/method reference for Enchantment Core 2.0.x (johnsmith.enchantmentcore.api.*)."
---

# API Reference

Concise package map and public contract index for **Enchantment Core 2.0.x** (`johnsmith.enchantmentcore.api.*`). All registries listed below are thread-safe and safe for parallel mod initialization across Fabric, Forge, and NeoForge.

---

## Package Overview

| Package | Side | Purpose |
| :--- | :--- | :--- |
| `api.config` (+ `.data`, `.wrapper`) | Common | `ConfigReference`, `ConfigurableEnchantmentDefinition`, `ItemOrItems`, `PackInclusionType`, `ModLoadEvaluator`, `OrphanHandler` |
| `api.registry` | Common | `EnchantmentCoreRegistries`, `EnchantmentEffectComponents`, `EnchantmentValueRegistry`, `EnchantmentCoreEntities`, `SpellFieldRegistrar`, `TransformationScope`, `DataTransformerRegistry`, `ValueImporterRegistry`, `ValueExporterRegistry`, `LevelBasedKeyProvider` |
| `api.enchantment` (+ `.effect`, `.value`, `.spellfield`) | Common | `HealingType`, 12 `LevelBasedValue` classes, 22 effect classes, `SpellFieldComponent`, volumes, topologies, scaling functions, shapes, 31 Spell Field effects, `SpellFieldAnchorEntity`, `SpellFieldEventDispatcher` |
| `api.entity` (+ `.accessor`) | Common | `SpellFieldAnchor` and entity/projectile/streak/fire-duration state accessors |
| `api.tooltip` (+ `.formatting`) | Common / Client | `DynamicDescriptionParser`, `DynamicDescriptionFormatter`, `EnchantmentTooltipFormatter`, `TooltipFormatterRegistry`, `ValueModifier`, `StyleModifier` |
| `api.tag` | Common | `DamageTypes` (`IS_PHYSICAL_DAMAGE`, `IS_MAGIC_DAMAGE`), `ItemTags` (`ENCHANTABLE_ALL_MELEE`, `ENCHANTABLE_ALL_RANGED`) |
| `api.util` | Common | `RomanNumeralConverter`, `TooltipLineWrapper` |
| `api.client.designer` | Client Only | `DesignerRegistry`, `NodeEditorSpec`, `InspectorFormBuilder`, `ChildNodeSpec`, `EffectComponentKind`, `EditorIcon`, `EditorContext`, `DesignerCategory`, `DesignerSuggestion`, `ValidationSeverity`, `JavaDatagenRegistry`, `JavaEmitContext` |
| `api.client.gui` | Client Only | `EnchantmentCoreWidgets` (global Config Overhauled 2.0 widget factory registration) |
| `api.client.render` | Client Only | `AnchorRendererRegistry`, `AnchorModelRenderer`, `ItemRenderStateAlphaAccessor` |

---

## `api.registry`

### `EnchantmentCoreRegistries`
* `DISTANCE_SCALING_FUNCTION_KEY`, `SPELL_FIELD_SHAPE_KEY`, `SPELL_FIELD_EFFECT_KEY` (`ResourceKey<Registry<MapCodec<? extends ...>>>`)
* `DISTANCE_SCALING_FUNCTIONS`, `SPELL_FIELD_SHAPES`, `SPELL_FIELD_EFFECTS` (lazy `Supplier<Registry<...>>`)
* `getDistanceScalingFunctionCodec()`, `getSpellFieldShapeCodec()`, `getSpellFieldEntityEffectCodec()`, `getSpellFieldBlockEffectCodec()`, `getSpellFieldVolumeEffectCodec()`, `getSpellFieldVisualEffectCodec()`

### `TransformationScope`
* Enum constants: `CONFIGURABLE("configurable")`, `POINTER("pointer")`, `FULL("full")`
* Methods: `includesConfigurable()`, `includesPointer()`, `getSerializedName()`, `static fromString(String)`

### `DataTransformerRegistry`
* `register(Transformer)`, `registerEffectProperty(String)`
* `registerTypeExclusion(String | Identifier)`, `registerTypeExclusions(...)`, `registerDynamicTypeExclusions(Supplier<Collection<String>>)`
* `registerStructuralExclusion(String)`, `registerStructuralExclusions(...)`, `registerDynamicStructuralExclusions(Supplier<Collection<String>>)`
* `isLevelBasedValueNode(JsonElement)`, `flattenExportedConstants(JsonElement[, TransformationScope])`
* Built-in helpers: `FieldWrapperTransformer(key[, subGroup], propertyName)` (`SUBGROUP_COST = "cost"`, `SUBGROUP_APPLICABILITY = "applicability"`), `CostTransformer(key[, subGroup])`

### `ValueImporterRegistry` & `ValueExporterRegistry`
* `ValueImporterRegistry`:
  * `register(Identifier | String, ValueImporter)`, `get(Identifier | String)`, `bindCodecs(sourceCodec, targetCodec, Identifier | String, CodecImporter)`
  * `registerTargetConfigId(String modId, @Nullable String configId)`
  * `withTargetConfigId(@Nullable String configId, Runnable | Supplier<T>)`
  * `resolveConfigId(String targetNamespace)`
  * `buildConfigObject(String targetNamespace, @Nullable String configId, String enchantmentName, String propertyName)`
  * `importLevelBasedValue(JsonElement, String targetNamespace[, @Nullable String configId], String enchantmentName, String propertyName)`
* `ValueExporterRegistry`:
  * `register(Identifier | String, ValueExporter)`, `get(Identifier | String)`, `bindCodecs(sourceCodec, targetCodec, Identifier | String, CodecExporter)`
  * `exportLevelBasedValue(JsonElement[, TransformationScope])`

### `EnchantmentEffectComponents`, `EnchantmentValueRegistry`, `EnchantmentCoreEntities`, `SpellFieldRegistrar`
* `EnchantmentEffectComponents`: `getEntityEffectTypes()`, `getLocationBasedEffectTypes()`, `getEffectComponentTypes()`, `getItemDataComponentTypes()`, plus `DESCRIPTION_ARGS`, `STORED_SMELTING_XP`, and all effect constants.
* `EnchantmentValueRegistry`: `getValues()` → `Map<String, MapCodec<? extends LevelBasedValue>>`.
* `EnchantmentCoreEntities`: `SPELL_FIELD_ANCHOR` (`EntityType<SpellFieldAnchorEntity>`), `getEntities()` → `Map<String, Supplier<EntityType<?>>>`.
* `SpellFieldRegistrar`: `registerFunctions(BiConsumer<Identifier, MapCodec<? extends DistanceScalingFunction>>)`, `registerShapes(...)`, `registerEffects(...)`.
* `LevelBasedKeyProvider`: `@FunctionalInterface` — `Set<String> getLevelBasedKeys()`.

---

## `api.config`

| Type | Key Members |
| :--- | :--- |
| `ConfigReference` | `record ConfigReference(ConfigDescription target, Optional<ConfigDescription> fallback)` — `CODEC`, `resolve()` |
| `PackInclusionType` | Enum `OPTIONAL`, `ACTIVE`, `REQUIRED` (`StringRepresentable`, `CODEC`) |
| `ModLoadEvaluator` | `boolean isLoaded(String modId)` + `Provider.get()` / `set(...)` |
| `OrphanHandler` | `ConfigDescription adopt(ConfigDescription orphan)` + `Provider.get()` / `set(...)` |
| `data.ItemOrItems` | Sum-type of `Item` or `TagKey<Item>` (`CODEC`) |
| `ConfigurableEnchantmentDefinition` | Duck interface injected onto `Enchantment` providing live wrapper access |

---

## `api.tooltip` & `api.tooltip.formatting`

### `TooltipFormatterRegistry`
* `registerFormatter(EnchantmentTooltipFormatter)`
* `getFormatters()` → unmodifiable priority-sorted snapshot
* `getFormatted(Holder<Enchantment>, int level, ItemStack)` → `List<Component>`

### `EnchantmentTooltipFormatter`
* `int getPriority()`, `boolean isEnabled()`
* `Optional<List<Component>> format(Holder<Enchantment>, int level, ItemStack)`
* `default Identifier getId()`, `default Component getDisplayName()`
* `default String getDescriptionKey(Identifier | Holder<Enchantment>)`
* `default List<ContextStyle> getContextStyles()` (`record ContextStyle(StyleModifier modifier, ModifierMetadata metadata)`)
* `default List<Component> formatPreview(Holder<Enchantment>, int level, ItemStack, String rawOverride)`

### `DynamicDescriptionParser` & `DynamicDescriptionFormatter`
* `DynamicDescriptionParser`:
  * `parse(String raw, Enchantment, int level)`, `formatNumber(float)`
  * `findMissingPointers(String raw, Map<String, LevelBasedValue> args)` → ordered deduplicated missing keys
  * `validate(String raw, Map<String, LevelBasedValue> args, ...)` → `List<Diagnostic>` (`DiagnosticSeverity.WARNING | ERROR`)
* `DynamicDescriptionFormatter`:
  * `registerValueModifier(ModifierMetadata | String, ValueModifier)`
  * `registerStyleModifier(ModifierMetadata | String, StyleModifier)`
  * `ModifierMetadata.value(name)` / `.style(name)` fluent `Builder` (`.syntax(...)`, `.description(...)`, `.requiresArgument(...)`, `.snippet(String, int)`, `.icon(@Nullable ItemLike)`, `.build()`)
  * `format(String parsed, Style baseStyle[, Map<String, StyleModifier> contextStyles])`
  * `wrapRich(Component formatted, int lineLength, int indentSpaces)`
  * Snapshot getters: `getValueModifiers()`, `getGlobalStyleModifiers()`, `getValueModifierMetadata()`, `getGlobalStyleModifierMetadata()`
* `ValueModifier`: `String apply(String arg, float value)`
* `StyleModifier`: `Style apply(Style currentStyle, String arg)`

---

## `api.enchantment.spellfield.event`

### `SpellFieldEventDispatcher`
* `registerApplyInterceptor(ApplyInterceptor)` — `boolean onApply(ServerLevel, int, EnchantedItemInUse, Entity, Vec3)`
* `registerEntityTargetInterceptor(EntityTargetInterceptor)` — `float onEntityTarget(ServerLevel, int, EnchantedItemInUse, Entity, Entity, float)`
* `registerBlockTargetInterceptor(BlockTargetInterceptor)` — `float onBlockTarget(ServerLevel, int, EnchantedItemInUse, Entity, BlockPos, float)`

---

## `api.client.designer` *(Client Only)*

* **`DesignerRegistry`:** `registerEffectComponent(id, kind, spec)`, `registerEntityEffect`, `registerLocationEffect`, `registerValueEffect`, `registerCondition`, `registerSpellFieldEffect(id, Set<SpellFieldTarget>, spec)`, `registerSpellFieldShape`, `registerScalingFunction`, `registerLevelBasedValue(id, spec[, LevelBasedValueEvaluator])`, plus lookup and `all*()` snapshot map getters.
* **`NodeEditorSpec`:** Fluent `NodeEditorSpec.builder(name)` (`.description`, `.icon`, `.category`, `.defaultJson`, `.summary`, `.children`, `.editor`, `.build`).
* **`InspectorFormBuilder`:** `section`, `infoBox`, `customBlock`, `textField`, `registryPicker`, `enumDropdown`, `boolToggle`, `boundedInt`, `numberField`, `previewSlider`, `stringList`, `levelBasedValue`, `floatProvider`, `spatialVector`, `requirements`, `childCardList`, `actionButton`.
* **`EditorContext`:** `font()`, `registryAccess()`, `nodePath()`, `element()`, `asObject()`, `maxLevel()`, `targetId()`, `existingPointerIds()`, `commit`, `commitLive`, `replaceNodeElement`, `navigateToPath`, `drillDown`, `navigateUp`, `validationError`, `showStatus`, `openTextModal`, `openStringListModal`, `openJsonModal`, `openDropdown`.
* **`EditorIcon`:** `ofItem(ItemLike)`, `ofItemStack(Supplier<ItemStack>)`, `ofItemTag(TagKey<Item>)`, `ofTexture(Identifier)`, `ofRenderable(Supplier<RenderableIcon>)`.
* **`JavaDatagenRegistry` & `JavaEmitContext`:** `registerEmitter(Class<T>, JavaCodeEmitter<T>)`, `registerConstantClass(Class<?>)`, `registerConstantClasses(Class<?>...)`, `getEmitter`, `allEmitters`, `getConstantClasses`.

---

## `api.client.render` & `api.client.gui` *(Client Only)*

* **`AnchorRendererRegistry`:** `register(Identifier, AnchorModelRenderer)`, `get(@Nullable Identifier)`, `getRegisteredIds()`
* **`AnchorModelRenderer`:** `void submit(SpellFieldAnchorRenderState state, PoseStack poseStack, SubmitNodeCollector nodeCollector, @Nullable CameraRenderState cameraRenderState)`
* **`ItemRenderStateAlphaAccessor`:** `enchantment_core$setAlpha(float)`, `enchantment_core$getAlpha()`
* **`EnchantmentCoreWidgets`:** `registerGlobal()`, `register(ConfigScreen)`, `register(WidgetRegistry)`, `getWidgetFactories()`, `getWidgetFactory(Class)`

---

## `api.util`, `api.tag` & `api.entity`

* **`RomanNumeralConverter`:** `toRoman(int)` (`1–3999`), `parse(String)` (`-1` if invalid)
* **`TooltipLineWrapper`:** `wrap(Component, int[, int nestingDepth])`
* **`DamageTypes`:** `IS_PHYSICAL_DAMAGE`, `IS_MAGIC_DAMAGE`
* **`ItemTags`:** `ENCHANTABLE_ALL_MELEE`, `ENCHANTABLE_ALL_RANGED`
* **`SpellFieldAnchor`:** `getVisualTexture()`, `getModelId()`, `getVisualScale()`, `getVisualFrames()`, `getVisualTickRate()`, `getVisualTint()`
* **`api.entity.accessor.*`:** `EntityStateAccessor`, `FireDurationAccessor`, `LivingEntityStateAccessor`, `StreakStateAccessor`, `ProjectileStateAccessor`
