package cz.incad.nkp.inprove.permonikapi.specimen;

import static cz.incad.nkp.inprove.permonikapi.audit.AuditableDefinition.DELETED_FIELD;
import static cz.incad.nkp.inprove.permonikapi.specimen.dto.SpecimenSort.Field.*;
import static cz.incad.nkp.inprove.permonikapi.specimen.model.SpecimenDefinition.*;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import cz.incad.nkp.inprove.permonikapi.specimen.dto.SpecimenSort;
import cz.incad.nkp.inprove.permonikapi.specimen.model.Specimen;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.client.solrj.SolrRequest;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.request.SolrQuery;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.util.NamedList;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Orders complete overview rows and pages over their members instead of raw Solr documents. */
@Service
@RequiredArgsConstructor
public class SpecimenTableSorting {
    private static final int SCAN_ROWS = 2_000;
    // shortcut: the grouped order is built in memory; move it into a browse index before larger
    // titles are needed.
    private static final int MAX_SPECIMENS = 500_000;
    private static final String EXPIRED = "Specimen sort has expired";
    private static final String VERSION_FIELD = "_version_";
    private final Semaphore scans = new Semaphore(2);
    // shortcut: a sort token is local to this Core instance; use shared storage if Core is
    // replicated.
    private final Cache<UUID, Snapshot> snapshots =
            CacheBuilder.newBuilder()
                    .concurrencyLevel(1)
                    .maximumWeight(600_000)
                    .weigher((UUID _, Snapshot snapshot) -> Math.max(10_000, snapshot.count()))
                    .expireAfterAccess(Duration.ofMinutes(5))
                    .build();
    private final SolrClient solr;

