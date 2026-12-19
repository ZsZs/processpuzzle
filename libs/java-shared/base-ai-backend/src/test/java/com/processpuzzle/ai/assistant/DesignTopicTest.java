package com.processpuzzle.ai.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.assist.TopicAccessDeniedException;
import com.processpuzzle.core.assist.TopicContext;
import com.processpuzzle.core.assist.TopicTools;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The design topic: who may hold a design conversation, and the tools a turn gets. */
class DesignTopicTest {

    private AssistantAccess access;
    private DesignTopic topic;

    @BeforeEach
    void setUp() {
        access = mock(AssistantAccess.class);
        when(access.currentOrganization()).thenReturn("acme");
        when(access.mayDesign()).thenReturn(true);
        when(access.principal()).thenReturn("Ada");
        when(access.subject()).thenReturn("ada-subject");
        topic = new DesignTopic(new DefinitionDrafts(List.of(new InMemoryAuthoringParticipant("entity"))), access,
            new AssistantLimits(5, 3), mock(AssistantAuditLog.class));
    }

    @Test
    void itIsTheDesignTopicAndNeedsNoTarget() {
        assertThat(topic.id()).isEqualTo("design").isEqualTo(DesignTopic.ID);
        assertThat(topic.systemPrompt()).isEqualTo(DesignTopic.SYSTEM_PROMPT);
        assertThatCode(() -> topic.checkAccess("acme", null)).doesNotThrowAnyException();
    }

    @Test
    void aCallerWithoutTheDesignerRoleIsRefused() {
        when(access.mayDesign()).thenReturn(false);

        assertThatThrownBy(() -> topic.checkAccess("acme", null)).isInstanceOf(TopicAccessDeniedException.class);
    }

    @Test
    void aCallerOfAnotherOrganizationIsRefused() {
        assertThatThrownBy(() -> topic.checkAccess("globex", null)).isInstanceOf(TopicAccessDeniedException.class);
    }

    @Test
    void theTurnGetsTheDraftToolsAndTheirCallCount() {
        TopicTools tools = topic.tools(new TopicContext("acme", "ada-subject", "Ada", null));

        assertThat(tools.callbacks()).isInstanceOf(DraftTools.class);
        assertThat(tools.toolCalls().getAsInt()).isZero();
        ((DraftTools) tools.callbacks()).getSchema("entity");
        assertThat(tools.toolCalls().getAsInt()).isEqualTo(1);
    }
}
