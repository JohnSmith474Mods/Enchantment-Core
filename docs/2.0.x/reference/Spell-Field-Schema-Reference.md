---
description: "Complete JSON schema reference for Enchantment Core 2.0.x Spell Fields: volumes, topologies, spatial vectors, all 6 distance scaling functions, 4 shapes, and all 31 Spell Field effects."
---

# Spell Field Schema Reference

Complete JSON reference for `enchantment_core:spell_field` (`SpellFieldComponent`), `enchantment_core:summon_spell_field_anchor` (`SummonSpellFieldAnchorEffect`), and all built-in registries in `SpellFieldRegistrar`.

---

## Top-Level Structures

### `SpellFieldComponent` (`type: "enchantment_core:spell_field"`)

| Field | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `volumes` | `List<SpellFieldVolume>` | Yes | — | One or more geometric volumes evaluated by the field |
| `entity_effects` | `List<SpellFieldEntityEffect>` | No | `[]` | Executed per entity inside the field |
| `block_effects` | `List<SpellFieldBlockEffect>` | No | `[]` | Executed per ticking, non-blacklisted block inside the field (sorted descending by priority) |
| `volume_effects` | `List<SpellFieldVolumeEffect>` | No | `[]` | Executed once per activation with all `GlobalVolume`s |
| `visual_effects` | `List<SpellFieldVisualEffect>` | No | `[]` | Particle emitters consuming `GlobalVolume`s and active `FieldAxis` directions |

### `SpellFieldVolume`

| Field | Type | Required | Description |
| :--- | :--- | :--- | :--- |
| `shape` | `SpellFieldShape` | No | Bounding shape (`cube`, `cuboid`, `deep_cuboid`, `wide_cuboid`) |
| `offset` | `SpatialVector` | No | World + caster-local offset relative to epicenter |
| `topology` | `FieldTopology` | No | Scalar falloff field (`[0.0, 1.0]`) |

### `FieldTopology`

| Field | Type | Required | Default | Description |
| :--- | :--- | :--- | :--- | :--- |
| `origin_range` | `LBV` | Yes | — | Max radial distance from `origin_offset` |
| `axial_range` | `LBV` | No | — | Max projection distance along `axis` |
| `radial_range` | `LBV` | No | — | Max perpendicular cylindrical distance from `axis` |
| `origin_offset` | `SpatialVector` | No | zero | Shift of topology origin relative to volume center |
| `axis` | `SpatialVector` | No | — | Directional axis enabling axial/cylindrical falloff and directional effects |
| `origin_scaling` | `DistanceScalingFunction` | No | `constant(1.0)` | Falloff curve over `origin_range` |
| `axial_scaling` | `DistanceScalingFunction` | No | `constant(1.0)` | Falloff curve over `axial_range` |
| `radial_scaling` | `DistanceScalingFunction` | No | `constant(1.0)` | Falloff curve over `radial_range` |
| `metric` | `"euclidean"` \| `"manhattan"` | No | `"euclidean"` | Distance metric |

### Common Helper Objects & Enums

* **`SpatialVector`:** `x`, `y`, `z` (world axes) and `forward`, `up`, `right` (caster-local axes) — all optional `LevelBasedValue`s defaulting to `0.0`.
* **`TopologyEvaluator`:** `threshold` (optional `LBV`). When omitted (`PROBABILISTIC`), performs a random roll against the topology scalar; when present, succeeds deterministically iff `scalar >= threshold`.
* **`ProbabilityDistribution`:** `sampling_attempts` (`int`, opt `20`) — rejection-sampling attempts used to sample random points weighted by topology scalar.
* **`PotionPayload`:** `effect` (`Holder<MobEffect>`, req), `duration_ticks` (`LBV`, req), `amplifier` (`LBV`, req).
* **`FieldAxis`:** `"vertical"`, `"longitudinal"`, `"lateral"`, `"radial"`, `"azimuthal"`, `"nutational"`, `"torsional"`.
* **`RotationDirection`:** `"clockwise"`, `"counter_clockwise"`, `"any"`.
* **`AnchorVisualConfig`:** `texture` (`Identifier`, opt), `model_id` (`Identifier`, opt), `scale` (`float`, opt `1.0`), `frame_count` (`int`, opt `1`), `ticks_per_frame` (`int`, opt `1`), `tint` (`int`, opt `16777215` / `0xFFFFFF`).

---

## Distance Scaling Functions (6 Registered)

