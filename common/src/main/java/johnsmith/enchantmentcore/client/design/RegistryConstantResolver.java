package johnsmith.enchantmentcore.client.design;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import johnsmith.enchantmentcore.api.client.designer.JavaDatagenRegistry;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

/**
 * Lazily resolves runtime constant field names (e.g., {@code Attributes.MOVEMENT_SPEED},
 * {@code BlockTags.SOUL_SPEED_BLOCKS}, {@code EnchantmentEffectComponents.LOCATION_CHANGED},
 * {@code SoundEvents.SOUL_ESCAPE}), plus any consumer mod constant-holder classes registered via
 * {@link JavaDatagenRegistry#registerConstantClass(Class)}, so generated Java datagen code uses
 * idiomatic registry constants whenever available.
 */
final class RegistryConstantResolver {

    record ResolvedField(Class<?> ownerClass, String fieldName, boolean isHolder) {}

    private record TagLookupKey(Identifier registryId, Identifier tagId) {}

    private static final Map<String, Map<Identifier, ResolvedField>> TAG_CACHE = new ConcurrentHashMap<>();
    private static volatile Map<Identifier, ResolvedField> EFFECT_COMPONENTS_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> ATTRIBUTES_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> MOB_EFFECTS_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> SOUND_EVENTS_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> BLOCKS_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> ITEMS_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> FLUIDS_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> ENTITY_TYPES_CACHE = null;
    private static volatile Map<Identifier, ResolvedField> DAMAGE_TYPES_CACHE = null;

    // Lazy custom constant-holder caches populated on demand from JavaDatagenRegistry
    private static final Set<Class<?>> SCANNED_CUSTOM_CLASSES = ConcurrentHashMap.newKeySet();
    private static final Map<Identifier, ResolvedField> CUSTOM_EFFECT_COMPONENTS = new ConcurrentHashMap<>();
    private static final Map<TagLookupKey, ResolvedField> CUSTOM_TAGS = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_ATTRIBUTES = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_MOB_EFFECTS = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_SOUND_EVENTS = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_BLOCKS = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_ITEMS = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_FLUIDS = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_ENTITY_TYPES = new ConcurrentHashMap<>();
    private static final Map<Identifier, ResolvedField> CUSTOM_DAMAGE_TYPES = new ConcurrentHashMap<>();

    private RegistryConstantResolver() {}

    static ResolvedField findEffectComponent(Identifier id) {
        if (id == null) return null;
        if (EFFECT_COMPONENTS_CACHE == null) {
            Map<Identifier, ResolvedField> map = new HashMap<>();
            scanEffectComponents(map, "net.minecraft.world.item.enchantment.EnchantmentEffectComponents");
            EFFECT_COMPONENTS_CACHE = map;
        }
        ResolvedField builtin = EFFECT_COMPONENTS_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_EFFECT_COMPONENTS.get(id);
    }

    static ResolvedField findTag(String tagsClassFqcn, Identifier registryId, Identifier tagId) {
        if (tagId == null) return null;
        if (tagsClassFqcn != null) {
            Map<Identifier, ResolvedField> map = TAG_CACHE.computeIfAbsent(tagsClassFqcn, RegistryConstantResolver::scanTagClass);
            ResolvedField builtin = map.get(tagId);
            if (builtin != null) return builtin;
        }
        if (registryId != null) {
            syncCustomClasses();
            return CUSTOM_TAGS.get(new TagLookupKey(registryId, tagId));
        }
        return null;
    }

    static ResolvedField findAttribute(Identifier id) {
        if (id == null) return null;
        if (ATTRIBUTES_CACHE == null) {
            ATTRIBUTES_CACHE = scanHolderFields("net.minecraft.world.entity.ai.attributes.Attributes", Attribute.class);
        }
        ResolvedField builtin = ATTRIBUTES_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_ATTRIBUTES.get(id);
    }

    static ResolvedField findMobEffect(Identifier id) {
        if (id == null) return null;
        if (MOB_EFFECTS_CACHE == null) {
            MOB_EFFECTS_CACHE = scanHolderFields("net.minecraft.world.effect.MobEffects", MobEffect.class);
        }
        ResolvedField builtin = MOB_EFFECTS_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_MOB_EFFECTS.get(id);
    }

