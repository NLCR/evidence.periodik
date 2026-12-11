package cz.incad.nkp.inprove.permonikapi.volume;

import static cz.incad.nkp.inprove.permonikapi.specimen.model.SpecimenDefinition.SPECIMEN_CORE_NAME;
import static cz.incad.nkp.inprove.permonikapi.specimen.model.SpecimenDefinition.VOLUME_ID_FIELD;
import static cz.incad.nkp.inprove.permonikapi.volume.model.VolumeDefinition.*;
import static org.assertj.core.api.Assertions.assertThat;

import cz.incad.nkp.inprove.permonikapi.AbstractSolrIntegrationTest;
import cz.incad.nkp.inprove.permonikapi.common.ReferenceDataService;
import cz.incad.nkp.inprove.permonikapi.common.ReferenceDataService.EditionCount;
import cz.incad.nkp.inprove.permonikapi.common.ReferenceDataService.MutationCount;
import cz.incad.nkp.inprove.permonikapi.common.ReferenceDataService.PlanningFilters;
import cz.incad.nkp.inprove.permonikapi.mutation.dto.MutationNameDTO;
import cz.incad.nkp.inprove.permonikapi.support.SolrFixtureFactory;
import cz.incad.nkp.inprove.permonikapi.support.SolrTestSupport;
import cz.incad.nkp.inprove.permonikapi.volume.model.Volume;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.common.SolrInputDocument;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PlanningFacetsIntegrationTest extends AbstractSolrIntegrationTest {
    @Autowired SolrClient solr;
    @Autowired ReferenceDataService references;

    @Test
    void countsDistinctVolumesUnderTheOppositeFacetSelection() throws Exception {
        SolrTestSupport.clearCores(solr, VOLUME_CORE_NAME, SPECIMEN_CORE_NAME);
        var deleted = volume("title");
        deleted.setField("deleted", "2026-01-01T00:00:00Z");
        var volumes = new ArrayList<SolrInputDocument>();
        for (int i = 0; i < 10; i++) {
            volumes.add(volume("title"));
        }
        var otherTitle = volume("other");
        volumes.add(otherTitle);
        volumes.add(deleted);
        solr.add(VOLUME_CORE_NAME, volumes);
        solr.commit(VOLUME_CORE_NAME);
        var missing = specimen(volumes.get(1), "a", "MARK", "***");
        missing.setField("num_exists", false);
        missing.setField("num_missing", true);
        var removed = specimen(volumes.get(1), "a", "MARK", "***");
        removed.setField("deleted", "2026-01-01T00:00:00Z");
        solr.add(
                SPECIMEN_CORE_NAME,
                List.of(
                        specimen(volumes.get(0), "a", "MARK", "***"),
                        specimen(volumes.get(0), "a", "MARK", "***"),
                        specimen(volumes.get(1), "a", "MARK", "x"),
                        specimen(volumes.get(1), "b", "MARK", "***"),
                        specimen(volumes.get(2), "a", "MARK", "1"),
                        specimen(volumes.get(3), "a", "NUMBER", "1"),
                        specimen(volumes.get(4), "a", "UNMARKED", null),
                        specimen(volumes.get(5), "a", "UNMARKED", ""),
                        specimen(volumes.get(6), "a", "MARK", null),
                        specimen(volumes.get(7), "a", "MARK", ""),
                        specimen(volumes.get(8), "b", "MARK", "***"),
                        specimen(otherTitle, "a", "MARK", "***"),
                        specimen(deleted, "a", "MARK", "***"),
                        missing,
                        removed));
        solr.commit(SPECIMEN_CORE_NAME);

        var filters = new PlanningFilters("title", 1950, 1951, "a", "***", "MARK");
        var facets = references.queryPlanningFacets(filters);
        assertThat(facets.mutations())
                .containsExactly(mutationCount("a", 1), mutationCount("b", 2));
        assertThat(facets.editions())
                .containsExactlyInAnyOrder(
                        new EditionCount("MARK", "***", 1),
                        new EditionCount("MARK", "x", 1),
                        new EditionCount("MARK", "1", 1),
                        new EditionCount("NUMBER", "1", 1),
                        new EditionCount("UNMARKED", null, 2),
                        new EditionCount("NONE", null, 2));
        var matching = references.searchPlanningVolumes(filters, 100, "").volumes();
        assertThat(matching)
                .singleElement()
                .satisfies(volume -> assertThat(volume.getId()).isEqualTo(id(volumes.getFirst())));
        var primary = references.resolveVolume(id(volumes.get(9)));
        assertThat(
                        references
                                .searchReplacementVolumes(
                                        primary, false, "a", "***", "MARK", 100, "")
                                .volumes())
                .singleElement()
                .satisfies(volume -> assertThat(volume.getId()).isEqualTo(id(volumes.getFirst())));

        var unmarked = new PlanningFilters("title", 1951, 1951, null, null, "UNMARKED");
        assertThat(references.queryPlanningFacets(unmarked).mutations())
                .containsExactly(mutationCount("a", 2));
        assertThat(references.searchPlanningVolumes(unmarked, 100, "").volumes())
                .extracting(Volume::getId)
                .containsExactlyInAnyOrder(id(volumes.get(4)), id(volumes.get(5)));

        var noEdition = new PlanningFilters("title", 1951, 1951, null, null, "NONE");
        assertThat(references.queryPlanningFacets(noEdition).mutations())
                .containsExactly(mutationCount("a", 2));
        assertThat(references.searchPlanningVolumes(noEdition, 100, "").volumes())
                .extracting(Volume::getId)
                .containsExactlyInAnyOrder(id(volumes.get(6)), id(volumes.get(7)));

        var empty =
                references.queryPlanningFacets(
                        new PlanningFilters("title", 1952, 1952, null, null, null));
        assertThat(empty.mutations()).isEmpty();
        assertThat(empty.editions()).isEmpty();
    }

    private MutationCount mutationCount(String id, long count) {
        return new MutationCount(
                id, new MutationNameDTO("CS " + id, "SK " + id, "EN " + id), count);
    }

    private SolrInputDocument volume(String title) {
        var doc = SolrFixtureFactory.volumeForMetaTitle(UUID.randomUUID().toString(), title, title);
        doc.setField(DATE_FROM_FIELD, "1950-03-01T00:00:00Z");
        doc.setField(DATE_TO_FIELD, "1951-06-01T00:00:00Z");
        doc.setField(MUTATION_MARK_TYPE_FIELD, "MARK");
        doc.setField(MUTATION_MARK_FIELD, "header");
        return doc;
    }

    private SolrInputDocument specimen(
            SolrInputDocument volume, String mutation, String type, String mark) {
        var doc =
                SolrFixtureFactory.specimenForMutation(
                        UUID.randomUUID().toString(),
                        mutation,
                        "CS " + mutation,
                        "SK " + mutation,
                        "EN " + mutation);
        doc.setField(VOLUME_ID_FIELD, id(volume));
        doc.setField(MUTATION_MARK_TYPE_FIELD, type);
        doc.setField(MUTATION_MARK_FIELD, mark);
        return doc;
    }

    private String id(SolrInputDocument volume) {
        return (String) volume.getFieldValue(ID_FIELD);
    }
}
