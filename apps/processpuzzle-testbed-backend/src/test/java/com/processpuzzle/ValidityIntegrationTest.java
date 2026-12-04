package com.processpuzzle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.processpuzzle.baseentity.adapter.inbound.EntityDefinitionReleaseParticipant;
import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.definition.usecases.inbound.ImportEntityDefinitions;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.usecases.inbound.CreateEntityInstanceUseCase;
import com.processpuzzle.baseentity.instances.usecases.inbound.SearchEntityInstancesUseCase;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

/**
 * A type whose records are valid for a period: a tax rate of one code may not be valid twice on one day, its list shows the
 * rates valid on the day asked for, and a rate of another code may overlap it.
 */
@SpringBootTest
@Transactional
class ValidityIntegrationTest {

    private static final String ORG = "validity-tenant";

    private static final String ENTITIES = """
            entityDefinitions:
              - code: tax-rate
                name: Tax Rate
                status: ACTIVE
                identifiers:
                  - [ rateCode, validFrom ]
                validity:
                  from: validFrom
                  to: validTo
                attributes:
                  - { code: rateCode, name: Rate Code, displayOrder: 1, valueKind: TEXT, formControlType: TEXT_BOX, required: true }
                  - { code: validFrom, name: Valid From, displayOrder: 2, valueKind: DATE, formControlType: DATE, required: true }
                  - { code: validTo, name: Valid To, displayOrder: 3, valueKind: DATE, formControlType: DATE }
                  - { code: percent, name: Percent, displayOrder: 4, valueKind: NUMBER, formControlType: NUMBER }
            """;

    @Autowired private ImportEntityDefinitions importEntities;
    @Autowired private EntityDefinitionReleaseParticipant entityRelease;
    @Autowired private CreateEntityInstanceUseCase createEntity;
    @Autowired private SearchEntityInstancesUseCase search;

    @BeforeEach
    void seed() throws IOException {
        assertThat(importEntities.execute(ORG, new ByteArrayInputStream(ENTITIES.getBytes(StandardCharsets.UTF_8))).errors()).isEmpty();
        entityRelease.release(ORG);
        rate("VAT", "2020-01-01", "2023-12-31", 19);
        rate("VAT", "2024-01-01", null, 20);
        rate("BOOK", "2020-01-01", null, 7);
    }

    @Test
    void aSecondPeriodOfTheSameRateMayNotOverlapTheFirst() {
        assertThatThrownBy(() -> rate("VAT", "2023-06-01", null, 21)).isInstanceOf(ConflictException.class)
            .hasMessageContaining("overlaps");
    }

    @Test
    void anotherRateMayOverlapIt_andAnAdjacentPeriodOfTheSameRateIsFine() {
        rate("MEAL", "2021-01-01", "2021-12-31", 5);
        rate("VAT", "2010-01-01", "2019-12-31", 16);

        assertThat(search.search(ORG, "tax-rate", null, PageRequest.of(0, 50), false, LocalDate.parse("2021-06-01")).getContent())
            .extracting(record -> record.getPayload().get("percent"))
            .containsExactlyInAnyOrder(5, 7, 19);
    }

    @Test
    void theListShowsTheRatesValidOnTheDayAskedFor() {
        assertThat(valuesOn("2022-06-01")).containsExactlyInAnyOrder(19, 7);
        assertThat(valuesOn("2025-01-01")).containsExactlyInAnyOrder(20, 7);
        assertThat(valuesOn("2019-06-01")).isEmpty();
    }

    @Test
    void withoutADayTheListIsTodays() {
        List<Object> today = search.search(ORG, "tax-rate", null, PageRequest.of(0, 50), false).getContent().stream()
            .map(record -> record.getPayload().get("percent")).toList();

        assertThat(today).containsExactlyInAnyOrder(20, 7);
    }

    private List<Object> valuesOn(String day) {
        return search.search(ORG, "tax-rate", null, PageRequest.of(0, 50), false, LocalDate.parse(day)).getContent().stream()
            .map(record -> record.getPayload().get("percent")).toList();
    }

    private EntityObject rate(String code, String from, String to, int percent) {
        Map<String, Object> payload = to == null
            ? Map.of("rateCode", code, "validFrom", from, "percent", percent)
            : Map.of("rateCode", code, "validFrom", from, "validTo", to, "percent", percent);
        return createEntity.create(ORG, "tax-rate", payload);
    }
}
