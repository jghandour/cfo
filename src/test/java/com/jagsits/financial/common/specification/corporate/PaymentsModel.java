package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * When the year's tax is paid: the instalments and the balance-due day, worked from the law independently of the
 * engine.
 *
 * <p>Sources (read 2026-11-15, src/test/resources/law): ITA s. 157(1), (1.1) to (1.4), (2.1), (3)(a), (b), (3.1) and
 * (4); s. 248(1) "balance-due day" (d) and "business limit"; s. 249(1); Income Tax Regulations s. 5301(1), (3), (6),
 * (7) and (10); the Interpretation Act ss. 26, 28, 35(1) "holiday" and "month" and 37(1), the Holidays Act s. 2;
 * Ontario's Taxation Act, 2007 s. 116(1), (1.1) to (1.4), (2), (4), (5) and (6).
 *
 * <p>The corporation's elections are the case's: the subparagraph it pays by (s. 157(1)(a), (1.1)(a)), with its
 * estimate under (i), and Ontario's own (Taxation Act, 2007 s. 116(1) para. 1, (1.1) para. 1: "in accordance with one
 * of the following subparagraphs"), on the schedule the case names: s. 157(1)'s monthly, or (1.1)'s quarterly, which
 * only a small-CCPC "may" pay by; monthly where it names none, the schedule every corporation has. Facts the case can't express, so the model assumes them: it takes s. 157(2.1)'s and Ontario's s. 116(5)'s
 * leave to pay nothing until the balance-due day wherever it has it; it pays each amount on the last day it may, a
 * holiday's moved to the next day (Interpretation Act s. 26); the year before ends the day before this one starts
 * (s. 249(1)), a full year where the case gives no start, with none of Parts VI, VI.1 and XIII.1; it has met
 * s. 157(1.2)(d)'s remittances and filings; the year's balance is the T2's, its total tax payable less its credits;
 * it was a CCPC throughout last year ((d)(i)(B)).
 */
public final class PaymentsModel {

    /** s. 157(2.1). */
    public static final BigDecimal THRESHOLD =
            CorporateReferenceData.federalPayments().instalmentsThreshold();

    /** Ontario's s. 116(5). */
    public static final BigDecimal PROVINCIAL_THRESHOLD =
            CorporateReferenceData.ontarioPayments().instalmentsThreshold();

    /** s. 157(1.2)(a). */
    public static final BigDecimal SMALL_CCPC_TAXABLE_INCOME =
            CorporateReferenceData.federalPayments().quarterlyTaxableIncomeLimit();

    /** s. 157(1.2)(b). */
    public static final BigDecimal SMALL_CCPC_TAXABLE_CAPITAL =
            CorporateReferenceData.federalPayments().quarterlyTaxableCapitalLimit();

    /** s. 248(1) "balance-due day" (d). */
    private static final int BALANCE_DUE_MONTHS =
            CorporateReferenceData.federalPayments().balanceDueMonths();

    private static final int SMALL_CCPC_BALANCE_DUE_MONTHS =
            CorporateReferenceData.federalPayments().smallCcpcBalanceDueMonths();

    /** Reg. 5301(3): a year "less than 183" days reads the longer one. */
    private static final long SHORT_YEAR_DAYS = 183;

    private static final BigDecimal MONTHS = BigDecimal.valueOf(12);
    private static final BigDecimal QUARTERS = BigDecimal.valueOf(4);

    private PaymentsModel() {}

    /**
     * The subparagraph it pays by: (i) its estimate, (ii) its first instalment base, (iii) its second base for the first
     * two months (the first period) and the rest of the first base after them (s. 157(1)(a), (1.1)(a); Ontario's s.
     * 116(1), (1.1) para. 1).
     */
    public enum Option {
        ESTIMATED_TAX,
        FIRST_INSTALMENT_BASE,
        SECOND_AND_FIRST_INSTALMENT_BASES
    }

    /** How the corporation pays: s. 157(1)'s, (1.1)'s, or nothing. */
    public enum Frequency {
        MONTHLY,
        QUARTERLY,
        NONE
    }

    /**
     * The facts of last year's return the payments read.
     *
     * @param federalTaxLastYear    T2 line 700 of the year before (Reg. 5301(1)(a))
     * @param provincialTaxLastYear the province's tax of the year before (T2 line 760)
     * @param taxableIncomeLastYear T2 line 360 of the year before; none: not shown
     * @param businessLimitLastYear its business limit for the year before (s. 248(1) "business limit": s. 125's, line
     *                              428); none: not shown
     * @param smallBusinessDeductionLastYear an amount deducted under s. 125 the year before
     * @param taxOwingLastYear      what was left of last year's tax to pay this year: last year's T2 "Balance (amount
     *                              A minus amount B)", page 9
     * @param partIIITaxOwingLastYear last year's Part III tax still unpaid (s. 184(2): due "at the time of the
     *                              election", on no line of the T2's balance), paid with it on last year's
     *                              balance-due day
     * @param yearBeforeLast        the year before last's figures last year's balance-due day reads; none: not shown
     * @param noTaxationYearEndedLastCalendarYear none of its taxation years ended in the last calendar year (one
     *                              incorporated this year)
     * @param subsidiariesTaxableIncome the taxable incomes of the subsidiaries wound up into it under s. 88(1) that it
     *                              received an asset of before this year, for their years ended in the calendar year
     *                              its last year ended (s. 88(1)(e.9))
     * @param subsidiariesBusinessLimit their business limits for those years
     * @param subsidiaryDistributed the day in last year all or substantially all of a subsidiary's property was
     *                              distributed to it on its winding-up under s. 88(1) (Reg. 5301(6)'s particular time);
     *                              none: no such distribution
     * @param subsidiaryFirstInstalmentBase that subsidiary's first instalment base for its year including that day
     * @param subsidiaryProvincialFirstInstalmentBase the same for the province's tax (Ontario's s. 116(2) applying s.
     *                              157(4) and so Reg. 5301)
     * @param lastYearStart         the first day of the year before (T2 line 060 of its return), which ends the day
     *                              before this one starts; none: the day after the year end before it given in
     *                              {@code taxationYearEnds}, else a full year
     * @param taxationYearEnds      its taxation years' last days (T2 line 061 of each return), the oldest first, from
     *                              its earliest vintage's year to its last year (s. 111(1)(a): "taxation years");
     *                              none: one in each calendar year (TaxationYears)
     * @param longerYear            where the year before has fewer than 183 days, the corporation's last year before
     *                              this one of more than 182 (Reg. 5301(3)(b)); none: it has none
     * @param option                the federal subparagraph it pays by
     * @param estimatedTax          under (i), its estimate of the year's Part I tax
     * @param secondInstalmentBase  Reg. 5301(2)'s: last year's first instalment base, as its opening carries it;
     *                              none: not given, which only s. 157(1)(a)(iii)'s option needs
     * @param provincialOption      the province's subparagraph, its own election
     * @param provincialEstimatedTax under the province's (i), its estimate of the province's tax
     * @param provincialSecondInstalmentBase the province's second instalment base (Ontario's s. 116(2), Reg. 5301(2));
     *                              none: not given
     * @param precedingYear         it had a preceding taxation year (the request gives its opening); none, this is its
     *                              first, and the figures of last year are nil
     */
    @Builder(toBuilder = true)
    public record Facts(
            Frequency frequency,
            BigDecimal federalTaxLastYear,
            BigDecimal provincialTaxLastYear,
            @Nullable BigDecimal taxableIncomeLastYear,
            @Nullable BigDecimal businessLimitLastYear,
            boolean smallBusinessDeductionLastYear,
            BigDecimal taxOwingLastYear,
            BigDecimal partIIITaxOwingLastYear,
            @Nullable YearBeforeLast yearBeforeLast,
            boolean noTaxationYearEndedLastCalendarYear,
            BigDecimal subsidiariesTaxableIncome,
            BigDecimal subsidiariesBusinessLimit,
            @Nullable LocalDate subsidiaryDistributed,
            BigDecimal subsidiaryFirstInstalmentBase,
            BigDecimal subsidiaryProvincialFirstInstalmentBase,
            @Nullable LocalDate lastYearStart,
            List<LocalDate> taxationYearEnds,
            @Nullable LongerYear longerYear,
            Option option,
            @Nullable BigDecimal estimatedTax,
            @Nullable BigDecimal secondInstalmentBase,
            Option provincialOption,
            @Nullable BigDecimal provincialEstimatedTax,
            @Nullable BigDecimal provincialSecondInstalmentBase,
            boolean precedingYear,
            @Nullable ActualInstalments actualInstalments) {

        public Facts {
            requireNonNull(frequency);
            requireNonNull(federalTaxLastYear);
            requireNonNull(provincialTaxLastYear);
            requireNonNull(taxOwingLastYear);
            requireNonNull(partIIITaxOwingLastYear);
            taxationYearEnds = taxationYearEnds == null ? List.of() : List.copyOf(taxationYearEnds);
            requireNonNull(subsidiariesTaxableIncome);
            requireNonNull(subsidiariesBusinessLimit);
            requireNonNull(subsidiaryFirstInstalmentBase);
            requireNonNull(subsidiaryProvincialFirstInstalmentBase);
            requireNonNull(option);
            requireNonNull(provincialOption);
        }

        public static FactsBuilder builder() {
            return new FactsBuilder()
                    .frequency(Frequency.MONTHLY)
                    .federalTaxLastYear(BigDecimal.ZERO)
                    .provincialTaxLastYear(BigDecimal.ZERO)
                    .taxOwingLastYear(BigDecimal.ZERO)
                    .partIIITaxOwingLastYear(BigDecimal.ZERO)
                    .taxationYearEnds(List.of())
                    .subsidiariesTaxableIncome(BigDecimal.ZERO)
                    .subsidiariesBusinessLimit(BigDecimal.ZERO)
                    .subsidiaryFirstInstalmentBase(BigDecimal.ZERO)
                    .subsidiaryProvincialFirstInstalmentBase(BigDecimal.ZERO)
                    .option(Option.FIRST_INSTALMENT_BASE)
                    .secondInstalmentBase(BigDecimal.ZERO)
                    .provincialOption(Option.FIRST_INSTALMENT_BASE)
                    .provincialSecondInstalmentBase(BigDecimal.ZERO)
                    .precedingYear(true);
        }

        /**
         * Its taxable income for last year as (C) reads it: s. 88(1)(e.9) deems a parent's, for "its last taxation
         * year that ended in the preceding calendar year" ((i), associated) or "its immediately preceding taxation
         * year" ((ii), alone), to be its own with its wound-up subsidiaries' added; none where its own isn't shown.
         */
        @Nullable
        BigDecimal deemedTaxableIncomeLastYear(@Nullable BigDecimal own) {
            return own == null ? null : own.add(subsidiariesTaxableIncome);
        }

        /** Its business limit for that year, likewise ((i)(B), (ii)(B)). */
        @Nullable
        BigDecimal deemedBusinessLimitLastYear(@Nullable BigDecimal own) {
            return own == null ? null : own.add(subsidiariesBusinessLimit);
        }
    }