| Type ID (`enchantment_core:...`) | Fields & Defaults | Formula ($u = d / R$) |
| :--- | :--- | :--- |
| `constant` | `value` (`float`, opt `1.0`) | `value` |
| `linear` | *(none)* | $\max(0, 1 - u)$ |
| `polynomial` | `degree` (`float`, opt `1.0`) | $\max(0, 1 - u^{\text{degree}})$ |
| `exponential` | `decay_rate` (`float`, req) | $e^{-\text{decay\_rate} \cdot u}$ |
| `logarithmic` | `steepness` (`float`, opt `1.0`) | $\max\!\left(0, 1 - \frac{\ln(1 + k u)}{\ln(1 + k)}\right)$ |
| `sigmoid` | `steepness` (`float`, opt `1.0`), `midpoint_ratio` (`float`, opt `1.0`) | $\frac{1}{1 + e^{k (d - m R)}}$ |

---

## Spell Field Shapes (4 Registered)

| Type ID (`enchantment_core:...`) | Required `LevelBasedValue` Fields | Geometry |
| :--- | :--- | :--- |
| `cube` | `radius` | Axis-aligned cube with half-extent `radius` on all 3 axes |
| `cuboid` | `x_radius`, `y_radius`, `z_radius` | Independent world-axis half-extents |
| `deep_cuboid` | `height_width_radius`, `depth_radius` | Aligns `depth_radius` along the caster's nearest 3D cardinal look axis |
| `wide_cuboid` | `height_depth_radius`, `width_radius` | Aligns `width_radius` perpendicular to the caster's horizontal facing |

---

## Spell Field Effects (31 Registered)

### Audio Effects (3)

| Type ID (`enchantment_core:...`) | Channel | Fields (Required / Optional & Default) |
| :--- | :--- | :--- |
| `play_sound_volume` | Volume | `sound` (`Holder<SoundEvent>`, req), `source` (`SoundSource`, opt `"players"`), `volume` (`LBV`, opt `1.0`), `pitch` (`LBV`, opt `1.0`) |
| `play_sound_entity` | Entity | Same fields as `play_sound_volume` (played at each affected entity) |
| `play_sound_block` | Block | Same fields as `play_sound_volume` (played at affected blocks) |

### Block Effects (6)

| Type ID (`enchantment_core:...`) | Fields (Required / Optional & Default) | Behavior |
| :--- | :--- | :--- |
| `break_block` | `drop_resources` (`bool`, opt `true`), `evaluator` (`TopologyEvaluator`, opt probabilistic) | Destroys blocks with optional loot drops |
| `ignite_block` | `evaluator` (opt probabilistic) | Places fire on top of valid ignitable blocks |
| `place_block` | `block` (`Block`, req), `require_air` (`bool`, opt `true`), `evaluator` (opt probabilistic) | Permanently places `block` |
| `place_temporary_block` | `block` (`Block`, req), `lifetime` (`LBV`, opt `20`), `decay_duration` (`LBV`, opt `20`), `require_air` (`bool`, opt `true`), `restore_previous` (`bool`, opt `true`), `evaluator` (opt probabilistic) | Places a transient block tracked by chunk-partitioned `TransientBlockTracker` |
| `transmute_block` | `replacement_block` (`Block`, req), `target_blocks` (`HolderSet<Block>`, opt), `evaluator` (opt probabilistic) | Permanently replaces matching blocks with `replacement_block` |
| `temporary_transmute_block` | `replacement_block` (`Block`, req), `target_blocks` (`HolderSet<Block>`, opt), `lifetime` (`LBV`, opt `20`), `decay_duration` (`LBV`, opt `20`), `evaluator` (opt probabilistic) | Temporarily replaces matching blocks and restores previous state + `BlockEntity` NBT after `lifetime + decay_duration` |

### Entity Effects (15)

All 15 entity effects accept an optional `entity_filter` (`LootItemCondition`) restricting which entities are affected.

