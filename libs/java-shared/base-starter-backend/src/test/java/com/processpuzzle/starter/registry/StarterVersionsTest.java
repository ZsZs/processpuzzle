package com.processpuzzle.starter.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class StarterVersionsTest {

    @ParameterizedTest
    @CsvSource({
            "1.9.0, 1.10.0, -1",
            "2.0.0, 1.99.99, 1",
            "1.0.1, 1.0.0, 1",
            "1.0.0, 1.0.0, 0",
            "1.0, 1.0.0, 0",
            "1.0.0, 1.0, 0",
            "1.0.0-rc.1, 1.0.0, -1",
            "1.0.0, 1.0.0-rc.1, 1",
            "1.0.0-alpha, 1.0.0-beta, -1",
            "1.0.0-beta, 1.0.0-alpha, 1",
            "1.0.0-rc.1, 1.0.0-rc.1, 0",
            "1.invalid.0, 1.0.0, 0",
            "1.0.0, 1.99999999999999999999.0, 0"
    })
    void ordersVersionsNumericallyWithPrereleasesBeforeReleases(String left, String right, int expectedSign) {
        assertThat(Integer.signum(StarterVersions.ASCENDING.compare(left, right))).isEqualTo(expectedSign);
    }

    @ParameterizedTest
    @CsvSource({"0.1.3, 0.1.4", "1.0.0, 1.0.1", "2.4.9, 2.4.10", "0.0.0, 0.0.1"})
    void theNextPatchRaisesOnlyThePatchNumber(String version, String next) {
        assertThat(StarterVersions.nextPatch(version)).isEqualTo(next);
        assertThat(StarterVersions.compare(next, version)).isPositive();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.0", "1.0.0-rc.1", "1.x.0", "", " "})
    void aVersionThatIsNotMajorMinorPatchHasNoNextPatch(String version) {
        assertThatThrownBy(() -> StarterVersions.nextPatch(version)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void noVersionHasNoNextPatch() {
        assertThatThrownBy(() -> StarterVersions.nextPatch(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
