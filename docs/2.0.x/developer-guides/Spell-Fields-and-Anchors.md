---
description: "Conceptual and developer guide to Enchantment Core 2.0.x Spell Fields, volumes, topologies, runtime execution pipeline, persistent Spell Field Anchors, and chunk-safe transient blocks."
---

# Spell Fields & Anchors

**Spell Fields** (`enchantment_core:spell_field`) are Enchantment Core's data-driven volumetric area-of-effect (AoE) engine. Instead of hardcoding radius loops in Java, enchantments compose **volumes**, **spatial topologies**, **distance-scaling curves**, and **four effect channels** (Entity, Block, Volume, Visual)—and can be fired instantaneously or bound to persistent **Spell Field Anchors** (`enchantment_core:summon_spell_field_anchor`).

For exact JSON field tables across all 6 scaling functions, 4 shapes, and 31 effects, see [Spell Field Schema Reference](../reference/Spell-Field-Schema-Reference.md). To sculpt Spell Fields interactively in 3D, see [Enchantment & 3D Spell Field Editors](../in-game-editor-suite/Enchantment-and-Spell-Field-Editors.md#3d-spell-field-editor-spellfielddesignerscreen).

---

## Core Architecture

A `SpellFieldComponent` evaluates in four stages whenever triggered on a `ServerLevel`:

1. **Global Apply Hook (`SpellFieldEventDispatcher`):** Calls registered `ApplyInterceptor`s; returning `false` cancels the entire field cleanly (useful for region-protection or PvP-zone mods).
2. **Volume Projection (`SpellFieldVolume` → `GlobalVolume`):** Each volume builds a bounding box from its `SpellFieldShape` (`cube`, `cuboid`, `deep_cuboid`, `wide_cuboid`), shifts it by its optional `SpatialVector` (`x/y/z` world offset + `forward/up/right` caster-local offset), and binds its optional `FieldTopology`.
3. **Scalar Field Evaluation (`FieldTopology`):** For any entity or block inside a volume, the topology computes a normalized scalar intensity in `[0.0, 1.0]` combining up to three independent falloff axes:
   * **`origin_scaling`** over `origin_range` (radial distance from `origin_offset`, using `euclidean` or `manhattan` metric).
   * **`axial_scaling`** over `axial_range` (signed projection along `axis`).
   * **`radial_scaling`** over `radial_range` (perpendicular cylindrical distance from `axis`).
4. **Effect Channel Dispatch:**
   * **Entity Effects (`entity_effects`):** Evaluates every intersecting entity (merging overlapping volumes by taking the maximum scalar), passes through `SpellFieldEventDispatcher.dispatchEntityTarget(...)` (scalars `<= 0.0001F` are excluded), and executes each `SpellFieldEntityEffect` (respecting its optional `entity_filter` loot condition).
   * **Block Effects (`block_effects`):** Sorts effects descending by `SpellFieldBlockEffect#getPriority(enchantmentLevel)`, skips unloaded/non-ticking chunks (`level.shouldTickBlocksAt(pos)`), skips blocks listed in `Config.SPELL_FIELD_BLOCK_BLACKLIST`, passes through `SpellFieldEventDispatcher.dispatchBlockTarget(...)`, and executes each `SpellFieldBlockEffect` gated by its `TopologyEvaluator` (probabilistic roll against scalar by default, or deterministic `scalar >= threshold`).
   * **Volume Effects (`volume_effects`):** Dispatches once per activation with the full `List<GlobalVolume>`—used by `explode`, `lightning_strike`, `surface_hazard`, `play_sound_volume`, and (new in 2.0.0) dual-purpose **`summon_entity`**, which samples random spawn coordinates via `ProbabilityDistribution`.
   * **Visual Effects (`visual_effects`):** Dispatches `ambient_field` and `vector_field` particle emitters with both the `List<GlobalVolume>` and any active `FieldAxis` directions extracted from `DirectionalSpellFieldEffect`s (`impulse`, `orbit`).

---

## Runtime Safety & Persistence Guarantees (2.0.0)

* **Chunk-Partitioned `TransientBlockTracker`:** Temporary block placements (`place_temporary_block`) and transmutations (`temporary_transmute_block`) persist in `SavedData` (`minecraft:enchantment_core_transient_blocks`), partitioned by `ChunkPos.pack(...)` using **relative tick countdowns** (`remainingStableTicks`, `remainingDecayTicks`). Chunks that fail `level.shouldTickBlocksAt(chunkKey)` pause cleanly instead of corrupting or desyncing restored `BlockState`s and `BlockEntity` NBT. Legacy `1.x` absolute-tick saves migrate automatically on load.
* **Block Blacklist Enforcement:** `SpellFieldComponent.apply(...)` checks `Config.SPELL_FIELD_BLOCK_BLACKLIST` before invoking any block effect, protecting bedrock, portals, command blocks, barriers, and light blocks by default.
* **Delayed Task Scheduling (`SpellFieldTaskScheduler`):** `ExplodeEffect` (`fuse_ticks`, `fuse_variance`, `spatial_delay`) and `LightningStrikeEffect` (`delay_ticks`, `delay_variance`) schedule follow-up strikes safely on the owning `ServerLevel`'s end-of-tick loop across Fabric, Forge, and NeoForge.

---

## Building a Spell Field in Java (Datagen)

Use `SpellFieldComponent.builder()` when writing Mojmap datagen (or export directly from the 3D Spell Field Editor via **Export → Java Datagen**):

{% code title="GravityWellSpellField.java" %}
```java
import johnsmith.enchantmentcore.api.enchantment.spellfield.SpellFieldComponent;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.entity.OrbitEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.visual.VectorFieldVisualEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.ProbabilityDistribution;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.*;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.LinearScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.CubeShape;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.SpellFieldVolume;
import johnsmith.enchantmentcore.api.enchantment.spellfield.type.RotationDirection;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.enchantment.LevelBasedValue;

import java.util.Optional;

public final class GravityWellSpellField {
    public static SpellFieldComponent create() {
        FieldTopology topology = new FieldTopology(
            LevelBasedValue.perLevel(4.0F, 1.5F),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            LinearScalingFunction.INSTANCE,
            Optional.empty(),
            Optional.empty(),
            DistanceMetric.EUCLIDEAN
        );

        return SpellFieldComponent.builder()
            .addVolume(new SpellFieldVolume(
                Optional.of(new CubeShape(LevelBasedValue.perLevel(4.0F, 1.5F))),
                Optional.empty(),
                Optional.of(topology)
            ))
            .addEntityEffect(new OrbitEffect(
                LevelBasedValue.constant(0.35F),
                LevelBasedValue.constant(2.0F),
                LevelBasedValue.constant(0.25F),
                LevelBasedValue.constant(0.85F),
                LinearScalingFunction.INSTANCE,
                Optional.of(FieldAxis.AZIMUTHAL),
                RotationDirection.COUNTER_CLOCKWISE,
                Optional.empty()
            ))
            .addVisualEffect(new VectorFieldVisualEffect(
                ParticleTypes.PORTAL,
                LevelBasedValue.constant(25.0F),
                LevelBasedValue.constant(0.15F),
                Optional.of(FieldAxis.AZIMUTHAL),
                new ProbabilityDistribution(20)
            ))
            .build();
    }
}
```
{% endcode %}

---

## Persistent Spell Field Anchors

While `enchantment_core:spell_field` fires once at the moment of impact, **`enchantment_core:summon_spell_field_anchor`** (`SummonSpellFieldAnchorEffect`) spawns a persistent **`SpellFieldAnchorEntity`** (`enchantment_core:spell_field_anchor`) that repeatedly ticks a `SpellFieldComponent` over time—ideal for gravity wells, frost totems, healing beacons, or delayed orbital strikes.

### Timing Lifecycle

| Field | Default | Meaning |
| :--- | :--- | :--- |
| `duration` | *(required)* | Total lifetime of the anchor entity in ticks. |
| `tick_rate` | `1.0` | Executes `spell_field` every `N` ticks while active. |
| `activation_delay` | `0.0` | Initial warmup delay in ticks before the first pulse fires. |
| `active_phase` | `0.0` | Length of each active pulse window in ticks (`0` = always active). |
| `rest_phase` | `0.0` | Cooldown ticks between active windows when `active_phase > 0`. |
| `use_origin` | `false` | If `true`, spawns at the caster/enchanted entity's origin rather than the impact epicenter. |
| `visual_config` | *(optional)* | Configures a 2D animated billboard sprite or delegates to a custom 3D `AnchorModelRenderer`. |

### Example Anchor JSON

{% code title="data/my_mod/enchantment/vortex_totem.json (post_attack excerpt)" %}
```json
{
  "type": "enchantment_core:summon_spell_field_anchor",
  "duration": { "type": "minecraft:linear", "base": 100.0, "per_level_above_first": 40.0 },
  "tick_rate": 5.0,
  "activation_delay": 10.0,
  "active_phase": 40.0,
  "rest_phase": 20.0,
  "use_origin": false,
  "visual_config": {
    "texture": "my_mod:textures/entity/vortex_rune.png",
    "scale": 1.75,
    "frame_count": 8,
    "ticks_per_frame": 2,
    "tint": 5636095
  },
  "spell_field": {
    "volumes": [
      {
        "shape": { "type": "enchantment_core:cube", "radius": 4.0 },
        "topology": {
          "origin_range": 4.0,
          "origin_scaling": { "type": "enchantment_core:linear" }
        }
      }
    ],
    "entity_effects": [
      { "type": "enchantment_core:impulse", "strength": -0.4, "direction": "radial" }
    ]
  }
}
```
{% endcode %}

To render a custom 3D model, animated geometry, or procedural shader effect on an anchor instead of a 2D billboard sprite, continue to [Custom Anchor Rendering](Custom-Anchor-Rendering.md).
