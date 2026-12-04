---
description: "Overview of Enchantment Core 2.0.x's Interactive In-Game Editor Suite: shared Master-Detail shell, outline filtering, undo/redo, disk paths, keyboard accessibility, and all 27 configurable shortcuts."
---

# Editor Overview & Accessibility

Enchantment Core 2.0.0 introduces an **Interactive In-Game Editor Suite** for authoring enchantments, 3D Spell Fields, and dynamic tooltip descriptions directly inside Minecraft—no external JSON tooling required.

All three editors run client-side (they open local authoring screens without requiring operator permissions on a server) and share a unified Master-Detail shell (`DesignerShellScreen`) modeled after Config Overhauled 2.0's landing page.

---

## Launching the Editors

Client commands are dispatched through a loader-agnostic `ClientPacketListenerMixin` bridge so they coexist cleanly with server-side `/enchantment_core` commands across Fabric, Forge, and NeoForge:

| Command | Opens | Behavior |
| :--- | :--- | :--- |
| `/enchantment_core create enchantment <new_id> [<target_namespace>]` | **Enchantment Editor** | Starts a new draft (default namespace: `enchantment_core`). Refuses to overwrite an existing registry entry or saved draft. |
| `/enchantment_core edit enchantment <namespace> <id>` | **Enchantment Editor** | Loads an existing draft from disk if present, or serializes the live enchantment from the active client registry. |
| `/enchantment_core create spell_field <new_id> [<target_namespace>]` | **3D Spell Field Editor** | Starts a new standalone Spell Field draft (default namespace: `enchantment_core`). |
| `/enchantment_core edit spell_field <namespace> <id>` | **3D Spell Field Editor** | Opens an existing Spell Field JSON saved under `enchantment_core/design/<namespace>/spell_field/<id>.json`. |
| `/enchantment_core describe <target_namespace> <target_enchantment>` | **Description Builder** | Opens the live tooltip preview and template editor for any enchantment present in the active client registry. |

---

## Shared Master-Detail Shell (`DesignerShellScreen`)

Every editor screen pauses singleplayer (`isPauseScreen() == true`) and shares a consistent, keyboard-friendly layout:

* **Header Card (`56px` height):** Displays the item icon, bold document title with a `*` unsaved-changes indicator, target `Identifier`, a clickable validation badge pill (click to jump directly to the first error or warning), a one-line summary, and top-right menus (**Switch ▼**, **⤢ Wide / ⤡ Std** where supported, **Edit ▼** for Undo/Redo, and **File ▼**).
* **Left Outline Pane (`OutlineTreeWidget`):**
  * Renders arbitrary-depth node trees with `2px` vertical nesting indicator bars (`3px` stride) that highlight gold along the active selection path.
  * **Tri-State Folding:** Cycle the fold button between **Default `[~]`** (root expanded, depth 1+ collapsed), **Expand All `[-]`**, and **Collapse All `[+]`**, or right-click any parent row to toggle its subtree.
  * **Error Roll-Up:** Highest-severity `!` error/warning badges bubble upward onto collapsed ancestor rows so issues are never hidden.
* **Undo / Redo (`UndoHistory`):**
  * Retains up to **64 snapshots** storing both the deep-copied model state and the selected outline path.
  * Continuous edits (slider drags, text input) coalesce within a **`650ms` window** into a single clean undo step.
* **Dirty-State Save Guards:** Closing a screen (`Esc`), switching targets, creating a new draft, or navigating away with unsaved changes prompts a **Save & Close / Discard / Cancel** modal (`DirtyConfirmModal`).
* **Raw JSON & Java Datagen Export:** Both the Enchantment Editor and the 3D Spell Field Editor include built-in **Raw JSON** (live-editable with `Apply`, `Copy`, and `Export`/`Save`) and **Java Datagen** (read-only Mojmap builder output with `Copy` and `Export`) nodes under **Export**.

---

## Smart Outline Filter Syntax

Press `Ctrl+F` (configurable via `designer_shortcuts.focus_search`) to focus the outline search bar and open the interactive filter guide popover. Multiple space-separated tokens combine with **AND** semantics:

| Token | Matches |
| :--- | :--- |
| `<text>` | Case-insensitive substring match against node `label`, `subtitle`, `id`, or `group`. |
| `#errors` / `#error` / `#issues` | Only nodes with an active validation error or warning (`ownSeverity != null`). |
| `#group:<value>` | Nodes whose outline group contains `<value>` (e.g., `#group:effects`). |
| `#id:<value>` | Nodes whose node ID contains `<value>` (e.g., `#id:damage`). |
| `#<tag>` (or `@<tag>`) | Nodes tagged with custom metadata `<tag>`. |

---

## Disk Output Paths (`DesignStorage`)

All saved drafts, datapack exports, Java datagen classes, and merged language keys are written relative to your Minecraft game directory (`.minecraft/` or your modpack instance root):

| Artifact | Exact Output Path |
| :--- | :--- |
| Enchantment Draft JSON | `enchantment_core/design/<namespace>/enchantment/<id>.json` |
| Spell Field JSON | `enchantment_core/design/<namespace>/spell_field/<id>.json` |
| Java Datagen (Enchantment) | `enchantment_core/design/<namespace>/datagen/<PascalCaseId>EnchantmentDatagen.java` |
| Java Datagen (Spell Field) | `enchantment_core/design/<namespace>/datagen/<PascalCaseId>SpellField.java` |
| Datapack-Ready Enchantment JSON | `enchantment_core/export/<namespace>/data/<namespace>/enchantment/<id>.json` |
| Merged Description Keys JSON | `enchantment_core/export/<namespace>/description_keys.json` |
| Timestamped Lang JSON Export | `enchantment_core/export/<namespace>/lang/en_us_<yyyyMMdd_HHmmss>.json` |

