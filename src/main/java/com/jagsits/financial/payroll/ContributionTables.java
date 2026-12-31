package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.*;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

@Builder(toBuilder = true)
public record ContributionTables(IndexedByYear<Cpp> cpp, IndexedByYear<Ei> ei) {

    public ContributionTables {
        requireNonNull(cpp);
        requireNonNull(ei);
    }

    /**
     * The year's maximum employee's base and first additional contributions together, each to the cent as T4127
     * publishes them: (YMPE − basic exemption) at the base and first additional rates (CPP Act ss. 8, 8.1); the second
     * additional's is {@link #maximumSecondAdditionalCpp}.
     */
    public Money maximumCpp(Year year, InflationIndex wages) {
        var table = cpp.forYear(year, wages);
        var rates = table.getEmployeeRates();
        WorkingMoney first = table.getYmpe().minus(table.getBasicExemption()).toWorking();
        return cents(first.times(rates.getBaseRate())).plus(cents(first.times(rates.getFirstAdditionalRate())));
    }

    /**
     * The year's maximum second additional contribution, which the year's deductions shall not exceed (CPP Regulations
     * s. 5.1(3)): the YAMPE less the YMPE at its rate.
     */
    public Money maximumSecondAdditionalCpp(Year year, InflationIndex wages) {
        var table = cpp.forYear(year, wages);
        WorkingMoney second = table.getYampe().minus(table.getYmpe()).toWorking();
        return cents(second.times(table.getEmployeeRates().getSecondAdditionalRate()));
    }

    /** The year's maximum employee's premium: the maximum insurable earnings at the employee's rate (EI Act s. 82(2)). */
    public Money maximumEiPremiums(Year year, InflationIndex wages) {
        var table = ei.forYear(year, wages);
        return cents(table.getMaxInsurableEarnings().toWorking().times(table.getEmployeeRate()));
    }

    /**
     * The first month an election to stop contributing (CPP Act s. 12(1)(c)(ii)), or its revocation, is made in: the
     * one the day after the {@code electionAge} birthday is in, the last {@link #lastStopElectionMonth}'s. The Act says
     * what it excludes (the pay received after 65 is reached, s. 12(1)(c), and none after 70, which (d) excludes already)
     * and when it has effect (s. 12(1.1)(b), (c)), not when it may be made: that is the prescribed form's (s. 12(1.1)(a);
     * Regulations s. 83.1: "by providing the prescribed form to an employer"), CPT30: "Use this form if you are an
     * employee who is at least 65 years of age, but under 70", and "The earliest day you are eligible to complete, sign,
     * and date this election form is the day after you turned 65". The form's ages are a person's own: s. 2(2) deems an age
     * reached the month after the birthday's only for the Act's provisions, and 70 is attained at the beginning of the
     * birthday (Interpretation Act s. 30), so the last day under it is the day before. An election made in the first such
     * month has effect from the next, when s. 2(2) deems 65 reached (or later); one made in the last, from when 70 is
     * deemed reached, excluding nothing (d) doesn't, though s. 17(b), 17.1(b) and 19(b) then prorate the year by the
     * months before it. CPP's rule, with the contribution tables that give its ages (both sides share payroll).
     */
    public static YearMonth firstStopElectionMonth(LocalDate birthDate, int electionAge) {
        return YearMonth.from(birthDate.plusYears(electionAge).plusDays(1));
    }

    /** The last month: the one the day before the {@code endAge} birthday is in. */
    public static YearMonth lastStopElectionMonth(LocalDate birthDate, int endAge) {
        return YearMonth.from(birthDate.plusYears(endAge).minusDays(1));
    }

    /**
     * The first month a self-employed person's Schedule 8 election to stop contributing (CPP Act s. 13(1)(b), for a
     * year with no pensionable employment income) may name (s. 13(1.2)(a)): the month after the {@code electionAge}
     * birthday's month, since s. 2(2)'s deemed reaching applies to s. 13(1.2)(a).
     */
    public static YearMonth firstSelfEmployedStopElectionMonth(LocalDate birthDate, int electionAge) {
        return YearMonth.from(birthDate.plusYears(electionAge)).plusMonths(1);
    }

    /**
     * The last month a self-employed person's Schedule 8 election to stop contributing may name (CPP Act s.
     * 13(1.2)(c), where s. 2(2) is excepted): the {@code endAge} birthday's month.
     */
    public static YearMonth lastSelfEmployedStopElectionMonth(LocalDate birthDate, int endAge) {
        return YearMonth.from(birthDate.plusYears(endAge));
    }

    /**
     * Whether {@code made} is one of the months, for one who reaches {@code age} in {@code year}: with a birth date, from
     * {@link #firstStopElectionMonth} to {@link #lastStopElectionMonth}; without one, a month of a year they reach 65 to 70 in (no month of it
     * can be shown outside).
     */
    public static boolean stopElectionMadeIn(
            Cpp ages, YearMonth made, Year year, int age, @Nullable LocalDate birthDate) {
        if (birthDate == null) {
            int reached = age - (year.getValue() - made.getYear());
            return reached >= ages.getStopElectionAge() && reached <= ages.getContributionEndAge();
        }
        return !made.isBefore(firstStopElectionMonth(birthDate, ages.getStopElectionAge()))
                && !made.isAfter(lastStopElectionMonth(birthDate, ages.getContributionEndAge()));
    }

    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Whether CPP covers only some of the months of the year the age is reached in: the contribution start age's, from
     * the month after the birthday, and the end age's, to the month of it (CPP Act ss. 12(1), 17, 19).
     */
    public boolean coversPartOfYearAt(Year year, int age) {
        var ages = cpp.forYear(year, InflationIndex.of(year, Rate.ZERO));
        return ages.contributionStartsAt(age) || ages.contributionEndsAt(age);
    }

