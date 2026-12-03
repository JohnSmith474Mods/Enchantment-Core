package johnsmith.enchantmentcore.config;

import com.mojang.serialization.Codec;

import java.util.List;

import johnsmith.configoverhauled.api.core.Category;
import johnsmith.configoverhauled.api.core.ConfigContainer;
import johnsmith.configoverhauled.api.core.ConfigManager;
import johnsmith.configoverhauled.api.core.Group;
import johnsmith.configoverhauled.api.core.property.MirrorableProperty;
import johnsmith.configoverhauled.api.core.property.Property;
import johnsmith.configoverhauled.api.data.BoundConflictPolicy;
import johnsmith.configoverhauled.api.data.KeyBind;
import johnsmith.configoverhauled.api.data.KeyCodes;
import johnsmith.configoverhauled.api.data.KeyModifier;
import johnsmith.configoverhauled.api.registry.ConfigRegistry;
import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.config.PackInclusionType;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public class Config {
    public static final ConfigManager MANAGER = ConfigRegistry.getOrCreateManager(Constants.MOD_ID)
            .withIntroduction()
            .withManifest()
            .withIcon(Identifier.withDefaultNamespace("enchanting_table"))
            .withDefaultFallback();

    public static final ConfigContainer ENCHANTMENTS_CONFIG = MANAGER.define("enchantments")
            .asSubConfig()
            .withManifest()
            .withIcon(Identifier.withDefaultNamespace("enchanted_book"))
            .withDefaultFallback();

    public static final ConfigContainer DEBUG_CONFIG = MANAGER.define("debug")
            .asSubConfig()
            .withManifest()
            .withIcon(Identifier.withDefaultNamespace("comparator"))
            .withDefaultFallback();

    public static final ConfigContainer ORPHANS_CONFIG = MANAGER.define("orphans")
            .asSubConfig()
            .withManifest()
            .withIcon(Identifier.withDefaultNamespace("name_tag"))
            .withDefaultFallback();

    public static final Category CLIENT = MANAGER.define("client").asCategory().withManifest();
    public static final Category GLOBAL = MANAGER.define("general").asCategory().withManifest();
    public static final Category ENCHANTMENT = ENCHANTMENTS_CONFIG.define("enchantment").asCategory().withManifest();
    public static final Category DEBUG = DEBUG_CONFIG.define("debug").asCategory().withManifest();

    public static final Group ACCESSIBILITY = CLIENT.define("accessibility").asGroup();
    public static final Group DESIGNER = CLIENT.define("designer").asGroup();
    public static final Group DESIGNER_SHORTCUTS = CLIENT.define("designer_shortcuts").asGroup();
    public static final Group VIEWPORT_SHORTCUTS = CLIENT.define("viewport_shortcuts").asGroup();

    public static final Group COMBAT_RULES = GLOBAL.define("combat_rules").asGroup();
    public static final Group DATA = GLOBAL.define("data").asGroup();
    public static final Group DATA_TRANSFORMER = GLOBAL.define("data_transformer").asGroup();
    public static final Group DEVELOPMENT = GLOBAL.define("development").asGroup();
    public static final Group EXPLOSION = GLOBAL.define("explosion").asGroup();
    public static final Group SPELL_FIELD = GLOBAL.define("spell_field").asGroup();
    public static final Group TOOLTIP = GLOBAL.define("tooltip").asGroup();

    public static final Group DEBUG_TOOLTIP = DEBUG.define("tooltip").asGroup();
    public static final Group RENDERER = DEBUG.define("renderer").asGroup();

    public static final Property<Integer> ALERT_COLOR = ACCESSIBILITY.define("alert_color")
            .asProperty()
            .clientSide()
            .asRGBColor(0xFF5555)
            .withComment("The color of the orphaned values alert.")
            .register();

    public static final Property<Integer> LINK_COLOR = ACCESSIBILITY.define("log_directory_link_color")
            .asProperty()
            .clientSide()
            .asRGBColor(0x55FFFF)
            .withComment("The color of the log directory link in the orphaned values alert.")
            .register();

    public static final Property<Boolean> SPELL_FIELD_WIDE_MODE = DESIGNER.define("spell_field_wide_mode")
            .asProperty()
            .clientSide()
            .asBoolean(false)
            .withComment("Whether the Spell Field Designer opens in 3-pane wide-screen layout (Outline | Form/JSON | 3D Editor).")
            .register();

    // Designer Shortcuts (re-bindable via Config Overhauled)
    public static final Property<KeyBind> KEY_QUICK_SAVE = DESIGNER_SHORTCUTS.define("quick_save")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.S, KeyModifier.CTRL))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Quickly saves or applies the current designer draft.")
            .register();

    public static final Property<KeyBind> KEY_UNDO = DESIGNER_SHORTCUTS.define("undo")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.Z, KeyModifier.CTRL))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Undoes the last edit in any designer screen (when not typing inside a text field).")
            .register();

    public static final Property<KeyBind> KEY_REDO = DESIGNER_SHORTCUTS.define("redo")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.Y, KeyModifier.CTRL))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Redoes the last undone edit in any designer screen.")
            .register();

    public static final Property<KeyBind> KEY_REDO_ALT = DESIGNER_SHORTCUTS.define("redo_alt")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.Z, KeyModifier.CTRL, KeyModifier.SHIFT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Alternate shortcut to redo the last undone edit in any designer screen.")
            .register();

    public static final Property<KeyBind> KEY_FOCUS_SEARCH = DESIGNER_SHORTCUTS.define("focus_search")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.F, KeyModifier.CTRL))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Focuses the outline search box and opens the guided filter popover.")
            .register();

    public static final Property<KeyBind> KEY_NEXT_PANE = DESIGNER_SHORTCUTS.define("next_pane")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.F6))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Moves keyboard focus forward to the next designer pane (Header, Outline, Search, Detail, Footer).")
            .register();

    public static final Property<KeyBind> KEY_PREV_PANE = DESIGNER_SHORTCUTS.define("previous_pane")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.F6, KeyModifier.SHIFT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Moves keyboard focus backward to the previous designer pane.")
            .register();

    public static final Property<KeyBind> KEY_TOGGLE_WIDE_MODE = DESIGNER_SHORTCUTS.define("toggle_wide_mode")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.W, KeyModifier.CTRL, KeyModifier.SHIFT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Toggles 3-pane wide mode in screens that support it (e.g., Spell Field Designer).")
            .register();

    public static final Property<KeyBind> KEY_TRIGGER_AUTOCOMPLETE = DESIGNER_SHORTCUTS.define("trigger_autocomplete")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.SPACE, KeyModifier.CTRL))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Opens the pointer/modifier autocomplete popup in the Description Builder.")
            .register();

    public static final Property<KeyBind> KEY_APPLY_MODAL = DESIGNER_SHORTCUTS.define("apply_modal")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.ENTER, KeyModifier.CTRL))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Applies and closes multiline modal editors (such as the JSON editor modal).")
            .register();

    // 3D Spell Field Viewport Shortcuts (Numpad defaults so camera can be adjusted without losing focus)
    public static final Property<KeyBind> KEY_VIEWPORT_ORBIT_LEFT = VIEWPORT_SHORTCUTS.define("orbit_left")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_4))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Orbits the 3D viewport camera left without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_ORBIT_RIGHT = VIEWPORT_SHORTCUTS.define("orbit_right")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_6))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Orbits the 3D viewport camera right without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_ORBIT_UP = VIEWPORT_SHORTCUTS.define("orbit_up")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_8))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Orbits the 3D viewport camera upward without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_ORBIT_DOWN = VIEWPORT_SHORTCUTS.define("orbit_down")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_2))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Orbits the 3D viewport camera downward without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_PAN_LEFT = VIEWPORT_SHORTCUTS.define("pan_left")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_4, KeyModifier.SHIFT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Pans the 3D viewport camera left without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_PAN_RIGHT = VIEWPORT_SHORTCUTS.define("pan_right")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_6, KeyModifier.SHIFT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Pans the 3D viewport camera right without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_PAN_UP = VIEWPORT_SHORTCUTS.define("pan_up")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_8, KeyModifier.SHIFT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Pans the 3D viewport camera upward without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_PAN_DOWN = VIEWPORT_SHORTCUTS.define("pan_down")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_2, KeyModifier.SHIFT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Pans the 3D viewport camera downward without changing keyboard focus.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_ZOOM_IN = VIEWPORT_SHORTCUTS.define("zoom_in")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_ADD))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Zooms the 3D viewport camera in.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_ZOOM_OUT = VIEWPORT_SHORTCUTS.define("zoom_out")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_SUBTRACT))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Zooms the 3D viewport camera out.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_RESET_CAMERA = VIEWPORT_SHORTCUTS.define("reset_camera")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_5))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Resets the 3D viewport camera to the default isometric view.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_SNAP_TOP = VIEWPORT_SHORTCUTS.define("snap_top")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_7))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Snaps the 3D viewport camera to the top-down (+Y) view.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_SNAP_FRONT = VIEWPORT_SHORTCUTS.define("snap_front")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_1))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Snaps the 3D viewport camera to the front (+Z) view.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_SNAP_SIDE = VIEWPORT_SHORTCUTS.define("snap_side")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_3))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Snaps the 3D viewport camera to the side (+X) view.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_TOGGLE_SPACE = VIEWPORT_SHORTCUTS.define("toggle_gizmo_space")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_0))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Toggles 3D gizmo coordinates between World (X/Y/Z) and Caster-Local (Fwd/Up/Right).")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_LEVEL_UP = VIEWPORT_SHORTCUTS.define("preview_level_up")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_MULTIPLY))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Increases the 3D viewport preview enchantment level.")
            .register();

    public static final Property<KeyBind> KEY_VIEWPORT_LEVEL_DOWN = VIEWPORT_SHORTCUTS.define("preview_level_down")
            .asProperty()
            .clientSide()
            .asKeyBind(KeyBind.of(KeyCodes.KP_DIVIDE))
            .disallowMouse()
            .disallowModifierOnly()
            .withComment("Decreases the 3D viewport preview enchantment level.")
            .register();

    public static final MirrorableProperty<Float> BOUNDED_PROTECTION_NUMERATOR = COMBAT_RULES.define("protection_numerator")
            .asProperty()
            .globalSide()
            .asFloat(20.F)
            .range(1.F, 32_768.F)
            .withComment("The maximum effective points you can get from enchantments.")
            .allowMirroring()
            .register();

    public static final MirrorableProperty<Float> BOUNDED_PROTECTION_DENOMINATOR = COMBAT_RULES.define("protection_denominator")
            .asProperty()
            .globalSide()
            .asFloat(25.F)
            .min(() -> BOUNDED_PROTECTION_NUMERATOR.get() + 0.01F)
            .max(32_768.F)
            .onBoundConflict(BoundConflictPolicy.PREFER_LOWER)
            .withComment("The value used to calculate damage reduction. Will be greater than the Numerator and there is nothing you can do about it.")
            .allowMirroring()
            .register();

    public static final Property<List<Block>> SPELL_FIELD_BLOCK_BLACKLIST = SPELL_FIELD.define("block_blacklist")
            .asProperty()
            .globalSide()
            .asBlocks(List.of(
                    Blocks.END_PORTAL,
                    Blocks.END_PORTAL_FRAME,
                    Blocks.BEDROCK,
                    Blocks.COMMAND_BLOCK,
                    Blocks.CHAIN_COMMAND_BLOCK,
                    Blocks.REPEATING_COMMAND_BLOCK,
                    Blocks.STRUCTURE_BLOCK,
                    Blocks.STRUCTURE_VOID,
                    Blocks.BARRIER,
                    Blocks.LIGHT
            ))
            .withComment("Blocks that block-based spell field effects are prohibited from modifying.")
            .register();

    public static final Property<Boolean> TOOLTIP_FORMATTING = TOOLTIP.define("formatting")
            .asProperty()
            .globalSide()
            .asBoolean(true)
            .withComment("Whether the tooltip changes should be enabled.")
            .register();

    public static final Property<Boolean> ENABLE_DEFAULT_TOOLTIP_FORMATTER = TOOLTIP.define("enable_default_tooltip_formatter")
            .asProperty()
            .clientSide()
            .asBoolean(true)
            .withComment("Whether Enchantment Core's built-in minimalistic default tooltip formatter is enabled. Requires general.tooltip.formatting to be true.")
            .register();

    public static final Property<Integer> DEFAULT_TOOLTIP_FORMATTER_PRIORITY = TOOLTIP.define("default_tooltip_formatter_priority")
            .asProperty()
            .clientSide()
            .asInteger(Integer.MIN_VALUE)
            .withComment("Priority of Enchantment Core's default tooltip formatter. Higher values take precedence over other formatters; defaults to Integer.MIN_VALUE so dependent mods override it automatically.")
            .register();

    public static final Property<PackInclusionType> CONFIGURABLE_DEFAULT_ENCHANTMENTS = DATA.define("configurable_enchantment_resource_pack_activation_type")
            .asProperty()
            .globalSide()
            .asEnum(PackInclusionType.OPTIONAL, Codec.STRING.xmap(PackInclusionType::valueOf, Enum::name))
            .withComment("Defines the activation behavior of the built-in Configurable Default Enchantments pack. Valid values: OPTIONAL, ACTIVE, REQUIRED.")
            .register();

    public static final Property<List<String>> USER_TYPE_EXCLUSIONS = DATA_TRANSFORMER.define("type_exclusions")
            .asProperty()
            .globalSide()
            .asList(List.of(), Codec.STRING)
            .withComment("List of effect type identifiers to exclude from dynamic data transformation.")
            .register();

    public static final Property<List<String>> USER_STRUCTURAL_EXCLUSIONS = DATA_TRANSFORMER.define("structural_exclusions")
            .asProperty()
            .globalSide()
            .asList(List.of(), Codec.STRING)
            .withComment("List of JSON node keys to exclude from dynamic data transformation.")
            .register();

    public static final Property<Boolean> SIMULATE_DEV_ENVIRONMENT = DEVELOPMENT.define("simulate_dev_environment")
            .asProperty()
            .globalSide()
            .asBoolean(false)
            .withComment("Simulates a development environment so modpack and datapack authors receive loud diagnostic warnings in game logs and admin chat (e.g., missing tooltip pointer references).")
            .register();

    public static final Property<Boolean> ENHANCE_BLOCK_EXPLOSIONS = EXPLOSION.define("enhance_block_explosion")
            .asProperty()
            .globalSide()
            .asBoolean(false)
            .withComment("Whether explosions occurring inside of blocks, should behave as if they were not inside a block.")
            .register();

    public static final Property<Boolean> ENABLE_DEBUG_TOOLTIP_FORMATTER = DEBUG_TOOLTIP.define("enable_debug_tooltip_formatter")
            .asProperty()
            .clientSide()
            .asBoolean(false)
            .withComment("Whether the debug tooltip formatter should be applied or not. Requires general.tooltip.formatting to be true.")
            .register();

    public static final Property<Integer> DEBUG_TOOLTIP_FORMATTER_PRIORITY = DEBUG_TOOLTIP.define("debug_tooltip_formatter_priority")
            .asProperty()
            .clientSide()
            .asInteger(Integer.MAX_VALUE)
            .withComment("Priority of the debug tooltip formatter. Higher values take precedence over other formatters; defaults to Integer.MAX_VALUE.")
            .register();

    public static final Property<Boolean> ENABLE_DEBUG_RENDERER = RENDERER.define("enable_debug_renderer")
            .asProperty()
            .clientSide()
            .asBoolean(false)
            .withComment("Whether the spell field debug renderer should be enabled when entity hitboxes are shown.")
            .register();

    public static final Property<Integer> BOUNDING_BOX_COLOR = RENDERER.define("bounding_box_color")
            .asProperty()
            .clientSide()
            .asARGBColor(0xFFFFFF00)
            .withComment("The color of the volume bounding boxes (ARGB).")
            .register();

    public static final Property<Integer> ORIGIN_X_COLOR = RENDERER.define("origin_x_color")
            .asProperty()
            .clientSide()
            .asRGBColor(0xFF0000)
            .withComment("The color of the X-axis (Right/Left) on the origin crosshair.")
            .register();

    public static final Property<Integer> ORIGIN_Y_COLOR = RENDERER.define("origin_y_color")
            .asProperty()
            .clientSide()
            .asRGBColor(0x00FF00)
            .withComment("The color of the Y-axis (Up/Down) on the origin crosshair.")
            .register();

    public static final Property<Integer> ORIGIN_Z_COLOR = RENDERER.define("origin_z_color")
            .asProperty()
            .clientSide()
            .asRGBColor(0x0000FF)
            .withComment("The color of the Z-axis (Forward/Backward) on the origin crosshair.")
            .register();

    public static final Property<Integer> AXIS_LINE_COLOR = RENDERER.define("axis_line_color")
            .asProperty()
            .clientSide()
            .asRGBColor(0xFFFF00)
            .withComment("The color of the topology axis direction line.")
            .register();

    public static final Property<Integer> TOPOLOGY_PLANE_COLOR = RENDERER.define("topology_plane_color")
            .asProperty()
            .clientSide()
            .asARGBColor(0x4000FFFF)
            .withComment("The color and transparency of the topology plane surfaces (ARGB).")
            .register();

    public static final Property<Integer> TOPOLOGY_SPHERE_COLOR = RENDERER.define("topology_sphere_color")
            .asProperty()
            .clientSide()
            .asARGBColor(0x2000FFFF)
            .withComment("The color and transparency of the omnidirectional topology spherical wireframes (ARGB).")
            .register();

    public static final Property<Integer> FIELD_POINT_HIGH_COLOR = RENDERER.define("field_point_high_color")
            .asProperty()
            .clientSide()
            .asARGBColor(0xC8FF0000)
            .withComment("The color of the volumetric grid points where the topology multiplier is strong (1.0).")
            .register();

    public static final Property<Integer> FIELD_POINT_LOW_COLOR = RENDERER.define("field_point_low_color")
            .asProperty()
            .clientSide()
            .asARGBColor(0x3200FF00)
            .withComment("The color of the volumetric grid points where the topology multiplier is weak (0.0).")
            .register();

    public static final Property<Integer> VECTOR_STEM_COLOR = RENDERER.define("vector_stem_color")
            .asProperty()
            .clientSide()
            .asARGBColor(0x96FFFFFF)
            .withComment("The color of the directional vector stems.")
            .register();

    public static final Property<Integer> VECTOR_TIP_COLOR = RENDERER.define("vector_tip_color")
            .asProperty()
            .clientSide()
            .asARGBColor(0xFFFFFF00)
            .withComment("The color of the directional vector arrowheads.")
            .register();

    public static final Property<Integer> RENDER_RETENTION_TICKS = RENDERER.define("render_retention_ticks")
            .asProperty()
            .clientSide()
            .asInteger(60)
            .range(1, 1200)
            .withComment("The duration in ticks that transient spell field debug visualizers persist on screen.")
            .register();
}