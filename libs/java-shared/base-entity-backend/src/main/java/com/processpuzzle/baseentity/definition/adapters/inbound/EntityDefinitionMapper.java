package com.processpuzzle.baseentity.definition.adapters.inbound;

import com.processpuzzle.baseentity.definition.domain.AbstractAttrDescriptor;
import com.processpuzzle.baseentity.definition.domain.AttributeDescriptor;
import com.processpuzzle.baseentity.definition.domain.BaseEntityAttribute;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.DateFormat;
import com.processpuzzle.baseentity.definition.domain.DateStyle;
import com.processpuzzle.baseentity.definition.domain.EntityCreateInitialization;
import com.processpuzzle.baseentity.definition.domain.EntityLifecycle;
import com.processpuzzle.baseentity.definition.domain.MapProvider;
import com.processpuzzle.baseentity.definition.domain.SharingVisibility;
import com.processpuzzle.baseentity.definition.domain.SharingWrite;
import com.processpuzzle.baseentity.definition.domain.TimeStyle;
import com.processpuzzle.baseentity.model.AttributeDateFormat;
import com.processpuzzle.baseentity.model.BaseEntityAttributeInput;
import com.processpuzzle.baseentity.model.BaseEntityDefinitionInput;
import com.processpuzzle.baseentity.model.Page;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps domain objects to and from OpenAPI generated models for the definition module. */
@Component
public class EntityDefinitionMapper {

    public BaseEntityDefinition toDomain(BaseEntityDefinitionInput input) {
        if (input == null) {
            return null;
        }
        BaseEntityDefinition definition = BaseEntityDefinition.builder()
            .code(input.getCode())
            .name(input.getName())
            .description(input.getDescription())
            .status(toDomainStatus(input.getStatus()))
            .componentParents(input.getComponentParents() != null ? input.getComponentParents() : List.of())
            .isEmbedded(Boolean.TRUE.equals(input.getIsEmbedded()))
            .canContextObject(Boolean.TRUE.equals(input.getCanContextObject()))
            .organizationId(input.getOrganizationId())
            .identifiers(input.getIdentifiers() == null ? new java.util.ArrayList<>()
                : input.getIdentifiers().stream().<List<String>>map(java.util.ArrayList::new).toList())
            .layout(input.getLayout() == null ? new java.util.ArrayList<>()
                : input.getLayout().stream().<List<String>>map(java.util.ArrayList::new).toList())
            .lifecycle(toDomain(input.getLifecycle()))
            .sharingWrite(sharingWrite(input.getSharing()))
            .sharingVisibility(sharingVisibility(input.getSharing()))
            .sharingFrom(input.getSharing() == null ? null : input.getSharing().getFrom())
            .sharingVisibleWhen(visibleWhenStates(input.getSharing()))
            .validityFrom(input.getValidity() == null ? null : input.getValidity().getFrom())
            .validityTo(input.getValidity() == null ? null : input.getValidity().getTo())
            .build();

        if (input.getAttributes() != null) {
            input.getAttributes().forEach(attrInput -> definition.addAttribute(toDomain(attrInput)));
        }
        return definition;
    }

    private static EntityLifecycle toDomain(com.processpuzzle.baseentity.model.EntityLifecycle lifecycle) {
        if (lifecycle == null) {
            return new EntityLifecycle();
        }
        List<EntityCreateInitialization> initializations = lifecycle.getOnCreate() == null ? List.of()
            : lifecycle.getOnCreate().stream()
                .map(each -> new EntityCreateInitialization(each.getSource(), each.getTarget(), copyOf(each.getMap())))
                .toList();
        return new EntityLifecycle(new ArrayList<>(initializations));
    }

    private static java.util.Map<String, String> copyOf(java.util.Map<String, String> map) {
        return map == null ? new java.util.LinkedHashMap<>() : new java.util.LinkedHashMap<>(map);
    }

    private static com.processpuzzle.baseentity.model.EntityLifecycle toModelLifecycle(EntityLifecycle lifecycle) {
        com.processpuzzle.baseentity.model.EntityLifecycle model = new com.processpuzzle.baseentity.model.EntityLifecycle();
        model.setOnCreate(lifecycle.getOnCreate().stream().map(each -> {
            com.processpuzzle.baseentity.model.EntityCreateInitialization initialization =
                new com.processpuzzle.baseentity.model.EntityCreateInitialization().source(each.getSource()).target(each.getTarget());
            if (!each.mapping().isEmpty()) {
                initialization.setMap(new java.util.LinkedHashMap<>(each.mapping()));
            }
            return initialization;
        }).toList());
        return model;
    }

