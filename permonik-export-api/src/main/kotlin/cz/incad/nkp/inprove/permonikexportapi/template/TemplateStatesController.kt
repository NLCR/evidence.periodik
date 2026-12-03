package cz.incad.nkp.inprove.permonikexportapi.template

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import cz.incad.nkp.inprove.permonikexportapi.template.persistence.StoredTemplateRepository
import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import java.util.UUID
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/export/template-states")
class TemplateStatesController(private val templates: StoredTemplateRepository) {
    data class Request(
        @JsonSetter(contentNulls = Nulls.FAIL)
        @field:Size(min = 1, max = 10_000)
        val volumeIds: List<UUID>
    )

    /** Returns active template states keyed by primary volume ID, omitting volumes without one. */
    @PostMapping
    fun getStates(@Valid @RequestBody request: Request): Map<String, TemplateState> =
        templates.findActiveStates(request.volumeIds.distinct().map(UUID::toString)).associate {
            it.primaryVolumeId to it.state
        }
}
