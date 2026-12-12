package com.centyllion.model

import com.centyllion.expression.ExprType
import com.centyllion.expression.Expression
import com.centyllion.expression.constantNumberOrNull
import com.centyllion.expression.inferType
import com.centyllion.expression.parseExpression

/** Kind of model element an activation meta-action or state test targets. */
enum class ActivationTarget(val code: String, val numericCode: Int) {
    /** A behaviour: `B`. */
    Behaviour("B", 0),

    /** A simulation modifier: `M`. */
    Modifier("M", 1),

    /** An execution block: `E`. */
    Block("E", 2),

    /**
     * A field: `F`. An inactive field is frozen: it is no longer updated — no production, no
     * diffusion, no decay — and keeps the values it had when it was inactivated.
     */
    Field("F", 3);

    companion object {
        /** Target written in a formula (`B`, `M` or `E`), or null when the code is unknown. */
        fun fromCode(code: String): ActivationTarget? = entries.firstOrNull { it.code == code }

        /** Target read from the numeric type argument of [IsActive] (`B` = 0, `M` = 1, `E` = 2, `F` = 3). */
        fun fromNumeric(code: Int): ActivationTarget? = entries.firstOrNull { it.numericCode == code }
    }
}

/**
 * Imperative action executed by a behaviour when it is applied.
 *
 * Arguments are numeric expressions evaluated at execution time; the variables
 * `step`, `x`, `y` (position of the behaviour cell) are available, as well as
 * the mathematical functions and the `field(id, dx, dy)` model function.
 */
/**
 * Famille d'éléments dont on change une paroi : `A` un agent (grain), `B` un comportement,
 * `F` un champ.
 */
enum class BoundaryKind(val code: String) {
    Agent("A"), Behaviour("B"), Field("F");

    companion object {
        fun fromCode(code: String): BoundaryKind? = entries.firstOrNull { it.code == code }
    }
}

/** Paroi visée : `L` gauche, `R` droite, `U` haut, `D` bas. */
enum class BoundarySide(val code: String, val index: Int) {
    Left("L", 0), Right("R", 1), Up("U", 2), Down("D", 3);

    companion object {
        fun fromCode(code: String): BoundarySide? = entries.firstOrNull { it.code == code }
        fun fromIndex(index: Int): BoundarySide? = entries.firstOrNull { it.index == index }
    }
}

/** État d'une paroi : `N` fermée (Neumann), `T` torique, `D` à valeur imposée (champs). */
enum class BoundaryMode(val code: String, val numericCode: Int) {
    Neumann("N", 0), Toric("T", 1), Dirichlet("D", 2);

    companion object {
        fun fromCode(code: String): BoundaryMode? = entries.firstOrNull { it.code == code }
        fun fromNumeric(code: Int): BoundaryMode? = entries.firstOrNull { it.numericCode == code }
    }
}

sealed class Action {
    /** Adds an agent of type `grain` at offset (dx, dy) from the behaviour cell (empty target only). */
    data class Add(val grain: Expression, val dx: Expression, val dy: Expression) : Action()

    /** Removes the agent of type `grain` at offset (dx, dy) from the behaviour cell. */
    data class Remove(val grain: Expression, val dx: Expression, val dy: Expression) : Action()

    /** Moves the agent of type `grain` from offset (dx1, dy1) to offset (dx2, dy2) of the behaviour cell. */
    data class Move(
        val grain: Expression,
        val dx1: Expression, val dy1: Expression,
        val dx2: Expression, val dy2: Expression
    ) : Action()

    /** Sets the value of field `field` at offset (dx, dy) to `value` (clamped to [0, 1]). */
    data class SetField(val field: Expression, val dx: Expression, val dy: Expression, val value: Expression) : Action()

    /** Adds `delta` to the value of field `field` at offset (dx, dy) (result clamped to [0, 1]). */
    data class AddField(val field: Expression, val dx: Expression, val dy: Expression, val delta: Expression) : Action()

    /** Sets the value of field `field` at offset (dx, dy) to 0. */
    data class ClearField(val field: Expression, val dx: Expression, val dy: Expression) : Action()

    // --- meta-actions: they act on the simulation itself, not on the current cell ---

    /**
     * Pauses the simulation at the end of the current step, for good (the run loop stops).
     *
     * A modifier that pauses the simulation leaves a WARNING line in the journal of the view:
     * the run can be resumed only by the reader, with the Run button or step by step.
     */
    object Pause : Action()

