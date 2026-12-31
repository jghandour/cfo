package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Next year's instalment reminder, as CRA works it from a year's assessed return (its Instalment Reminder, INNS1): sent
 * when the year's net tax owing or the year before's is over the threshold (s. 156.1(2)(b)'s preceding years for next
 * year), a row for each of next year's instalment days before the individual's death (s. 156.1(3)).
 *
 * @param year the year the instalments are for, the one after the return's
 * @param netTaxOwing the return's year's net tax owing ({@link PersonalTax#netTaxOwing}): its taxes less the tax
 *     deducted (line 43700) and the credits deemed paid by the balance-due day, a rights or things return's not in it
 * @param sent either of next year's two preceding years over the threshold, with a day left to pay on: the preceding
 *     years' half of s. 156.1(2)(b)'s test, which excepts where it fails, not the exception itself
 */
@Builder(toBuilder = true)
public record InstalmentReminder(
        Year year,

        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1) \"net tax owing\"", name = "Net tax owing")
        Money netTaxOwing,

        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(2)(b)", name = "No instalment required")
        boolean sent,

        List<Instalment> instalments) {

    public InstalmentReminder {
        requireNonNull(year);
        requireNonNull(netTaxOwing);
        instalments = List.copyOf(instalments);
    }

    /**
     * An instalment day of next year.
     *
     * @param reminders what the reminder asks (s. 161(4.01)(d)): March and June a quarter of the year before's net tax
     *     owing, September and December half of what the year's exceeds half of it by
     * @param priorYear a quarter of the year's instalment base (s. 156(1)(a)(ii); Reg. 5300)
     * @param contributions the CPP contributions on self-employed earnings due beside the tax (CPP Act ss. 33(3),
     *     34(4)(d)), omitted when neither preceding year had self-employed CPP contributions
     */
    @Builder(toBuilder = true)
    public record Instalment(
            LocalDate dueDate,
            LocalDate paymentDate,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "161(4.01)",
                    name = "Limitation on interest for other individuals")
            Money reminders,

            @Statute(act = Act.INCOME_TAX_ACT, section = "156(1)", name = "Individuals' quarterly instalments")
            @Statute(act = Act.INCOME_TAX_ACT, section = "161(9)", name = "Definitions of instalment base")
            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5300", name = "Instalment base of an individual")
            Money priorYear,

            @Nullable Contributions contributions)
            implements InstalmentDay {

        public Instalment {
            requireNonNull(dueDate);
            requireNonNull(paymentDate);
            requireNonNull(reminders);
            requireNonNull(priorYear);
        }
    }

    /**
     * What next year's reminder asks of the CPP contributions on self-employed earnings on an instalment day (CPP Act
     * ss. 33(3), 34(4)(d)): March and June a quarter of the year before's contributions, September and December half
     * of what this year's exceeds half of it by ({@code reminders}), and a quarter of this year's contributions
     * ({@code priorYear}).
     */
    @Builder(toBuilder = true)
    public record Contributions(
            @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
            Money reminders,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
            Money priorYear) {

        public Contributions {
            requireNonNull(reminders);
            requireNonNull(priorYear);
        }
    }

    /**
     * What a reminder is worked from: a year's figures as its notice of assessment gives them, and the year before's
     * net tax owing and self-employed CPP contributions.
     *
     * @param instalmentBases the year's, one a tax
     * @param netTaxOwing the year's (s. 156.1(1))
     * @param netTaxOwingLastYear the year before's
     * @param dateOfDeath the individual's: no day on or after it (s. 156.1(3)); none, {@code LocalDate.MAX}
     * @param selfEmployedContributions the year's CPP contributions on self-employed earnings (CPP Act s. 10)
     * @param selfEmployedContributionsLastYear the year before's (CPP Act s. 33(3)(b))
     */
    @Builder(toBuilder = true)
    public record Facts(
            InstalmentBases instalmentBases,
            Money netTaxOwing,
            Money netTaxOwingLastYear,
            LocalDate dateOfDeath,
            Money selfEmployedContributions,
            Money selfEmployedContributionsLastYear) {
        public Facts {
            requireNonNull(instalmentBases);
            requireNonNull(netTaxOwing);
            requireNonNull(netTaxOwingLastYear);
            requireNonNull(dateOfDeath);
            requireNonNull(selfEmployedContributions);
            requireNonNull(selfEmployedContributionsLastYear);
        }

        public static FactsBuilder builder() {
            return new FactsBuilder()
                    .selfEmployedContributions(Money.ZERO)
                    .selfEmployedContributionsLastYear(Money.ZERO);
        }
    }

    /** CPP Act s. 33(3): each method's on self-employed contributions for a reminder day. */
    static Contributions contributions(boolean firstHalf, int count, Money lastYear, Money yearBefore) {
        Money priorYear = lastYear.atLeastZero()
                .dividedBy(BigDecimal.valueOf(count))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money reminders = firstHalf
                ? yearBefore
                        .atLeastZero()
                        .dividedBy(BigDecimal.valueOf(count))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                : lastYear.toWorking()
                        .minus(yearBefore.toWorking().dividedBy(BigDecimal.TWO))
                        .atLeastZero()
                        .dividedBy(BigDecimal.TWO)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return Contributions.builder().reminders(reminders).priorYear(priorYear).build();
    }
}
