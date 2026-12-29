package com.processpuzzle.baseentity.definition.domain;

import com.processpuzzle.baseentity.common.ValidationException;
import com.processpuzzle.baseentity.common.ValidationException.Violation;
import com.processpuzzle.core.quantity.UnitCatalog;
import com.processpuzzle.core.quantity.UnitCatalogProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Structural invariants that mirror the frontend's own constructor checks in
 * BaseEntityDescriptor, kept here (as a domain service alongside the entities it validates,
 * not in a usecase) since it operates purely on the entity graph with no outbound port
 * dependency. A bad definition is rejected with a 422 before it ever reaches the frontend
 * rather than throwing at descriptor-construction time there.
 */
@Component
public class EntityDefinitionValidator {

    private final UnitCatalogProvider catalogs;

    /** A validator that knows only the standard units. */
    public EntityDefinitionValidator() {
        this(UnitCatalogProvider.standardOnly());
    }

    @Autowired
    public EntityDefinitionValidator(UnitCatalogProvider catalogs) {
        this.catalogs = catalogs;
    }

    /** Validates a definition that already belongs to an organization, in that organization's units. */
    public void validate(BaseEntityDefinition definition) {
        validate(definition.getOrgKey(), definition);
    }

    /** Validates a definition about to be saved to {@code orgKey}, which it may not carry yet: the units it names are that organization's. */
    public void validate(String orgKey, BaseEntityDefinition definition) {
        List<Violation> violations = new ArrayList<>();
        validateEmbeddedParent(definition, violations);
        validateAttributes(orgKey, definition, violations);
        validateIdentifiers(definition, violations);
        validateValidity(definition, violations);
        validateAsOf(definition, violations);
        validateLayout(definition, violations);
        validateEmbeddedComponentsUniqueness(definition, violations);
        validateLifecycle(definition, violations);

        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    private void validateLifecycle(BaseEntityDefinition definition, List<Violation> violations) {
        if (definition.getLifecycle() == null || definition.getLifecycle().getOnCreate() == null) {
            return;
        }
        java.util.Set<String> attributes = definition.getAttributes().stream()
            .map(BaseEntityAttribute::getCode).collect(Collectors.toSet());
        java.util.Set<String> targets = new java.util.HashSet<>();
        for (EntityCreateInitialization initialization : definition.getLifecycle().getOnCreate()) {
            String source = initialization == null ? null : initialization.getSource();
            String target = initialization == null ? null : initialization.getTarget();
            if (source == null || source.isBlank() || target == null || target.isBlank()) {
                violations.add(new Violation(null, "'%s' lifecycle onCreate entries require source and target."
                    .formatted(definition.getCode())));
                continue;
            }
            validateLifecycleSource(definition, source, target, violations);
            if (!attributes.contains(target)) {
                violations.add(new Violation(target, "'%s' lifecycle target '%s' is not an attribute of the type."
                    .formatted(definition.getCode(), target)));
            } else {
                validateLifecycleTarget(definition, initialization, violations);
            }
            if (!targets.add(target)) {
                violations.add(new Violation(target, "'%s' lifecycle target '%s' is initialized more than once."
                    .formatted(definition.getCode(), target)));
            }
        }
    }

    private void validateLifecycleSource(BaseEntityDefinition definition, String source, String target, List<Violation> violations) {
        if (!source.matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*){0,4}")
            && !source.matches("inverse:[A-Za-z0-9_-]+\\.[A-Za-z_][A-Za-z0-9_]*")) {
            violations.add(new Violation(target, "'%s' lifecycle source '%s' is not a valid attribute path."
                .formatted(definition.getCode(), source)));
        }
    }

