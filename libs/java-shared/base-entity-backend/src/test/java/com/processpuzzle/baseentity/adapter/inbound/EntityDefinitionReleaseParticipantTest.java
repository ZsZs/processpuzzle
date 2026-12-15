package com.processpuzzle.baseentity.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.processpuzzle.baseentity.common.JpaAuditingConfig;
import com.processpuzzle.baseentity.common.SecurityAuditorAware;
import com.processpuzzle.baseentity.definition.adapters.inbound.EntityDefinitionMapper;
import com.processpuzzle.baseentity.definition.adapters.outbound.EntityDefinitionChannelBackfill;
import com.processpuzzle.baseentity.definition.adapters.outbound.EntityDefinitionStatusMigration;
import com.processpuzzle.baseentity.definition.domain.BaseEntityAttribute;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus;
import com.processpuzzle.baseentity.definition.domain.FormControlType;
import com.processpuzzle.baseentity.definition.domain.Multiplicity;
import com.processpuzzle.baseentity.definition.domain.ValueKind;
import com.processpuzzle.baseentity.definition.usecases.outbound.EntityInstanceDataPort;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.DefinitionReference;
import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ProblemResolution;
import com.processpuzzle.core.definition.ReleaseCandidate;
import com.processpuzzle.core.definition.ReleaseProblem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Releasing entity definitions over a real repository and real transactions, because what can go wrong is
 * Hibernate's: the order it flushes attribute inserts and orphan deletes in, against the
 * {@code (entity_definition_id, code)} key. H2 in PostgreSQL mode, for the {@code jsonb} columns.
 */
