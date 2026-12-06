package com.processpuzzle.rule.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.rule.adapter.inbound.RuleMapper;
import com.processpuzzle.rule.domain.PlatformRules;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import com.processpuzzle.rule.model.RuleDefinitionInput;
import com.processpuzzle.rule.usecase.exception.RuleAlreadyExistsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CreateRule {

    private final RuleDefinitionRepository repository;
    private final RuleExtendsValidator extendsValidator;
    private final RuleMapper mapper;

    public CreateRule(RuleDefinitionRepository repository,
                      RuleExtendsValidator extendsValidator,
                      RuleMapper mapper) {
        this.repository = repository;
        this.extendsValidator = extendsValidator;
        this.mapper = mapper;
    }

    public RuleDefinition execute(String orgKey, RuleDefinitionInput input) {
        // An explicit existence check rather than relying on save(): with an assigned composite id
        // save() merges, so a create would silently overwrite instead of conflicting.
        if (repository.existsByOrgKeyAndIdAndChannel(orgKey, input.getId(), Channel.DRAFT)) {
            throw new RuleAlreadyExistsException(orgKey, input.getId());
        }
        // A platform rule's id is taken for every tenant: evaluation would ignore the tenant's rule of that id.
        if (!PlatformRules.isPlatform(orgKey)
                && repository.existsByOrgKeyAndIdAndChannel(PlatformRules.ORG_KEY, input.getId(), Channel.DRAFT)) {
            throw new RuleAlreadyExistsException(orgKey, input.getId());
        }
        extendsValidator.validate(orgKey, input.getId(), input.getExtendsRuleId());

        RuleDefinition rule = mapper.toDomain(orgKey, input);
        return repository.save(rule);
    }
}
