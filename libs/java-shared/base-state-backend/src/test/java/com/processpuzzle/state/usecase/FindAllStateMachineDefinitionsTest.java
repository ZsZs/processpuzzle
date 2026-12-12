package com.processpuzzle.state.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.state.domain.StateMachineDefinition;
import com.processpuzzle.state.domain.StateMachineDefinitionRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import java.util.Collection;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

class FindAllStateMachineDefinitionsTest {

    private final StateMachineDefinitionRepository repository = mock(StateMachineDefinitionRepository.class);

    @Test
    void aMemberListsTheReleasedMachinesOfItsCommonToo() {
        Set<Object> orgKeys = orgKeysQueried(new FindAllStateMachineDefinitions(repository, directoryWithCommon()), Channel.RELEASED);

        assertThat(orgKeys).containsExactlyInAnyOrder("member", "common");
    }

    @Test
    void theDraftChannelStaysTheOrganizationsOwn() {
        Set<Object> orgKeys = orgKeysQueried(new FindAllStateMachineDefinitions(repository, directoryWithCommon()), Channel.DRAFT);

        assertThat(orgKeys).containsExactly("member");
    }

    @Test
    void withoutADirectoryOnlyTheOwnMachinesAreListed() {
        Set<Object> orgKeys = orgKeysQueried(new FindAllStateMachineDefinitions(repository), Channel.RELEASED);

        assertThat(orgKeys).containsExactly("member");
    }

    private ObjectProvider<DataSpaceDirectory> directoryWithCommon() {
        DataSpaceDirectory directory = mock(DataSpaceDirectory.class);
        when(directory.commonsOf("member")).thenReturn(Set.of("common"));
        @SuppressWarnings("unchecked")
        ObjectProvider<DataSpaceDirectory> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(directory);
        return provider;
    }

    /** Runs the listing and evaluates the tenant specification it built against a stub criteria, returning the org keys it admits. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Set<Object> orgKeysQueried(FindAllStateMachineDefinitions useCase, Channel channel) {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(java.util.List.of()));
        Page<StateMachineDefinition> page = useCase.execute("member", channel, null, null, null, null);
        assertThat(page).isNotNull();

        ArgumentCaptor<Specification> captor = ArgumentCaptor.forClass(Specification.class);
        verify(repository).findAll(captor.capture(), any(Pageable.class));
        Root root = mock(Root.class);
        Path orgKeyPath = mock(Path.class);
        when(root.get("orgKey")).thenReturn(orgKeyPath);
        ArgumentCaptor<Collection> keys = ArgumentCaptor.forClass(Collection.class);
        // The channel predicate is evaluated too; its path is a plain stub.
        when(root.get("channel")).thenReturn(mock(Path.class));
        captor.getValue().toPredicate(root, mock(CriteriaQuery.class), mock(CriteriaBuilder.class));
        verify(orgKeyPath).in(keys.capture());
        return Set.copyOf(keys.getValue());
    }
}
