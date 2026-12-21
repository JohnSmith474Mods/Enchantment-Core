package johnsmith.enchantmentcore.api.tooltip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Stack;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import johnsmith.enchantmentcore.api.tooltip.formatting.StyleModifier;
import johnsmith.enchantmentcore.api.tooltip.formatting.ValueModifier;
import johnsmith.enchantmentcore.api.util.RomanNumeralConverter;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.level.ItemLike;

import org.jetbrains.annotations.Nullable;

/**
 * Parses and formats dynamic enchantment descriptions using registered {@link ValueModifier}s and {@link StyleModifier}s.
 * <p>
 * Evaluates nested tag syntax in three sequential passes:
 * <ol>
 *   <li>Pointer interpolation ({@code <val:key>} and {@code <array:key>}) via {@link DynamicDescriptionParser}.</li>
 *   <li>Inside-out mathematical value transformation (e.g., {@code <percent:<val:key>>}, {@code <fixed:2:<div:20:<val:ticks>>>}).</li>
 *   <li>Linear stack-based rich text style application (e.g., {@code <rgb=#FF5555:content>}, {@code <obf:text>}, {@code <sga:runes>}).</li>
 * </ol>
 */
public class DynamicDescriptionFormatter {
    /**
     * Descriptive metadata for a registered value or style modifier, used by authoring tools
     * such as the in-game Enchantment Description Builder for autocomplete, icons, and inline help.
     *
     * @param name             Tag identifier (e.g., {@code "percent"}, {@code "rgb"}).
     * @param syntaxHint       Human-readable syntax template (e.g., {@code "<div:divisor:value>"}).
     * @param description      Short explanation of what the modifier does.
     * @param requiresArgument Whether the modifier expects a parameter (e.g., {@code div:20} or {@code rgb=#FFFFFF}).
     * @param insertSnippet    Snippet inserted by autocomplete (e.g., {@code "<percent:>"}).
     * @param cursorBackOffset Number of characters to move the caret left after inserting {@code insertSnippet}.
     * @param icon             Optional {@link ItemLike} icon displayed in authoring UIs (may be an {@link Item},
     *                         block, deferred holder, or lazy {@code () -> Items.FOO} lambda). When {@code null},
     *                         authoring UIs fall back to the library's default icon for that modifier category.
     */
    public record ModifierMetadata(
            String name,
            String syntaxHint,
            String description,
            boolean requiresArgument,
            String insertSnippet,
            int cursorBackOffset,
            @Nullable ItemLike icon
    ) {
        /**
         * Backwards-compatible constructor omitting the icon (resolves to the library default in UIs).
         */
        public ModifierMetadata(
                String name,
                String syntaxHint,
                String description,
                boolean requiresArgument,
                String insertSnippet,
                int cursorBackOffset
        ) {
            this(name, syntaxHint, description, requiresArgument, insertSnippet, cursorBackOffset, null);
        }

        /**
         * Resolves the configured icon {@link Item}, or {@code null} if omitted so authoring tools
         * fall back to the library default icon.
         */
        public @Nullable Item resolveIcon() {
            return this.icon != null ? this.icon.asItem() : null;
        }

        /**
         * Returns a copy of this metadata with the given {@link ItemLike} icon (or {@code null} for default).
         */
        public ModifierMetadata withIcon(@Nullable ItemLike icon) {
            return new ModifierMetadata(
                    this.name,
                    this.syntaxHint,
                    this.description,
                    this.requiresArgument,
                    this.insertSnippet,
                    this.cursorBackOffset,
                    icon
            );
        }

        /**
         * Starts a fluent {@link Builder} initialized with value-modifier defaults.
         */
        public static Builder value(String name) {
            return new Builder(name, false);
        }

        /**
         * Starts a fluent {@link Builder} initialized with style-modifier defaults.
         */
        public static Builder style(String name) {
            return new Builder(name, true);
        }

        /**
         * Creates default metadata for a value modifier without explicit documentation or icon.
         */
        public static ModifierMetadata defaultValue(String name) {
            return new ModifierMetadata(name, "<" + name + ":value>", "Custom value modifier", false, "<" + name + ":>", 1, null);
        }

        /**
         * Creates default metadata for a style modifier without explicit documentation or icon.
         */
        public static ModifierMetadata defaultStyle(String name) {
            return new ModifierMetadata(name, "<" + name + ":text>", "Custom style modifier", false, "<" + name + ":>", 1, null);
        }

        /**
         * Fluent builder for {@link ModifierMetadata}.
         */
        public static final class Builder {
            private final String name;
            private String syntaxHint;
            private String description;
            private boolean requiresArgument = false;
            private String insertSnippet;
            private int cursorBackOffset = 1;
            private @Nullable ItemLike icon = null;

            private Builder(String name, boolean style) {
                this.name = name;
                this.syntaxHint = "<" + name + (style ? ":text>" : ":value>");
                this.description = style ? "Custom style modifier" : "Custom value modifier";
                this.insertSnippet = "<" + name + ":>";
            }

            public Builder syntax(String syntaxHint) {
                if (syntaxHint != null) this.syntaxHint = syntaxHint;
                return this;
            }

            public Builder description(String description) {
                if (description != null) this.description = description;
                return this;
            }

            public Builder requiresArgument(boolean requiresArgument) {
                this.requiresArgument = requiresArgument;
                return this;
            }

            public Builder snippet(String insertSnippet, int cursorBackOffset) {
                if (insertSnippet != null) this.insertSnippet = insertSnippet;
                this.cursorBackOffset = cursorBackOffset;
                return this;
            }

            public Builder icon(@Nullable ItemLike icon) {
                this.icon = icon;
                return this;
            }

            public ModifierMetadata build() {
                return new ModifierMetadata(
                        this.name,
                        this.syntaxHint,
                        this.description,
                        this.requiresArgument,
                        this.insertSnippet,
                        this.cursorBackOffset,
                        this.icon
                );
            }
        }
    }