    /**
     * Pauses the simulation for `seconds` of **real** time, then resumes it by itself.
     *
     * The loop stays alive but executes no step during the pause, so the sequence of states does
     * not depend on the clock: this is a comfort pause for a demonstration, not a model clock.
     * The duration is a number strictly greater than 0, written as a literal or an expression
     * (`2.5`, `step / 10`…); a value <= 0 is ignored at run time, like `RunNStep(N)` ignores
     * `N <= 0`. `Pause()` without argument remains the indefinite pause, lifted only by the
     * reader.
     */
    data class TimedPause(val seconds: Expression) : Action()

    /** Runs exactly one more step, then pauses the simulation. */
    object RunOneStep : Action()

    /**
     * Runs `count` more steps, then pauses the simulation. A count below 1 is ignored.
     * The argument is a number: it is rounded to the nearest integer when the action runs.
     */
    data class RunNStep(val count: Expression) : Action()

    /** Rewinds the simulation to its initial state, without restarting the run. */
    object Rewind : Action()

    /** Rewinds the simulation to its initial state, then restarts the run. */
    object Restart : Action()

    /**
     * Change une paroi de la simulation : `SetBoundary(A|B|F, [id,] L|R|U|D, N|T|D[, valeur])`.
     *
     * - **A** (agent), **B** (comportement), **F** (champ) : la famille d'éléments visée ;
     * - un identifiant facultatif : sans lui, la paroi change pour **tous** les éléments de la
     *   famille, avec lui pour ce seul élément ;
     * - **L / R / U / D** : paroi gauche, droite, haut, bas ;
     * - **N / T / D** : paroi fermée (Neumann), torique, ou à valeur imposée (Dirichlet,
     *   réservée aux champs — la valeur suit, entre 0 et 1).
     *
     * Le changement est **propre à la simulation** : il ne modifie pas le modèle affiché dans
     * l'éditeur et disparaît au rembobinage, comme l'activation d'un comportement.
     */
    data class SetBoundary(
        val kind: BoundaryKind,
        val target: Expression?,
        val side: BoundarySide,
        val mode: BoundaryMode,
        val value: Expression?
    ) : Action()

    /**
     * Takes a JPEG capture of the simulation view at the current step.
     *
     * The core knows nothing of the canvas, so the action only counts the request
     * ([Simulator.captureRequestCount]); the view reads the counter after the step, encodes the
     * simulation canvas and writes the picture in the working folder (or downloads it) under the
     * name `model__step.jpg`. Like the other meta-actions it runs once per step, after the
     * behaviours, so the image is the complete frame of the step that asked for it.
     */
    object Capture : Action()

    /** Adds `count` agents of type `grain` anywhere in the environment (empty cells only). */
    data class AddMany(val grain: Expression, val count: Expression) : Action()

    /**
     * Adds `count` agents of type `grain` in the rectangle (x1, y1)-(x2, y2).
     *
     * [fill] draws the whole rectangle; `false` draws its border only (see [rectangleRows]).
     */
    data class AddRect(
        val grain: Expression, val count: Expression,
        val x1: Expression, val y1: Expression, val x2: Expression, val y2: Expression,
        /** False for the outline of the rectangle, true (the default) for the solid shape. */
        val fill: Boolean = true
    ) : Action()

    /**
     * Adds `count` agents of type `grain` in the disc centred on (x, y).
     *
     * [fill] draws the whole disc; `false` draws its ring only (see [circleRows]).
     *
     * Formerly `AddDisc`, an obsolete spelling still accepted by the parser.
     */
    data class AddCircle(
        val grain: Expression, val count: Expression,
        val x: Expression, val y: Expression, val radius: Expression,
        /** False for the outline of the disc, true (the default) for the solid shape. */
        val fill: Boolean = true
    ) : Action()

    /** Erases every agent (any type) in the rectangle (x1, y1)-(x2, y2). */
    data class EraseRectAll(
        val x1: Expression, val y1: Expression, val x2: Expression, val y2: Expression,
        /** False for the outline of the rectangle, true (the default) for the solid shape. */
        val fill: Boolean = true
    ) : Action()

