package cz.incad.nkp.inprove.permonikexportapi.calculation

import cz.incad.nkp.inprove.permonikdomain.SpecimenDamageType
import cz.incad.nkp.inprove.permonikdomain.SpecimenDamageType.*
import java.time.LocalDate

data class VolumeSnapshot(
    val id: String,
    val metaTitleId: String,
    val ownerId: String,
    val mutationId: String,
    val mutationMark: MutationMarkSnapshot,
    val dateFrom: LocalDate,
    val dateTo: LocalDate,
    val specimens: List<SpecimenSnapshot>,
)

data class SpecimenSnapshot(
    override val id: String,
    val publicationDate: LocalDate,
    val isAttachment: Boolean,
    val number: String?,
    val attachmentNumber: String?,
    val editionId: String,
    val mutationId: String,
    val mutationMark: MutationMarkSnapshot,
    val name: String?,
    val subName: String?,
    override val numExists: Boolean,
    override val numMissing: Boolean,
    override val pagesCount: Int,
    override val missingPages: List<Int>,
    override val damagedPages: List<Int>,
    override val damageTypes: Set<String>,
) : FillIndexSpecimen

/** Recorded facts shared by the narrow planning projection and the full replacement snapshot. */
interface FillIndexSpecimen {
    val id: String
    val numExists: Boolean
    val numMissing: Boolean
    val pagesCount: Int
    val missingPages: List<Int>
    val damagedPages: List<Int>
    val damageTypes: Set<String>
}

data class MutationMarkSnapshot(
    val mark: String?,
    val type: MutationMarkKind,
)

enum class MutationMarkKind {
    MARK,
    NUMBER,
    UNMARKED,
}

data class IssueSelection(
    val missingPages: Boolean,
    val damagedPages: Boolean,
    val illegiblyBound: Boolean,
    val missingSpecimen: Boolean,
    val censored: Boolean,
    val degradation: Boolean,
)

data class FillIndex(
    val value: Int,
    val coverage: Int,
    val pageCompleteness: Int,
    val physicalCondition: Int,
    val secondaryCondition: Int,
    val warnings: List<CalculationWarning>,
)

data class CalculationWarning(
    val code: CalculationWarningCode,
    val specimenId: String? = null,
    val detail: String? = null,
)

enum class CalculationWarningCode {
    BOTH_EXISTING_AND_MISSING,
    UNKNOWN_EXISTENCE_EXCLUDED,
    NO_EXPECTED_SPECIMENS,
    NO_QUALITY_OBSERVATIONS,
    UNKNOWN_PAGE_COUNT,
    UNKNOWN_DAMAGE_TYPE,
    INVALID_PAGE_NUMBER,
    DUPLICATE_PAGE_NUMBER,
    AMBIGUOUS_SPECIMEN_MATCH,
}

data class SpecimenMatchingRules(
    val matchOwner: Boolean,
    val variant: SpecimenVariant = SpecimenVariant(),
)

/** Selects an exact specimen variant; MARK without text selects the edition without a mark. */
data class SpecimenVariant(
    val mutationId: String? = null,
    val mark: String? = null,
    val markType: MutationMarkKind? = null,
) {
    val isRestricted: Boolean
        get() = mutationId != null || mark != null || markType != null

    /** Matches recorded metadata without falling back to the volume header. */
    fun matches(mutationId: String, mutationMark: MutationMarkSnapshot): Boolean =
        (this.mutationId == null || this.mutationId == mutationId) &&
            (markType == null || markType == mutationMark.type) &&
            when {
                mark != null -> mark == mutationMark.mark
                markType == MutationMarkKind.MARK -> mutationMark.mark.isNullOrEmpty()
                else -> true
            }

    /** Selects one specimen as a whole, not separate mutation and mark observations. */
    fun includes(specimen: SpecimenSnapshot): Boolean =
        matches(specimen.mutationId, specimen.mutationMark)
}

data class CombinedVolume(
    val snapshot: VolumeSnapshot,
    val primaryFillIndex: FillIndex,
    val fillIndex: FillIndex,
    val requiredUnits: Int,
    val remainingUnits: Int,
    val warnings: List<CalculationWarning>,
    val replacementPlan: ReplacementPlan = ReplacementPlan(),
)

