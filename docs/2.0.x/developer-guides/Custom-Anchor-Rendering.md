---
description: "Guide to rendering Spell Field Anchors in Enchantment Core 2.0.x: 2D animated sprite sheets via AnchorVisualConfig and custom 3D models via AnchorRendererRegistry and Minecraft 26.1's SubmitNodeCollector."
---

# Custom Anchor Rendering

Every `SpellFieldAnchorEntity` syncs an `AnchorVisualConfig` (`johnsmith.enchantmentcore.api.enchantment.spellfield.entity.AnchorVisualConfig`) to nearby clients (`clientTrackingRange = 64`, `updateInterval = 1`). `SpellFieldAnchorRenderer` supports two visual modes out of the box:

1. **Zero-Code 2D Animated Billboard Sprites** (driven purely by JSON `texture`, `frame_count`, `ticks_per_frame`, `scale`, and `tint`).
2. **Custom 3D Programmatic Renderers** registered via **`AnchorRendererRegistry`** and **`AnchorModelRenderer`** using Minecraft 26.1's `EntityRenderState` + `SubmitNodeCollector` pipeline.

---

## Mode 1: 2D Animated Billboard Sprites (JSON Only)

Supply `texture` inside `visual_config` (and omit `model_id`). `SpellFieldAnchorRenderer` automatically slices vertical sprite sheets across `frame_count` frames, advances frames every `ticks_per_frame` ticks, faces the camera (`state.cameraOrientation`), and renders a full-bright, double-sided translucent quad tinted with `tint` (`0xRRGGBB`, default `0xFFFFFF`):

{% code title="AnchorVisualConfig (2D Billboard JSON)" %}
```json
"visual_config": {
  "texture": "my_mod:textures/entity/arcane_sigil.png",
  "scale": 1.5,
  "frame_count": 6,
  "ticks_per_frame": 3,
  "tint": 11141375
}
```
{% endcode %}

---

## Mode 2: Custom 3D Renderers (`AnchorRendererRegistry`)

When `visual_config` specifies `"model_id": "my_mod:arcane_crystal"`, `SpellFieldAnchorRenderer` looks up that `Identifier` in `AnchorRendererRegistry`. If a renderer is registered, it delegates directly to `AnchorModelRenderer#submit(...)`.

{% hint style="warning" %}
**Breaking Change from 1.1.x (Minecraft 26.1 Render Pipeline):** `AnchorModelRenderer` no longer receives `(Entity, float, float, PoseStack, MultiBufferSource, int)`. In Enchantment Core 2.0.0, it uses Minecraft 26.1's extracted render state and submission queue:
`void submit(SpellFieldAnchorRenderState state, PoseStack poseStack, SubmitNodeCollector nodeCollector, CameraRenderState cameraRenderState)`
{% endhint %}

### Inspecting `SpellFieldAnchorRenderState`

`SpellFieldAnchorRenderer.SpellFieldAnchorRenderState` (extending `EntityRenderState`) exposes these extracted public fields for your renderer:

| Field | Type | Description |
| :--- | :--- | :--- |
| `modelIdStr` | `String` | Serialized `model_id` string |
| `textureStr` | `String` | Optional `texture` string from `visual_config` |
| `visualScale` | `float` | Scale multiplier from `visual_config.scale` |
| `visualFrames` | `int` | Sprite sheet frame count |
| `visualTickRate` | `int` | Ticks per frame |
| `visualTint` | `int` | `0xRRGGBB` tint integer |
| `tickCount` | `int` | Anchor age in ticks (use `state.ageInTicks` for smooth interpolated animation) |
| `cameraOrientation` | `org.joml.Quaternionf` | Active camera billboard orientation |

### Implementing `AnchorModelRenderer`

