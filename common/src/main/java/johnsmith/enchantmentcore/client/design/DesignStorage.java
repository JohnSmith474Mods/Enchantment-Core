package johnsmith.enchantmentcore.client.design;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.enchantment.spellfield.SpellFieldComponent;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SummonSpellFieldAnchorEffect;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;

/**
 * Local workspace persistence for Enchantment Core's in-game authoring tools.
 * <p>
 * Layout:
 * <ul>
 *   <li>{@code enchantment_core/design/<namespace>/spell_field/<id>.json} — saved spell field components and anchors</li>
 *   <li>{@code enchantment_core/design/<namespace>/enchantment/<id>.json} — saved enchantment drafts</li>
 *   <li>{@code enchantment_core/design/<namespace>/datagen/<Name>.java} — generated Java datagen snippets</li>
 *   <li>{@code enchantment_core/export/<namespace>/data/<namespace>/enchantment/<id>.json} — datapack-ready enchantment JSON</li>
 * </ul>
 */
public final class DesignStorage {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path DESIGN_ROOT = Paths.get("enchantment_core", "design");
    private static final Path EXPORT_ROOT = Paths.get("enchantment_core", "export");

    private DesignStorage() {}

    public static Path spellFieldPath(Identifier id) {
        return DESIGN_ROOT.resolve(id.getNamespace()).resolve("spell_field").resolve(id.getPath() + ".json");
    }

    public static Path enchantmentDraftPath(Identifier id) {
        return DESIGN_ROOT.resolve(id.getNamespace()).resolve("enchantment").resolve(id.getPath() + ".json");
    }

    public static Path datapackEnchantmentPath(Identifier id) {
        return EXPORT_ROOT.resolve(id.getNamespace()).resolve("data").resolve(id.getNamespace()).resolve("enchantment").resolve(id.getPath() + ".json");
    }

    public static Path datagenJavaPath(Identifier id, String scopeSuffix) {
        String className = toPascalCase(id.getPath()) + scopeSuffix;
        return DESIGN_ROOT.resolve(id.getNamespace()).resolve("datagen").resolve(className + ".java");
    }

    public static boolean spellFieldExists(Identifier id) {
        return Files.exists(spellFieldPath(id));
    }

    public static boolean enchantmentDraftExists(Identifier id) {
        return Files.exists(enchantmentDraftPath(id));
    }

    public static List<Identifier> listSavedSpellFields() {
        return listSavedIds("spell_field");
    }

    public static List<Identifier> listSavedEnchantments() {
        return listSavedIds("enchantment");
    }

    private static List<Identifier> listSavedIds(String categoryDir) {
        List<Identifier> ids = new ArrayList<>();
        if (!Files.isDirectory(DESIGN_ROOT)) {
            return ids;
        }
        try (Stream<Path> namespaces = Files.list(DESIGN_ROOT)) {
            namespaces.filter(Files::isDirectory).forEach(nsDir -> {
                String ns = nsDir.getFileName().toString();
                Path catPath = nsDir.resolve(categoryDir);
                if (!Files.isDirectory(catPath)) return;
                try (Stream<Path> files = Files.walk(catPath)) {
                    files.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".json")).forEach(file -> {
                        String rel = catPath.relativize(file).toString().replace('\\', '/');
                        String path = rel.substring(0, rel.length() - ".json".length());
                        Identifier id = Identifier.tryBuild(ns, path);
                        if (id != null) {
                            ids.add(id);
                        }
                    });
                } catch (IOException e) {
                    Constants.LOG.warn("Failed to scan design directory {}", catPath, e);
                }
            });
        } catch (IOException e) {
            Constants.LOG.warn("Failed to scan design root {}", DESIGN_ROOT, e);
        }
        ids.sort(Comparator.comparing(Identifier::toString));
        return ids;
    }

    public static Optional<JsonObject> loadJson(Path path) {
        if (!Files.exists(path)) return Optional.empty();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(reader);
            if (el != null && el.isJsonObject()) {
                return Optional.of(el.getAsJsonObject());
            }
        } catch (Exception e) {
            Constants.LOG.error("Failed to read design JSON at {}", path, e);
        }
        return Optional.empty();
    }

    public static Path saveJson(Path path, JsonObject json) throws IOException {
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            GSON.toJson(json, writer);
        }
        return path;
    }

    public static Path saveText(Path path, String content) throws IOException {
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        Files.writeString(path, content, StandardCharsets.UTF_8);
        return path;
    }

    public static DataResult<JsonObject> encodeSpellFieldEffect(EnchantmentEntityEffect effect, RegistryAccess registryAccess) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registryAccess);
        return EnchantmentEntityEffect.CODEC.encodeStart(ops, effect).flatMap(el ->
                el.isJsonObject()
                        ? DataResult.success(el.getAsJsonObject())
                        : DataResult.error(() -> "Encoded effect is not a JSON object")
        );
    }

    public static DataResult<EnchantmentEntityEffect> decodeSpellFieldEffect(JsonObject json, RegistryAccess registryAccess) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registryAccess);
        // Support bare SpellFieldComponent JSON (missing "type") seamlessly
        JsonObject target = json;
        if (!json.has("type")) {
            target = json.deepCopy();
            target.addProperty("type", Constants.MOD_ID + ":" + SpellFieldComponent.KEY);
        }
        return EnchantmentEntityEffect.CODEC.parse(ops, target);
    }

    public static DataResult<JsonObject> encodeEnchantment(Enchantment enchantment, RegistryAccess registryAccess) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registryAccess);
        return Enchantment.DIRECT_CODEC.encodeStart(ops, enchantment).flatMap(el ->
                el.isJsonObject()
                        ? DataResult.success(el.getAsJsonObject())
                        : DataResult.error(() -> "Encoded enchantment is not a JSON object")
        );
    }

    public static DataResult<Enchantment> decodeEnchantment(JsonObject json, RegistryAccess registryAccess) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registryAccess);
        return Enchantment.DIRECT_CODEC.parse(ops, json);
    }

    public static Optional<SpellFieldComponent> extractComponent(EnchantmentEntityEffect effect) {
        if (effect instanceof SpellFieldComponent sfc) {
            return Optional.of(sfc);
        }
        if (effect instanceof SummonSpellFieldAnchorEffect anchor) {
            return Optional.of(anchor.spellField());
        }
        return Optional.empty();
    }

    public static String toPascalCase(String snakeOrPath) {
        StringBuilder sb = new StringBuilder();
        boolean upperNext = true;
        for (int i = 0; i < snakeOrPath.length(); i++) {
            char c = snakeOrPath.charAt(i);
            if (!Character.isLetterOrDigit(c)) {
                upperNext = true;
            } else {
                sb.append(upperNext ? Character.toUpperCase(c) : c);
                upperNext = false;
            }
        }
        if (sb.isEmpty()) return "GeneratedDesign";
        if (Character.isDigit(sb.charAt(0))) sb.insert(0, 'E');
        return sb.toString();
    }

    /**
     * Opens the given directory in the host operating system's file explorer.
     */
    public static void openDirectory(Path dir) throws IOException {
        Path abs = dir.toAbsolutePath();
        Files.createDirectories(abs);
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("win")) {
            new ProcessBuilder("explorer.exe", abs.toString()).start();
        } else if (os.contains("mac")) {
            new ProcessBuilder("open", abs.toString()).start();
        } else {
            new ProcessBuilder("xdg-open", abs.toString()).start();
        }
    }
}
