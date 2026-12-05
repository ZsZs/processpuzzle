package com.processpuzzle.baseentity.adapter.inbound;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.common.ValidationException;
import com.processpuzzle.baseentity.definition.adapters.inbound.EntityDefinitionMapper;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.usecases.inbound.CreateEntityDefinitionUseCase;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.inbound.CreateEntityInstanceUseCase;
import com.processpuzzle.baseentity.model.BaseEntityDefinitionInput;
import com.processpuzzle.core.definition.Channel;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;

@ExtendWith(MockitoExtension.class)
class ReferenceDataLoaderTest {

    private static final String ORG = "platform-common";

    private static final String SEED = """
            entityDefinitions:
              - code: country
                name: Country
                status: ACTIVE
            entities:
              - entityDefinitionCode: country
                payload:
                  code: AT
              - entityDefinitionCode: country
                payload:
                  code: US
            """;

    @Mock private CreateEntityDefinitionUseCase createDefinition;
    @Mock private EntityDefinitionRepository definitions;
    @Mock private EntityDefinitionMapper mapper;
    @Mock private CreateEntityInstanceUseCase createRecord;
    @Mock private EntityObjectScope scope;
    @Mock private ResourcePatternResolver resolver;

    private ReferenceDataLoader loader;

    @BeforeEach
    void setUp() {
        loader = new ReferenceDataLoader(createDefinition, definitions, mapper, createRecord, scope, resolver);
    }

    @Test
    void aMissingDefinitionIsCreatedAndItsReleasedCopySaved() throws IOException {
        givenFiles(SEED);
        BaseEntityDefinition created = BaseEntityDefinition.builder().code("country").build();
        when(definitions.existsByOrgKeyAndCodeAndChannel(ORG, "country", Channel.DRAFT)).thenReturn(false);
        when(mapper.toDomain(any(BaseEntityDefinitionInput.class))).thenReturn(created);
        when(createDefinition.create(eq(ORG), any())).thenReturn(created);
        when(definitions.existsByOrgKeyAndCodeAndChannel(ORG, "country", Channel.RELEASED)).thenReturn(false);

        loader.loadReferenceData();

        verify(createDefinition).create(eq(ORG), any());
        verify(definitions).save(any(BaseEntityDefinition.class));
    }

    @Test
    void anExistingDefinitionIsLeftAlone() throws IOException {
        givenFiles(SEED);
        when(definitions.existsByOrgKeyAndCodeAndChannel(ORG, "country", Channel.DRAFT)).thenReturn(true);

        loader.loadReferenceData();

        verify(createDefinition, never()).create(anyString(), any());
    }

    @Test
    void aTypeWithRecordsGetsNoMoreOfThem() throws IOException {
        givenFiles(SEED);
        when(definitions.existsByOrgKeyAndCodeAndChannel(ORG, "country", Channel.DRAFT)).thenReturn(true);
        when(scope.existsAny(ORG, "country")).thenReturn(true);

        loader.loadReferenceData();

        verify(createRecord, never()).create(anyString(), anyString(), any());
    }

    @Test
    void aTypeWithoutRecordsGetsAllOfThemFromTheSeed() throws IOException {
        givenFiles(SEED);
        when(definitions.existsByOrgKeyAndCodeAndChannel(ORG, "country", Channel.DRAFT)).thenReturn(true);
        when(scope.existsAny(ORG, "country")).thenReturn(false);

        loader.loadReferenceData();

        verify(createRecord, times(2)).create(eq(ORG), eq("country"), any());
    }

    @Test
    void aRejectedDefinitionOrRecordIsLoggedAndTheNextOneIsStillLoaded() throws IOException {
        givenFiles(SEED);
        BaseEntityDefinition created = BaseEntityDefinition.builder().code("country").build();
        when(definitions.existsByOrgKeyAndCodeAndChannel(ORG, "country", Channel.DRAFT)).thenReturn(false);
        when(mapper.toDomain(any(BaseEntityDefinitionInput.class))).thenReturn(created);
        when(createDefinition.create(eq(ORG), any())).thenThrow(new ValidationException(java.util.List.of()));
        when(scope.existsAny(ORG, "country")).thenReturn(false);
        when(createRecord.create(eq(ORG), eq("country"), any()))
            .thenThrow(new ConflictException("taken"))
            .thenThrow(new IllegalStateException("boom"));

        loader.loadReferenceData();

        verify(createRecord, times(2)).create(eq(ORG), eq("country"), any());
        verify(definitions, never()).save(any());
    }

    @Test
    void anEntryWithoutACodeOrPayloadIsSkipped() throws IOException {
        givenFiles("""
            entities:
              - entityDefinitionCode: country
              - payload:
                  code: AT
            """);
        when(scope.existsAny(ORG, "country")).thenReturn(false);

        loader.loadReferenceData();

        verify(createRecord, never()).create(anyString(), anyString(), any());
    }

    @Test
    void aFileThatCannotBeReadIsSkipped() throws IOException {
        givenFiles("entityDefinitions: [");

        loader.loadReferenceData();

        verify(createDefinition, never()).create(anyString(), any());
    }

    @Test
    void aFailingScanOfTheFilesLoadsNothingAndDoesNotFailStartup() throws IOException {
        when(resolver.getResources(anyString())).thenThrow(new IOException("no classpath"));

        loader.loadReferenceData();

        verify(createDefinition, never()).create(anyString(), any());
        verify(createRecord, never()).create(anyString(), anyString(), any());
    }

    private void givenFiles(String yaml) throws IOException {
        Resource resource = new ByteArrayResource(yaml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        when(resolver.getResources(anyString())).thenReturn(new Resource[] {resource});
    }
}