    /** Actual instalment payments made (present means compute s. 161(2) interest and s. 163.1 penalties). */
    public record ActualInstalments(List<ActualPayment> payments) {
        public ActualInstalments {
            payments = List.copyOf(payments);
        }
    }

    /** An actual instalment payment made on {@code date} in {@code amount} (s. 161(2.2)). */
    public record ActualPayment(LocalDate date, BigDecimal amount) {
        public ActualPayment {
            requireNonNull(date);
            requireNonNull(amount);
        }
    }

    /** Instalment interest and penalties (ITA ss. 161(2), (2.2), (4.1), (7), 163.1, 248(11); ON TA 2007 ss. 117-122). */
    @Builder(toBuilder = true)
    public record Charges(
            BigDecimal federalInterest,
            BigDecimal provincialInterest,
            BigDecimal totalInterest,
            BigDecimal federalPenalty,
            BigDecimal provincialPenalty,
            BigDecimal totalPenalty,
            BigDecimal total,
            BigDecimal federalNoInstalmentInterest,
            BigDecimal provincialNoInstalmentInterest,
            @Nullable Option federalInterestOption,
            @Nullable Option provincialInterestOption) {}

    /** Reg. 5301(3)(b)'s year: its days and its taxes, federal (T2 line 700) and the province's (760). */
    public record LongerYear(LocalDate start, LocalDate end, BigDecimal federalTax, BigDecimal provincialTax) {

        public LongerYear {
            requireNonNull(start);
            requireNonNull(end);
            requireNonNull(federalTax);
            requireNonNull(provincialTax);
        }
    }

    /**
     * The year before last, as last year's balance-due day reads it (s. 248(1) "balance-due day" (d)(i), last year the
     * "current year").
     *
     * @param taxableIncome                  its taxable income, before the specified future tax consequences ((C)(I)); for
     *                                       a corporation associated last year, with last year's associates' ((C)(II))
     * @param businessLimit                  its business limit, with last year's associates' where they're added
     * @param smallBusinessDeductionClaimed an amount deducted under s. 125 for it ((A): "for its preceding taxation year")
     */
    @Builder(toBuilder = true)
    public record YearBeforeLast(
            BigDecimal taxableIncome, BigDecimal businessLimit, boolean smallBusinessDeductionClaimed) {

        public YearBeforeLast {
            requireNonNull(taxableIncome);
            requireNonNull(businessLimit);
        }
    }

    /**
     * The corporations it is associated with, together, as the law reads them for this corporation: their taxable
     * income and taxable capital for their years ending in this year and last year (s. 157(1.3)(b), (1.4)(b)), and
     * their taxable incomes and business limits "for their last taxation years that ended in the last calendar year"
     * (s. 248(1) "balance-due day" (d)(i)(C)(II)), nil for one with no such year. A figure none: not known (an
     * associate outside the case, or one in it whose last year isn't shown).
     */
    @Builder(toBuilder = true)
    public record Associates(
            @Nullable BigDecimal taxableIncome,
            @Nullable BigDecimal taxableCapital,
            @Nullable BigDecimal taxableIncomeLastYear,
            @Nullable BigDecimal taxableCapitalLastYear,
            @Nullable BigDecimal taxableIncomeLastCalendarYear,
            @Nullable BigDecimal businessLimitsLastCalendarYear) {}