    private void validateLifecycleTarget(BaseEntityDefinition definition, EntityCreateInitialization initialization, List<Violation> violations) {
        String source = initialization.getSource();
        String target = initialization.getTarget();
        BaseEntityAttribute targetAttribute = definition.getAttributes().stream()
            .filter(attribute -> target.equals(attribute.getCode())).findFirst().orElseThrow();
        if (targetAttribute.getValueKind() != ValueKind.REFERENCE) {
            violations.add(new Violation(target, "'%s' lifecycle target '%s' must be a REFERENCE attribute."
                .formatted(definition.getCode(), target)));
        }
        boolean embeddedCollection = targetAttribute.getFormControlType() == FormControlType.EMBEDDED_COMPONENTS
            && targetAttribute.isMultiValued();
        if (source.startsWith("inverse:") && !embeddedCollection) {
            violations.add(new Violation(target, "'%s' lifecycle target '%s' must be a multi-valued EMBEDDED_COMPONENTS attribute to take an inverse source."
                .formatted(definition.getCode(), target)));
        }
        if (!initialization.mapping().isEmpty() && !embeddedCollection) {
            violations.add(new Violation(target, "'%s' lifecycle target '%s' has a map, so it must be a multi-valued EMBEDDED_COMPONENTS attribute."
                .formatted(definition.getCode(), target)));
        }
        if (initialization.mapping().entrySet().stream().anyMatch(entry -> entry.getKey() == null || entry.getKey().isBlank()
            || entry.getValue() == null || entry.getValue().isBlank())) {
            violations.add(new Violation(target, "'%s' lifecycle target '%s' maps a blank attribute."
                .formatted(definition.getCode(), target)));
        }
    }

    /**
     * A type whose records are valid for a period names DATE attributes for the period. {@code from} is required and must
     * be part of an identifier, so each period of a series is a record of its own; the overlap of two periods is refused
     * when records are written, which needs the records and not the definition.
     */
    private void validateValidity(BaseEntityDefinition definition, List<Violation> violations) {
        String from = definition.getValidityFrom();
        String to = definition.getValidityTo();
        if (from == null && to == null) {
            return;
        }
        if (from == null) {
            violations.add(new Violation(null, "'%s' declares a validity to attribute but no from attribute.".formatted(definition.getCode())));
            return;
        }
        if (!isDateAttribute(definition, from)) {
            violations.add(new Violation(null, "'%s' validity from '%s' is not a single-valued DATE attribute of the type."
                .formatted(definition.getCode(), from)));
        }
        if (to != null && !isDateAttribute(definition, to)) {
            violations.add(new Violation(null, "'%s' validity to '%s' is not a single-valued DATE attribute of the type."
                .formatted(definition.getCode(), to)));
        }
        if (from.equals(to)) {
            violations.add(new Violation(null, "'%s' declares the same attribute '%s' as its validity from and to.".formatted(definition.getCode(), from)));
        }
        boolean keyed = definition.getIdentifiers() != null && definition.getIdentifiers().stream().anyMatch(key -> key != null && key.contains(from));
        if (!keyed) {
            violations.add(new Violation(null, "'%s' has validity, so one of its identifiers must include its from attribute '%s'."
                .formatted(definition.getCode(), from)));
        }
    }

    /**
     * A reference picks the records valid on the day of another attribute of its own type, so that attribute must be a
     * single-valued DATE, and the setting only means something on an attribute that links to a type.
     */
    private void validateAsOf(BaseEntityDefinition definition, List<Violation> violations) {
        for (BaseEntityAttribute attribute : definition.getAttributes()) {
            String asOf = attribute.getAsOfAttribute();
            if (asOf == null) {
                continue;
            }
            if (attribute.getLinkedEntityType() == null) {
                violations.add(new Violation(attribute.getCode(), "'%s' names asOfAttribute '%s', but links to no type."
                    .formatted(attribute.getCode(), asOf)));
            } else if (!isDateAttribute(definition, asOf)) {
                violations.add(new Violation(attribute.getCode(), "'%s' asOfAttribute '%s' is not a single-valued DATE attribute of the type."
                    .formatted(attribute.getCode(), asOf)));
            }
        }
    }

    private static boolean isDateAttribute(BaseEntityDefinition definition, String code) {
        return definition.getAttributes().stream()
            .anyMatch(attribute -> code.equals(attribute.getCode()) && attribute.getValueKind() == ValueKind.DATE && !attribute.isMultiValued());
    }

    private void validateEmbeddedParent(BaseEntityDefinition definition, List<Violation> violations) {
        if (definition.isEmbedded() && definition.getComponentParents().isEmpty()) {
            violations.add(new Violation(null,
                "'%s' declares isEmbedded without a componentParent; an embedded component must name the entity whose payload carries it."
                    .formatted(definition.getCode())));
        }
    }

