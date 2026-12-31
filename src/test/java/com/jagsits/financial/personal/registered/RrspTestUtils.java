package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.RRSP;
import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.registered.RrspCalculator.ExcessMonth;
import com.jagsits.financial.personal.registered.RrspCalculator.RrspResponse;
import com.jagsits.financial.personal.registered.RrspRequest.Contribution;
import com.jagsits.financial.personal.registered.RrspRequest.EarnedIncome;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/**
 * The RRSP calculator and its normalizer as the application wires them, without Spring; the clock is in 2026. The
 * parts of a request the RRSP tests share.
 */
public final class RrspTestUtils {

    static final DefaultRrspRules RULES = DefaultRrspRules.of(ReferenceDataTestUtils.of()
            .read(ReferenceTable.of(RRSP, FEDERAL), DefaultRrspRules.FILE, DefaultRrspRules.Reference.class));
    static final ByProvince<ProvincialLumpSumWithholding> PROVINCES = ByProvince.of(
            List.of(new OntarioRegisteredBeanConfig().ontarioLumpSumWithholding(ReferenceDataTestUtils.of())),
            ProvincialLumpSumWithholding::province);
    static final LumpSumWithholding WITHHOLDING = new DefaultLumpSumWithholding(RULES, PROVINCES);
    static final RrspCalculator CALCULATOR = new DefaultRrspCalculator(RULES, WITHHOLDING, PROVINCES, "test");
    static final RrspNormalizer NORMALIZER = new DefaultRrspNormalizer(
            ValidatorTestUtils.of(
                    Map.of(ValidRrspDates.Validator.class, () -> new ValidRrspDates.Validator(RULES)), CALCULATOR),
            Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC));

    private RrspTestUtils() {}

    public static RrspRules rules() {
        return RULES;
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static RrspResponse calculate(RrspRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    static EarnedIncome employment(long amount) {
        return EarnedIncome.builder().employment(Money.of(amount)).build();
    }

    static Contribution paid(String date, String amount) {
        return Contribution.builder().date(day(date)).amount(money(amount)).build();
    }

    /** A qualifying group plan amount (s. 204.2(1.31)): paid by the employer from pay the member couldn't stop. */
    static Contribution groupPlan(String date, String amount) {
        return paid(date, amount).withQualifyingGroupPlan(true);
    }

    /** Each month's cumulative excess amount (T1-OVP), January to December. */
    static List<Money> excesses(RrspResponse response) {
        return response.excess().months().stream().map(ExcessMonth::excess).toList();
    }
}
