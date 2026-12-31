package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.ByYear;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * When a tax year's tax is paid (s. 157): instalments, as the corporation chooses or else monthly, or quarterly for a
 * small CCPC (s. 157(1.2): the small business deduction claimed this year or last, and the group's taxable income and
 * taxable capital each within its limit this year or last), of last year's tax (option 2, s. 157(1)(a)(ii),
 * (1.1)(a)(ii)): on the last day of each month in the year, or of each three-month period from its start, each 1/12
 * (1/4) of the first instalment base less 1/12 (1/4) of the year's dividend refund (s. 157(3)(b), (3.1)(b)). Federal
 * tax needs none where the year's tax or the first instalment base is $3,000 or less (s. 157(2.1)), provincial tax none
 * within the province's own threshold ({@link ProvincialCorporateTax#instalmentThreshold}). The balance is due two
 * months after year end, three for a CCPC that claimed the small business deduction this year or last and whose taxable
 * income last year was within its business limit (each member's own, together, for associated corporations: ITA s.
 * 248(1) "balance-due day" (d)(i)).
 */
@RequiredArgsConstructor
final class CorporateInstalments {

    private static final int MONTHS = 12;
    /** s. 157(1)(a)(iii): "each of the first two months in the year". */
    private static final int SECOND_BASE_PERIODS = 2;

    private static final int QUARTERS = 4;
    private static final int DAYS_IN_A_YEAR = 365;

    private final ByYear<CorporateTaxTables> tablesByYear;
    private final ByProvince<ProvincialCorporateTax> provinces;
    /** A corporation's instalment and balance-due days are federal time limits (Interpretation Act s. 26). */
    private final TimeLimits timeLimits;

    @Builder(toBuilder = true)
    record PaymentInputs(
            Year year,
            CorporateTaxYear corporation,
            CorporateTax tax,
            AssociatedGroup group,

            @SharedMutable("transient read-once parameter record")
            List<Distributed> distributed,

            PrescribedRates prescribedRates,
            @Nullable YearsTax beforeFutureTaxConsequences) {
        PaymentInputs {
            requireNonNull(year);
            requireNonNull(corporation);
            requireNonNull(tax);
            requireNonNull(group);
            requireNonNull(distributed);
            requireNonNull(prescribedRates);
        }
    }

    InstalmentSchedule payments(PaymentInputs inputs) {
        Year year = inputs.year();
        var c = inputs.corporation();
        var tax = inputs.tax();
        var group = inputs.group();
        var distributed = inputs.distributed();
        var prescribedRates = inputs.prescribedRates();
        var beforeFutureTaxConsequences = inputs.beforeFutureTaxConsequences();
        var rules = tablesByYear.forYear(year).payments();
        // s. 157(1.2)(c), s. 248(1) "balance-due day" (d)(i)(A): "an amount is deducted under section 125", line 430.
        boolean smallBusiness = tax.federal().smallBusinessDeduction().isPositive()
                || c.getOpening().isSmallBusinessDeductionClaimed();
        boolean qualifies = smallBusiness && group.smallCcpc();
        var frequency = c.findInstalments()
                .orElseThrow(() -> new IllegalStateException("The instalment frequency is an election: " + c.getId()));
        var taxYear = c.taxYear(year);
        var own = YearsTax.builder()
                .dividendRefund(tax.dividendRefund().total())
                .federalTax(tax.federal().total())
                .provincialTax(tax.provincial().total())
                .build();
        // ITA s. 157(2.1)(a) and the province's Act: the instalment threshold reads the year's taxes determined before
        // taking into consideration specified future tax consequences (loss carry-backs).
        var instalmentsOwn = beforeFutureTaxConsequences == null
                ? own
                : own.toBuilder()
                        .federalTax(beforeFutureTaxConsequences.federalTax())
                        .provincialTax(beforeFutureTaxConsequences.provincialTax())
                        .build();
        var instalments = instalments(InstalmentInputs.builder()
                .year(year)
                .taxYear(taxYear)
                .province(c.getProvince())
                .frequency(frequency)
                .option(Option.of(c))
                .opening(c.getOpening())
                .own(instalmentsOwn)
                .distributed(distributed)
                .build());
        int months = smallBusiness && group.withinLastYearsLimit()
                ? rules.getBalanceDue().getSmallCcpcMonthsAfterYearEnd()
                : rules.getBalanceDue().getMonthsAfterYearEnd();
        DueDay balanceDue = timeLimits.dueDay(taxYear.monthsAfterEnd(months), Jurisdiction.FEDERAL);
        Money paid = instalments.paid();
        InstalmentCharges charges = null;
        if (c.findActualInstalments().isPresent()) {
            var actualPayments = c.findActualInstalments().get().getPayments();
            paid = Money.sum(
                    actualPayments.stream().map(InstalmentPayment::getAmount).toList());
            var interestOwn = beforeFutureTaxConsequences != null ? beforeFutureTaxConsequences : own;
            charges = charges(ChargeInputs.builder()
                    .taxYear(taxYear)
                    .balanceDueDay(balanceDue.dueDate())
                    .corporation(c)
                    .qualifies(qualifies)
                    .own(interestOwn)
                    .distributed(distributed)
                    .federalRules(rules.getInstalments())
                    .prescribedRates(prescribedRates)
                    .build());
        }
        return InstalmentSchedule.builder()
                .frequency(frequency)
                .qualifiesForQuarterly(qualifies)
                .federalBase(instalments.federalBase())
                .provincialBase(instalments.provincialBase())
                .secondFederalBase(instalments.secondFederalBase())
                .secondProvincialBase(instalments.secondProvincialBase())
                .instalments(instalments.instalments())
                .balanceDue(balanceDue)
                .dividendRefund(tax.dividendRefund().total())
                .instalmentsPaid(paid)
                .totalCredits(tax.dividendRefund().total().plus(paid))
                // The T2's balance: line 770 less line 890 (784 and 840); the Part III tax is on none of its lines.
                .balance(tax.totalTax().minus(tax.dividendRefund().total()).minus(paid))
                .lastYearBalance(c.getOpening().lastYearBalance())
                .lastYearBalanceDue(instalments.lastYearBalanceDue())
                .federalInstalmentsRequired(instalments.federalRequired())
                .provincialInstalmentsRequired(instalments.provincialRequired())
                .charges(charges)
                .build();
    }

