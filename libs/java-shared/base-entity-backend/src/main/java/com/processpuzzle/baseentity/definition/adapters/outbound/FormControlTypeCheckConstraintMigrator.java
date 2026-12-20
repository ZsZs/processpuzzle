package com.processpuzzle.baseentity.definition.adapters.outbound;

import com.processpuzzle.baseentity.definition.domain.FormControlType;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Refreshes the Hibernate-generated form-control check when a new {@link FormControlType} is added.
 *
 * <p>{@code ddl-auto: update} does not refresh an existing check constraint after an enum grows. This migration keeps
 * the persisted constraint in step with the current enum before the default definitions are loaded.
 */
@Component
public class FormControlTypeCheckConstraintMigrator {

    private static final Logger LOG = LoggerFactory.getLogger(FormControlTypeCheckConstraintMigrator.class);
    static final String TABLE = "base_entity_attribute";
    static final String CONSTRAINT = "base_entity_attribute_form_control_type_check";
    private static final String CHECK_CLAUSES = """
        SELECT check_clause
        FROM information_schema.check_constraints
        WHERE UPPER(constraint_schema) = UPPER(current_schema())
          AND UPPER(constraint_name) = UPPER(?)
        """;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public FormControlTypeCheckConstraintMigrator(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Order(4)
    @EventListener(ApplicationReadyEvent.class)
    public void migrate() {
        try {
            int changed = migrateOnce();
            if (changed > 0) {
                LOG.info("Updated {} to include the current form control types.", CONSTRAINT);
            }
        } catch (RuntimeException e) {
            LOG.warn("Failed to update {}; the form control check is retried on the next start.", CONSTRAINT, e);
        }
    }

    int migrateOnce() {
        return Objects.requireNonNull(transaction.execute(status -> {
            List<String> clauses = jdbc.queryForList(CHECK_CLAUSES, String.class, CONSTRAINT);
            if (clauses.isEmpty() || clauses.stream().anyMatch(this::includesCurrentTypes)) {
                return 0;
            }

            // These values come only from Java enum identifiers, never from application data.
            String values = Arrays.stream(FormControlType.values())
                .map(type -> "'" + type.name() + "'")
                .collect(Collectors.joining(", "));
            jdbc.execute("ALTER TABLE " + TABLE + " DROP CONSTRAINT " + CONSTRAINT);
            // S2077 is a false positive here: every dynamic SQL fragment is a source-controlled constant or enum name.
            // The enum-derived values keep this check in sync with FormControlType without accepting user input.
            jdbc.execute("ALTER TABLE " + TABLE + " ADD CONSTRAINT " + CONSTRAINT // NOSONAR
                + " CHECK (form_control_type IN (" + values + "))");
            return 1;
        }));
    }

    private boolean includesCurrentTypes(String clause) {
        String normalized = clause.toUpperCase(Locale.ROOT);
        return Arrays.stream(FormControlType.values())
            .allMatch(type -> normalized.contains("'" + type.name() + "'"));
    }
}