---

## Keyboard Accessibility & Screen Reader Support

The entire Editor Suite is navigable without a mouse and integrates with Minecraft's vanilla Narrator:

* **5 Focus Regions:** `HEADER`, `OUTLINE`, `SEARCH`, `DETAIL`, and `FOOTER`.
* **Linear Traversal (`Tab` / `Shift+Tab`):** Moves sequentially through every focusable control, including detail-pane sub-stages (toolbar buttons, breadcrumbs, `InspectorFormView` fields, `CodeTextArea`, and `SpellFieldEditorViewport`).
* **Pane Hopping (`F6` / `Shift+F6`):** Jumps directly between top-level regions without tabbing through every row.
* **Visible Focus Outlines:** Every focused row, button, slider, and pane renders a high-contrast outline (`DesignerTheme.CO_ROW_FOCUSED_OUTLINE`).
* **Vanilla Narrator:** Implements `updateNarrationState(NarrationElementOutput)` and transient status announcements emitting `TITLE`, `POSITION`, `HINT`, and `USAGE` cues for screen readers.

---

## Configurable Shortcuts

All 27 editor and viewport shortcuts are stored as Config Overhauled 2.0 `KeyBind` properties under `main` → `client` (`main-client.toml`), with `.disallowMouse()` and `.disallowModifierOnly()` safeguards. Unmodified typing keys are automatically suppressed while a text field has focus, while `Ctrl`/`Alt`/`Super` chords and function keys (`F1`–`F25`) remain active.

### Editor Shortcuts (`main.client.designer_shortcuts`)

| # | Config Key | Default | Action |
| :--- | :--- | :--- | :--- |
| 1 | `designer_shortcuts.quick_save` | `Ctrl + S` | Save current draft or merge description key |
| 2 | `designer_shortcuts.undo` | `Ctrl + Z` | Undo last snapshot (outside text inputs) |
| 3 | `designer_shortcuts.redo` | `Ctrl + Y` | Redo last undone snapshot |
| 4 | `designer_shortcuts.redo_alt` | `Ctrl + Shift + Z` | Alternate redo binding |
| 5 | `designer_shortcuts.focus_search` | `Ctrl + F` | Focus outline search bar & show filter guide |
| 6 | `designer_shortcuts.next_pane` | `F6` | Cycle focus forward between top-level panes |
| 7 | `designer_shortcuts.previous_pane` | `Shift + F6` | Cycle focus backward between top-level panes |
| 8 | `designer_shortcuts.toggle_wide_mode` | `Ctrl + Shift + W` | Toggle 3-pane Widescreen mode (Spell Field Editor) |
| 9 | `designer_shortcuts.trigger_autocomplete` | `Ctrl + Space` | Open token autocomplete popup (Description Builder) |
| 10 | `designer_shortcuts.apply_modal` | `Ctrl + Enter` | Apply and close multiline modal editors |

### 3D Viewport Shortcuts (`main.client.viewport_shortcuts`)

These 17 Numpad-default bindings work **even while a numeric form field is focused**, letting you inspect geometry changes from any angle without losing focus in the inspector:

| # | Config Key | Default | Action |
| :--- | :--- | :--- | :--- |
| 1 | `viewport_shortcuts.orbit_left` | `Numpad 4` | Orbit camera left |
| 2 | `viewport_shortcuts.orbit_right` | `Numpad 6` | Orbit camera right |
| 3 | `viewport_shortcuts.orbit_up` | `Numpad 8` | Orbit camera up |
| 4 | `viewport_shortcuts.orbit_down` | `Numpad 2` | Orbit camera down |
| 5 | `viewport_shortcuts.pan_left` | `Shift + Numpad 4` | Pan camera left |
| 6 | `viewport_shortcuts.pan_right` | `Shift + Numpad 6` | Pan camera right |
| 7 | `viewport_shortcuts.pan_up` | `Shift + Numpad 8` | Pan camera up |
| 8 | `viewport_shortcuts.pan_down` | `Shift + Numpad 2` | Pan camera down |
| 9 | `viewport_shortcuts.zoom_in` | `Numpad +` | Zoom camera in |
| 10 | `viewport_shortcuts.zoom_out` | `Numpad -` | Zoom camera out |
| 11 | `viewport_shortcuts.reset_camera` | `Numpad 5` | Reset to default isometric view |
| 12 | `viewport_shortcuts.snap_top` | `Numpad 7` | Snap to top orthographic view (`+Y`) |
| 13 | `viewport_shortcuts.snap_front` | `Numpad 1` | Snap to front orthographic view (`+Z`) |
| 14 | `viewport_shortcuts.snap_side` | `Numpad 3` | Snap to side orthographic view (`+X`) |
| 15 | `viewport_shortcuts.toggle_gizmo_space` | `Numpad 0` | Toggle World (`X/Y/Z`) vs. Caster-Local (`Fwd/Up/Right`) |
| 16 | `viewport_shortcuts.preview_level_up` | `Numpad *` | Increment 3D preview enchantment level |
| 17 | `viewport_shortcuts.preview_level_down` | `Numpad /` | Decrement 3D preview enchantment level |

*(Laptop / tenkeyless users without a Numpad can either rebind these keys in `main.client.viewport_shortcuts` or focus the 3D canvas to use the built-in Arrow / `=` / `-` / `R` / `1`–`3` / `W` / `[` / `]` fallbacks documented on the next page.)*