    /** A type that follows another record is stored as owner-written and public; the policy proper is the referenced record's. */
    private static SharingWrite sharingWrite(com.processpuzzle.baseentity.model.EntitySharing sharing) {
        if (sharing == null) {
            return null;
        }
        if (sharing.getWrite() != null) {
            return SharingWrite.valueOf(sharing.getWrite().getValue());
        }
        return sharing.getFrom() == null ? null : SharingWrite.OWNER_ORG;
    }

    private static SharingVisibility sharingVisibility(com.processpuzzle.baseentity.model.EntitySharing sharing) {
        if (sharing == null) {
            return null;
        }
        if (sharing.getVisibility() != null) {
            return SharingVisibility.valueOf(sharing.getVisibility().getValue());
        }
        return sharing.getFrom() == null ? null : SharingVisibility.PUBLIC;
    }

    private static List<String> visibleWhenStates(com.processpuzzle.baseentity.model.EntitySharing sharing) {
        if (sharing == null || sharing.getVisibleWhen() == null || sharing.getVisibleWhen().getState() == null) {
            return new java.util.ArrayList<>();
        }
        return new java.util.ArrayList<>(sharing.getVisibleWhen().getState());
    }

    /** The generated DTO pre-fills an absent list with an empty one; the domain keeps "not set" as null. */
    private static List<String> nullWhenEmpty(List<String> values) {
        return values == null || values.isEmpty() ? null : new java.util.ArrayList<>(values);
    }