{% code title="ArcaneCrystalRenderer.java" %}
```java
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import johnsmith.enchantmentcore.api.client.render.AnchorModelRenderer;
import johnsmith.enchantmentcore.client.render.SpellFieldAnchorRenderer.SpellFieldAnchorRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

public final class ArcaneCrystalRenderer implements AnchorModelRenderer {
    private static final Identifier DEFAULT_TEXTURE =
        Identifier.fromNamespaceAndPath("my_mod", "textures/entity/arcane_crystal.png");

    @Override
    public void submit(
        SpellFieldAnchorRenderState state,
        PoseStack poseStack,
        SubmitNodeCollector nodeCollector,
        @Nullable CameraRenderState cameraRenderState
    ) {
        Identifier texture = state.textureStr.isEmpty()
            ? DEFAULT_TEXTURE
            : Identifier.parse(state.textureStr);

        float scale = state.visualScale;
        int r = (state.visualTint >> 16) & 0xFF;
        int g = (state.visualTint >> 8) & 0xFF;
        int b = state.visualTint & 0xFF;

        poseStack.pushPose();
        poseStack.translate(0.0, 0.5 * scale, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(state.ageInTicks * 4.0F));
        poseStack.scale(scale, scale, scale);

        nodeCollector.submitCustomGeometry(
            poseStack,
            RenderTypes.entityTranslucentCullItemTarget(texture),
            (pose, consumer) -> {
                // Emit custom crystal faces using pose & consumer with full-bright light (0x00F000F0)
                // and OverlayTexture.NO_OVERLAY, tinted by (r, g, b, 255).
            }
        );

        poseStack.popPose();
    }
}
```
{% endcode %}

{% hint style="info" %}
**Off-World GUI Preview Safety:** `cameraRenderState` may be `null` when an anchor renderer is invoked inside off-world GUI previews. Always guard any access to `cameraRenderState` with a null check.
{% endhint %}

### Registering Across Loaders

Register your `AnchorModelRenderer` during client initialization (safe for parallel mod loading—`AnchorRendererRegistry` is backed by a `ConcurrentHashMap`):

{% tabs %}
{% tab title="Fabric" %}
{% code title="MyModFabricClient.java" %}
```java
import johnsmith.enchantmentcore.api.client.render.AnchorRendererRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.resources.Identifier;

public final class MyModFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AnchorRendererRegistry.register(
            Identifier.fromNamespaceAndPath("my_mod", "arcane_crystal"),
            new ArcaneCrystalRenderer()
        );
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="Forge" %}
{% code title="MyModForgeClient.java" %}
```java
import johnsmith.enchantmentcore.api.client.render.AnchorRendererRegistry;
import net.minecraft.resources.Identifier;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

public final class MyModForgeClient {
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AnchorRendererRegistry.register(
            Identifier.fromNamespaceAndPath("my_mod", "arcane_crystal"),
            new ArcaneCrystalRenderer()
        ));
    }
}
```
{% endcode %}
{% endtab %}

{% tab title="NeoForge" %}
{% code title="MyModNeoForgeClient.java" %}
```java
import johnsmith.enchantmentcore.api.client.render.AnchorRendererRegistry;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class MyModNeoForgeClient {
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AnchorRendererRegistry.register(
            Identifier.fromNamespaceAndPath("my_mod", "arcane_crystal"),
            new ArcaneCrystalRenderer()
        ));
    }
}
```
{% endcode %}
{% endtab %}
{% endtabs %}

### Referencing Your Custom Model in JSON

{% code title="AnchorVisualConfig (3D Custom Model JSON)" %}
```json
"visual_config": {
  "model_id": "my_mod:arcane_crystal",
  "texture": "my_mod:textures/entity/arcane_crystal_alt.png",
  "scale": 1.25,
  "tint": 16755200
}
```
{% endcode %}

You can query all registered model IDs at runtime (for example, to populate autocomplete suggestions in an editor inspector) via **`AnchorRendererRegistry.getRegisteredIds()`**, which returns an unmodifiable `Set<Identifier>`.
