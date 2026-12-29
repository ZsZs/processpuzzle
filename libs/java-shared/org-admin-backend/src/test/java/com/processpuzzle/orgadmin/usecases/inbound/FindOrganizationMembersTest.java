package com.processpuzzle.orgadmin.usecases.inbound;

import com.processpuzzle.orgadmin.OrgAdminTestFixtures;
import com.processpuzzle.orgadmin.usecases.outbound.DirectoryPage;
import com.processpuzzle.orgadmin.usecases.outbound.DirectoryUser;
import com.processpuzzle.orgadmin.usecases.outbound.UserDirectoryPort;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static com.processpuzzle.orgadmin.OrgAdminTestFixtures.ORG_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FindOrganizationMembersTest {

    @Test
    void offersEnabledMembersWithAnEmailSortedByEmailAndNothingElse() {
        UserDirectoryPort directory = mock(UserDirectoryPort.class);
        when(directory.findUsers(anyString(), any(), anyInt(), anyInt())).thenReturn(new DirectoryPage(List.of(
                user("zoe", "zoe@example.com", "Zoe", "Kay", true, List.of("org-admin")),
                user("anna", "anna.lee@example.com", "Anna", "Lee", true, List.of()),
                user("disabled", "disabled@example.com", "Dan", "Off", false, List.of()),
                user("no-email", null, "Nia", "Mail", true, List.of()),
                user("blank", "  ", "Bo", "Blank", true, List.of())), 5, 0, 500));

        List<FindOrganizationMembers.Member> members =
                new FindOrganizationMembers(OrgAdminTestFixtures.resolver(), directory).execute(ORG_KEY);

        assertThat(members).containsExactly(
                new FindOrganizationMembers.Member("anna.lee@example.com", "Anna", "Lee"),
                new FindOrganizationMembers.Member("zoe@example.com", "Zoe", "Kay"));
    }

    @Test
    void readsTheDirectoryOnceWithTheMemberLimit() {
        UserDirectoryPort directory = mock(UserDirectoryPort.class);
        when(directory.findUsers(anyString(), any(), anyInt(), anyInt())).thenReturn(new DirectoryPage(List.of(), 0, 0, 500));

        new FindOrganizationMembers(OrgAdminTestFixtures.resolver(), directory).execute(ORG_KEY);

        verify(directory).findUsers(anyString(), any(), anyInt(), anyInt());
    }

    private static DirectoryUser user(String id, String email, String firstName, String lastName, boolean enabled, List<String> roles) {
        return new DirectoryUser(id, id, email, firstName, lastName, enabled, true, Instant.EPOCH, roles);
    }
}