    private void validateIdentifiers(BaseEntityDefinition definition, List<Violation> violations) {
        java.util.Set<String> codes = definition.getAttributes().stream()
            .filter(attribute -> attribute.getFormControlType() != FormControlType.EMBEDDED_COMPONENTS)
            .map(BaseEntityAttribute::getCode).collect(Collectors.toSet());
        java.util.Set<List<String>> seen = new java.util.HashSet<>();
        for (List<String> key : definition.getIdentifiers() == null ? List.<List<String>>of() : definition.getIdentifiers()) {
            if (key == null || key.isEmpty()) {
                violations.add(new Violation(null, "'%s' declares an empty identifier.".formatted(definition.getCode())));
            } else if (!codes.containsAll(key)) {
                violations.add(new Violation(null, "'%s' declares the identifier %s, which names an attribute the type does not have "
                    + "(or an embedded collection, which cannot be part of a key).".formatted(definition.getCode(), key)));
            } else if (!seen.add(key)) {
                violations.add(new Violation(null, "'%s' declares the identifier %s twice.".formatted(definition.getCode(), key)));
            }
        }
    }

    /** A layout row names attributes the type has, each at most once across the whole layout. */
    private void validateLayout(BaseEntityDefinition definition, List<Violation> violations) {
        java.util.Set<String> codes = definition.getAttributes().stream().map(BaseEntityAttribute::getCode).collect(Collectors.toSet());
        java.util.Set<String> placed = new java.util.HashSet<>();
        for (List<String> row : definition.getLayout() == null ? List.<List<String>>of() : definition.getLayout()) {
            if (row == null || row.isEmpty()) {
                violations.add(new Violation(null, "'%s' declares an empty layout row.".formatted(definition.getCode())));
                continue;
            }
            for (String code : row) {
                if (!codes.contains(code)) {
                    violations.add(new Violation(null, "'%s' lays out '%s', which is not one of its attributes.".formatted(definition.getCode(), code)));
                } else if (!placed.add(code)) {
                    violations.add(new Violation(code, "'%s' lays out '%s' more than once.".formatted(definition.getCode(), code)));
                }
            }
        }
    }

    private void validateAttributes(String orgKey, BaseEntityDefinition definition, List<Violation> violations) {
        UnitCatalog catalog = catalogs.forOrganization(orgKey);
        for (BaseEntityAttribute attribute : definition.getAttributes()) {
            validateAttribute(attribute, violations, catalog);
        }
    }

