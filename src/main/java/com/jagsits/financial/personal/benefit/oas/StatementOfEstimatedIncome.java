package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A statement of estimated income in a payment period (OAS Act s. 14(2) to (7); s. 26(1) for the Allowances): the
 * subsection its event's month falls under, the calendar year it estimates, the first month it applies to, and the
 * total of its three paragraphs.
 */
final class StatementOfEstimatedIncome {

    private StatementOfEstimatedIncome() {}

    /** None where the event is neither in the period nor in the eighteen months before it. */
    static Optional<InPlace> in(BenefitYear period, GisRequest.EstimatedIncome statement) {
        return provision(period, statement).map(provision -> estimate(provision, statement));
    }

    private static InPlace estimate(Provision provision, GisRequest.EstimatedIncome statement) {
        WorkingMoney pensionIncome = pensionIncome(provision, statement.getPensionIncome());
        Money reducedEmployment = IncomeForTheGis.reducedEmployment(statement);
        Money reducedBusiness = IncomeForTheGis.reducedSelfEmployment(statement);
        Money employmentIncome = IncomeForTheGis.employmentIncome(statement);
        WorkingMoney income = pensionIncome
                .plus(reducedEmployment.toWorking())
                .plus(reducedBusiness.toWorking())
                .plus(statement.getOtherBaseYearIncome().toWorking());
        var shown = GisCalculator.Estimate.builder()
                .subsection(provision.subsection())
                .year(provision.year())
                .from(provision.from())
                .pensionIncome(pensionIncome.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .employmentIncome(employmentIncome)
                .baseYearIncome(statement.getOtherBaseYearIncome())
                .income(income.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
        return InPlace.builder().shown(shown).income(income).build();
    }

    /**
     * Paragraph (a): "divided by the number of months in that part of that calendar year and multiplied by 12", no
     * rounding: the total is the income the formula steps (s. 12(5) D, 12.1's C).
     */
    private static WorkingMoney pensionIncome(Provision provision, Money received) {
        var months = provision.findMonthsCounted();
        return months.isPresent() ? received.toWorking().times(12).dividedBy(months.getAsInt()) : received.toWorking();
    }

    /**
     * A statement as it applies: what the response shows, each figure at the cent, and its total unrounded, which
     * takes the base year's income's place from the statement's first month.
     */
    @Builder(toBuilder = true)
    record InPlace(GisCalculator.Estimate shown, WorkingMoney income) implements IncomeInPlace {
        InPlace {
            requireNonNull(shown);
            requireNonNull(income);
        }

        @Override
        public boolean appliesIn(YearMonth month) {
            return shown.appliesIn(month);
        }

        @Override
        public Money shownIncome() {
            return shown.income();
        }

        @Override
        public Money employmentIncome() {
            return shown.employmentIncome();
        }
    }

    private static Optional<Provision> provision(BenefitYear period, GisRequest.EstimatedIncome statement) {
        YearMonth event = statement.getMonth();
        boolean ceases = statement.getEvent().ceases();
        if (BenefitYear.of(event).equals(period)) {
            return Optional.of(ceases ? cessationInPeriod(event) : lossInPeriod(event));
        }
        if (Year.from(event).equals(period.baseYear())) {
            return Optional.of(inBaseYear(period, ceases));
        }
        if (Year.from(event).equals(period.startYear()) && event.isBefore(period.firstMonth())) {
            return Optional.of(beforePeriod(period, event, ceases));
        }
        return Optional.empty();
    }

    /**
     * s. 14(2): the year of the cessation, its pension income after the month; s. 14(3) for one in December, the year
     * after, all of it. Either from the month after (s. 14(7)(a)).
     */
    private static Provision cessationInPeriod(YearMonth event) {
        if (event.getMonth() == Month.DECEMBER) {
            return Provision.builder()
                    .subsection(GisCalculator.Subsection.S14_3)
                    .year(Year.from(event).plusYears(1))
                    .from(event.plusMonths(1))
                    .build();
        }
        return Provision.builder()
                .subsection(GisCalculator.Subsection.S14_2)
                .year(Year.from(event))
                .from(event.plusMonths(1))
                .monthsCounted(monthsAfter(event))
                .build();
    }

    /** s. 14(4): the year of the loss, its pension income from the month, from the month (s. 14(7)(b)). */
    private static Provision lossInPeriod(YearMonth event) {
        return Provision.builder()
                .subsection(GisCalculator.Subsection.S14_4)
                .year(Year.from(event))
                .from(event)
                .monthsCounted(monthsAfter(event) + 1)
                .build();
    }

    /** s. 14(5)(a), (6)(a): the calendar year ending in the period, all its pension income, from the period's start. */
    private static Provision inBaseYear(BenefitYear period, boolean ceases) {
        return Provision.builder()
                .subsection(ceases ? GisCalculator.Subsection.S14_5_A : GisCalculator.Subsection.S14_6_A)
                .year(period.startYear())
                .from(period.firstMonth())
                .build();
    }

    /**
     * s. 14(5)(b), (6)(b): an event from January to June before the period, the calendar year ending in it, its pension
     * income after a cessation's month or from a loss's, from the period's start.
     */
    private static Provision beforePeriod(BenefitYear period, YearMonth event, boolean ceases) {
        return Provision.builder()
                .subsection(ceases ? GisCalculator.Subsection.S14_5_B : GisCalculator.Subsection.S14_6_B)
                .year(period.startYear())
                .from(period.firstMonth())
                .monthsCounted(ceases ? monthsAfter(event) : monthsAfter(event) + 1)
                .build();
    }

    private static int monthsAfter(YearMonth event) {
        return Month.DECEMBER.getValue() - event.getMonthValue();
    }

    /** @param monthsCounted the months paragraph (a) divides by; none where it takes the whole year */
    @Builder(toBuilder = true)
    private record Provision(
            GisCalculator.Subsection subsection,
            Year year,
            YearMonth from,
            @Nullable Integer monthsCounted) {
        Provision {
            requireNonNull(subsection);
            requireNonNull(year);
            requireNonNull(from);
        }

        OptionalInt findMonthsCounted() {
            return monthsCounted == null ? OptionalInt.empty() : OptionalInt.of(monthsCounted);
        }
    }
}
