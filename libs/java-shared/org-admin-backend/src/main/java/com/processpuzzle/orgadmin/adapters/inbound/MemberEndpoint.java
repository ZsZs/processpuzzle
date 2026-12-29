package com.processpuzzle.orgadmin.adapters.inbound;

import com.processpuzzle.core.logging.LogClass;
import com.processpuzzle.orgadmin.api.OrganizationMembersApi;
import com.processpuzzle.orgadmin.model.OrganizationMember;
import com.processpuzzle.orgadmin.usecases.inbound.FindOrganizationMembers;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** REST adapter for the members a picker may offer; a separate controller because the generated interface is. */
@RestController
@LogClass
public class MemberEndpoint implements OrganizationMembersApi {

    private final FindOrganizationMembers findOrganizationMembers;
    private final OrgAdminMapper mapper;

    public MemberEndpoint(FindOrganizationMembers findOrganizationMembers, OrgAdminMapper mapper) {
        this.findOrganizationMembers = findOrganizationMembers;
        this.mapper = mapper;
    }

    @Override
    public ResponseEntity<List<OrganizationMember>> listMembers(String orgKey) {
        return ResponseEntity.ok(mapper.toMemberList(findOrganizationMembers.execute(orgKey)));
    }
}