    private static final Object REGISTRY_LOCK = new Object();

    /** Registry of global mathematical value modifiers keyed by tag name (guarded by {@link #REGISTRY_LOCK}). */
    private static final Map<String, ValueModifier> VALUE_MODIFIERS = new LinkedHashMap<>();

    /** Registry of global rich text style modifiers keyed by tag name (guarded by {@link #REGISTRY_LOCK}). */
    private static final Map<String, StyleModifier> GLOBAL_STYLE_MODIFIERS = new LinkedHashMap<>();

    /** Metadata for registered global value modifiers keyed by tag name (guarded by {@link #REGISTRY_LOCK}). */
    private static final Map<String, ModifierMetadata> VALUE_MODIFIER_METADATA = new LinkedHashMap<>();

    /** Metadata for registered global style modifiers keyed by tag name (guarded by {@link #REGISTRY_LOCK}). */
    private static final Map<String, ModifierMetadata> GLOBAL_STYLE_MODIFIER_METADATA = new LinkedHashMap<>();

    /** Order-preserving unmodifiable snapshots published atomically for lock-free reads. */
    private static volatile Map<String, ValueModifier> valueModifiersView = Collections.emptyMap();
    private static volatile Map<String, StyleModifier> globalStyleModifiersView = Collections.emptyMap();
    private static volatile Map<String, ModifierMetadata> valueModifierMetadataView = Collections.emptyMap();
    private static volatile Map<String, ModifierMetadata> globalStyleModifierMetadataView = Collections.emptyMap();

    /** Lazily compiled regex pattern matching innermost value modifier tags. */
    private static volatile Pattern valueModifierPattern = null;