    /** Erases every agent (any type) in the disc centred on (x, y). */
    data class EraseCircleAll(
        val x: Expression, val y: Expression, val radius: Expression,
        /** False for the outline of the disc, true (the default) for the solid shape. */
        val fill: Boolean = true
    ) : Action()

    /** Erases the agents of type `grain` in the rectangle (x1, y1)-(x2, y2). */
    data class EraseRect(
        val grain: Expression, val x1: Expression, val y1: Expression,
        val x2: Expression, val y2: Expression,
        /** False for the outline of the rectangle, true (the default) for the solid shape. */
        val fill: Boolean = true
    ) : Action()

    /**
     * Erases the agents of type `grain` in the disc centred on (x, y).
     *
     * Formerly `EraseDisc`, an obsolete spelling still accepted by the parser.
     */
    data class EraseCircle(
        val grain: Expression, val x: Expression, val y: Expression, val radius: Expression,
        /** False for the outline of the disc, true (the default) for the solid shape. */
        val fill: Boolean = true
    ) : Action()

    /** Erases every agent of type `grain` in the whole environment. */
    data class EraseAll(val grain: Expression) : Action()

    /**
     * Turns a behaviour, a simulation modifier, an execution block or a field on or off:
     * `Set(B, 2, ON)`, `Set(F, 0, OFF)`. The type comes first, then the identifier, then the
     * switch — one action instead of a pair.
     *
     * Switching a field off freezes it: it is no longer updated and keeps its values.
     * Switching it on makes it live again from those values.
     */
    data class SetActivation(
        val target: ActivationTarget,
        val targetId: Expression,
        val on: Boolean
    ) : Action()

    /** Draws a line of agents of type `grain` from (x1, y1) to (x2, y2). */
    data class DrawLine(
        val grain: Expression,
        val x1: Expression, val y1: Expression, val x2: Expression, val y2: Expression
    ) : Action()

    /**
     * A grid command (selection, clipboard, visibility): it is queued by the simulation and
     * executed by the view at the end of the step, which is the only place that knows the
     * selection and the clipboard.
     */
    data class Grid(val call: GridCommandCall) : Action()
}

/** True for the actions that act on the simulation as a whole rather than on one cell. */
fun isMetaAction(action: Action): Boolean = when (action) {
    Action.Pause, is Action.TimedPause, Action.RunOneStep, is Action.RunNStep, Action.Rewind, Action.Restart,
    Action.Capture,
    is Action.AddMany, is Action.AddRect, is Action.AddCircle,
    is Action.EraseRectAll, is Action.EraseCircleAll, is Action.EraseRect, is Action.EraseCircle,
    is Action.EraseAll, is Action.SetActivation,
    is Action.DrawLine, is Action.Grid, is Action.SetBoundary -> true
    else -> false
}

/**
 * Names kept for the models already recorded, mapped to the current spelling.
 *
 * Two kinds of names live here, both obsolete but both accepted, because an old `.nbd2` must
 * keep loading and running exactly as before:
 *
 * - `pause()`, the only meta-function written in lower case (every other one starts with a
 *   capital letter, and so does every other function of a formula): write `Pause()`;
 * - `AddDisc` and `EraseDisc`, the former names of the disc shapes: the rectangle is called
 *   `AddRect`/`EraseRect` and a round shape is a **circle** everywhere else in the
 *   application, so the shapes are `AddCircle`/`EraseCircle`. The old names are only
 *   spellings of the new ones, with the same arguments and the same meaning.
 *
 * The help of the meta-actions shows the current names and says the others are obsolete.
 */
val deprecatedActionNames: Map<String, String> = mapOf(
    "pause" to "Pause",
    "AddDisc" to "AddCircle",
    "EraseDisc" to "EraseCircle"
)

/** Accepted arities of each action: some names are overloaded (relative or global). */
/**
 * Actions retirées du langage, avec ce qu'il faut écrire à la place : un ancien modèle reçoit une
 * erreur qui indique la réécriture, au lieu d'un « unknown action » muet.
 */
private val removedActions = mapOf(
    "Activate" to "Set(B, id, ON)",
    "Inactivate" to "Set(B, id, OFF)",
    "Use" to "Set(M, id, ON)",
    "Unuse" to "Set(M, id, OFF)",
    "exchange" to """copy("poids", reactive(2), product(1)) or transfer("poids", reactive(2), product(1))""",
)

