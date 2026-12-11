package cz.incad.nkp.inprove.permonikexportapi.planning

import cz.incad.nkp.inprove.permonikexportapi.calculation.FillIndexCalculator
import cz.incad.nkp.inprove.permonikexportapi.core.CoreVolumeClient
import java.time.ZoneOffset
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Service

/**
 * Loads planning volumes from core, calculates individual indexes and groups the result by year and
 * owner.
 */
@Primary
@Service
class StoredTemplatePlanningService(private val core: CoreVolumeClient) : TemplatePlanningService {
    private val fillIndexCalculator = FillIndexCalculator()

    /** Lists each volume in every selected year its stored date range overlaps. */
    override fun plan(query: TemplatePlanningQuery): TemplatePlanning {
        val variant = specimenVariant(query.mutation, query.mutationalEdition)
        val orderedVolumes =
            core
                .queryPlanningVolumes(query)
                .sortedWith(
                    compareBy<CoreVolumeClient.PlanningVolumeMetadata> { it.dateFrom }
                        .thenBy { it.id }
                )
        val volumesByYear =
            sortedMapOf<
                Int,
                MutableMap<Pair<String, String>, MutableList<TemplatePlanningVolume>>,
            >()
        for (batch in orderedVolumes.chunked(20)) {
            val contents = core.batchGetPlanningSpecimens(batch.map { it.id })
            for (row in batch) {
                val from = row.dateFrom.atZone(ZoneOffset.UTC)
                val to = row.dateTo.atZone(ZoneOffset.UTC)
                val firstYear = maxOf(from.year, query.yearFrom)
                val lastYear = minOf(to.year, query.yearTo)
                if (firstYear > lastYear) {
                    continue
                }

                val specimens = contents.getValue(row.id)
                val existing = specimens.filter { it.numExists }
                val selection =
                    if (variant.isRestricted) {
                        specimens.filter { variant.matches(it.mutationId, it.mutationMark) }
                    } else {
                        specimens
                    }
                val matching = selection.count { it.numExists }
                if (variant.isRestricted && matching == 0) {
                    continue
                }
                val fillIndex = fillIndexCalculator.calculate(selection).value
                val pagesCount = existing.sumOf { it.pagesCount.toLong() }
                val library = row.ownerId to row.ownerShorthand
                for (year in firstYear..lastYear) {
                    val volumes =
                        volumesByYear
                            .getOrPut(year) { linkedMapOf() }
                            .getOrPut(library) { mutableListOf() }
                    volumes +=
                        TemplatePlanningVolume(
                            id = row.id,
                            barCode = row.barCode,
                            fillIndex = fillIndex,
                            monthFrom =
                                if (year == from.year) {
                                    from.monthValue
                                } else {
                                    1
                                },
                            monthTo =
                                if (year == to.year) {
                                    to.monthValue
                                } else {
                                    12
                                },
                            pagesCount = pagesCount,
                            continuesFromPreviousYear = from.year < year,
                            continuesIntoNextYear = to.year > year,
                            matchingSpecimens = matching,
                            existingSpecimens = existing.size,
                        )
                }
            }
        }
        return volumesByYear.map { (year, libraries) ->
            TemplatePlanningYear(
                year = year.toString(),
                libraries =
                    libraries.map { (library, volumes) ->
                        val (ownerId, shorthand) = library
                        TemplatePlanningLibrary(
                            id = ownerId,
                            shorthand = shorthand,
                            volumes = volumes,
                        )
                    },
            )
        }
    }
}
