package com.processpuzzle.baseentity.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.baseentity.common.JpaAuditingConfig;
import com.processpuzzle.baseentity.common.SecurityAuditorAware;
import com.processpuzzle.baseentity.definition.adapters.inbound.EntityDefinitionMapper;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.usecases.inbound.FindEntityDefinitionsByCodesUseCase;
import com.processpuzzle.core.definition.Channel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;

/**
 * What the participant lists for an export's scope: every code the organization holds in either revision, once, and
 * nothing of another organization. Against the real repository, because the listing is a query.
 */
@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:entity-all-keys;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@EntityScan({"com.processpuzzle.baseentity.definition.domain"})
@EnableJpaRepositories({"com.processpuzzle.baseentity.definition.domain"})
@Import({FindEntityDefinitionsByCodesUseCase.class, JpaAuditingConfig.class})
class EntityDefinitionAllKeysTest {

    private static final String ORG = "acme";
    private static final String OTHER = "other-org";

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {

        /** By the name {@link JpaAuditingConfig} refers to it. */
        @Bean
        SecurityAuditorAware securityAuditorAware() {
            return new SecurityAuditorAware();
        }
    }

    @Autowired
    private EntityDefinitionRepository definitions;

    @Autowired
    private FindEntityDefinitionsByCodesUseCase find;

    @Test
    void aDefinitionInOneRevisionOrBothIsListedOnce() {
        BaseEntityDefinition draftOnly = definition(ORG, "draft-only");
        BaseEntityDefinition both = definition(ORG, "both");
        BaseEntityDefinition releasedOnly = BaseEntityDefinition.releasedCopyOf(definition(ORG, "released-only"));
        definitions.saveAllAndFlush(java.util.List.of(draftOnly, both, BaseEntityDefinition.releasedCopyOf(both), releasedOnly));

        assertThat(find.allCodes(ORG)).containsExactly("both", "draft-only", "released-only");
        assertThat(definitions.findAllByOrgKeyAndChannel(ORG, Channel.RELEASED)).hasSize(2);
    }

    @Test
    void anotherOrganizationsDefinitionsAreNotListed() {
        definitions.saveAllAndFlush(java.util.List.of(definition(ORG, "mine"), definition(OTHER, "theirs")));

        assertThat(find.allCodes(ORG)).containsExactly("mine");
        assertThat(find.allCodes(OTHER)).containsExactly("theirs");
        assertThat(find.allCodes("nobody")).isEmpty();
    }

    @Test
    void theParticipantListsWhatTheUseCaseDoes() {
        definitions.saveAndFlush(definition(ORG, "partner"));
        EntityDefinitionImportParticipant participant = new EntityDefinitionImportParticipant(null, find,
                new EntityDefinitionFingerprint(new EntityDefinitionMapper()), null,
                new EntityDefinitionExporter(find, new EntityDefinitionMapper()));

        assertThat(participant.allKeys(ORG)).containsExactly("partner");
    }

    @AfterEach
    void cleanUp() {
        definitions.deleteAll();
    }

    private static BaseEntityDefinition definition(String orgKey, String code) {
        return BaseEntityDefinition.builder().orgKey(orgKey).code(code).name(code).build();
    }
}