    /** A blank label is no label: the domain keeps "not set" as null, as for the other optional texts. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public BaseEntityAttribute toDomain(BaseEntityAttributeInput input) {
        if (input == null) {
            return null;
        }
        return BaseEntityAttribute.builder()
            .code(input.getCode())
            .name(input.getName())
            .displayOrder(input.getDisplayOrder() != null ? input.getDisplayOrder() : 0)
            .valueKind(toDomainValueKind(input.getValueKind()))
            .formControlType(toDomainFormControlType(input.getFormControlType()))
            .multiplicity(toDomainMultiplicity(input.getMultiplicity()))
            .maxOccurs(input.getMaxOccurs())
            .required(Boolean.TRUE.equals(input.getRequired()))
            .indexed(Boolean.TRUE.equals(input.getIndexed()))
            .defaultValue(input.getDefaultValue())
            .enumValues(input.getEnumValues())
            .dateFormat(toDomain(input.getDateFormat()))
            .linkedEntityType(input.getLinkedEntityType())
            .asOfAttribute(input.getAsOfAttribute())
            .snapshotFields(input.getSnapshotFields() == null ? java.util.List.of() : java.util.List.copyOf(input.getSnapshotFields()))
            .linkedEntityLabel(blankToNull(input.getLinkedEntityLabel()))
            .suggestionSource(blankToNull(input.getSuggestionSource()))
            .isLinkToDetails(Boolean.TRUE.equals(input.getIsLinkToDetails()))
            .hideInTable(Boolean.TRUE.equals(input.getHideInTable()))
            .defaultAvatar(input.getDefaultAvatar())
            .autosizeColumn(Boolean.TRUE.equals(input.getAutosizeColumn()))
            .showMap(Boolean.TRUE.equals(input.getShowMap()))
            .mapProvider(input.getMapProvider() == null ? null : MapProvider.valueOf(input.getMapProvider().name()))
            .defaultCountry(input.getDefaultCountry())
            .quantityKind(input.getQuantityKind())
            .allowedUnits(nullWhenEmpty(input.getAllowedUnits()))
            .defaultUnit(input.getDefaultUnit())
            .scale(input.getScale())
            .allowedCurrencies(nullWhenEmpty(input.getAllowedCurrencies()))
            .defaultCurrency(input.getDefaultCurrency())
            .dimensionCount(input.getDimensionCount())
            .validationRules(input.getValidationRules())
            .build();
    }

    public com.processpuzzle.baseentity.model.BaseEntityDefinition toModel(BaseEntityDefinition definition) {
        if (definition == null) {
            return null;
        }
        com.processpuzzle.baseentity.model.BaseEntityDefinition model = new com.processpuzzle.baseentity.model.BaseEntityDefinition();
        model.setId(definition.getId());
        model.setCode(definition.getCode());
        model.setName(definition.getName());
        model.setDescription(definition.getDescription());
        model.setVersion(definition.getVersion() != null ? definition.getVersion().intValue() : null);
        model.setStatus(toModelStatus(definition.getStatus()));
        model.setComponentParents(definition.getComponentParents());
        model.setIsEmbedded(definition.isEmbedded());
        model.setCanContextObject(definition.isCanContextObject());
        if (definition.isShared()) {
            com.processpuzzle.baseentity.model.EntitySharing sharing = new com.processpuzzle.baseentity.model.EntitySharing();
            sharing.setWrite(com.processpuzzle.baseentity.model.EntitySharing.WriteEnum.fromValue(definition.getSharingWrite().name()));
            sharing.setVisibility(com.processpuzzle.baseentity.model.EntitySharing.VisibilityEnum.fromValue(definition.getSharingVisibility().name()));
            sharing.setFrom(definition.getSharingFrom());
            if (!definition.getSharingVisibleWhen().isEmpty()) {
                com.processpuzzle.baseentity.model.SharingVisibleWhen visibleWhen = new com.processpuzzle.baseentity.model.SharingVisibleWhen();
                visibleWhen.setState(new java.util.ArrayList<>(definition.getSharingVisibleWhen()));
                sharing.setVisibleWhen(visibleWhen);
            }
            model.setSharing(sharing);
        }
        if (definition.getValidityFrom() != null) {
            com.processpuzzle.baseentity.model.EntityValidity validity = new com.processpuzzle.baseentity.model.EntityValidity();
            validity.setFrom(definition.getValidityFrom());
            validity.setTo(definition.getValidityTo());
            model.setValidity(validity);
        }
        model.setOrganizationId(definition.getOrganizationId());
        model.setIdentifiers(definition.getIdentifiers() == null || definition.getIdentifiers().isEmpty() ? null : definition.getIdentifiers());
        model.setLayout(definition.getLayout() == null || definition.getLayout().isEmpty() ? null : definition.getLayout());
        if (definition.getLifecycle() != null && definition.getLifecycle().getOnCreate() != null
            && !definition.getLifecycle().getOnCreate().isEmpty()) {
            model.setLifecycle(toModelLifecycle(definition.getLifecycle()));
        }
        if (definition.getAttributes() != null) {
            model.setAttributes(definition.getAttributes().stream().map(this::toModel).toList());
        }
        model.setCreatedAt(toOffsetDateTime(definition.getCreatedAt()));
        model.setCreatedBy(definition.getCreatedBy());
        model.setUpdatedAt(toOffsetDateTime(definition.getUpdatedAt()));
        model.setUpdatedBy(definition.getUpdatedBy());
        return model;
    }

    public com.processpuzzle.baseentity.model.BaseEntityAttribute toModel(BaseEntityAttribute attribute) {
        if (attribute == null) {
            return null;
        }
        com.processpuzzle.baseentity.model.BaseEntityAttribute model = new com.processpuzzle.baseentity.model.BaseEntityAttribute();
        model.setId(attribute.getId());
        model.setCode(attribute.getCode());
        model.setName(attribute.getName());
        model.setDisplayOrder(attribute.getDisplayOrder());
        model.setValueKind(toModelValueKind(attribute.getValueKind()));
        model.setFormControlType(toModelFormControlType(attribute.getFormControlType()));
        model.setMultiplicity(toModelMultiplicity(attribute.getMultiplicity()));
        model.setMaxOccurs(attribute.getMaxOccurs());
        model.setRequired(attribute.isRequired());
        model.setIndexed(attribute.isIndexed());
        model.setDefaultValue(attribute.getDefaultValue());
        model.setEnumValues(attribute.getEnumValues());
        model.setDateFormat(toModel(attribute.getDateFormat()));
        model.setLinkedEntityType(attribute.getLinkedEntityType());
        model.setAsOfAttribute(attribute.getAsOfAttribute());
        // Null when there is none: a definition saved before the field existed has null here, and an empty list would
        // change its fingerprint (canonical JSON omits nulls but writes []).
        model.setSnapshotFields(attribute.getSnapshotFields() == null || attribute.getSnapshotFields().isEmpty()
                ? null : new java.util.ArrayList<>(attribute.getSnapshotFields()));
        model.setLinkedEntityLabel(attribute.getLinkedEntityLabel());
        model.setSuggestionSource(attribute.getSuggestionSource());
        model.setIsLinkToDetails(attribute.isLinkToDetails());
        model.setHideInTable(attribute.isHideInTable());
        model.setDefaultAvatar(attribute.getDefaultAvatar());
        model.setAutosizeColumn(attribute.isAutosizeColumn());
        model.setShowMap(attribute.isShowMap());
        model.setMapProvider(attribute.getMapProvider() == null ? null
            : com.processpuzzle.baseentity.model.MapProvider.valueOf(attribute.getMapProvider().name()));
        model.setDefaultCountry(attribute.getDefaultCountry());
        model.setQuantityKind(attribute.getQuantityKind());
        model.setAllowedUnits(attribute.getAllowedUnits());
        model.setDefaultUnit(attribute.getDefaultUnit());
        model.setScale(attribute.getScale());
        model.setAllowedCurrencies(attribute.getAllowedCurrencies());
        model.setDefaultCurrency(attribute.getDefaultCurrency());
        model.setDimensionCount(attribute.getDimensionCount());
        model.setValidationRules(attribute.getValidationRules());
        return model;
    }

    /** The model as {@code requestOrgKey} sees it: a type of another organization (its common) is marked {@code sharedFrom}. */
    public com.processpuzzle.baseentity.model.BaseEntityDefinition toModel(BaseEntityDefinition definition, String requestOrgKey) {
        com.processpuzzle.baseentity.model.BaseEntityDefinition model = toModel(definition);
        if (model != null && definition.getOrgKey() != null && !definition.getOrgKey().equals(requestOrgKey)) {
            model.setSharedFrom(definition.getOrgKey());
        }
        return model;
    }

