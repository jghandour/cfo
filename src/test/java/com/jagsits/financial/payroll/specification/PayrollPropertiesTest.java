package com.jagsits.financial.payroll.specification;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.*;
import com.jagsits.financial.payroll.specification.PayrollModel.Case;
import com.jagsits.financial.payroll.specification.PayrollModel.Frequency;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Properties the law gives the payroll calculator, held on the model and the engine alike: more pay never deducts less
 * CPP, EI or income tax, nor costs the employer less Employer Health Tax (s. 2(2)'s rate steps and s. 2.1(5)'s
 * $5,000,000 raise it at a stroke, but never lower it); more already deducted this year never deducts more. A pay with
 * a bonus or a year to date is left out of the tax's: the flat rate's $5,000 (Reg. 103(1)) and K2's maximum once
 * reached (T4127's note) are cliffs T4127 makes.
 */
class PayrollPropertiesTest implements WithAssertions {

    private static final String PAY = "employees[0].pays[0].";

    private static final List<String> CONTRIBUTIONS =
            List.of(PAY + "cpp", PAY + "secondAdditionalCpp", PAY + "eiPremiums");

    private static final List<String> MORE_PAY_MORE =
            List.of(PAY + "cpp", PAY + "secondAdditionalCpp", PAY + "eiPremiums", PAY + "tax.perPay", "payrollTax.tax");

    @Property(tries = Tries.NORMAL)
    void morePayNeverDeductsLess(@ForAll("cases") Case c, @ForAll("raises") BigDecimal raise) {
        Case base = c.toBuilder()
                .bonus(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .bonusRppNotDeducted(null)
                .bonusNonCash(BigDecimal.ZERO)
                .periodRegular(null)
                .ytd(YearToDate.NONE)
                .build();
        Case more = base.toBuilder().grossPay(base.grossPay().add(raise)).build();
        var failures = new ArrayList<String>();
        for (var side : sides()) {
            Map<String, String> before = side.apply(base);
            Map<String, String> after = side.apply(more);
            if (refused(before, after)) {
                continue;
            }
            for (String field : MORE_PAY_MORE) {
                if (field.equals(PAY + "tax.perPay")
                        && (pastScheduleI(base, more) || cppDeductedMoved(before, after))) {
                    continue;
                }
                if (new BigDecimal(after.get(field)).compareTo(new BigDecimal(before.get(field))) < 0) {
                    failures.add(field + ": " + before.get(field) + " to " + after.get(field));
                }
            }
        }
        assertThat(failures).as("%s, %s more", base, raise).isEmpty();
    }

    /**
     * Whether the CPP or C2 deducted differs: a short pay's CPP is deducted whole or not at all, so more cash can carry
     * all of it, whose enhanced part comes off the payment the tax is worked on (Income Tax Regulations s. 100(3)(e)).
     */
    private static boolean cppDeductedMoved(Map<String, String> before, Map<String, String> after) {
        return Stream.of("cpp", "secondAdditionalCpp")
                .anyMatch(line -> new BigDecimal(before.get(PAY + line))
                                .subtract(new BigDecimal(before.get(PAY + line + "NotDeducted")))
                                .compareTo(new BigDecimal(after.get(PAY + line))
                                        .subtract(new BigDecimal(after.get(PAY + line + "NotDeducted"))))
                        != 0);
    }

    /**
     * Both sides the same year: a request's undated pays follow a year to date (PayrollDraws.employer), so a case without
     * one is compared as an opening that deducted nothing, the same pays at the same dates as the one with more.
     */
    @Property(tries = Tries.NORMAL)
    void moreDeductedNeverDeductsMore(@ForAll("cases") Case drawn, @ForAll("raises") BigDecimal more) {
        Case c = drawn.ytd().equals(YearToDate.NONE)
                ? drawn.toBuilder()
                        .ytd(YearToDate.NONE.toBuilder()
                                .remuneration(BigDecimal.ZERO)
                                .build())
                        .build()
                : drawn;
        YearToDate ytd = c.ytd();
        Case later = c.toBuilder()
                .ytd(ytd.toBuilder()
                        .cpp(ytd.cpp().add(more))
                        .secondCpp(ytd.secondCpp().add(more))
                        .ei(ytd.ei().add(more))
                        .build())
                .build();
        var failures = new ArrayList<String>();
        for (var side : sides()) {
            Map<String, String> before = side.apply(c);
            Map<String, String> after = side.apply(later);
            if (refused(before, after)) {
                continue;
            }
            for (String field : CONTRIBUTIONS) {
                if (new BigDecimal(after.get(field)).compareTo(new BigDecimal(before.get(field))) > 0) {
                    failures.add(field + ": " + before.get(field) + " to " + after.get(field));
                }
            }
        }
        assertThat(failures).as("%s, %s more deducted", c, more).isEmpty();
    }

    /**
     * A turning-18 year's undated pay without regular pay: with no year to date it's January's, before CPP's months,
     * and after one December's (weekly, born January 1, 2008, a $1 bonus: CPP nil against $0.06); compared at one date.
     */
    @Test
    void moreDeductedComparesOneYear() {
        Case c = PayrollModelComparisonTest.base(Frequency.WEEKLY)
                .age(null)
                .birthDate(LocalDate.parse("2008-01-01"))
                .bonus(new BigDecimal("1.00"))
                .build();
        moreDeductedNeverDeductsMore(c, new BigDecimal("0.01"));
    }

    /**
     * The raise carries the regular pay past Schedule I's top: s. 102(1)'s mid-point (Schedule I s. 2's credits, no
     * Canada employment amount) below, s. 106(1)'s year above, which can withhold less: a cliff the law makes.
     */
    private static boolean pastScheduleI(Case base, Case more) {
        return notional(base) && !notional(more);
    }

    private static boolean notional(Case c) {
        return PayrollYearModel.calculate(PayrollDraws.employer(c))
                .employees()
                .getFirst()
                .pays()
                .getFirst()
                .pay()
                .federal()
                .regular()
                .notional();
    }

    /**
     * Either response refused: directed deductions the employer states deducted that the cash can't bear, which more pay
     * or more deducted before may let it bear.
     */
    private static boolean refused(Map<String, String> before, Map<String, String> after) {
        return before.containsKey("refused") || after.containsKey("refused");
    }

    /** The model's and the engine's response to the request a pay is (PayrollDraws.employer), by its JSON paths. */
    private static List<Function<Case, Map<String, String>>> sides() {
        return List.of(
                c -> PayrollYearModel.paths(PayrollYearModel.calculate(PayrollDraws.employer(c))),
                c -> PayrollEngine.calculateYear(PayrollDraws.employer(c)));
    }

    /** The pays drawn, a non-cash part over its bonus (refused) brought within it. */
    @Provide
    static Arbitrary<Case> cases() {
        return PayrollDraws.pays()
                .map(c -> c.toBuilder()
                        .bonusNonCash(c.bonusNonCash().min(c.bonus()))
                        .build());
    }

    /**
     * CPP Act s. 10: higher self-employed earnings never lower the required self-employed contributions (base, first
     * additional, second additional) or the amount payable on line 42100.
     */
    @Property(tries = Tries.NORMAL)
    void moreSelfEmployedEarningsNeverContributesLess(
            @ForAll("selfEmployedCases") PayrollReturnModel.SelfEmployedCase base, @ForAll("raises") BigDecimal raise) {
        var more = base.toBuilder()
                .selfEmployedEarnings(base.selfEmployedEarnings().add(raise))
                .build();
        List<Function<PayrollReturnModel.SelfEmployedCase, Map<String, String>>> both =
                List.of(c -> PayrollReturnModel.paths(PayrollReturnModel.onReturn(c)), PayrollEngine::onReturn);
        var fields = List.of(
                "selfEmployedRequired.base",
                "selfEmployedRequired.firstAdditional",
                "selfEmployedRequired.secondAdditional",
                "selfEmployedPayable");
        var failures = new ArrayList<String>();
        for (var side : both) {
            Map<String, String> before = side.apply(base);
            Map<String, String> after = side.apply(more);
            for (String field : fields) {
                if (new BigDecimal(after.get(field)).compareTo(new BigDecimal(before.get(field))) < 0) {
                    failures.add(field + ": " + before.get(field) + " to " + after.get(field));
                }
            }
        }
        assertThat(failures).as("%s, %s more", base, raise).isEmpty();
    }

    @Provide
    static Arbitrary<PayrollReturnModel.SelfEmployedCase> selfEmployedCases() {
        return PayrollModelComparisonTest.selfEmployed();
    }

    @Provide
    static Arbitrary<BigDecimal> raises() {
        return Arbitraries.frequencyOf(
                        Tuple.of(1, PayrollDraws.money(0, 1)), Tuple.of(1, PayrollDraws.money(0, 20_000)))
                .map(raise -> raise.add(new BigDecimal("0.01")));
    }
}
