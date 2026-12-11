package cz.incad.nkp.inprove.permonikexportapi.template

import cz.incad.nkp.inprove.permonikexportapi.core.StoredMutationMark
import cz.incad.nkp.inprove.permonikexportapi.core.StoredVolumeSnapshot
import cz.incad.nkp.inprove.permonikexportapi.core.VolumeCalculationService
import cz.incad.nkp.inprove.permonikexportapi.planning.MutationalEditionFilter
import cz.incad.nkp.inprove.permonikexportapi.planning.PlanningEditionType
import cz.incad.nkp.inprove.permonikexportapi.template.persistence.StoredTemplateRepository
import cz.incad.nkp.inprove.permonikexportapi.template.persistence.toHttpTemplate
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Service

/** Implements the persisted template lifecycle used by the export REST controller. */
@Service
@Primary
class StoredTemplateService(
    private val generation: StoredTemplateGenerationService,
    private val workflow: TemplateWorkflowService,
    private val calculations: VolumeCalculationService,
    private val templates: StoredTemplateRepository,
) : TemplateService {
    /** Returns the active persisted template after requiring complete audit and version data. */
    override fun get(volumeId: String): Template = active(volumeId).toHttpTemplate()

    /** Generates or regenerates a persisted template and maps the saved aggregate to HTTP. */
    override fun generate(volumeId: String, settings: ScanTemplateSettings): Template =
        generation.generate(volumeId, settings).toHttpTemplate()

    /** Saves editable assignments through the shared optimistic-lock workflow. */
    override fun save(volumeId: String, submitted: Template): Template =
        workflow.save(volumeId, submitted).toHttpTemplate()

    /** Applies and persists an atomic state transition through the shared workflow. */
    override fun transition(volumeId: String, transition: TemplateTransition): Template =
        workflow.transition(volumeId, transition).toHttpTemplate()

    /** Rebuilds unlocked assignments from the generation inputs stored in the current aggregate. */
    override fun synchronize(volumeId: String, version: Long): Template =
        generation.synchronize(volumeId, version).toHttpTemplate()

    /** Soft-deletes the active persisted template. */
    override fun delete(volumeId: String) {
        workflow.delete(volumeId)
    }

    /** Lists only variants recorded on existing primary specimens. */
    override fun replacementVariants(volumeId: String): List<ReplacementMutationOptions> =
        calculations
            .existingSpecimens(volumeId)
            .groupBy { it.mutationId }
            .map { (mutationId, specimens) ->
                ReplacementMutationOptions(
                    mutationId,
                    specimens
                        .mapNotNull { it.mutationMark.toEditionFilter() }
                        .distinct()
                        .sortedWith(compareBy({ it.type }, { it.mark })),
                )
            }

    /** Finds real core candidates and maps their server-owned metadata to replacement sources. */
    override fun replacementCandidates(
        volumeId: String,
        query: ReplacementCandidateQuery,
    ): List<ReplacementCandidate> {
        TemplateRules.validateParameters(query.replacementSourcesParameters)
        val selectedIds =
            query.replacementSources
                .sortedBy { it.priority ?: Int.MAX_VALUE }
                .mapNotNull { it.volumeId }
        val candidates =
            calculations.findReplacementCandidatesDetailed(
                primaryVolumeId = volumeId,
                replacementVolumeIds = selectedIds,
                issues = query.issues.toIssueSelection(),
                rules = query.replacementSourcesParameters.toMatchingRules(),
            )
        val nextPriority =
            (query.replacementSources.mapNotNull { it.priority }.maxOrNull() ?: 0) + 1
        return candidates.mapIndexed { index, candidate ->
            ReplacementCandidate(
                source =
                    candidate.volume.toReplacementSource(
                        nextPriority + index,
                        candidate.evaluation.dependentFillIndex,
                    ),
                matchingSpecimens = candidate.matchingSpecimens,
                existingSpecimens = candidate.existingSpecimens,
            )
        }
    }

    /** Calculates the recorded combined fill index for selected sources in their supplied order. */
    override fun fillIndex(volumeId: String, query: FillIndexQuery): Int {
        TemplateRules.validateParameters(query.replacementSourcesParameters)
        return calculations
            .calculate(
                primaryVolumeId = volumeId,
                replacementVolumeIds = query.replacementSourcesIds,
                issues = query.issues.toIssueSelection(),
                rules = query.replacementSourcesParameters.toMatchingRules(),
            )
            .fillIndex
            .value
    }

    /** Loads the active aggregate or reports that the primary volume has no template. */
    private fun active(volumeId: String) =
        templates.findActiveByVolumeId(volumeId) ?: throw TemplateNotFoundException(volumeId)
}

/** Projects the recorded designation to an exact selectable edition, without labels. */
private fun StoredMutationMark.toEditionFilter(): MutationalEditionFilter? =
    when {
        type == "UNMARKED" -> MutationalEditionFilter(type = PlanningEditionType.UNMARKED)
        type == "MARK" && mark.isNullOrEmpty() ->
            MutationalEditionFilter(type = PlanningEditionType.NONE)
        !mark.isNullOrBlank() -> MutationalEditionFilter(mark, PlanningEditionType.valueOf(type))
        else -> null
    }

/** Converts stored core metadata to the server-owned replacement source fields. */
private fun StoredVolumeSnapshot.toReplacementSource(priority: Int, dependentFillIndex: Int) =
    ReplacementSource(
        volumeId = id,
        priority = priority,
        dependentFillIndex = dependentFillIndex,
        signature = signature,
        owner = owner.sigla,
        barcode = barcode,
        mutation = mutationName.cs,
        mutationEdition = mutationMark.mark,
    )