| Type ID (`enchantment_core:...`) | Fields (Required / Optional & Default) | Behavior |
| :--- | :--- | :--- |
| `absolute_stasis` | `entity_filter` (opt) | Zeroes velocity and arrests entity motion |
| `air_supply` | `amount` (`LBV`, req), `entity_filter` (opt) | Adjusts entity air supply ticks (scaled by topology scalar) |
| `apply_potion` | `potion_effects` (`List<PotionPayload>`, req), `entity_filter` (opt) | Applies one or more mob effects scaled by topology scalar |
| `clear_effects` | `duration_reduction` (`LBV`, req), `entity_filter` (opt) | Reduces or removes active mob effect durations |
| `damage_entity` | `damage_type` (`ResourceKey<DamageType>`, req), `amount` (`LBV`, req), `entity_filter` (opt) | Deals typed damage scaled by topology scalar |
| `disarm` | `drop_chance` (`LBV`, req), `slots` (`List<EquipmentSlot>`, req), `entity_filter` (opt) | Rolls `drop_chance * scalar` to drop items from specified slots |
| `extinguish` | `tick_reduction` (`LBV`, req), `entity_filter` (opt) | Reduces remaining fire ticks |
| `heal` | `amount` (`LBV`, req), `entity_filter` (opt) | Heals living entities scaled by scalar |
| `ignite` | `duration_seconds` (`LBV`, req), `entity_filter` (opt) | Sets entities on fire scaled by scalar |
| `impulse` *(Directional)* | `strength` (`LBV`, req), `direction` (`FieldAxis`, opt `"radial"`), `entity_filter` (opt) | Applies directional knockback/pull impulse |
| `orbit` *(Directional)* | `attraction_strength` (`LBV`, req), `orbital_radius` (`LBV`, req), `orbit_velocity` (`LBV`, opt `0.2`), `drag_multiplier` (`LBV`, opt `0.8`), `distance_scaling` (`DistanceScalingFunction`, opt `constant(1.0)`), `axis` (`FieldAxis`, opt), `rotation_direction` (`RotationDirection`, opt `"any"`), `entity_filter` (opt) | Pulls entities into an orbital ring around the epicenter/axis |
| `random_teleport` | `range` (`LBV`, req), `entity_filter` (opt) | Randomly teleports entities within `range * scalar` |
| `reset_lifetime` | `entity_filter` (opt) | Resets age/despawn timers on items, arrows, or projectiles |
| `summon_entity` *(Dual: Entity & Volume — Enhanced in 2.0.0)* | `entity_type` (`EntityType`, req), `count` (`LBV`, opt `1.0`), `distribution` (`ProbabilityDistribution`, opt), `entity_filter` (opt) | Spawns `count` entities at each targeted entity (`entity_effects`) **or** sampled across the field using `distribution` (`volume_effects`). Assigns owner on `Projectile` / `EvokerFangs` and calls `Mob.finalizeSpawn`. |
| `summon_lingering_potion` | `potion_effects` (`List<PotionPayload>`, req), `cloud_radius` (`LBV`, req), `entity_filter` (opt) | Spawns an `AreaEffectCloud` at each affected entity |

### Volume / Dual-Purpose Effects (3)

All 3 implement **both** `SpellFieldEntityEffect` (centered on each targeted entity) and `SpellFieldVolumeEffect` (sampled across volumes via `distribution`):

| Type ID (`enchantment_core:...`) | Fields (Required / Optional & Default) |
| :--- | :--- |
| `explode` | `explosion` (`ExplosionDefinition`, req), `count` (`LBV`, opt `1.0`), `fuse_ticks` (`LBV`, opt `0.0`), `fuse_variance` (`LBV`, opt `0.0`), `spatial_delay` (`LBV`, opt `0.0`), `distribution` (`ProbabilityDistribution`, opt), `entity_filter` (opt) |
| `lightning_strike` | `count` (`LBV`, opt `1.0`), `delay_ticks` (`LBV`, opt `0.0`), `delay_variance` (`LBV`, opt `0.0`), `visual_only` (`bool`, opt `false`), `distribution` (`ProbabilityDistribution`, opt), `entity_filter` (opt) |
| `surface_hazard` | `entity_type` (`EntityType`, req), `count` (`LBV`, opt `1.0`), `vertical_search` (`LBV`, opt `5.0`), `distribution` (`ProbabilityDistribution`, opt), `entity_filter` (opt) |

### Visual Effects (4)

| Type ID (`enchantment_core:...`) | Channel | Fields (Required / Optional & Default) |
| :--- | :--- | :--- |
| `ambient_field` | Visual | `particle` (`ParticleOptions`, req), `count` (`LBV`, req), `speed` (`LBV`, req), `distribution` (`ProbabilityDistribution`, req) |
| `vector_field` | Visual | `particle` (`ParticleOptions`, req), `count` (`LBV`, req), `speed` (`LBV`, req), `axis` (`FieldAxis`, opt), `distribution` (`ProbabilityDistribution`, req) |
| `burst_block` | Block | `particle` (`ParticleOptions`, req), `count` (`LBV`, req), `speed` (`LBV`, req), `evaluator` (`TopologyEvaluator`, opt probabilistic) |
| `burst_entity` | Entity | `particle` (`ParticleOptions`, req), `count` (`LBV`, req), `speed` (`LBV`, req) |
