package com.processpuzzle.baseentity.instances.usecases.inbound;

import com.processpuzzle.core.definition.CanonicalJson;
import com.processpuzzle.core.definition.RecordState;
import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.common.ValidationException;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner.RecordInput;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner.Ref;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Objects;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Loads a batch of records into an organization. In ADD mode, which a starter install uses, a record whose natural key a stored record already has is
 * left as it is and reported as already present, and the rest are created; in UPSERT mode it is updated instead. Nothing is ever removed, so a later
 * file adds to what an earlier one loaded.
 *
 * <p>The batch is planned first ({@link RecordPlanner}), so a record comes after the records it refers to. A record
 * is refused, and the records that refer to it with it, when its definition does not exist, a reference matches no
 * record, or the record itself is refused by validation or by a natural key. Each record is created through
 * {@link CreateEntityInstanceUseCase}, so the payload is validated and the rules and events apply as for any other
 * write. A dry run is the same load rolled back.
 */
@Component
public class LoadRecordsUseCase {

    /** What happened to one record of the batch. */
    public enum Action {
        CREATED, ALREADY_PRESENT, REJECTED,
        /** UPSERT, or a starter's refresh: a stored record matched by natural key was changed to the file's values. */
        UPDATED,
        /** A starter's record the organization changed since the starter wrote it: kept as the organization has it. */
        KEPT
    }

    /** ADD leaves a stored record as it is; UPSERT updates it. Nothing is ever deleted. */
    public enum Mode { ADD, UPSERT }

    /**
     * @param index  the record's position in the batch
     * @param code   the definition the record is of
     * @param id     the stored record's id, for CREATED and ALREADY_PRESENT; null otherwise
     * @param detail why it was refused, or which stored record it matches; empty for CREATED
     */
    public record Item(int index, String code, Action action, String id, String detail) {
    }

    /** @param dryRun whether nothing was written */
    public record Report(boolean dryRun, List<Item> items) {

        public long count(Action action) {
            return items.stream().filter(item -> item.action() == action).count();
        }

        public boolean hasRejected() {
            return count(Action.REJECTED) > 0;
        }
    }

    private final EntityObjectScope scope;
    private final EntityDefinitionLookupPort definitions;
    private final CreateEntityInstanceUseCase create;
    private final UpdateEntityInstanceUseCase update;
    private final TransactionTemplate transactions;

    /** For a caller that only adds. */
    public LoadRecordsUseCase(EntityObjectScope scope, EntityDefinitionLookupPort definitions,
                              CreateEntityInstanceUseCase create, PlatformTransactionManager transactionManager) {
        this(scope, definitions, create, null, transactionManager);
    }

