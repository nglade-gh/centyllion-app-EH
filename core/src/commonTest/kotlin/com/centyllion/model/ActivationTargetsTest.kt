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
 * `IsActive(type, id)` reads the run time state, `Set(B, id, type, ON)` and `Set(B, id, type, OFF)`
 * change it. The old spellings (`IsBehaviourActive`, `IsModifierActive`, `Use`, `Unuse`) stay
 * accepted for the models already recorded.
 */
class ActivationTargetsTest {

    // ---- parsing ----

    @Test
    fun testSetCarriesItsTargetAndItsSwitch() {
        val actions = "Set(B, 2, ON); Set(M, 0, OFF); Set(E, 1, ON); Set(F, 3, OFF)".parseActionFormula()
        assertEquals(4, actions.size)

        val behaviour = actions[0] as Action.SetActivation
        assertEquals(2, behaviour.targetId.constantNumberOrNull()?.toInt())
        assertEquals(ActivationTarget.Behaviour, behaviour.target)
        assertTrue(behaviour.on)

        val modifier = actions[1] as Action.SetActivation
        assertEquals(0, modifier.targetId.constantNumberOrNull()?.toInt())
        assertEquals(ActivationTarget.Modifier, modifier.target)
        assertFalse(modifier.on)

        val block = actions[2] as Action.SetActivation
        assertEquals(ActivationTarget.Block, block.target)
        assertTrue(block.on)

        val field = actions[3] as Action.SetActivation
        assertEquals(ActivationTarget.Field, field.target)
        assertFalse(field.on)
    }

    @Test
    fun testSetChecksItsThreeArguments() {
        assertTrue(validateModifierActions("Set(B, 1)")!!.contains("Set expects 3 arguments"))
        assertTrue(validateModifierActions("Set(Z, 1, ON)")!!.contains("B (behaviour)"))
        assertTrue(validateModifierActions("Set(B, 1, YES)")!!.contains("ON or OFF"))
        assertTrue(validateModifierActions("Set(B, true, ON)")!!.contains("must be a number"))
        // the switch is read whatever its case
        assertEquals(true, ("Set(B, 1, on)".parseActionFormula().single() as Action.SetActivation).on)
        // a meta-action stays out of a behaviour
        assertTrue(validateActionFormula("Set(B, 1, ON)")!!.contains("meta-action"))
    }

    @Test
    fun testTheOldArgumentOrderIsRefused() {
        // IsActive(id, B): the type in second position is the old order. Both arguments are
        // numbers, so it would be read with another meaning; the formula is refused instead.
        val message = validateModifierCondition("IsActive(2, B)")!!
        assertTrue(message.contains("type first"), message)
        assertTrue(message.contains("IsActive(B, 0)"), message)
    }

    @Test
    fun testTheOldSpellingsStillTargetTheSameElement() {
        // Set(B, id, ON) without a type was, and remains, a behaviour
        val activate = "Set(B, 2, ON)".parseActionFormula().single() as Action.SetActivation
        assertEquals(ActivationTarget.Behaviour, activate.target)
        assertTrue(activate.on)

        val use = "Set(M, 0, ON)".parseActionFormula().single() as Action.SetActivation
        assertEquals(ActivationTarget.Modifier, use.target)
        assertTrue(use.on)

        val unuse = "Set(M, 1, OFF)".parseActionFormula().single() as Action.SetActivation
        assertEquals(ActivationTarget.Modifier, unuse.target)
        assertFalse(unuse.on)
    }

    @Test
    fun testAnUnknownTypeIsRefused() {
        val message = validateModifierActions("Set(Z, 1, ON)")!!
        assertTrue(message.contains("B (behaviour)"), message)
        assertTrue(message.contains("M (modifier)"), message)
        assertTrue(message.contains("E (execution block)"), message)
        assertTrue(message.contains("F (field)"), message)
        assertTrue(message.contains("X (export)"), message)

        // la forme sans type, ni identifiant explicite, est refusée : Set attend trois arguments
        assertTrue(validateModifierActions("Set(B, 1)")!!.contains("Set expects 3 arguments"))
        assertTrue(validateModifierActions("Set(B, 1, ON, OFF)")!!.contains("Set expects 3 arguments"))
    }

