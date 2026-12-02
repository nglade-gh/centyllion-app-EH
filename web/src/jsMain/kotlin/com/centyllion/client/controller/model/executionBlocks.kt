package com.centyllion.client.controller.model

import com.centyllion.model.*

/**
 * Block-level operations of the editor.
 *
 * The execution blocks are the only place where behaviours and modifiers are edited, but the
 * flat lists of the model stay the reference written in the file: [GrainModel.behaviours] and
 * [GrainModel.modifiers] are what a reader without execution blocks (NetBioDyn Forever) reads.
 * Every operation here rebuilds them from the blocks, so the file and the engine never diverge:
 *
 * - a behaviour owned by a block is in [GrainModel.behaviours] (the engine only executes the
 *   behaviours of that list, see `Simulator.allBehaviours`), in the same order as before;
 * - a behaviour that no block owns any more is dropped from it (it could be neither executed
 *   nor shown);
 * - [GrainModel.modifiers] is rebuilt in block order by [GrainModel.syncedFromBlocks].
 */

/** The model with [blocks] as its execution blocks, flat lists reconciled. */
fun GrainModel.withBlocks(blocks: List<ExecutionBlock>): GrainModel {
    // the copies held by the blocks win: they are the ones the editor and the engine read
    val owned = blocks.flatMap { it.behaviours }.distinctBy { it.uuid }
    val byUuid = owned.associateBy { it.uuid }
    // reference order of the file is kept, so a simulation keeps the same draw sequence
    val kept = behaviours.mapNotNull { byUuid[it.uuid] }
    val keptUuids = kept.mapTo(HashSet()) { it.uuid }
    val added = owned.filter { it.uuid !in keptUuids }
    return copy(executionBlocks = blocks, behaviours = kept + added).syncedFromBlocks()
}

/** Replaces [old] by [new] in the block list (matched by uuid, not by content). */
fun GrainModel.updateBlock(old: ExecutionBlock, new: ExecutionBlock): GrainModel =
    if (executionBlocks.none { it.uuid == old.uuid }) this
    else withBlocks(executionBlocks.map { if (it.uuid == old.uuid) new else it })

/** Adds a block at the end of the execution order. */
fun GrainModel.addBlock(block: ExecutionBlock): GrainModel = withBlocks(executionBlocks + block)

/** Removes a block; its behaviours and modifiers leave the model with it. */
fun GrainModel.dropBlock(block: ExecutionBlock): GrainModel =
    withBlocks(executionBlocks.filter { it.uuid != block.uuid })

/**
 * Moves [block] by [offset] places in the execution order (negative: earlier). Out of range,
 * nothing changes. The blocks only change place, so no content is reconciled.
 */
fun GrainModel.moveBlock(block: ExecutionBlock, offset: Int): GrainModel {
    val index = executionBlocks.indexOfFirst { it.uuid == block.uuid }
    val target = index + offset
    if (index < 0 || target !in executionBlocks.indices || index == target) return this
    val blocks = executionBlocks.toMutableList()
    blocks.add(target, blocks.removeAt(index))
    return copy(executionBlocks = blocks)
}

/** A new block, with the next free identifier and a free name. */
fun GrainModel.newExecutionBlock(prefix: String): ExecutionBlock = ExecutionBlock(
    id = (executionBlocks.maxOfOrNull { it.id } ?: -1) + 1,
    name = availableName(executionBlocks.map { it.name }, prefix)
)

/**
 * Edits a behaviour everywhere it lives: the reference list and the block that owns it. The
 * editor of a behaviour works on a copy, so both must receive the new value.
 */
fun GrainModel.updateBehaviourEverywhere(old: Behaviour, new: Behaviour): GrainModel {
    val updated = updateBehaviour(old, new)
    val blocks = updated.executionBlocks.map { block ->
        if (block.behaviours.none { it.uuid == new.uuid }) block
        else block.copy(behaviours = block.behaviours.map { if (it.uuid == new.uuid) new else it })
    }
    return updated.copy(executionBlocks = blocks)
}

/** Edits a modifier everywhere it lives (modifier editors work on a copy as well). */
fun GrainModel.updateModifierEverywhere(old: SimulationModifier, new: SimulationModifier): GrainModel {
    val blocks = executionBlocks.map { block ->
        if (block.modifiers.none { it.uuid == new.uuid }) block
        else block.copy(modifiers = block.modifiers.map { if (it.uuid == new.uuid) new else it })
    }
    return copy(executionBlocks = blocks).syncedFromBlocks()
}
