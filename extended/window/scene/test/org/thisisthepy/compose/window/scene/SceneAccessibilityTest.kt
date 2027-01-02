package org.thisisthepy.compose.window.scene

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.popup
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.thisisthepy.compose.window.AccessibleAction
import org.thisisthepy.compose.window.AccessibleElement
import org.thisisthepy.compose.window.AccessibleState
import org.thisisthepy.compose.window.CaptionAction
import org.thisisthepy.compose.window.ElementRole
import org.thisisthepy.compose.window.WindowCaption
import org.thisisthepy.compose.window.WindowConfig

class SceneAccessibilityTest {
    private var clicks = 0

    @Composable
    private fun Controls() {
        var checked by remember { mutableStateOf(true) }
        var typed by remember { mutableStateOf("hello") }
        Column {
            Box(
                Modifier.offset(10.dp, 20.dp).size(80.dp, 30.dp)
                    .semantics { contentDescription = "Send" }
                    .clickable(role = Role.Button) { clicks++ },
            )
            Box(Modifier.size(40.dp).toggleable(value = checked, role = Role.Checkbox) { checked = it }) {
                BasicText("Remember me")
            }
            BasicTextField(typed, { typed = it }, Modifier.size(120.dp, 30.dp))
        }
    }

    private fun opened(platform: FakePlatform, content: @Composable () -> Unit): ComposeWindowHost {
        val host = ComposeWindowHost(platform, WindowConfig("a11y", 300, 200), { FakeSurface() }, content = content)
        assertTrue(host.open())
        return host
    }

    private fun FakePlatform.last(): List<AccessibleElement> = assertNotNull(pushed.lastOrNull(), "nothing was pushed")

    @Test
    fun nfr8_nothing_is_described_while_no_reader_is_listening() {
        val platform = FakePlatform()
        val host = opened(platform) { Controls() }
        repeat(3) { host.turn(0) }
        assertEquals(0, platform.pushed.size)
        host.close()
    }

    @Test
    fun nfr8_controls_reach_the_platform_with_role_label_value_states_actions_and_points() {
        val platform = FakePlatform().apply { scale = 2f; listening = true }
        val host = opened(platform) { Controls() }
        repeat(3) { host.turn(0) }
        val elements = platform.last()

        val send = elements.single { it.label == "Send" }
        assertEquals(ElementRole.BUTTON, send.role)
        assertTrue(send.actions and AccessibleAction.PRESS != 0)
        assertTrue(send.states and AccessibleState.ENABLED != 0)
        // Window points: 10 by 20 points in at a scale of 2 is 20 by 40 pixels in the scene.
        assertEquals(10f, send.x, 0.5f)
        assertEquals(20f, send.y, 0.5f)
        assertEquals(80f, send.width, 0.5f)

        val box = elements.single { it.role == ElementRole.CHECKBOX }
        assertEquals("Remember me", box.label)
        assertTrue(box.states and AccessibleState.CHECKABLE != 0)
        assertTrue(box.states and AccessibleState.CHECKED != 0)

        val field = elements.single { it.role == ElementRole.FIELD }
        assertEquals("hello", field.value)
        assertTrue(field.states and AccessibleState.EDITABLE != 0)
        assertTrue(field.actions and AccessibleAction.SET_VALUE != 0)
        assertTrue(elements.all { it.id >= 0 }, "every element has the scene's id")
        host.close()
    }

    @Test
    fun nfr8_a_reader_pressing_a_control_runs_its_click_and_a_new_value_reaches_a_field() {
        val platform = FakePlatform().apply { listening = true }
        val host = opened(platform) { Controls() }
        repeat(3) { host.turn(0) }
        val send = platform.last().single { it.label == "Send" }
        val field = platform.last().single { it.role == ElementRole.FIELD }

        platform.readerAsks += Triple(send.id, AccessibleAction.PRESS, null)
        platform.readerAsks += Triple(field.id, AccessibleAction.SET_VALUE, "typed by a reader")
        repeat(3) { host.turn(0) }

        assertEquals(listOf(true, true), platform.readerAnswers)
        assertEquals(1, clicks)
        assertEquals("typed by a reader", platform.last().single { it.role == ElementRole.FIELD }.value)
        host.close()
    }

