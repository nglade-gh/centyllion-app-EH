package com.centyllion.model

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Execution blocks, run by the engine: blocks are considered in the order of the model, one
 * after the other, each covering the whole grid; a block runs only when it is active, when its
 * probability won the draw of the step and when its global predicate holds.
 *
 * The behaviours used here are unconditional (`A -> B`, `B -> C`), so the only thing the tests
 * observe is which block ran and in which order.
 */
class ExecutionBlockRunTest {

    private val size = 5

    private fun grains() = listOf(
        Grain(id = 0, name = "A", color = "Lime", movementProbability = 0.0),
        Grain(id = 1, name = "B", color = "Cyan", movementProbability = 0.0),
        Grain(id = 2, name = "C", color = "Gold", movementProbability = 0.0),
    )

    private val aToB = Behaviour("A->B", mainReactiveId = 0, mainProductId = 1, formula = "")
    private val bToC = Behaviour("B->C", mainReactiveId = 1, mainProductId = 2, formula = "")

    private fun model(blocks: List<ExecutionBlock>, plan: String = SEQUENTIAL_UPDATE_PLAN) = GrainModel(
        name = "blocks",
        updatePlan = plan,
        grains = grains(),
        behaviours = listOf(aToB, bToC),
        executionBlocks = blocks,
    )

    private fun simulation() = createSimulation("blocks", size = size) { 0 }   // every cell is A

    private fun count(simulator: Simulator, id: Int) =
        (0 until simulator.simulation.dataSize).count { simulator.idAtIndex(it) == id }

    @Test
    fun aDisabledBlockNeverRuns() {
        val off = model(listOf(ExecutionBlock(enabled = false, behaviours = listOf(aToB))))
        val simulator = Simulator(off, simulation())
        simulator.oneStep()
        assertEquals(size * size, count(simulator, 0), "a disabled block must leave the grid untouched")
        assertEquals(0, count(simulator, 1))
    }

    @Test
    fun blocksRunInTheirOrder() {
        val forward = model(
            listOf(
                ExecutionBlock(behaviours = listOf(aToB)),
                ExecutionBlock(behaviours = listOf(bToC)),
            )
        )
        val simulator = Simulator(forward, simulation())
        simulator.oneStep()
        assertEquals(size * size, count(simulator, 2), "the second block sees what the first one did")

        // the same two blocks, in the other order: the B -> C block runs on empty B, then A -> B
        val backward = model(
            listOf(
                ExecutionBlock(behaviours = listOf(bToC)),
                ExecutionBlock(behaviours = listOf(aToB)),
            )
        )
        val other = Simulator(backward, simulation())
        other.oneStep()
        assertEquals(size * size, count(other, 1), "reversed order stops at B")
        assertEquals(0, count(other, 2))
    }

    @Test
    fun theBlockPredicateGatesTheWholeBlock() {
        val never = model(listOf(ExecutionBlock(formula = "step < 0", behaviours = listOf(aToB))))
        val simulator = Simulator(never, simulation())
        simulator.oneStep()
        assertEquals(size * size, count(simulator, 0), "a false predicate stops the block")

        val always = model(listOf(ExecutionBlock(formula = "step >= 0", behaviours = listOf(aToB))))
        val running = Simulator(always, simulation())
        running.oneStep()
        assertEquals(size * size, count(running, 1), "a true predicate lets the block run")
    }

    @Test
    fun aBlockWithZeroProbabilityIsSkippedAndAUnitProbabilityRuns() {
        val frozen = model(listOf(ExecutionBlock(probability = 0.0, behaviours = listOf(aToB))))
        val simulator = Simulator(frozen, simulation())
        simulator.oneStep()
        assertEquals(size * size, count(simulator, 0), "probability 0 means never")

        val certain = model(listOf(ExecutionBlock(probability = 1.0, behaviours = listOf(aToB))))
        val running = Simulator(certain, simulation())
        running.oneStep()
        assertEquals(size * size, count(running, 1), "probability 1 means always")
    }
}