private val actionArities = mapOf(
    "Add" to intArrayOf(2, 3),
    "Remove" to intArrayOf(3),
    "Move" to intArrayOf(5),
    "SetField" to intArrayOf(4),
    "AddField" to intArrayOf(4),
    "ClearField" to intArrayOf(3),
    "Pause" to intArrayOf(0, 1),
    "RunOneStep" to intArrayOf(0),
    "RunNStep" to intArrayOf(1),
    "Rewind" to intArrayOf(0),
    "Restart" to intArrayOf(0),
    "Capture" to intArrayOf(0),
    "SetBoundary" to intArrayOf(3, 4, 5),
    "AddRect" to intArrayOf(6),
    "AddCircle" to intArrayOf(5),
    "EraseRect" to intArrayOf(4, 5),
    "EraseCircle" to intArrayOf(3, 4),
    "Erase" to intArrayOf(1),
    "Set" to intArrayOf(3),
    "Activate" to intArrayOf(1, 2),
    "Inactivate" to intArrayOf(1, 2),
    "DrawLine" to intArrayOf(5),
)

/**
 * Shapes whose last argument may be the optional `fill` flag: a literal `true` or `false`,
 * written after the usual arguments (`AddRect(0, 10, 2, 2, 8, 8, false)`).
 */
private val shapeActions: Set<String> = setOf("AddRect", "AddCircle", "EraseRect", "EraseCircle")

private const val availableActions =
    "Add, Remove, Move, SetField, AddField, ClearField, Pause, RunOneStep, RunNStep, Rewind, Restart, Capture, " +
        "AddRect, AddCircle, EraseRect, EraseCircle, Erase, Set(B|M|E|F, id, ON|OFF), DrawLine " +
        "(obsolete spellings still accepted: pause, AddDisc, EraseDisc)"

/** Grid commands of the meta-actions: they are parsed by [parseGridCommandCall]. */
private const val availableGridCommands =
    "Show, Hide, Select, Cut, Copy, EraseSelection, Paste, FlushSelection, Unselect, PasteAndFlush, Rotate, FlipX, FlipY, AllowToricSelection, AllowOverwriting"

private val actionCallPattern = Regex("""^(\w+)\s*\((.*)\)$""")

/**
 * `Add(0, 1, 0) Remove(1, 0, 0)`: a call closed at depth 0, then a name with no separator.
 * The scan is depth-aware, so a `)` followed by a letter inside the arguments of a single call
 * (`Add(0, 1, max(2, 3))`) is not mistaken for a second command.
 */
private fun hasGluedCalls(text: String): Boolean {
    var depth = 0
    for (i in text.indices) when (text[i]) {
        '(' -> depth += 1
        ')' -> {
            depth -= 1
            if (depth == 0) {
                var j = i + 1
                while (j < text.length && text[j].isWhitespace()) j += 1
                if (j < text.length && (text[j].isLetter() || text[j] == '_')) return true
            }
        }
    }
    return false
}

/**
 * Parses an actions formula: a comma separated list of action calls, e.g.
 * `Add(0, 1, 0), Remove(1, 0, 0), Move(0, 0, 0, 1, 0)`.
 *
 * The grid commands of the meta-actions (`Select(0, 0, 2, 2), Copy()`) are accepted too and
 * returned as [Action.Grid], at their position in the list: the order of the formula is the
 * order the view applies them.
 *
 * The four shape actions (`AddRect`, `AddCircle`, `EraseRect`, `EraseCircle`) accept an
 * optional trailing `fill` flag, written as the literal `true` (the solid shape, and the
 * default when the flag is omitted) or `false` (the outline only):
 * `AddRect(0, 10, 2, 2, 8, 8, false)`, `EraseCircle(5, 20, 20, 3, false)`. The obsolete
 * spellings `AddDisc`/`EraseDisc` are read as `AddCircle`/`EraseCircle` (see
 * [deprecatedActionNames]).
 *
 * Throws [IllegalArgumentException] with a descriptive message when the formula is invalid.
 */
