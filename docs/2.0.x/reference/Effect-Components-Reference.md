---
description: "Complete JSON schema reference for all Enchantment Core 2.0.x enchantment entity/location effects, standalone effect components, custom conditional effect lists, vanilla-payload triggers/modifiers, and item data components."
---

# Effect Components Reference

Enchantment Core registers **8 `EnchantmentEntityEffect` codecs** (1 also registered as an `EnchantmentLocationBasedEffect`), **26 enchantment effect `DataComponentType`s**, and **1 item stack `DataComponentType`** inside `EnchantmentEffectComponents`.

---

## 1. Entity & Location Effect Codecs

Usable inside any vanilla or Enchantment Core entity-effect trigger (such as `minecraft:post_attack`, `enchantment_core:post_mine`, `enchantment_core:shield_block`, etc.). `enchantment_core:explode` is additionally registered as an `EnchantmentLocationBasedEffect`.

| Type ID (`enchantment_core:...`) | Fields (Required / Optional & Default) | Behavior |
| :--- | :--- | :--- |
| `set_fire_duration` | `duration` (`LBV`, req) | Sets custom burn duration in seconds via `FireDurationAccessor`. |
| `explode` *(Entity & Location)* | `radius` (`LBV`, req), `block_interaction` (`ExplosionInteraction`, req), `small_particle` (`ParticleOptions`, req), `large_particle` (`ParticleOptions`, req), `sound` (`Holder<SoundEvent>`, req), `attribute_to_user` (`bool`, opt `false`), `damage_type` (`Holder<DamageType>`, opt), `knockback_multiplier` (`LBV`, opt), `immune_blocks` (`HolderSet<Block>`, opt), `offset` (`Vec3`, opt `[0,0,0]`), `create_fire` (`bool`, opt `false`), `block_particles` (`WeightedList<ExplosionParticleInfo>`, opt `[]`) | Triggers a customizable explosion; respects `main.general.explosion.enhance_block_explosion`. |
| `healing` | `amount` (`LBV`, req), `healing_type` (`"healing"` \| `"absorption"`, opt `"healing"`), `max_absorption` (`LBV`, opt `4.0`) | Heals the target or grants capped absorption hearts. |
| `drop_item` | `chance` (`LBV`, req), `include_armor` (`bool`, opt `false`), `include_hands` (`bool`, opt `true`), `include_inventory` (`bool`, opt `false`) | Rolls `chance` to disarm the target. Respects Curse of Binding (`minecraft:prevent_armor_change`) on armor slots. |
| `invulnerability_frame_modifier` | `invulnerability_frames` (`LBV`, req), `set_mode` (`bool`, opt `true`) | Sets (`set_mode: true`) or adds to (`set_mode: false`) target `invulnerableTime`. |
| `area_gravity_damage` | `radius` (`LBV`, req), `strength` (`LBV`, req), `damage` (`LBV`, opt `0.0`), `damage_type` (`ResourceKey<DamageType>`, opt), `affect_allies` (`bool`, opt `false`) | Pulls (`strength > 0`) or repels (`strength < 0`) nearby entities and optionally deals damage. |
| `spell_field` | `volumes` (req), `entity_effects` (opt `[]`), `block_effects` (opt `[]`), `volume_effects` (opt `[]`), `visual_effects` (opt `[]`) | Executes an instantaneous volumetric Spell Field. See [Spell Field Schema Reference](Spell-Field-Schema-Reference.md). |
| `summon_spell_field_anchor` | `duration` (`LBV`, req), `spell_field` (`SpellFieldComponent`, req), `tick_rate` (`LBV`, opt `1.0`), `activation_delay` (`LBV`, opt `0.0`), `active_phase` (`LBV`, opt `0.0`), `rest_phase` (`LBV`, opt `0.0`), `visual_config` (`AnchorVisualConfig`, opt), `use_origin` (`bool`, opt `false`) | Spawns a persistent `SpellFieldAnchorEntity`. See [Spell Fields & Anchors](../developer-guides/Spell-Fields-and-Anchors.md#persistent-spell-field-anchors). |

---

## 2. Standalone Enchantment Components (Direct JSON Objects)

{% hint style="warning" %}
**Direct Object Schema:** These four components are **not** wrapped in a `[ { "effect": ... } ]` `ConditionalEffect` list—supply the JSON object directly under `"effects"`.
{% endhint %}

| Component ID (`enchantment_core:...`) | JSON Schema & Defaults | Behavior |
| :--- | :--- | :--- |
| `fluid_fog_density` | `fluid` (`HolderSet<Fluid>`, req), `fog_start` (`LBV`, req), `fog_end` (`LBV`, req) | Overrides camera fog distances when submerged in a matching fluid (`FogRendererMixin`). |
| `bow_charge_time` | `charge_time` (`LBV`, req) | Adjusts bow draw time (`BowItemMixin` & `UseDurationMixin`). |
| `powder_snow_walkable` | `{}` (empty `Unit` object) | Allows walking on Powder Snow without sinking (`PowderSnowBlockMixin`). |
| `description_args` | `{ "<key>": <LevelBasedValue>, ... }` | Unbounded pointer map for dynamic tooltips. Automatically populated by `EnchantmentCodecMixin` from `enchantment_core:pointer` nodes. |

{% code title="Example: Standalone Components" %}
```json
"effects": {
  "enchantment_core:powder_snow_walkable": {},
  "enchantment_core:bow_charge_time": {
    "charge_time": { "type": "minecraft:linear", "base": 16.0, "per_level_above_first": -3.0 }
  },
  "enchantment_core:fluid_fog_density": {
    "fluid": "#minecraft:lava",
    "fog_start": 0.0,
    "fog_end": { "type": "minecraft:linear", "base": 6.0, "per_level_above_first": 4.0 }
  }
}
```
{% endcode %}

---

## 3. Custom Conditional Effect List Components (`List<ConditionalEffect<T>>`)

Each component below takes a JSON array of `{ "effect": { ... }, "requirements": <optional LootItemCondition> }`:

### Movement, Survival & World Components

| Component ID (`enchantment_core:...`) | Payload Fields (Required / Optional & Default) | Behavior |
| :--- | :--- | :--- |
| `auto_smelt` | `additional_tool_usage` (`LBV`, opt `0`), `drop_xp` (`bool`, opt `true`) | Smelts mined block drops using smelting recipes and optionally accumulates/drops smelting XP via `stored_smelting_xp`. |
| `experience_yield_multiplier` | `multiplier` (`LBV`, req) | Scales experience orb yields (`ExperienceMixin`). |
| `fluid_walker` | `allowed_fluids` (`HolderSet<Fluid>`, req), `speed_retention` (`LBV`, opt `1.0`), `allow_crouch_sink` (`bool`, opt `true`), `allow_submerged_walk` (`bool`, opt `false`), `prevent_damage` (`bool`, opt `false`) | Allows walking on fluid surfaces (e.g., water or lava) with configurable speed retention, crouch-sinking, and optional fluid damage immunity (`FluidWalkerMixin`). |
| `buoyancy` | `mining_speed_multiplier` (`LBV`, opt `1.0`) | Modifies submerged mining speed and fluid buoyancy (`DestroySpeedMixin`). |
| `bonus_loot` | `target_blocks` (`HolderSet<Block>`, req), `reward_items` (`HolderSet<Item>`, req), `chance` (`LBV`, req), `reward_experience` (`bool`, opt `false`) | Grants bonus item drops (and optional XP) when breaking matching blocks. |
| `multi_jump` | `jumps` (`EnchantmentValueEffect`, req), `allow_elytra` (`bool`, opt `false`) | Grants additional mid-air jumps (`PassiveEffectsMixin`). |
| `on_damage_healing` | `ratio` (`LBV`, req), `healing_type` (`"healing"` \| `"absorption"`, opt `"healing"`), `max_absorption` (`LBV`, opt `4.0`) | Life-steal: converts a `ratio` of dealt damage into health or capped absorption (`OnDamageHealingMixin`). |
| `climbing` | `speed` (`LBV`, opt `1.0`), `hold_on_crouch` (`bool`, opt `true`), `allowed_blocks` (`HolderSet<Block>`, opt) | Enables wall-climbing on matching blocks (or all solid blocks if omitted) with optional crouch-hold. |
| `transparency` | `alpha` (`LBV`, req), `detection_mitigation` (`LBV`, opt) | Renders equipped armor/items semi-transparently (`ItemRenderStateAlphaAccessor`, `EquipmentLayerRendererMixin`) and optionally reduces mob detection range (`VisibilityMixin`). |
| `mining_streak` | `bonus_per_streak` (`LBV`, req), `max_streak` (`LBV`, req), `timeout_ticks` (`LBV`, req) | Increases mining speed on consecutive same-block breaks (`ItemStackMiningStreakMixin`). |
| `damage_streak` | `bonus_per_streak` (`LBV`, req), `max_streak` (`LBV`, req), `timeout_ticks` (`LBV`, req) | Increases combat damage on consecutive hits (`CombatStreakMixin`). |

### Projectile Components

| Component ID (`enchantment_core:...`) | Payload Fields (Required / Optional & Default) | Behavior |
| :--- | :--- | :--- |
| `projectile_homing` | `strength` (`LBV`, req), `prioritize_head` (`bool`, opt `false`), `arming_distance` (`LBV`, opt `0.0`), `min_distance` (`LBV`, opt `0.0`), `max_distance` (`LBV`, opt `64.0`), `fov` (`LBV`, opt `360.0`), `turn_rate` (`LBV`, opt `360.0`) | Steers fired projectiles toward targets within FOV and distance bounds (`HomingMixin`). |
| `projectile_ricochet` | `bounces` (`LBV`, req), `velocity_retention` (`LBV`, opt `0.8`) | Rebounds projectiles off solid block faces (`RicochetMixin`). |
| `projectile_magnetic` | `strength` (`LBV`, req), `prioritize_head` (`bool`, opt `false`), `arming_distance` (`LBV`, opt `0.0`), `search_radius` (`LBV`, opt `16.0`) | Applies continuous lateral pull toward the nearest target within `search_radius` (`MagneticMixin`). |
| `projectile_shrapnel` | `amount` (`LBV`, req), `generations` (`LBV`, opt `1`), `spread` (`LBV`, opt `15.0`), `velocity_retention` (`LBV`, opt `0.6`), `damage_retention` (`LBV`, opt `0.5`), `trigger_block` (`bool`, opt `true`), `trigger_entity` (`bool`, opt `true`) | Splits projectiles into child shrapnel on block and/or entity impact (`ShrapnelMixin`). |

---

## 4. Vanilla-Payload Value Modifiers & Trigger Components

These 12 components use vanilla Minecraft `EnchantmentValueEffect` or `EnchantmentEntityEffect` payloads wrapped in `List<ConditionalEffect<...>>`:

### Value Modifier Components (`List<ConditionalEffect<EnchantmentValueEffect>>`)

| Component ID (`enchantment_core:...`) | Behavior |
| :--- | :--- |
| `projectile_velocity` | Modifies initial fired projectile launch speed (`VelocityMixin`). |
| `projectile_drag` | Modifies projectile air/fluid drag multiplier (`AbstractArrowDragMixin`, `ThrowableProjectileDragMixin`). |
| `entity_drag` | Modifies living entity fluid travel drag (`DragMixin`). |
| `projectile_accuracy` | Modifies projectile inaccuracy/divergence on fire (`AccuracyMixin`). |
| `gravity_modifier` | Scales entity gravity via `EntityStateAccessor` (`GravityMixin`). |

### Event Trigger Components (`List<ConditionalEffect<EnchantmentEntityEffect>>`)

| Component ID (`enchantment_core:...`) | Trigger Point & Context |
| :--- | :--- |
| `post_mine` | Fires in `Block.playerDestroy` (`BLOCK` loot context, `MAINHAND`). |
| `fatal_damage` | Fires at HEAD of `LivingEntity.checkTotemDeathProtection` across all equipment slots (includes `DAMAGE_SOURCE` & `ATTACKING_ENTITY`). |
| `on_jump` | Fires at TAIL of `LivingEntity.jumpFromGround` across all equipment slots. |
| `shield_block` | Fires on RETURN of `LivingEntity.applyItemBlocking` when blocked damage `> 0` (active hand slot, with `DAMAGE_SOURCE`). |
| `item_use_start` | Fires at TAIL of `LivingEntity.startUsingItem` (active hand slot). |
| `item_use_tick` | Fires at HEAD of `LivingEntity.updateUsingItem` every tick while using an item. |
| `inventory_tick` | Fires each server tick for equipped items in player inventory (`InventoryTickMixin`). |

---

## 5. Item Stack Data Component (`BuiltInRegistries.DATA_COMPONENT_TYPE`)

| Component ID | Codec | Purpose |
| :--- | :--- | :--- |
| `enchantment_core:stored_smelting_xp` | `Codec.FLOAT` | Runtime accumulator attached to tools to bank fractional smelting and bonus-loot XP until a whole XP orb can be spawned. |