    static {
        // Lazy ItemLike lambdas prevent eager Items class-loading during early mod bootstrap.
        registerValueModifier(
                ModifierMetadata.value("int")
                        .syntax("<int:value>")
                        .description("Rounds numeric value to the nearest integer")
                        .snippet("<int:>", 1)
                        .icon(() -> Items.IRON_NUGGET)
                        .build(),
                (arg, val) -> String.valueOf(Math.round(val))
        );
        registerValueModifier(
                ModifierMetadata.value("percent")
                        .syntax("<percent:value>")
                        .description("Multiplies numeric value by 100 and appends %")
                        .snippet("<percent:>", 1)
                        .icon(() -> Items.GOLD_NUGGET)
                        .build(),
                (arg, val) -> Math.round(val * 100) + "%"
        );
        registerValueModifier(
                ModifierMetadata.value("roman")
                        .syntax("<roman:value>")
                        .description("Formats rounded integer as a Roman numeral")
                        .snippet("<roman:>", 1)
                        .icon(() -> Items.NAME_TAG)
                        .build(),
                (arg, val) -> RomanNumeralConverter.toRoman(Math.round(val))
        );
        registerValueModifier(
                ModifierMetadata.value("div")
                        .syntax("<div:divisor:value>")
                        .description("Divides numeric value by divisor (e.g., ticks to seconds with 20)")
                        .requiresArgument(true)
                        .snippet("<div:20:>", 1)
                        .icon(() -> Items.CLOCK)
                        .build(),
                (arg, val) -> formatNumber(val / Float.parseFloat(arg))
        );
        registerValueModifier(
                ModifierMetadata.value("add")
                        .syntax("<add:offset:value>")
                        .description("Adds offset to numeric value")
                        .requiresArgument(true)
                        .snippet("<add:1:>", 1)
                        .icon(() -> Items.REDSTONE)
                        .build(),
                (arg, val) -> formatNumber(val + Float.parseFloat(arg))
        );
        registerValueModifier(
                ModifierMetadata.value("ceil")
                        .syntax("<ceil[:decimals]:value>")
                        .description("Rounds numeric value up to the given decimal places")
                        .snippet("<ceil:>", 1)
                        .icon(() -> Items.PISTON)
                        .build(),
                (arg, val) -> {
                    int dec = arg != null ? Integer.parseInt(arg) : 0;
                    double fac = Math.pow(10, dec);
                    return formatNumber((float) (Math.ceil(val * fac) / fac));
                }
        );
        registerValueModifier(
                ModifierMetadata.value("floor")
                        .syntax("<floor[:decimals]:value>")
                        .description("Rounds numeric value down to the given decimal places")
                        .snippet("<floor:>", 1)
                        .icon(() -> Items.STICKY_PISTON)
                        .build(),
                (arg, val) -> {
                    int dec = arg != null ? Integer.parseInt(arg) : 0;
                    double fac = Math.pow(10, dec);
                    return formatNumber((float) (Math.floor(val * fac) / fac));
                }
        );
        registerValueModifier(
                ModifierMetadata.value("fixed")
                        .syntax("<fixed:decimals:value>")
                        .description("Formats numeric value with a fixed number of decimal places")
                        .snippet("<fixed:1:>", 1)
                        .icon(() -> Items.SPYGLASS)
                        .build(),
                (arg, val) -> {
                    int dec = arg != null ? Integer.parseInt(arg) : 0;
                    return String.format(java.util.Locale.US, "%." + dec + "f", val);
                }
        );

        registerStyleModifier(
                ModifierMetadata.style("obf")
                        .syntax("<obf:text>")
                        .description("Applies obfuscated (scrambled) text styling")
                        .snippet("<obf:>", 1)
                        .icon(() -> Items.ENDER_EYE)
                        .build(),
                (style, arg) -> style.withObfuscated(true)
        );
        registerStyleModifier(
                ModifierMetadata.style("sga")
                        .syntax("<sga:text>")
                        .description("Renders enclosed text using the Standard Galactic Alphabet font")
                        .snippet("<sga:>", 1)
                        .icon(() -> Items.ENCHANTING_TABLE)
                        .build(),
                (style, arg) -> style.withFont(new FontDescription.Resource(Identifier.withDefaultNamespace("alt")))
        );
        registerStyleModifier(
                ModifierMetadata.style("rgb")
                        .syntax("<rgb=#RRGGBB:text>")
                        .description("Applies hex (#RRGGBB) or r,g,b color to enclosed text")
                        .requiresArgument(true)
                        .snippet("<rgb=#FFFFFF:>", 1)
                        .icon(() -> Items.PAINTING)
                        .build(),
                (style, arg) -> {
                    if (arg == null) return style;
                    if (arg.startsWith("#")) {
                        try { return style.withColor((int) Long.parseLong(arg.substring(1), 16)); } catch (Exception ignored) {}
                    } else {
                        try {
                            String[] rgb = arg.split(",");
                            if (rgb.length == 3) {
                                int r = Integer.parseInt(rgb[0].trim());
                                int g = Integer.parseInt(rgb[1].trim());
                                int b = Integer.parseInt(rgb[2].trim());
                                return style.withColor((r << 16) | (g << 8) | b);
                            }
                        } catch (Exception ignored) {}
                    }
                    return style;
                }
        );
        registerStyleModifier(
                ModifierMetadata.style("argb")
                        .syntax("<argb=#AARRGGBB:text>")
                        .description("Applies ARGB hex (#AARRGGBB) color to enclosed text")
                        .requiresArgument(true)
                        .snippet("<argb=#FFFFFFFF:>", 1)
                        .icon(() -> Items.AMETHYST_SHARD)
                        .build(),
                (style, arg) -> {
                    if (arg != null && arg.startsWith("#")) {
                        try { return style.withColor((int) Long.parseLong(arg.substring(1), 16)); } catch (Exception ignored) {}
                    }
                    return style;
                }
        );
    }

