package com.centyllion.client.controller.model

import bulma.*
import bulma.extension.Switch
import com.centyllion.client.controller.utils.EditableStringController
import com.centyllion.client.controller.utils.editorBox
import com.centyllion.client.controller.utils.formulaStringController
import com.centyllion.client.page.BulmaPage
import com.centyllion.model.*
import kotlin.properties.Delegates.observable
import bulma.Field as BField

/**
 * Editor of an execution block (Model tab): name and identifier, activation, probability and
 * predicate, then the behaviours and the modifiers the block owns.
 *
 * The block does not edit the reference lists of the model itself: it edits its own copy, and
 * [onUpdate] reports the change to the [ModelController], which reconciles the flat lists
 * (`GrainModel.behaviours` and `GrainModel.modifiers`) so the file stays readable by NetBioDyn
 * Forever. Adding or removing a row therefore only touches this block; the editor asks
 * [onNewBehaviour] and [onNewModifier] for an object with a free identifier.
 */
class ExecutionBlockEditController(
    initialData: ExecutionBlock,
    initialContext: GrainModel,
    val page: BulmaPage,
    var onUpdate: (old: ExecutionBlock, new: ExecutionBlock, controller: ExecutionBlockEditController) -> Unit = { _, _, _ -> },
    /** Called by the Edit button of a row, to select the behaviour or the modifier. */
    var onEditElement: (ModelElement) -> Unit = { },
    /** Builds a behaviour of this model, with a free identifier and a free name. */
    var onNewBehaviour: () -> Behaviour = { initialContext.newBehaviour(page.i18n("Behaviour")) },
    /** Builds a modifier of this model, with a free identifier and a free name. */
    var onNewModifier: () -> SimulationModifier = { initialContext.newModifier(page.i18n("Modifier")) }
) : Controller<ExecutionBlock, GrainModel, Div> {

    override var data: ExecutionBlock by observable(initialData) { _, old, new ->
        if (old != new) {
            nameController.data = new.name
            probabilityController.data = "${new.probability}"
            formulaController.data = new.formula
            enabledSwitch.checked = new.enabled
            onUpdate(old, new, this@ExecutionBlockEditController)
        }
        refresh()
    }

    override var context: GrainModel by observable(initialContext) { _, old, new ->
        if (old != new) refresh()
    }

    override var readOnly: Boolean by observable(false) { _, _, new ->
        nameController.readOnly = new
        probabilityController.readOnly = new
        formulaController.readOnly = new
        enabledSwitch.disabled = new
    }

    val nameController = EditableStringController(data.name, page.i18n("Name")) { _, new, _ ->
        this.data = this.data.copy(name = new)
    }

    val probabilityController = EditableStringController("${data.probability}", page.i18n("Probability")) { _, new, controller ->
        val value = new.trim().toDoubleOrNull()
        if (value == null || value < 0.0 || value > 1.0) {
            controller.data = "${this.data.probability}"
        } else {
            this.data = this.data.copy(probability = value)
        }
    }

    val enabledSwitch = Switch(
        page.i18n("Active"), checked = data.enabled, rounded = true, outlined = true
    ) { _, checked -> this.data = this.data.copy(enabled = checked) }

    val formulaController = formulaStringController(data.formula, page.i18n("Predicate")) { _, new, _ ->
        this.data = this.data.copy(formula = new)
    }

    private fun helpButton(title: String, sections: List<BulmaElement>) = Button(
        page.i18n("Help"), size = Size.Small, color = ElementColor.Info
    ) {
        page.modalDialog(page.i18n(title), sections, Button(page.i18n("Close"), color = ElementColor.Primary) {})
    }

    /** Problems of the predicate, refreshed as it is typed. */
    private val problemsLabel = Label("").apply { root.style.color = "#f14668" }

    private fun problems(): String =
        // an empty predicate is not an error: it means "always" (like an empty condition)
        if (data.formula.isBlank()) ""
        else validateModifierCondition(data.formula)?.let { "${page.i18n("Predicate")}: $it" } ?: ""

    // --- behaviours and modifiers of the block ---

    private val behavioursBody = Column()
    private val modifiersBody = Column()

    private fun addBehaviour() {
        val behaviour = onNewBehaviour()
        this.data = this.data.copy(behaviours = this.data.behaviours + behaviour)
    }

    private fun addModifier() {
        val modifier = onNewModifier()
        this.data = this.data.copy(modifiers = this.data.modifiers + modifier)
    }

    private val addBehaviourButton = iconButton(Icon("plus"), ElementColor.Primary, true, size = Size.Small) {
        addBehaviour()
    }

    private val addModifierButton = iconButton(Icon("plus"), ElementColor.Primary, true, size = Size.Small) {
        addModifier()
    }

    private fun sectionHeader(icon: String, title: String, add: Button) = Level(
        left = listOf(Icon(icon, Size.Small), SubTitle(title)),
        right = listOf(add),
        mobile = true
    )

    private fun emptyRow() = p(page.i18n("No element: use the + button of the section."))
        .apply { root.classList.add("is-size-7", "has-text-grey") }

    private fun row(icon: String, name: String, id: Int, remove: () -> Unit, edit: () -> Unit) = Div(
        Level(
            left = listOf(Icon(icon), Label("$name ($id)")),
            right = listOf(
                iconButton(Icon("times", Size.Small), ElementColor.Danger, true, size = Size.Small) { remove() },
                textButton(page.i18n("Edit"), rounded = true, color = ElementColor.Primary, size = Size.Small) { edit() }
            ),
            mobile = true
        )
    ).apply {
        root.style.borderBottom = "1px solid #f5f5f5"
        root.style.padding = "0.15rem 0"
    }

    private fun rebuildLists() {
        behavioursBody.body = if (data.behaviours.isEmpty()) listOf(emptyRow())
        else data.behaviours.map { behaviour ->
            row(behaviourIcon, behaviour.name, behaviour.id,
                remove = { this.data = this.data.copy(behaviours = this.data.behaviours.filter { it.uuid != behaviour.uuid }) },
                edit = { onEditElement(behaviour) })
        }

        modifiersBody.body = if (data.modifiers.isEmpty()) listOf(emptyRow())
        else data.modifiers.map { modifier ->
            row("sliders-h", modifier.name, modifier.id,
                remove = { this.data = this.data.copy(modifiers = this.data.modifiers.filter { it.uuid != modifier.uuid }) },
                edit = { onEditElement(modifier) })
        }
    }

    override val container = editorBox(
        page.i18n("Execution block"), executionBlockIcon,
        HorizontalField(
            Label(page.i18n("Name")),
            nameController.container,
            BField(Control(Label("ID = ${data.id}")))
        ),
        HorizontalField(Label(page.i18n("Active")), BField(enabledSwitch)),
        HorizontalField(Label(page.i18n("Probability")), probabilityController.container),
        HorizontalField(
            Label(page.i18n("Predicate")),
            BField(Control(helpButton(page.i18n("Predicate of a block"), listOf(predicateHelpSection(page))))),
            formulaController.container
        ),
        p(page.i18n("The predicate is evaluated once per step, outside any cell, like the condition of a modifier: the block only runs when it holds. An empty predicate means always.")),
        problemsLabel,
        sectionHeader(behaviourIcon, page.i18n("Behaviours"), addBehaviourButton),
        behavioursBody,
        sectionHeader("sliders-h", page.i18n("Modifiers"), addModifierButton),
        modifiersBody,
        p(page.i18n("A behaviour or a modifier belongs to one block: the × button removes it from the model, the Edit button opens its usual editor.")),
        p(page.i18n("The behaviours of a block are applied one after the other, block by block, in the order of the explorer: that order is the execution order of a step."))
    )

    init {
        // the two lists are built before the editor is shown: the container is created empty
        rebuildLists()
        problemsLabel.root.style.display = "none"
    }

    override fun refresh() {
        nameController.refresh()
        probabilityController.refresh()
        formulaController.refresh()
        val text = problems()
        problemsLabel.text = text
        problemsLabel.root.style.display = if (text.isEmpty()) "none" else ""
        rebuildLists()
    }
}
