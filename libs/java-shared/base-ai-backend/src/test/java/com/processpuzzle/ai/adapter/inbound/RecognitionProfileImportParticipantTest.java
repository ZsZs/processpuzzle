package com.processpuzzle.ai.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.processpuzzle.ai.domain.EnrollmentPhotoRepository;
import com.processpuzzle.ai.domain.RecognitionProfile;
import com.processpuzzle.ai.domain.RecognitionProfileRepository;
import com.processpuzzle.ai.usecase.RecognitionProfiles;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class RecognitionProfileImportParticipantTest {

    private static final String ORG = "sailrc";
    private static final String FILE = "recognition-profiles/sailrc-recognition-profiles.yaml";

    private final RecognitionProfiles profiles = mock(RecognitionProfiles.class);
    private final RecognitionProfileRepository repository = mock(RecognitionProfileRepository.class);
    private final EnrollmentPhotoRepository photos = mock(EnrollmentPhotoRepository.class);
    private final RecognitionProfileImportParticipant participant =
            new RecognitionProfileImportParticipant(profiles, repository, photos, new AiMapper());

    @Test
    void createsAProfileTheOrganizationDoesNotHaveYet() {
        when(repository.existsByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(false);

        ParticipantResult result = participant.apply(ORG, FILE, boatProfileYaml("^[A-Z]{2,5} ?[0-9]{1,6}$").getBytes(StandardCharsets.UTF_8));

        assertThat(result.errors()).isEmpty();
        assertThat(result.items()).containsExactly(new ImportedItem("sailrc-boat", ImportedItem.Action.CREATE));
        verify(profiles).importProfile(eq(ORG), any(RecognitionProfiles.Draft.class));
    }

    @Test
    void overwritesAProfileTheOrganizationAlreadyHas() {
        when(repository.existsByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(true);

        ParticipantResult result = participant.apply(ORG, FILE, boatProfileYaml("^[A-Z]{2,5} ?[0-9]{1,6}$").getBytes(StandardCharsets.UTF_8));

        assertThat(result.errors()).isEmpty();
        assertThat(result.items()).containsExactly(new ImportedItem("sailrc-boat", ImportedItem.Action.UPDATE));
        verify(profiles).importProfile(eq(ORG), any(RecognitionProfiles.Draft.class));
    }

    @Test
    void rejectsADuplicateEntityNameBeforeWritingAnything() {
        byte[] yaml = (boatProfileYaml("^[A-Z]{2,5} ?[0-9]{1,6}$") + "  - entityName: sailrc-boat\n    name: Again\n")
                .getBytes(StandardCharsets.UTF_8);

        ParticipantResult result = participant.apply(ORG, FILE, yaml);

        assertThat(result.errors()).containsExactly(FILE + ": duplicate recognition profile 'sailrc-boat'.");
        verifyNoInteractions(profiles);
    }

    @Test
    void removeAllKeepsAProfileSubjectsAreEnrolledUnder() {
        RecognitionProfile enrolled = new RecognitionProfile(ORG, "sailrc-boat");
        RecognitionProfile unused = new RecognitionProfile(ORG, "sailrc-old");
        when(repository.findByOrgKey(eq(ORG), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(enrolled, unused)));
        when(photos.existsByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(true);

        List<String> removed = participant.removeAll(ORG);

        assertThat(removed).containsExactly("sailrc-old");
        verify(profiles).discard(ORG, "sailrc-old");
        verify(profiles, never()).discard(ORG, "sailrc-boat");
    }

    @Test
    void removeDraftsReportsTheEnrolledProfileAsRefused() {
        when(photos.existsByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(true);

        DefinitionRemoval removal = participant.removeDrafts(ORG, Set.of("sailrc-boat"));

        assertThat(removal.removed()).isEmpty();
        assertThat(removal.refused()).containsOnlyKeys("sailrc-boat");
        verify(profiles, never()).discard(ORG, "sailrc-boat");
    }

    @Test
    void upgradeWritesOnlyTheRequestedProfiles() {
        byte[] yaml = boatProfileYaml("^[A-Z]{2,5} ?[0-9]{1,6}$").getBytes(StandardCharsets.UTF_8);

        assertThat(participant.supportsUpgrade()).isTrue();
        assertThat(participant.keysIn(FILE, yaml)).containsExactly("sailrc-boat");
        assertThat(participant.applyOnly(ORG, FILE, yaml, Set.of())).isEqualTo(new ParticipantResult(List.of(), List.of()));
        verifyNoInteractions(profiles);
    }

    @Test
    void fingerprintsOnlyTheProfilesTheOrganizationHas() {
        when(repository.findByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(Optional.of(new RecognitionProfile(ORG, "sailrc-boat")));
        when(repository.findByOrgKeyAndEntityName(ORG, "sailrc-new")).thenReturn(Optional.empty());

        Map<String, String> fingerprints = participant.fingerprints(ORG, Set.of("sailrc-boat", "sailrc-new"));

        assertThat(fingerprints).containsOnlyKeys("sailrc-boat");
        assertThat(fingerprints.get("sailrc-boat")).isNotBlank();
    }

    @Test
    void theFingerprintIgnoresWhenAProfileWasCreated() throws InterruptedException {
        when(repository.findByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(Optional.of(new RecognitionProfile(ORG, "sailrc-boat")));
        String first = participant.fingerprints(ORG, Set.of("sailrc-boat")).get("sailrc-boat");
        Thread.sleep(2);
        when(repository.findByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(Optional.of(new RecognitionProfile(ORG, "sailrc-boat")));
        String second = participant.fingerprints(ORG, Set.of("sailrc-boat")).get("sailrc-boat");

        assertThat(second).isEqualTo(first);
    }

    @Test
    void rejectsAnEmptyOrUnreadableFileWithoutWriting() {
        ParticipantResult empty = participant.apply(ORG, FILE, "".getBytes(StandardCharsets.UTF_8));
        ParticipantResult unreadable = participant.apply(ORG, FILE, "recognitionProfiles: [".getBytes(StandardCharsets.UTF_8));

        assertThat(empty.errors()).singleElement().asString().startsWith(FILE + ":");
        assertThat(unreadable.errors()).singleElement().asString().startsWith(FILE + ": not a readable");
        verifyNoInteractions(profiles);
    }

    @Test
    void rejectsAProfileWithoutAnEntityName() {
        byte[] yaml = "recognitionProfiles:\n  - name: Nameless\n".getBytes(StandardCharsets.UTF_8);

        ParticipantResult result = participant.apply(ORG, FILE, yaml);

        assertThat(result.errors()).containsExactly(FILE + ": a recognition profile has no entityName.");
        verifyNoInteractions(profiles);
    }

    @Test
    void reportsTheReasonAUseCaseRefusesAProfile() {
        when(repository.existsByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(false);
        when(profiles.importProfile(eq(ORG), any(RecognitionProfiles.Draft.class))).thenThrow(new IllegalArgumentException("bad pattern"));

        ParticipantResult result = participant.apply(ORG, FILE, boatProfileYaml("^[A-Z]{2,5} ?[0-9]{1,6}$").getBytes(StandardCharsets.UTF_8));

        assertThat(result.errors()).containsExactly(FILE + ": bad pattern");
    }

    @Test
    void upgradeCreatesTheRequestedProfileWhenMissing() {
        when(repository.existsByOrgKeyAndEntityName(ORG, "sailrc-boat")).thenReturn(false);
        byte[] yaml = boatProfileYaml("^[A-Z]{2,5} ?[0-9]{1,6}$").getBytes(StandardCharsets.UTF_8);

        ParticipantResult result = participant.applyOnly(ORG, FILE, yaml, Set.of("sailrc-boat"));

        assertThat(result.items()).containsExactly(new ImportedItem("sailrc-boat", ImportedItem.Action.CREATE));
        verify(profiles).importProfile(eq(ORG), any(RecognitionProfiles.Draft.class));
    }

    @Test
    void removeDraftsRemovesAProfileNothingIsEnrolledUnder() {
        DefinitionRemoval removal = participant.removeDrafts(ORG, Set.of("sailrc-old"));

        assertThat(removal.removed()).containsExactly("sailrc-old");
        verify(profiles).discard(ORG, "sailrc-old");
    }

    private static String boatProfileYaml(String pattern) {
        return """
                recognitionProfiles:
                  - entityName: sailrc-boat
                    name: Sailboat by sail number
                    detectorClass: boat
                    galleryAttributeKey: photos
                    identifierAttributeKey: sailNumber
                    identifierPattern: '%s'
                    matching:
                      identifierWeight: 0.6
                      acceptScore: 0.75
                      acceptMargin: 0.1
                      sampleFps: 3
                """.formatted(pattern);
    }
}
