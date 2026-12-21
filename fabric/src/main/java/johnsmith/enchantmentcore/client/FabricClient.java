package johnsmith.enchantmentcore.client;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.enchantment.spellfield.entity.SpellFieldAnchorEntity;
import johnsmith.enchantmentcore.client.render.SpellFieldAnchorRenderer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

public class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CommonClient.initialize();
        Registry.register(
                BuiltInClientRegistries.ENTITY_RENDERER,
                Identifier.fromNamespaceAndPath(Constants.MOD_ID, "spell_field_anchor"),
                (EntityRendererProvider<SpellFieldAnchorEntity>) SpellFieldAnchorRenderer::new
        );
        ClientTickEvents.END_CLIENT_TICK.register(client -> CommonClient.tick());
    }
}