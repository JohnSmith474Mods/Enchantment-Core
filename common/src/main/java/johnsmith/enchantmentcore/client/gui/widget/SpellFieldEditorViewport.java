package johnsmith.enchantmentcore.client.gui.widget;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import johnsmith.enchantmentcore.api.client.render.AnchorRendererRegistry;
import johnsmith.enchantmentcore.api.enchantment.spellfield.SpellFieldComponent;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.DirectionalSpellFieldEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SpellFieldBlockEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SpellFieldEntityEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SpellFieldVolumeEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SummonSpellFieldAnchorEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.entity.AnchorVisualConfig;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.DistanceMetric;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.FieldAxis;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.SpatialVector;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.Topology;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.DeepCuboidShape;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.SpellFieldVolume;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.WideCuboidShape;
import johnsmith.enchantmentcore.client.gui.designer.DesignerShortcuts;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Interactive 3D dimetric/orthographic editor viewport for {@link SpellFieldComponent} and
 * {@link SummonSpellFieldAnchorEffect}.
 * <p>
 * Supports:
 * <ul>
 *   <li>Camera orbit (left-drag empty space), pan (middle-drag or Shift + right-drag), zoom (scroll),
 *       and axis-snap presets ({@code +X/-X/+Y/-Y/+Z/-Z/Iso}).</li>
 *   <li>Context-aware 3D gizmos for the selected volume or topology:
 *       face-normal resize handles ({@code ±X, ±Y, ±Z}) with anchored opposite face (or {@code Alt} symmetric),
 *       World RGB ({@code X/Y/Z}) and Caster-Local ({@code Fwd/Up/Right}) translation arrows for
 *       {@code volume.offset} and {@code topology.origin_offset},
 *       topology range handles ({@code origin_range}, {@code axial_range}, {@code radial_range}),
 *       and a 3D golden rotation handle for {@code topology.axis}.</li>
 *   <li>Wireframe Caster Dummy backed by an unspawned vanilla {@link Marker} entity with draggable
 *       3D aim handle and cardinal/pitch presets for live preview of local offsets, orientation-aware
 *       shapes, and entity-local directional impulses.</li>
 *   <li>LBV-aware dragging ({@code constant}, {@code linear}, and unwrapped {@code enchantment_core:pointer}
 *       formulas; locks non-linear formulas with an explanatory tooltip).</li>
 *   <li>Grid/angle snapping, live floating readout, and single coalesced undo commit on mouse release.</li>
 * </ul>
 */
public final class SpellFieldEditorViewport {

    private enum HandleKind {
        VOL_FACE_POS_X, VOL_FACE_NEG_X,
        VOL_FACE_POS_Y, VOL_FACE_NEG_Y,
        VOL_FACE_POS_Z, VOL_FACE_NEG_Z,
        VOL_MOVE_X, VOL_MOVE_Y, VOL_MOVE_Z,
        VOL_MOVE_FWD, VOL_MOVE_UP, VOL_MOVE_RIGHT,
        TOPO_MOVE_X, TOPO_MOVE_Y, TOPO_MOVE_Z,
        TOPO_MOVE_FWD, TOPO_MOVE_UP, TOPO_MOVE_RIGHT,
        TOPO_ORIGIN_RANGE, TOPO_AXIAL_RANGE, TOPO_RADIAL_RANGE,
        TOPO_AXIS_ROTATE,
        CASTER_AIM
    }

    private enum HandleVisual {
        MOVE_ARROW,
        FACE_KNOB,
        ROTATE_ORB
    }

    private record HudBtn(int x, int y, int w, int h, String label, String tooltip, boolean active, Runnable onClick) {}

    private record GizmoHandle(
            HandleKind kind,
            Vec3 origin,
            Vec3 worldPos,
            Vec3 worldDir,
            float sx,
            float sy,
            double depth,
            int color,
            HandleVisual visual,
            boolean locked,
            String shortLabel,
            String tooltip
    ) {}

    private static final class ActiveDrag {
        final GizmoHandle handle;
        final Projection frozenProj;
        final double startMouseX;
        final double startMouseY;
        final JsonObject volumeStartSnapshot;
        final String actionLabel;
        final Vec3 startDir;
        final float startYawDeg;
        final float startPitchDeg;
        final double handleRadiusWorld;
        double lastDeltaBlocks = Double.NaN;
        float lastSnapYaw = Float.NaN;
        float lastSnapPitch = Float.NaN;
        String liveReadout = "";
        boolean mutated = false;

        ActiveDrag(GizmoHandle handle, Projection proj, double mx, double my, JsonObject volSnap, String actionLabel,
                   Vec3 startDir, float startYawDeg, float startPitchDeg, double handleRadiusWorld) {
            this.handle = handle;
            this.frozenProj = proj;
            this.startMouseX = mx;
            this.startMouseY = my;
            this.volumeStartSnapshot = volSnap;
            this.actionLabel = actionLabel;
            this.startDir = startDir;
            this.startYawDeg = startYawDeg;
            this.startPitchDeg = startPitchDeg;
            this.handleRadiusWorld = handleRadiusWorld;
        }

        boolean isRotationDrag() {
            return handle.kind == HandleKind.TOPO_AXIS_ROTATE || handle.kind == HandleKind.CASTER_AIM;
        }
    }

    private record EvaluatedVolume(AABB bounds, Vec3 evalCenter, Topology topology) {}
    private record ScreenPt(float sx, float sy, double depth) {}
    private record ProjectedPoint(float sx, float sy, double depth, int radius, int color) {}

    private static final int BG_TOP = 0xEE0B0E18;
    private static final int BG_BOTTOM = 0xEE131826;
    private static final int BORDER_COLOR = 0xFF475270;
    private static final int GRID_COLOR = 0x30556888;
    private static final int GRID_MAJOR_COLOR = 0x557790B8;
    private static final int TOP_BAR_H = 22;
    private static final int BOTTOM_BAR_H = 22;

    private static final int AXIS_X_COL = 0xFFFF5555;
    private static final int AXIS_Y_COL = 0xFF55FF66;
    private static final int AXIS_Z_COL = 0xFF5599FF;
    private static final int LOCAL_FWD_COL = 0xFF33EEFF;
    private static final int LOCAL_UP_COL = 0xFF88FF44;
    private static final int LOCAL_RIGHT_COL = 0xFFFF55DD;
    private static final int TOPO_RANGE_COL = 0xFF44EEFF;
    private static final int TOPO_AXIAL_COL = 0xFFFFDD55;
    private static final int TOPO_ROTATE_COL = 0xFFFFCC33;
    private static final int CASTER_BODY_COL = 0xAA8EC8FF;
    private static final int CASTER_RING_COL = 0x7744BBFF;
    private static final int LOCKED_COL = 0xFF7A8094;

    private final Font font;
    private int x, y, w, h;

    private EnchantmentEntityEffect targetEffect;
    private JsonArray volumesJson;
    private int selectedVolumeIndex = 0;
    private boolean topologySelected = false;
    private int previewLevel = 1;
    private int maxPreviewLevel = 5;

    private Runnable onLiveMutation;
    private Consumer<String> onDragCommit;
    private Consumer<Integer> onVolumePicked;
    private Runnable onConvertCubeToCuboid;
    private Runnable onEnableTopologyAxis;
    private IntConsumer onLevelChanged;

    // Camera state
    private float yaw = (float) Math.toRadians(45.0);
    private float pitch = (float) Math.toRadians(30.0);
    private float userZoom = 1.0F;
    private Vec3 panOffset = Vec3.ZERO;
    private boolean orbiting = false;
    private boolean panning = false;

    // Preview Caster Dummy state (preview-only; backed by an unspawned Marker entity)
    private Marker casterDummy;
    private Level casterDummyLevel;
    private float casterYawDeg = 0.0F;
    private float casterPitchDeg = 0.0F;
    private boolean showCaster = false;
    private boolean casterManualOverride = false;
    private boolean localSpace = false;

    // Gizmo & layer state
    private boolean gizmoTranslate = true;
    private boolean gizmoScale = true;
    private boolean gizmoRotate = true;
    private boolean showGrid = true;
    private boolean showBounds = true;
    private boolean showTopology = true;
    private boolean showPoints = true;
    private boolean showVectors = true;
    private boolean showAnchor = true;

    // Frame-local interactive state
    private final List<HudBtn> hudButtons = new ArrayList<>();
    private final List<GizmoHandle> handles = new ArrayList<>();
    private final List<EvaluatedVolume> lastEvaluatedVolumes = new ArrayList<>();
    private Projection lastProjection;
    private GizmoHandle hoveredHandle;
    private ActiveDrag activeDrag;
    private double lastSnapStep = 0.25;
    private double lastAngleSnapDeg = 15.0;

    // Keyboard focus & narration state (0 = 3D canvas, 1..hudButtons.size() = HUD toolbar button)
    private boolean paneFocused = false;
    private int focusedTargetIndex = -1;
    private Runnable onNarrationChanged;

    public SpellFieldEditorViewport(Font font) {
        this.font = font;
    }

    public void setOnNarrationChanged(Runnable onNarrationChanged) {
        this.onNarrationChanged = onNarrationChanged;
    }

    private void notifyNarrationChanged() {
        if (this.onNarrationChanged != null) {
            this.onNarrationChanged.run();
        }
    }

