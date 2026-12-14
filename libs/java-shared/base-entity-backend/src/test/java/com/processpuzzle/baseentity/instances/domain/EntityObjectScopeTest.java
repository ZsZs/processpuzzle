package com.processpuzzle.baseentity.instances.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.common.ForbiddenException;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.core.definition.HostEntityTypes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EntityObjectScopeTest {

    private static final String ORG = "acme";
    private static final String OTHER_ORG = "globex";

    @Mock
    private EntityObjectRepository repository;

    @Mock
    private EntityDefinitionLookupPort definitions;

    private EntityObjectScope scope;

    private final UUID id = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        scope = new EntityObjectScope(repository, definitions);
    }

    private EntityObject object(String orgKey, String code) {
        return EntityObject.builder().id(id).orgKey(orgKey).entityDefinitionCode(code).version(0L).build();
    }

    /** A tenant type is stored under the request's own organization. */
    @Test
    void storageOrgKey_isTheRequestOrganization() {
        assertThat(scope.storageOrgKey(ORG, "order")).isEqualTo(ORG);
        assertThat(scope.storageOrgKey(OTHER_ORG, "order")).isEqualTo(OTHER_ORG);
    }

    @Test
    void find_returnsTheOrganizationsObjectOfThatType() {
        EntityObject order = object(ORG, "order");
        when(repository.findByIdAndOrgKey(id, ORG)).thenReturn(Optional.of(order));

        assertThat(scope.find(ORG, "order", id)).containsSame(order);
    }

    /** The repository is asked within the request's organization, so another org's object never comes back. */
    @Test
    void find_hidesAnotherOrganizationsObject() {
        when(repository.findByIdAndOrgKey(id, OTHER_ORG)).thenReturn(Optional.empty());

        assertThat(scope.find(OTHER_ORG, "order", id)).isEmpty();
        verify(repository).findByIdAndOrgKey(id, OTHER_ORG);
    }

    @Test
    void find_hidesAnObjectOfAnotherType() {
        when(repository.findByIdAndOrgKey(id, ORG)).thenReturn(Optional.of(object(ORG, "order")));

        assertThat(scope.find(ORG, "partner", id)).isEmpty();
    }

    @Test
    void findSnapshotPayload_usesAHostEntityTypeWhenNoEntityObjectExists() {
        UUID documentId = UUID.randomUUID();
        HostEntityTypes documents = new HostEntityTypes() {
            @Override
            public Set<String> names() {
                return Set.of("Document");
            }

            @Override
            public Optional<Map<String, Object>> findVisiblePayload(String orgKey, String entityType, UUID referencedId) {
                return ORG.equals(orgKey) && "Document".equals(entityType) && documentId.equals(referencedId)
                    ? Optional.of(Map.of("title", "Notice of Race"))
                    : Optional.empty();
            }
        };
        EntityObjectScope scopeWithHostEntities = new EntityObjectScope(repository, definitions, null, List.of(documents));
        when(repository.findByIdAndOrgKey(documentId, ORG)).thenReturn(Optional.empty());

        assertThat(scopeWithHostEntities.findSnapshotPayload(ORG, "Document", documentId))
            .contains(Map.of("title", "Notice of Race"));
    }

    @Test
    void findAll_queriesByTheScopedOrganization() {
        List<EntityObject> orders = List.of(object(ORG, "order"));
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "order")).thenReturn(orders);

        assertThat(scope.findAll(ORG, "order")).containsExactlyElementsOf(orders);
    }

    /** Only an object whose payload the rewrite changes is written. */
    @Test
    void rewriteAll_writesTheObjectsItChanges_only() {
        EntityObject open = object(ORG, "order");
        open.setPayload(new LinkedHashMap<>(Map.of("status", "OPEN")));
        EntityObject done = EntityObject.builder().id(UUID.randomUUID()).orgKey(ORG).entityDefinitionCode("order")
            .version(0L).payload(new LinkedHashMap<>(Map.of("status", "DONE"))).build();
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "order")).thenReturn(List.of(open, done));

        long written = scope.rewriteAll(ORG, "order", payload -> {
            payload.replace("status", "OPEN", "SUBMITTED");
            return payload;
        });

        assertThat(written).isEqualTo(1);
        assertThat(open.getPayload()).containsEntry("status", "SUBMITTED");
        verify(repository).save(open);
        verify(repository, never()).save(done);
    }

    @Test
    void existsAny_queriesByTheScopedOrganization() {
        when(repository.existsByOrgKeyAndEntityDefinitionCode(ORG, "order")).thenReturn(true);
        when(repository.existsByOrgKeyAndEntityDefinitionCode(OTHER_ORG, "order")).thenReturn(false);

        assertThat(scope.existsAny(ORG, "order")).isTrue();
        assertThat(scope.existsAny(OTHER_ORG, "order")).isFalse();
    }

    @Test
    void storageOrgKey_ofASharedType_isTheCommon() {
        when(definitions.sharedFrom(ORG, "asset")).thenReturn(Optional.of("starter-common"));

        assertThat(scope.storageOrgKey(ORG, "asset")).isEqualTo("starter-common");
    }

    @Test
    void find_ofASharedType_readsTheCommonsObject() {
        when(definitions.sharedFrom(ORG, "asset")).thenReturn(Optional.of("starter-common"));
        EntityObject asset = object("starter-common", "asset");
        when(repository.findByIdAndOrgKey(id, "starter-common")).thenReturn(Optional.of(asset));

        assertThat(scope.find(ORG, "asset", id)).contains(asset);
    }

    @Test
    void requireWritable_refusesAMemberWritingASharedType() {
        when(definitions.sharedFrom(ORG, "asset")).thenReturn(Optional.of("starter-common"));

        assertThatThrownBy(() -> scope.requireWritable(ORG, "asset")).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void requireWritable_letsTheCommonWriteItsOwnType() {
        when(definitions.sharedFrom("starter-common", "asset")).thenReturn(Optional.empty());

        assertThat(scope.requireWritable("starter-common", "asset")).isEqualTo("starter-common");
    }

    /** A retired object keeps resolving by id, but the lists leave it out. */
    @Test
    void findAll_leavesRetiredObjectsOut_andFindStillResolvesThem() {
        EntityObject live = object(ORG, "order");
        EntityObject retired = object(ORG, "order");
        retired.setRetiredAt(java.time.Instant.now());
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "order")).thenReturn(List.of(live, retired));
        when(repository.findByIdAndOrgKey(id, ORG)).thenReturn(Optional.of(retired));

        assertThat(scope.findAll(ORG, "order")).containsExactly(live);
        assertThat(scope.find(ORG, "order", id)).containsSame(retired);
    }

    @Test
    void referringOrgKeys_areTheOrganizationAndItsCommon() {
        when(definitions.sharedFrom(ORG, "asset")).thenReturn(Optional.of("common"));

        assertThat(scope.referringOrgKeys(ORG, "asset")).containsExactly(ORG, "common");
        assertThat(scope.referringOrgKeys(ORG, "order")).containsExactly(ORG);
    }

    /** The validity of a type whose periods are the two attributes of a rate, one series per code. */
    private static EntityDefinitionView rateDefinition() {
        return new EntityDefinitionView("tax-rate", false, List.of(), null, null,
            List.of(List.of("rateCode", "validFrom")), new EntityDefinitionView.Validity("validFrom", "validTo"));
    }

    private EntityObject rate(UUID rateId, String code, String from, String to) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rateCode", code);
        payload.put("validFrom", from);
        if (to != null) {
            payload.put("validTo", to);
        }
        return EntityObject.builder().id(rateId).orgKey(ORG).entityDefinitionCode("tax-rate").version(0L).payload(payload).build();
    }

    @Test
    void validityOf_isThePeriodAttributesOfTheType() {
        when(definitions.findByCode(ORG, "tax-rate")).thenReturn(Optional.of(rateDefinition()));

        assertThat(scope.validityOf(ORG, "tax-rate")).contains(new EntityDefinitionView.Validity("validFrom", "validTo"));
    }

    @Test
    void validityOf_isEmptyForATypeWithoutValidity() {
        when(definitions.findByCode(ORG, "order")).thenReturn(Optional.of(new EntityDefinitionView("order", false, List.of())));

        assertThat(scope.validityOf(ORG, "order")).isEmpty();
    }

    @Test
    void requireNoOverlap_refusesAPeriodThatOverlapsALiveRecordOfTheSameSeries() {
        when(definitions.findByCode(ORG, "tax-rate")).thenReturn(Optional.of(rateDefinition()));
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "tax-rate"))
            .thenReturn(List.of(rate(UUID.randomUUID(), "VAT", "2020-01-01", "2023-12-31")));
        Map<String, Object> payload = Map.of("rateCode", "VAT", "validFrom", "2023-06-01");

        assertThatThrownBy(() -> scope.requireNoOverlap(ORG, "tax-rate", payload, null))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("overlaps")
            .hasMessageContaining("2020-01-01");
    }

    @Test
    void requireNoOverlap_letsAPeriodOverlapARecordOfAnotherSeries() {
        when(definitions.findByCode(ORG, "tax-rate")).thenReturn(Optional.of(rateDefinition()));
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "tax-rate"))
            .thenReturn(List.of(rate(UUID.randomUUID(), "VAT", "2020-01-01", null)));
        Map<String, Object> payload = Map.of("rateCode", "BOOK", "validFrom", "2021-01-01");

        assertThatCode(() -> scope.requireNoOverlap(ORG, "tax-rate", payload, null)).doesNotThrowAnyException();
    }

    @Test
    void requireNoOverlap_letsAPeriodStartTheDayAfterAnotherEnds() {
        when(definitions.findByCode(ORG, "tax-rate")).thenReturn(Optional.of(rateDefinition()));
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "tax-rate"))
            .thenReturn(List.of(rate(UUID.randomUUID(), "VAT", "2020-01-01", "2023-12-31")));
        Map<String, Object> payload = Map.of("rateCode", "VAT", "validFrom", "2024-01-01");

        assertThatCode(() -> scope.requireNoOverlap(ORG, "tax-rate", payload, null)).doesNotThrowAnyException();
    }

    @Test
    void requireNoOverlap_doesNotCountTheRecordBeingWritten() {
        when(definitions.findByCode(ORG, "tax-rate")).thenReturn(Optional.of(rateDefinition()));
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "tax-rate"))
            .thenReturn(List.of(rate(id, "VAT", "2020-01-01", "2023-12-31")));
        Map<String, Object> payload = Map.of("rateCode", "VAT", "validFrom", "2020-01-01", "validTo", "2023-06-30");

        assertThatCode(() -> scope.requireNoOverlap(ORG, "tax-rate", payload, id)).doesNotThrowAnyException();
    }

    @Test
    void requireNoOverlap_ignoresARetiredRecord() {
        EntityObject retired = rate(UUID.randomUUID(), "VAT", "2020-01-01", null);
        retired.setRetiredAt(java.time.Instant.now());
        when(definitions.findByCode(ORG, "tax-rate")).thenReturn(Optional.of(rateDefinition()));
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "tax-rate")).thenReturn(List.of(retired));
        Map<String, Object> payload = Map.of("rateCode", "VAT", "validFrom", "2021-01-01");

        assertThatCode(() -> scope.requireNoOverlap(ORG, "tax-rate", payload, null)).doesNotThrowAnyException();
    }

    @Test
    void requireNoOverlap_leavesATypeWithoutValidityAlone() {
        scope.requireNoOverlap(ORG, "order", Map.of("rateCode", "VAT"), null);

        verify(repository, never()).findAllByOrgKeyAndEntityDefinitionCode(ORG, "order");
    }

    @Test
    void idsValidOn_isTheLiveRecordsWhosePeriodHoldsTheDay() {
        UUID current = UUID.randomUUID();
        UUID past = UUID.randomUUID();
        UUID retiredId = UUID.randomUUID();
        EntityObject retired = rate(retiredId, "VAT", "2024-01-01", null);
        retired.setRetiredAt(java.time.Instant.now());
        when(repository.findAllByOrgKeyAndEntityDefinitionCode(ORG, "tax-rate")).thenReturn(List.of(
            rate(current, "VAT", "2024-01-01", null),
            rate(past, "VAT", "2020-01-01", "2023-12-31"),
            retired));

        assertThat(scope.idsValidOn(ORG, "tax-rate", new EntityDefinitionView.Validity("validFrom", "validTo"),
            java.time.LocalDate.parse("2025-06-01"))).containsExactly(current);
    }
}