    Page page(
            SolrQuery filters,
            List<SpecimenSort> sorts,
            String language,
            int offset,
            int size,
            @Nullable UUID token)
            throws IOException, SolrServerException {
        validate(sorts, offset, size, token);
        var key = new RequestKey(List.of(filters.getFilterQueries()), sorts, language);
        Snapshot snapshot;
        if (token == null) {
            if (!scans.tryAcquire()) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE, "Specimen sorting is busy");
            }
            try {
                snapshot = build(filters, key);
                token = UUID.randomUUID();
                if (snapshot.rows().size() > size) {
                    snapshots.put(token, snapshot);
                }
            } finally {
                scans.release();
            }
        } else {
            snapshot = snapshots.getIfPresent(token);
            if (snapshot == null || !snapshot.request().equals(key)) {
                throw expired();
            }
        }
        int start = Math.min(offset, snapshot.rows().size());
        int end = Math.min(start + size, snapshot.rows().size());
        var ids = snapshot.rows().subList(start, end).stream().flatMap(List::stream).toList();
        return new Page(
                loadMembers(ids),
                snapshot.count(),
                token,
                end < snapshot.rows().size() ? end : null);
    }

    private static void validate(
            List<SpecimenSort> sorts, int offset, int size, @Nullable UUID token) {
        if (sorts.isEmpty()
                || sorts.size() > 16
                || offset < 0
                || size < 1
                || size > 100
                || (offset != 0 && token == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid specimen sort page");
        }
        var columns = new HashSet<>();
        for (var sort : sorts) {
            if (sort == null
                    || sort.field() == null
                    || sort.direction() == null
                    || (sort.field() == barCode
                            ? sort.ownerId() == null
                                    || sort.ownerId().isBlank()
                                    || sort.ownerId().length() > 64
                            : sort.ownerId() != null)
                    || !columns.add(
                            List.of(sort.field(), sort.ownerId() == null ? "" : sort.ownerId()))) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid specimen sort column");
            }
        }
    }

    private Snapshot build(SolrQuery filters, RequestKey request)
            throws IOException, SolrServerException {
        var query = filters.getCopy();
        query.setFields(
                ID_FIELD,
                PUBLICATION_DATE_FIELD,
                NAME_FIELD,
                EDITION_ID_FIELD,
                MUTATION_ID_FIELD,
                MUTATION_MARK_FIELD,
                MUTATION_MARK_TYPE_FIELD,
                MUTATION_MARK_DESCRIPTION_FIELD,
                IS_ATTACHMENT_FIELD,
                NUMBER_FIELD,
                ATTACHMENT_NUMBER_FIELD,
                PAGES_COUNT_FIELD,
                OWNER_ID_FIELD,
                VOLUME_ID_FIELD,
                BAR_CODE_FIELD,
                NUMBER_SORT_KEY_FIELD,
                VERSION_FIELD);
        var fields =
                request.sorts().stream()
                        .map(SpecimenSort::field)
                        .collect(Collectors.toUnmodifiableSet());
        String editionField =
                fields.contains(editionId)
                        ? localizedField(
                                request.language(),
                                EDITION_CS_SORT_FIELD,
                                EDITION_SK_SORT_FIELD,
                                EDITION_EN_SORT_FIELD)
                        : null;
        String mutationField =
                fields.contains(mutationId)
                        ? localizedField(
                                request.language(),
                                MUTATION_CS_SORT_FIELD,
                                MUTATION_SK_SORT_FIELD,
                                MUTATION_EN_SORT_FIELD)
                        : null;
        String nameField = fields.contains(name) ? NAME_SORT_FIELD : null;
        // Solr serializes ICU sort values as lossless base64; fl alone decodes them as text.
        query.setRows(SCAN_ROWS);
        query.set("fsv", editionField != null || mutationField != null || nameField != null);
        query.setSort(PUBLICATION_DATE_FIELD, SolrQuery.ORDER.asc);
        if (editionField != null) {
            query.addSort(editionField, SolrQuery.ORDER.asc);
        }
        if (mutationField != null) {
            query.addSort(mutationField, SolrQuery.ORDER.asc);
        }
        if (nameField != null) {
            query.addSort(nameField, SolrQuery.ORDER.asc);
        }
        query.addSort(ID_FIELD, SolrQuery.ORDER.asc); // The Solr cursor requires its unique key.
        var groups = new LinkedHashMap<RowKey, Group>();
        var collationKeys = new HashMap<String, byte[]>();
        var owners =
                request.sorts().stream()
                        .filter(sort -> sort.field() == barCode)
                        .map(sort -> Objects.requireNonNull(sort.ownerId()))
                        .collect(Collectors.toUnmodifiableSet());
        String cursor = "*";
        int visited = 0;
        do {
            query.set("cursorMark", cursor);
            QueryResponse response = solr.query(SPECIMEN_CORE_NAME, query);
            requireComplete(response);
            long total = response.getResults().getNumFound();
            if (total > MAX_SPECIMENS) {
                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_CONTENT, "Too many specimens to sort");
            }
            var specimens = response.getBeans(Specimen.class);
            if (!specimens.isEmpty()) {
                var nameKeys = sortValues(response, nameField, specimens.size());
                var editionKeys = sortValues(response, editionField, specimens.size());
                var mutationKeys = sortValues(response, mutationField, specimens.size());
                for (int i = 0; i < specimens.size(); i++) {
                    var specimen = specimens.get(i);
                    var key = rowKey(specimen);
                    var group = groups.get(key);
                    if (group == null) {
                        group =
                                new Group(
                                        key,
                                        collationKey(collationKeys, nameKeys.get(i)),
                                        collationKey(collationKeys, editionKeys.get(i)),
                                        collationKey(collationKeys, mutationKeys.get(i)),
                                        specimen.getNumberSortKey());
                        groups.put(key, group);
                    }
                    group.add(specimen, version(response, i), owners);
                }
            }
            visited += specimens.size();
            String next = response.getNextCursorMark();
            if (next == null) {
                throw new SolrServerException("Missing sort cursor");
            }
            if (cursor.equals(next)) {
                if (visited != total) {
                    throw new SolrServerException("Incomplete specimen sort");
                }
                break;
            }
            cursor = next;
        } while (true);

        var order = comparator(request);
        var rows =
                groups.values().stream()
                        .sorted(order)
                        .map(group -> List.copyOf(group.members.values()))
                        .toList();
        return new Snapshot(request, rows, visited);
    }

    private static List<?> sortValues(QueryResponse response, @Nullable String field, int count)
            throws SolrServerException {
        if (field == null) {
            return Collections.nCopies(count, null);
        }
        if (response.getResponse().get("sort_values") instanceof NamedList<?> values
                && values.get(field) instanceof List<?> fieldValues
                && fieldValues.size() == count) {
            return fieldValues;
        }
        throw new SolrServerException("Incomplete Solr sort values for " + field);
    }

    private static byte @Nullable [] collationKey(Map<String, byte[]> cache, @Nullable Object raw) {
        return raw instanceof String encoded
                ? cache.computeIfAbsent(encoded, Base64.getDecoder()::decode)
                : null;
    }

    private static long version(QueryResponse response, int index) throws SolrServerException {
        if (response.getResults().get(index).getFieldValue(VERSION_FIELD)
                instanceof Number version) {
            return version.longValue();
        }
        throw new SolrServerException("Missing Solr specimen version");
    }

    /** Keep the exact key used by useGroupedSpecimenRows, including displayed mutation marks. */
    private static RowKey rowKey(Specimen specimen) {
        var date = specimen.getPublicationDate().toInstant().atZone(ZoneOffset.UTC).toLocalDate();
        String mark = specimen.getMutationMark();
        String description = specimen.getMutationMarkDescription();
        String label =
                "UNMARKED".equals(specimen.getMutationMarkType())
                        ? "✓"
                        : mark.isEmpty()
                                ? "-"
                                : description.isEmpty() ? mark : mark + " (" + description + ")";
        boolean attachment = Boolean.TRUE.equals(specimen.getIsAttachment());
        return new RowKey(
                date,
                specimen.getMutationId(),
                specimen.getName(),
                specimen.getEditionId(),
                label,
                attachment,
                attachment ? specimen.getAttachmentNumber() : specimen.getNumber(),
                specimen.getPagesCount());
    }

    private static Comparator<Group> comparator(RequestKey request) {
        Comparator<byte[]> collation = Arrays::compareUnsigned;
        Comparator<Group> result = (_, _) -> 0;
        for (var sort : request.sorts()) {
            result =
                    result.thenComparing(
                            switch (sort.field()) {
                                case publicationDate ->
                                        ordered(
                                                group -> group.key.date(),
                                                Comparator.<LocalDate>naturalOrder(),
                                                sort);
                                case name -> ordered(group -> group.name, collation, sort);
                                case editionId -> ordered(group -> group.edition, collation, sort);
                                case mutationId ->
                                        ordered(group -> group.mutation, collation, sort);
                                case mutationMark ->
                                        ordered(
                                                group -> group.key.mark(),
                                                Comparator.<String>naturalOrder(),
                                                sort);
                                case number ->
                                        ordered(
                                                group -> group.numberKey,
                                                Comparator.<String>naturalOrder(),
                                                sort);
                                case pagesCount ->
                                        ordered(
                                                group -> group.key.pages(),
                                                Comparator.<Integer>naturalOrder(),
                                                sort);
                                case barCode ->
                                        ordered(
                                                group -> group.barcodes.get(sort.ownerId()),
                                                Comparator.<String>naturalOrder(),
                                                sort);
                            });
        }
        return result.thenComparing(group -> group.key.date())
                .thenComparing(group -> group.edition, Comparator.nullsLast(collation))
                .thenComparing(group -> group.mutation, Comparator.nullsLast(collation))
                .thenComparing(group -> group.name, Comparator.nullsLast(collation))
                .thenComparing(group -> group.key.mark())
                .thenComparing(
                        group -> group.numberKey, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(group -> group.key.number())
                .thenComparing(group -> group.key.attachment())
                .thenComparingInt(group -> group.key.pages());
    }

    private static <T> Comparator<Group> ordered(
            Function<Group, @Nullable T> key, Comparator<T> comparator, SpecimenSort sort) {
        return Comparator.comparing(
                key,
                Comparator.nullsLast(
                        sort.direction() == SpecimenSort.Direction.asc
                                ? comparator
                                : comparator.reversed()));
    }

    private List<Specimen> loadMembers(List<Member> ids) throws IOException, SolrServerException {
        var found = new HashMap<String, Specimen>();
        for (int i = 0; i < ids.size(); i += SCAN_ROWS) {
            var chunk = ids.subList(i, Math.min(i + SCAN_ROWS, ids.size()));
            var versions = new HashMap<String, Long>();
            chunk.forEach(member -> versions.put(member.id(), member.version()));
            var query = new SolrQuery("{!terms f=id}" + String.join(",", versions.keySet()));
            query.setFields("*", VERSION_FIELD);
            query.addFilterQuery("-" + DELETED_FIELD + ":[* TO *]");
            query.setRows(chunk.size());
            var response = solr.query(SPECIMEN_CORE_NAME, query, SolrRequest.METHOD.POST);
            requireComplete(response);
            var specimens = response.getBeans(Specimen.class);
            for (int j = 0; j < specimens.size(); j++) {
                var specimen = specimens.get(j);
                if (!Long.valueOf(version(response, j)).equals(versions.get(specimen.getId()))) {
                    throw expired();
                }
                found.put(specimen.getId(), specimen);
            }
        }
        if (found.size() != ids.size()) {
            throw expired();
        }
        return ids.stream().map(member -> found.get(member.id())).toList();
    }

    private static void requireComplete(QueryResponse response) throws SolrServerException {
        var header = response.getHeader();
        var partial = header == null ? null : header.get("partialResults");
        if (partial != null && !"false".equals(partial.toString())) {
            throw new SolrServerException("Incomplete specimen sort response");
        }
    }

    private static ResponseStatusException expired() {
        return new ResponseStatusException(HttpStatus.GONE, EXPIRED);
    }

    private static String localizedField(String lang, String cs, String sk, String en) {
        return switch (lang) {
            case "sk" -> sk;
            case "en" -> en;
            default -> cs;
        };
    }

    record Page(List<Specimen> specimens, int count, UUID token, @Nullable Integer nextOffset) {}

    private record RequestKey(List<String> filters, List<SpecimenSort> sorts, String language) {}

    private record Snapshot(RequestKey request, List<List<Member>> rows, int count) {}

    private record Member(String id, long version) {}

    private record RowKey(
            LocalDate date,
            String mutation,
            String name,
            String edition,
            String mark,
            boolean attachment,
            String number,
            int pages) {}

    private record OwnerVolume(String ownerId, String volumeId) {}

    private static final class Group {
        private final RowKey key;
        private final byte @Nullable [] name;
        private final byte @Nullable [] edition;
        private final byte @Nullable [] mutation;
        private final @Nullable String numberKey;
        private final LinkedHashMap<OwnerVolume, Member> members = new LinkedHashMap<>();
        private final Map<String, String> barcodes = new HashMap<>();

        private Group(
                RowKey key,
                byte @Nullable [] name,
                byte @Nullable [] edition,
                byte @Nullable [] mutation,
                @Nullable String numberKey) {
            this.key = key;
            this.name = name;
            this.edition = edition;
            this.mutation = mutation;
            this.numberKey = numberKey;
        }

        private void add(Specimen specimen, long version, Set<String> owners) {
            String owner = specimen.getOwnerId();
            if (members.putIfAbsent(
                                    new OwnerVolume(owner, specimen.getVolumeId()),
                                    new Member(specimen.getId(), version))
                            == null
                    && owners.contains(owner)
                    && !specimen.getBarCode().isBlank()) {
                barcodes.merge(owner, specimen.getBarCode(), (a, b) -> a.compareTo(b) <= 0 ? a : b);
            }
        }
    }
}
