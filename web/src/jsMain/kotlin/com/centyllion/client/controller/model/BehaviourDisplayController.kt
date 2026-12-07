package com.centyllion.client.controller.model

import bulma.*
import bulma.extension.Switch
import com.centyllion.client.controller.utils.DeleteCallbackProperty
import com.centyllion.client.page.BulmaPage
import com.centyllion.client.toFixed
import com.centyllion.model.ANY_AGENT
import com.centyllion.model.Behaviour
import com.centyllion.model.GrainModel
import com.centyllion.model.diagnose
import com.centyllion.model.hasNoError
import kotlin.properties.Delegates.observable

class BehaviourDisplayController(val page: BulmaPage, behaviour: Behaviour, model: GrainModel) : Controller<Behaviour, GrainModel, Box> {

    override var data: Behaviour by observable(behaviour) { _, old, new ->
        if (old != new) {
            updateErrorIcon()
            refresh()
        }
    }

    override var context: GrainModel by observable(model) { _, old, new ->
        if (old != new) {
            updateErrorIcon()
            refresh()
        }
    }

    override var readOnly by observable(false) { _, old, new ->
        if (old != new) {
            deleteCallbackProperty.readOnly = new
            enabledSwitch.disabled = new
        }
    }

    val deleteCallbackProperty = DeleteCallbackProperty(null, this) { old, new ->
        old?.let { header.right -= it }
        new?.let { header.right += it }
    }
    var onDelete by deleteCallbackProperty

    val errorIcon = Icon("exclamation-triangle", color = TextColor.Danger).apply {
        hidden = data.hasNoError(context, page.appContext.locale)
    }

    /** Problems of the behaviour, so the triangle can explain itself on hover. */
    private fun updateErrorIcon() {
        val problems = mutableListOf<com.centyllion.model.Problem>()
        data.diagnose(context, page.appContext.locale, problems)
        errorIcon.hidden = problems.isEmpty()
        // native tooltip: one line per message (errors first, then the warnings)
        val text = problems.sortedBy { it.warning }.joinToString("\n") { it.message }
        if (text.isEmpty()) {
            errorIcon.root.removeAttribute("title")
            errorIcon.root.style.cursor = ""
        } else {
            errorIcon.root.setAttribute("title", text)
            errorIcon.root.style.cursor = "help"
        }
    }

    init {
        // the icon must explain itself from the start, not only after an edition
        updateErrorIcon()
    }

    val titleLabel = Label("${behaviour.name} (${behaviour.id})")

    /** Called when the On/Off switch of the row is clicked. */
    var onToggleEnabled: (Boolean) -> Unit = { }

    /**
     * On/Off switch of the behaviour, in the explorer. It carries the data attribute the run
     * loop uses to synchronise the switches with the run time activation (Activate/Inactivate).
     */
    private val enabledSwitch = Switch(
        text = "", checked = behaviour.enabled, size = Size.Small
    ) { _, value -> onToggleEnabled(value) }

    private val enabledToggle = enabledSwitch

    init {
        enabledSwitch.root.querySelector("input")?.let { input ->
            input.setAttribute("data-behaviour-id", "${behaviour.id}")
            input.setAttribute("title", page.i18n("Active ?"))
        }
        enabledSwitch.root.addEventListener("click", { event -> event.stopPropagation() })
    }

    val grains = Level(center = grains(), mobile = true)

    val speedValue: Button = textButton(
        data.probability.toString(), rounded = true,
        color = ElementColor.Success, size = Size.Small
    )

    val header = Level(
        left = listOf(enabledToggle, errorIcon, titleLabel),
        right = listOf(speedValue),
        mobile = true
     )

    override val container = Box(header, grains)

    // the miniature of the reaction is shared with the sub-rows of the execution blocks
    private fun grains(behaviour: Behaviour = data): List<BulmaElement> =
        listOf(reactionView(page, context, behaviour))

    override fun refresh() {
        // the editor may have changed the behaviour while this row stayed on screen: the model
        // is the reference, not the copy this row received last
        val current = context.behaviours.firstOrNull { it.uuid == data.uuid } ?: data
        titleLabel.text = "${current.name} (${current.id})"
        enabledSwitch.checked = current.enabled
        val speed = current.probability
        speedValue.text = speed.toFixed()
        speedValue.disabled = speed == current.probability
        speedValue.color = if (speed == current.probability) ElementColor.Success else ElementColor.Warning
        grains.center = grains(current)
    }

}
