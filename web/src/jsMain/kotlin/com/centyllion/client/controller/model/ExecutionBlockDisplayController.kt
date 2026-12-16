package com.centyllion.client.controller.model

import bulma.*
import bulma.extension.Switch
import com.centyllion.client.page.BulmaPage
import com.centyllion.model.*
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlin.properties.Delegates.observable

/** Icon of an execution block, in the explorer and in the editors. */
const val executionBlockIcon = "layer-group"

/** Probability given to a block when it stops being executed on every step. */
const val PROBABILISTIC_DEFAULT = 0.5

/** Values of the execution type list: mandatory on every step, or probabilistic. */
const val MANDATORY_EXECUTION = "mandatory"
const val PROBABILISTIC_EXECUTION = "probabilistic"

/**
 * Row of an execution block in the explorer, in the place the behaviours used to take.
 *
 * A block is shown with its name and identifier, its activation radio, an error-free folding
 * chevron, and the two arrows that move it in the execution order. Whether it runs on every step
 * or with a probability is chosen in its editor (Model tab), not here. Its content — the
 * behaviours and the modifiers it owns — is a sub-list: a click on one of them selects it and
 * opens its usual editor, exactly as the flat lists did before.
 *
 * The controller root is a [Column], like the other rows of the explorer, so the `is-selected`
 * mark of the editor works the same way.
 */
