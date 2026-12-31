package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Withdrawal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class DefaultRespCalculator implements RespCalculator {

    private final RespRules rules;
    private final ByProvince<ProvincialRespGrants> provincialGrants;
    private final String engineVersion;

    @Override
    public com.jagsits.financial.common.reference.TablesUsed tablesUsed(Year year) {
        return provincialGrants.all().stream()
                .map(grants -> grants.tablesUsed(year))
                .reduce(rules.tablesUsed(year), com.jagsits.financial.common.reference.TablesUsed::plus);
    }

    @Override
    public Money eapRoom(
            RespRequest request,
            LocalDate day,
            RespRequest.EducationalProgram program,
            boolean enrolledThirteenConsecutiveWeeks) {
        if (!rules.eapAgeReached(request.getBirthDate(), day, program)) {
            return Money.ZERO;
        }
        LocalDate from = rules.eapPeriodStartsAfter(day, program);
        Year year = request.getYear();
        var terms = grantTerms(request, year, prices(request));
        // The payments the walk accepted, the day's own included, and what they left in the plan.
        var accepted = RespYearWalk.afterTheWithdrawalsOf(rules, request, terms, day);
        Money available = accepted.eapAvailable();
        Money paid = Stream.concat(
                        accepted.eapsPaid().stream().map(p -> Map.entry(p.date(), p.amount())),
                        request.getOtherEaps().stream().map(e -> Map.entry(e.getDate(), e.getAmount())))
                .filter(e -> e.getKey().isAfter(from) && !e.getKey().isAfter(day))
                .map(Map.Entry::getValue)
                .reduce(Money.ZERO, Money::plus);
        return rules.eapLimit(
                        day,
                        program,
                        enrolledThirteenConsecutiveWeeks,
                        request.findApprovedEapLimit().orElse(null))
                .map(limit -> limit.minus(paid).atLeastZero().min(available))
                .orElse(available);
    }

    @Override
    public List<ValidationError> refusals(RespRequest request) {
        try {
            calculate(request);
            return List.of();
        } catch (InvalidRequestException refused) {
            return List.copyOf(refused.getErrors());
        }
    }

    @Override
    public RespResponse calculate(RespRequest request) {
        Year year = request.getYear();
        var prices = prices(request);
        var planLimits = planLimits(request);
        var walked = RespYearWalk.atStartOf(
                rules,
                request,
                grantTerms(request, year, prices),
                year.plusYears(1).atDay(1));
        if (!walked.refused().isEmpty()) {
            throw new InvalidRequestException(walked.refused());
        }
        var grants = grants(request, year, prices, walked, planLimits);
        var tables = rules.tablesUsed(year)
                .plus(provincialGrants.get(request.getProvince()).tablesUsed(year));
        return RespResponse.builder()
                .engine(Engine.of(engineVersion, tables))
                .year(year)
                .planLimits(planLimits)
                .grants(grants)
                .eapApportionment(eapApportionment(request, walked))
                .overContributionTax(overContributionTax(walked))
                .aipTax(calculateAipTax(request))
                .build();
    }

    private static InflationIndex prices(RespRequest request) {
        return request.findPrices()
                .map(InflationIndexRequest::index)
                .orElseGet(() -> InflationIndex.of(request.getYear(), Rate.ZERO));
    }

    /** ITA ss. 146.1(2)(g.1)(ii) (the EAP limits as the paragraph reads at the year's end), (h), (i), 204.9(1). */
    private PlanLimits planLimits(RespRequest request) {
        Year year = request.getYear();
        Money contributionsInYear = request.getContributions().stream()
                .map(RespRequest.Contribution::getAmount)
                .collect(Money.summing());
        Money lifetimeContributionsEnd = request.getOtherContributions().stream()
                .map(RespRequest.OtherContribution::getAmount)
                .reduce(request.getPriorLifetimeContributions().plus(contributionsInYear), Money::plus);
        Year contributionPeriodEnd = request.findPlanOpenedYear()
                .map(opened -> opened.plusYears(rules.contributionPeriodYears(request.isSpecifiedPlan())))
                .orElse(null);
        Year terminationYear = request.findPlanOpenedYear()
                .map(opened -> opened.plusYears(rules.terminationYears(request.isSpecifiedPlan())))
                .orElse(null);
        Money approved = request.findApprovedEapLimit().orElse(Money.ZERO);
        LocalDate yearEnd = year.atMonth(Month.DECEMBER).atEndOfMonth();
        return PlanLimits.builder()
                .contributionsInYear(contributionsInYear)
                .lifetimeContributionsEnd(lifetimeContributionsEnd)
                .remainingLifetimeRoom(rules.lifetimeContributionLimit()
                        .minus(lifetimeContributionsEnd)
                        .atLeastZero())
                .contributionPeriodEnd(contributionPeriodEnd)
                .terminationYear(terminationYear)
                .withinContributionPeriod(contributionPeriodEnd == null || !year.isAfter(contributionPeriodEnd))
                .eapTwelveMonthLimit(rules.eapTwelveMonthLimit(yearEnd).max(approved))
                .eapThirteenWeekLimit(rules.eapThirteenWeekLimit(yearEnd).max(approved))
                .build();
    }

    /**
     * What the year's grants turn on: the beneficiary less than 17 at the end of the year before (CESA s. 5(1)) and
     * resident (s. 5(3) B), the contribution within the contribution period (ITA s. 146.1(2)(h)); the unused room (s.
     * 5(3)); the additional amount's tier on the income the request gives, for a plan of siblings (CESR s. 4(2)).
     */
    private RespYearWalk.Terms grantTerms(RespRequest request, Year year, InflationIndex prices) {
        int ageAtYearEnd = year.getValue() - request.getBirthDate().getYear();
        boolean ageEligible = ageAtYearEnd >= 0 && ageAtYearEnd - 1 <= rules.cesgMaxAgeAtPrevYearEnd();
        boolean withinContributionPeriod = request.findPlanOpenedYear()
                .map(opened ->
                        !year.isAfter(opened.plusYears(rules.contributionPeriodYears(request.isSpecifiedPlan()))))
                .orElse(true);
        Money basicRoomAvailable = ageEligible
                ? request.getPriorUnusedCesgRoom()
                        .plus(request.isResidentInCanada() ? rules.annualBasicCesgRoom() : Money.ZERO)
                : Money.ZERO;
        return RespYearWalk.Terms.builder()
                .grantPayable(withinContributionPeriod && request.isResidentInCanada() && ageEligible)
                .sixteenOrSeventeen(rules.age16And17Ages().contains(ageAtYearEnd))
                .basicRoomAvailable(basicRoomAvailable)
                .additional(additionalTier(request, year, prices))
                .bonds(learningBonds(request, year, prices))
                .build();
    }

    private RespYearWalk.@Nullable AdditionalTier additionalTier(
            RespRequest request, Year year, InflationIndex prices) {
        var income = request.findAdjustedFamilyIncome();
        if (!request.isSiblingsOnly() || income.isEmpty()) {
            return null;
        }
        if (!income.get().isGreaterThan(rules.firstThreshold(year, prices))) {
            return RespYearWalk.AdditionalTier.builder()
                    .rate(rules.additionalCesgTier1Rate())
                    .max(rules.additionalCesgTier1Max())
                    .build();
        }
        if (!income.get().isGreaterThan(rules.secondThreshold(year, prices))) {
            return RespYearWalk.AdditionalTier.builder()
                    .rate(rules.additionalCesgTier2Rate())
                    .max(rules.additionalCesgTier2Max())
                    .build();
        }
        return null;
    }

    private Grants grants(
            RespRequest request, Year year, InflationIndex prices, RespYearWalk.Walked walked, PlanLimits limits) {
        int ageAtYearEnd = year.getValue() - request.getBirthDate().getYear();
        var terms = grantTerms(request, year, prices);
        Money totalCesg = walked.basicCesg().plus(walked.additionalCesg());
        Money lifetimeCesgEnd = request.getPriorLifetimeCesg()
                .plus(totalCesg)
                .plus(walked.otherBasicCesg())
                .plus(walked.otherAdditionalCesg());
        Money clb = terms.bonds().stream().map(RespYearWalk.BondCredit::amount).collect(Money.summing());
        Money clbAdminFee =
                terms.bonds().stream().map(RespYearWalk.BondCredit::adminFee).collect(Money.summing());
        Money provincialGrant = request.isResidentInCanada() && limits.withinContributionPeriod()
                ? provincialGrants
                        .get(request.getProvince())
                        .grant(
                                year,
                                ageAtYearEnd,
                                walked.eligibleContributions(),
                                request.getPriorLifetimeProvincialGrants())
                : Money.ZERO;
        int yearsWithMin100End = request.findYearsWithMin100BeforeAge16().orElse(0)
                + (ageAtYearEnd < rules.age16And17Ages().getFirst()
                                && !walked.yearContributionsNotWithdrawn().isLessThan(rules.age16And17MinAnnual())
                        ? 1
                        : 0);
        return Grants.builder()
                .basicCesgRoomAvailable(terms.basicRoomAvailable())
                .basicCesg(walked.basicCesg())
                .additionalCesg(walked.additionalCesg())
                .totalCesg(totalCesg)
                .clb(clb)
                .clbAdminFee(clbAdminFee)
                .provincialGrant(provincialGrant)
                .totalGrants(totalCesg.plus(clb).plus(clbAdminFee).plus(provincialGrant))
                .assistedContributions(walked.assistedContributions())
                .contributionForFullBasicCesg(
                        contributionForFullBasicCesg(request, terms, walked, lifetimeCesgEnd, limits))
                .yearsWithMin100BeforeAge16End(yearsWithMin100End)
                .unusedBasicCesgRoomEnd(terms.basicRoomAvailable()
                        .minus(walked.basicCesg())
                        .minus(walked.otherBasicCesg())
                        .atLeastZero())
                .lifetimeCesgEnd(lifetimeCesgEnd)
                .lifetimeClbEnd(request.getPriorLifetimeClb().plus(clb))
                .build();
    }

    /**
     * The further contribution the basic grant left in the year is paid on, to the cent above: what s. 5(2)(b) leaves
     * of the year's room, within what the year's grants left of the $7,200 (s. 5(10)), the contribution within the
     * lifetime limit (CESR s. 4(1)(d)) and the 16-and-17 rule met (s. 4(1)(c)).
     */
    private Money contributionForFullBasicCesg(
            RespRequest request,
            RespYearWalk.Terms terms,
            RespYearWalk.Walked walked,
            Money lifetimeCesgEnd,
            PlanLimits limits) {
        boolean sixteenOrSeventeenMet = !terms.sixteenOrSeventeen()
                || !walked.contributionsBeforeYearOf16NotWithdrawn().isLessThan(rules.age16And17MinCumulative())
                || request.findYearsWithMin100BeforeAge16().orElse(0) >= rules.age16And17MinYears();
        if (!terms.grantPayable() || !sixteenOrSeventeenMet) {
            return Money.ZERO;
        }
        Money basicLeft = rules.annualBasicCesgMax()
                .min(terms.basicRoomAvailable())
                .minus(walked.basicCesg())
                .minus(walked.otherBasicCesg())
                .min(rules.lifetimeCesgMax().minus(lifetimeCesgEnd))
                .atLeastZero();
        return basicLeft
                .dividedBy(rules.basicCesgRate())
                .toMoney(Precision.CENTS, RoundingMode.UP)
                .min(limits.remainingLifetimeRoom());
    }

    /**
     * The Canada Learning Bonds the year carries (CESA s. 6(2)), a convention, the Act paying each for a benefit year
     * from July: the one beginning in July of the year, and for a beneficiary born from January to May also the one
     * begun the July before, their first. Each is in the CLB account from the first day of its benefit year, or of the
     * first whole month after the birth where that's later (another convention: the Act says when none is paid).
     */
    private List<RespYearWalk.BondCredit> learningBonds(RespRequest request, Year year, InflationIndex prices) {
        var bonds = new ArrayList<RespYearWalk.BondCredit>();
        if (!request.isClbDesignatedPlan()) {
            return bonds;
        }
        Money paid = request.getPriorLifetimeClb();
        if (bornBeforeJune(request.getBirthDate(), year)) {
            var bond = learningBond(
                    request,
                    year.minusYears(1),
                    request.findAdjustedFamilyIncome().orElse(null),
                    paid,
                    prices);
            bond.ifPresent(bonds::add);
            paid = paid.plus(bond.map(RespYearWalk.BondCredit::amount).orElse(Money.ZERO));
        }
        learningBond(
                        request,
                        year,
                        request.findBenefitYearAdjustedFamilyIncome().orElse(null),
                        paid,
                        prices)
                .ifPresent(bonds::add);
        return bonds;
    }

    private static boolean bornBeforeJune(LocalDate birthDate, Year year) {
        return Year.from(birthDate).equals(year) && birthDate.getMonthValue() < Month.JUNE.getValue();
    }

    /**
     * The bond for the benefit year beginning in July of {@code begins} (CESA s. 6(1), (2)): born after 2003 and
     * applied for before 21; less than 15 at the beginning of June before it, or born during it or that June, and a
     * qualified dependant for a whole month in it (Interpretation Act s. 35: a calendar month, so from the month after
     * the birth) on an income within the first threshold of the year it begins (s. 6(2.1) past three dependants). $500
     * for the first, with the $25 fee (CESR s. 15), $100 for each later one, within the $2,000 the benefit years give at
     * most. Born after 2003 and applied for before 21 never decide a year the thresholds are stored for: one under 15
     * before the benefit year is both.
     */
    private Optional<RespYearWalk.BondCredit> learningBond(
            RespRequest request, Year begins, @Nullable Money income, Money paid, InflationIndex prices) {
        LocalDate born = request.getBirthDate();
        LocalDate start = begins.atMonth(Month.JULY).atDay(1);
        LocalDate firstWholeMonth = born.withDayOfMonth(1).plusMonths(1);
        Money left = rules.clbLifetimeMax().minus(paid).atLeastZero();
        boolean eligible = request.isResidentInCanada()
                && request.isSiblingsOnly()
                && !Year.from(born).isBefore(rules.clbFirstEligibleBirthYear())
                && !Year.from(born).isAfter(request.getYear())
                && request.getYear().getValue() - born.getYear() <= rules.clbMaxApplicationAge()
                && born.plusYears(rules.clbMaxAgeAtBenefitYearStart() + 1L).isAfter(start.minusMonths(1))
                && firstWholeMonth.isBefore(start.plusYears(1))
                && left.isPositive()
                && income != null
                && withinBondThreshold(request, begins, income, prices);
        if (!eligible) {
            return Optional.empty();
        }
        boolean first = paid.isZero();
        return Optional.of(RespYearWalk.BondCredit.builder()
                .date(firstWholeMonth.isAfter(start) ? firstWholeMonth : start)
                .amount((first ? rules.clbFirstYearAmount() : rules.clbSubsequentYearAmount()).min(left))
                .adminFee(first && request.isIncludeClbAdminFee() ? rules.clbAdminFee() : Money.ZERO)
                .build());
    }

    private boolean withinBondThreshold(RespRequest request, Year begins, Money income, InflationIndex prices) {
        if (begins.isBefore(rules.firstStoredThresholds())) {
            throw new InvalidRequestException(List.of(ValidationError.of(
                    "birthDate",
                    "is in " + begins.plusYears(1) + " before June: the learning bond of the benefit year begun July "
                            + begins + " needs that year's thresholds, which aren't stored")));
        }
        Money firstThreshold = rules.firstThreshold(begins, prices);
        return request.getQualifiedDependants() <= 3
                ? !income.isGreaterThan(firstThreshold)
                : income.toWorking()
                        .isLessThan(largerFamilyThreshold(
                                firstThreshold, rules.clbFormula(begins, prices), request.getQualifiedDependants()));
    }

    /**
     * CESA s. 6(2)(a)(i)(B), (2.1): A + [(B + C + (D × E))/Y], A = F − (B/0.122), E the qualified dependants in excess
     * of two. The Act rounds no part of it, so the adjusted income is held to it as worked.
     */
    private static WorkingMoney largerFamilyThreshold(
            Money firstThreshold, RespRules.ClbFormula formula, int qualifiedDependants) {
        var a = firstThreshold.toWorking().minus(formula.b().dividedBy(formula.bDivisor()));
        var e = qualifiedDependants - 2L;
        return a.plus(formula.b().plus(formula.c()).plus(formula.d().times(e)).dividedBy(formula.y()));
    }

    /** Form T1E-OVP: the months' excesses added, at the 1% once. */
    private OverContributionTax overContributionTax(RespYearWalk.Walked walked) {
        var excessTax = MonthlyExcessTax.of(
                walked.monthEndExcess(),
                rules.overContributionTaxPerMonthRate(),
                MonthlyExcessTax.YearTax.ON_THE_TOTAL);
        List<MonthExcess> months = new ArrayList<>(12);
        for (int i = 0; i < excessTax.excess().size(); i++) {
            months.add(MonthExcess.builder()
                    .month(Month.of(i + 1))
                    .monthEndExcess(excessTax.excess().get(i))
                    .build());
        }
        return OverContributionTax.builder()
                .months(months)
                .totalExcess(excessTax.totalExcess())
                .tax(excessTax.yearTax())
                .yearEndExcess(walked.monthEndExcess().getLast())
                .build();
    }

    private static EapApportionment eapApportionment(RespRequest request, RespYearWalk.Walked walked) {
        return EapApportionment.builder()
                .totalEap(request.getWithdrawals().stream()
                        .filter(w -> w.getType() == Withdrawal.Type.EAP)
                        .map(Withdrawal::getAmount)
                        .collect(Money.summing()))
                .clbPortion(walked.clbPortion())
                .cesgPortion(walked.cesgPortion())
                .provincialGrantPortion(walked.provincialGrantPortion())
                .incomePortion(walked.incomePortion())
                .grantRepayment(walked.grantRepayment())
                .clbRepayment(walked.clbRepayment())
                .build();
    }

    private AipTax calculateAipTax(RespRequest request) {
        Money totalAip = request.getWithdrawals().stream()
                .filter(w -> w.getType() == Withdrawal.Type.AIP)
                .map(Withdrawal::getAmount)
                .collect(Money.summing());
        Money lifetimeRemaining = rules.aipRrspRolloverLifetimeMax()
                .minus(request.getPriorAipRrspReductionsUsed())
                .atLeastZero();
        Money reduction = request.isEligibleForAipRrspRollover()
                ? totalAip.min(request.getAipRrspRolloverDeducted()).min(lifetimeRemaining)
                : Money.ZERO;
        Money taxableAip = totalAip.minus(reduction).atLeastZero();
        Money additionalTax =
                taxableAip.times(rules.aipAdditionalTaxRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return AipTax.builder()
                .totalAip(totalAip)
                .rrspRolloverReduction(reduction)
                .taxableAip(taxableAip)
                .additionalTax(additionalTax)
                .build();
    }
}
