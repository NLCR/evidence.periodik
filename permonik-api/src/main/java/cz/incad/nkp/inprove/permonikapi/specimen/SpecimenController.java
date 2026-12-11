package cz.incad.nkp.inprove.permonikapi.specimen;

import cz.incad.nkp.inprove.permonikapi.common.LanguageResolver;
import cz.incad.nkp.inprove.permonikapi.specimen.dto.FacetsDTO;
import cz.incad.nkp.inprove.permonikapi.specimen.dto.NamesDTO;
import cz.incad.nkp.inprove.permonikapi.specimen.dto.SpecimensOverviewDTO;
import cz.incad.nkp.inprove.permonikapi.specimen.enums.SpecimenTableViewEnum;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.apache.solr.client.solrj.SolrServerException;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Specimen API", description = "API for managing specimens")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/specimen")
public class SpecimenController {

    private final SpecimenService specimenService;

    @Operation(summary = "Gets searched specimens for result table")
    @PostMapping("/{id}/list")
    public SpecimensOverviewDTO getSpecimensOverview(
            @PathVariable String id,
            @RequestParam Integer offset,
            @RequestParam Integer rows,
            @RequestParam String facets,
            @RequestParam SpecimenTableViewEnum view,
            @RequestParam(required = false) String sorting,
            @RequestParam(required = false) UUID sortToken,
            @RequestHeader(value = "Accept-Language", required = false) String acceptLanguage)
            throws IOException, SolrServerException {
        return specimenService.getSpecimensOverview(
                id,
                offset,
                rows,
                facets,
                view,
                LanguageResolver.resolve(acceptLanguage),
                sorting,
                sortToken);
    }

    @Operation(summary = "Gets facets for searched specimens")
    @PostMapping("{id}/list/facets")
    public FacetsDTO getSpecimensFacets(
            @PathVariable String id,
            @RequestParam String facets,
            @RequestParam SpecimenTableViewEnum view)
            throws IOException, SolrServerException {
        return specimenService.getSpecimensFacets(id, facets, view);
    }

    @Operation(summary = "Gets start date for calendar view")
    @GetMapping("{id}/start-date")
    public Object getSpecimensStartDate(@PathVariable String id)
            throws SolrServerException, IOException {
        return specimenService.getSpecimensStartDate(id);
    }

    @Operation(summary = "Gets names and sub-names from existing specimens")
    @GetMapping("names")
    public NamesDTO getSpecimenNamesAndSubNames() throws SolrServerException, IOException {
        return specimenService.getSpecimenNamesAndSubNames();
    }

    @Operation(summary = "Deletes existing specimen by id")
    @DeleteMapping("{id}")
    public void deleteSpecimenById(@PathVariable String id)
            throws SolrServerException, IOException {
        specimenService.deleteSpecimenById(id);
    }
}
