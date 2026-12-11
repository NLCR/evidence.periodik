package cz.incad.nkp.inprove.permonikapi.specimen.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record SpecimensOverviewDTO(
        List<SpecimenOverviewDTO> specimens,
        Object publicationDayMax,
        Object publicationDayMin,
        Integer count,
        List<String> owners,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable UUID sortToken,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer nextOffset) {
    public SpecimensOverviewDTO(
            List<SpecimenOverviewDTO> specimens,
            Object publicationDayMax,
            Object publicationDayMin,
            Integer count,
            List<String> owners) {
        this(specimens, publicationDayMax, publicationDayMin, count, owners, null, null);
    }
}