    @Test
    fun fr19_4_buttons_the_scene_draws_are_in_the_tree_and_act_on_the_window() {
        val platform = FakePlatform().apply {
            listening = true
            captionNow = WindowCaption(height = 32f, buttonsWidth = 138f, buttonsAtStart = false, buttonsDrawnByScene = true)
        }
        val host = opened(platform) { BasicText("content") }
        repeat(3) { host.turn(0) }
        val close = platform.last().single { it.label == "Close" }
        assertEquals(ElementRole.BUTTON, close.role)
        // At the trailing end, inside the caption.
        assertTrue(close.x > 150f, "close is at ${close.x}")
        assertTrue(close.y < 32f)

        platform.readerAsks += Triple(close.id, AccessibleAction.PRESS, null)
        host.turn(0)
        assertEquals(listOf(CaptionAction.Close), platform.captionActions)

        // The content starts below the caption.
        val content = platform.last().single { it.label == "content" }
        assertTrue(content.y >= 32f, "content is at ${content.y}")
        host.close()
    }

    @Test
    fun fr19_4_content_that_lays_itself_out_against_the_caption_reads_it() {
        val platform = FakePlatform().apply { captionNow = WindowCaption(height = 28f, buttonsWidth = 70f) }
        var seen: WindowCaption? = null
        val host = ComposeWindowHost(platform, WindowConfig("bar", 300, 200), { FakeSurface() }, padContentForCaption = false) {
            seen = LocalWindowCaption.current
        }
        assertTrue(host.open())
        host.turn(0)
        assertEquals(platform.captionNow, seen)
        host.close()
    }

    @Composable
    private fun Containers(expanded: Boolean, onExpanded: (Boolean) -> Unit) {
        Column {
            Row(Modifier.selectableGroup()) {
                for ((index, title) in listOf("Home", "Settings").withIndex()) {
                    Box(Modifier.size(40.dp).selectable(selected = index == 0, role = Role.Tab) {}) { BasicText(title) }
                }
            }
            Column(Modifier.semantics { collectionInfo = CollectionInfo(rowCount = 2, columnCount = 1) }) {
                for (row in 0 until 2) {
                    Box(Modifier.semantics(mergeDescendants = true) { collectionItemInfo = CollectionItemInfo(row, 1, 0, 1) }) { BasicText("Row $row") }
                }
            }
            Box(Modifier.semantics { popup() }) {
                Column {
                    Box(Modifier.clickable {}) { BasicText("Copy") }
                    Box(Modifier.clickable {}) { BasicText("Paste") }
                }
            }
            Box(
                Modifier.size(40.dp).semantics {
                    contentDescription = "Details"
                    if (expanded) collapse { onExpanded(false); true } else expand { onExpanded(true); true }
                },
            )
        }
    }

    @Test
    fun a_tab_row_a_list_a_menu_and_an_expandable_node_take_their_roles() {
        val platform = FakePlatform().apply { listening = true }
        var expanded by mutableStateOf(false)
        val host = opened(platform) { Containers(expanded) { expanded = it } }
        repeat(3) { host.turn(0) }
        val elements = platform.last()
        fun byId(id: Int) = elements.single { it.id == id }

        val tabs = elements.filter { it.role == ElementRole.TAB }
        assertEquals(listOf("Home", "Settings"), tabs.map { it.label })
        assertEquals(ElementRole.TAB_GROUP, byId(tabs.first().parentId).role)

        val items = elements.filter { it.role == ElementRole.LIST_ITEM }
        assertEquals(listOf("Row 0", "Row 1"), items.map { it.label })
        assertEquals(ElementRole.LIST, byId(items.first().parentId).role)

        val menuItems = elements.filter { it.role == ElementRole.MENU_ITEM }
        assertEquals(listOf("Copy", "Paste"), menuItems.map { it.label })
        assertEquals(1, elements.count { it.role == ElementRole.MENU })

        val details = elements.single { it.label == "Details" }
        assertTrue(details.states and AccessibleState.EXPANDABLE != 0)
        assertTrue(details.states and AccessibleState.EXPANDED == 0)
        assertEquals(AccessibleAction.EXPAND, details.actions and (AccessibleAction.EXPAND or AccessibleAction.COLLAPSE))

        platform.readerAsks += Triple(details.id, AccessibleAction.EXPAND, null)
        repeat(3) { host.turn(0) }
        assertEquals(listOf(true), platform.readerAnswers)
        val opened = platform.last().single { it.label == "Details" }
        assertTrue(opened.states and AccessibleState.EXPANDED != 0)
        assertEquals(AccessibleAction.COLLAPSE, opened.actions and (AccessibleAction.EXPAND or AccessibleAction.COLLAPSE))
        host.close()
    }

