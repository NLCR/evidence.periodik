package cz.incad.nkp.inprove.permonikexportapi.template

import cz.incad.nkp.inprove.permonikexportapi.calculation.CombinedVolume
import cz.incad.nkp.inprove.permonikexportapi.calculation.ReplacementDecision
import cz.incad.nkp.inprove.permonikexportapi.calculation.ReplacementPlanItem
import cz.incad.nkp.inprove.permonikexportapi.calculation.UnresolvedReplacement
import cz.incad.nkp.inprove.permonikexportapi.core.StoredMutationMark
import cz.incad.nkp.inprove.permonikexportapi.core.StoredPeriodicityItem
import cz.incad.nkp.inprove.permonikexportapi.core.StoredSpecimenSnapshot
import cz.incad.nkp.inprove.permonikexportapi.core.StoredVolumeSnapshot
import cz.incad.nkp.inprove.permonikexportapi.template.persistence.TemplateContent
import org.springframework.stereotype.Component

/** Builds persisted template content from stored source snapshots and one calculation result. */
@Component
class TemplateGenerator {
    /**
     * Creates server-owned template content without inventing missing specimens or source metadata.
     */
    fun generate(
        primary: StoredVolumeSnapshot,
        sources: List<StoredVolumeSnapshot>,
        calculation: CombinedVolume,
        settings: ScanTemplateSettings,
        scopeIds: Set<String>? = null,
    ): TemplateContent {
        val selectedIds = scopeIds ?: calculation.snapshot.specimens.mapTo(mutableSetOf()) { it.id }
        val sourceById = sources.associateBy(StoredVolumeSnapshot::id)
        val selectedSources =
            settings.replacementSources
                .sortedBy { it.priority ?: Int.MAX_VALUE }
                .map { source ->
                    sourceById[source.volumeId]?.let {
                        source.withStoredMetadata(
                            it,
                            calculation.replacementPlan.dependentFillIndexes[it.id],
                        )
                    } ?: source
                }
        val replacementSourceById =
            selectedSources
                .mapNotNull { source ->
                    source.volumeId?.let { it to source }
                }
                .toMap()
        val sourceSpecimensByVolume = sources.associate { source ->
            source.id to source.specimens.associateBy { it.id }
        }
        val plans =
            calculation.replacementPlan.items.associateBy(ReplacementPlanItem::targetSpecimenId)
        val unresolved =
            calculation.replacementPlan.unresolved.groupBy(UnresolvedReplacement::targetSpecimenId)

        return TemplateContent(
            primaryVolume = primary.toTemplateVolume(),
            primaryOwnerSigla = primary.owner.sigla,
            replacementSourcesParameters = settings.replacementSourcesParameters,
            primaryVolumeFillIndex = calculation.primaryFillIndex.value,
            combinedFillIndex = calculation.fillIndex.value,
            issues = settings.issues,
            replacementSources = selectedSources,
            items =
                primary.specimens
                    .filter { it.id in selectedIds && (it.numExists || it.numMissing) }
                    .sortedWith(compareSpecimenOrder)
                    .map {
                        it.toTemplateItem(
                            plan = plans[it.id],
                            unresolved = unresolved[it.id].orEmpty(),
                            sourceById = replacementSourceById,
                            sourceSpecimensByVolume,
                        )
                    },
        )
    }

    /**
     * Converts one stored specimen and its calculated decisions into the frontend template item.
     */
    private fun StoredSpecimenSnapshot.toTemplateItem(
        plan: ReplacementPlanItem?,
        unresolved: List<UnresolvedReplacement>,
        sourceById: Map<String, ReplacementSource>,
        sourceSpecimensByVolume: Map<String, Map<String, StoredSpecimenSnapshot>>,
    ): TemplateItem {
        val unresolvedWhole = unresolved.any { it.page == null }
        val mainReplacement =
            plan?.mainReplacement?.let { decision ->
                MainReplacement(
                    volume = sourceById.getValue(decision.sourceVolumeId),
                    status = ReplacementStatus.ASSIGNED,
                    sourceSpecimen = decision.toSourceSpecimen(sourceSpecimensByVolume),
                )
            }
                ?: if (unresolvedWhole) {
                    MainReplacement(ReplacementSource(), emptyList(), ReplacementStatus.UNRESOLVED)
                } else {
                    null
                }
        val pageReplacements =
            buildList<Replacement> {
                    plan?.pageReplacements?.forEach { decision ->
                        add(
                            Replacement(
                                volume = sourceById.getValue(decision.sourceVolumeId),
                                pages = decision.pages,
                                status = ReplacementStatus.ASSIGNED,
                                locked = false,
                                visible = false,
                                sourceSpecimen = decision.toSourceSpecimen(sourceSpecimensByVolume),
                            )
                        )
                    }
                    unresolved
                        .filter { it.page != null }
                        .mapNotNullTo(this) {
                            it.page?.let { page ->
                                Replacement(
                                    volume = ReplacementSource(),
                                    pages = listOf(page),
                                    status = ReplacementStatus.UNRESOLVED,
                                    locked = false,
                                    visible = false,
                                )
                            }
                        }
                }
                .sortedWith(compareReplacementOrder)

        return TemplateItem(
            specimen = toTemplateSpecimen(),
            mainScan =
                mainReplacement?.let {
                    ReplacementMainScan(locked = false, visible = false, replacement = it)
                } ?: PrimaryMainScan(locked = false, visible = false),
            pageReplacements = pageReplacements,
            note = note,
        )
    }

