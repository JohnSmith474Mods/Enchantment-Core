---
description: "Complete guide to the Enchantment Editor and the 3D Spell Field Editor in Enchantment Core 2.0.x: templates, gizmos, World/Local space, Caster Dummy, Widescreen mode, and Java datagen export."
---

# Enchantment & 3D Spell Field Editors

Enchantment Core 2.0.x pairs a visual **Enchantment Editor** (`EnchantmentDesignerScreen`) with an interactive **3D Spell Field Editor** (`SpellFieldDesignerScreen`). You can launch either editor standalone or open the 3D Spell Field Editor directly inside an enchantment draft to sculpt trigger effects live.

---

## Enchantment Editor (`EnchantmentDesignerScreen`)

Open with `/enchantment_core create enchantment <new_id> [<namespace>]` or `/enchantment_core edit enchantment <namespace> <id>`.

<figure><img src="https://i.imgur.com/idAYElF.png" alt="Enchantment Editor Master-Detail View"><figcaption>The Enchantment Editor showing the collapsible outline tree, validation status, and declarative inspector form.</figcaption></figure>

### Quick-Start Templates

When creating a new enchantment (via command or the **Switch ▼** header menu), choose from four built-in starter templates (`EnchantmentDraftState.Template`):

| Template | Pre-Populated Structure |
| :--- | :--- |
| **Blank** | Minimal valid enchantment definition ready for custom components. |
| **Armor Attribute Passive** | Armor-compatible definition with a `minecraft:attributes` entry. |
| **Weapon Post-Attack** | Melee weapon definition wired with a `minecraft:post_attack` effect entry. |
| **Spell Field Trigger** | Pre-bound `enchantment_core:spell_field` effect attached to an attack/trigger component. |

### Outline Structure

The left outline tree organizes every enchantment into three top-level sections:

1. **Definition**
   * **Identity:** Display description / translation key, supported items, primary items, equipment slots, and exclusive set.
   * **Compatibility:** Tag and item compatibility helpers.
   * **Costs:** Enchantment `weight`, `max_level`, `min_cost` (`base`, `per_level_above_first`), `max_cost`, and `anvil_cost`.
2. **Effects**
   * Add any vanilla, Enchantment Core, or third-party effect component registered in `DesignerRegistry` (unregistered third-party schemas still work via the **Auto-Inferred Fallback Inspector**).
   * Reorder, duplicate, or delete conditional effect cards, and drill recursively into nested `minecraft:all_of` sub-effect trees.
   * Bind virtual **Spell Field** entries (`SpellFieldBinding`) to any trigger component whose `EffectComponentKind.supportsSpellFieldTrigger()` returns `true` (`POST_ATTACK_LIST`, `CONDITIONAL_ENTITY_LIST`, `CONDITIONAL_LOCATION_LIST`), configuring `enchanted`/`affected` targets or referencing a saved Spell Field library draft.
3. **Export**
   * **Raw JSON:** Live-editable JSON view with **Apply** (validates and commits back to the draft), **Copy**, and **Export** (writes datapack-ready JSON to `enchantment_core/export/<namespace>/data/<namespace>/enchantment/<id>.json`).
   * **Java Datagen:** Read-only Mojmap `Enchantment.enchantment(Enchantment.definition(...))` bootstrap class emitted by `JavaDatagenEmitter` with **Copy** and **Export** (`enchantment_core/design/<namespace>/datagen/<PascalCaseId>EnchantmentDatagen.java`).

### Integrated Sub-Editors

Without leaving your active enchantment draft, you can:

* **Edit Embedded Spell Fields:** Click a bound Spell Field entry to open `SpellFieldDesignerScreen` in **Embedded Mode** (`Apply & Back` writes changes straight into the enchantment draft).
* **Preview & Write Descriptions:** Launch the **Description Builder** directly from the draft—the editor constructs a live preview `Holder<Enchantment>` preserving tags, ID, and unsaved `enchantment_core:pointer` values so you can author tooltips before saving to disk.

---

## 3D Spell Field Editor (`SpellFieldDesignerScreen`)

Open standalone with `/enchantment_core create spell_field <new_id> [<namespace>]` or `/enchantment_core edit spell_field <namespace> <id>`, or embedded from any Spell Field binding inside the Enchantment Editor.

### Operating Modes & Payload Types

* **Standalone Mode:** Footer displays **Save JSON** (writes `enchantment_core/design/<namespace>/spell_field/<id>.json`) and **Done**.
* **Embedded Mode:** Footer displays **Apply & Back** (commits into the parent enchantment draft) and **Cancel**.
* **Payload Switcher:** Author either an **Instant Spell Field** (`enchantment_core:spell_field`) or a **Persistent Anchor** (`enchantment_core:summon_spell_field_anchor`) with `duration`, `tick_rate`, `activation_delay`, `active_phase`, `rest_phase`, `use_origin`, and `visual_config`.

### Outline Nodes

* **Volumes:** One or more `Volume #N` entries (shape + spatial offset) and their nested **Topology** nodes (`origin_range`, `axial_range`, `radial_range`, `axis`, scaling functions, distance metric).
* **Effects:** Categorized into **Entity**, **Block**, **Volume**, and **Visual** lists.
* **Anchor & Anchor Visuals:** Timing phases, texture/model ID, scale, frame count, tick rate, and tint.
* **Export:** Live-editable **Raw JSON** and read-only **Java Datagen** (`<PascalCaseId>SpellField.java`).

