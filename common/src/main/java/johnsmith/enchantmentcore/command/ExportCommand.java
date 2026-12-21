package johnsmith.enchantmentcore.command;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.serialization.JsonOps;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.registry.DataTransformerRegistry;
import johnsmith.enchantmentcore.api.registry.TransformationScope;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantment;

public class ExportCommand {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final SuggestionProvider<CommandSourceStack> SOURCE_SUGGESTIONS = SuggestionProviders.serverOnly((server, context, builder) -> {
        Registry<Enchantment> registry = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Set<String> namespaces = registry.keySet().stream()
                .map(Identifier::getNamespace)
                .collect(Collectors.toSet());
        return SuggestionContext.suggest(namespaces, builder);
    });

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(Constants.MOD_ID)
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .then(Commands.literal("export")
                        .then(Commands.argument("source_namespace", StringArgument.word())
                                .suggests(SOURCE_SUGGESTIONS)
                                // /enchantment_core export <source_namespace> configurable
                                .then(Commands.literal(TransformationScope.CONFIGURABLE.getSerializedName())
                                        .executes(context -> execute(
                                                context.getSource(),
                                                StringArgument.getString(context, "source_namespace"),
                                                TransformationScope.CONFIGURABLE
                                        ))
                                )
                                // /enchantment_core export <source_namespace> pointer
                                .then(Commands.literal(TransformationScope.POINTER.getSerializedName())
                                        .executes(context -> execute(
                                                context.getSource(),
                                                StringArgument.getString(context, "source_namespace"),
                                                TransformationScope.POINTER
                                        ))
                                )
                                // /enchantment_core export <source_namespace> full
                                .then(Commands.literal(TransformationScope.FULL.getSerializedName())
                                        .executes(context -> execute(
                                                context.getSource(),
                                                StringArgument.getString(context, "source_namespace"),
                                                TransformationScope.FULL
                                        ))
                                )
                        )
                )
        );
    }

    private static int execute(CommandSourceStack source, String sourceNamespace, TransformationScope scope) {
        Registry<Enchantment> registry = source.getServer().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Path outputDir = Paths.get("enchantment_core", "export", sourceNamespace, "enchantment");

        try {
            Files.createDirectories(outputDir);
        } catch (IOException e) {
            source.sendFailure(Component.literal("Directory generation failed: " + e.getMessage()));
            return 0;
        }

        int processedCount = 0;
        for (Map.Entry<ResourceKey<Enchantment>, Enchantment> entry : registry.entrySet()) {
            Identifier id = entry.getKey().identifier();
            if (!id.getNamespace().equals(sourceNamespace)) {
                continue;
            }

            JsonElement encoded = Enchantment.DIRECT_CODEC.encodeStart(
                    source.getServer().registryAccess().createSerializationContext(JsonOps.INSTANCE),
                    entry.getValue()
            ).getOrThrow();

            if (!encoded.isJsonObject()) {
                continue;
            }

            JsonObject root = encoded.getAsJsonObject();

            for (DataTransformerRegistry.Transformer transformer : DataTransformerRegistry.getTransformers()) {
                transformer.applyExport(root, scope);
            }

            DataTransformerRegistry.flattenExportedConstants(root, scope);

            File outputFile = outputDir.resolve(id.getPath() + ".json").toFile();
            try (FileWriter writer = new FileWriter(outputFile)) {
                GSON.toJson(root, writer);
                processedCount++;
            } catch (IOException e) {
                Constants.LOG.error("I/O write failure for {}", id, e);
            }
        }

        final int finalCount = processedCount;
        String absolutePath = outputDir.toAbsolutePath().toString();

        source.sendSuccess(() -> Component.literal("Exporting complete (scope: " + scope.getSerializedName() + "). Modified " + finalCount + " records at\n")
                .append(Component.literal(absolutePath)
                        .withStyle(style -> style
                                .withColor(Config.LINK_COLOR.get())
                                .withUnderlined(true)
                                .withClickEvent(new ClickEvent.CopyToClipboard(absolutePath))
                                .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy directory path.")))
                        )
                ), true);
        return finalCount;
    }
}