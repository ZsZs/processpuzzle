package com.processpuzzle.baseentity.adapter.inbound;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.baseentity.adapter.inbound.dto.DefaultEntitiesDocument;
import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.common.ValidationException;
import com.processpuzzle.baseentity.definition.adapters.inbound.EntityDefinitionMapper;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.usecases.inbound.CreateEntityDefinitionUseCase;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.inbound.CreateEntityInstanceUseCase;
import com.processpuzzle.baseentity.model.BaseEntityDefinitionInput;
import com.processpuzzle.baseentity.model.EntityObjectInput;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.PlatformCommon;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

/**
 * Seeds the reference data of the {@link PlatformCommon}, the shared lookup types every organization reads such as
 * countries and mime types, from {@code reference-data/*.yaml} on startup. It is not gated by a property: the platform
 * common is part of every deployment.
 *
 * <p>Create-only, like the other seeds: a definition that exists is left as it is, and the records of a type are seeded
 * only while the type has none, so a record an administrator retired or changed is never re-created. Changing a value
 * later is the import and validity work of {@code docs/reference-data/reference-data-plan.md}.
 *
 * <p>Definitions are released at once, with a released copy beside the draft, as the default entity seed does, so the
 * records are validated against them. Nothing here fails startup: every problem is logged and the next one is tried.
 */
@Component
public class ReferenceDataLoader {

    private static final Logger LOG = LoggerFactory.getLogger(ReferenceDataLoader.class);
    private static final String REFERENCE_DATA_LOCATION = "classpath*:reference-data/*.yaml";
    private static final String ORG_KEY = PlatformCommon.KEY;

    private final CreateEntityDefinitionUseCase createDefinitionUseCase;
    private final EntityDefinitionRepository definitionRepository;
    private final EntityDefinitionMapper definitionMapper;
    private final CreateEntityInstanceUseCase createInstanceUseCase;
    private final EntityObjectScope objectScope;
    private final ResourcePatternResolver resourceResolver;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    public ReferenceDataLoader(CreateEntityDefinitionUseCase createDefinitionUseCase,
                               EntityDefinitionRepository definitionRepository,
                               EntityDefinitionMapper definitionMapper,
                               CreateEntityInstanceUseCase createInstanceUseCase,
                               EntityObjectScope objectScope,
                               ResourcePatternResolver resourceResolver) {
        this.createDefinitionUseCase = createDefinitionUseCase;
        this.definitionRepository = definitionRepository;
        this.definitionMapper = definitionMapper;
        this.createInstanceUseCase = createInstanceUseCase;
        this.objectScope = objectScope;
        this.resourceResolver = resourceResolver;
    }

    @Order(10)
    @EventListener(ApplicationReadyEvent.class)
    public void loadReferenceData() {
        Resource[] resources;
        try {
            resources = resourceResolver.getResources(REFERENCE_DATA_LOCATION);
        } catch (IOException e) {
            LOG.warn("Unable to scan for reference data files at {}", REFERENCE_DATA_LOCATION, e);
            return;
        }
        for (Resource resource : resources) {
            load(resource);
        }
    }

    private void load(Resource resource) {
        String fileName = resource.getFilename();
        DefaultEntitiesDocument document;
        try (InputStream input = resource.getInputStream()) {
            document = yamlMapper.readValue(input, DefaultEntitiesDocument.class);
        } catch (IOException e) {
            LOG.warn("Failed to read reference data file {}", fileName, e);
            return;
        }
        for (BaseEntityDefinitionInput definition : document.entityDefinitions()) {
            createDefinition(definition, fileName);
        }
        // Snapshot before creating any record: asking per record would see the first one and skip the rest.
        Set<String> alreadySeeded = typesWithRecords(document);
        for (EntityObjectInput entry : document.entities()) {
            createRecord(entry, fileName, alreadySeeded);
        }
        LOG.info("Loaded reference data from {} into '{}': {} definition(s), {} record(s) offered",
                fileName, ORG_KEY, document.entityDefinitions().size(), document.entities().size());
    }

    private Set<String> typesWithRecords(DefaultEntitiesDocument document) {
        Set<String> codes = new LinkedHashSet<>();
        for (EntityObjectInput entry : document.entities()) {
            if (entry != null && entry.getEntityDefinitionCode() != null) {
                codes.add(entry.getEntityDefinitionCode());
            }
        }
        codes.removeIf(code -> !objectScope.existsAny(ORG_KEY, code));
        return codes;
    }

    private void createDefinition(BaseEntityDefinitionInput input, String fileName) {
        if (input == null || input.getCode() == null || input.getCode().isBlank()) {
            LOG.warn("Skipping a reference data definition in {}: it has no code.", fileName);
            return;
        }
        if (definitionRepository.existsByOrgKeyAndCodeAndChannel(ORG_KEY, input.getCode(), Channel.DRAFT)) {
            return;
        }
        try {
            BaseEntityDefinition created = createDefinitionUseCase.create(ORG_KEY, definitionMapper.toDomain(input));
            if (!definitionRepository.existsByOrgKeyAndCodeAndChannel(ORG_KEY, created.getCode(), Channel.RELEASED)) {
                definitionRepository.save(BaseEntityDefinition.releasedCopyOf(created));
            }
            LOG.info("Created reference data definition '{}'.", created.getCode());
        } catch (ConflictException e) {
            LOG.info("Reference data definition '{}' already exists; left untouched.", input.getCode());
        } catch (ValidationException e) {
            LOG.warn("Reference data definition '{}' from {} was rejected: {}", input.getCode(), fileName, e.getMessage());
        } catch (RuntimeException e) {
            LOG.warn("Failed to create reference data definition '{}' from {}.", input.getCode(), fileName, e);
        }
    }

    private void createRecord(EntityObjectInput input, String fileName, Set<String> alreadySeeded) {
        if (input == null || input.getEntityDefinitionCode() == null || input.getPayload() == null || input.getPayload().isEmpty()) {
            LOG.warn("Skipping a reference data record in {}: missing definition code or payload.", fileName);
            return;
        }
        if (alreadySeeded.contains(input.getEntityDefinitionCode())) {
            return;
        }
        try {
            Map<String, Object> payload = input.getPayload();
            createInstanceUseCase.create(ORG_KEY, input.getEntityDefinitionCode(), payload);
        } catch (ValidationException | ConflictException e) {
            LOG.warn("Reference data record of '{}' from {} was rejected: {}", input.getEntityDefinitionCode(), fileName, e.getMessage());
        } catch (RuntimeException e) {
            LOG.warn("Failed to create a reference data record of '{}' from {}.", input.getEntityDefinitionCode(), fileName, e);
        }
    }
}