    @Builder(toBuilder = true)
    private record ChargeInputs(
            TaxYear taxYear,
            LocalDate balanceDueDay,
            CorporateTaxYear corporation,
            boolean qualifies,
            YearsTax own,

            @SharedMutable("transient read-once parameter record")
            List<Distributed> distributed,

            CorporateTaxTables.Instalments federalRules,
            PrescribedRates prescribedRates) {
        ChargeInputs {
            requireNonNull(taxYear);
            requireNonNull(balanceDueDay);
            requireNonNull(corporation);
            requireNonNull(own);
            requireNonNull(distributed);
            requireNonNull(federalRules);
            requireNonNull(prescribedRates);
        }
    }

    private InstalmentCharges charges(ChargeInputs inputs) {
        var taxYear = inputs.taxYear();
        var balanceDueDay = inputs.balanceDueDay();
        var c = inputs.corporation();
        boolean qualifies = inputs.qualifies();
        var own = inputs.own();
        var distributed = inputs.distributed();
        var federalRules = inputs.federalRules();
        var prescribedRates = inputs.prescribedRates();
        var province = c.getProvince();
        var opening = c.getOpening();
        var actualPayments =
                c.findActualInstalments().map(ActualInstalments::getPayments).orElse(List.of());
        // Under s. 157(1)/(1.1), a corporation that does not qualify for quarterly (or elected NONE while over the
        // threshold) is still required to pay monthly instalments for s. 161(2) and s. 163.1.
        boolean quarterly = c.findInstalments()
                        .filter(f -> f == InstalmentFrequency.QUARTERLY)
                        .isPresent()
                && qualifies;
        int periods = quarterly ? QUARTERS : MONTHS;
        var days = days(taxYear, quarterly);
        var yearBases = bases(taxYear, province, province, opening, distributed);
        var provincial = provinces.get(province);
        boolean federalRequired =
                !days.isEmpty() && !leave(own.federalTax(), yearBases.federal(), federalRules.getThreshold());
        boolean provincialRequired = !days.isEmpty()
                && !leave(own.provincialTax(), yearBases.provincial(), provincial.instalmentThreshold());
        boolean hasFederalSecond = opening.findSecondInstalmentBase().isPresent();
        boolean hasProvincialSecond =
                opening.findProvincialSecondInstalmentBase().isPresent();
        boolean federalOption3Allowed = hasFederalSecond
                && (!provincialRequired || !provincial.requiresFederalInstalmentOption() || hasProvincialSecond);

        var federalCandidates = new ArrayList<CorporateInstalmentInterest.Candidate>();
        var provincialCandidates = new ArrayList<CorporateInstalmentInterest.Candidate>();
        for (var opt : InstalmentOption.values()) {
            boolean includeFed = federalRequired
                    && (opt != InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES || federalOption3Allowed);
            boolean includeProv = provincialRequired
                    && (opt != InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES || hasProvincialSecond);
            if (!includeFed && !includeProv) {
                continue;
            }
            var option = Option.builder()
                    .federalOption(opt)
                    .federalEstimate(own.federalTax())
                    .provincialOption(opt)
                    .provincialEstimate(own.provincialTax())
                    .build();
            var fedList = new ArrayList<Instalment>();
            var provList = new ArrayList<Instalment>();
            Money fedSum = Money.ZERO;
            Money provSum = Money.ZERO;
            for (int i = 0; i < days.size(); i++) {
                var day = days.get(i);
                var paymentDate = timeLimits.dueOn(day, Jurisdiction.FEDERAL);
                var on = distributed.isEmpty()
                        ? yearBases
                        : bases(taxYear, province, province, opening, distributed, day);
                if (includeFed) {
                    Money fedAmt = option.federal(on, i, periods)
                            .minus(own.dividendRefund().toWorking())
                            .atLeastZero()
                            .dividedBy(periods)
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    if (fedAmt.isPositive()) {
                        fedList.add(Instalment.builder()
                                .dueDate(day)
                                .paymentDate(paymentDate)
                                .amount(fedAmt)
                                .build());
                        fedSum = fedSum.plus(fedAmt);
                    }
                }
                if (includeProv) {
                    Money provAmt = option.provincial(on, i, periods)
                            .dividedBy(periods)
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    if (provAmt.isPositive()) {
                        provList.add(Instalment.builder()
                                .dueDate(day)
                                .paymentDate(paymentDate)
                                .amount(provAmt)
                                .build());
                        provSum = provSum.plus(provAmt);
                    }
                }
            }
            if (includeFed) {
                federalCandidates.add(CorporateInstalmentInterest.Candidate.builder()
                        .option(opt)
                        .instalments(fedList)
                        .total(fedSum)
                        .build());
            }
            if (includeProv) {
                provincialCandidates.add(CorporateInstalmentInterest.Candidate.builder()
                        .option(opt)
                        .instalments(provList)
                        .total(provSum)
                        .build());
            }
        }
        return CorporateInstalmentInterest.calculate(CorporateInstalmentInterest.Input.builder()
                .taxYear(taxYear)
                .balanceDueDay(balanceDueDay)
                .rates(prescribedRates)
                .arrearsRateAddition(federalRules.getArrearsRateAddition())
                .federalPenaltyRules(federalRules.getPenalty())
                .provincial(provincial)
                .federalRequired(federalRequired)
                .provincialRequired(provincialRequired)
                .federalCandidates(federalCandidates)
                .provincialCandidates(provincialCandidates)
                .actualPayments(actualPayments)
                .build());
    }

