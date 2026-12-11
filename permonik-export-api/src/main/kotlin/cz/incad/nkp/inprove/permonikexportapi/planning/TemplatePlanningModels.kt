package cz.incad.nkp.inprove.permonikexportapi.planning

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import cz.incad.nkp.inprove.permonikexportapi.calculation.MutationMarkKind
import cz.incad.nkp.inprove.permonikexportapi.calculation.SpecimenVariant
import cz.incad.nkp.inprove.permonikexportapi.template.LocalizedName
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank

data class TemplatePlanningQuery(
    @field:NotBlank val metaTitleId: String,
    val yearFrom: Int,
    val yearTo: Int,
    @field:Valid val mutation: MutationFilter? = null,
    @field:Valid val mutationalEdition: MutationalEditionFilter? = null,
) {
    @get:JsonIgnore
    @get:AssertTrue(message = "Planning years must be in 1–9999 and in ascending order")
    val isYearRangeValid: Boolean
        get() = yearFrom in 1..9999 && yearTo in yearFrom..9999
}

/** Selects a stored mutation by ID; frontend labels and audit fields are not search criteria. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class MutationFilter(@field:NotBlank val id: String)

/** Optional search criteria, not a stored mutation mark whose type is required by Solr. */
data class MutationalEditionFilter(
    val mark: String? = null,
    val type: PlanningEditionType? = null,
    val description: String? = null,
) {
    @get:JsonIgnore
    @get:AssertTrue(message = "Mutation mark must match the edition filter type")
    val isSelectionValid: Boolean
        get() =
            if (type == PlanningEditionType.NONE || type == PlanningEditionType.UNMARKED) {
                mark == null
            } else {
                !mark.isNullOrBlank()
            }
}

enum class PlanningEditionType {
    MARK,
    NUMBER,
    UNMARKED,
    NONE,
}

/** Uses the same exact variant in planning, source selection and projection. */
internal fun specimenVariant(mutation: MutationFilter?, edition: MutationalEditionFilter?) =
    SpecimenVariant(
        mutationId = mutation?.id,
        mark = edition?.mark,
        markType =
            when (edition?.type) {
                null -> null
                PlanningEditionType.NONE,
                PlanningEditionType.MARK -> MutationMarkKind.MARK
                PlanningEditionType.NUMBER -> MutationMarkKind.NUMBER
                PlanningEditionType.UNMARKED -> MutationMarkKind.UNMARKED
            },
    )

data class PlanningFacets(
    val mutations: List<PlanningFacet<PlanningMutation>>,
    val mutationalEditions: List<PlanningFacet<MutationalEditionFilter>>,
)

data class PlanningFacet<T>(val item: T, val count: Long)

data class PlanningMutation(val id: String, val name: LocalizedName)

typealias TemplatePlanning = List<TemplatePlanningYear>

data class TemplatePlanningYear(
    val year: String,
    val libraries: List<TemplatePlanningLibrary>,
)

data class TemplatePlanningLibrary(
    val id: String,
    val shorthand: String,
    val volumes: List<TemplatePlanningVolume>,
)

data class TemplatePlanningVolume(
    val id: String,
    val barCode: String,
    val fillIndex: Int,
    val monthFrom: Int,
    val monthTo: Int,
    val pagesCount: Long,
    val continuesFromPreviousYear: Boolean,
    val continuesIntoNextYear: Boolean,
    val matchingSpecimens: Int,
    val existingSpecimens: Int,
)
