---
description: "Guide to extending Enchantment Core 2.0.x's In-Game Editor Suite and Java Datagen Exporter via DesignerRegistry, NodeEditorSpec, InspectorFormBuilder, and JavaDatagenRegistry."
---

# Editor & Java Datagen API

Enchantment Core 2.0.0 exposes a full client-side extensibility API under **`johnsmith.enchantmentcore.api.client.designer`** so third-party mods can give their custom effect components, conditions, Spell Field effects/shapes/scaling functions, and `LevelBasedValue` formulas first-class visual inspectors, live curve previews, and idiomatic Mojmap Java datagen export.

{% hint style="info" %}
**Automatic Fallback for Unregistered Schemas:** Even if a third-party mod registers nothing with `DesignerRegistry`, the editor suite's Auto-Inferred Fallback Inspector automatically synthesizes editable booleans, numbers, strings, `requirements`, `LevelBasedValue` sub-objects, and nested JSON modal buttons. Registering with `DesignerRegistry` upgrades that fallback into curated icons, tooltips, dropdowns, registry pickers, and validation.
{% endhint %}

---

## Registering Custom Inspectors (`DesignerRegistry`)

`DesignerRegistry` is thread-safe (`ConcurrentHashMap`) and should be called during client initialization (`ClientModInitializer` on Fabric, `FMLClientSetupEvent#enqueueWork` on Forge/NeoForge).

### Registration Methods

| Method | Target Category |
| :--- | :--- |
| `registerEffectComponent(Identifier id, EffectComponentKind kind, NodeEditorSpec spec)` | Enchantment effect component (`EffectComponentKind` controls card layout and `supportsSpellFieldTrigger()`) |
| `registerEntityEffect(Identifier id, NodeEditorSpec spec)` | `EnchantmentEntityEffect` (also used as fallback for location effects) |
| `registerLocationEffect(Identifier id, NodeEditorSpec spec)` | `EnchantmentLocationBasedEffect` |
| `registerValueEffect(Identifier id, NodeEditorSpec spec)` | `EnchantmentValueEffect` |
| `registerCondition(Identifier id, NodeEditorSpec spec)` | `LootItemCondition` |
| `registerSpellFieldEffect(Identifier id, Set<SpellFieldTarget> targets, NodeEditorSpec spec)` | Spell Field effect (`SpellFieldTarget`: `ENTITY`, `BLOCK`, `VOLUME`, `VISUAL`) |
| `registerSpellFieldShape(Identifier id, NodeEditorSpec spec)` | `SpellFieldShape` |
| `registerScalingFunction(Identifier id, NodeEditorSpec spec)` | `DistanceScalingFunction` |
| `registerLevelBasedValue(Identifier id, NodeEditorSpec spec, @Nullable LevelBasedValueEvaluator evaluator)` | Custom `LevelBasedValue` formula with optional live preview evaluator |

### `EffectComponentKind` & Spell Field Trigger Eligibility

When registering a custom enchantment effect component, choose the matching `EffectComponentKind`:

* `ATTRIBUTES`, `CONDITIONAL_VALUE_LIST`, `SINGLE_VALUE`, `POST_ATTACK_LIST`, `CONDITIONAL_ENTITY_LIST`, `CONDITIONAL_LOCATION_LIST`, `CUSTOM_CONDITIONAL_LIST`, `CUSTOM_OBJECT`, `UNIT_MARKER`, `SPELL_FIELD_VIRTUAL`, `UNKNOWN`.
* Components registered as **`POST_ATTACK_LIST`**, **`CONDITIONAL_ENTITY_LIST`**, or **`CONDITIONAL_LOCATION_LIST`** return `true` from `kind.supportsSpellFieldTrigger()`, automatically appearing in the Enchantment Editor's Spell Field trigger picker.

---

## Building a `NodeEditorSpec` with `InspectorFormBuilder`

