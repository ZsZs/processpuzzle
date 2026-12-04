package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectRepository;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.baseentity.instances.usecases.outbound.RsqlToInstanceSpecificationPort;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

/**
 * The validity filter of a list: a type with validity lists the records valid on the day asked for, and a type without it
 * is not filtered. The filter is a specification, so the tests build the query it would add and check what it asks.
 */
@ExtendWith(MockitoExtension.class)
class SearchEntityInstancesUseCaseTest {

    private static final String ORG = "acme";
    private static final String CODE = "tax-rate";
    private static final EntityDefinitionView.Validity PERIOD = new EntityDefinitionView.Validity("validFrom", "validTo");

    @Mock private EntityObjectRepository repository;
    @Mock private EntityObjectScope scope;
    @Mock private RsqlToInstanceSpecificationPort rsql;
    @Mock private Root<EntityObject> root;
    @Mock private CriteriaQuery<?> query;
    @Mock private CriteriaBuilder cb;

    private SearchEntityInstancesUseCase search;

    @BeforeEach
    void setUp() {
        search = new SearchEntityInstancesUseCase(repository, scope, rsql);
        when(rsql.toSpecification(anyString(), any(), anyString())).thenReturn((root, query, cb) -> null);
        when(scope.storageOrgKey(ORG, CODE)).thenReturn(ORG);
    }

    /** Runs the search and returns the specification it handed the repository, so its predicate can be built. */
    @SuppressWarnings("unchecked")
    private Specification<EntityObject> specificationOf(LocalDate asOf) {
        search.search(ORG, CODE, null, PageRequest.of(0, 20), false, asOf);
        ArgumentCaptor<Specification<EntityObject>> captor = ArgumentCaptor.forClass(Specification.class);
        verify(repository).findAll(captor.capture(), any(org.springframework.data.domain.Pageable.class));
        return captor.getValue();
    }

    @Test
    void aTypeWithoutValidityIsNotFilteredByDay() {
        when(scope.validityOf(ORG, CODE)).thenReturn(Optional.empty());

        specificationOf(LocalDate.parse("2025-06-01")).toPredicate(root, (CriteriaQuery) query, cb);

        verify(scope, never()).idsValidOn(anyString(), anyString(), any(), any());
    }

    @Test
    void aTypeWithValidityListsTheRecordsValidOnTheDayAskedFor() {
        UUID current = UUID.randomUUID();
        Path<Object> id = mock(Path.class);
        doReturn(id).when(root).get(anyString());
        when(scope.validityOf(ORG, CODE)).thenReturn(Optional.of(PERIOD));
        when(scope.idsValidOn(ORG, CODE, PERIOD, LocalDate.parse("2025-06-01"))).thenReturn(Set.of(current));

        specificationOf(LocalDate.parse("2025-06-01")).toPredicate(root, (CriteriaQuery) query, cb);

        verify(scope).idsValidOn(ORG, CODE, PERIOD, LocalDate.parse("2025-06-01"));
        verify(id).in(Set.of(current));
    }

    @Test
    void withoutADayTheListIsTodays() {
        Path<Object> id = mock(Path.class);
        doReturn(id).when(root).get(anyString());
        when(scope.validityOf(ORG, CODE)).thenReturn(Optional.of(PERIOD));
        when(scope.idsValidOn(eq(ORG), eq(CODE), eq(PERIOD), any(LocalDate.class))).thenReturn(Set.of());

        specificationOf(null).toPredicate(root, (CriteriaQuery) query, cb);

        ArgumentCaptor<LocalDate> day = ArgumentCaptor.forClass(LocalDate.class);
        verify(scope).idsValidOn(eq(ORG), eq(CODE), eq(PERIOD), day.capture());
        org.assertj.core.api.Assertions.assertThat(day.getValue()).isEqualTo(LocalDate.now(java.time.ZoneId.systemDefault()));
    }

    @Test
    void whenNoRecordIsValidOnTheDayTheListIsEmpty() {
        Path<Object> id = mock(Path.class);
        Predicate nothing = mock(Predicate.class);
        doReturn(id).when(root).get(anyString());
        when(cb.disjunction()).thenReturn(nothing);
        when(scope.validityOf(ORG, CODE)).thenReturn(Optional.of(PERIOD));
        when(scope.idsValidOn(ORG, CODE, PERIOD, LocalDate.parse("2019-01-01"))).thenReturn(Set.of());

        Predicate predicate = specificationOf(LocalDate.parse("2019-01-01")).toPredicate(root, (CriteriaQuery) query, cb);

        verify(cb).disjunction();
        org.assertj.core.api.Assertions.assertThat(predicate).isSameAs(nothing);
        verify(id, never()).in(List.of());
    }
}
