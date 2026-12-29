package com.processpuzzle.orgadmin.adapters.inbound;

import com.processpuzzle.orgadmin.model.OrganizationMember;
import com.processpuzzle.orgadmin.usecases.inbound.FindOrganizationMembers;
import com.processpuzzle.orgadmin.usecases.inbound.TenantRealmResolver;
import com.processpuzzle.orgadmin.usecases.outbound.DirectoryPage;
import com.processpuzzle.orgadmin.usecases.outbound.DirectoryUser;
import com.processpuzzle.orgadmin.usecases.outbound.UserDirectoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;

import static com.processpuzzle.orgadmin.OrgAdminTestFixtures.ORG_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemberEndpointTest {

    @Test
    void listsTheMembersAsEmailAndNamesOnly() {
        UserDirectoryPort directory = mock(UserDirectoryPort.class);
        when(directory.findUsers(anyString(), any(), anyInt(), anyInt())).thenReturn(new DirectoryPage(List.of(
                new DirectoryUser("id-1", "anna", "anna.lee@example.com", "Anna", "Lee", true, true, Instant.EPOCH, List.of("org-admin")),
                new DirectoryUser("id-2", "dan", "dan@example.com", "Dan", "Off", false, true, Instant.EPOCH, List.of())), 2, 0, 500));
        TenantRealmResolver realms = com.processpuzzle.orgadmin.OrgAdminTestFixtures.resolver();
        MemberEndpoint endpoint = new MemberEndpoint(new FindOrganizationMembers(realms, directory), new OrgAdminMapper());

        ResponseEntity<List<OrganizationMember>> response = endpoint.listMembers(ORG_KEY);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).hasSize(1);
        OrganizationMember member = response.getBody().get(0);
        assertThat(member.getEmail()).isEqualTo("anna.lee@example.com");
        assertThat(member.getFirstName()).isEqualTo("Anna");
        assertThat(member.getLastName()).isEqualTo("Lee");
    }
}
