package com.processpuzzle.orgadmin.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrganizationDefaultsRepository extends JpaRepository<OrganizationDefaults, String> {

    /** The tenant's row, for erasing the tenant. */
    @Modifying(flushAutomatically = true)
    @Query("delete from OrganizationDefaults d where d.orgKey = :orgKey")
    int eraseByOrgKey(@Param("orgKey") String orgKey);
}
