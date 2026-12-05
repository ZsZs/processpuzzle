package com.processpuzzle.starter.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.processpuzzle.starter.domain.DataSpaceRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataSpaceDirectoryAdapterTest {

    @Mock
    private DataSpaceRepository dataSpaces;
    @InjectMocks
    private DataSpaceDirectoryAdapter directory;

    @Test
    void member_isInTheCommonOfItsStarter() {
        when(dataSpaces.findCommonKeysOf("club")).thenReturn(List.of("starter-common"));

        assertThat(directory.commonsOf("club")).containsExactly("platform-common", "starter-common");
    }

    /** An organization may install several starters, so it is a member of the common of each, in key order. */
    @Test
    void member_isInTheCommonOfEveryStarterItInstalled() {
        when(dataSpaces.findCommonKeysOf("club")).thenReturn(List.of("billing-common", "starter-common"));

        assertThat(directory.commonsOf("club")).containsExactly("billing-common", "platform-common", "starter-common");
    }

    @Test
    void organizationWithoutAStarterWithACommon_isMemberOnlyOfThePlatformCommon() {
        when(dataSpaces.findCommonKeysOf("club")).thenReturn(List.of());

        assertThat(directory.commonsOf("club")).containsExactly("platform-common");
    }

    @Test
    void theCommonItself_isNotItsOwnMember_andNotThePlatformCommonsMember() {
        when(dataSpaces.findCommonKeysOf("starter-common")).thenReturn(List.of("starter-common"));

        assertThat(directory.commonsOf("starter-common")).containsExactly("platform-common");
    }

    @Test
    void aCommonThatInstalledAnotherStartersCommonIsStillNotItsOwnMember() {
        when(dataSpaces.findCommonKeysOf("starter-common")).thenReturn(List.of("billing-common", "starter-common"));

        assertThat(directory.commonsOf("starter-common")).containsExactly("billing-common", "platform-common");
    }

    @Test
    void isCommon_asksTheRegistry() {
        when(dataSpaces.existsById("starter-common")).thenReturn(true);

        assertThat(directory.isCommon("starter-common")).isTrue();
        assertThat(directory.isCommon("club")).isFalse();
    }

    @Test
    void platformCommon_isACommonWithoutAnInstalledStarter() {
        assertThat(directory.isCommon("platform-common")).isTrue();
    }

    @Test
    void platformCommon_isNotAMemberOfItself() {
        when(dataSpaces.findCommonKeysOf("platform-common")).thenReturn(List.of());

        assertThat(directory.commonsOf("platform-common")).isEmpty();
    }

    @Test
    void membersOf_listsTheOrganizationsOfTheCommon() {
        when(dataSpaces.findMemberKeysOf("starter-common")).thenReturn(List.of("club-a", "club-b"));

        assertThat(directory.membersOf("starter-common")).containsExactly("club-a", "club-b");
    }
}
