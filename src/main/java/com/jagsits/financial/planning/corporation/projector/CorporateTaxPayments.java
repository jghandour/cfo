package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.Instalment;
import com.jagsits.financial.corporate.tax.InstalmentFrequency;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Corporation;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

final class CorporateTaxPayments {

    /** More than a projection's distinct asks of the rules' instalments. */
    private static final int ASKED_A_PROJECTION = 4_000;

    private CorporateTaxPayments() {}

    /**
     * What a year's instalments are asked of (CorporateTaxRules.instalments): the year, the province, the frequency,
     * the opening, and the year's own dividend refund and federal and provincial tax where they're known (none: last
     * year's refund stands in and its tax isn't tested), every argument of the rules' answer, so a kept answer is the
     * answer.
     */
    @Builder
    record InstalmentsAsked(
            TaxYear taxYear,
            Province province,
            InstalmentFrequency frequency,
            Opening opening,
            @Nullable Money dividendRefund,
            @Nullable Money federalTax,
            @Nullable Money provincialTax) {

        CorporateTaxRules.Instalments answer(CorporateTaxRules rules) {
            return dividendRefund == null || federalTax == null || provincialTax == null
                    ? rules.instalments(taxYear, province, frequency, opening)
                    : rules.instalments(
                            taxYear,
                            province,
                            frequency,
                            opening,
                            CorporateTaxRules.YearsTax.builder()
                                    .dividendRefund(dividendRefund)
                                    .federalTax(federalTax)
                                    .provincialTax(provincialTax)
                                    .build());
        }
    }

    /**
     * The rules' instalments, kept through one projection: each run of the plan opens every corporation-year again (its
     * first round's, and its CDA quotes' from the last run's return), most asked as the run before asked them. An
     * answer is a few instalments, its ask an opening.
     */
    static RequestCache<InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache(CorporateTaxRules rules) {
        return new RequestCache<>(asked -> asked.answer(rules), ASKED_A_PROJECTION);
    }

    /**
     * Last year's balance owing, on its balance-due day as the return works it (the opening's, else from the rules: s.
     * 248(1) "balance-due day"), and this year's instalments at the plan's frequency, or else last year's (from last
     * year's tax, option 2). None in a closing year or without a frequency.
     *
     * @param lastFrequency the frequency last year's instalments were paid at; none before the first year closes
     * @param yearsOwn      the year's return as a run of it last worked it, its own dividend refund and tax the
     *     instalments read (s. 157(2.1), (3)(b)); none: last year's refund stands in and its tax isn't tested
     */
    static Optional<List<CorporateFlow>> estimated(
            Corporation corporation,
            CorporateBalances balances,
            CorporateYearInputs inputs,
            @Nullable InstalmentFrequency lastFrequency,
            RequestCache<InstalmentsAsked, CorporateTaxRules.Instalments> taxes,
            @Nullable CorporateTax yearsOwn) {
        var frequency = corporation.findInstalments().orElse(lastFrequency);
        if (frequency == null || inputs.closing()) {
            return Optional.empty();
        }
        var asked = InstalmentsAsked.builder()
                .taxYear(inputs.filedTaxYear())
                .province(corporation.getProvince())
                .frequency(frequency)
                .opening(balances.requestOpening());
        if (yearsOwn != null) {
            asked.dividendRefund(yearsOwn.dividendRefund().total())
                    .federalTax(yearsOwn.federal().total())
                    .provincialTax(yearsOwn.provincial().total());
        }
        var instalments = taxes.answer(asked.build());
        return Optional.of(payments(
                corporation.getId(),
                balances,
                inputs,
                instalments.instalments(),
                instalments.tables(),
                instalments.lastYearBalanceDue()));
    }

    /**
     * Instalments before the plan's start were paid before it: they count against the year's tax, not its cash. The
     * opening tax owing is paid on the calculator's last year's balance-due day (the plan's date for it, or the year
     * before's): the day it may be paid, past a holiday. Part III tax on an excess capital dividend election is paid on
     * the election day (ITA s. 184(2): "at the time of the election"). An instalment whose day runs past the run's end
     * (a December 31 on a Sunday, January 1 a holiday: Interpretation Act s. 26) isn't paid in it: {@link #paidAfter}.
     */
    static List<CorporateFlow> of(
            CorporateTax tax, CorporationId id, CorporateBalances balances, CorporateYearInputs inputs) {
        var payments = tax.payments();
        var flows = new ArrayList<>(
                payments(id, balances, inputs, payments.instalments(), tax.tables(), payments.lastYearBalanceDue()));
        LocalDate opened = inputs.opened();
        tax.partIIITaxByDay().forEach((electionDay, amount) -> {
            if (electionDay.isBefore(opened)) {
                return;
            }
            LocalDate day = electionDay;
            if (!day.isBefore(inputs.runEnds())) {
                if (inputs.closing()) {
                    day = inputs.runEnds().minusDays(1);
                } else {
                    return;
                }
            }
            CorporateFlow.addIfAny(
                    flows,
                    CorporateFlow.PartIIITax.builder()
                            .date(day)
                            .amount(amount)
                            .corporationId(id)
                            .tables(tax.tables())
                            .build());
        });
        return flows;
    }

