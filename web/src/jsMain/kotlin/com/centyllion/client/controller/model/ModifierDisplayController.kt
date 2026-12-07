package com.centyllion.client.controller.model

import bulma.*
import bulma.extension.Switch
import com.centyllion.client.page.BulmaPage
import com.centyllion.model.*
import org.w3c.dom.events.Event
import kotlin.properties.Delegates.observable

/**
 * Row of a simulation modifier in the explorer. Same architecture as the grains, the fields
 * and the behaviours: the controller root is a [Column], so the selection mark applied by the
 * editor (`is-selected`) works exactly as it does for the other objects.
 */
class ModifierDisplayController(
    val page: BulmaPage,
    modifier: SimulationModifier,
    model: GrainModel
) : Controller<SimulationModifier, GrainModel, Column> {

    var onDelete: () -> Unit = { }

    var onEnabledChange: (Boolean) -> Unit = { }

    override var data: SimulationModifier by observable(modifier) { _, old, new ->
        if (old != new) {
            titleLabel.text = "${new.name} (${new.id})"
            probabilityButton.text = new.probability.toString()
            enabledSwitch.checked = new.enabled
            refresh()
        }
    }

    override var context: GrainModel by observable(model) { _, old, new ->
        if (old != new) refresh()
    }

    override var readOnly: Boolean by observable(false) { _, _, new ->
        enabledSwitch.disabled = new
        deleteButton.disabled = new
    }

    /**
     * On/Off switch of the modifier. It carries the data attribute the run loop uses to
     * synchronise the switches with the run time activation (Activate/Inactivate, M).
     */
    private val enabledSwitch = Switch(
        text = "", checked = modifier.enabled, size = Size.Small
    ) { _, value -> onEnabledChange(value) }

    private val enabledToggle = enabledSwitch

    val titleLabel = Label("${modifier.name} (${modifier.id})")

    /** Probability, displayed like the behaviour probabilities. */
    val probabilityButton: Button = textButton(
        modifier.probability.toString(), rounded = true,
        color = ElementColor.Success, size = Size.Small
    )

    val deleteButton = iconButton(Icon("times", Size.Small), ElementColor.Danger, true, size = Size.Small) {
        onDelete()
    }

    init {
        enabledSwitch.root.querySelector("input")?.let { input ->
            input.setAttribute("data-modifier-id", "${modifier.id}")
            input.setAttribute("title", page.i18n("Active ?"))
        }
        enabledSwitch.root.addEventListener("click", { event: Event -> event.stopPropagation() })
        deleteButton.root.addEventListener("click", { event: Event -> event.stopPropagation() })
    }

    override val container = Column(
        Box(
            Level(
                left = listOf(enabledToggle, titleLabel),
                right = listOf(probabilityButton, deleteButton),
                mobile = true
            )
        )
    )

    override fun refresh() {
        // the editor may have changed the modifier while this row stayed on screen
        val current = context.modifiers.firstOrNull { it.uuid == data.uuid } ?: data
        titleLabel.text = "${current.name} (${current.id})"
        probabilityButton.text = current.probability.toString()
        enabledSwitch.checked = current.enabled
    }
}
