package com.centyllion.client.controller.model

import bulma.*
import com.centyllion.client.page.BulmaPage
import com.centyllion.model.ANY_AGENT
import com.centyllion.model.Behaviour
import com.centyllion.model.GrainModel

/**
 * Miniature of the reaction of a behaviour: the agents it consumes on the left, an arrow, the
 * agents it produces on the right, each with the colour and the icon of its grain — the same
 * reading as the rows of the behaviours in NetBioDyn Forever. A missing grain is a cross, and
 * the wildcard reactive ("any agent") is an asterisk.
 *
 * Shared by the behaviour row of the normal mode and by the sub-rows of the execution blocks,
 * so both show the same thing.
 */
fun reactionView(page: BulmaPage, model: GrainModel, behaviour: Behaviour): Div {
    fun icon(id: Int): Icon = when {
        id == ANY_AGENT -> Icon("asterisk").apply {
            root.style.color = "#7a7a7a"
            root.title = page.i18n("Any agent")
        }
        else -> model.grainForId(id).let { grain ->
            if (grain != null) Icon(grain.icon).apply { root.style.color = grain.color }
            else Icon("times-circle")
        }
    }

    fun icons(mainId: Int, reactionIds: List<Int>) = (listOf(mainId) + reactionIds)
        .map { icon(it) }
        .fold(emptyList<Icon>()) { acc, element ->
            if (acc.isNotEmpty()) acc + Icon("plus", color = TextColor.GreyLight) + element else acc + element
        }

    val reactives = icons(behaviour.mainReactiveId, behaviour.reaction.map { it.reactiveId })
    val products = icons(behaviour.mainProductId, behaviour.reaction.map { it.productId })
    return Div(
        Div(*reactives.toTypedArray()),
        Icon("arrow-right", color = TextColor.Primary),
        Div(*products.toTypedArray())
    ).apply {
        root.classList.add("centy-reaction")
        root.style.display = "flex"
        root.style.alignItems = "center"
        root.style.setProperty("gap", "0.15rem")
    }
}
