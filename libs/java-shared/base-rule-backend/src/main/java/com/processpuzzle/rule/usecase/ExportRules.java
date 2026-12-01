package com.processpuzzle.rule.usecase;

import com.processpuzzle.core.definition.Channel;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.rule.adapter.inbound.dto.RuleYamlDocument;
import com.processpuzzle.rule.adapter.inbound.dto.RuleYamlEntry;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class ExportRules {

    private final RuleDefinitionRepository repository;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory())
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    public ExportRules(RuleDefinitionRepository repository) {
        this.repository = repository;
    }

    /**
     * The exported entries carry no {@code orgKey} — that is what makes an export from one
     * organization importable into another.
     */
    public byte[] execute(String orgKey, String context) throws IOException {
        List<RuleDefinition> rules = context != null
                ? repository.findByOrgKeyAndContextAndChannel(orgKey, context, Channel.DRAFT)
                : repository.findByOrgKeyAndChannel(orgKey, Channel.DRAFT);

        return yamlMapper.writeValueAsBytes(new RuleYamlDocument(rules.stream().map(ExportRules::toEntry).toList()));
    }

    /**
     * The entries of one revision of every rule of the organization, in the YAML shape the import reads. A bundle export
     * reads {@link Channel#RELEASED}: what was released is what was tested.
     */
    public List<RuleYamlEntry> entries(String orgKey, Channel channel) {
        return repository.findByOrgKeyAndChannel(orgKey, channel).stream().map(ExportRules::toEntry).toList();
    }

    private static RuleYamlEntry toEntry(RuleDefinition r) {
        return new RuleYamlEntry(
                r.getId(), r.getName(), r.getDescription(), r.getContext(),
                r.getExpression(), r.getSeverity().name(),
                r.getMessage(), r.getTranslocoId(), r.getExtendsRuleId(),
                r.isOverride() ? Boolean.TRUE : null,
                r.isEnabled() ? null : Boolean.FALSE,
                r.getFields().isEmpty() ? null : List.copyOf(r.getFields()));
    }
}
