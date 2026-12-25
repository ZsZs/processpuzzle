package com.processpuzzle.ai.adapter.inbound;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.ai.domain.EnrollmentPhotoRepository;
import com.processpuzzle.ai.domain.RecognitionProfile;
import com.processpuzzle.ai.domain.RecognitionProfileRepository;
import com.processpuzzle.ai.model.RecognitionProfileInput;
import com.processpuzzle.ai.usecase.RecognitionProfiles;
import com.processpuzzle.core.definition.CanonicalJson;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.DefinitionYaml;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports the recognition profiles a starter carries, so that an organization which installs or upgrades the starter
 * gets them. A profile that already exists is overwritten with the bundle's version: a starter's profile is the one
 * its subjects are recognized by, and a new version of the starter is how it is revised.
 */
@Component
public class RecognitionProfileImportParticipant implements DefinitionImportParticipant {

    private static final String LIST = "recognitionProfiles";
    private static final String KEY = "entityName";
    private static final Set<String> VOLATILE_FIELDS = Set.of("orgKey", "version", "createdAt", "updatedAt");

    private final RecognitionProfiles profiles;
    private final RecognitionProfileRepository repository;
    private final EnrollmentPhotoRepository photos;
    private final AiMapper mapper;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    public RecognitionProfileImportParticipant(RecognitionProfiles profiles, RecognitionProfileRepository repository,
                                               EnrollmentPhotoRepository photos, AiMapper mapper) {
        this.profiles = profiles;
        this.repository = repository;
        this.photos = photos;
        this.mapper = mapper;
    }

    @Override
    public String kind() {
        return DefinitionKinds.RECOGNITION_PROFILE;
    }

    @Override
    public int order() {
        return DefinitionKinds.RECOGNITION_PROFILE_ORDER;
    }

    @Override
    public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
        return write(orgKey, fileName, yaml);
    }

    @Override
    @Transactional
    public List<String> removeAll(String orgKey) {
        Set<String> keys = repository.findByOrgKey(orgKey, Pageable.unpaged()).map(RecognitionProfile::getEntityName).toSet();
        return removeDrafts(orgKey, keys).removed();
    }

    /** A profile subjects are enrolled under cannot go; it is refused with the reason, and the bundle overwrites it. */
    @Override
    @Transactional
    public DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        return DefinitionRemoval.removing(keys, entityName -> {
            if (photos.existsByOrgKeyAndEntityName(orgKey, entityName)) {
                throw new IllegalStateException("Subjects of '" + entityName + "' are still enrolled; delete their enrollments first.");
            }
            profiles.discard(orgKey, entityName);
        });
    }

    @Override
    public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
        Map<String, String> fingerprints = new LinkedHashMap<>();
        keys.stream().sorted().forEach(entityName -> repository.findByOrgKeyAndEntityName(orgKey, entityName)
                .ifPresent(profile -> fingerprints.put(entityName, fingerprintOf(profile))));
        return fingerprints;
    }

    /** The timestamps are cleared before canonical serialization: the canonical mapper has no Java 8 date module. */
    private String fingerprintOf(RecognitionProfile profile) {
        com.processpuzzle.ai.model.RecognitionProfile model = mapper.toModel(profile);
        model.setCreatedAt(null);
        model.setUpdatedAt(null);
        return CanonicalJson.of(model, VOLATILE_FIELDS);
    }

    @Override
    public boolean supportsUpgrade() {
        return true;
    }

    @Override
    public Set<String> keysIn(String fileName, byte[] yaml) {
        return DefinitionYaml.keys(yaml, LIST, KEY);
    }

    @Override
    public ParticipantResult applyOnly(String orgKey, String fileName, byte[] yaml, Set<String> keys) {
        return keys.isEmpty() ? new ParticipantResult(List.of(), List.of()) : write(orgKey, fileName, DefinitionYaml.only(yaml, LIST, KEY, keys));
    }

    private ParticipantResult write(String orgKey, String fileName, byte[] yaml) {
        Document document;
        try {
            document = yamlMapper.readValue(yaml, Document.class);
        } catch (IOException | RuntimeException e) {
            return ParticipantResult.rejected(List.of(fileName + ": not a readable recognition profile file: " + e.getMessage()));
        }
        if (document == null) {
            return ParticipantResult.rejected(List.of(fileName + ": the recognition profile file is empty."));
        }

        List<RecognitionProfileInput> inputs = document.recognitionProfiles() == null ? List.of() : document.recognitionProfiles();
        String problem = structuralProblem(fileName, inputs);
        if (problem != null) {
            return ParticipantResult.rejected(List.of(problem));
        }

        List<ImportedItem> items = new ArrayList<>();
        for (RecognitionProfileInput input : inputs) {
            try {
                items.add(upsert(orgKey, input));
            } catch (RuntimeException e) {
                return ParticipantResult.rejected(List.of(fileName + ": " + e.getMessage()));
            }
        }
        return new ParticipantResult(items, List.of());
    }

    private static String structuralProblem(String fileName, List<RecognitionProfileInput> inputs) {
        Set<String> seen = new LinkedHashSet<>();
        for (RecognitionProfileInput input : inputs) {
            if (input == null || input.getEntityName() == null || input.getEntityName().isBlank()) {
                return fileName + ": a recognition profile has no entityName.";
            }
            if (!seen.add(input.getEntityName())) {
                return fileName + ": duplicate recognition profile '" + input.getEntityName() + "'.";
            }
        }
        return null;
    }

    private ImportedItem upsert(String orgKey, RecognitionProfileInput input) {
        String entityName = input.getEntityName();
        boolean existed = repository.existsByOrgKeyAndEntityName(orgKey, entityName);
        profiles.importProfile(orgKey, mapper.toDraft(input));
        return new ImportedItem(entityName, existed ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE);
    }

    /** The file's shape: a list under {@code recognitionProfiles}, each entry a RecognitionProfileInput. */
    private record Document(List<RecognitionProfileInput> recognitionProfiles) {
    }
}