    /**
     * Registers a global {@link ValueModifier} available to all dynamic descriptions.
     * Invalidates the cached regex pattern so it is rebuilt on the next parse call.
     *
     * @param name     The command identifier used in description tags (e.g., {@code "percent"}).
     * @param modifier The {@link ValueModifier} implementation.
     */
    public static void registerValueModifier(String name, ValueModifier modifier) {
        registerValueModifier(name, modifier, ModifierMetadata.defaultValue(name));
    }

    /**
     * Registers a global {@link ValueModifier} using the tag name declared in {@code metadata}.
     *
     * @param metadata Descriptive metadata (including tag name, syntax hint, and optional icon).
     * @param modifier The {@link ValueModifier} implementation.
     */
    public static void registerValueModifier(ModifierMetadata metadata, ValueModifier modifier) {
        registerValueModifier(metadata.name(), modifier, metadata);
    }

    /**
     * Registers a global {@link ValueModifier} with explicit authoring {@link ModifierMetadata}.
     *
     * @param name     The command identifier used in description tags.
     * @param modifier The {@link ValueModifier} implementation.
     * @param metadata Descriptive metadata for authoring tools and autocomplete.
     */
    public static void registerValueModifier(String name, ValueModifier modifier, ModifierMetadata metadata) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(modifier, "modifier");
        synchronized (REGISTRY_LOCK) {
            VALUE_MODIFIERS.put(name, modifier);
            VALUE_MODIFIER_METADATA.put(name, metadata != null ? metadata : ModifierMetadata.defaultValue(name));
            valueModifiersView = Collections.unmodifiableMap(new LinkedHashMap<>(VALUE_MODIFIERS));
            valueModifierMetadataView = Collections.unmodifiableMap(new LinkedHashMap<>(VALUE_MODIFIER_METADATA));
            valueModifierPattern = null;
        }
    }

    /**
     * Registers a global {@link StyleModifier} available to all dynamic descriptions.
     *
     * @param name     The style command identifier used in description tags (e.g., {@code "rgb"}).
     * @param modifier The {@link StyleModifier} implementation.
     */
    public static void registerStyleModifier(String name, StyleModifier modifier) {
        registerStyleModifier(name, modifier, ModifierMetadata.defaultStyle(name));
    }

    /**
     * Registers a global {@link StyleModifier} using the tag name declared in {@code metadata}.
     *
     * @param metadata Descriptive metadata (including tag name, syntax hint, and optional icon).
     * @param modifier The {@link StyleModifier} implementation.
     */
    public static void registerStyleModifier(ModifierMetadata metadata, StyleModifier modifier) {
        registerStyleModifier(metadata.name(), modifier, metadata);
    }

    /**
     * Registers a global {@link StyleModifier} with explicit authoring {@link ModifierMetadata}.
     *
     * @param name     The style command identifier used in description tags.
     * @param modifier The {@link StyleModifier} implementation.
     * @param metadata Descriptive metadata for authoring tools and autocomplete.
     */
    public static void registerStyleModifier(String name, StyleModifier modifier, ModifierMetadata metadata) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(modifier, "modifier");
        synchronized (REGISTRY_LOCK) {
            GLOBAL_STYLE_MODIFIERS.put(name, modifier);
            GLOBAL_STYLE_MODIFIER_METADATA.put(name, metadata != null ? metadata : ModifierMetadata.defaultStyle(name));
            globalStyleModifiersView = Collections.unmodifiableMap(new LinkedHashMap<>(GLOBAL_STYLE_MODIFIERS));
            globalStyleModifierMetadataView = Collections.unmodifiableMap(new LinkedHashMap<>(GLOBAL_STYLE_MODIFIER_METADATA));
        }
    }

    /**
     * Returns an unmodifiable snapshot view of all registered global {@link ValueModifier}s.
     */
    public static Map<String, ValueModifier> getValueModifiers() {
        return valueModifiersView;
    }

    /**
     * Returns an unmodifiable snapshot view of all registered global {@link StyleModifier}s.
     */
    public static Map<String, StyleModifier> getGlobalStyleModifiers() {
        return globalStyleModifiersView;
    }

    /**
     * Returns an unmodifiable snapshot view of metadata for all registered global {@link ValueModifier}s.
     */
    public static Map<String, ModifierMetadata> getValueModifierMetadata() {
        return valueModifierMetadataView;
    }

    /**
     * Returns an unmodifiable snapshot view of metadata for all registered global {@link StyleModifier}s.
     */
    public static Map<String, ModifierMetadata> getGlobalStyleModifierMetadata() {
        return globalStyleModifierMetadataView;
    }

    private static Pattern getValueModifierPattern() {
        Pattern pattern = valueModifierPattern;
        if (pattern == null) {
            synchronized (REGISTRY_LOCK) {
                pattern = valueModifierPattern;
                if (pattern == null) {
                    if (VALUE_MODIFIERS.isEmpty()) {
                        pattern = Pattern.compile("<(?!):([^><]+)>");
                    } else {
                        String keys = VALUE_MODIFIERS.keySet().stream()
                                .map(Pattern::quote)
                                .collect(Collectors.joining("|"));
                        pattern = Pattern.compile("<(" + keys + ")(?::([^><:]+))?:([^><]+)>");
                    }
                    valueModifierPattern = pattern;
                }
            }
        }
        return pattern;
    }

    /**
     * Evaluates a raw description string and constructs a formatted rich text {@link MutableComponent}.
     * <p>
     * Executes pointer resolution, nested mathematical value modifications, and rich style tag
     * applications sequentially.
     *
     * @param rawDescription The unformatted translation string containing dynamic tag syntax.
     * @param currentLevel   The active enchantment level for {@code <val:key>} pointer evaluation.
     * @param maxLevel       The maximum enchantment level for {@code <array:key>} bracket generation.
     * @param args           The map of dynamic {@link LevelBasedValue} pointers extracted from the enchantment.
     * @param baseStyle      The foundational {@link Style} applied to unstyled root text segments.
     * @param contextStyles  An optional map of context-specific {@link StyleModifier}s that override global style modifiers.
     * @return The fully evaluated and styled {@link MutableComponent}.
     */
    public static MutableComponent parseAndFormat(String rawDescription, int currentLevel, int maxLevel, Map<String, LevelBasedValue> args, Style baseStyle, Map<String, StyleModifier> contextStyles) {
        String evaluatedText = rawDescription;
        if (args != null && !args.isEmpty()) {
            evaluatedText = DynamicDescriptionParser.parse(rawDescription, currentLevel, maxLevel, args);
        }

        String modifierEvaluatedText = processValueModifiers(evaluatedText);
        return processStyleModifiers(modifierEvaluatedText, baseStyle, contextStyles);
    }

    private static String processValueModifiers(String input) {
        Matcher matcher = getValueModifierPattern().matcher(input);
        boolean changed = false;
        StringBuilder sb = new StringBuilder();

        while (matcher.find()) {
            String cmd = matcher.group(1);
            String arg = matcher.group(2);
            String content = matcher.group(3);
            String result = applyCommand(cmd, arg, content);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(result));
            changed = true;
        }
        matcher.appendTail(sb);

        if (changed) {
            return processValueModifiers(sb.toString());
        }
        return input;
    }

    private static String applyCommand(String cmd, String arg, String content) {
        ValueModifier modifier = valueModifiersView.get(cmd);
        if (modifier == null) return "<" + cmd + (arg != null ? ":" + arg : "") + ":" + content + ">";

        if (content.startsWith("[") && content.endsWith("]")) {
            String inner = content.substring(1, content.length() - 1);
            String[] parts = inner.split(",\\s*");
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < parts.length; i++) {
                sb.append(applySingleModifier(modifier, arg, parts[i].trim()));
                if (i < parts.length - 1) sb.append(", ");
            }
            sb.append("]");
            return sb.toString();
        }
        return applySingleModifier(modifier, arg, content);
    }

    private static String applySingleModifier(ValueModifier modifier, String arg, String value) {
        try {
            float fVal = Float.parseFloat(value);
            return modifier.apply(arg, fVal);
        } catch (NumberFormatException e) {
            return value;
        }
    }

    private static String formatNumber(float value) {
        if (value == (long) value) {
            return String.format("%d", (long) value);
        } else {
            return String.valueOf(value).replaceAll("0*$", "").replaceAll("\\.$", "");
        }
    }

    private static MutableComponent processStyleModifiers(String input, Style baseStyle, Map<String, StyleModifier> contextModifiers) {
        MutableComponent root = Component.empty();
        Stack<Style> styleStack = new Stack<>();
        styleStack.push(baseStyle);
        Map<String, StyleModifier> globalStyles = globalStyleModifiersView;

        int depth = 0;
        Stack<Integer> colorTagDepths = new Stack<>();
        StringBuilder currentText = new StringBuilder();

        for (int i = 0; i < input.length(); i++) {
            if (input.charAt(i) == '<') {
                int colonIdx = input.indexOf(':', i);
                int bracketIdx = input.indexOf('>', i);

                if (colonIdx != -1 && (bracketIdx == -1 || colonIdx < bracketIdx)) {
                    String fullTag = input.substring(i + 1, colonIdx);
                    String cmd = fullTag;
                    String arg = null;

                    int eqIdx = fullTag.indexOf('=');
                    if (eqIdx != -1) {
                        cmd = fullTag.substring(0, eqIdx);
                        arg = fullTag.substring(eqIdx + 1);
                    }

                    StyleModifier mod = contextModifiers != null ? contextModifiers.get(cmd) : null;
                    if (mod == null) mod = globalStyles.get(cmd);

                    if (mod != null) {
                        Style newStyle = mod.apply(styleStack.peek(), arg);
                        flushText(root, currentText, styleStack.peek());
                        depth++;
                        colorTagDepths.push(depth);
                        styleStack.push(newStyle);
                        i = colonIdx;
                        continue;
                    }
                }
                depth++;
                currentText.append('<');
            } else if (input.charAt(i) == '>') {
                if (!colorTagDepths.isEmpty() && colorTagDepths.peek() == depth) {
                    flushText(root, currentText, styleStack.peek());
                    styleStack.pop();
                    colorTagDepths.pop();
                } else {
                    currentText.append('>');
                }
                depth = Math.max(0, depth - 1);
            } else {
                currentText.append(input.charAt(i));
            }
        }
        flushText(root, currentText, styleStack.peek());
        return root;
    }

    private static void flushText(MutableComponent root, StringBuilder text, Style style) {
        if (text.length() > 0) {
            root.append(Component.literal(text.toString()).withStyle(style));
            text.setLength(0);
        }
    }

    /**
     * Wraps a styled rich text {@link Component} into multiple lines constrained by a maximum character count,
     * preserving individual token styles across line breaks.
     *
     * @param root         The source rich text {@link Component} to wrap.
     * @param maxChars     The maximum character length permitted per line.
     * @param nestingDepth The number of leading spaces prepended to each wrapped line.
     * @return A list of wrapped line {@link Component}s.
     */
    public static List<Component> wrapRich(Component root, int maxChars, int nestingDepth) {
        List<Component> lines = new ArrayList<>();
        MutableComponent[] currentLine = {Component.empty()};
        int[] currentLength = {0};
        String indent = " ".repeat(nestingDepth);

        root.visitWithoutResult((style, string) -> {
            String[] tokens = string.split("(?<=\\s)|(?=\\s)");
            for (String token : tokens) {
                if (token.isEmpty()) continue;

                if (currentLength[0] + token.length() > maxChars && currentLength[0] > 0) {
                    lines.add(Component.literal(indent).append(currentLine[0]));
                    currentLine[0] = Component.empty();
                    currentLength[0] = 0;
                    if (token.isBlank()) continue;
                }

                currentLine[0].append(Component.literal(token).withStyle(style));
                currentLength[0] += token.length();
            }
            return java.util.Optional.empty();
        }, Style.EMPTY);

        if (currentLength[0] > 0) {
            lines.add(Component.literal(indent).append(currentLine[0]));
        }
        return lines;
    }
}