    public void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = Math.max(80, w);
        this.h = Math.max(80, h);
    }

    public void setTargetEffect(EnchantmentEntityEffect effect) {
        this.targetEffect = effect;
        if (!this.casterManualOverride) {
            SpellFieldComponent comp = extractComponent();
            this.showCaster = this.localSpace || (comp != null && hasLocalOrOrientationDependency(comp));
        }
    }

    public void setVolumesJson(JsonArray volumesJson) {
        this.volumesJson = volumesJson;
    }

    public void setSelection(int volumeIndex, boolean topologySelected) {
        this.selectedVolumeIndex = Math.max(0, volumeIndex);
        this.topologySelected = topologySelected;
    }

    public void setPreviewLevel(int level, int maxLevel) {
        this.previewLevel = Math.max(1, level);
        this.maxPreviewLevel = Math.max(1, maxLevel);
    }

    public void setCallbacks(
            Runnable onLiveMutation,
            Consumer<String> onDragCommit,
            Consumer<Integer> onVolumePicked,
            Runnable onConvertCubeToCuboid,
            IntConsumer onLevelChanged
    ) {
        this.onLiveMutation = onLiveMutation;
        this.onDragCommit = onDragCommit;
        this.onVolumePicked = onVolumePicked;
        this.onConvertCubeToCuboid = onConvertCubeToCuboid;
        this.onLevelChanged = onLevelChanged;
    }

    public void setOnEnableTopologyAxis(Runnable onEnableTopologyAxis) {
        this.onEnableTopologyAxis = onEnableTopologyAxis;
    }

    public void resetCamera() {
        this.yaw = (float) Math.toRadians(45.0);
        this.pitch = (float) Math.toRadians(30.0);
        this.userZoom = 1.0F;
        this.panOffset = Vec3.ZERO;
    }

    public void snapCamera(float yawDeg, float pitchDeg) {
        this.yaw = (float) Math.toRadians(yawDeg);
        this.pitch = (float) Math.toRadians(pitchDeg);
        this.panOffset = Vec3.ZERO;
    }

    public boolean isMouseOver(double mx, double my) {
        return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
    }

    public boolean isDragging() {
        return this.activeDrag != null || this.orbiting || this.panning;
    }

    // -------------------------------------------------------------------------
    // Keyboard Focus, Re-bindable Camera Shortcuts & Narration
    // -------------------------------------------------------------------------

    public boolean isPaneFocused() {
        return this.paneFocused;
    }

    public void clearFocus() {
        this.paneFocused = false;
        this.focusedTargetIndex = -1;
    }

    public boolean enterFocus(boolean fromStart) {
        this.paneFocused = true;
        int total = 1 + this.hudButtons.size();
        this.focusedTargetIndex = fromStart ? 0 : Math.max(0, total - 1);
        notifyNarrationChanged();
        return true;
    }

    public boolean moveFocus(int delta) {
        if (!this.paneFocused) {
            return enterFocus(delta >= 0);
        }
        int total = 1 + this.hudButtons.size();
        int next = this.focusedTargetIndex + delta;
        if (next < 0 || next >= total) {
            clearFocus();
            return false;
        }
        this.focusedTargetIndex = next;
        notifyNarrationChanged();
        return true;
    }

    private void panByCameraAxes(double dRight, double dUp) {
        double cosY = Math.cos(this.yaw), sinY = Math.sin(this.yaw);
        double cosP = Math.cos(this.pitch), sinP = Math.sin(this.pitch);
        Vec3 rightAxis = new Vec3(cosY, 0, -sinY);
        Vec3 upAxis = new Vec3(-sinY * sinP, cosP, -cosY * sinP);
        this.panOffset = this.panOffset.add(rightAxis.scale(dRight)).add(upAxis.scale(dUp));
    }

    private void orbitByDegrees(float dYawDeg, float dPitchDeg) {
        this.yaw += (float) Math.toRadians(dYawDeg);
        this.pitch = Math.clamp(this.pitch + (float) Math.toRadians(dPitchDeg),
                (float) Math.toRadians(-89.0), (float) Math.toRadians(89.0));
    }

    private void toggleSpace() {
        this.localSpace = !this.localSpace;
        if (this.localSpace) {
            this.showCaster = true;
            this.casterManualOverride = true;
        }
    }

    private boolean stepPreviewLevel(int delta) {
        int cap = Math.max(this.maxPreviewLevel, 10);
        int next = Math.clamp(this.previewLevel + delta, 1, cap);
        if (next != this.previewLevel) {
            this.previewLevel = next;
            if (this.onLevelChanged != null) {
                this.onLevelChanged.accept(this.previewLevel);
            }
            return true;
        }
        return false;
    }

    /**
     * Handles global focus-independent 3D viewport camera shortcuts configured via Config Overhauled
     * (defaulting to Numpad keys so users can adjust the camera without leaving their current form field).
     *
     * @return a concise narration announcement if a shortcut matched, or {@code null} otherwise
     */
    public String handleCameraShortcut(KeyEvent event, boolean textInputFocused) {
        // Check Shift+Pan chords before plain Orbit keys
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_PAN_LEFT, event, textInputFocused)) {
            panByCameraAxes(-0.5, 0.0);
            return "Camera panned left";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_PAN_RIGHT, event, textInputFocused)) {
            panByCameraAxes(0.5, 0.0);
            return "Camera panned right";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_PAN_UP, event, textInputFocused)) {
            panByCameraAxes(0.0, 0.5);
            return "Camera panned up";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_PAN_DOWN, event, textInputFocused)) {
            panByCameraAxes(0.0, -0.5);
            return "Camera panned down";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_ORBIT_LEFT, event, textInputFocused)) {
            orbitByDegrees(-15.0F, 0.0F);
            return "Camera orbited left, yaw " + Math.round(Math.toDegrees(this.yaw)) + " degrees";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_ORBIT_RIGHT, event, textInputFocused)) {
            orbitByDegrees(15.0F, 0.0F);
            return "Camera orbited right, yaw " + Math.round(Math.toDegrees(this.yaw)) + " degrees";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_ORBIT_UP, event, textInputFocused)) {
            orbitByDegrees(0.0F, 15.0F);
            return "Camera tilted up, pitch " + Math.round(Math.toDegrees(this.pitch)) + " degrees";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_ORBIT_DOWN, event, textInputFocused)) {
            orbitByDegrees(0.0F, -15.0F);
            return "Camera tilted down, pitch " + Math.round(Math.toDegrees(this.pitch)) + " degrees";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_ZOOM_IN, event, textInputFocused)) {
            this.userZoom = Math.clamp(this.userZoom * 1.15F, 0.35F, 5.0F);
            return String.format(Locale.ROOT, "Zoomed in to %.1fx", this.userZoom);
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_ZOOM_OUT, event, textInputFocused)) {
            this.userZoom = Math.clamp(this.userZoom / 1.15F, 0.35F, 5.0F);
            return String.format(Locale.ROOT, "Zoomed out to %.1fx", this.userZoom);
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_RESET_CAMERA, event, textInputFocused)) {
            resetCamera();
            return "Camera reset to isometric view";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_SNAP_TOP, event, textInputFocused)) {
            snapCamera(0, 89);
            return "Snapped to top-down view";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_SNAP_FRONT, event, textInputFocused)) {
            snapCamera(0, 0);
            return "Snapped to front view";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_SNAP_SIDE, event, textInputFocused)) {
            snapCamera(90, 0);
            return "Snapped to side view";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_TOGGLE_SPACE, event, textInputFocused)) {
            toggleSpace();
            return this.localSpace ? "Gizmo space: Caster-Local" : "Gizmo space: World";
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_LEVEL_UP, event, textInputFocused)) {
            stepPreviewLevel(1);
            return "Preview level " + this.previewLevel + " of " + this.maxPreviewLevel;
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_VIEWPORT_LEVEL_DOWN, event, textInputFocused)) {
            stepPreviewLevel(-1);
            return "Preview level " + this.previewLevel + " of " + this.maxPreviewLevel;
        }
        return null;
    }

    /**
     * Handles keyboard controls when the viewport pane itself has focus (including accessible
     * non-Numpad camera fallbacks when the 3D canvas is focused and Enter/Space on HUD buttons).
     */
    public boolean keyPressed(KeyEvent event) {
        if (!this.paneFocused) {
            return false;
        }
        int total = 1 + this.hudButtons.size();
        this.focusedTargetIndex = Math.clamp(this.focusedTargetIndex, 0, Math.max(0, total - 1));
        int key = event.key();

        if (this.focusedTargetIndex == 0) {
            boolean shift = event.hasShiftDown();
            if (key == InputConstants.KEY_LEFT) {
                if (shift) panByCameraAxes(-0.5, 0.0); else orbitByDegrees(-15.0F, 0.0F);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_RIGHT) {
                if (shift) panByCameraAxes(0.5, 0.0); else orbitByDegrees(15.0F, 0.0F);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_UP) {
                if (shift) panByCameraAxes(0.0, 0.5); else orbitByDegrees(0.0F, 15.0F);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_DOWN) {
                if (shift) panByCameraAxes(0.0, -0.5); else orbitByDegrees(0.0F, -15.0F);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_EQUALS) {
                this.userZoom = Math.clamp(this.userZoom * 1.15F, 0.35F, 5.0F);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_MINUS) {
                this.userZoom = Math.clamp(this.userZoom / 1.15F, 0.35F, 5.0F);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_R) {
                resetCamera();
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_1) {
                snapCamera(0, 0);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_2) {
                snapCamera(90, 0);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_3) {
                snapCamera(0, 89);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_W) {
                toggleSpace();
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_LBRACKET) {
                stepPreviewLevel(-1);
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_RBRACKET) {
                stepPreviewLevel(1);
                notifyNarrationChanged();
                return true;
            }
            return false;
        }

        int btnIdx = this.focusedTargetIndex - 1;
        if (btnIdx >= 0 && btnIdx < this.hudButtons.size()) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                HudBtn btn = this.hudButtons.get(btnIdx);
                DesignerTheme.playClickSound();
                btn.onClick().run();
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_LEFT && btnIdx > 0) {
                this.focusedTargetIndex--;
                notifyNarrationChanged();
                return true;
            }
            if (key == InputConstants.KEY_RIGHT && btnIdx < this.hudButtons.size() - 1) {
                this.focusedTargetIndex++;
                notifyNarrationChanged();
                return true;
            }
        }
        return false;
    }

    public void updateNarration(NarrationElementOutput output) {
        if (!this.paneFocused) {
            return;
        }
        int total = 1 + this.hudButtons.size();
        int idx = Math.clamp(this.focusedTargetIndex, 0, Math.max(0, total - 1));
        if (idx == 0) {
            String title = String.format(Locale.ROOT,
                    "3D Spell Field Viewport, yaw %d degrees, pitch %d degrees, zoom %.1fx, level %d of %d, %s space",
                    Math.round(Math.toDegrees(this.yaw)),
                    Math.round(Math.toDegrees(this.pitch)),
                    this.userZoom,
                    this.previewLevel,
                    this.maxPreviewLevel,
                    this.localSpace ? "Caster-Local" : "World");
            output.add(NarratedElementType.TITLE, Component.literal(title));
            output.add(NarratedElementType.USAGE, Component.literal(
                    "Use Arrow keys to orbit, Shift plus Arrows to pan, Plus and Minus to zoom, R to reset, or use configured Numpad camera shortcuts from anywhere. Press Tab for viewport toolbar buttons."));
            return;
        }
        HudBtn btn = this.hudButtons.get(idx - 1);
        output.add(NarratedElementType.TITLE, Component.literal(
                btn.label() + (btn.active() ? " (active)" : "") + ", viewport button"));
        output.add(NarratedElementType.POSITION, Component.literal(
                idx + " of " + this.hudButtons.size() + " in viewport toolbar"));
        if (!btn.tooltip().isEmpty()) {
            output.add(NarratedElementType.HINT, Component.literal(btn.tooltip()));
        }
        output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to activate, Tab to move"));
    }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    public void render(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
        int vx = this.x;
        int vy = this.y;
        int vw = this.w;
        int vh = this.h;

        // Background + crisp frame
        gui.fillGradient(vx, vy, vx + vw, vy + vh, BG_TOP, BG_BOTTOM);
        DesignerTheme.drawBorder(gui, vx, vy, vw, vh, BORDER_COLOR);

        this.hudButtons.clear();
        this.handles.clear();
        this.hoveredHandle = null;

        int canvasTop = vy + TOP_BAR_H;
        int canvasBottom = vy + vh - BOTTOM_BAR_H;
        int canvasH = Math.max(24, canvasBottom - canvasTop);

        // --- 3D Canvas Pass ---
        gui.enableScissor(vx + 1, canvasTop, vx + vw - 1, canvasBottom);

        SpellFieldComponent component = extractComponent();
        SummonSpellFieldAnchorEffect anchorEffect = this.targetEffect instanceof SummonSpellFieldAnchorEffect a ? a : null;

        if (component == null) {
            gui.centeredText(this.font, Component.literal("Invalid or Empty Spell Field JSON"), vx + vw / 2, canvasTop + canvasH / 2 - 4, 0xFFFF8888);
            gui.disableScissor();
            if (this.paneFocused && this.focusedTargetIndex == 0) {
                gui.outline(vx + 1, canvasTop, vw - 2, canvasH, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            renderHudBars(gui, mouseX, mouseY);
            return;
        }

        // Evaluate all volumes using the unspawned Caster Dummy so local offsets & oriented shapes match runtime
        Entity previewCaster = getPreviewCaster();
        if (!this.casterManualOverride) {
            this.showCaster = this.localSpace || hasLocalOrOrientationDependency(component);
        }

        this.lastEvaluatedVolumes.clear();
        AABB aggregate = new AABB(-1.5, -0.5, -1.5, 1.5, 1.5, 1.5);
        for (SpellFieldVolume vol : component.volumes()) {
            Vec3 evalCenter = vol.computeEvaluationEpicenter(previewCaster, Vec3.ZERO, this.previewLevel);
            AABB bounds = vol.computeBounds(previewCaster, Vec3.ZERO, this.previewLevel);
            this.lastEvaluatedVolumes.add(new EvaluatedVolume(bounds, evalCenter, vol.topology().orElse(null)));
            aggregate = aggregate.minmax(bounds);
        }

        Projection proj;
        if (this.activeDrag != null) {
            proj = this.activeDrag.frozenProj;
        } else {
            Vec3 sceneCenter = aggregate.getCenter().add(this.panOffset);
            double span = Math.max(2.5, Math.max(aggregate.getXsize(), Math.max(aggregate.getYsize(), aggregate.getZsize())));
            float pixelsPerBlock = (float) (Math.min(vw, canvasH) * 0.50 / span) * this.userZoom;
            float centerX = vx + vw * 0.5F;
            float centerY = canvasTop + canvasH * 0.52F;
            proj = new Projection(sceneCenter, centerX, centerY, pixelsPerBlock, this.yaw, this.pitch);
        }
        this.lastProjection = proj;

        double spanForGrid = Math.max(3.0, Math.max(aggregate.getXsize(), Math.max(aggregate.getYsize(), aggregate.getZsize())));

        // 1. Ground XZ Grid at y = 0
        if (this.showGrid) {
            int gridExtent = Math.min(18, Math.max(4, (int) Math.ceil(spanForGrid * 0.70)));
            for (int i = -gridExtent; i <= gridExtent; i++) {
                int col = (i == 0) ? GRID_MAJOR_COLOR : GRID_COLOR;
                drawSegment3D(gui, proj, new Vec3(i, 0, -gridExtent), new Vec3(i, 0, gridExtent), 1.0F, col);
                drawSegment3D(gui, proj, new Vec3(-gridExtent, 0, i), new Vec3(gridExtent, 0, i), 1.0F, col);
            }
        }

        // 2. World Origin XYZ Axes
        int xCol = enforceOpaque(Config.ORIGIN_X_COLOR.get(), AXIS_X_COL);
        int yCol = enforceOpaque(Config.ORIGIN_Y_COLOR.get(), AXIS_Y_COL);
        int zCol = enforceOpaque(Config.ORIGIN_Z_COLOR.get(), AXIS_Z_COL);
        float axisLen = Math.max(0.8F, (float) (spanForGrid * 0.14));
        drawSegment3D(gui, proj, Vec3.ZERO, new Vec3(axisLen, 0, 0), 1.5F, xCol);
        drawSegment3D(gui, proj, Vec3.ZERO, new Vec3(0, axisLen, 0), 1.5F, yCol);
        drawSegment3D(gui, proj, Vec3.ZERO, new Vec3(0, 0, axisLen), 1.5F, zCol);
        drawAxisLabel(gui, proj, new Vec3(axisLen * 1.15, 0, 0), "X", xCol);
        drawAxisLabel(gui, proj, new Vec3(0, axisLen * 1.15, 0), "Y", yCol);
        drawAxisLabel(gui, proj, new Vec3(0, 0, axisLen * 1.15), "Z", zCol);

        // 2b. Wireframe Caster Dummy + Local Basis (Forward / Up / Right)
        if (this.showCaster) {
            renderCasterDummy(gui, proj, previewCaster, spanForGrid);
        }

        // 3. Volume AABB Wireframes (highlight selected volume)
        if (this.showBounds) {
            int baseBbCol = enforceAlpha(Config.BOUNDING_BOX_COLOR.get(), 0xFFFFFF00);
            for (int i = 0; i < this.lastEvaluatedVolumes.size(); i++) {
                EvaluatedVolume ev = this.lastEvaluatedVolumes.get(i);
                boolean selected = (i == this.selectedVolumeIndex);
                int col = selected ? 0xFFFFEE55 : ((0x77 << 24) | (baseBbCol & 0xFFFFFF));
                float thick = selected ? 1.8F : 1.05F;
                drawBoxWireframe(gui, proj, ev.bounds, thick, col);
            }
        }

        // 4. Topological Surfaces
        if (this.showTopology) {
            int planeCol = boostWireAlpha(Config.TOPOLOGY_PLANE_COLOR.get(), 0xB000FFFF);
            int sphereCol = boostWireAlpha(Config.TOPOLOGY_SPHERE_COLOR.get(), 0x9000DDFF);
            int axisLineCol = enforceOpaque(Config.AXIS_LINE_COLOR.get(), 0xFFFFFF44);

            for (int i = 0; i < this.lastEvaluatedVolumes.size(); i++) {
                EvaluatedVolume ev = this.lastEvaluatedVolumes.get(i);
                if (ev.topology == null) continue;
                Topology topo = ev.topology;
                float originRange = topo.originRange().calculate(this.previewLevel);
                if (originRange <= 0.0F) continue;

                boolean boost = (i == this.selectedVolumeIndex && this.topologySelected);
                int pCol = boost ? 0xEE44FFFF : planeCol;
                int sCol = boost ? 0xCC33DDFF : sphereCol;

                Vec3 topoOrigin = topo.getOrigin(this.previewLevel, previewCaster, ev.evalCenter);
                if (topo.axis().isPresent()) {
                    Vec3 dir = topo.axis().get().resolve(this.previewLevel, previewCaster);
                    if (dir.lengthSqr() > 0.0001D) {
                        dir = dir.normalize();
                        float axialRange = topo.axialRange().map(v -> v.calculate(this.previewLevel)).orElse(originRange);
                        float radialRange = topo.radialRange().map(v -> v.calculate(this.previewLevel)).orElse(originRange);
                        drawSegment3D(gui, proj, topoOrigin.subtract(dir.scale(axialRange)), topoOrigin.add(dir.scale(axialRange)), 1.6F, axisLineCol);
                        Quaternionf rot = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f((float) dir.x, (float) dir.y, (float) dir.z));
                        drawOrientedRing(gui, proj, topoOrigin, rot, radialRange, topo.metric(), ev.bounds, pCol, 48);
                        if (axialRange > 0.1F) {
                            drawOrientedRing(gui, proj, topoOrigin.add(dir.scale(axialRange)), rot, radialRange, topo.metric(), ev.bounds, sCol, 36);
                            drawOrientedRing(gui, proj, topoOrigin.subtract(dir.scale(axialRange)), rot, radialRange, topo.metric(), ev.bounds, sCol, 36);
                        }
                        // Rotational pitch/yaw reference rings when Rotate is isolated, hovered, or actively dragged
                        boolean showRotGuides = boost && this.gizmoRotate && (
                                (!this.gizmoTranslate && !this.gizmoScale)
                                        || (this.hoveredHandle != null && this.hoveredHandle.kind == HandleKind.TOPO_AXIS_ROTATE)
                                        || (this.activeDrag != null && this.activeDrag.handle.kind == HandleKind.TOPO_AXIS_ROTATE));
                        if (showRotGuides) {
                            float guideR = Math.max(1.1F, axialRange);
                            drawHorizontalRing(gui, proj, topoOrigin, guideR, 0x66FFCC44, 36);
                            drawVerticalAxisPlaneRing(gui, proj, topoOrigin, dir, guideR, 0x55FFDD66, 36);
                        }
                    }
                } else {
                    drawGreatCircle(gui, proj, topoOrigin, originRange, topo.metric(), ev.bounds, sCol, 0);
                    drawGreatCircle(gui, proj, topoOrigin, originRange, topo.metric(), ev.bounds, sCol, 1);
                    drawGreatCircle(gui, proj, topoOrigin, originRange, topo.metric(), ev.bounds, pCol, 2);
                }
            }
        }

        // 5. Volumetric Intensity Points
        if (this.showPoints) {
            renderIntensityPoints(gui, proj, previewCaster);
        }

        // 6. Directional Impulse / Orbit Vectors
        if (this.showVectors) {
            renderDirectionalVectors(gui, proj, component, previewCaster);
        }

        // 7. Anchor Visual Preview
        if (this.showAnchor && anchorEffect != null) {
            renderAnchorPreview(gui, proj, anchorEffect, vx, canvasTop, vw, canvasH);
        }

        // 8. Interactive 3D Manipulation Gizmos (for selected volume / topology + Caster Aim handle)
        buildGizmoHandles(proj, previewCaster, spanForGrid);
        if (this.activeDrag == null && mouseY >= canvasTop && mouseY < canvasBottom && mouseX >= vx && mouseX < vx + vw) {
            this.hoveredHandle = hitTestHandle(mouseX, mouseY);
        }
        renderGizmoHandles(gui, proj);

        // 9. Active Drag Guide + Live Floating Readout
        if (this.activeDrag != null) {
            GizmoHandle dh = this.activeDrag.handle;
            if (this.activeDrag.isRotationDrag()) {
                drawHorizontalRing(gui, proj, dh.origin, (float) Math.max(0.8, this.activeDrag.handleRadiusWorld), 0x55FFFFFF, 32);
            } else {
                drawSegment3D(gui, proj, dh.origin.subtract(dh.worldDir.scale(8.0)), dh.origin.add(dh.worldDir.scale(8.0)), 1.0F, 0x88FFFFFF);
            }
            if (!this.activeDrag.liveReadout.isEmpty()) {
                int rw = this.font.width(this.activeDrag.liveReadout) + 10;
                int rx = Math.clamp(mouseX + 12, vx + 4, vx + vw - rw - 4);
                int ry = Math.clamp(mouseY - 18, canvasTop + 4, canvasBottom - 16);
                gui.fill(rx, ry, rx + rw, ry + 14, 0xE8101420);
                DesignerTheme.drawBorder(gui, rx, ry, rw, 14, 0xFF77BBFF);
                gui.text(this.font, this.activeDrag.liveReadout, rx + 5, ry + 3, 0xFFFFFF88, true);
            }
        }

        // Subtle camera readout in bottom-left of canvas
        String camInfo = String.format(Locale.ROOT, "Yaw %.0f°  Pitch %.0f°  %.1fx  •  Drag handles | Orbit: LMB | Pan: MMB/Shift+RMB",
                Math.toDegrees(this.yaw), Math.toDegrees(this.pitch), this.userZoom);
        String clippedCam = DesignerTheme.trimToWidth(this.font, camInfo, vw - 12);
        gui.text(this.font, clippedCam, vx + 6, canvasBottom - 11, 0xAA8FA0BF, false);

        gui.disableScissor();

        if (this.paneFocused && this.focusedTargetIndex == 0) {
            gui.outline(vx + 1, canvasTop, vw - 2, canvasH, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
        }

        // --- Top & Bottom HUD Bars (+ optional Caster preset micro-strip) ---
        renderHudBars(gui, mouseX, mouseY);
    }

    public void renderTooltip(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        if (this.activeDrag != null) return;
        for (HudBtn btn : this.hudButtons) {
            if (!btn.tooltip().isEmpty() && DesignerTheme.hitTest(mouseX, mouseY, btn.x(), btn.y(), btn.w(), btn.h())) {
                gui.setTooltipForNextFrame(this.font, List.of(Component.literal(btn.tooltip())), Optional.empty(), mouseX, mouseY);
                return;
            }
        }
        if (this.hoveredHandle != null && !this.hoveredHandle.tooltip().isEmpty()) {
            gui.setTooltipForNextFrame(this.font, List.of(Component.literal(this.hoveredHandle.tooltip())), Optional.empty(), mouseX, mouseY);
        }
    }

    private void renderHudBars(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        int vx = this.x;
        int vy = this.y;
        int vw = this.w;
        int vh = this.h;

        // Top Bar background
        gui.fill(vx + 1, vy + 1, vx + vw - 1, vy + TOP_BAR_H, 0xCC0D111C);
        gui.fill(vx + 1, vy + TOP_BAR_H - 1, vx + vw - 1, vy + TOP_BAR_H, 0xFF2D364C);

        // Top-Left: Axis-Snap Bar [+X] [-X] [+Y] [-Y] [+Z] [-Z] [Iso]
        int bx = vx + 4;
        int by = vy + 3;
        int bh = 16;
        bx = addHudBtn(bx, by, 20, bh, "+X", DesignerShortcuts.withShortcutHint("Align camera to +X axis", Config.KEY_VIEWPORT_SNAP_SIDE), false, () -> snapCamera(90, 0));
        bx = addHudBtn(bx, by, 20, bh, "-X", "Align camera to -X axis", false, () -> snapCamera(-90, 0));
        bx = addHudBtn(bx, by, 20, bh, "+Y", DesignerShortcuts.withShortcutHint("Top-down (+Y) orthographic view", Config.KEY_VIEWPORT_SNAP_TOP), false, () -> snapCamera(0, 89));
        bx = addHudBtn(bx, by, 20, bh, "-Y", "Bottom-up (-Y) orthographic view", false, () -> snapCamera(0, -89));
        bx = addHudBtn(bx, by, 20, bh, "+Z", DesignerShortcuts.withShortcutHint("Align camera to +Z axis", Config.KEY_VIEWPORT_SNAP_FRONT), false, () -> snapCamera(0, 0));
        bx = addHudBtn(bx, by, 20, bh, "-Z", "Align camera to -Z axis", false, () -> snapCamera(180, 0));
        bx = addHudBtn(bx, by, 24, bh, "Iso", DesignerShortcuts.withShortcutHint("Reset to dimetric 3D view & clear pan", Config.KEY_VIEWPORT_RESET_CAMERA), false, this::resetCamera);

        // Top-Right: Independent Gizmo Toggles [Translate] [Scale] ([Rotate] when topology) + [Wld/Loc] + contextual pill
        int rx = vx + vw - 4;
        if (this.topologySelected) {
            int rw = this.font.width("Rotate") + 8;
            if (rx - rw > bx + 6) {
                rx -= rw;
                this.hudButtons.add(new HudBtn(rx, by, rw, bh, "Rotate",
                        "Toggle Rotate gizmo (Topology Axis)", this.gizmoRotate,
                        () -> this.gizmoRotate = !this.gizmoRotate));
                rx -= 2;
            }
        }
        int scw = this.font.width("Scale") + 8;
        if (rx - scw > bx + 6) {
            rx -= scw;
            this.hudButtons.add(new HudBtn(rx, by, scw, bh, "Scale",
                    "Toggle Scale gizmos (bounds & topology ranges)", this.gizmoScale,
                    () -> this.gizmoScale = !this.gizmoScale));
            rx -= 2;
        }
        int trw = this.font.width("Translate") + 8;
        if (rx - trw > bx + 6) {
            rx -= trw;
            this.hudButtons.add(new HudBtn(rx, by, trw, bh, "Translate",
                    "Toggle Translate gizmos (offset arrows)", this.gizmoTranslate,
                    () -> this.gizmoTranslate = !this.gizmoTranslate));
            rx -= 2;
        }

        // World / Local gizmo space toggle [Wld] / [Loc]
        String spaceLabel = this.localSpace ? "Loc" : "Wld";
        int sw = this.font.width(spaceLabel) + 8;
        if (rx - sw > bx + 6) {
            rx -= sw + 2;
            String spaceTip = DesignerShortcuts.withShortcutHint(
                    this.localSpace
                            ? "Gizmo space: Caster-Local (Fwd/Up/Right) — click to switch to World (X/Y/Z)"
                            : "Gizmo space: World (X/Y/Z) — click to switch to Caster-Local (Fwd/Up/Right)",
                    Config.KEY_VIEWPORT_TOGGLE_SPACE);
            this.hudButtons.add(new HudBtn(rx, by, sw, bh, spaceLabel, spaceTip, this.localSpace, this::toggleSpace));
        }

        // Contextual 1-click helper pills: [+Axis] (for spherical topology) or [->Cuboid] (for CubeShape)
        if (this.topologySelected && !isSelectedTopologyAxial() && this.onEnableTopologyAxis != null) {
            String axisLbl = "+Axis";
            int aw = this.font.width(axisLbl) + 8;
            if (rx - aw > bx + 6) {
                rx -= aw + 4;
                this.hudButtons.add(new HudBtn(rx, by, aw, bh, axisLbl,
                        "Enable a cylindrical axis on this topology to rotate & size it in 3D", false, this.onEnableTopologyAxis));
            }
        } else if (!this.topologySelected && isSelectedVolumeCube() && this.onConvertCubeToCuboid != null) {
            String convLabel = "->Cuboid";
            int cw = this.font.width(convLabel) + 8;
            if (rx - cw > bx + 8) {
                rx -= cw + 4;
                this.hudButtons.add(new HudBtn(rx, by, cw, bh, convLabel,
                        "Convert uniform Cube to Cuboid for independent per-axis face dragging", false, this.onConvertCubeToCuboid));
            }
        }

        // Optional in-canvas Caster orientation micro-strip (top-left of 3D canvas when Caster Dummy is visible)
        if (this.showCaster) {
            renderCasterPresetStrip(gui, vx + 4, vy + TOP_BAR_H + 4, vx + vw - 4);
        }

        // Bottom Bar background
        int botY = vy + vh - BOTTOM_BAR_H;
        gui.fill(vx + 1, botY, vx + vw - 1, vy + vh - 1, 0xCC0D111C);
        gui.fill(vx + 1, botY, vx + vw - 1, botY + 1, 0xFF2D364C);

        // Bottom-Right: Level Stepper [- Lv 1/5 +] & Snap badge
        int brx = vx + vw - 4;
        int bby = botY + 3;

        boolean rotSnap = this.activeDrag != null && this.activeDrag.isRotationDrag();
        String snapLabel = rotSnap
                ? String.format(Locale.ROOT, "Snap %.0f°", this.lastAngleSnapDeg)
                : String.format(Locale.ROOT, "Snap %.2f", this.lastSnapStep);
        int snapW = this.font.width(snapLabel) + 8;
        brx -= snapW;
        gui.fill(brx, bby, brx + snapW, bby + bh, 0x80182032);
        DesignerTheme.drawBorder(gui, brx, bby, snapW, bh, 0xFF3A4660);
        gui.centeredText(this.font, snapLabel, brx + snapW / 2, bby + 4, 0xFF9EB0D0);
        brx -= 4;

        // [+] level
        brx -= 16;
        this.hudButtons.add(new HudBtn(brx, bby, 16, bh, "+",
                DesignerShortcuts.withShortcutHint("Increase preview level", Config.KEY_VIEWPORT_LEVEL_UP),
                false, () -> stepPreviewLevel(1)));

        String lvlStr = "Lv " + this.previewLevel + "/" + this.maxPreviewLevel;
        int lvlW = Math.max(36, this.font.width(lvlStr) + 8);
        brx -= lvlW;
        gui.fill(brx, bby, brx + lvlW, bby + bh, 0xA0101018);
        DesignerTheme.drawBorder(gui, brx, bby, lvlW, bh, 0xFF444455);
        gui.centeredText(this.font, lvlStr, brx + lvlW / 2, bby + 4, 0xFFFFFF88);

        // [-] level
        brx -= 16;
        this.hudButtons.add(new HudBtn(brx, bby, 16, bh, "-",
                DesignerShortcuts.withShortcutHint("Decrease preview level", Config.KEY_VIEWPORT_LEVEL_DOWN),
                false, () -> stepPreviewLevel(-1)));
        brx -= 6;

        // Bottom-Left: Layer Toggles [Grid] [Box] [Topo] [Pts] [Vec] [Anc] [Cast]
        int lx = vx + 4;
        lx = addLayerBtn(lx, bby, bh, brx, "Grid", "Toggle ground reference grid", this.showGrid, () -> this.showGrid = !this.showGrid);
        lx = addLayerBtn(lx, bby, bh, brx, "Box", "Toggle volume bounding boxes", this.showBounds, () -> this.showBounds = !this.showBounds);
        lx = addLayerBtn(lx, bby, bh, brx, "Topo", "Toggle topology rings & axes", this.showTopology, () -> this.showTopology = !this.showTopology);
        lx = addLayerBtn(lx, bby, bh, brx, "Pts", "Toggle volumetric intensity heatmap", this.showPoints, () -> this.showPoints = !this.showPoints);
        lx = addLayerBtn(lx, bby, bh, brx, "Vec", "Toggle directional impulse vectors", this.showVectors, () -> this.showVectors = !this.showVectors);
        lx = addLayerBtn(lx, bby, bh, brx, "Anc", "Toggle anchor visual & pulse ring", this.showAnchor, () -> this.showAnchor = !this.showAnchor);
        addLayerBtn(lx, bby, bh, brx, "Cast", "Toggle Caster Dummy & local Forward/Up/Right axes", this.showCaster, () -> {
            this.showCaster = !this.showCaster;
            this.casterManualOverride = true;
        });

        // Render all HUD buttons (including Caster micro-strip pills)
        for (int i = 0; i < this.hudButtons.size(); i++) {
            HudBtn btn = this.hudButtons.get(i);
            boolean hover = DesignerTheme.hitTest(mouseX, mouseY, btn.x(), btn.y(), btn.w(), btn.h());
            boolean focused = this.paneFocused && this.focusedTargetIndex == i + 1;
            int bg = btn.active()
                    ? ((hover || focused) ? 0xCC3B5D9E : 0xBB2C487D)
                    : ((hover || focused) ? 0xCC2C354C : 0xAA191F2E);
            int border = btn.active() ? 0xFF77B4FF : ((hover || focused) ? 0xFF6B7BA0 : 0xFF3A445C);
            int txt = btn.active() ? 0xFFFFFFFF : ((hover || focused) ? 0xFFE6EEFF : 0xFFAAB6CC);
            gui.fill(btn.x(), btn.y(), btn.x() + btn.w(), btn.y() + btn.h(), bg);
            DesignerTheme.drawBorder(gui, btn.x(), btn.y(), btn.w(), btn.h(), border);
            if (focused) {
                gui.outline(btn.x() - 1, btn.y() - 1, btn.w() + 2, btn.h() + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            int textY = btn.y() + Math.max(2, (btn.h() - 8) / 2);
            gui.centeredText(this.font, btn.label(), btn.x() + btn.w() / 2, textY, txt);
        }
    }

    private void renderCasterPresetStrip(GuiGraphicsExtractor gui, int leftX, int topY, int maxRight) {
        int stripH = 14;
        String prefix = "Caster:";
        int prefixW = this.font.width(prefix) + 6;
        if (leftX + prefixW + 40 > maxRight) return;

        // Subtle backing pill behind prefix label
        gui.fill(leftX, topY, leftX + prefixW, topY + stripH, 0x99101624);
        DesignerTheme.drawBorder(gui, leftX, topY, prefixW, stripH, 0xFF335577);
        gui.text(this.font, prefix, leftX + 3, topY + 3, LOCAL_FWD_COL, false);

        int cx = leftX + prefixW + 2;
        cx = addCasterPresetBtn(cx, topY, stripH, maxRight, "N", "Face North (-Z, Yaw 180°)",
                isCasterAngles(180.0F, 0.0F), () -> setCasterAngles(180.0F, 0.0F));
        cx = addCasterPresetBtn(cx, topY, stripH, maxRight, "S", "Face South (+Z, Yaw 0°)",
                isCasterAngles(0.0F, 0.0F), () -> setCasterAngles(0.0F, 0.0F));
        cx = addCasterPresetBtn(cx, topY, stripH, maxRight, "E", "Face East (+X, Yaw -90°)",
                isCasterAngles(-90.0F, 0.0F), () -> setCasterAngles(-90.0F, 0.0F));
        cx = addCasterPresetBtn(cx, topY, stripH, maxRight, "W", "Face West (-X, Yaw 90°)",
                isCasterAngles(90.0F, 0.0F), () -> setCasterAngles(90.0F, 0.0F));
        cx = addCasterPresetBtn(cx, topY, stripH, maxRight, "Up", "Look Straight Up (Pitch -90°)",
                Math.abs(this.casterPitchDeg + 90.0F) < 2.0F, () -> setCasterAngles(this.casterYawDeg, -90.0F));
        cx = addCasterPresetBtn(cx, topY, stripH, maxRight, "Dn", "Look Straight Down (Pitch +90°)",
                Math.abs(this.casterPitchDeg - 90.0F) < 2.0F, () -> setCasterAngles(this.casterYawDeg, 90.0F));
        addCasterPresetBtn(cx, topY, stripH, maxRight, "Rst", "Reset Caster orientation to South / Level",
                false, () -> setCasterAngles(0.0F, 0.0F));
    }

    private int addCasterPresetBtn(int x, int y, int h, int maxRight, String label, String tip, boolean active, Runnable onClick) {
        int bw = Math.max(13, this.font.width(label) + 6);
        if (x + bw > maxRight) return x;
        this.hudButtons.add(new HudBtn(x, y, bw, h, label, tip, active, onClick));
        return x + bw + 1;
    }

    private boolean isCasterAngles(float targetYaw, float targetPitch) {
        float dy = Math.abs(wrapDegrees(this.casterYawDeg - targetYaw));
        float dp = Math.abs(this.casterPitchDeg - targetPitch);
        return dy < 2.0F && dp < 2.0F;
    }

    private void setCasterAngles(float yawDeg, float pitchDeg) {
        this.casterYawDeg = wrapDegrees(yawDeg);
        this.casterPitchDeg = Math.clamp(pitchDeg, -90.0F, 90.0F);
    }

    private int addHudBtn(int x, int y, int w, int h, String label, String tip, boolean active, Runnable onClick) {
        this.hudButtons.add(new HudBtn(x, y, w, h, label, tip, active, onClick));
        return x + w + 2;
    }

    private int addLayerBtn(int x, int y, int h, int maxRight, String label, String tip, boolean active, Runnable onClick) {
        int bw = this.font.width(label) + 7;
        if (x + bw > maxRight) return x;
        this.hudButtons.add(new HudBtn(x, y, bw, h, label, tip, active, onClick));
        return x + bw + 2;
    }

    // -------------------------------------------------------------------------
    // 3D Gizmo Construction & Rendering
    // -------------------------------------------------------------------------

    private void buildGizmoHandles(Projection proj, Entity previewCaster, double spanForGrid) {
        // Always expose draggable Caster Aim handle when the Caster Dummy is shown
        if (this.showCaster) {
            Vec3 cFwd = getCasterForward(previewCaster);
            float basisLen = Math.max(1.15F, (float) (spanForGrid * 0.19));
            float aimLen = Math.max(1.50F, basisLen * 1.18F);
            Vec3 aimTip = cFwd.scale(aimLen);
            ScreenPt sp = proj.project(aimTip);
            String tip = String.format(Locale.ROOT,
                    "Drag to aim preview Caster Dummy (Yaw %.0f° %s, Pitch %.0f° • Shift: 5°, Ctrl: 45° • preview only)",
                    this.casterYawDeg, compassLabel(this.casterYawDeg, this.casterPitchDeg), this.casterPitchDeg);
            this.handles.add(new GizmoHandle(HandleKind.CASTER_AIM, Vec3.ZERO, aimTip, cFwd,
                    sp.sx, sp.sy, sp.depth, LOCAL_FWD_COL, HandleVisual.ROTATE_ORB, false, "Aim", tip));
        }

        if (this.volumesJson == null || this.selectedVolumeIndex < 0 || this.selectedVolumeIndex >= this.volumesJson.size()) return;
        if (this.selectedVolumeIndex >= this.lastEvaluatedVolumes.size()) return;
        JsonElement volEl = this.volumesJson.get(this.selectedVolumeIndex);
        if (!volEl.isJsonObject()) return;
        JsonObject volObj = volEl.getAsJsonObject();
        EvaluatedVolume ev = this.lastEvaluatedVolumes.get(this.selectedVolumeIndex);

        boolean allowMove = this.gizmoTranslate;
        boolean allowResize = this.gizmoScale;
        boolean allowRotate = this.gizmoRotate;

        Vec3 cFwd = getCasterForward(previewCaster);
        Vec3 cUp = getCasterUp(previewCaster);
        Vec3 cRight = getCasterRight(previewCaster);

        if (this.topologySelected) {
            if (ev.topology == null || !volObj.has("topology") || !volObj.get("topology").isJsonObject()) return;
            JsonObject topoObj = volObj.getAsJsonObject("topology");
            Vec3 topoOrigin = ev.topology.getOrigin(this.previewLevel, previewCaster, ev.evalCenter);
            float arrowLen = Math.max(0.85F, 34.0F / Math.max(4.0F, proj.pixelsPerBlock));

            if (allowMove) {
                JsonObject origOff = topoObj.has("origin_offset") && topoObj.get("origin_offset").isJsonObject()
                        ? topoObj.getAsJsonObject("origin_offset") : null;
                if (this.localSpace) {
                    addMoveHandle(proj, HandleKind.TOPO_MOVE_FWD, topoOrigin, cFwd, arrowLen, LOCAL_FWD_COL, "F",
                            origOff != null ? origOff.get("forward") : null, "Drag to shift Topology Origin along Caster Forward");
                    addMoveHandle(proj, HandleKind.TOPO_MOVE_UP, topoOrigin, cUp, arrowLen, LOCAL_UP_COL, "U",
                            origOff != null ? origOff.get("up") : null, "Drag to shift Topology Origin along Caster Up");
                    addMoveHandle(proj, HandleKind.TOPO_MOVE_RIGHT, topoOrigin, cRight, arrowLen, LOCAL_RIGHT_COL, "R",
                            origOff != null ? origOff.get("right") : null, "Drag to shift Topology Origin along Caster Right");
                } else {
                    addMoveHandle(proj, HandleKind.TOPO_MOVE_X, topoOrigin, new Vec3(1, 0, 0), arrowLen, AXIS_X_COL, "X",
                            origOff != null ? origOff.get("x") : null, "Drag to shift Topology Origin X");
                    addMoveHandle(proj, HandleKind.TOPO_MOVE_Y, topoOrigin, new Vec3(0, 1, 0), arrowLen, AXIS_Y_COL, "Y",
                            origOff != null ? origOff.get("y") : null, "Drag to shift Topology Origin Y");
                    addMoveHandle(proj, HandleKind.TOPO_MOVE_Z, topoOrigin, new Vec3(0, 0, 1), arrowLen, AXIS_Z_COL, "Z",
                            origOff != null ? origOff.get("z") : null, "Drag to shift Topology Origin Z");
                }
            }

            float oRange = ev.topology.originRange().calculate(this.previewLevel);
            if (ev.topology.axis().isPresent()) {
                Vec3 dir = ev.topology.axis().get().resolve(this.previewLevel, previewCaster);
                if (dir.lengthSqr() > 0.0001D) {
                    dir = dir.normalize();
                    float aRange = ev.topology.axialRange().map(v -> v.calculate(this.previewLevel)).orElse(oRange);
                    float rRange = ev.topology.radialRange().map(v -> v.calculate(this.previewLevel)).orElse(oRange);

                    if (allowResize) {
                        Vec3 perp = Math.abs(dir.y) < 0.9 ? dir.cross(new Vec3(0, 1, 0)).normalize() : dir.cross(new Vec3(1, 0, 0)).normalize();
                        addRangeHandle(proj, HandleKind.TOPO_AXIAL_RANGE, topoOrigin, dir, aRange, TOPO_AXIAL_COL, "A",
                                topoObj.get("axial_range"), "Drag to resize Topology Axial Range");
                        addRangeHandle(proj, HandleKind.TOPO_RADIAL_RANGE, topoOrigin, perp, rRange, TOPO_RANGE_COL, "R",
                                topoObj.get("radial_range"), "Drag to resize Topology Radial Range");
                    }

                    if (allowRotate) {
                        JsonObject axisObj = topoObj.has("axis") && topoObj.get("axis").isJsonObject()
                                ? topoObj.getAsJsonObject("axis") : null;
                        LbvEditCheck axisCheck = checkAxisEditable(axisObj);
                        float extraStem = Math.max(0.55F, 22.0F / Math.max(4.0F, proj.pixelsPerBlock));
                        float tipDist = Math.max(0.7F, aRange) + (allowResize ? extraStem : 0.0F);
                        Vec3 stemOrigin = allowResize ? topoOrigin.add(dir.scale(Math.max(0.4, aRange))) : topoOrigin;
                        Vec3 rotPos = topoOrigin.add(dir.scale(tipDist));
                        ScreenPt sp = proj.project(rotPos);
                        String spaceTag = this.localSpace ? "Local Fwd/Up/Right" : "World X/Y/Z";
                        String tipText = axisCheck.editable()
                                ? "Drag to rotate Topology Axis in 3D (" + spaceTag + " • Shift: 5°, Ctrl: 45°)"
                                : "Locked: topology axis uses non-linear formula (" + axisCheck.formulaType() + "). Edit in Curated Form.";
                        this.handles.add(new GizmoHandle(HandleKind.TOPO_AXIS_ROTATE, stemOrigin, rotPos, dir,
                                sp.sx, sp.sy, sp.depth, axisCheck.editable() ? TOPO_ROTATE_COL : LOCKED_COL,
                                HandleVisual.ROTATE_ORB, !axisCheck.editable(), "Axis", tipText));
                    }
                }
            } else if (allowResize) {
                addRangeHandle(proj, HandleKind.TOPO_ORIGIN_RANGE, topoOrigin, new Vec3(1, 0, 0), oRange, TOPO_RANGE_COL, "R",
                        topoObj.get("origin_range"), "Drag to resize Topology Origin Range");
            }
            return;
        }

        // Volume Selected: Translation Arrows + 6 Face-Normal Resize Handles
        AABB b = ev.bounds;
        Vec3 center = b.getCenter();
        float arrowLen = Math.max(0.85F, 36.0F / Math.max(4.0F, proj.pixelsPerBlock));

        if (allowMove) {
            JsonObject offObj = volObj.has("offset") && volObj.get("offset").isJsonObject()
                    ? volObj.getAsJsonObject("offset") : null;
            if (this.localSpace) {
                addMoveHandle(proj, HandleKind.VOL_MOVE_FWD, center, cFwd, arrowLen, LOCAL_FWD_COL, "F",
                        offObj != null ? offObj.get("forward") : null, "Drag to move Volume along Caster Forward");
                addMoveHandle(proj, HandleKind.VOL_MOVE_UP, center, cUp, arrowLen, LOCAL_UP_COL, "U",
                        offObj != null ? offObj.get("up") : null, "Drag to move Volume along Caster Up");
                addMoveHandle(proj, HandleKind.VOL_MOVE_RIGHT, center, cRight, arrowLen, LOCAL_RIGHT_COL, "R",
                        offObj != null ? offObj.get("right") : null, "Drag to move Volume along Caster Right");
            } else {
                addMoveHandle(proj, HandleKind.VOL_MOVE_X, center, new Vec3(1, 0, 0), arrowLen, AXIS_X_COL, "X",
                        offObj != null ? offObj.get("x") : null, "Drag to move Volume along X");
                addMoveHandle(proj, HandleKind.VOL_MOVE_Y, center, new Vec3(0, 1, 0), arrowLen, AXIS_Y_COL, "Y",
                        offObj != null ? offObj.get("y") : null, "Drag to move Volume along Y");
                addMoveHandle(proj, HandleKind.VOL_MOVE_Z, center, new Vec3(0, 0, 1), arrowLen, AXIS_Z_COL, "Z",
                        offObj != null ? offObj.get("z") : null, "Drag to move Volume along Z");
            }
        }

        if (allowResize && volObj.has("shape") && volObj.get("shape").isJsonObject()) {
            JsonObject shape = volObj.getAsJsonObject("shape");
            String shapeType = shape.has("type") && shape.get("type").isJsonPrimitive() ? shape.get("type").getAsString() : "";
            addFaceHandle(proj, HandleKind.VOL_FACE_POS_X, new Vec3(b.maxX, center.y, center.z), new Vec3(1, 0, 0), AXIS_X_COL, "+X", shape, shapeType, 'x', previewCaster);
            addFaceHandle(proj, HandleKind.VOL_FACE_NEG_X, new Vec3(b.minX, center.y, center.z), new Vec3(-1, 0, 0), AXIS_X_COL, "-X", shape, shapeType, 'x', previewCaster);
            addFaceHandle(proj, HandleKind.VOL_FACE_POS_Y, new Vec3(center.x, b.maxY, center.z), new Vec3(0, 1, 0), AXIS_Y_COL, "+Y", shape, shapeType, 'y', previewCaster);
            addFaceHandle(proj, HandleKind.VOL_FACE_NEG_Y, new Vec3(center.x, b.minY, center.z), new Vec3(0, -1, 0), AXIS_Y_COL, "-Y", shape, shapeType, 'y', previewCaster);
            addFaceHandle(proj, HandleKind.VOL_FACE_POS_Z, new Vec3(center.x, center.y, b.maxZ), new Vec3(0, 0, 1), AXIS_Z_COL, "+Z", shape, shapeType, 'z', previewCaster);
            addFaceHandle(proj, HandleKind.VOL_FACE_NEG_Z, new Vec3(center.x, center.y, b.minZ), new Vec3(0, 0, -1), AXIS_Z_COL, "-Z", shape, shapeType, 'z', previewCaster);
        }
    }

    private LbvEditCheck checkAxisEditable(JsonObject axisObj) {
        if (axisObj == null) return new LbvEditCheck(true, "constant");
        String[] keys = this.localSpace
                ? new String[]{"forward", "up", "right", "x", "y", "z"}
                : new String[]{"x", "y", "z", "forward", "up", "right"};
        for (String k : keys) {
            if (axisObj.has(k)) {
                LbvEditCheck c = inspectLbv(axisObj.get(k));
                if (!c.editable()) return c;
            }
        }
        return new LbvEditCheck(true, "constant");
    }

    private void addMoveHandle(Projection proj, HandleKind kind, Vec3 origin, Vec3 dir, float len, int color, String axisLetter, JsonElement lbvEl, String baseTip) {
        LbvEditCheck check = inspectLbv(lbvEl);
        Vec3 tip = origin.add(dir.scale(len));
        ScreenPt sp = proj.project(tip);
        String tipText = check.editable()
                ? baseTip + " (Shift: 0.05, Ctrl: 1.0)"
                : "Locked: non-linear formula (" + check.formulaType() + "). Edit in Curated Form.";
        this.handles.add(new GizmoHandle(kind, origin, tip, dir, sp.sx, sp.sy, sp.depth,
                check.editable() ? color : LOCKED_COL, HandleVisual.MOVE_ARROW, !check.editable(), axisLetter, tipText));
    }

    private void addRangeHandle(Projection proj, HandleKind kind, Vec3 origin, Vec3 dir, float range, int color, String label, JsonElement lbvEl, String baseTip) {
        LbvEditCheck check = inspectLbv(lbvEl);
        Vec3 pos = origin.add(dir.scale(Math.max(0.4, range)));
        ScreenPt sp = proj.project(pos);
        String tipText = check.editable()
                ? baseTip + " (Shift: 0.05, Ctrl: 1.0)"
                : "Locked: non-linear formula (" + check.formulaType() + "). Edit in Curated Form.";
        this.handles.add(new GizmoHandle(kind, origin, pos, dir, sp.sx, sp.sy, sp.depth,
                check.editable() ? color : LOCKED_COL, HandleVisual.FACE_KNOB, !check.editable(), label, tipText));
    }

    private void addFaceHandle(Projection proj, HandleKind kind, Vec3 faceCenter, Vec3 normal, int color, String label, JsonObject shape, String shapeType, char axis, Entity previewCaster) {
        String key = shapeKeyForAxis(shapeType, axis, previewCaster);
        if (key == null) return;
        LbvEditCheck check = inspectLbv(shape.get(key));
        float stemLen = Math.max(0.25F, 12.0F / Math.max(4.0F, proj.pixelsPerBlock));
        Vec3 knobPos = faceCenter.add(normal.scale(stemLen));
        ScreenPt sp = proj.project(knobPos);
        String tipText;
        if (!check.editable()) {
            tipText = "Locked: non-linear formula (" + check.formulaType() + "). Edit in Curated Form.";
        } else if (shapeType.endsWith(":cube") || "cube".equals(shapeType)) {
            tipText = "Drag " + label + " to scale Cube uniformly (click ->Cuboid for per-axis resize)";
        } else if (shapeType.endsWith(":cuboid") || "cuboid".equals(shapeType)) {
            tipText = "Drag " + label + " face to elongate (hold Alt to resize symmetrically)";
        } else {
            tipText = "Drag " + label + " face to resize " + key;
        }
        this.handles.add(new GizmoHandle(kind, faceCenter, knobPos, normal, sp.sx, sp.sy, sp.depth,
                check.editable() ? color : LOCKED_COL, HandleVisual.FACE_KNOB, !check.editable(), label, tipText));
    }

    private void renderGizmoHandles(GuiGraphicsExtractor gui, Projection proj) {
        // Draw back-to-front by depth
        List<GizmoHandle> sorted = new ArrayList<>(this.handles);
        sorted.sort(Comparator.comparingDouble(GizmoHandle::depth));

        for (GizmoHandle h : sorted) {
            boolean active = (this.activeDrag != null && this.activeDrag.handle.kind == h.kind)
                    || (this.activeDrag == null && this.hoveredHandle == h);
            int col = active ? 0xFFFFFFFF : h.color;

            if (h.visual == HandleVisual.MOVE_ARROW) {
                drawSegment3D(gui, proj, h.origin, h.worldPos, active ? 2.6F : 2.0F, col);
                int ix = Math.round(h.sx);
                int iy = Math.round(h.sy);
                int r = active ? 5 : 4;
                gui.fill(ix - r, iy - r, ix + r + 1, iy + r + 1, 0xEE101420);
                gui.fill(ix - r + 1, iy - r + 1, ix + r, iy + r, h.color);
                if (active) {
                    DesignerTheme.drawBorder(gui, ix - r - 1, iy - r - 1, r * 2 + 3, r * 2 + 3, 0xFFFFFFFF);
                }
                gui.text(this.font, h.shortLabel, ix + r + 2, iy - 4, col, true);
            } else if (h.visual == HandleVisual.ROTATE_ORB) {
                drawSegment3D(gui, proj, h.origin, h.worldPos, active ? 2.4F : 1.7F, col);
                int ix = Math.round(h.sx);
                int iy = Math.round(h.sy);
                int r = active ? 6 : 5;
                // Rotated diamond/orb badge for 3D rotational handles
                gui.fill(ix - r, iy - 2, ix + r + 1, iy + 3, 0xF00B0F1A);
                gui.fill(ix - 2, iy - r, ix + 3, iy + r + 1, 0xF00B0F1A);
                gui.fill(ix - (r - 1), iy - (r - 1), ix + r, iy + r, 0xF00B0F1A);
                gui.fill(ix - (r - 2), iy - (r - 2), ix + (r - 1), iy + (r - 1), h.color);
                DesignerTheme.drawBorder(gui, ix - (r - 1), iy - (r - 1), (r - 1) * 2 + 1, (r - 1) * 2 + 1, active ? 0xFFFFFFFF : h.color);
                gui.text(this.font, h.shortLabel, ix + r + 2, iy - 4, col, true);
            } else {
                // Outward normal stem + face-center handle knob
                drawSegment3D(gui, proj, h.origin, h.worldPos, active ? 2.2F : 1.4F, col);
                int ix = Math.round(h.sx);
                int iy = Math.round(h.sy);
                int r = active ? 5 : 4;
                gui.fill(ix - r, iy - r, ix + r + 1, iy + r + 1, 0xF00B0F1A);
                gui.fill(ix - r + 1, iy - r + 1, ix + r, iy + r, h.color);
                DesignerTheme.drawBorder(gui, ix - r, iy - r, r * 2 + 1, r * 2 + 1, active ? 0xFFFFFFFF : 0xCC111622);
                if (active) {
                    gui.text(this.font, h.shortLabel, ix + r + 3, iy - 4, 0xFFFFFFFF, true);
                }
            }
        }
    }

    private GizmoHandle hitTestHandle(double mx, double my) {
        GizmoHandle best = null;
        double bestDepth = Double.NEGATIVE_INFINITY;
        double hitRadiusSq = 9.5 * 9.5;
        for (GizmoHandle h : this.handles) {
            double dx = mx - h.sx;
            double dy = my - h.sy;
            if (dx * dx + dy * dy <= hitRadiusSq && h.depth >= bestDepth) {
                bestDepth = h.depth;
                best = h;
            }
        }
        return best;
    }

    // -------------------------------------------------------------------------
    // Mouse Input & Drag Mutation Math
    // -------------------------------------------------------------------------

    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (!isMouseOver(event.x(), event.y())) return false;
        double mx = event.x();
        double my = event.y();

        // 1. HUD buttons (including in-canvas Caster orientation micro-strip)
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < this.hudButtons.size(); i++) {
                HudBtn btn = this.hudButtons.get(i);
                if (DesignerTheme.hitTest(mx, my, btn.x(), btn.y(), btn.w(), btn.h())) {
                    this.paneFocused = true;
                    this.focusedTargetIndex = i + 1;
                    DesignerTheme.playClickSound();
                    btn.onClick().run();
                    notifyNarrationChanged();
                    return true;
                }
            }
        }

        // 2. Inside 3D canvas area
        int canvasTop = this.y + TOP_BAR_H;
        int canvasBottom = this.y + this.h - BOTTOM_BAR_H;
        if (my < canvasTop || my >= canvasBottom) return true;
        this.paneFocused = true;
        this.focusedTargetIndex = 0;

        // Middle-click or Shift+Right-click -> Pan
        if (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE || (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && event.hasShiftDown())) {
            this.panning = true;
            return true;
        }

        // Right-click -> Reset camera
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            resetCamera();
            return true;
        }

        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            // Check 3D gizmo handles first
            GizmoHandle hit = hitTestHandle(mx, my);
            if (hit != null) {
                if (hit.locked) {
                    return true;
                }
                if (this.lastProjection != null) {
                    if (hit.kind == HandleKind.CASTER_AIM) {
                        double radius = Math.max(0.8, hit.worldPos.distanceTo(hit.origin));
                        this.activeDrag = new ActiveDrag(hit, this.lastProjection, mx, my, null, "Aim Caster Dummy",
                                hit.worldDir.normalize(), this.casterYawDeg, this.casterPitchDeg, radius);
                        DesignerTheme.playClickSound();
                        return true;
                    }
                    if (this.volumesJson != null
                            && this.selectedVolumeIndex >= 0 && this.selectedVolumeIndex < this.volumesJson.size()
                            && this.volumesJson.get(this.selectedVolumeIndex).isJsonObject()) {
                        JsonObject volSnap = this.volumesJson.get(this.selectedVolumeIndex).getAsJsonObject().deepCopy();
                        String action = describeDragAction(hit.kind);
                        Vec3 dir = hit.worldDir.lengthSqr() > 1e-6 ? hit.worldDir.normalize() : new Vec3(0, 1, 0);
                        float[] yp = anglesFromDir(dir, 0.0F);
                        Vec3 pivot = hit.kind == HandleKind.TOPO_AXIS_ROTATE && this.selectedVolumeIndex < this.lastEvaluatedVolumes.size()
                                && this.lastEvaluatedVolumes.get(this.selectedVolumeIndex).topology != null
                                ? this.lastEvaluatedVolumes.get(this.selectedVolumeIndex).topology.getOrigin(
                                        this.previewLevel, getPreviewCaster(), this.lastEvaluatedVolumes.get(this.selectedVolumeIndex).evalCenter)
                                : hit.origin;
                        double radius = Math.max(0.8, hit.worldPos.distanceTo(pivot));
                        this.activeDrag = new ActiveDrag(hit, this.lastProjection, mx, my, volSnap, action, dir, yp[0], yp[1], radius);
                        DesignerTheme.playClickSound();
                        return true;
                    }
                }
            }

            if (isDoubleClick) {
                resetCamera();
                return true;
            }

            // Otherwise check if user clicked another volume's center to pick it, else orbit
            if (this.lastProjection != null && this.lastEvaluatedVolumes.size() > 1 && this.onVolumePicked != null) {
                for (int i = 0; i < this.lastEvaluatedVolumes.size(); i++) {
                    if (i == this.selectedVolumeIndex) continue;
                    ScreenPt c = this.lastProjection.project(this.lastEvaluatedVolumes.get(i).bounds.getCenter());
                    double dx = mx - c.sx;
                    double dy = my - c.sy;
                    if (dx * dx + dy * dy <= 10.0 * 10.0) {
                        this.onVolumePicked.accept(i);
                        return true;
                    }
                }
            }

            this.orbiting = true;
            return true;
        }

        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.activeDrag != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            applyActiveDrag(event.x(), event.y(), event.hasShiftDown(), event.hasControlDown(), event.hasAltDown());
            return true;
        }
        if (this.panning) {
            float scale = this.lastProjection != null ? Math.max(4.0F, this.lastProjection.pixelsPerBlock) : 20.0F;
            double dRight = -dx / scale;
            double dUp = dy / scale;
            double cosY = Math.cos(this.yaw), sinY = Math.sin(this.yaw);
            double cosP = Math.cos(this.pitch), sinP = Math.sin(this.pitch);
            // Inverse of Projection's view axes:
            // screen +X = (cosY, 0, -sinY)
            // screen +Y (up in world) = (-sinY*sinP, cosP, -cosY*sinP)
            Vec3 rightAxis = new Vec3(cosY, 0, -sinY);
            Vec3 upAxis = new Vec3(-sinY * sinP, cosP, -cosY * sinP);
            this.panOffset = this.panOffset.add(rightAxis.scale(dRight)).add(upAxis.scale(dUp));
            return true;
        }
        if (this.orbiting && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.yaw += (float) (dx * 0.012);
            this.pitch = Math.clamp(this.pitch + (float) (dy * 0.012), (float) Math.toRadians(-89.0), (float) Math.toRadians(89.0));
            return true;
        }
        return false;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.activeDrag != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            ActiveDrag done = this.activeDrag;
            this.activeDrag = null;
            this.lastSnapStep = 0.25;
            this.lastAngleSnapDeg = 15.0;
            if (done.mutated && this.onDragCommit != null) {
                this.onDragCommit.accept(done.actionLabel);
            }
            return true;
        }
        if (this.panning && (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE || event.button() == InputConstants.MOUSE_BUTTON_RIGHT)) {
            this.panning = false;
            return true;
        }
        if (this.orbiting && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.orbiting = false;
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isMouseOver(mouseX, mouseY)) return false;
        this.userZoom = Math.clamp(this.userZoom * (scrollY > 0 ? 1.12F : 0.89F), 0.35F, 5.0F);
        return true;
    }

    private void applyActiveDrag(double mx, double my, boolean shift, boolean ctrl, boolean alt) {
        ActiveDrag drag = this.activeDrag;
        if (drag == null) return;

        if (drag.isRotationDrag()) {
            applyRotationDrag(drag, mx, my, shift, ctrl);
            return;
        }

        if (this.volumesJson == null
                || this.selectedVolumeIndex < 0 || this.selectedVolumeIndex >= this.volumesJson.size()) return;

        // Project 1 world unit along the handle's drag direction into screen space
        ScreenPt p0 = drag.frozenProj.project(drag.handle.worldPos);
        ScreenPt p1 = drag.frozenProj.project(drag.handle.worldPos.add(drag.handle.worldDir));
        double ux = p1.sx - p0.sx;
        double uy = p1.sy - p0.sy;
        double uLenSq = ux * ux + uy * uy;
        if (uLenSq < 4.0) {
            // Axis is nearly perpendicular to view plane (edge-on)
            return;
        }

        double totalDx = mx - drag.startMouseX;
        double totalDy = my - drag.startMouseY;
        double rawDelta = (totalDx * ux + totalDy * uy) / uLenSq;

        double snap = shift ? 0.05 : (ctrl ? 1.0 : 0.25);
        this.lastSnapStep = snap;
        double snappedDelta = Math.round(rawDelta / snap) * snap;
        // Clean floating point noise
        snappedDelta = Math.round(snappedDelta * 1000.0) / 1000.0;
        if (!Double.isNaN(drag.lastDeltaBlocks) && Math.abs(snappedDelta - drag.lastDeltaBlocks) < 1e-6 && drag.mutated) {
            return;
        }
        drag.lastDeltaBlocks = snappedDelta;

        // Apply delta cleanly onto a fresh copy of the drag-start volume snapshot so snapping is exact & drift-free
        JsonObject volCopy = drag.volumeStartSnapshot.deepCopy();
        String readout = applyDeltaToVolumeJson(volCopy, drag.handle.kind, snappedDelta, alt, getPreviewCaster());
        if (readout == null) return;

        this.volumesJson.set(this.selectedVolumeIndex, volCopy);
        drag.liveReadout = readout;
        drag.mutated = true;
        if (this.onLiveMutation != null) {
            this.onLiveMutation.run();
        }
    }

    private void applyRotationDrag(ActiveDrag drag, double mx, double my, boolean shift, boolean ctrl) {
        double totalDx = mx - drag.startMouseX;
        double totalDy = my - drag.startMouseY;
        double distPx = Math.hypot(totalDx, totalDy);

        double degSnap = shift ? 5.0 : (ctrl ? 45.0 : 15.0);
        this.lastAngleSnapDeg = degSnap;

        Vec3 rotatedDir = drag.startDir;
        if (distPx > 1.5) {
            Projection p = drag.frozenProj;
            Vec3 camRight = new Vec3(p.cosY, 0.0, -p.sinY);
            Vec3 camUp = new Vec3(-p.sinY * p.sinP, p.cosP, -p.cosY * p.sinP);
            Vec3 camTowardViewer = new Vec3(p.sinY * p.cosP, p.sinP, p.cosY * p.cosP);

            Vec3 dragWorld = camRight.scale(totalDx).add(camUp.scale(-totalDy));
            if (dragWorld.lengthSqr() > 1e-6) {
                Vec3 dragUnit = dragWorld.normalize();
                Vec3 rotAxis = drag.startDir.cross(dragUnit);
                if (rotAxis.lengthSqr() < 1e-4) {
                    rotAxis = camTowardViewer.cross(dragUnit);
                }
                if (rotAxis.lengthSqr() > 1e-6) {
                    rotAxis = rotAxis.normalize();
                    double radiusPx = Math.max(30.0, drag.handleRadiusWorld * p.pixelsPerBlock);
                    double theta = distPx / radiusPx;
                    Quaternionf q = new Quaternionf().fromAxisAngleRad((float) rotAxis.x, (float) rotAxis.y, (float) rotAxis.z, (float) theta);
                    Vector3f v = new Vector3f((float) drag.startDir.x, (float) drag.startDir.y, (float) drag.startDir.z);
                    v.rotate(q);
                    rotatedDir = new Vec3(v.x(), v.y(), v.z()).normalize();
                }
            }
        }

        float[] rawAngles = anglesFromDir(rotatedDir, drag.startYawDeg);
        float snappedYaw = wrapDegrees((float) (Math.round(rawAngles[0] / degSnap) * degSnap));
        float snappedPitch = Math.clamp((float) (Math.round(rawAngles[1] / degSnap) * degSnap), -90.0F, 90.0F);
        if (Math.abs(snappedYaw) < 1e-3F) snappedYaw = 0.0F;
        if (Math.abs(snappedPitch) < 1e-3F) snappedPitch = 0.0F;

        if (drag.handle.kind == HandleKind.CASTER_AIM) {
            this.casterYawDeg = snappedYaw;
            this.casterPitchDeg = snappedPitch;
            drag.liveReadout = String.format(Locale.ROOT, "Caster: Yaw %.0f° (%s)  Pitch %.0f°",
                    snappedYaw, compassLabel(snappedYaw, snappedPitch), snappedPitch);
            return;
        }

        if (drag.handle.kind == HandleKind.TOPO_AXIS_ROTATE) {
            if (this.volumesJson == null
                    || this.selectedVolumeIndex < 0 || this.selectedVolumeIndex >= this.volumesJson.size()
                    || drag.volumeStartSnapshot == null) return;
            if (!Float.isNaN(drag.lastSnapYaw)
                    && Math.abs(snappedYaw - drag.lastSnapYaw) < 1e-3F
                    && Math.abs(snappedPitch - drag.lastSnapPitch) < 1e-3F
                    && drag.mutated) {
                return;
            }
            drag.lastSnapYaw = snappedYaw;
            drag.lastSnapPitch = snappedPitch;

            Vec3 snappedWorldDir = viewVectorFromAngles(snappedYaw, snappedPitch);
            JsonObject volCopy = drag.volumeStartSnapshot.deepCopy();
            if (!volCopy.has("topology") || !volCopy.get("topology").isJsonObject()) return;
            JsonObject topo = volCopy.getAsJsonObject("topology");
            JsonObject axisObj = ensureChildObject(topo, "axis");

            String readout;
            if (this.localSpace) {
                Entity caster = getPreviewCaster();
                double lf = cleanComponent(snappedWorldDir.dot(getCasterForward(caster)));
                double lu = cleanComponent(snappedWorldDir.dot(getCasterUp(caster)));
                double lr = cleanComponent(snappedWorldDir.dot(getCasterRight(caster)));
                if (!writeAxisTriplet(axisObj, "forward", "up", "right", lf, lu, lr, "x", "y", "z")) return;
                readout = String.format(Locale.ROOT, "Axis (Loc): F=%.2f U=%.2f R=%.2f", lf, lu, lr);
            } else {
                double wx = cleanComponent(snappedWorldDir.x);
                double wy = cleanComponent(snappedWorldDir.y);
                double wz = cleanComponent(snappedWorldDir.z);
                if (!writeAxisTriplet(axisObj, "x", "y", "z", wx, wy, wz, "forward", "up", "right")) return;
                readout = String.format(Locale.ROOT, "Axis: (%.2f, %.2f, %.2f) [%.0f° / %.0f°]", wx, wy, wz, snappedYaw, snappedPitch);
            }

            this.volumesJson.set(this.selectedVolumeIndex, volCopy);
            drag.liveReadout = readout;
            drag.mutated = true;
            if (this.onLiveMutation != null) {
                this.onLiveMutation.run();
            }
        }
    }

    private boolean writeAxisTriplet(JsonObject axisObj, String k1, String k2, String k3, double v1, double v2, double v3,
                                     String clear1, String clear2, String clear3) {
        if (!writeLbvAtLevel(axisObj, k1, v1)) return false;
        if (!writeLbvAtLevel(axisObj, k2, v2)) return false;
        if (!writeLbvAtLevel(axisObj, k3, v3)) return false;
        axisObj.remove(clear1);
        axisObj.remove(clear2);
        axisObj.remove(clear3);
        return true;
    }

    private String applyDeltaToVolumeJson(JsonObject vol, HandleKind kind, double delta, boolean altSymmetric, Entity previewCaster) {
        switch (kind) {
            case VOL_MOVE_X, VOL_MOVE_Y, VOL_MOVE_Z -> {
                String axisKey = kind == HandleKind.VOL_MOVE_X ? "x" : (kind == HandleKind.VOL_MOVE_Y ? "y" : "z");
                JsonObject off = ensureChildObject(vol, "offset");
                double next = readLbvAtLevel(off.get(axisKey), 0.0) + delta;
                if (!writeLbvAtLevel(off, axisKey, next)) return null;
                return String.format(Locale.ROOT, "Offset %s: %.2f (%+.2f)", axisKey.toUpperCase(Locale.ROOT), next, delta);
            }
            case VOL_MOVE_FWD, VOL_MOVE_UP, VOL_MOVE_RIGHT -> {
                String axisKey = kind == HandleKind.VOL_MOVE_FWD ? "forward" : (kind == HandleKind.VOL_MOVE_UP ? "up" : "right");
                String label = kind == HandleKind.VOL_MOVE_FWD ? "Fwd" : (kind == HandleKind.VOL_MOVE_UP ? "Up" : "Right");
                JsonObject off = ensureChildObject(vol, "offset");
                double next = readLbvAtLevel(off.get(axisKey), 0.0) + delta;
                if (!writeLbvAtLevel(off, axisKey, next)) return null;
                return String.format(Locale.ROOT, "Local Offset %s: %.2f (%+.2f)", label, next, delta);
            }
            case TOPO_MOVE_X, TOPO_MOVE_Y, TOPO_MOVE_Z -> {
                if (!vol.has("topology") || !vol.get("topology").isJsonObject()) return null;
                JsonObject topo = vol.getAsJsonObject("topology");
                String axisKey = kind == HandleKind.TOPO_MOVE_X ? "x" : (kind == HandleKind.TOPO_MOVE_Y ? "y" : "z");
                JsonObject off = ensureChildObject(topo, "origin_offset");
                double next = readLbvAtLevel(off.get(axisKey), 0.0) + delta;
                if (!writeLbvAtLevel(off, axisKey, next)) return null;
                return String.format(Locale.ROOT, "Topo Offset %s: %.2f (%+.2f)", axisKey.toUpperCase(Locale.ROOT), next, delta);
            }
            case TOPO_MOVE_FWD, TOPO_MOVE_UP, TOPO_MOVE_RIGHT -> {
                if (!vol.has("topology") || !vol.get("topology").isJsonObject()) return null;
                JsonObject topo = vol.getAsJsonObject("topology");
                String axisKey = kind == HandleKind.TOPO_MOVE_FWD ? "forward" : (kind == HandleKind.TOPO_MOVE_UP ? "up" : "right");
                String label = kind == HandleKind.TOPO_MOVE_FWD ? "Fwd" : (kind == HandleKind.TOPO_MOVE_UP ? "Up" : "Right");
                JsonObject off = ensureChildObject(topo, "origin_offset");
                double next = readLbvAtLevel(off.get(axisKey), 0.0) + delta;
                if (!writeLbvAtLevel(off, axisKey, next)) return null;
                return String.format(Locale.ROOT, "Topo Local %s: %.2f (%+.2f)", label, next, delta);
            }
            case TOPO_ORIGIN_RANGE -> {
                if (!vol.has("topology") || !vol.get("topology").isJsonObject()) return null;
                JsonObject topo = vol.getAsJsonObject("topology");
                double next = Math.max(0.25, readLbvAtLevel(topo.get("origin_range"), 4.0) + delta);
                if (!writeLbvAtLevel(topo, "origin_range", next)) return null;
                return String.format(Locale.ROOT, "Origin Range: %.2f (%+.2f)", next, delta);
            }
            case TOPO_AXIAL_RANGE -> {
                if (!vol.has("topology") || !vol.get("topology").isJsonObject()) return null;
                JsonObject topo = vol.getAsJsonObject("topology");
                double base = readLbvAtLevel(topo.get("axial_range"), readLbvAtLevel(topo.get("origin_range"), 2.0));
                double next = Math.max(0.25, base + delta);
                if (!writeLbvAtLevel(topo, "axial_range", next)) return null;
                return String.format(Locale.ROOT, "Axial Range: %.2f (%+.2f)", next, delta);
            }
            case TOPO_RADIAL_RANGE -> {
                if (!vol.has("topology") || !vol.get("topology").isJsonObject()) return null;
                JsonObject topo = vol.getAsJsonObject("topology");
                double base = readLbvAtLevel(topo.get("radial_range"), readLbvAtLevel(topo.get("origin_range"), 4.0));
                double next = Math.max(0.25, base + delta);
                if (!writeLbvAtLevel(topo, "radial_range", next)) return null;
                return String.format(Locale.ROOT, "Radial Range: %.2f (%+.2f)", next, delta);
            }
            case VOL_FACE_POS_X, VOL_FACE_NEG_X, VOL_FACE_POS_Y, VOL_FACE_NEG_Y, VOL_FACE_POS_Z, VOL_FACE_NEG_Z -> {
                if (!vol.has("shape") || !vol.get("shape").isJsonObject()) return null;
                JsonObject shape = vol.getAsJsonObject("shape");
                String type = shape.has("type") && shape.get("type").isJsonPrimitive() ? shape.get("type").getAsString() : "";
                char axis = (kind == HandleKind.VOL_FACE_POS_X || kind == HandleKind.VOL_FACE_NEG_X) ? 'x'
                        : ((kind == HandleKind.VOL_FACE_POS_Y || kind == HandleKind.VOL_FACE_NEG_Y) ? 'y' : 'z');
                double sign = (kind == HandleKind.VOL_FACE_POS_X || kind == HandleKind.VOL_FACE_POS_Y || kind == HandleKind.VOL_FACE_POS_Z) ? 1.0 : -1.0;
                String faceLabel = (sign > 0 ? "+" : "-") + Character.toUpperCase(axis);
                String radiusKey = shapeKeyForAxis(type, axis, previewCaster);
                if (radiusKey == null) return null;

                double startR = readLbvAtLevel(shape.get(radiusKey), 4.0);
                boolean canAnchorOpposite = (type.endsWith(":cuboid") || "cuboid".equals(type))
                        && !altSymmetric
                        && inspectLbv(vol.has("offset") && vol.get("offset").isJsonObject()
                        ? vol.getAsJsonObject("offset").get(String.valueOf(axis)) : null).editable();

                if (canAnchorOpposite) {
                    // Elongate face by delta while keeping opposite face anchored: radius += delta/2, offset += sign * delta/2
                    double actualDelta = Math.max(0.5 - startR * 2.0, delta); // ensure min radius 0.25
                    double nextR = Math.max(0.25, startR + actualDelta * 0.5);
                    double appliedRDelta = nextR - startR;
                    if (!writeLbvAtLevel(shape, radiusKey, nextR)) return null;
                    JsonObject off = ensureChildObject(vol, "offset");
                    String axisKey = String.valueOf(axis);
                    double nextOff = readLbvAtLevel(off.get(axisKey), 0.0) + sign * appliedRDelta;
                    if (!writeLbvAtLevel(off, axisKey, nextOff)) return null;
                    return String.format(Locale.ROOT, "%s: r=%.2f (size %.2f)", faceLabel, nextR, nextR * 2.0);
                } else {
                    double nextR = Math.max(0.25, startR + delta);
                    if (!writeLbvAtLevel(shape, radiusKey, nextR)) return null;
                    return String.format(Locale.ROOT, "%s %s: %.2f (%+.2f)", faceLabel, radiusKey, nextR, nextR - startR);
                }
            }
            case TOPO_AXIS_ROTATE, CASTER_AIM -> {
                return null;
            }
        }
        return null;
    }

    private String describeDragAction(HandleKind kind) {
        int n = this.selectedVolumeIndex + 1;
        return switch (kind) {
            case VOL_FACE_POS_X -> "Resize Volume #" + n + " (+X)";
            case VOL_FACE_NEG_X -> "Resize Volume #" + n + " (-X)";
            case VOL_FACE_POS_Y -> "Resize Volume #" + n + " (+Y)";
            case VOL_FACE_NEG_Y -> "Resize Volume #" + n + " (-Y)";
            case VOL_FACE_POS_Z -> "Resize Volume #" + n + " (+Z)";
            case VOL_FACE_NEG_Z -> "Resize Volume #" + n + " (-Z)";
            case VOL_MOVE_X, VOL_MOVE_Y, VOL_MOVE_Z -> "Move Volume #" + n;
            case VOL_MOVE_FWD, VOL_MOVE_UP, VOL_MOVE_RIGHT -> "Move Volume #" + n + " (Local)";
            case TOPO_MOVE_X, TOPO_MOVE_Y, TOPO_MOVE_Z -> "Move Topology #" + n;
            case TOPO_MOVE_FWD, TOPO_MOVE_UP, TOPO_MOVE_RIGHT -> "Move Topology #" + n + " (Local)";
            case TOPO_ORIGIN_RANGE -> "Resize Topology #" + n + " Origin Range";
            case TOPO_AXIAL_RANGE -> "Resize Topology #" + n + " Axial Range";
            case TOPO_RADIAL_RANGE -> "Resize Topology #" + n + " Radial Range";
            case TOPO_AXIS_ROTATE -> "Rotate Topology #" + n + " Axis";
            case CASTER_AIM -> "Aim Caster Dummy";
        };
    }

    // -------------------------------------------------------------------------
    // Preview Caster Dummy & Local Coordinate Basis Helpers
    // -------------------------------------------------------------------------

    private Entity getPreviewCaster() {
        Minecraft mc = Minecraft.getInstance();
        Level lvl = mc != null ? mc.level : null;
        if (lvl == null) return null;
        if (this.casterDummy == null || this.casterDummyLevel != lvl) {
            this.casterDummy = new Marker(EntityTypes.MARKER, lvl);
            this.casterDummyLevel = lvl;
        }
        this.casterDummy.yRotO = this.casterYawDeg;
        this.casterDummy.xRotO = this.casterPitchDeg;
        this.casterDummy.setYRot(this.casterYawDeg);
        this.casterDummy.setXRot(this.casterPitchDeg);
        return this.casterDummy;
    }

    private Vec3 getCasterForward(Entity previewCaster) {
        if (previewCaster != null) {
            return FieldAxis.LONGITUDINAL.getReferenceAxis(previewCaster);
        }
        return viewVectorFromAngles(this.casterYawDeg, this.casterPitchDeg);
    }

    private Vec3 getCasterUp(Entity previewCaster) {
        if (previewCaster != null) {
            return FieldAxis.VERTICAL.getReferenceAxis(previewCaster);
        }
        return viewVectorFromAngles(this.casterYawDeg, this.casterPitchDeg - 90.0F);
    }

    private Vec3 getCasterRight(Entity previewCaster) {
        if (previewCaster != null) {
            return FieldAxis.LATERAL.getReferenceAxis(previewCaster);
        }
        Vec3 fwd = getCasterForward(null);
        Vec3 up = getCasterUp(null);
        Vec3 cross = fwd.cross(up);
        return cross.lengthSqr() > 1e-6 ? cross.normalize() : new Vec3(-1, 0, 0);
    }

    private static Vec3 viewVectorFromAngles(float yawDeg, float pitchDeg) {
        float f = pitchDeg * ((float) Math.PI / 180.0F);
        float g = -yawDeg * ((float) Math.PI / 180.0F);
        float h = Mth.cos(g);
        float i = Mth.sin(g);
        float j = Mth.cos(f);
        float k = Mth.sin(f);
        return new Vec3(i * j, -k, h * j).normalize();
    }

    private static float[] anglesFromDir(Vec3 dir, float fallbackYawDeg) {
        Vec3 n = dir.lengthSqr() > 1e-6 ? dir.normalize() : new Vec3(0, 0, 1);
        float pitchDeg = (float) Math.toDegrees(-Math.asin(Math.clamp(n.y, -1.0, 1.0)));
        float yawDeg = (Math.abs(n.x) < 1e-5 && Math.abs(n.z) < 1e-5)
                ? fallbackYawDeg
                : (float) Math.toDegrees(Math.atan2(-n.x, n.z));
        return new float[]{wrapDegrees(yawDeg), Math.clamp(pitchDeg, -90.0F, 90.0F)};
    }

    private static float wrapDegrees(float deg) {
        float w = deg % 360.0F;
        if (w >= 180.0F) w -= 360.0F;
        if (w < -180.0F) w += 360.0F;
        return w;
    }

    private static double cleanComponent(double v) {
        double r = Math.round(v * 1000.0) / 1000.0;
        return Math.abs(r) < 1e-3 ? 0.0 : r;
    }

    private static String compassLabel(float yawDeg, float pitchDeg) {
        if (pitchDeg <= -75.0F) return "Up";
        if (pitchDeg >= 75.0F) return "Down";
        float w = wrapDegrees(yawDeg);
        if (w >= -22.5F && w < 22.5F) return "S";
        if (w >= 22.5F && w < 67.5F) return "SW";
        if (w >= 67.5F && w < 112.5F) return "W";
        if (w >= 112.5F && w < 157.5F) return "NW";
        if (w >= 157.5F || w < -157.5F) return "N";
        if (w >= -157.5F && w < -112.5F) return "NE";
        if (w >= -112.5F && w < -67.5F) return "E";
        return "SE";
    }

    private boolean hasLocalOrOrientationDependency(SpellFieldComponent component) {
        for (SpellFieldVolume vol : component.volumes()) {
            if (vol.shape().isPresent()) {
                var shape = vol.shape().get();
                if (shape instanceof DeepCuboidShape || shape instanceof WideCuboidShape) {
                    return true;
                }
            }
            if (vol.offset().isPresent() && hasNonZeroLocal(vol.offset().get())) {
                return true;
            }
            if (vol.topology().isPresent()) {
                Topology topo = vol.topology().get();
                if (topo.originOffset().isPresent() && hasNonZeroLocal(topo.originOffset().get())) {
                    return true;
                }
                if (topo.axis().isPresent() && hasNonZeroLocal(topo.axis().get())) {
                    return true;
                }
            }
        }
        for (FieldAxis axis : collectVectorAxes(component)) {
            if (axis == FieldAxis.LONGITUDINAL || axis == FieldAxis.LATERAL
                    || axis == FieldAxis.NUTATIONAL || axis == FieldAxis.TORSIONAL) {
                return true;
            }
        }
        return false;
    }

    private boolean hasNonZeroLocal(SpatialVector sv) {
        int lvl = Math.max(1, this.previewLevel);
        return Math.abs(sv.forward().calculate(lvl)) > 1e-4F
                || Math.abs(sv.up().calculate(lvl)) > 1e-4F
                || Math.abs(sv.right().calculate(lvl)) > 1e-4F
                || Math.abs(sv.forward().calculate(1)) > 1e-4F
                || Math.abs(sv.up().calculate(1)) > 1e-4F
                || Math.abs(sv.right().calculate(1)) > 1e-4F;
    }

    private void renderCasterDummy(GuiGraphicsExtractor gui, Projection proj, Entity previewCaster, double spanForGrid) {
        Vec3 fwd = getCasterForward(previewCaster);
        Vec3 up = getCasterUp(previewCaster);
        Vec3 right = getCasterRight(previewCaster);

        // Horizontal yaw basis for ground ring & torso silhouette
        Vec3 hFwd = viewVectorFromAngles(this.casterYawDeg, 0.0F);
        Vec3 hRight = hFwd.cross(new Vec3(0, 1, 0)).normalize();

        // Ground ring + forward chevron at y = 0
        drawHorizontalRing(gui, proj, Vec3.ZERO, 0.36F, CASTER_RING_COL, 20);
        Vec3 chevTip = hFwd.scale(0.56);
        Vec3 chevL = hFwd.scale(0.32).add(hRight.scale(-0.18));
        Vec3 chevR = hFwd.scale(0.32).add(hRight.scale(0.18));
        drawSegment3D(gui, proj, chevL, chevTip, 1.4F, LOCAL_FWD_COL);
        drawSegment3D(gui, proj, chevR, chevTip, 1.4F, LOCAL_FWD_COL);

        // Legs (y = 0.0 to 0.72)
        Vec3 hipL = hRight.scale(-0.13).add(0, 0.72, 0);
        Vec3 hipR = hRight.scale(0.13).add(0, 0.72, 0);
        drawSegment3D(gui, proj, hRight.scale(-0.13), hipL, 1.2F, CASTER_BODY_COL);
        drawSegment3D(gui, proj, hRight.scale(0.13), hipR, 1.2F, CASTER_BODY_COL);

        // Torso wireframe box (y = 0.72 to 1.38)
        drawOrientedBox(gui, proj, new Vec3(0, 1.05, 0), hFwd, new Vec3(0, 1, 0), hRight, 0.13, 0.33, 0.25, 1.2F, CASTER_BODY_COL);

        // Oriented Head cube (centered at eye height y = 1.60, pitched + yawed with Caster Dummy)
        Vec3 headCenter = new Vec3(0, 1.60, 0);
        drawOrientedBox(gui, proj, headCenter, fwd, up, right, 0.21, 0.21, 0.21, 1.35F, 0xCCBBEEFF);
        // Bright cyan visor line on the front face of the head so look pitch/yaw is unmistakable
        Vec3 visorC = headCenter.add(fwd.scale(0.22)).add(up.scale(0.03));
        drawSegment3D(gui, proj, visorC.add(right.scale(-0.14)), visorC.add(right.scale(0.14)), 2.2F, LOCAL_FWD_COL);

        // Dashed Local Basis Arrows originating from (0, 0, 0): Forward (Cyan), Up (Lime), Right (Magenta)
        float basisLen = Math.max(1.15F, (float) (spanForGrid * 0.19));
        drawDashedSegment3D(gui, proj, Vec3.ZERO, fwd.scale(basisLen), 1.6F, LOCAL_FWD_COL, 6);
        drawDashedSegment3D(gui, proj, Vec3.ZERO, up.scale(basisLen * 0.92), 1.5F, LOCAL_UP_COL, 6);
        drawDashedSegment3D(gui, proj, Vec3.ZERO, right.scale(basisLen * 0.92), 1.5F, LOCAL_RIGHT_COL, 6);
        drawAxisLabel(gui, proj, fwd.scale(basisLen * 1.12), "Fwd", LOCAL_FWD_COL);
        drawAxisLabel(gui, proj, up.scale(basisLen * 1.04), "Up", LOCAL_UP_COL);
        drawAxisLabel(gui, proj, right.scale(basisLen * 1.04), "Rgt", LOCAL_RIGHT_COL);
    }

    private void drawOrientedBox(GuiGraphicsExtractor g, Projection proj, Vec3 c, Vec3 f, Vec3 u, Vec3 r,
                                 double halfF, double halfU, double halfR, float thick, int col) {
        Vec3 vf = f.scale(halfF);
        Vec3 vu = u.scale(halfU);
        Vec3 vr = r.scale(halfR);
        Vec3 b00 = c.subtract(vf).subtract(vu).subtract(vr);
        Vec3 b10 = c.add(vf).subtract(vu).subtract(vr);
        Vec3 b11 = c.add(vf).subtract(vu).add(vr);
        Vec3 b01 = c.subtract(vf).subtract(vu).add(vr);
        Vec3 t00 = c.subtract(vf).add(vu).subtract(vr);
        Vec3 t10 = c.add(vf).add(vu).subtract(vr);
        Vec3 t11 = c.add(vf).add(vu).add(vr);
        Vec3 t01 = c.subtract(vf).add(vu).add(vr);
        drawSegment3D(g, proj, b00, b10, thick, col);
        drawSegment3D(g, proj, b10, b11, thick, col);
        drawSegment3D(g, proj, b11, b01, thick, col);
        drawSegment3D(g, proj, b01, b00, thick, col);
        drawSegment3D(g, proj, t00, t10, thick, col);
        drawSegment3D(g, proj, t10, t11, thick, col);
        drawSegment3D(g, proj, t11, t01, thick, col);
        drawSegment3D(g, proj, t01, t00, thick, col);
        drawSegment3D(g, proj, b00, t00, thick, col);
        drawSegment3D(g, proj, b10, t10, thick, col);
        drawSegment3D(g, proj, b11, t11, thick, col);
        drawSegment3D(g, proj, b01, t01, thick, col);
    }

    private void drawDashedSegment3D(GuiGraphicsExtractor g, Projection proj, Vec3 a, Vec3 b, float thickness, int color, int dashes) {
        int steps = Math.max(2, dashes * 2 - 1);
        for (int i = 0; i < steps; i += 2) {
            double t0 = (double) i / steps;
            double t1 = Math.min(1.0, (double) (i + 1) / steps);
            Vec3 p0 = a.lerp(b, t0);
            Vec3 p1 = a.lerp(b, t1);
            drawSegment3D(g, proj, p0, p1, thickness, color);
        }
    }

    private void drawVerticalAxisPlaneRing(GuiGraphicsExtractor g, Projection proj, Vec3 center, Vec3 axisDir, float radius, int color, int segments) {
        Vec3 horiz = new Vec3(axisDir.x, 0.0, axisDir.z);
        Vec3 u = horiz.lengthSqr() > 1e-4 ? horiz.normalize() : new Vec3(1, 0, 0);
        Vec3 v = new Vec3(0, 1, 0);
        Vec3 prev = null;
        for (int i = 0; i <= segments; i++) {
            double a = (double) i / segments * Mth.TWO_PI;
            Vec3 pt = center.add(u.scale(Math.cos(a) * radius)).add(v.scale(Math.sin(a) * radius));
            if (prev != null) drawSegment3D(g, proj, prev, pt, 1.15F, color);
            prev = pt;
        }
    }

    // -------------------------------------------------------------------------
    // LBV-Aware Reading & Writing (Constant, Linear, Unwrapped Pointer)
    // -------------------------------------------------------------------------

    private record LbvEditCheck(boolean editable, String formulaType) {}

    private static LbvEditCheck inspectLbv(JsonElement el) {
        if (el == null || el.isJsonNull()) return new LbvEditCheck(true, "constant");
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) return new LbvEditCheck(true, "constant");
        if (!el.isJsonObject()) return new LbvEditCheck(false, "custom");
        JsonObject o = el.getAsJsonObject();
        String type = o.has("type") && o.get("type").isJsonPrimitive() ? o.get("type").getAsString() : "";
        if (type.endsWith(":pointer")) {
            return inspectLbv(o.get("value"));
        }
        if (type.endsWith(":constant") || "constant".equals(type)) return new LbvEditCheck(true, "constant");
        if (type.endsWith(":linear") || "linear".equals(type)) return new LbvEditCheck(true, "linear");
        return new LbvEditCheck(false, type.isEmpty() ? "formula" : type);
    }

    private double readLbvAtLevel(JsonElement el, double fallback) {
        if (el == null || el.isJsonNull()) return fallback;
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) return el.getAsDouble();
        if (!el.isJsonObject()) return fallback;
        JsonObject o = el.getAsJsonObject();
        String type = o.has("type") && o.get("type").isJsonPrimitive() ? o.get("type").getAsString() : "";
        if (type.endsWith(":pointer")) {
            return readLbvAtLevel(o.get("value"), fallback);
        }
        if (type.endsWith(":constant") || "constant".equals(type)) {
            return o.has("value") && o.get("value").isJsonPrimitive() ? o.get("value").getAsDouble() : fallback;
        }
        if (type.endsWith(":linear") || "linear".equals(type)) {
            double base = o.has("base") && o.get("base").isJsonPrimitive() ? o.get("base").getAsDouble() : fallback;
            double per = o.has("per_level_above_first") && o.get("per_level_above_first").isJsonPrimitive()
                    ? o.get("per_level_above_first").getAsDouble() : 0.0;
            return base + per * Math.max(0, this.previewLevel - 1);
        }
        return fallback;
    }

    private boolean writeLbvAtLevel(JsonObject parent, String key, double desiredValue) {
        double rounded = Math.round(desiredValue * 1000.0) / 1000.0;
        JsonElement el = parent.get(key);
        if (el == null || el.isJsonNull() || (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber())) {
            parent.add(key, new JsonPrimitive(rounded));
            return true;
        }
        if (!el.isJsonObject()) return false;
        JsonObject o = el.getAsJsonObject();
        String type = o.has("type") && o.get("type").isJsonPrimitive() ? o.get("type").getAsString() : "";
        if (type.endsWith(":pointer")) {
            return writeLbvAtLevel(o, "value", rounded);
        }
        if (type.endsWith(":constant") || "constant".equals(type)) {
            o.addProperty("value", rounded);
            return true;
        }
        if (type.endsWith(":linear") || "linear".equals(type)) {
            if (this.previewLevel <= 1) {
                o.addProperty("base", rounded);
            } else {
                double base = o.has("base") && o.get("base").isJsonPrimitive() ? o.get("base").getAsDouble() : 0.0;
                double per = Math.round(((rounded - base) / (this.previewLevel - 1)) * 1000.0) / 1000.0;
                o.addProperty("per_level_above_first", per);
            }
            return true;
        }
        return false;
    }

    private static String shapeKeyForAxis(String shapeType, char axis, Entity previewCaster) {
        if (shapeType.endsWith(":cube") || "cube".equals(shapeType)) return "radius";
        if (shapeType.endsWith(":cuboid") || "cuboid".equals(shapeType)) {
            return axis == 'x' ? "x_radius" : (axis == 'y' ? "y_radius" : "z_radius");
        }
        if (shapeType.endsWith(":deep_cuboid") || "deep_cuboid".equals(shapeType)) {
            Direction lookDir = previewCaster != null ? Direction.getApproximateNearest(previewCaster.getViewVector(1.0F)) : Direction.DOWN;
            Direction.Axis depthAxis = lookDir.getAxis();
            boolean isDepth = (axis == 'x' && depthAxis == Direction.Axis.X)
                    || (axis == 'y' && depthAxis == Direction.Axis.Y)
                    || (axis == 'z' && depthAxis == Direction.Axis.Z);
            return isDepth ? "depth_radius" : "height_width_radius";
        }
        if (shapeType.endsWith(":wide_cuboid") || "wide_cuboid".equals(shapeType)) {
            Direction horizDir = previewCaster != null ? previewCaster.getDirection() : Direction.NORTH;
            Direction.Axis widthAxis = horizDir.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
            boolean isWidth = (axis == 'x' && widthAxis == Direction.Axis.X)
                    || (axis == 'z' && widthAxis == Direction.Axis.Z);
            return isWidth ? "width_radius" : "height_depth_radius";
        }
        return null;
    }

    private boolean isSelectedVolumeCube() {
        if (this.volumesJson == null || this.selectedVolumeIndex < 0 || this.selectedVolumeIndex >= this.volumesJson.size()) return false;
        JsonElement el = this.volumesJson.get(this.selectedVolumeIndex);
        if (!el.isJsonObject()) return false;
        JsonObject vol = el.getAsJsonObject();
        if (!vol.has("shape") || !vol.get("shape").isJsonObject()) return false;
        JsonObject shape = vol.getAsJsonObject("shape");
        String type = shape.has("type") && shape.get("type").isJsonPrimitive() ? shape.get("type").getAsString() : "";
        return type.endsWith(":cube") || "cube".equals(type);
    }

    private boolean isSelectedTopologyAxial() {
        if (this.volumesJson == null || this.selectedVolumeIndex < 0 || this.selectedVolumeIndex >= this.volumesJson.size()) return false;
        JsonElement el = this.volumesJson.get(this.selectedVolumeIndex);
        if (!el.isJsonObject()) return false;
        JsonObject vol = el.getAsJsonObject();
        if (!vol.has("topology") || !vol.get("topology").isJsonObject()) return false;
        JsonObject topo = vol.getAsJsonObject("topology");
        return topo.has("axis") && topo.get("axis").isJsonObject();
    }

    private static JsonObject ensureChildObject(JsonObject parent, String key) {
        if (parent.has(key) && parent.get(key).isJsonObject()) {
            return parent.getAsJsonObject(key);
        }
        JsonObject o = new JsonObject();
        parent.add(key, o);
        return o;
    }

    // -------------------------------------------------------------------------
    // Scene Geometry Rendering Helpers
    // -------------------------------------------------------------------------

    private void renderIntensityPoints(GuiGraphicsExtractor gui, Projection proj, Entity previewCaster) {
        int highCol = enforceAlpha(Config.FIELD_POINT_HIGH_COLOR.get(), 0xC8FF0000);
        int lowCol = enforceAlpha(Config.FIELD_POINT_LOW_COLOR.get(), 0x6600FF00);
        int hr = (highCol >> 16) & 0xFF, hg = (highCol >> 8) & 0xFF, hb = highCol & 0xFF, ha = (highCol >> 24) & 0xFF;
        int lr = (lowCol >> 16) & 0xFF, lg = (lowCol >> 8) & 0xFF, lb = lowCol & 0xFF, la = (lowCol >> 24) & 0xFF;

        List<ProjectedPoint> points = new ArrayList<>();
        for (EvaluatedVolume ev : this.lastEvaluatedVolumes) {
            if (ev.topology == null) continue;
            AABB box = ev.bounds;
            double maxDim = Math.max(0.5, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())));
            double step = Math.max(0.5, maxDim / 9.0);
            for (double px = box.minX + step * 0.5; px <= box.maxX; px += step) {
                for (double py = box.minY + step * 0.5; py <= box.maxY; py += step) {
                    for (double pz = box.minZ + step * 0.5; pz <= box.maxZ; pz += step) {
                        Vec3 pos = new Vec3(px, py, pz);
                        float s = ev.topology.evaluateMultiplier(this.previewLevel, previewCaster, ev.evalCenter, pos);
                        if (s > 0.05F) {
                            ScreenPt sp = proj.project(pos);
                            int r = (int) Mth.lerp(s, lr, hr);
                            int g = (int) Mth.lerp(s, lg, hg);
                            int b = (int) Mth.lerp(s, lb, hb);
                            int a = Math.clamp((int) Mth.lerp(s, Math.max(90, la), Math.max(180, ha)), 40, 255);
                            int col = (a << 24) | (r << 16) | (g << 8) | b;
                            int radius = Math.max(1, Math.round(1.0F + s * 2.2F));
                            points.add(new ProjectedPoint(sp.sx, sp.sy, sp.depth, radius, col));
                        }
                    }
                }
            }
        }
        points.sort(Comparator.comparingDouble(p -> p.depth));
        for (ProjectedPoint pt : points) {
            int ix = Math.round(pt.sx);
            int iy = Math.round(pt.sy);
            gui.fill(ix - pt.radius, iy - pt.radius, ix + pt.radius + 1, iy + pt.radius + 1, pt.color);
        }
    }

    private void renderDirectionalVectors(GuiGraphicsExtractor gui, Projection proj, SpellFieldComponent component, Entity previewCaster) {
        List<FieldAxis> axes = collectVectorAxes(component);
        if (axes.isEmpty()) return;
        int stemCol = enforceAlpha(Config.VECTOR_STEM_COLOR.get(), 0xB0FFFFFF);
        int tipCol = enforceAlpha(Config.VECTOR_TIP_COLOR.get(), 0xFFFFFF00);
        for (EvaluatedVolume ev : this.lastEvaluatedVolumes) {
            AABB box = ev.bounds;
            double maxDim = Math.max(1.0, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())));
            double step = Math.max(1.2, maxDim / 4.0);
            float arrowLen = (float) Math.max(0.35, Math.min(0.85, maxDim * 0.14));
            for (double vx = box.minX + step * 0.5; vx <= box.maxX; vx += step) {
                for (double vy = box.minY + step * 0.5; vy <= box.maxY; vy += step) {
                    for (double vz = box.minZ + step * 0.5; vz <= box.maxZ; vz += step) {
                        Vec3 pos = new Vec3(vx, vy, vz);
                        if (ev.topology != null && ev.topology.evaluateMultiplier(this.previewLevel, previewCaster, ev.evalCenter, pos) <= 0.05F) {
                            continue;
                        }
                        for (FieldAxis axis : axes) {
                            Vec3 dir = axis.getImpulseVector(previewCaster, Vec3.ZERO, pos);
                            if (dir.lengthSqr() < 0.0001D) continue;
                            dir = dir.normalize();
                            Vec3 end = pos.add(dir.scale(arrowLen));
                            Vec3 tipEnd = end.add(dir.scale(arrowLen * 0.25));
                            drawSegment3D(gui, proj, pos, end, 1.3F, stemCol);
                            drawSegment3D(gui, proj, end, tipEnd, 3.0F, tipCol);
                        }
                    }
                }
            }
        }
    }

    private void renderAnchorPreview(GuiGraphicsExtractor gui, Projection proj, SummonSpellFieldAnchorEffect anchor, int vx, int vy, int vw, int vh) {
        long nowMs = System.currentTimeMillis();
        int ticks = (int) ((nowMs / 50L) & 0x7FFFFFFF);
        int labelY = vy + (this.showCaster ? 22 : 5);

        int delay = Math.max(0, (int) anchor.activationDelay().calculate(this.previewLevel));
        int active = Math.max(0, (int) anchor.activePhase().calculate(this.previewLevel));
        int rest = Math.max(0, (int) anchor.restPhase().calculate(this.previewLevel));
        int duration = Math.max(1, (int) anchor.duration().calculate(this.previewLevel));
        int cycleTick = ticks % Math.max(1, duration);
        boolean isActivePulse = cycleTick >= delay && (!(active > 0 && rest > 0) || ((cycleTick - delay) % (active + rest)) < active);

        float pulseRadius = 0.45F + 0.12F * Mth.sin((float) (nowMs % 2000L) / 2000.0F * Mth.TWO_PI);
        drawHorizontalRing(gui, proj, Vec3.ZERO, pulseRadius, isActivePulse ? 0xCC55FFFF : 0x88FFAA44, 24);

        Optional<AnchorVisualConfig> visOpt = anchor.visualConfig();
        if (visOpt.isEmpty()) {
            drawOctahedron(gui, proj, new Vec3(0, 0.5, 0), 0.35F, (nowMs % 4000L) / 4000.0F * Mth.TWO_PI, 0xFF66EEFF);
            return;
        }
        AnchorVisualConfig vis = visOpt.get();
        float scale = Math.max(0.2F, vis.scale());
        int tintArgb = 0xFF000000 | (vis.tint() & 0xFFFFFF);

        if (vis.modelId().isPresent()) {
            Identifier modelId = vis.modelId().get();
            boolean registered = AnchorRendererRegistry.get(modelId) != null;
            float angle = (nowMs % 5000L) / 5000.0F * Mth.TWO_PI;
            drawOctahedron(gui, proj, new Vec3(0, scale * 0.5, 0), 0.45F * scale, angle, registered ? 0xFF77FFBB : 0xFFFFAA55);
            drawOctahedron(gui, proj, new Vec3(0, scale * 0.5, 0), 0.25F * scale, -angle * 1.4F, tintArgb);
            gui.text(this.font, "Model: " + modelId + (registered ? " [OK]" : " [Unreg]"), vx + 6, labelY, registered ? 0xFF77FFBB : 0xFFFFBB66, false);
            return;
        }
        if (vis.texture().isPresent()) {
            Identifier texId = vis.texture().get();
            boolean exists = Minecraft.getInstance().getResourceManager().getResource(texId).isPresent();
            ScreenPt anchorPt = proj.project(new Vec3(0, scale * 0.5, 0));
            int spritePx = Math.clamp(Math.round(scale * proj.pixelsPerBlock), 14, Math.min(vw, vh) / 2);
            if (exists) {
                int frames = Math.max(1, vis.frameCount());
                int tpf = Math.max(1, vis.ticksPerFrame());
                int frame = (ticks / tpf) % frames;
                gui.blit(GuiPipeline.TEXTURED, texId,
                        Math.round(anchorPt.sx - spritePx / 2.0F), Math.round(anchorPt.sy - spritePx / 2.0F),
                        0.0F, (float) (frame * 16), spritePx, spritePx, 16, 16, 16, 16 * frames, tintArgb);
            } else {
                drawOctahedron(gui, proj, new Vec3(0, scale * 0.5, 0), 0.35F * scale, 0.0F, tintArgb);
                gui.text(this.font, "Sprite missing: " + texId, vx + 6, labelY, 0xFFFF7777, false);
            }
        }
    }

    private void drawOctahedron(GuiGraphicsExtractor g, Projection proj, Vec3 center, float r, float rotY, int color) {
        Vec3 top = center.add(0, r * 1.35, 0);
        Vec3 bot = center.add(0, -r * 1.35, 0);
        Vec3[] eq = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            double a = rotY + i * Math.PI * 0.5;
            eq[i] = center.add(Math.cos(a) * r, 0, Math.sin(a) * r);
        }
        for (int i = 0; i < 4; i++) {
            Vec3 next = eq[(i + 1) % 4];
            drawSegment3D(g, proj, top, eq[i], 1.5F, color);
            drawSegment3D(g, proj, bot, eq[i], 1.5F, color);
            drawSegment3D(g, proj, eq[i], next, 1.5F, color);
        }
    }

    private void drawHorizontalRing(GuiGraphicsExtractor g, Projection proj, Vec3 center, float radius, int color, int segments) {
        Vec3 prev = null;
        for (int i = 0; i <= segments; i++) {
            double a = (double) i / segments * Mth.TWO_PI;
            Vec3 pt = center.add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
            if (prev != null) drawSegment3D(g, proj, prev, pt, 1.3F, color);
            prev = pt;
        }
    }

    private void drawOrientedRing(GuiGraphicsExtractor g, Projection proj, Vec3 center, Quaternionf rot, float radius, DistanceMetric metric, AABB clipBounds, int color, int segments) {
        Vec3 prev = null;
        for (int i = 0; i <= segments; i++) {
            float angle = (float) i / segments * Mth.TWO_PI;
            Vector3f v = new Vector3f(Mth.cos(angle), 0, Mth.sin(angle));
            v.rotate(rot);
            Vec3 vw = new Vec3(v.x(), v.y(), v.z());
            double scale = radius / Math.max(0.0001D, metric.calculate(vw));
            Vec3 pt = clampToBox(center.add(vw.scale(scale)), clipBounds);
            if (prev != null) drawSegment3D(g, proj, prev, pt, 1.25F, color);
            prev = pt;
        }
    }

    private void drawGreatCircle(GuiGraphicsExtractor g, Projection proj, Vec3 center, float radius, DistanceMetric metric, AABB clipBounds, int color, int plane) {
        int segments = 48;
        Vec3 prev = null;
        for (int i = 0; i <= segments; i++) {
            double a = (double) i / segments * Mth.TWO_PI;
            double c = Math.cos(a), s = Math.sin(a);
            Vec3 u = switch (plane) {
                case 0 -> new Vec3(c, s, 0);
                case 1 -> new Vec3(0, c, s);
                default -> new Vec3(c, 0, s);
            };
            double scale = radius / Math.max(0.0001D, metric.calculate(u));
            Vec3 pt = clampToBox(center.add(u.scale(scale)), clipBounds);
            if (prev != null) drawSegment3D(g, proj, prev, pt, 1.2F, color);
            prev = pt;
        }
    }

    private static Vec3 clampToBox(Vec3 p, AABB box) {
        return new Vec3(Math.clamp(p.x, box.minX, box.maxX), Math.clamp(p.y, box.minY, box.maxY), Math.clamp(p.z, box.minZ, box.maxZ));
    }

    private void drawBoxWireframe(GuiGraphicsExtractor g, Projection proj, AABB b, float thickness, int color) {
        Vec3 c000 = new Vec3(b.minX, b.minY, b.minZ), c100 = new Vec3(b.maxX, b.minY, b.minZ);
        Vec3 c110 = new Vec3(b.maxX, b.maxY, b.minZ), c010 = new Vec3(b.minX, b.maxY, b.minZ);
        Vec3 c001 = new Vec3(b.minX, b.minY, b.maxZ), c101 = new Vec3(b.maxX, b.minY, b.maxZ);
        Vec3 c111 = new Vec3(b.maxX, b.maxY, b.maxZ), c011 = new Vec3(b.minX, b.maxY, b.maxZ);
        drawSegment3D(g, proj, c000, c100, thickness, color);
        drawSegment3D(g, proj, c100, c101, thickness, color);
        drawSegment3D(g, proj, c101, c001, thickness, color);
        drawSegment3D(g, proj, c001, c000, thickness, color);
        drawSegment3D(g, proj, c010, c110, thickness, color);
        drawSegment3D(g, proj, c110, c111, thickness, color);
        drawSegment3D(g, proj, c111, c011, thickness, color);
        drawSegment3D(g, proj, c011, c010, thickness, color);
        drawSegment3D(g, proj, c000, c010, thickness, color);
        drawSegment3D(g, proj, c100, c110, thickness, color);
        drawSegment3D(g, proj, c101, c111, thickness, color);
        drawSegment3D(g, proj, c001, c011, thickness, color);
    }

    private void drawAxisLabel(GuiGraphicsExtractor g, Projection proj, Vec3 pos, String text, int color) {
        ScreenPt pt = proj.project(pos);
        g.text(this.font, text, Math.round(pt.sx - 3), Math.round(pt.sy - 4), color, true);
    }

    private void drawSegment3D(GuiGraphicsExtractor g, Projection proj, Vec3 a, Vec3 b, float thickness, int color) {
        ScreenPt p1 = proj.project(a);
        ScreenPt p2 = proj.project(b);
        drawLine2D(g, p1.sx, p1.sy, p2.sx, p2.sy, thickness, color);
    }

    private static void drawLine2D(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, float thickness, int color) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 0.4F) return;
        float angle = (float) Math.atan2(dy, dx);
        int halfT = Math.max(1, Math.round(thickness));
        int lenPx = Math.max(1, Math.round(len));
        g.pose().pushMatrix();
        g.pose().translate(x1, y1);
        g.pose().rotate(angle);
        g.fill(0, -halfT / 2, lenPx, Math.max(1, (halfT + 1) / 2), color);
        g.pose().popMatrix();
    }

    private SpellFieldComponent extractComponent() {
        if (this.targetEffect instanceof SpellFieldComponent c) return c;
        if (this.targetEffect instanceof SummonSpellFieldAnchorEffect a) return a.spellField();
        return null;
    }

    private static List<FieldAxis> collectVectorAxes(SpellFieldComponent component) {
        List<FieldAxis> axes = new ArrayList<>();
        for (SpellFieldEntityEffect e : component.entityEffects()) {
            if (e instanceof DirectionalSpellFieldEffect d) d.getActiveAxis().ifPresent(axes::add);
        }
        for (SpellFieldBlockEffect e : component.blockEffects()) {
            if (e instanceof DirectionalSpellFieldEffect d) d.getActiveAxis().ifPresent(axes::add);
        }
        for (SpellFieldVolumeEffect e : component.volumeEffects()) {
            if (e instanceof DirectionalSpellFieldEffect d) d.getActiveAxis().ifPresent(axes::add);
        }
        return axes;
    }

    private static int enforceAlpha(int color, int fallback) {
        return (color & 0xFF000000) == 0 ? fallback : color;
    }

    private static int enforceOpaque(int rgbOrArgb, int fallback) {
        return rgbOrArgb == 0 ? fallback : (0xFF000000 | (rgbOrArgb & 0xFFFFFF));
    }

    private static int boostWireAlpha(int argb, int fallback) {
        if (argb == 0) return fallback;
        int boosted = Math.max((argb >>> 24) & 0xFF, 0x88);
        return (boosted << 24) | (argb & 0xFFFFFF);
    }

    private static final class Projection {
        final Vec3 target;
        final float cx, cy;
        final float pixelsPerBlock;
        final double cosY, sinY, cosP, sinP;

        Projection(Vec3 target, float cx, float cy, float pixelsPerBlock, float yaw, float pitch) {
            this.target = target;
            this.cx = cx;
            this.cy = cy;
            this.pixelsPerBlock = pixelsPerBlock;
            this.cosY = Math.cos(yaw);
            this.sinY = Math.sin(yaw);
            this.cosP = Math.cos(pitch);
            this.sinP = Math.sin(pitch);
        }

        ScreenPt project(Vec3 world) {
            double rx = world.x - target.x;
            double ry = world.y - target.y;
            double rz = world.z - target.z;
            double x1 = rx * cosY - rz * sinY;
            double z1 = rx * sinY + rz * cosY;
            double y2 = ry * cosP - z1 * sinP;
            double z2 = ry * sinP + z1 * cosP;
            return new ScreenPt(cx + (float) (x1 * pixelsPerBlock), cy - (float) (y2 * pixelsPerBlock), z2);
        }
    }
}
