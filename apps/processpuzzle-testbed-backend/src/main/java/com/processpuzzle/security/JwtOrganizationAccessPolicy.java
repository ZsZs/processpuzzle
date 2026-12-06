package com.processpuzzle.security;

import com.processpuzzle.core.security.CurrentPrincipal;
import com.processpuzzle.core.tenancy.OrganizationAccessDeniedException;
import com.processpuzzle.core.tenancy.PlatformOrganization;
import com.processpuzzle.core.tenancy.OrganizationAccessPolicy;
import com.processpuzzle.core.tenancy.TenantRoles;
import org.springframework.stereotype.Component;

import java.util.Collection;

/**
 * The real {@link OrganizationAccessPolicy}: the bean that finally replaces
 * {@code PermitAllOrganizationAccessPolicy} for this deployment.
 *
 * <p>The rule is the one the contracts have declared all along and nothing enforced: the
 * {@code orgKey} path segment is not an authorization decision, so it is compared against the realm
 * that issued the caller's token and answered 403 on mismatch. Editing the URL is no longer enough to
 * read another tenant's metadata.
 *
 * <h2>What an unauthenticated request gets, and why</h2>
 *
 * <p>Permitted — and this is the compromise that lets the resource server ship at all. The Angular
 * applications do not send a bearer token yet, so denying here would answer 403 to every existing
 * screen and every Playwright test. The protection for the surfaces that <em>are</em> new lives in
 * {@link SecurityConfig}'s filter chain instead, which requires authentication for
 * {@code /platform/**} and for the org-admin user-management paths regardless of this flag.
 *
 * <p>So the honest summary of this deployment's posture: <b>with</b> a token, tenant isolation is
 * enforced; <b>without</b> one, the legacy tenant API is as open as it was before. Setting
 * {@code processpuzzle.security.require-authentication: true} closes that, and any deployment
 * reachable from the internet must set it. The alternative — denying here by default — would have
 * meant shipping a resource server that nobody could turn on because it broke everything at once.
 *
 * <h2>Design rights are not yet distinguished from access</h2>
 *
 * <p>{@link #requireDesign} applies exactly the same check as {@link #requireAccess}. Requiring
 * {@code org-admin} for authoring would be the natural next step, and is deliberately not taken here:
 * nothing today grants a designer a distinct role, so demanding one would lock every tenant out of
 * its own designer. The two methods are kept separate at the port so that tightening one later is a
 * change in this class alone.
 */
@Component
public class JwtOrganizationAccessPolicy implements OrganizationAccessPolicy {

    private final CurrentPrincipal principal;

    public JwtOrganizationAccessPolicy(CurrentPrincipal principal) {
        this.principal = principal;
    }

    @Override
    public void requireAccess(String orgKey) {
        requireTenant(orgKey);
    }

    @Override
    public void requireDesign(String orgKey) {
        requireTenant(orgKey);
    }

    /**
     * Membership plus the {@code org-admin} authority, or platform staff. An unauthenticated caller
     * is permitted, as everywhere else in this class.
     */
    @Override
    public void requireAdministration(String orgKey) {
        requireTenant(orgKey);
        if (principal.isAuthenticated() && !principal.isPlatformAdmin()
                && !principal.authorities().contains(TenantRoles.ORG_ADMIN)) {
            throw new OrganizationAccessDeniedException(orgKey);
        }
    }

    @Override
    public void requirePlatformAdmin() {
        if (!principal.isPlatformAdmin()) {
            throw new OrganizationAccessDeniedException("platform");
        }
    }

    /**
     * An empty or {@code null} collection means "any authenticated member". An unauthenticated caller
     * is treated as holding every role, consistently with {@link #requireAccess}: filtering nav items
     * away for a caller this policy has just permitted would hide entries in exactly the apps someone
     * had bothered to configure roles for.
     */
    @Override
    public boolean hasAnyRole(Collection<String> requiredRoles) {
        if (requiredRoles == null || requiredRoles.isEmpty()) {
            return true;
        }
        if (!principal.isAuthenticated()) {
            return true;
        }
        return principal.isPlatformAdmin()
                || requiredRoles.stream().anyMatch(principal.authorities()::contains);
    }

    private void requireTenant(String orgKey) {
        // The platform's own organization is staff's, whoever asks: an unauthenticated caller passes every tenant check
        // below, so this must come first or a `_global` release would be open whenever authentication is not required.
        if (PlatformOrganization.isPlatform(orgKey)) {
            requirePlatformAdmin();
            return;
        }
        if (!principal.isAuthenticated()) {
            return;
        }
        if (principal.isPlatformAdmin() || principal.isMemberOf(orgKey)) {
            return;
        }
        throw new OrganizationAccessDeniedException(orgKey);
    }
}