    private void validateAttribute(BaseEntityAttribute attribute, List<Violation> violations, UnitCatalog catalog) {
        if (attribute.getFormControlType() == FormControlType.ENUM_SELECT
            && attribute.getValueKind() != ValueKind.ENUM) {
            violations.add(new Violation(attribute.getCode(), "ENUM_SELECT attributes must declare valueKind=ENUM"));
        }
        if (attribute.getValueKind() == ValueKind.ENUM
            && (attribute.getEnumValues() == null || attribute.getEnumValues().isEmpty())) {
            violations.add(new Violation(attribute.getCode(), "valueKind=ENUM requires at least one enumValues entry"));
        }
        if ((attribute.getFormControlType() == FormControlType.FOREIGN_KEY
            || attribute.getFormControlType() == FormControlType.EMBEDDED_COMPONENTS)
            && (attribute.getLinkedEntityType() == null || attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(),
                "%s attributes require linkedEntityType".formatted(attribute.getFormControlType())));
        }
        validateDateFormat(attribute, violations);
        validateSnapshot(attribute, violations);
        validateLinkedEntityLabel(attribute, violations);
        validateSuggestionSource(attribute, violations);
        validateMultiplicity(attribute, violations);
        validateComments(attribute, violations);
        validateCreationTime(attribute, violations);
        validateAddress(attribute, violations);
        validateGeoLocation(attribute, violations);
        MeasureAttributeValidator.validate(catalog, attribute, violations);
        validateCalculated(attribute, violations);
        validateTracking(attribute, violations);
    }

    /** A tracking switch is one yes-or-no value the record owns; the positions it captures are not stored in it. */
    private void validateTracking(BaseEntityAttribute attribute, List<Violation> violations) {
        if (attribute.getFormControlType() != FormControlType.TRACKING) {
            return;
        }
        if (attribute.getValueKind() != ValueKind.BOOLEAN || attribute.isMultiValued()
            || (attribute.getLinkedEntityType() != null && !attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(),
                "TRACKING attributes must declare valueKind=BOOLEAN, a single value and no linkedEntityType"));
        }
    }

    /** A calculated value is one scalar the calculation writes; the form never edits it. */
    private void validateCalculated(BaseEntityAttribute attribute, List<Violation> violations) {
        if (attribute.getFormControlType() != FormControlType.CALCULATED) {
            return;
        }
        boolean scalar = attribute.getValueKind() == ValueKind.NUMBER || attribute.getValueKind() == ValueKind.TEXT
            || attribute.getValueKind() == ValueKind.DATE || attribute.getValueKind() == ValueKind.BOOLEAN;
        if (!scalar || attribute.isMultiValued()
            || (attribute.getLinkedEntityType() != null && !attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(),
                "CALCULATED attributes must declare valueKind NUMBER, TEXT, DATE or BOOLEAN, a single value and no linkedEntityType"));
        }
    }

    /** A geolocation is one structured value owned by the record, like an address. */
    private void validateGeoLocation(BaseEntityAttribute attribute, List<Violation> violations) {
        if (attribute.getFormControlType() != FormControlType.GEO_LOCATION) {
            return;
        }
        if (attribute.getValueKind() != ValueKind.REFERENCE || attribute.isMultiValued()
            || (attribute.getLinkedEntityType() != null && !attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(),
                "GEO_LOCATION attributes must declare valueKind=REFERENCE, a single value and no linkedEntityType"));
        }
    }

    /** An address is one structured value owned by the record; the map options mean nothing on any other control. */
    private void validateAddress(BaseEntityAttribute attribute, List<Violation> violations) {
        if (attribute.getFormControlType() != FormControlType.ADDRESS) {
            if (attribute.isShowMap() || attribute.getMapProvider() != null || attribute.getDefaultCountry() != null) {
                violations.add(new Violation(attribute.getCode(), "showMap, mapProvider and defaultCountry are only meaningful for ADDRESS attributes"));
            }
            return;
        }
        if (attribute.getValueKind() != ValueKind.REFERENCE || attribute.isMultiValued()
            || (attribute.getLinkedEntityType() != null && !attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(),
                "ADDRESS attributes must declare valueKind=REFERENCE, a single value and no linkedEntityType"));
        }
        if (attribute.getDefaultCountry() != null && !attribute.getDefaultCountry().matches("[A-Z]{2}")) {
            violations.add(new Violation(attribute.getCode(), "defaultCountry must be an ISO 3166-1 alpha-2 code, e.g. HU"));
        }
    }

    /** A comment history is a list of structured entries owned by the record — not a reference to another type. */
    private void validateComments(BaseEntityAttribute attribute, List<Violation> violations) {
        if (attribute.getFormControlType() != FormControlType.COMMENTS) {
            return;
        }
        if (attribute.getValueKind() != ValueKind.REFERENCE || !attribute.isMultiValued()
            || (attribute.getLinkedEntityType() != null && !attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(),
                "COMMENTS attributes must declare valueKind=REFERENCE, a multi-valued multiplicity and no linkedEntityType"));
        }
    }

    private void validateMultiplicity(BaseEntityAttribute attribute, List<Violation> violations) {
        Multiplicity multiplicity = attribute.getMultiplicity();
        Integer maxOccurs = attribute.getMaxOccurs();
        if (multiplicity != null && multiplicity.isBoundedByMaxOccurs()) {
            if (maxOccurs == null || maxOccurs < 1) {
                violations.add(new Violation(attribute.getCode(),
                    "multiplicity %s requires maxOccurs of at least 1".formatted(multiplicity.notation())));
            }
        } else if (maxOccurs != null) {
            violations.add(new Violation(attribute.getCode(),
                "maxOccurs is only meaningful for multiplicity 0..x or 1..x"));
        }
    }

    /** A snapshot copies named attributes of a linked record, so it needs a single REFERENCE to a linked type. */
    private void validateSnapshot(BaseEntityAttribute attribute, List<Violation> violations) {
        List<String> fields = attribute.getSnapshotFields();
        if (fields == null || fields.isEmpty()) {
            return;
        }
        if (attribute.getValueKind() != ValueKind.REFERENCE
            || (attribute.getLinkedEntityType() == null || attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(), "snapshotFields need a REFERENCE attribute with a linkedEntityType"));
            return;
        }
        if (fields.stream().anyMatch(field -> field == null || field.isBlank())) {
            violations.add(new Violation(attribute.getCode(), "snapshotFields must not name a blank attribute"));
        }
        if (fields.stream().distinct().count() != fields.size()) {
            violations.add(new Violation(attribute.getCode(), "snapshotFields must not name an attribute twice"));
        }
    }

    /** A suggestion source belongs to a DROPDOWN, and names one: a blank name would offer nothing and hide the mistake. */
    private void validateSuggestionSource(BaseEntityAttribute attribute, List<Violation> violations) {
        String source = attribute.getSuggestionSource();
        if (source == null) {
            return;
        }
        if (attribute.getFormControlType() != FormControlType.DROPDOWN) {
            violations.add(new Violation(attribute.getCode(), "suggestionSource is only for a DROPDOWN"));
        }
        if (source.isBlank()) {
            violations.add(new Violation(attribute.getCode(), "suggestionSource must not be blank"));
        }
    }

    /** The label replaces the linked type's name on a control that links to a type, so it needs one to replace. */
    private void validateLinkedEntityLabel(BaseEntityAttribute attribute, List<Violation> violations) {
        String label = attribute.getLinkedEntityLabel();
        if (label == null) {
            return;
        }
        if (attribute.getLinkedEntityType() == null || attribute.getLinkedEntityType().isBlank()) {
            violations.add(new Violation(attribute.getCode(), "linkedEntityLabel needs a linkedEntityType"));
        }
        if (label.isBlank()) {
            violations.add(new Violation(attribute.getCode(), "linkedEntityLabel must not be blank"));
        }
    }

    /** A creation-time attribute is one date-time the server writes when the object is created, so it is not multi-valued. */
    private void validateCreationTime(BaseEntityAttribute attribute, List<Violation> violations) {
        if (attribute.getFormControlType() != FormControlType.CREATION_TIME) {
            return;
        }
        if (attribute.getValueKind() != ValueKind.DATE_TIME || attribute.isMultiValued()
            || (attribute.getLinkedEntityType() != null && !attribute.getLinkedEntityType().isBlank())) {
            violations.add(new Violation(attribute.getCode(),
                "CREATION_TIME attributes must declare valueKind DATE_TIME, a single value and no linkedEntityType"));
        }
    }

    private void validateDateFormat(BaseEntityAttribute attribute, List<Violation> violations) {
        DateFormat dateFormat = attribute.getDateFormat();
        if (dateFormat == null) {
            return;
        }
        if (attribute.getValueKind() != ValueKind.DATE && attribute.getValueKind() != ValueKind.DATE_TIME) {
            violations.add(new Violation(attribute.getCode(), "dateFormat requires valueKind=DATE or DATE_TIME"));
            return;
        }
        boolean noTime = dateFormat.timeStyle() == null || dateFormat.timeStyle() == TimeStyle.NONE;
        if (attribute.getValueKind() == ValueKind.DATE && !noTime) {
            violations.add(new Violation(attribute.getCode(), "valueKind=DATE cannot declare a dateFormat timeStyle"));
        }
        if (dateFormat.dateStyle() == DateStyle.NONE && dateFormat.timeStyle() == TimeStyle.NONE) {
            violations.add(new Violation(attribute.getCode(), "dateFormat dateStyle and timeStyle cannot both be none"));
        }
    }

    private void validateEmbeddedComponentsUniqueness(BaseEntityDefinition definition, List<Violation> violations) {
        definition.getAttributes().stream()
            .filter(a -> a.getFormControlType() == FormControlType.EMBEDDED_COMPONENTS)
            .collect(Collectors.groupingBy(BaseEntityAttribute::getLinkedEntityType))
            .forEach((childType, attrs) -> {
                if (attrs.size() > 1) {
                    violations.add(new Violation(null,
                        "'%s' declares %d attributes as embedded '%s' components; an embedded child type may be carried by only one attribute"
                            .formatted(definition.getCode(), attrs.size(), childType)));
                }
            });
    }
}
