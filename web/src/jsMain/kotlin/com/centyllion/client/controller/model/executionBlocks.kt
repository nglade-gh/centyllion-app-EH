package com.centyllion.client.controller.model

import com.benasher44.uuid.uuid4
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

/** Next free identifier for a behaviour of this model. */
fun GrainModel.availableBehaviourId(): Int = (behaviours.maxOfOrNull { it.id } ?: -1) + 1

/** Next free identifier for a modifier of this model. */
fun GrainModel.availableModifierId(): Int = (modifiers.maxOfOrNull { it.id } ?: -1) + 1

/** A copy of [behaviour] with a new identifier, a new uuid and a copy name, not yet in any block. */
fun GrainModel.copyOf(behaviour: Behaviour): Behaviour {
    val newId = availableBehaviourId()
    return behaviour.copy(
        id = newId,
        name = copyName(behaviour.name.withoutGrainProxySuffix(), behaviours.map { it.name }),
        uuid = uuid4(),
        // une copie est un comportement ordinaire : elle ne pilote pas le proxy de l'agent
        grainProxy = null
    )
}

/** A copy of [modifier] with a new identifier, a new uuid and a copy name, not yet in any block. */
fun GrainModel.copyOf(modifier: SimulationModifier): SimulationModifier {
    val newId = availableModifierId()
    return modifier.copy(
        id = newId,
        name = copyName(modifier.name, modifiers.map { it.name }),
        uuid = uuid4()
    )
}

/** Adds [behaviour] to the block that owns it without moving it. */
fun GrainModel.addBehaviourTo(block: ExecutionBlock, behaviour: Behaviour): GrainModel =
    updateBlock(block, block.copy(behaviours = block.behaviours + behaviour))

/** Adds [modifier] to the block that owns it without moving it. */
fun GrainModel.addModifierTo(block: ExecutionBlock, modifier: SimulationModifier): GrainModel =
    updateBlock(block, block.copy(modifiers = block.modifiers + modifier))

/** Moves [behaviour] from [source] to [target]: the behaviour keeps its identifier. */
fun GrainModel.moveBehaviourTo(source: ExecutionBlock, behaviour: Behaviour, target: ExecutionBlock): GrainModel =
    updateBlock(source, source.copy(behaviours = source.behaviours.filter { it.uuid != behaviour.uuid }))
        .updateBlock(target, target.copy(behaviours = target.behaviours + behaviour))

/** Moves [modifier] from [source] to [target]: the modifier keeps its identifier. */
fun GrainModel.moveModifierTo(source: ExecutionBlock, modifier: SimulationModifier, target: ExecutionBlock): GrainModel =
    updateBlock(source, source.copy(modifiers = source.modifiers.filter { it.uuid != modifier.uuid }))
        .updateBlock(target, target.copy(modifiers = target.modifiers + modifier))

/** Copies [behaviour] into [target], with a new identifier and a copy name. */
fun GrainModel.copyBehaviourTo(behaviour: Behaviour, target: ExecutionBlock): GrainModel =
    addBehaviourTo(target, copyOf(behaviour))

/** Copies [modifier] into [target], with a new identifier and a copy name. */
fun GrainModel.copyModifierTo(modifier: SimulationModifier, target: ExecutionBlock): GrainModel =
    addModifierTo(target, copyOf(modifier))

/** Adds [behaviour] to the single block of a normal-mode model (or to the flat list alone). */
fun GrainModel.addBehaviourToSingleBlock(behaviour: Behaviour): GrainModel =
    executionBlocks.singleOrNull()?.let { addBehaviourTo(it, behaviour) } ?: copy(behaviours = behaviours + behaviour)

/**
 * Removes [behaviour] from the model and from every block (a deletion, not a move). Le passage
 * par [GrainModel.dropBehaviour] remet aussi à zéro le proxy d'agent quand le comportement est
 * engendré (déplacement ou demi-vie).
 */
fun GrainModel.dropBehaviourEverywhere(behaviour: Behaviour): GrainModel {
    val dropped = dropBehaviour(behaviour)
    if (dropped !== this) return dropped
    return withBlocks(
        executionBlocks.map { block ->
            if (block.behaviours.none { it.uuid == behaviour.uuid }) block
            else block.copy(behaviours = block.behaviours.filter { it.uuid != behaviour.uuid })
        }
    )
}

/** Removes [modifier] from the model and from every block (a deletion, not a move). */
fun GrainModel.dropModifierEverywhere(modifier: SimulationModifier): GrainModel =
    withBlocks(
        executionBlocks.map { block ->
            if (block.modifiers.none { it.uuid == modifier.uuid }) block
            else block.copy(modifiers = block.modifiers.filter { it.uuid != modifier.uuid })
        }
    )

/**
 * The model as the normal mode understands it: **one** mandatory block holding every behaviour
 * and every modifier, in the order of the reference lists. True by construction for a model
 * edited in normal mode; used when the user leaves the expert mode on a model that has several
 * blocks, after an explicit confirmation (the predicates, probabilities and the order of the
 * blocks are lost).
 */
fun GrainModel.asSingleMandatoryBlock(): GrainModel =
    copy(executionBlocks = listOf(ExecutionBlock(behaviours = behaviours, modifiers = modifiers)))

/** True when the model already is the normal-mode shape: one block, nothing to lose. */
fun GrainModel.isSingleMandatoryBlock(): Boolean =
    executionBlocks.size == 1 && executionBlocks[0].isTrivial && hasImplicitBlock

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
