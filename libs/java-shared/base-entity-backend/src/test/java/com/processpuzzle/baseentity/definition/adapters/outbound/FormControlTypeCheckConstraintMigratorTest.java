package com.processpuzzle.baseentity.definition.adapters.outbound;

import com.processpuzzle.baseentity.definition.domain.FormControlType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FormControlTypeCheckConstraintMigratorTest {

    private EmbeddedDatabase database;
    private JdbcTemplate jdbc;
    private FormControlTypeCheckConstraintMigrator migrator;

    @BeforeEach
    void setUp() {
        database = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).generateUniqueName(true).build();
        jdbc = new JdbcTemplate(database);
        migrator = new FormControlTypeCheckConstraintMigrator(jdbc, new DataSourceTransactionManager(database));
    }

    @AfterEach
    void tearDown() {
        database.shutdown();
    }

    @Test
    void migrate_staleFormControlCheck_rebuildsItFromCurrentTypes() {
        jdbc.execute("CREATE TABLE base_entity_attribute (form_control_type VARCHAR(64) NOT NULL, "
            + "CONSTRAINT base_entity_attribute_form_control_type_check CHECK (form_control_type IN ('TEXT', 'TEXTAREA'))) ");

        assertThatThrownBy(() -> insert(FormControlType.STATIC_IMAGE.name()))
            .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(migrator.migrateOnce()).isEqualTo(1);
        String checkClause = jdbc.queryForObject(
            "SELECT check_clause FROM information_schema.check_constraints WHERE UPPER(constraint_name) = UPPER(?)",
            String.class,
            FormControlTypeCheckConstraintMigrator.CONSTRAINT);
        assertThat(checkClause).contains("'STATIC_IMAGE'");
        assertThat(migrator.migrateOnce()).isZero();
    }

    private void insert(String formControlType) {
        jdbc.update("INSERT INTO base_entity_attribute (form_control_type) VALUES (?)", formControlType);
    }
}