    /**
     * The year's own figures its instalments read: its dividend refund (s. 157(3)(b), (3.1)(b)) and its tax, against
     * the $3,000 (s. 157(2.1)(a)). Before the year's tax is worked out (a projection's estimate), last year's refund
     * stands in for its own and its tax isn't tested.
     */
    @Builder(toBuilder = true)
    record YearsTax(
            Money dividendRefund,
            @Nullable Money federalTax,
            @Nullable Money provincialTax) {

        YearsTax {
            requireNonNull(dividendRefund);
        }

        static YearsTax estimated(Opening opening) {
            return builder().dividendRefund(opening.getDividendRefund()).build();
        }
    }

    /**
     * Last year's (s. 248(1) "balance-due day" (d)(i), last year the "current year"), last year ending the day before
     * this one starts (s. 249(1)): the day the opening gives, else three months after its end where (A) it or the year
     * before claimed the small business deduction and (C) the year before's taxable income was within that year's
     * business limit, else two; two where the year before's figures aren't given. (B), a CCPC throughout, holds of
     * every corporation the request takes (docs/model/README.md, Scope). With the day it may be paid, past a holiday.
     */
    private DueDay lastYearBalanceDue(TaxYear taxYear, Opening opening, CorporateTaxTables.Payments rules) {
        var given = opening.findTaxOwingDue();
        if (given.isPresent()) {
            return timeLimits.dueDay(given.get(), Jurisdiction.FEDERAL);
        }
        boolean within = opening.findYearBeforeLast()
                .filter(before -> opening.isSmallBusinessDeductionClaimed() || before.isSmallBusinessDeductionClaimed())
                .filter(before -> before.getTaxableIncome().compareTo(before.getBusinessLimit()) <= 0)
                .isPresent();
        int months = within
                ? rules.getBalanceDue().getSmallCcpcMonthsAfterYearEnd()
                : rules.getBalanceDue().getMonthsAfterYearEnd();
        return timeLimits.dueDay(taxYear.start().minusDays(1).plusMonths(months), Jurisdiction.FEDERAL);
    }