class ExecutionBlockDisplayController(
    val page: BulmaPage,
    block: ExecutionBlock,
    model: GrainModel
) : Controller<ExecutionBlock, GrainModel, Column> {

    var onToggleEnabled: (Boolean) -> Unit = { }
    var onMoveUp: () -> Unit = { }
    var onMoveDown: () -> Unit = { }
    var onDelete: () -> Unit = { }
    var onAddBehaviour: () -> Unit = { }
    var onAddModifier: () -> Unit = { }
    var onToggleBehaviourEnabled: (Behaviour, Boolean) -> Unit = { _, _ -> }
    var onToggleModifierEnabled: (SimulationModifier, Boolean) -> Unit = { _, _ -> }
    var onTransferBehaviour: (Behaviour) -> Unit = { }
    var onTransferModifier: (SimulationModifier) -> Unit = { }
    var onRemoveBehaviour: (Behaviour) -> Unit = { }
    var onRemoveModifier: (SimulationModifier) -> Unit = { }
    var onSelect: (ModelElement) -> Unit = { }

    override var data: ExecutionBlock by observable(block) { _, old, new ->
        if (old != new) refresh()
    }

    override var context: GrainModel by observable(model) { _, old, new ->
        if (old != new) refresh()
    }

    override var readOnly: Boolean by observable(false) { _, _, new ->
        enabledSwitch.disabled = new
        upButton.disabled = new
        downButton.disabled = new
        deleteButton.disabled = new
    }

    // --- activation of the block: a switch, like the behaviours and the modifiers ---

    private val enabledSwitch = Switch(
        text = "", checked = block.enabled, size = Size.Small
    ) { _, value -> onToggleEnabled(value) }

    private val enabledToggle = enabledSwitch

    init {
        enabledSwitch.root.querySelector("input")?.let { input ->
            input.setAttribute("data-block-id", "${block.id}")
            input.setAttribute("title", page.i18n("Active ?"))
        }
        enabledSwitch.root.addEventListener("click", { event: Event -> event.stopPropagation() })
    }

    val titleLabel = Label("${block.name} (E,${block.id})")

    // --- order in the execution sequence ---

    val upButton = iconButton(Icon("arrow-up", Size.Small), ElementColor.None, rounded = true, size = Size.Small) {
        onMoveUp()
    }

    val downButton = iconButton(Icon("arrow-down", Size.Small), ElementColor.None, rounded = true, size = Size.Small) {
        onMoveDown()
    }

    val deleteButton = iconButton(Icon("times", Size.Small), ElementColor.Danger, true, size = Size.Small) {
        onDelete()
    }

    // --- folding of the sub-list ---

    private val chevron = Icon("chevron-up", Size.Small)

    private val chevronButton = iconButton(chevron, ElementColor.None, rounded = true, size = Size.Small) {
        val collapsed = !content.hidden
        content.hidden = collapsed
        chevron.root.querySelector("i")?.classList?.let { classes ->
            classes.remove(if (collapsed) "fa-chevron-up" else "fa-chevron-down")
            classes.add(if (collapsed) "fa-chevron-down" else "fa-chevron-up")
        }
    }

    init {
        // the row itself is clickable (selection): the controls must not select as a side effect
        listOf(upButton, downButton, deleteButton, chevronButton).forEach { button ->
            button.root.addEventListener("click", { event: Event -> event.stopPropagation() })
        }
        ExecutionBlockRows.register(this)
    }

    // --- sub-list: the behaviours then the modifiers of the block ---

    private val content = Column().apply {
        root.style.paddingTop = "0.35rem"
        root.style.borderTop = "1px solid #ededed"
        root.style.marginTop = "0.35rem"
    }

    val addBehaviourButton = iconButton(Icon("plus", Size.Small), ElementColor.Primary, true, size = Size.Small) {
        onAddBehaviour()
    }

    val addModifierButton = iconButton(Icon("plus", Size.Small), ElementColor.Primary, true, size = Size.Small) {
        onAddModifier()
    }

    init {
        listOf(addBehaviourButton, addModifierButton).forEach { button ->
            button.root.addEventListener("click", { event: Event -> event.stopPropagation() })
        }
    }

    /** Rows of the behaviours of this block, rebuilt at each refresh (used by the tutorials). */
    var behaviourRows: List<Pair<Behaviour, HTMLElement>> = emptyList()
        private set

    private fun groupHeader(title: String, add: Button, spaced: Boolean = false) = Level(
        left = listOf(Label(title).apply {
            root.classList.add("is-size-7", "has-text-weight-semibold")
        }),
        right = listOf(add),
        mobile = true
    ).apply {
        // the two lists are separated: without a gap the « Modifiers » header reads as a row
        // of the behaviours above it
        if (spaced) root.style.marginTop = "0.85rem"
    }

    private fun itemRow(
        visual: BulmaElement, text: String, element: ModelElement,
        enabled: Boolean, attribute: String, id: Int,
        toggle: (Boolean) -> Unit, transfer: () -> Unit, remove: () -> Unit
    ): Div {
        // same switch as the top-level rows: it keeps the run time activation readable and
        // keeps the data attribute the simulation loop looks for (data-behaviour-id…)
        val enabledSwitch = Switch(text = "", checked = enabled, size = Size.Small) { _, value ->
            toggle(value)
        }
        enabledSwitch.root.querySelector("input")?.let { input ->
            input.setAttribute(attribute, "$id")
        }
        enabledSwitch.root.addEventListener("click", { event: Event -> event.stopPropagation() })

        // the transfer button opens the dialog that moves or copies the element to another block
        val transferButton = iconButton(Icon("exchange-alt", Size.Small), ElementColor.None, rounded = true, size = Size.Small) {
            transfer()
        }.apply {
            root.title = page.i18n("Move or copy to another block")
            root.addEventListener("click", { event: Event -> event.stopPropagation() })
        }

        // the × removes the element from the model itself, as in the editor of the block
        val removeButton = iconButton(Icon("times", Size.Small), ElementColor.Danger, true, size = Size.Small) {
            remove()
        }.apply {
            root.title = page.i18n("Remove from the model")
            root.addEventListener("click", { event: Event -> event.stopPropagation() })
        }

        val row = Div(
            Level(
                left = listOf(enabledSwitch, visual, span(" $text")),
                right = listOf(transferButton, removeButton),
                mobile = true
            )
        )
        row.root.style.paddingLeft = "0.25rem"
        row.root.style.cursor = "pointer"
        row.root.style.borderRadius = "3px"
        row.root.style.paddingTop = "1px"
        row.root.style.paddingBottom = "1px"
        // without this the click would bubble to the row of the block and select the block
        row.root.addEventListener("click", { event: Event ->
            event.stopPropagation()
            onSelect(element)
        })
        row.root.addEventListener("mouseenter", { row.root.classList.add("has-background-light") })
        row.root.addEventListener("mouseleave", { row.root.classList.remove("has-background-light") })
        return row
    }

    private fun rebuildContent() {
        val rows = mutableListOf<BulmaElement>()
        itemRows.clear()
        rows.add(groupHeader(page.i18n("Behaviours"), addBehaviourButton))
        behaviourRows = data.behaviours.map { behaviour ->
            val row = itemRow(
                reactionView(page, context, behaviour), "${behaviour.name} (B,${behaviour.id})", behaviour,
                behaviour.enabled, "data-behaviour-id", behaviour.id,
                toggle = { enabled -> onToggleBehaviourEnabled(behaviour, enabled) },
                transfer = { onTransferBehaviour(behaviour) },
                remove = { onRemoveBehaviour(behaviour) }
            )
            itemRows[behaviour.uuid.toString()] = row.root
            rows.add(row)
            behaviour to row.root
        }
        rows.add(groupHeader(page.i18n("Modifiers"), addModifierButton, spaced = true))
        data.modifiers.forEach { modifier ->
            val row = itemRow(
                Icon("sliders-h", Size.Small), "${modifier.name} (M,${modifier.id})", modifier,
                modifier.enabled, "data-modifier-id", modifier.id,
                toggle = { enabled -> onToggleModifierEnabled(modifier, enabled) },
                transfer = { onTransferModifier(modifier) },
                remove = { onRemoveModifier(modifier) }
            )
            itemRows[modifier.uuid.toString()] = row.root
            rows.add(row)
        }
        content.body = rows
        applySelection()
    }

    /** Rows of the sub-list, by uuid of the behaviour or the modifier they show. */
    private val itemRows = mutableMapOf<String, HTMLElement>()

    /** Uuid of the selected behaviour or modifier, kept across the rebuilds of the sub-list. */
    private var selectedUuid: String? = null

    /** Marks the row of [element] as selected, like the top level rows of the explorer. */
    fun markSelected(element: ModelElement?) {
        selectedUuid = element?.uuid?.toString()
        applySelection()
    }

    private fun applySelection() {
        itemRows.forEach { (uuid, row) ->
            row.classList.toggle("is-selected", selectedUuid != null && uuid == selectedUuid)
        }
    }

    private val header = Level(
        left = listOf(enabledToggle, titleLabel),
        right = listOf(upButton, downButton, chevronButton, deleteButton),
        mobile = true
    )

    override val container = Column(Box(header, content))

    init {
        // the row is displayed before any observer fires: build it from the block right away
        refresh()
    }

    /** True when the block may be removed: alone, or holding something, it is protected. */
    private fun deletable(): Boolean =
        context.executionBlocks.size > 1 && data.behaviours.isEmpty() && data.modifiers.isEmpty()

    override fun refresh() {
        // an implicit block has no name of its own: it is shown with the default one
        titleLabel.text = "${data.name.ifBlank { page.i18n("Execution block") }} (E,${data.id})"
        enabledSwitch.checked = data.enabled

        val index = context.executionBlocks.indexOfFirst { it.uuid == data.uuid }
        upButton.disabled = index <= 0
        downButton.disabled = index < 0 || index >= context.executionBlocks.size - 1
        deleteButton.disabled = !deletable()
        deleteButton.root.title = when {
            deletable() -> page.i18n("Remove the block")
            context.executionBlocks.size <= 1 -> page.i18n("The only block cannot be removed")
            else -> page.i18n("Remove the behaviours and the modifiers of the block first")
        }

        rebuildContent()
        syncEnabledFromContext()
    }

    /**
     * The switches of the rows must show the activation of the model, even when an editor
     * changed it while this row stayed on screen (the row itself is not rebuilt in that case).
     */
    private fun syncEnabledFromContext() {
        val behaviours = context.behaviours.associateBy { it.id }
        val behaviourInputs = content.root.querySelectorAll("input[data-behaviour-id]")
        for (index in 0 until behaviourInputs.length) {
            val input = behaviourInputs.item(index) as? HTMLInputElement ?: continue
            val id = input.getAttribute("data-behaviour-id")?.toIntOrNull() ?: continue
            behaviours[id]?.let { input.checked = it.enabled }
        }
        val modifiers = context.modifiers.associateBy { it.id }
        val modifierInputs = content.root.querySelectorAll("input[data-modifier-id]")
        for (index in 0 until modifierInputs.length) {
            val input = modifierInputs.item(index) as? HTMLInputElement ?: continue
            val id = input.getAttribute("data-modifier-id")?.toIntOrNull() ?: continue
            modifiers[id]?.let { input.checked = it.enabled }
        }
    }
}

