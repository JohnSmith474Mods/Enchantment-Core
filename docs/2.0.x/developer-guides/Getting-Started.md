---
description: "MultiLoader Gradle setup for Enchantment Core 2.0.x on Minecraft 26.1 (Java 25) across Common, Fabric, Forge, and NeoForge, plus Config Overhauled 2.0 integration and property mirroring."
---

# Getting Started & Setup

Enchantment Core 2.0.x targets **Minecraft 26.1+** and **Java 25** across **Fabric**, **Forge**, and **NeoForge**, and requires **[Config Overhauled 2.0.0+](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/getting-started)** (`>=2.0.0 <3.0.0`).

---

## Gradle Dependencies

Add the Modrinth Maven repository in your root `build.gradle` (or `settings.gradle`), then declare both **Config Overhauled** and **Enchantment Core** for your target loader(s).

{% code title="gradle.properties" %}
```properties
minecraft_version=26.1
java_version=25

config_overhauled_version=2.0.0
enchantment_core_version=2.0.0
```
{% endcode %}

{% code title="build.gradle (root)" %}
```groovy
allprojects {
    repositories {
        mavenCentral()
        maven {
            name = "Modrinth"
            url = "https://api.modrinth.com/maven"
            content {
                includeGroup "maven.modrinth"
            }
        }
    }
}
```
{% endcode %}

{% tabs %}
{% tab title="Common (MultiLoader)" %}
{% code title="common/build.gradle" %}
```groovy
dependencies {
    compileOnly "maven.modrinth:config-overhauled:${config_overhauled_version}+${minecraft_version}-neoforge"
    compileOnly "maven.modrinth:enchantment-core:${enchantment_core_version}+${minecraft_version}-neoforge"
}
```
{% endcode %}
{% endtab %}

{% tab title="Fabric" %}
{% code title="fabric/build.gradle" %}
```groovy
dependencies {
    implementation "maven.modrinth:config-overhauled:${config_overhauled_version}+${minecraft_version}-fabric"
    implementation "maven.modrinth:enchantment-core:${enchantment_core_version}+${minecraft_version}-fabric"
}
```
{% endcode %}
{% endtab %}

{% tab title="Forge" %}
{% code title="forge/build.gradle" %}
```groovy
dependencies {
    implementation "maven.modrinth:config-overhauled:${config_overhauled_version}+${minecraft_version}-forge"
    implementation "maven.modrinth:enchantment-core:${enchantment_core_version}+${minecraft_version}-forge"
}
```
{% endcode %}
{% endtab %}

{% tab title="NeoForge" %}
{% code title="neoforge/build.gradle" %}
```groovy
dependencies {
    implementation "maven.modrinth:config-overhauled:${config_overhauled_version}+${minecraft_version}-neoforge"
    implementation "maven.modrinth:enchantment-core:${enchantment_core_version}+${minecraft_version}-neoforge"
}
```
{% endcode %}
{% endtab %}
{% endtabs %}

{% hint style="info" %}
**Minecraft 26.1 Is Unobfuscated:** All three loaders (Fabric Loom `1.15.5+`, ForgeGradle `7+`, ModDevGradle `2+`) consume unobfuscated Mojmap artifacts directly—no `modImplementation` remapping wrapper is needed on Minecraft 26.1+.
{% endhint %}

---

## Mod Metadata Dependencies

Declare `enchantment_core` (and `config_overhauled`) in your loader metadata files so loaders enforce version bounds and ordering (`BEFORE` on Forge/NeoForge):

{% tabs %}
{% tab title="Fabric (fabric.mod.json)" %}
{% code title="fabric/src/main/resources/fabric.mod.json" %}
```json
{
  "depends": {
    "minecraft": ">=26.1 <26.2",
    "java": ">=25",
    "config_overhauled": ">=2.0.0 <3.0.0",
    "enchantment_core": ">=2.0.0 <3.0.0"
  }
}
```
{% endcode %}
{% endtab %}

