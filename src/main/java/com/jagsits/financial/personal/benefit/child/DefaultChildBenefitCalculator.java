package com.jagsits.financial.personal.benefit.child;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesByProvince;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.Refunded;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultChildBenefitCalculator implements ChildBenefitCalculator {

    /** ITA s. 122.61(2); no other amount is prescribed. */
    private final TablesByYear tablesUsed = new TablesByYear();

    private final TablesByProvince provincialTablesUsed = new TablesByProvince();

    private final IndexedByYear<CanadaChildBenefitTables> canada;
    private final ByProvince<ProvincialChildBenefit> provinces;

    private final String engineVersion;

    @Override
    public ChildBenefitResponse calculate(ChildBenefitRequest request) {
        BenefitYear benefitYear = request.getBenefitYear();
        Year startYear = benefitYear.startYear();
        var inflation = request.findPrices()
                .map(InflationIndexRequest::index)
                .orElseGet(() -> InflationIndex.of(startYear, request.getInflationRate()));
        var rules = Rules.builder()
                .benefitYear(benefitYear)
                .inflation(inflation)
                .federal(canada.forYear(startYear, inflation))
                .province(provinces.get(request.getProvince()))
                .build();
        var months = benefitYear.months().stream()
                .map(month -> overpayment(request, month, rules))
                .toList();
        return response(
                request, benefitYear, provincialYear(startYear, lumpSum(request, months, rules), rules.province()));
    }

    /**
     * The province's months, or none where its Act sets the year's total too small to pay.
     */
    private static List<MonthsRate> provincialYear(
            Year benefitYear, List<MonthsRate> months, ProvincialChildBenefit province) {
        WorkingMoney total = months.stream()
                .map(m -> m.year().provincial())
                .reduce(WorkingMoney.ZERO, WorkingMoney::plus)
                .dividedBy(12);
        if (province.paysYearOf(benefitYear, total)) {
            return months;
        }
        return months.stream()
                .map(m -> m.toBuilder()
                        .year(m.year().toBuilder().provincial(WorkingMoney.ZERO).build())
                        .build())
                .toList();
    }

    /**
     * ITA s. 122.61(2): where the first month whose overpayment (A + M)/12 is under the tables' lumpSumUnder ($20) has one, those expected at the
     * end of the month to arise in the base year's later months are deemed to arise in it, and not in them. A later
     * month keeps what it has over what was expected of it, and has none where it has less.
     */
    private static List<MonthsRate> lumpSum(ChildBenefitRequest request, List<MonthsRate> months, Rules rules) {
        WorkingMoney lumpSumUnder =
                rules.federal().getCanadaChildBenefit().getLumpSumUnder().toWorking();
        int first = -1;
        for (int i = 0; i < months.size() && first < 0; i++) {
            WorkingMoney overpayment = months.get(i).year().federal().dividedBy(12);
            if (overpayment.toMoney(Precision.CENTS, RoundingMode.HALF_UP).isPositive()
                    && overpayment.isLessThan(lumpSumUnder)) {
                first = i;
            }
        }
        if (first < 0) {
            return months;
        }
        YearMonth then = months.get(first).month();
        var lumped = new ArrayList<>(months.subList(0, first));
        var deemed = months.get(first).year();
        var later = new ArrayList<MonthsRate>();
        for (var month : months.subList(first + 1, months.size())) {
            var expected = expected(request, then, month.month(), rules);
            deemed = deemed.plus(expected);
            WorkingMoney excess =
                    month.year().federal().minus(expected.federal()).atLeastZero();
            WorkingMoney ccbExtra =
                    month.year().canada().minus(expected.canada()).atLeastZero().min(excess);
            WorkingMoney cdbExtra = excess.minus(ccbExtra);
            later.add(month.withFederal(YearAmounts.builder()
                    .canada(ccbExtra)
                    .disability(cdbExtra)
                    .provincial(WorkingMoney.ZERO)
                    .build()));
        }
        lumped.add(months.get(first).withFederal(deemed));
        lumped.addAll(later);
        return lumped;
    }

    /**
     * A later month's federal benefits as expected at the end of {@code then}, the next month's beginning: the children
     * in the recipient's care then (one born or taken into care during {@code then} among them, one whose care ended in
     * it not) at their ages in the later month, a child who died by then for its six months (s. 122.62(9)), and the
     * income then; a later birth, care from a later month, a later income change, a later death and a departure or
     * return unforeseen. A recipient not resident in Canada then is expected to stay so: no child of theirs counts, but
     * a deemed one in a later month before s. 122.62(10)(c) asked the recipient's residence.
     */
    private static YearAmounts expected(ChildBenefitRequest request, YearMonth then, YearMonth later, Rules rules) {
        YearMonth end = then.plusMonths(1);
        boolean barred = !request.isResidentAtTheBeginningOf(end)
                && !later.isBefore(rules.federal().getDeathResidenceTestFrom());
        List<ChildInMonth> children = barred
                ? List.of()
                : eligibleFor(request, end, rules).stream()
                        .map(child -> ChildInMonth.inMonth(
                                child.asAt(end),
                                later,
                                rules.deathsDeemedAfter(),
                                rules.federal().getYoungChildUnderAge(),
                                rules.federal().getEligibleChildUnderAge(),
                                rules.federal().getDeemedMonthsAfterDeath()))
                        .flatMap(Optional::stream)
                        .toList();
        return federal(rules.federal(), children, adjustedIncome(request, end, rules));
    }

    /** The children counted at the month's beginning ({@link ChildInMonth#forRecipient}). */
    private static List<ChildBenefitRequest.Child> eligibleFor(
            ChildBenefitRequest request, YearMonth month, Rules rules) {
        return children(request).stream()
                .filter(child -> ChildInMonth.forRecipient(request, child, month, rules.federal())
                        .isPresent())
                .toList();
    }

    private static List<ChildBenefitRequest.Child> children(ChildBenefitRequest request) {
        return request.getChildren().stream()
                .map(child -> ChildInMonth.theirsAtDeath(request, child))
                .toList();
    }

    /**
     * The month's adjusted income (s. 122.6): the recipient's and their spouse's at the base year's end, or from a
     * change of cohabiting status's first month what s. 122.62(5) to (7) deem for the months on the same base year,
     * the last change in a month alone counting (s. 122.62(8)); a change whose first month is before the benefit year
     * deems for an earlier base year's months only. A later change's deeming takes over from its own first month: (5)(b)
     * and (6)(b) deem the adjusted income itself, (7)(b) who the spouse at the year's end was, so the two can't both
     * govern a month, and a union after a separation adds the new spouse's income to the recipient's own adjusted
     * income ((6) going on would leave (7)(b) of no effect).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(5)", name = "Death of cohabiting spouse")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(6)", name = "Separation from cohabiting spouse")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(7)", name = "Person becoming a cohabiting spouse")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(8)", name = "Ordering of events")
    private static Money adjustedIncome(ChildBenefitRequest request, YearMonth month, Rules rules) {
        YearMonth july = rules.benefitYear().firstMonth();
        Money own = request.findAdjustedIncome().orElse(request.getNetIncome());
        Money income = own.plus(request.findSpouse()
                .map(DefaultChildBenefitCalculator::adjusted)
                .orElse(Money.ZERO));
        for (var change : request.getMaritalStatusChanges()) {
            YearMonth first = change.firstMonth();
            if (first.isAfter(month)) {
                break;
            }
            if (!first.isBefore(july)) {
                income = change.getStatus().cohabiting()
                        ? own.plus(change.findSpouse()
                                .map(DefaultChildBenefitCalculator::adjusted)
                                .orElse(Money.ZERO))
                        : request.getNetIncome();
            }
        }
        return income.atLeastZero();
    }

    private static Money adjusted(ChildBenefitRequest.Spouse spouse) {
        return spouse.findAdjustedIncome().orElse(spouse.getNetIncome());
    }

    /**
     * Each as the year's amount the month pays a twelfth of (ITA s. 122.61(1): (A + M)/12), so no rounded twelfth is summed.
     */
    private static MonthsRate overpayment(ChildBenefitRequest request, YearMonth month, Rules rules) {
        List<ChildInMonth> children = request.getChildren().stream()
                .map(child -> ChildInMonth.forRecipient(request, child, month, rules.federal()))
                .flatMap(Optional::stream)
                .toList();
        Money income = adjustedIncome(request, month, rules);
        return MonthsRate.builder()
                .month(month)
                .children(children.size())
                .year(federal(rules.federal(), children, income).toBuilder()
                        .provincial(rules.province()
                                .annual(
                                        rules.benefitYear().startYear(),
                                        ProvincialChildBenefit.FamilyMonth.builder()
                                                .month(month)
                                                .familyNetIncome(income)
                                                .children(children(request))
                                                .federalChildren(children.size())
                                                .resident(request.isResidentAtTheBeginningOf(month))
                                                .youngChildUnderAge(
                                                        rules.federal().getYoungChildUnderAge())
                                                .eligibleChildUnderAge(
                                                        rules.federal().getEligibleChildUnderAge())
                                                .deemedMonthsAfterDeath(
                                                        rules.federal().getDeemedMonthsAfterDeath())
                                                .build(),
                                        rules.inflation()))
                        .build())
                .build();
    }

    /**
     * ITA s. 122.61(1), or where the recipient is a shared-custody parent of any of the children, s. 122.61(1.1): half
     * the total of each amount with them all and with the others alone.
     */
    private static YearAmounts federal(CanadaChildBenefitTables federal, List<ChildInMonth> children, Money income) {
        return YearAmounts.builder()
                .canada(sharedCustody(children, k -> canadaChildBenefit(federal.getCanadaChildBenefit(), k, income)))
                .disability(sharedCustody(
                        children, k -> childDisabilityBenefit(federal.getChildDisabilityBenefit(), k, income)))
                .provincial(WorkingMoney.ZERO)
                .build();
    }

    /** B is s. 122.61(1)'s amount without (b)(ii) of "eligible individual": the shared children left out. */
    private static WorkingMoney sharedCustody(
            List<ChildInMonth> children, Function<List<ChildInMonth>, WorkingMoney> amount) {
        if (children.isEmpty()) {
            return WorkingMoney.ZERO;
        }
        boolean anyShared = false;
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i).shared()) {
                anyShared = true;
                break;
            }
        }
        if (!anyShared) {
            return amount.apply(children);
        }
        var others = new ArrayList<ChildInMonth>(children.size());
        for (int i = 0; i < children.size(); i++) {
            var child = children.get(i);
            if (!child.shared()) {
                others.add(child);
            }
        }
        return amount.apply(children).plus(amount.apply(others)).dividedBy(2);
    }

    /**
     * A = E − Q, nil where negative (ITA s. 257).
     */
    private static WorkingMoney canadaChildBenefit(
            CanadaChildBenefitTables.Ccb ccb, List<ChildInMonth> children, Money income) {
        if (children.isEmpty()) {
            return WorkingMoney.ZERO;
        }
        return maximum(ccb, children)
                .toWorking()
                .minus(reduction(ccb, children.size(), income))
                .atLeastZero();
    }

    private static Money maximum(CanadaChildBenefitTables.Ccb ccb, List<ChildInMonth> children) {
        Money total = Money.ZERO;
        for (int i = 0; i < children.size(); i++) {
            total = total.plus(children.get(i).under6() ? ccb.getMaximumUnder6() : ccb.getMaximum6To17());
        }
        return total;
    }

    /**
     * Q: nil to the first threshold; the first rate for the number of children on the income over it to the second;
     * over that, (c)'s own amount and the second rate on the income over the second threshold.
     */
    private static WorkingMoney reduction(CanadaChildBenefitTables.Ccb ccb, int children, Money income) {
        var reduction = ccb.reduction(children);
        if (income.isGreaterThan(ccb.getSecondThreshold())) {
            return reduction
                    .getFirstPhaseReduction()
                    .toWorking()
                    .plus(income.minus(ccb.getSecondThreshold()).toWorking().times(reduction.getSecondRate()));
        }
        return income.minus(ccb.getFirstThreshold()).atLeastZero().toWorking().times(reduction.getFirstRate());
    }

    /**
     * M = N − O, nil where negative: N for each child the disability tax credit may be claimed for, O the one-child or
     * two-or-more rate on the income over its threshold.
     */
    private static WorkingMoney childDisabilityBenefit(
            CanadaChildBenefitTables.Cdb cdb, List<ChildInMonth> children, Money income) {
        long disabled = 0;
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i).disabilityTaxCredit()) {
                disabled++;
            }
        }
        if (disabled == 0) {
            return WorkingMoney.ZERO;
        }
        var rate = disabled == 1 ? cdb.getOneChildRate() : cdb.getMoreChildrenRate();
        return cdb.getMaximum()
                .times(disabled)
                .toWorking()
                .minus(income.minus(cdb.getThreshold())
                        .atLeastZero()
                        .toWorking()
                        .times(rate))
                .atLeastZero();
    }

    private ChildBenefitResponse response(
            ChildBenefitRequest request, BenefitYear benefitYear, List<MonthsRate> months) {
        var year = months.stream().map(MonthsRate::year).reduce(YearAmounts.NONE, YearAmounts::plus);
        boolean anyChild = months.stream().anyMatch(m -> m.children() > 0);
        // Each month the running total's twelfths at the cent less what's paid already, so the year's payments add
        // up to the year (a convention, the owner, 2026-11-19: docs/model/child-benefits.md).
        var paid = new ArrayList<ChildBenefitResponse.Month>();
        var soFar = YearAmounts.NONE;
        var paidSoFar = twelfth(YearAmounts.NONE);
        for (var m : months) {
            soFar = soFar.plus(m.year());
            var through = twelfth(soFar);
            paid.add(ChildBenefitResponse.Month.builder()
                    .month(m.month())
                    .children(m.children())
                    .monthly(ChildBenefits.builder()
                            .canadaChildBenefit(through.canadaChildBenefit().minus(paidSoFar.canadaChildBenefit()))
                            .childDisabilityBenefit(
                                    through.childDisabilityBenefit().minus(paidSoFar.childDisabilityBenefit()))
                            .provincialChildBenefit(
                                    through.provincialChildBenefit().minus(paidSoFar.provincialChildBenefit()))
                            .build())
                    .build());
            paidSoFar = through;
        }
        return ChildBenefitResponse.builder()
                .engine(Engine.of(
                        engineVersion,
                        anyChild ? tablesUsed(benefitYear.startYear(), request.getProvince()) : TablesUsed.NONE))
                .province(request.getProvince())
                .benefitYear(benefitYear)
                .months(paid)
                .annual(twelfth(year))
                .overpaid(request.findRefunded()
                        .map(refunded -> overpaid(request.getProvince(), benefitYear.startYear(), refunded, months))
                        .orElse(null))
                .build();
    }

    /**
     * ITA s. 160.1(1): the excess of what was refunded for the months through the refund's last over what they now
     * pay; the province's by its own rule.
     */
    private ChildBenefitResponse.Overpaid overpaid(
            Province province, Year benefitYear, Refunded refunded, List<MonthsRate> months) {
        var paid = months.stream()
                .filter(m -> !m.month().isAfter(refunded.getThrough()))
                .map(MonthsRate::year)
                .reduce(YearAmounts.NONE, YearAmounts::plus);
        return ChildBenefitResponse.Overpaid.builder()
                .canadaChildBenefit(excess(refunded.getCanadaChildBenefit(), paid.canada()))
                .childDisabilityBenefit(excess(refunded.getChildDisabilityBenefit(), paid.disability()))
                .provincialChildBenefit(provinces
                        .get(province)
                        .repayable(benefitYear, excess(refunded.getProvincialChildBenefit(), paid.provincial())))
                .build();
    }

    /** What was refunded less what the months pay, their year's amounts' twelfths unrounded, at the cent. */
    private static Money excess(Money refunded, WorkingMoney yearAmounts) {
        return cents(refunded.toWorking().minus(yearAmounts.dividedBy(12)));
    }

    /** Twelfths of {@code year}'s amounts, (A + M)/12 and the province's, each at the cent. */
    private static ChildBenefits twelfth(YearAmounts year) {
        return ChildBenefits.builder()
                .canadaChildBenefit(cents(year.canada().dividedBy(12)))
                .childDisabilityBenefit(cents(year.disability().dividedBy(12)))
                .provincialChildBenefit(cents(year.provincial().dividedBy(12)))
                .build();
    }

    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * A month's benefits as the year's amounts it pays a twelfth of (A, M and the province's), unrounded as the Acts
     * leave them.
     */
    @Builder(toBuilder = true)
    private record YearAmounts(WorkingMoney canada, WorkingMoney disability, WorkingMoney provincial) {

        static final YearAmounts NONE = YearAmounts.builder()
                .canada(WorkingMoney.ZERO)
                .disability(WorkingMoney.ZERO)
                .provincial(WorkingMoney.ZERO)
                .build();

        private YearAmounts {
            requireNonNull(canada);
            requireNonNull(disability);
            requireNonNull(provincial);
        }

        WorkingMoney federal() {
            return canada.plus(disability);
        }

        YearAmounts plus(YearAmounts other) {
            return builder()
                    .canada(canada.plus(other.canada))
                    .disability(disability.plus(other.disability))
                    .provincial(provincial.plus(other.provincial))
                    .build();
        }
    }

    private TablesUsed tablesUsed(Year benefitYear, Province province) {
        return provincialTablesUsed.get(
                province,
                benefitYear,
                y -> canada.used(y).plus(provinces.get(province).tablesUsed(y)));
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, canada::used, provinces.all(), ProvincialChildBenefit::tablesUsed);
    }

    @Builder(toBuilder = true)
    private record Rules(
            BenefitYear benefitYear,
            InflationIndex inflation,
            CanadaChildBenefitTables federal,
            ProvincialChildBenefit province) {
        private Rules {
            requireNonNull(benefitYear);
            requireNonNull(inflation);
            requireNonNull(federal);
            requireNonNull(province);
        }

        LocalDate deathsDeemedAfter() {
            return federal.getDeathsDeemedAfter();
        }
    }

    @Builder(toBuilder = true)
    private record MonthsRate(YearMonth month, int children, YearAmounts year) {
        private MonthsRate {
            requireNonNull(month);
            requireNonNull(year);
        }

        MonthsRate withFederal(YearAmounts paid) {
            return toBuilder()
                    .year(year.toBuilder()
                            .canada(paid.canada())
                            .disability(paid.disability())
                            .build())
                    .build();
        }
    }
}
