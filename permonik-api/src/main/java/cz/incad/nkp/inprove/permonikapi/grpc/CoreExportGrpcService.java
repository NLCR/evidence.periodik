package cz.incad.nkp.inprove.permonikapi.grpc;

import com.google.protobuf.Timestamp;
import cz.incad.nkp.inprove.permonikapi.common.ReferenceDataService;
import cz.incad.nkp.inprove.permonikapi.specimen.SpecimenService;
import cz.incad.nkp.inprove.permonikapi.specimen.model.Specimen;
import cz.incad.nkp.inprove.permonikapi.volume.mapper.PeriodicityMapper;
import cz.incad.nkp.inprove.permonikapi.volume.model.Volume;
import cz.incad.nkp.inprove.permonikcorecontract.v1.BatchGetVolumeContentsRequest;
import cz.incad.nkp.inprove.permonikcorecontract.v1.BatchGetVolumeContentsResponse;
import cz.incad.nkp.inprove.permonikcorecontract.v1.CoreExportServiceGrpc;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcLocalizedName;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcMutationMark;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcMutationalEditionFilter;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcOwner;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcPeriodicity;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcPeriodicityItem;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcPlanningEditionCount;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcPlanningMutationCount;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcPlanningSpecimen;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcPlanningVolume;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcSpecimen;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcVolume;
import cz.incad.nkp.inprove.permonikcorecontract.v1.GrpcVolumeSpecimen;
import cz.incad.nkp.inprove.permonikcorecontract.v1.QueryPlanningFacetsResponse;
import cz.incad.nkp.inprove.permonikcorecontract.v1.QueryPlanningVolumesRequest;
import cz.incad.nkp.inprove.permonikcorecontract.v1.SearchReplacementVolumesRequest;
import io.grpc.Context;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.solr.client.solrj.SolrServerException;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CoreExportGrpcService extends CoreExportServiceGrpc.CoreExportServiceImplBase {
    private final SpecimenService specimens;
    private final ReferenceDataService references;
    private final PeriodicityMapper periodicityMapper;
    private final CoreExportGrpcProperties properties;

    /** Returns candidate metadata only; projected coverage and source ranking belong to export. */
    @Override
    public void searchReplacementVolumes(
            SearchReplacementVolumesRequest request, StreamObserver<GrpcVolume> observer) {
        try {
            if (request.getPrimaryVolumeId().isBlank()) {
                throw Status.INVALID_ARGUMENT
                        .withDescription("Expected nonblank primary ID")
                        .asRuntimeException();
            }
            var mutationId =
                    request.hasMutationId()
                            ? nonBlank(request.getMutationId(), "mutation ID")
                            : null;
            var edition = request.getMutationalEdition();
            if (request.hasMutationalEdition()) {
                validateEditionFilter(edition);
            }
            var primary = references.getVolumesByIds(List.of(request.getPrimaryVolumeId()));
            if (primary.isEmpty()) {
                throw Status.NOT_FOUND
                        .withDescription("Primary volume not found")
                        .asRuntimeException();
            }
            toVolumeMessage(primary.getFirst());
            String token = "";
            var tokens = new HashSet<String>();
            do {
                if (Context.current().isCancelled()) {
                    throw Status.CANCELLED.asRuntimeException();
                }
                var page =
                        references.searchReplacementVolumes(
                                primary.getFirst(),
                                request.getMatchOwner(),
                                mutationId,
                                edition.hasMark() ? edition.getMark() : null,
                                edition.hasType() ? edition.getType() : null,
                                100,
                                token);
                for (var volume : page.volumes()) {
                    var message = toVolumeMessage(volume);
                    checkBudget(message.getSerializedSize());
                    observer.onNext(message);
                }
                token = page.nextCursorMark();
                if (!token.isEmpty() && !tokens.add(token)) {
                    throw Status.UNAVAILABLE
                            .withDescription("Repeated replacement cursor")
                            .asRuntimeException();
                }
            } while (!token.isEmpty());
            observer.onCompleted();
        } catch (StatusRuntimeException exception) {
            observer.onError(exception);
        } catch (IllegalArgumentException exception) {
            observer.onError(
                    Status.INVALID_ARGUMENT
                            .withDescription("Invalid replacement search")
                            .asRuntimeException());
        } catch (SolrServerException | IOException exception) {
            observer.onError(
                    Status.UNAVAILABLE
                            .withDescription("Core data store unavailable or incomplete")
                            .asRuntimeException());
        } catch (Exception exception) {
            observer.onError(
                    Status.INTERNAL
                            .withDescription("Cannot search replacement volumes")
                            .asRuntimeException());
        }
    }

    /**
     * Returns filtered planning metadata; export owns content loading, fill indexes and grouping.
     */
    @Override
    public void queryPlanningVolumes(
            QueryPlanningVolumesRequest request, StreamObserver<GrpcPlanningVolume> observer) {
        try {
            var filters = planningFilters(request);
            String token = "";
            var tokens = new HashSet<String>();
            do {
                if (Context.current().isCancelled()) {
                    throw Status.CANCELLED.asRuntimeException();
                }
                var page = references.searchPlanningVolumes(filters, 100, token);
                for (var volume : page.volumes()) {
                    var message = toPlanningVolume(volume);
                    checkBudget(message.getSerializedSize());
                    observer.onNext(message);
                }
                token = page.nextCursorMark();
                if (!token.isEmpty() && !tokens.add(token)) {
                    throw Status.UNAVAILABLE
                            .withDescription("Repeated planning cursor")
                            .asRuntimeException();
                }
            } while (!token.isEmpty());
            observer.onCompleted();
        } catch (StatusRuntimeException exception) {
            observer.onError(exception);
        } catch (IllegalArgumentException exception) {
            observer.onError(
                    Status.INVALID_ARGUMENT
                            .withDescription("Invalid planning filters")
                            .asRuntimeException());
        } catch (SolrServerException | IOException exception) {
            observer.onError(
                    Status.UNAVAILABLE
                            .withDescription("Core data store unavailable or incomplete")
                            .asRuntimeException());
        } catch (Exception exception) {
            observer.onError(
                    Status.INTERNAL
                            .withDescription("Cannot query planning volumes")
                            .asRuntimeException());
        }
    }

    /** Streams planning-only specimen facts without loading full source snapshots. */
    @Override
    public void batchGetPlanningSpecimens(
            BatchGetVolumeContentsRequest request, StreamObserver<GrpcPlanningSpecimen> observer) {
        try {
            var ids = request.getVolumeIdsList();
            validateVolumeIds(ids);
            var requested = new HashSet<>(ids);
            if (!new HashSet<>(references.getActiveVolumeIds(ids)).containsAll(ids)) {
                throw Status.NOT_FOUND
                        .withDescription("Requested volume not found")
                        .asRuntimeException();
            }
            specimens.forEachPlanningSpecimen(
                    ids,
                    specimen -> {
                        if (Context.current().isCancelled()) {
                            throw Status.CANCELLED.asRuntimeException();
                        }
                        var message = toPlanningSpecimen(specimen);
                        if (!requested.contains(message.getVolumeId())) {
                            throw Status.DATA_LOSS
                                    .withDescription("Unexpected planning specimen volume")
                                    .asRuntimeException();
                        }
                        checkBudget(message.getSerializedSize());
                        observer.onNext(message);
                    });
            observer.onCompleted();
        } catch (StatusRuntimeException exception) {
            observer.onError(exception);
        } catch (SolrServerException | IOException exception) {
            observer.onError(
                    Status.UNAVAILABLE
                            .withDescription("Core data store unavailable or incomplete")
                            .asRuntimeException());
        } catch (Exception exception) {
            observer.onError(
                    Status.INTERNAL
                            .withDescription("Cannot read planning specimens")
                            .asRuntimeException());
        }
    }

    private static GrpcPlanningVolume toPlanningVolume(Volume source) {
        Date from = required(source.getDateFrom(), "volume.date_from");
        Date to = required(source.getDateTo(), "volume.date_to");
        if (from.after(to)) {
            throw Status.DATA_LOSS
                    .withDescription("Inverted volume date interval")
                    .asRuntimeException();
        }
        return GrpcPlanningVolume.newBuilder()
                .setId(required(source.getId(), "volume.id"))
                .setBarcode(required(source.getBarCode(), "volume.barcode"))
                .setOwnerId(required(source.getOwnerId(), "volume.owner_id"))
                .setOwnerShorthand(required(source.getOwnerShorthand(), "volume.owner_shorthand"))
                .setDateFrom(timestamp(from))
                .setDateTo(timestamp(to))
                .build();
    }

    private static GrpcPlanningSpecimen toPlanningSpecimen(Specimen source) {
        return GrpcPlanningSpecimen.newBuilder()
                .setId(required(source.getId(), "specimen.id"))
                .setVolumeId(required(source.getVolumeId(), "specimen.volume_id"))
                .setMutationId(required(source.getMutationId(), "specimen.mutation_id"))
                .setMutationMark(
                        mark(
                                source.rawMutationMark(),
                                required(
                                        source.getMutationMarkType(),
                                        "specimen.mutation_mark_type"),
                                null))
                .setNumExists(required(source.getNumExists(), "specimen.num_exists"))
                .setNumMissing(required(source.getNumMissing(), "specimen.num_missing"))
                .setPagesCount(required(source.getPagesCount(), "specimen.pages_count"))
                .addAllMissingPages(source.getMissingPages())
                .addAllDamagedPages(source.getDamagedPages())
                .addAllDamageTypes(source.getDamageTypes())
                .build();
    }

    @Override
    public void queryPlanningFacets(
            QueryPlanningVolumesRequest request,
            StreamObserver<QueryPlanningFacetsResponse> observer) {
        try {
            var filters = planningFilters(request);
            if (filters.yearFrom() == null || filters.yearTo() == null) {
                throw Status.INVALID_ARGUMENT
                        .withDescription("Both facet year bounds are required")
                        .asRuntimeException();
            }
            var message = toPlanningFacetsResponse(references.queryPlanningFacets(filters));
            checkBudget(message.getSerializedSize());
            observer.onNext(message);
            observer.onCompleted();
        } catch (StatusRuntimeException exception) {
            observer.onError(exception);
        } catch (SolrServerException | IOException exception) {
            observer.onError(
                    Status.UNAVAILABLE
                            .withDescription("Core data store unavailable or incomplete")
                            .asRuntimeException());
        } catch (Exception exception) {
            observer.onError(
                    Status.INTERNAL
                            .withDescription("Cannot query planning facets")
                            .asRuntimeException());
        }
    }

    private static QueryPlanningFacetsResponse toPlanningFacetsResponse(
            ReferenceDataService.PlanningFacets facets) {
        var response = QueryPlanningFacetsResponse.newBuilder();
        for (var mutation : facets.mutations()) {
            var name = mutation.name();
            response.addMutations(
                    GrpcPlanningMutationCount.newBuilder()
                            .setMutationId(mutation.id())
                            .setName(
                                    GrpcLocalizedName.newBuilder()
                                            .setCs(name.cs())
                                            .setSk(name.sk())
                                            .setEn(name.en()))
                            .setCount(mutation.count()));
        }
        for (var edition : facets.editions()) {
            var bucket =
                    GrpcPlanningEditionCount.newBuilder()
                            .setType(edition.type())
                            .setCount(edition.count());
            if (edition.mark() != null) {
                bucket.setMark(edition.mark());
            }
            response.addMutationalEditions(bucket);
        }
        return response.build();
    }

    private static ReferenceDataService.PlanningFilters planningFilters(
            QueryPlanningVolumesRequest request) {
        Integer yearFrom = request.hasYearFrom() ? request.getYearFrom() : null;
        Integer yearTo = request.hasYearTo() ? request.getYearTo() : null;
        if (request.getMetaTitleId().isBlank()
                || (yearFrom != null && yearTo != null && yearFrom > yearTo)) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("Invalid planning filters")
                    .asRuntimeException();
        }
        String mutationId =
                request.hasMutationId() ? nonBlank(request.getMutationId(), "mutation ID") : null;
        var edition = request.getMutationalEdition();
        if (request.hasMutationalEdition()) {
            validateEditionFilter(edition);
        }
        return new ReferenceDataService.PlanningFilters(
                request.getMetaTitleId(),
                yearFrom,
                yearTo,
                mutationId,
                edition.hasMark() ? edition.getMark() : null,
                edition.hasType() ? edition.getType() : null);
    }

    private static void validateEditionFilter(GrpcMutationalEditionFilter edition) {
        String mark = edition.getMark().isBlank() ? null : edition.getMark();
        String type = edition.hasType() ? nonBlank(edition.getType(), "mutation mark type") : null;
        boolean noMark =
                "UNMARKED".equals(type) || ReferenceDataService.NO_MUTATIONAL_EDITION.equals(type);
        if (type != null && !noMark && !List.of("MARK", "NUMBER").contains(type)) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("Unknown mutation mark type")
                    .asRuntimeException();
        }
        if (noMark != (mark == null) || (edition.hasMark() && mark == null)) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("Mutation mark does not match the edition filter type")
                    .asRuntimeException();
        }
    }

    /** Streams stored records using native gRPC completion and error signaling. */
    @Override
    public void batchGetVolumeContents(
            BatchGetVolumeContentsRequest request,
            StreamObserver<BatchGetVolumeContentsResponse> observer) {
        try {
            streamVolumeContents(request.getVolumeIdsList(), observer::onNext);
            observer.onCompleted();
        } catch (StatusRuntimeException exception) {
            observer.onError(exception);
        } catch (SolrServerException | IOException exception) {
            observer.onError(
                    Status.UNAVAILABLE
                            .withDescription("Core data store unavailable or incomplete")
                            .asRuntimeException());
        } catch (Exception exception) {
            observer.onError(
                    Status.INTERNAL
                            .withDescription("Cannot read core volume contents")
                            .asRuntimeException());
        }
    }

    /** Emits metadata followed by individual specimens, checking each protobuf message limit. */
    private void streamVolumeContents(
            List<String> ids, Consumer<BatchGetVolumeContentsResponse> send)
            throws SolrServerException, IOException {
        validateVolumeIds(ids);
        Map<String, Volume> found =
                references.getVolumesByIds(ids).stream()
                        .collect(
                                Collectors.toMap(
                                        volume -> required(volume.getId(), "volume.id"),
                                        Function.identity()));
        if (!found.keySet().containsAll(ids)) {
            throw Status.NOT_FOUND
                    .withDescription("Requested volume not found")
                    .asRuntimeException();
        }

        for (String id : ids) {
            var message = toVolumeMessage(found.get(id));
            var frame = BatchGetVolumeContentsResponse.newBuilder().setVolume(message).build();
            checkBudget(frame.getSerializedSize());
            send.accept(frame);
        }
        specimens.forEachSpecimenByVolumeIds(
                ids,
                source -> {
                    var message = toSpecimenMessage(source);
                    String id = required(source.getVolumeId(), "specimen.volume_id");
                    if (!found.containsKey(id)) {
                        throw Status.DATA_LOSS
                                .withDescription("Unexpected specimen volume")
                                .asRuntimeException();
                    }
                    var frame =
                            BatchGetVolumeContentsResponse.newBuilder()
                                    .setSpecimen(
                                            GrpcVolumeSpecimen.newBuilder()
                                                    .setVolumeId(id)
                                                    .setSpecimen(message))
                                    .build();
                    checkBudget(frame.getSerializedSize());
                    send.accept(frame);
                });
    }

    private static void validateVolumeIds(List<String> ids) {
        if (ids.isEmpty()
                || ids.size() > 20
                || ids.stream().anyMatch(String::isBlank)
                || new HashSet<>(ids).size() != ids.size()) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("Expected 1..20 distinct nonblank volume IDs")
                    .asRuntimeException();
        }
    }

    /** Maps stored metadata without REST normalization or date rounding. */
    private GrpcVolume toVolumeMessage(Volume source) {
        if (required(source.getDateFrom(), "volume.date_from")
                .after(required(source.getDateTo(), "volume.date_to"))) {
            throw Status.DATA_LOSS
                    .withDescription("Inverted volume date interval")
                    .asRuntimeException();
        }
        var target =
                GrpcVolume.newBuilder()
                        .setId(required(source.getId(), "volume.id"))
                        .setBarcode(required(source.getBarCode(), "volume.barcode"))
                        .setDateFrom(timestamp(required(source.getDateFrom(), "volume.date_from")))
                        .setDateTo(timestamp(required(source.getDateTo(), "volume.date_to")))
                        .setMetaTitleId(required(source.getMetaTitleId(), "volume.metatitle_id"))
                        .setMetaTitleName(
                                required(source.getMetaTitleName(), "volume.metatitle_name"))
                        .setMutationId(required(source.getMutationId(), "volume.mutation_id"))
                        .setMutationName(
                                GrpcLocalizedName.newBuilder()
                                        .setCs(
                                                required(
                                                        source.getMutationCsName(),
                                                        "volume.mutation_name_cs"))
                                        .setSk(
                                                required(
                                                        source.getMutationSkName(),
                                                        "volume.mutation_name_sk"))
                                        .setEn(
                                                required(
                                                        source.getMutationEnName(),
                                                        "volume.mutation_name_en")))
                        .setMutationMark(
                                mark(
                                        source.rawMutationMark(),
                                        required(
                                                source.getMutationMarkType(),
                                                "volume.mutation_mark_type"),
                                        source.rawMutationMarkDescription()))
                        .setOwner(
                                GrpcOwner.newBuilder()
                                        .setId(required(source.getOwnerId(), "volume.owner_id"))
                                        .setName(
                                                required(
                                                        source.getOwnerName(), "volume.owner_name"))
                                        .setShorthand(
                                                required(
                                                        source.getOwnerShorthand(),
                                                        "volume.owner_shorthand"))
                                        .setSigla(
                                                required(
                                                        source.getOwnerSigla(),
                                                        "volume.owner_sigla")))
                        .setYear(required(source.getYear(), "volume.year"))
                        .setFirstNumber(required(source.getFirstNumber(), "volume.first_number"))
                        .setLastNumber(required(source.getLastNumber(), "volume.last_number"))
                        .setAttachmentsSort(
                                required(source.getAttachmentsSort(), "volume.attachments_sort"))
                        .setCreated(timestamp(required(source.getCreated(), "volume.created")))
                        .setCreatedBy(required(source.getCreatedBy(), "volume.created_by"));
        present(source.rawSubName(), target::setSubName);
        present(source.rawSignature(), target::setSignature);
        present(source.rawNote(), target::setNote);
        target.setPeriodicity(
                toPeriodicityMessage(required(source.getPeriodicity(), "volume.periodicity")));
        present(source.getUpdated(), date -> target.setUpdated(timestamp(date)));
        present(source.getUpdatedBy(), target::setUpdatedBy);
        return target.build();
    }

    /**
     * Requires every periodicity member while preserving false flags, zero counts and empty text.
     */
    private GrpcPeriodicity toPeriodicityMessage(String json) {
        var periodicity = GrpcPeriodicity.newBuilder();
        for (var item : periodicityMapper.toList(json)) {
            required(item, "volume.periodicity.item");
            periodicity.addItems(
                    GrpcPeriodicityItem.newBuilder()
                            .setDay(required(item.day(), "volume.periodicity.day"))
                            .setNumExists(
                                    required(item.numExists(), "volume.periodicity.numExists"))
                            .setEditionId(
                                    required(item.editionId(), "volume.periodicity.editionId"))
                            .setPagesCount(
                                    required(item.pagesCount(), "volume.periodicity.pagesCount"))
                            .setName(required(item.name(), "volume.periodicity.name"))
                            .setSubName(required(item.subName(), "volume.periodicity.subName"))
                            .setIsAttachment(
                                    required(
                                            item.isAttachment(),
                                            "volume.periodicity.isAttachment")));
        }
        return periodicity.build();
    }

    /** Preserves raw flags, unknown damage codes, and duplicate or invalid page numbers. */
    private static GrpcSpecimen toSpecimenMessage(Specimen source) {
        var target =
                GrpcSpecimen.newBuilder()
                        .setId(required(source.getId(), "specimen.id"))
                        .setPublicationDate(
                                timestamp(
                                        required(
                                                source.getPublicationDate(),
                                                "specimen.publication_date")))
                        .setIsAttachment(
                                required(source.getIsAttachment(), "specimen.is_attachment"))
                        .setEditionId(required(source.getEditionId(), "specimen.edition_id"))
                        .setMutationId(required(source.getMutationId(), "specimen.mutation_id"))
                        .setMutationMark(
                                mark(
                                        source.rawMutationMark(),
                                        required(
                                                source.getMutationMarkType(),
                                                "specimen.mutation_mark_type"),
                                        source.rawMutationMarkDescription()))
                        .setNumExists(required(source.getNumExists(), "specimen.num_exists"))
                        .setNumMissing(required(source.getNumMissing(), "specimen.num_missing"))
                        .setPagesCount(required(source.getPagesCount(), "specimen.pages_count"));
        present(source.rawNumber(), target::setNumber);
        present(source.rawAttachmentNumber(), target::setAttachmentNumber);
        present(source.rawName(), target::setName);
        present(source.rawSubName(), target::setSubName);
        present(source.rawNote(), target::setNote);
        return target.addAllMissingPages(source.getMissingPages())
                .addAllDamagedPages(source.getDamagedPages())
                .addAllDamageTypes(source.getDamageTypes())
                .build();
    }

    /** Keeps optional mark text and arbitrary stored type strings intact. */
    private static GrpcMutationMark mark(
            @Nullable String mark, String type, @Nullable String description) {
        var target = GrpcMutationMark.newBuilder().setType(type);
        present(mark, target::setMark);
        present(description, target::setDescription);
        return target.build();
    }

    /** Preserves exact instants, including dates before the epoch, within protobuf bounds. */
    private static Timestamp timestamp(Date date) {
        var instant = date.toInstant();
        if (instant.getEpochSecond() < -62135596800L || instant.getEpochSecond() > 253402300799L) {
            throw new IllegalArgumentException("Source date outside protobuf timestamp range");
        }
        return Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }

    /** Sets only present values, preserving false, zero and empty strings. */
    private static <T> void present(@Nullable T value, Consumer<T> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }

    /** Rejects incomplete stored projections without inventing scalar defaults. */
    private static <T> T required(@Nullable T value, String field) {
        if (value == null) {
            throw Status.DATA_LOSS
                    .withDescription("Missing required Solr field: " + field)
                    .asRuntimeException();
        }
        return value;
    }

    /**
     * Rejects blank optional planning filter values without changing the stored query semantics.
     */
    private static String nonBlank(String value, String field) {
        if (value.isBlank()) {
            throw Status.INVALID_ARGUMENT
                    .withDescription(field + " must not be blank")
                    .asRuntimeException();
        }
        return value;
    }

    /** Checks the serialized record limit and stops reading when the caller cancels the RPC. */
    private void checkBudget(long bytes) {
        if (Context.current().isCancelled()) {
            throw Status.CANCELLED.asRuntimeException();
        }
        if (bytes > properties.maxResponseBytes()) {
            throw Status.RESOURCE_EXHAUSTED
                    .withDescription("Core message exceeds configured response limit")
                    .asRuntimeException();
        }
    }
}
