package com.centyllion.client.controller.model

import bulma.*
import com.centyllion.client.page.BulmaPage

/**
 * Help of a formula evaluated **once per step, outside any cell**: the condition of a
 * simulation modifier and the predicate of an execution block are the same formula, with the
 * same variables and functions (explicit coordinates, state tests allowed), so they share this
 * section instead of duplicating it.
 */
fun predicateHelpSection(page: BulmaPage): Section {
    fun line(name: String, description: String) = TableRow(
        TableCell(name).apply {
            root.classList.add("has-text-weight-bold")
            root.style.whiteSpace = "pre-line"
        },
        TableCell(page.i18n(description)),
    )

    return Section(
        p(page.i18n("Evaluated once per step, outside any cell. The variables and functions that depend on a cell therefore take explicit coordinates.")),
        p(page.i18n("The formula must be a logical predicate returning true or false; the mathematical operators and functions (abs, min, max, sin, cos, log…) are available.")),
        SubTitle(page.i18n("Variables and functions")),
        Table(
            body = listOf(
                line("step", "Number of the current step"),
                line("agent(x, y)", "Type of the agent at the cell (x, y), -1 when the cell is empty"),
                line("ageAt(x, y)", "Age of the agent at the absolute cell (x, y), 0 when the cell is empty"),
                line("count(id, x, y)", "Number of neighbours of type id around the cell (x, y)"),
                line("field(id, x, y)", "Value of the field id at the cell (x, y)"),
                line("IsActive(B, id)", "1 when the behaviour id is active, 0 when it is inactive"),
                line("IsActive(M, id)", "1 when the simulation modifier id is active, 0 when it is inactive"),
                line("IsActive(E, id)", "1 when the execution block id is active, 0 when it is inactive"),
                line("IsActive(F, id)", "1 when the field id is active, 0 when it is frozen"),
                line("IsToricSelectionOn()", "1 when the Toric ? switch of the edit bar is on, 0 when it is off"),
                line("IsOverwritingOn()", "1 when the Overwrite ? switch of the edit bar is on, 0 when it is off"),
                line("IsVisible(id)", "1 when the agents of type id are visible in the simulation view, 0 when they are hidden"),
            ),
            fullWidth = true, striped = true
        ),
        p(page.i18n("The tests whose name begins with Is are written here, in the condition of the modifier, and nowhere else: an actions formula refuses them, and so does the condition of a behaviour.")),
        p(page.i18n("The type comes first: B for a behaviour, M for a simulation modifier, E for an execution block and F for a field — IsActive(B, 2), IsActive(M, 0), IsActive(E, 1), IsActive(F, 0). The old IsBehaviourActive(id) and IsModifierActive(id) are still accepted but obsolete.")),
        p(page.i18n("Coordinates are wrapped around the grid (toroidal). There is no x, y, z variable, no age(n) and no age(dx, dy): those depend on the cell of a behaviour. ageAt(x, y) reads the age of any cell of the grid."))
    )
}
