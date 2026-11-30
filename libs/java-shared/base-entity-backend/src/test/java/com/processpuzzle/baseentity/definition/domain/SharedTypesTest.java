package com.processpuzzle.baseentity.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.Channel;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SharedTypesTest {

    private static final String COMMON = "starter-common";
    private static final String CLUB = "club";

    @Mock
    private EntityDefinitionRepository repository;

    private BaseEntityDefinition race;
    private BaseEntityDefinition lap;
    private BaseEntityDefinition fieldMark;

    @BeforeEach
    void setUp() {
        race = BaseEntityDefinition.builder().orgKey(COMMON).code("race").name("Race")
            .sharingWrite(SharingWrite.OWNER_ORG).sharingVisibility(SharingVisibility.PUBLIC).build();
        lap = BaseEntityDefinition.builder().orgKey(COMMON).code("race-lap").name("Lap").isEmbedded(true)
            .componentParents(List.of("race")).build();
        fieldMark = BaseEntityDefinition.builder().orgKey(COMMON).code("race-field-mark").name("Field mark").isEmbedded(true)
            .componentParents(List.of("race-lap")).build();
        lenient().when(repository.findByOrgKeyAndCodeAndChannel(anyString(), anyString(), eq(Channel.RELEASED))).thenReturn(Optional.empty());
    }

    private void released(BaseEntityDefinition definition) {
        when(repository.findByOrgKeyAndCodeAndChannel(definition.getOrgKey(), definition.getCode(), Channel.RELEASED))
            .thenReturn(Optional.of(definition));
    }

    @Test
    void aSharedTypeIsFoundAsItself() {
        released(race);

        assertThat(SharedTypes.sharedOrComponentIn(repository, List.of(COMMON), "race")).contains(race);
    }

    @Test
    void anEmbeddedComponentOfASharedTypeIsFound() {
        released(race);
        released(lap);

        assertThat(SharedTypes.sharedOrComponentIn(repository, List.of(COMMON), "race-lap")).contains(lap);
    }

    @Test
    void theSharingOfAComponentIsItsSharedAncestors() {
        released(race);
        released(lap);

        assertThat(SharedTypes.sharingOf(repository, lap)).contains(race);
        assertThat(SharedTypes.sharingOf(repository, fieldMark)).contains(race);
    }

    @Test
    void aComponentWhoseParentIsNotSharedIsNotFound() {
        BaseEntityDefinition privateParent = BaseEntityDefinition.builder().orgKey(CLUB).code("private-race").name("Private race").build();
        BaseEntityDefinition orphanLap = BaseEntityDefinition.builder().orgKey(CLUB).code("private-lap").name("Lap").isEmbedded(true)
            .componentParents(List.of("private-race")).build();
        released(privateParent);
        released(orphanLap);

        assertThat(SharedTypes.sharedOrComponentIn(repository, List.of(CLUB), "private-lap")).isEmpty();
        assertThat(SharedTypes.sharingOf(repository, orphanLap)).isEmpty();
    }

    @Test
    void aTenantTypeIsNotShared() {
        BaseEntityDefinition boat = BaseEntityDefinition.builder().orgKey(CLUB).code("boat").name("Boat").build();

        assertThat(SharedTypes.sharingOf(repository, boat)).isEmpty();
    }
}
