package com.processpuzzle.app.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ModelMapLayoutRepository extends JpaRepository<ModelMapLayout, ModelMapLayoutKey> {

    Optional<ModelMapLayout> findByOrgKeyAndViewKey(String orgKey, String viewKey);

    @Modifying(flushAutomatically = true)
    @Query("delete from ModelMapLayout l where l.orgKey = :orgKey")
    int eraseByOrgKey(@Param("orgKey") String orgKey);
}
