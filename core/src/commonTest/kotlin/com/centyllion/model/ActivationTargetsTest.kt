package com.centyllion.model

import com.centyllion.expression.constantNumberOrNull
import com.centyllion.expression.parseExpression
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Activation of the three kinds of model elements: behaviours (`B`), simulation modifiers (`M`)
 * and execution blocks (`E`).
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

        assertTrue(validateModifierActions("Activate(1, B, 2)")!!.contains("optional type"))
        assertTrue(validateModifierActions("Use(0, 1)")!!.contains("expects 1 argument"))
    }

    @Test
    fun testTheThresholdOfIsActiveIsChecked() {
        assertTrue(validateModifierCondition("IsActive(0, 3)")!!.contains("B (behaviour)"))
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
