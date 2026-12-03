package johnsmith.enchantmentcore.client.gui.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DataResult;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.client.designer.ChildNodeSpec;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry.SpellFieldEffectRegistration;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry.SpellFieldTarget;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.InspectorFormBuilder;
import johnsmith.enchantmentcore.api.client.designer.NodeEditorSpec;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.api.client.render.AnchorRendererRegistry;
import johnsmith.enchantmentcore.api.enchantment.spellfield.SpellFieldComponent;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SummonSpellFieldAnchorEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.FieldTopology;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.LinearScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.CubeShape;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.SpellFieldVolume;
import johnsmith.enchantmentcore.api.registry.EnchantmentCoreRegistries;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.design.JavaDatagenEmitter;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.ContextMenuPopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.SearchGuidePopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerShortcuts;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState;
import johnsmith.enchantmentcore.client.gui.designer.builtin.BuiltinDesignerSpecs;
import johnsmith.enchantmentcore.client.gui.designer.shell.DesignerShellScreen;
import johnsmith.enchantmentcore.client.gui.designer.shell.InspectorFormView;
import johnsmith.enchantmentcore.client.gui.designer.shell.LevelBasedValueInspector;
import johnsmith.enchantmentcore.client.gui.designer.shell.OutlineNode;
import johnsmith.enchantmentcore.client.gui.widget.CodeTextArea;
import johnsmith.enchantmentcore.client.gui.widget.SpellFieldEditorViewport;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Spell Field Designer v2 built on {@link DesignerShellScreen} with an interactive 3D gizmo editor
 * ({@link SpellFieldEditorViewport}), Tri-State {@code 3D / Form / JSON} view cycle, and an optional
 * 3-pane Wide-Screen layout ({@code [Outline] | [Inspector / JSON] | [Interactive 3D Editor]}).
 * <p>
 * Operates both standalone (via {@code /enchantment_core create|edit spell_field ...}) and as an
 * embedded child screen launched from {@link EnchantmentDesignerScreen}.
 */
public class SpellFieldDesignerScreen extends DesignerShellScreen<JsonObject> {

    private enum ViewMode {
        VIEW_3D("Mode: 3D", "Switch to Curated Form editor"),
        FORM("Mode: Form", "Switch to Raw Node JSON editor"),
        JSON("Mode: JSON", "Switch to Interactive 3D Editor");

        final String label;
        final String tooltip;

        ViewMode(String label, String tooltip) {
            this.label = label;
            this.tooltip = tooltip;
        }

        ViewMode next() {
            ViewMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private sealed interface NodePayload {
        record VolumesRoot() implements NodePayload {}
        record VolumeNode(int volumeIndex) implements NodePayload {}
        record TopologyNode(int volumeIndex) implements NodePayload {}
        record EffectsRoot() implements NodePayload {}
        record EffectCategoryNode(SpellFieldTarget target) implements NodePayload {}
        record EffectItemNode(SpellFieldTarget target, int effectIndex) implements NodePayload {}
        record AnchorRoot() implements NodePayload {}
        record AnchorVisualsNode() implements NodePayload {}
        record ExportRoot() implements NodePayload {}
        record RawJsonNode() implements NodePayload {}
        record JavaDatagenNode() implements NodePayload {}
    }

    private record PaneBtnRect(int x, int y, int w, int h, String label, String tooltip, boolean active, Runnable onClick) {}

    private record CrumbHitRect(int x, int y, int w, int h, String label, Runnable onClick) {}

    private static final String TYPE_SPELL_FIELD = Constants.MOD_ID + ":spell_field";
    private static final String TYPE_ANCHOR = Constants.MOD_ID + ":summon_spell_field_anchor";
    private static final List<String> DISTANCE_METRICS = List.of("euclidean", "manhattan");

    private static final EditorIcon ICON_HEADER = EditorIcon.ofItem(Items.ENDER_EYE);
    private static final EditorIcon ICON_VOLUMES = EditorIcon.ofItem(Items.GLASS);
    private static final EditorIcon ICON_TOPOLOGY = EditorIcon.ofItem(Items.COMPASS);
    private static final EditorIcon ICON_TOPOLOGY_OFF = EditorIcon.ofItem(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("gray_dye")));
    private static final EditorIcon ICON_EFFECTS = EditorIcon.ofItem(Items.BLAZE_POWDER);
    private static final EditorIcon ICON_ENTITY_CAT = EditorIcon.ofItem(Items.DIAMOND_SWORD);
    private static final EditorIcon ICON_BLOCK_CAT = EditorIcon.ofItem(Items.NETHERITE_PICKAXE);
    private static final EditorIcon ICON_VOLUME_CAT = EditorIcon.ofItem(Items.TNT);
    private static final EditorIcon ICON_VISUAL_CAT = EditorIcon.ofItem(Items.GLOWSTONE_DUST);
    private static final EditorIcon ICON_ANCHOR = EditorIcon.ofItem(Items.RESPAWN_ANCHOR);
    private static final EditorIcon ICON_VISUALS = EditorIcon.ofItem(Items.BEACON);
    private static final EditorIcon ICON_EXPORT = EditorIcon.ofItem(Items.WRITABLE_BOOK);
    private static final EditorIcon ICON_RAW_JSON = EditorIcon.ofItem(Items.PAPER);
    private static final EditorIcon ICON_JAVA = EditorIcon.ofItem(Items.BOOK);
    private static final EditorIcon ICON_MODDED = EditorIcon.ofItem(Items.COMMAND_BLOCK);

    private final Identifier targetId;
    private final Consumer<EnchantmentEntityEffect> onApplyCallback;

    private JsonObject draftRoot;
    private JsonObject baselineRoot;
    private EnchantmentEntityEffect cachedDecodedEffect;
    private String codecError = null;
    private int previewLevel = 1;

    private ViewMode viewMode = ViewMode.VIEW_3D;
    private SpellFieldEditorViewport viewport;

    private enum DetailSubFocus { NONE, PANE_BUTTON, PANE_CRUMB, INSPECTOR, CODE_AREA, VIEWPORT }

    // Code editor state (used for Export Raw JSON, Export Java Datagen, and per-node JSON mode)
    private CodeTextArea codeArea;
    private String codeAreaKey = "";
    private String pendingCodeText = "";
    private final List<PaneBtnRect> paneButtons = new ArrayList<>();
    private final List<CrumbHitRect> paneCrumbs = new ArrayList<>();
    private DetailSubFocus detailSubFocus = DetailSubFocus.NONE;
    private int detailSubIndex = 0;

    // Cached Wide-Mode split geometry
    private int centerPaneX, centerPaneW;
    private int vpPaneX, vpPaneY, vpPaneW, vpPaneH;

    public SpellFieldDesignerScreen(Identifier targetId, EnchantmentEntityEffect initialEffect) {
        this(null, targetId, initialEffect, null);
    }

    public SpellFieldDesignerScreen(Screen parent, Identifier targetId, EnchantmentEntityEffect initialEffect,
                                    Consumer<EnchantmentEntityEffect> onApplyCallback) {
        super(
                Component.literal("Spell Field Designer — " + (targetId != null ? targetId : "custom")),
                parent,
                JsonObject::deepCopy,
                encodeInitialEffect(initialEffect),
                "volumes/0"
        );
        BuiltinDesignerSpecs.ensureRegistered();
        this.targetId = targetId != null ? targetId : Identifier.fromNamespaceAndPath(Constants.MOD_ID, "custom_spell_field");
        this.onApplyCallback = onApplyCallback;
        this.draftRoot = encodeInitialEffect(initialEffect);
        this.baselineRoot = this.draftRoot.deepCopy();
        this.undoHistory.reset(this.draftRoot, "volumes/0");
        this.wideMode = Boolean.TRUE.equals(Config.SPELL_FIELD_WIDE_MODE.get());
        redecodeAndSync(false);
    }

    public static SpellFieldComponent createDefaultEffect() {
        FieldTopology topo = new FieldTopology()
                .withOriginRange(LevelBasedValue.constant(4.0F))
                .withOriginScaling(new LinearScalingFunction());
        SpellFieldVolume vol = new SpellFieldVolume(
                Optional.of(new CubeShape(LevelBasedValue.constant(4.0F))),
                Optional.empty(),
                Optional.of(topo)
        );
        return SpellFieldComponent.builder().addVolume(vol).build();
    }

    private static JsonObject encodeInitialEffect(EnchantmentEntityEffect initialEffect) {
        EnchantmentEntityEffect eff = initialEffect != null ? initialEffect : createDefaultEffect();
        RegistryAccess ra = resolveStaticRegistryAccess();
        if (ra != null) {
            Optional<JsonObject> encoded = DesignStorage.encodeSpellFieldEffect(eff, ra).result();
            if (encoded.isPresent()) {
                return encoded.get().deepCopy();
            }
        }
        return buildDefaultSpellFieldJson();
    }

    private static JsonObject buildDefaultSpellFieldJson() {
        JsonObject root = new JsonObject();
        root.addProperty("type", TYPE_SPELL_FIELD);
        JsonArray volumes = new JsonArray();
        volumes.add(createDefaultVolumeJson());
        root.add("volumes", volumes);
        return root;
    }

    private static JsonObject createDefaultVolumeJson() {
        JsonObject vol = new JsonObject();
        JsonObject shape = new JsonObject();
        shape.addProperty("type", Constants.MOD_ID + ":cube");
        shape.addProperty("radius", 4.0);
        vol.add("shape", shape);

        JsonObject topo = new JsonObject();
        topo.addProperty("origin_range", 4.0);
        JsonObject scaling = new JsonObject();
        scaling.addProperty("type", Constants.MOD_ID + ":linear");
        topo.add("origin_scaling", scaling);
        topo.addProperty("metric", "euclidean");
        vol.add("topology", topo);
        return vol;
    }

    private static RegistryAccess resolveStaticRegistryAccess() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        if (mc.level != null) return mc.level.registryAccess();
        if (mc.getConnection() != null) return mc.getConnection().registryAccess();
        return null;
    }

    // -------------------------------------------------------------------------
    // Lifecycle & Layout
    // -------------------------------------------------------------------------

    @Override
    protected void init() {
        if (this.viewport == null) {
            this.viewport = new SpellFieldEditorViewport(this.font);
            this.viewport.setCallbacks(
                    this::handleViewportLiveMutation,
                    this::handleViewportDragCommit,
                    idx -> this.editorContext.navigateToPath("volumes/" + idx),
                    this::convertSelectedCubeToCuboid,
                    lvl -> this.previewLevel = lvl
            );
            this.viewport.setOnEnableTopologyAxis(this::enableSelectedTopologyAxis);
            this.viewport.setOnNarrationChanged(() -> this.triggerImmediateNarration(true));
        }
        if (isEffectiveWideMode() && this.viewMode == ViewMode.VIEW_3D) {
            this.viewMode = ViewMode.FORM;
        }
        super.init();
        updateSubPaneBounds();
        syncViewportState();
        invalidateCodeArea();
    }

    private void updateSubPaneBounds() {
        int bodyH = Math.max(60, this.bodyBottom - this.bodyTop);
        if (isEffectiveWideMode()) {
            int gutter = 6;
            this.centerPaneX = this.rightPaneX;
            this.centerPaneW = Math.max(190, (int) ((this.rightPaneW - gutter) * 0.44F));
            this.vpPaneX = this.centerPaneX + this.centerPaneW + gutter;
            this.vpPaneY = this.bodyTop + 6;
            this.vpPaneW = Math.max(140, (this.rightPaneX + this.rightPaneW) - this.vpPaneX - 6);
            this.vpPaneH = Math.max(80, bodyH - 12);

            if (this.inspectorView != null) {
                this.inspectorView.setBounds(this.centerPaneX, this.bodyTop, this.centerPaneW, bodyH);
            }
            if (this.viewport != null) {
                this.viewport.setBounds(this.vpPaneX, this.vpPaneY, this.vpPaneW, this.vpPaneH);
            }
        } else {
            this.centerPaneX = this.rightPaneX;
            this.centerPaneW = this.rightPaneW;
            int headerH = computeCustomHeaderHeight();
            this.vpPaneX = this.rightPaneX + 6;
            this.vpPaneY = this.bodyTop + headerH;
            this.vpPaneW = Math.max(100, this.rightPaneW - 12);
            this.vpPaneH = Math.max(80, bodyH - headerH - 6);

            if (this.inspectorView != null) {
                this.inspectorView.setBounds(this.rightPaneX, this.bodyTop, this.rightPaneW, bodyH);
            }
            if (this.viewport != null) {
                this.viewport.setBounds(this.vpPaneX, this.vpPaneY, this.vpPaneW, this.vpPaneH);
            }
        }
    }

    @Override
    protected boolean supportsWideMode() {
        return true;
    }

