package johnsmith.enchantmentcore.mixin.client.command;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandBox;
import net.minecraft.commands.ParseContext;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CommandBox.class)
public interface CommandBoxAccessor<C extends ParseContext> {

    @Accessor("dispatcher")
    CommandDispatcher<C> enchantment_core$getDispatcher();
}