fun String.parseActionFormula(allowMeta: Boolean = true): List<Action> {
    val trimmed = trim()
    if (trimmed.isEmpty()) return emptyList()

    return splitTopLevelActions(trimmed).map { part ->
        // two calls glued on one line: the call pattern is greedy, so it would swallow both and
        // report an arity error. The rule is named first, because that is the mistake.
        if (hasGluedCalls(part)) throw IllegalArgumentException(
            "Two commands without a separator in '$part': write one command per line, " +
                "or « ; » between two commands on the same line"
        )
        val match = actionCallPattern.find(part)
            ?: throw IllegalArgumentException(
                "Expected a list of actions like Add(0, 1, 0), Remove(1, 0, 0) — got '$part'"
            )
        val writtenName = match.groupValues[1]
        // obsolete spellings (pause, AddDisc, EraseDisc) are mapped to the current name before
        // any lookup, so that an old formula parses exactly like the new one
        val name = deprecatedActionNames[writtenName] ?: writtenName
        val argsText = match.groupValues[2].trim()
        // a state test is a condition, not an action: say it instead of "unknown action"
        if (name in stateTestFunctions) {
            throw IllegalArgumentException(misplacedStateTest(name, "an action formula"))
        }
        val gridCall = parseGridCommandCall(name, argsText)
        if (gridCall != null) {
            if (!allowMeta) {
                throw IllegalArgumentException(
                    "$name is a meta-action: it belongs to a simulation modifier, not to a behaviour"
                )
            }
            return@map Action.Grid(gridCall)
        }
        val arities = actionArities[name]
            ?: removedActions[name]?.let { replacement ->
                throw IllegalArgumentException("$name no longer exists: write $replacement instead")
            }
            ?: throw IllegalArgumentException(
                "Unknown action '$name' (available: $availableActions; grid commands: $availableGridCommands)"
            )
        var argTexts = if (argsText.isEmpty()) emptyList() else splitTopLevelArguments(argsText)
        // Set(B|M|E|F, id, ON|OFF): the type and the switch are codes, not expressions; only the
        // identifier is evaluated. The order is type, id, switch — the target first, so the
        // formula reads like a sentence and no argument has to be guessed.
        if (name == "Set") {
            if (argTexts.size != 3) throw IllegalArgumentException(
                "Set expects 3 arguments — a type (B, M, E or F), an identifier and ON or OFF — got ${argTexts.size}"
            )
            val code = argTexts[0].trim()
            val target = ActivationTarget.fromCode(code) ?: throw IllegalArgumentException(
                "Set expects a type among B (behaviour), M (modifier), E (execution block), F (field), got '$code'"
            )
            val switch = argTexts[2].trim()
            if (!switch.equals("ON", true) && !switch.equals("OFF", true)) throw IllegalArgumentException(
                "Set expects ON or OFF as its third argument, got '$switch'"
            )
            val idExpression = try {
                argTexts[1].parseExpression()
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid argument '${argTexts[1]}' in Set: ${e.message}")
            }
            if (idExpression.inferType() != ExprType.Number) {
                throw IllegalArgumentException("Argument '${argTexts[1]}' of Set must be a number")
            }
            idExpression.stateTestName()?.let {
                throw IllegalArgumentException(misplacedStateTest(it, "an action formula"))
            }
            if (!allowMeta) {
                throw IllegalArgumentException(
                    "Set is a meta-action: it belongs to a simulation modifier, not to a behaviour"
                )
            }
            return@map Action.SetActivation(target, idExpression, switch.equals("ON", true))
        }
        // SetBoundary(A|B|F, [id,] L|R|U|D, N|T|D[, valeur]) : le type, la paroi et le mode sont
        // des codes, comme dans Set ; seuls l'identifiant facultatif et la valeur sont évalués.
        if (name == "SetBoundary") {
            if (argTexts.size !in 3..5) throw IllegalArgumentException(
                "SetBoundary attend 3 à 5 arguments — type (A, B ou F), [identifiant,] paroi " +
                        "(L, R, U ou D), mode (N, T ou D) [, valeur] — reçu ${argTexts.size}"
            )
            val kind = BoundaryKind.fromCode(argTexts[0].trim()) ?: throw IllegalArgumentException(
                "SetBoundary attend un type parmi A (agent), B (comportement), F (champ) ; reçu '${argTexts[0].trim()}'"
            )
            var index = 1
            var target: Expression? = null
            // sans identifiant, la paroi change pour tous les éléments de la famille
            if (BoundarySide.fromCode(argTexts[1].trim()) == null) {
                val text = argTexts[1]
                val expression = try {
                    text.parseExpression()
                } catch (e: Exception) {
                    throw IllegalArgumentException("Invalid argument '$text' in SetBoundary: ${e.message}")
                }
                expression.stateTestName()?.let {
                    throw IllegalArgumentException(misplacedStateTest(it, "an action formula"))
                }
                target = expression
                index = 2
            }
            if (index + 1 >= argTexts.size) throw IllegalArgumentException(
                "SetBoundary attend une paroi puis un mode : SetBoundary(${kind.code}, L, N)"
            )
            val side = BoundarySide.fromCode(argTexts[index].trim()) ?: throw IllegalArgumentException(
                "SetBoundary attend une paroi parmi L (gauche), R (droite), U (haut), D (bas) ; reçu '${argTexts[index].trim()}'"
            )
            val mode = BoundaryMode.fromCode(argTexts[index + 1].trim()) ?: throw IllegalArgumentException(
                "SetBoundary attend un mode parmi N (fermée), T (torique), D (Dirichlet) ; reçu '${argTexts[index + 1].trim()}'"
            )
            var value: Expression? = null
            argTexts.getOrNull(index + 2)?.let { text ->
                val expression = try {
                    text.parseExpression()
                } catch (e: Exception) {
                    throw IllegalArgumentException("Invalid argument '$text' in SetBoundary: ${e.message}")
                }
                if (expression.inferType() != ExprType.Number) {
                    throw IllegalArgumentException("Argument '$text' of SetBoundary must be a number")
                }
                expression.stateTestName()?.let {
                    throw IllegalArgumentException(misplacedStateTest(it, "an action formula"))
                }
                value = expression
            }
            if (mode == BoundaryMode.Dirichlet && kind != BoundaryKind.Field) throw IllegalArgumentException(
                "SetBoundary: the Dirichlet wall (D) only exists for fields — an agent or a behaviour " +
                        "has open or closed walls"
            )
            if (value != null && mode != BoundaryMode.Dirichlet) throw IllegalArgumentException(
                "SetBoundary: a value only makes sense with a Dirichlet wall (D)"
            )
            if (!allowMeta) throw IllegalArgumentException(
                "SetBoundary is a meta-action: it belongs to a simulation modifier, not to a behaviour"
            )
            return@map Action.SetBoundary(kind, target, side, mode, value)
        }
        // The shapes take an optional trailing fill flag. It is a literal true/false, like the
        // boolean of Paste(x, y, overwrite), never an expression: a model that omits it keeps
        // the solid shape, so every formula written before the flag existed means the same.
        var fill = true
        if (name in shapeActions) {
            val last = argTexts.lastOrNull()
            val literal = last?.lowercase()
            val isFlag = literal == "true" || literal == "false"
            if (isFlag && argTexts.size - 1 in arities) {
                fill = literal == "true"
                argTexts = argTexts.dropLast(1)
            } else if (!isFlag && argTexts.size - 1 in arities && argTexts.size !in arities) {
                throw IllegalArgumentException(
                    "$name: the last argument is fill, a boolean: write true or false, got '$last'"
                )
            }
        }
        // Activation meta-actions take an optional target type as their last argument: `B` for a
        // behaviour, `M` for a simulation modifier, `E` for an execution block. It is a type code,
        // not a number: it is read here, never parsed as an expression.
        val activationTarget = when (name) {
            "Use", "Unuse" -> {
                if (argTexts.size != 1) throw IllegalArgumentException(
                    "$name expects 1 argument, got ${argTexts.size}"
                )
                ActivationTarget.Modifier
            }
            "Activate", "Inactivate" -> when (argTexts.size) {
                1 -> ActivationTarget.Behaviour
                2 -> {
                    val code = argTexts[1].trim()
                    ActivationTarget.fromCode(code) ?: throw IllegalArgumentException(
                        "$name expects a type among B (behaviour), M (modifier), E (execution block), F (field), got '$code'"
                    )
                }
                else -> throw IllegalArgumentException(
                    "$name expects 1 argument, plus an optional type B, M, E or F, got ${argTexts.size} arguments"
                )
            }
            else -> null
        }
        if (activationTarget != null && argTexts.size > 1) argTexts = argTexts.take(1)
        val args = argTexts.map { arg ->
            val expr = try {
                arg.parseExpression()
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid argument '$arg' in $name: ${e.message}")
            }
            // a state test read the simulation state: refused inside an action argument too
            expr.stateTestName()?.let {
                throw IllegalArgumentException(misplacedStateTest(it, "an action formula"))
            }
            if (name == "Pause") {
                // Pause(t): t is a duration in seconds, strictly positive; Pause() stays the
                // indefinite pause. A duration that depends on the state is checked at run time.
                if (expr.inferType() != ExprType.Number) {
                    throw IllegalArgumentException(
                        "Pause expects a duration in seconds greater than 0 (a number, for instance " +
                            "Pause(2.5)), got '$arg'"
                    )
                }
                val constant = expr.constantNumberOrNull()
                if (constant != null && constant <= 0.0) {
                    throw IllegalArgumentException(
                        "Pause expects a duration in seconds greater than 0, got '$arg'"
                    )
                }
            } else if (expr.inferType() != ExprType.Number) {
                throw IllegalArgumentException("Argument '$arg' of $name must be a number")
            }
            expr
        }
        if (args.size !in arities) {
            val fillHint = if (name in shapeActions) " (plus an optional fill, true or false)" else ""
            throw IllegalArgumentException(
                "$name expects ${arities.joinToString(" or ")} arguments$fillHint, got ${args.size}"
            )
        }
        val parsed = when (name) {
            "Add" -> if (args.size == 2) Action.AddMany(args[0], args[1])
            else Action.Add(args[0], args[1], args[2])
            "Remove" -> Action.Remove(args[0], args[1], args[2])
            "Move" -> Action.Move(args[0], args[1], args[2], args[3], args[4])
            "SetField" -> Action.SetField(args[0], args[1], args[2], args[3])
            "AddField" -> Action.AddField(args[0], args[1], args[2], args[3])
            "ClearField" -> Action.ClearField(args[0], args[1], args[2])
            "Pause" -> if (args.isEmpty()) Action.Pause else Action.TimedPause(args[0])
            "RunOneStep" -> Action.RunOneStep
            "RunNStep" -> Action.RunNStep(args[0])
            "Rewind" -> Action.Rewind
            "Restart" -> Action.Restart
            "Capture" -> Action.Capture
            "AddRect" -> Action.AddRect(args[0], args[1], args[2], args[3], args[4], args[5], fill)
            "AddCircle" -> Action.AddCircle(args[0], args[1], args[2], args[3], args[4], fill)
            "EraseRect" -> if (args.size == 4) Action.EraseRectAll(args[0], args[1], args[2], args[3], fill)
            else Action.EraseRect(args[0], args[1], args[2], args[3], args[4], fill)
            "EraseCircle" -> if (args.size == 3) Action.EraseCircleAll(args[0], args[1], args[2], fill)
            else Action.EraseCircle(args[0], args[1], args[2], args[3], fill)
            "Erase" -> Action.EraseAll(args[0])
            "Activate" -> Action.SetActivation(activationTarget ?: ActivationTarget.Behaviour, args[0], true)
            "Inactivate" -> Action.SetActivation(activationTarget ?: ActivationTarget.Behaviour, args[0], false)
            "DrawLine" -> Action.DrawLine(args[0], args[1], args[2], args[3], args[4])
            else -> error("unknown action $name: it should have been refused by the arity table")
        }
        if (!allowMeta && isMetaAction(parsed)) {
            throw IllegalArgumentException(
                "$name is a meta-action: it belongs to a simulation modifier, not to a behaviour"
            )
        }
        parsed
    }
}

/**
 * Validates an actions formula. Returns an error message, or null when valid.
 */
fun validateActionFormula(formula: String): String? =
    try {
        // meta-actions are refused in the behaviours: they go to the simulation modifiers
        formula.parseActionFormula(allowMeta = false)
        null
    } catch (e: Exception) {
        e.message
    }

/** Parses the actions of a simulation modifier: only meta-actions are accepted. */
fun String.parseModifierActions(): List<Action> =
    parseActionFormula(allowMeta = true).onEach { action ->
        if (!isMetaAction(action)) {
            throw IllegalArgumentException(
                "this action acts on a cell: only meta-actions are allowed in a simulation modifier"
            )
        }
    }

/** Validates the actions of a simulation modifier. Returns an error message, or null. */
fun validateModifierActions(formula: String): String? =
    try {
        formula.parseModifierActions()
        null
    } catch (e: Exception) {
        e.message
    }
