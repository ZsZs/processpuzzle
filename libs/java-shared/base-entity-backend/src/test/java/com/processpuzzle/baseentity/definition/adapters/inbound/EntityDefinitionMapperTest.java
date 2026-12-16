package com.processpuzzle.baseentity.definition.adapters.inbound;

import com.processpuzzle.baseentity.definition.domain.BaseEntityAttribute;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.DateFormat;
import com.processpuzzle.baseentity.model.AttributeDateFormat;
import com.processpuzzle.baseentity.model.DateStyle;
import com.processpuzzle.baseentity.model.TimeStyle;
import com.processpuzzle.baseentity.definition.domain.FlexBoxContainer;
import com.processpuzzle.baseentity.definition.domain.FlexBoxDescriptor;
import com.processpuzzle.baseentity.model.BaseEntityAttributeInput;
import com.processpuzzle.baseentity.model.BaseEntityDefinitionInput;
import com.processpuzzle.baseentity.model.EntityDefinitionStatus;
import com.processpuzzle.baseentity.model.FlexDirection;
import com.processpuzzle.baseentity.model.FormControlType;
import com.processpuzzle.baseentity.model.MapProvider;
import com.processpuzzle.baseentity.model.Page;
import com.processpuzzle.baseentity.model.ValueKind;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EntityDefinitionMapperTest {

    private EntityDefinitionMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new EntityDefinitionMapper();
    }

    /** Mapped by name, so a member added to one enum and not the other only fails when a definition uses it. */
    @Test
    void formControlType_contractAndDomainNameTheSameMembers() {
        for (FormControlType type : FormControlType.values()) {
            assertThat(mapper.toModelFormControlType(mapper.toDomainFormControlType(type))).isEqualTo(type);
        }
        assertThat(com.processpuzzle.baseentity.definition.domain.FormControlType.values()).hasSameSizeAs(FormControlType.values());
        assertThat(mapper.toDomainFormControlType(FormControlType.COMMENTS))
                .isEqualTo(com.processpuzzle.baseentity.definition.domain.FormControlType.COMMENTS);
    }

    @Test
    void toDomain_and_toModel_roundTrip() {
        BaseEntityAttributeInput attrInput = new BaseEntityAttributeInput();
        attrInput.setCode("name");
        attrInput.setName("Name");
        attrInput.setDisplayOrder(1);
        attrInput.setValueKind(ValueKind.TEXT);
        attrInput.setFormControlType(FormControlType.TEXT);
        attrInput.setRequired(true);

        BaseEntityDefinitionInput input = new BaseEntityDefinitionInput();
        input.setCode("partner");
        input.setName("Partner");
        input.setDescription("Partner entity");
        input.setStatus(EntityDefinitionStatus.ACTIVE);
        input.setComponentParents(List.of());
        input.setIsEmbedded(false);
        input.setCanContextObject(true);
        input.setAttributes(List.of(attrInput));

        BaseEntityDefinition domain = mapper.toDomain(input);
        assertThat(domain.isCanContextObject()).isTrue();
        assertThat(domain.getCode()).isEqualTo("partner");
        assertThat(domain.getAttributes()).hasSize(1);
        assertThat(domain.getAttributes().get(0).getEntityDefinition()).isSameAs(domain);

        com.processpuzzle.baseentity.model.BaseEntityDefinition model = mapper.toModel(domain);
        assertThat(model.getCode()).isEqualTo("partner");
        assertThat(model.getCanContextObject()).isTrue();
        assertThat(model.getAttributes()).hasSize(1);
        assertThat(model.getAttributes().get(0).getCode()).isEqualTo("name");
    }

    @Test
    void lifecycle_onCreate_roundTripsFromInputToModel() {
        BaseEntityDefinitionInput input = new BaseEntityDefinitionInput().code("lap").name("Lap")
                .lifecycle(new com.processpuzzle.baseentity.model.EntityLifecycle().onCreate(List.of(
                        new com.processpuzzle.baseentity.model.EntityCreateInitialization()
                                .source("race.registrations").target("participants"))));

        BaseEntityDefinition domain = mapper.toDomain(input);
        assertThat(domain.getLifecycle().getOnCreate()).hasSize(1);
        assertThat(domain.getLifecycle().getOnCreate().get(0).getSource()).isEqualTo("race.registrations");
        assertThat(domain.getLifecycle().getOnCreate().get(0).getTarget()).isEqualTo("participants");

        com.processpuzzle.baseentity.model.BaseEntityDefinition model = mapper.toModel(domain);
        assertThat(model.getLifecycle().getOnCreate()).hasSize(1);
        assertThat(model.getLifecycle().getOnCreate().get(0).getSource()).isEqualTo("race.registrations");
        assertThat(model.getLifecycle().getOnCreate().get(0).getTarget()).isEqualTo("participants");
    }

    @Test
    void toModel_leavesSnapshotFieldsNullWhenAttributeHasNone() {
        // A definition saved before the field existed has null, and must map without failing or changing its fingerprint.
        BaseEntityAttribute legacy = BaseEntityAttribute.builder().code("title").name("Title").valueKind(com.processpuzzle.baseentity.definition.domain.ValueKind.TEXT).build();
        legacy.setSnapshotFields(null);
        assertThat(mapper.toModel(legacy).getSnapshotFields()).isNull();

        BaseEntityAttribute empty = BaseEntityAttribute.builder().code("title").name("Title").valueKind(com.processpuzzle.baseentity.definition.domain.ValueKind.TEXT).build();
        assertThat(mapper.toModel(empty).getSnapshotFields()).isNull();
    }

    @Test
    void toModel_copiesSnapshotFieldsWhenThereAre() {
        BaseEntityAttribute boat = BaseEntityAttribute.builder().code("boat").name("Boat").valueKind(com.processpuzzle.baseentity.definition.domain.ValueKind.REFERENCE)
            .formControlType(com.processpuzzle.baseentity.definition.domain.FormControlType.FOREIGN_KEY).linkedEntityType("boat")
            .snapshotFields(List.of("sailNumber")).build();
        assertThat(mapper.toModel(boat).getSnapshotFields()).containsExactly("sailNumber");
    }

    @Test
    void dateFormat_roundTripsThroughAttributeAndDescriptor() {
        BaseEntityAttributeInput attrInput = new BaseEntityAttributeInput();
        attrInput.setCode("born");
        attrInput.setName("Born");
        attrInput.setValueKind(ValueKind.DATE_TIME);
        attrInput.setFormControlType(FormControlType.DATE_TIME);
        attrInput.setDateFormat(new AttributeDateFormat().dateStyle(DateStyle.SHORT).timeStyle(TimeStyle.MEDIUM));

        BaseEntityAttribute domain = mapper.toDomain(attrInput);
        assertThat(domain.getDateFormat()).isEqualTo(new DateFormat(
                com.processpuzzle.baseentity.definition.domain.DateStyle.SHORT,
                com.processpuzzle.baseentity.definition.domain.TimeStyle.MEDIUM));

        com.processpuzzle.baseentity.model.BaseEntityAttribute model = mapper.toModel(domain);
        assertThat(model.getDateFormat().getDateStyle()).isEqualTo(DateStyle.SHORT);
        assertThat(model.getDateFormat().getTimeStyle()).isEqualTo(TimeStyle.MEDIUM);

        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor descriptor = mapper.toAttributeDescriptor(domain);
        assertThat(descriptor.getDateFormat()).isEqualTo(domain.getDateFormat());

        com.processpuzzle.baseentity.model.AttributeDescriptor descriptorModel = mapper.toModel(descriptor);
        assertThat(descriptorModel.getDateFormat().getDateStyle()).isEqualTo(DateStyle.SHORT);
        assertThat(mapper.toDomain(descriptorModel).getDateFormat()).isEqualTo(domain.getDateFormat());
    }

    @Test
    void autosizeColumn_roundTripsFromInputToModelAndDescriptor() {
        BaseEntityAttributeInput attrInput = new BaseEntityAttributeInput();
        attrInput.setCode("status");
        attrInput.setValueKind(ValueKind.TEXT);
        attrInput.setFormControlType(FormControlType.TEXT);
        attrInput.setAutosizeColumn(true);

        BaseEntityAttribute domain = mapper.toDomain(attrInput);
        assertThat(domain.isAutosizeColumn()).isTrue();
        assertThat(mapper.toModel(domain).getAutosizeColumn()).isTrue();
        assertThat(mapper.toAttributeDescriptor(domain).isAutosizeColumn()).isTrue();

        attrInput.setAutosizeColumn(null);
        assertThat(mapper.toDomain(attrInput).isAutosizeColumn()).isFalse();
    }

    @Test
    void hideInTable_roundTripsFromInputToModelAndDescriptor() {
        BaseEntityAttributeInput attrInput = new BaseEntityAttributeInput();
        attrInput.setCode("internal");
        attrInput.setValueKind(ValueKind.TEXT);
        attrInput.setFormControlType(FormControlType.TEXT);
        attrInput.setHideInTable(true);

        BaseEntityAttribute domain = mapper.toDomain(attrInput);
        assertThat(domain.isHideInTable()).isTrue();
        assertThat(mapper.toModel(domain).getHideInTable()).isTrue();
        assertThat(mapper.toAttributeDescriptor(domain).getHideInTable()).isTrue();

        attrInput.setHideInTable(null);
        assertThat(mapper.toDomain(attrInput).isHideInTable()).isFalse();
    }

    @Test
    void defaultAvatar_roundTripsFromInputToModelAndDescriptor() {
        BaseEntityAttributeInput attrInput = new BaseEntityAttributeInput();
        attrInput.setCode("avatar");
        attrInput.setValueKind(ValueKind.REFERENCE);
        attrInput.setFormControlType(FormControlType.AVATAR);
        attrInput.setDefaultAvatar("sailing");

        BaseEntityAttribute domain = mapper.toDomain(attrInput);
        assertThat(domain.getDefaultAvatar()).isEqualTo("sailing");
        assertThat(mapper.toModel(domain).getDefaultAvatar()).isEqualTo("sailing");
        assertThat(mapper.toAttributeDescriptor(domain).getDefaultAvatar()).isEqualTo("sailing");

        com.processpuzzle.baseentity.model.AttributeDescriptor descriptorModel = mapper.toModel(mapper.toAttributeDescriptor(domain));
        assertThat(descriptorModel.getDefaultAvatar()).isEqualTo("sailing");
        assertThat(mapper.toDomain(descriptorModel).getDefaultAvatar()).isEqualTo("sailing");
    }

    @Test
    void addressMapOptions_roundTripFromInputToModel() {
        BaseEntityAttributeInput attrInput = new BaseEntityAttributeInput();
        attrInput.setCode("address");
        attrInput.setValueKind(ValueKind.REFERENCE);
        attrInput.setFormControlType(FormControlType.ADDRESS);
        attrInput.setShowMap(true);
        attrInput.setMapProvider(MapProvider.GOOGLE);
        attrInput.setDefaultCountry("HU");

        BaseEntityAttribute domain = mapper.toDomain(attrInput);
        assertThat(domain.isShowMap()).isTrue();
        assertThat(domain.getMapProvider()).isEqualTo(com.processpuzzle.baseentity.definition.domain.MapProvider.GOOGLE);
        assertThat(domain.getDefaultCountry()).isEqualTo("HU");

        com.processpuzzle.baseentity.model.BaseEntityAttribute model = mapper.toModel(domain);
        assertThat(model.getShowMap()).isTrue();
        assertThat(model.getMapProvider()).isEqualTo(MapProvider.GOOGLE);
        assertThat(model.getDefaultCountry()).isEqualTo("HU");

        attrInput.setShowMap(null);
        attrInput.setMapProvider(null);
        BaseEntityAttribute withoutMap = mapper.toDomain(attrInput);
        assertThat(withoutMap.isShowMap()).isFalse();
        assertThat(withoutMap.getMapProvider()).isNull();
        assertThat(mapper.toModel(withoutMap).getMapProvider()).isNull();
    }

    @Test
    void measureOptions_roundTripFromInputToModel() {
        BaseEntityAttributeInput input = new BaseEntityAttributeInput();
        input.setCode("weight");
        input.setValueKind(ValueKind.REFERENCE);
        input.setFormControlType(FormControlType.QUANTITY);
        input.setQuantityKind("MASS");
        input.setAllowedUnits(List.of("kg", "g"));
        input.setDefaultUnit("kg");
        input.setScale(3);
        input.setAllowedCurrencies(List.of("EUR"));
        input.setDefaultCurrency("EUR");
        input.setDimensionCount(3);

        BaseEntityAttribute domain = mapper.toDomain(input);
        assertThat(domain.getQuantityKind()).isEqualTo("MASS");
        assertThat(domain.getAllowedUnits()).containsExactly("kg", "g");
        assertThat(domain.getDefaultUnit()).isEqualTo("kg");
        assertThat(domain.getScale()).isEqualTo(3);
        assertThat(domain.getAllowedCurrencies()).containsExactly("EUR");
        assertThat(domain.getDefaultCurrency()).isEqualTo("EUR");
        assertThat(domain.getDimensionCount()).isEqualTo(3);

        com.processpuzzle.baseentity.model.BaseEntityAttribute model = mapper.toModel(domain);
        assertThat(model.getFormControlType()).isEqualTo(FormControlType.QUANTITY);
        assertThat(model.getQuantityKind()).isEqualTo("MASS");
        assertThat(model.getAllowedUnits()).containsExactly("kg", "g");
        assertThat(model.getDefaultUnit()).isEqualTo("kg");
        assertThat(model.getScale()).isEqualTo(3);
        assertThat(model.getAllowedCurrencies()).containsExactly("EUR");
        assertThat(model.getDefaultCurrency()).isEqualTo("EUR");
        assertThat(model.getDimensionCount()).isEqualTo(3);
    }

    @Test
    void measureOptions_leftOut_staysUnsetInTheDomain() {
        BaseEntityAttributeInput input = new BaseEntityAttributeInput();
        input.setCode("price");
        input.setValueKind(ValueKind.REFERENCE);
        input.setFormControlType(FormControlType.MONEY);

        BaseEntityAttribute domain = mapper.toDomain(input);

        assertThat(domain.getAllowedUnits()).as("the generated DTO's empty list is not 'set'").isNull();
        assertThat(domain.getAllowedCurrencies()).isNull();
        assertThat(domain.getScale()).isNull();
        assertThat(domain.getDimensionCount()).isNull();
        assertThat(mapper.toModel(domain).getAllowedCurrencies()).isNull();
    }

    @Test
    void multiplicity_roundTripsFromInputToModel() {
        BaseEntityAttributeInput attrInput = new BaseEntityAttributeInput();
        attrInput.setCode("attachments");
        attrInput.setValueKind(ValueKind.REFERENCE);
        attrInput.setFormControlType(FormControlType.ARTIFACT);
        attrInput.setMultiplicity(com.processpuzzle.baseentity.model.Multiplicity.ZERO_TO_X);
        attrInput.setMaxOccurs(4);

        BaseEntityAttribute domain = mapper.toDomain(attrInput);
        assertThat(domain.getMultiplicity()).isEqualTo(com.processpuzzle.baseentity.definition.domain.Multiplicity.ZERO_TO_X);
        assertThat(domain.getMaxOccurs()).isEqualTo(4);
        assertThat(domain.isMultiValued()).isTrue();
        com.processpuzzle.baseentity.model.BaseEntityAttribute model = mapper.toModel(domain);
        assertThat(model.getMultiplicity()).isEqualTo(com.processpuzzle.baseentity.model.Multiplicity.ZERO_TO_X);
        assertThat(model.getMultiplicity().getValue()).isEqualTo("0..x");
        assertThat(model.getMaxOccurs()).isEqualTo(4);

        attrInput.setMultiplicity(null);
        attrInput.setMaxOccurs(null);
        BaseEntityAttribute single = mapper.toDomain(attrInput);
        assertThat(single.getMultiplicity()).isNull();
        assertThat(single.isMultiValued()).isFalse();
        assertThat(mapper.toModel(single).getMultiplicity()).isNull();
    }

    @Test
    void dateFormat_partialAndAbsent_mapToNulls() {
        assertThat(mapper.toDomain((AttributeDateFormat) null)).isNull();
        assertThat(mapper.toModel((DateFormat) null)).isNull();
        DateFormat dateOnly = mapper.toDomain(new AttributeDateFormat().dateStyle(DateStyle.LONG));
        assertThat(dateOnly.timeStyle()).isNull();
        AttributeDateFormat timeOnly = mapper.toModel(new DateFormat(null, com.processpuzzle.baseentity.definition.domain.TimeStyle.SHORT));
        assertThat(timeOnly.getDateStyle()).isNull();
        assertThat(timeOnly.getTimeStyle()).isEqualTo(TimeStyle.SHORT);
    }

    @Test
    void flexBoxContainer_roundTrip() {
        // Build a nested layout: container with 2 columns containing attributes
        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor nameAttr =
                com.processpuzzle.baseentity.definition.domain.AttributeDescriptor.builder()
                        .attrName("name")
                        .formControlType(com.processpuzzle.baseentity.definition.domain.FormControlType.TEXT_BOX)
                        .label("Name")
                        .required(true)
                        .isLinkToDetails(true)
                        .build();

        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor descriptionAttr =
                com.processpuzzle.baseentity.definition.domain.AttributeDescriptor.builder()
                        .attrName("description")
                        .formControlType(com.processpuzzle.baseentity.definition.domain.FormControlType.TEXTAREA)
                        .label("Description")
                        .build();

        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor numberAttr =
                com.processpuzzle.baseentity.definition.domain.AttributeDescriptor.builder()
                        .attrName("number")
                        .formControlType(com.processpuzzle.baseentity.definition.domain.FormControlType.NUMBER)
                        .label("Number")
                        .build();

        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor enumAttr =
                com.processpuzzle.baseentity.definition.domain.AttributeDescriptor.builder()
                        .attrName("enumValue")
                        .formControlType(com.processpuzzle.baseentity.definition.domain.FormControlType.DROPDOWN)
                        .label("Enum")
                        .selectables(List.of(new com.processpuzzle.baseentity.definition.domain.Selectable("1", "Alpha")))
                        .build();

        FlexBoxContainer col1 = new FlexBoxContainer(
                List.of(nameAttr, descriptionAttr),
                com.processpuzzle.baseentity.definition.domain.FlexDirection.COLUMN
        );
        FlexBoxContainer col2 = new FlexBoxContainer(
                List.of(numberAttr, enumAttr),
                com.processpuzzle.baseentity.definition.domain.FlexDirection.COLUMN
        );

        FlexBoxContainer flexBoxContainer = new FlexBoxContainer(
                List.of(col1, col2),
                com.processpuzzle.baseentity.definition.domain.FlexDirection.CONTAINER
        );
        flexBoxContainer.setStyle(Map.of("column-gap", "20px"));

        // Domain to Model
        com.processpuzzle.baseentity.model.FlexBoxDescriptor model = mapper.toModel(flexBoxContainer);
        assertThat(model.getDirection()).isEqualTo(FlexDirection.CONTAINER);
        assertThat(model.getStyle()).containsEntry("column-gap", "20px");
        assertThat(model.getAttrDescriptors()).hasSize(2);

        // Model to Domain
        FlexBoxContainer domainFromModel = mapper.toDomain(model);
        assertThat(domainFromModel.getDirection()).isEqualTo(com.processpuzzle.baseentity.definition.domain.FlexDirection.CONTAINER);
        assertThat(domainFromModel.getStyle()).containsEntry("column-gap", "20px");
        assertThat(domainFromModel.getAttrDescriptors()).hasSize(2);
        assertThat(domainFromModel.getAttrDescriptors().get(0)).isInstanceOf(FlexBoxContainer.class);
    }

    @Test
    void flexBoxDescriptor_aliasWorks() {
        FlexBoxDescriptor descriptor = new FlexBoxDescriptor(List.of(), com.processpuzzle.baseentity.definition.domain.FlexDirection.ROW);
        assertThat(descriptor.getDirection()).isEqualTo(com.processpuzzle.baseentity.definition.domain.FlexDirection.ROW);
        assertThat(descriptor.getFormControlType()).isEqualTo(com.processpuzzle.baseentity.definition.domain.FormControlType.FLEX_BOX);

        com.processpuzzle.baseentity.model.FlexBoxDescriptor model = mapper.toModel((FlexBoxContainer) descriptor);
        assertThat(model.getDirection()).isEqualTo(FlexDirection.ROW);
    }

    @Test
    void baseEntityDescriptor_roundTrip() {
        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor attr =
                com.processpuzzle.baseentity.definition.domain.AttributeDescriptor.builder()
                        .attrName("code")
                        .formControlType(com.processpuzzle.baseentity.definition.domain.FormControlType.TEXT)
                        .label("Code")
                        .build();

        FlexBoxContainer container = new FlexBoxContainer(List.of(attr), com.processpuzzle.baseentity.definition.domain.FlexDirection.COLUMN);

        com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor entityDescriptor =
                com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor.builder()
                        .entityName("Test Entity")
                        .attrDescriptors(List.of(container))
                        .build();

        com.processpuzzle.baseentity.model.BaseEntityDescriptor model = mapper.toModel(entityDescriptor);
        assertThat(model.getEntityName()).isEqualTo("Test Entity");
        assertThat(model.getAttrDescriptors()).hasSize(1);

        com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor fromModel = mapper.toDomain(model);
        assertThat(fromModel.getEntityName()).isEqualTo("Test Entity");
        assertThat(fromModel.getAttrDescriptors()).hasSize(1);
    }

    @Test
    void toDescriptor_fromBaseEntityDefinition() {
        BaseEntityAttribute attr = BaseEntityAttribute.builder()
                .code("title")
                .name("Title")
                .formControlType(com.processpuzzle.baseentity.definition.domain.FormControlType.TEXT_BOX)
                .required(true)
                .isLinkToDetails(true)
                .autosizeColumn(true)
                .build();

        BaseEntityDefinition def = BaseEntityDefinition.builder()
                .code("article")
                .name("Article")
                .attributes(List.of(attr))
                .build();

        com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor desc = mapper.toDescriptor(def);
        assertThat(desc.getEntityName()).isEqualTo("Article");
        assertThat(desc.getAttrDescriptors()).hasSize(1);
        assertThat(desc.getAttrDescriptors().get(0)).isInstanceOf(com.processpuzzle.baseentity.definition.domain.AttributeDescriptor.class);
        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor attrDesc =
                (com.processpuzzle.baseentity.definition.domain.AttributeDescriptor) desc.getAttrDescriptors().get(0);
        assertThat(attrDesc.getAttrName()).isEqualTo("title");
        assertThat(attrDesc.getLabel()).isEqualTo("Title");
        assertThat(attrDesc.isRequired()).isTrue();
        assertThat(attrDesc.isLinkToDetails()).isTrue();
        assertThat(attrDesc.isAutosizeColumn()).isTrue();
    }

    @Test
    void allNewFormControlTypes_mapCorrectly() {
        for (com.processpuzzle.baseentity.definition.domain.FormControlType domainType :
                com.processpuzzle.baseentity.definition.domain.FormControlType.values()) {
            FormControlType modelType = mapper.toModelFormControlType(domainType);
            assertThat(modelType).isNotNull();
            assertThat(mapper.toDomainFormControlType(modelType)).isEqualTo(domainType);
        }
    }

    @Test
    void allEnums_andNulls_mapCorrectly() {
        for (com.processpuzzle.baseentity.definition.domain.ValueKind vk : com.processpuzzle.baseentity.definition.domain.ValueKind.values()) {
            ValueKind modelVk = mapper.toModelValueKind(vk);
            assertThat(modelVk).isNotNull();
            assertThat(mapper.toDomainValueKind(modelVk)).isEqualTo(vk);
        }
        assertThat(mapper.toModelValueKind(null)).isNull();
        assertThat(mapper.toDomainValueKind(null)).isNull();

        for (com.processpuzzle.baseentity.definition.domain.FlexDirection fd : com.processpuzzle.baseentity.definition.domain.FlexDirection.values()) {
            FlexDirection modelFd = mapper.toModelFlexDirection(fd);
            assertThat(modelFd).isNotNull();
            assertThat(mapper.toDomainFlexDirection(modelFd)).isEqualTo(fd);
        }
        assertThat(mapper.toModelFlexDirection(null)).isNull();
        assertThat(mapper.toDomainFlexDirection(null)).isNull();

        for (com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus status : com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus.values()) {
            EntityDefinitionStatus modelStatus = mapper.toModelStatus(status);
            assertThat(modelStatus).isNotNull();
            // The retired DRAFT reads back as ACTIVE: no definition is held with it any longer.
            assertThat(mapper.toDomainStatus(modelStatus)).isEqualTo(
                    status == com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus.DRAFT
                            ? com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus.ACTIVE
                            : status);
        }
        assertThat(mapper.toModelStatus(null)).isNull();
        assertThat(mapper.toDomainStatus(null)).isNull();
        assertThat(mapper.toModelFormControlType(null)).isNull();
        assertThat(mapper.toDomainFormControlType(null)).isNull();
    }

    @Test
    void nullInputs_returnNull() {
        assertThat(mapper.toDomain((BaseEntityDefinitionInput) null)).isNull();
        assertThat(mapper.toDomain((BaseEntityAttributeInput) null)).isNull();
        assertThat(mapper.toModel((BaseEntityDefinition) null)).isNull();
        assertThat(mapper.toModel((BaseEntityAttribute) null)).isNull();
        assertThat(mapper.toDomain((com.processpuzzle.baseentity.model.Selectable) null)).isNull();
        assertThat(mapper.toModel((com.processpuzzle.baseentity.definition.domain.Selectable) null)).isNull();
        assertThat(mapper.toDomain((com.processpuzzle.baseentity.model.AbstractAttrDescriptor) null)).isNull();
        assertThat(mapper.toModel((com.processpuzzle.baseentity.definition.domain.AbstractAttrDescriptor) null)).isNull();
        assertThat(mapper.toDomain((com.processpuzzle.baseentity.model.AttributeDescriptor) null)).isNull();
        assertThat(mapper.toModel((com.processpuzzle.baseentity.definition.domain.AttributeDescriptor) null)).isNull();
        assertThat(mapper.toDomain((com.processpuzzle.baseentity.model.FlexBoxDescriptor) null)).isNull();
        assertThat(mapper.toModel((com.processpuzzle.baseentity.definition.domain.FlexBoxContainer) null)).isNull();
        assertThat(mapper.toDomain((com.processpuzzle.baseentity.model.BaseEntityDescriptor) null)).isNull();
        assertThat(mapper.toModel((com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor) null)).isNull();
        assertThat(mapper.toAttributeDescriptor(null)).isNull();
        assertThat(mapper.toDescriptor(null)).isNull();
    }

    @Test
    void toPage_mapsSpringPageCorrectly() {
        BaseEntityDefinition def = BaseEntityDefinition.builder().code("partner").name("Partner").build();
        org.springframework.data.domain.Page<BaseEntityDefinition> springPage =
                new org.springframework.data.domain.PageImpl<>(List.of(def), org.springframework.data.domain.PageRequest.of(0, 10), 1);

        Page page = mapper.toPage(springPage);
        assertThat(page.getPage()).isEqualTo(0);
        assertThat(page.getSize()).isEqualTo(10);
        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getTotalPages()).isEqualTo(1);
        assertThat(page.getContent()).hasSize(1);
    }

    @Test
    void abstractAttrDescriptor_toDomain_flexBoxAndStandard() {
        com.processpuzzle.baseentity.model.AbstractAttrDescriptor flexInput = new com.processpuzzle.baseentity.model.AbstractAttrDescriptor();
        flexInput.setAttrName("flexLayout");
        flexInput.setFormControlType(FormControlType.FLEX_BOX);
        flexInput.setDisabled(true);
        flexInput.setStyle(Map.of("display", "flex"));
        flexInput.setLabelKey("flex.label");

        com.processpuzzle.baseentity.definition.domain.AbstractAttrDescriptor flexDomain = mapper.toDomain(flexInput);
        assertThat(flexDomain).isInstanceOf(FlexBoxContainer.class);
        FlexBoxContainer container = (FlexBoxContainer) flexDomain;
        assertThat(container.getAttrName()).isEqualTo("flexLayout");
        assertThat(container.getDirection()).isEqualTo(com.processpuzzle.baseentity.definition.domain.FlexDirection.CONTAINER);
        assertThat(container.isDisabled()).isTrue();

        com.processpuzzle.baseentity.model.AbstractAttrDescriptor textInput = new com.processpuzzle.baseentity.model.AbstractAttrDescriptor();
        textInput.setAttrName("textAttr");
        textInput.setFormControlType(FormControlType.TEXT);

        com.processpuzzle.baseentity.definition.domain.AbstractAttrDescriptor textDomain = mapper.toDomain(textInput);
        assertThat(textDomain).isInstanceOf(com.processpuzzle.baseentity.definition.domain.AttributeDescriptor.class);
    }

    @Test
    void attributeDescriptor_fullFieldMapping() {
        com.processpuzzle.baseentity.model.Selectable selInput = new com.processpuzzle.baseentity.model.Selectable();
        selInput.setKey("k1");
        selInput.setValue("v1");

        com.processpuzzle.baseentity.model.AttributeDescriptor modelAttr = new com.processpuzzle.baseentity.model.AttributeDescriptor();
        modelAttr.setAttrName("custom");
        modelAttr.setFormControlType(FormControlType.DROPDOWN);
        modelAttr.setDisabled(false);
        modelAttr.setLabel("Custom Label");
        modelAttr.setDescription("Custom Desc");
        modelAttr.setStyleClass("my-style");
        modelAttr.setLabelClass("my-label-style");
        modelAttr.setFormat("fmt");
        modelAttr.setIsLinkToDetails(true);
        modelAttr.setSelectables(List.of(selInput));
        modelAttr.setVisible(true);
        modelAttr.setShowThumbnail(false);
        modelAttr.setHideInTable(true);
        modelAttr.setAutosizeColumn(true);
        modelAttr.setIsHeading(false);
        modelAttr.setPlaceholder("Enter...");
        modelAttr.setLines(3);
        modelAttr.setOptions(Map.of("k", "v"));
        modelAttr.setRequired(true);
        modelAttr.setPattern("[0-9]+");
        modelAttr.setReferenceIdField("id");
        modelAttr.setLinkedEntityType("other-entity");

        com.processpuzzle.baseentity.definition.domain.AttributeDescriptor domainAttr = mapper.toDomain(modelAttr);
        assertThat(domainAttr.getAttrName()).isEqualTo("custom");
        assertThat(domainAttr.getSelectables()).hasSize(1);
        assertThat(domainAttr.getSelectables().get(0).getKey()).isEqualTo("k1");
        assertThat(domainAttr.isAutosizeColumn()).isTrue();

        com.processpuzzle.baseentity.model.AttributeDescriptor mappedBack = mapper.toModel(domainAttr);
        assertThat(mappedBack.getAttrName()).isEqualTo("custom");
        assertThat(mappedBack.getSelectables()).hasSize(1);
        assertThat(mappedBack.getSelectables().get(0).getKey()).isEqualTo("k1");
        assertThat(mappedBack.getAutosizeColumn()).isTrue();
    }

    @Test
    void toDescriptor_withNullAttributes() {
        BaseEntityDefinition def = BaseEntityDefinition.builder()
                .name("EmptyDef")
                .attributes(null)
                .build();

        com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor desc = mapper.toDescriptor(def);
        assertThat(desc.getEntityName()).isEqualTo("EmptyDef");
        assertThat(desc.getAttrDescriptors()).isEmpty();
    }

    @Test
    void visibleWhen_survivesTheRoundTripThroughTheContract() {
        com.processpuzzle.baseentity.model.EntitySharing sharing = new com.processpuzzle.baseentity.model.EntitySharing()
            .write(com.processpuzzle.baseentity.model.EntitySharing.WriteEnum.OWNER_ORG)
            .visibility(com.processpuzzle.baseentity.model.EntitySharing.VisibilityEnum.PUBLIC)
            .visibleWhen(new com.processpuzzle.baseentity.model.SharingVisibleWhen().state(java.util.List.of("PUBLISHED", "COMPLETED")));
        BaseEntityDefinitionInput input = new BaseEntityDefinitionInput().code("race").name("Race").sharing(sharing);

        var definition = mapper.toDomain(input);

        assertThat(definition.getSharingVisibleWhen()).containsExactly("PUBLISHED", "COMPLETED");
        assertThat(mapper.toModel(definition).getSharing().getVisibleWhen().getState()).containsExactly("PUBLISHED", "COMPLETED");
    }

    @Test
    void from_aTypeThatFollowsARecordNeedsNoWriteOrVisibility_andRoundTrips() {
        BaseEntityDefinitionInput input = new BaseEntityDefinitionInput().code("entry").name("Entry")
            .sharing(new com.processpuzzle.baseentity.model.EntitySharing().from("race"));

        var definition = mapper.toDomain(input);

        assertThat(definition.getSharingFrom()).isEqualTo("race");
        assertThat(definition.getSharingWrite()).isEqualTo(com.processpuzzle.baseentity.definition.domain.SharingWrite.OWNER_ORG);
        assertThat(definition.getSharingVisibility()).isEqualTo(com.processpuzzle.baseentity.definition.domain.SharingVisibility.PUBLIC);
        assertThat(mapper.toModel(definition).getSharing().getFrom()).isEqualTo("race");
    }

    @Test
    void sharingWithNeitherPolicyNorFrom_staysIncomplete() {
        var definition = mapper.toDomain(new BaseEntityDefinitionInput().code("x").name("X")
            .sharing(new com.processpuzzle.baseentity.model.EntitySharing()));

        assertThat(definition.getSharingWrite()).isNull();
        assertThat(definition.getSharingVisibility()).isNull();
    }

    /** The validity of a type is read from the contract's from and to, and written back to them. */
    @Test
    void lifecycle_onCreate_roundTripsItsMapFromInputToModel() {
        BaseEntityDefinitionInput input = new BaseEntityDefinitionInput().code("lap").name("Lap")
                .lifecycle(new com.processpuzzle.baseentity.model.EntityLifecycle().onCreate(List.of(
                        new com.processpuzzle.baseentity.model.EntityCreateInitialization()
                                .source("inverse:registration.race").target("participants")
                                .map(Map.of("registration", "$id")))));

        BaseEntityDefinition domain = mapper.toDomain(input);
        assertThat(domain.getLifecycle().getOnCreate().get(0).mapping()).containsEntry("registration", "$id");

        com.processpuzzle.baseentity.model.BaseEntityDefinition model = mapper.toModel(domain);
        assertThat(model.getLifecycle().getOnCreate().get(0).getMap()).containsEntry("registration", "$id");
    }

    @Test
    void validity_isReadFromTheContractAndWrittenBackToIt() {
        BaseEntityDefinitionInput input = new BaseEntityDefinitionInput();
        input.setCode("tax-rate");
        input.setName("Tax Rate");
        input.setStatus(EntityDefinitionStatus.ACTIVE);
        input.setComponentParents(List.of());
        input.setIsEmbedded(false);
        com.processpuzzle.baseentity.model.EntityValidity validity = new com.processpuzzle.baseentity.model.EntityValidity();
        validity.setFrom("validFrom");
        validity.setTo("validTo");
        input.setValidity(validity);

        BaseEntityDefinition domain = mapper.toDomain(input);

        assertThat(domain.getValidityFrom()).isEqualTo("validFrom");
        assertThat(domain.getValidityTo()).isEqualTo("validTo");
        com.processpuzzle.baseentity.model.BaseEntityDefinition model = mapper.toModel(domain);
        assertThat(model.getValidity().getFrom()).isEqualTo("validFrom");
        assertThat(model.getValidity().getTo()).isEqualTo("validTo");
    }

    @Test
    void validity_isAbsentForATypeWithoutIt() {
        BaseEntityDefinitionInput input = new BaseEntityDefinitionInput();
        input.setCode("partner");
        input.setName("Partner");
        input.setStatus(EntityDefinitionStatus.ACTIVE);
        input.setComponentParents(List.of());
        input.setIsEmbedded(false);

        BaseEntityDefinition domain = mapper.toDomain(input);

        assertThat(domain.getValidityFrom()).isNull();
        assertThat(mapper.toModel(domain).getValidity()).isNull();
    }
}