    /** Captures the actual source issue selected by the calculation, not its volume designation. */
    private fun ReplacementDecision.toSourceSpecimen(
        specimens: Map<String, Map<String, StoredSpecimenSnapshot>>
    ): TemplateSpecimen =
        specimens.getValue(sourceVolumeId).getValue(sourceSpecimenId).toTemplateSpecimen()

    /**
     * Uses source metadata from core while retaining the selected source priority and dependent
     * index.
     */
    private fun ReplacementSource.withStoredMetadata(
        source: StoredVolumeSnapshot,
        dependentFillIndex: Int?,
    ): ReplacementSource =
        copy(
            signature = source.signature,
            owner = source.owner.sigla,
            barcode = source.barcode,
            mutation = source.mutationName.cs,
            mutationEdition = source.mutationMark.mark,
            dependentFillIndex = dependentFillIndex,
        )

    /** Converts stored source volume metadata to the direct frontend volume model. */
    private fun StoredVolumeSnapshot.toTemplateVolume() =
        Volume(
            id = id,
            barCode = barcode,
            dateFrom = dateFrom.toString(),
            dateTo = dateTo.toString(),
            metaTitleId = metaTitleId,
            metaTitleName = metaTitleName,
            subName = subName,
            mutationId = mutationId,
            mutationName = mutationName.cs,
            periodicity = periodicity.map { it.toTemplatePeriodicity() },
            firstNumber = firstNumber,
            lastNumber = lastNumber,
            note = note,
            attachmentsSort = VolumeAttachmentsSort.valueOf(attachmentsSort),
            signature = signature,
            ownerId = owner.id,
            ownerName = owner.name,
            year = year,
            mutationMark = mutationMark.toTemplateMark(),
            created = created.toString(),
            createdBy = createdBy,
            updated = updated?.toString(),
            updatedBy = updatedBy,
        )

    /** Converts one stored periodicity item without changing false, zero, or empty values. */
    private fun StoredPeriodicityItem.toTemplatePeriodicity() =
        VolumePeriodicity(
            numExists = numExists,
            isAttachment = isAttachment,
            editionId = editionId,
            day = VolumePeriodicityDay.fromValue(day),
            pagesCount = pagesCount,
            name = name,
            subName = subName,
        )

    /** Converts a stored mutation mark while preserving its explicit type and optional text. */
    private fun StoredMutationMark.toTemplateMark() =
        MutationMark(
            mark = mark,
            type = MutationMarkType.valueOf(type),
            description = description,
        )

    /** Converts stored specimen identity and recorded existence flags for the FE contract. */
    private fun StoredSpecimenSnapshot.toTemplateSpecimen() =
        TemplateSpecimen(
            id = id,
            number = number,
            attachmentNumber = attachmentNumber,
            name = name,
            publicationDate = publicationDate.toString(),
            mutationMark = mutationMark.toTemplateMark(),
            isAttachment = isAttachment,
            numExists = numExists,
            numMissing = numMissing,
            mutationId = mutationId,
        )
}

/** Keeps generated template items in the chronological order used by the export workflow. */
private val compareSpecimenOrder =
    compareBy<StoredSpecimenSnapshot> { it.publicationDate }
        .thenBy { it.isAttachment }
        .thenBy { it.number ?: "" }
        .thenBy { it.attachmentNumber ?: "" }
        .thenBy { it.id }

/** Groups page replacement rows by the configured replacement source priority. */
private val compareReplacementOrder =
    compareBy<Replacement> { it.volume.priority ?: Int.MAX_VALUE }
        .thenBy { it.pages.firstOrNull() ?: Int.MAX_VALUE }
