package com.processpuzzle.calendar.definition.adapters.outbound;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Backfills owner metadata on rows created before calendar definitions had an explicit owner scope. */
@Component
@DependsOn("entityManagerFactory")
public class CalendarDefinitionOwnerScopeMigration implements InitializingBean {

    private final JdbcTemplate jdbc;

    public CalendarDefinitionOwnerScopeMigration(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void afterPropertiesSet() {
        jdbc.update("update calendar_definition set owner_scope = 'ORG', owner_id = org_key "
                + "where owner_scope is null and owner_id is null");
    }
}