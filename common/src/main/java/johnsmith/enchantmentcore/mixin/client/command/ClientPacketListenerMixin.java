package johnsmith.enchantmentcore.mixin.client.command;

import johnsmith.enchantmentcore.client.command.EnchantmentCoreClientCommands;

import net.minecraft.client.multiplayer.ClientPacketListener;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts outgoing client-side {@code /enchantment_core} subcommands ({@code describe},
 * {@code create}, {@code edit}) so they execute locally without colliding with server subcommands
 * under the same root literal.
 */
@Mixin(value = ClientPacketListener.class, priority = 1100)
public abstract class ClientPacketListenerMixin {

    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void enchantment_core$dispatchClientSubcommands(String command, CallbackInfo ci) {
        if (EnchantmentCoreClientCommands.tryExecute(command)) {
            ci.cancel();
        }
    }
}
