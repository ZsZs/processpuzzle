package com.processpuzzle.orgadmin.usecases.inbound;

import com.processpuzzle.orgadmin.usecases.outbound.DirectoryUser;
import com.processpuzzle.orgadmin.usecases.outbound.UserDirectoryPort;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * The enabled members of an organization that may be offered in a picker — a race's principal race officer, for
 * one. Open to every member, so it returns the e-mail and the names and nothing else: no username, roles or account
 * state.
 *
 * <p>A member without an e-mail address is left out, because the picker stores the e-mail. At most
 * {@link #LIMIT} members are returned, by e-mail; the directory is read once, so a larger organization is cut short
 * rather than paged through.
 */
@Service
public class FindOrganizationMembers {

    static final int LIMIT = 500;

    private final TenantRealmResolver realms;
    private final UserDirectoryPort directory;

    public FindOrganizationMembers(TenantRealmResolver realms, UserDirectoryPort directory) {
        this.realms = realms;
        this.directory = directory;
    }

    public List<Member> execute(String orgKey) {
        String realm = realms.resolveForMember(orgKey);
        return directory.findUsers(realm, null, 0, LIMIT).content().stream()
                .filter(DirectoryUser::enabled)
                .filter(user -> user.email() != null && !user.email().isBlank())
                .map(user -> new Member(user.email(), user.firstName(), user.lastName()))
                .sorted(Comparator.comparing(Member::email))
                .limit(LIMIT)
                .toList();
    }

    /** What a member may see of another member. */
    public record Member(String email, String firstName, String lastName) {
    }
}
