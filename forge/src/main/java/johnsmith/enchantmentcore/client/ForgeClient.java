package johnsmith.enchantmentcore.client;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.enchantment.spellfield.entity.SpellFieldAnchorEntity;
import johnsmith.enchantmentcore.client.render.SpellFieldAnchorRenderer;

import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.RegisterEvent;

public class ForgeClient {

    /**
     * Executes strict client-side initialization, segregating visual APIs from the dedicated server.
     *
     * @param context  The Java FML mod loading context.
     * @param busGroup The primary Mod bus group required for non-static event mapping.
     */
    public static void initialize(FMLJavaModLoadingContext context, BusGroup busGroup) {
        // Explicitly bind client events to their localized and static buses
        FMLClientSetupEvent.getBus(busGroup).addListener(ForgeClient::onClientSetup);
        RegisterEvent.getBus(busGroup).addListener(ForgeClient::registerRenderers);
        TickEvent.ClientTickEvent.Post.BUS.addListener(ForgeClient::onClientTick);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(CommonClient::initialize);
    }

    private static void registerRenderers(RegisterEvent event) {
        event.register(
                ClientRegistries.ENTITY_RENDERER,
                Identifier.fromNamespaceAndPath(Constants.MOD_ID, "spell_field_anchor"),
                () -> (EntityRendererProvider<SpellFieldAnchorEntity>) SpellFieldAnchorRenderer::new
        );
    }

    private static void onClientTick(TickEvent.ClientTickEvent.Post event) {
        CommonClient.tick();
    }
}