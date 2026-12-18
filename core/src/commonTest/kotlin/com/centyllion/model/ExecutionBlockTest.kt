package com.centyllion.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Step 1a of the execution blocks: data model, serialization and migration.
 *
 * Nothing is executed differently at this stage: the simulator still reads
 * [GrainModel.behaviours], and these tests prove that a file written before blocks
 * existed reloads into exactly the same behaviour list, wrapped in a single block.
 */
class ExecutionBlockTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private fun project(model: GrainModel) =
        ModelAndSimulation(model, createSimulation(size = 10) { -1 })

    @Test
    fun testAnEmptyModelGetsOneEmptyBlock() {
        val migrated = GrainModel().migrated()
        assertEquals(1, migrated.executionBlocks.size)
        val block = migrated.executionBlocks.single()
        assertTrue(block.behaviours.isEmpty(), "a fresh model has no behaviour in its block")
        assertTrue(block.enabled)
        assertEquals(1.0, block.probability)
        assertTrue(block.executable)
    }

    @Test
    fun testAnOldFileIsMigratedIntoASingleBlock() {
        val model = dendriteModel()
        val text = json.encodeToString(ModelAndSimulation.serializer(), project(model))
        // files written by the previous version carry no executionBlocks key
        assertFalse(text.contains("executionBlocks"), "no block is written for a model without blocks")

        val loaded = json.decodeFromString(ModelAndSimulation.serializer(), text)
        assertEquals(0, loaded.model.executionBlocks.size, "decoding alone does not invent blocks")

        val migrated = loaded.migrated()
        assertEquals(1, migrated.model.executionBlocks.size)
        val block = migrated.model.executionBlocks.single()
        // uuid is transient: a reloaded behaviour gets a new one, so compare its content
        assertEquals(model.behaviours.map { it.name }, block.behaviours.map { it.name },
            "the block holds every behaviour, in order")
        assertEquals(model.behaviours.map { it.name }, migrated.model.behaviours.map { it.name },
            "the reference list is untouched")
        assertEquals(model.grains.map { it.name }, migrated.model.grains.map { it.name })
        assertTrue(block.enabled)
        assertEquals(1.0, block.probability)
    }

    @Test
    fun testMigrationIsIdempotent() {
        val once = dendriteModel().migrated()
        val twice = once.migrated()
        assertEquals(once.executionBlocks, twice.executionBlocks)
        assertEquals(once.behaviours, twice.behaviours)

        val emptyOnce = GrainModel().migrated()
        assertEquals(emptyOnce.executionBlocks, emptyOnce.migrated().executionBlocks)
    }

    @Test
    fun testMigrationKeepsTheBehaviourListIdentical() {
        // the simulator computes from model.behaviours only: an identical list, in the same
        // order, guarantees an identical computation
        val model = dendriteModel()
        val migrated = model.migrated()
        assertEquals(model.behaviours, migrated.behaviours)
        assertEquals(model.behaviours.map { it.uuid }, migrated.behaviours.map { it.uuid })
    }

    @Test
    fun testBlocksAreSerializedAndReloaded() {
        val behaviour = dendriteModel().behaviours.single()
        val model = GrainModel(
            name = "Deux blocs",
            grains = dendriteModel().grains,
            behaviours = listOf(behaviour),
            executionBlocks = listOf(
                ExecutionBlock(
                    name = "Croissance",
                    description = "premier bloc",
                    probability = 0.8,
                    agePredicates = listOf(Predicate(Operator.GreaterThanOrEquals, 2)),
                    behaviours = listOf(behaviour)
                ),
                ExecutionBlock(
                    id = 1,
                    name = "Division",
                    enabled = false,
                    probability = 0.0,
                    formula = "count(0) >= 3",
                    behaviours = emptyList()
                )
            )
        )

        val text = json.encodeToString(ModelAndSimulation.serializer(), project(model))
        assertTrue(text.contains("executionBlocks"), "blocks are written")
        assertTrue(text.contains("Croissance"))

        val reloaded = json.decodeFromString(ModelAndSimulation.serializer(), text).migrated()
        // block parameters (the identity is not part of the file: it is re-created on load),
        // then the behaviour names each block owns
        assertEquals(
            model.executionBlocks.map { listOf(it.id, it.name, it.description, it.enabled, it.probability, it.formula) },
            reloaded.model.executionBlocks.map { listOf(it.id, it.name, it.description, it.enabled, it.probability, it.formula) }
        )
        assertEquals(
            model.executionBlocks.map { block -> block.agePredicates },
            reloaded.model.executionBlocks.map { block -> block.agePredicates }
        )
        assertEquals(
            model.executionBlocks.map { block -> block.behaviours.map { it.name } },
            reloaded.model.executionBlocks.map { block -> block.behaviours.map { it.name } }
        )
        assertEquals(model.behaviours.map { it.name }, reloaded.model.behaviours.map { it.name })
    }

    @Test
    fun testExecutableFlagFollowsEnabledAndProbability() {
        assertTrue(ExecutionBlock().executable)
        assertTrue(ExecutionBlock(probability = 0.5).executable)
        assertFalse(ExecutionBlock(probability = 0.0).executable, "probability 0 means never")
        assertFalse(ExecutionBlock(enabled = false).executable, "unchecked means never")
        assertFalse(ExecutionBlock(enabled = false, probability = 1.0).executable)
    }

    // --- the implicit block is not written (backward compatible files) ---

    private fun encodeForFile(model: GrainModel) =
        json.encodeToString(ModelAndSimulation.serializer(), project(model).forSerialization())

    @Test
    fun testImplicitSingleBlockIsNotWritten() {
        val model = dendriteModel().migrated()
        assertTrue(model.hasImplicitBlock, "one unnamed block, probability 1, no predicate")

        val text = encodeForFile(model)
        assertFalse(text.contains("executionBlocks"), "the implicit block stays out of the file")

        // stable round trip: the block is re-created on load, and still implicit
        val reloaded = json.decodeFromString(ModelAndSimulation.serializer(), text).migrated()
        assertTrue(reloaded.model.hasImplicitBlock)
        assertEquals(model.behaviours.map { it.name }, reloaded.model.behaviours.map { it.name })
        assertEquals(1, reloaded.model.executionBlocks.size)
    }

    @Test
    fun testANamedSingleBlockIsWritten() {
        val base = dendriteModel()
        val model = base.copy(executionBlocks = listOf(ExecutionBlock(name = "Croissance", behaviours = base.behaviours)))
        assertFalse(model.hasImplicitBlock)
        assertTrue(encodeForFile(model).contains("executionBlocks"))
    }

    @Test
    fun testASingleBlockWithAProbabilityIsWritten() {
        val base = dendriteModel()
        val model = base.copy(
            executionBlocks = listOf(ExecutionBlock(probability = 0.8, behaviours = base.behaviours))
        )
        assertFalse(model.hasImplicitBlock, "a probability below 1 is information")
        assertTrue(encodeForFile(model).contains("executionBlocks"))
    }

    @Test
    fun testASingleBlockWithAPredicateIsWritten() {
        val base = dendriteModel()
        val model = base.copy(
            executionBlocks = listOf(
                ExecutionBlock(
                    agePredicates = listOf(Predicate(Operator.GreaterThanOrEquals, 5)),
                    behaviours = base.behaviours
                )
            )
        )
        assertFalse(model.hasImplicitBlock)
        assertTrue(encodeForFile(model).contains("executionBlocks"))
    }

    @Test
    fun testASingleUncheckedBlockIsWritten() {
        val base = dendriteModel()
        val model = base.copy(executionBlocks = listOf(ExecutionBlock(enabled = false, behaviours = base.behaviours)))
        assertFalse(model.hasImplicitBlock)
        assertTrue(encodeForFile(model).contains("executionBlocks"))
    }

    @Test
    fun testABlockThatMissesABehaviourIsAlwaysWritten() {
        // safety: if the block does not hold every behaviour, omitting it would lose some
        val base = GrainModel(
            grains = dendriteModel().grains,
            behaviours = dendriteModel().behaviours + dendriteModel().behaviours.map { it.copy(name = "second") }
        )
        val model = base.copy(executionBlocks = listOf(ExecutionBlock(behaviours = base.behaviours.take(1))))
        assertFalse(model.hasImplicitBlock)
        assertTrue(encodeForFile(model).contains("executionBlocks"))
    }

    @Test
    fun testAnEmptyModelKeepsAnImplicitEmptyBlock() {
        val model = GrainModel().migrated()
        assertTrue(model.hasImplicitBlock)
        val text = encodeForFile(model)
        assertFalse(text.contains("executionBlocks"))
        assertTrue(json.decodeFromString(ModelAndSimulation.serializer(), text).migrated().model.hasImplicitBlock)
    }

    @Test
    fun testFlatModifiersOfABlockFileJoinTheLastBlock() {
        // a distributed model written while the modifiers were still flat, with blocks for the
        // behaviours: the modifier belongs to no block, so it would never run, and the explorer
        // could not show it. It joins the last block, where it ran before the blocks existed.
        val base = dendriteModel()
        val modifier = SimulationModifier(
            name = "Translation", id = 0, formula = "step == 3", actions = "EraseAgent(world, 0)"
        )
        val model = base.copy(
            modifiers = listOf(modifier),
            executionBlocks = listOf(
                ExecutionBlock(behaviours = base.behaviours.take(1)),
                ExecutionBlock(name = "Second", behaviours = base.behaviours.drop(1))
            )
        )

        val migrated = model.migrated()

        assertEquals(listOf(modifier), migrated.executionBlocks.last().modifiers, "the flat modifiers join the last block")
        assertTrue(migrated.executionBlocks.first().modifiers.isEmpty())
        assertEquals(migrated, migrated.migrated(), "migration is idempotent")
        // the flat list is what the file keeps, and it still holds the modifier
        assertEquals(migrated.modifiers, model.modifiers)
    }
}
