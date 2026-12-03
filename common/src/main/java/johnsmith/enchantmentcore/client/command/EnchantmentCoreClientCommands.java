package johnsmith.enchantmentcore.client.command;

import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.serialization.DataResult;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.client.CommonClient;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.gui.screen.DescriptionBuilderScreen;
import johnsmith.enchantmentcore.client.gui.screen.EnchantmentDesignerScreen;
import johnsmith.enchantmentcore.client.gui.screen.SpellFieldDesignerScreen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;

/**
 * Loader-agnostic Brigadier client command registrar and dispatcher for Enchantment Core authoring tools.
 * <p>
 * Executed via {@code ClientPacketListenerMixin} rather than loader client-command dispatchers so that
 * sharing the {@code /enchantment_core} root literal with server subcommands ({@code import}, {@code export},
 * {@code spellfield}) never causes loader client-command handlers to swallow server commands with
 * {@code dispatcherUnknownArgument}.
 */
public final class EnchantmentCoreClientCommands {

    private static final Set<String> CLIENT_SUBCOMMANDS = Set.of("describe", "create", "edit");
    private static CommandDispatcher<LocalPlayer> clientExecutor;

    private EnchantmentCoreClientCommands() {}

    /**
     * Inspects an outgoing chat command string (with or without leading {@code /}) and executes it
     * locally if it targets one of Enchantment Core's client-side subcommands ({@code describe},
     * {@code create}, or {@code edit}).
     *
     * @param rawCommand The command line submitted by the client.
     * @return {@code true} if the command was handled client-side and should not be forwarded to the server;
     *         {@code false} if it belongs to the server or another mod.
     */
    public static boolean tryExecute(String rawCommand) {
        if (rawCommand == null) {
            return false;
        }
        String trimmed = rawCommand.startsWith("/") ? rawCommand.substring(1).trim() : rawCommand.trim();
        if (!trimmed.startsWith(Constants.MOD_ID + " ")) {
            return false;
        }
        String afterRoot = trimmed.substring(Constants.MOD_ID.length() + 1).trim();
        if (afterRoot.isEmpty()) {
            return false;
        }
        int spaceIdx = afterRoot.indexOf(' ');
        String subcommand = spaceIdx == -1 ? afterRoot : afterRoot.substring(0, spaceIdx);
        if (!CLIENT_SUBCOMMANDS.contains(subcommand)) {
            return false;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return true;
        }

        if (clientExecutor == null) {
            clientExecutor = new CommandDispatcher<>();
            register(
                    clientExecutor,
                    LocalPlayer::sendSystemMessage,
                    LocalPlayer::sendSystemMessage
            );
        }

        try {
            clientExecutor.execute(trimmed, player);
        } catch (CommandSyntaxException e) {
            player.sendSystemMessage(ComponentUtils.fromMessage(e.getRawMessage()).copy().withStyle(ChatFormatting.RED));
            if (e.getInput() != null && e.getCursor() >= 0) {
                int cursor = Math.min(e.getInput().length(), e.getCursor());
                MutableComponent context = Component.empty().withStyle(ChatFormatting.GRAY);
                if (cursor > 10) {
                    context.append(CommonComponents.ELLIPSIS);
                }
                context.append(e.getInput().substring(Math.max(0, cursor - 10), cursor));
                if (cursor < e.getInput().length()) {
                    context.append(Component.literal(e.getInput().substring(cursor))
                            .withStyle(ChatFormatting.RED, ChatFormatting.UNDERLINE));
                }
                context.append(Component.translatable("command.context.here")
                        .withStyle(ChatFormatting.RED, ChatFormatting.ITALIC));
                player.sendSystemMessage(context);
            }
        } catch (Exception e) {
            Constants.LOG.error("Error executing client command '/{}'", trimmed, e);
            player.sendSystemMessage(Component.literal("Command failed: " + e.getMessage()).withStyle(ChatFormatting.RED));
        }
        return true;
    }