    /**
     * A subsidiary's property distributed to the corporation in the year (Income Tax Regulations s. 5301(6)): the day
     * (taken as its end) and the subsidiary's first instalment bases for its year that includes it.
     */
    @Builder(toBuilder = true)
    record Distributed(LocalDate day, Bases bases) {
        Distributed {
            requireNonNull(day);
            requireNonNull(bases);
        }
    }

    /**
     * A corporation's first instalment bases for the year, federal and provincial, and its second (Reg. 5301(2)):
     * last year's first, nil where the opening doesn't give it. A base is no line's: a working figure, made money once
     * in the instalment and written at the cent where the response reports it.
     */
    @Builder(toBuilder = true)
    record Bases(
            WorkingMoney federal, WorkingMoney provincial, WorkingMoney secondFederal, WorkingMoney secondProvincial) {
        Bases {
            requireNonNull(federal);
            requireNonNull(provincial);
            requireNonNull(secondFederal);
            requireNonNull(secondProvincial);
        }
    }

    /**
     * Its first instalment bases for the year: last year's tax (Reg. 5301(1)), with what last year's wound-up
     * subsidiaries add ((6)(c)) and the subsidiaries distributed to it this year ((6)(a)); the provincial one under the
     * Act of the province {@code readBy}, its own or its parent's, which adds the subsidiaries' as it reads (6): a
     * subsidiary's base distributed this year its base under that Act, a wound-up subsidiary's under its own
     * province's.
     */
    Bases bases(TaxYear taxYear, Province readBy, Province province, Opening opening, List<Distributed> distributed) {
        return bases(taxYear, readBy, province, opening, distributed, null);
    }

