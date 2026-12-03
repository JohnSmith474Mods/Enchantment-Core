package johnsmith.enchantmentcore.client.gui.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DataResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import johnsmith.enchantmentcore.api.client.designer.ChildNodeSpec;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry;
import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.NodeEditorSpec;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.design.JavaDatagenEmitter;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.AutocompletePopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.ContextMenuPopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.CreateNewModal;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.DirtyConfirmModal;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.SearchGuidePopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.SlotsCheckboxPopover;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.client.gui.designer.DesignerShortcuts;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.client.gui.designer.DesignerWidgets;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState.EffectComponentEntry;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState.Severity;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState.SpellFieldBinding;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState.Template;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState.ValidationIssue;
import johnsmith.enchantmentcore.api.client.designer.EffectComponentKind;
import johnsmith.enchantmentcore.client.gui.designer.builtin.BuiltinDesignerSpecs;
import johnsmith.enchantmentcore.client.gui.designer.shell.DesignerShellScreen;
import johnsmith.enchantmentcore.client.gui.designer.shell.InspectorFormView;
import johnsmith.enchantmentcore.client.gui.designer.shell.LevelBasedValueInspector;
import johnsmith.enchantmentcore.client.gui.designer.shell.OutlineNode;
import johnsmith.enchantmentcore.client.gui.widget.CodeTextArea;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Enchantment Designer v2 built on the Config Overhauled Landing-Page-inspired {@link DesignerShellScreen}.
 * <p>
 * Organizes enchantment metadata, arbitrary-depth effect trees, spell field bindings, and live
 * JSON / Java Datagen views inside a clean Master-Detail shell backed by {@link DesignerRegistry}.
 */
public class EnchantmentDesignerScreen extends DesignerShellScreen<EnchantmentDraftState> {

    private sealed interface NodePayload {
        record MetadataRoot() implements NodePayload {}
        record IdentitySection() implements NodePayload {}
        record CompatibilitySection() implements NodePayload {}
        record CostsSection() implements NodePayload {}
        record EffectsRoot() implements NodePayload {}
        record ComponentNode(int compIndex) implements NodePayload {}
        record EffectEntryNode(int compIndex, int entryIndex, List<Integer> subPath) implements NodePayload {}
        record SpellFieldBindingNode(int compIndex, int bindingIndex) implements NodePayload {}
        record SourceRoot() implements NodePayload {}
        record RawJsonNode() implements NodePayload {}
        record JavaDatagenNode() implements NodePayload {}
    }

    private record CodeBtnRect(int x, int y, int w, int h, String label, Runnable onClick) {}

    private static final EditorIcon ICON_BOOK = EditorIcon.ofItem(Items.ENCHANTED_BOOK);
    private static final EditorIcon ICON_TAG = EditorIcon.ofItem(Items.NAME_TAG);
    private static final EditorIcon ICON_ARMOR = EditorIcon.ofItem(Items.DIAMOND_CHESTPLATE);
    private static final EditorIcon ICON_XP = EditorIcon.ofItem(Items.EXPERIENCE_BOTTLE);
    private static final EditorIcon ICON_EFFECTS = EditorIcon.ofItem(Items.BLAZE_POWDER);
    private static final EditorIcon ICON_SPELL_FIELD = EditorIcon.ofItem(Items.ENDER_EYE);
    private static final EditorIcon ICON_SOURCE = EditorIcon.ofItem(Items.WRITABLE_BOOK);
    private static final EditorIcon ICON_PAPER = EditorIcon.ofItem(Items.PAPER);
    private static final EditorIcon ICON_JAVA = EditorIcon.ofItem(Items.BOOK);
    private static final EditorIcon ICON_MODDED = EditorIcon.ofItem(Items.COMMAND_BLOCK);

    private static final List<String> POST_ATTACK_TARGETS = List.of("attacker", "damaging_entity", "victim");
    private static final List<String> ATTRIBUTE_OPS = List.of("add_value", "add_multiplied_base", "add_multiplied_total");

    private EnchantmentDraftState draft;
    private EnchantmentDraftState baselineSnapshot;
    private List<ValidationIssue> validationIssues = List.of();
    private final AtomicInteger costPreviewLevel = new AtomicInteger(1);

    private enum CodePaneFocus { NONE, TOOLBAR_BTN, BREADCRUMB, CODE_AREA }

    // Code pane state (Raw JSON & Java Datagen nodes)
    private CodeTextArea codeArea;
    private String codeAreaMode = "";
    private String pendingRawJson = "";
    private final List<CodeBtnRect> codeToolbarBtns = new ArrayList<>();
    private int codeCrumbX, codeCrumbY, codeCrumbW, codeCrumbH;
    private CodePaneFocus codePaneFocus = CodePaneFocus.NONE;
    private int codePaneBtnIndex = 0;

    public EnchantmentDesignerScreen(Identifier targetId, JsonObject initialJson) {
        super(
                Component.literal("Enchantment Designer"),
                null,
                EnchantmentDraftState::deepCopy,
                buildInitialDraft(targetId, initialJson),
                "metadata/identity"
        );
        BuiltinDesignerSpecs.ensureRegistered();
        this.draft = buildInitialDraft(targetId, initialJson);
        this.baselineSnapshot = this.draft.deepCopy();
        this.undoHistory.reset(this.draft, "metadata/identity");
        recomputeValidationAndDirty();
    }

    private static EnchantmentDraftState buildInitialDraft(Identifier targetId, JsonObject initialJson) {
        Identifier safeId = targetId != null ? targetId : Identifier.withDefaultNamespace("custom_enchantment");
        RegistryAccess ra = resolveStaticRegistryAccess();
        return initialJson != null
                ? EnchantmentDraftState.fromJson(safeId, initialJson, ra)
                : EnchantmentDraftState.fromTemplate(safeId, Template.SPELL_FIELD_TRIGGER);
    }

