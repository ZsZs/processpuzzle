package com.processpuzzle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.processpuzzle.baseentity.adapter.inbound.ReferenceDataLoader;
import com.processpuzzle.baseentity.common.ForbiddenException;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.core.tenancy.PlatformCommon;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The platform common's reference data as a member organization sees it: the lookup types are read from the common,
 * a member may not change them, and loading the seed again adds no record. The seed is loaded once, at startup.
 */
@SpringBootTest
class ReferenceDataIntegrationTest {

    private static final String TENANT = "reference-data-tenant";

    @Autowired
    private EntityObjectScope objects;

    @Autowired
    private EntityDefinitionLookupPort definitions;

    @Autowired
    private ReferenceDataLoader loader;

    @Test
    void everyOrganizationReadsTheCountriesAndMimeTypesOfThePlatformCommon() {
        assertThat(definitions.findByCode(TENANT, "country")).isPresent();
        assertThat(objects.findAll(TENANT, "country"))
                .hasSize(249)
                .extracting(country -> country.getPayload().get("code"))
                .contains("AT", "US");
        assertThat(objects.findAll(TENANT, "mime-type")).hasSize(45);
    }

    @Test
    void aMemberCannotChangeThem() {
        assertThatThrownBy(() -> objects.requireWritable(TENANT, "country")).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> objects.requireWritable(TENANT, "mime-type")).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void theCommonOwnsTheRecordsAndLoadingTheSeedAgainAddsNone() {
        loader.loadReferenceData();

        assertThat(objects.requireWritable(PlatformCommon.KEY, "country")).isEqualTo(PlatformCommon.KEY);
        assertThat(objects.findAll(PlatformCommon.KEY, "country")).hasSize(249);
        assertThat(objects.findAll(PlatformCommon.KEY, "mime-type")).hasSize(45);
    }
}
