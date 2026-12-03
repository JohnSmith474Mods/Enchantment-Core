package johnsmith.enchantmentcore.mixin.client.command;

import com.mojang.brigadier.CommandDispatcher;

import johnsmith.enchantmentcore.client.command.EnchantmentCoreClientCommands;
import johnsmith.enchantmentcore.client.tooltip.DefaultTooltipFormatter;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bridges Enchantment Core's client-side subcommands ({@code describe}, {@code create}, {@code edit})
 * into the client's command suggestion tree and command submission pipeline.
 * <p>
 * Because Enchantment Core also registers server-side subcommands under the same
 * {@code /enchantment_core} root literal ({@code import}, {@code export}, {@code spellfield}),
 * registering {@code /enchantment_core} on loader client-command dispatchers causes those dispatchers
 * to intercept server subcommands and fail with {@code dispatcherUnknownArgument}. Handling both
 * suggestion merging and selective client execution here avoids that collision across Fabric, Forge,
 * and NeoForge.
 */
@Mixin(value = ClientPacketListener.class, priority = 1100)
public abstract class ClientPacketListenerMixin {

    @Shadow
    private CommandDispatcher<ClientSuggestionProvider> commands;

    @Inject(method = "handleCommands", at = @At("TAIL"))
    private void enchantment_core$mergeClientCommandSuggestions(ClientboundCommandsPacket packet, CallbackInfo ci) {
        DefaultTooltipFormatter.clearReportedWarnings();
        if (this.commands != null) {
            EnchantmentCoreClientCommands.register(
                    this.commands,
                    (source, msg) -> {},
                    (source, msg) -> {}
            );
        }
    }

    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void enchantment_core$dispatchClientSubcommands(String command, CallbackInfo ci) {
        if (EnchantmentCoreClientCommands.tryExecute(command)) {
            ci.cancel();
        }
    }
}