    static ResolvedField findSoundEvent(Identifier id) {
        if (id == null) return null;
        if (SOUND_EVENTS_CACHE == null) {
            Map<Identifier, ResolvedField> map = new HashMap<>();
            try {
                Class<?> cls = Class.forName("net.minecraft.sounds.SoundEvents");
                for (Field f : cls.getFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    Object val = f.get(null);
                    if (val instanceof Holder<?> h) {
                        h.unwrapKey().ifPresent(k -> map.putIfAbsent(k.identifier(), new ResolvedField(cls, f.getName(), true)));
                    } else if (val instanceof SoundEvent se) {
                        Identifier key = BuiltInRegistries.SOUND_EVENT.getKey(se);
                        if (key != null) {
                            map.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            SOUND_EVENTS_CACHE = map;
        }
        ResolvedField builtin = SOUND_EVENTS_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_SOUND_EVENTS.get(id);
    }

    static ResolvedField findBlock(Identifier id) {
        if (id == null) return null;
        if (BLOCKS_CACHE == null) {
            Map<Identifier, ResolvedField> map = new HashMap<>();
            try {
                Class<?> cls = Class.forName("net.minecraft.world.level.block.Blocks");
                for (Field f : cls.getFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    Object val = f.get(null);
                    if (val instanceof Block b) {
                        Identifier key = BuiltInRegistries.BLOCK.getKey(b);
                        if (key != null) {
                            map.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            BLOCKS_CACHE = map;
        }
        ResolvedField builtin = BLOCKS_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_BLOCKS.get(id);
    }

    static ResolvedField findItem(Identifier id) {
        if (id == null) return null;
        if (ITEMS_CACHE == null) {
            Map<Identifier, ResolvedField> map = new HashMap<>();
            try {
                Class<?> cls = Class.forName("net.minecraft.world.item.Items");
                for (Field f : cls.getFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    Object val = f.get(null);
                    if (val instanceof Item item) {
                        Identifier key = BuiltInRegistries.ITEM.getKey(item);
                        if (key != null) {
                            map.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            ITEMS_CACHE = map;
        }
        ResolvedField builtin = ITEMS_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_ITEMS.get(id);
    }

    static ResolvedField findFluid(Identifier id) {
        if (id == null) return null;
        if (FLUIDS_CACHE == null) {
            Map<Identifier, ResolvedField> map = new HashMap<>();
            try {
                Class<?> cls = Class.forName("net.minecraft.world.level.material.Fluids");
                for (Field f : cls.getFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    Object val = f.get(null);
                    if (val instanceof Fluid fl) {
                        Identifier key = BuiltInRegistries.FLUID.getKey(fl);
                        if (key != null) {
                            map.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            FLUIDS_CACHE = map;
        }
        ResolvedField builtin = FLUIDS_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_FLUIDS.get(id);
    }

    static ResolvedField findEntityType(Identifier id) {
        if (id == null) return null;
        if (ENTITY_TYPES_CACHE == null) {
            Map<Identifier, ResolvedField> map = new HashMap<>();
            try {
                Class<?> cls = net.minecraft.world.entity.EntityTypes.class;
                for (Field f : cls.getFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    Object val = f.get(null);
                    if (val instanceof EntityType<?> et) {
                        Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(et);
                        if (key != null) {
                            map.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            ENTITY_TYPES_CACHE = map;
        }
        ResolvedField builtin = ENTITY_TYPES_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_ENTITY_TYPES.get(id);
    }

    static ResolvedField findDamageTypeKey(Identifier id) {
        if (id == null) return null;
        if (DAMAGE_TYPES_CACHE == null) {
            Map<Identifier, ResolvedField> map = new HashMap<>();
            try {
                Class<?> cls = Class.forName("net.minecraft.world.damagesource.DamageTypes");
                for (Field f : cls.getFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    Object val = f.get(null);
                    if (val instanceof ResourceKey<?> rk) {
                        map.putIfAbsent(rk.identifier(), new ResolvedField(cls, f.getName(), false));
                    }
                }
            } catch (Throwable ignored) {
            }
            DAMAGE_TYPES_CACHE = map;
        }
        ResolvedField builtin = DAMAGE_TYPES_CACHE.get(id);
        if (builtin != null) return builtin;
        syncCustomClasses();
        return CUSTOM_DAMAGE_TYPES.get(id);
    }

    private static void syncCustomClasses() {
        for (Class<?> cls : JavaDatagenRegistry.getConstantClasses()) {
            if (SCANNED_CUSTOM_CLASSES.add(cls)) {
                scanCustomConstantClass(cls);
            }
        }
    }

    private static void scanCustomConstantClass(Class<?> cls) {
        try {
            for (Field f : cls.getFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                Object val;
                try {
                    val = f.get(null);
                } catch (Throwable ignored) {
                    continue;
                }
                if (val == null) continue;

                if (val instanceof DataComponentType<?> dct) {
                    Identifier key = BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE.getKey(dct);
                    if (key != null) {
                        CUSTOM_EFFECT_COMPONENTS.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                    }
                } else if (val instanceof TagKey<?> tk) {
                    CUSTOM_TAGS.putIfAbsent(
                            new TagLookupKey(tk.registry().identifier(), tk.location()),
                            new ResolvedField(cls, f.getName(), false)
                    );
                } else if (val instanceof Holder<?> h) {
                    Optional<? extends ResourceKey<?>> keyOpt = h.unwrapKey();
                    if (keyOpt.isPresent()) {
                        ResourceKey<?> rk = keyOpt.get();
                        Identifier regId = rk.registry();
                        if (Registries.ATTRIBUTE.identifier().equals(regId)) {
                            CUSTOM_ATTRIBUTES.putIfAbsent(rk.identifier(), new ResolvedField(cls, f.getName(), true));
                        } else if (Registries.MOB_EFFECT.identifier().equals(regId)) {
                            CUSTOM_MOB_EFFECTS.putIfAbsent(rk.identifier(), new ResolvedField(cls, f.getName(), true));
                        } else if (Registries.SOUND_EVENT.identifier().equals(regId)) {
                            CUSTOM_SOUND_EVENTS.putIfAbsent(rk.identifier(), new ResolvedField(cls, f.getName(), true));
                        }
                    }
                } else if (val instanceof SoundEvent se) {
                    Identifier key = BuiltInRegistries.SOUND_EVENT.getKey(se);
                    if (key != null) {
                        CUSTOM_SOUND_EVENTS.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                    }
                } else if (val instanceof Block b) {
                    Identifier key = BuiltInRegistries.BLOCK.getKey(b);
                    if (key != null) {
                        CUSTOM_BLOCKS.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                    }
                } else if (val instanceof Item item) {
                    Identifier key = BuiltInRegistries.ITEM.getKey(item);
                    if (key != null) {
                        CUSTOM_ITEMS.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                    }
                } else if (val instanceof Fluid fl) {
                    Identifier key = BuiltInRegistries.FLUID.getKey(fl);
                    if (key != null) {
                        CUSTOM_FLUIDS.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                    }
                } else if (val instanceof EntityType<?> et) {
                    Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(et);
                    if (key != null) {
                        CUSTOM_ENTITY_TYPES.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                    }
                } else if (val instanceof ResourceKey<?> rk) {
                    if (Registries.DAMAGE_TYPE.identifier().equals(rk.registry())) {
                        CUSTOM_DAMAGE_TYPES.putIfAbsent(rk.identifier(), new ResolvedField(cls, f.getName(), false));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void scanEffectComponents(Map<Identifier, ResolvedField> map, String classFqcn) {
        try {
            Class<?> cls = Class.forName(classFqcn);
            for (Field f : cls.getFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                Object val = f.get(null);
                if (val instanceof DataComponentType<?> dct) {
                    Identifier key = BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE.getKey(dct);
                    if (key != null) {
                        map.putIfAbsent(key, new ResolvedField(cls, f.getName(), false));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static Map<Identifier, ResolvedField> scanTagClass(String classFqcn) {
        Map<Identifier, ResolvedField> map = new HashMap<>();
        try {
            Class<?> cls = Class.forName(classFqcn);
            for (Field f : cls.getFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                Object val = f.get(null);
                if (val instanceof TagKey<?> tk) {
                    map.putIfAbsent(tk.location(), new ResolvedField(cls, f.getName(), false));
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    private static Map<Identifier, ResolvedField> scanHolderFields(String classFqcn, Class<?> expectedValueClass) {
        Map<Identifier, ResolvedField> map = new HashMap<>();
        try {
            Class<?> cls = Class.forName(classFqcn);
            for (Field f : cls.getFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                Object val = f.get(null);
                if (val instanceof Holder<?> h) {
                    Optional<? extends ResourceKey<?>> key = h.unwrapKey();
                    if (key.isPresent() && expectedValueClass.isInstance(h.value())) {
                        map.putIfAbsent(key.get().identifier(), new ResolvedField(cls, f.getName(), true));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }
}