    /**
     * The bases as an instalment due on {@code due} reads them: (7) leaves out a distribution after that day, and, by
     * convention rather than (7)'s words, one on it, taken at the end of its day, after the instalment was required to
     * be paid (the request gives the day, not the time; CRA's T7B-CORP Appendix 2 reads it so). None: the year's.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)(b)", name = "Second instalment base on a winding-up")
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)(d)", name = "Second instalment base on a winding-up")
    private Bases bases(
            TaxYear taxYear,
            Province readBy,
            Province province,
            Opening opening,
            List<Distributed> distributed,
            @Nullable LocalDate due) {
        var counted = distributed.stream()
                .filter(d -> due == null || d.day().isBefore(due))
                .toList();
        WorkingMoney federal = lastYearsTax(
                        taxYear, opening, opening.getFederalTax(), Opening.LastYearOfMoreThan182Days::getFederalTax)
                .plus(fromWoundUpSubsidiaries(taxYear, opening, Opening.WoundUpSubsidiary::getFirstInstalmentBase))
                .plus(counted.stream().map(d -> d.bases().federal()).collect(WorkingMoney.summing()));
        WorkingMoney provincial = provinces
                .get(readBy)
                .firstInstalmentBase(
                        province,
                        ProvincialCorporateTax.LastYearsTax.builder()
                                .tax(opening.getProvincialTax())
                                .prorated(lastYearsTax(
                                        taxYear,
                                        opening,
                                        opening.getProvincialTax(),
                                        Opening.LastYearOfMoreThan182Days::getProvincialTax))
                                .build(),
                        ProvincialCorporateTax.Subsidiaries.builder()
                                .distributedLastYear(provincialDistributedLastYear(taxYear, opening, province))
                                .distributedThisYear(counted.stream()
                                        .map(d -> d.bases().provincial())
                                        .toList())
                                .build());
        // Reg. 5301(2), (6)(b), (d): opening.secondInstalmentBase is last year's payments.federalBase(), which already
        // includes any subsidiary's first base added last year under (6)(a) (T7B-CORP Appendix 2 Footnote 2).
        WorkingMoney secondFederal = opening.findSecondInstalmentBase()
                .orElse(Money.ZERO)
                .toWorking()
                .plus(counted.stream().map(d -> d.bases().secondFederal()).collect(WorkingMoney.summing()));
        WorkingMoney secondProvincial = provinces
                .get(readBy)
                .secondInstalmentBase(
                        province,
                        opening.findProvincialSecondInstalmentBase().orElse(Money.ZERO),
                        ProvincialCorporateTax.Subsidiaries.builder()
                                .distributedLastYear(provincialDistributedLastYear(taxYear, opening, province))
                                .distributedThisYear(counted.stream()
                                        .map(d -> d.bases().secondProvincial())
                                        .toList())
                                .build());
        return Bases.builder()
                .federal(federal)
                .provincial(provincial)
                .secondFederal(secondFederal)
                .secondProvincial(secondProvincial)
                .build();
    }

    /**
     * Reg. 5301(1): last year's tax "multiplied by the ratio that 365 is of the number of days in that preceding year";
     * under 183 days, the greater of that and the same of its last year of more than 182 days ((3)), where it has one.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(1)", name = "First instalment base")
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(3)", name = "First instalment base, short year")
    private static WorkingMoney lastYearsTax(
            TaxYear taxYear,
            Opening opening,
            Money tax,
            Function<Opening.LastYearOfMoreThan182Days, Money> longerYearsTax) {
        long days = opening.lastYear(taxYear.start()).days();
        WorkingMoney base = toAYear(tax, days);
        if (days > Opening.LastYearOfMoreThan182Days.SHORT_DAYS) {
            return base;
        }
        return opening.findLastYearOfMoreThan182Days()
                .map(longer ->
                        toAYear(longerYearsTax.apply(longer), longer.taxYear().days()))
                .map(base::max)
                .orElse(base);
    }

    private static WorkingMoney toAYear(Money tax, long days) {
        return tax.proRata(BigDecimal.valueOf(DAYS_IN_A_YEAR), BigDecimal.valueOf(days));
    }

    @Builder(toBuilder = true)
    record InstalmentInputs(
            Year year,
            TaxYear taxYear,
            Province province,
            InstalmentFrequency frequency,
            Option option,
            Opening opening,
            YearsTax own,

            @SharedMutable("transient read-once parameter record")
            List<Distributed> distributed) {
        InstalmentInputs {
            requireNonNull(year);
            requireNonNull(taxYear);
            requireNonNull(province);
            requireNonNull(frequency);
            requireNonNull(option);
            requireNonNull(opening);
            requireNonNull(own);
            requireNonNull(distributed);
        }
    }

    CorporateTaxRules.Instalments instalments(InstalmentInputs inputs) {
        Year year = inputs.year();
        var taxYear = inputs.taxYear();
        var province = inputs.province();
        var frequency = inputs.frequency();
        var option = inputs.option();
        var opening = inputs.opening();
        var own = inputs.own();
        var distributed = inputs.distributed();
        boolean quarterly = frequency == InstalmentFrequency.QUARTERLY;
        int periods = quarterly ? QUARTERS : MONTHS;
        var yearBases = bases(taxYear, province, province, opening, distributed);
        boolean federalLeave = leave(
                own.federalTax(),
                yearBases.federal(),
                tablesByYear.forYear(year).payments().getInstalments().getThreshold());
        boolean provincialLeave = leave(
                own.provincialTax(),
                yearBases.provincial(),
                provinces.get(province).instalmentThreshold());
        var days = frequency == InstalmentFrequency.NONE ? List.<LocalDate>of() : days(taxYear, quarterly);
        var instalments = new ArrayList<Instalment>();
        for (int i = 0; i < days.size(); i++) {
            var day = days.get(i);
            var on = distributed.isEmpty() ? yearBases : bases(taxYear, province, province, opening, distributed, day);
            // A year's worth of each, divided once: each Act's instalment its own amount, payable under it (s. 157(1),
            // the province's own), to the cent from its exact amount; the day's instalment their total.
            var federal = federalLeave
                    ? Money.ZERO.toWorking()
                    : option.federal(on, i, periods)
                            .minus(own.dividendRefund().toWorking())
                            .atLeastZero();
            var provincial = provincialLeave ? Money.ZERO.toWorking() : option.provincial(on, i, periods);
            Money instalment = federal.dividedBy(periods)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .plus(provincial.dividedBy(periods).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            if (instalment.isPositive()) {
                instalments.add(Instalment.builder()
                        .dueDate(day)
                        .paymentDate(timeLimits.dueOn(day, Jurisdiction.FEDERAL))
                        .amount(instalment)
                        .build());
            }
        }
        return CorporateTaxRules.Instalments.builder()
                .federalBase(yearBases.federal().toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .provincialBase(yearBases.provincial().toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .secondFederalBase(yearBases.secondFederal().toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .secondProvincialBase(yearBases.secondProvincial().toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .instalments(instalments)
                .lastYearBalanceDue(lastYearBalanceDue(
                        taxYear, opening, tablesByYear.forYear(year).payments()))
                .tables(tablesByYear
                        .used(year)
                        .plus(provinces.get(province).tablesUsed(year))
                        .plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL)))
                .federalRequired(!days.isEmpty() && !federalLeave)
                .provincialRequired(!days.isEmpty() && !provincialLeave)
                .build();
    }

    /**
     * The year's worth an instalment is 1/12 (1/4) of, before the dividend refund (s. 157(3)(b), (3.1)(b)), by s.
     * 157(1)(a)'s (and (1.1)(a)'s) way the corporation chose: option 1 the estimate, option 2 the first base; option 3
     * the second base for the first {@link #SECOND_BASE_PERIODS} months (one quarter), and for each later one what
     * makes it 1/10 (1/3) of the first base less those. The province's by the option its Act's election chose, the
     * same three ways.
     */
    @Builder(toBuilder = true)
    record Option(
            @Nullable InstalmentOption federalOption,
            @Nullable Money federalEstimate,
            @Nullable InstalmentOption provincialOption,
            @Nullable Money provincialEstimate) {

        static final Option FIRST_INSTALMENT_BASE = builder()
                .federalOption(InstalmentOption.FIRST_INSTALMENT_BASE)
                .provincialOption(InstalmentOption.FIRST_INSTALMENT_BASE)
                .build();

        /** Each as the request elects it: none where no instalments are required, so none are worked. */
        static Option of(CorporateTaxYear c) {
            var provincial = c.findProvincialInstalments();
            return builder()
                    .federalOption(c.findInstalmentOption().orElse(null))
                    .federalEstimate(c.findEstimatedTax().orElse(null))
                    .provincialOption(provincial
                            .flatMap(ProvincialInstalments::findInstalmentOption)
                            .orElse(null))
                    .provincialEstimate(provincial
                            .flatMap(ProvincialInstalments::findEstimatedTax)
                            .orElse(null))
                    .build();
        }

        WorkingMoney federal(Bases bases, int period, int periods) {
            return share(federalOption, bases.federal(), bases.secondFederal(), federalEstimate, period, periods);
        }

        WorkingMoney provincial(Bases bases, int period, int periods) {
            return share(
                    provincialOption,
                    bases.provincial(),
                    bases.secondProvincial(),
                    provincialEstimate,
                    period,
                    periods);
        }

        private static WorkingMoney share(
                @Nullable InstalmentOption option,
                WorkingMoney first,
                WorkingMoney second,
                @Nullable Money estimated,
                int period,
                int periods) {
            if (option == null) {
                return WorkingMoney.ZERO;
            }
            int early = periods == MONTHS ? SECOND_BASE_PERIODS : 1;
            return switch (option) {
                case ESTIMATED_TAX -> (estimated == null ? Money.ZERO : estimated).toWorking();
                case FIRST_INSTALMENT_BASE -> first;
                case SECOND_AND_FIRST_INSTALMENT_BASES ->
                    period < early
                            ? second
                            // "The amount remaining after deducting" (a province's Act may say "by which ... exceeds"):
                            // nil where the early payments are more than the first base.
                            : first.minus(second.dividedBy(periods).times(early))
                                    .atLeastZero()
                                    .times(periods)
                                    .dividedBy(periods - early);
            };
        }
    }

