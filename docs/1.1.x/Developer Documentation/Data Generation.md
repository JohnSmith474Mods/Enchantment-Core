---
description: "Set up a single-source-of-truth multi-loader data generation pipeline for Enchantment Core 1.1.x and inject Config Overhauled wrappers."
---

# Data Generation

While writing JSON files by hand is perfectly valid, it can quickly become tedious and prone to syntax errors—especially when dealing with deeply nested objects like the Spell Field API. Thankfully, `EnchantmentCore` is built natively on Mojang's serialization framework DataFixerUpper utilizing Codecs. This means every component, effect, and parameter fully supports Minecraft's Data Generation (Datagen) ecosystem.

When maintaining a mod across Fabric, Forge, and NeoForge, duplicating data generation logic is an immense waste of time. Because the output of datagen (JSON files) is platform-agnostic, you can establish a **Single Source of Truth** for your entire workspace.

This guide covers how to set up a unified datagen pipeline, construct enchantments scalably, and seamlessly integrate dynamic configuration wrappers.

---

## 1. Workspace Setup

The strategy is to write all Data Providers using vanilla APIs inside the `common` project, execute the Data Generator using your preferred loader platform as the "driver," and route the output back into a shared `generated` folder within `common`.

### 1.1 Common Project Configuration

First, instruct Gradle to treat a newly created `generated` directory inside `common` as a valid resource folder, and expose the directories to the platform projects.

{% code title="common/build.gradle" %}
```groovy
sourceSets {
    main {
        resources {
            // Include standard resources
            srcDirs += ['src/main/resources']
            // Include our routed datagen output
            srcDirs += ['src/main/generated']
        }
    }
}

artifacts {
    // Expose directory elements to platform projects
    commonJava sourceSets.main.java.sourceDirectories.elements
    commonResources sourceSets.main.resources.sourceDirectories.elements
}
```
{% endcode %}

### 1.2 Multiloader Dependency Fix

Due to strict type enforcement in Gradle 8+, the multiloader script needs explicit file collections for the common dependencies. Update the `dependencies` block in your loader convention plugin:

{% code title="buildSrc/src/main/groovy/multiloader-loader.gradle" %}
```groovy
dependencies {
    compileOnly(project(':common')) {
        capabilities {
            requireCapability "$group:$mod_id"
        }
    }
    // Extract source directories into explicit file collections
    commonJava files(project(":common").sourceSets.main.java.srcDirs)
    commonResources files(project(":common").sourceSets.main.resources.srcDirs)
}
```
{% endcode %}

---

## 2. Platform Drivers

You only need to run the datagen task from one platform, but you can configure all of them to support it.

{% tabs %}
{% tab title="Fabric" %}
{% code title="fabric/build.gradle" %}
```groovy
loom {
    runs {
        datagen {
            inherit client
            name "Data Generation"
            vmArg "-Dfabric-api.datagen"
            vmArg "-Dfabric-api.datagen.output-dir=${project(":common").file("src/main/generated")}"
            vmArg "-Dfabric-api.datagen.modid=${mod_id}"
            runDir "build/datagen"
        }
    }
}
```
{% endcode %}

{% code title="fabric/src/main/resources/fabric.mod.json" %}
```json
{
    "entrypoints": {
        "fabric-datagen": [
            "com.yourname.yourmod.datagen.FabricDatagenEntrypoint"
        ]
    }
}
```
{% endcode %}