    public Page toPage(org.springframework.data.domain.Page<BaseEntityDefinition> page, String requestOrgKey) {
        List<Object> content = page.getContent().stream()
            .map(definition -> toModel(definition, requestOrgKey))
            .map(Object.class::cast)
            .toList();
        return new Page()
            .content(content)
            .page(page.getNumber())
            .size(page.getSize())
            .totalElements((int) page.getTotalElements())
            .totalPages(page.getTotalPages());
    }

    public Page toPage(org.springframework.data.domain.Page<BaseEntityDefinition> page) {
        List<Object> content = page.getContent().stream()
            .map(this::toModel)
            .map(Object.class::cast)
            .toList();
        return new Page()
            .content(content)
            .page(page.getNumber())
            .size(page.getSize())
            .totalElements((int) page.getTotalElements())
            .totalPages(page.getTotalPages());
    }

    /** The retired {@code DRAFT} reads as {@code ACTIVE}, so that no definition is ever held with it. */
    public com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus toDomainStatus(com.processpuzzle.baseentity.model.EntityDefinitionStatus status) {
        if (status == null) {
            return null;
        }
        return status == com.processpuzzle.baseentity.model.EntityDefinitionStatus.DRAFT
            ? com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus.ACTIVE
            : com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus.valueOf(status.getValue());
    }

    public com.processpuzzle.baseentity.model.EntityDefinitionStatus toModelStatus(com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus status) {
        return status == null ? null : com.processpuzzle.baseentity.model.EntityDefinitionStatus.fromValue(status.name());
    }

    public com.processpuzzle.baseentity.definition.domain.ValueKind toDomainValueKind(com.processpuzzle.baseentity.model.ValueKind valueKind) {
        return valueKind == null ? null : com.processpuzzle.baseentity.definition.domain.ValueKind.valueOf(valueKind.getValue());
    }

    public com.processpuzzle.baseentity.model.ValueKind toModelValueKind(com.processpuzzle.baseentity.definition.domain.ValueKind valueKind) {
        return valueKind == null ? null : com.processpuzzle.baseentity.model.ValueKind.fromValue(valueKind.name());
    }

