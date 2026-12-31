package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.registered.RespCalculator.MonthExcess;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Contribution;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Withdrawal;
import com.jagsits.financial.personal.registered.RespCalculator.RespResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/**
 * The RESP calculator and its normalizer as the application wires them, without Spring; the clock is in 2026. The
 * parts of a request the RESP tests share.
 */
final class RespTestUtils {

    static final RespRules RULES = new RegisteredBeanConfig().respRules(ReferenceDataTestUtils.of());
    static final ByProvince<ProvincialRespGrants> PROVINCES = ByProvince.of(
            List.of(new OntarioRegisteredBeanConfig().ontarioRespGrants()), ProvincialRespGrants::province);
    static final RespCalculator CALCULATOR = new DefaultRespCalculator(RULES, PROVINCES, "test");
    static final RespNormalizer NORMALIZER = new DefaultRespNormalizer(
            ValidatorTestUtils.of(
                    Map.of(
                            AipsPermitted.Validator.class,
                            () -> new AipsPermitted.Validator(RULES),
                            BeforeYearOf16Given.Validator.class,
                            () -> new BeforeYearOf16Given.Validator(RULES),
                            ContributionsInPeriod.Validator.class,
                            () -> new ContributionsInPeriod.Validator(RULES),
                            WithdrawalsBeforeTermination.Validator.class,
                            () -> new WithdrawalsBeforeTermination.Validator(RULES),
                            OtherGrantsWithinAct.Validator.class,
                            () -> new OtherGrantsWithinAct.Validator(RULES)),
                    CALCULATOR),
            Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC),
            CALCULATOR);

    private RespTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static RespResponse calculate(RespRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    /** A contribution to this plan. */
    static Contribution paid(String date, String amount) {
        return Contribution.builder().date(day(date)).amount(money(amount)).build();
    }

    static Withdrawal.WithdrawalBuilder taken(String date, String amount, Withdrawal.Type type) {
        return Withdrawal.builder().date(day(date)).amount(money(amount)).type(type);
    }

    /** T1E-OVP's month-end excess, January to December. */
    static List<Money> monthEnds(RespResponse response) {
        return response.overContributionTax().months().stream()
                .map(MonthExcess::monthEndExcess)
                .toList();
    }
}