/**
 * Explorer rows of the blocks that are currently displayed, by block uuid.
 *
 * The tutorials point at a behaviour or a modifier row with a plain DOM element and cannot walk
 * the controllers of the explorer: they read this registry instead. A controller whose root has
 * left the document (a rebuilt list) is ignored, so a stale entry never shadows a live one.
 */
object ExecutionBlockRows {

    private val controllers = mutableListOf<ExecutionBlockDisplayController>()

    fun register(controller: ExecutionBlockDisplayController) {
        controllers.removeAll { it === controller }
        controllers.add(controller)
    }

    private fun live(): List<ExecutionBlockDisplayController> =
        controllers.filter { it.container.root.parentElement != null }
            .sortedBy { controller ->
                controller.context.executionBlocks.indexOfFirst { it.uuid == controller.data.uuid }
            }

    /** "+" of the behaviours of the first block displayed, when there is one. */
    fun firstAddBehaviourButton(): Button? = live().firstOrNull()?.addBehaviourButton

    /** Refreshes every live block row, so the switches follow a change made in an editor. */
    fun refreshAll() {
        live().forEach { it.refresh() }
    }

    /** Marks the row of [element] as selected in every block (a behaviour or a modifier). */
    fun markSelection(element: ModelElement?) {
        live().forEach { it.markSelected(element) }
    }

    /** Element of the row of the behaviour named [name], when a block holds it. */
    fun behaviourRow(name: String): HTMLElement? = live()
        .flatMap { it.behaviourRows }
        .firstOrNull { (behaviour, _) -> behaviour.name == name }
        ?.second

    /** Element of the row of the [index]th behaviour of the explorer, in block order. */
    fun behaviourRow(index: Int): HTMLElement? =
        live().flatMap { it.behaviourRows }.getOrNull(index)?.second
}