    public com.processpuzzle.baseentity.definition.domain.Multiplicity toDomainMultiplicity(com.processpuzzle.baseentity.model.Multiplicity multiplicity) {
        return multiplicity == null ? null : com.processpuzzle.baseentity.definition.domain.Multiplicity.valueOf(multiplicity.name());
    }

    public com.processpuzzle.baseentity.model.Multiplicity toModelMultiplicity(com.processpuzzle.baseentity.definition.domain.Multiplicity multiplicity) {
        return multiplicity == null ? null : com.processpuzzle.baseentity.model.Multiplicity.valueOf(multiplicity.name());
    }

    public com.processpuzzle.baseentity.definition.domain.FormControlType toDomainFormControlType(com.processpuzzle.baseentity.model.FormControlType formControlType) {
        return formControlType == null ? null : com.processpuzzle.baseentity.definition.domain.FormControlType.valueOf(formControlType.getValue());
    }

    public com.processpuzzle.baseentity.model.FormControlType toModelFormControlType(com.processpuzzle.baseentity.definition.domain.FormControlType formControlType) {
        return formControlType == null ? null : com.processpuzzle.baseentity.model.FormControlType.fromValue(formControlType.name());
    }

    public com.processpuzzle.baseentity.definition.domain.FlexDirection toDomainFlexDirection(com.processpuzzle.baseentity.model.FlexDirection direction) {
        return direction == null ? null : com.processpuzzle.baseentity.definition.domain.FlexDirection.valueOf(direction.getValue());
    }

    public com.processpuzzle.baseentity.model.FlexDirection toModelFlexDirection(com.processpuzzle.baseentity.definition.domain.FlexDirection direction) {
        return direction == null ? null : com.processpuzzle.baseentity.model.FlexDirection.fromValue(direction.name());
    }

    public DateFormat toDomain(AttributeDateFormat input) {
        if (input == null) {
            return null;
        }
        return new DateFormat(
            input.getDateStyle() == null ? null : DateStyle.valueOf(input.getDateStyle().name()),
            input.getTimeStyle() == null ? null : TimeStyle.valueOf(input.getTimeStyle().name()));
    }

    public AttributeDateFormat toModel(DateFormat dateFormat) {
        if (dateFormat == null) {
            return null;
        }
        return new AttributeDateFormat()
            .dateStyle(dateFormat.dateStyle() == null ? null
                : com.processpuzzle.baseentity.model.DateStyle.valueOf(dateFormat.dateStyle().name()))
            .timeStyle(dateFormat.timeStyle() == null ? null
                : com.processpuzzle.baseentity.model.TimeStyle.valueOf(dateFormat.timeStyle().name()));
    }

    public com.processpuzzle.baseentity.definition.domain.Selectable toDomain(com.processpuzzle.baseentity.model.Selectable selectable) {
        if (selectable == null) {
            return null;
        }
        return com.processpuzzle.baseentity.definition.domain.Selectable.builder()
            .key(selectable.getKey())
            .value(selectable.getValue())
            .build();
    }

    public com.processpuzzle.baseentity.model.Selectable toModel(com.processpuzzle.baseentity.definition.domain.Selectable selectable) {
        if (selectable == null) {
            return null;
        }
        com.processpuzzle.baseentity.model.Selectable model = new com.processpuzzle.baseentity.model.Selectable();
        model.setKey(selectable.getKey());
        model.setValue(selectable.getValue());
        return model;
    }

    public AbstractAttrDescriptor toDomain(com.processpuzzle.baseentity.model.AbstractAttrDescriptor input) {
        if (input == null) {
            return null;
        }
        if (input.getFormControlType() == com.processpuzzle.baseentity.model.FormControlType.FLEX_BOX) {
            return com.processpuzzle.baseentity.definition.domain.FlexBoxContainer.builder()
                .attrName(input.getAttrName())
                .formControlType(toDomainFormControlType(input.getFormControlType()))
                .disabled(Boolean.TRUE.equals(input.getDisabled()))
                .style(input.getStyle())
                .labelKey(input.getLabelKey())
                .direction(com.processpuzzle.baseentity.definition.domain.FlexDirection.CONTAINER)
                .attrDescriptors(new ArrayList<>())
                .build();
        }
        return AttributeDescriptor.builder()
            .attrName(input.getAttrName())
            .formControlType(toDomainFormControlType(input.getFormControlType()))
            .disabled(Boolean.TRUE.equals(input.getDisabled()))
            .style(input.getStyle())
            .labelKey(input.getLabelKey())
            .build();
    }