    /**
     * Income Tax Regulations s. 5301(6)(c): for the year after the one in which a subsidiary within s. 88(1)
     * distributed all or substantially all of its property to the corporation, the subsidiary's first instalment base
     * for its year then "that the number of complete months that ended at or before the particular time in the taxation
     * year of the parent that includes the particular time is of 12".
     */
    private static WorkingMoney fromWoundUpSubsidiaries(
            TaxYear taxYear, Opening opening, Function<Opening.WoundUpSubsidiary, Money> base) {
        WorkingMoney total = WorkingMoney.ZERO;
        for (var subsidiary : opening.getWoundUpSubsidiaries()) {
            var distributed = subsidiary.findDistributionDate();
            if (distributed.isPresent()) {
                int months = completeMonths(taxYear, opening, distributed.get());
                total = total.plus(
                        base.apply(subsidiary).proRata(BigDecimal.valueOf(months), BigDecimal.valueOf(MONTHS)));
            }
        }
        return total;
    }

    /**
     * Each wound-up subsidiary that distributed in a preceding taxation year (Reg. 5301(6)(c)), with its provincial
     * first instalment base and the complete months of that year before the distribution.
     */
    private static List<ProvincialCorporateTax.DistributedLastYear> provincialDistributedLastYear(
            TaxYear taxYear, Opening opening, Province province) {
        var subsidiaries = new ArrayList<ProvincialCorporateTax.DistributedLastYear>();
        for (var subsidiary : opening.getWoundUpSubsidiaries()) {
            subsidiary
                    .findDistributionDate()
                    .ifPresent(distributed -> subsidiaries.add(ProvincialCorporateTax.DistributedLastYear.builder()
                            .province(subsidiary.findProvince().orElse(province))
                            .base(subsidiary.getProvincialFirstInstalmentBase())
                            .completeMonths(completeMonths(taxYear, opening, distributed))
                            .build()));
        }
        return subsidiaries;
    }

