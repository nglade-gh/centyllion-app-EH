package com.centyllion.model

import com.centyllion.expression.constantNumberOrNull
import com.centyllion.expression.parseExpression
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Activation of the four kinds of model elements: behaviours (`B`), simulation modifiers (`M`),
 * execution blocks (`E`) and fields (`F`).
 *
 * `IsActive(id, type)` reads the run time state, `Activate(id, type)` and `Inactivate(id, type)`
 * change it. The old spellings (`IsBehaviourActive`, `IsModifierActive`, `Use`, `Unuse`) stay
 * accepted for the models already recorded.
 */
class ActivationTargetsTest {

    // ---- parsing ----

    @Test
    fun testActivationActionsCarryTheirTarget() {
        val actions = "Activate(2, B), Inactivate(0, M), Activate(1, E)".parseActionFormula()
        assertEquals(3, actions.size)

        val behaviour = actions[0] as Action.Activate
        assertEquals(2, behaviour.targetId.constantNumberOrNull()?.toInt())
        assertEquals(ActivationTarget.Behaviour, behaviour.target)

        val modifier = actions[1] as Action.Inactivate
        assertEquals(0, modifier.targetId.constantNumberOrNull()?.toInt())
        assertEquals(ActivationTarget.Modifier, modifier.target)

        val block = actions[2] as Action.Activate
        assertEquals(1, block.targetId.constantNumberOrNull()?.toInt())
        assertEquals(ActivationTarget.Block, block.target)
    }

    @Test
    fun testTheOldSpellingsStillTargetTheSameElement() {
        // Activate(id) without a type was, and remains, a behaviour
        val activate = "Activate(2)".parseActionFormula().single() as Action.Activate
        assertEquals(ActivationTarget.Behaviour, activate.target)

        val use = "Use(0)".parseActionFormula().single() as Action.Activate
        assertEquals(ActivationTarget.Modifier, use.target)

        val unuse = "Unuse(1)".parseActionFormula().single() as Action.Inactivate
        assertEquals(ActivationTarget.Modifier, unuse.target)
    }

    @Test
    fun testAnUnknownTypeIsRefused() {
        val message = validateModifierActions("Activate(1, X)")!!
        assertTrue(message.contains("B (behaviour)"), message)
        assertTrue(message.contains("M (modifier)"), message)
        assertTrue(message.contains("E (execution block)"), message)
        assertTrue(message.contains("F (field)"), message)

        assertTrue(validateModifierActions("Activate(1, B, 2)")!!.contains("optional type"))
        assertTrue(validateModifierActions("Use(0, 1)")!!.contains("expects 1 argument"))
    }

    @Test
    fun testTheThresholdOfIsActiveIsChecked() {
        // 3 is the code of F (field) since fields are activation targets too: 4 is unknown
        assertTrue(validateModifierCondition("IsActive(0, 4)")!!.contains("B (behaviour)"))
        assertTrue(validateModifierCondition("IsActive(0, true)")!!.contains("not a boolean"))
        assertTrue(validateModifierCondition("IsActive(0)")!!.contains("expects 2 arguments"))
        assertTrue(validateModifierCondition("IsActive(true, B)")!!.contains("integer id"))
    }

    // ---- run time state ----

    private fun activationModel(
        block1Enabled: Boolean = true,
        modifierActions: String
    ): GrainModel {
        val stay = Behaviour(
            name = "stay", mainReactiveId = 0, mainProductId = 0, id = 0,
            actions = "Add(1, 1, 0)"
        )
        val spawn = Behaviour(
            name = "spawn", mainReactiveId = 0, mainProductId = 0, id = 1,
            actions = "Add(2, 5)"
        )
        val modifier = SimulationModifier(
            name = "switch", id = 0, formula = "step == 0", actions = modifierActions
        )
        return GrainModel(
            name = "activation",
            grains = listOf(
                Grain(id = 0, name = "a", color = "Lime", movementProbability = 0.0),
                Grain(id = 1, name = "b", color = "Blue", movementProbability = 0.0),
                Grain(id = 2, name = "c", color = "Red", movementProbability = 0.0),
            ),
            behaviours = listOf(stay, spawn),
            modifiers = listOf(modifier),
            executionBlocks = listOf(
                ExecutionBlock(id = 0, behaviours = listOf(stay), modifiers = listOf(modifier)),
                ExecutionBlock(id = 1, enabled = block1Enabled, behaviours = listOf(spawn))
            )
        )
    }

    private fun simulation() = createSimulation("activation", size = 10) { if (it == 0) 0 else -1 }

    @Test
    fun testInactivatingABlockStopsItsBehaviours() {
        val simulator = Simulator(activationModel(modifierActions = "Inactivate(1, E)"), simulation())
        assertTrue(simulator.isBlockActive(1))

        simulator.oneStep()
        assertFalse(simulator.isBlockActive(1), "the modifier inactivated the block")
        val afterFirstStep = simulator.agents.count { it == 2 }
        assertEquals(5, afterFirstStep, "the block ran during the step that inactivated it")

        simulator.oneStep()
        assertEquals(afterFirstStep, simulator.agents.count { it == 2 }, "the inactive block ran no more")
    }

    @Test
    fun testActivatingABlockRestartsItsBehaviours() {
        val simulator = Simulator(
            activationModel(block1Enabled = false, modifierActions = "Activate(1, E)"),
            simulation()
        )
        assertFalse(simulator.isBlockActive(1))

        simulator.oneStep()
        assertTrue(simulator.isBlockActive(1))
        assertEquals(0, simulator.agents.count { it == 2 }, "the block was inactive during the first step")

        simulator.oneStep()
        assertEquals(5, simulator.agents.count { it == 2 }, "the block ran on the next step")
    }