{% tab title="Forge (mods.toml)" %}
{% code title="forge/src/main/resources/META-INF/mods.toml" %}
```toml
[[dependencies.my_mod]]
modId = "config_overhauled"
mandatory = true
versionRange = "[2.0.0,3.0.0)"
ordering = "BEFORE"
side = "BOTH"

[[dependencies.my_mod]]
modId = "enchantment_core"
mandatory = true
versionRange = "[2.0.0,3.0.0)"
ordering = "BEFORE"
side = "BOTH"
```
{% endcode %}
{% endtab %}

{% tab title="NeoForge (neoforge.mods.toml)" %}
{% code title="neoforge/src/main/resources/META-INF/neoforge.mods.toml" %}
```toml
[[dependencies.my_mod]]
modId = "config_overhauled"
type = "required"
versionRange = "[2.0.0,3.0.0)"
ordering = "BEFORE"
side = "BOTH"

[[dependencies.my_mod]]
modId = "enchantment_core"
type = "required"
versionRange = "[2.0.0,3.0.0)"
ordering = "BEFORE"
side = "BOTH"
```
{% endcode %}
{% endtab %}
{% endtabs %}

---

## Config Overhauled 2.0 Integration

Enchantment Core automatically registers its custom dynamic property types (`enchantment_core:enchantable_item_list` and `enchantment_core:slot_list`) and globally binds their GUI widgets (`EnchantmentCoreWidgets.registerGlobal()`) during client startup. Any dependent mod whose enchantments reference its own `ConfigManager` receives the custom Enchantable Item and Equipment Slot selectors automatically—zero client boilerplate required.

### Routing Imported Enchantments to a Sub-Config

If your mod splits enchantments into a dedicated Config Overhauled 2.0 sub-config (mirroring Enchantment Core's `enchantments` sub-config), register your target container ID during common initialization so `/enchantment_core import` targets it by default:

{% code title="MyModCommon.java" %}
```java
import johnsmith.enchantmentcore.api.registry.ValueImporterRegistry;

public final class MyModCommon {
    public static void initialize() {
        ValueImporterRegistry.registerTargetConfigId("my_mod", "enchantments");
    }
}
```
{% endcode %}

### Mirroring Combat Rules (`MirrorableProperty`)

Enchantment Core opts `Config.BOUNDED_PROTECTION_NUMERATOR` (`main/general.combat_rules.protection_numerator`) and `Config.BOUNDED_PROTECTION_DENOMINATOR` (`main/general.combat_rules.protection_denominator`) into Config Overhauled 2.0's [Property Mirroring](https://johnsmith474mods.gitbook.io/config-overhauled/2.0.x/property-mirroring). Dependent overhaul mods can surface those live combat rules inside their own config screens and supply custom defaults while sharing the exact same backing value on disk.

---

## Safe MultiLoader Initialization Checklist

* **Do not mutate `BuiltInRegistries` during class loading.** Keep static `ResourceKey` holders and common init free of direct `Registry.register(...)` calls; register custom codecs, effects, and entities inside each loader's lifecycle (`ModInitializer` on Fabric, `RegisterEvent` on Forge/NeoForge).
* **Register client-only hooks in client entrypoints only:**
  * `TooltipFormatterRegistry.registerFormatter(...)`
  * `AnchorRendererRegistry.register(...)`
  * `DesignerRegistry.register*(...)` and `JavaDatagenRegistry.register*(...)`
* **Thread safety:** All Enchantment Core 2.0.0 registries (`TooltipFormatterRegistry`, `DynamicDescriptionFormatter`, `DataTransformerRegistry`, `ValueImporterRegistry`, `ValueExporterRegistry`, `AnchorRendererRegistry`, `DesignerRegistry`, `JavaDatagenRegistry`, `SpellFieldEventDispatcher`) are thread-safe and safe to call during parallel mod loading on Forge and NeoForge.
