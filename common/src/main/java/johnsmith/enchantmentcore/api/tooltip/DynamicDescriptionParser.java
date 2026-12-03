package johnsmith.enchantmentcore.api.tooltip;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import johnsmith.enchantmentcore.api.tooltip.formatting.StyleModifier;

import net.minecraft.world.item.enchantment.LevelBasedValue;

/**
 * Utility class responsible for interpolating evaluated {@link LevelBasedValue} pointers into
 * localized enchantment description strings.
 * <p>
 * Supports two distinct placeholder syntaxes within language files:
 * <ul>
 *   <li>{@code <val:key>}: Evaluates the bound {@link LevelBasedValue} at the enchantment's {@code currentLevel}.</li>
 *   <li>{@code <array:key>}: Generates a bracketed progression list {@code [lvl 1, lvl 2, ..., maxLevel]} up to {@code maxLevel}.</li>
 * </ul>
 */
public class DynamicDescriptionParser {
    /**
     * Severity level for non-destructive description validation diagnostics.
     */
    public enum DiagnosticSeverity {
        WARNING,
        ERROR
    }

    /**
     * Single validation finding for an enchantment description draft.
     *
     * @param severity   Diagnostic severity.
     * @param startIndex Inclusive character index in the raw description.
     * @param endIndex   Exclusive character index in the raw description.
     * @param message    Human-readable diagnostic explanation.
     */
    public record Diagnostic(DiagnosticSeverity severity, int startIndex, int endIndex, String message) {}

    /** Regex pattern matching single-level {@code <val:key>} placeholders. */
    private static final Pattern VAL_PATTERN = Pattern.compile("<val:([^>]+)>");

    /** Regex pattern matching multi-level {@code <array:key>} placeholders. */
    private static final Pattern ARRAY_PATTERN = Pattern.compile("<array:([^>]+)>");

    /**
     * Fast-path scan for any {@code <val:key>} or {@code <array:key>} pointer references in
     * {@code rawDescription} whose keys do not exist in {@code args}.
     *
     * @param rawDescription The localized description template.
     * @param args           The enchantment's {@code DESCRIPTION_ARGS} map (may be {@code null}).
     * @return An ordered, deduplicated list of missing pointer keys (empty if all references resolve).
     */
    public static List<String> findMissingPointers(String rawDescription, Map<String, LevelBasedValue> args) {
        if (rawDescription == null || rawDescription.indexOf('<') == -1) {
            return List.of();
        }
        Set<String> missing = null;
        Matcher valMatcher = VAL_PATTERN.matcher(rawDescription);
        while (valMatcher.find()) {
            String key = valMatcher.group(1);
            if (args == null || !args.containsKey(key)) {
                if (missing == null) missing = new LinkedHashSet<>();
                missing.add(key);
            }
        }
        Matcher arrMatcher = ARRAY_PATTERN.matcher(rawDescription);
        while (arrMatcher.find()) {
            String key = arrMatcher.group(1);
            if (args == null || !args.containsKey(key)) {
                if (missing == null) missing = new LinkedHashSet<>();
                missing.add(key);
            }
        }
        return missing == null ? List.of() : List.copyOf(missing);
    }