    @Autowired
    public LoadRecordsUseCase(EntityObjectScope scope, EntityDefinitionLookupPort definitions,
                              CreateEntityInstanceUseCase create, UpdateEntityInstanceUseCase update,
                              PlatformTransactionManager transactionManager) {
        this.update = update;
        this.scope = scope;
        this.definitions = definitions;
        this.create = create;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * Loads the batch. Records refused on their own do not stop the others: the report says what happened to each.
     *
     * @param dryRun when true, the report says what would happen and nothing is kept
     */
    public Report load(String orgKey, List<RecordInput> records, boolean dryRun) {
        return load(orgKey, records, Mode.ADD, dryRun);
    }

    /**
     * As {@link #load(String, List, boolean)}, in the given mode. UPSERT changes a stored record that has the same natural key
     * to the file's values: the attributes the file names are set, the others stay, and the record keeps its id, so what
     * refers to it stays valid. A record without a natural key cannot be matched and is only ever added.
     */
    public Report load(String orgKey, List<RecordInput> records, Mode mode, boolean dryRun) {
        return transactions.execute(status -> {
            Report report = apply(orgKey, records, mode, dryRun);
            if (dryRun) {
                status.setRollbackOnly();
            }
            return report;
        });
    }

    /**
     * Loads a starter's records, against what the starter recorded before ({@code baseline}: record key to fingerprint; empty
     * on a first install). A record the starter wrote is refreshed while its fingerprint still matches what the starter recorded,
     * and kept when the organization changed it; a record the starter never wrote is left as it is; a new one is created. The
     * records the starter owns afterwards are returned, so they can be recorded. Nothing is removed.
     */
    public StarterOutcome loadFor(String orgKey, List<RecordInput> records, Map<String, String> baseline, boolean dryRun) {
        return transactions.execute(status -> {
            List<RecordState> owned = new ArrayList<>();
            Report report = apply(orgKey, records, Mode.ADD, dryRun, baseline, owned);
            if (dryRun) {
                status.setRollbackOnly();
            }
            return new StarterOutcome(report, owned);
        });
    }

    /** What a starter's load did: the report, and the records the starter owns afterwards. */
    public record StarterOutcome(Report report, List<RecordState> owned) {
    }

    private Report apply(String orgKey, List<RecordInput> records, Mode mode, boolean dryRun) {
        return apply(orgKey, records, mode, dryRun, null, new ArrayList<>());
    }

    /** @param baseline the starter's recorded records, or null for a load that is not a starter's */
    private Report apply(String orgKey, List<RecordInput> records, Mode mode, boolean dryRun, Map<String, String> baseline,
                         List<RecordState> owned) {
        RecordPlanner.Ordering ordering = RecordPlanner.order(records);
        Map<Integer, String> ids = new HashMap<>();
        Set<Integer> refused = new HashSet<>();
        Item[] items = new Item[records.size()];
        for (int index : ordering.order()) {
            Item item = loadOne(orgKey, records, index, ordering.cannotLoad().get(index), mode, ids, refused, baseline, owned);
            if (item.action() == Action.REJECTED) {
                refused.add(index);
            }
            items[index] = item;
        }
        return new Report(dryRun, List.of(items));
    }

    private Item loadOne(String orgKey, List<RecordInput> records, int index, String cannotLoad, Mode mode,
                         Map<Integer, String> ids, Set<Integer> refused, Map<String, String> baseline, List<RecordState> owned) {
        RecordInput input = records.get(index);
        if (cannotLoad != null) {
            return rejected(index, input.code(), cannotLoad);
        }
        Optional<EntityDefinitionView> definition = definitions.findByCode(orgKey, input.code());
        if (definition.isEmpty()) {
            return rejected(index, input.code(), "there is no entity definition '" + input.code() + "'");
        }
        try {
            Map<String, Object> payload = RecordPlanner.resolve(input.payload(), ref ->
                    resolve(orgKey, records, ref, ids, refused));
            Optional<Match> stored = storedMatch(orgKey, definition.get(), payload);
            if (baseline != null) {
                return starterLoad(orgKey, index, input.code(), definition.get(), payload, stored, baseline, owned, ids);
            }
            if (stored.isPresent()) {
                Item item = mode == Mode.UPSERT ? upsert(orgKey, index, input.code(), stored.get().object(), payload)
                        : alreadyPresent(index, definition.get(), stored.get());
                ids.put(index, item.id());
                return item;
            }
            EntityObject created = create.create(orgKey, input.code(), payload);
            ids.put(index, created.getId().toString());
            return new Item(index, input.code(), Action.CREATED, created.getId().toString(), "");
        } catch (Refusal | IllegalArgumentException | ValidationException | ConflictException e) {
            return rejected(index, input.code(), e.getMessage());
        }
    }

    /**
     * One record of a starter's file. Not the starter's (no fingerprint recorded for it): left as it is. The starter's, and
     * unchanged by the organization: refreshed to the file's values and recorded with the new fingerprint. The starter's, but
     * changed by the organization: kept, and its recorded fingerprint stays, so it still shows as changed.
     */
    private Item starterLoad(String orgKey, int index, String code, EntityDefinitionView definition, Map<String, Object> payload,
                             Optional<Match> stored, Map<String, String> baseline, List<RecordState> owned, Map<Integer, String> ids) {
        if (stored.isEmpty()) {
            EntityObject created = create.create(orgKey, code, payload);
            ids.put(index, created.getId().toString());
            recordKeyOf(definition, payload).ifPresent(key ->
                    owned.add(new RecordState(key, fingerprintOf(created.getPayload()))));
            return new Item(index, code, Action.CREATED, created.getId().toString(), "");
        }
        EntityObject object = stored.get().object();
        ids.put(index, object.getId().toString());
        String key = recordKeyOf(definition, payload).orElse(null);
        String recorded = key == null ? null : baseline.get(key);
        if (recorded == null) {
            return alreadyPresent(index, definition, stored.get());
        }
        if (!recorded.equals(fingerprintOf(object.getPayload()))) {
            return new Item(index, code, Action.KEPT, object.getId().toString(),
                    "changed by the organization, so its version stays");
        }
        Optional<EntityObject> refreshed = refresh(orgKey, code, object, payload);
        owned.add(new RecordState(key, fingerprintOf(refreshed.map(EntityObject::getPayload).orElse(object.getPayload()))));
        return refreshed
                .map(updated -> new Item(index, code, Action.UPDATED, updated.getId().toString(), ""))
                .orElseGet(() -> new Item(index, code, Action.ALREADY_PRESENT, object.getId().toString(), "unchanged"));
    }

    /** The first natural key the payload has every value of, named as {@link RecordPlanner#keyOf} names it; empty without one. */
    private static Optional<String> recordKeyOf(EntityDefinitionView definition, Map<String, Object> payload) {
        return definition.identifiers().stream()
                .map(attributes -> RecordPlanner.keyOf(definition.code(), attributes, payload))
                .flatMap(Optional::stream)
                .findFirst();
    }

    /**
     * A hash of a stored payload, taken just after the write: what a record is compared with on the next upgrade. Derived
     * values the write adds are part of it, so the same stored payload always gives the same hash.
     */
    static String fingerprintOf(Map<String, Object> payload) {
        String canonical = CanonicalJson.of(payload == null ? Map.of() : payload, Set.of());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** The id a reference resolves to: a record of this batch, already loaded, or a stored one. */
    private String resolve(String orgKey, List<RecordInput> records, Ref ref, Map<Integer, String> ids, Set<Integer> refused) {
        Optional<Integer> target = RecordPlanner.findTarget(records, ref);
        if (target.isPresent()) {
            if (refused.contains(target.get()) || !ids.containsKey(target.get())) {
                throw new Refusal("refers to a '" + ref.entity() + "' record of this file that was not loaded");
            }
            return ids.get(target.get());
        }
        return scope.findAll(orgKey, ref.entity()).stream()
                .filter(stored -> !stored.isRetired() && RecordPlanner.matches(stored.getPayload(), ref))
                .findFirst()
                .map(stored -> stored.getId().toString())
                .orElseThrow(() -> new Refusal("refers to a '" + ref.entity() + "' that does not exist"));
    }

    /** The stored record that already has one of the definition's natural keys, if any. */
    private Optional<Match> storedMatch(String orgKey, EntityDefinitionView definition, Map<String, Object> payload) {
        List<EntityObject> stored = scope.findAll(orgKey, definition.code());
        for (List<String> key : definition.identifiers()) {
            for (EntityObject other : stored) {
                if (!other.isRetired() && RecordPlanner.sameKey(other.getPayload(), payload, key)) {
                    return Optional.of(new Match(other, key));
                }
            }
        }
        return Optional.empty();
    }

    /** A stored record and the natural key it matched by. */
    private record Match(EntityObject object, List<String> key) {
    }

    private static Item alreadyPresent(int index, EntityDefinitionView definition, Match match) {
        return new Item(index, definition.code(), Action.ALREADY_PRESENT, match.object().getId().toString(),
                "a stored '" + definition.code() + "' has the same " + String.join(", ", match.key()));
    }

    /**
     * Sets the file's attributes on the stored record. When every one of them already holds that value the record is left
     * alone, so loading the same file twice changes nothing and bumps no version.
     */
    private Item upsert(String orgKey, int index, String code, EntityObject stored, Map<String, Object> payload) {
        return refresh(orgKey, code, stored, payload)
                .map(updated -> new Item(index, code, Action.UPDATED, updated.getId().toString(), ""))
                .orElseGet(() -> new Item(index, code, Action.ALREADY_PRESENT, stored.getId().toString(), "unchanged"));
    }

    /**
     * Sets the file's attributes on a stored record, the others kept. Empty when the file changes nothing, so loading the same
     * file twice writes nothing and bumps no version; otherwise the updated record.
     */
    private Optional<EntityObject> refresh(String orgKey, String code, EntityObject stored, Map<String, Object> payload) {
        if (update == null) {
            throw new IllegalArgumentException("this load cannot update records");
        }
        Map<String, Object> current = stored.getPayload() == null ? Map.of() : stored.getPayload();
        boolean same = payload.entrySet().stream().allMatch(entry -> Objects.equals(current.get(entry.getKey()), entry.getValue()));
        if (same) {
            return Optional.empty();
        }
        Map<String, Object> merged = new HashMap<>(current);
        merged.putAll(payload);
        return Optional.of(update.update(orgKey, code, stored.getId(), stored.getVersion(), merged));
    }

    private static Item rejected(int index, String code, String reason) {
        return new Item(index, code, Action.REJECTED, null, reason);
    }

    /** A record that cannot be written because of its references; the message says why. */
    private static final class Refusal extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Refusal(String message) {
            super(message);
        }
    }
}
