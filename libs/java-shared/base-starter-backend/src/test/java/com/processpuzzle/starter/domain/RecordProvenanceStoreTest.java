package com.processpuzzle.starter.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.RecordState;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

class RecordProvenanceStoreTest {

    private static final String ORG = "acme";
    private static final String STARTER = "inv";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final StarterRecordProvenanceRepository repository = mock(StarterRecordProvenanceRepository.class);
    private final RecordProvenanceStore store = new RecordProvenanceStore(repository, provider(Clock.fixed(NOW, ZoneOffset.UTC)));

    @Test
    void theBaselineIsWhatTheStarterRecordedByRecordKey() {
        StarterRecordProvenance row = new StarterRecordProvenance(ORG, STARTER, "boat-class\u0001name\u0001470");
        row.recordWrite("abc", "0.1.3", NOW, "alice");
        when(repository.findByOrgKeyAndStarterId(ORG, STARTER)).thenReturn(List.of(row));

        assertThat(store.baselineOf(ORG, STARTER)).containsExactly(java.util.Map.entry("boat-class\u0001name\u0001470", "abc"));
    }

    @Test
    void aRecordWrittenAgainReplacesItsFingerprintAndKeepsItsRow() {
        StarterRecordProvenance existing = new StarterRecordProvenance(ORG, STARTER, "k");
        existing.recordWrite("old", "0.1.2", NOW.minusSeconds(60), "alice");
        when(repository.findByOrgKeyAndStarterIdAndRecordKey(ORG, STARTER, "k")).thenReturn(Optional.of(existing));

        store.record(ORG, STARTER, "0.1.3", List.of(new RecordState("k", "new")), "bob");

        assertThat(existing.getFingerprint()).isEqualTo("new");
        assertThat(existing.getStarterVersion()).isEqualTo("0.1.3");
        assertThat(existing.getWrittenBy()).isEqualTo("bob");
        assertThat(existing.getWrittenAt()).isEqualTo(NOW);
        verify(repository).save(existing);
    }

    @Test
    void aNewRecordGetsANewRow() {
        when(repository.findByOrgKeyAndStarterIdAndRecordKey(ORG, STARTER, "k")).thenReturn(Optional.empty());

        store.record(ORG, STARTER, "0.1.3", List.of(new RecordState("k", "fp")), null);

        ArgumentCaptor<StarterRecordProvenance> saved = ArgumentCaptor.forClass(StarterRecordProvenance.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getRecordKey()).isEqualTo("k");
        assertThat(saved.getValue().getFingerprint()).isEqualTo("fp");
        assertThat(saved.getValue().getStarterId()).isEqualTo(STARTER);
    }

    private static <T> ObjectProvider<T> provider(T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        factory.addBean("bean", bean);
        @SuppressWarnings("unchecked")
        Class<T> type = (Class<T>) bean.getClass();
        return factory.getBeanProvider(type);
    }
}
