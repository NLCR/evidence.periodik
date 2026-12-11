package cz.incad.nkp.inprove.permonikapi.edition;

import cz.incad.nkp.inprove.permonikapi.common.LanguageResolver;
import cz.incad.nkp.inprove.permonikapi.edition.model.EditionDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.apache.solr.client.solrj.SolrServerException;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Edition API", description = "API for managing editions")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/edition")
public class EditionController {

    private final EditionService editionService;

    @Operation(summary = "Lists all editions")
    @GetMapping("/list/all")
    public List<EditionDTO> getEditions(
            @RequestHeader(value = "Accept-Language", required = false) String acceptLanguage)
            throws SolrServerException, IOException {
        return editionService.getEditions(LanguageResolver.resolve(acceptLanguage));
    }

    @Operation(summary = "Updates existing edition")
    @PutMapping("/{id}")
    public void updateEdition(@PathVariable String id, @RequestBody EditionDTO edition)
            throws SolrServerException, IOException {
        editionService.updateEdition(id, edition);
    }

    @Operation(summary = "Creates new edition")
    @PostMapping
    public void createEdition(@RequestBody EditionDTO edition)
            throws SolrServerException, IOException {
        editionService.createEdition(edition);
    }
}