    /** A lazy list builds the rows in sight; what it says about itself is the whole of it. */
    @Test
    fun a_lazy_list_of_1000_items_says_so_and_each_item_which_one_it_is() {
        val platform = FakePlatform().apply { listening = true }
        var rows by mutableStateOf(1_000)
        val host = opened(platform) {
            LazyColumn(
                Modifier.size(100.dp, 100.dp).semantics { collectionInfo = CollectionInfo(rowCount = rows, columnCount = 1) },
                state = rememberLazyListState(initialFirstVisibleItemIndex = 500),
            ) {
                items(rows) { row ->
                    Box(
                        Modifier.size(100.dp, 20.dp).semantics(mergeDescendants = true) {
                            collectionItemInfo = CollectionItemInfo(row, 1, 0, 1)
                        },
                    ) { BasicText("Row $row") }
                }
            }
        }
        repeat(3) { host.turn(0) }
        val list = platform.last().single { it.role == ElementRole.LIST }
        assertEquals(1_000, list.rowCount)
        assertEquals(-1, list.rowIndex)
        val items = platform.last().filter { it.role == ElementRole.LIST_ITEM }
        assertTrue(items.size < 100, "only the rows in sight are there: ${items.size}")
        assertEquals(items.map { it.label }, items.map { "Row ${it.rowIndex}" })
        assertTrue(items.any { it.rowIndex == 500 }, "$items")

        rows = 1_001
        repeat(3) { host.turn(0) }
        assertEquals(1_001, platform.last().single { it.role == ElementRole.LIST }.rowCount)
        host.close()
    }

    /** A row of items is numbered along its columns; a grid of both has no one count. */
    @Test
    fun a_horizontal_list_is_counted_across_and_a_grid_is_not_counted() {
        val platform = FakePlatform().apply { listening = true }
        val host = opened(platform) {
            Column {
                for ((name, info) in listOf("across" to CollectionInfo(1, 3), "grid" to CollectionInfo(2, 3))) {
                    Row(Modifier.semantics { contentDescription = name; collectionInfo = info }) {
                        Box(Modifier.size(20.dp).semantics { contentDescription = "$name item"; collectionItemInfo = CollectionItemInfo(0, 1, 2, 1) })
                    }
                }
            }
        }
        repeat(3) { host.turn(0) }
        fun said(name: String) = platform.last().single { it.label == name }.let { it.rowCount to it.rowIndex }
        assertEquals(3 to -1, said("across"))
        assertEquals(-1 to 2, said("across item"))
        assertEquals(-1 to -1, said("grid"))
        assertEquals(-1 to -1, said("grid item"))
        host.close()
    }

    /** compose-rust#942: what is typed names no option, so the window is given the option's id. */
    @Test
    fun an_editable_combobox_gives_the_id_of_the_option_it_names() {
        val platform = FakePlatform().apply { listening = true }
        var active by mutableStateOf<String?>("Banana")
        val host = opened(platform) {
            Column {
                BasicTextField(
                    "an", {},
                    Modifier.size(120.dp, 30.dp).semantics {
                        stateDescription = listOfNotNull("combobox", "expanded", active).joinToString(", ")
                    },
                )
                for (name in listOf("Apple", "Banana", "Cherry")) {
                    Box(
                        Modifier.size(120.dp, 30.dp).semantics {
                            contentDescription = name
                            stateDescription = "option"
                        },
                    )
                }
            }
        }
        fun check(option: String?) {
            repeat(3) { host.turn(0) }
            val elements = platform.last()
            val box = elements.single { it.role == ElementRole.COMBO_BOX }
            assertEquals("an", box.value, "its value stays what is typed")
            assertEquals(elements.singleOrNull { it.label == option }?.id ?: -1, box.activeOptionId, "$option")
        }
        check("Banana")
        // Nothing else a reader is told about the combobox changes, so the id alone has to do.
        active = "Cherry"
        check("Cherry")
        active = null
        check(null)
        host.close()
    }