    /**
     * Registers all client-side {@code /enchantment_core} subcommands onto the given dispatcher.
     *
     * @param dispatcher  The target Brigadier command dispatcher.
     * @param sendSuccess Callback delivering informational messages to the command source.
     * @param sendFailure Callback delivering error messages to the command source.
     * @param <S>         Command source type.
     */
    public static <S> void register(
            CommandDispatcher<S> dispatcher,
            BiConsumer<S, Component> sendSuccess,
            BiConsumer<S, Component> sendFailure
    ) {
        SuggestionProvider<S> registryNamespaceSuggestions = (context, builder) -> {
            Registry<Enchantment> registry = getClientEnchantmentRegistry();
            if (registry == null) {
                return builder.buildFuture();
            }
            Set<String> namespaces = registry.keySet().stream()
                    .map(Identifier::getNamespace)
                    .collect(Collectors.toSet());
            return SharedSuggestionProvider.suggest(namespaces, builder);
        };

        SuggestionProvider<S> createNamespaceSuggestions = (context, builder) -> {
            Set<String> namespaces = new LinkedHashSet<>();
            namespaces.add(Constants.MOD_ID);
            Registry<Enchantment> registry = getClientEnchantmentRegistry();
            if (registry != null) {
                registry.keySet().forEach(id -> namespaces.add(id.getNamespace()));
            }
            DesignStorage.listSavedEnchantments().forEach(id -> namespaces.add(id.getNamespace()));
            DesignStorage.listSavedSpellFields().forEach(id -> namespaces.add(id.getNamespace()));
            return SharedSuggestionProvider.suggest(namespaces, builder);
        };

        SuggestionProvider<S> describeEnchantmentPathSuggestions = (context, builder) -> {
            Registry<Enchantment> registry = getClientEnchantmentRegistry();
            if (registry == null) {
                return builder.buildFuture();
            }
            String namespace = StringArgumentType.getString(context, "target_namespace");
            Set<String> paths = registry.keySet().stream()
                    .filter(id -> id.getNamespace().equals(namespace))
                    .map(Identifier::getPath)
                    .collect(Collectors.toSet());
            return SharedSuggestionProvider.suggest(paths, builder);
        };

        SuggestionProvider<S> editEnchantmentNamespaceSuggestions = (context, builder) -> {
            Set<String> namespaces = new LinkedHashSet<>();
            Registry<Enchantment> registry = getClientEnchantmentRegistry();
            if (registry != null) {
                registry.keySet().forEach(id -> namespaces.add(id.getNamespace()));
            }
            DesignStorage.listSavedEnchantments().forEach(id -> namespaces.add(id.getNamespace()));
            return SharedSuggestionProvider.suggest(namespaces, builder);
        };

        SuggestionProvider<S> editEnchantmentIdSuggestions = (context, builder) -> {
            String ns = StringArgumentType.getString(context, "namespace");
            Set<String> paths = new LinkedHashSet<>();
            Registry<Enchantment> registry = getClientEnchantmentRegistry();
            if (registry != null) {
                registry.keySet().stream().filter(id -> id.getNamespace().equals(ns)).forEach(id -> paths.add(id.getPath()));
            }
            DesignStorage.listSavedEnchantments().stream()
                    .filter(id -> id.getNamespace().equals(ns))
                    .forEach(id -> paths.add(id.getPath()));
            return SharedSuggestionProvider.suggest(paths, builder);
        };

        SuggestionProvider<S> editSpellFieldNamespaceSuggestions = (context, builder) -> {
            Set<String> namespaces = DesignStorage.listSavedSpellFields().stream()
                    .map(Identifier::getNamespace)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            return SharedSuggestionProvider.suggest(namespaces, builder);
        };

        SuggestionProvider<S> editSpellFieldIdSuggestions = (context, builder) -> {
            String ns = StringArgumentType.getString(context, "namespace");
            Set<String> paths = DesignStorage.listSavedSpellFields().stream()
                    .filter(id -> id.getNamespace().equals(ns))
                    .map(Identifier::getPath)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            return SharedSuggestionProvider.suggest(paths, builder);
        };

        dispatcher.register(
                LiteralArgumentBuilder.<S>literal(Constants.MOD_ID)
                        // /enchantment_core describe <target_namespace> <target_enchantment>
                        .then(LiteralArgumentBuilder.<S>literal("describe")
                                .then(RequiredArgumentBuilder.<S, String>argument("target_namespace", StringArgumentType.word())
                                        .suggests(registryNamespaceSuggestions)
                                        .then(RequiredArgumentBuilder.<S, String>argument("target_enchantment", StringArgumentType.word())
                                                .suggests(describeEnchantmentPathSuggestions)
                                                .executes(context -> executeDescribe(
                                                        context.getSource(),
                                                        StringArgumentType.getString(context, "target_namespace"),
                                                        StringArgumentType.getString(context, "target_enchantment"),
                                                        sendSuccess,
                                                        sendFailure
                                                ))
                                        )
                                )
                        )
                        // /enchantment_core create <enchantment|spell_field> <new_id> [target_namespace]
                        .then(LiteralArgumentBuilder.<S>literal("create")
                                .then(LiteralArgumentBuilder.<S>literal("enchantment")
                                        .then(RequiredArgumentBuilder.<S, String>argument("new_id", StringArgumentType.word())
                                                .executes(context -> executeCreateEnchantment(
                                                        context.getSource(),
                                                        Constants.MOD_ID,
                                                        StringArgumentType.getString(context, "new_id"),
                                                        sendSuccess,
                                                        sendFailure
                                                ))
                                                .then(RequiredArgumentBuilder.<S, String>argument("target_namespace", StringArgumentType.word())
                                                        .suggests(createNamespaceSuggestions)
                                                        .executes(context -> executeCreateEnchantment(
                                                                context.getSource(),
                                                                StringArgumentType.getString(context, "target_namespace"),
                                                                StringArgumentType.getString(context, "new_id"),
                                                                sendSuccess,
                                                                sendFailure
                                                        ))
                                                )
                                        )
                                )
                                .then(LiteralArgumentBuilder.<S>literal("spell_field")
                                        .then(RequiredArgumentBuilder.<S, String>argument("new_id", StringArgumentType.word())
                                                .executes(context -> executeCreateSpellField(
                                                        context.getSource(),
                                                        Constants.MOD_ID,
                                                        StringArgumentType.getString(context, "new_id"),
                                                        sendSuccess,
                                                        sendFailure
                                                ))
                                                .then(RequiredArgumentBuilder.<S, String>argument("target_namespace", StringArgumentType.word())
                                                        .suggests(createNamespaceSuggestions)
                                                        .executes(context -> executeCreateSpellField(
                                                                context.getSource(),
                                                                StringArgumentType.getString(context, "target_namespace"),
                                                                StringArgumentType.getString(context, "new_id"),
                                                                sendSuccess,
                                                                sendFailure
                                                        ))
                                                )
                                        )
                                )
                        )
                        // /enchantment_core edit <enchantment|spell_field> <namespace> <id>
                        .then(LiteralArgumentBuilder.<S>literal("edit")
                                .then(LiteralArgumentBuilder.<S>literal("enchantment")
                                        .then(RequiredArgumentBuilder.<S, String>argument("namespace", StringArgumentType.word())
                                                .suggests(editEnchantmentNamespaceSuggestions)
                                                .then(RequiredArgumentBuilder.<S, String>argument("id", StringArgumentType.word())
                                                        .suggests(editEnchantmentIdSuggestions)
                                                        .executes(context -> executeEditEnchantment(
                                                                context.getSource(),
                                                                StringArgumentType.getString(context, "namespace"),
                                                                StringArgumentType.getString(context, "id"),
                                                                sendSuccess,
                                                                sendFailure
                                                        ))
                                                )
                                        )
                                )
                                .then(LiteralArgumentBuilder.<S>literal("spell_field")
                                        .then(RequiredArgumentBuilder.<S, String>argument("namespace", StringArgumentType.word())
                                                .suggests(editSpellFieldNamespaceSuggestions)
                                                .then(RequiredArgumentBuilder.<S, String>argument("id", StringArgumentType.word())
                                                        .suggests(editSpellFieldIdSuggestions)
                                                        .executes(context -> executeEditSpellField(
                                                                context.getSource(),
                                                                StringArgumentType.getString(context, "namespace"),
                                                                StringArgumentType.getString(context, "id"),
                                                                sendSuccess,
                                                                sendFailure
                                                        ))
                                                )
                                        )
                                )
                        )
        );
    }