/** Records the source decisions made while building one projected volume. */
data class ReplacementPlan(
    val items: List<ReplacementPlanItem> = emptyList(),
    val unresolved: List<UnresolvedReplacement> = emptyList(),
    val dependentFillIndexes: Map<String, Int> = emptyMap(),
)

/** Groups whole-specimen and page decisions for one primary specimen. */
data class ReplacementPlanItem(
    val targetSpecimenId: String,
    val mainReplacement: ReplacementDecision? = null,
    val pageReplacements: List<ReplacementDecision> = emptyList(),
)

/**
 * Identifies the source specimen and the pages it supplied; an empty page list means whole
 * replacement.
 */
data class ReplacementDecision(
    val sourceVolumeId: String,
    val sourceSpecimenId: String,
    val pages: List<Int> = emptyList(),
)

/** Identifies one whole specimen or page requirement that no selected source resolved. */
data class UnresolvedReplacement(
    val targetSpecimenId: String,
    val page: Int? = null,
)

data class CandidateEvaluation(
    val volumeId: String,
    val eligible: Boolean,
    val dependentFillIndex: Int,
    val coveredRequiredUnits: Int,
    val remainingRequiredUnits: Int,
    val warnings: List<CalculationWarning>,
)

internal data class NormalizedPages(
    val values: Set<Int>,
    val invalid: Set<Int>,
    val hasDuplicates: Boolean,
)

/** Shares whole-specimen replacement eligibility between coverage and replacement planning. */
internal fun FillIndexSpecimen.requiresWholeReplacement(issues: IssueSelection): Boolean =
    (issues.missingSpecimen && numMissing) ||
        (issues.missingPages &&
            MISSING_PAGES.code in damageTypes &&
            normalizePages(missingPages, pagesCount).values.isEmpty()) ||
        (issues.damagedPages &&
            DAMAGED_DOCUMENT.code in damageTypes &&
            normalizePages(damagedPages, pagesCount).values.isEmpty()) ||
        (issues.illegiblyBound && ILLEGIBLE_BINDING.code in damageTypes) ||
        (issues.censored && (CENSORED.code in damageTypes || CENSORED_COPY.code in damageTypes)) ||
        (issues.degradation && DEGRADATION.code in damageTypes)

/**
 * Reports unrecognized damage codes without modifying the specimen or assigning an invented
 * penalty.
 */
internal fun FillIndexSpecimen.unknownDamageWarnings(): List<CalculationWarning> =
    damageTypes
        .filter { SpecimenDamageType.fromCode(it) == null }
        .map { code ->
            CalculationWarning(CalculationWarningCode.UNKNOWN_DAMAGE_TYPE, id, code)
        }

/**
 * Normalizes page numbers and preserves malformed input warnings for fill indexes and replacements.
 */
internal fun validPages(
    specimenId: String,
    pages: List<Int>,
    pageCount: Int?,
    warnings: MutableList<CalculationWarning>,
): Set<Int> {
    val normalized = normalizePages(pages, pageCount)
    if (normalized.hasDuplicates) {
        warnings += CalculationWarning(CalculationWarningCode.DUPLICATE_PAGE_NUMBER, specimenId)
    }
    normalized.invalid.forEach { page ->
        warnings +=
            CalculationWarning(
                CalculationWarningCode.INVALID_PAGE_NUMBER,
                specimenId,
                page.toString(),
            )
    }
    return normalized.values
}

/**
 * Normalizes page numbers before calculations while retaining information about malformed source
 * data.
 */
internal fun normalizePages(pages: List<Int>, pageCount: Int?): NormalizedPages {
    val distinct = pages.distinct()
    val (valid, invalid) =
        distinct.partition { page ->
            page > 0 && (pageCount == null || page <= pageCount)
        }
    return NormalizedPages(
        values = valid.toCollection(linkedSetOf()),
        invalid = invalid.toSet(),
        hasDuplicates = distinct.size != pages.size,
    )
}
