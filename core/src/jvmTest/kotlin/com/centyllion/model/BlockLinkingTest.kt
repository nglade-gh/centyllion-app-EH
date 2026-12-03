package com.centyllion.model

import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Conversion of the project files that carry execution blocks.
 *
 * Two properties the engine relies on, and that a plain decode did not give:
 *
 * - a behaviour of a block is the very behaviour of `GrainModel.behaviours` (same identity):
 *   the engine builds its mask on the uuid, so a block holding a copy runs nothing at all;
 * - the identifiers of the behaviours are unique: `Activate(id)`, `Inactivate(id)` and
 *   `IsBehaviourActive(id)` name one behaviour, not the first one that carries the id.
 *
 * The reference files are the Forever-era ones of NetBioDyn_Models, where the identifiers are
 * absent (all zero once decoded) and the blocks are copies of the flat list.
 */
class BlockLinkingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
        explicitNulls = false
        coerceInputValues = true
    }

    private fun modelsFolder(): File? = listOf(
        "../../NetBioDyn_Models",
        "../../../NetBioDyn_Models",
        System.getenv("NETBIODYN_MODELS"),
    ).filterNotNull().map { File(it) }.firstOrNull { it.isDirectory }

    private fun load(name: String): GrainModel? {
        val folder = modelsFolder() ?: return null
        val file = File(folder, name)
        if (!file.isFile) return null
        return json.decodeFromString(ModelAndSimulation.serializer(), file.readText()).migrated().model
    }

    private fun assertLinked(model: GrainModel, label: String) {
        val flat = model.behaviours.map { it.uuid }.toSet()
        model.executionBlocks.forEachIndexed { index, block ->
            block.behaviours.forEach { owned ->
                assertTrue(owned.uuid in flat, "$label: '${owned.name}' of block $index is not the behaviour of the model")
            }
        }
        val modifiers = model.modifiers.map { it.uuid }.toSet()
        model.executionBlocks.forEachIndexed { index, block ->
            block.modifiers.forEach { owned ->
                assertTrue(owned.uuid in modifiers, "$label: modifier '${owned.name}' of block $index is not the modifier of the model")
            }
        }
    }

    @Test
    fun testTheBehaviourIdentifiersAreUnique() {
        val model = load("Autopulse2.nbd2") ?: return
        val ids = model.behaviours.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "behaviour ids must be unique, got $ids")
        assertTrue(ids.all { it >= 0 })
    }

    @Test
    fun testTheBehavioursOfABlockAreThoseOfTheModel() {
        val model = load("Autopulse2.nbd2") ?: return
        assertTrue(model.executionBlocks.isNotEmpty(), "the file carries a block")
        assertLinked(model, "Autopulse2")
    }

    @Test
    fun testTheAgeRuleOfTheFileSurvivesTheConversion() {
        val model = load("Autopulse2.nbd2") ?: return
        val endPulse = model.behaviours.first { it.name == "endPulse" }
        val ages = listOf(endPulse.agePredicate) + endPulse.agePredicates
        assertTrue(
            ages.any { it.constant == 50 },
            "the age predicate (>= 50) of endPulse must survive, got ${ages.map { it.constant }}"
        )
    }

    @Test
    fun testASavedModelWithBlocksReloadsLinked() {
        val base = dendriteModel()
        val model = base.copy(
            executionBlocks = listOf(
                ExecutionBlock(name = "A", behaviours = base.behaviours.take(1)),
                ExecutionBlock(name = "B", behaviours = base.behaviours.drop(1))
            )
        )
        val text = json.encodeToString(ModelAndSimulation.serializer(), ModelAndSimulation(model, createSimulation(size = 10) { -1 }).forSerialization())
        val reloaded = json.decodeFromString(ModelAndSimulation.serializer(), text).migrated().model

        assertLinked(reloaded, "round trip")
        assertEquals(
            listOf("A", "B") to listOf(1, model.behaviours.size - 1),
            reloaded.executionBlocks.map { it.name } to reloaded.executionBlocks.map { it.behaviours.size }
        )
    }
}
