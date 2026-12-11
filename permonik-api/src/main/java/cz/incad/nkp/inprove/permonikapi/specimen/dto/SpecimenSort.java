package cz.incad.nkp.inprove.permonikapi.specimen.dto;

import org.jspecify.annotations.Nullable;

/** A server-allowlisted column and direction; only library columns carry an owner ID. */
public record SpecimenSort(Field field, Direction direction, @Nullable String ownerId) {
    public enum Field {
        publicationDate,
        name,
        editionId,
        mutationId,
        mutationMark,
        number,
        pagesCount,
        barCode
    }

    public enum Direction {
        asc,
        desc
    }
}
