package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Over the instalment threshold the tax is paid by monthly instalments, each on the month before's pay (Employer Health
 * Tax Act s. 3(4); R.R.O. 1990, Reg. 319 s. 2); else by March 15 of the next year (Reg. 319 s. 3(1)(b), the return), as
 * is what's still owing; each day on one of Ontario's holidays runs to the next that
 * isn't (Legislation Act, 2006 s. 89(1); reference/holidays/on.json).
 */
@RequiredArgsConstructor
final class OntarioEmployerHealthTax implements ProvincialPayrollTax {

    /** R.R.O. 1990, Reg. 319 s. 3(2): "within forty days after the employer ceases to have the permanent establishment". */
    private static final int DAYS_AFTER_CEASING = 40;

    private final Undated<OntarioEmployerHealthTaxTables> tables;
    /** Ontario's, past which its time limits run (Legislation Act, 2006 s. 89(1)). */
    private final TimeLimits timeLimits;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed() {
        return tables.used().plus(timeLimits.tablesUsed(Province.ON));
    }

    @Override
    @FormLine(form = Form.ON_EHT_RETURN, line = "1", name = "Total Ontario Remuneration", precision = Precision.CENTS)
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2", name = "Employer health tax")
    public OntarioEmployerHealthTaxAmounts tax(Year y, Money remuneration, Money exemption) {
        return OntarioEmployerHealthTaxAmounts.builder()
                .due(balanceDue(y))
                .remuneration(remuneration)
                // Line 2, written in dollars and cents (2272E), so line 3 and the instalments' E read it.
                .exemption(exemption)
                .exemptionThreshold(tables.file().getExemptionPayrollLimit())
                .rate(tables.file().rate(remuneration))
                .tables(tablesUsed())
                .build();
    }

    /**
     * The year's tax with its instalments, as the annual return has them (2272E lines 1 to 7): every instalment for the
     * year due on or before the return's statutory due date (s. 5(2), (11); Reg. 319 ss. 2, 3(2)), so any tax whose
     * monthly instalment would fall after the return is due stays in the balance paid with the return.
     */
    @Override
    @FormLine(form = Form.ON_EHT_RETURN, line = "7", name = "Balance Due/Refund", precision = Precision.CENTS)
    public OntarioEmployerHealthTaxAmounts yearReturn(
            Year y,
            SortedMap<YearMonth, Money> remunerationByMonth,
            Money exemption,
            InflationIndex prices,
            PayrollRequest.PayrollTaxFacts facts) {
        Money remuneration = Money.sum(remunerationByMonth.values());
        var eht = tax(y, remuneration, exemption);
        DueDay due = returnDue(y, facts);
        var instalments = instalments(y, eht, remunerationByMonth, facts, due.dueDate());
        return eht.toBuilder()
                .groups(facts.getGroups().stream()
                        .map(group -> OntarioEmployerHealthTaxAmounts.Group.builder()
                                .totalAvailableExemptionAmount(totalAvailable(y, prices, remuneration, facts, group))
                                .build())
                        .toList())
                .exemptionThreshold(exemptionThreshold(y, facts))
                .due(due)
                .instalments(instalments)
                .instalmentsPaid(instalments.stream()
                        .map(OntarioEmployerHealthTaxAmounts.Instalment::amount)
                        .collect(Money.summing()))
                .build();
    }

