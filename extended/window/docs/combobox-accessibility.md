# Combobox, list box and option, with the active descendant (#419, compose-rust #942)

## The signal (one path for every platform)

A combobox points at one option of its list box while keyboard focus stays in the field: the
*active descendant*. Compose has no relation from one node to another, so what travels is the
option's **name**:

- compose-rust's renderer gives every window the same `AccessibleElement` records. A combobox is
  `ElementRole.COMBO_BOX`, a list box `ElementRole.LIST`, an option `ElementRole.LIST_ITEM`. The
  combobox is `EXPANDABLE` (and `EXPANDED` while open) and its `value` is the active option's
  name.
- In the Compose semantics tree that name ends the combobox's state description:
  `"combobox[, expanded|collapsed][, has popup][, <option name>]"`; a list box says `"listbox"`
  and an option `"option"`. The fork's scene (`SceneAccessibility.describe`) and the web overlay
  read the same text with `declaredDescriptionOf` (common) / its web copy, so a Compose app that
  writes that description gets the same roles and active option as compose-rust does.

Which element is the active option is decided once, in common, by `activeOptionIndex(elements,
combobox)`: the `LIST_ITEM` whose label equals the combobox's value; where several do, a
`SELECTED` one first, else the first in order; none where the value is empty or matches no
option. A **list box** is a `LIST` that holds the active option of some combobox
(`isListBox`). The Windows bridge, written in C, mirrors the rule in `dxc_uia_active_option`
(`win32_uia.h`).

## What each platform reports

| | Combobox | List box | Option | Active option | Event when it changes |
|---|---|---|---|---|---|
| Windows (UIA) | `ComboBox` control type, ExpandCollapse, Value = option name | `List` | `ListItem`, SelectionItem | Value of the combobox | `SelectionItem_ElementSelected` on the new option while focus stays on the combobox; ExpandCollapse state change on open and close |
| Linux (AT-SPI) | `ROLE_COMBO_BOX`, `STATE_EXPANDABLE`, `STATE_EXPANDED` while open | `ROLE_LIST_BOX` | `ROLE_LIST_ITEM`, `STATE_SELECTABLE` | `AtspiNode.activeDescendant` | `object:active-descendant-changed` from the combobox with the option; `object:state-changed:expanded` |
| Web (`ui` web overlay) | `role="combobox"`, `aria-expanded` | `role="listbox"` | `role="option"`, an `id` | `aria-activedescendant` = the option's `id` | the attribute changes; the browser announces it |
| macOS (Kotlin/Native window) | `AXComboBox`, `AXExpanded`, value = option name, `AXLinkedUIElements` = the list box | `AXList`, `AXSelectedChildren` = the active option (and any selected option) | `AXGroup` in the list (as AppKit and WebKit do), `AXSelected` | `AXSelectedChildren` of the list box | `AXSelectedChildrenChanged` on the list box, `AXValueChanged` on the combobox |

An option's `id` on the web is its test tag when it has one, else `compose-a11y-<semantics id>`.

## Not in this change

- The GraalVM macOS window (`appkit_accessibility.h`) keeps roles, value and `AXExpanded` but does
  not yet report `AXSelectedChildren` or `AXLinkedUIElements`: its C record has no field for a
  relation. The rule it would use is `macosAxSelectedChildren` / `macosAxLinked` in common.

## Tests (written first)

- **common:** `declaredDescriptionOf` reads role, open state and option name;
  `activeOptionIndex` finds the option by name, prefers a selected one, finds none for an
  unknown name. `MacosAccessibilityTest`: the list box's selected children are the active
  option and the combobox links to the list box.
- **Linux (common AtspiTest):** a combobox is `COMBO_BOX` and expandable, the list holding its
  option is `LIST_BOX`, the combobox's node names the option as its active descendant, and the
  bridge's diff sends `ActiveDescendantChanged` when it moves.
- **Windows (`win32_shared_test.c`):** `dxc_uia_active_option` finds the option by the
  combobox's value and prefers a selected one.
- **Web (`webTest`):** a combobox, list box and options from their state descriptions get
  `role`, `aria-expanded` and an `aria-activedescendant` that names the option element.