`NodeEditorSpec.builder(...)` describes a node's display metadata, default JSON factory, one-line outline summary, optional child extractor, and declarative right-pane form (`InspectorFormBuilder`):

{% code title="MyDesignerRegistration.java" %}
```java
import com.google.gson.JsonObject;
import johnsmith.enchantmentcore.api.client.designer.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

import java.util.EnumSet;

public final class MyDesignerRegistration {
    public static void register() {
        // 1. Register a custom Spell Field entity effect
        DesignerRegistry.registerSpellFieldEffect(
            Identifier.fromNamespaceAndPath("my_mod", "freeze_entity"),
            EnumSet.of(DesignerRegistry.SpellFieldTarget.ENTITY),
            NodeEditorSpec.builder("Freeze Entity")
                .description("Applies powdered-snow freezing ticks scaled by field intensity.")
                .icon(EditorIcon.ofItem(() -> Items.BLUE_ICE))
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("type", "my_mod:freeze_entity");
                    obj.addProperty("freeze_ticks", 80.0);
                    return obj;
                })
                .summary(el -> "Freeze (" + el.getAsJsonObject().get("freeze_ticks") + "t)")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Freezing Parameters");
                    form.levelBasedValue(
                        obj, "freeze_ticks",
                        "Freeze Ticks", "Base ticks of freezing applied at full scalar.",
                        80.0
                    );
                    form.requirements(
                        obj, "entity_filter",
                        "Entity Filter", "Optional loot predicate restricting affected entities."
                    );
                })
                .build()
        );
    }
}
```
{% endcode %}

### `InspectorFormBuilder` Field Reference

Every builder method provides both `Component` and `String` label overloads and writes live mutations through `EditorContext#commit(...)` / `commitLive(...)`:

| Method | Purpose |
| :--- | :--- |
| `section(title)` / `infoBox(msg, ValidationSeverity)` / `customBlock(height, renderer)` | Visual section headers, colored status callouts (`INFO`, `WARNING`, `ERROR`), and custom painted widgets |
| `textField(...)` / `enumDropdown(...)` / `registryPicker(..., ResourceKey, allowTags, default)` | Single-line text input (with optional `DesignerSuggestion` autocomplete), dropdowns, and searchable registry/tag pickers |
| `boolToggle(...)` / `boundedInt(...)` / `numberField(...)` / `previewSlider(...)` | Toggle switches, integer sliders with soft/hard bounds, numeric inputs, and non-mutating preview sliders |
| `stringList(...)` / `levelBasedValue(...)` / `floatProvider(...)` / `spatialVector(...)` / `requirements(...)` | Composite editors for lists, `LevelBasedValue` formulas (with live level preview curve), `FloatProvider`s, 6-axis `SpatialVector`s, and `LootItemCondition` predicates |
| `childCardList(title, List<ChildNodeSpec>, addLabel, onAdd)` / `actionButton(...)` | Reorderable/duplicatable/deletable child cards with inline detail or drill-down navigation (`EditorContext#drillDown(...)`) |

### MC 26.1-Safe Icons (`EditorIcon`)

`EditorIcon` delegates to Config Overhauled's `SafeIconRenderer` with lazy memoization. Always use lazy suppliers (`() -> Items.FOO`) when constructing icons at class-load time:

* `EditorIcon.ofItem(ItemLike)`
* `EditorIcon.ofItemStack(Supplier<ItemStack>)`
* `EditorIcon.ofItemTag(TagKey<Item>)`
* `EditorIcon.ofTexture(Identifier)`
* `EditorIcon.ofRenderable(Supplier<RenderableIcon>)`

---

## Registering Custom `LevelBasedValue` Formulas

Passing a `DesignerRegistry.LevelBasedValueEvaluator` alongside your `NodeEditorSpec` enables real-time curve previews across levels `1..maxLevel` inside every `InspectorFormBuilder#levelBasedValue(...)` widget:

{% code title="MyLbvDesignerRegistration.java" %}
```java
import com.google.gson.JsonObject;
import johnsmith.enchantmentcore.api.client.designer.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

DesignerRegistry.registerLevelBasedValue(
    Identifier.fromNamespaceAndPath("my_mod", "sqrt"),
    NodeEditorSpec.builder("Square Root")
        .description("Computes scale * sqrt(level).")
        .icon(EditorIcon.ofItem(() -> Items.COMPASS))
        .category(DesignerCategory.UTILITY)
        .defaultJson(() -> {
            JsonObject obj = new JsonObject();
            obj.addProperty("type", "my_mod:sqrt");
            obj.addProperty("scale", 2.0);
            return obj;
        })
        .summary(el -> el.getAsJsonObject().get("scale") + " * sqrt(L)")
        .editor((ctx, form) -> {
            form.numberField(ctx.asObject(), "scale", "Scale", "Multiplier applied to sqrt(level).", -1000.0, 1000.0, 2.0);
        })
        .build(),
    (json, level) -> {
        double scale = json.has("scale") ? json.get("scale").getAsDouble() : 1.0;
        return scale * Math.sqrt(Math.max(0, level));
    }
);
```
{% endcode %}

---

## Extending Java Datagen Export (`JavaDatagenRegistry`)

When a user clicks **Export → Java Datagen** in the Enchantment Editor or 3D Spell Field Editor, `JavaDatagenEmitter` runs a 3-tier emission pipeline:

1. **Tier 1 — Idiomatic Builders:** Checks `JavaDatagenRegistry.getEmitter(type)` first (exact class or assignable supertype), followed by built-in Mojmap & Enchantment Core builders.
2. **Tier 2 — Record Reflection:** Automatically emits `new MyRecord(arg1, arg2, ...)` for unregistered Java `record` types using `Class#getRecordComponents()`.
3. **Tier 3 — Codec JSON Fallback:** Encodes arbitrary unregistered classes via `Codec` and emits `<Type>.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""...""")).getOrThrow()`.

Register your mod's custom `JavaCodeEmitter<T>`s and static constant holder classes (for `DataComponentType`, `TagKey`, `Holder`, `ResourceKey`, `Block`, `Item`, `Fluid`, `EntityType`, `SoundEvent`) so generated Java code resolves your constants (e.g., `MyModItems.FROST_SHARD`, `MyModEffectComponents.FROST_SHIELD`) with collision-free imports automatically:

{% code title="MyDatagenRegistration.java" %}
```java
import johnsmith.enchantmentcore.api.client.designer.JavaDatagenRegistry;

public final class MyDatagenRegistration {
    public static void register() {
        // 1. Register constant holders so RegistryConstantResolver emits idiomatic field references
        JavaDatagenRegistry.registerConstantClasses(
            MyModEffectComponents.class,
            MyModItemTags.class,
            MyModDamageTypes.class
        );

        // 2. Register a custom idiomatic emitter for a custom builder/factory class
        JavaDatagenRegistry.registerEmitter(FreezeEntityEffect.class, (value, ctx) -> {
            String type = ctx.useType(FreezeEntityEffect.class);
            return type + ".of(" + ctx.emitValue(value.freezeTicks()) + ")";
        });
    }
}
```
{% endcode %}

### `JavaEmitContext` Methods

| Method | Purpose |
| :--- | :--- |
| `registries()` | Returns the active `@Nullable RegistryAccess` for resolving registry entries |
| `addImport(String fqcn)` | Registers a fully-qualified import |
| `useType(Class<?> clazz)` / `useType(String fqcn)` | Registers an import if collision-free and returns the simple name (or FQCN on simple-name clash) |
| `emitIdentifier(Identifier id)` | Emits `Identifier.withDefaultNamespace(...)` or `Identifier.fromNamespaceAndPath(...)` |
| `emitValue(@Nullable Object value[, int indentLevel])` | Recursively emits any child value through the 3-tier pipeline |
| `indent(int level)` / `quote(@Nullable String value)` | Emits indentation whitespace or an escaped Java string literal |
