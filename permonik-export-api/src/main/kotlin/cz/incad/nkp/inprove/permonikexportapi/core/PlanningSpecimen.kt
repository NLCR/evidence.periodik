package cz.incad.nkp.inprove.permonikexportapi.core

import cz.incad.nkp.inprove.permonikexportapi.calculation.FillIndexSpecimen
import cz.incad.nkp.inprove.permonikexportapi.calculation.MutationMarkSnapshot

/** The recorded specimen fields needed for planning, not the source snapshot used in templates. */
internal data class PlanningSpecimen(
    override val id: String,
    override val numExists: Boolean,
    override val numMissing: Boolean,
    override val pagesCount: Int,
    override val missingPages: List<Int>,
    override val damagedPages: List<Int>,
    override val damageTypes: Set<String>,
    val mutationId: String,
    val mutationMark: MutationMarkSnapshot,
) : FillIndexSpecimen
