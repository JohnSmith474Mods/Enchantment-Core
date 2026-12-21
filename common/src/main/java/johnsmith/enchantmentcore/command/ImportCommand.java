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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import johnsmith.configoverhauled.api.core.ConfigContainer;
import johnsmith.configoverhauled.api.core.ConfigManager;
import johnsmith.configoverhauled.api.registry.ConfigRegistry;
import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.registry.DataTransformerRegistry;
import johnsmith.enchantmentcore.api.registry.TransformationScope;
import johnsmith.enchantmentcore.api.registry.ValueImporterRegistry;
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

import org.jetbrains.annotations.Nullable;

public class ImportCommand {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final SuggestionProvider<CommandSourceStack> SOURCE_SUGGESTIONS = SuggestionProviders.serverOnly((server, context, builder) -> {
        Registry<Enchantment> registry = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Set<String> namespaces = registry.keySet().stream()
                .map(Identifier::getNamespace)
                .collect(Collectors.toSet());
        return SuggestionContext.suggest(namespaces, builder);
    });

    private static final SuggestionProvider<CommandSourceStack> TARGET_SUGGESTIONS = SuggestionProviders.serverOnly((server, context, builder) ->
            SuggestionContext.suggest(ConfigRegistry.getDependentModIDs(), builder));

    private static final SuggestionProvider<CommandSourceStack> TARGET_CONFIG_SUGGESTIONS = SuggestionProviders.serverOnly((server, context, builder) -> {
        String targetNamespace;
        try {
            targetNamespace = StringArgument.getString(context, "target_namespace");
        } catch (IllegalArgumentException e) {
            return SuggestionContext.suggest(List.of(ConfigContainer.MAIN_ID), builder);
        }
        ConfigManager manager = ConfigRegistry.getManager(targetNamespace);
        if (manager != null) {
            List<String> configIds = manager.getConfigs().stream()
                    .filter(Objects::nonNull)
                    .map(ConfigContainer::id)
                    .filter(id -> id != null && !id.isBlank())
                    .toList();
            if (!configIds.isEmpty()) {
                return SuggestionContext.suggest(configIds, builder);
            }
        }
        return SuggestionContext.suggest(List.of(ConfigContainer.MAIN_ID), builder);
    });

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(Constants.MOD_ID)
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .then(Commands.literal("import")
                        .then(Commands.argument("source_namespace", StringArgument.word())
                                .suggests(SOURCE_SUGGESTIONS)
                                // /enchantment_core import <source_namespace> pointer
                                .then(Commands.literal(TransformationScope.POINTER.getSerializedName())
                                        .executes(context -> execute(
                                                context.getSource(),
                                                StringArgument.getString(context, "source_namespace"),
                                                null,
                                                null,
                                                TransformationScope.POINTER
                                        ))
                                )
                                // /enchantment_core import <source_namespace> configurable <target_namespace> [<target_config_id>]
                                .then(Commands.literal(TransformationScope.CONFIGURABLE.getSerializedName())
                                        .then(Commands.argument("target_namespace", StringArgument.word())
                                                .suggests(TARGET_SUGGESTIONS)
                                                .executes(context -> execute(
                                                        context.getSource(),
                                                        StringArgument.getString(context, "source_namespace"),
                                                        StringArgument.getString(context, "target_namespace"),
                                                        null,
                                                        TransformationScope.CONFIGURABLE
                                                ))
                                                .then(Commands.argument("target_config_id", StringArgument.word())
                                                        .suggests(TARGET_CONFIG_SUGGESTIONS)
                                                        .executes(context -> execute(
                                                                context.getSource(),
                                                                StringArgument.getString(context, "source_namespace"),
                                                                StringArgument.getString(context, "target_namespace"),
                                                                StringArgument.getString(context, "target_config_id"),
                                                                TransformationScope.CONFIGURABLE
                                                        ))
                                                )
                                        )
                                )
                                // /enchantment_core import <source_namespace> full <target_namespace> [<target_config_id>]
                                .then(Commands.literal(TransformationScope.FULL.getSerializedName())
                                        .then(Commands.argument("target_namespace", StringArgument.word())
                                                .suggests(TARGET_SUGGESTIONS)
                                                .executes(context -> execute(
                                                        context.getSource(),
                                                        StringArgument.getString(context, "source_namespace"),
                                                        StringArgument.getString(context, "target_namespace"),
                                                        null,
                                                        TransformationScope.FULL
                                                ))
                                                .then(Commands.argument("target_config_id", StringArgument.word())
                                                        .suggests(TARGET_CONFIG_SUGGESTIONS)
                                                        .executes(context -> execute(
                                                                context.getSource(),
                                                                StringArgument.getString(context, "source_namespace"),
                                                                StringArgument.getString(context, "target_namespace"),
                                                                StringArgument.getString(context, "target_config_id"),
                                                                TransformationScope.FULL
                                                        ))
                                                )
                                        )
                                )
                        )
                )
        );
    }

    private static int execute(
            CommandSourceStack source,
            String sourceNamespace,
            @Nullable String targetNamespace,
            @Nullable String targetConfigId,
            TransformationScope scope
    ) {
        Registry<Enchantment> registry = source.getServer().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Path outputDir = Paths.get("enchantment_core", "import", sourceNamespace, "enchantment");

        try {
            Files.createDirectories(outputDir);
        } catch (IOException e) {
            source.sendFailure(Component.literal("Directory generation failed: " + e.getMessage()));
            return 0;
        }

        final String[] resolvedConfigHolder = new String[1];
        int processedCount = ValueImporterRegistry.withTargetConfigId(targetConfigId, () -> {
            if (targetNamespace != null) {
                resolvedConfigHolder[0] = ValueImporterRegistry.resolveConfigId(targetNamespace);
            }
            int count = 0;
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
                String name = id.getPath();

                for (DataTransformerRegistry.Transformer transformer : DataTransformerRegistry.getTransformers()) {
                    transformer.applyImport(root, targetNamespace, name, scope);
                }

                File outputFile = outputDir.resolve(name + ".json").toFile();
                try (FileWriter writer = new FileWriter(outputFile)) {
                    GSON.toJson(root, writer);
                    count++;
                } catch (IOException e) {
                    Constants.LOG.error("I/O write failure for {}", id, e);
                }
            }
            return count;
        });

        final int finalCount = processedCount;
        String absolutePath = outputDir.toAbsolutePath().toString();
        String targetInfo = targetNamespace != null
                ? ", target: " + targetNamespace + "/" + resolvedConfigHolder[0]
                : "";

        source.sendSuccess(() -> Component.literal("Conversion complete (scope: " + scope.getSerializedName() + targetInfo + "). Modified " + finalCount + " records at\n")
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