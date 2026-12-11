package cz.incad.nkp.inprove.permonikapi.specimen;

import static cz.incad.nkp.inprove.permonikapi.specimen.model.SpecimenDefinition.*;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cz.incad.nkp.inprove.permonikapi.AbstractSolrIntegrationTest;
import cz.incad.nkp.inprove.permonikapi.support.SolrFixtureFactory;
import cz.incad.nkp.inprove.permonikapi.support.SolrTestSupport;
import cz.incad.nkp.inprove.permonikapi.support.SpecimenFacetsFactory;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.common.SolrInputDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

class SpecimenIntegrationTest extends AbstractSolrIntegrationTest {

    @Autowired MockMvc mockMvc;

    @Autowired SolrClient solrClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        SolrTestSupport.clearCores(solrClient, SPECIMEN_CORE_NAME);

        // Shared fixture covers 2 visible records + 1 hidden record for filtering checks.
        String metaTitleId = SolrFixtureFactory.LISTING_META_TITLE_ID;
        solrClient.add(
                SPECIMEN_CORE_NAME,
                SolrFixtureFactory.specimenForListing(
                        UUID.randomUUID().toString(),
                        metaTitleId,
                        new Date(System.currentTimeMillis() - 200_000L),
                        "Morning",
                        "A",
                        true));
        solrClient.add(
                SPECIMEN_CORE_NAME,
                SolrFixtureFactory.specimenForListing(
                        UUID.randomUUID().toString(),
                        metaTitleId,
                        new Date(System.currentTimeMillis() - 100_000L),
                        "Evening",
                        "B",
                        true));
        solrClient.add(
                SPECIMEN_CORE_NAME,
                SolrFixtureFactory.specimenForListing(
                        UUID.randomUUID().toString(),
                        metaTitleId,
                        new Date(System.currentTimeMillis()),
                        "Hidden",
                        "C",
                        false));
        solrClient.commit(SPECIMEN_CORE_NAME);
    }

    @Test
    // Verifies list endpoint honors pagination and excludes numMissing-only records.
    void postList_returnsPaginatedOverview() throws Exception {
        String facets = facetsJson(SpecimenFacetsFactory.empty());

        mockMvc.perform(
                        post("/api/specimen/" + SolrFixtureFactory.LISTING_META_TITLE_ID + "/list")
                                .queryParam("offset", "0")
                                .queryParam("rows", "1")
                                .queryParam("facets", facets)
                                .queryParam("view", "TABLE")
                                .header("Accept-Language", "cs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specimens", hasSize(1)))
                .andExpect(jsonPath("$.count", is(2)));
    }

    @Test
    void postList_keepsBatchBoundariesStableForTheSameDateAndEdition() throws Exception {
        String titleId = SolrFixtureFactory.LISTING_META_TITLE_ID;
        String firstId = "00000000-0000-4000-8000-000000000001";
        String secondId = "00000000-0000-4000-8000-000000000002";
        Date date = new Date(0);
        solrClient.add(
                SPECIMEN_CORE_NAME,
                SolrFixtureFactory.specimenForListing(
                        secondId, titleId, date, "Morning", "A", true));
        solrClient.add(
                SPECIMEN_CORE_NAME,
                SolrFixtureFactory.specimenForListing(
                        firstId, titleId, date, "Morning", "A", true));
        solrClient.commit(SPECIMEN_CORE_NAME);

        String groupKey = null;
        for (int offset = 0; offset < 2; offset++) {
            var result =
                    mockMvc.perform(
                                    post("/api/specimen/" + titleId + "/list")
                                            .queryParam("offset", String.valueOf(offset))
                                            .queryParam("rows", "1")
                                            .queryParam(
                                                    "facets",
                                                    facetsJson(SpecimenFacetsFactory.empty()))
                                            .queryParam("view", "TABLE"))
                            .andExpect(status().isOk())
                            .andExpect(
                                    jsonPath(
                                            "$.specimens[0].id",
                                            is(offset == 0 ? firstId : secondId)))
                            .andExpect(jsonPath("$.specimens[0].groupKey").isNotEmpty())
                            .andExpect(jsonPath("$.count", is(4)));
            if (offset == 0) {
                groupKey =
                        objectMapper
                                .readTree(result.andReturn().getResponse().getContentAsString())
                                .path("specimens")
                                .path(0)
                                .path("groupKey")
                                .asString();
            } else {
                result.andExpect(jsonPath("$.specimens[0].groupKey", is(groupKey)));
            }
        }
    }

    @Test
    void postList_sortsWholeGroupsByMinimumLibraryBarcodeThenPages() throws Exception {
        String titleId = UUID.randomUUID().toString();
        solrClient.add(
                SPECIMEN_CORE_NAME,
                List.of(
                        sortedSpecimen(titleId, "Mixed", 8, "owner-a", "900", 100),
                        sortedSpecimen(titleId, "Mixed", 8, "owner-a", "100", 100),
                        sortedSpecimen(titleId, "Mixed", 8, "owner-b", "001", 100),
                        sortedSpecimen(titleId, "Larger", 12, "owner-a", "200", 200),
                        sortedSpecimen(titleId, "Smaller", 6, "owner-a", "200", 200),
                        sortedSpecimen(titleId, "No matching library", 99, "owner-b", "001", 0)));
        solrClient.commit(SPECIMEN_CORE_NAME);

        for (String direction : List.of("asc", "desc")) {
            String order =
                    """
                    [{"field":"barCode","ownerId":"owner-a","direction":"%s"},{"field":"pagesCount","direction":"desc"}]
                    """
                            .formatted(direction);
            var expected =
                    direction.equals("asc")
                            ? List.of("Mixed", "Larger", "Smaller", "No matching library")
                            : List.of("Larger", "Smaller", "Mixed", "No matching library");
            String token = null;
            for (int page = 0; page < expected.size(); page++) {
                var name = expected.get(page);
                var request =
                        post("/api/specimen/" + titleId + "/list")
                                .queryParam("offset", String.valueOf(page))
                                .queryParam("rows", "1")
                                .queryParam("facets", facetsJson(SpecimenFacetsFactory.empty()))
                                .queryParam("view", "TABLE")
                                .queryParam("sorting", order);
                if (token != null) {
                    request.queryParam("sortToken", token);
                }
                var result =
                        mockMvc.perform(request)
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.count", is(6)))
                                .andExpect(jsonPath("$.specimens[0].name", is(name)));
                if (name.equals("Mixed")) {
                    var specimens =
                            objectMapper
                                    .readTree(result.andReturn().getResponse().getContentAsString())
                                    .path("specimens");
                    var groupKey = specimens.path(0).path("groupKey").asString();
                    result.andExpect(jsonPath("$.specimens[0].groupKey").isNotEmpty())
                            .andExpect(
                                    jsonPath(
                                            "$.specimens[*].groupKey",
                                            containsInAnyOrder(groupKey, groupKey, groupKey)))
                            .andExpect(
                                    jsonPath(
                                            "$.specimens[*].barCode",
                                            containsInAnyOrder("100", "900", "001")));
                } else {
                    result.andExpect(jsonPath("$.specimens", hasSize(1)));
                }
                if (page + 1 == expected.size()) {
                    result.andExpect(jsonPath("$.nextOffset").doesNotExist());
                } else {
                    result.andExpect(jsonPath("$.nextOffset", is(page + 1)));
                }
                token =
                        objectMapper
                                .readTree(result.andReturn().getResponse().getContentAsString())
                                .get("sortToken")
                                .asString();
            }
            mockMvc.perform(
                            post("/api/specimen/" + titleId + "/list")
                                    .queryParam("offset", "1")
                                    .queryParam("rows", "1")
                                    .queryParam("view", "TABLE")
                                    .queryParam(
                                            "facets",
                                            facetsJson(
                                                    SpecimenFacetsFactory.withNames(
                                                            "Different search")))
                                    .queryParam("sorting", order)
                                    .queryParam("sortToken", token))
                    .andExpect(status().isGone());
        }
    }

    @Test
    void postList_rejectsUnknownSortColumnBeforeQuerying() throws Exception {
        mockMvc.perform(
                        post("/api/specimen/" + SolrFixtureFactory.LISTING_META_TITLE_ID + "/list")
                                .queryParam("offset", "0")
                                .queryParam("rows", "1")
                                .queryParam("view", "TABLE")
                                .queryParam("facets", facetsJson(SpecimenFacetsFactory.empty()))
                                .queryParam(
                                        "sorting",
                                        "[{\"field\":\"unknown\",\"direction\":\"asc\"}]"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void postList_usesStoredSolrCollationAndNaturalNumberKeys() throws Exception {
        String titleId = UUID.randomUUID().toString();
        var ten = sortedSpecimen(titleId, "Hrad", 8, "owner-a", "010", 0);
        ten.setField(NUMBER_FIELD, "10");
        ten.setField(NUMBER_SORT_KEY_FIELD, SpecimenNaturalSortKey.from("10"));
        var two = sortedSpecimen(titleId, "Hrad", 8, "owner-a", "002", 0);
        two.setField(NUMBER_FIELD, "2");
        two.setField(NUMBER_SORT_KEY_FIELD, SpecimenNaturalSortKey.from("2"));
        var czechCh = sortedSpecimen(titleId, "Chata", 8, "owner-a", "001", 0);
        czechCh.setField(NUMBER_FIELD, "1");
        czechCh.setField(NUMBER_SORT_KEY_FIELD, SpecimenNaturalSortKey.from("1"));
        solrClient.add(SPECIMEN_CORE_NAME, List.of(ten, two, czechCh));
        solrClient.commit(SPECIMEN_CORE_NAME);

        mockMvc.perform(
                        post("/api/specimen/" + titleId + "/list")
                                .queryParam("offset", "0")
                                .queryParam("rows", "10")
                                .queryParam("view", "TABLE")
                                .queryParam("facets", facetsJson(SpecimenFacetsFactory.empty()))
                                .queryParam(
                                        "sorting",
                                        """
                                        [{"field":"name","direction":"asc"},{"field":"number","direction":"asc"}]
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specimens[0].number", is("2")))
                .andExpect(jsonPath("$.specimens[1].number", is("10")))
                .andExpect(jsonPath("$.specimens[2].name", is("Chata")));
    }

    private SolrInputDocument sortedSpecimen(
            String titleId, String name, int pages, String owner, String barcode, long date) {
        var specimen =
                SolrFixtureFactory.specimenForListing(
                        UUID.randomUUID().toString(), titleId, new Date(date), name, "", true);
        specimen.setField(PAGES_COUNT_FIELD, pages);
        specimen.setField(OWNER_ID_FIELD, owner);
        specimen.setField(VOLUME_ID_FIELD, UUID.randomUUID().toString());
        specimen.setField(BAR_CODE_FIELD, barcode);
        return specimen;
    }

    @Test
    // Verifies facets endpoint returns aggregated facet buckets from current result set.
    void postListFacets_returnsFacetCounts() throws Exception {
        String facets = facetsJson(SpecimenFacetsFactory.empty());

        mockMvc.perform(
                        post("/api/specimen/"
                                        + SolrFixtureFactory.LISTING_META_TITLE_ID
                                        + "/list/facets")
                                .queryParam("facets", facets)
                                .queryParam("view", "TABLE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names", hasSize(2)))
                .andExpect(jsonPath("$.subNames", hasSize(2)));
    }

    @Test
    // Verifies selected name facet narrows list results to matching specimens.
    void postList_withNameFacet_filtersResults() throws Exception {
        String facets = facetsJson(SpecimenFacetsFactory.withNames("Morning"));

        mockMvc.perform(
                        post("/api/specimen/" + SolrFixtureFactory.LISTING_META_TITLE_ID + "/list")
                                .queryParam("offset", "0")
                                .queryParam("rows", "10")
                                .queryParam("facets", facets)
                                .queryParam("view", "TABLE")
                                .header("Accept-Language", "cs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specimens", hasSize(1)))
                .andExpect(jsonPath("$.specimens[0].name", is("Morning")));
    }

    private String facetsJson(SpecimenFacets specimenFacets) {
        return objectMapper.writeValueAsString(specimenFacets);
    }
}
