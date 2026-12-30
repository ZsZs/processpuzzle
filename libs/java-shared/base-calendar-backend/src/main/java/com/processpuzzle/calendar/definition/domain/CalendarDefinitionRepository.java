package com.processpuzzle.calendar.definition.domain;

import com.processpuzzle.core.definition.Channel;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Finds definitions by explicit owner scope; organization operations never include starter-owned rows. */
public interface CalendarDefinitionRepository extends JpaRepository<CalendarDefinition, CalendarDefinitionKey> {

    @Query("select d from CalendarDefinition d "
            + "where d.ownerScope = com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope.ORG "
            + "and d.ownerId = :orgKey and d.definitionKey = :definitionKey and d.channel = :channel")
    Optional<CalendarDefinition> findByOrgKeyAndDefinitionKeyAndChannel(@Param("orgKey") String orgKey,
                                                                        @Param("definitionKey") String definitionKey,
                                                                        @Param("channel") Channel channel);

    @Query("select d from CalendarDefinition d "
            + "where d.ownerScope = com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope.ORG "
            + "and d.ownerId = :orgKey and d.channel = :channel order by d.definitionKey asc")
    List<CalendarDefinition> findByOrgKeyAndChannelOrderByDefinitionKeyAsc(@Param("orgKey") String orgKey,
                                                                           @Param("channel") Channel channel);

    Optional<CalendarDefinition> findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
            CalendarDefinitionOwnerScope ownerScope, String ownerId, String definitionKey, Channel channel);

    List<CalendarDefinition> findByOwnerScopeAndOwnerIdAndChannelOrderByDefinitionKeyAsc(
            CalendarDefinitionOwnerScope ownerScope, String ownerId, Channel channel);

    List<CalendarDefinition> findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
            CalendarDefinitionOwnerScope ownerScope, String ownerId);

    List<CalendarDefinition> findByOwnerScopeAndDefinitionKeyAndChannel(
            CalendarDefinitionOwnerScope ownerScope, String definitionKey, Channel channel);

    /**
     * The released row of a calendar, locked until the transaction ends. Bookings of one resource calendar take turns
     * behind this lock, so each one counts the others that are already in place.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from CalendarDefinition d "
            + "where d.ownerScope = com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope.ORG "
            + "and d.ownerId = :orgKey and d.definitionKey = :definitionKey "
            + "and d.channel = com.processpuzzle.core.definition.Channel.RELEASED")
    Optional<CalendarDefinition> lockReleased(@Param("orgKey") String orgKey, @Param("definitionKey") String definitionKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from CalendarDefinition d "
            + "where d.ownerScope = :ownerScope and d.ownerId = :ownerId "
            + "and d.definitionKey = :definitionKey and d.channel = com.processpuzzle.core.definition.Channel.RELEASED")
    Optional<CalendarDefinition> lockReleased(@Param("ownerScope") CalendarDefinitionOwnerScope ownerScope,
                                              @Param("ownerId") String ownerId,
                                              @Param("definitionKey") String definitionKey);

    /** Every definition of every tenant on the channel; retention reads the period of each. */
    List<CalendarDefinition> findByChannel(Channel channel);

    /** Every definition of a tenant in one statement, for erasing the tenant. */
    @Modifying(flushAutomatically = true)
    @Query("delete from CalendarDefinition d where d.ownerScope = com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope.ORG and d.ownerId = :orgKey")
    int eraseByOrgKey(@Param("orgKey") String orgKey);

    @Modifying(flushAutomatically = true)
    @Query("delete from CalendarDefinition d where d.ownerScope = :ownerScope and d.ownerId = :ownerId")
    int eraseByOwnerScopeAndOwnerId(@Param("ownerScope") CalendarDefinitionOwnerScope ownerScope,
                                    @Param("ownerId") String ownerId);
}
