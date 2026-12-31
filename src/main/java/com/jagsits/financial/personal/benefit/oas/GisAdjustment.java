package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.BenefitAdjustment;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.GisMonth;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.GisResponse;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.Overpaid;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.Withheld;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;

/**
 * What a base year's income determined after its benefits were paid adjusts of them (OAS Act s. 18, 26, 37(1); the
 * province's Act), and what is withheld from later payments to recover it (docs/model/gis.md, Readings;
 * docs/model/gis.md, Conventions).
 */
final class GisAdjustment {

    private GisAdjustment() {}

    /**
     * s. 18 on the applicant's own income: (a) where it rose, (b) where it fell, each its own direction's difference
     * over the months together, the supplement "that would have been paid" on the applicant's actual income and the
     * spouse's as shown; s. 37(1) per payment, each month as s. 18 leaves it over its entitlement on both incomes as
     * determined. The province's by its Act, on the income its top-up counted (its own statement's where one is
     * given).
     *
     * @param asked the request, its incomes resolved: the actual
     * @param months the asked month's year as the request determines it
     * @param calculate the calculator, for a month on other incomes or of the period's other year
     */
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "18", name = "Adjustment of payments of supplements")
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "26", name = "Application of Part II")
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "37(1)", name = "Return of benefit where recipient not entitled")
    static Overpaid overpaid(
            GisRequest request,
            GisRequest asked,
            List<GisMonth> months,
            OasTables.Gis gis,
            ProvincialGisSupplement province,
            Function<GisRequest, GisResponse> calculate) {
        var paid = request.findPaid().orElseThrow();
        var shown = IncomeForTheGis.resolved(paid.shown(request), gis.getUnusedDividendTaxCreditFactor());
        var actual = ProvincialGisSupplement.ActualIncome.of(
                countedIncome(asked.getIncome().toWorking(), asked.getEmploymentIncome(), gis),
                countedIncome(shown.getIncome().toWorking(), shown.getEmploymentIncome(), gis));
        var period = BenefitYear.of(asked.askedMonth());
        var provincialActual = ProvincialGisSupplement.ActualIncome.of(
                provincialIncome(province, period, asked, gis), provincialIncome(province, period, shown, gis));
        var plain = request.withPaid(null).withRecovering(null);
        var ownActual = paid.ownActual(plain);
        var supplement = new ArrayList<Money[]>();
        var allowance = new ArrayList<Money[]>();
        var provincialPaid = new LinkedHashMap<YearMonth, Money>();
        var provincialCorrected = new LinkedHashMap<YearMonth, Money>();
        var correctedYear = new LinkedHashMap<Integer, GisResponse>();
        for (var p : paid.getMonths()) {
            var m = p.getMonth();
            var entitled = m.getYear() == asked.askedMonth().getYear()
                    ? months.get(m.getMonthValue() - 1)
                    : otherYear(plain, m, calculate);
            // Where the spouse's income is as shown, the asked year's months are already the applicant's actual's.
            var corrected = m.getYear() == asked.askedMonth().getYear() && ownActual.equals(plain)
                    ? entitled
                    : correctedYear
                            .computeIfAbsent(
                                    m.getYear(),
                                    y -> y == asked.askedMonth().getYear()
                                            ? calculate.apply(ownActual)
                                            : calculate.apply(otherYearRequest(ownActual, m)))
                            .month(m);
            supplement.add(new Money[] {
                p.getSupplement(), corrected.gis().total(), entitled.gis().total()
            });
            allowance.add(new Money[] {p.getAllowance(), ownAllowance(corrected), ownAllowance(entitled)});
            provincialPaid.put(m, p.getProvincialSupplement());
            provincialCorrected.put(m, corrected.provincialSupplement());
        }
        var provincial = province.adjustments(provincialPaid, provincialCorrected, provincialActual);
        return Overpaid.builder()
                .supplement(adjustment(supplement, actual))
                .allowance(adjustment(allowance, actual))
                .provincialSupplement(provincial.isEmpty() ? null : provincial.getFirst())
                .build();
    }

    /**
     * The applicant's income the province's top-up counted: its own statement's where one is given for the period (its
     * Act deems it the base year's), else the base year's, less the OAS Act s. 2 "income" (b.1) employment exemption
     * and floored at zero.
     */
    private static WorkingMoney provincialIncome(
            ProvincialGisSupplement province, BenefitYear period, GisRequest resolved, OasTables.Gis gis) {
        return resolved.findProvincialEstimatedIncome()
                .flatMap(s -> province.estimate(period, s))
                .map(inPlace -> countedIncome(inPlace.income(), inPlace.employmentIncome(), gis))
                .orElseGet(() -> countedIncome(resolved.getIncome().toWorking(), resolved.getEmploymentIncome(), gis));
    }

    /** OAS Act s. 2 "income" less the (b.1) employment/self-employment exemption, floored at zero. */
    private static WorkingMoney countedIncome(WorkingMoney income, Money employmentIncome, OasTables.Gis gis) {
        return income.minus(DefaultGisCalculator.employmentExemption(gis, employmentIncome))
                .atLeastZero();
    }

    private static BenefitAdjustment adjustment(List<Money[]> months, ProvincialGisSupplement.ActualIncome actual) {
        Money paid = Money.ZERO;
        Money corrected = Money.ZERO;
        Money excess = Money.ZERO;
        for (var m : months) {
            paid = paid.plus(m[0]);
            corrected = corrected.plus(m[1]);
            var left = actual == ProvincialGisSupplement.ActualIncome.AS_SHOWN ? m[0] : m[1];
            excess = excess.plus(left.minus(m[2]).atLeastZero());
        }
        return BenefitAdjustment.builder()
                .deducted(
                        actual == ProvincialGisSupplement.ActualIncome.ABOVE_SHOWN
                                ? paid.minus(corrected).atLeastZero()
                                : Money.ZERO)
                .paid(
                        actual == ProvincialGisSupplement.ActualIncome.BELOW_SHOWN
                                ? corrected.minus(paid).atLeastZero()
                                : Money.ZERO)
                .excess(excess)
                .build();
    }

    private static Money ownAllowance(GisMonth month) {
        return month.findAllowance()
                .map(AllowanceAmounts::total)
                .orElse(Money.ZERO)
                .plus(month.findSurvivorAllowance().map(AllowanceAmounts::total).orElse(Money.ZERO));
    }

    private static GisMonth otherYear(
            GisRequest request, YearMonth month, Function<GisRequest, GisResponse> calculate) {
        return calculate.apply(otherYearRequest(request, month)).month(month);
    }

    /** A month of the payment period's other calendar year, on the same base year. */
    private static GisRequest otherYearRequest(GisRequest request, YearMonth month) {
        return request.withMonth(month).withYear(null).withOtherBaseYear(null);
    }

    /**
     * Each month of the year from the asked month in turn (none before it: what is recovering is as of it), the whole
     * of each payment withheld until recovered: the supplement, the Allowance, then the pension (s. 18(a), 37(2.1));
     * the province's recoveries out of its top-up, oldest first, each in months to its deduction's last unless begun
     * and its Act lets it go on, a later one out of what the earlier leave of the month's.
     *
     * @param pensions the applicant's pension paid each month of the year
     * @return the months with what was withheld, and what is left that may still be withheld after the year
     */
    static Withholding withheld(
            GisRequest.Recovering recovering,
            YearMonth asked,
            List<GisMonth> months,
            Function<YearMonth, Money> pensions,
            ProvincialGisSupplement province) {
        Money federal = recovering.getFederal();
        var provincial = new ArrayList<>(recovering.getProvincial());
        boolean goesOn = province.recoveryContinuesOnceBegun();
        var withheld = new ArrayList<GisMonth>();
        for (var month : months) {
            if (month.month().isBefore(asked)) {
                withheld.add(month.withWithheld(Withheld.NONE));
                continue;
            }
            Money fromGis = month.gis().total().min(federal);
            federal = federal.minus(fromGis);
            Money fromAllowance = ownAllowance(month).min(federal);
            federal = federal.minus(fromAllowance);
            Money fromPension =
                    federal.isPositive() ? pensions.apply(month.month()).min(federal) : Money.ZERO;
            federal = federal.minus(fromPension);
            Money topUp = month.provincialSupplement();
            for (int i = 0; i < provincial.size() && topUp.isPositive(); i++) {
                var r = provincial.get(i);
                if (r.withheldIn(month.month(), goesOn)) {
                    Money taken = topUp.min(r.getAmount());
                    topUp = topUp.minus(taken);
                    provincial.set(
                            i, r.withAmount(r.getAmount().minus(taken)).withBegun(r.isBegun() || taken.isPositive()));
                }
            }
            withheld.add(month.withWithheld(Withheld.builder()
                    .supplement(fromGis)
                    .allowance(fromAllowance)
                    .pension(fromPension)
                    .provincialSupplement(month.provincialSupplement().minus(topUp))
                    .build()));
        }
        var after = months.getLast().month().plusMonths(1);
        return Withholding.builder()
                .months(withheld)
                .left(recovering.toBuilder()
                        .federal(federal)
                        .provincial(provincial.stream()
                                .filter(r -> r.getAmount().isPositive() && r.withheldIn(after, goesOn))
                                .toList())
                        .build())
                .build();
    }

    @Builder
    record Withholding(List<GisMonth> months, GisRequest.Recovering left) {

        Withholding {
            months = List.copyOf(months);
        }
    }
}
