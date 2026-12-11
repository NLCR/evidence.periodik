package cz.incad.nkp.inprove.permonikexportapi.calculation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReplacementProjectionCalculatorTest {
    private val calculator = ReplacementProjectionCalculator()

    /**
     * A mixed source may repair a selected number, but variants on separate numbers never qualify.
     */
    @Test
    fun ranksAndProjectsTheSelectedVariantRatherThanVolumeMetadata() {
        val selected = MutationMarkSnapshot("★★★", MutationMarkKind.MARK)
        val target =
            specimen(id = "target", numExists = false, numMissing = true)
                .copy(mutationId = "prague", mutationMark = selected)
        val outside = target.copy(id = "outside", number = "2", mutationId = "brno")
        val primary = volume(specimens = listOf(target, outside))
        val printed = target.copy(id = "correct-number", numExists = true, numMissing = false)
        val wrongMark =
            printed.copy(
                id = "wrong-mark",
                mutationMark = MutationMarkSnapshot("★", MutationMarkKind.MARK),
            )
        val wrongMutation = printed.copy(id = "wrong-mutation", mutationId = "brno")
        val split = volume(id = "split", specimens = listOf(wrongMark, wrongMutation))
        val mixed = volume(id = "mixed", specimens = listOf(wrongMark, wrongMutation, printed))
        val rules =
            SpecimenMatchingRules(false, SpecimenVariant("prague", "★★★", MutationMarkKind.MARK))

        val candidates =
            calculator.evaluateCandidates(
                primary,
                selectedSources = emptyList(),
                candidates = listOf(split, mixed),
                issues = missingSpecimenOnly,
                rules,
            )
        assertEquals(listOf("mixed"), candidates.map { it.volumeId })
        assertEquals(100999, candidates.single().dependentFillIndex)

        val result =
            calculator.combine(
                primary,
                sources = listOf(mixed),
                issues = missingSpecimenOnly,
                rules,
            )
        assertEquals(1, result.requiredUnits)
        assertEquals(0, result.remainingUnits)
        assertEquals(
            "correct-number",
            result.replacementPlan.items.single().mainReplacement?.sourceSpecimenId,
        )
    }

    /** Counts selected degradation as uncovered until healthy sources replace each whole issue. */
    @Test
    fun restoresDegradedCoverageOnlyFromUsableReplacements() {
        val first = specimen(id = "first", damageTypes = setOf("Deg"))
        val second = first.copy(id = "second", number = "2")
        val primary = volume(specimens = listOf(first, second))
        val issues = missingSpecimenOnly.copy(missingSpecimen = false, degradation = true)
        val firstSource =
            volume(
                id = "first-source",
                specimens = listOf(first.copy(id = "first-replacement", damageTypes = emptySet())),
            )
        val secondSource =
            volume(
                id = "second-source",
                specimens =
                    listOf(second.copy(id = "second-replacement", damageTypes = emptySet())),
            )

        val unselected =
            calculator.combine(
                primary,
                sources = emptyList(),
                issues = issues.copy(degradation = false),
                rules = noOptionalMatching,
            )
        val baseline =
            calculator.combine(primary, sources = emptyList(), issues, rules = noOptionalMatching)
        val candidates =
            calculator.evaluateCandidates(
                primary,
                selectedSources = emptyList(),
                candidates = listOf(primary.copy(id = "degraded-source"), firstSource),
                issues,
                rules = noOptionalMatching,
            )
        val replaced =
            calculator.combine(
                primary,
                sources = listOf(firstSource, secondSource),
                issues,
                rules = noOptionalMatching,
            )

        assertEquals(100969, unselected.fillIndex.value)
        assertEquals(0, unselected.requiredUnits)
        assertEquals(969, baseline.primaryFillIndex.value)
        assertEquals(969, baseline.fillIndex.value)
        assertEquals(2, baseline.remainingUnits)
        assertEquals(
            listOf(UnresolvedReplacement("first"), UnresolvedReplacement("second")),
            baseline.replacementPlan.unresolved,
        )
        assertEquals(listOf("first-source", "degraded-source"), candidates.map { it.volumeId })
        assertEquals(listOf(50989, 969), candidates.map { it.dependentFillIndex })
        assertEquals(listOf(1, 0), candidates.map { it.coveredRequiredUnits })
        assertEquals(
            mapOf("first-source" to 50989, "second-source" to 100999),
            replaced.replacementPlan.dependentFillIndexes,
        )
        assertEquals(100999, replaced.fillIndex.value)
        assertEquals(0, replaced.remainingUnits)
        assertEquals(2, replaced.replacementPlan.items.count { it.mainReplacement != null })
        assertTrue(replaced.replacementPlan.unresolved.isEmpty())
        assertTrue(primary.specimens.all { it.numExists && it.damageTypes == setOf("Deg") })
    }

    /**
     * Verifies that prioritized sources can resolve separate pages and produce the projected
     * combined index.
     */
    @Test
    fun combinesPartialPageCoverageAcrossSources() {
        val primary =
            volume(
                specimens =
                    listOf(
                        specimen(
                            pagesCount = 2,
                            missingPages = listOf(1, 2),
                            damageTypes = setOf("ChS"),
                        )
                    )
            )
        val firstSource =
            volume(
                id = "source-1",
                specimens =
                    listOf(
                        specimen(id = "source-specimen-1", pagesCount = 2, missingPages = listOf(2))
                    ),
            )
        val secondSource =
            volume(
                id = "source-2",
                specimens = listOf(specimen(id = "source-specimen-2", pagesCount = 2)),
            )

        val result =
            calculator.evaluateCandidate(
                primary = primary,
                selectedSources = listOf(firstSource),
                candidate = secondSource,
                issues = missingPagesOnly,
                rules = noOptionalMatching,
            )

        assertTrue(result.eligible)
        assertEquals(1, result.coveredRequiredUnits)
        assertEquals(0, result.remainingRequiredUnits)
        assertEquals(100999, result.dependentFillIndex)
    }

    /**
     * Verifies that the projection records each source decision in the same priority order as the
     * snapshot changes.
     */
    @Test
    fun recordsPageReplacementPlanDuringProjection() {
        val primary =
            volume(
                specimens =
                    listOf(
                        specimen(
                            pagesCount = 2,
                            missingPages = listOf(1, 2),
                            damageTypes = setOf("ChS"),
                        )
                    )
            )
        val firstSource =
            volume(
                id = "source-1",
                specimens =
                    listOf(
                        specimen(id = "source-specimen-1", pagesCount = 2, missingPages = listOf(2))
                    ),
            )
        val secondSource =
            volume(
                id = "source-2",
                specimens = listOf(specimen(id = "source-specimen-2", pagesCount = 2)),
            )

        val result =
            calculator.combine(
                primary,
                sources = listOf(firstSource, secondSource),
                issues = missingPagesOnly,
                rules = noOptionalMatching,
            )

        assertEquals(
            listOf(
                ReplacementDecision("source-1", "source-specimen-1", listOf(1)),
                ReplacementDecision("source-2", "source-specimen-2", listOf(2)),
            ),
            result.replacementPlan.items.single().pageReplacements,
        )
        assertNull(result.replacementPlan.items.single().mainReplacement)
        assertEquals(0, result.remainingUnits)
        assertTrue(result.replacementPlan.unresolved.isEmpty())
    }

    /** Verifies that a whole-specimen replacement is recorded separately from page replacements. */
    @Test
    fun recordsWholeReplacementPlan() {
        val primary = volume(specimens = listOf(specimen(numExists = false, numMissing = true)))
        val source = volume(id = "source", specimens = listOf(specimen(id = "source-specimen")))

        val result =
            calculator.combine(
                primary,
                sources = listOf(source),
                issues = missingSpecimenOnly,
                rules = noOptionalMatching,
            )

        assertEquals(
            ReplacementDecision("source", "source-specimen"),
            result.replacementPlan.items.single().mainReplacement,
        )
        assertTrue(result.replacementPlan.items.single().pageReplacements.isEmpty())
        assertEquals(0, result.remainingUnits)
        assertTrue(result.replacementPlan.unresolved.isEmpty())
    }

    /**
     * Verifies that unresolved whole and page requirements are returned explicitly for later
     * template statuses.
     */
    @Test
    fun recordsUnresolvedReplacementUnits() {
        val primary =
            volume(
                specimens =
                    listOf(
                        specimen(
                            numExists = false,
                            numMissing = true,
                            pagesCount = 2,
                            missingPages = listOf(1, 2),
                        )
                    )
            )

        val result =
            calculator.combine(
                primary,
                sources = emptyList(),
                issues = missingSpecimenAndPages,
                rules = noOptionalMatching,
            )

        assertEquals(
            listOf(
                UnresolvedReplacement("specimen"),
                UnresolvedReplacement("specimen", 1),
                UnresolvedReplacement("specimen", 2),
            ),
            result.replacementPlan.unresolved,
        )
    }

    /**
     * Verifies that resolving a baseline whole requirement is counted even when source page defects
     * remain.
     */
    @Test
    fun measuresCoverageAgainstBaselineRequirements() {
        val primary = volume(specimens = listOf(specimen(numExists = false, numMissing = true)))
        val candidate =
            volume(
                id = "source",
                specimens =
                    listOf(
                        specimen(
                            id = "source-specimen",
                            missingPages = listOf(1),
                            damageTypes = setOf("ChS"),
                        )
                    ),
            )

        val result =
            calculator.evaluateCandidate(
                primary = primary,
                selectedSources = emptyList(),
                candidate = candidate,
                issues = missingSpecimenAndPages,
                rules = noOptionalMatching,
            )

        assertEquals(1, result.coveredRequiredUnits)
        assertEquals(1, result.remainingRequiredUnits)
    }

    /**
     * Verifies that selected whole defects cannot supply pages and damaged pages are never
     * tolerated.
     */
    @Test
    fun rejectsUnusablePageSources() {
        val primary = volume(specimens = listOf(specimen(missingPages = listOf(1))))
        val issues =
            missingPagesOnly.copy(illegiblyBound = true, censored = true, degradation = true)
        val defectiveSources =
            listOf(
                specimen(damageTypes = setOf("NS")),
                specimen(damageTypes = setOf("Deg")),
                specimen(damageTypes = setOf("Cz")),
                specimen(damageTypes = setOf("ChS")),
                specimen(damageTypes = setOf("PP")),
                specimen(damagedPages = listOf(1)),
            )

        defectiveSources.forEach { source ->
            val result =
                calculator.evaluateCandidate(
                    primary,
                    selectedSources = emptyList(),
                    candidate = volume(id = "source", specimens = listOf(source)),
                    issues,
                    rules = noOptionalMatching,
                )
            assertEquals(0, result.coveredRequiredUnits, source.toString())
            assertEquals(1, result.remainingRequiredUnits, source.toString())
        }
    }

    /**
     * Verifies independent candidate projections, distinct page counters and retained input
     * warnings.
     */
    @Test
    fun evaluatesCandidatesFromSharedBaselineWithoutLosingWarnings() {
        val primary =
            volume(
                specimens =
                    listOf(specimen(missingPages = listOf(1, 1, 2), damagedPages = listOf(2)))
            )
        val selected =
            volume(
                id = "selected",
                specimens = listOf(specimen(id = "selected-specimen", missingPages = listOf(2, 0))),
            )
        val healthy = volume(id = "a", specimens = listOf(specimen(id = "healthy")))
        val damaged =
            volume(id = "b", specimens = listOf(specimen(id = "damaged", damagedPages = listOf(2))))
        val issues = missingPagesOnly.copy(damagedPages = true)

        val baseline =
            calculator.combine(
                primary,
                sources = listOf(selected),
                issues,
                rules = noOptionalMatching,
            )
        val results =
            calculator.evaluateCandidates(
                primary,
                selectedSources = listOf(selected),
                candidates = listOf(damaged, healthy),
                issues,
                rules = noOptionalMatching,
            )

        assertEquals(2, baseline.requiredUnits)
        assertEquals(1, baseline.remainingUnits)
        assertEquals(listOf("a", "b"), results.map { it.volumeId })
        assertEquals(listOf(1, 0), results.map { it.coveredRequiredUnits })
        assertEquals(listOf(0, 1), results.map { it.remainingRequiredUnits })
        assertEquals(100999, results.first().dependentFillIndex)
        results.forEach { result ->
            assertTrue(
                result.warnings.contains(
                    CalculationWarning(
                        CalculationWarningCode.INVALID_PAGE_NUMBER,
                        "selected-specimen",
                        "0",
                    )
                )
            )
            assertTrue(
                result.warnings.contains(
                    CalculationWarning(CalculationWarningCode.DUPLICATE_PAGE_NUMBER, "specimen")
                )
            )
        }
        assertEquals(listOf(1, 1, 2), primary.specimens.single().missingPages)
    }

    /** Verifies stable natural matching of padded numeric fragments and case differences. */
    @Test
    fun matchesNaturalSpecimenIdentifiers() {
        val matcher = SpecimenMatcher()

        assertTrue(matcher.identifiersEqual(" A-002b ", "a-2B"))
    }

    /**
     * Verifies that attachment identity ignores the normal number and includes attachment names.
     */
    @Test
    fun matchesAttachmentsByAttachmentIdentity() {
        val matcher = SpecimenMatcher()
        val target =
            specimen()
                .copy(
                    isAttachment = true,
                    number = "parent-1",
                    attachmentNumber = "A-02",
                    name = "Supplement",
                )
        val candidate =
            target.copy(id = "candidate", number = "different-parent", attachmentNumber = "a-2")

        assertTrue(matcher.matches(target, candidate))
        assertFalse(
            matcher.matches(
                target,
                candidate.copy(name = "Different supplement"),
            )
        )
    }

    /** Verifies inclusive overlap at the required stored boundaries. */
    @Test
    fun requiresInclusiveDateOverlap() {
        val primary = volume(specimens = listOf(specimen()))
        val candidate =
            volume(id = "source", specimens = listOf(specimen())).copy(dateFrom = primary.dateTo)

        assertTrue(calculator.isEligible(primary, candidate, noOptionalMatching))
        assertFalse(
            calculator.isEligible(
                primary,
                candidate.copy(
                    dateFrom = primary.dateTo.plusDays(1),
                    dateTo = primary.dateTo.plusDays(2),
                ),
                noOptionalMatching,
            )
        )
    }
}

private val missingPagesOnly =
    IssueSelection(
        missingPages = true,
        damagedPages = false,
        illegiblyBound = false,
        missingSpecimen = false,
        censored = false,
        degradation = false,
    )

private val missingSpecimenAndPages = missingPagesOnly.copy(missingSpecimen = true)

private val missingSpecimenOnly =
    IssueSelection(
        missingPages = false,
        damagedPages = false,
        illegiblyBound = false,
        missingSpecimen = true,
        censored = false,
        degradation = false,
    )

private val noOptionalMatching = SpecimenMatchingRules(matchOwner = false)
