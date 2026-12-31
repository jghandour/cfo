package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.personal.benefit.oas.DefaultGisCalculator.FOUR;
import static com.jagsits.financial.personal.benefit.oas.DefaultGisCalculator.TWELVE;
import static com.jagsits.financial.personal.benefit.oas.DefaultGisCalculator.TWENTY_FOUR;
import static com.jagsits.financial.personal.benefit.oas.DefaultGisCalculator.TWO;
import static com.jagsits.financial.personal.benefit.oas.DefaultGisCalculator.down;
import static com.jagsits.financial.personal.benefit.oas.DefaultGisCalculator.pensionEquivalentShare;
import static com.jagsits.financial.personal.benefit.oas.DefaultGisCalculator.up;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import lombok.Builder;

/**
 * Whose income the GIS counts and how it takes off the base: OAS Act s. 12(6)'s three cases of monthly base income,
 * and s. 22(2)'s supplement for a pensioner whose spouse receives the Allowance.
 */
public sealed interface GisCase {

    GisCase SINGLE = Single.builder().build();
    GisCase SPOUSE_NOT_PENSIONER = SpouseNotPensioner.builder().build();
    GisCase SPOUSE_PENSIONER = SpousePensioner.builder().build();
    GisCase SPOUSE_ON_ALLOWANCE = SpouseOnAllowance.builder().build();

    WorkingMoney counted(WorkingMoney own, WorkingMoney spouse);

    /** s. 12. */
    <T> T rates(T single, T spouseReceivesOas, T spouseWithoutOas);

    /**
     * What a year's {@code income} takes off the base a month, with {@code pension} the month's maximum OAS pension:
     * half the monthly base income (s. 12(5), D/2; s. 12(6)(b)'s on the applicant's special qualifying factor), or a
     * quarter of the residual joint income (s. 22(2), D/4; s. 22(1)'s on the spouse's).
     */
    Money baseReduction(WorkingMoney income, Money pension, Factor factor, Factor spouseFactor);

    /**
     * The monthly income past the top-up's exemption, single or a couple's, rounded down to $4.
     */
    Money topUpIncome(WorkingMoney income, Money singleExemption, Money coupleExemption);

    boolean spouseWithoutPension();

    /**
     * The Part II case the pensioner may be paid instead, less the spouse's Allowance, when the Allowance and this
     * case's supplement together come to less (s. 22(6)): none for Part II's own cases.
     */
    Optional<GisCase> partTwo();

    /** s. 12(6)(a). */
    @Builder(toBuilder = true)
    record Single() implements GisCase {
        @Override
        public WorkingMoney counted(WorkingMoney own, WorkingMoney spouse) {
            return own;
        }

        @Override
        public <T> T rates(T single, T spouseReceivesOas, T spouseWithoutOas) {
            return single;
        }

        @Override
        public Money baseReduction(WorkingMoney income, Money pension, Factor factor, Factor spouseFactor) {
            return down(income.dividedBy(TWELVE), TWO)
                    .dividedBy(BigDecimal.TWO)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Money topUpIncome(WorkingMoney income, Money singleExemption, Money coupleExemption) {
            return down(income.minus(singleExemption.toWorking()).atLeastZero().dividedBy(TWELVE), FOUR);
        }

        @Override
        public boolean spouseWithoutPension() {
            return false;
        }

        @Override
        public Optional<GisCase> partTwo() {
            return Optional.empty();
        }
    }

    /** s. 12(6)(b), a spouse to whom no pension may be paid. */
    @Builder(toBuilder = true)
    record SpouseNotPensioner() implements GisCase {
        @Override
        public WorkingMoney counted(WorkingMoney own, WorkingMoney spouse) {
            return own.plus(spouse);
        }

        @Override
        public <T> T rates(T single, T spouseReceivesOas, T spouseWithoutOas) {
            return spouseWithoutOas;
        }

        @Override
        public Money baseReduction(WorkingMoney income, Money pension, Factor factor, Factor spouseFactor) {
            return down(
                            income.dividedBy(TWENTY_FOUR)
                                    .minus(up(pension.toWorking().times(factor), FOUR)
                                            .toWorking()
                                            .dividedBy(BigDecimal.TWO))
                                    .atLeastZero(),
                            TWO)
                    .dividedBy(BigDecimal.TWO)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Money topUpIncome(WorkingMoney income, Money singleExemption, Money coupleExemption) {
            return coupleTopUpIncome(income, coupleExemption);
        }

        @Override
        public boolean spouseWithoutPension() {
            return true;
        }

        @Override
        public Optional<GisCase> partTwo() {
            return Optional.empty();
        }
    }

    /** s. 12(6)(c), a spouse to whom a pension may be paid. */
    @Builder(toBuilder = true)
    record SpousePensioner() implements GisCase {
        @Override
        public WorkingMoney counted(WorkingMoney own, WorkingMoney spouse) {
            return own.plus(spouse);
        }

        @Override
        public <T> T rates(T single, T spouseReceivesOas, T spouseWithoutOas) {
            return spouseReceivesOas;
        }

        @Override
        public Money baseReduction(WorkingMoney income, Money pension, Factor factor, Factor spouseFactor) {
            return down(income.dividedBy(TWENTY_FOUR), TWO)
                    .dividedBy(BigDecimal.TWO)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Money topUpIncome(WorkingMoney income, Money singleExemption, Money coupleExemption) {
            return coupleTopUpIncome(income, coupleExemption);
        }

        @Override
        public boolean spouseWithoutPension() {
            return false;
        }

        @Override
        public Optional<GisCase> partTwo() {
            return Optional.empty();
        }
    }

    /**
     * s. 22(2), a spouse aged 60-64 receiving the Allowance: the spouse-receives-OAS rates, less a quarter of the
     * residual joint income.
     */
    @Builder(toBuilder = true)
    record SpouseOnAllowance() implements GisCase {
        @Override
        public WorkingMoney counted(WorkingMoney own, WorkingMoney spouse) {
            return own.plus(spouse);
        }

        @Override
        public <T> T rates(T single, T spouseReceivesOas, T spouseWithoutOas) {
            return spouseReceivesOas;
        }

        @Override
        public Money baseReduction(WorkingMoney income, Money pension, Factor factor, Factor spouseFactor) {
            return down(
                            income.dividedBy(TWELVE)
                                    .minus(pensionEquivalentShare(pension, spouseFactor)
                                            .toWorking())
                                    .atLeastZero(),
                            FOUR)
                    .dividedBy(BigDecimal.valueOf(4))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Money topUpIncome(WorkingMoney income, Money singleExemption, Money coupleExemption) {
            return coupleTopUpIncome(income, coupleExemption);
        }

        @Override
        public boolean spouseWithoutPension() {
            return true;
        }

        @Override
        public Optional<GisCase> partTwo() {
            return Optional.of(SPOUSE_NOT_PENSIONER);
        }
    }

    private static Money coupleTopUpIncome(WorkingMoney income, Money coupleExemption) {
        return down(income.minus(coupleExemption.toWorking()).atLeastZero().dividedBy(TWENTY_FOUR), FOUR);
    }
}
