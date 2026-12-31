package com.jagsits.financial.capital;

import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_3;
import static com.jagsits.financial.common.form.Form.T2;
import static com.jagsits.financial.common.form.Form.T2_SCHEDULE_6;
import static com.jagsits.financial.common.form.Form.T3_SCHEDULE_1;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Engine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;

/**
 * What the loss rules make of a request's dispositions: each taxed disposition's line, the superficial losses added to
 * the cost of what replaced them, the suspended losses and when each is realized, and each owner's year on its form.
 */
@Builder(toBuilder = true)
public record CapitalPropertyResponse(
        List<Disposition> dispositions,
        List<CostAddition> costAdditions,
        List<SuspendedLoss> suspendedLosses,
        List<Schedule3> schedule3,
        List<Schedule6> schedule6,
        List<T3Schedule1> t3Schedule1,
        Engine engine,
        List<Warning> warnings)
        implements Warned<CapitalPropertyResponse> {

    @Override
    public CapitalPropertyResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static CapitalPropertyResponseBuilder builder() {
        return new CapitalPropertyResponseBuilder().warnings(List.of());
    }

    public CapitalPropertyResponse {
        warnings = List.copyOf(warnings);
        dispositions = List.copyOf(dispositions);
        costAdditions = List.copyOf(costAdditions);
        suspendedLosses = List.copyOf(suspendedLosses);
        schedule3 = List.copyOf(schedule3);
        schedule6 = List.copyOf(schedule6);
        t3Schedule1 = List.copyOf(t3Schedule1);
        requireNonNull(engine);
    }

    /**
     * A disposition by an owner taxed on it (not a registered plan's), its columns as Schedule 3 has them, at the cent
     * (Schedule 6's lines 120 to 150 the same, written there in dollars: its parts' lines in {@link Schedule6}), its
     * gain or loss as s. 112(3) deems it, a share's loss less the dividends received on it ({@code
     * lessDividendsReceived}), then after the part s. 40(2)(g)(i) or s. 40(3.4)(a) makes nil, that part at the cent.
     */
    @Builder(toBuilder = true)
    public record Disposition(
            LocalDate date,
            AccountId accountId,
            PartyId ownerId,
            String security,
            CapitalPropertyRequest.Property.Type type,
            BigDecimal units,

            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "Part 3 column 2",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            Money proceeds,

            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "Part 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            Money adjustedCostBase,

            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "Part 3 column 4",
                    name = "Outlays and expenses",
                    precision = Precision.CENTS)
            Money outlays,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            Money lessDividendsReceived,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(g)(i)", name = "Limitations")
            Money superficialLoss,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(a)", name = "Loss on certain properties")
            Money suspendedLoss,

            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "Part 3 column 5",
                    name = "Gain or loss",
                    precision = Precision.CENTS)
            Money gainOrLoss) {

        public Disposition {
            requireNonNull(date);
            requireNonNull(accountId);
            requireNonNull(ownerId);
            requireNonNull(security);
            requireNonNull(type);
            requireNonNull(units);
            requireNonNull(proceeds);
            requireNonNull(adjustedCostBase);
            requireNonNull(outlays);
            requireNonNull(lessDividendsReceived);
            requireNonNull(superficialLoss);
            requireNonNull(suspendedLoss);
            requireNonNull(gainOrLoss);
        }
    }

    /**
     * A superficial loss added to the adjusted cost base of the substituted property its owner holds at the period's
     * end (the account it last acquired some into in the period), from that day.
     */
    @Builder(toBuilder = true)
    public record CostAddition(
            PartyId ownerId,
            AccountId accountId,
            String security,
            LocalDate date,
            LocalDate disposedOn,
            AccountId disposedFrom,

            @Statute(act = Act.INCOME_TAX_ACT, section = "53(1)(f)", name = "Adjustments to cost base")
            Money amount) {

        public CostAddition {
            requireNonNull(ownerId);
            requireNonNull(accountId);
            requireNonNull(security);
            requireNonNull(date);
            requireNonNull(disposedOn);
            requireNonNull(disposedFrom);
            requireNonNull(amount);
        }
    }

    /**
     * A corporation's or a trust's loss s. 40(3.4) suspends, the transferor it's the loss of at the last (a parent
     * continuing its wound-up subsidiary), and each part of it realized: none while no time s. 40(3.4)(b) names has
     * come for it by the last trade; for one the request worked out to a day, those after it. Its {@code states}: at the end of each of
     * the days the request asks states on, from its disposition on while any of it is unrealized, as a request takes it;
     * its {@code affiliatedOwners} on those days and on the days asked of them alone. Its {@code type}, the property's
     * as the request gives it (a share where it gives none): the part of Schedule 6 each part realized is on.
     */
    @Builder(toBuilder = true)
    public record SuspendedLoss(
            PartyId transferorId,
            String security,
            CapitalPropertyRequest.Property.Type type,
            LocalDate disposedOn,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
            Money loss,

            List<Realization> realizations,
            List<CapitalPropertyRequest.SuspendedLoss> states,
            List<AffiliatedOwners> affiliatedOwners) {

        public SuspendedLoss {
            requireNonNull(transferorId);
            requireNonNull(security);
            requireNonNull(type);
            requireNonNull(disposedOn);
            requireNonNull(loss);
            realizations = List.copyOf(realizations);
            states = List.copyOf(states);
            affiliatedOwners = List.copyOf(affiliatedOwners);
        }

        /**
         * At the end of a state's day, the persons affiliated with the transferor, other than it, who own what would
         * keep a 30-day period beginning the next day from realizing the rest (s. 40(3.4)(b)(i)): the substituted
         * property, or identical property acquired after the day 31 days before the period begins.
         *
         * @param unrealized what's left of the loss then, its parts realized by then taken off: those the trades known
         *     to thirtyDayPeriodsEndingBy realize
         */
        @Builder(toBuilder = true)
        public record AffiliatedOwners(
                LocalDate through,
                List<PartyId> ownerIds,

                @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
                Money unrealized) {

            public AffiliatedOwners {
                requireNonNull(through);
                ownerIds = List.copyOf(ownerIds);
                requireNonNull(unrealized);
            }
        }
    }

    /** A part of a suspended loss deemed the transferor's loss on its day (s. 40(3.4)(b)). */
    @Builder(toBuilder = true)
    public record Realization(
            LocalDate date,
            PartyId transferorId,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
            Money loss) {

        public Realization {
            requireNonNull(date);
            requireNonNull(transferorId);
            requireNonNull(loss);
        }
    }

    /** A person's year of these dispositions on Part 3: shares and units, and bonds. */
    @Builder(toBuilder = true)
    public record Schedule3(
            PersonId personId,
            Year year,

            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "13199",
                    name = "Total proceeds of disposition",
                    precision = Precision.CENTS)
            Money sharesProceeds,

            @FormLine(form = T1_SCHEDULE_3, line = "13200", name = "Total gain or loss", precision = Precision.CENTS)
            Money sharesGainOrLoss,

            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "15199",
                    name = "Total proceeds of disposition of bonds",
                    precision = Precision.CENTS)
            Money bondsProceeds,

            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "15300",
                    name = "Total gain or loss on bonds",
                    precision = Precision.CENTS)
            Money bondsGainOrLoss) {

        public Schedule3 {
            requireNonNull(personId);
            requireNonNull(year);
            requireNonNull(sharesProceeds);
            requireNonNull(sharesGainOrLoss);
            requireNonNull(bondsProceeds);
            requireNonNull(bondsGainOrLoss);
        }
    }

    /**
     * A corporation's year of these dispositions by Schedule 6's parts, its suspended losses realized in the year among
     * them (s. 40(3.4)(b): a loss from a disposition of the property).
     *
     * @param year the calendar year the corporation's taxation year ends in (the year of {@code taxYearEnd}): s.
     *     249(1.1) reads a reference to a calendar year as the taxation year or years that coincide with, or end in, it
     * @param taxYearEnd the last day of the taxation year the row is of (T2 line 061)
     * @param capitalGainsOrLosses the year's gains less its losses from these dispositions at the cent (s. 39(1)), what
     *     its tax and capital dividend account take: the form's lines are in dollars, each row rounded, the law's
     *     figures not
     */
    @Builder(toBuilder = true)
    public record Schedule6(
            CorporationId corporationId,
            Year year,

            @FormLine(form = T2, line = "061", name = "Tax year-end")
            LocalDate taxYearEnd,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
            Money suspendedLossesRealized,

            @Statute(act = Act.INCOME_TAX_ACT, section = "39(1)(a)", name = "Capital gain")
            Money capitalGainsOrLosses,

            @FormLine(
                    form = T2_SCHEDULE_6,
                    line = "160",
                    name = "Total adjustment under subsection 112(3) to all losses identified in column 8",
                    precision = Precision.DOLLARS)
            Money section112Adjustment,

            @FormLine(
                    form = T2_SCHEDULE_6,
                    line = "A",
                    name = "Actual gain or loss from the disposition of shares",
                    precision = Precision.DOLLARS)
            Money sharesGainOrLoss,

            @FormLine(form = T2_SCHEDULE_6, line = "C", name = "Gain or loss on bonds", precision = Precision.DOLLARS)
            Money bondsGainOrLoss,

            @FormLine(
                    form = T2_SCHEDULE_6,
                    line = "D",
                    name = "Gain or loss on other properties",
                    precision = Precision.DOLLARS)
            Money otherGainOrLoss) {

        public static Schedule6Builder builder() {
            return new Schedule6Builder().section112Adjustment(Money.ZERO);
        }

        public Schedule6 {
            requireNonNull(corporationId);
            requireNonNull(year);
            requireNonNull(taxYearEnd);
            requireNonNull(suspendedLossesRealized);
            requireNonNull(capitalGainsOrLosses);
            requireNonNull(section112Adjustment);
            requireNonNull(sharesGainOrLoss);
            requireNonNull(bondsGainOrLoss);
            requireNonNull(otherGainOrLoss);
        }
    }

    /**
     * A trust's taxation year of these dispositions on T3 Schedule 1 (shares and units on line 3, bonds on line 4), its
     * suspended losses realized in the year among them (s. 40(3.4)(b)); its s. 104(4) day's deemed disposition is Form
     * T1055's, not here.
     *
     * @param year the calendar year the taxation year ends in
     * @param taxYearEnd its last day: December 31, or a lifetime beneficiary's death, which ends a spousal, joint or
     *     alter ego trust's year at the end of its day, the next beginning immediately after (s. 104(13.4)(a))
     */
    @Builder(toBuilder = true)
    public record T3Schedule1(
            TrustId trustId,
            Year year,
            LocalDate taxYearEnd,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
            Money suspendedLossesRealized,

            @FormLine(
                    form = T3_SCHEDULE_1,
                    line = "1031",
                    name = "Total proceeds of disposition",
                    precision = Precision.CENTS)
            Money sharesProceeds,

            @FormLine(form = T3_SCHEDULE_1, line = "1032", name = "Gain (or loss)", precision = Precision.CENTS)
            Money sharesGainOrLoss,

            @FormLine(
                    form = T3_SCHEDULE_1,
                    line = "1041",
                    name = "Total proceeds of disposition",
                    precision = Precision.CENTS)
            Money bondsProceeds,

            @FormLine(
                    form = T3_SCHEDULE_1,
                    line = "1042",
                    name = "Gain (or loss) on bonds",
                    precision = Precision.CENTS)
            Money bondsGainOrLoss) {

        public T3Schedule1 {
            requireNonNull(trustId);
            requireNonNull(year);
            requireNonNull(taxYearEnd);
            requireNonNull(suspendedLossesRealized);
            requireNonNull(sharesProceeds);
            requireNonNull(sharesGainOrLoss);
            requireNonNull(bondsProceeds);
            requireNonNull(bondsGainOrLoss);
        }
    }
}