    /**
     * Over the instalment threshold for the year (s. 3(1) para. 2, (2)(a.1)), one on the 15th of each month from
     * February to the next January (Reg. 319 s. 2), omitting any instalment whose due date falls after the return's
     * statutory due date (s. 5(2), (11); Reg. 319 s. 3(2)), each P = (S − E) × R (s. 3(4)): S the month before's pay, E
     * the exemption not deducted from the earlier ones, up to S (s. 3(4.01)), R the s. 2(2) rate on last year's pay, or
     * the year's estimate in the first two years subject to the tax (an employer that pays Ontario remuneration in a
     * year is subject to it, liable or not: s. 2(1), s. 1 "taxpayer"). Each a payment, to the cent, half up. One of nil
     * is none to pay; the rest of the tax comes with the return.
     */
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "3(4)", name = "Instalment amount, employer")
    private List<OntarioEmployerHealthTaxAmounts.Instalment> instalments(
            Year y,
            OntarioEmployerHealthTaxAmounts eht,
            SortedMap<YearMonth, Money> remunerationByMonth,
            PayrollRequest.PayrollTaxFacts facts,
            LocalDate returnDueDate) {
        var instalments = new ArrayList<OntarioEmployerHealthTaxAmounts.Instalment>();
        if (!eht.remuneration().isGreaterThan(tables.file().getInstalmentThreshold())) {
            return instalments;
        }
        var rate = tables.file().rate(rateRemuneration(y, eht.remuneration(), facts));
        Money exemptionLeft = eht.exemption();
        for (var month : remunerationByMonth.entrySet()) {
            LocalDate due = month.getKey().plusMonths(1).atDay(15);
            if (due.isAfter(returnDueDate)) {
                break;
            }
            Money deducted = exemptionLeft.min(month.getValue());
            exemptionLeft = exemptionLeft.minus(deducted);
            Money instalment =
                    month.getValue().minus(deducted).times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (instalment.isPositive()) {
                instalments.add(OntarioEmployerHealthTaxAmounts.Instalment.builder()
                        .dueDate(due)
                        .paymentDate(timeLimits.dueOn(due, Province.ON))
                        .amount(instalment)
                        .build());
            }
        }
        return instalments;
    }

    /**
     * s. 3(4)'s R is the s. 2(2) rate on (a) "the estimated total Ontario remuneration to be paid by the employer
     * during the year" in "the first or second consecutive year in which the employer is subject to tax under this Act
     * as an employer", else (b) "the total Ontario remuneration paid by the employer during the immediately preceding
     * year"; either not given, the year's own.
     */
    private static Money rateRemuneration(Year y, Money remuneration, PayrollRequest.PayrollTaxFacts facts) {
        return (firstOrSecondYear(y, facts.getYearsSubjectToTax())
                        ? facts.findEstimatedRemuneration()
                        : facts.findPriorYearRemuneration())
                .orElse(remuneration);
    }

    /**
     * s. 3(4)(a)'s "first or second consecutive year in which the employer is subject to tax", (b)'s after "the first
     * two consecutive years": the one pair, so the year is among them until two consecutive years subject to the tax
     * have passed, and a year without remuneration after them doesn't start them again.
     */
    private static boolean firstOrSecondYear(Year y, Set<Year> subjectToTax) {
        return subjectToTax.stream()
                .filter(a -> a.isBefore(y.minusYears(1)))
                .noneMatch(a -> subjectToTax.contains(a.plusYears(1)));
    }

    /**
     * None for an employer that isn't an eligible employer (Employer Health Tax Act s. 1, 2.1(2)); an associated one's,
     * what its groups allocate it as s. 2.1(4.0.1) caps it, none where they allocate nothing (s. 2.1(4.0.4)); else its
     * own (s. 2.1(2)).
     */
    @Override
    public Money claimedExemption(
            Year year, InflationIndex prices, Money remuneration, PayrollRequest.PayrollTaxFacts facts) {
        if (!facts.isEligible()) {
            return Money.ZERO;
        }
        WorkingMoney own = ownExemption(year, prices, remuneration, facts);
        // Line 2, written in dollars and cents (2272E).
        if (facts.getGroups().isEmpty()) {
            return own.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        refuseOverAvailable(year, prices, remuneration, facts);
        return allocatedExemption(year, own, facts.getGroups()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * A group whose members are all given may allocate in all no more than its total available (s. 2.1(4.0.2)): an
     * agreement over it isn't one the Act provides for.
     */
    private void refuseOverAvailable(
            Year year, InflationIndex prices, Money remuneration, PayrollRequest.PayrollTaxFacts facts) {
        var errors = new ArrayList<ValidationError>();
        var groups = facts.getGroups();
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            if (group.getMembers().isEmpty()) {
                continue;
            }
            Money allocated = group.getAllocated()
                    .plus(group.getMembers().stream()
                            .map(PayrollRequest.Member::getAllocated)
                            .collect(Money.summing()));
            Money available = requireNonNull(totalAvailable(year, prices, remuneration, facts, group));
            if (allocated.isGreaterThan(available)) {
                errors.add(ValidationError.of(
                        "payrollTax.groups[" + i + "].allocated",
                        "with the members' must not be over the group's total available exemption amount ("
                                + available.asWritten()
                                + ")"));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * The most a group's agreement may allocate in all: nil where the group's remuneration is over its threshold (s.
     * 2.1(4.0.3)), else "the highest exemption amount that would be determined under subsection (2) for any of them if
     * they were not associated" (s. 2.1(4.0.2)): the employer's own and each other member's, an employer that isn't
     * eligible having none. Not known where the members aren't given: the employer's own is only the least of it.
     */
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2.1(4.0.2)", name = "Allocation agreement")
    private @Nullable Money totalAvailable(
            Year year,
            InflationIndex prices,
            Money remuneration,
            PayrollRequest.PayrollTaxFacts facts,
            PayrollRequest.AssociatedGroup group) {
        if (overThreshold(year, group)) {
            return Money.ZERO;
        }
        if (group.getMembers().isEmpty()) {
            return null;
        }
        WorkingMoney highest = facts.isEligible() ? ownExemption(year, prices, remuneration, facts) : WorkingMoney.ZERO;
        for (var member : group.getMembers()) {
            if (member.isEligible()) {
                highest = highest.max(ownExemption(
                        year,
                        prices,
                        member.getRemuneration(),
                        member.findEstablishmentDays().orElse(null)));
            }
        }
        // The 2262E is filed in dollars: to the nearest, half up.
        return highest.toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /**
     * s. 2.1(7): $5,000,000 × D/E, D the days of the year the employer has a permanent establishment in Ontario and is
     * an eligible employer, E the year's days; unrounded, as the Act leaves it, its tests worked so; shown at the cent.
     */
    @Override
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2.1(7)", name = "Exemption threshold")
    public Money exemptionThreshold(Year year, PayrollRequest.PayrollTaxFacts facts) {
        return partOfYear(
                        tables.file().getExemptionPayrollLimit(),
                        year,
                        facts.findEstablishmentDays().orElse(null))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * s. 2.1(2): A × B/C where the employer's remuneration is within its threshold, B its days with a permanent
     * establishment in Ontario while eligible, C the year's days; else nil (s. 2.1(5)). What it would be were it not
     * associated, for s. 2.1(4.0.1)(b).
     */
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2.1(2)", name = "Exemption amount")
    private WorkingMoney ownExemption(
            Year year, InflationIndex prices, Money remuneration, PayrollRequest.PayrollTaxFacts facts) {
        return ownExemption(
                year, prices, remuneration, facts.findEstablishmentDays().orElse(null));
    }

    private WorkingMoney ownExemption(Year year, InflationIndex prices, Money remuneration, @Nullable Integer days) {
        return remuneration.toWorking().isGreaterThan(partOfYear(tables.file().getExemptionPayrollLimit(), year, days))
                ? WorkingMoney.ZERO
                : partOfYear(tables.file().exemptionAmount(year, prices), year, days);
    }

    /** The amount × the days ÷ the year's days, the whole of it without days given; unrounded, as the Act has it. */
    private static WorkingMoney partOfYear(Money amount, Year year, @Nullable Integer days) {
        return days == null ? amount.toWorking() : amount.toWorking().proRata(days, year.length());
    }

    @Override
    public DueDay balanceDue(Year taxYear) {
        return timeLimits.dueDay(taxYear.plusYears(1).atMonth(3).atDay(15), Province.ON);
    }

    /**
     * An employer that ceased to have a permanent establishment in Ontario before the end of the year delivers its
     * return, and pays its balance (s. 5(11)), within 40 days after (s. 5(2); Reg. 319 s. 3(2); the day itself
     * excluded, Legislation Act, 2006 s. 89(5)); otherwise March 15 of the next year. Past Ontario's holidays.
     */
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "5(2)", name = "Cessation of permanent establishment")
    private DueDay returnDue(Year taxYear, PayrollRequest.PayrollTaxFacts facts) {
        return facts.findCeasedEstablishment()
                .filter(ceased -> ceased.isBefore(taxYear.atMonth(12).atEndOfMonth()))
                .map(ceased -> timeLimits.dueDay(ceased.plusDays(DAYS_AFTER_CEASING), Province.ON))
                .orElseGet(() -> balanceDue(taxYear));
    }

    /**
     * The lesser of "the sum of each amount allocated to the employer under an agreement", one a group it's in, and
     * what its exemption would be were it not associated (Employer Health Tax Act s. 2.1(4.0.1)).
     */
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2.1(4.0.1)", name = "Exemption amount, associated employers")
    private WorkingMoney allocatedExemption(Year year, WorkingMoney own, List<PayrollRequest.AssociatedGroup> groups) {
        return groups.stream()
                .map(group -> allocated(year, group))
                .collect(Money.summing())
                .toWorking()
                .min(own);
    }

    /**
     * What the group's agreement allocates the employer, nil where the group's remuneration is over its threshold
     * (s. 2.1(4.0.3)): the highest its members' would be alone, $5,000,000 × the most days any of them had a permanent
     * establishment in Ontario ÷ the year's (s. 2.1(8.1), (7)).
     */
    @Statute(
            act = Act.EMPLOYER_HEALTH_TAX_ACT,
            section = "2.1(4.0.3)",
            name = "Associated group over its exemption threshold")
    private Money allocated(Year year, PayrollRequest.AssociatedGroup group) {
        return overThreshold(year, group) ? Money.ZERO : group.getAllocated();
    }

    private boolean overThreshold(Year year, PayrollRequest.AssociatedGroup group) {
        return group.getRemuneration()
                .toWorking()
                .isGreaterThan(partOfYear(
                        tables.file().getExemptionPayrollLimit(),
                        year,
                        group.findHighestDays().orElse(null)));
    }
}