    /** The year's instalments paid in its run, those before the plan's start among them (s. 157(1)). */
    static Money instalments(CorporateTax tax, CorporateYearInputs inputs) {
        return tax.payments().instalments().stream()
                .filter(i -> i.paymentDate().isBefore(inputs.runEnds()))
                .map(Instalment::amount)
                .collect(Money.summing());
    }

    /**
     * The year's instalments whose payment day is past its run's end, by that day: next year's run pays them, as it
     * pays the balance; closing, none (settled at the close).
     */
    static SortedMap<LocalDate, Money> paidAfter(CorporateTax tax, CorporateYearInputs inputs) {
        return inputs.closing() ? new TreeMap<>() : after(tax, inputs);
    }

    /**
     * The year's T2 balance, settled on the day it closes with the instalments whose day runs past it (Part III tax is
     * paid on each election day under ITA s. 184(2)); negative: a refund.
     */
    static Money settledAtClose(CorporateTax tax, CorporateYearInputs inputs) {
        return inputs.closing()
                ? tax.payments().balance().plus(Money.sum(after(tax, inputs).values()))
                : Money.ZERO;
    }

    /**
     * Last year's instalments paid after its run, each on its day: with no tables, as the tables they came from are
     * last year's tax's, counted with it. In a short closing year whose last day falls before a shifted instalment's
     * payment day, the unpaid instalment settles on the closing day; in a run valued before that day, it stays unpaid.
     */
    static List<CorporateFlow> lastYears(
            CorporationId id, SortedMap<LocalDate, Money> due, LocalDate runEnds, boolean closing) {
        var flows = new ArrayList<CorporateFlow>();
        due.forEach((day, amount) -> {
            LocalDate paidOn = closing && !day.isBefore(runEnds) ? runEnds.minusDays(1) : day;
            CorporateFlow.addIfAny(
                    flows,
                    CorporateFlow.TaxInstalment.builder()
                            .date(paidOn)
                            .amount(amount)
                            .corporationId(id)
                            .lastYear(true)
                            .build());
        });
        return flows;
    }

    private static SortedMap<LocalDate, Money> after(CorporateTax tax, CorporateYearInputs inputs) {
        var after = new TreeMap<LocalDate, Money>();
        tax.payments().instalments().stream()
                .filter(i -> !i.paymentDate().isBefore(inputs.runEnds()))
                .forEach(i -> after.merge(i.paymentDate(), i.amount(), Money::plus));
        return after;
    }

    private static List<CorporateFlow> payments(
            CorporationId id,
            CorporateBalances balances,
            CorporateYearInputs inputs,
            List<Instalment> instalments,
            TablesUsed tables,
            DueDay balanceDue) {
        LocalDate opened = inputs.opened();
        var flows = new ArrayList<CorporateFlow>();
        instalments.stream()
                .filter(i ->
                        !i.paymentDate().isBefore(opened) && i.paymentDate().isBefore(inputs.runEnds()))
                .forEach(i -> CorporateFlow.addIfAny(
                        flows,
                        CorporateFlow.TaxInstalment.builder()
                                .date(i.paymentDate())
                                .amount(i.amount())
                                .corporationId(id)
                                .tables(tables)
                                .build()));
        Money owing = balances.opening().lastYearBalance();
        if (!owing.isZero()) {
            LocalDate due = balanceDue.paymentDate();
            LocalDate day = due.isBefore(opened) ? opened : due;
            if (!day.isBefore(inputs.runEnds())) {
                if (inputs.closing()) {
                    day = inputs.runEnds().minusDays(1);
                } else if (inputs.valuedOn() != null) {
                    day = null;
                }
            }
            if (day != null) {
                flows.add(CorporateFlow.TaxBalance.builder()
                        .date(day)
                        .amount(owing)
                        .corporationId(id)
                        .tables(tables)
                        .build());
            }
        }
        return flows;
    }
}