@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:entity-release;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@EntityScan("com.processpuzzle.baseentity.definition.domain")
@EnableJpaRepositories("com.processpuzzle.baseentity.definition.domain")
@Import({EntityDefinitionReleaseParticipant.class, EntityDefinitionFingerprint.class, EntityDefinitionMapper.class,
        EntityDefinitionChannelBackfill.class, EntityDefinitionStatusMigration.class, JpaAuditingConfig.class, EntityDefinitionReleaseParticipantTest.Instances.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EntityDefinitionReleaseParticipantTest {

    private static final String ORG = "my-org";
    private static final String COMMON = "starter-common";
    private static final String OTHER_COMMON = "billing-common";
    private static final ReleaseCandidate EVERYTHING = new ReleaseCandidate() {
        @Override
        public boolean exists(String kind, String key) {
            return true;
        }

        @Override
        public boolean manages(String kind) {
            return true;
        }
    };

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
        @Bean
        TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
            return new TransactionTemplate(transactionManager);
        }

        @Bean
        SecurityAuditorAware securityAuditorAware() {
            return new SecurityAuditorAware();
        }

        @Bean
        Commons commons() {
            return new Commons();
        }

        @Bean
        HostTypes hostTypes() {
            return new HostTypes();
        }
    }

    /** The names a module of the host serves itself, as set. */
    static class HostTypes implements com.processpuzzle.core.definition.HostEntityTypes {
        java.util.Set<String> names = java.util.Set.of();

        @Override
        public java.util.Set<String> names() {
            return names;
        }
    }

    /** The data spaces of the test: ORG is a member of COMMON, as set. */
    static class Commons implements com.processpuzzle.core.tenancy.DataSpaceDirectory {
        boolean member;
        /** ORG also installed a second starter with a common. */
        boolean second;

        @Override
        public java.util.Set<String> commonsOf(String orgKey) {
            if (!(member && ORG.equals(orgKey))) {
                return java.util.Set.of();
            }
            return second ? new java.util.LinkedHashSet<>(java.util.List.of(COMMON, OTHER_COMMON)) : java.util.Set.of(COMMON);
        }

        @Override
        public boolean isCommon(String orgKey) {
            return COMMON.equals(orgKey);
        }
    }

    /** The objects of each definition code, as the test sets them. */
    static class Instances implements EntityInstanceDataPort {
        final Map<String, List<Map<String, Object>>> payloads = new HashMap<>();

        @Override
        public List<Map<String, Object>> payloadsOf(String orgKey, String entityDefinitionCode) {
            return payloads.getOrDefault(entityDefinitionCode, List.of());
        }

        @Override
        public long rewritePayloads(String orgKey, String entityDefinitionCode,
                                    java.util.function.UnaryOperator<Map<String, Object>> rewrite) {
            throw new UnsupportedOperationException("A release participant does not rewrite objects.");
        }
    }

    @Autowired
    private EntityDefinitionReleaseParticipant participant;
    @Autowired
    private EntityDefinitionRepository repository;
    @Autowired
    private EntityDefinitionChannelBackfill backfill;
    @Autowired
    private EntityDefinitionStatusMigration statusMigration;
    @Autowired
    private Instances instances;
    @Autowired
    private Commons commons;
    @Autowired
    private HostTypes hostTypes;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        instances.payloads.clear();
        commons.member = false;
        commons.second = false;
        hostTypes.names = java.util.Set.of();
    }

    private void saveSharedTypeOfCommon(String code) {
        saveSharedTypeOf(COMMON, code);
    }

    private void saveSharedTypeOf(String common, String code) {
        BaseEntityDefinition shared = BaseEntityDefinition.builder().orgKey(common).code(code).name("Shared " + code)
            .channel(Channel.RELEASED)
            .sharingWrite(com.processpuzzle.baseentity.definition.domain.SharingWrite.COMMON_ADMIN)
            .sharingVisibility(com.processpuzzle.baseentity.definition.domain.SharingVisibility.PUBLIC).build();
        shared.addAttribute(attribute("label", ValueKind.TEXT));
        repository.save(shared);
    }

    @Test
    void aMembersReferencesCanResolveToTheCommonsSharedTypes() {
        saveSharedTypeOfCommon("asset");
        commons.member = true;

        assertThat(participant.referableKeys(ORG)).contains("asset", "Shared asset");
        assertThat(participant.drafts(ORG)).doesNotContain("asset");
    }

    /** A member of two commons refers to what both share; a common of a starter it did not install is not in reach. */
    @Test
    void aMembersReferencesResolveToTheSharedTypesOfEverySeveralCommons() {
        saveSharedTypeOf(COMMON, "asset");
        saveSharedTypeOf(OTHER_COMMON, "invoice");
        commons.member = true;
        commons.second = true;

        assertThat(participant.referableKeys(ORG)).contains("asset", "invoice");
        assertThat(participant.drafts(ORG)).doesNotContain("asset", "invoice");
    }

    @Test
    void aMembersReferencesCanResolveToAnEmbeddedComponentOfASharedType() {
        saveSharedTypeOfCommon("race");
        BaseEntityDefinition component = BaseEntityDefinition.builder().orgKey(COMMON).code("participant").name("Participant")
            .channel(Channel.RELEASED).isEmbedded(true).componentParents(java.util.List.of("race")).build();
        component.addAttribute(attribute("label", ValueKind.TEXT));
        repository.save(component);
        BaseEntityDefinition stray = BaseEntityDefinition.builder().orgKey(COMMON).code("stray").name("Stray")
            .channel(Channel.RELEASED).build();
        stray.addAttribute(attribute("label", ValueKind.TEXT));
        repository.save(stray);
        commons.member = true;

        assertThat(participant.referableKeys(ORG)).contains("participant", "Participant").doesNotContain("stray", "Stray");
    }

    @Test
    void aCommonOfAStarterTheOrganizationDidNotInstallIsNotReferable() {
        saveSharedTypeOf(COMMON, "asset");
        saveSharedTypeOf(OTHER_COMMON, "invoice");
        commons.member = true;

        assertThat(participant.referableKeys(ORG)).contains("asset").doesNotContain("invoice");
    }

    @Test
    void anOrganizationWithoutACommonCannotReferToSharedTypes() {
        saveSharedTypeOfCommon("asset");

        assertThat(participant.referableKeys(ORG)).doesNotContain("asset");
    }

    @Test
    void aReferenceToATypeTheHostServesItselfIsReferable_inEveryOrganization() {
        hostTypes.names = java.util.Set.of("Document");

        assertThat(participant.referableKeys(ORG)).contains("Document");
        assertThat(participant.drafts(ORG)).doesNotContain("Document");
    }

    @Test
    void aTypeTheHostDoesNotServeIsNotReferable() {
        assertThat(participant.referableKeys(ORG)).doesNotContain("Document");
    }

    @Test
    void aReleaseTakesAwayTheCodeAndNameOfARemovedType_andTheOldNameOfARenamedOne() {
        BaseEntityDefinition claim = definition("claim", attribute("amount", ValueKind.NUMBER));
        claim.setName("Claim form");
        BaseEntityDefinition partner = definition("partner", attribute("name", ValueKind.TEXT));
        partner.setName("Business partner");
        saveDraft(claim);
        saveDraft(partner);
        release();
        assertThat(participant.removedReferableKeys(ORG)).isEmpty();

        transaction.executeWithoutResult(status -> {
            repository.delete(draft("partner"));
            BaseEntityDefinition renamed = draft("claim");
            renamed.setName("Insurance claim");
            repository.save(renamed);
        });

        assertThat(participant.removedReferableKeys(ORG)).containsExactlyInAnyOrder("partner", "Business partner", "Claim form");
    }

    @Test
    void theFirstReleaseCopiesTheDraft_withIdsOfItsOwn() {
        BaseEntityDefinition draft = saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER), attribute("note", ValueKind.TEXT)));
        assertThat(participant.pending(ORG)).extracting(PendingChange::key, PendingChange::change)
            .containsExactly(tuple("claim", PendingChange.Change.ADDED));

        release();

        BaseEntityDefinition released = released("claim");
        assertThat(released.getId()).isNotEqualTo(draft.getId());
        assertThat(released.getAttributes()).extracting(BaseEntityAttribute::getCode).containsExactly("amount", "note");
        assertThat(released.getAttributes()).extracting(BaseEntityAttribute::getId)
            .doesNotContainAnyElementsOf(draft.getAttributes().stream().map(BaseEntityAttribute::getId).toList());
        assertThat(participant.pending(ORG)).isEmpty();
    }

    @Test
    void aLaterReleaseUpdatesTheReleasedRowInPlace_attributeByAttribute() {
        saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER), attribute("note", ValueKind.TEXT)));
        release();
        UUID releasedId = released("claim").getId();
        UUID amountId = released("claim").getAttributes().getFirst().getId();

        transaction.executeWithoutResult(status -> {
            BaseEntityDefinition draft = draft("claim");
            draft.setName("Insurance claim");
            draft.getAttributes().removeIf(attribute -> attribute.getCode().equals("note"));
            draft.getAttributes().getFirst().setName("Claimed amount");
            repository.save(draft);
        });
        // Added again under the same code, as a new row: the released row must be matched to it by code.
        transaction.executeWithoutResult(status -> {
            BaseEntityDefinition draft = draft("claim");
            draft.addAttribute(attribute("note", ValueKind.TEXT));
            draft.addAttribute(attribute("filed", ValueKind.DATE));
            repository.save(draft);
        });
        assertThat(participant.pending(ORG)).extracting(PendingChange::change).containsExactly(PendingChange.Change.CHANGED);

        release();

        BaseEntityDefinition released = released("claim");
        assertThat(released.getId()).isEqualTo(releasedId);
        assertThat(released.getName()).isEqualTo("Insurance claim");
        assertThat(released.getAttributes()).extracting(BaseEntityAttribute::getCode, BaseEntityAttribute::getName)
            .containsExactlyInAnyOrder(tuple("amount", "Claimed amount"), tuple("note", "note"), tuple("filed", "filed"));
        assertThat(released.getAttributes()).filteredOn(attribute -> attribute.getCode().equals("amount"))
            .extracting(BaseEntityAttribute::getId).containsExactly(amountId);
        assertThat(participant.pending(ORG)).isEmpty();
    }

    @Test
    void releasingADeletedDraftDeletesTheReleasedRow() {
        saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER)));
        release();
        transaction.executeWithoutResult(status -> repository.delete(draft("claim")));
        assertThat(participant.pending(ORG)).extracting(PendingChange::change).containsExactly(PendingChange.Change.REMOVED);

        release();

        assertThat(repository.findByOrgKeyAndCodeAndChannel(ORG, "claim", Channel.RELEASED)).isEmpty();
    }

    @Test
    void refusesWhatExistingObjectsWouldNoLongerFit() {
        saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER), attribute("note", ValueKind.TEXT),
            attribute("status", ValueKind.TEXT)));
        saveDraft(definition("order", attribute("number", ValueKind.TEXT)));
        release();
        transaction.executeWithoutResult(status -> {
            BaseEntityDefinition claim = draft("claim");
            claim.getAttributes().removeIf(attribute -> attribute.getCode().equals("note"));
            claim.getAttributes().stream().filter(attribute -> attribute.getCode().equals("amount"))
                .forEach(attribute -> attribute.setValueKind(ValueKind.TEXT));
            claim.getAttributes().stream().filter(attribute -> attribute.getCode().equals("status"))
                .forEach(attribute -> attribute.setRequired(true));
            BaseEntityAttribute reference = attribute("reference", ValueKind.TEXT);
            reference.setRequired(true);
            claim.addAttribute(reference);
            repository.save(claim);
            repository.delete(draft("order"));
        });
        instances.payloads.put("claim", List.of(
            Map.of("amount", 12, "note", "urgent"),
            Map.of("amount", 30, "status", "open")));
        instances.payloads.put("order", List.of(Map.of("number", "A-1")));

        assertThat(participant.check(ORG, EVERYTHING))
            .extracting(ReleaseProblem::severity, ReleaseProblem::key, ReleaseProblem::errorId, ReleaseProblem::subject,
                ReleaseProblem::affectedObjects)
            .containsExactlyInAnyOrder(
                tuple(ReleaseProblem.Severity.WARNING, "claim", "entity.release.attributeRemoved", "note", 1L),
                tuple(ReleaseProblem.Severity.ERROR, "claim", "entity.release.attributeTypeChanged", "amount", 2L),
                tuple(ReleaseProblem.Severity.WARNING, "claim", "entity.release.attributeNowRequired", "status", 1L),
                tuple(ReleaseProblem.Severity.ERROR, "claim", "entity.release.requiredWithoutDefault", "reference", 2L),
                tuple(ReleaseProblem.Severity.ERROR, "order", "entity.release.removedWithObjects", null, 1L));
    }

    @Test
    void suggestsTheStepsThatWouldResolveAProblem() {
        BaseEntityAttribute tier = attribute("tier", ValueKind.ENUM);
        tier.setEnumValues(List.of("GOLD", "SILVER"));
        saveDraft(definition("customer", attribute("customerName", ValueKind.TEXT), attribute("vip", ValueKind.BOOLEAN)));
        release();
        transaction.executeWithoutResult(status -> {
            BaseEntityDefinition customer = draft("customer");
            customer.getAttributes().removeIf(attribute -> attribute.getCode().equals("customerName"));
            customer.addAttribute(attribute("name", ValueKind.TEXT));
            customer.addAttribute(attribute("since", ValueKind.DATE));
            customer.getAttributes().stream().filter(attribute -> attribute.getCode().equals("vip"))
                .forEach(attribute -> attribute.setRequired(true));
            tier.setRequired(true);
            customer.addAttribute(tier);
            repository.save(customer);
        });
        instances.payloads.put("customer", List.of(Map.of("customerName", "Acme GmbH")));

        Map<String, ReleaseProblem> problems = new HashMap<>();
        participant.check(ORG, EVERYTHING).forEach(problem -> problems.put(problem.subject(), problem));

        assertThat(problems.get("customerName").resolutions()).singleElement().satisfies(rename -> {
            assertThat(rename.step().operation()).isEqualTo("renameAttribute");
            assertThat(rename.step().subject()).isEqualTo("customerName");
            assertThat(rename.input()).isEqualTo("to");
            assertThat(rename.choices()).containsExactly("name");
        });
        assertThat(problems.get("vip").resolutions()).singleElement().satisfies(fill -> {
            assertThat(fill.step().operation()).isEqualTo("fillAttribute");
            assertThat(fill.inputKind()).isEqualTo("boolean");
        });
        assertThat(problems.get("tier").resolutions()).singleElement()
            .satisfies(fill -> assertThat(fill.choices()).containsExactly("GOLD", "SILVER"));
    }

    /**
     * A rename is offered only to an attribute of the removed one's shape, and a fill only for a value a designer types,
     * in the kind of field its value kind needs.
     */
    @Test
    void offersOnlyTheStepsThatFit_andAsksForTheValueInItsKind() {
        BaseEntityAttribute tags = attribute("tags", ValueKind.TEXT);
        tags.setMultiplicity(Multiplicity.ZERO_TO_N);
        saveDraft(definition("item", attribute("score", ValueKind.NUMBER), tags));
        release();
        transaction.executeWithoutResult(status -> {
            BaseEntityDefinition item = draft("item");
            item.getAttributes().clear();
            item.addAttribute(attribute("label", ValueKind.TEXT));
            for (BaseEntityAttribute added : List.of(attribute("count", ValueKind.NUMBER), attribute("due", ValueKind.DATE),
                attribute("at", ValueKind.DATE_TIME), attribute("owner", ValueKind.REFERENCE), attribute("level", ValueKind.ENUM),
                attribute("codes", ValueKind.NUMBER))) {
                added.setRequired(true);
                item.addAttribute(added);
            }
            item.getAttributes().stream().filter(attribute -> attribute.getCode().equals("codes"))
                .forEach(attribute -> attribute.setMultiplicity(Multiplicity.ZERO_TO_N));
            repository.save(item);
        });
        instances.payloads.put("item", List.of(Map.of("score", 3, "tags", List.of("a"))));

        Map<String, ReleaseProblem> problems = new HashMap<>();
        participant.check(ORG, EVERYTHING).forEach(problem -> problems.put(problem.subject(), problem));

        assertThat(problems.get("score").resolutions()).singleElement()
            .satisfies(rename -> assertThat(rename.choices()).containsExactly("count"));
        assertThat(problems.get("tags").resolutions()).isEmpty();
        assertThat(problems.get("count").resolutions()).extracting(ProblemResolution::inputKind).containsExactly("number");
        assertThat(problems.get("due").resolutions()).extracting(ProblemResolution::inputKind).containsExactly("date");
        assertThat(problems.get("at").resolutions()).extracting(ProblemResolution::inputKind).containsExactly("dateTime");
        assertThat(problems.get("level").resolutions()).singleElement()
            .satisfies(fill -> assertThat(fill.choices()).isEmpty());
        assertThat(problems.get("owner").resolutions()).isEmpty();
        assertThat(problems.get("codes").resolutions()).isEmpty();
    }

    /** The same changes as above, made while no object holds data they would contradict. */
    @Test
    void acceptsAChangeNoObjectsDataContradicts() {
        saveDraft(definition("claim", attribute("amount", ValueKind.TEXT), attribute("note", ValueKind.TEXT),
            attribute("status", ValueKind.TEXT)));
        release();
        transaction.executeWithoutResult(status -> {
            BaseEntityDefinition claim = draft("claim");
            claim.getAttributes().removeIf(attribute -> attribute.getCode().equals("note"));
            claim.getAttributes().stream().filter(attribute -> attribute.getCode().equals("amount"))
                .forEach(attribute -> attribute.setValueKind(ValueKind.NUMBER));
            claim.getAttributes().stream().filter(attribute -> attribute.getCode().equals("status"))
                .forEach(attribute -> attribute.setRequired(true));
            // New to the definition, but the objects already hold values under its code.
            BaseEntityAttribute reference = attribute("reference", ValueKind.TEXT);
            reference.setRequired(true);
            claim.addAttribute(reference);
            repository.save(claim);
        });
        Map<String, Object> blankNote = new HashMap<>(Map.of("status", "open", "reference", "R-1", "note", " "));
        blankNote.put("amount", null);
        instances.payloads.put("claim", List.of(blankNote, Map.of("status", "closed", "reference", "R-2")));

        assertThat(participant.check(ORG, EVERYTHING)).isEmpty();
    }

    @Test
    void aTypeChangeIsRefusedForTheValuesThatDoNotFit_only() {
        saveDraft(definition("claim", attribute("filed", ValueKind.TEXT)));
        release();
        transaction.executeWithoutResult(status -> {
            BaseEntityDefinition claim = draft("claim");
            claim.getAttributes().getFirst().setValueKind(ValueKind.DATE);
            repository.save(claim);
        });
        instances.payloads.put("claim", List.of(Map.of("filed", "2026-10-14"), Map.of("filed", "14.10.2026"),
            Map.of("filed", "yesterday")));

        assertThat(participant.check(ORG, EVERYTHING)).singleElement()
            .satisfies(problem -> {
                assertThat(problem.errorId()).isEqualTo("entity.release.attributeTypeChanged");
                assertThat(problem.affectedObjects()).isEqualTo(2L);
                assertThat(problem.message()).contains("2 object(s)");
            });
    }

    @Test
    void withoutObjectsAnyChangeIsFine() {
        saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER)));
        release();
        transaction.executeWithoutResult(status -> repository.delete(draft("claim")));

        assertThat(participant.check(ORG, EVERYTHING)).isEmpty();
    }

    @Test
    void reportsWhatTheDraftsReferTo() {
        BaseEntityDefinition address = definition("address", attribute("street", ValueKind.TEXT));
        address.setComponentParents(List.of("customer"));
        address.setEmbedded(true);
        BaseEntityAttribute customer = attribute("customer", ValueKind.TEXT);
        customer.setLinkedEntityType("customer");
        saveDraft(address);
        saveDraft(definition("order", customer));

        assertThat(participant.references(ORG)).extracting(DefinitionReference::fromKey, DefinitionReference::toKind,
                DefinitionReference::toKey, DefinitionReference::optional)
            .containsExactlyInAnyOrder(tuple("address", DefinitionKinds.ENTITY, "customer", false),
                tuple("order", DefinitionKinds.ENTITY, "customer", false));
    }

    /** Keyed by its code, an entity type is named by its name elsewhere — an app route, a state machine. */
    @Test
    void aDraftCanBeReferredToByItsCodeOrItsName() {
        BaseEntityDefinition invoice = definition("invoice", attribute("total", ValueKind.NUMBER));
        invoice.setName("Invoice");
        saveDraft(invoice);

        assertThat(participant.drafts(ORG)).containsExactly("invoice");
        assertThat(participant.referableKeys(ORG)).containsExactlyInAnyOrder("invoice", "Invoice");
    }

    /** The table as it stood before channels: one row per definition, unique on (org_key, code). */
    @Test
    void theBackfillReleasesEveryExistingDefinitionOnce_andNeverAgain() {
        saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER)));
        saveDraft(definition("order", attribute("number", ValueKind.TEXT)));
        jdbc.execute("ALTER TABLE base_entity_definition ADD CONSTRAINT uk_before_channels UNIQUE (org_key, code)");

        assertThat(backfill.migrateOnce()).isEqualTo(2);

        assertThat(backfill.oldUniqueKeys()).isEmpty();
        assertThat(released("claim").getAttributes()).extracting(BaseEntityAttribute::getCode).containsExactly("amount");
        assertThat(participant.pending(ORG)).isEmpty();

        saveDraft(definition("invoice", attribute("total", ValueKind.NUMBER)));
        assertThat(backfill.migrateOnce()).isZero();
        assertThat(repository.findByOrgKeyAndCodeAndChannel(ORG, "invoice", Channel.RELEASED)).isEmpty();
    }

    @Test
    void theBackfillLeavesATableCreatedWithChannelsAlone() {
        saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER)));

        assertThat(backfill.migrateOnce()).isZero();
        assertThat(repository.findByOrgKeyAndCodeAndChannel(ORG, "claim", Channel.RELEASED)).isEmpty();
    }

    /** The retired DRAFT status is never stored: a release keeps a definition off the running application now. */
    @Test
    @SuppressWarnings("deprecation")
    void aDefinitionSavedAsDraftIsStoredActive() {
        BaseEntityDefinition definition = definition("claim");
        definition.setStatus(EntityDefinitionStatus.DRAFT);

        saveDraft(definition);

        assertThat(draft("claim").getStatus()).isEqualTo(EntityDefinitionStatus.ACTIVE);
    }

    /**
     * A definition stored as DRAFT before releases existed was never live: it stays a draft, now ACTIVE, and loses the
     * released copy the channel backfill gave it, so it waits for its first release.
     */
    @Test
    void theStatusMigrationTurnsARetiredDraftIntoAnUnreleasedDefinition_once() {
        saveDraft(definition("claim", attribute("amount", ValueKind.NUMBER)));
        saveDraft(definition("order", attribute("number", ValueKind.TEXT)));
        release();
        jdbc.update("UPDATE base_entity_definition SET status = 'DRAFT' WHERE code = 'claim'");

        assertThat(statusMigration.migrateOnce()).isEqualTo(1);

        assertThat(draft("claim").getStatus()).isEqualTo(EntityDefinitionStatus.ACTIVE);
        assertThat(repository.findByOrgKeyAndCodeAndChannel(ORG, "claim", Channel.RELEASED)).isEmpty();
        assertThat(released("order").getStatus()).isEqualTo(EntityDefinitionStatus.ACTIVE);
        assertThat(participant.pending(ORG)).extracting(PendingChange::key, PendingChange::change)
            .containsExactly(tuple("claim", PendingChange.Change.ADDED));
        assertThat(statusMigration.migrateOnce()).isZero();
    }

    private void release() {
        transaction.executeWithoutResult(status -> participant.release(ORG));
    }

    private BaseEntityDefinition saveDraft(BaseEntityDefinition definition) {
        return transaction.execute(status -> repository.save(definition));
    }

    private BaseEntityDefinition draft(String code) {
        return repository.findByOrgKeyAndCodeAndChannel(ORG, code, Channel.DRAFT).orElseThrow();
    }

    private BaseEntityDefinition released(String code) {
        return repository.findByOrgKeyAndCodeAndChannel(ORG, code, Channel.RELEASED).orElseThrow();
    }

    private static BaseEntityDefinition definition(String code, BaseEntityAttribute... attributes) {
        BaseEntityDefinition definition = BaseEntityDefinition.builder().orgKey(ORG).code(code).name(code).build();
        for (int index = 0; index < attributes.length; index++) {
            attributes[index].setDisplayOrder(index);
            definition.addAttribute(attributes[index]);
        }
        return definition;
    }

    private static BaseEntityAttribute attribute(String code, ValueKind kind) {
        return BaseEntityAttribute.builder().code(code).name(code).valueKind(kind)
            .formControlType(FormControlType.TEXT_BOX).multiplicity(Multiplicity.ZERO_TO_ONE).build();
    }
}