    @Value
    @With
    @Builder
    public static class Cpp implements ReferenceFile, Indexable<Cpp> {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Year year;
        /** Contributions from this age until the year before contributionEndAge. */
        int contributionStartAge;

        int contributionEndAge;
        /** An election to stop contributing excludes pay received after this age (CPP s. 12(1)(c)). */
        int stopElectionAge;

        Money ympe;
        /**
         * The amount the YMPE was rounded down from (T4127 Table 8.3, "YMPE Before Rounding"), which the next year's is
         * indexed from (CPP s. 18(1)(c)).
         */
        Money ympeBeforeRounding;

        Money yampe;
        /** The YAMPE is this multiple of the year's YMPE (CPP s. 18.1), rounded like it. */
        Factor yampeFactor;

        Money basicExemption;
        Rates employeeRates;
        Factor employerFactor;
        /**
         * Schedule 8 line 9: the share of what's deducted (T4 box 16) that's the actual base contributions, as the form
         * prints it (83.1933%).
         */
        Rate actualBaseContributionShare;

        Indexing indexing;

        /** The self-employed contribution rates (CPP Act ss. 11.1, 11.2, Schedules 1 and 2): employee and employer halves. */
        public Rates selfEmployedRates() {
            var both = Factor.ONE.plus(employerFactor);
            return Rates.builder()
                    .baseRate(Rate.of(employeeRates.getBaseRate().value().multiply(both.value())))
                    .firstAdditionalRate(Rate.of(
                            employeeRates.getFirstAdditionalRate().value().multiply(both.value())))
                    .secondAdditionalRate(Rate.of(
                            employeeRates.getSecondAdditionalRate().value().multiply(both.value())))
                    .build();
        }

        /** Whether CPP starts in the year the age is reached in: its contributory months are then the year's last. */
        public boolean contributionStartsAt(int age) {
            return age == contributionStartAge;
        }

        public boolean contributionEndsAt(int age) {
            return age == contributionEndAge;
        }

        /** By the age reached in the year alone: from the start age to the year before the end age's. */
        public boolean contributesAt(int age) {
            return age >= contributionStartAge && age < contributionEndAge;
        }

        /**
         * With wages, from the published year's YMPE before rounding (CPP s. 18(1)(c)), rounded down (s. 18(2)); the
         * YAMPE from it. The basic exemption is frozen.
         */
        @Override
        public Cpp indexed(Factor factor) {
            return withRoundedYmpe(indexing.indexed(ympeBeforeRounding, factor));
        }

        /**
         * The same, but never less than the year before's (CPP s. 18(3)); the amount before rounding, which later
         * years grow from, falls with wages (s. 18(1)(c): "calculated without reference to subsections (2) and (3)").
         */
        @Override
        public Cpp indexed(Factor factor, Cpp yearBefore) {
            return withRoundedYmpe(indexing.indexed(ympeBeforeRounding, factor).max(yearBefore.getYmpe()));
        }

        private Cpp withRoundedYmpe(Money rounded) {
            return withYmpe(rounded)
                    .withYampe(indexing.round(rounded.toWorking().times(yampeFactor)));
        }

        @Override
        public Factor yearlyFactor(Factor ratio) {
            return indexing.yearlyFactor(ratio);
        }
    }

    @Value
    @Builder
    public static class Rates {
        Rate baseRate;
        Rate firstAdditionalRate;
        Rate secondAdditionalRate;
    }

    @Value
    @With
    @Builder
    public static class Ei implements ReferenceFile, Indexable<Ei> {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Year year;
        Money maxInsurableEarnings;
        /**
         * The amount the maximum was rounded down from (the Chief Actuary's "unrounded MIE"), which the next year's is
         * indexed from (EI Act s. 4(3): "the maximum yearly insurable earnings for the preceding year, before rounding
         * down").
         */
        Money maxInsurableEarningsBeforeRounding;

        Rate employeeRate;
        Factor employerFactor;
        /**
         * Insurable earnings for the year of at most this have every premium deducted refunded (EI Act s. 96(4)), and
         * above it the insurable earnings less the premiums are refunded up to it (s. 96(5)); not indexed.
         */
        Money premiumsRefundedEarnings;
        /** s. 96(5)'s refund (insurable earnings less the premiums) is made only when it's more than this. */
        Money overpaymentRefundedOver;

        Indexing indexing;

        /** From the published year's maximum before rounding (EI Act s. 4(3)), rounded down (s. 4(4)). */
        @Override
        public Ei indexed(Factor factor) {
            return withMaxInsurableEarnings(indexing.indexed(maxInsurableEarningsBeforeRounding, factor));
        }

        @Override
        public Factor yearlyFactor(Factor ratio) {
            return indexing.yearlyFactor(ratio);
        }
    }
}