    private static RegistryAccess resolveStaticRegistryAccess() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        if (mc.level != null) return mc.level.registryAccess();
        if (mc.getConnection() != null) return mc.getConnection().registryAccess();
        return null;
    }

    // -------------------------------------------------------------------------
    // DesignerShellScreen Contract
    // -------------------------------------------------------------------------

    @Override
    protected EnchantmentDraftState getDraftState() {
        return this.draft;
    }

    @Override
    protected void applyDraftState(EnchantmentDraftState snapshot) {
        this.draft = snapshot.deepCopy();
        recomputeValidationAndDirty();
        invalidateCodeArea();
    }

    @Override
    protected String getOutlineTitle() {
        return "Outline";
    }

    @Override
    protected String getDefaultOutlinePath() {
        return "metadata/identity";
    }

    @Override
    protected String getHeaderTitle() {
        return resolveDisplayTitle();
    }

    @Override
    protected String getHeaderIdLine() {
        return this.draft.targetIdRaw != null ? this.draft.targetIdRaw : this.draft.targetId.toString();
    }

    @Override
    protected String getHeaderSummaryLine() {
        int compCount = this.draft.effects.size();
        String slotsStr = this.draft.slots.stream()
                .map(EquipmentSlotGroup::getSerializedName)
                .collect(Collectors.joining(", "));
        return "Max Lv " + this.draft.maxLevel
                + "  •  Weight " + this.draft.weight
                + "  •  " + compCount + (compCount == 1 ? " effect component" : " effect components")
                + "  •  Slots: " + (slotsStr.isEmpty() ? "none" : slotsStr);
    }

    @Override
    protected EditorIcon getHeaderIcon() {
        return ICON_BOOK;
    }

    @Override
    protected ValidationSeverity getHeaderValidationSeverity() {
        boolean hasWarn = false;
        for (ValidationIssue issue : this.validationIssues) {
            if (issue.severity() == Severity.ERROR) return ValidationSeverity.ERROR;
            if (issue.severity() == Severity.WARNING) hasWarn = true;
        }
        return hasWarn ? ValidationSeverity.WARNING : null;
    }

    @Override
    protected String getHeaderValidationPillText() {
        int errors = 0, warnings = 0;
        for (ValidationIssue i : this.validationIssues) {
            if (i.severity() == Severity.ERROR) errors++;
            else warnings++;
        }
        if (errors > 0) return "✖ " + errors + (errors == 1 ? " error" : " errors");
        if (warnings > 0) return "⚠ " + warnings + (warnings == 1 ? " warning" : " warnings");
        return "✔ Valid";
    }

    @Override
    protected void onValidationPillClicked() {
        if (this.validationIssues.isEmpty()) {
            showStatus("Enchantment definition is valid!", ValidationSeverity.INFO);
            return;
        }
        ValidationIssue first = this.validationIssues.get(0);
        String fk = first.fieldKey();
        if ("target_id".equals(fk)) {
            this.editorContext.navigateToPath("metadata/identity");
        } else if ("supported_items".equals(fk) || "primary_items".equals(fk)) {
            this.editorContext.navigateToPath("metadata/compatibility");
        } else if ("max_cost".equals(fk)) {
            this.editorContext.navigateToPath("metadata/costs");
        } else if (fk.startsWith("effect:")) {
            String compId = fk.substring("effect:".length());
            for (int i = 0; i < this.draft.effects.size(); i++) {
                if (this.draft.effects.get(i).componentId.toString().equals(compId)) {
                    this.editorContext.navigateToPath("effects/" + i);
                    break;
                }
            }
        }
        showStatus(first.message(), first.severity() == Severity.ERROR ? ValidationSeverity.ERROR : ValidationSeverity.WARNING);
    }

    @Override
    protected String getSwitchButtonLabel() {
        return resolveDisplayTitle() + " ▼";
    }

    @Override
    protected void onSwitchButtonClicked(int anchorX, int anchorY, int anchorH) {
        List<DesignerSuggestion> items = DesignerWidgets.buildTargetEnchantmentSuggestions(this.editorContext.registryAccess());
        setActiveOverlay(new AutocompletePopover(
                this.font,
                anchorX,
                anchorY,
                anchorH,
                260,
                220,
                this.width,
                this.height,
                true,
                "",
                items,
                picked -> {
                    setActiveOverlay(null);
                    Identifier next = Identifier.tryParse(picked.value());
                    if (next != null) switchToTargetEnchantment(next);
                },
                () -> setActiveOverlay(null),
                "+ Create New Enchantment...",
                () -> {
                    setActiveOverlay(null);
                    openCreateNewModal();
                }
        ));
    }

    @Override
    protected List<ContextMenuPopover.MenuItem> buildFileMenuItems() {
        return List.of(
                ContextMenuPopover.MenuItem.of("Save Draft", DesignerShortcuts.label(Config.KEY_QUICK_SAVE), this::onQuickSave),
                ContextMenuPopover.MenuItem.of("New Enchantment...", "", this::openCreateNewModal),
                ContextMenuPopover.MenuItem.sep(),
                ContextMenuPopover.MenuItem.of("Export Datapack JSON", "", this::exportDatapackJson),
                ContextMenuPopover.MenuItem.of("Export Java Datagen", "", this::exportJavaBuilder),
                ContextMenuPopover.MenuItem.of("Copy JSON to Clipboard", "", this::copyJsonToClipboard),
                ContextMenuPopover.MenuItem.of("Open Exports Folder", "", this::openExportsFolder),
                ContextMenuPopover.MenuItem.sep(),
                ContextMenuPopover.MenuItem.of("Open Description Builder", "", this::openDescriptionBuilder),
                ContextMenuPopover.MenuItem.danger("Discard Unsaved Changes", this::discardUnsavedChanges)
        );
    }

    @Override
    protected List<FooterButtonSpec> buildFooterButtons() {
        return List.of(
                new FooterButtonSpec("Description Builder", 136, false, this::openDescriptionBuilder),
                new FooterButtonSpec("Done", 136, true, this::onClose)
        );
    }

    @Override
    protected List<SearchGuidePopover.GuideEntry> buildSearchGuideEntries() {
        return List.of(
                new SearchGuidePopover.GuideEntry("#errors", "Nodes with validation issues"),
                new SearchGuidePopover.GuideEntry("#group:metadata", "Identity, compatibility & costs"),
                new SearchGuidePopover.GuideEntry("#group:effects", "Effect components & entries"),
                new SearchGuidePopover.GuideEntry("#group:source", "Raw JSON & Java Datagen"),
                new SearchGuidePopover.GuideEntry("#id:", "Match component or effect ID")
        );
    }

    @Override
    protected int getActiveMaxLevel() {
        return Math.max(1, this.draft.maxLevel);
    }

    @Override
    protected Identifier getActiveTargetId() {
        return this.draft.targetId;
    }

    @Override
    protected Set<String> getExistingPointerIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (EffectComponentEntry e : this.draft.effects) {
            if (!e.isSpellFieldComponent()) {
                collectPointerIds(e.rawValue, ids);
            }
        }
        return ids;
    }

    @Override
    protected String getFieldValidationError(String fieldKey) {
        for (ValidationIssue issue : this.validationIssues) {
            if (issue.fieldKey().equals(fieldKey)) {
                return issue.message();
            }
        }
        return null;
    }

    @Override
    protected JsonElement getSelectedNodeElement(OutlineNode node) {
        if (node == null) return new JsonObject();
        Object p = node.payload();
        if (p instanceof NodePayload.ComponentNode cn) {
            EffectComponentEntry e = getComp(cn.compIndex());
            return e != null ? e.rawValue : new JsonObject();
        }
        if (p instanceof NodePayload.EffectEntryNode en) {
            JsonObject target = resolveEffectTargetObject(en);
            return target != null ? target : new JsonObject();
        }
        return new JsonObject();
    }

    @Override
    protected void refreshOutlineAndInspector(String preferredPath, boolean resetInspectorScroll) {
        recomputeValidationAndDirty();
        invalidateCodeArea();
        super.refreshOutlineAndInspector(preferredPath, resetInspectorScroll);
    }

    // -------------------------------------------------------------------------
    // Outline Tree Construction (Arbitrary Depth)
    // -------------------------------------------------------------------------

    @Override
    protected List<OutlineNode> buildOutlineNodes() {
        List<OutlineNode> roots = new ArrayList<>();

        // 1. Definition
        OutlineNode identityNode = OutlineNode.builder("metadata/identity", "identity", "Identity")
                .subtitle("ID, display title & tooltip")
                .icon(ICON_TAG)
                .group("metadata")
                .tag("identity").tag("title").tag("description")
                .severity(severityForKeys("target_id"))
                .payload(new NodePayload.IdentitySection())
                .build();

        OutlineNode compatNode = OutlineNode.builder("metadata/compatibility", "compatibility", "Compatibility")
                .subtitle(this.draft.supportedItems.isEmpty() ? "No supported items" : this.draft.supportedItems)
                .icon(ICON_ARMOR)
                .group("metadata")
                .tag("compatibility").tag("items").tag("slots").tag("exclusive")
                .severity(severityForKeys("supported_items", "primary_items"))
                .payload(new NodePayload.CompatibilitySection())
                .build();

        OutlineNode costsNode = OutlineNode.builder("metadata/costs", "costs", "Costs")
                .subtitle("Max Lv " + this.draft.maxLevel + " · Weight " + this.draft.weight)
                .icon(ICON_XP)
                .group("metadata")
                .tag("costs").tag("weight").tag("level").tag("anvil")
                .severity(severityForKeys("max_cost"))
                .payload(new NodePayload.CostsSection())
                .build();

        roots.add(OutlineNode.builder("metadata", "metadata", "Definition")
                .subtitle("3 sections")
                .icon(ICON_BOOK)
                .group("metadata")
                .child(identityNode)
                .child(compatNode)
                .child(costsNode)
                .payload(new NodePayload.MetadataRoot())
                .build());

        // 2. Effects (arbitrary depth)
        int compCount = this.draft.effects.size();
        OutlineNode.Builder effectsRoot = OutlineNode.builder("effects", "effects", "Effects")
                .subtitle(compCount + (compCount == 1 ? " component" : " components"))
                .icon(ICON_EFFECTS)
                .group("effects")
                .payload(new NodePayload.EffectsRoot());

        for (int i = 0; i < this.draft.effects.size(); i++) {
            effectsRoot.child(buildComponentOutlineNode(i, this.draft.effects.get(i)));
        }
        roots.add(effectsRoot.build());

        // 3. Export
        roots.add(OutlineNode.builder("source", "source", "Export")
                .subtitle("2 views")
                .icon(ICON_SOURCE)
                .group("source")
                .child(OutlineNode.builder("source/json", "raw_json", "Raw JSON")
                        .subtitle("Live datapack JSON")
                        .icon(ICON_PAPER)
                        .group("source")
                        .tag("json").tag("source")
                        .payload(new NodePayload.RawJsonNode())
                        .build())
                .child(OutlineNode.builder("source/java", "java_datagen", "Java Datagen")
                        .subtitle("Java builder source")
                        .icon(ICON_JAVA)
                        .group("source")
                        .tag("java").tag("datagen").tag("source")
                        .payload(new NodePayload.JavaDatagenNode())
                        .build())
                .payload(new NodePayload.SourceRoot())
                .build());

        return roots;
    }

    private OutlineNode buildComponentOutlineNode(int compIdx, EffectComponentEntry entry) {
        String path = "effects/" + compIdx;
        Identifier cid = entry.componentId;
        Optional<NodeEditorSpec> compSpec = DesignerRegistry.getEffectComponent(cid);
        String label = compSpec.map(s -> s.displayName().getString())
                .orElseGet(() -> DesignStorage.toPascalCase(cid.getPath()));
        EditorIcon icon = compSpec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);
        ValidationSeverity sev = severityForKeys("effect:" + cid);

        OutlineNode.Builder nb = OutlineNode.builder(path, cid.toString(), label)
                .icon(icon)
                .group("effects")
                .tag(cid.getNamespace())
                .tag(cid.getPath())
                .severity(sev)
                .onDuplicate(() -> {
                    this.draft.effects.add(compIdx + 1, entry.copy());
                    this.editorContext.commit("Duplicate " + label);
                    this.editorContext.navigateToPath("effects/" + (compIdx + 1));
                })
                .onDelete(() -> {
                    this.draft.effects.remove(compIdx);
                    this.editorContext.commit("Remove " + label);
                    this.editorContext.navigateToPath("effects");
                })
                .payload(new NodePayload.ComponentNode(compIdx));

        if (entry.isSpellFieldComponent()) {
            int sfCount = entry.spellFields.size();
            nb.subtitle(sfCount + (sfCount == 1 ? " spell field" : " spell fields"));
            for (int bi = 0; bi < entry.spellFields.size(); bi++) {
                final int bIdx = bi;
                SpellFieldBinding binding = entry.spellFields.get(bi);
                nb.child(OutlineNode.builder(path + "/" + bIdx, binding.triggerId,
                                "#" + (bIdx + 1) + " " + shortId(binding.triggerId))
                        .subtitle(binding.triggerId)
                        .icon(ICON_SPELL_FIELD)
                        .group("effects")
                        .tag("spell_field")
                        .onDuplicate(() -> {
                            entry.spellFields.add(bIdx + 1, binding.copy());
                            this.editorContext.commit("Duplicate Spell Field Binding");
                        })
                        .onDelete(() -> {
                            entry.spellFields.remove(bIdx);
                            this.editorContext.commit("Remove Spell Field Binding");
                            this.editorContext.navigateToPath(path);
                        })
                        .payload(new NodePayload.SpellFieldBindingNode(compIdx, bIdx))
                        .build());
            }
            return nb.build();
        }

        EffectComponentKind kind = DesignerRegistry.getEffectComponentKind(cid);
        if (entry.rawValue instanceof JsonArray arr) {
            nb.subtitle(arr.size() + (arr.size() == 1 ? " entry" : " entries"));
            for (int ei = 0; ei < arr.size(); ei++) {
                if (arr.get(ei).isJsonObject()) {
                    nb.child(buildEntryOutlineNode(compIdx, ei, List.of(), arr.get(ei).getAsJsonObject(), kind, cid));
                }
            }
        } else {
            nb.subtitle(cid.toString());
        }
        return nb.build();
    }

    private OutlineNode buildEntryOutlineNode(int compIdx, int entryIdx, List<Integer> subPath,
                                              JsonObject nodeObj, EffectComponentKind kind, Identifier compId) {
        StringBuilder pathSb = new StringBuilder("effects/").append(compIdx).append("/").append(entryIdx);
        for (int s : subPath) pathSb.append("/").append(s);
        String nodePath = pathSb.toString();

        JsonObject effObj = (subPath.isEmpty() && nodeObj.has("effect") && nodeObj.get("effect").isJsonObject())
                ? nodeObj.getAsJsonObject("effect")
                : nodeObj;

        String label;
        String idTag;
        String subtitle;
        EditorIcon icon = ICON_EFFECTS;

        if (kind == EffectComponentKind.ATTRIBUTES) {
            String attr = getStr(nodeObj, "attribute", "attribute");
            label = "#" + (entryIdx + 1) + " " + shortId(attr);
            idTag = attr;
            subtitle = getStr(nodeObj, "operation", "add_value");
            icon = EditorIcon.ofItem(Items.SUGAR);
        } else if (kind == EffectComponentKind.CUSTOM_CONDITIONAL_LIST) {
            Optional<NodeEditorSpec> cs = DesignerRegistry.getEffectComponent(compId);
            label = "Entry #" + (entryIdx + 1);
            idTag = compId.toString();
            subtitle = cs.map(s -> s.summaryFormatter().apply(effObj)).orElse(compId.toString());
            icon = cs.map(NodeEditorSpec::icon).orElse(ICON_EFFECTS);
        } else {
            String effType = normalizeId(getStr(effObj, "type", ""));
            Optional<NodeEditorSpec> effSpec = lookupEffectSpec(kind, effType);
            String typeLabel = effSpec.map(s -> s.displayName().getString())
                    .orElseGet(() -> effType.isEmpty() ? "Entry" : DesignStorage.toPascalCase(shortId(effType)));
            int displayIdx = subPath.isEmpty() ? entryIdx + 1 : subPath.get(subPath.size() - 1) + 1;
            label = "#" + displayIdx + " " + typeLabel;
            idTag = effType;
            subtitle = effSpec.map(s -> s.summaryFormatter().apply(effObj)).orElse(effType);
            icon = effSpec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);
        }

        OutlineNode.Builder nb = OutlineNode.builder(nodePath, idTag, label)
                .subtitle(subtitle)
                .icon(icon)
                .group("effects")
                .tag(shortId(idTag))
                .onDelete(() -> deleteEntryAt(compIdx, entryIdx, subPath))
                .onDuplicate(() -> duplicateEntryAt(compIdx, entryIdx, subPath))
                .payload(new NodePayload.EffectEntryNode(compIdx, entryIdx, subPath));

        // Arbitrary recursion for minecraft:all_of sub-effects!
        if (effObj.has("effects") && effObj.get("effects").isJsonArray()) {
            JsonArray subArr = effObj.getAsJsonArray("effects");
            nb.subtitle(subArr.size() + (subArr.size() == 1 ? " sub-effect" : " sub-effects"));
            for (int si = 0; si < subArr.size(); si++) {
                if (subArr.get(si).isJsonObject()) {
                    List<Integer> nextSub = new ArrayList<>(subPath);
                    nextSub.add(si);
                    nb.child(buildEntryOutlineNode(compIdx, entryIdx, nextSub, subArr.get(si).getAsJsonObject(), kind, compId));
                }
            }
        }
        return nb.build();
    }

    // -------------------------------------------------------------------------
    // Right Detail Pane Inspector Population
    // -------------------------------------------------------------------------

    @Override
    protected void populateInspectorForNode(OutlineNode node, InspectorFormView view, EditorContext ctx) {
        Object payload = node.payload();
        if (payload instanceof NodePayload.MetadataRoot) {
            populateMetadataRoot(view);
        } else if (payload instanceof NodePayload.IdentitySection) {
            populateIdentityInspector(view);
        } else if (payload instanceof NodePayload.CompatibilitySection) {
            populateCompatibilityInspector(view);
        } else if (payload instanceof NodePayload.CostsSection) {
            populateCostsInspector(view);
        } else if (payload instanceof NodePayload.EffectsRoot) {
            populateEffectsRoot(view);
        } else if (payload instanceof NodePayload.ComponentNode cn) {
            populateComponentInspector(cn.compIndex(), view, ctx);
        } else if (payload instanceof NodePayload.EffectEntryNode en) {
            populateEffectEntryInspector(en, view, ctx);
        } else if (payload instanceof NodePayload.SpellFieldBindingNode sbn) {
            populateSpellFieldBindingInspector(sbn, view);
        } else if (payload instanceof NodePayload.SourceRoot) {
            populateSourceRoot(view);
        }
    }

    private void populateMetadataRoot(InspectorFormView view) {
        view.setDocumentation(
                Component.literal("Definition"),
                "",
                ICON_BOOK,
                Component.literal("Core identity, supported item tags, equipment slots, exclusivity rules, rarity weight, and enchanting table cost curves."),
                getHeaderValidationSeverity(),
                this.validationIssues.isEmpty() ? null : Component.literal(this.validationIssues.get(0).message())
        );

        List<ChildNodeSpec> sections = List.of(
                ChildNodeSpec.builder("identity", "Identity")
                        .summary("ID: " + this.draft.targetIdRaw + "  •  Title: " + resolveDisplayTitle())
                        .icon(ICON_TAG)
                        .severity(severityForKeys("target_id"))
                        .onSelect(() -> this.editorContext.navigateToPath("metadata/identity"))
                        .build(),
                ChildNodeSpec.builder("compat", "Compatibility")
                        .summary("Items: " + this.draft.supportedItems + "  •  Slots: " + this.draft.slots.size())
                        .icon(ICON_ARMOR)
                        .severity(severityForKeys("supported_items", "primary_items"))
                        .onSelect(() -> this.editorContext.navigateToPath("metadata/compatibility"))
                        .build(),
                ChildNodeSpec.builder("costs", "Costs")
                        .summary("Max Lv " + this.draft.maxLevel + "  •  Weight " + this.draft.weight + "  •  Anvil " + this.draft.anvilCost)
                        .icon(ICON_XP)
                        .severity(severityForKeys("max_cost"))
                        .onSelect(() -> this.editorContext.navigateToPath("metadata/costs"))
                        .build()
        );
        view.childCardList("Definition Sections", sections, "", null);
        view.actionButton("Tooltip Description", "Open Description Builder ↗",
                "Author dynamic {pointer} tooltips and preview them live on an enchanted book.",
                this::openDescriptionBuilder);
    }

    private void populateIdentityInspector(InspectorFormView view) {
        String err = getFieldValidationError("target_id");
        view.setDocumentation(
                Component.literal("Identity"),
                "",
                ICON_TAG,
                Component.literal("Defines this enchantment's registry ID and display title (either a language translation key path or a literal name)."),
                err != null ? ValidationSeverity.ERROR : null,
                err != null ? Component.literal(err) : null
        );

        view.section("Registry Identity");
        view.textField(
                "target_id",
                "Enchantment ID",
                "Namespaced identifier (e.g. my_mod:soul_surge) determining the exported JSON path.",
                this.draft.targetIdRaw,
                "namespace:path",
                128,
                List::of,
                val -> {
                    this.draft.targetIdRaw = val.trim();
                    Identifier parsed = Identifier.tryParse(this.draft.targetIdRaw);
                    if (parsed != null) this.draft.targetId = parsed;
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("target_id", "Edit Enchantment ID", false);
                }
        );

        view.section("Display Name & Tooltip");
        view.boolToggle(
                "desc_mode",
                "Title Mode",
                "Translation Key uses lang files (recommended, e.g. enchantment.modid.name). Literal Text embeds a raw string.",
                !this.draft.descriptionLiteral,
                "Translation Key",
                "Literal Text",
                isTranslate -> {
                    this.draft.descriptionLiteral = !isTranslate;
                    this.editorContext.commit("Toggle Title Mode");
                }
        );
        view.textField(
                "description_text",
                this.draft.descriptionLiteral ? "Literal Title" : "Translation Key",
                this.draft.descriptionLiteral
                        ? "Exact literal display title shown on items."
                        : "Language JSON translation key path (e.g. enchantment.minecraft.sharpness).",
                this.draft.descriptionText,
                this.draft.descriptionLiteral ? "e.g. Soul Surge" : "enchantment.modid.id",
                160,
                List::of,
                val -> {
                    this.draft.descriptionText = val;
                    this.editorContext.commitLive("desc_text", "Edit Display Title", false);
                }
        );
        view.actionButton(
                "Tooltip Description",
                "Edit in Description Builder ↗",
                "Launch the Enchantment Core Description Builder to author dynamic tooltip descriptions.",
                this::openDescriptionBuilder
        );
    }

    private void populateCompatibilityInspector(InspectorFormView view) {
        String supErr = getFieldValidationError("supported_items");
        String priErr = getFieldValidationError("primary_items");
        ValidationSeverity alertSev = supErr != null ? ValidationSeverity.ERROR : (priErr != null ? ValidationSeverity.WARNING : null);
        Component alertMsg = supErr != null ? Component.literal(supErr) : (priErr != null ? Component.literal(priErr) : null);

        view.setDocumentation(
                Component.literal("Compatibility"),
                "",
                ICON_ARMOR,
                Component.literal("Controls which items can receive this enchantment on an anvil or enchanting table, mutual exclusions, and active equipment slots."),
                alertSev,
                alertMsg
        );

        view.section("Item Compatibility");
        view.textField(
                "supported_items",
                "Supported Items *",
                "Item ID, #item_tag (e.g. #minecraft:enchantable/weapon), or comma-separated list accepted on an anvil.",
                this.draft.supportedItems,
                "#minecraft:enchantable/weapon",
                256,
                DesignerWidgets::buildItemAndTagSuggestions,
                val -> {
                    this.draft.supportedItems = val.trim();
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("supported_items", "Edit Supported Items", false);
                }
        );
        view.textField(
                "primary_items",
                "Primary Items",
                "Optional stricter subset eligible at the Enchanting Table. Leave blank to inherit Supported Items.",
                this.draft.primaryItems,
                "Inherits Supported Items",
                256,
                DesignerWidgets::buildItemAndTagSuggestions,
                val -> {
                    this.draft.primaryItems = val.trim();
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("primary_items", "Edit Primary Items", false);
                }
        );
        view.stringList(
                "exclusive_set",
                "Exclusive Set",
                "Enchantment IDs or #exclusive_set tags that cannot coexist with this enchantment.",
                this.draft.exclusiveSet,
                "#minecraft:exclusive_set/damage",
                () -> DesignerWidgets.buildExclusiveSetSuggestions(this.editorContext.registryAccess()),
                updated -> {
                    this.draft.exclusiveSet.clear();
                    this.draft.exclusiveSet.addAll(updated);
                    this.editorContext.commit("Edit Exclusive Set");
                }
        );

        view.section("Active Equipment Slots");
        String slotsLabel = this.draft.slots.stream()
                .map(EquipmentSlotGroup::getSerializedName)
                .collect(Collectors.joining(", "));
        view.actionButton(
                "Equipment Slots",
                (slotsLabel.isEmpty() ? "None" : slotsLabel) + "  ▼",
                "Slots where this enchantment's passive and triggered effects are evaluated.",
                () -> {
                    int ax = this.inspectorView.getLastAnchorX();
                    int ay = this.inspectorView.getLastAnchorY();
                    setActiveOverlay(new SlotsCheckboxPopover(
                            ax > 40 ? ax : this.rightPaneX + 120,
                            ay > 40 ? ay : this.bodyTop + 140,
                            20,
                            210,
                            this.width,
                            this.height,
                            this.draft.slots,
                            () -> this.editorContext.commit("Toggle Equipment Slot"),
                            () -> setActiveOverlay(null)
                    ));
                }
        );
    }

    private void populateCostsInspector(InspectorFormView view) {
        String costErr = getFieldValidationError("max_cost");
        view.setDocumentation(
                Component.literal("Costs"),
                "",
                ICON_XP,
                Component.literal("Controls enchantment tier cap, rarity weight in enchanting tables, anvil combining cost, and XP cost scaling."),
                costErr != null ? ValidationSeverity.WARNING : null,
                costErr != null ? Component.literal(costErr) : null
        );

        view.section("Rarity & Anvil");
        view.boundedInt("max_level", "Max Level",
                "Highest obtainable enchantment level (1..255).",
                this.draft.maxLevel, 1, 10, 1, 255, v -> {
                    this.draft.maxLevel = v;
                    if (this.costPreviewLevel.get() > v) this.costPreviewLevel.set(v);
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("max_level", "Edit Max Level", false);
                });
        view.boundedInt("weight", "Rarity Weight",
                "Higher weight = more common in enchanting tables & loot (1..1024).",
                this.draft.weight, 1, 30, 1, 1024, v -> {
                    this.draft.weight = v;
                    this.editorContext.commitLive("weight", "Edit Weight", false);
                });
        view.boundedInt("anvil_cost", "Anvil Cost",
                "Base XP level cost multiplier when combining on an anvil (0..64).",
                this.draft.anvilCost, 0, 16, 0, 64, v -> {
                    this.draft.anvilCost = v;
                    this.editorContext.commitLive("anvil_cost", "Edit Anvil Cost", false);
                });

        view.section("Enchanting Table Cost Curves");
        view.boundedInt("min_cost_base", "Min Cost Base",
                "Minimum enchanting power at Level 1.",
                this.draft.minCostBase, 0, 60, 0, 500, v -> {
                    this.draft.minCostBase = v;
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("min_cost_base", "Edit Min Cost Base", false);
                });
        view.boundedInt("min_cost_per", "Min Cost Per Level",
                "Additional minimum enchanting power per level above Level 1.",
                this.draft.minCostPerLevel, 0, 40, 0, 500, v -> {
                    this.draft.minCostPerLevel = v;
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("min_cost_per", "Edit Min Cost Per Level", false);
                });
        view.boundedInt("max_cost_base", "Max Cost Base",
                "Maximum enchanting power at Level 1.",
                this.draft.maxCostBase, 0, 100, 0, 500, v -> {
                    this.draft.maxCostBase = v;
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("max_cost_base", "Edit Max Cost Base", false);
                });
        view.boundedInt("max_cost_per", "Max Cost Per Level",
                "Additional maximum enchanting power per level above Level 1.",
                this.draft.maxCostPerLevel, 0, 40, 0, 500, v -> {
                    this.draft.maxCostPerLevel = v;
                    recomputeValidationAndDirty();
                    this.editorContext.commitLive("max_cost_per", "Edit Max Cost Per Level", false);
                });

        view.previewSlider(
                "live_cost_preview",
                "Live Cost Preview",
                "Preview min–max enchanting table cost range at each level.",
                1,
                Math.max(2, this.draft.maxLevel),
                this.costPreviewLevel::get,
                this.costPreviewLevel::set,
                lv -> this.draft.calculateMinCost(lv) + "–" + this.draft.calculateMaxCost(lv) + "@Lv" + lv
        );
    }

    private void populateEffectsRoot(InspectorFormView view) {
        view.setDocumentation(
                Component.literal("Effects"),
                "",
                ICON_EFFECTS,
                Component.literal("Attach vanilla, Enchantment Core, or modded effect components and spatial 3D Spell Field triggers. Click any component card or outline node to inspect its parameters."),
                null,
                null
        );

        List<ChildNodeSpec> cards = new ArrayList<>();
        for (int i = 0; i < this.draft.effects.size(); i++) {
            final int idx = i;
            EffectComponentEntry entry = this.draft.effects.get(i);
            Identifier cid = entry.componentId;
            Optional<NodeEditorSpec> spec = DesignerRegistry.getEffectComponent(cid);
            String title = spec.map(s -> s.displayName().getString()).orElseGet(() -> DesignStorage.toPascalCase(cid.getPath()));
            EditorIcon icon = spec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);
            String summary = entry.isSpellFieldComponent()
                    ? entry.spellFields.size() + " trigger bindings"
                    : cid + "  •  " + entry.getEntryCount() + (entry.getEntryCount() == 1 ? " entry" : " entries");

            cards.add(ChildNodeSpec.builder("comp_" + idx, title)
                    .summary(summary)
                    .icon(icon)
                    .severity(severityForKeys("effect:" + cid))
                    .onSelect(() -> this.editorContext.navigateToPath("effects/" + idx))
                    .onMoveUp(idx > 0 ? () -> {
                        EffectComponentEntry m = this.draft.effects.remove(idx);
                        this.draft.effects.add(idx - 1, m);
                        this.editorContext.commit("Reorder Effect Component");
                    } : null)
                    .onMoveDown(idx < this.draft.effects.size() - 1 ? () -> {
                        EffectComponentEntry m = this.draft.effects.remove(idx);
                        this.draft.effects.add(idx + 1, m);
                        this.editorContext.commit("Reorder Effect Component");
                    } : null)
                    .onDuplicate(() -> {
                        this.draft.effects.add(idx + 1, entry.copy());
                        this.editorContext.commit("Duplicate Effect Component");
                    })
                    .onDelete(() -> {
                        this.draft.effects.remove(idx);
                        this.editorContext.commit("Remove " + title);
                    })
                    .build());
        }

        view.childCardList("Active Effect Components", cards, "+ Add Component ▼", this::openAddComponentPicker);
    }

    private void populateComponentInspector(int compIdx, InspectorFormView view, EditorContext ctx) {
        EffectComponentEntry entry = getComp(compIdx);
        if (entry == null) return;
        Identifier cid = entry.componentId;
        EffectComponentKind kind = DesignerRegistry.getEffectComponentKind(cid);
        Optional<NodeEditorSpec> spec = DesignerRegistry.getEffectComponent(cid);

        String title = spec.map(s -> s.displayName().getString()).orElseGet(() -> DesignStorage.toPascalCase(cid.getPath()));
        Component desc = spec.map(NodeEditorSpec::description).filter(c -> !c.getString().isEmpty())
                .orElse(Component.literal("Enchantment effect component \"" + cid + "\"."));
        EditorIcon icon = spec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);
        String compErr = getFieldValidationError("effect:" + cid);

        if (!entry.isSpellFieldComponent()) {
            view.setHeaderActions(List.of(new InspectorFormView.HeaderAction(
                    "JSON", "Edit this component's raw JSON with Codec validation", false,
                    () -> openComponentJsonModal(entry, title)
            )));
        }

        view.setDocumentation(
                Component.literal(title),
                cid.toString(),
                icon,
                desc,
                compErr != null ? ValidationSeverity.ERROR : null,
                compErr != null ? Component.literal(compErr) : null
        );

        // Spell Field Virtual Component
        if (kind == EffectComponentKind.SPELL_FIELD_VIRTUAL) {
            List<ChildNodeSpec> cards = new ArrayList<>();
            for (int bi = 0; bi < entry.spellFields.size(); bi++) {
                final int bIdx = bi;
                SpellFieldBinding b = entry.spellFields.get(bi);
                cards.add(ChildNodeSpec.builder("sf_" + bIdx, "#" + (bIdx + 1) + " — " + shortId(b.triggerId))
                        .summary("Trigger: " + b.triggerId + (b.libraryFieldId.isEmpty() ? "" : "  •  " + b.libraryFieldId))
                        .icon(ICON_SPELL_FIELD)
                        .onSelect(() -> this.editorContext.navigateToPath("effects/" + compIdx + "/" + bIdx))
                        .onDuplicate(() -> {
                            entry.spellFields.add(bIdx + 1, b.copy());
                            this.editorContext.commit("Duplicate Spell Field Binding");
                        })
                        .onDelete(() -> {
                            entry.spellFields.remove(bIdx);
                            this.editorContext.commit("Remove Spell Field Binding");
                        })
                        .build());
            }
            view.childCardList("Spell Field Trigger Bindings", cards, "+ Add Binding", () -> {
                entry.spellFields.add(new SpellFieldBinding("minecraft:post_attack", SpellFieldDesignerScreen.createDefaultEffect()));
                this.editorContext.commit("Add Spell Field Binding");
                this.editorContext.navigateToPath("effects/" + compIdx + "/" + (entry.spellFields.size() - 1));
            });
            return;
        }

        // Unit marker components
        if (kind == EffectComponentKind.UNIT_MARKER) {
            view.infoBox("Marker component — its presence alone activates this behavior. No additional parameters are needed.",
                    ValidationSeverity.INFO);
            return;
        }

        // Single Value Effect component (e.g. crossbow_charge_time)
        if (kind == EffectComponentKind.SINGLE_VALUE && entry.rawValue instanceof JsonObject obj) {
            populateValueEffectFields(obj, view, ctx, () -> {
                entry.rawValue = obj;
                this.editorContext.commit("Change Value Effect Type");
            });
            return;
        }

        // Direct Custom Object component (e.g. bow_charge_time, fluid_fog_density)
        if (kind == EffectComponentKind.CUSTOM_OBJECT && entry.rawValue instanceof JsonObject obj) {
            if (spec.isPresent()) {
                spec.get().editor().accept(ctx, view);
            } else {
                BuiltinDesignerSpecs.populateAutoFallbackInspector(ctx, view, obj);
            }
            return;
        }

        // List-backed components (attributes, conditional value/entity/location/post_attack/custom lists)
        if (entry.rawValue instanceof JsonArray arr) {
            List<ChildNodeSpec> cards = new ArrayList<>();
            for (int ei = 0; ei < arr.size(); ei++) {
                final int eIdx = ei;
                if (!arr.get(ei).isJsonObject()) continue;
                JsonObject itemObj = arr.get(ei).getAsJsonObject();
                cards.add(buildEntryCard(compIdx, eIdx, List.of(), itemObj, kind, cid, arr));
            }
            view.childCardList("Component Entries", cards, "+ Add Entry", () -> {
                arr.add(createDefaultEntryForComponent(cid, kind));
                this.editorContext.commit("Add Entry to " + title);
                this.editorContext.navigateToPath("effects/" + compIdx + "/" + (arr.size() - 1));
            });
            return;
        }

        // Fallback for unrecognized non-array modded components
        if (entry.rawValue instanceof JsonObject obj) {
            BuiltinDesignerSpecs.populateAutoFallbackInspector(ctx, view, obj);
        } else {
            view.actionButton("Raw Value", "Edit Raw JSON...",
                    "Edit this component's raw JSON value.", () -> openComponentJsonModal(entry, title));
        }
    }

    private void populateEffectEntryInspector(NodePayload.EffectEntryNode en, InspectorFormView view, EditorContext ctx) {
        EffectComponentEntry comp = getComp(en.compIndex());
        if (comp == null || !(comp.rawValue instanceof JsonArray topArr)) return;
        if (en.entryIndex() < 0 || en.entryIndex() >= topArr.size()) return;
        if (!topArr.get(en.entryIndex()).isJsonObject()) return;

        EffectComponentKind kind = DesignerRegistry.getEffectComponentKind(comp.componentId);
        JsonObject topEntry = topArr.get(en.entryIndex()).getAsJsonObject();
        JsonObject targetObj = resolveEffectTargetObject(en);
        if (targetObj == null) return;

        // [JSON] header button for this exact entry / sub-effect
        view.setHeaderActions(List.of(new InspectorFormView.HeaderAction(
                "JSON", "Edit this node's JSON directly", false,
                () -> openNodeJsonModal(en, targetObj)
        )));

        // Attributes entry
        if (kind == EffectComponentKind.ATTRIBUTES) {
            view.setDocumentation(Component.literal("Attribute Modifier #" + (en.entryIndex() + 1)),
                    "minecraft:attributes", EditorIcon.ofItem(Items.SUGAR),
                    Component.literal("Applies a passive entity attribute modifier while worn or held in matching equipment slots."),
                    null, null);
            view.section("Attribute Modifier");
            view.textField(targetObj, "id", "Modifier ID",
                    "Unique resource ID identifying this attribute modifier.",
                    "namespace:enchantment.id", 128, "minecraft:enchantment.custom");
            view.registryPicker(targetObj, "attribute", "Attribute",
                    "Target entity attribute to modify.",
                    Registries.ATTRIBUTE, false, "minecraft:movement_speed");
            view.enumDropdown(targetObj, "operation", "Operation",
                    "How the amount combines with the entity's base attribute.",
                    ATTRIBUTE_OPS, "add_value");
            view.levelBasedValue(targetObj, "amount", "Amount",
                    "Level-scaled modifier magnitude.", 0.05);
            return;
        }

        // Custom conditional EC component (e.g. projectile_homing, auto_smelt, fluid_walker...)
        if (kind == EffectComponentKind.CUSTOM_CONDITIONAL_LIST) {
            Optional<NodeEditorSpec> compSpec = DesignerRegistry.getEffectComponent(comp.componentId);
            String title = compSpec.map(s -> s.displayName().getString()).orElse(comp.componentId.getPath());
            view.setDocumentation(Component.literal(title + " — Entry #" + (en.entryIndex() + 1)),
                    comp.componentId.toString(),
                    compSpec.map(NodeEditorSpec::icon).orElse(ICON_EFFECTS),
                    compSpec.map(NodeEditorSpec::description).orElse(Component.empty()),
                    null, null);
            JsonObject innerEffect = topEntry.has("effect") && topEntry.get("effect").isJsonObject()
                    ? topEntry.getAsJsonObject("effect")
                    : topEntry;
            if (compSpec.isPresent()) {
                compSpec.get().editor().accept(ctx, view);
            } else {
                BuiltinDesignerSpecs.populateAutoFallbackInspector(ctx, view, innerEffect);
            }
            view.requirements(topEntry, "requirements", "Requirements (Conditions)",
                    "Optional LootItemConditions gating when this entry activates.");
            return;
        }

        // Standard Conditional Effect (Value, Entity, Location, Post-Attack) or nested all_of sub-effect
        boolean isTopLevelEntry = en.subPath().isEmpty();
        JsonObject effectObj = (isTopLevelEntry && topEntry.has("effect") && topEntry.get("effect").isJsonObject())
                ? topEntry.getAsJsonObject("effect")
                : targetObj;
        String effType = normalizeId(getStr(effectObj, "type", ""));
        Optional<NodeEditorSpec> effSpec = lookupEffectSpec(kind, effType);

        view.setDocumentation(
                effSpec.map(NodeEditorSpec::displayName).orElse(Component.literal(effType.isEmpty() ? "Effect Entry" : DesignStorage.toPascalCase(shortId(effType)))),
                effType,
                effSpec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED),
                effSpec.map(NodeEditorSpec::description).orElse(Component.literal("Configure this effect's type, parameters, and optional requirements.")),
                null,
                null
        );

        // Post-Attack enchanted / affected targets (top-level only)
        if (isTopLevelEntry && kind == EffectComponentKind.POST_ATTACK_LIST) {
            view.section("Post-Attack Context");
            view.enumDropdown(topEntry, "enchanted", "Enchanted Holder",
                    "Which combatant wears or wields this enchantment.",
                    POST_ATTACK_TARGETS, "attacker");
            view.enumDropdown(topEntry, "affected", "Affected Target",
                    "Which combatant receives the effect.",
                    POST_ATTACK_TARGETS, "victim");
        }

        // Effect Type selector
        List<String> availableTypes = collectAvailableEffectTypes(kind);
        view.section("Effect Type");
        view.enumDropdown(
                "eff_type_" + en.compIndex() + "_" + en.entryIndex(),
                "Type",
                "Choose the effect implementation (vanilla, Enchantment Core, or registered modded types).",
                effType,
                availableTypes,
                selectedType -> {
                    JsonObject replacement = createDefaultEffectObject(kind, selectedType);
                    replaceEffectObject(en, replacement);
                    this.editorContext.commit("Change Effect Type to " + shortId(selectedType));
                }
        );

        // Effect fields (curated via DesignerRegistry, or auto-inferred fallback)
        if ("minecraft:all_of".equals(effType)) {
            JsonArray subArr = effectObj.has("effects") && effectObj.get("effects").isJsonArray()
                    ? effectObj.getAsJsonArray("effects")
                    : new JsonArray();
            effectObj.add("effects", subArr);

            List<ChildNodeSpec> subCards = new ArrayList<>();
            for (int si = 0; si < subArr.size(); si++) {
                if (!subArr.get(si).isJsonObject()) continue;
                List<Integer> childSubPath = new ArrayList<>(en.subPath());
                childSubPath.add(si);
                subCards.add(buildEntryCard(en.compIndex(), en.entryIndex(), childSubPath,
                        subArr.get(si).getAsJsonObject(), kind, comp.componentId, subArr));
            }
            view.childCardList("Sub-Effects (All Of)", subCards, "+ Add Sub-Effect", () -> {
                String defType = kind == EffectComponentKind.CONDITIONAL_VALUE_LIST ? "minecraft:add" : "minecraft:ignite";
                subArr.add(createDefaultEffectObject(kind, defType));
                this.editorContext.commit("Add Sub-Effect");
            });
        } else if (effSpec.isPresent()) {
            effSpec.get().editor().accept(ctx, view);
        } else {
            BuiltinDesignerSpecs.populateAutoFallbackInspector(ctx, view, effectObj);
        }

        // Option 4A Requirements (top-level conditional entries only)
        if (isTopLevelEntry) {
            view.requirements(topEntry, "requirements", "Requirements (Conditions)",
                    "Optional LootItemConditions restricting when this effect entry executes.");
        }
    }

    private void populateValueEffectFields(JsonObject effectObj, InspectorFormView view, EditorContext ctx, Runnable onTypeChanged) {
        String effType = normalizeId(getStr(effectObj, "type", "minecraft:add"));
        Optional<NodeEditorSpec> effSpec = DesignerRegistry.getValueEffect(Identifier.tryParse(effType));
        List<String> types = collectAvailableEffectTypes(EffectComponentKind.CONDITIONAL_VALUE_LIST);
        view.enumDropdown("single_val_type", "Value Effect Type",
                "Select how this single value effect modifies the base value.",
                effType, types, picked -> {
                    JsonObject fresh = createDefaultEffectObject(EffectComponentKind.CONDITIONAL_VALUE_LIST, picked);
                    effectObj.keySet().stream().toList().forEach(effectObj::remove);
                    fresh.entrySet().forEach(e -> effectObj.add(e.getKey(), e.getValue()));
                    onTypeChanged.run();
                });
        if (effSpec.isPresent()) {
            effSpec.get().editor().accept(ctx, view);
        } else {
            BuiltinDesignerSpecs.populateAutoFallbackInspector(ctx, view, effectObj);
        }
    }

    private void populateSpellFieldBindingInspector(NodePayload.SpellFieldBindingNode sbn, InspectorFormView view) {
        EffectComponentEntry comp = getComp(sbn.compIndex());
        if (comp == null || sbn.bindingIndex() < 0 || sbn.bindingIndex() >= comp.spellFields.size()) return;
        SpellFieldBinding binding = comp.spellFields.get(sbn.bindingIndex());

        view.setDocumentation(
                Component.literal("Spell Field Binding #" + (sbn.bindingIndex() + 1)),
                binding.triggerId,
                ICON_SPELL_FIELD,
                Component.literal("Binds a 3D spatial Spell Field (volume, topology, entity/block/visual effects) to an enchantment trigger event."),
                null,
                null
        );

        view.section("Trigger Configuration");
        view.enumDropdown(
                "sf_trigger_" + sbn.bindingIndex(),
                "Trigger Event",
                "Enchantment trigger component that evaluates this Spell Field.",
                binding.triggerId,
                EnchantmentDraftState.getSpellFieldTriggers(),
                picked -> {
                    binding.triggerId = picked;
                    this.editorContext.commit("Change Spell Field Trigger");
                }
        );

        Identifier triggerCompId = Identifier.tryParse(binding.triggerId);
        if ("minecraft:post_attack".equals(binding.triggerId)
                || (triggerCompId != null && DesignerRegistry.getEffectComponentKind(triggerCompId) == EffectComponentKind.POST_ATTACK_LIST)) {
            view.enumDropdown("sf_ench_" + sbn.bindingIndex(), "Enchanted Holder",
                    "Entity wearing/holding the enchantment.",
                    binding.enchantedTarget, POST_ATTACK_TARGETS, v -> {
                        binding.enchantedTarget = v;
                        this.editorContext.commit("Change Spell Field Enchanted Target");
                    });
            view.enumDropdown("sf_aff_" + sbn.bindingIndex(), "Affected Target",
                    "Entity acting as the Spell Field origin.",
                    binding.affectedTarget, POST_ATTACK_TARGETS, v -> {
                        binding.affectedTarget = v;
                        this.editorContext.commit("Change Spell Field Affected Target");
                    });
        }

        view.section("3D Spatial Editor & Library");
        view.actionButton(
                "3D Viewport Editor",
                "Open in 3D Spell Field Designer ↗",
                "Launch the interactive 3D Spell Field Designer to shape volumes, topologies, and effects.",
                () -> openSpellFieldDesigner(binding)
        );
        view.actionButton(
                "Saved Library",
                "Load Saved Spell Field ▼",
                "Import a previously saved Spell Field draft into this trigger binding.",
                () -> {
                    List<DesignerSuggestion> saved = DesignerWidgets.buildSpellFieldLibrarySuggestions();
                    if (saved.isEmpty()) {
                        showStatus("No saved Spell Field drafts found yet.", ValidationSeverity.WARNING);
                        return;
                    }
                    this.editorContext.openDropdown(240, true, "", saved, picked -> {
                        Identifier sfId = Identifier.tryParse(picked.value());
                        if (sfId == null) return;
                        Optional<JsonObject> loaded = DesignStorage.loadJson(DesignStorage.spellFieldPath(sfId));
                        RegistryAccess ra = this.editorContext.registryAccess();
                        if (loaded.isPresent() && ra != null) {
                            DesignStorage.decodeSpellFieldEffect(loaded.get(), ra).result().ifPresent(eff -> {
                                binding.effect = eff;
                                binding.libraryFieldId = sfId.toString();
                                this.editorContext.commit("Load Spell Field " + sfId);
                            });
                        }
                    });
                }
        );
    }

    private void populateSourceRoot(InspectorFormView view) {
        view.setDocumentation(
                Component.literal("Export"),
                "",
                ICON_SOURCE,
                Component.literal("Inspect or directly edit the live Minecraft 26.1 datapack JSON, or generate a ready-to-paste Java Datagen builder class."),
                null,
                null
        );
        List<ChildNodeSpec> cards = List.of(
                ChildNodeSpec.builder("json", "Raw JSON")
                        .summary("Live editable enchantment datapack JSON")
                        .icon(ICON_PAPER)
                        .onSelect(() -> this.editorContext.navigateToPath("source/json"))
                        .build(),
                ChildNodeSpec.builder("java", "Java Datagen")
                        .summary("Auto-generated Enchantment Core Java builder source")
                        .icon(ICON_JAVA)
                        .onSelect(() -> this.editorContext.navigateToPath("source/java"))
                        .build()
        );
        view.childCardList("Source Views", cards, "", null);
        view.section("Quick Export");
        view.actionButton("Datapack JSON", "Export Datapack JSON",
                "Write this enchantment JSON to the exports datapack directory.", this::exportDatapackJson);
        view.actionButton("Java Builder", "Export Java Datagen",
                "Write a Java Datagen class file to the exports directory.", this::exportJavaBuilder);
    }

    // -------------------------------------------------------------------------
    // Custom Detail Pane for Raw JSON / Java Datagen Nodes
    // -------------------------------------------------------------------------

    @Override
    protected boolean usesCustomDetailPane() {
        if (!this.drillDownStack.isEmpty() || this.outlineTree == null) return false;
        OutlineNode sel = this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath());
        return sel != null && (sel.payload() instanceof NodePayload.RawJsonNode || sel.payload() instanceof NodePayload.JavaDatagenNode);
    }

    @Override
    protected boolean hasFocusedDetailTextInput() {
        if (usesCustomDetailPane()) {
            return this.codeArea != null && this.codeArea.isFocused();
        }
        return super.hasFocusedDetailTextInput();
    }

    private void invalidateCodeArea() {
        this.codeAreaMode = "";
    }

    private List<CodeBtnRect> getVisualCodeToolbarButtons() {
        List<CodeBtnRect> out = new ArrayList<>(this.codeToolbarBtns);
        out.sort(Comparator.comparingInt(CodeBtnRect::x));
        return out;
    }

    private CodeBtnRect getFocusedCodeToolbarButton() {
        if (this.focusRegion != FocusRegion.DETAIL || this.codePaneFocus != CodePaneFocus.TOOLBAR_BTN) {
            return null;
        }
        List<CodeBtnRect> btns = getVisualCodeToolbarButtons();
        if (btns.isEmpty()) return null;
        return btns.get(Mth.clamp(this.codePaneBtnIndex, 0, btns.size() - 1));
    }

    private void ensureCodeAreaSynced(int x, int y, int w, int h) {
        OutlineNode sel = this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath());
        boolean isJson = sel != null && sel.payload() instanceof NodePayload.RawJsonNode;
        String desiredMode = isJson ? "json" : "java";

        int areaX = x + 8;
        int areaY = y + 46;
        int areaW = Math.max(80, w - 16);
        int areaH = Math.max(60, h - 54);

        if (this.codeArea == null || !desiredMode.equals(this.codeAreaMode)) {
            this.codeAreaMode = desiredMode;
            this.codeArea = new CodeTextArea(this.font, areaX, areaY, areaW, areaH,
                    Component.literal(isJson ? "Raw JSON" : "Java Datagen"), !isJson);
            RegistryAccess ra = this.editorContext.registryAccess();
            if (isJson) {
                String pretty = DesignStorage.GSON.toJson(this.draft.toJson(ra));
                this.pendingRawJson = pretty;
                this.codeArea.setText(pretty);
                this.codeArea.setOnChanged(text -> this.pendingRawJson = text);
            } else {
                String java = JavaDatagenEmitter.emitEnchantmentClass(
                        this.draft.targetId, this.draft.toJson(ra), this.draft.buildTriggerEffectMap(), ra);
                this.codeArea.setText(java);
            }
        }
    }

    @Override
    protected void renderCustomDetailPane(GuiGraphicsExtractor gui, int x, int y, int w, int h, int mouseX, int mouseY, float partialTick) {
        ensureCodeAreaSynced(x, y, w, h);

        boolean isJson = "json".equals(this.codeAreaMode);
        int innerLeft = x + 8;
        int innerRight = x + w - 8;
        int titleY = y + 8;

        // Row 1 (18px): Right-aligned vanilla action buttons + left-aligned bold pane title
        this.codeToolbarBtns.clear();
        int rightX = innerRight;
        if (isJson) {
            rightX -= 50;
            this.codeToolbarBtns.add(new CodeBtnRect(rightX, titleY, 50, 18, "Export", this::exportDatapackJson));
            rightX -= 3;
            rightX -= 42;
            this.codeToolbarBtns.add(new CodeBtnRect(rightX, titleY, 42, 18, "Copy", this::copyJsonToClipboard));
            rightX -= 3;
            rightX -= 46;
            this.codeToolbarBtns.add(new CodeBtnRect(rightX, titleY, 46, 18, "Apply", this::applyRawJsonFromEditor));
        } else {
            rightX -= 50;
            this.codeToolbarBtns.add(new CodeBtnRect(rightX, titleY, 50, 18, "Export", this::exportJavaBuilder));
            rightX -= 3;
            rightX -= 42;
            this.codeToolbarBtns.add(new CodeBtnRect(rightX, titleY, 42, 18, "Copy", this::copyJavaToClipboard));
        }

        int titleRight = Math.max(innerLeft + 24, rightX - 6);
        int titleTextY = titleY + 5;
        Component titleComp = Component.literal(isJson ? "Raw JSON" : "Java Datagen").withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE);
        DesignerTheme.drawMarqueeText(gui, this.font, titleComp, innerLeft, titleTextY, titleRight, titleTextY + 10, 0xFFFFFFFF, false, true);

        CodeBtnRect focusedBtn = getFocusedCodeToolbarButton();
        for (CodeBtnRect btn : this.codeToolbarBtns) {
            boolean hover = DesignerTheme.hitTest(mouseX, mouseY, btn.x(), btn.y(), btn.w(), btn.h());
            boolean focused = focusedBtn != null && btn.x() == focusedBtn.x() && btn.y() == focusedBtn.y() && btn.label().equals(focusedBtn.label());
            DesignerTheme.drawVanillaButton(gui, btn.x(), btn.y(), btn.w(), btn.h(), true, hover || focused);
            if (focused) {
                gui.outline(btn.x() - 1, btn.y() - 1, btn.w() + 2, btn.h() + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            gui.centeredText(this.font, btn.label(), btn.x() + btn.w() / 2, btn.y() + 5, 0xFFFFFFFF);
        }

        // Row 2 (12px, full width): Clickable parent breadcrumb ("Export")
        int subY = titleY + 18 + 2;
        String parentLabel = "Export";
        int crumbW = this.font.width(parentLabel);
        this.codeCrumbX = innerLeft - 1;
        this.codeCrumbY = subY - 1;
        this.codeCrumbW = crumbW + 2;
        this.codeCrumbH = 11;
        boolean crumbHover = DesignerTheme.hitTest(mouseX, mouseY, this.codeCrumbX, this.codeCrumbY, this.codeCrumbW, this.codeCrumbH);
        boolean crumbFocused = this.focusRegion == FocusRegion.DETAIL && this.codePaneFocus == CodePaneFocus.BREADCRUMB;
        if (crumbHover || crumbFocused) {
            gui.text(this.font, Component.literal(parentLabel).withStyle(ChatFormatting.UNDERLINE), innerLeft, subY, 0xFFFFFFFF, true);
        } else {
            gui.text(this.font, parentLabel, innerLeft, subY, 0xFFAAAAAA, true);
        }
        if (crumbFocused) {
            gui.outline(this.codeCrumbX - 1, this.codeCrumbY - 1, this.codeCrumbW + 2, this.codeCrumbH + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
        }

        // Exact Config Overhauled 1px translucent divider
        gui.fill(innerLeft, y + 42, innerRight, y + 43, DesignerTheme.CO_DIVIDER_COLOR);

        if (this.codeArea != null) {
            this.codeArea.extractRenderState(gui, mouseX, mouseY, partialTick);
        }
    }

    @Override
    protected void clearCustomDetailFocus() {
        this.codePaneFocus = CodePaneFocus.NONE;
        this.codePaneBtnIndex = 0;
        if (this.codeArea != null) {
            this.codeArea.setFocused(false);
        }
    }

    @Override
    protected boolean enterCustomDetailFocus(boolean fromStart) {
        if (this.codeArea != null) this.codeArea.setFocused(false);
        if (fromStart) {
            List<CodeBtnRect> btns = getVisualCodeToolbarButtons();
            if (!btns.isEmpty()) {
                this.codePaneFocus = CodePaneFocus.TOOLBAR_BTN;
                this.codePaneBtnIndex = 0;
                return true;
            }
            if (this.codeCrumbW > 0) {
                this.codePaneFocus = CodePaneFocus.BREADCRUMB;
                return true;
            }
            if (this.codeArea != null) {
                this.codePaneFocus = CodePaneFocus.CODE_AREA;
                this.codeArea.setFocused(true);
                return true;
            }
        } else {
            if (this.codeArea != null) {
                this.codePaneFocus = CodePaneFocus.CODE_AREA;
                this.codeArea.setFocused(true);
                return true;
            }
            if (this.codeCrumbW > 0) {
                this.codePaneFocus = CodePaneFocus.BREADCRUMB;
                return true;
            }
            List<CodeBtnRect> btns = getVisualCodeToolbarButtons();
            if (!btns.isEmpty()) {
                this.codePaneFocus = CodePaneFocus.TOOLBAR_BTN;
                this.codePaneBtnIndex = btns.size() - 1;
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean moveCustomDetailFocus(int delta) {
        List<CodeBtnRect> btns = getVisualCodeToolbarButtons();
        if (delta > 0) {
            switch (this.codePaneFocus) {
                case TOOLBAR_BTN -> {
                    if (this.codePaneBtnIndex + 1 < btns.size()) {
                        this.codePaneBtnIndex++;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    if (this.codeCrumbW > 0) {
                        this.codePaneFocus = CodePaneFocus.BREADCRUMB;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    if (this.codeArea != null) {
                        this.codePaneFocus = CodePaneFocus.CODE_AREA;
                        this.codeArea.setFocused(true);
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                case BREADCRUMB -> {
                    if (this.codeArea != null) {
                        this.codePaneFocus = CodePaneFocus.CODE_AREA;
                        this.codeArea.setFocused(true);
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                default -> {}
            }
            clearCustomDetailFocus();
            return false;
        } else {
            switch (this.codePaneFocus) {
                case CODE_AREA -> {
                    if (this.codeArea != null) this.codeArea.setFocused(false);
                    if (this.codeCrumbW > 0) {
                        this.codePaneFocus = CodePaneFocus.BREADCRUMB;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    if (!btns.isEmpty()) {
                        this.codePaneFocus = CodePaneFocus.TOOLBAR_BTN;
                        this.codePaneBtnIndex = btns.size() - 1;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                case BREADCRUMB -> {
                    if (!btns.isEmpty()) {
                        this.codePaneFocus = CodePaneFocus.TOOLBAR_BTN;
                        this.codePaneBtnIndex = btns.size() - 1;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                case TOOLBAR_BTN -> {
                    if (this.codePaneBtnIndex - 1 >= 0) {
                        this.codePaneBtnIndex--;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                default -> {}
            }
            clearCustomDetailFocus();
            return false;
        }
    }

    @Override
    protected void narrateCustomDetailPane(NarrationElementOutput output) {
        switch (this.codePaneFocus) {
            case TOOLBAR_BTN -> {
                List<CodeBtnRect> btns = getVisualCodeToolbarButtons();
                if (!btns.isEmpty()) {
                    int idx = Mth.clamp(this.codePaneBtnIndex, 0, btns.size() - 1);
                    CodeBtnRect btn = btns.get(idx);
                    output.add(NarratedElementType.TITLE, Component.literal(btn.label() + ", button"));
                    output.add(NarratedElementType.POSITION, Component.literal((idx + 1) + " of " + btns.size() + " in code toolbar"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to activate, Tab to move"));
                }
            }
            case BREADCRUMB -> {
                output.add(NarratedElementType.TITLE, Component.literal("Breadcrumb Export, link"));
                output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to navigate to Export overview"));
            }
            case CODE_AREA -> {
                if (this.codeArea != null) {
                    this.codeArea.updateNarration(output);
                }
            }
            default -> {}
        }
    }

    @Override
    protected boolean mouseClickedCustomDetailPane(MouseButtonEvent event, boolean isDoubleClick) {
        if (this.codeCrumbW > 0 && DesignerTheme.hitTest(event.x(), event.y(), this.codeCrumbX, this.codeCrumbY, this.codeCrumbW, this.codeCrumbH)) {
            if (this.codeArea != null) this.codeArea.setFocused(false);
            this.codePaneFocus = CodePaneFocus.BREADCRUMB;
            DesignerTheme.playClickSound();
            this.editorContext.navigateToPath("source");
            return true;
        }
        List<CodeBtnRect> btns = getVisualCodeToolbarButtons();
        for (int i = 0; i < btns.size(); i++) {
            CodeBtnRect btn = btns.get(i);
            if (DesignerTheme.hitTest(event.x(), event.y(), btn.x(), btn.y(), btn.w(), btn.h())) {
                if (this.codeArea != null) this.codeArea.setFocused(false);
                this.codePaneFocus = CodePaneFocus.TOOLBAR_BTN;
                this.codePaneBtnIndex = i;
                DesignerTheme.playClickSound();
                btn.onClick().run();
                return true;
            }
        }
        boolean hit = this.codeArea != null && this.codeArea.mouseClicked(event, isDoubleClick);
        if (hit) {
            this.codePaneFocus = CodePaneFocus.CODE_AREA;
            this.triggerImmediateNarration(true);
        }
        return hit;
    }

    @Override
    protected boolean mouseDraggedCustomDetailPane(MouseButtonEvent event, double dragX, double dragY) {
        return this.codeArea != null && this.codeArea.mouseDragged(event, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedCustomDetailPane(MouseButtonEvent event) {
        return this.codeArea != null && this.codeArea.mouseReleased(event);
    }

    @Override
    protected boolean mouseScrolledCustomDetailPane(double mouseX, double mouseY, double scrollX, double scrollY) {
        return this.codeArea != null && this.codeArea.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean keyPressedCustomDetailPane(KeyEvent event) {
        int key = event.key();
        switch (this.codePaneFocus) {
            case TOOLBAR_BTN -> {
                List<CodeBtnRect> btns = getVisualCodeToolbarButtons();
                if (!btns.isEmpty()) {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        CodeBtnRect btn = btns.get(Mth.clamp(this.codePaneBtnIndex, 0, btns.size() - 1));
                        DesignerTheme.playClickSound();
                        btn.onClick().run();
                        return true;
                    }
                    if (key == InputConstants.KEY_LEFT && this.codePaneBtnIndex > 0) {
                        this.codePaneBtnIndex--;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    if (key == InputConstants.KEY_RIGHT && this.codePaneBtnIndex < btns.size() - 1) {
                        this.codePaneBtnIndex++;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                return false;
            }
            case BREADCRUMB -> {
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    DesignerTheme.playClickSound();
                    this.editorContext.navigateToPath("source");
                    return true;
                }
                return false;
            }
            case CODE_AREA -> {
                return this.codeArea != null && this.codeArea.keyPressed(event);
            }
            default -> {
                return this.codeArea != null && this.codeArea.keyPressed(event);
            }
        }
    }

    @Override
    protected boolean charTypedCustomDetailPane(CharacterEvent event) {
        return this.codeArea != null && this.codeArea.isFocused() && this.codeArea.charTyped(event);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.codeArea != null && usesCustomDetailPane()) {
            this.codeArea.tick();
        }
    }

    // -------------------------------------------------------------------------
    // Effect Tree & Card Helpers
    // -------------------------------------------------------------------------

    private ChildNodeSpec buildEntryCard(int compIdx, int entryIdx, List<Integer> subPath,
                                         JsonObject itemObj, EffectComponentKind kind, Identifier compId, JsonArray parentArr) {
        StringBuilder pathSb = new StringBuilder("effects/").append(compIdx).append("/").append(entryIdx);
        for (int s : subPath) pathSb.append("/").append(s);
        String targetPath = pathSb.toString();

        int idxInParent = subPath.isEmpty() ? entryIdx : subPath.get(subPath.size() - 1);
        JsonObject effObj = (subPath.isEmpty() && itemObj.has("effect") && itemObj.get("effect").isJsonObject())
                ? itemObj.getAsJsonObject("effect")
                : itemObj;

        String title;
        String summary;
        EditorIcon icon;

        if (kind == EffectComponentKind.ATTRIBUTES) {
            title = shortId(getStr(itemObj, "attribute", "attribute"));
            summary = getStr(itemObj, "operation", "add_value") + "  •  " + LevelBasedValueInspector.summarize(itemObj.get("amount"));
            icon = EditorIcon.ofItem(Items.SUGAR);
        } else if (kind == EffectComponentKind.CUSTOM_CONDITIONAL_LIST) {
            Optional<NodeEditorSpec> cs = DesignerRegistry.getEffectComponent(compId);
            title = "Entry #" + (idxInParent + 1);
            summary = itemObj.has("requirements") ? "Conditional entry (with requirements)" : "Always active";
            icon = cs.map(NodeEditorSpec::icon).orElse(ICON_EFFECTS);
        } else {
            String effType = normalizeId(getStr(effObj, "type", ""));
            Optional<NodeEditorSpec> spec = lookupEffectSpec(kind, effType);
            title = spec.map(s -> s.displayName().getString()).orElseGet(() -> DesignStorage.toPascalCase(shortId(effType)));
            summary = spec.map(s -> s.summaryFormatter().apply(effObj)).filter(s -> !s.isEmpty()).orElse(effType);
            if (subPath.isEmpty() && itemObj.has("requirements")) {
                summary = summary + "  •  [Req]";
            }
            icon = spec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);
        }

        return ChildNodeSpec.builder("entry_" + idxInParent, title)
                .badge("#" + (idxInParent + 1))
                .summary(summary)
                .icon(icon)
                .onSelect(() -> this.editorContext.navigateToPath(targetPath))
                .onMoveUp(idxInParent > 0 ? () -> {
                    swapJsonArray(parentArr, idxInParent, idxInParent - 1);
                    this.editorContext.commit("Reorder Entry");
                } : null)
                .onMoveDown(idxInParent < parentArr.size() - 1 ? () -> {
                    swapJsonArray(parentArr, idxInParent, idxInParent + 1);
                    this.editorContext.commit("Reorder Entry");
                } : null)
                .onDuplicate(() -> duplicateEntryAt(compIdx, entryIdx, subPath))
                .onDelete(() -> deleteEntryAt(compIdx, entryIdx, subPath))
                .build();
    }

    private void openAddComponentPicker() {
        List<DesignerSuggestion> items = DesignerWidgets.buildEffectComponentSuggestions();
        this.editorContext.openDropdown(270, true, "", items, picked -> {
            Identifier cid = Identifier.tryParse(picked.value());
            if (cid == null) return;
            if (EnchantmentDraftState.SPELL_FIELD_VIRTUAL_ID.equals(cid)) {
                for (int i = 0; i < this.draft.effects.size(); i++) {
                    if (this.draft.effects.get(i).isSpellFieldComponent()) {
                        this.editorContext.navigateToPath("effects/" + i);
                        showStatus("Spell Fields section already exists.", ValidationSeverity.INFO);
                        return;
                    }
                }
                EffectComponentEntry sf = new EffectComponentEntry(cid, new JsonArray());
                sf.spellFields.add(new SpellFieldBinding("minecraft:post_attack", SpellFieldDesignerScreen.createDefaultEffect()));
                this.draft.effects.add(sf);
            } else {
                JsonElement def = DesignerRegistry.getEffectComponent(cid)
                        .map(s -> s.defaultJsonFactory().get())
                        .filter(el -> !(el instanceof JsonObject o && o.isEmpty())
                                || DesignerRegistry.getEffectComponentKind(cid) == EffectComponentKind.UNIT_MARKER)
                        .orElseGet(() -> EnchantmentDraftState.createDefaultValueForComponent(cid, this.draft.targetId));
                this.draft.effects.add(new EffectComponentEntry(cid, def));
            }
            int newIdx = this.draft.effects.size() - 1;
            this.editorContext.commit("Add " + shortId(cid.toString()));
            this.editorContext.navigateToPath("effects/" + newIdx);
        });
    }

    private void openComponentJsonModal(EffectComponentEntry entry, String title) {
        String pretty = DesignStorage.GSON.toJson(entry.rawValue);
        this.editorContext.openJsonModal(
                "Edit Component JSON — " + title,
                pretty,
                raw -> {
                    JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(raw);
                    if (parsed == null) return "Invalid JSON syntax.";
                    return EnchantmentDraftState.validateComponentCodec(entry.componentId, parsed, this.editorContext.registryAccess());
                },
                applied -> {
                    JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(applied);
                    if (parsed != null) {
                        entry.rawValue = parsed;
                        this.editorContext.commit("Edit " + title + " JSON");
                    }
                }
        );
    }

    private void openNodeJsonModal(NodePayload.EffectEntryNode en, JsonObject targetObj) {
        String pretty = DesignStorage.GSON.toJson(targetObj);
        this.editorContext.openJsonModal(
                "Edit Effect Node JSON",
                pretty,
                raw -> {
                    JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(raw);
                    if (parsed == null) return "Invalid JSON syntax.";
                    return parsed.isJsonObject() ? null : "Effect node must be a JSON object.";
                },
                applied -> {
                    JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(applied);
                    if (parsed instanceof JsonObject rep) {
                        replaceEffectObject(en, rep);
                        this.editorContext.commit("Edit Effect Node JSON");
                    }
                }
        );
    }

    private JsonObject resolveEffectTargetObject(NodePayload.EffectEntryNode en) {
        EffectComponentEntry comp = getComp(en.compIndex());
        if (comp == null || !(comp.rawValue instanceof JsonArray topArr)) return null;
        if (en.entryIndex() < 0 || en.entryIndex() >= topArr.size()) return null;
        if (!topArr.get(en.entryIndex()).isJsonObject()) return null;
        JsonObject cur = topArr.get(en.entryIndex()).getAsJsonObject();
        if (en.subPath().isEmpty()) {
            return cur.has("effect") && cur.get("effect").isJsonObject() ? cur.getAsJsonObject("effect") : cur;
        }
        JsonObject eff = cur.has("effect") && cur.get("effect").isJsonObject() ? cur.getAsJsonObject("effect") : cur;
        for (int idx : en.subPath()) {
            if (!eff.has("effects") || !eff.get("effects").isJsonArray()) return null;
            JsonArray arr = eff.getAsJsonArray("effects");
            if (idx < 0 || idx >= arr.size() || !arr.get(idx).isJsonObject()) return null;
            eff = arr.get(idx).getAsJsonObject();
        }
        return eff;
    }

    private void replaceEffectObject(NodePayload.EffectEntryNode en, JsonObject replacement) {
        EffectComponentEntry comp = getComp(en.compIndex());
        if (comp == null || !(comp.rawValue instanceof JsonArray topArr)) return;
        if (en.entryIndex() < 0 || en.entryIndex() >= topArr.size()) return;
        JsonObject topEntry = topArr.get(en.entryIndex()).getAsJsonObject();
        if (en.subPath().isEmpty()) {
            if (topEntry.has("effect")) {
                topEntry.add("effect", replacement);
            } else {
                topArr.set(en.entryIndex(), replacement);
            }
            return;
        }
        JsonObject parent = topEntry.has("effect") && topEntry.get("effect").isJsonObject()
                ? topEntry.getAsJsonObject("effect")
                : topEntry;
        for (int i = 0; i < en.subPath().size() - 1; i++) {
            parent = parent.getAsJsonArray("effects").get(en.subPath().get(i)).getAsJsonObject();
        }
        parent.getAsJsonArray("effects").set(en.subPath().get(en.subPath().size() - 1), replacement);
    }

    private void deleteEntryAt(int compIdx, int entryIdx, List<Integer> subPath) {
        EffectComponentEntry comp = getComp(compIdx);
        if (comp == null || !(comp.rawValue instanceof JsonArray topArr)) return;
        if (subPath.isEmpty()) {
            if (entryIdx >= 0 && entryIdx < topArr.size()) {
                topArr.remove(entryIdx);
                this.editorContext.commit("Delete Entry");
                this.editorContext.navigateToPath("effects/" + compIdx);
            }
            return;
        }
        JsonObject topEntry = topArr.get(entryIdx).getAsJsonObject();
        JsonObject parent = topEntry.has("effect") && topEntry.get("effect").isJsonObject()
                ? topEntry.getAsJsonObject("effect")
                : topEntry;
        for (int i = 0; i < subPath.size() - 1; i++) {
            parent = parent.getAsJsonArray("effects").get(subPath.get(i)).getAsJsonObject();
        }
        JsonArray arr = parent.getAsJsonArray("effects");
        int last = subPath.get(subPath.size() - 1);
        if (last >= 0 && last < arr.size()) {
            arr.remove(last);
            this.editorContext.commit("Delete Sub-Effect");
            StringBuilder parentPath = new StringBuilder("effects/").append(compIdx).append("/").append(entryIdx);
            for (int i = 0; i < subPath.size() - 1; i++) parentPath.append("/").append(subPath.get(i));
            this.editorContext.navigateToPath(parentPath.toString());
        }
    }

    private void duplicateEntryAt(int compIdx, int entryIdx, List<Integer> subPath) {
        EffectComponentEntry comp = getComp(compIdx);
        if (comp == null || !(comp.rawValue instanceof JsonArray topArr)) return;
        if (subPath.isEmpty()) {
            if (entryIdx >= 0 && entryIdx < topArr.size()) {
                insertJsonArray(topArr, entryIdx + 1, topArr.get(entryIdx).deepCopy());
                this.editorContext.commit("Duplicate Entry");
            }
            return;
        }
        JsonObject topEntry = topArr.get(entryIdx).getAsJsonObject();
        JsonObject parent = topEntry.has("effect") && topEntry.get("effect").isJsonObject()
                ? topEntry.getAsJsonObject("effect")
                : topEntry;
        for (int i = 0; i < subPath.size() - 1; i++) {
            parent = parent.getAsJsonArray("effects").get(subPath.get(i)).getAsJsonObject();
        }
        JsonArray arr = parent.getAsJsonArray("effects");
        int last = subPath.get(subPath.size() - 1);
        if (last >= 0 && last < arr.size()) {
            insertJsonArray(arr, last + 1, arr.get(last).deepCopy());
            this.editorContext.commit("Duplicate Sub-Effect");
        }
    }

    private JsonObject createDefaultEntryForComponent(Identifier compId, EffectComponentKind kind) {
        if (kind == EffectComponentKind.ATTRIBUTES) {
            JsonObject mod = new JsonObject();
            mod.addProperty("id", this.draft.targetId.getNamespace() + ":enchantment." + this.draft.targetId.getPath());
            mod.addProperty("attribute", "minecraft:movement_speed");
            mod.addProperty("operation", "add_value");
            mod.add("amount", new JsonPrimitive(0.05));
            return mod;
        }
        if (kind == EffectComponentKind.CUSTOM_CONDITIONAL_LIST) {
            JsonElement def = DesignerRegistry.getEffectComponent(compId).map(s -> s.defaultJsonFactory().get()).orElse(null);
            if (def instanceof JsonArray arr && !arr.isEmpty() && arr.get(0).isJsonObject()) {
                return arr.get(0).getAsJsonObject().deepCopy();
            }
        }
        JsonObject cond = new JsonObject();
        if (kind == EffectComponentKind.POST_ATTACK_LIST) {
            cond.addProperty("enchanted", "attacker");
            cond.addProperty("affected", "victim");
        }
        String defType = switch (kind) {
            case CONDITIONAL_VALUE_LIST -> "minecraft:add";
            case CONDITIONAL_LOCATION_LIST -> "minecraft:attribute";
            default -> "minecraft:ignite";
        };
        cond.add("effect", createDefaultEffectObject(kind, defType));
        return cond;
    }

    private JsonObject createDefaultEffectObject(EffectComponentKind kind, String typeId) {
        Optional<NodeEditorSpec> spec = lookupEffectSpec(kind, typeId);
        if (spec.isPresent()) {
            JsonElement def = spec.get().defaultJsonFactory().get();
            if (def instanceof JsonObject o) return o.deepCopy();
        }
        JsonObject obj = new JsonObject();
        obj.addProperty("type", typeId);
        return obj;
    }

    private static Optional<NodeEditorSpec> lookupEffectSpec(EffectComponentKind kind, String typeId) {
        Identifier id = Identifier.tryParse(normalizeId(typeId));
        if (id == null) return Optional.empty();
        if (kind == EffectComponentKind.CONDITIONAL_VALUE_LIST || kind == EffectComponentKind.SINGLE_VALUE) {
            return DesignerRegistry.getValueEffect(id);
        }
        if (kind == EffectComponentKind.CONDITIONAL_LOCATION_LIST) {
            return DesignerRegistry.getLocationEffect(id);
        }
        return DesignerRegistry.getEntityEffect(id);
    }

    private static List<String> collectAvailableEffectTypes(EffectComponentKind kind) {
        Set<Identifier> ids = new LinkedHashSet<>();
        if (kind == EffectComponentKind.CONDITIONAL_VALUE_LIST || kind == EffectComponentKind.SINGLE_VALUE) {
            ids.addAll(DesignerRegistry.allValueEffects().keySet());
        } else if (kind == EffectComponentKind.CONDITIONAL_LOCATION_LIST) {
            ids.addAll(DesignerRegistry.allLocationEffects().keySet());
            ids.addAll(DesignerRegistry.allEntityEffects().keySet());
        } else {
            ids.addAll(DesignerRegistry.allEntityEffects().keySet());
        }
        return ids.stream().map(Identifier::toString).sorted(Comparator.naturalOrder()).toList();
    }

    // -------------------------------------------------------------------------
    // File, Save, Export & Cross-Screen Navigation
    // -------------------------------------------------------------------------

    @Override
    protected boolean onQuickSave() {
        try {
            RegistryAccess ra = this.editorContext.registryAccess();
            JsonObject json = this.draft.toJson(ra);
            Path path = DesignStorage.saveJson(DesignStorage.enchantmentDraftPath(this.draft.targetId), json);
            this.baselineSnapshot = this.draft.deepCopy();
            recomputeValidationAndDirty();
            showStatus("Saved draft → " + path.getFileName(), ValidationSeverity.INFO);
            notifyPlayer("Saved Enchantment Draft to " + path);
            return true;
        } catch (Exception e) {
            showStatus("Save failed: " + e.getMessage(), ValidationSeverity.ERROR);
            return false;
        }
    }

    private void exportDatapackJson() {
        try {
            JsonObject json = this.draft.toJson(this.editorContext.registryAccess());
            Path path = DesignStorage.saveJson(DesignStorage.datapackEnchantmentPath(this.draft.targetId), json);
            showStatus("Exported datapack JSON → " + path.getFileName(), ValidationSeverity.INFO);
            notifyPlayer("Exported Datapack Enchantment JSON to " + path);
        } catch (Exception e) {
            showStatus("Export failed: " + e.getMessage(), ValidationSeverity.ERROR);
        }
    }

    private void exportJavaBuilder() {
        try {
            RegistryAccess ra = this.editorContext.registryAccess();
            String java = JavaDatagenEmitter.emitEnchantmentClass(
                    this.draft.targetId, this.draft.toJson(ra), this.draft.buildTriggerEffectMap(), ra);
            Path path = DesignStorage.saveText(DesignStorage.datagenJavaPath(this.draft.targetId, "EnchantmentDatagen"), java);
            showStatus("Exported Java Builder → " + path.getFileName(), ValidationSeverity.INFO);
            notifyPlayer("Exported Enchantment Java Builder to " + path);
        } catch (Exception e) {
            showStatus("Java export failed: " + e.getMessage(), ValidationSeverity.ERROR);
        }
    }

    private void copyJsonToClipboard() {
        String text = DesignStorage.GSON.toJson(this.draft.toJson(this.editorContext.registryAccess()));
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        showStatus("Copied JSON to clipboard", ValidationSeverity.INFO);
    }

    private void copyJavaToClipboard() {
        RegistryAccess ra = this.editorContext.registryAccess();
        String java = JavaDatagenEmitter.emitEnchantmentClass(
                this.draft.targetId, this.draft.toJson(ra), this.draft.buildTriggerEffectMap(), ra);
        Minecraft.getInstance().keyboardHandler.setClipboard(java);
        showStatus("Copied Java Builder to clipboard", ValidationSeverity.INFO);
    }

    private void openExportsFolder() {
        try {
            Path dir = DesignStorage.enchantmentDraftPath(this.draft.targetId).getParent();
            if (dir != null) {
                DesignStorage.openDirectory(dir);
            }
        } catch (Exception e) {
            showStatus("Could not open folder: " + e.getMessage(), ValidationSeverity.ERROR);
        }
    }

    private void discardUnsavedChanges() {
        this.draft = this.baselineSnapshot.deepCopy();
        this.undoHistory.reset(this.draft, this.editorContext.nodePath());
        this.drillDownStack.clear();
        refreshOutlineAndInspector(this.editorContext.nodePath(), false);
        showStatus("Discarded unsaved changes", ValidationSeverity.WARNING);
    }

    private void applyRawJsonFromEditor() {
        JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(this.pendingRawJson);
        if (!(parsed instanceof JsonObject obj)) {
            showStatus("Invalid JSON: root must be a JSON object", ValidationSeverity.ERROR);
            return;
        }
        this.draft.applyJson(obj, this.editorContext.registryAccess());
        this.editorContext.commit("Apply Raw JSON");
        showStatus("Applied Raw JSON to draft", ValidationSeverity.INFO);
    }

    private void openDescriptionBuilder() {
        guardDirtyNavigation("opening Description Builder", () -> {
            RegistryAccess ra = this.editorContext.registryAccess();
            Holder<Enchantment> holder = null;
            if (ra != null) {
                Holder<Enchantment> registryRef = ra.lookup(Registries.ENCHANTMENT)
                        .flatMap(reg -> reg.get(ResourceKey.create(Registries.ENCHANTMENT, this.draft.targetId)))
                        .orElse(null);
                DataResult<Enchantment> decoded = DesignStorage.decodeEnchantment(this.draft.toJson(ra), ra);
                if (decoded.result().isPresent()) {
                    holder = DescriptionBuilderScreen.createPreviewHolder(
                            decoded.result().get(),
                            this.draft.targetId,
                            registryRef
                    );
                } else {
                    holder = registryRef;
                }
            }
            if (holder == null) {
                showStatus("Draft failed Codec decode; fix errors before opening Description Builder.", ValidationSeverity.ERROR);
                return;
            }
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new DescriptionBuilderScreen(this, this.draft.targetId, holder));
            }
        });
    }

    private void openSpellFieldDesigner(SpellFieldBinding binding) {
        if (this.minecraft == null) return;
        this.minecraft.gui.setScreen(new SpellFieldDesignerScreen(
                this,
                this.draft.targetId,
                binding.effect,
                updated -> {
                    binding.effect = updated;
                    this.editorContext.commit("Update Spell Field (" + shortId(binding.triggerId) + ")");
                }
        ));
    }

    private void switchToTargetEnchantment(Identifier newId) {
        if (newId == null || newId.equals(this.draft.targetId)) return;
        guardDirtyNavigation("switching to " + newId, () -> {
            Optional<JsonObject> draftOpt = DesignStorage.loadJson(DesignStorage.enchantmentDraftPath(newId));
            if (draftOpt.isPresent()) {
                loadTargetState(newId, draftOpt.get(), null);
                showStatus("Loaded saved draft: " + newId, ValidationSeverity.INFO);
                return;
            }
            RegistryAccess ra = this.editorContext.registryAccess();
            if (ra != null) {
                Optional<Registry<Enchantment>> regOpt = ra.lookup(Registries.ENCHANTMENT);
                if (regOpt.isPresent()) {
                    Optional<Holder.Reference<Enchantment>> holder = regOpt.get().get(ResourceKey.create(Registries.ENCHANTMENT, newId));
                    if (holder.isPresent()) {
                        Optional<JsonObject> encoded = DesignStorage.encodeEnchantment(holder.get().value(), ra).result();
                        if (encoded.isPresent()) {
                            loadTargetState(newId, encoded.get(), null);
                            showStatus("Loaded enchantment: " + newId, ValidationSeverity.INFO);
                            return;
                        }
                    }
                }
            }
            showStatus("Could not load enchantment: " + newId, ValidationSeverity.ERROR);
        });
    }

    private void openCreateNewModal() {
        guardDirtyNavigation("creating a new enchantment", () -> setActiveOverlay(new CreateNewModal(
                this.font,
                this.width,
                this.height,
                (newId, template) -> {
                    setActiveOverlay(null);
                    loadTargetState(newId, null, template);
                    showStatus("Created " + template.label + ": " + newId, ValidationSeverity.INFO);
                },
                () -> setActiveOverlay(null)
        )));
    }

    private void loadTargetState(Identifier newId, JsonObject json, Template template) {
        RegistryAccess ra = this.editorContext.registryAccess();
        this.draft = json != null
                ? EnchantmentDraftState.fromJson(newId, json, ra)
                : EnchantmentDraftState.fromTemplate(newId, template != null ? template : Template.BLANK);
        this.baselineSnapshot = this.draft.deepCopy();
        this.drillDownStack.clear();
        this.undoHistory.reset(this.draft, "metadata/identity");
        refreshOutlineAndInspector("metadata/identity", true);
    }

    private void guardDirtyNavigation(String actionLabel, Runnable proceed) {
        recomputeValidationAndDirty();
        if (!this.dirty) {
            proceed.run();
            return;
        }
        setActiveOverlay(new DirtyConfirmModal(
                this.width,
                this.height,
                actionLabel,
                () -> {
                    setActiveOverlay(null);
                    if (onQuickSave()) proceed.run();
                },
                () -> {
                    setActiveOverlay(null);
                    this.draft = this.baselineSnapshot.deepCopy();
                    recomputeValidationAndDirty();
                    proceed.run();
                },
                () -> setActiveOverlay(null)
        ));
    }

    // -------------------------------------------------------------------------
    // Internal Utilities
    // -------------------------------------------------------------------------

    private void recomputeValidationAndDirty() {
        RegistryAccess ra = this.editorContext.registryAccess();
        this.validationIssues = this.draft.validate(ra);
        this.dirty = this.draft.isDirtyComparedTo(this.baselineSnapshot, ra);
    }

    private ValidationSeverity severityForKeys(String... keys) {
        ValidationSeverity worst = null;
        for (ValidationIssue issue : this.validationIssues) {
            for (String k : keys) {
                if (issue.fieldKey().equals(k)) {
                    ValidationSeverity mapped = issue.severity() == Severity.ERROR ? ValidationSeverity.ERROR : ValidationSeverity.WARNING;
                    worst = ValidationSeverity.worst(worst, mapped);
                }
            }
        }
        return worst;
    }

    private String resolveDisplayTitle() {
        if (this.draft.descriptionLiteral && this.draft.descriptionText != null && !this.draft.descriptionText.isBlank()) {
            return this.draft.descriptionText.trim();
        }
        if (this.draft.descriptionText != null && !this.draft.descriptionText.isBlank() && net.minecraft.locale.Language.getInstance().has(this.draft.descriptionText)) {
            return I18n.get(this.draft.descriptionText);
        }
        String fallbackKey = "enchantment." + this.draft.targetId.getNamespace() + "." + this.draft.targetId.getPath();
        if (net.minecraft.locale.Language.getInstance().has(fallbackKey)) {
            return I18n.get(fallbackKey);
        }
        return this.draft.targetId.toString();
    }

    private EffectComponentEntry getComp(int idx) {
        return idx >= 0 && idx < this.draft.effects.size() ? this.draft.effects.get(idx) : null;
    }

    private void notifyPlayer(String message) {
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.sendSystemMessage(Component.literal("[Enchantment Core] " + message).withStyle(ChatFormatting.GREEN));
        }
    }

    private static void collectPointerIds(JsonElement el, Set<String> out) {
        if (el == null || el.isJsonNull()) return;
        if (el instanceof JsonObject obj) {
            if (obj.has("type") && obj.get("type").isJsonPrimitive()
                    && "enchantment_core:pointer".equalsIgnoreCase(obj.get("type").getAsString())
                    && obj.has("id") && obj.get("id").isJsonPrimitive()) {
                String id = obj.get("id").getAsString().trim();
                if (!id.isEmpty()) out.add(id);
            }
            for (var e : obj.entrySet()) collectPointerIds(e.getValue(), out);
        } else if (el instanceof JsonArray arr) {
            for (JsonElement child : arr) collectPointerIds(child, out);
        }
    }

    private static void swapJsonArray(JsonArray arr, int i, int j) {
        JsonElement a = arr.get(i);
        arr.set(i, arr.get(j));
        arr.set(j, a);
    }

    private static void insertJsonArray(JsonArray arr, int index, JsonElement el) {
        List<JsonElement> copy = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) copy.add(arr.get(i));
        copy.add(Math.min(index, copy.size()), el);
        while (!arr.isEmpty()) arr.remove(arr.size() - 1);
        for (JsonElement e : copy) arr.add(e);
    }

    private static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim().toLowerCase(Locale.ROOT);
        return t.contains(":") ? t : "minecraft:" + t;
    }

    private static String shortId(String full) {
        if (full == null) return "";
        int i = full.indexOf(':');
        return i >= 0 ? full.substring(i + 1) : full;
    }

    private static String getStr(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : def;
    }
}
