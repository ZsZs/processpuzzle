package com.processpuzzle.core.definition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The export of a participant: the released channel is the default, and a kind that cannot export says so for either channel. */
class DefinitionImportParticipantExportTest {

    /** Records the channel each export was asked for. */
    private static final class Recording implements DefinitionImportParticipant {

        final List<Channel> asked = new ArrayList<>();

        @Override
        public String kind() {
            return "entity";
        }

        @Override
        public int order() {
            return 0;
        }

        @Override
        public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
            return ParticipantResult.rejected(List.of("unused"));
        }

        @Override
        public List<String> removeAll(String orgKey) {
            return List.of();
        }

        @Override
        public java.util.Map<String, String> fingerprints(String orgKey, Set<String> keys) {
            return java.util.Map.of();
        }

        @Override
        public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
            asked.add(channel);
            return new ExportResult(List.of(), Set.of());
        }
    }

    @Test
    void theTwoArgumentExportIsTheReleasedRevision() {
        Recording participant = new Recording();

        participant.export("acme", Set.of("boat"));

        assertThat(participant.asked).containsExactly(Channel.RELEASED);
    }

    @Test
    void theDraftChannelIsAskedForByName() {
        Recording participant = new Recording();

        participant.export("acme", Set.of("boat"), Channel.DRAFT);

        assertThat(participant.asked).containsExactly(Channel.DRAFT);
    }

    @Test
    void aKindThatCannotExportRefusesEitherChannel() {
        DefinitionImportParticipant plain = new DefinitionImportParticipant() {
            @Override
            public String kind() {
                return "widget";
            }

            @Override
            public int order() {
                return 0;
            }

            @Override
            public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
                return ParticipantResult.rejected(List.of("unused"));
            }

            @Override
            public List<String> removeAll(String orgKey) {
                return List.of();
            }

            @Override
            public java.util.Map<String, String> fingerprints(String orgKey, Set<String> keys) {
                return java.util.Map.of();
            }
        };

        assertThatThrownBy(() -> plain.export("acme", Set.of())).isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("widget");
        assertThatThrownBy(() -> plain.export("acme", Set.of(), Channel.DRAFT)).isInstanceOf(UnsupportedOperationException.class);
    }
}