    public com.processpuzzle.baseentity.model.AbstractAttrDescriptor toModel(AbstractAttrDescriptor descriptor) {
        if (descriptor == null) {
            return null;
        }
        com.processpuzzle.baseentity.model.AbstractAttrDescriptor model = new com.processpuzzle.baseentity.model.AbstractAttrDescriptor();
        model.setAttrName(descriptor.getAttrName());
        model.setFormControlType(toModelFormControlType(descriptor.getFormControlType()));
        model.setDisabled(descriptor.isDisabled());
        model.setStyle(descriptor.getStyle());
        model.setLabelKey(descriptor.getLabelKey());
        return model;
    }

    public AttributeDescriptor toDomain(com.processpuzzle.baseentity.model.AttributeDescriptor input) {
        if (input == null) {
            return null;
        }
        return AttributeDescriptor.builder()
            .attrName(input.getAttrName())
            .formControlType(toDomainFormControlType(input.getFormControlType()))
            .disabled(Boolean.TRUE.equals(input.getDisabled()))
            .style(input.getStyle())
            .labelKey(input.getLabelKey())
            .label(input.getLabel())
            .description(input.getDescription())
            .styleClass(input.getStyleClass())
            .labelClass(input.getLabelClass())
            .format(input.getFormat())
            .dateFormat(toDomain(input.getDateFormat()))
            .isLinkToDetails(Boolean.TRUE.equals(input.getIsLinkToDetails()))
            .selectables(input.getSelectables() != null ? input.getSelectables().stream().map(this::toDomain).toList() : null)
            .visible(input.getVisible())
            .showThumbnail(input.getShowThumbnail())
            .defaultAvatar(input.getDefaultAvatar())
            .hideInTable(input.getHideInTable())
            .autosizeColumn(Boolean.TRUE.equals(input.getAutosizeColumn()))
            .isHeading(input.getIsHeading())
            .placeholder(input.getPlaceholder())
            .lines(input.getLines())
            .options(input.getOptions())
            .required(Boolean.TRUE.equals(input.getRequired()))
            .pattern(input.getPattern())
            .referenceIdField(input.getReferenceIdField())
            .linkedEntityType(input.getLinkedEntityType())
            .build();
    }

    public com.processpuzzle.baseentity.model.AttributeDescriptor toModel(AttributeDescriptor descriptor) {
        if (descriptor == null) {
            return null;
        }
        com.processpuzzle.baseentity.model.AttributeDescriptor model = new com.processpuzzle.baseentity.model.AttributeDescriptor();
        model.setAttrName(descriptor.getAttrName());
        model.setFormControlType(toModelFormControlType(descriptor.getFormControlType()));
        model.setDisabled(descriptor.isDisabled());
        model.setStyle(descriptor.getStyle());
        model.setLabelKey(descriptor.getLabelKey());
        model.setLabel(descriptor.getLabel());
        model.setDescription(descriptor.getDescription());
        model.setStyleClass(descriptor.getStyleClass());
        model.setLabelClass(descriptor.getLabelClass());
        model.setFormat(descriptor.getFormat());
        model.setDateFormat(toModel(descriptor.getDateFormat()));
        model.setIsLinkToDetails(descriptor.isLinkToDetails());
        if (descriptor.getSelectables() != null) {
            model.setSelectables(descriptor.getSelectables().stream().map(this::toModel).toList());
        }
        model.setVisible(descriptor.getVisible());
        model.setShowThumbnail(descriptor.getShowThumbnail());
        model.setDefaultAvatar(descriptor.getDefaultAvatar());
        model.setHideInTable(descriptor.getHideInTable());
        model.setAutosizeColumn(descriptor.isAutosizeColumn());
        model.setIsHeading(descriptor.getIsHeading());
        model.setPlaceholder(descriptor.getPlaceholder());
        model.setLines(descriptor.getLines());
        model.setOptions(descriptor.getOptions());
        model.setRequired(descriptor.isRequired());
        model.setPattern(descriptor.getPattern());
        model.setReferenceIdField(descriptor.getReferenceIdField());
        model.setLinkedEntityType(descriptor.getLinkedEntityType());
        return model;
    }

