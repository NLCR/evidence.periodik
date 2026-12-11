package cz.incad.nkp.inprove.permonikapi.specimen;

import cz.incad.nkp.inprove.permonikapi.specimen.dto.SpecimenStateDTO;
import cz.incad.nkp.inprove.permonikapi.specimen.model.SpecimenDefinition;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import lombok.*;
import org.apache.solr.client.solrj.util.ClientUtils;

@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@ToString
@Setter
@Getter
public class SpecimenFacets implements SpecimenDefinition {

    private Date dateStart;
    private Date dateEnd;
    private String calendarDateStart;
    private String calendarDateEnd;
    private List<String> names;
    private List<String> subNames;
    private List<String> mutationIds;
    private List<String> editionIds;
    private List<String> mutationMarks;
    private List<String> ownerIds;
    private List<String> damageTypes;
    private String barCode;
    private List<SpecimenStateDTO> specimenStates;

    private String doUUIDListCollection(List<String> facetList, String field) {
        return facetList.stream()
                .map(facet -> field + ":\"" + ClientUtils.escapeQueryChars(facet) + "\"")
                .collect(Collectors.joining(" AND "));
    }

    private String doTextListCollection(
            List<String> namesList, String field, Boolean valueCanBeNull) {
        return namesList.stream()
                .map(text ->
                        text.isEmpty()
                                ? valueCanBeNull ? "-" + field + ":[* TO *]" : field + ":\"\""
                                : field + ":\"" + ClientUtils.escapeQueryChars(text) + "\"")
                .collect(Collectors.joining(" AND "));
    }

    String getNamesQueryString() {
        return doTextListCollection(names, NAME_FIELD, false);
    }

    String getSubNamesQueryString() {
        return doTextListCollection(subNames, SUB_NAME_FIELD, false);
    }

    String getMutationsQueryString() {
        return doUUIDListCollection(mutationIds, MUTATION_ID_FIELD);
    }

    String getEditionsQueryString() {
        return doUUIDListCollection(editionIds, EDITION_ID_FIELD);
    }

    String getMutationMarkQueryString() {
        return doTextListCollection(mutationMarks, MUTATION_MARK_FIELD, true);
    }

    String getOwnersQueryString() {
        return doUUIDListCollection(ownerIds, OWNER_ID_FIELD);
    }

    String getDamageTypesQueryString() {
        return doUUIDListCollection(damageTypes, DAMAGE_TYPES_FIELD);
    }

    String getBarCodeQueryString() {
        return BAR_CODE_FIELD + ":*" + ClientUtils.escapeQueryChars(barCode) + "*";
    }

    String getSpecimenStatesQueryString() {
        List<String> clauses = new ArrayList<>();

        for (SpecimenStateDTO state : specimenStates) {
            if (Boolean.TRUE.equals(state.active())) {
                switch (state.id()) {
                    case NUM_EXISTS -> clauses.add(NUM_EXISTS_FIELD + ":true");
                    case NUM_MISSING -> clauses.add(NUM_MISSING_FIELD + ":true");
                }
            }
        }

        //        if (clauses.isEmpty()) {
        //            return NUM_EXISTS_FIELD + ":true";
        //        }

        return String.join(" OR ", clauses);
    }
}