    private static <S> int executeDescribe(
            S source,
            String namespace,
            String path,
            BiConsumer<S, Component> sendSuccess,
            BiConsumer<S, Component> sendFailure
    ) {
        Registry<Enchantment> registry = getClientEnchantmentRegistry();
        if (registry == null) {
            sendFailure.accept(source, Component.literal("Cannot open Description Builder: no active world registry.").withStyle(ChatFormatting.RED));
            return 0;
        }

        Identifier id = Identifier.tryBuild(namespace, path);
        if (id == null) {
            sendFailure.accept(source, Component.literal("Invalid enchantment identifier: " + namespace + ":" + path).withStyle(ChatFormatting.RED));
            return 0;
        }

        ResourceKey<Enchantment> key = ResourceKey.create(Registries.ENCHANTMENT, id);
        Optional<Holder.Reference<Enchantment>> holderOpt = registry.get(key);
        if (holderOpt.isEmpty()) {
            sendFailure.accept(source, Component.literal("Enchantment not found in active registry: " + id).withStyle(ChatFormatting.RED));
            return 0;
        }

        CommonClient.openScreenNextTick(new DescriptionBuilderScreen(holderOpt.get()));
        sendSuccess.accept(source, Component.literal("Opening Description Builder for ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(id.toString()).withStyle(ChatFormatting.AQUA)));
        return 1;
    }

    private static <S> int executeCreateEnchantment(
            S source,
            String namespace,
            String path,
            BiConsumer<S, Component> sendSuccess,
            BiConsumer<S, Component> sendFailure
    ) {
        Identifier id = Identifier.tryBuild(namespace, path);
        if (id == null) {
            sendFailure.accept(source, Component.literal("Invalid enchantment identifier: " + namespace + ":" + path).withStyle(ChatFormatting.RED));
            return 0;
        }

        Registry<Enchantment> registry = getClientEnchantmentRegistry();
        boolean existsInRegistry = registry != null && registry.containsKey(id);
        boolean existsInDrafts = DesignStorage.enchantmentDraftExists(id);
        if (existsInRegistry || existsInDrafts) {
            sendFailure.accept(source, Component.literal("Enchantment '" + id + "' already exists. Use ")
                    .withStyle(ChatFormatting.RED)
                    .append(Component.literal("/enchantment_core edit enchantment " + id.getNamespace() + " " + id.getPath()).withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal(" to edit it.").withStyle(ChatFormatting.RED)));
            return 0;
        }

        CommonClient.openScreenNextTick(new EnchantmentDesignerScreen(id, null));
        sendSuccess.accept(source, Component.literal("Creating new enchantment: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(id.toString()).withStyle(ChatFormatting.GREEN)));
        return 1;
    }

    private static <S> int executeCreateSpellField(
            S source,
            String namespace,
            String path,
            BiConsumer<S, Component> sendSuccess,
            BiConsumer<S, Component> sendFailure
    ) {
        Identifier id = Identifier.tryBuild(namespace, path);
        if (id == null) {
            sendFailure.accept(source, Component.literal("Invalid spell field identifier: " + namespace + ":" + path).withStyle(ChatFormatting.RED));
            return 0;
        }

        if (DesignStorage.spellFieldExists(id)) {
            sendFailure.accept(source, Component.literal("Spell field '" + id + "' already exists. Use ")
                    .withStyle(ChatFormatting.RED)
                    .append(Component.literal("/enchantment_core edit spell_field " + id.getNamespace() + " " + id.getPath()).withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal(" to edit it.").withStyle(ChatFormatting.RED)));
            return 0;
        }

        CommonClient.openScreenNextTick(new SpellFieldDesignerScreen(id, null));
        sendSuccess.accept(source, Component.literal("Creating new spell field: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(id.toString()).withStyle(ChatFormatting.GREEN)));
        return 1;
    }

    private static <S> int executeEditEnchantment(
            S source,
            String namespace,
            String path,
            BiConsumer<S, Component> sendSuccess,
            BiConsumer<S, Component> sendFailure
    ) {
        Identifier id = Identifier.tryBuild(namespace, path);
        if (id == null) {
            sendFailure.accept(source, Component.literal("Invalid enchantment identifier: " + namespace + ":" + path).withStyle(ChatFormatting.RED));
            return 0;
        }

        // Prefer saved draft if present; otherwise serialize from active world registry
        Optional<JsonObject> draftOpt = DesignStorage.loadJson(DesignStorage.enchantmentDraftPath(id));
        if (draftOpt.isPresent()) {
            CommonClient.openScreenNextTick(new EnchantmentDesignerScreen(id, draftOpt.get()));
            sendSuccess.accept(source, Component.literal("Editing saved enchantment draft: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(id.toString()).withStyle(ChatFormatting.AQUA)));
            return 1;
        }

        RegistryAccess ra = getClientRegistryAccess();
        Registry<Enchantment> registry = getClientEnchantmentRegistry();
        if (ra != null && registry != null) {
            ResourceKey<Enchantment> key = ResourceKey.create(Registries.ENCHANTMENT, id);
            Optional<Holder.Reference<Enchantment>> holderOpt = registry.get(key);
            if (holderOpt.isPresent()) {
                DataResult<JsonObject> encoded = DesignStorage.encodeEnchantment(holderOpt.get().value(), ra);
                if (encoded.result().isPresent()) {
                    CommonClient.openScreenNextTick(new EnchantmentDesignerScreen(id, encoded.result().get()));
                    sendSuccess.accept(source, Component.literal("Editing loaded enchantment: ").withStyle(ChatFormatting.GRAY)
                            .append(Component.literal(id.toString()).withStyle(ChatFormatting.AQUA)));
                    return 1;
                }
                sendFailure.accept(source, Component.literal("Failed to serialize enchantment '" + id + "': "
                        + encoded.error().map(DataResult.Error::message).orElse("unknown")).withStyle(ChatFormatting.RED));
                return 0;
            }
        }

        sendFailure.accept(source, Component.literal("Enchantment '" + id + "' not found in active registry or saved drafts.").withStyle(ChatFormatting.RED));
        return 0;
    }

    private static <S> int executeEditSpellField(
            S source,
            String namespace,
            String path,
            BiConsumer<S, Component> sendSuccess,
            BiConsumer<S, Component> sendFailure
    ) {
        Identifier id = Identifier.tryBuild(namespace, path);
        if (id == null) {
            sendFailure.accept(source, Component.literal("Invalid spell field identifier: " + namespace + ":" + path).withStyle(ChatFormatting.RED));
            return 0;
        }

        Optional<JsonObject> jsonOpt = DesignStorage.loadJson(DesignStorage.spellFieldPath(id));
        if (jsonOpt.isEmpty()) {
            sendFailure.accept(source, Component.literal("Saved spell field not found: " + id).withStyle(ChatFormatting.RED));
            return 0;
        }

        RegistryAccess ra = getClientRegistryAccess();
        if (ra == null) {
            sendFailure.accept(source, Component.literal("Cannot edit spell field: no active world registry.").withStyle(ChatFormatting.RED));
            return 0;
        }

        DataResult<EnchantmentEntityEffect> decoded = DesignStorage.decodeSpellFieldEffect(jsonOpt.get(), ra);
        if (decoded.result().isEmpty()) {
            sendFailure.accept(source, Component.literal("Failed to parse saved spell field '" + id + "': "
                    + decoded.error().map(DataResult.Error::message).orElse("unknown")).withStyle(ChatFormatting.RED));
            return 0;
        }

        CommonClient.openScreenNextTick(new SpellFieldDesignerScreen(id, decoded.result().get()));
        sendSuccess.accept(source, Component.literal("Editing saved spell field: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(id.toString()).withStyle(ChatFormatting.AQUA)));
        return 1;
    }

    private static RegistryAccess getClientRegistryAccess() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.registryAccess() : null;
    }

    private static Registry<Enchantment> getClientEnchantmentRegistry() {
        RegistryAccess ra = getClientRegistryAccess();
        if (ra == null) {
            return null;
        }
        return ra.lookup(Registries.ENCHANTMENT).orElse(null);
    }
}
