package johnsmith.enchantmentcore.mixin.client.render;

import johnsmith.enchantmentcore.client.render.TransparencyRenderHelper;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts static factory methods in the RenderType class.
 * Substitutes opaque and cutout render pipelines with translucent equivalents if an alpha multiplier is active.
 */
@Mixin(RenderTypes.class)
public class RenderTypeMixin {

    /**
     * Intercepts the entitySolid render type request.
     * Substitutes the render type with entityTranslucentCull if an alpha multiplier is active.
     *
     * @param location The resource location of the texture.
     * @param cir      The callback information returnable.
     */
    @Inject(method = "entitySolid(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void enchantment_core$upgradeEntitySolid(Identifier location, CallbackInfoReturnable<RenderType> cir) {
        if (TransparencyRenderHelper.isAlphaActive()) {
            cir.setReturnValue(RenderTypes.entityTranslucentCull(location));
        }
    }

    /**
     * Intercepts the entitySolidGlint render type request (used by enchanted special models such as shields and tridents).
     * Substitutes the render type with entityTranslucentCull if an alpha multiplier is active.
     *
     * @param location The resource location of the texture.
     * @param cir      The callback information returnable.
     */
    @Inject(method = "entitySolidGlint(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void enchantment_core$upgradeEntitySolidGlint(Identifier location, CallbackInfoReturnable<RenderType> cir) {
        if (TransparencyRenderHelper.isAlphaActive()) {
            cir.setReturnValue(RenderTypes.entityTranslucentCull(location));
        }
    }

    /**
     * Intercepts the entitySolidZOffsetForward render type request.
     * Substitutes the render type with entityTranslucentCull if an alpha multiplier is active.
     *
     * @param location The resource location of the texture.
     * @param cir      The callback information returnable.
     */
    @Inject(method = "entitySolidZOffsetForward(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void enchantment_core$upgradeEntitySolidZOffsetForward(Identifier location, CallbackInfoReturnable<RenderType> cir) {
        if (TransparencyRenderHelper.isAlphaActive()) {
            cir.setReturnValue(RenderTypes.entityTranslucentCull(location));
        }
    }

    /**
     * Intercepts the entityCutoutCull render type request.
     * Substitutes the render type with entityTranslucentCull if an alpha multiplier is active.
     *
     * @param location The resource location of the texture.
     * @param cir      The callback information returnable.
     */
    @Inject(method = "entityCutoutCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void enchantment_core$upgradeEntityCutoutCull(Identifier location, CallbackInfoReturnable<RenderType> cir) {
        if (TransparencyRenderHelper.isAlphaActive()) {
            cir.setReturnValue(RenderTypes.entityTranslucentCull(location));
        }
    }

    /**
     * Intercepts the entityCutout (no-cull) render type request (both single-arg and two-arg overloads).
     * Substitutes the render type with entityTranslucent if an alpha multiplier is active.
     * Preserves the no-cull geometry and outline properties.
     *
     * @param location       The resource location of the texture.
     * @param affectsOutline Whether the render type affects entity outlines.
     * @param cir            The callback information returnable.
     */
    @Inject(method = "entityCutout(Lnet/minecraft/resources/Identifier;Z)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void enchantment_core$upgradeEntityCutoutNoCull(Identifier location, boolean affectsOutline, CallbackInfoReturnable<RenderType> cir) {
        if (TransparencyRenderHelper.isAlphaActive()) {
            // Reverts to standard translucent to preserve the No-Cull geometry contract
            cir.setReturnValue(RenderTypes.entityTranslucent(location, affectsOutline));
        }
    }

    /**
     * Intercepts the entityCutoutZOffset render type request (both single-arg and two-arg overloads).
     * Substitutes the render type with entityTranslucent if an alpha multiplier is active.
     *
     * @param location       The resource location of the texture.
     * @param affectsOutline Whether the render type affects entity outlines.
     * @param cir            The callback information returnable.
     */
    @Inject(method = "entityCutoutZOffset(Lnet/minecraft/resources/Identifier;Z)Lnet/minecraft/client/renderer/rendertype/RenderType;", at = @At("HEAD"), cancellable = true)
    private static void enchantment_core$upgradeEntityCutoutZOffset(Identifier location, boolean affectsOutline, CallbackInfoReturnable<RenderType> cir) {
        if (TransparencyRenderHelper.isAlphaActive()) {
            cir.setReturnValue(RenderTypes.entityTranslucent(location, affectsOutline));
        }
    }
}