    public com.processpuzzle.baseentity.definition.domain.FlexBoxContainer toDomain(com.processpuzzle.baseentity.model.FlexBoxDescriptor input) {
        if (input == null) {
            return null;
        }
        List<AbstractAttrDescriptor> children = input.getAttrDescriptors() != null
            ? input.getAttrDescriptors().stream().map(this::toDomain).toList()
            : new ArrayList<>();
        return com.processpuzzle.baseentity.definition.domain.FlexBoxContainer.builder()
            .attrName(input.getAttrName() != null ? input.getAttrName() : "dummy")
            .formControlType(toDomainFormControlType(input.getFormControlType()))
            .disabled(Boolean.TRUE.equals(input.getDisabled()))
            .style(input.getStyle())
            .labelKey(input.getLabelKey())
            .direction(toDomainFlexDirection(input.getDirection()))
            .attrDescriptors(new ArrayList<>(children))
            .build();
    }

    public com.processpuzzle.baseentity.model.FlexBoxDescriptor toModel(com.processpuzzle.baseentity.definition.domain.FlexBoxContainer container) {
        if (container == null) {
            return null;
        }
        com.processpuzzle.baseentity.model.FlexBoxDescriptor model = new com.processpuzzle.baseentity.model.FlexBoxDescriptor();
        model.setAttrName(container.getAttrName());
        model.setFormControlType(toModelFormControlType(container.getFormControlType()));
        model.setDisabled(container.isDisabled());
        model.setStyle(container.getStyle());
        model.setLabelKey(container.getLabelKey());
        model.setDirection(toModelFlexDirection(container.getDirection()));
        if (container.getAttrDescriptors() != null) {
            model.setAttrDescriptors(container.getAttrDescriptors().stream().map(this::toModel).toList());
        }
        return model;
    }

    public com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor toDomain(com.processpuzzle.baseentity.model.BaseEntityDescriptor input) {
        if (input == null) {
            return null;
        }
        List<AbstractAttrDescriptor> descriptors = input.getAttrDescriptors() != null
            ? input.getAttrDescriptors().stream().map(this::toDomain).toList()
            : new ArrayList<>();
        return com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor.builder()
            .entityName(input.getEntityName())
            .attrDescriptors(new ArrayList<>(descriptors))
            .build();
    }

    public com.processpuzzle.baseentity.model.BaseEntityDescriptor toModel(com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor descriptor) {
        if (descriptor == null) {
            return null;
        }
        com.processpuzzle.baseentity.model.BaseEntityDescriptor model = new com.processpuzzle.baseentity.model.BaseEntityDescriptor();
        model.setEntityName(descriptor.getEntityName());
        if (descriptor.getAttrDescriptors() != null) {
            model.setAttrDescriptors(descriptor.getAttrDescriptors().stream().map(this::toModel).toList());
        }
        return model;
    }

    public AttributeDescriptor toAttributeDescriptor(BaseEntityAttribute attribute) {
        if (attribute == null) {
            return null;
        }
        return AttributeDescriptor.builder()
            .attrName(attribute.getCode())
            .label(attribute.getName())
            .formControlType(toDomainFormControlType(com.processpuzzle.baseentity.model.FormControlType.fromValue(attribute.getFormControlType().name())))
            .required(attribute.isRequired())
            .isLinkToDetails(attribute.isLinkToDetails())
            .hideInTable(attribute.isHideInTable())
            .defaultAvatar(attribute.getDefaultAvatar())
            .autosizeColumn(attribute.isAutosizeColumn())
            .linkedEntityType(attribute.getLinkedEntityType())
            .dateFormat(attribute.getDateFormat())
            .build();
    }

    public com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor toDescriptor(BaseEntityDefinition definition) {
        if (definition == null) {
            return null;
        }
        List<AbstractAttrDescriptor> attrDescriptors = definition.getAttributes() != null
            ? definition.getAttributes().stream().map(this::toAttributeDescriptor).map(a -> (AbstractAttrDescriptor) a).toList()
            : List.of();
        return com.processpuzzle.baseentity.definition.domain.BaseEntityDescriptor.builder()
            .entityName(definition.getName())
            .attrDescriptors(new ArrayList<>(attrDescriptors))
            .build();
    }

    private OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