    /**
     * Parses a raw translation string and replaces all {@code <val:key>} and {@code <array:key>}
     * placeholders using the provided map of {@link LevelBasedValue} arguments.
     * <p>
     * If a referenced key is missing from {@code args}, the raw placeholder token is left intact in
     * the output string to aid debugging.
     *
     * @param translatedBase The raw localized string containing pointer placeholders.
     * @param currentLevel   The active level of the enchantment used to evaluate {@code <val:key>} tags.
     * @param maxLevel       The maximum level of the enchantment used to evaluate {@code <array:key>} tags.
     * @param args           The map of string pointer IDs to {@link LevelBasedValue} instances (from {@link johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents#DESCRIPTION_ARGS}).
     * @return The interpolated string with all resolved numeric values formatted cleanly.
     */
    public static String parse(String translatedBase, int currentLevel, int maxLevel, Map<String, LevelBasedValue> args) {
        // If no arguments are defined, return the base string untouched for performance
        if (args == null || args.isEmpty()) {
            return translatedBase;
        }

        // 1. Process <val:...> syntax
        Matcher valMatcher = VAL_PATTERN.matcher(translatedBase);
        StringBuilder sb = new StringBuilder();
        while (valMatcher.find()) {
            String key = valMatcher.group(1);
            LevelBasedValue lbv = args.get(key);
            if (lbv != null) {
                float val = lbv.calculate(currentLevel);
                valMatcher.appendReplacement(sb, Matcher.quoteReplacement(formatNumber(val)));
            } else {
                // If the key is missing, leave the syntax visible so the dev can debug it
                valMatcher.appendReplacement(sb, Matcher.quoteReplacement(valMatcher.group(0)));
            }
        }
        valMatcher.appendTail(sb);
        String result = sb.toString();

        // 2. Process <array:...> syntax
        Matcher arrMatcher = ARRAY_PATTERN.matcher(result);
        sb = new StringBuilder();
        while (arrMatcher.find()) {
            String key = arrMatcher.group(1);
            LevelBasedValue lbv = args.get(key);
            if (lbv != null) {
                StringBuilder arrStr = new StringBuilder("[");
                for (int i = 1; i <= maxLevel; i++) {
                    arrStr.append(formatNumber(lbv.calculate(i)));
                    if (i < maxLevel) arrStr.append(", ");
                }
                arrStr.append("]");
                arrMatcher.appendReplacement(sb, Matcher.quoteReplacement(arrStr.toString()));
            } else {
                arrMatcher.appendReplacement(sb, Matcher.quoteReplacement(arrMatcher.group(0)));
            }
        }
        arrMatcher.appendTail(sb);

        return sb.toString();
    }

    /**
     * Validates a raw description string against available pointer arguments and all globally registered
     * modifiers plus optional formatter-specific {@code contextStyles}.
     *
     * @param rawDescription The unformatted description draft.
     * @param args           Available {@code DESCRIPTION_ARGS} pointer map (may be {@code null}).
     * @param contextStyles  Optional formatter-specific style modifiers (may be {@code null}).
     * @return List of non-destructive {@link Diagnostic} findings (empty if valid).
     */
    public static List<Diagnostic> validate(String rawDescription, Map<String, LevelBasedValue> args, Map<String, StyleModifier> contextStyles) {
        Set<String> styleNames = new HashSet<>(DynamicDescriptionFormatter.getGlobalStyleModifiers().keySet());
        if (contextStyles != null) {
            styleNames.addAll(contextStyles.keySet());
        }
        return validate(rawDescription, args, DynamicDescriptionFormatter.getValueModifiers().keySet(), styleNames);
    }

