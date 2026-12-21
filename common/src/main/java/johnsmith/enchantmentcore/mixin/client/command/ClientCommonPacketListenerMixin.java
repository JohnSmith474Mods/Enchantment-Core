package johnsmith.enchantmentcore.mixin.client.command;

import johnsmith.enchantmentcore.client.command.EnchantmentCoreClientCommands;
import johnsmith.enchantmentcore.client.tooltip.DefaultTooltipFormatter;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Merges Enchantment Core's client-side subcommands ({@code describe}, {@code create}, {@code edit})
 * into the client's command suggestion tree when the server sends the command tree packet.
 */
@Mixin(value = ClientCommonPacketListenerImpl.class, priority = 1100)
public abstract class ClientCommonPacketListenerMixin {

    @Shadow
    protected SuggestionBox commandSuggestions;

    @SuppressWarnings("unchecked")
    @Inject(method = "handleCommands", at = @At("TAIL"))
    private void enchantment_core$mergeClientCommandSuggestions(ClientboundCommandsPacket packet, CallbackInfo ci) {
        DefaultTooltipFormatter.clearReportedWarnings();
        if (this.commandSuggestions != null) {
            var dispatcher = ((CommandBoxAccessor<SuggestionContext>) (Object) this.commandSuggestions).enchantment_core$getDispatcher();
            if (dispatcher != null) {
                EnchantmentCoreClientCommands.register(
                        dispatcher,
                        (source, msg) -> {},
                        (source, msg) -> {}
                );
            }
        }
    }
}
