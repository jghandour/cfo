package com.jagsits.financial.estate;

import com.jagsits.financial.common.Json;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Each request stored as the calculator's fixtures ({@link SharesAtDeathTestUtils#fixtures}) run through the calculator
 * that also files each line 100 its search derives inside a tooth and throws where the filing differs
 * ({@link SharesAtDeathTestUtils#derivedWindUpsChecked}): it answers, and answers as the engine's calculator does.
 */
class SharesAtDeathDerivedWindUpsTest implements WithAssertions {

    static List<String> fixtures() {
        return SharesAtDeathTestUtils.fixtures();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void derivedWindUpsAreTheFiledOnes(String name) {
        var request = SharesAtDeathTestUtils.normalizer().normalize(SharesAtDeathTestUtils.fixture(name));

        var checked = SharesAtDeathTestUtils.derivedWindUpsChecked().calculate(request);

        assertThat(Json.mapper().writeValueAsString(checked))
                .isEqualTo(Json.mapper()
                        .writeValueAsString(SharesAtDeathTestUtils.calculator().calculate(request)));
    }
}
