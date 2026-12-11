package cz.incad.nkp.inprove.permonikexportapi.planning

import cz.incad.nkp.inprove.permonikexportapi.calculation.MutationMarkKind
import cz.incad.nkp.inprove.permonikexportapi.calculation.MutationMarkSnapshot
import cz.incad.nkp.inprove.permonikexportapi.core.CoreVolumeClient
import cz.incad.nkp.inprove.permonikexportapi.core.PlanningSpecimen
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

class StoredTemplatePlanningServiceTest {
    private val core = mock(CoreVolumeClient::class.java)
    private val service = StoredTemplatePlanningService(core)

    /** Checks chronological ordering, year clipping, continuation flags and page totals. */
    @Test
    fun groupsVolumesAndCalculatesIndividualIndexes() {
        val first =
            volume(id = "first", year = 1960, ownerId = "owner-a", barcode = "BARCODE-1")
                .copy(
                    dateFrom = Instant.parse("1960-03-01T00:00:00Z"),
                    dateTo = Instant.parse("1962-06-30T00:00:00Z"),
                )
        val second = volume(id = "second", year = 1960, ownerId = "owner-a", barcode = "BARCODE-2")
        val third = volume(id = "third", year = 1960, ownerId = "owner-b", barcode = "BARCODE-3")
        val fourth =
            volume(id = "fourth", year = 1961, ownerId = "owner-b", barcode = "BARCODE-4")
                .copy(
                    dateFrom = Instant.parse("1961-02-01T00:00:00Z"),
                    dateTo = Instant.parse("1961-02-28T00:00:00Z"),
                )
        val query =
            TemplatePlanningQuery(
                metaTitleId = "title",
                yearFrom = 1960,
                yearTo = 1962,
                mutation = null,
            )
        val metadata = listOf(first, second, third, fourth)
        doReturn(metadata).`when`(core).queryPlanningVolumes(query)
        val firstSpecimens =
            listOf(specimen("a", true, 12), specimen("b", false, 20), specimen("c", true, 8))
        doReturn(
                mapOf(
                    "first" to firstSpecimens,
                    "second" to emptyList(),
                    "third" to emptyList(),
                    "fourth" to emptyList(),
                )
            )
            .`when`(core)
            .batchGetPlanningSpecimens(listOf("second", "third", "first", "fourth"))

        val result = service.plan(query)

        assertEquals(listOf("1960", "1961", "1962"), result.map(TemplatePlanningYear::year))
        val libraries1960 = result[0].libraries.associateBy { it.id }
        val libraries1961 = result[1].libraries.associateBy { it.id }
        assertEquals(setOf("owner-a", "owner-b"), libraries1960.keys)
        assertEquals(
            listOf(
                TemplatePlanningVolume("second", "BARCODE-2", 0, 1, 12, 0, false, false, 0, 0),
                TemplatePlanningVolume("first", "BARCODE-1", 67999, 3, 12, 20, false, true, 2, 2),
            ),
            libraries1960.getValue("owner-a").volumes,
        )
        assertEquals("BARCODE-3", libraries1960.getValue("owner-b").volumes.single().barCode)
        assertEquals(
            TemplatePlanningVolume("first", "BARCODE-1", 67999, 1, 12, 20, true, true, 2, 2),
            libraries1961.getValue("owner-a").volumes.single(),
        )
        assertEquals("B", libraries1961.getValue("owner-b").shorthand)
        assertEquals(
            TemplatePlanningVolume("fourth", "BARCODE-4", 0, 2, 2, 0, false, false, 0, 0),
            libraries1961.getValue("owner-b").volumes.single(),
        )
        assertEquals(
            TemplatePlanningVolume("first", "BARCODE-1", 67999, 1, 6, 20, true, false, 2, 2),
            result[2].libraries.single().volumes.single(),
        )

        val only1961 = query.copy(yearFrom = 1961, yearTo = 1961)
        doReturn(listOf(metadata.first(), metadata.last()))
            .`when`(core)
            .queryPlanningVolumes(only1961)
        doReturn(mapOf("first" to firstSpecimens, "fourth" to emptyList()))
            .`when`(core)
            .batchGetPlanningSpecimens(listOf("first", "fourth"))
        val filtered = service.plan(only1961).single()
        assertEquals("1961", filtered.year)
        assertEquals(libraries1961, filtered.libraries.associateBy { it.id })
    }

    /** Separates recorded variant coverage from its share of physically held numbers. */
    @Test
    fun restrictsTheIndexWithoutEstimatingTheEditionOfMissingNumbers() {
        val selected = MutationMarkSnapshot("★★★", MutationMarkKind.MARK)
        val recorded =
            listOf(
                specimen("selected", true, 12).copy(mutationMark = selected),
                specimen("other-edition", true, 20),
                specimen("known-missing", false, 0).copy(mutationMark = selected),
                specimen("unknown-missing", false, 0),
            )
        val query =
            TemplatePlanningQuery(
                "title",
                1953,
                1953,
                MutationFilter("mutation"),
                MutationalEditionFilter("★★★", PlanningEditionType.MARK),
            )
        doReturn(listOf(volume("mixed", 1953, "owner-a", "BARCODE")))
            .`when`(core)
            .queryPlanningVolumes(query)
        doReturn(mapOf("mixed" to recorded)).`when`(core).batchGetPlanningSpecimens(listOf("mixed"))

        val result = service.plan(query).single().libraries.single().volumes.single()
        assertEquals(1, result.matchingSpecimens)
        assertEquals(2, result.existingSpecimens)
        assertEquals(50999, result.fillIndex)
    }

    /** Creates valid source metadata for the planning fill-index boundary. */
    private fun volume(id: String, year: Int, ownerId: String, barcode: String) =
        CoreVolumeClient.PlanningVolumeMetadata(
            id = id,
            barCode = barcode,
            ownerId = ownerId,
            ownerShorthand = if (ownerId == "owner-a") "A" else "B",
            dateFrom = Instant.parse("$year-01-01T00:00:00Z"),
            dateTo = Instant.parse("$year-12-31T00:00:00Z"),
        )

    /** Creates an issue with a recorded page count, even when not held by the volume. */
    private fun specimen(id: String, numExists: Boolean, pagesCount: Int) =
        PlanningSpecimen(
            id = id,
            mutationId = "mutation",
            mutationMark = MutationMarkSnapshot(null, MutationMarkKind.UNMARKED),
            numExists = numExists,
            numMissing = !numExists,
            pagesCount = pagesCount,
            missingPages = emptyList(),
            damagedPages = emptyList(),
            damageTypes = emptySet(),
        )
}