    /**
     * (6)(c)(i)'s "complete months that ended at or before the particular time in the taxation year", counted from last
     * year's first day as the bases take it ({@link Opening#lastYear}), each ending the day before the same-numbered
     * day ({@link #monthsEnd}): the Interpretation Act's months from a given day (s. 28, 37(1)), and s. 157(1)(a)'s
     * months in the same year (docs/model/corporate-tax.md). The distribution at the end of its day, so a month ending
     * that day is complete (a convention: the request gives the day, not the time).
     */
    private static int completeMonths(TaxYear taxYear, Opening opening, LocalDate distributed) {
        LocalDate lastYearStart = opening.lastYear(taxYear.start()).start();
        int months = 0;
        while (months < MONTHS && !monthsEnd(lastYearStart, months + 1).isAfter(distributed)) {
            months++;
        }
        return months;
    }

    /**
     * s. 157(2.1), and the province's own rule at its own threshold: the year's tax (none: not known yet), or the first
     * instalment base, at the threshold or under.
     */
    private static boolean leave(@Nullable Money yearsTax, WorkingMoney base, Money threshold) {
        return (yearsTax != null && yearsTax.compareTo(threshold) <= 0) || base.compareTo(threshold.toWorking()) <= 0;
    }

    /**
     * s. 157(1)(a): the last day of each month in the year, counted from its start, a month whose last day is past the
     * year's end having none; s. 157(1.1)(a): the last day of each three-month period from the year's start, and of a
     * shorter period left at its end (docs/model/corporate-tax.md).
     */
    private static List<LocalDate> days(TaxYear taxYear, boolean quarterly) {
        LocalDate start = taxYear.start();
        LocalDate end = taxYear.end();
        var days = new ArrayList<LocalDate>();
        if (quarterly) {
            for (int months = 3; ; months += 3) {
                LocalDate last = monthsEnd(start, months);
                days.add(last.isAfter(end) ? end : last);
                if (!last.isBefore(end)) {
                    return days;
                }
            }
        }
        for (int months = 1; !monthsEnd(start, months).isAfter(end); months++) {
            days.add(monthsEnd(start, months));
        }
        return days;
    }

    /**
     * The last day of the {@code months} months from {@code start}: the day before the day with the start's number that
     * many months on, or the month's last day where it has no such day (Interpretation Act s. 28(c)), so twelve months
     * from February 29 end on February 28, as the year does (docs/model/corporate-tax.md).
     */
    private static LocalDate monthsEnd(LocalDate start, int months) {
        LocalDate later = start.plusMonths(months);
        return later.getDayOfMonth() == start.getDayOfMonth() ? later.minusDays(1) : later;
    }
}