    /**
     * Validates a raw description string for unknown pointers, unbalanced tag delimiters, and invalid
     * modifier arguments without mutating or rejecting the input.
     *
     * @param rawDescription      The unformatted description draft.
     * @param args                Available {@code DESCRIPTION_ARGS} pointer map (may be {@code null}).
     * @param knownValueModifiers Set of valid value modifier tag names.
     * @param knownStyleModifiers Set of valid style modifier tag names.
     * @return List of {@link Diagnostic} findings.
     */
    public static List<Diagnostic> validate(
            String rawDescription,
            Map<String, LevelBasedValue> args,
            Set<String> knownValueModifiers,
            Set<String> knownStyleModifiers
    ) {
        List<Diagnostic> diagnostics = new ArrayList<>();
        if (rawDescription == null || rawDescription.isEmpty()) {
            return diagnostics;
        }

        // 1. Validate bracket balance
        Deque<Integer> openStack = new ArrayDeque<>();
        for (int i = 0; i < rawDescription.length(); i++) {
            char c = rawDescription.charAt(i);
            if (c == '<') {
                openStack.push(i);
            } else if (c == '>') {
                if (openStack.isEmpty()) {
                    diagnostics.add(new Diagnostic(DiagnosticSeverity.WARNING, i, i + 1, "Unmatched closing '>' at index " + i));
                } else {
                    openStack.pop();
                }
            }
        }
        while (!openStack.isEmpty()) {
            int pos = openStack.pop();
            diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, pos, pos + 1, "Unclosed '<' tag starting at index " + pos));
        }

        // 2. Validate <val:key> and <array:key> pointers
        validatePointerPattern(VAL_PATTERN, "val", rawDescription, args, diagnostics);
        validatePointerPattern(ARRAY_PATTERN, "array", rawDescription, args, diagnostics);

        // 3. Validate modifier headers (<tag:...> or <tag=arg:...>)
        for (int i = 0; i < rawDescription.length(); i++) {
            if (rawDescription.charAt(i) != '<') continue;
            int colonIdx = rawDescription.indexOf(':', i + 1);
            int closeIdx = rawDescription.indexOf('>', i + 1);
            int nextOpenIdx = rawDescription.indexOf('<', i + 1);
            if (colonIdx == -1 || (closeIdx != -1 && closeIdx < colonIdx) || (nextOpenIdx != -1 && nextOpenIdx < colonIdx)) {
                continue;
            }

            String header = rawDescription.substring(i + 1, colonIdx);
            if (header.equals("val") || header.equals("array") || header.isBlank() || header.contains(" ")) {
                continue;
            }

            int eqIdx = header.indexOf('=');
            String cmd = eqIdx != -1 ? header.substring(0, eqIdx) : header;
            String eqArg = eqIdx != -1 ? header.substring(eqIdx + 1) : null;

            if (knownStyleModifiers != null && knownStyleModifiers.contains(cmd)) {
                validateStyleTag(cmd, eqArg, i, colonIdx + 1, diagnostics);
            } else if (knownValueModifiers != null && knownValueModifiers.contains(cmd)) {
                if (eqIdx != -1) {
                    diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, i, colonIdx + 1,
                            "Value modifier '" + cmd + "' uses ':' for parameters, not '='"));
                } else {
                    validateValueModifierArgs(cmd, rawDescription, i, colonIdx, diagnostics);
                }
            } else {
                diagnostics.add(new Diagnostic(DiagnosticSeverity.WARNING, i, colonIdx + 1,
                        "Unknown modifier tag '<" + cmd + ":...>'"));
            }
        }

        return diagnostics;
    }

    private static void validatePointerPattern(
            Pattern pattern,
            String kind,
            String rawDescription,
            Map<String, LevelBasedValue> args,
            List<Diagnostic> diagnostics
    ) {
        Matcher matcher = pattern.matcher(rawDescription);
        while (matcher.find()) {
            String key = matcher.group(1);
            if (args == null || !args.containsKey(key)) {
                String hint = (args == null || args.isEmpty())
                        ? " (this enchantment defines no DESCRIPTION_ARGS pointers)"
                        : " (available: " + String.join(", ", args.keySet()) + ")";
                diagnostics.add(new Diagnostic(
                        DiagnosticSeverity.ERROR,
                        matcher.start(),
                        matcher.end(),
                        "Unknown <" + kind + ":" + key + "> pointer" + hint
                ));
            }
        }
    }

    private static void validateStyleTag(String cmd, String arg, int start, int end, List<Diagnostic> diagnostics) {
        if (cmd.equals("rgb")) {
            if (arg == null || arg.isEmpty()) {
                diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, start, end, "Missing color argument in <rgb=#RRGGBB:...>"));
            } else if (arg.startsWith("#")) {
                String hex = arg.substring(1);
                if (hex.length() != 6 || !hex.matches("[0-9a-fA-F]{6}")) {
                    diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, start, end, "Invalid hex color '" + arg + "' (expected #RRGGBB)"));
                }
            } else {
                String[] parts = arg.split(",");
                if (parts.length != 3) {
                    diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, start, end, "Invalid rgb argument '" + arg + "' (expected #RRGGBB or r,g,b)"));
                } else {
                    for (String p : parts) {
                        try {
                            int v = Integer.parseInt(p.trim());
                            if (v < 0 || v > 255) {
                                diagnostics.add(new Diagnostic(DiagnosticSeverity.WARNING, start, end, "RGB component out of 0..255 range: " + v));
                            }
                        } catch (NumberFormatException e) {
                            diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, start, end, "Non-numeric RGB component '" + p.trim() + "'"));
                        }
                    }
                }
            }
        } else if (cmd.equals("argb")) {
            if (arg == null || !arg.startsWith("#") || !arg.substring(1).matches("[0-9a-fA-F]{8}")) {
                diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, start, end, "Invalid ARGB argument '" + arg + "' (expected #AARRGGBB)"));
            }
        }
    }

    private static void validateValueModifierArgs(String cmd, String raw, int tagStart, int firstColon, List<Diagnostic> diagnostics) {
        // Find matching '>' for this tag while tracking nested '<...>'
        int depth = 0;
        int matchClose = -1;
        int secondColonAtTop = -1;
        for (int j = firstColon + 1; j < raw.length(); j++) {
            char c = raw.charAt(j);
            if (c == '<') {
                depth++;
            } else if (c == '>') {
                if (depth == 0) {
                    matchClose = j;
                    break;
                }
                depth--;
            } else if (c == ':' && depth == 0 && secondColonAtTop == -1) {
                secondColonAtTop = j;
            }
        }

        if (matchClose == -1) return;

        String argStr = secondColonAtTop != -1 ? raw.substring(firstColon + 1, secondColonAtTop) : null;
        if (cmd.equals("div") || cmd.equals("add")) {
            if (argStr == null || argStr.isEmpty()) {
                diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, tagStart, matchClose + 1,
                        "Modifier '" + cmd + "' requires a numeric argument: <" + cmd + ":number:value>"));
                return;
            }
            try {
                float parsed = Float.parseFloat(argStr);
                if (cmd.equals("div") && parsed == 0.0F) {
                    diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, tagStart, matchClose + 1,
                            "Division by zero in <div:0:...>"));
                }
            } catch (NumberFormatException e) {
                diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, tagStart, matchClose + 1,
                        "Invalid numeric argument '" + argStr + "' for <" + cmd + ":...>"));
            }
        } else if ((cmd.equals("ceil") || cmd.equals("floor") || cmd.equals("fixed")) && argStr != null) {
            try {
                int decimals = Integer.parseInt(argStr);
                if (decimals < 0) {
                    diagnostics.add(new Diagnostic(DiagnosticSeverity.WARNING, tagStart, matchClose + 1,
                            "Negative decimal count '" + decimals + "' in <" + cmd + ":...>"));
                }
            } catch (NumberFormatException e) {
                diagnostics.add(new Diagnostic(DiagnosticSeverity.ERROR, tagStart, matchClose + 1,
                        "Expected integer decimal count in <" + cmd + ":" + argStr + ":...>"));
            }
        }
    }

    /**
     * Formats floating-point numbers cleanly, stripping trailing zeroes and unnecessary {@code .0} decimal suffixes.
     *
     * @param value The float value to format.
     * @return The formatted numeric string.
     */
    public static String formatNumber(float value) {
        if (value == (long) value) {
            return String.format("%d", (long) value);
        } else {
            // Strip trailing zeroes and trailing decimals if they exist
            return String.valueOf(value).replaceAll("0*$", "").replaceAll("\\.$", "");
        }
    }
}