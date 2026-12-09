package cz.incad.nkp.inprove.permonikexportapi.template.persistence

import cz.incad.nkp.inprove.permonikexportapi.template.TemplateState
import java.util.UUID
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.repository.CrudRepository

data class ActiveTemplateState(val primaryVolumeId: String, val state: TemplateState)

interface StoredTemplateRepository : CrudRepository<StoredTemplate, UUID> {
    /** Reads only the states of active templates for the requested primary volumes. */
    @Query(
        """
        SELECT primary_volume_id, state FROM export_template
        WHERE deleted_date IS NULL AND primary_volume_id IN (:volumeIds)
        """
    )
    fun findActiveStates(volumeIds: List<String>): List<ActiveTemplateState>

    /**
     * Returns only the active template; historical soft-deleted records remain stored but are not
     * selected.
     */
    @Query(
        "SELECT * FROM export_template WHERE primary_volume_id = :volumeId AND deleted_date IS NULL"
    )
    fun findActiveByVolumeId(volumeId: String): StoredTemplate?

    /**
     * Returns only an active finalized template whose persisted primary volume has the requested
     * barcode.
     */
    @Query(
        """
        SELECT * FROM export_template
        WHERE deleted_date IS NULL
          AND state = 'FINALIZED'
          AND content #>> '{primaryVolume,barCode}' = :barcode
    """
    )
    fun findActiveFinalizedByBarcode(barcode: String): StoredTemplate?
}