    /**
     * The year's payments. A figure the facts can't settle (an associate's unknown) is none.
     *
     * @param federalBase    Reg. 5301(1) and (3): last year's Part I tax × 365 ÷ its days
     * @param provincialBase the same for the province's tax (Ontario's s. 116(2))
     * @param instalment     the first instalment, federal and provincial
     * @param amounts        each instalment's, by the instalment dates: the same but where a subsidiary's property
     *                       distributed in the year adds its bases from the first one due after (Reg. 5301(6)(a), (7))
     * @param balanceDueDate s. 248(1) "balance-due day" (d)
     * @param balanceDue     the day it may be paid: past a holiday (Interpretation Act s. 26)
     * @param instalmentsPaid T2 line 840, "Tax instalments paid": the year's instalments, each to the cent
     * @param totalCredits   T2 line 890 (B), "Total credits": the dividend refund (784) and line 840, the other
     *                       credits nil
     * @param balance        the T2's "Balance (amount A minus amount B)", page 9: line 770 less line 890, negative a
     *                       refund; the Part III tax, due at the election (s. 184(2)), on no line of it
     */
    @Builder(toBuilder = true)
    public record Lines(
            Frequency frequency,
            @Nullable Boolean qualifiesForQuarterly,
            BigDecimal federalBase,
            BigDecimal provincialBase,
            @Nullable BigDecimal instalment,
            List<LocalDate> dueDates,
            List<LocalDate> instalmentDates,
            List<BigDecimal> amounts,
            LocalDate balanceDueDate,
            LocalDate balanceDue,
            @Nullable BigDecimal instalmentsPaid,
            @Nullable BigDecimal totalCredits,
            @Nullable BigDecimal balance,
            BigDecimal lastYearBalance,
            LocalDate lastYearBalanceDueDate,
            LocalDate lastYearBalanceDue,
            boolean federalLeave,
            boolean provincialLeave,
            @Nullable Charges charges) {

        /** What the facts can't settle. */
        public static final String UNKNOWN = "unknown";

        public Lines {
            requireNonNull(frequency);
            requireNonNull(federalBase);
            requireNonNull(provincialBase);
            requireNonNull(balanceDueDate);
            requireNonNull(balanceDue);
            dueDates = List.copyOf(dueDates);
            instalmentDates = List.copyOf(instalmentDates);
            amounts = List.copyOf(amounts);
            requireNonNull(lastYearBalance);
            requireNonNull(lastYearBalanceDueDate);
            requireNonNull(lastYearBalanceDue);
        }

        public boolean federalInstalmentsRequired() {
            return !dueDates.isEmpty() && !federalLeave;
        }

        public boolean provincialInstalmentsRequired() {
            return !dueDates.isEmpty() && !provincialLeave;
        }

        /**
         * Each figure by {@code PAYMENTS.<name>}, as the comparison writes them: amounts to the cent, dates ISO, the
         * dates only where an instalment is paid; a balance's two days "due day payment day".
         */
        public Map<String, String> figures() {
            var figures = new LinkedHashMap<String, String>();
            figures.put("PAYMENTS.FREQUENCY", frequency.name());
            figures.put(
                    "PAYMENTS.QUALIFIES_FOR_QUARTERLY",
                    qualifiesForQuarterly == null ? UNKNOWN : qualifiesForQuarterly.toString());
            figures.put("PAYMENTS.FEDERAL_BASE", Amounts.cents(federalBase));
            figures.put("PAYMENTS.PROVINCIAL_BASE", Amounts.cents(provincialBase));
            figures.put("PAYMENTS.INSTALMENTS", instalment == null ? UNKNOWN : instalments());
            figures.put("PAYMENTS.BALANCE_DUE", balanceDueDate + " " + balanceDue);
            figures.put("T2.840", instalmentsPaid == null ? UNKNOWN : Amounts.cents(instalmentsPaid));
            figures.put("T2.890", totalCredits == null ? UNKNOWN : Amounts.cents(totalCredits));
            figures.put("PAYMENTS.BALANCE", balance == null ? UNKNOWN : Amounts.cents(balance));
            // T2 page 9's "Balance (amount A minus amount B)", the same figure on the return.
            figures.put("T2.Balance", balance == null ? UNKNOWN : Amounts.cents(balance));
            figures.put("PAYMENTS.LAST_YEAR_BALANCE", Amounts.cents(lastYearBalance));
            figures.put("PAYMENTS.LAST_YEAR_BALANCE_DUE", lastYearBalanceDueDate + " " + lastYearBalanceDue);
            if (charges != null) {
                figures.put("PAYMENTS.CHARGES.FEDERAL_INTEREST", Amounts.cents(charges.federalInterest()));
                figures.put("PAYMENTS.CHARGES.PROVINCIAL_INTEREST", Amounts.cents(charges.provincialInterest()));
                figures.put("PAYMENTS.CHARGES.TOTAL_INTEREST", Amounts.cents(charges.totalInterest()));
                figures.put("PAYMENTS.CHARGES.FEDERAL_PENALTY", Amounts.cents(charges.federalPenalty()));
                figures.put("PAYMENTS.CHARGES.PROVINCIAL_PENALTY", Amounts.cents(charges.provincialPenalty()));
                figures.put("PAYMENTS.CHARGES.TOTAL_PENALTY", Amounts.cents(charges.totalPenalty()));
                figures.put("PAYMENTS.CHARGES.TOTAL", Amounts.cents(charges.total()));
                figures.put(
                        "PAYMENTS.CHARGES.FEDERAL_NO_INSTALMENT_INTEREST",
                        Amounts.cents(charges.federalNoInstalmentInterest()));
                figures.put(
                        "PAYMENTS.CHARGES.PROVINCIAL_NO_INSTALMENT_INTEREST",
                        Amounts.cents(charges.provincialNoInstalmentInterest()));
                figures.put(
                        "PAYMENTS.CHARGES.FEDERAL_OPTION",
                        charges.federalInterestOption() == null
                                ? "none"
                                : charges.federalInterestOption().name());
                figures.put(
                        "PAYMENTS.CHARGES.PROVINCIAL_OPTION",
                        charges.provincialInterestOption() == null
                                ? "none"
                                : charges.provincialInterestOption().name());
            }
            return figures;
        }

        /** Each instalment paid, "due day, payment day, amount", one that comes to nothing to the cent left out. */
        private String instalments() {
            var paid = new ArrayList<String>();
            for (int i = 0; i < amounts.size(); i++) {
                String cents = Amounts.cents(amounts.get(i));
                if (new BigDecimal(cents).signum() > 0) {
                    paid.add(dueDates.get(i) + " " + instalmentDates.get(i) + " " + cents);
                }
            }
            return paid.toString();
        }

        /** What the instalments pay in all. */
        public BigDecimal paid() {
            return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        /** What they pay in all as paid, each to the cent: s. 157(1)(b)'s remainder is the tax less these. */
        public BigDecimal paidToTheCent() {
            return amounts.stream().map(a -> new BigDecimal(Amounts.cents(a))).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    /**
     * A subsidiary's property, all or substantially all of it, distributed to the corporation in the year on its
     * winding-up under s. 88(1) (Reg. 5301(6): "the particular time", taken as the end of the day), with the
     * subsidiary's first instalment bases for its year that includes it.
     */
    public record Distributed(
            LocalDate day,
            Quotient federalBase,
            Quotient provincialBase,
            BigDecimal federalSecondBase,
            BigDecimal provincialSecondBase) {}

    /** Its own first instalment bases, federal and provincial: Reg. 5301(1) and (3), with (6)(c)'s part. */
    public static BigDecimal[] firstInstalmentBases(CorporateTaxCase c) {
        var exact = exactFirstInstalmentBases(c);
        return new BigDecimal[] {exact[0].decimal(), exact[1].decimal()};
    }

    /**
     * {@link #firstInstalmentBases} exact: a base "multiplied by the ratio that 365 is of the number of days" or by
     * complete months over 12 needn't terminate, and each instalment is a fraction of it paid at the cent from its exact
     * value.
     */
    public static Quotient[] exactFirstInstalmentBases(CorporateTaxCase c) {
        var facts = c.payments();
        return new Quotient[] {
            firstInstalmentBase(c, facts.federalTaxLastYear(), LongerYear::federalTax)
                    .plus(woundUpSubsidiary(c, facts.subsidiaryFirstInstalmentBase())),
            firstInstalmentBase(c, facts.provincialTaxLastYear(), LongerYear::provincialTax)
                    .plus(woundUpSubsidiary(c, facts.subsidiaryProvincialFirstInstalmentBase()))
        };
    }

    /**
     * Its own second instalment bases, federal and provincial: Reg. 5301(2)'s as its opening carries them (last year's
     * first instalment base, which already includes any subsidiary's base added last year under (6)(a), satisfying
     * (6)(d) and T7B-CORP Appendix 2 Footnote 2; Ontario's s. 116(2) the same); one not given nil, read only by an
     * option that refuses it missing (CorporateTaxModel.refusals).
     */
    public static BigDecimal[] secondInstalmentBases(CorporateTaxCase c) {
        var facts = c.payments();
        return new BigDecimal[] {
            Objects.requireNonNullElse(facts.secondInstalmentBase(), BigDecimal.ZERO),
            Objects.requireNonNullElse(facts.provincialSecondInstalmentBase(), BigDecimal.ZERO)
        };
    }

    public static Lines of(CorporateTaxCase c, T2 t2, @Nullable Associates associates) {
        return of(c, t2, associates, List.of());
    }

    /**
     * The schedule the case names is when it pays; whether it pays at all is the law's, s. 157(2.1)'s and Ontario's s.
     * 116(5)'s leave taken wherever it's given.
     *
     * Reg. 5301(6)(a) adds to "the parent's first instalment base for its taxation year that includes the particular
     * time" the subsidiary's; (7) has an instalment "deemed ... to have been liable to pay before the particular time"
     * worked "as if subsection (6) were not applicable in respect of a distribution ... occurring after the day on or
     * before which the instalment was required to be paid": the distribution at the end of its day, one on or after an
     * instalment's day is left out of it. The leave of s. 157(2.1) reads the year's base, (6)(a)'s.
     *
     * @param associates  none: associated with no corporation this year
     * @param distributed the subsidiaries' property distributed to it this year
     */
    public static Lines of(CorporateTaxCase c, T2 t2, @Nullable Associates associates, List<Distributed> distributed) {
        return of(c, t2, associates, distributed, null);
    }

    public static Lines of(
            CorporateTaxCase c,
            T2 t2,
            @Nullable Associates associates,
            List<Distributed> distributed,
            @Nullable T2 beforeFutureTaxConsequences) {
        var facts = c.payments();
        var own = exactFirstInstalmentBases(c);
        Quotient firstBase = distributed.stream().map(Distributed::federalBase).reduce(own[0], Quotient::plus);
        BigDecimal refund = t2.refundableDividendTax().dividendRefund();
        Quotient provincialBase =
                distributed.stream().map(Distributed::provincialBase).reduce(own[1], Quotient::plus);
        Boolean qualifies = smallCcpc(c, t2, associates);
        Frequency frequency = facts.frequency();
        LocalDate due = balanceDueDay(c, t2, associates);
        LocalDate lastYearEnd = c.taxYearStart().minusDays(1);
        LocalDate lastYearDue = lastYearsBalanceDueDay(lastYearEnd, facts);
        var lines = Lines.builder()
                .frequency(frequency)
                .qualifiesForQuarterly(qualifies)
                .federalBase(firstBase.decimal())
                .provincialBase(provincialBase.decimal())
                .dueDates(List.of())
                .instalmentDates(List.of())
                .amounts(List.of())
                .balanceDueDate(due)
                .balanceDue(payable(due))
                .lastYearBalance(facts.taxOwingLastYear().add(facts.partIIITaxOwingLastYear()))
                .lastYearBalanceDueDate(lastYearDue)
                .lastYearBalanceDue(payable(lastYearDue));
        List<LocalDate> dates = dates(c.taxYearStart(), c.taxYearEnd(), frequency);
        BigDecimal periods = frequency == Frequency.QUARTERLY ? QUARTERS : MONTHS;
        T2 preCarryBack = beforeFutureTaxConsequences != null ? beforeFutureTaxConsequences : t2;
        boolean federalLeave = leave(preCarryBack.partI().partITax(), firstBase, THRESHOLD);
        boolean provincialLeave = leave(preCarryBack.provincial().tax(), provincialBase, PROVINCIAL_THRESHOLD);
        var second = secondInstalmentBases(c);
        int first = frequency == Frequency.QUARTERLY ? 1 : 2;
        BigDecimal rest = frequency == Frequency.QUARTERLY ? BigDecimal.valueOf(3) : BigDecimal.TEN;
        var amounts = new ArrayList<BigDecimal>();
        for (int i = 0; i < dates.size(); i++) {
            LocalDate d = dates.get(i);
            Quotient federalOn = own[0];
            Quotient provincialOn = own[1];
            BigDecimal federalSecondOn = second[0];
            BigDecimal provincialSecondOn = second[1];
            for (var s : distributed) {
                if (s.day().isBefore(d)) {
                    federalOn = federalOn.plus(s.federalBase());
                    provincialOn = provincialOn.plus(s.provincialBase());
                    federalSecondOn = federalSecondOn.add(s.federalSecondBase());
                    provincialSecondOn = provincialSecondOn.add(s.provincialSecondBase());
                }
            }
            Quotient federalDue =
                    due(facts.option(), facts.estimatedTax(), federalOn, federalSecondOn, periods, first, rest, i);
            Quotient provincialDue = due(
                    facts.provincialOption(),
                    facts.provincialEstimatedTax(),
                    provincialOn,
                    provincialSecondOn,
                    periods,
                    first,
                    rest,
                    i);
            // s. 157(3), (3.1): each less its part of the year's dividend refund, "the amount, if any, by which" the
            // one exceeds the other. Neither Act rounds the fractions or the excess: each instalment, an amount paid
            // under its own Act (s. 157(1) to the Receiver General, Ontario's s. 116(1) to the Ontario Minister), is
            // paid at the cent, half up, from its exact value; the date's line their sum.
            Quotient federal = federalLeave
                    ? Quotient.of(BigDecimal.ZERO)
                    : nil(federalDue.plus(Quotient.of(refund.negate(), periods)));
            Quotient provincial = provincialLeave ? Quotient.of(BigDecimal.ZERO) : provincialDue;
            amounts.add(federal.atTheCent().add(provincial.atTheCent()));
        }
        var lined = lines.instalment(amounts.isEmpty() ? BigDecimal.ZERO : amounts.getFirst())
                .dueDates(dates)
                .instalmentDates(dates.stream().map(PaymentsModel::payable).toList())
                .amounts(amounts)
                .federalLeave(federalLeave)
                .provincialLeave(provincialLeave)
                .build();
        BigDecimal instalmentsPaid = facts.actualInstalments() == null
                ? lined.paidToTheCent()
                : facts.actualInstalments().payments().stream()
                        .map(ActualPayment::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        Charges charges = facts.actualInstalments() == null
                ? null
                : charges(c, preCarryBack, Boolean.TRUE.equals(qualifies), due, own, second, distributed);
        BigDecimal totalCredits = refund.add(instalmentsPaid);
        return lined.toBuilder()
                .instalmentsPaid(instalmentsPaid)
                .totalCredits(totalCredits)
                .balance(CorporateTaxModel.totalTaxPayable(t2).subtract(totalCredits))
                .charges(charges)
                .build();
    }

    private record Candidate(Option option, List<LocalDate> payDates, List<BigDecimal> amounts, BigDecimal total) {}

    /**
     * Instalment interest (ITA ss. 161(2), (2.2), (4.1), (7), 248(11), Reg. 4301(a)) and penalties (s. 163.1, Ontario
     * TA 2007 ss. 117-122), worked from the law independently of the engine.
     */
    private static Charges charges(
            CorporateTaxCase c,
            T2 preCarryBack,
            boolean qualifies,
            LocalDate balanceDueDay,
            Quotient[] own,
            BigDecimal[] second,
            List<Distributed> distributed) {
        var facts = c.payments();
        var actualPayments = requireNonNull(facts.actualInstalments()).payments();
        boolean quarterly = facts.frequency() == Frequency.QUARTERLY && qualifies;
        Frequency reqFreq = quarterly ? Frequency.QUARTERLY : Frequency.MONTHLY;
        BigDecimal periods = quarterly ? QUARTERS : MONTHS;
        int first = quarterly ? 1 : 2;
        BigDecimal rest = quarterly ? BigDecimal.valueOf(3) : BigDecimal.TEN;
        List<LocalDate> dueDates = dates(c.taxYearStart(), c.taxYearEnd(), reqFreq);
        Quotient firstBase = distributed.stream().map(Distributed::federalBase).reduce(own[0], Quotient::plus);
        Quotient provincialBase =
                distributed.stream().map(Distributed::provincialBase).reduce(own[1], Quotient::plus);
        boolean federalRequired =
                !dueDates.isEmpty() && !leave(preCarryBack.partI().partITax(), firstBase, THRESHOLD);
        boolean provincialRequired =
                !dueDates.isEmpty() && !leave(preCarryBack.provincial().tax(), provincialBase, PROVINCIAL_THRESHOLD);
        boolean provincialLocked = provincialRequired
                && ProvincialCorporateTaxModel.of(c.province()).requiresFederalInstalmentOption();
        boolean hasFedSecond = facts.secondInstalmentBase() != null;
        boolean hasProvSecond = facts.provincialSecondInstalmentBase() != null;
        boolean fedOpt3Allowed = hasFedSecond && (!provincialLocked || hasProvSecond);
        BigDecimal preRefund = preCarryBack.refundableDividendTax().dividendRefund();

        var fedCandidates = new ArrayList<Candidate>();
        var provCandidates = new ArrayList<Candidate>();
        for (var opt : Option.values()) {
            boolean includeFed = federalRequired && (opt != Option.SECOND_AND_FIRST_INSTALMENT_BASES || fedOpt3Allowed);
            boolean includeProv =
                    provincialRequired && (opt != Option.SECOND_AND_FIRST_INSTALMENT_BASES || hasProvSecond);
            if (!includeFed && !includeProv) {
                continue;
            }
            var fedPayDates = new ArrayList<LocalDate>();
            var fedAmts = new ArrayList<BigDecimal>();
            BigDecimal fedSum = BigDecimal.ZERO;
            var provPayDates = new ArrayList<LocalDate>();
            var provAmts = new ArrayList<BigDecimal>();
            BigDecimal provSum = BigDecimal.ZERO;
            for (int i = 0; i < dueDates.size(); i++) {
                LocalDate d = dueDates.get(i);
                LocalDate payDate = payable(d);
                Quotient federalOn = own[0];
                Quotient provincialOn = own[1];
                BigDecimal federalSecondOn = second[0];
                BigDecimal provincialSecondOn = second[1];
                for (var s : distributed) {
                    if (s.day().isBefore(d)) {
                        federalOn = federalOn.plus(s.federalBase());
                        provincialOn = provincialOn.plus(s.provincialBase());
                        federalSecondOn = federalSecondOn.add(s.federalSecondBase());
                        provincialSecondOn = provincialSecondOn.add(s.provincialSecondBase());
                    }
                }
                if (includeFed) {
                    Quotient fedDue = due(
                            opt, preCarryBack.partI().partITax(), federalOn, federalSecondOn, periods, first, rest, i);
                    BigDecimal fedAmt = nil(fedDue.plus(Quotient.of(preRefund.negate(), periods)))
                            .atTheCent();
                    if (fedAmt.signum() > 0) {
                        fedPayDates.add(payDate);
                        fedAmts.add(fedAmt);
                        fedSum = fedSum.add(fedAmt);
                    }
                }
                if (includeProv) {
                    Quotient provDue = due(
                            opt,
                            preCarryBack.provincial().tax(),
                            provincialOn,
                            provincialSecondOn,
                            periods,
                            first,
                            rest,
                            i);
                    BigDecimal provAmt = provDue.atTheCent();
                    if (provAmt.signum() > 0) {
                        provPayDates.add(payDate);
                        provAmts.add(provAmt);
                        provSum = provSum.add(provAmt);
                    }
                }
            }
            if (includeFed) {
                fedCandidates.add(new Candidate(opt, fedPayDates, fedAmts, fedSum));
            }
            if (includeProv) {
                provCandidates.add(new Candidate(opt, provPayDates, provAmts, provSum));
            }
        }
        Candidate fedChosen = federalRequired
                ? leastCandidate(fedCandidates, provincialLocked ? provCandidates : List.of(), balanceDueDay)
                : null;
        Candidate provChosen = null;
        if (provincialRequired) {
            if (fedChosen != null && provincialLocked) {
                var fedOpt = fedChosen.option();
                provChosen = provCandidates.stream()
                        .filter(cand -> cand.option() == fedOpt)
                        .findFirst()
                        .orElseThrow();
            } else {
                provChosen = leastCandidate(provCandidates, List.of(), balanceDueDay);
            }
        }
        BigDecimal fedDebit = fedChosen == null ? BigDecimal.ZERO : debitInterest(fedChosen, balanceDueDay);
        BigDecimal provDebit = provChosen == null ? BigDecimal.ZERO : debitInterest(provChosen, balanceDueDay);
        BigDecimal fedTotalReq = fedChosen == null ? BigDecimal.ZERO : fedChosen.total();
        BigDecimal provTotalReq = provChosen == null ? BigDecimal.ZERO : provChosen.total();
        BigDecimal combinedReq = fedTotalReq.add(provTotalReq);

        BigDecimal fedCredit = BigDecimal.ZERO;
        BigDecimal provCredit = BigDecimal.ZERO;
        for (var payment : actualPayments) {
            if (payment.date().isAfter(balanceDueDay)) {
                continue;
            }
            LocalDate fromExclusive = payment.date().isBefore(c.taxYearStart()) ? c.taxYearStart() : payment.date();
            BigDecimal fedPart;
            BigDecimal provPart;
            if (!federalRequired && !provincialRequired) {
                continue;
            } else if (!provincialRequired) {
                fedPart = payment.amount();
                provPart = BigDecimal.ZERO;
            } else if (!federalRequired) {
                fedPart = BigDecimal.ZERO;
                provPart = payment.amount();
            } else if (combinedReq.signum() > 0) {
                fedPart = payment.amount()
                        .multiply(fedTotalReq, MathContext.DECIMAL128)
                        .divide(combinedReq, MathContext.DECIMAL128);
                provPart = payment.amount().subtract(fedPart, MathContext.DECIMAL128);
            } else {
                continue;
            }
            if (fedPart.signum() > 0) {
                fedCredit = fedCredit.add(compoundInterest(fedPart, fromExclusive, balanceDueDay));
            }
            if (provPart.signum() > 0) {
                provCredit = provCredit.add(compoundInterest(provPart, fromExclusive, balanceDueDay));
            }
        }
        var fedRef = CorporateReferenceData.federalPayments();
        var onRef = CorporateReferenceData.ontarioPayments();
        BigDecimal fedNoInst = fedDebit.setScale(2, RoundingMode.HALF_UP);
        BigDecimal fedInt = fedDebit.subtract(fedCredit).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal fedPen = penalty(
                fedInt,
                fedNoInst,
                fedRef.penaltyRate(),
                fedRef.penaltyThreshold(),
                fedRef.penaltyNoInstalmentInterestShare());
        BigDecimal provNoInst = provDebit.setScale(2, RoundingMode.HALF_UP);
        BigDecimal provInt = provDebit.subtract(provCredit).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal provPen = penalty(
                provInt,
                provNoInst,
                onRef.penaltyRate(),
                onRef.penaltyThreshold(),
                onRef.penaltyNoInstalmentInterestShare());
        BigDecimal totalInt = fedInt.add(provInt);
        BigDecimal totalPen = fedPen.add(provPen);
        return Charges.builder()
                .federalInterest(fedInt)
                .provincialInterest(provInt)
                .totalInterest(totalInt)
                .federalPenalty(fedPen)
                .provincialPenalty(provPen)
                .totalPenalty(totalPen)
                .total(totalInt.add(totalPen))
                .federalNoInstalmentInterest(fedNoInst)
                .provincialNoInstalmentInterest(provNoInst)
                .federalInterestOption(fedChosen == null ? null : fedChosen.option())
                .provincialInterestOption(provChosen == null ? null : provChosen.option())
                .build();
    }

    private static @Nullable Candidate leastCandidate(
            List<Candidate> candidates, List<Candidate> tiedProvincial, LocalDate balanceDueDay) {
        Candidate best = null;
        BigDecimal bestDebit = BigDecimal.ZERO;
        for (var cand : candidates) {
            BigDecimal debit = debitInterest(cand, balanceDueDay);
            if (best == null || betterCandidate(cand, debit, best, bestDebit, tiedProvincial, balanceDueDay)) {
                best = cand;
                bestDebit = debit;
            }
        }
        return best;
    }

    private static boolean betterCandidate(
            Candidate cand,
            BigDecimal candDebit,
            Candidate best,
            BigDecimal bestDebit,
            List<Candidate> tiedProvincial,
            LocalDate balanceDueDay) {
        int cmpTotal = cand.total().compareTo(best.total());
        if (cmpTotal != 0) {
            return cmpTotal < 0;
        }
        int cmpDebit = candDebit.compareTo(bestDebit);
        if (cmpDebit != 0) {
            return cmpDebit < 0;
        }
        if (tiedProvincial.isEmpty()) {
            return false;
        }
        var pCand = tiedProvincial.stream()
                .filter(p -> p.option() == cand.option())
                .findFirst()
                .orElse(null);
        var pBest = tiedProvincial.stream()
                .filter(p -> p.option() == best.option())
                .findFirst()
                .orElse(null);
        if (pCand == null || pBest == null) {
            return false;
        }
        int cmpProvTotal = pCand.total().compareTo(pBest.total());
        if (cmpProvTotal != 0) {
            return cmpProvTotal < 0;
        }
        return debitInterest(pCand, balanceDueDay).compareTo(debitInterest(pBest, balanceDueDay)) < 0;
    }

    private static BigDecimal debitInterest(Candidate candidate, LocalDate balanceDueDay) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < candidate.payDates().size(); i++) {
            sum = sum.add(compoundInterest(
                    candidate.amounts().get(i), candidate.payDates().get(i), balanceDueDay));
        }
        return sum;
    }

    private static BigDecimal compoundInterest(BigDecimal principal, LocalDate fromExclusive, LocalDate toInclusive) {
        if (principal.signum() <= 0 || !fromExclusive.isBefore(toInclusive)) {
            return BigDecimal.ZERO;
        }
        var rates = CorporateReferenceData.prescribedRates();
        BigDecimal addition = CorporateReferenceData.federalPayments().arrearsRateAddition();
        LocalDate cursor = fromExclusive.plusDays(1);
        BigDecimal factor = BigDecimal.ONE;
        while (!cursor.isAfter(toInclusive)) {
            var entry = requireNonNull(rates.floorEntry(cursor));
            var nextKey = rates.higherKey(cursor);
            LocalDate spanEnd =
                    nextKey != null && nextKey.minusDays(1).isBefore(toInclusive) ? nextKey.minusDays(1) : toInclusive;
            LocalDate yearEnd = LocalDate.of(cursor.getYear(), 12, 31);
            LocalDate segEnd = yearEnd.isBefore(spanEnd) ? yearEnd : spanEnd;
            int days = (int) ChronoUnit.DAYS.between(cursor, segEnd) + 1;
            BigDecimal annualRate = entry.getValue().add(addition);
            BigDecimal dailyRate = annualRate.divide(BigDecimal.valueOf(cursor.lengthOfYear()), MathContext.DECIMAL128);
            BigDecimal segFactor = BigDecimal.ONE.add(dailyRate).pow(days, MathContext.DECIMAL128);
            factor = factor.multiply(segFactor, MathContext.DECIMAL128);
            cursor = segEnd.plusDays(1);
        }
        return principal.multiply(factor.subtract(BigDecimal.ONE, MathContext.DECIMAL128), MathContext.DECIMAL128);
    }

    private static BigDecimal penalty(
            BigDecimal interest,
            BigDecimal noInstalmentInterest,
            BigDecimal rate,
            BigDecimal threshold,
            BigDecimal share) {
        if (interest.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal base = threshold.max(noInstalmentInterest.multiply(share).setScale(2, RoundingMode.HALF_UP));
        return interest.subtract(base).max(BigDecimal.ZERO).multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * The instalment the subparagraph sets on this date, before s. 157(3)'s refund: (i) the estimate's 1/12 (1/4); (ii)
     * the first base's; (iii) the second base's for the first two months (the first period), then 1/10 (1/3) of "the
     * amount remaining after deducting" those from the first base, nil at least. Reading: a year of fewer months pays
     * (iii)'s 1/10 for each month it has, as the words give it.
     *
     * <p>Reading: the bases are the date's (Reg. 5301(6)(a), (b) add a subsidiary's to the parent's bases "for its
     * taxation year that includes the particular time", and (7) sets back only "the amount of an instalment ... deemed
     * under subsection 161(4.1) ... to have been liable to pay before the particular time"), and what (iii) deducts from
     * a later month's first base is "the amount computed pursuant to this subparagraph in respect of the first two
     * months": 1/12 "of its second instalment base for the year" for each, so computed again on the year's second base
     * as (6)(b) has it, not what the first two months paid. Ontario's (1.1) para. 1 iii, "the amount payable on or
     * before the last day of the first period", is that paragraph's "one-quarter of its second instalment base for the
     * year", read the same way.
     *
     * @param index the date's place in the year, from 0
     */
    private static Quotient due(
            Option option,
            @Nullable BigDecimal estimate,
            Quotient firstBase,
            BigDecimal secondBase,
            BigDecimal periods,
            int first,
            BigDecimal rest,
            int index) {
        return switch (option) {
            case ESTIMATED_TAX -> Quotient.of(requireNonNull(estimate), periods);
            case FIRST_INSTALMENT_BASE ->
                new Quotient(firstBase.numerator(), firstBase.denominator().multiply(periods));
            case SECOND_AND_FIRST_INSTALMENT_BASES -> {
                if (index < first) {
                    yield Quotient.of(secondBase, periods);
                }
                // (firstBase − secondBase × first / periods) / rest, nil at least.
                yield nil(new Quotient(
                        firstBase
                                .numerator()
                                .multiply(periods)
                                .subtract(secondBase
                                        .multiply(BigDecimal.valueOf(first))
                                        .multiply(firstBase.denominator())),
                        firstBase.denominator().multiply(periods).multiply(rest)));
            }
        };
    }

    private static Quotient nil(Quotient q) {
        return q.signum() < 0 ? Quotient.of(BigDecimal.ZERO) : q;
    }

    /**
     * Reg. 5301(1): last year's tax "multiplied by the ratio that 365 is of the number of days in that preceding year".
     */
    public static BigDecimal firstInstalmentBase(CorporateTaxCase c, BigDecimal taxLastYear) {
        return exactFirstInstalmentBase(c, taxLastYear).decimal();
    }

    private static Quotient exactFirstInstalmentBase(CorporateTaxCase c, BigDecimal taxLastYear) {
        return prorated(taxLastYear, lastYearStart(c), c.taxYearStart().minusDays(1));
    }

    /**
     * Reg. 5301(3): last year of fewer than 183 days, the greater of (1)'s base and the longer year's tax over its own
     * days; (1)'s alone where it has none.
     */
    static Quotient firstInstalmentBase(
            CorporateTaxCase c, BigDecimal taxLastYear, Function<LongerYear, BigDecimal> taxOf) {
        Quotient base = exactFirstInstalmentBase(c, taxLastYear);
        var longer = c.payments().longerYear();
        if (longer == null
                || CorporateTaxLaw.days(lastYearStart(c), c.taxYearStart().minusDays(1)) >= SHORT_YEAR_DAYS) {
            return base;
        }
        Quotient longerBase = prorated(taxOf.apply(longer), longer.start(), longer.end());
        return longerBase.compareTo(base) > 0 ? longerBase : base;
    }

    private static Quotient prorated(BigDecimal tax, LocalDate start, LocalDate end) {
        return Quotient.of(
                tax.multiply(CorporateTaxLaw.DAYS_IN_YEAR), BigDecimal.valueOf(CorporateTaxLaw.days(start, end)));
    }

    /**
     * The first day of the year before, which ends the day before this one starts (s. 249(1)): the case's, else a full
     * year's. Reading: a full year is "twelve consecutive months" (Interpretation Act s. 37(1)), a month "a calendar
     * month" (s. 35(1)), so one ending on a month's last day is that month and the eleven before it (one ending
     * February 28, 2029 from March 1, 2028, 365 days, not February 29), and one ending on another day starts the day
     * after the same day of the month a year before.
     */
    public static LocalDate lastYearStart(CorporateTaxCase c) {
        LocalDate given = c.payments().lastYearStart();
        if (given != null) {
            return given;
        }
        LocalDate lastYearEnd = c.taxYearStart().minusDays(1);
        LocalDate before = null;
        for (LocalDate end : c.payments().taxationYearEnds()) {
            if (end.isBefore(lastYearEnd)) {
                before = end;
            }
        }
        return before != null ? before.plusDays(1) : fullYearBefore(c.taxYearStart());
    }

    /** The first day of the full year ending the day before {@code start} (lastYearStart's reading). */
    public static LocalDate fullYearBefore(LocalDate start) {
        LocalDate end = start.minusDays(1);
        return end.getDayOfMonth() == end.lengthOfMonth()
                ? YearMonth.from(end).minusMonths(11).atDay(1)
                : end.minusYears(1).plusDays(1);
    }

    /**
     * Next year's opening: this year's first day, and, where this year has fewer than 183 days, the year next year's
     * Reg. 5301(3)(b) reads, the last before this one of more than 182: last year where it has more than 182, else
     * last year's own longer year; none where this year is longer, (3) not reading it. As the comparison writes them:
     * dates ISO, the year "start end federal provincial".
     */
    public static Map<String, String> nextOpening(CorporateTaxCase c) {
        var facts = c.payments();
        LongerYear longer = null;
        if (CorporateTaxLaw.days(c.taxYearStart(), c.taxYearEnd()) < SHORT_YEAR_DAYS) {
            LocalDate lastYearStart = lastYearStart(c);
            LocalDate lastYearEnd = c.taxYearStart().minusDays(1);
            longer = CorporateTaxLaw.days(lastYearStart, lastYearEnd) >= SHORT_YEAR_DAYS
                    ? new LongerYear(
                            lastYearStart, lastYearEnd, facts.federalTaxLastYear(), facts.provincialTaxLastYear())
                    : facts.longerYear();
        }
        var figures = new LinkedHashMap<String, String>();
        figures.put("OPENING.TAX_YEAR_START", c.taxYearStart().toString());
        figures.put(
                "OPENING.LAST_YEAR_OF_MORE_THAN_182_DAYS",
                longer == null
                        ? "none"
                        : longer.start() + " " + longer.end() + " " + Amounts.cents(longer.federalTax()) + " "
                                + Amounts.cents(longer.provincialTax()));
        return figures;
    }

    /**
     * What next year's opening owes from this year, as the comparison writes them: {@code taxOwing}, the T2's balance
     * (A minus B), and {@code partIIITaxOwing}, the year's Part III tax (s. 184(2)), apart from it.
     */
    public static Map<String, String> nextOpeningOwing(T2 t2, Lines lines) {
        var figures = new LinkedHashMap<String, String>();
        figures.put("OPENING.TAX_OWING", lines.balance() == null ? Lines.UNKNOWN : Amounts.cents(lines.balance()));
        figures.put("OPENING.PART_III_TAX_OWING", Amounts.cents(t2.schedule89().partIIITax()));
        return figures;
    }

    /**
     * Reg. 5301(6)(c)'s part of the subsidiary's base: its complete months in the parent's last year (lastYearStart)
     * over 12. Reading: the months run from the year's first day, each ending the day before the same-numbered day
     * (monthsEnd; Interpretation Act s. 35(1)'s calendar month is set against a lunar month, not where it starts, s.
     * 28), and the distribution is at the end of its day, so a month ending that day is complete.
     */
    static Quotient woundUpSubsidiary(CorporateTaxCase c, BigDecimal subsidiaryBase) {
        LocalDate distributed = c.payments().subsidiaryDistributed();
        if (distributed == null) {
            return Quotient.of(BigDecimal.ZERO);
        }
        LocalDate start = lastYearStart(c);
        int complete = 0;
        while (!monthsEnd(start, complete + 1).isAfter(distributed)) {
            complete++;
        }
        return Quotient.of(subsidiaryBase.multiply(BigDecimal.valueOf(complete)), MONTHS);
    }

    /** s. 157(2.1) and Ontario's s. 116(5): the year's tax, or the first instalment base, at or below the threshold. */
    private static boolean leave(BigDecimal yearsTax, Quotient base, BigDecimal threshold) {
        return yearsTax.compareTo(threshold) <= 0 || base.compareTo(Quotient.of(threshold)) <= 0;
    }

    /**
     * s. 157(1)(a): "the last day of each month in the year"; s. 157(1.1)(a): the last day of each three-month period
     * in the year, and of a shorter period left at its end. Reading: both count from the year's start, each month or
     * period ending the day before the day with the start's number that many months later, or that month's last day
     * where it has none (Interpretation Act s. 28(c)); a month whose last day is past the year's end is not in it.
     * s. 157(1)(a)(iii)'s 1/12 for "the first two months in the year" and 1/10 for "each of the following months"
     * add up to the base only where a twelve-month year holds twelve months, which months counted from the start
     * give and calendar months don't (thirteen month ends from February 29, eleven whole months from March 16); CRA's
     * T7B-CORP counts them so ("one month ... less a day from the starting day of your tax year").
     */
    public static List<LocalDate> dates(LocalDate start, LocalDate end, Frequency frequency) {
        var dates = new ArrayList<LocalDate>();
        switch (frequency) {
            case MONTHLY -> {
                for (int months = 1; !monthsEnd(start, months).isAfter(end); months++) {
                    dates.add(monthsEnd(start, months));
                }
            }
            case QUARTERLY -> {
                for (int months = 3; ; months += 3) {
                    LocalDate last = monthsEnd(start, months);
                    dates.add(last.isAfter(end) ? end : last);
                    if (!last.isBefore(end)) {
                        break;
                    }
                }
            }
            case NONE -> {}
        }
        return dates;
    }

    /**
     * The last day of the {@code months} months from {@code start}: the day before the day with the start's number in
     * the month that many months on, or, where that month has no such day, its last day (Interpretation Act s. 28(c)),
     * so that twelve months from February 29 end on February 28, as the year does.
     */
    public static LocalDate monthsEnd(LocalDate start, int months) {
        LocalDate later = start.plusMonths(months);
        return later.getDayOfMonth() == start.getDayOfMonth() ? later.minusDays(1) : later;
    }

    /**
     * The day a payment due on {@code day} may be made: the next that isn't a holiday (Interpretation Act s. 26).
     * The Act's holidays (s. 35(1)) as the model has them: Sundays; New Year's Day; Good Friday and Easter Monday;
     * Victoria Day, the Sovereign's birthday as proclaimed; Canada Day (July 2 when July 1 is a Sunday, Holidays Act s.
     * 2); Labour Day; September 30; Thanksgiving, proclaimed for October's second Monday; Remembrance Day; Christmas Day.
     * A province's non-juridical days (its paragraph (a)) aren't stored.
     */
    public static LocalDate payable(LocalDate day) {
        LocalDate d = day;
        while (holiday(d)) {
            d = d.plusDays(1);
        }
        return d;
    }

    public static boolean holiday(LocalDate d) {
        return CorporateReferenceData.isFederalHoliday(d);
    }

    /**
     * s. 157(1.2): (a) and (b) each for this year or the one before, the associates' added in a year it's associated
     * ((1.3)(b), (1.4)(b)); (c) an amount deducted under s. 125 this year or the one before. Associated last year, its
     * associates then are taken to be this year's.
     */
    private static @Nullable Boolean smallCcpc(CorporateTaxCase c, T2 t2, @Nullable Associates associates) {
        var facts = c.payments();
        boolean deduction = t2.smallBusinessDeduction().smallBusinessDeduction().signum() > 0
                || facts.smallBusinessDeductionLastYear();
        if (!deduction) {
            return false;
        }
        boolean associatedLastYear = c.association().associatedLastYear();
        BigDecimal incomeLastYear = facts.taxableIncomeLastYear();
        if (!facts.precedingYear()) {
            // A first year: (a) to (c) on this year's figures alone, "or for the preceding taxation year" none.
            return within(
                            total(t2.taxableIncome().taxableIncome(), associates, Associates::taxableIncome),
                            SMALL_CCPC_TAXABLE_INCOME)
                    && within(
                            total(
                                    t2.schedule33().taxableCapitalEmployedInCanada(),
                                    associates,
                                    Associates::taxableCapital),
                            SMALL_CCPC_TAXABLE_CAPITAL);
        }
        Boolean income = eitherWithin(
                total(t2.taxableIncome().taxableIncome(), associates, Associates::taxableIncome),
                incomeLastYear == null
                        ? null
                        : lastYear(incomeLastYear, associatedLastYear, associates, Associates::taxableIncomeLastYear),
                SMALL_CCPC_TAXABLE_INCOME);
        BigDecimal capitalLastYear = lastYear(
                c.association().taxableCapitalLastYear(),
                associatedLastYear,
                associates,
                Associates::taxableCapitalLastYear);
        Boolean capital = eitherWithin(
                total(t2.schedule33().taxableCapitalEmployedInCanada(), associates, Associates::taxableCapital),
                capitalLastYear,
                SMALL_CCPC_TAXABLE_CAPITAL);
        return income && capital;
    }

    /**
     * s. 248(1) "balance-due day" (d): three months after the year's end where (A) an amount was deducted under s. 125
     * this year or last and (C) last year's taxable income, its own (I) or with this year's associates' (II), is no more
     * than last year's business limit, its own or theirs together; two months otherwise. (II) totals each one's "for
     * their last taxation years that ended in the last calendar year", so one with no such year (incorporated this
     * year) adds nil; (I) asks its own "preceding taxation year", which one with none can't meet. A figure (C) needs
     * that isn't shown, its own or an associate's, can't meet it either, as s. 157(1.2)'s years (smallCcpc). A month
     * is counted as the Interpretation Act's s. 28 has it: from December 31, February's last day.
     */
    static LocalDate balanceDueDay(CorporateTaxCase c, T2 t2, @Nullable Associates associates) {
        var facts = c.payments();
        LocalDate end = c.taxYearEnd();
        boolean deducted = t2.smallBusinessDeduction().smallBusinessDeduction().signum() > 0
                || facts.smallBusinessDeductionLastYear();
        BigDecimal income = facts.taxableIncomeLastYear();
        BigDecimal limit = facts.businessLimitLastYear();
        if (associates != null && facts.noTaxationYearEndedLastCalendarYear()) {
            income = BigDecimal.ZERO;
            limit = BigDecimal.ZERO;
        }
        income = facts.deemedTaxableIncomeLastYear(income);
        limit = facts.deemedBusinessLimitLastYear(limit);
        if (!deducted || income == null || limit == null) {
            return end.plusMonths(BALANCE_DUE_MONTHS);
        }
        if (associates != null) {
            BigDecimal theirIncome = associates.taxableIncomeLastCalendarYear();
            BigDecimal theirLimits = associates.businessLimitsLastCalendarYear();
            if (theirIncome == null || theirLimits == null) {
                return end.plusMonths(BALANCE_DUE_MONTHS);
            }
            income = income.add(theirIncome);
            limit = limit.add(theirLimits);
        }
        return income.compareTo(limit) <= 0
                ? end.plusMonths(SMALL_CCPC_BALANCE_DUE_MONTHS)
                : end.plusMonths(BALANCE_DUE_MONTHS);
    }

    /**
     * Last year's balance-due day, s. 248(1) "balance-due day" (d) read with last year as the "current year": three
     * months after it ended where (A) an amount was deducted under s. 125 for it or for the year before, and (C) the
     * year before's taxable income was no more than its business limit; two months otherwise, or where the year
     * before's figures aren't shown.
     */
    public static LocalDate lastYearsBalanceDueDay(LocalDate lastYearEnd, Facts facts) {
        var before = facts.yearBeforeLast();
        if (before == null) {
            return lastYearEnd.plusMonths(BALANCE_DUE_MONTHS);
        }
        boolean deducted = facts.smallBusinessDeductionLastYear() || before.smallBusinessDeductionClaimed();
        return deducted && before.taxableIncome().compareTo(before.businessLimit()) <= 0
                ? lastYearEnd.plusMonths(SMALL_CCPC_BALANCE_DUE_MONTHS)
                : lastYearEnd.plusMonths(BALANCE_DUE_MONTHS);
    }

    private static @Nullable BigDecimal total(
            BigDecimal own,
            @Nullable Associates associates,
            java.util.function.Function<Associates, @Nullable BigDecimal> theirs) {
        if (associates == null) {
            return own;
        }
        BigDecimal t = theirs.apply(associates);
        return t == null ? null : own.add(t);
    }

    /**
     * Last year's own, or with last year's associates (s. 157(1.3)(b), (1.4)(b): "a corporation with which it is
     * associated in the particular taxation year"), taken to be this year's that the request holds; associated last
     * year with none of them in the request, its own: the request names no other.
     */
    private static @Nullable BigDecimal lastYear(
            BigDecimal own,
            boolean associatedLastYear,
            @Nullable Associates associates,
            java.util.function.Function<Associates, @Nullable BigDecimal> theirs) {
        if (!associatedLastYear || associates == null) {
            return own;
        }
        return total(own, associates, theirs);
    }

    /**
     * s. 157(1.2)(a), (b): within the limit "for the taxation year, or for the preceding taxation year". A year whose
     * figure isn't shown (no preceding year on the return) can't meet it, so the other decides.
     */
    private static boolean within(@Nullable BigDecimal amount, BigDecimal limit) {
        return amount != null && amount.compareTo(limit) <= 0;
    }

    private static Boolean eitherWithin(
            @Nullable BigDecimal thisYear, @Nullable BigDecimal lastYear, BigDecimal limit) {
        return (thisYear != null && thisYear.compareTo(limit) <= 0)
                || (lastYear != null && lastYear.compareTo(limit) <= 0);
    }
}