    @Test
    fun declared_element_roles_override_inferred_scene_roles() {
        val roleKey = androidx.compose.ui.semantics.SemanticsPropertyKey<Int>("TestDeclaredRole")
        val previous = SceneDeclaredElements.of
        SceneDeclaredElements.of = { config -> config.getOrNull(roleKey)?.let { DeclaredElement(role = it) } }
        try {
            val platform = FakePlatform().apply { listening = true }
            val host = opened(platform) {
                Box(
                    Modifier
                        .size(120.dp, 40.dp)
                        .semantics {
                            contentDescription = "Tabs"
                            collectionInfo = CollectionInfo(rowCount = 2, columnCount = 1)
                            this[roleKey] = ElementRole.TAB_GROUP
                        },
                )
                Box(
                    Modifier
                        .size(120.dp, 40.dp)
                        .semantics {
                            contentDescription = "Card"
                            this[roleKey] = ElementRole.GROUP
                        },
                )
            }
            repeat(3) { host.turn(0) }
            val elements = platform.last()
            assertEquals(ElementRole.TAB_GROUP, elements.single { it.label == "Tabs" }.role)
            assertEquals(ElementRole.GROUP, elements.single { it.label == "Card" }.role)
            host.close()
        } finally {
            SceneDeclaredElements.of = previous
        }
    }

    @Test
    fun a_declared_role_wins_over_one_compose_names_and_without_one_a_labelled_container_reads_as_text() {
        val roleKey = androidx.compose.ui.semantics.SemanticsPropertyKey<Int>("TestDeclaredRole")
        val previous = SceneDeclaredElements.of
        SceneDeclaredElements.of = { config -> config.getOrNull(roleKey)?.let { DeclaredElement(role = it) } }
        try {
            val platform = FakePlatform().apply { listening = true }
            val host = opened(platform) {
                Column {
                    Box(
                        Modifier.size(80.dp, 30.dp)
                            .semantics { contentDescription = "Trust"; this[roleKey] = ElementRole.OUTLINE_ROW }
                            .clickable(role = Role.Button) {},
                    )
                    Box(Modifier.size(80.dp, 30.dp).semantics { contentDescription = "Trust this folder?" })
                }
            }
            repeat(3) { host.turn(0) }
            val elements = platform.last()
            val row = elements.single { it.label == "Trust" }
            assertEquals(ElementRole.OUTLINE_ROW, row.role, "a pressable row the application declared is a row")
            assertTrue(row.actions and AccessibleAction.PRESS != 0, "and can still be pressed")
            assertEquals(ElementRole.TEXT, elements.single { it.label == "Trust this folder?" }.role)
            host.close()
        } finally {
            SceneDeclaredElements.of = previous
        }
    }

    private fun told(content: @Composable () -> Unit): List<AccessibleElement> {
        val platform = FakePlatform().apply { listening = true }
        val host = opened(platform, content)
        repeat(3) { host.turn(0) }
        return platform.last().also { host.close() }
    }

    @Test
    fun a_field_is_not_named_by_what_is_typed_in_it() {
        val fields = told {
            Column {
                BasicTextField("fn main() {}", {}, Modifier.size(120.dp, 30.dp))
                BasicTextField("a", {}, Modifier.size(120.dp, 30.dp).semantics { contentDescription = "Name" })
            }
        }.filter { it.role == ElementRole.FIELD }
        assertEquals(listOf("" to "fn main() {}", "Name" to "a"), fields.map { it.label to it.value })
    }

    @Test
    fun a_control_of_several_texts_is_named_by_all_of_them() {
        val elements = told {
            Column(Modifier.clickable(role = Role.Button) {}) {
                BasicText("Save")
                BasicText("as a copy")
            }
        }
        assertEquals("Save as a copy", elements.single { it.role == ElementRole.BUTTON }.label)
    }

