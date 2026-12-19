package com.processpuzzle.ai;

import com.processpuzzle.ai.adapter.outbound.HttpVisionServer;
import com.processpuzzle.ai.analysis.AnalysisTopic;
import com.processpuzzle.ai.assist.AuthoringAssist;
import com.processpuzzle.ai.assistant.AiSecretCipher;
import com.processpuzzle.ai.assistant.AssistantAccess;
import com.processpuzzle.ai.assistant.AssistantAuditLog;
import com.processpuzzle.ai.assistant.AssistantLimits;
import com.processpuzzle.ai.assistant.AssistantModels;
import com.processpuzzle.ai.assistant.HttpModelLister;
import com.processpuzzle.ai.assistant.OrganizationAiSubscriptions;
import com.processpuzzle.ai.assistant.AssistantSessionPurger;
import com.processpuzzle.ai.assistant.AssistantSessions;
import com.processpuzzle.ai.domain.AssistantSessionRepository;
import com.processpuzzle.ai.domain.OrganizationAiSubscriptionRepository;
import com.processpuzzle.ai.assistant.AssistantQuota;
import com.processpuzzle.ai.assistant.InMemoryAssistantQuota;
import com.processpuzzle.ai.assistant.DefinitionDrafts;
import com.processpuzzle.ai.assistant.DesignTopic;
import com.processpuzzle.ai.assistant.LoggingAssistantAuditLog;
import com.processpuzzle.ai.assistant.SecurityContextAssistantAccess;
import com.processpuzzle.ai.assistant.TopicAssistant;
import com.processpuzzle.ai.usecase.port.UnavailableVisionServer;
import com.processpuzzle.ai.usecase.port.VisionServer;
import com.processpuzzle.core.analysis.AnalysisProvider;
import com.processpuzzle.core.assist.AssistantTopic;
import com.processpuzzle.core.assist.AuthoringAssistParticipant;
import com.processpuzzle.core.definition.DefinitionAuthoringParticipant;
import com.processpuzzle.core.security.CurrentPrincipal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The module's configuration. Scheduling is enabled here because the poller and the upload sweep are
 * this module's; {@code @EnableScheduling} is idempotent, so another module enabling it too is harmless.
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {

    /**
     * The HTTP adapter when a vision server is configured, otherwise one that is always unavailable —
     * photos are then accepted and stay PENDING. A factory rather than {@code @ConditionalOnProperty},
     * because the property is declared as {@code ${VISION_SERVER_URL:}}, and an empty value counts as
     * present for that condition.
     */
    @Bean
    public VisionServer visionServer(AiProperties properties) {
        String baseUrl = properties.getVisionServer().getBaseUrl();
        return baseUrl == null || baseUrl.isBlank() ? new UnavailableVisionServer() : new HttpVisionServer(properties);
    }

    /**
     * The default authorization of the design assistant, from the request's security context. An application that
     * authorizes it another way declares its own {@link AssistantAccess} bean, and this one steps aside.
     */
    @Bean
    @ConditionalOnMissingBean(AssistantAccess.class)
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public AssistantAccess assistantAccess(CurrentPrincipal principal) {
        return new SecurityContextAssistantAccess(principal);
    }

    /** The audit trail of the assistant, written to the log by default; an application may declare a durable one. */
    @Bean
    @ConditionalOnMissingBean(AssistantAuditLog.class)
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public AssistantAuditLog assistantAuditLog() {
        return new LoggingAssistantAuditLog();
    }

    /**
     * The daily limits per organization, in process by default; an application running several instances declares a
     * shared {@link AssistantQuota} bean.
     */
    @Bean
    @ConditionalOnMissingBean(AssistantQuota.class)
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public AssistantQuota assistantQuota(AiProperties properties) {
        AiProperties.Assistant assistant = properties.getAssistant();
        return new InMemoryAssistantQuota(Clock.systemUTC(), assistant.getMaxTurnsPerDay(), assistant.getMaxTokensPerDay());
    }

    /** Seals the organizations' API keys; the application must supply the master key when the assistant is on. */
    @Bean
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public AiSecretCipher aiSecretCipher(AiProperties properties) {
        return new AiSecretCipher(properties.getAssistant().getSecretKey());
    }

    /** The organizations' AI subscriptions, which are also where the assistant gets its model from. */
    @Bean
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public OrganizationAiSubscriptions organizationAiSubscriptions(OrganizationAiSubscriptionRepository repository,
                                                                   AiSecretCipher cipher) {
        return new OrganizationAiSubscriptions(repository, cipher, Clock.systemUTC(), new HttpModelLister());
    }

    /**
     * The design topic of the assistant, built only when enabled: it writes drafts of the definition kinds the
     * features offer, for callers who hold the designer role.
     */
    @Bean
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public DesignTopic designTopic(AiProperties properties, AssistantAccess access, AssistantAuditLog audit,
                                   ObjectProvider<DefinitionAuthoringParticipant> participants) {
        AiProperties.Assistant assistant = properties.getAssistant();
        return new DesignTopic(new DefinitionDrafts(participants.orderedStream().toList()), access,
            new AssistantLimits(assistant.getMaxToolCalls(), assistant.getMaxRepairRounds()), audit);
    }

    /**
     * The assistant, built only when enabled, over every {@code AssistantTopic} bean (the design topic, and whatever
     * the features and the application contribute) and one {@link AnalysisTopic} for every {@code AnalysisProvider}. Each turn reaches the model its organization subscribed to, with
     * that organization's key. Authorization comes from the application's {@link AssistantAccess} bean, or the default,
     * and from each topic's own access check.
     */
    @Bean
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public TopicAssistant topicAssistant(AiProperties properties, AssistantModels models, AssistantAccess access,
                                         AssistantAuditLog audit, AssistantQuota quota, AssistantSessions sessions,
                                         ObjectProvider<AssistantTopic> topics,
                                         ObjectProvider<AnalysisProvider> analyses) {
        AiProperties.Assistant assistant = properties.getAssistant();
        AssistantLimits limits = new AssistantLimits(assistant.getMaxToolCalls(), assistant.getMaxRepairRounds());
        List<AssistantTopic> all = new ArrayList<>(topics.orderedStream().toList());
        analyses.orderedStream().forEach(provider -> all.add(new AnalysisTopic(provider, access, limits, audit)));
        return new TopicAssistant(models, access, audit, quota, sessions, all);
    }

    /**
     * The authoring assist, built only when the assistant is enabled, over whatever {@code AuthoringAssistParticipant}
     * the features contribute; it shares the assistant's model, access, limits, audit and quota.
     */
    @Bean
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public AuthoringAssist authoringAssist(AiProperties properties, AssistantModels models, AssistantAccess access,
                                           AssistantAuditLog audit, AssistantQuota quota,
                                           ObjectProvider<AuthoringAssistParticipant> participants) {
        AiProperties.Assistant assistant = properties.getAssistant();
        return new AuthoringAssist(models, access,
            new AssistantLimits(assistant.getMaxToolCalls(), assistant.getMaxRepairRounds()), audit, quota,
            participants.orderedStream().toList());
    }

    /** The design conversations, kept in this application's database and expired when idle. */
    @Bean
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public AssistantSessions assistantSessions(AssistantSessionRepository repository, AiProperties properties) {
        AiProperties.Assistant assistant = properties.getAssistant();
        return new AssistantSessions(repository, Clock.systemUTC(), assistant.getSessionHistoryMessages(),
            assistant.getSessionIdleTimeout());
    }

    /** Expires the idle conversations; see {@link AssistantSessionPurger}. */
    @Bean
    @ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
    public AssistantSessionPurger assistantSessionPurger(AssistantSessions sessions) {
        return new AssistantSessionPurger(sessions);
    }
}