---

## View Switcher & Width-Guarded 3-Pane Widescreen Mode

The Spell Field Editor adapts cleanly to both compact windows and widescreen monitors:

{% tabs %}
{% tab title="Standard Mode (< 660px or Wide Off)" %}
A tri-state **Mode** button cycles the single right-hand detail pane through:

1. **`Mode: 3D`** — Full-height interactive 3D viewport (`SpellFieldEditorViewport`).
2. **`Mode: Form`** — Declarative inspector form (`InspectorFormView`) for the selected outline node.
3. **`Mode: JSON`** — Live-editable node JSON view (`CodeTextArea`).
{% endtab %}

{% tab title="Widescreen 3-Pane Mode (>= 660px)" %}
When the window is at least **`660px`** wide (`MIN_WIDE_WIDTH`), click **⤢ Wide** in the header (or press `Ctrl + Shift + W`) to split the screen into three live panes:

```text
[ Outline Tree ] | [ Form / JSON Inspector (44%) ] | [ Always-Live 3D Viewport ]
```

* The center pane toggles between **Form** and **JSON** while the **3D Viewport** remains continuously visible and interactive on the right.
* Your Widescreen preference is saved automatically in `main.client.designer.spell_field_wide_mode`.
{% endtab %}
{% endtabs %}

<figure><img src="https://i.imgur.com/TOcm5Iu.png" alt="3D Spell Field Editor Widescreen 3-Pane View"><figcaption>The 3D Spell Field Editor in Widescreen 3-pane mode showing the Outline tree, live inspector form, and interactive 3D viewport with gizmos.</figcaption></figure>

---

## Interactive 3D Viewport (`SpellFieldEditorViewport`)

The 3D viewport uses a dimetric/orthographic projection so spatial bounds, topologies, and vectors stay crisp and measurable at any zoom level.

### Camera & Gizmo Controls

* **Mouse Controls:**
  * **Left-Click Drag:** Orbit camera around the epicenter (or drag an active gizmo handle).
  * **Middle-Click Drag** *(or `Shift + Right-Click Drag`)*: Pan camera.
  * **Scroll Wheel:** Zoom in / out.
  * **Orthographic Snap Buttons:** One-click `+X`, `-X`, `+Y`, `-Y`, `+Z`, `-Z`, and `Iso` presets.
* **3D Gizmos:** Independently toggle **Translate** (volume offset), **Scale** (shape radius/extents), and **Rotate** (topology axis orientation).
* **Coordinate Space (`Wld` / `Loc`):** Switch gizmo axes between **World Space** (`X / Y / Z`) and **Caster-Local Space** (`Forward / Up / Right`, aligned to the Caster Dummy's facing).
* **Snapping Precision:** Dragging snaps by **`0.25` blocks** and **`15°`** by default. Hold **`Shift`** for fine **`5°`** rotation steps, or **`Ctrl`** for coarse **`45°`** steps.
* **Contextual Quick-Convert Pills:**
  * **`->Cuboid`** appears when selecting a `CubeShape` to convert it into an independent 3-axis `CuboidShape` in one click.
  * **`+Axis`** appears on omnidirectional spherical topologies to add an axial vector immediately.

### LBV-Aware Gizmo Dragging

Dragging a Translate or Scale gizmo directly updates underlying `LevelBasedValue` JSON nodes:

* **`minecraft:constant`** and **`minecraft:linear`** values (as well as values wrapped inside `enchantment_core:pointer`) are edited seamlessly in place at the active preview level (`- Lv 1/5 +`).
* Non-linear formulas (`polynomial`, `lookup`, `diminishing_returns`, etc.) automatically lock gizmo dragging and display an explanatory tooltip so complex math is never silently overwritten.

### Caster Dummy & Visual Layers

* **Caster Dummy:** Renders a wireframe unspawned vanilla `Marker` representing the caster, equipped with a draggable **Aim** orb for pitch/yaw plus one-click orientation presets (**`N`**, **`S`**, **`E`**, **`W`**, **`Up`**, **`Dn`**, **`Rst`**) to test `DeepCuboidShape`, `WideCuboidShape`, and Caster-Local `SpatialVector` offsets.
* **7 Independent Visual Layer Toggles:**

| Toggle | Layer Shown |
| :--- | :--- |
| **`Grid`** | Ground reference grid |
| **`Box`** | Volume `AABB` bounding boxes |
| **`Topo`** | Topology planes, caps, and spherical wireframes |
| **`Pts`** | Volumetric scalar falloff sample points |
| **`Vec`** | Directional `FieldAxis` vector arrows |
| **`Anc`** | Persistent anchor position & scale indicator |
| **`Cast`** | Caster Dummy wireframe & aim vector |

### Non-Numpad Focused Canvas Shortcuts

When the 3D canvas itself has keyboard focus (click or `Tab` onto it), these keyboard fallbacks work alongside the focus-independent Numpad bindings in `main.client.viewport_shortcuts`:

| Key | Action |
| :--- | :--- |
| `Arrow Keys` | Orbit camera |
| `Shift + Arrow Keys` | Pan camera |
| `=` / `-` | Zoom in / out |
| `R` | Reset camera to isometric view |
| `1` / `2` / `3` | Snap to Front (`+Z`) / Top (`+Y`) / Side (`+X`) |
| `W` | Toggle World vs. Caster-Local gizmo space |
| `[` / `]` | Decrease / increase preview enchantment level |