    @Test
    fun a_named_region_holding_controls_is_a_group_and_stays_one_when_it_moves() {
        val platform = FakePlatform().apply { listening = true }
        var x by mutableStateOf(0)
        val host = opened(platform) {
            Column(Modifier.offset(x.dp, 0.dp).semantics { contentDescription = "Project" }) {
                Box(Modifier.size(80.dp, 30.dp).clickable(role = Role.Button) {}.semantics { contentDescription = "Open" })
            }
        }
        fun check(at: Float) {
            repeat(3) { host.turn(0) }
            val region = platform.last().single { it.label == "Project" }
            assertEquals(ElementRole.GROUP, region.role)
            assertEquals(at, region.x, 0.5f)
            assertEquals(region.id, platform.last().single { it.label == "Open" }.parentId)
        }
        check(0f)
        x = 40
        check(40f)
        host.close()
    }

    @Test
    fun a_button_holding_a_button_of_the_same_name_is_one_button() {
        fun names(inner: String) = told {
            Box(Modifier.clickable(role = Role.Button) {}.semantics { contentDescription = "Yes" }) {
                Box(Modifier.size(80.dp, 30.dp).clickable(role = Role.Button) {}.semantics { contentDescription = inner })
            }
        }.filter { it.role == ElementRole.BUTTON }.map { it.label }
        assertEquals(listOf("Yes"), names("Yes"))
        assertEquals(listOf("Yes", "Details"), names("Details"))
    }

    /** What an application knows and Compose has no word for: states, and the option a combobox points at. */
    @Test
    fun a_declared_element_gives_its_states_its_value_and_its_active_option() {
        val declaredKey = androidx.compose.ui.semantics.SemanticsPropertyKey<DeclaredElement>("TestDeclared")
        val previous = SceneDeclaredElements.of
        SceneDeclaredElements.of = { config -> config.getOrNull(declaredKey) }
        try {
            val platform = FakePlatform().apply { listening = true }
            var active by mutableStateOf<Any?>("b")
            val host = opened(platform) {
                Column {
                    BasicTextField(
                        "so", {},
                        Modifier.size(120.dp, 30.dp).semantics {
                            stateDescription = "combobox, expanded"
                            this[declaredKey] = DeclaredElement(
                                role = ElementRole.COMBO_BOX,
                                states = AccessibleState.EXPANDABLE or AccessibleState.EXPANDED,
                                spokenState = "combobox, expanded",
                                activeOption = active,
                            )
                        },
                    )
                    // Two options of one name: only what the application calls them tells them apart.
                    for (option in listOf("a", "b")) {
                        Box(
                            Modifier.size(120.dp, 30.dp).semantics {
                                contentDescription = "Sonnet"
                                this[declaredKey] = DeclaredElement(role = ElementRole.LIST_ITEM, option = option)
                            },
                        )
                    }
                    Box(
                        Modifier.size(120.dp, 30.dp).semantics {
                            contentDescription = "src"
                            stateDescription = "tree item, collapsed"
                            this[declaredKey] = DeclaredElement(
                                role = ElementRole.OUTLINE_ROW,
                                states = AccessibleState.EXPANDABLE,
                                spokenState = "tree item, collapsed",
                            )
                        },
                    )
                }
            }
            fun check(option: Int?) {
                repeat(3) { host.turn(0) }
                val elements = platform.last()
                val box = elements.single { it.role == ElementRole.COMBO_BOX }
                assertEquals("so", box.value)
                assertTrue(box.states and AccessibleState.EXPANDED != 0)
                val options = elements.filter { it.role == ElementRole.LIST_ITEM }
                assertEquals(option?.let { options[it].id } ?: -1, box.activeOptionId)
                val row = elements.single { it.label == "src" }
                assertEquals(null, row.value, "the role and the state were read as text too")
                assertEquals(AccessibleState.EXPANDABLE, row.states and (AccessibleState.EXPANDABLE or AccessibleState.EXPANDED))
            }
            check(1)
            active = "a"
            check(0)
            active = "gone"
            check(null)
            host.close()
        } finally {
            SceneDeclaredElements.of = previous
        }
    }
}