    @Override
    protected void onWideModeToggled(boolean wide) {
        Config.SPELL_FIELD_WIDE_MODE.set(wide);
        if (wide && isWideModeAvailable() && this.viewMode == ViewMode.VIEW_3D) {
            this.viewMode = ViewMode.FORM;
        }
        invalidateCodeArea();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.codeArea != null && isCodeAreaVisible()) {
            this.codeArea.tick();
        }
    }

    // -------------------------------------------------------------------------
    // DesignerShellScreen Contract
    // -------------------------------------------------------------------------

    @Override
    protected JsonObject getDraftState() {
        return this.draftRoot;
    }

    @Override
    protected void applyDraftState(JsonObject snapshot) {
        this.draftRoot = snapshot.deepCopy();
        redecodeAndSync(false);
        invalidateCodeArea();
    }

    @Override
    protected void onStateMutated() {
        redecodeAndSync(false);
        invalidateCodeArea();
    }

    @Override
    protected void onOutlineNodeSelected(OutlineNode node) {
        syncViewportState();
        invalidateCodeArea();
        if (!isEffectiveWideMode()) {
            updateSubPaneBounds();
        }
    }

    @Override
    protected boolean hasFocusedDetailTextInput() {
        if (isCodeAreaVisible() && this.codeArea != null && this.codeArea.isFocused()) {
            return true;
        }
        if (isInspectorVisible() && this.inspectorView != null && this.inspectorView.hasFocusedTextInput()) {
            return true;
        }
        return false;
    }

    @Override
    protected boolean handleGlobalViewportShortcut(KeyEvent event, boolean textInputFocused) {
        if (this.viewport != null && (isEffectiveWideMode() || isStandard3DModeActive())) {
            String announcement = this.viewport.handleCameraShortcut(event, textInputFocused);
            if (announcement != null) {
                announceTransient(announcement);
                return true;
            }
        }
        return false;
    }

    @Override
    protected String getOutlineTitle() {
        return "Spell Field";
    }

    @Override
    protected String getDefaultOutlinePath() {
        return "volumes/0";
    }

    @Override
    protected String getHeaderTitle() {
        String pretty = DesignStorage.toPascalCase(this.targetId.getPath());
        return pretty.isEmpty() ? "Spell Field" : pretty;
    }

    @Override
    protected String getHeaderIdLine() {
        return this.targetId.toString();
    }

    @Override
    protected String getHeaderSummaryLine() {
        JsonArray vols = getVolumesArray(false);
        int volCount = vols != null ? vols.size() : 0;
        int effCount = countAllEffects();
        String modeStr = isAnchorMode() ? "Persistent Anchor" : "Instant Field";
        return modeStr
                + "  •  " + volCount + (volCount == 1 ? " volume" : " volumes")
                + "  •  " + effCount + (effCount == 1 ? " effect" : " effects")
                + "  •  Preview Lv " + this.previewLevel;
    }

    @Override
    protected EditorIcon getHeaderIcon() {
        return isAnchorMode() ? ICON_ANCHOR : ICON_HEADER;
    }

    @Override
    protected ValidationSeverity getHeaderValidationSeverity() {
        if (this.codecError != null) return ValidationSeverity.ERROR;
        JsonArray vols = getVolumesArray(false);
        if (vols == null || vols.isEmpty()) return ValidationSeverity.WARNING;
        return null;
    }

    @Override
    protected String getHeaderValidationPillText() {
        if (this.codecError != null) return "✖ Codec Error";
        JsonArray vols = getVolumesArray(false);
        if (vols == null || vols.isEmpty()) return "⚠ No Volumes";
        return "✔ Valid";
    }

    @Override
    protected void onValidationPillClicked() {
        if (this.codecError != null) {
            showStatus("Codec: " + this.codecError, ValidationSeverity.ERROR);
            this.editorContext.navigateToPath("export/raw_json");
        } else {
            showStatus("Spell Field Codec validation passed!", ValidationSeverity.INFO);
        }
    }

    @Override
    protected Identifier getActiveTargetId() {
        return this.targetId;
    }

    @Override
    protected int getActiveMaxLevel() {
        return 5;
    }

    @Override
    protected List<SearchGuidePopover.GuideEntry> buildSearchGuideEntries() {
        return List.of(
                new SearchGuidePopover.GuideEntry("volume", "Filter volume and topology nodes"),
                new SearchGuidePopover.GuideEntry("entity", "Filter entity effects"),
                new SearchGuidePopover.GuideEntry("block", "Filter block effects"),
                new SearchGuidePopover.GuideEntry("visual", "Filter visual effects"),
                new SearchGuidePopover.GuideEntry("anchor", "Jump to anchor timing & visuals")
        );
    }

    @Override
    protected JsonElement getSelectedNodeElement(OutlineNode node) {
        if (node == null || node.payload() == null) return this.draftRoot;
        if (node.payload() instanceof NodePayload.VolumeNode vn) {
            JsonObject v = getVolumeObj(vn.volumeIndex());
            return v != null ? v : this.draftRoot;
        }
        if (node.payload() instanceof NodePayload.TopologyNode tn) {
            JsonObject v = getVolumeObj(tn.volumeIndex());
            if (v != null && v.has("topology") && v.get("topology").isJsonObject()) {
                return v.getAsJsonObject("topology");
            }
            return new JsonObject();
        }
        if (node.payload() instanceof NodePayload.EffectItemNode en) {
            JsonObject eff = getEffectObj(en.target(), en.effectIndex());
            return eff != null ? eff : new JsonObject();
        }
        if (node.payload() instanceof NodePayload.AnchorVisualsNode) {
            if (isAnchorMode() && this.draftRoot.has("visual_config") && this.draftRoot.get("visual_config").isJsonObject()) {
                return this.draftRoot.getAsJsonObject("visual_config");
            }
            return new JsonObject();
        }
        return this.draftRoot;
    }

    @Override
    protected void replaceSelectedNodeElement(OutlineNode node, JsonElement replacement, String actionLabel) {
        if (node == null || !(replacement instanceof JsonObject repObj)) return;
        if (node.payload() instanceof NodePayload.VolumeNode vn) {
            JsonArray vols = getVolumesArray(true);
            if (vn.volumeIndex() >= 0 && vn.volumeIndex() < vols.size()) {
                vols.set(vn.volumeIndex(), repObj.deepCopy());
                this.editorContext.commit(actionLabel);
            }
        } else if (node.payload() instanceof NodePayload.TopologyNode tn) {
            JsonObject vol = getVolumeObj(tn.volumeIndex());
            if (vol != null) {
                vol.add("topology", repObj.deepCopy());
                this.editorContext.commit(actionLabel);
            }
        } else if (node.payload() instanceof NodePayload.EffectItemNode en) {
            JsonArray arr = getEffectArray(en.target(), true);
            if (en.effectIndex() >= 0 && en.effectIndex() < arr.size()) {
                arr.set(en.effectIndex(), repObj.deepCopy());
                this.editorContext.commit(actionLabel);
            }
        } else if (node.payload() instanceof NodePayload.AnchorVisualsNode && isAnchorMode()) {
            this.draftRoot.add("visual_config", repObj.deepCopy());
            this.editorContext.commit(actionLabel);
        } else {
            this.draftRoot = repObj.deepCopy();
            this.editorContext.commit(actionLabel);
        }
    }

    // -------------------------------------------------------------------------
    // Outline Tree Construction
    // -------------------------------------------------------------------------

    @Override
    protected List<OutlineNode> buildOutlineNodes() {
        List<OutlineNode> roots = new ArrayList<>();

        // 1. Volumes
        JsonArray vols = getVolumesArray(false);
        int volCount = vols != null ? vols.size() : 0;
        OutlineNode.Builder volumesRoot = OutlineNode.builder("volumes", "volumes", "Volumes")
                .subtitle(volCount + (volCount == 1 ? " volume" : " volumes"))
                .badge(volCount > 0 ? "(" + volCount + ")" : "")
                .icon(ICON_VOLUMES)
                .payload(new NodePayload.VolumesRoot());

        if (vols != null) {
            for (int i = 0; i < vols.size(); i++) {
                if (!vols.get(i).isJsonObject()) continue;
                final int volIdx = i;
                JsonObject volObj = vols.get(i).getAsJsonObject();
                String shapeId = getNestedType(volObj, "shape");
                Optional<NodeEditorSpec> shapeSpec = shapeId.isEmpty()
                        ? Optional.empty()
                        : DesignerRegistry.getSpellFieldShape(Identifier.tryParse(shapeId));
                String shapeLabel = shapeId.isEmpty()
                        ? "Topology Only"
                        : shapeSpec.map(s -> s.displayName().getString()).orElse(DesignStorage.toPascalCase(shortId(shapeId)));
                String shapeSummary = shapeId.isEmpty()
                        ? "No bounding shape"
                        : shapeSpec.map(s -> s.summaryFormatter().apply(volObj.get("shape"))).orElse(shortId(shapeId));
                EditorIcon shapeIcon = shapeSpec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_VOLUMES);

                boolean hasTopo = volObj.has("topology") && volObj.get("topology").isJsonObject();
                String topoSub = hasTopo ? summarizeTopology(volObj.getAsJsonObject("topology")) : "Disabled";

                OutlineNode topoNode = OutlineNode.builder("volumes/" + volIdx + "/topology", "topology", "Topology")
                        .subtitle(topoSub)
                        .icon(hasTopo ? ICON_TOPOLOGY : ICON_TOPOLOGY_OFF)
                        .payload(new NodePayload.TopologyNode(volIdx))
                        .onReset(() -> {
                            volObj.add("topology", createDefaultVolumeJson().get("topology").deepCopy());
                            this.editorContext.commit("Reset Volume #" + (volIdx + 1) + " Topology");
                        })
                        .build();

                OutlineNode.Builder volNode = OutlineNode.builder("volumes/" + volIdx, shapeId.isEmpty() ? "volume_" + volIdx : shapeId, "#" + (volIdx + 1) + " " + shapeLabel)
                        .subtitle(shapeSummary)
                        .icon(shapeIcon)
                        .payload(new NodePayload.VolumeNode(volIdx))
                        .onDuplicate(() -> duplicateVolume(volIdx))
                        .onReset(() -> {
                            vols.set(volIdx, createDefaultVolumeJson());
                            this.editorContext.commit("Reset Volume #" + (volIdx + 1));
                        })
                        .child(topoNode);
                if (vols.size() > 1) {
                    volNode.onDelete(() -> deleteVolume(volIdx));
                }
                volumesRoot.child(volNode.build());
            }
        }
        roots.add(volumesRoot.build());

        // 2. Effects
        int totalEffects = countAllEffects();
        OutlineNode.Builder effectsRoot = OutlineNode.builder("effects", "effects", "Effects")
                .subtitle(totalEffects + (totalEffects == 1 ? " effect" : " effects"))
                .badge(totalEffects > 0 ? "(" + totalEffects + ")" : "")
                .icon(ICON_EFFECTS)
                .payload(new NodePayload.EffectsRoot());

        for (SpellFieldTarget target : SpellFieldTarget.values()) {
            JsonArray arr = getEffectArray(target, false);
            int count = arr != null ? arr.size() : 0;
            String catPath = "effects/" + target.name().toLowerCase(Locale.ROOT);
            OutlineNode.Builder catNode = OutlineNode.builder(catPath, target.jsonField(), target.label() + " Effects")
                    .subtitle(count + (count == 1 ? " effect" : " effects"))
                    .badge(count > 0 ? "(" + count + ")" : "")
                    .icon(iconForTarget(target))
                    .payload(new NodePayload.EffectCategoryNode(target));

            if (arr != null) {
                for (int i = 0; i < arr.size(); i++) {
                    if (!arr.get(i).isJsonObject()) continue;
                    final int effIdx = i;
                    JsonObject effObj = arr.get(i).getAsJsonObject();
                    String typeId = getStr(effObj, "type", "");
                    Optional<SpellFieldEffectRegistration> reg = DesignerRegistry.getSpellFieldEffect(Identifier.tryParse(typeId));
                    String name = reg.map(r -> r.spec().displayName().getString())
                            .orElseGet(() -> typeId.isEmpty() ? "Effect" : DesignStorage.toPascalCase(shortId(typeId)));
                    String summary = reg.map(r -> r.spec().summaryFormatter().apply(effObj))
                            .filter(s -> !s.isEmpty())
                            .orElse(shortId(typeId));
                    EditorIcon icon = reg.map(r -> r.spec().icon()).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);

                    catNode.child(OutlineNode.builder(catPath + "/" + effIdx, typeId, "#" + (effIdx + 1) + " " + name)
                            .subtitle(summary)
                            .icon(icon)
                            .payload(new NodePayload.EffectItemNode(target, effIdx))
                            .onDuplicate(() -> duplicateEffect(target, effIdx))
                            .onDelete(() -> deleteEffect(target, effIdx))
                            .build());
                }
            }
            effectsRoot.child(catNode.build());
        }
        roots.add(effectsRoot.build());

        // 3. Anchor
        boolean anchorOn = isAnchorMode();
        OutlineNode.Builder anchorRoot = OutlineNode.builder("anchor", "anchor", "Anchor")
                .subtitle(anchorOn ? "Persistent Anchor" : "Instant Spell Field")
                .icon(ICON_ANCHOR)
                .payload(new NodePayload.AnchorRoot());
        if (anchorOn) {
            boolean hasVisuals = this.draftRoot.has("visual_config") && this.draftRoot.get("visual_config").isJsonObject();
            anchorRoot.child(OutlineNode.builder("anchor/visuals", "visual_config", "Anchor Visuals")
                    .subtitle(hasVisuals ? "Custom Sprite / Model" : "Disabled (Invisible)")
                    .icon(ICON_VISUALS)
                    .payload(new NodePayload.AnchorVisualsNode())
                    .build());
        }
        roots.add(anchorRoot.build());

        // 4. Export
        OutlineNode exportRoot = OutlineNode.builder("export", "export", "Export")
                .subtitle("JSON & Java Datagen")
                .icon(ICON_EXPORT)
                .payload(new NodePayload.ExportRoot())
                .child(OutlineNode.builder("export/raw_json", "raw_json", "Raw JSON")
                        .subtitle("Codec-validated Spell Field JSON")
                        .icon(ICON_RAW_JSON)
                        .payload(new NodePayload.RawJsonNode())
                        .build())
                .child(OutlineNode.builder("export/java", "java", "Java Datagen")
                        .subtitle("Generated Java builder class")
                        .icon(ICON_JAVA)
                        .payload(new NodePayload.JavaDatagenNode())
                        .build())
                .build();
        roots.add(exportRoot);

        return roots;
    }

    // -------------------------------------------------------------------------
    // Inspector Population (Curated Form Views)
    // -------------------------------------------------------------------------

    @Override
    protected void populateInspectorForNode(OutlineNode node, InspectorFormView view, EditorContext ctx) {
        if (node == null || node.payload() == null) return;

        // Header action button:
        // - Standard mode: Tri-State Mode Cycle button [Mode: Form] -> [Mode: JSON] -> [Mode: 3D]
        // - Wide mode: [JSON] button to switch center pane between Form and Raw Node JSON (3D is always visible on right)
        if (!(node.payload() instanceof NodePayload.ExportRoot
                || node.payload() instanceof NodePayload.RawJsonNode
                || node.payload() instanceof NodePayload.JavaDatagenNode)) {
            if (isEffectiveWideMode()) {
                view.setHeaderActions(List.of(new InspectorFormView.HeaderAction(
                        "JSON", "Switch center inspector to editable node JSON", false,
                        () -> {
                            this.viewMode = ViewMode.JSON;
                            invalidateCodeArea();
                        }
                )));
            } else {
                view.setHeaderActions(List.of(new InspectorFormView.HeaderAction(
                        this.viewMode.label, this.viewMode.tooltip, false, this::cycleViewMode
                )));
            }
        }

        NodePayload payload = (NodePayload) node.payload();
        if (payload instanceof NodePayload.VolumesRoot) {
            populateVolumesRoot(view);
        } else if (payload instanceof NodePayload.VolumeNode vn) {
            populateVolumeNode(vn.volumeIndex(), view);
        } else if (payload instanceof NodePayload.TopologyNode tn) {
            populateTopologyNode(tn.volumeIndex(), view);
        } else if (payload instanceof NodePayload.EffectsRoot) {
            populateEffectsRoot(view);
        } else if (payload instanceof NodePayload.EffectCategoryNode ecn) {
            populateEffectCategoryNode(ecn.target(), view);
        } else if (payload instanceof NodePayload.EffectItemNode ein) {
            populateEffectItemNode(ein.target(), ein.effectIndex(), view, ctx);
        } else if (payload instanceof NodePayload.AnchorRoot) {
            populateAnchorRoot(view);
        } else if (payload instanceof NodePayload.AnchorVisualsNode) {
            populateAnchorVisualsNode(view);
        } else if (payload instanceof NodePayload.ExportRoot) {
            populateExportRoot(view);
        }
    }

    private void populateVolumesRoot(InspectorFormView view) {
        view.setDocumentation(
                Component.literal("Volumes"),
                "",
                ICON_VOLUMES,
                Component.literal("A Spell Field combines one or more 3D spatial volumes. Each volume defines a bounding shape, optional spatial offset, and an optional distance-falloff topology."),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        JsonArray vols = getVolumesArray(true);
        List<ChildNodeSpec> cards = new ArrayList<>();
        for (int i = 0; i < vols.size(); i++) {
            if (!vols.get(i).isJsonObject()) continue;
            final int idx = i;
            JsonObject vol = vols.get(i).getAsJsonObject();
            String shapeId = getNestedType(vol, "shape");
            Optional<NodeEditorSpec> spec = shapeId.isEmpty() ? Optional.empty() : DesignerRegistry.getSpellFieldShape(Identifier.tryParse(shapeId));
            String title = spec.map(s -> s.displayName().getString()).orElse(shapeId.isEmpty() ? "Topology Only" : DesignStorage.toPascalCase(shortId(shapeId)));
            String summary = (shapeId.isEmpty() ? "No shape" : spec.map(s -> s.summaryFormatter().apply(vol.get("shape"))).orElse(shortId(shapeId)))
                    + (vol.has("topology") && vol.get("topology").isJsonObject() ? "  •  " + summarizeTopology(vol.getAsJsonObject("topology")) : "  •  No topology");
            EditorIcon icon = spec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_VOLUMES);

            ChildNodeSpec.Builder cb = ChildNodeSpec.builder("vol_" + idx, title)
                    .badge("#" + (idx + 1))
                    .summary(summary)
                    .icon(icon)
                    .onSelect(() -> this.editorContext.navigateToPath("volumes/" + idx))
                    .onMoveUp(idx > 0 ? () -> {
                        swapJsonArray(vols, idx, idx - 1);
                        this.editorContext.commit("Reorder Volume");
                    } : null)
                    .onMoveDown(idx < vols.size() - 1 ? () -> {
                        swapJsonArray(vols, idx, idx + 1);
                        this.editorContext.commit("Reorder Volume");
                    } : null)
                    .onDuplicate(() -> duplicateVolume(idx));
            if (vols.size() > 1) {
                cb.onDelete(() -> deleteVolume(idx));
            }
            cards.add(cb.build());
        }

        view.childCardList("Spatial Volumes", cards, "+ Add Volume", () -> {
            vols.add(createDefaultVolumeJson());
            int newIdx = vols.size() - 1;
            this.editorContext.commit("Add Volume #" + (newIdx + 1));
            this.editorContext.navigateToPath("volumes/" + newIdx);
        });
    }

    private void populateVolumeNode(int volIdx, InspectorFormView view) {
        JsonObject vol = getVolumeObj(volIdx);
        if (vol == null) return;

        String shapeId = getNestedType(vol, "shape");
        Optional<NodeEditorSpec> shapeSpec = shapeId.isEmpty() ? Optional.empty() : DesignerRegistry.getSpellFieldShape(Identifier.tryParse(shapeId));
        String title = "Volume #" + (volIdx + 1) + (shapeId.isEmpty() ? " (Topology Only)"
                : " — " + shapeSpec.map(s -> s.displayName().getString()).orElse(DesignStorage.toPascalCase(shortId(shapeId))));

        view.setDocumentation(
                Component.literal(title),
                shapeId,
                shapeSpec.map(NodeEditorSpec::icon).filter(ic -> !ic.isEmpty()).orElse(ICON_VOLUMES),
                shapeSpec.map(NodeEditorSpec::description).orElse(Component.literal("Configure the 3D bounding shape, spatial offset, and topology for this volume. You can also drag its faces and arrows directly in the 3D Editor.")),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        view.section("Bounding Shape");
        List<String> shapeOptions = collectAvailableShapeTypes();
        String currentShapeChoice = shapeId.isEmpty() ? "none" : shapeId;
        view.enumDropdown("vol_shape_type_" + volIdx, "Shape Type",
                "Bounding geometry that defines the active query AABB for this volume.",
                currentShapeChoice, shapeOptions, picked -> {
                    if ("none".equals(picked)) {
                        vol.remove("shape");
                        this.editorContext.commit("Clear Volume Shape");
                    } else {
                        Identifier id = Identifier.tryParse(picked);
                        JsonObject fresh = DesignerRegistry.getSpellFieldShape(id)
                                .map(s -> s.defaultJsonFactory().get())
                                .filter(JsonElement::isJsonObject)
                                .map(JsonElement::getAsJsonObject)
                                .map(JsonObject::deepCopy)
                                .orElseGet(() -> {
                                    JsonObject o = new JsonObject();
                                    o.addProperty("type", picked);
                                    return o;
                                });
                        vol.add("shape", fresh);
                        this.editorContext.commit("Change Shape to " + shortId(picked));
                    }
                });

        if (vol.has("shape") && vol.get("shape").isJsonObject()) {
            JsonObject shapeObj = vol.getAsJsonObject("shape");
            EditorContext scoped = new ScopedEditorContext(this.editorContext, shapeObj);
            if (shapeSpec.isPresent()) {
                shapeSpec.get().editor().accept(scoped, view);
            } else {
                BuiltinDesignerSpecs.populateAutoFallbackInspector(scoped, view, shapeObj);
            }
        }

        // Spatial Offset
        boolean hasOffset = vol.has("offset") && vol.get("offset").isJsonObject();
        view.section("Spatial Offset");
        view.boolToggle("vol_has_offset_" + volIdx, "Custom Offset",
                "Shift this volume relative to the trigger origin in world or entity-local coordinates.",
                hasOffset, "Enabled", "Disabled (Centered)", enabled -> {
                    if (enabled) {
                        JsonObject off = new JsonObject();
                        off.addProperty("x", 0.0);
                        off.addProperty("y", 0.0);
                        off.addProperty("z", 0.0);
                        vol.add("offset", off);
                        this.editorContext.commit("Enable Volume Offset");
                    } else {
                        vol.remove("offset");
                        this.editorContext.commit("Disable Volume Offset");
                    }
                });
        if (hasOffset) {
            view.spatialVector(vol, "offset", "Offset Vector",
                    "Combine global X/Y/Z with caster-local forward/up/right offsets.");
        }

        // Topology Quick Access
        boolean hasTopo = vol.has("topology") && vol.get("topology").isJsonObject();
        view.section("Distance Topology");
        view.boolToggle("vol_has_topo_" + volIdx, "Distance Falloff",
                "Attach a FieldTopology to evaluate radial or axial distance intensity within this volume.",
                hasTopo, "Enabled", "Disabled (Uniform 1.0)", enabled -> {
                    if (enabled) {
                        vol.add("topology", createDefaultVolumeJson().get("topology").deepCopy());
                        this.editorContext.commit("Enable Volume Topology");
                    } else {
                        vol.remove("topology");
                        this.editorContext.commit("Disable Volume Topology");
                    }
                });
        if (hasTopo) {
            view.actionButton("Topology Settings",
                    "Edit Topology (" + summarizeTopology(vol.getAsJsonObject("topology")) + ") →",
                    "Configure origin range, distance metric, falloff curves, and cylindrical axis.",
                    () -> this.editorContext.navigateToPath("volumes/" + volIdx + "/topology"));
        }
    }

    private void populateTopologyNode(int volIdx, InspectorFormView view) {
        JsonObject vol = getVolumeObj(volIdx);
        if (vol == null) return;

        boolean hasTopo = vol.has("topology") && vol.get("topology").isJsonObject();
        view.setDocumentation(
                Component.literal("Volume #" + (volIdx + 1) + " — Topology"),
                "",
                hasTopo ? ICON_TOPOLOGY : ICON_TOPOLOGY_OFF,
                Component.literal("Controls spatial distance falloff (0.0 to 1.0) inside the volume, supporting spherical or cylindrical axes, Euclidean/Manhattan metrics, and custom scaling curves."),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        view.section("Topology Status");
        view.boolToggle("topo_enabled_" + volIdx, "Topology Enabled",
                "When disabled, all targets inside the volume receive uniform intensity 1.0.",
                hasTopo, "Enabled", "Disabled", enabled -> {
                    if (enabled) {
                        vol.add("topology", createDefaultVolumeJson().get("topology").deepCopy());
                        this.editorContext.commit("Enable Topology");
                    } else {
                        vol.remove("topology");
                        this.editorContext.commit("Disable Topology");
                    }
                });
        if (!hasTopo) return;

        JsonObject topo = vol.getAsJsonObject("topology");

        view.section("Origin & Distance Metric");
        view.levelBasedValue(topo, "origin_range", "Origin Range",
                "Maximum spherical evaluation radius from the topology origin in blocks.", 4.0);
        view.enumDropdown(topo, "metric", "Distance Metric",
                "Euclidean produces smooth spheres/cylinders; Manhattan produces diamonds/octahedra.",
                DISTANCE_METRICS, "euclidean");

        // Origin Scaling Function
        populateScalingSubsection(topo, "origin_scaling", "Origin Falloff Curve", "topo_orig_scale_" + volIdx, view);

        // Origin Offset
        boolean hasOrigOff = topo.has("origin_offset") && topo.get("origin_offset").isJsonObject();
        view.section("Origin Offset");
        view.boolToggle("topo_has_orig_off_" + volIdx, "Offset Topology Origin",
                "Shift the falloff epicenter independently from the volume's bounding box center.",
                hasOrigOff, "Enabled", "Centered on Volume", enabled -> {
                    if (enabled) {
                        JsonObject o = new JsonObject();
                        o.addProperty("x", 0.0);
                        o.addProperty("y", 0.0);
                        o.addProperty("z", 0.0);
                        topo.add("origin_offset", o);
                        this.editorContext.commit("Enable Topology Origin Offset");
                    } else {
                        topo.remove("origin_offset");
                        this.editorContext.commit("Disable Topology Origin Offset");
                    }
                });
        if (hasOrigOff) {
            view.spatialVector(topo, "origin_offset", "Origin Offset Vector",
                    "You can also drag the RGB arrows in the 3D Editor while Topology is selected.");
        }

        // Cylindrical / Axial Topology
        boolean hasAxis = topo.has("axis") && topo.get("axis").isJsonObject();
        view.section("Cylindrical / Axial Topology");
        view.boolToggle("topo_has_axis_" + volIdx, "Custom Axis",
                "Enable an explicit axis vector to evaluate cylindrical/beam axial & radial ranges.",
                hasAxis, "Enabled (Cylindrical)", "Disabled (Spherical)", enabled -> {
                    if (enabled) {
                        JsonObject ax = new JsonObject();
                        ax.addProperty("x", 0.0);
                        ax.addProperty("y", 1.0);
                        ax.addProperty("z", 0.0);
                        topo.add("axis", ax);
                        if (!topo.has("axial_range")) topo.addProperty("axial_range", 3.0);
                        if (!topo.has("radial_range")) topo.addProperty("radial_range", 4.0);
                        this.editorContext.commit("Enable Topology Axis");
                    } else {
                        topo.remove("axis");
                        topo.remove("axial_range");
                        topo.remove("radial_range");
                        this.editorContext.commit("Disable Topology Axis");
                    }
                });
        if (hasAxis) {
            view.spatialVector(topo, "axis", "Axis Direction Vector",
                    "Direction of the cylinder/beam axis (default vertical Y = 1).");
            view.levelBasedValue(topo, "axial_range", "Axial Range",
                    "Half-length along the axis vector in blocks.", 3.0);
            view.levelBasedValue(topo, "radial_range", "Radial Range",
                    "Radius perpendicular to the axis vector in blocks.", 4.0);
            populateScalingSubsection(topo, "axial_scaling", "Axial Falloff Curve", "topo_axial_scale_" + volIdx, view);
            populateScalingSubsection(topo, "radial_scaling", "Radial Falloff Curve", "topo_radial_scale_" + volIdx, view);
        }
    }

    private void populateScalingSubsection(JsonObject topo, String jsonKey, String sectionTitle, String fieldId, InspectorFormView view) {
        view.section(sectionTitle);
        String currentType = getNestedType(topo, jsonKey);
        if (currentType.isEmpty()) currentType = Constants.MOD_ID + ":constant";

        List<String> scalingTypes = collectAvailableScalingTypes();
        view.enumDropdown(fieldId, "Scaling Function",
                "Mathematical curve mapping normalized distance (0..1) to effect intensity.",
                currentType, scalingTypes, picked -> {
                    Identifier id = Identifier.tryParse(picked);
                    JsonObject fresh = DesignerRegistry.getScalingFunction(id)
                            .map(s -> s.defaultJsonFactory().get())
                            .filter(JsonElement::isJsonObject)
                            .map(JsonElement::getAsJsonObject)
                            .map(JsonObject::deepCopy)
                            .orElseGet(() -> {
                                JsonObject o = new JsonObject();
                                o.addProperty("type", picked);
                                return o;
                            });
                    topo.add(jsonKey, fresh);
                    this.editorContext.commit("Change " + sectionTitle + " to " + shortId(picked));
                });

        if (topo.has(jsonKey) && topo.get(jsonKey).isJsonObject()) {
            JsonObject scaleObj = topo.getAsJsonObject(jsonKey);
            String st = getStr(scaleObj, "type", currentType);
            Optional<NodeEditorSpec> spec = DesignerRegistry.getScalingFunction(Identifier.tryParse(st));
            EditorContext scoped = new ScopedEditorContext(this.editorContext, scaleObj);
            if (spec.isPresent()) {
                spec.get().editor().accept(scoped, view);
            } else {
                BuiltinDesignerSpecs.populateAutoFallbackInspector(scoped, view, scaleObj);
            }
        }
    }

    private void populateEffectsRoot(InspectorFormView view) {
        view.setDocumentation(
                Component.literal("Effects"),
                "",
                ICON_EFFECTS,
                Component.literal("Spell Field effects are grouped by execution target: entities inside the volume, blocks inside the volume, volume-wide hazards, and visual/audio feedback."),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        List<ChildNodeSpec> cards = new ArrayList<>();
        for (SpellFieldTarget target : SpellFieldTarget.values()) {
            JsonArray arr = getEffectArray(target, false);
            int count = arr != null ? arr.size() : 0;
            String catPath = "effects/" + target.name().toLowerCase(Locale.ROOT);
            cards.add(ChildNodeSpec.builder(target.name(), target.label() + " Effects")
                    .badge(count > 0 ? count + "" : "0")
                    .summary(describeTargetCategory(target))
                    .icon(iconForTarget(target))
                    .onSelect(() -> this.editorContext.navigateToPath(catPath))
                    .build());
        }
        view.childCardList("Effect Categories", cards, "", null);
    }

    private void populateEffectCategoryNode(SpellFieldTarget target, InspectorFormView view) {
        view.setDocumentation(
                Component.literal(target.label() + " Effects"),
                target.jsonField(),
                iconForTarget(target),
                Component.literal(describeTargetCategory(target)),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        JsonArray arr = getEffectArray(target, true);
        String catPath = "effects/" + target.name().toLowerCase(Locale.ROOT);
        List<ChildNodeSpec> cards = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            if (!arr.get(i).isJsonObject()) continue;
            final int idx = i;
            JsonObject obj = arr.get(i).getAsJsonObject();
            String typeId = getStr(obj, "type", "");
            Optional<SpellFieldEffectRegistration> reg = DesignerRegistry.getSpellFieldEffect(Identifier.tryParse(typeId));
            String title = reg.map(r -> r.spec().displayName().getString())
                    .orElseGet(() -> typeId.isEmpty() ? "Effect" : DesignStorage.toPascalCase(shortId(typeId)));
            String summary = reg.map(r -> r.spec().summaryFormatter().apply(obj)).filter(s -> !s.isEmpty()).orElse(typeId);
            EditorIcon icon = reg.map(r -> r.spec().icon()).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);

            cards.add(ChildNodeSpec.builder("eff_" + idx, title)
                    .badge("#" + (idx + 1))
                    .summary(summary)
                    .icon(icon)
                    .onSelect(() -> this.editorContext.navigateToPath(catPath + "/" + idx))
                    .onMoveUp(idx > 0 ? () -> {
                        swapJsonArray(arr, idx, idx - 1);
                        this.editorContext.commit("Reorder Effect");
                    } : null)
                    .onMoveDown(idx < arr.size() - 1 ? () -> {
                        swapJsonArray(arr, idx, idx + 1);
                        this.editorContext.commit("Reorder Effect");
                    } : null)
                    .onDuplicate(() -> duplicateEffect(target, idx))
                    .onDelete(() -> deleteEffect(target, idx))
                    .build());
        }

        view.childCardList(target.label() + " Effects", cards, "+ Add Effect",
                () -> openAddEffectPicker(target));
    }

    private void populateEffectItemNode(SpellFieldTarget target, int effIdx, InspectorFormView view, EditorContext ctx) {
        JsonObject effObj = getEffectObj(target, effIdx);
        if (effObj == null) return;

        String typeId = getStr(effObj, "type", "");
        Optional<SpellFieldEffectRegistration> reg = DesignerRegistry.getSpellFieldEffect(Identifier.tryParse(typeId));
        Component title = reg.map(r -> r.spec().displayName())
                .orElse(Component.literal(typeId.isEmpty() ? "Effect #" + (effIdx + 1) : DesignStorage.toPascalCase(shortId(typeId))));
        Component desc = reg.map(r -> r.spec().description())
                .orElse(Component.literal("Modded or custom Spell Field effect. Fields below are auto-inferred; use JSON mode for arbitrary nested properties."));
        EditorIcon icon = reg.map(r -> r.spec().icon()).filter(ic -> !ic.isEmpty()).orElse(ICON_MODDED);

        view.setDocumentation(
                title,
                typeId,
                icon,
                desc,
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        view.section("Effect Type");
        List<String> availableTypes = collectAvailableEffectTypes(target);
        view.enumDropdown("sf_eff_type_" + target.name() + "_" + effIdx, "Type",
                "Switch this entry's Spell Field effect type.",
                typeId, availableTypes, picked -> {
                    JsonObject replacement = createDefaultEffectJson(picked);
                    JsonArray arr = getEffectArray(target, true);
                    if (effIdx >= 0 && effIdx < arr.size()) {
                        arr.set(effIdx, replacement);
                        this.editorContext.commit("Change Effect to " + shortId(picked));
                    }
                });

        view.section("Parameters");
        if (reg.isPresent()) {
            reg.get().spec().editor().accept(ctx, view);
        } else {
            BuiltinDesignerSpecs.populateAutoFallbackInspector(ctx, view, effObj);
        }
    }

    private void populateAnchorRoot(InspectorFormView view) {
        boolean anchorOn = isAnchorMode();
        view.setDocumentation(
                Component.literal("Anchor"),
                anchorOn ? TYPE_ANCHOR : TYPE_SPELL_FIELD,
                ICON_ANCHOR,
                Component.literal("Choose whether this Spell Field executes once instantaneously upon trigger, or spawns a persistent world Anchor entity that pulses over time."),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        view.section("Execution Mode");
        view.boolToggle("anchor_mode_toggle", "Persistent Anchor",
                "Wraps the Spell Field inside a SummonSpellFieldAnchorEffect entity with timed pulsing and custom visuals.",
                anchorOn, "Persistent Anchor", "Instant Spell Field", this::setAnchorMode);

        if (!anchorOn) {
            view.infoBox("Instant Spell Fields execute immediately for one tick when triggered, with zero entity overhead.", ValidationSeverity.INFO);
            return;
        }

        view.section("Anchor Timing (Ticks, 20t = 1s)");
        view.levelBasedValue(this.draftRoot, SummonSpellFieldAnchorEffect.DURATION, "Duration",
                "Total lifespan of the anchor entity in ticks.", 100.0);
        view.levelBasedValue(this.draftRoot, SummonSpellFieldAnchorEffect.TICK_RATE, "Tick Rate",
                "Interval in ticks between successive Spell Field evaluations.", 10.0);
        view.levelBasedValue(this.draftRoot, SummonSpellFieldAnchorEffect.ACTIVATION_DELAY, "Activation Delay",
                "Initial warm-up delay in ticks before the first evaluation.", 0.0);
        view.levelBasedValue(this.draftRoot, SummonSpellFieldAnchorEffect.ACTIVE_PHASE, "Active Phase",
                "Length of each active duty-cycle burst (0 = continuous).", 0.0);
        view.levelBasedValue(this.draftRoot, SummonSpellFieldAnchorEffect.REST_PHASE, "Rest Phase",
                "Dormant cooldown between active duty-cycle bursts.", 0.0);

        view.section("Placement & Visuals");
        view.boolToggle(this.draftRoot, SummonSpellFieldAnchorEffect.USE_ORIGIN, "Spawn at Trigger Origin",
                "When enabled, spawns at the trigger's origin coordinates instead of the target entity's feet.", false);
        view.actionButton("Anchor Visuals",
                "Configure Sprite / 3D Model →",
                "Set billboard sprite texture, animated frames, tint, or a custom AnchorRendererRegistry model.",
                () -> this.editorContext.navigateToPath("anchor/visuals"));
    }

    private void populateAnchorVisualsNode(InspectorFormView view) {
        if (!isAnchorMode()) {
            this.editorContext.navigateToPath("anchor");
            return;
        }

        boolean hasVisuals = this.draftRoot.has("visual_config") && this.draftRoot.get("visual_config").isJsonObject();
        view.setDocumentation(
                Component.literal("Anchor Visuals"),
                "visual_config",
                ICON_VISUALS,
                Component.literal("Controls how the persistent Spell Field Anchor renders in-world: either an animated billboarded sprite sheet or a custom registered 3D AnchorModelRenderer."),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );

        view.section("Visual Configuration");
        view.boolToggle("anchor_vis_enabled", "Enable Visuals",
                "When disabled, the anchor entity is invisible (relying only on visual effects).",
                hasVisuals, "Enabled", "Disabled (Invisible)", enabled -> {
                    if (enabled) {
                        JsonObject vc = new JsonObject();
                        vc.addProperty("texture", "minecraft:textures/item/ender_eye.png");
                        vc.addProperty("scale", 1.0);
                        vc.addProperty("frame_count", 1);
                        vc.addProperty("ticks_per_frame", 2);
                        vc.addProperty("tint", 0xFFFFFF);
                        this.draftRoot.add("visual_config", vc);
                        this.editorContext.commit("Enable Anchor Visuals");
                    } else {
                        this.draftRoot.remove("visual_config");
                        this.editorContext.commit("Disable Anchor Visuals");
                    }
                });
        if (!hasVisuals) return;

        JsonObject vc = this.draftRoot.getAsJsonObject("visual_config");

        view.section("Sprite & Custom Model");
        String curTexture = getStr(vc, "texture", "");
        view.textField("anchor_vis_tex", "Sprite Texture ID",
                "Vertical sprite-sheet texture identifier (leave blank to omit).",
                curTexture, "minecraft:textures/item/ender_eye.png", 128, null, val -> {
                    String trimmed = val != null ? val.trim() : "";
                    if (trimmed.isEmpty()) vc.remove("texture");
                    else vc.addProperty("texture", trimmed);
                    this.editorContext.commitLive("anchor_vis_tex", "Edit Anchor Texture", false);
                });

        List<DesignerSuggestion> modelSuggestions = AnchorRendererRegistry.getRegisteredIds().stream()
                .sorted(Comparator.comparing(Identifier::toString))
                .map(id -> DesignerSuggestion.entry(id.toString(), id.toString(), "Registered custom 3D AnchorModelRenderer", "Models", ICON_VISUALS, 0))
                .toList();
        String curModel = getStr(vc, "model_id", "");
        view.textField("anchor_vis_model", "Custom Model ID",
                "Optional AnchorRendererRegistry ID overriding the default billboard quad.",
                curModel, "modid:model_name (optional)", 128, () -> modelSuggestions, val -> {
                    String trimmed = val != null ? val.trim() : "";
                    if (trimmed.isEmpty()) vc.remove("model_id");
                    else vc.addProperty("model_id", trimmed);
                    this.editorContext.commitLive("anchor_vis_model", "Edit Anchor Model ID", false);
                });

        view.section("Animation & Appearance");
        view.numberField(vc, "scale", "Visual Scale",
                "Scale multiplier applied to the billboard quad or model.", 0.05, 16.0, 1.0);
        view.boundedInt(vc, "frame_count", "Sprite Frames",
                "Number of vertical animation frames in the sprite sheet.", 1, 32, 1, 256, 1);
        view.boundedInt(vc, "ticks_per_frame", "Ticks / Frame",
                "Client ticks displayed per animation frame.", 1, 40, 1, 200, 2);

        int tintInt = vc.has("tint") && vc.get("tint").isJsonPrimitive() ? vc.get("tint").getAsInt() : 0xFFFFFF;
        String tintHex = String.format(Locale.ROOT, "%06X", tintInt & 0xFFFFFF);
        view.textField("anchor_vis_tint", "Hex RGB Tint",
                "24-bit RGB hexadecimal tint color (e.g. FFFFFF = white, 55DDFF = cyan).",
                tintHex, "FFFFFF", 8, null, val -> {
                    vc.addProperty("tint", parseHexTint(val));
                    this.editorContext.commitLive("anchor_vis_tint", "Edit Anchor Tint", false);
                });
    }

    private void populateExportRoot(InspectorFormView view) {
        view.setDocumentation(
                Component.literal("Export"),
                this.targetId.toString(),
                ICON_EXPORT,
                Component.literal("Inspect or directly edit the full Codec-validated Spell Field JSON, or generate a ready-to-paste Java Datagen class."),
                this.codecError != null ? ValidationSeverity.ERROR : null,
                this.codecError != null ? Component.literal(this.codecError) : null
        );
        List<ChildNodeSpec> cards = List.of(
                ChildNodeSpec.builder("raw_json", "Raw JSON")
                        .summary("Live editable Spell Field / Anchor JSON")
                        .icon(ICON_RAW_JSON)
                        .onSelect(() -> this.editorContext.navigateToPath("export/raw_json"))
                        .build(),
                ChildNodeSpec.builder("java", "Java Datagen")
                        .summary("Auto-generated Enchantment Core Java builder class")
                        .icon(ICON_JAVA)
                        .onSelect(() -> this.editorContext.navigateToPath("export/java"))
                        .build()
        );
        view.childCardList("Source Views", cards, "", null);
        view.section("Quick Export");
        view.actionButton("Spell Field JSON", "Save Spell Field JSON",
                "Write this Spell Field JSON to the exports spell_fields directory.", this::saveSpellFieldJson);
        view.actionButton("Java Builder", "Export Java Datagen",
                "Write a Java Datagen builder class to the exports directory.", this::exportJavaDatagen);
    }

    // -------------------------------------------------------------------------
    // Custom Detail Pane (Wide 3-Pane Mode, Standard 3D Mode, Node JSON & Export)
    // -------------------------------------------------------------------------

    private boolean isExportCodeNodeSelected() {
        if (!this.drillDownStack.isEmpty() || this.outlineTree == null) return false;
        OutlineNode sel = this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath());
        return sel != null && (sel.payload() instanceof NodePayload.RawJsonNode || sel.payload() instanceof NodePayload.JavaDatagenNode);
    }

    private boolean isNodeJsonModeActive() {
        if (!this.drillDownStack.isEmpty() || isExportCodeNodeSelected()) return false;
        OutlineNode sel = this.outlineTree != null ? this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath()) : null;
        if (sel != null && sel.payload() instanceof NodePayload.ExportRoot) return false;
        return this.viewMode == ViewMode.JSON;
    }

    private boolean isStandard3DModeActive() {
        if (isEffectiveWideMode() || !this.drillDownStack.isEmpty() || isExportCodeNodeSelected()) return false;
        OutlineNode sel = this.outlineTree != null ? this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath()) : null;
        if (sel != null && sel.payload() instanceof NodePayload.ExportRoot) return false;
        return this.viewMode == ViewMode.VIEW_3D;
    }

    private boolean isCodeAreaVisible() {
        return isExportCodeNodeSelected() || isNodeJsonModeActive();
    }

    private boolean isInspectorVisible() {
        if (isEffectiveWideMode()) {
            return !isCodeAreaVisible();
        }
        return !usesCustomDetailPane();
    }

    @Override
    protected boolean usesCustomDetailPane() {
        return isEffectiveWideMode() || isStandard3DModeActive() || isCodeAreaVisible();
    }

    private int computeCustomHeaderHeight() {
        OutlineNode sel = this.outlineTree != null ? this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath()) : null;
        boolean hasParent = sel != null && this.outlineTree.findAncestorChain(sel.path()).size() > 1;
        return 8 + 18 + (hasParent ? 14 : 0) + 6;
    }

    @Override
    protected void renderCustomDetailPane(GuiGraphicsExtractor gui, int x, int y, int w, int h, int mouseX, int mouseY, float partialTick) {
        updateSubPaneBounds();
        this.paneButtons.clear();
        this.paneCrumbs.clear();

        if (isEffectiveWideMode()) {
            // Left column of right area: InspectorFormView OR CodeTextArea (Export / Node JSON)
            if (isCodeAreaVisible()) {
                renderCodeSubPane(gui, this.centerPaneX, y, this.centerPaneW, h, mouseX, mouseY, partialTick);
            } else {
                this.inspectorView.render(gui, mouseX, mouseY, partialTick);
            }

            // Crisp vertical divider between Center Pane and 3D Viewport
            int divX = this.centerPaneX + this.centerPaneW + 3;
            gui.fill(divX, y + 6, divX + 1, y + h - 6, DesignerTheme.CO_DIVIDER_COLOR);

            // Right column: Always-live Interactive 3D Editor Viewport
            if (this.viewport != null) {
                this.viewport.render(gui, mouseX, mouseY, partialTick);
            }
            return;
        }

        // Standard Mode custom panes: either 3D Editor or Code Editor (Node JSON / Export Raw JSON / Export Java)
        if (isStandard3DModeActive()) {
            renderCustomPaneHeader(gui, x, y, w, false, false, true, mouseX, mouseY);
            if (this.viewport != null) {
                this.viewport.render(gui, mouseX, mouseY, partialTick);
            }
        } else if (isCodeAreaVisible()) {
            renderCodeSubPane(gui, x, y, w, h, mouseX, mouseY, partialTick);
        }
    }

    private void renderCodeSubPane(GuiGraphicsExtractor gui, int x, int y, int w, int h, int mouseX, int mouseY, float partialTick) {
        OutlineNode sel = this.outlineTree != null ? this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath()) : null;
        boolean isExportJson = sel != null && sel.payload() instanceof NodePayload.RawJsonNode;
        boolean isExportJava = sel != null && sel.payload() instanceof NodePayload.JavaDatagenNode;
        boolean isNodeJson = !isExportJson && !isExportJava;

        int headerH = renderCustomPaneHeader(gui, x, y, w, isExportJson || isNodeJson, isExportJava, false, mouseX, mouseY);
        int areaX = x + 8;
        int areaY = y + headerH;
        int areaW = Math.max(80, w - 16);
        int areaH = Math.max(60, h - headerH - 8);

        ensureCodeAreaSynced(sel, isExportJson, isExportJava, isNodeJson, areaX, areaY, areaW, areaH);
        if (this.codeArea != null) {
            this.codeArea.extractRenderState(gui, mouseX, mouseY, partialTick);
        }
    }

    private int renderCustomPaneHeader(GuiGraphicsExtractor gui, int x, int y, int w,
                                       boolean isEditableJson, boolean isJava, boolean is3DView,
                                       int mouseX, int mouseY) {
        int innerLeft = x + 8;
        int innerRight = x + w - 8;
        int titleY = y + 8;

        OutlineNode sel = this.outlineTree != null ? this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath()) : null;
        List<OutlineNode> chain = sel != null ? this.outlineTree.findAncestorChain(sel.path()) : List.of();
        boolean isRoot = chain.size() == 1;

        int rightX = innerRight;
        if (is3DView) {
            int mw = Math.max(60, this.font.width(this.viewMode.label) + 12);
            rightX -= mw;
            this.paneButtons.add(new PaneBtnRect(rightX, titleY, mw, 18, this.viewMode.label, this.viewMode.tooltip, false, this::cycleViewMode));
        } else if (isJava) {
            rightX -= 50;
            this.paneButtons.add(new PaneBtnRect(rightX, titleY, 50, 18, "Export", "Write Java Datagen file to disk", false, this::exportJavaDatagen));
            rightX -= 3;
            rightX -= 42;
            this.paneButtons.add(new PaneBtnRect(rightX, titleY, 42, 18, "Copy", "Copy Java Datagen to clipboard", false, this::copyJavaToClipboard));
        } else if (isEditableJson) {
            boolean isFullExport = sel != null && sel.payload() instanceof NodePayload.RawJsonNode;
            if (!isFullExport) {
                boolean effWide = isEffectiveWideMode();
                String switchLbl = effWide ? "Form" : this.viewMode.label;
                String switchTip = effWide ? "Return to Curated Form editor" : this.viewMode.tooltip;
                int mw = Math.max(46, this.font.width(switchLbl) + 12);
                rightX -= mw;
                this.paneButtons.add(new PaneBtnRect(rightX, titleY, mw, 18, switchLbl, switchTip, false,
                        effWide ? () -> { this.viewMode = ViewMode.FORM; invalidateCodeArea(); } : this::cycleViewMode));
                rightX -= 3;
            } else {
                rightX -= 46;
                this.paneButtons.add(new PaneBtnRect(rightX, titleY, 46, 18, "Save", "Save Spell Field JSON to disk", false, this::saveSpellFieldJson));
                rightX -= 3;
                rightX -= 42;
                this.paneButtons.add(new PaneBtnRect(rightX, titleY, 42, 18, "Copy", "Copy JSON to clipboard", false, this::copyJsonToClipboard));
                rightX -= 3;
            }
            rightX -= 46;
            this.paneButtons.add(new PaneBtnRect(rightX, titleY, 46, 18, "Apply", "Parse & apply JSON changes", false, this::applyCodeAreaJson));
        }

        // Draw buttons (visual left-to-right order matches reverse of right-to-left insertion)
        PaneBtnRect focusedBtn = getFocusedPaneButton();
        for (PaneBtnRect btn : this.paneButtons) {
            boolean hover = DesignerTheme.hitTest(mouseX, mouseY, btn.x(), btn.y(), btn.w(), btn.h());
            boolean focused = focusedBtn != null && btn.x() == focusedBtn.x() && btn.y() == focusedBtn.y() && btn.label().equals(focusedBtn.label());
            DesignerTheme.drawVanillaButton(gui, btn.x(), btn.y(), btn.w(), btn.h(), true, hover || focused);
            if (focused) {
                gui.outline(btn.x() - 1, btn.y() - 1, btn.w() + 2, btn.h() + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            gui.centeredText(this.font, btn.label(), btn.x() + btn.w() / 2, btn.y() + 5, 0xFFFFFFFF);
        }

        // Row 1: Left-aligned bold title
        String titleStr = sel != null ? sel.label() : "Spell Field";
        int titleRight = Math.max(innerLeft + 24, rightX - 6);
        int titleColor = isRoot ? DesignerTheme.SECTION_HEADER_TEXT : 0xFFFFFFFF;
        Component titleComp = Component.literal(titleStr).withStyle(ChatFormatting.BOLD);
        DesignerTheme.drawMarqueeText(gui, this.font, titleComp, innerLeft, titleY + 5, titleRight, titleY + 15, titleColor, false, true);

        // Row 2: Clickable parent breadcrumbs (if not a root node)
        int dividerY;
        if (chain.size() > 1) {
            int subY = titleY + 18 + 2;
            int cx = innerLeft;
            for (int i = 0; i < chain.size() - 1; i++) {
                OutlineNode anc = chain.get(i);
                String lbl = anc.label();
                int cw = this.font.width(lbl);
                if (cx + cw > innerRight) break;
                int crumbIndex = this.paneCrumbs.size();
                boolean hover = DesignerTheme.hitTest(mouseX, mouseY, cx - 1, subY - 1, cw + 2, 11);
                boolean focused = this.focusRegion == FocusRegion.DETAIL
                        && this.detailSubFocus == DetailSubFocus.PANE_CRUMB
                        && this.detailSubIndex == crumbIndex;
                if (hover || focused) {
                    gui.text(this.font, Component.literal(lbl).withStyle(ChatFormatting.UNDERLINE), cx, subY, 0xFFFFFFFF, true);
                } else {
                    gui.text(this.font, lbl, cx, subY, 0xFFAAAAAA, true);
                }
                if (focused) {
                    gui.outline(cx - 2, subY - 2, cw + 4, 13, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                }
                String ancPath = anc.path();
                this.paneCrumbs.add(new CrumbHitRect(cx - 1, subY - 1, cw + 2, 11, lbl, () -> this.editorContext.navigateToPath(ancPath)));
                cx += cw;
                if (i < chain.size() - 2) {
                    String sep = " › ";
                    gui.text(this.font, sep, cx, subY, 0xFF777777, false);
                    cx += this.font.width(sep);
                }
            }
            dividerY = y + 8 + 18 + 14 + 2;
        } else {
            dividerY = y + 8 + 18 + 2;
        }

        gui.fill(innerLeft, dividerY, innerRight, dividerY + 1, DesignerTheme.CO_DIVIDER_COLOR);
        return (dividerY + 4) - y;
    }

    private void invalidateCodeArea() {
        this.codeAreaKey = "";
    }

    private void ensureCodeAreaSynced(OutlineNode sel, boolean isExportJson, boolean isExportJava, boolean isNodeJson,
                                      int areaX, int areaY, int areaW, int areaH) {
        String key = (isExportJava ? "java" : isExportJson ? "full_json" : "node_json:" + (sel != null ? sel.path() : ""))
                + "@" + areaX + "," + areaY + "," + areaW + "," + areaH;
        if (this.codeArea != null && key.equals(this.codeAreaKey)) return;

        this.codeAreaKey = key;
        this.codeArea = new CodeTextArea(this.font, areaX, areaY, areaW, areaH,
                Component.literal(isExportJava ? "Java Datagen" : "JSON"), isExportJava);
        if (isExportJava) {
            EnchantmentEntityEffect eff = this.cachedDecodedEffect != null ? this.cachedDecodedEffect : createDefaultEffect();
            String java = JavaDatagenEmitter.emitSpellFieldClass(this.targetId, eff, this.editorContext.registryAccess());
            this.codeArea.setText(java);
        } else {
            JsonElement targetEl = isExportJson ? this.draftRoot : getSelectedNodeElement(sel);
            String pretty = DesignStorage.GSON.toJson(targetEl != null ? targetEl : this.draftRoot);
            this.pendingCodeText = pretty;
            this.codeArea.setText(pretty);
            this.codeArea.setOnChanged(text -> this.pendingCodeText = text);
        }
    }

    private void applyCodeAreaJson() {
        if (this.codeArea == null) return;
        JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(this.pendingCodeText);
        if (parsed == null || !parsed.isJsonObject()) {
            showStatus("Invalid JSON: expected a valid JSON object.", ValidationSeverity.ERROR);
            return;
        }
        OutlineNode sel = this.outlineTree != null ? this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath()) : null;
        boolean isFullExport = sel == null || sel.payload() instanceof NodePayload.RawJsonNode;
        if (isFullExport) {
            JsonObject candidate = parsed.getAsJsonObject();
            RegistryAccess ra = this.editorContext.registryAccess();
            if (ra != null) {
                DataResult<EnchantmentEntityEffect> res = DesignStorage.decodeSpellFieldEffect(candidate, ra);
                if (res.error().isPresent()) {
                    showStatus("Codec Error: " + res.error().get().message(), ValidationSeverity.ERROR);
                    return;
                }
            }
            this.draftRoot = candidate.deepCopy();
            this.editorContext.commit("Apply Raw Spell Field JSON");
            showStatus("Applied Spell Field JSON!", ValidationSeverity.INFO);
        } else {
            replaceSelectedNodeElement(sel, parsed.getAsJsonObject(), "Apply Node JSON");
            if (this.codecError != null) {
                showStatus("Applied (Codec warning: " + this.codecError + ")", ValidationSeverity.WARNING);
            } else {
                showStatus("Applied node JSON!", ValidationSeverity.INFO);
            }
        }
    }

    private void cycleViewMode() {
        this.viewMode = this.viewMode.next();
        invalidateCodeArea();
        updateSubPaneBounds();
        rebuildInspector(false);
    }

    // -------------------------------------------------------------------------
    // Custom Detail Pane Focus Traversal & Narration
    // -------------------------------------------------------------------------

    private List<PaneBtnRect> getVisualPaneButtons() {
        List<PaneBtnRect> out = new ArrayList<>(this.paneButtons);
        out.sort(Comparator.comparingInt(PaneBtnRect::x));
        return out;
    }

    private PaneBtnRect getFocusedPaneButton() {
        if (this.focusRegion != FocusRegion.DETAIL || this.detailSubFocus != DetailSubFocus.PANE_BUTTON) {
            return null;
        }
        List<PaneBtnRect> btns = getVisualPaneButtons();
        if (btns.isEmpty()) return null;
        int idx = Mth.clamp(this.detailSubIndex, 0, btns.size() - 1);
        return btns.get(idx);
    }

    private List<DetailSubFocus> getActiveDetailStages() {
        List<DetailSubFocus> stages = new ArrayList<>();
        if (isEffectiveWideMode()) {
            if (isCodeAreaVisible()) {
                if (!this.paneButtons.isEmpty()) stages.add(DetailSubFocus.PANE_BUTTON);
                if (!this.paneCrumbs.isEmpty()) stages.add(DetailSubFocus.PANE_CRUMB);
                stages.add(DetailSubFocus.CODE_AREA);
            } else {
                stages.add(DetailSubFocus.INSPECTOR);
            }
            stages.add(DetailSubFocus.VIEWPORT);
        } else if (isStandard3DModeActive()) {
            if (!this.paneButtons.isEmpty()) stages.add(DetailSubFocus.PANE_BUTTON);
            if (!this.paneCrumbs.isEmpty()) stages.add(DetailSubFocus.PANE_CRUMB);
            stages.add(DetailSubFocus.VIEWPORT);
        } else if (isCodeAreaVisible()) {
            if (!this.paneButtons.isEmpty()) stages.add(DetailSubFocus.PANE_BUTTON);
            if (!this.paneCrumbs.isEmpty()) stages.add(DetailSubFocus.PANE_CRUMB);
            stages.add(DetailSubFocus.CODE_AREA);
        }
        return stages;
    }

    private void clearSubFocusWidgets() {
        if (this.inspectorView != null) this.inspectorView.clearFocus();
        if (this.codeArea != null) this.codeArea.setFocused(false);
        if (this.viewport != null) this.viewport.clearFocus();
    }

    private boolean enterDetailStage(DetailSubFocus stage, boolean fromStart) {
        clearSubFocusWidgets();
        switch (stage) {
            case PANE_BUTTON -> {
                List<PaneBtnRect> btns = getVisualPaneButtons();
                if (btns.isEmpty()) return false;
                this.detailSubFocus = DetailSubFocus.PANE_BUTTON;
                this.detailSubIndex = fromStart ? 0 : btns.size() - 1;
                return true;
            }
            case PANE_CRUMB -> {
                if (this.paneCrumbs.isEmpty()) return false;
                this.detailSubFocus = DetailSubFocus.PANE_CRUMB;
                this.detailSubIndex = fromStart ? 0 : this.paneCrumbs.size() - 1;
                return true;
            }
            case INSPECTOR -> {
                if (this.inspectorView == null || !this.inspectorView.enterFocus(fromStart)) return false;
                this.detailSubFocus = DetailSubFocus.INSPECTOR;
                return true;
            }
            case CODE_AREA -> {
                if (this.codeArea == null) return false;
                this.codeArea.setFocused(true);
                this.detailSubFocus = DetailSubFocus.CODE_AREA;
                return true;
            }
            case VIEWPORT -> {
                if (this.viewport == null || !this.viewport.enterFocus(fromStart)) return false;
                this.detailSubFocus = DetailSubFocus.VIEWPORT;
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    protected void clearCustomDetailFocus() {
        this.detailSubFocus = DetailSubFocus.NONE;
        this.detailSubIndex = 0;
        clearSubFocusWidgets();
    }

    @Override
    protected boolean enterCustomDetailFocus(boolean fromStart) {
        List<DetailSubFocus> stages = getActiveDetailStages();
        if (stages.isEmpty()) return false;
        int startIdx = fromStart ? 0 : stages.size() - 1;
        int step = fromStart ? 1 : -1;
        for (int i = startIdx; i >= 0 && i < stages.size(); i += step) {
            if (enterDetailStage(stages.get(i), fromStart)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean moveCustomDetailFocus(int delta) {
        List<DetailSubFocus> stages = getActiveDetailStages();
        if (stages.isEmpty()) {
            clearCustomDetailFocus();
            return false;
        }
        int curStageIdx = stages.indexOf(this.detailSubFocus);
        if (curStageIdx < 0) {
            boolean entered = enterCustomDetailFocus(delta >= 0);
            if (entered) this.triggerImmediateNarration(true);
            return entered;
        }

        // First try moving within the current stage
        switch (this.detailSubFocus) {
            case PANE_BUTTON -> {
                List<PaneBtnRect> btns = getVisualPaneButtons();
                int next = this.detailSubIndex + delta;
                if (next >= 0 && next < btns.size()) {
                    this.detailSubIndex = next;
                    this.triggerImmediateNarration(true);
                    return true;
                }
            }
            case PANE_CRUMB -> {
                int next = this.detailSubIndex + delta;
                if (next >= 0 && next < this.paneCrumbs.size()) {
                    this.detailSubIndex = next;
                    this.triggerImmediateNarration(true);
                    return true;
                }
            }
            case INSPECTOR -> {
                if (this.inspectorView != null && this.inspectorView.isPaneFocused() && this.inspectorView.moveFocus(delta)) {
                    return true;
                }
            }
            case VIEWPORT -> {
                if (this.viewport != null && this.viewport.isPaneFocused() && this.viewport.moveFocus(delta)) {
                    return true;
                }
            }
            default -> {}
        }

        // Otherwise advance to the next/previous stage
        int step = delta >= 0 ? 1 : -1;
        boolean fromStart = delta >= 0;
        for (int i = curStageIdx + step; i >= 0 && i < stages.size(); i += step) {
            if (enterDetailStage(stages.get(i), fromStart)) {
                this.triggerImmediateNarration(true);
                return true;
            }
        }

        clearCustomDetailFocus();
        return false;
    }

    @Override
    protected void narrateCustomDetailPane(NarrationElementOutput output) {
        switch (this.detailSubFocus) {
            case PANE_BUTTON -> {
                List<PaneBtnRect> btns = getVisualPaneButtons();
                if (!btns.isEmpty()) {
                    int idx = Mth.clamp(this.detailSubIndex, 0, btns.size() - 1);
                    PaneBtnRect btn = btns.get(idx);
                    output.add(NarratedElementType.TITLE, Component.literal(btn.label() + ", button"));
                    output.add(NarratedElementType.POSITION, Component.literal((idx + 1) + " of " + btns.size() + " in detail toolbar"));
                    if (!btn.tooltip().isEmpty()) {
                        output.add(NarratedElementType.HINT, Component.literal(btn.tooltip()));
                    }
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to activate, Tab to move"));
                }
            }
            case PANE_CRUMB -> {
                if (!this.paneCrumbs.isEmpty()) {
                    int idx = Mth.clamp(this.detailSubIndex, 0, this.paneCrumbs.size() - 1);
                    CrumbHitRect cr = this.paneCrumbs.get(idx);
                    output.add(NarratedElementType.TITLE, Component.literal("Breadcrumb " + cr.label() + ", link"));
                    output.add(NarratedElementType.POSITION, Component.literal((idx + 1) + " of " + this.paneCrumbs.size()));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to navigate up"));
                }
            }
            case INSPECTOR -> {
                if (this.inspectorView != null) this.inspectorView.updateNarration(output);
            }
            case CODE_AREA -> {
                if (this.codeArea != null) this.codeArea.updateNarration(output);
            }
            case VIEWPORT -> {
                if (this.viewport != null) this.viewport.updateNarration(output);
            }
            default -> {}
        }
    }

    // -------------------------------------------------------------------------
    // Custom Detail Pane Input Routing
    // -------------------------------------------------------------------------

    @Override
    protected boolean mouseClickedCustomDetailPane(MouseButtonEvent event, boolean isDoubleClick) {
        double mx = event.x();
        double my = event.y();

        for (int i = 0; i < this.paneCrumbs.size(); i++) {
            CrumbHitRect cr = this.paneCrumbs.get(i);
            if (DesignerTheme.hitTest(mx, my, cr.x(), cr.y(), cr.w(), cr.h())) {
                clearSubFocusWidgets();
                this.detailSubFocus = DetailSubFocus.PANE_CRUMB;
                this.detailSubIndex = i;
                DesignerTheme.playClickSound();
                cr.onClick().run();
                return true;
            }
        }
        List<PaneBtnRect> visualBtns = getVisualPaneButtons();
        for (int i = 0; i < visualBtns.size(); i++) {
            PaneBtnRect btn = visualBtns.get(i);
            if (DesignerTheme.hitTest(mx, my, btn.x(), btn.y(), btn.w(), btn.h())) {
                clearSubFocusWidgets();
                this.detailSubFocus = DetailSubFocus.PANE_BUTTON;
                this.detailSubIndex = i;
                DesignerTheme.playClickSound();
                btn.onClick().run();
                return true;
            }
        }

        if (isEffectiveWideMode()) {
            if (this.viewport != null && this.viewport.isMouseOver(mx, my)) {
                this.inspectorView.clearFocus();
                if (this.codeArea != null) this.codeArea.setFocused(false);
                boolean hit = this.viewport.mouseClicked(event, isDoubleClick);
                if (hit) this.detailSubFocus = DetailSubFocus.VIEWPORT;
                return hit;
            }
            if (isCodeAreaVisible()) {
                if (this.viewport != null) this.viewport.clearFocus();
                boolean hit = this.codeArea != null && this.codeArea.mouseClicked(event, isDoubleClick);
                if (hit) {
                    this.detailSubFocus = DetailSubFocus.CODE_AREA;
                    this.triggerImmediateNarration(true);
                }
                return hit;
            }
            if (this.viewport != null) this.viewport.clearFocus();
            boolean hit = this.inspectorView.mouseClicked(event, isDoubleClick);
            if (hit) this.detailSubFocus = DetailSubFocus.INSPECTOR;
            return hit;
        }

        if (isStandard3DModeActive()) {
            boolean hit = this.viewport != null && this.viewport.mouseClicked(event, isDoubleClick);
            if (hit) this.detailSubFocus = DetailSubFocus.VIEWPORT;
            return hit;
        }
        boolean hit = this.codeArea != null && this.codeArea.mouseClicked(event, isDoubleClick);
        if (hit) {
            this.detailSubFocus = DetailSubFocus.CODE_AREA;
            this.triggerImmediateNarration(true);
        }
        return hit;
    }

    @Override
    protected boolean mouseDraggedCustomDetailPane(MouseButtonEvent event, double dragX, double dragY) {
        if (this.viewport != null && this.viewport.isDragging()) {
            return this.viewport.mouseDragged(event, dragX, dragY);
        }
        if (isEffectiveWideMode()) {
            if (this.viewport != null && this.viewport.mouseDragged(event, dragX, dragY)) {
                return true;
            }
            if (isCodeAreaVisible()) {
                return this.codeArea != null && this.codeArea.mouseDragged(event, dragX, dragY);
            }
            return this.inspectorView.mouseDragged(event, dragX, dragY);
        }
        if (isStandard3DModeActive()) {
            return this.viewport != null && this.viewport.mouseDragged(event, dragX, dragY);
        }
        return this.codeArea != null && this.codeArea.mouseDragged(event, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedCustomDetailPane(MouseButtonEvent event) {
        boolean handled = false;
        if (this.viewport != null && this.viewport.mouseReleased(event)) {
            handled = true;
        }
        if (isEffectiveWideMode()) {
            if (isCodeAreaVisible()) {
                if (this.codeArea != null && this.codeArea.mouseReleased(event)) handled = true;
            } else {
                if (this.inspectorView.mouseReleased(event)) handled = true;
            }
            return handled;
        }
        if (isCodeAreaVisible() && this.codeArea != null && this.codeArea.mouseReleased(event)) {
            handled = true;
        }
        return handled;
    }

    @Override
    protected boolean mouseScrolledCustomDetailPane(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (isEffectiveWideMode()) {
            if (this.viewport != null && this.viewport.isMouseOver(mouseX, mouseY)) {
                return this.viewport.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
            }
            if (isCodeAreaVisible()) {
                return this.codeArea != null && this.codeArea.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
            }
            return this.inspectorView.mouseScrolled(mouseX, mouseY, scrollY);
        }
        if (isStandard3DModeActive()) {
            return this.viewport != null && this.viewport.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        return this.codeArea != null && this.codeArea.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean keyPressedCustomDetailPane(KeyEvent event) {
        int key = event.key();
        switch (this.detailSubFocus) {
            case PANE_BUTTON -> {
                List<PaneBtnRect> btns = getVisualPaneButtons();
                if (!btns.isEmpty()) {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        PaneBtnRect btn = btns.get(Mth.clamp(this.detailSubIndex, 0, btns.size() - 1));
                        DesignerTheme.playClickSound();
                        btn.onClick().run();
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    if (key == InputConstants.KEY_LEFT && this.detailSubIndex > 0) {
                        this.detailSubIndex--;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    if (key == InputConstants.KEY_RIGHT && this.detailSubIndex < btns.size() - 1) {
                        this.detailSubIndex++;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                return false;
            }
            case PANE_CRUMB -> {
                if (!this.paneCrumbs.isEmpty()) {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        CrumbHitRect cr = this.paneCrumbs.get(Mth.clamp(this.detailSubIndex, 0, this.paneCrumbs.size() - 1));
                        DesignerTheme.playClickSound();
                        cr.onClick().run();
                        return true;
                    }
                    if (key == InputConstants.KEY_LEFT && this.detailSubIndex > 0) {
                        this.detailSubIndex--;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    if (key == InputConstants.KEY_RIGHT && this.detailSubIndex < this.paneCrumbs.size() - 1) {
                        this.detailSubIndex++;
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                }
                return false;
            }
            case INSPECTOR -> {
                return this.inspectorView != null && this.inspectorView.keyPressed(event);
            }
            case CODE_AREA -> {
                return this.codeArea != null && this.codeArea.keyPressed(event);
            }
            case VIEWPORT -> {
                return this.viewport != null && this.viewport.keyPressed(event);
            }
            default -> {
                if (isCodeAreaVisible()) {
                    return this.codeArea != null && this.codeArea.keyPressed(event);
                }
                if (isEffectiveWideMode() && this.inspectorView != null) {
                    return this.inspectorView.keyPressed(event);
                }
                return false;
            }
        }
    }

    @Override
    protected boolean charTypedCustomDetailPane(CharacterEvent event) {
        if (this.detailSubFocus == DetailSubFocus.CODE_AREA || (this.detailSubFocus == DetailSubFocus.NONE && isCodeAreaVisible())) {
            return this.codeArea != null && this.codeArea.charTyped(event);
        }
        if (this.detailSubFocus == DetailSubFocus.INSPECTOR || (this.detailSubFocus == DetailSubFocus.NONE && isEffectiveWideMode() && !isCodeAreaVisible())) {
            return this.inspectorView != null && this.inspectorView.charTyped(event);
        }
        return false;
    }

    @Override
    protected void renderCustomDetailPaneTooltip(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        for (PaneBtnRect btn : this.paneButtons) {
            if (!btn.tooltip().isEmpty() && DesignerTheme.hitTest(mouseX, mouseY, btn.x(), btn.y(), btn.w(), btn.h())) {
                gui.setTooltipForNextFrame(this.font, List.of(Component.literal(btn.tooltip())), Optional.empty(), mouseX, mouseY);
                return;
            }
        }
        if (isEffectiveWideMode()) {
            if (this.viewport != null && this.viewport.isMouseOver(mouseX, mouseY)) {
                this.viewport.renderTooltip(gui, mouseX, mouseY);
                return;
            }
            if (!isCodeAreaVisible()) {
                this.inspectorView.renderHoveredTooltip(gui, mouseX, mouseY);
            }
            return;
        }
        if (isStandard3DModeActive() && this.viewport != null && this.viewport.isMouseOver(mouseX, mouseY)) {
            this.viewport.renderTooltip(gui, mouseX, mouseY);
        }
    }

    // -------------------------------------------------------------------------
    // Viewport Sync & 3D Drag Callbacks
    // -------------------------------------------------------------------------

    private void handleViewportLiveMutation() {
        redecodeAndSync(false);
        if (isEffectiveWideMode() && isInspectorVisible()) {
            // Live-sync curated form readouts while dragging in 3D without stealing scroll
            rebuildInspector(false);
        }
        invalidateCodeArea();
    }

    private void handleViewportDragCommit(String actionLabel) {
        this.editorContext.commit(actionLabel);
    }

    private void convertSelectedCubeToCuboid() {
        int volIdx = resolveSelectedVolumeIndex();
        JsonObject vol = getVolumeObj(volIdx);
        if (vol == null || !vol.has("shape") || !vol.get("shape").isJsonObject()) return;
        JsonObject oldShape = vol.getAsJsonObject("shape");
        JsonElement radius = oldShape.has("radius") ? oldShape.get("radius").deepCopy() : new JsonPrimitive(4.0);
        JsonObject cuboid = new JsonObject();
        cuboid.addProperty("type", Constants.MOD_ID + ":cuboid");
        cuboid.add("x_radius", radius.deepCopy());
        cuboid.add("y_radius", radius.deepCopy());
        cuboid.add("z_radius", radius.deepCopy());
        vol.add("shape", cuboid);
        this.editorContext.commit("Convert Cube to Cuboid");
        showStatus("Converted Cube to Cuboid — drag individual faces freely!", ValidationSeverity.INFO);
    }

    private void enableSelectedTopologyAxis() {
        int volIdx = resolveSelectedVolumeIndex();
        JsonObject vol = getVolumeObj(volIdx);
        if (vol == null) return;
        if (!vol.has("topology") || !vol.get("topology").isJsonObject()) {
            vol.add("topology", createDefaultVolumeJson().get("topology").deepCopy());
        }
        JsonObject topo = vol.getAsJsonObject("topology");
        JsonObject axis = new JsonObject();
        axis.addProperty("x", 0.0);
        axis.addProperty("y", 1.0);
        axis.addProperty("z", 0.0);
        topo.add("axis", axis);
        if (!topo.has("axial_range")) {
            topo.addProperty("axial_range", 3.0);
        }
        if (!topo.has("radial_range")) {
            topo.addProperty("radial_range", 4.0);
        }
        this.editorContext.commit("Enable Topology #" + (volIdx + 1) + " Cylindrical Axis");
        showStatus("Enabled cylindrical axis — drag the gold Axis handle to rotate in 3D!", ValidationSeverity.INFO);
    }

    private void redecodeAndSync(boolean updateDirtyOnly) {
        this.dirty = !this.draftRoot.equals(this.baselineRoot);
        if (updateDirtyOnly) return;

        RegistryAccess ra = this.editorContext.registryAccess();
        if (ra == null) ra = resolveStaticRegistryAccess();
        if (ra != null) {
            DataResult<EnchantmentEntityEffect> decoded = DesignStorage.decodeSpellFieldEffect(this.draftRoot, ra);
            if (decoded.result().isPresent()) {
                this.cachedDecodedEffect = decoded.result().get();
                this.codecError = null;
            } else {
                this.codecError = decoded.error().map(DataResult.Error::message).orElse("Invalid Spell Field JSON");
            }
        }
        syncViewportState();
    }

    private void syncViewportState() {
        if (this.viewport == null) return;
        this.viewport.setTargetEffect(this.cachedDecodedEffect);
        this.viewport.setVolumesJson(getVolumesArray(false));
        this.viewport.setSelection(resolveSelectedVolumeIndex(), isTopologySelected());
        this.viewport.setPreviewLevel(this.previewLevel, getActiveMaxLevel());
    }

    private int resolveSelectedVolumeIndex() {
        if (this.outlineTree == null) return 0;
        OutlineNode sel = this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath());
        if (sel != null) {
            if (sel.payload() instanceof NodePayload.VolumeNode vn) return vn.volumeIndex();
            if (sel.payload() instanceof NodePayload.TopologyNode tn) return tn.volumeIndex();
        }
        return 0;
    }

    private boolean isTopologySelected() {
        if (this.outlineTree == null) return false;
        OutlineNode sel = this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath());
        return sel != null && sel.payload() instanceof NodePayload.TopologyNode;
    }

    // -------------------------------------------------------------------------
    // File Menu, Footer & Export Operations
    // -------------------------------------------------------------------------

    @Override
    protected List<ContextMenuPopover.MenuItem> buildFileMenuItems() {
        List<ContextMenuPopover.MenuItem> items = new ArrayList<>();
        String saveShortcut = DesignerShortcuts.label(Config.KEY_QUICK_SAVE);
        if (this.onApplyCallback != null) {
            items.add(ContextMenuPopover.MenuItem.of("Apply to Enchantment", saveShortcut, this::applyToParentAndClose));
            items.add(ContextMenuPopover.MenuItem.sep());
        }
        items.add(ContextMenuPopover.MenuItem.of("Save Spell Field JSON", this.onApplyCallback == null ? saveShortcut : "", this::saveSpellFieldJson));
        items.add(ContextMenuPopover.MenuItem.of("Export Java Datagen", "", this::exportJavaDatagen));
        items.add(ContextMenuPopover.MenuItem.sep());
        items.add(ContextMenuPopover.MenuItem.of("Copy JSON to Clipboard", "", this::copyJsonToClipboard));
        items.add(ContextMenuPopover.MenuItem.of("Copy Java to Clipboard", "", this::copyJavaToClipboard));
        items.add(ContextMenuPopover.MenuItem.sep());
        items.add(ContextMenuPopover.MenuItem.danger("Discard Unsaved Changes", () -> {
            this.draftRoot = this.baselineRoot.deepCopy();
            this.undoHistory.reset(this.draftRoot, getDefaultOutlinePath());
            redecodeAndSync(false);
            refreshOutlineAndInspector(getDefaultOutlinePath(), true);
            showStatus("Reverted all unsaved changes", ValidationSeverity.INFO);
        }));
        return items;
    }

    @Override
    protected List<FooterButtonSpec> buildFooterButtons() {
        if (this.onApplyCallback != null) {
            return List.of(
                    new FooterButtonSpec("Apply & Back", 130, true, this::applyToParentAndClose),
                    new FooterButtonSpec("Cancel", 110, false, this::onClose)
            );
        }
        return List.of(
                new FooterButtonSpec("Save JSON", 130, false, this::saveSpellFieldJson),
                new FooterButtonSpec("Done", 120, true, this::onClose)
        );
    }

    @Override
    protected boolean onQuickSave() {
        if (this.onApplyCallback != null) {
            if (this.cachedDecodedEffect == null || this.codecError != null) {
                showStatus("Fix Codec error before applying: " + this.codecError, ValidationSeverity.ERROR);
                return false;
            }
            this.onApplyCallback.accept(this.cachedDecodedEffect);
            this.baselineRoot = this.draftRoot.deepCopy();
            this.dirty = false;
            return true;
        }
        return saveSpellFieldJsonInternal();
    }

    private void applyToParentAndClose() {
        if (this.cachedDecodedEffect == null || this.codecError != null) {
            showStatus("Cannot apply: " + (this.codecError != null ? this.codecError : "invalid spell field"), ValidationSeverity.ERROR);
            return;
        }
        if (this.onApplyCallback != null) {
            this.onApplyCallback.accept(this.cachedDecodedEffect);
        }
        this.baselineRoot = this.draftRoot.deepCopy();
        this.dirty = false;
        closeImmediately();
    }

    private void saveSpellFieldJson() {
        saveSpellFieldJsonInternal();
    }

    private boolean saveSpellFieldJsonInternal() {
        if (this.codecError != null) {
            showStatus("Cannot save: " + this.codecError, ValidationSeverity.ERROR);
            return false;
        }
        try {
            Path path = DesignStorage.saveJson(DesignStorage.spellFieldPath(this.targetId), this.draftRoot);
            this.baselineRoot = this.draftRoot.deepCopy();
            this.dirty = false;
            showStatus("Saved → " + path.getFileName(), ValidationSeverity.INFO);
            notifyPlayer("Saved Spell Field JSON to " + path);
            return true;
        } catch (Exception e) {
            showStatus("Save failed: " + e.getMessage(), ValidationSeverity.ERROR);
            return false;
        }
    }

    private void exportJavaDatagen() {
        if (this.cachedDecodedEffect == null || this.codecError != null) {
            showStatus("Fix Codec error before exporting Java.", ValidationSeverity.ERROR);
            return;
        }
        try {
            String java = JavaDatagenEmitter.emitSpellFieldClass(this.targetId, this.cachedDecodedEffect, this.editorContext.registryAccess());
            Path path = DesignStorage.saveText(DesignStorage.datagenJavaPath(this.targetId, "SpellField"), java);
            showStatus("Exported Java → " + path.getFileName(), ValidationSeverity.INFO);
            notifyPlayer("Exported Java Datagen to " + path);
        } catch (Exception e) {
            showStatus("Java export failed: " + e.getMessage(), ValidationSeverity.ERROR);
        }
    }

    private void copyJsonToClipboard() {
        Minecraft.getInstance().keyboardHandler.setClipboard(DesignStorage.GSON.toJson(this.draftRoot));
        showStatus("Copied Spell Field JSON to clipboard", ValidationSeverity.INFO);
    }

    private void copyJavaToClipboard() {
        EnchantmentEntityEffect eff = this.cachedDecodedEffect != null ? this.cachedDecodedEffect : createDefaultEffect();
        String java = JavaDatagenEmitter.emitSpellFieldClass(this.targetId, eff, this.editorContext.registryAccess());
        Minecraft.getInstance().keyboardHandler.setClipboard(java);
        showStatus("Copied Java Datagen to clipboard", ValidationSeverity.INFO);
    }

    private static void notifyPlayer(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[Enchantment Core] " + message).withStyle(ChatFormatting.AQUA));
        }
    }

    // -------------------------------------------------------------------------
    // JSON Draft Manipulation Helpers
    // -------------------------------------------------------------------------

    private boolean isAnchorMode() {
        return TYPE_ANCHOR.equals(getStr(this.draftRoot, "type", ""));
    }

    private void setAnchorMode(boolean enableAnchor) {
        if (enableAnchor == isAnchorMode()) return;
        if (enableAnchor) {
            JsonObject sf = this.draftRoot.deepCopy();
            sf.remove("type");
            JsonObject anchor = new JsonObject();
            anchor.addProperty("type", TYPE_ANCHOR);
            anchor.addProperty(SummonSpellFieldAnchorEffect.DURATION, 100.0);
            anchor.addProperty(SummonSpellFieldAnchorEffect.TICK_RATE, 10.0);
            anchor.addProperty(SummonSpellFieldAnchorEffect.ACTIVATION_DELAY, 0.0);
            anchor.addProperty(SummonSpellFieldAnchorEffect.ACTIVE_PHASE, 0.0);
            anchor.addProperty(SummonSpellFieldAnchorEffect.REST_PHASE, 0.0);
            anchor.add(SummonSpellFieldAnchorEffect.SPELL_FIELD, sf);
            anchor.addProperty(SummonSpellFieldAnchorEffect.USE_ORIGIN, false);
            this.draftRoot = anchor;
            this.editorContext.commit("Switch to Persistent Anchor");
        } else {
            JsonObject sf = this.draftRoot.has(SummonSpellFieldAnchorEffect.SPELL_FIELD)
                    && this.draftRoot.get(SummonSpellFieldAnchorEffect.SPELL_FIELD).isJsonObject()
                    ? this.draftRoot.getAsJsonObject(SummonSpellFieldAnchorEffect.SPELL_FIELD).deepCopy()
                    : buildDefaultSpellFieldJson();
            sf.addProperty("type", TYPE_SPELL_FIELD);
            this.draftRoot = sf;
            this.editorContext.commit("Switch to Instant Spell Field");
        }
    }

    private JsonObject getSpellFieldObj() {
        if (isAnchorMode()) {
            if (!this.draftRoot.has(SummonSpellFieldAnchorEffect.SPELL_FIELD)
                    || !this.draftRoot.get(SummonSpellFieldAnchorEffect.SPELL_FIELD).isJsonObject()) {
                JsonObject sf = new JsonObject();
                JsonArray vols = new JsonArray();
                vols.add(createDefaultVolumeJson());
                sf.add("volumes", vols);
                this.draftRoot.add(SummonSpellFieldAnchorEffect.SPELL_FIELD, sf);
            }
            return this.draftRoot.getAsJsonObject(SummonSpellFieldAnchorEffect.SPELL_FIELD);
        }
        return this.draftRoot;
    }

    private JsonArray getVolumesArray(boolean createIfMissing) {
        JsonObject sf = getSpellFieldObj();
        if (sf.has("volumes") && sf.get("volumes").isJsonArray()) {
            return sf.getAsJsonArray("volumes");
        }
        if (createIfMissing) {
            JsonArray arr = new JsonArray();
            sf.add("volumes", arr);
            return arr;
        }
        return null;
    }

    private JsonObject getVolumeObj(int index) {
        JsonArray arr = getVolumesArray(false);
        if (arr == null || index < 0 || index >= arr.size()) return null;
        return arr.get(index).isJsonObject() ? arr.get(index).getAsJsonObject() : null;
    }

    private JsonArray getEffectArray(SpellFieldTarget target, boolean createIfMissing) {
        JsonObject sf = getSpellFieldObj();
        String key = target.jsonField();
        if (sf.has(key) && sf.get(key).isJsonArray()) {
            return sf.getAsJsonArray(key);
        }
        if (createIfMissing) {
            JsonArray arr = new JsonArray();
            sf.add(key, arr);
            return arr;
        }
        return null;
    }

    private JsonObject getEffectObj(SpellFieldTarget target, int idx) {
        JsonArray arr = getEffectArray(target, false);
        if (arr == null || idx < 0 || idx >= arr.size()) return null;
        return arr.get(idx).isJsonObject() ? arr.get(idx).getAsJsonObject() : null;
    }

    private int countAllEffects() {
        int total = 0;
        for (SpellFieldTarget t : SpellFieldTarget.values()) {
            JsonArray arr = getEffectArray(t, false);
            if (arr != null) total += arr.size();
        }
        return total;
    }

    private void duplicateVolume(int idx) {
        JsonArray vols = getVolumesArray(true);
        if (idx < 0 || idx >= vols.size()) return;
        insertJsonArray(vols, idx + 1, vols.get(idx).deepCopy());
        this.editorContext.commit("Duplicate Volume #" + (idx + 1));
        this.editorContext.navigateToPath("volumes/" + (idx + 1));
    }

    private void deleteVolume(int idx) {
        JsonArray vols = getVolumesArray(false);
        if (vols == null || vols.size() <= 1 || idx < 0 || idx >= vols.size()) return;
        vols.remove(idx);
        this.editorContext.commit("Delete Volume #" + (idx + 1));
        this.editorContext.navigateToPath("volumes/" + Math.min(idx, vols.size() - 1));
    }

    private void duplicateEffect(SpellFieldTarget target, int idx) {
        JsonArray arr = getEffectArray(target, true);
        if (idx < 0 || idx >= arr.size()) return;
        insertJsonArray(arr, idx + 1, arr.get(idx).deepCopy());
        this.editorContext.commit("Duplicate " + target.label() + " Effect");
        this.editorContext.navigateToPath("effects/" + target.name().toLowerCase(Locale.ROOT) + "/" + (idx + 1));
    }

    private void deleteEffect(SpellFieldTarget target, int idx) {
        JsonArray arr = getEffectArray(target, false);
        if (arr == null || idx < 0 || idx >= arr.size()) return;
        arr.remove(idx);
        if (arr.isEmpty()) {
            getSpellFieldObj().remove(target.jsonField());
        }
        this.editorContext.commit("Delete " + target.label() + " Effect");
        this.editorContext.navigateToPath("effects/" + target.name().toLowerCase(Locale.ROOT));
    }

    private void openAddEffectPicker(SpellFieldTarget target) {
        List<DesignerSuggestion> items = new ArrayList<>();
        Set<Identifier> seen = new LinkedHashSet<>();

        // 1. Curated DesignerRegistry effects matching this target category
        List<SpellFieldEffectRegistration> curated = DesignerRegistry.allSpellFieldEffects().values().stream()
                .filter(reg -> reg.targets().contains(target))
                .sorted(Comparator.comparing(r -> r.spec().displayName().getString()))
                .toList();
        for (SpellFieldEffectRegistration reg : curated) {
            seen.add(reg.id());
            items.add(DesignerSuggestion.entry(
                    reg.id().toString(),
                    reg.spec().displayName().getString(),
                    reg.spec().description().getString(),
                    reg.spec().category().displayName(),
                    reg.spec().icon(),
                    0
            ));
        }

        // 2. Dynamically discovered 3rd-party effects from EnchantmentCoreRegistries.SPELL_FIELD_EFFECTS
        Registry<?> reg = EnchantmentCoreRegistries.SPELL_FIELD_EFFECTS.get();
        if (reg != null) {
            reg.keySet().stream()
                    .filter(id -> !seen.contains(id) && !DesignerRegistry.allSpellFieldEffects().containsKey(id))
                    .sorted(Comparator.comparing(Identifier::toString))
                    .forEach(id -> items.add(DesignerSuggestion.entry(
                            id.toString(),
                            DesignStorage.toPascalCase(id.getPath()),
                            "Modded effect (" + id + ") — auto-inferred form + JSON",
                            "Modded",
                            ICON_MODDED,
                            0
                    )));
        }

        this.editorContext.openDropdown(270, true, "", items, picked -> {
            JsonArray arr = getEffectArray(target, true);
            arr.add(createDefaultEffectJson(picked.value()));
            int newIdx = arr.size() - 1;
            this.editorContext.commit("Add " + shortId(picked.value()));
            this.editorContext.navigateToPath("effects/" + target.name().toLowerCase(Locale.ROOT) + "/" + newIdx);
        });
    }

    private static JsonObject createDefaultEffectJson(String typeId) {
        Identifier id = Identifier.tryParse(typeId);
        Optional<SpellFieldEffectRegistration> reg = DesignerRegistry.getSpellFieldEffect(id);
        if (reg.isPresent()) {
            JsonElement def = reg.get().spec().defaultJsonFactory().get();
            if (def instanceof JsonObject o) return o.deepCopy();
        }
        JsonObject fallback = new JsonObject();
        fallback.addProperty("type", typeId);
        return fallback;
    }

    private static List<String> collectAvailableShapeTypes() {
        Set<String> ids = new LinkedHashSet<>();
        ids.add(Constants.MOD_ID + ":cube");
        ids.add(Constants.MOD_ID + ":cuboid");
        ids.add(Constants.MOD_ID + ":deep_cuboid");
        ids.add(Constants.MOD_ID + ":wide_cuboid");
        DesignerRegistry.allSpellFieldShapes().keySet().stream()
                .map(Identifier::toString)
                .sorted()
                .forEach(ids::add);
        Registry<?> reg = EnchantmentCoreRegistries.SPELL_FIELD_SHAPES.get();
        if (reg != null) {
            reg.keySet().stream().map(Identifier::toString).sorted().forEach(ids::add);
        }
        ids.add("none");
        return new ArrayList<>(ids);
    }

    private static List<String> collectAvailableScalingTypes() {
        Set<String> ids = new LinkedHashSet<>();
        ids.add(Constants.MOD_ID + ":constant");
        ids.add(Constants.MOD_ID + ":linear");
        ids.add(Constants.MOD_ID + ":polynomial");
        ids.add(Constants.MOD_ID + ":exponential");
        ids.add(Constants.MOD_ID + ":logarithmic");
        ids.add(Constants.MOD_ID + ":sigmoid");
        DesignerRegistry.allScalingFunctions().keySet().stream()
                .map(Identifier::toString)
                .sorted()
                .forEach(ids::add);
        Registry<?> reg = EnchantmentCoreRegistries.DISTANCE_SCALING_FUNCTIONS.get();
        if (reg != null) {
            reg.keySet().stream().map(Identifier::toString).sorted().forEach(ids::add);
        }
        return new ArrayList<>(ids);
    }

    private static List<String> collectAvailableEffectTypes(SpellFieldTarget target) {
        Set<String> ids = new LinkedHashSet<>();
        DesignerRegistry.allSpellFieldEffects().values().stream()
                .filter(reg -> reg.targets().contains(target))
                .map(reg -> reg.id().toString())
                .sorted()
                .forEach(ids::add);
        Registry<?> reg = EnchantmentCoreRegistries.SPELL_FIELD_EFFECTS.get();
        if (reg != null) {
            reg.keySet().stream()
                    .filter(id -> !DesignerRegistry.allSpellFieldEffects().containsKey(id))
                    .map(Identifier::toString)
                    .sorted()
                    .forEach(ids::add);
        }
        return new ArrayList<>(ids);
    }

    private static EditorIcon iconForTarget(SpellFieldTarget target) {
        return switch (target) {
            case ENTITY -> ICON_ENTITY_CAT;
            case BLOCK -> ICON_BLOCK_CAT;
            case VOLUME -> ICON_VOLUME_CAT;
            case VISUAL -> ICON_VISUAL_CAT;
        };
    }

    private static String describeTargetCategory(SpellFieldTarget target) {
        return switch (target) {
            case ENTITY -> "Applied to each entity inside the Spell Field volume (damage, heal, impulses, orbits, potions, stasis).";
            case BLOCK -> "Applied to blocks inside the volume (break, ignite, place, replace, block particles).";
            case VOLUME -> "Executed across the volume as a whole (cluster explosions, lightning strikes, ground hazards, summoning).";
            case VISUAL -> "Client-visible particle bursts, directional vector streams, and sound cues.";
        };
    }

    private static String summarizeTopology(JsonObject topo) {
        String r = LevelBasedValueInspector.summarize(topo.get("origin_range"));
        String scale = shortId(getNestedType(topo, "origin_scaling"));
        if (scale.isEmpty()) scale = "constant";
        boolean axial = topo.has("axis") && topo.get("axis").isJsonObject();
        return (axial ? "Axial " : "r=") + r + " • " + scale;
    }

    private static String getNestedType(JsonObject parent, String childKey) {
        if (parent == null || !parent.has(childKey) || !parent.get(childKey).isJsonObject()) return "";
        return getStr(parent.getAsJsonObject(childKey), "type", "");
    }

    private static String getStr(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : def;
    }

    private static String shortId(String full) {
        if (full == null) return "";
        int i = full.indexOf(':');
        return i >= 0 ? full.substring(i + 1) : full;
    }

    private static int parseHexTint(String hex) {
        if (hex == null || hex.isBlank()) return 0xFFFFFF;
        String clean = hex.trim().replace("#", "").replace("0x", "").replace("0X", "");
        try {
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0xFFFFFF;
        }
    }

    private static void swapJsonArray(JsonArray arr, int a, int b) {
        if (a < 0 || b < 0 || a >= arr.size() || b >= arr.size() || a == b) return;
        JsonElement tmp = arr.get(a);
        arr.set(a, arr.get(b));
        arr.set(b, tmp);
    }

    private static void insertJsonArray(JsonArray arr, int index, JsonElement el) {
        List<JsonElement> copy = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) copy.add(arr.get(i));
        copy.add(Math.max(0, Math.min(index, copy.size())), el);
        while (!arr.isEmpty()) arr.remove(arr.size() - 1);
        for (JsonElement item : copy) arr.add(item);
    }

    // -------------------------------------------------------------------------
    // Scoped EditorContext wrapper for embedded Shape & Scaling sub-objects
    // -------------------------------------------------------------------------

    private record ScopedEditorContext(EditorContext delegate, JsonObject scopedObject) implements EditorContext {
        @Override public Font font() { return delegate.font(); }
        @Override public RegistryAccess registryAccess() { return delegate.registryAccess(); }
        @Override public String nodePath() { return delegate.nodePath(); }
        @Override public JsonElement element() { return scopedObject; }
        @Override public int maxLevel() { return delegate.maxLevel(); }
        @Override public Identifier targetId() { return delegate.targetId(); }
        @Override public Set<String> existingPointerIds() { return delegate.existingPointerIds(); }
        @Override public void commit(String actionLabel) { delegate.commit(actionLabel); }
        @Override public void commitLive(String coalesceKey, String actionLabel, boolean rebuildLayout) { delegate.commitLive(coalesceKey, actionLabel, rebuildLayout); }
        @Override public void replaceNodeElement(JsonElement replacement, String actionLabel) { delegate.replaceNodeElement(replacement, actionLabel); }
        @Override public void navigateToPath(String targetNodePath) { delegate.navigateToPath(targetNodePath); }
        @Override public void drillDown(String childSegmentId, Component title, EditorIcon icon, Component documentation, Consumer<InspectorFormBuilder> editor) {
            delegate.drillDown(childSegmentId, title, icon, documentation, editor);
        }
        @Override public void navigateUp() { delegate.navigateUp(); }
        @Override public String validationError(String fieldKey) { return delegate.validationError(fieldKey); }
        @Override public void showStatus(String message, ValidationSeverity severity) { delegate.showStatus(message, severity); }
        @Override public void openTextModal(String title, String initialValue, String hint, int maxLen, List<DesignerSuggestion> suggestions, Consumer<String> onApply) {
            delegate.openTextModal(title, initialValue, hint, maxLen, suggestions, onApply);
        }
        @Override public void openStringListModal(String title, List<String> initialItems, String addHint, List<DesignerSuggestion> suggestions, Consumer<List<String>> onApply) {
            delegate.openStringListModal(title, initialItems, addHint, suggestions, onApply);
        }
        @Override public void openJsonModal(String title, String initialJson, Function<String, String> validator, Consumer<String> onApply) {
            delegate.openJsonModal(title, initialJson, validator, onApply);
        }
        @Override public void openDropdown(int width, boolean searchable, String initialQuery, List<DesignerSuggestion> items, Consumer<DesignerSuggestion> onSelect) {
            delegate.openDropdown(width, searchable, initialQuery, items, onSelect);
        }
    }
}
