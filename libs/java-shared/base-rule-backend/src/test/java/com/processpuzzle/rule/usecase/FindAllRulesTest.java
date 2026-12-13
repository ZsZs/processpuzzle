package com.processpuzzle.rule.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Collection;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Mirrors {@code FindAllAppDefinitionsTest} in base-app-backend. */
class FindAllRulesTest {

    private RuleDefinitionRepository repository;
    private FindAllRules findAllRules;

    @BeforeEach
    void setUp() {
        repository = mock(RuleDefinitionRepository.class);
        findAllRules = new FindAllRules(repository);
    }

    @Test
    void alwaysQueriesWithASpecification_soTheTenantFilterCanNeverBeSkipped() {
        when(repository.findAll(specArg(), any(Pageable.class))).thenReturn(emptyPage());

        findAllRules.execute("demo", Channel.DRAFT, null, null, null, null, null);

        verify(repository).findAll(specCaptor().capture(), any(Pageable.class));
        verify(repository, never()).findAll(any(Pageable.class));
    }

    @Test
    void defaultsToTheFirstPageOfTwentyUnsorted() {
        when(repository.findAll(specArg(), any(Pageable.class))).thenReturn(emptyPage());

        findAllRules.execute("demo", Channel.DRAFT, null, null, null, null, null);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(specArg(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort().isSorted()).isFalse();
    }

    @Test
    void contextIsCombinedWithTheTenantSpecification() {
        when(repository.findAll(specArg(), any(Pageable.class))).thenReturn(emptyPage());

        findAllRules.execute("demo", Channel.DRAFT, "Order", null, null, null, null);

        ArgumentCaptor<Specification<RuleDefinition>> spec = specCaptor();
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(spec.capture(), pageable.capture());
        assertThat(spec.getValue()).isNotNull();
        assertThat(pageable.getValue().getSort().isSorted()).isFalse();
    }

    @Test
    void orderIsParsedIntoTheSort() {
        when(repository.findAll(specArg(), any(Pageable.class))).thenReturn(emptyPage());

        findAllRules.execute("demo", Channel.DRAFT, null, null, "name,desc", null, null);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(specArg(), pageable.capture());
        assertThat(pageable.getValue().getSort()).containsExactly(Sort.Order.desc("name"));
    }

    @Test
    void pageAndSizeAreForwarded() {
        when(repository.findAll(specArg(), any(Pageable.class))).thenReturn(emptyPage());

        findAllRules.execute("demo", Channel.DRAFT, null, null, null, 3, 5);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(specArg(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(3);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
    }

    @Test
    void whereAndContextAreCombinedIntoSingleSpec() {
        when(repository.findAll(specArg(), any(Pageable.class))).thenReturn(emptyPage());

        findAllRules.execute("demo", Channel.DRAFT, "Order", "enabled==true", null, null, null);

        ArgumentCaptor<Specification<RuleDefinition>> spec = specCaptor();
        verify(repository).findAll(spec.capture(), any(Pageable.class));
        assertThat(spec.getValue()).isNotNull();
    }

    @Test
    void aMemberListsReleasedRulesFromItsCommonToo() {
        Set<Object> orgKeys = orgKeysQueried(new FindAllRules(repository, directoryWithCommon()), Channel.RELEASED);

        assertThat(orgKeys).containsExactlyInAnyOrder("member", "common");
    }

    @Test
    void aMemberDoesNotListDraftRulesFromItsCommon() {
        Set<Object> orgKeys = orgKeysQueried(new FindAllRules(repository, directoryWithCommon()), Channel.DRAFT);

        assertThat(orgKeys).containsExactly("member");
    }

    @Test
    void invalidWhereBubblesAsIllegalArgumentBeforeAnyQuery() {
        try {
            findAllRules.execute("demo", Channel.DRAFT, null, "context==", null, null, null);
        } catch (IllegalArgumentException expected) {
            assertThat(expected).hasMessageStartingWith("Invalid RSQL");
            verifyNoInteractions(repository);
            return;
        }
        throw new AssertionError("expected IllegalArgumentException");
    }

    private static Page<RuleDefinition> emptyPage() {
        return new PageImpl<>(List.of());
    }

    private ObjectProvider<DataSpaceDirectory> directoryWithCommon() {
        DataSpaceDirectory directory = mock(DataSpaceDirectory.class);
        when(directory.commonsOf("member")).thenReturn(Set.of("common"));
        @SuppressWarnings("unchecked")
        ObjectProvider<DataSpaceDirectory> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(directory);
        return provider;
    }

    /** Runs the listing and evaluates its organization scope against a stub criteria, returning the admitted keys. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Set<Object> orgKeysQueried(FindAllRules useCase, Channel channel) {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage());
        Page<RuleDefinition> page = useCase.execute("member", channel, null, null, null, null, null);
        assertThat(page).isNotNull();

        ArgumentCaptor<Specification> captor = ArgumentCaptor.forClass(Specification.class);
        verify(repository).findAll(captor.capture(), any(Pageable.class));
        Root root = mock(Root.class);
        Path orgKeyPath = mock(Path.class);
        when(root.get("orgKey")).thenReturn(orgKeyPath);
        when(root.get("channel")).thenReturn(mock(Path.class));
        ArgumentCaptor<Collection> keys = ArgumentCaptor.forClass(Collection.class);
        captor.getValue().toPredicate(root, mock(CriteriaQuery.class), mock(CriteriaBuilder.class));
        verify(orgKeyPath).in(keys.capture());
        return Set.copyOf(keys.getValue());
    }

    @SuppressWarnings("unchecked")
    private static Specification<RuleDefinition> specArg() {
        return any(Specification.class);
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<Specification<RuleDefinition>> specCaptor() {
        return ArgumentCaptor.forClass(Specification.class);
    }
}