    @Test
    fun testTheThresholdOfIsActiveIsChecked() {
        // the type comes first; 7 is not a type (B = 0, M = 1, E = 2, F = 3, S = 4, G = 5, X = 6)
        assertTrue(validateModifierCondition("IsActive(7, 0)")!!.contains("B (behaviour)"))
        assertTrue(validateModifierCondition("IsActive(true, 0)")!!.contains("not a boolean"))
        assertTrue(validateModifierCondition("IsActive(B)")!!.contains("expects 2 arguments"))
        assertTrue(validateModifierCondition("IsActive(B, true)")!!.contains("integer id"))
    }

    // ---- run time state ----

    private fun activationModel(
        block1Enabled: Boolean = true,
        modifierActions: String
    ): GrainModel {
        val stay = Behaviour(
            name = "stay", mainReactiveId = 0, mainProductId = 0, id = 0,
            actions = "AddProduct(1, 1, 0)"
        )
        val spawn = Behaviour(
            name = "spawn", mainReactiveId = 0, mainProductId = 0, id = 1,
            actions = "AddProduct(2, 5)"
        )
        val modifier = SimulationModifier(
            name = "switch", id = 0, formula = "step == 1", actions = modifierActions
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
        val simulator = Simulator(activationModel(modifierActions = "Set(E, 1, OFF)"), simulation())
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
            activationModel(block1Enabled = false, modifierActions = "Set(E, 1, ON)"),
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
        val simulator = Simulator(activationModel(modifierActions = "Set(E, 1, OFF)"), simulation())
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

        assertTrue(evaluator.evaluate("IsActive(B, 0)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(M, 0)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(E, 0)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(E, 1)".parseExpression()).boolean)
        assertTrue(evaluator.evaluate("IsActive(E, 99)".parseExpression()).boolean, "unknown block stays active by default")
        assertTrue(evaluator.evaluate("IsActive(B, 1)".parseExpression()).boolean, "behaviour 1 is active")
    }

    @Test
    fun testSetAndIsActiveTargetAnExport() {
        val actions = "Set(X, 2, OFF); Set(X, 2, ON)".parseActionFormula()
        assertEquals(2, actions.size)
        val off = actions[0] as Action.SetActivation
        assertEquals(ActivationTarget.Export, off.target)
        assertFalse(off.on)
        assertTrue((actions[1] as Action.SetActivation).on)
        assertEquals(6, ActivationTarget.Export.numericCode)
        assertEquals("X", ActivationTarget.Export.code)

        val model = GrainModel(
            grains = listOf(Grain(id = 0, name = "A", movementProbability = 0.0)),
            exports = listOf(Export(id = 2, name = "E", fileName = "e.csv")),
            modifiers = listOf(
                SimulationModifier(name = "coupe", id = 0, formula = "step == 1", actions = "Set(X, 2, OFF)"),
                SimulationModifier(name = "sonde", id = 1, formula = "IsActive(X, 2)", actions = "Pause()"),
            )
        )
        val simulator = Simulator(model, createSimulation(size = 10) { index -> if (index == 11) 0 else -1 })
        simulator.oneStep()
        assertFalse(simulator.isExportActive(2))
        assertFalse(simulator.journal.entries.any { it.message.contains("Pause()") }, "IsActive(X, 2) est faux après extinction")
        simulator.reset()
        assertTrue(simulator.isExportActive(2), "le rewind rallume l'export")
    }

    // ---- fields ----

    @Test
    fun testAFieldIsAnActivationTarget() {
        val actions = "Set(F, 0, ON); Set(F, 1, OFF)".parseActionFormula()
        assertEquals(ActivationTarget.Field, (actions[0] as Action.SetActivation).target)
        assertTrue((actions[0] as Action.SetActivation).on)
        assertEquals(ActivationTarget.Field, (actions[1] as Action.SetActivation).target)
        assertFalse((actions[1] as Action.SetActivation).on)
        assertEquals(3, ActivationTarget.Field.numericCode)
        assertEquals("F", ActivationTarget.Field.code)
    }

    /** A grid where cell 0 holds an agent that feeds field 0. */
    private fun fieldModel(modifierActions: String, formula: String = "step == 1"): GrainModel {
        val grain = Grain(
            id = 0, name = "a", color = "Lime", movementProbability = 0.0,
            fieldProductions = mapOf(0 to 0.5f)
        )
        val modifier = SimulationModifier(
            name = "switch", id = 0, formula = formula, actions = modifierActions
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
        // the field lives during step 1; the modifier of step 2 turns it off before that step runs
        val simulator = Simulator(
            fieldModel("Set(F, 0, OFF)", formula = "step == 2"),
            createSimulation("field", size = 10) { if (it == 0) 0 else -1 }
        )
        assertTrue(simulator.isFieldActive(0))

        simulator.oneStep()
        assertTrue(simulator.isFieldActive(0), "step 1 leaves the field alone")
        val frozen = simulator.fields[0]!!.copyOf()
        assertTrue(frozen.max() > 0.1f, "the field was computed during step 1")

        simulator.oneStep()
        assertFalse(simulator.isFieldActive(0), "the modifier of step 2 turned the field off")
        assertTrue(frozen.contentEquals(simulator.fields[0]!!), "an inactive field no longer evolves")

        simulator.oneStep()
        assertTrue(frozen.contentEquals(simulator.fields[0]!!), "it stays frozen at the following step")
    }

    @Test
    fun testActivatingAFieldMakesItLiveAgain() {
        // frozen at step 2, live again at step 4: the field must start evolving again
        val model = fieldModel("Set(F, 0, OFF)", formula = "step == 2").let { model ->
            model.copy(modifiers = model.modifiers + SimulationModifier(
                name = "resume", id = 1, formula = "step == 4", actions = "Set(F, 0, ON)"
            ))
        }
        val simulator = Simulator(model, createSimulation("field", size = 10) { if (it == 0) 0 else -1 })

        simulator.oneStep()  // step 1: the field lives
        simulator.oneStep()  // step 2: frozen before the pass
        assertFalse(simulator.isFieldActive(0))
        val frozen = simulator.fields[0]!!.copyOf()

        simulator.oneStep()  // step 3: still frozen
        assertTrue(frozen.contentEquals(simulator.fields[0]!!), "a frozen field stays put")

        simulator.oneStep()  // step 4: brought back before the pass, so it is computed again
        assertTrue(simulator.isFieldActive(0), "the second modifier brought the field back")
        assertTrue(!frozen.contentEquals(simulator.fields[0]!!), "an active field keeps evolving")
    }

    @Test
    fun testRewindMakesEveryFieldLiveAgain() {
        val simulator = Simulator(fieldModel("Set(F, 0, OFF)"), createSimulation("field", size = 10) { if (it == 0) 0 else -1 })
        simulator.oneStep()
        assertFalse(simulator.isFieldActive(0))

        simulator.reset()
        assertTrue(simulator.isFieldActive(0), "a rewind restores the field activation")
    }

    @Test
    fun testIsActiveReadsTheField() {
        val simulator = Simulator(fieldModel("Set(F, 0, OFF)"), createSimulation("field", size = 10) { if (it == 0) 0 else -1 })
        val evaluator = createEvaluator(simulator).also { it.stateTestsAllowed = true }

        assertTrue(evaluator.evaluate("IsActive(F, 0)".parseExpression()).boolean, "the field starts active")
        simulator.oneStep()
        assertFalse(evaluator.evaluate("IsActive(F, 0)".parseExpression()).boolean, "the field is now inactive")
        assertTrue(evaluator.evaluate("IsActive(F, 9)".parseExpression()).boolean, "an unknown field counts as active")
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
