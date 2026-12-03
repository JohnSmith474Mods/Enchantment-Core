### Added

- **Interactive In-Game Editor Suite**:
  - **Enchantment Editor** (`/enchantment_core create enchantment <id> [namespace]` and `/enchantment_core edit enchantment <namespace> <id>`): Full Master-Detail editor for authoring and editing enchantments (metadata, item/slot compatibility, enchanting/anvil costs, effect components, requirements, and custom spell fields) with live validation, undo/redo, Raw JSON preview, and Java datagen source export.
  - **3D Spell Field Editor** (`/enchantment_core create spell_field <id> [namespace]` and `/enchantment_core edit spell_field <namespace> <id>`): Visual volumetric editor featuring an interactive 3D viewport with independent Translate, Scale, and Rotate gizmos, World/Caster-Local coordinate space toggle, Caster Dummy preview, orthographic camera snaps, a `3D / Form / JSON` view switcher, and an optional width-guarded 3-pane Widescreen mode.
  - **Description Builder** (`/enchantment_core describe <namespace> <enchantment>`): Interactive dynamic tooltip authoring screen with live Minecraft tooltip preview across selectable host items, enchantment levels, and registered tooltip formatters, syntax-highlighted template editing, `<` / shortcut autocomplete for `<val:...>` pointers and value/style modifiers, inline diagnostics, and direct `description_keys.json` merging.
  - **Shared Master-Detail Editor Architecture**: Built on `EditorShellScreen` with Config Overhauled visual parity, collapsible outline tree with smart filter queries (`#errors`, `#group:`, `#id:`), full undo/redo history, and dirty-state save guards.

- **Full Editor Accessibility & Re-bindable Shortcuts**:
  - **Keyboard Navigation & Focus Rings**: Complete `Tab` / `Shift+Tab` and pane-cycling (`F6` / `Shift+F6`) support across all editor regions, trees, inspectors, overlays, editors, and the 3D viewport with high-contrast focus outlines and zero keyboard focus traps.
  - **Screen Reader / Narrator Support**: Integrated Vanilla `NarrationElementOutput` narration across shell controls, overlays, tree nodes, inspector rows, autocomplete popovers, text/code areas, 3D viewport controls, and status announcements.
  - **Config Overhauled `KeyBind` Shortcuts**: Added 10 re-bindable editor shortcuts (`main.client.editor_shortcuts`) and 17 focus-independent Numpad-default 3D viewport camera shortcuts (`main.client.viewport_shortcuts`) so camera controls can be adjusted without losing keyboard focus.

- **Built-in Default Tooltip Formatter & Vanilla Tooltip Data**:
  - Added `DefaultTooltipFormatter` (configurable priority and toggle in `main.general.tooltip`) and the built-in optional `vanilla_tooltip_data` server data pack supplying dynamic description pointers for vanilla enchantments.
  - Added `simulate_dev_environment` (`main.general.development`) to surface loud diagnostic warnings in logs and admin chat for broken tooltip pointers or datapack issues.

- **Scoped Value Import / Export**:
  - Added `TransformationScope` support to `/enchantment_core import` and `/enchantment_core export` for targeted transformation of enchantment parameters.

- **Public Extensibility APIs for Dependent Mods**:
  - **Editor API** (`johnsmith.enchantmentcore.api.client.editor`): Public `EditorRegistry`, `NodeEditorSpec`, `InspectorFormBuilder`, `ChildNodeSpec`, `EffectComponentKind`, `EditorIcon`, and custom `LevelBasedValue` editor registration so mods can plug custom effects, spell field shapes, scaling functions, and value codecs straight into the Editor Suite.
  - **Java Datagen API** (`johnsmith.enchantmentcore.api.datagen`): Public `JavaDatagenEmitter`, `LootConditionJavaEmitter`, and `RegistryConstantResolver` constant-holder registration for exporting custom enchantment and spell field Java datagen source.
  - **Tooltip API Extensions**: Added optional modifier icons, unified `DynamicDescriptionFormatter` builder/context styling, and client-side tooltip introspection hooks.
  - **Client Command Bridge**: Loader-agnostic `/enchantment_core` client subcommand registration (`describe`, `create`, `edit`) via `ClientPacketListenerMixin` that coexists cleanly with server subcommands across Fabric, Forge, and NeoForge.

- **Custom Config & Category Manifests**:
  - Enabled `.withManifest()` across all Enchantment Core configs (`main`, `enchantments`, `debug`, `orphans`) and categories (`general`, `client`, `enchantment`, `debug`) with rich cross-linked manifests and landing-page introduction in `en_us.json`.

### Changed

- **Config Overhauled 2.0.0 Migration**:
  - Updated dependency to **Config Overhauled 2.0.0** (`[2.0.0, 3.0.0)`), splitting configuration into dedicated sub-configs (`main`, `enchantments`, `debug`, and `orphans`) with pure public API custom widgets (`EnchantmentCoreWidgets`, `EnchantableListEntry`, `SlotListEntry`).
  - Marked `protection_numerator` and `protection_denominator` as `MirrorableProperty` (`allowMirroring()`) for cross-mod mirroring support.
- **Core Registry Thread Safety & Ergonomics**:
  - Made core registries (`DataTransformerRegistry`, `ValueImporterRegistry`, `ValueExporterRegistry`, `TooltipFormatterRegistry`, `EditorRegistry`) thread-safe and added `Identifier` overloads alongside `ResourceKey` helpers.
  - Dogfooded all public editor, datagen, and value registry APIs across Enchantment Core's own internal implementations.

### Removed

- **Obsolete `generate_description_keys` Command**:
  - Removed `/enchantment_core generate_description_keys` across Fabric, Forge, and NeoForge; superseded by the interactive Description Builder (`/enchantment_core describe`) with live previews and `description_keys.json` merging.

### Fixed

- **Fabric Mod Description Formatting**: Fixed newline escaping in Fabric mod metadata description.
- **Loader Client Command Collisions**: Prevented client command dispatchers on Fabric, Forge, and NeoForge from swallowing server-side `/enchantment_core` subcommands (`import`, `export`, `spellfield`) with unknown-argument errors.