    @Test
    fun testRewindRestoresTheBlockActivation() {
        val simulator = Simulator(activationModel(modifierActions = "Inactivate(1, E)"), simulation())
        simulator.oneStep()
        assertFalse(simulator.isBlockActive(1))

        simulator.reset()
        assertTrue(simulator.isBlockActive(1), "a rewind restores the activation of the beginning of the run")
    }

    @Test
    fun testIsActiveReadsTheThreeKinds() {
        val model = activationModel(modifierActions = "")
        val simulator = Simulator(model, simulation())
        val evaluator = createEvaluator(simulator).also { it.stateTestsAllowed = true }

        assertTrue(evaluator.evaluate("IsActive(0, B)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(0, M)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(0, E)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(1, E)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(99, E)".parseExpression()).boolean, "unknown block stays active by default")
        assertTrue(evaluator.evaluate("IsActive(1, B)".parseExpression()).boolean, "behaviour 1 is active")
    }

    // ---- fields ----

    @Test
    fun testAFieldIsAnActivationTarget() {
        val actions = "Activate(0, F), Inactivate(1, F)".parseActionFormula()
        assertEquals(ActivationTarget.Field, (actions[0] as Action.Activate).target)
        assertEquals(ActivationTarget.Field, (actions[1] as Action.Inactivate).target)
        assertEquals(3, ActivationTarget.Field.numericCode)
        assertEquals("F", ActivationTarget.Field.code)
    }

    /** A grid where cell 0 holds an agent that feeds field 0. */
    private fun fieldModel(modifierActions: String): GrainModel {
        val grain = Grain(
            id = 0, name = "a", color = "Lime", movementProbability = 0.0,
            fieldProductions = mapOf(0 to 0.5f)
        )
        val modifier = SimulationModifier(
            name = "switch", id = 0, formula = "step == 0", actions = modifierActions
        )
        return GrainModel(
            name = "field activation",
            grains = listOf(grain),
            fields = listOf(Field(id = 0, name = "f", speed = 0.5f, halfLife = 0)),
            modifiers = listOf(modifier)
        )
    }

    @Test
    fun testInactivatingAFieldFreezesIt() {
        val simulator = Simulator(fieldModel("Inactivate(0, F)"), createSimulation("field", size = 10) { if (it == 0) 0 else -1 })
        assertTrue(simulator.isFieldActive(0))

        simulator.oneStep()
        assertFalse(simulator.isFieldActive(0), "the modifier inactivated the field")
        val frozen = simulator.fields[0]!!.copyOf()
        assertTrue(frozen.max() > 0.1f, "the field was computed during the step that inactivated it")

        simulator.oneStep()
        assertTrue(frozen.contentEquals(simulator.fields[0]!!), "an inactive field no longer evolves")
    }

    @Test
    fun testActivatingAFieldMakesItLiveAgain() {
        // frozen at step 1, live again at step 2: the field must start evolving again
        val model = fieldModel("Inactivate(0, F)").let { model ->
            model.copy(modifiers = model.modifiers + SimulationModifier(
                name = "resume", id = 1, formula = "step == 1", actions = "Activate(0, F)"
            ))
        }
        val simulator = Simulator(model, createSimulation("field", size = 10) { if (it == 0) 0 else -1 })

        simulator.oneStep()
        assertFalse(simulator.isFieldActive(0))
        val frozen = simulator.fields[0]!!.copyOf()

        simulator.oneStep()
        assertTrue(simulator.isFieldActive(0), "the second modifier brought the field back")
        assertTrue(frozen.contentEquals(simulator.fields[0]!!), "the step that reactivated it did not compute it")

        simulator.oneStep()
        assertTrue(!frozen.contentEquals(simulator.fields[0]!!), "an active field keeps evolving")
    }

    @Test
    fun testRewindMakesEveryFieldLiveAgain() {
        val simulator = Simulator(fieldModel("Inactivate(0, F)"), createSimulation("field", size = 10) { if (it == 0) 0 else -1 })
        simulator.oneStep()
        assertFalse(simulator.isFieldActive(0))

        simulator.reset()
        assertTrue(simulator.isFieldActive(0), "a rewind restores the field activation")
    }

    @Test
    fun testIsActiveReadsTheField() {
        val simulator = Simulator(fieldModel("Inactivate(0, F)"), createSimulation("field", size = 10) { if (it == 0) 0 else -1 })
        val evaluator = createEvaluator(simulator).also { it.stateTestsAllowed = true }

        assertTrue(evaluator.evaluate("IsActive(0, F)".parseExpression()).boolean, "the field starts active")
        simulator.oneStep()
        assertFalse(evaluator.evaluate("IsActive(0, F)".parseExpression()).boolean, "the field is now inactive")
        assertTrue(evaluator.evaluate("IsActive(9, F)".parseExpression()).boolean, "an unknown field counts as active")
    }

    // ---- identifiers of the blocks ----

    @Test
    fun testDuplicateBlockIdentifiersAreRenumberedOnLoad() {
        val behaviour = Behaviour(name = "b", id = 0)
        val model = GrainModel(
            behaviours = listOf(behaviour),
            executionBlocks = listOf(
                ExecutionBlock(id = 0, behaviours = listOf(behaviour)),
                ExecutionBlock(id = 0)
            )
        )
        assertEquals(listOf(0, 1), model.migrated().executionBlocks.map { it.id })
    }
}