{% code title="FabricDatagenEntrypoint.java" %}
```java
public class FabricDatagenEntrypoint implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator fabricDataGenerator) {
        FabricDataGenerator.Pack pack = fabricDataGenerator.createPack();
        pack.addProvider((output, registries) -> new FabricDynamicRegistryProvider(output, registries) {
            @Override
            protected void configure(HolderLookup.Provider registries, Entries entries) {
                entries.addAll(registries.lookupOrThrow(Registries.ENCHANTMENT));
            }
            @Override
            public String getName() { return "My Mod Datapack"; }
        });
    }

    @Override
    public void buildRegistry(RegistrySetBuilder registryBuilder) {
        registryBuilder.add(Registries.ENCHANTMENT, EnchantmentRegistryBootstrap::bootstrap);
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="NeoForge" %}
{% code title="neoforge/build.gradle" %}
```groovy
neoforge {
    runs {
        data {
            data()
            programArguments.addAll '--mod', mod_id,
                    '--all',
                    '--output', rootProject.file("common/src/main/generated").absolutePath,
                    '--existing', rootProject.file("common/src/main/resources").absolutePath
        }
    }
}
```
{% endcode %}

{% code title="NeoForgeDatagenEntrypoint.java" %}
```java
@EventBusSubscriber(modid = Constants.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public class NeoForgeDatagenEntrypoint {
    @SubscribeEvent
    public static void onGatherData(GatherDataEvent event) {
        DataGenerator generator = event.getGenerator();
        PackOutput output = generator.getPackOutput();
        RegistrySetBuilder builder = new RegistrySetBuilder()
                .add(Registries.ENCHANTMENT, EnchantmentRegistryBootstrap::bootstrap);

        generator.addProvider(
                event.includeServer(),
                new net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider(
                        output, event.getLookupProvider(), builder, Set.of(Constants.MOD_ID)
                )
        );
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="Forge" %}
{% code title="forge/build.gradle" %}
```groovy
minecraft {
    runs {
        data {
            workingDirectory project.file('run-data')
            args '--mod', mod_id,
                 '--all',
                 '--output', rootProject.file("common/src/main/generated").absolutePath,
                 '--existing', rootProject.file("common/src/main/resources").absolutePath
            mods { "${mod_id}" { source sourceSets.main } }
        }
    }
}
```
{% endcode %}

{% code title="ForgeDatagenEntrypoint.java" %}
```java
@Mod.EventBusSubscriber(modid = Constants.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ForgeDatagenEntrypoint {
    @SubscribeEvent
    public static void onGatherData(GatherDataEvent event) {
        DataGenerator generator = event.getGenerator();
        PackOutput output = generator.getPackOutput();
        RegistrySetBuilder builder = new RegistrySetBuilder()
                .add(Registries.ENCHANTMENT, EnchantmentRegistryBootstrap::bootstrap);

        generator.addProvider(
                event.includeServer(),
                new net.minecraftforge.common.data.DatapackBuiltinEntriesProvider(
                        output, event.getLookupProvider(), builder, Set.of(Constants.MOD_ID)
                )
        );
    }
}
```
{% endcode %}
{% endtab %}
{% endtabs %}

---

## 3. Defining Enchantments

If you put all your enchantment logic in a single provider class, it will quickly become an unmanageable monolith. Instead, encapsulate each enchantment in its own class using static properties and Java `Function`s.

This guarantees registry tags and items are evaluated only when the `BootstrapContext` is actually ready and provided by the datagenerator.

{% code title="common/.../datagen/enchantment/ExplosiveStrike.java" %}
```java
package com.example.mod.datagen.enchantment;

import johnsmith.enchantmentcore.api.enchantment.effect.ExplosionDefinition;
import johnsmith.enchantmentcore.api.enchantment.effect.ExplosionEffect;
import johnsmith.enchantmentcore.api.enchantment.value.PolynomialValue;

import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentTarget;
import net.minecraft.world.item.enchantment.LevelBasedValue;

import java.util.Optional;
import java.util.function.Function;

public class ExplosiveStrike {
    // 1. Define the ResourceKey
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(
            Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath("example_mod", "explosive_strike")
    );

    // 2. Build the baseline definition using a Function
    public static final Function<BootstrapContext<Enchantment>, Enchantment.EnchantmentDefinition> DEFINITION = (context) ->
            Enchantment.definition(
                    context.lookup(Registries.ITEM).getOrThrow(ItemTags.SWORD_ENCHANTABLE),
                    2, // Weight
                    5, // Max Level (This will be our fallback value later)
                    Enchantment.dynamicCost(10, 5), // Min cost
                    Enchantment.dynamicCost(30, 5), // Max cost
                    4, // Anvil cost
                    EquipmentSlotGroup.MAINHAND
            );

    // 3. Construct the EnchantmentCore specific payload
    public static final ExplosionEffect EFFECT = new ExplosionEffect(
            LevelBasedValue.constant(1.0f),
            // 3.1 Construct the custom effect payload
            new ExplosionDefinition(
                    // 3.1.1 Construct a LevelBasedValue
                    new PolynomialValue(1.5f, 1.2f, 0.0f, 0.0f),
                    false, // createFire
                    true,  // damageEntities
                    ExplosionDefinition.ExplosionInteraction.NONE,
                    Optional.empty(), // Immune filter
                    Optional.empty(), // Default small particles
                    Optional.empty(), // Default large particles
                    Optional.empty()  // Default sound
            )
    );

    // 4. Assemble the final builder
    public static final Function<BootstrapContext<Enchantment>, Enchantment> ENCHANTMENT = (context) ->
            Enchantment.enchantment(ExplosiveStrike.DEFINITION.apply(context))
                       .withEffect(EnchantmentEffectComponents.POST_ATTACK,
                                   EnchantmentTarget.ATTACKER,
                                   EnchantmentTarget.VICTIM,
                                   ExplosiveStrike.EFFECT
                       ).build(ExplosiveStrike.KEY.location());
}
```
{% endcode %}

Now, your central bootstrap class remains incredibly clean. You simply mass-register your modular enchantments:

{% code title="EnchantmentRegistryBootstrap.java" %}
```java
package com.example.mod.datagen;

import com.example.mod.datagen.enchantment.ExplosiveStrike;

import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.world.item.enchantment.Enchantment;

public class EnchantmentRegistryBootstrap {
    public static void bootstrap(BootstrapContext<Enchantment> context) {
        context.register(ExplosiveStrike.KEY, ExplosiveStrike.ENCHANTMENT.apply(context));
        // context.register(OtherEnchant.KEY, OtherEnchant.ENCHANTMENT.apply(context));
    }
}
```
{% endcode %}

---

## 4. Running Data Generation

Run the Gradle task for your chosen driver platform to serialize the vanilla-compliant JSON files into your `common/src/main/generated/` folder.

{% tabs %}
{% tab title="Fabric" %}
```bash
./gradlew :fabric:runDatagen
```
{% endtab %}

{% tab title="NeoForge" %}
```bash
./gradlew :neoforge:runData
```
{% endtab %}

{% tab title="Forge" %}
```bash
./gradlew :forge:runData
```
{% endtab %}
{% endtabs %}

---

## 5. Injecting Configuration Wrappers

{% hint style="warning" %}
Because `Config Overhauled` dynamic wrappers require live property evaluation to ensure fallback integrity, **they cannot be injected natively during the headless Datagen phase**. The generated files from Step 4 are standard, static vanilla JSONs.
{% endhint %}

To make your enchantments configurable, use Enchantment Core's in-game bulk processor:

{% stepper %}
{% step %}
### Prepare the Data

Move your generated static enchantments from the `generated` folder into your mod's primary `data` folder (e.g., `src/main/resources/data/`). This ensures the game actively loads them when you boot up the client.
{% endstep %}

{% step %}
### Launch the Game

Run the standard Minecraft client environment with your mod installed.
{% endstep %}

{% step %}
### Execute the Import Command

Enter a local single-player world and run the import command to map your enchantments to your configuration registry:

```text
/enchantment_core import <source_namespace> <target_namespace>
```

{% hint style="info" %}
Replace `<source_namespace>` with your mod's namespace. The `<target_namespace>` specifies where the properties will be bound and **must** possess a registered `ConfigManager` via Config Overhauled.
{% endhint %}
{% endstep %}

{% step %}
### Update Your Workspace

The command automatically maps your enchantments through the `DataTransformerRegistry`, injects the `{ "config": {...}, "fallback": ... }` JSON structures, and places the modified files in `enchantment_core/import/<source_namespace>/enchantment/` inside your run directory.
{% endstep %}

{% step %}
### Overwrite Static Files

Move those modified JSON files directly into your `common/src/main/generated/data/<source_namespace>/enchantment/` directory, overwriting the static files.
{% endstep %}
{% endstepper %}

Your datapack is now perfectly formatted and fully bound to runtime configurations! Refer to the `Config Overhauled` [documentation](https://johnsmith474mods.gitbook.io/config-overhauled/1.0.x/graphical-interface-and-localization#localization-data-export) to generate translation keys for the configurable enchantments. If your enchantments use [`PointerValue`](../API%20Reference/Level%20Based%20Values.md#pointer) markers for [Dynamic Descriptions](Advanced%20Implementations/Dynamic%20Descriptions.md), you can also run `/enchantment_core generate_description_keys <target_namespace>` to scaffold a starter `description_keys.json` localization file.