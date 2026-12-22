package com.processpuzzle.baseentity.definition.usecases;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.common.NotFoundException;
import com.processpuzzle.baseentity.definition.domain.BaseEntityAttribute;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityCreateInitialization;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionValidator;
import com.processpuzzle.baseentity.definition.domain.EntityLifecycle;
import com.processpuzzle.baseentity.definition.domain.FormControlType;
import com.processpuzzle.baseentity.definition.domain.ValueKind;
import com.processpuzzle.baseentity.definition.usecases.inbound.AddAttributeUseCase;
import com.processpuzzle.baseentity.definition.usecases.inbound.CreateEntityDefinitionUseCase;
import com.processpuzzle.baseentity.definition.usecases.inbound.DeleteAttributeUseCase;
import com.processpuzzle.baseentity.definition.usecases.inbound.DeleteEntityDefinitionUseCase;
import com.processpuzzle.baseentity.definition.usecases.inbound.FindAllEntityDefinitionsUseCase;
import com.processpuzzle.baseentity.definition.usecases.inbound.FindEntityDefinitionByCodeUseCase;
import com.processpuzzle.baseentity.definition.usecases.inbound.ReplaceAttributeUseCase;
import com.processpuzzle.baseentity.definition.usecases.inbound.ReplaceEntityDefinitionUseCase;
import com.processpuzzle.baseentity.definition.usecases.outbound.EntityInstanceExistenceCheckPort;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DefinitionUseCasesTest {

    private static final String ORG = "acme";

    @Mock
    private EntityDefinitionRepository repository;

    @Mock
    private EntityDefinitionValidator validator;

    @Mock
    private EntityInstanceExistenceCheckPort existenceCheckPort;

    private CreateEntityDefinitionUseCase createUseCase;
    private ReplaceEntityDefinitionUseCase replaceUseCase;
    private DeleteEntityDefinitionUseCase deleteUseCase;
    private FindAllEntityDefinitionsUseCase findAllUseCase;
    private FindEntityDefinitionByCodeUseCase findByCodeUseCase;
    private AddAttributeUseCase addAttributeUseCase;
    private ReplaceAttributeUseCase replaceAttributeUseCase;
    private DeleteAttributeUseCase deleteAttributeUseCase;

    @BeforeEach
    void setUp() {
        // No data-space directory: a host without commons, where nothing is shared.
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.processpuzzle.core.tenancy.DataSpaceDirectory> noDataSpaces =
            org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        com.processpuzzle.baseentity.definition.domain.EntitySharingValidator sharing =
            new com.processpuzzle.baseentity.definition.domain.EntitySharingValidator(repository, noDataSpaces);
        createUseCase = new CreateEntityDefinitionUseCase(repository, validator, sharing);
        replaceUseCase = new ReplaceEntityDefinitionUseCase(repository, validator, sharing);
        deleteUseCase = new DeleteEntityDefinitionUseCase(repository, existenceCheckPort);
        findAllUseCase = new FindAllEntityDefinitionsUseCase(repository, noDataSpaces);
        findByCodeUseCase = new FindEntityDefinitionByCodeUseCase(repository, noDataSpaces);
        addAttributeUseCase = new AddAttributeUseCase(repository, validator);
        replaceAttributeUseCase = new ReplaceAttributeUseCase(repository, validator);
        deleteAttributeUseCase = new DeleteAttributeUseCase(repository);
    }

    @Test
    void createEntityDefinition_success() {
        BaseEntityDefinition input = BaseEntityDefinition.builder().code("partner").name("Partner").build();
        when(repository.existsByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(false);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityDefinition result = createUseCase.create(ORG, input);

        assertThat(result.getCode()).isEqualTo("partner");
        verify(validator).validate(input);
        verify(repository).save(input);
    }

    @Test
    void createEntityDefinition_setsOrgKeyOnTheDefinition() {
        BaseEntityDefinition input = BaseEntityDefinition.builder().code("partner").orgKey("someone-else").build();
        when(repository.existsByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(false);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityDefinition result = createUseCase.create(ORG, input);

        assertThat(result.getOrgKey()).isEqualTo(ORG);
    }

    @Test
    void createEntityDefinition_sameCodeInAnotherOrg_doesNotConflict() {
        BaseEntityDefinition input = BaseEntityDefinition.builder().code("partner").build();
        when(repository.existsByOrgKeyAndCodeAndChannel("globex", "partner", Channel.DRAFT)).thenReturn(false);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityDefinition result = createUseCase.create("globex", input);

        assertThat(result.getOrgKey()).isEqualTo("globex");
        verify(repository).existsByOrgKeyAndCodeAndChannel("globex", "partner", Channel.DRAFT);
        verify(repository, never()).existsByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT);
    }

    @Test
    void createEntityDefinition_alreadyExists_throwsConflict() {
        BaseEntityDefinition input = BaseEntityDefinition.builder().code("partner").build();
        when(repository.existsByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(true);

        assertThatThrownBy(() -> createUseCase.create(ORG, input))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void replaceEntityDefinition_success() {
        BaseEntityAttribute existingAttribute = BaseEntityAttribute.builder().code("email").name("Old email").build();
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
            .id(UUID.randomUUID())
            .code("partner")
            .name("Old")
            .attributes(new ArrayList<>(List.of(existingAttribute)))
            .build();
        BaseEntityAttribute updatedAttribute = BaseEntityAttribute.builder().code("email").name("New email").build();
        BaseEntityDefinition update = BaseEntityDefinition.builder()
            .code("partner")
            .name("New")
            .attributes(List.of(updatedAttribute))
            .build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityDefinition result = replaceUseCase.replace(ORG, "partner", update);

        assertThat(result.getName()).isEqualTo("New");
        assertThat(result.getAttributes()).containsExactly(existingAttribute);
        assertThat(existingAttribute.getName()).isEqualTo("New email");
        verify(validator).validate(existing);
        verify(repository).save(existing);
    }

    @Test
    void replaceEntityDefinition_updatesLifecycle() {
        EntityLifecycle existingLifecycle = new EntityLifecycle(List.of(new EntityCreateInitialization(
            "inverse:sailrc-race-registration.race", "participants", Map.of("registration", "$id"))));
        EntityLifecycle updatedLifecycle = new EntityLifecycle(List.of(new EntityCreateInitialization(
            "inverse:sailrc-race-registration.race", "participants",
            Map.of("registration", "$id", "sailNumber", "boat.sailNumber"))));
        BaseEntityDefinition existing = BaseEntityDefinition.builder().code("race-lap").lifecycle(existingLifecycle).build();
        BaseEntityDefinition update = BaseEntityDefinition.builder().code("race-lap").lifecycle(updatedLifecycle).build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "race-lap", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityDefinition result = replaceUseCase.replace(ORG, "race-lap", update);

        assertThat(result.getLifecycle().getOnCreate()).containsExactlyElementsOf(updatedLifecycle.getOnCreate());
    }

    @Test
    void replaceEntityDefinition_keepsTheAttributesDefaultAvatar() {
        BaseEntityAttribute existingAttribute = BaseEntityAttribute.builder().code("photo").name("Photo").defaultAvatar("old.png").build();
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
            .id(UUID.randomUUID())
            .code("partner")
            .name("Partner")
            .attributes(new ArrayList<>(List.of(existingAttribute)))
            .build();
        BaseEntityAttribute updatedAttribute = BaseEntityAttribute.builder().code("photo").name("Photo").defaultAvatar("new.png").build();
        BaseEntityDefinition update = BaseEntityDefinition.builder().code("partner").name("Partner").attributes(List.of(updatedAttribute)).build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        replaceUseCase.replace(ORG, "partner", update);

        assertThat(existingAttribute.getDefaultAvatar()).isEqualTo("new.png");
    }

    @Test
    void replaceEntityDefinition_codeMismatch_throwsConflict() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder().id(UUID.randomUUID()).code("partner").name("Old").build();
        BaseEntityDefinition update = BaseEntityDefinition.builder().code("different").name("New").build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> replaceUseCase.replace(ORG, "partner", update))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deleteEntityDefinition_success() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder().code("partner").build();
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(existenceCheckPort.existsAnyInstanceOf(ORG, "partner")).thenReturn(false);
        when(repository.findAllByOrgKeyAndChannel(ORG, Channel.DRAFT)).thenReturn(List.of(existing));

        deleteUseCase.delete(ORG, "partner");

        verify(repository).delete(existing);
    }

    @Test
    void deleteEntityDefinition_instancesExist_throwsConflict() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder().code("partner").build();
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(existenceCheckPort.existsAnyInstanceOf(ORG, "partner")).thenReturn(true);

        assertThatThrownBy(() -> deleteUseCase.delete(ORG, "partner"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void addAttribute_success() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
                .code("partner")
                .attributes(new ArrayList<>())
                .build();
        BaseEntityAttribute attribute = BaseEntityAttribute.builder().code("email").name("Email").build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityAttribute result = addAttributeUseCase.addAttribute(ORG, "partner", attribute);

        assertThat(result.getCode()).isEqualTo("email");
        assertThat(existing.getAttributes()).contains(attribute);
        verify(validator).validate(existing);
    }

    @Test
    void addAttribute_alreadyExists_throwsConflict() {
        BaseEntityAttribute existingAttr = BaseEntityAttribute.builder().code("email").build();
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
                .code("partner")
                .attributes(new ArrayList<>(List.of(existingAttr)))
                .build();
        BaseEntityAttribute duplicate = BaseEntityAttribute.builder().code("email").build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> addAttributeUseCase.addAttribute(ORG, "partner", duplicate))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void replaceAttribute_success() {
        BaseEntityAttribute existingAttr = BaseEntityAttribute.builder().code("email").name("Old").build();
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
                .code("partner")
                .attributes(new ArrayList<>(List.of(existingAttr)))
                .build();
        BaseEntityAttribute replacement = BaseEntityAttribute.builder().code("email").name("New").valueKind(ValueKind.TEXT).formControlType(FormControlType.TEXT).build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityAttribute result = replaceAttributeUseCase.replaceAttribute(ORG, "partner", "email", replacement);

        assertThat(result.getName()).isEqualTo("New");
        verify(validator).validate(existing);
    }

    @Test
    void replaceAttribute_takesEveryAuthoredFieldButKeepsTheCodeItWasAddressedBy() {
        BaseEntityAttribute existingAttr = BaseEntityAttribute.builder().code("weight").name("Old").build();
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
                .code("item")
                .attributes(new ArrayList<>(List.of(existingAttr)))
                .build();
        BaseEntityAttribute replacement = BaseEntityAttribute.builder().code("renamed").name("Weight").valueKind(ValueKind.REFERENCE)
                .formControlType(FormControlType.QUANTITY).quantityKind("MASS").allowedUnits(List.of("kg", "g")).defaultUnit("kg").scale(3)
                .allowedCurrencies(List.of("EUR")).defaultCurrency("EUR").dimensionCount(3).defaultAvatar("scale").build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "item", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        BaseEntityAttribute result = replaceAttributeUseCase.replaceAttribute(ORG, "item", "weight", replacement);

        assertThat(result).isSameAs(existingAttr);
        assertThat(result.getCode()).isEqualTo("weight");
        assertThat(result.getQuantityKind()).isEqualTo("MASS");
        assertThat(result.getAllowedUnits()).containsExactly("kg", "g");
        assertThat(result.getDefaultUnit()).isEqualTo("kg");
        assertThat(result.getScale()).isEqualTo(3);
        assertThat(result.getAllowedCurrencies()).containsExactly("EUR");
        assertThat(result.getDefaultCurrency()).isEqualTo("EUR");
        assertThat(result.getDimensionCount()).isEqualTo(3);
        assertThat(result.getDefaultAvatar()).isEqualTo("scale");
    }

    @Test
    void deleteAttribute_success() {
        BaseEntityAttribute existingAttr = BaseEntityAttribute.builder().code("email").build();
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
                .code("partner")
                .attributes(new ArrayList<>(List.of(existingAttr)))
                .build();

        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));

        deleteAttributeUseCase.deleteAttribute(ORG, "partner", "email");

        assertThat(existing.getAttributes()).isEmpty();
        verify(repository).save(existing);
    }

    @Test
    void findAll_withNullFilters_queriesSuccessfully() {
        Pageable pageable = PageRequest.of(0, 20);
        BaseEntityDefinition def = BaseEntityDefinition.builder().code("partner").build();
        when(repository.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(def)));

        Page<BaseEntityDefinition> result = findAllUseCase.findAll(ORG, Channel.DRAFT, null, null, pageable);

        assertThat(result.getContent()).containsExactly(def);
        verify(repository).findAll(any(Specification.class), eq(pageable));
    }

    @Test
    void findAll_withFilters_queriesSuccessfully() {
        Pageable pageable = PageRequest.of(0, 20);
        BaseEntityDefinition def = BaseEntityDefinition.builder().code("partner").status(EntityDefinitionStatus.ACTIVE).isEmbedded(false).build();
        when(repository.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(def)));

        Page<BaseEntityDefinition> result = findAllUseCase.findAll(ORG, Channel.DRAFT, EntityDefinitionStatus.ACTIVE, false, pageable);

        assertThat(result.getContent()).containsExactly(def);
        verify(repository).findAll(any(Specification.class), eq(pageable));
    }

    @Test
    @SuppressWarnings("unchecked")
    void findAll_restrictsTheQueryToTheOrganization() {
        Pageable pageable = PageRequest.of(0, 20);
        when(repository.findAll(any(Specification.class), eq(pageable))).thenReturn(Page.empty());

        findAllUseCase.findAll(ORG, Channel.DRAFT, null, null, pageable);

        ArgumentCaptor<Specification<BaseEntityDefinition>> captor = ArgumentCaptor.forClass(Specification.class);
        verify(repository).findAll(captor.capture(), eq(pageable));
        Root<BaseEntityDefinition> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Path<Object> orgKeyPath = mock(Path.class);
        when(root.get("orgKey")).thenReturn(orgKeyPath);

        captor.getValue().toPredicate(root, query, cb);

        verify(cb).equal(orgKeyPath, ORG);
    }

    @Test
    void findByCode_success() {
        BaseEntityDefinition def = BaseEntityDefinition.builder().code("partner").build();
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(def));

        BaseEntityDefinition result = findByCodeUseCase.findByCode(ORG, "partner", Channel.DRAFT);

        assertThat(result).isSameAs(def);
    }

    @Test
    void findByCode_notFound_throwsNotFound() {
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "unknown", Channel.DRAFT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> findByCodeUseCase.findByCode(ORG, "unknown", Channel.DRAFT))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void replaceEntityDefinition_notFound_throwsNotFound() {
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "unknown", Channel.DRAFT)).thenReturn(Optional.empty());

        BaseEntityDefinition update = BaseEntityDefinition.builder().code("unknown").build();
        assertThatThrownBy(() -> replaceUseCase.replace(ORG, "unknown", update))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteEntityDefinition_notFound_throwsNotFound() {
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "unknown", Channel.DRAFT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deleteUseCase.delete(ORG, "unknown"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteEntityDefinition_hasComponentParentDependents_throwsConflict() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder().code("address").build();
        BaseEntityDefinition dependent = BaseEntityDefinition.builder()
            .code("partner")
            .componentParents(List.of("address"))
            .build();
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "address", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(existenceCheckPort.existsAnyInstanceOf(ORG, "address")).thenReturn(false);
        when(repository.findAllByOrgKeyAndChannel(ORG, Channel.DRAFT)).thenReturn(List.of(existing, dependent));

        assertThatThrownBy(() -> deleteUseCase.delete(ORG, "address"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is still declared as a componentParent by another definition");
    }

    @Test
    void findByCode_definitionOfAnotherOrg_isNotFound() {
        when(repository.findByOrgKeyAndCodeAndChannel("globex", "partner", Channel.DRAFT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> findByCodeUseCase.findByCode("globex", "partner", Channel.DRAFT))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteEntityDefinition_componentParentInAnotherOrg_doesNotBlock() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder().code("address").build();
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "address", Channel.DRAFT)).thenReturn(Optional.of(existing));
        when(existenceCheckPort.existsAnyInstanceOf(ORG, "address")).thenReturn(false);
        when(repository.findAllByOrgKeyAndChannel(ORG, Channel.DRAFT)).thenReturn(List.of(existing));

        deleteUseCase.delete(ORG, "address");

        verify(repository).delete(existing);
        verify(repository, never()).findAll();
    }

    @Test
    void addAttribute_definitionNotFound_throwsNotFound() {
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "unknown", Channel.DRAFT)).thenReturn(Optional.empty());

        BaseEntityAttribute attr = BaseEntityAttribute.builder().code("email").build();
        assertThatThrownBy(() -> addAttributeUseCase.addAttribute(ORG, "unknown", attr))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void replaceAttribute_definitionNotFound_throwsNotFound() {
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "unknown", Channel.DRAFT)).thenReturn(Optional.empty());

        BaseEntityAttribute attr = BaseEntityAttribute.builder().code("email").build();
        assertThatThrownBy(() -> replaceAttributeUseCase.replaceAttribute(ORG, "unknown", "email", attr))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void replaceAttribute_attributeNotFound_throwsNotFound() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
                .code("partner")
                .attributes(new ArrayList<>())
                .build();
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));

        BaseEntityAttribute attr = BaseEntityAttribute.builder().code("email").build();
        assertThatThrownBy(() -> replaceAttributeUseCase.replaceAttribute(ORG, "partner", "email", attr))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteAttribute_definitionNotFound_throwsNotFound() {
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "unknown", Channel.DRAFT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deleteAttributeUseCase.deleteAttribute(ORG, "unknown", "email"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteAttribute_attributeNotFound_throwsNotFound() {
        BaseEntityDefinition existing = BaseEntityDefinition.builder()
                .code("partner")
                .attributes(new ArrayList<>())
                .build();
        when(repository.findByOrgKeyAndCodeAndChannel(ORG, "partner", Channel.DRAFT)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> deleteAttributeUseCase.deleteAttribute(ORG, "partner", "email"))
                .isInstanceOf(NotFoundException.class);
    }
}
