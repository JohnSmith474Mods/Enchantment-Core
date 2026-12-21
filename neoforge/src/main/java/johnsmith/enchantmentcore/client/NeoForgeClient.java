package johnsmith.enchantmentcore.client;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.enchantment.spellfield.entity.SpellFieldAnchorEntity;
import johnsmith.enchantmentcore.client.render.SpellFieldAnchorRenderer;

import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Constants.MOD_ID, value = Dist.CLIENT)
public class NeoForgeClient {

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(CommonClient::initialize);
    }

    @SubscribeEvent
    public static void registerRenderers(RegisterEvent event) {
        event.register(ClientRegistries.ENTITY_RENDERER, helper -> helper.register(
                Identifier.fromNamespaceAndPath(Constants.MOD_ID, "spell_field_anchor"),
                (EntityRendererProvider<SpellFieldAnchorEntity>) SpellFieldAnchorRenderer::new
        ));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        CommonClient.tick();
    }
}