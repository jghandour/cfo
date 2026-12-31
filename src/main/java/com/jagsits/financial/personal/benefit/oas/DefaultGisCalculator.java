package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.IndexedByQuarter;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The GIS from reference/oas/<year>.json, each quarter's amounts as {@link QuarterlyGis} has them: the base part and
 * the top-up, each reduced by income at its own rate (OAS Act s. 12, 12.1). Each person's income counts less their
 * employment exemption (s. 2), not below zero. Monthly incomes are rounded down to the Act's $2 or $4 steps, so the
 * benefits fall in $1 steps; each part is paid to the cent (half up).
 */
@RequiredArgsConstructor
class DefaultGisCalculator implements GisCalculator {

    static final BigDecimal TWELVE = BigDecimal.valueOf(12);
    static final BigDecimal TWENTY_FOUR = BigDecimal.valueOf(24);
    static final Money TWO = Money.of(2);
    private static final Money THREE = Money.of(3);
    static final Money FOUR = Money.of(4);

    private final TablesByYear tablesUsed = new TablesByYear();

    private final IndexedByQuarter<OasTables> byQuarter;
    private final QuarterlyGis quarterly;
    private final ByProvince<ProvincialGisSupplement> supplements;

    private final String engineVersion;

    @Override
    public GisResponse calculate(GisRequest request) {
        YearMonth month = request.askedMonth();
        var withMonth = request.findMonth().filter(month::equals).isPresent() ? request : request.withMonth(month);
        var prices = withMonth.inflation();
        var gis = quarterly.forMonth(month, prices).getGis();
        var asked = IncomeForTheGis.resolved(withMonth, gis.getUnusedDividendTaxCreditFactor());
        var estimates = estimates(asked);
        var provincialEstimates = provincialEstimates(asked);
        var months = new ArrayList<GisMonth>(12);
        Year askedYear = Year.from(month);
        for (int m = 1; m <= 12; m++) {
            YearMonth each = askedYear.atMonth(m);
            months.add(month(asked, estimates, provincialEstimates, each, prices));
        }
        var overpaid = request.findPaid().isPresent()
                ? GisAdjustment.overpaid(
                        request, asked, months, gis, supplements.get(asked.getProvince()), this::calculate)
                : null;
        var withholding = request.findRecovering()
                .map(r -> GisAdjustment.withheld(
                        r, month, months, m -> pensionPaid(asked, m, prices), supplements.get(asked.getProvince())))
                .orElse(null);
        var at = months.get(month.getMonthValue() - 1);
        boolean byMonth = request.findPersonalInformation().isPresent();
        var counted =
                askedCounted(asked, month, quarterly.forMonth(month, prices).getGis());
        var annualGis = GisAmounts.NONE;
        Money annualProvincial = Money.ZERO;
        boolean pensioner = request.getApplicant() == GisRequest.Applicant.PENSIONER;
        for (int i = 0; i < months.size(); i++) {
            var each = months.get(i);
            annualGis = annualGis.plus(each.gis());
            if (pensioner) {
                annualProvincial = annualProvincial.plus(each.provincialSupplement());
            }
        }
        return GisResponse.builder()
                .engine(Engine.of(engineVersion, tablesRead(months)))
                .year(askedYear)
                .month(month)
                .employmentExemption(cents(counted.exemption()))
                .countedIncome(cents(counted.income()))
                .monthly(at.gis())
                .annual(annualGis)
                .allowance(allowance(months, at, GisMonth::findAllowance, true))
                .spouseAllowance(allowance(months, at, GisMonth::findSpouseAllowance, byMonth))
                .survivorAllowance(allowance(months, at, GisMonth::findSurvivorAllowance, byMonth))
                .provincialSupplement(
                        pensioner
                                ? ProvincialSupplement.builder()
                                        .monthly(at.provincialSupplement())
                                        .annual(annualProvincial)
                                        .build()
                                : null)
                .estimatedIncome(estimates.shownOwn())
                .spouseEstimatedIncome(estimates.shownSpouse())
                .provincialEstimatedIncome(provincialEstimates.shownOwn())
                .spouseProvincialEstimatedIncome(provincialEstimates.shownSpouse())
                .months(withholding == null ? months : withholding.months())
                .overpaid(overpaid)
                .recovering(withholding == null ? null : withholding.left())
                .build();
    }

    /**
     * The applicant's own pension for a month, as the supplement's formula reads it (s. 12(5)): for a month a pension is
     * paid them, from the facts where the request gives them, else a pensioner's every month.
     */
    private Money pensionPaid(GisRequest request, YearMonth month, InflationIndex prices) {
        boolean paid = request.findPersonalInformation()
                .map(f -> GisEligibility.alive(f, month) && GisEligibility.pensionPaid(f, month))
                .orElse(request.getApplicant() == GisRequest.Applicant.PENSIONER);
        if (!paid) {
            return Money.ZERO;
        }
        var reference = quarterly.forMonth(month, prices);
        int full = reference.getFullResidencyYears();
        int years = Math.min(full, residenceYears(request, reference));
        Money fullPension = fullOasPension(request, reference, month);
        return request.findOasPension()
                .orElseGet(
                        () -> fullPension.times(years).dividedBy(full).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    /**
     * An Allowance's asked month and year: where the asked month has one, or with {@code anyMonth} where a month of the
     * year does (the facts' case changing by month).
     */
    private static @Nullable Allowance allowance(
            List<GisMonth> months, GisMonth at, Function<GisMonth, Optional<AllowanceAmounts>> of, boolean anyMonth) {
        var atAmount = of.apply(at);
        boolean found = atAmount.isPresent();
        if (!found && !anyMonth) {
            return null;
        }
        var annual = AllowanceAmounts.NONE;
        for (int i = 0; i < months.size(); i++) {
            var each = of.apply(months.get(i));
            if (each.isPresent()) {
                found = true;
                annual = annual.plus(each.get());
            }
        }
        if (!found) {
            return null;
        }
        return Allowance.builder()
                .monthly(atAmount.orElse(AllowanceAmounts.NONE))
                .annual(annual)
                .build();
    }

    /** Each statement as it applies in the asked month's payment period (OAS Act s. 14(2) to (7)). */
    private static Estimates estimates(GisRequest asked) {
        var period = BenefitYear.of(asked.getMonth());
        return Estimates.builder()
                .own(asked.findEstimatedIncome()
                        .flatMap(s -> StatementOfEstimatedIncome.in(period, s))
                        .orElse(null))
                .spouse(asked.findSpouseEstimatedIncome()
                        .flatMap(s -> StatementOfEstimatedIncome.in(period, s))
                        .orElse(null))
                .build();
    }

    /** Each statement's own for the province's top-up, where the province's Act gives one. */
    private ProvincialEstimates provincialEstimates(GisRequest asked) {
        var period = BenefitYear.of(asked.getMonth());
        var province = supplements.get(asked.getProvince());
        return ProvincialEstimates.builder()
                .own(asked.findProvincialEstimatedIncome()
                        .flatMap(s -> province.estimate(period, s))
                        .orElse(null))
                .spouse(asked.findSpouseProvincialEstimatedIncome()
                        .flatMap(s -> province.estimate(period, s))
                        .orElse(null))
                .build();
    }

    @Builder(toBuilder = true)
    private record ProvincialEstimates(
            ProvincialGisSupplement.@Nullable InPlace own, ProvincialGisSupplement.@Nullable InPlace spouse) {

        InMonth apply(InMonth base, YearMonth month) {
            return inPlace(base, month, own, spouse);
        }

        ProvincialGisSupplement.@Nullable Estimate shownOwn() {
            return own == null ? null : own.shown();
        }

        ProvincialGisSupplement.@Nullable Estimate shownSpouse() {
            return spouse == null ? null : spouse.shown();
        }
    }

    @Builder(toBuilder = true)
    private record Estimates(
            StatementOfEstimatedIncome.@Nullable InPlace own, StatementOfEstimatedIncome.@Nullable InPlace spouse) {

        static final Estimates NONE = Estimates.builder().build();

        InMonth apply(InMonth base, YearMonth month) {
            return inPlace(base, month, own, spouse);
        }

        @Nullable
        Estimate shownOwn() {
            return own == null ? null : own.shown();
        }

        @Nullable
        Estimate shownSpouse() {
            return spouse == null ? null : spouse.shown();
        }
    }

    /**
     * Each one's statement applying in the month, in place of the base year's income and employment income: on the
     * request at the cent, the income unrounded beside it.
     */
    private static InMonth inPlace(
            InMonth base, YearMonth month, @Nullable IncomeInPlace own, @Nullable IncomeInPlace spouse) {
        var ownApplying = own != null && own.appliesIn(month) ? own : null;
        var spouseApplying = spouse != null && spouse.appliesIn(month) ? spouse : null;
        if (ownApplying == null && spouseApplying == null) {
            return base;
        }
        var request = base.request().toBuilder();
        var applied = base.toBuilder();
        if (ownApplying != null) {
            request.income(ownApplying.shownIncome()).employmentIncome(ownApplying.employmentIncome());
            applied.income(ownApplying.income());
        }
        if (spouseApplying != null) {
            request.spouseIncome(spouseApplying.shownIncome())
                    .spouseEmploymentIncome(spouseApplying.employmentIncome());
            applied.spouseIncome(spouseApplying.income());
        }
        return applied.request(request.build()).build();
    }

    /**
     * The request as of a month, and each one's income in it unrounded: a statement of estimated income's where one
     * applies (its pension income annualized, s. 14(2)(a)), which the request's income shows at the cent.
     */
    @Builder(toBuilder = true)
    private record InMonth(GisRequest request, WorkingMoney income, WorkingMoney spouseIncome) {
        InMonth {
            requireNonNull(request);
            requireNonNull(income);
            requireNonNull(spouseIncome);
        }

        static InMonth of(GisRequest request) {
            return InMonth.builder()
                    .request(request)
                    .income(request.getIncome().toWorking())
                    .spouseIncome(request.getSpouseIncome().toWorking())
                    .build();
        }
    }

    /**
     * The request as of a month of the asked month's calendar year: its benefit year's base year's incomes, the
     * request's own (a statement of estimated income's from the first month it applies to) or, for the other benefit
     * year the calendar year spans, otherBaseYear's (spouseBenefitInPeriod being the asked month's period's where the
     * request gives it; worked out from the facts, it is the month's own); a spouse a pensioner from
     * spousePensionFrom.
     */
    private static InMonth asOf(GisRequest asked, YearMonth month, Estimates estimates) {
        boolean inPeriod = BenefitYear.of(month).equals(BenefitYear.of(asked.getMonth()));
        boolean spouseBecomesPensioner = asked.findSpousePensionFrom()
                .filter(from -> !month.isBefore(from))
                .isPresent();
        if (inPeriod && !spouseBecomesPensioner && month.equals(asked.getMonth())) {
            return estimates.apply(InMonth.of(asked), month);
        }
        GisRequest.GisRequestBuilder request;
        if (inPeriod) {
            request = asked.toBuilder();
        } else {
            request = asked.findOtherBaseYear()
                    .map(o -> asked.toBuilder()
                            .income(o.getIncome())
                            .employmentIncome(o.getEmploymentIncome())
                            .spouseIncome(o.getSpouseIncome())
                            .spouseEmploymentIncome(o.getSpouseEmploymentIncome()))
                    .orElseGet(asked::toBuilder)
                    .spouseBenefitInPeriod(
                            asked.findPersonalInformation().isPresent() && asked.isSpouseBenefitInPeriod());
        }
        if (spouseBecomesPensioner) {
            request.spouse(GisRequest.Spouse.RECEIVES_OAS).spousePensionFrom(null);
        }
        request.month(month);
        var at = InMonth.of(request.build());
        return inPeriod ? estimates.apply(at, month) : at;
    }

    /** A month of the asked month's calendar year: its case from the facts where the request gives them, else as given. */
    private GisMonth month(
            GisRequest asked,
            Estimates estimates,
            ProvincialEstimates provincialEstimates,
            YearMonth month,
            InflationIndex prices) {
        var facts = asked.findPersonalInformation();
        if (facts.isEmpty()) {
            return asGiven(asked, estimates, provincialEstimates, month, prices);
        }
        var eligibility = new GisEligibility(byQuarter.published());
        var applicant = facts.get();
        if (!GisEligibility.alive(applicant, month)) {
            return none(month, Eligibility.NONE, false);
        }
        if (GisEligibility.pensionPaid(applicant, month)) {
            return eligibility.supplementPayable(applicant, month)
                    ? supplement(asked, estimates, provincialEstimates, month, prices, eligibility)
                    : none(month, Eligibility.NONE, false);
        }
        var spouse = asked.findSpouseInformation();
        // s. 19(1), (5), (6)(b): for a month without a pension, the spouse alive and paid the pension with a supplement
        // payable; a survivor from the month after the spouse's death (s. 21(6)), the late spouse's or the spouse's.
        boolean pensionerSpouse = spouse.filter(s -> GisEligibility.alive(s, month)
                        && GisEligibility.pensionPaid(s, month)
                        && eligibility.supplementPayable(s, month))
                .isPresent();
        var death = asked.findDeceasedSpouse()
                .map(GisRequest.DeceasedSpouse::getDateOfDeath)
                .or(() -> spouse.flatMap(GisRequest.PersonalInformation::findDateOfDeath))
                .orElse(null);
        boolean survivor = death != null && GisEligibility.survivorIn(applicant, death, month);
        var pensionerApproved = spouse.flatMap(eligibility::pensionApproved)
                .or(() -> asked.findDeceasedSpouse().flatMap(GisEligibility::pensionApproved))
                .orElse(null);
        if (!(pensionerSpouse || survivor) || !eligibility.allowanceAge(applicant, month)) {
            return none(month, Eligibility.NONE, false);
        }
        if (pensionerSpouse && eligibility.qualifiesForAllowance(applicant, pensionerApproved, null, month)) {
            return allowanceMonth(asked, estimates, month, prices);
        }
        if (survivor && eligibility.qualifiesForAllowance(applicant, pensionerApproved, death, month)) {
            return asGiven(
                            asked.withApplicant(GisRequest.Applicant.SURVIVOR),
                            estimates,
                            provincialEstimates,
                            month,
                            prices)
                    .withEligibility(Eligibility.NONE.withBenefit(Benefit.ALLOWANCE_FOR_THE_SURVIVOR));
        }
        return none(month, Eligibility.NONE, true);
    }

    /**
     * A pensioner's supplement, the spouse's case worked out; the province's top-up only where they reside in Canada on
     * the day of the month its Act tests.
     */
    private GisMonth supplement(
            GisRequest asked,
            Estimates estimates,
            ProvincialEstimates provincialEstimates,
            YearMonth month,
            InflationIndex prices,
            GisEligibility eligibility) {
        var paid = spouseCase(asked, estimates, month, prices, eligibility);
        var gis = asGiven(
                asked.toBuilder()
                        .spouse(paid.spouse())
                        .spousePensionFrom(paid.spousePensionFrom())
                        .spouseBenefitInPeriod(paid.spouseBenefitInPeriod())
                        .build(),
                estimates,
                provincialEstimates,
                month,
                prices);
        var province = supplements.get(asked.getProvince());
        return gis.toBuilder()
                .eligibility(paid)
                .provincialSupplement(
                        GisEligibility.residesInCanada(asked.getPersonalInformation(), province.residenceDay(month))
                                ? gis.provincialSupplement()
                                : Money.ZERO)
                .build();
    }

    /** s. 22(3), 22.1(2): the applicant's Allowance on the couple's income, the spouse the pensioner. */
    private GisMonth allowanceMonth(GisRequest asked, Estimates estimates, YearMonth month, InflationIndex prices) {
        var reference = quarterly.forMonth(month, prices);
        var counted = countedIncome(asOf(asked, month, estimates), reference.getGis());
        var allowance = spouseAllowance(
                reference,
                counted.own().plus(counted.spouse()),
                specialQualifyingFactor(reference, residenceYears(asked, reference)));
        return none(
                        month,
                        Eligibility.NONE.withBenefit(Benefit.ALLOWANCE).withSpouse(GisRequest.Spouse.RECEIVES_OAS),
                        true)
                .withAllowance(allowance.shown());
    }

    /**
     * A month the applicant is paid no amount, the tables read where it was decided on them (an Allowance's age reached,
     * its other tests not met).
     */
    private GisMonth none(YearMonth month, Eligibility eligibility, boolean decided) {
        return GisMonth.builder()
                .month(month)
                .eligibility(eligibility)
                .gis(GisAmounts.NONE)
                .provincialSupplement(Money.ZERO)
                .gisTables(decided ? byQuarter.used(month) : TablesUsed.NONE)
                .provincialTables(TablesUsed.NONE)
                .build();
    }

    /**
     * A pensioner's spouse in the month: paid the pension (s. 12(1)(b)(ii)); qualified for the Allowance (s. 22(2), the
     * supplement Part II's where their income gives none, s. 22(5)); or without a pension (s. 12(6)(b)), with the first
     * later month of the payment period one may be paid to them (none after the month of their death, s. 8(3)) and
     * whether a benefit may be for another month of the period (s. 12.1(1)'s C).
     */
    private Eligibility spouseCase(
            GisRequest asked, Estimates estimates, YearMonth month, InflationIndex prices, GisEligibility eligibility) {
        var pensioner = Eligibility.NONE.withBenefit(Benefit.GIS);
        var found = asked.findSpouseInformation().filter(s -> GisEligibility.alive(s, month));
        if (found.isEmpty()) {
            return pensioner;
        }
        var spouse = found.get();
        if (GisEligibility.pensionPaid(spouse, month)) {
            return pensioner.withSpouse(GisRequest.Spouse.RECEIVES_OAS);
        }
        var status = eligibility.qualifiesForAllowance(
                        spouse,
                        eligibility
                                .pensionApproved(asked.getPersonalInformation())
                                .orElse(null),
                        null,
                        month)
                ? GisRequest.Spouse.RECEIVES_ALLOWANCE
                : GisRequest.Spouse.WITHOUT_OAS;
        return pensioner.toBuilder()
                .spouse(status)
                .spousePensionFrom(BenefitYear.of(month).months().stream()
                        .filter(later -> later.isAfter(month)
                                && GisEligibility.alive(spouse, later)
                                && GisEligibility.pensionPaid(spouse, later))
                        .findFirst()
                        .orElse(null))
                .spouseBenefitInPeriod(BenefitYear.of(month).months().stream()
                        .filter(other -> !other.equals(month))
                        .anyMatch(other -> spouseBenefit(asked, spouse, estimates, other, prices, eligibility)))
                .build();
    }

    /**
     * A benefit may be paid to the spouse for the month: their pension, the Allowance (the applicant paid the pension
     * with a supplement payable, s. 19(6)(b)) or, after the applicant's death, the Allowance for the Survivor, each on
     * the period's incomes.
     */
    private boolean spouseBenefit(
            GisRequest asked,
            GisRequest.PersonalInformation spouse,
            Estimates estimates,
            YearMonth month,
            InflationIndex prices,
            GisEligibility eligibility) {
        if (!GisEligibility.alive(spouse, month)) {
            return false;
        }
        if (GisEligibility.pensionPaid(spouse, month)) {
            return true;
        }
        var applicant = asked.getPersonalInformation();
        if (GisEligibility.alive(applicant, month)) {
            if (!GisEligibility.pensionPaid(applicant, month)
                    || !eligibility.supplementPayable(applicant, month)
                    || !eligibility.qualifiesForAllowance(
                            spouse, eligibility.pensionApproved(applicant).orElse(null), null, month)) {
                return false;
            }
            var reference = quarterly.forMonth(month, prices);
            return spouseAllowanceIn(
                            asked,
                            estimates,
                            month,
                            prices,
                            specialQualifyingFactor(reference, spouseResidenceYears(asked, reference)))
                    .isPositive();
        }
        var death = applicant.findDateOfDeath().orElse(null);
        if (death == null
                || !GisEligibility.survivorIn(spouse, death, month)
                || !eligibility.qualifiesForAllowance(
                        spouse, eligibility.pensionApproved(applicant).orElse(null), death, month)) {
            return false;
        }
        var reference = quarterly.forMonth(month, prices);
        var counted = countedIncome(asOf(asked, month, estimates), reference.getGis());
        return survivorAllowance(
                        reference,
                        counted.spouse(),
                        specialQualifyingFactor(reference, spouseResidenceYears(asked, reference)))
                .total()
                .isPositive();
    }

    /**
     * A month of the asked month's calendar year, its case as the request gives it: the GIS and the Allowances on its
     * incomes (a statement of estimated income's where it applies), and the province's top-up on the income its Act
     * reads: the base year's or its own statement's, or the GIS's.
     */
    private GisMonth asGiven(
            GisRequest asked,
            Estimates estimates,
            ProvincialEstimates provincialEstimates,
            YearMonth month,
            InflationIndex prices) {
        var at = asOf(asked, month, estimates);
        var request = at.request();
        var reference = quarterly.forMonth(month, prices);
        var gis = reference.getGis();
        var gisTables = byQuarter.used(month);
        if (request.getApplicant() == GisRequest.Applicant.SURVIVOR) {
            return GisMonth.builder()
                    .month(month)
                    .gis(GisAmounts.NONE)
                    .survivorAllowance(survivorAllowance(
                            reference,
                            countedIncome(at, gis).own(),
                            specialQualifyingFactor(reference, residenceYears(request, reference))))
                    .provincialSupplement(Money.ZERO)
                    .gisTables(gisTables)
                    .provincialTables(TablesUsed.NONE)
                    .build();
        }
        var counted = countedIncome(at, gis);
        Factor spouseFactor = specialQualifyingFactor(reference, spouseResidenceYears(request, reference));
        var spouseAllowance = request.getSpouse() == GisRequest.Spouse.RECEIVES_ALLOWANCE
                ? spouseAllowance(reference, counted.own().plus(counted.spouse()), spouseFactor)
                : WorkingAllowance.NONE;
        // s. 22(5): no Allowance for the month (the couple's income gives none), Part II's supplement.
        var gisCase = request.getSpouse() == GisRequest.Spouse.RECEIVES_ALLOWANCE && !spouseAllowance.isPositive()
                ? GisCase.SPOUSE_NOT_PENSIONER
                : request.getSpouse().gisCase();
        boolean sameQuarterPension = sameQuarterSpousePension(request, month);
        boolean topUp = switch (request.getSpouse()) {
            case WITHOUT_OAS -> topUpDetermined(request, month);
            // s. 22(5)'s Part II supplement: s. 12.1(2) gives a top-up when a pension may be paid to the spouse for a
            // later month of the same payment quarter; else s. 12.1(1)'s C (b) gives one only where the spouse may be
            // paid no benefit for any month of the payment period, their Allowance nil all of it among them (before any
            // spousePensionFrom, already checked by spouseCase when personalInformation is given).
            case RECEIVES_ALLOWANCE ->
                spouseAllowance.isPositive()
                        || sameQuarterPension
                        || (topUpDetermined(request, month)
                                && (request.findPersonalInformation().isPresent()
                                        || BenefitYear.of(month).months().stream()
                                                .filter(other -> asked.findSpousePensionFrom()
                                                        .map(other::isBefore)
                                                        .orElse(true))
                                                .noneMatch(other -> spouseAllowanceIn(
                                                                asked, estimates, other, prices, spouseFactor)
                                                        .isPositive())));
            case NONE, RECEIVES_OAS -> true;
        };
        var amounts = supplement(
                request,
                reference,
                gisCase,
                counted,
                SpouseSupplement.builder()
                        .allowance(spouseAllowance.total())
                        .factor(spouseFactor)
                        .topUp(topUp)
                        .partTwoTopUp(sameQuarterPension)
                        .build());
        var province = supplements.get(request.getProvince());
        boolean recipient = amounts.total().isPositive();
        return GisMonth.builder()
                .month(month)
                .gis(amounts)
                .spouseAllowance(
                        request.getSpouse() == GisRequest.Spouse.RECEIVES_ALLOWANCE ? spouseAllowance.shown() : null)
                .provincialSupplement(
                        recipient
                                ? province.monthly(
                                        month,
                                        ProvincialGisSupplement.Income.builder()
                                                .provincial(provincialIncome(
                                                        provincialRequest(asked, provincialEstimates, month),
                                                        gis,
                                                        gisCase))
                                                .counted(gisCase.counted(counted.own(), counted.spouse()))
                                                .build(),
                                        gisCase,
                                        request.isSpouseReceivesProvincialSupplement(),
                                        fullOasPension(request, reference, month),
                                        prices)
                                : Money.ZERO)
                .gisTables(gisTables)
                .provincialTables(recipient ? province.tablesUsed(month) : TablesUsed.NONE)
                .build();
    }

    private WorkingAllowance spouseAllowanceIn(
            GisRequest asked, Estimates estimates, YearMonth month, InflationIndex prices, Factor spouseFactor) {
        var reference = quarterly.forMonth(month, prices);
        var counted = countedIncome(asOf(asked, month, estimates), reference.getGis());
        return spouseAllowance(reference, counted.own().plus(counted.spouse()), spouseFactor);
    }

    /**
     * The request as of the month on the base year's incomes, or in the asked month's payment period the province's own
     * statements' where they apply.
     */
    private static InMonth provincialRequest(
            GisRequest asked, ProvincialEstimates provincialEstimates, YearMonth month) {
        var base = asOf(asked, month, Estimates.NONE);
        return BenefitYear.of(month).equals(BenefitYear.of(asked.getMonth()))
                ? provincialEstimates.apply(base, month)
                : base;
    }

    private static WorkingMoney provincialIncome(InMonth base, OasTables.Gis gis, GisCase gisCase) {
        var counted = countedIncome(base, gis);
        return gisCase.counted(counted.own(), counted.spouse());
    }

    @Builder(toBuilder = true)
    private record SpouseSupplement(WorkingMoney allowance, Factor factor, boolean topUp, boolean partTwoTopUp) {

        SpouseSupplement {
            requireNonNull(allowance);
            requireNonNull(factor);
        }
    }

    /**
     * The pensioner's supplement in the case: with a spouse on the Allowance, s. 22(2)'s, or Part II's less the
     * Allowance where the two together come to less by reason of the joint income (s. 22(6)).
     */
    private static GisAmounts supplement(
            GisRequest request, OasTables reference, GisCase gisCase, Counted counted, SpouseSupplement spouse) {
        var amounts = amounts(
                request,
                reference,
                gisCase,
                gisCase.counted(counted.own(), counted.spouse()),
                spouse.factor(),
                spouse.topUp());
        var partTwo = gisCase.partTwo();
        if (partTwo.isPresent()) {
            // Part II's: s. 12.1(2) gives a top-up when a pension may be paid to the spouse for a later month of the
            // same payment quarter; else the spouse is paid the Allowance, so s. 12.1(1)'s C has no words.
            var instead = amounts(
                    request,
                    reference,
                    partTwo.get(),
                    partTwo.get().counted(counted.own(), counted.spouse()),
                    spouse.factor(),
                    spouse.partTwoTopUp());
            if (amounts.total()
                            .toWorking()
                            .plus(spouse.allowance())
                            .isLessThan(instead.total().toWorking())
                    && shortByReasonOfIncome(
                            request, reference, gisCase, partTwo.get(), spouse.factor(), spouse.partTwoTopUp())) {
                return less(instead, spouse.allowance());
            }
        }
        return amounts;
    }

    /**
     * s. 22(6): "where, by reason of the amount of the monthly joint income", the two come to less than Part II's: only
     * where at nil joint income, the factors the same, they wouldn't (a spouse's special qualifying factor isn't
     * income).
     */
    private static boolean shortByReasonOfIncome(
            GisRequest request,
            OasTables reference,
            GisCase gisCase,
            GisCase partTwo,
            Factor spouseFactor,
            boolean partTwoTopUp) {
        WorkingMoney atNil = amounts(request, reference, gisCase, WorkingMoney.ZERO, spouseFactor, true)
                .total()
                .toWorking()
                .plus(spouseAllowance(reference, WorkingMoney.ZERO, spouseFactor)
                        .total());
        return !atNil.isLessThan(amounts(request, reference, partTwo, WorkingMoney.ZERO, spouseFactor, partTwoTopUp)
                .total()
                .toWorking());
    }

    /**
     * The asked month's: from the facts, the couple's while the spouse is alive in it (s. 12(6)(b), 22(1) "monthly
     * joint income"; any couple's case counts both), else the applicant's own (s. 12(6)(a), 15(7.1), 22(1) "monthly
     * income of a survivor"); as the request gives the case, its own.
     */
    private static Counted askedCounted(GisRequest asked, YearMonth month, OasTables.Gis gis) {
        if (asked.findSpouseInformation()
                .filter(s -> GisEligibility.alive(s, month))
                .isEmpty()) {
            return countedIncome(InMonth.of(asked), gis);
        }
        return countedIncome(
                InMonth.of(
                        asked.toBuilder().spouse(GisRequest.Spouse.WITHOUT_OAS).build()),
                gis);
    }

    /**
     * Each one's income less their employment exemption (s. 2 "income" (b.1)), not below zero, and the exemptions the
     * applicant's case counts.
     */
    private static Counted countedIncome(InMonth at, OasTables.Gis gis) {
        GisRequest request = at.request();
        WorkingMoney exemption = employmentExemption(gis, request.getEmploymentIncome());
        WorkingMoney spouseExemption = employmentExemption(gis, request.getSpouseEmploymentIncome());
        var gisCase = request.getApplicant() == GisRequest.Applicant.SURVIVOR
                ? GisCase.SINGLE
                : request.getSpouse().gisCase();
        WorkingMoney own = at.income().minus(exemption).atLeastZero();
        WorkingMoney spouse = at.spouseIncome().minus(spouseExemption).atLeastZero();
        return Counted.builder()
                .own(own)
                .spouse(spouse)
                .income(gisCase.counted(own, spouse))
                .exemption(gisCase.counted(exemption, spouseExemption))
                .build();
    }

    @Builder(toBuilder = true)
    private record Counted(WorkingMoney own, WorkingMoney spouse, WorkingMoney income, WorkingMoney exemption) {
        Counted {
            requireNonNull(own);
            requireNonNull(spouse);
            requireNonNull(income);
            requireNonNull(exemption);
        }
    }

    /** s. 12(1)(b)(i), 12.1(2): a pension may be paid to the spouse for a later month of the same payment quarter. */
    private static boolean sameQuarterSpousePension(GisRequest request, YearMonth month) {
        return request.findSpousePensionFrom()
                .filter(month::isBefore)
                .filter(from -> QuarterlyPension.quarterOf(from).equals(QuarterlyPension.quarterOf(month)))
                .isPresent();
    }

    /**
     * The pensioner of a spouse without a pension in the month: s. 12.1(1)'s top-up is determined only where its C has
     * words, (b): a spouse "to whom no benefit may be paid for any month in the current payment period". Where a
     * pension may be paid to the spouse for a later month of the payment quarter, the pensioner is s. 12(1)(b)(i)'s,
     * and s. 12.1(2)'s top-up (its A (a) and its C) is the same amount.
     */
    private static boolean topUpDetermined(GisRequest request, YearMonth month) {
        if (sameQuarterSpousePension(request, month)) {
            return true;
        }
        boolean pensionInPeriod = request.findSpousePensionFrom()
                .filter(month::isBefore)
                .filter(from -> BenefitYear.of(from).equals(BenefitYear.of(month)))
                .isPresent();
        return !pensionInPeriod && !request.isSpouseBenefitInPeriod();
    }

    private static GisAmounts amounts(
            GisRequest request,
            OasTables reference,
            GisCase gisCase,
            WorkingMoney annual,
            Factor spouseFactor,
            boolean determined) {
        var gis = reference.getGis();
        var level = gisCase.rates(gis.getSingle(), gis.getSpouseReceivesOas(), gis.getSpouseWithoutOas());
        int full = reference.getFullResidencyYears();
        int years = Math.min(full, residenceYears(request, reference));
        Factor factor = specialQualifyingFactor(reference, years);
        // s. 12(5), 22(2): (A - B) × C, A the maximum and the full monthly pension, B the pensioner's own without a
        // deferral's increase (s. 2.1(2)), C the special qualifying factor.
        Money fullPension = fullOasPension(request, reference, request.getMonth());
        Money ownPension = request.findOasPension()
                .orElseGet(
                        () -> fullPension.times(years).dividedBy(full).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        Money baseMaximum = level.getMaximumMonthly()
                .minus(level.getTopUpMaximumMonthly())
                .plus(fullPension.minus(ownPension))
                .times(factor)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money base = baseMaximum
                .minus(gisCase.baseReduction(annual, reference.getMaximumMonthly(), factor, spouseFactor))
                .atLeastZero();
        // s. 12.1, 22.1(1): A × B, B the special qualifying factor.
        Money topUpMaximum =
                level.getTopUpMaximumMonthly().times(factor).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money overExemption = gisCase.topUpIncome(annual, gis.getTopUpExemptionSingle(), gis.getTopUpExemptionCouple());
        Money topUp = topUpMaximum
                .minus(overExemption.times(gis.getTopUpReductionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .atLeastZero();
        return GisAmounts.builder()
                .base(base)
                .topUp(determined ? topUp : Money.ZERO)
                .build();
    }

    /** s. 2 "special qualifying factor". */
    private static Factor specialQualifyingFactor(OasTables reference, int years) {
        int qualified = reference.getMinimumResidencyYears();
        return years >= qualified ? Factor.ONE : Factor.of(years).dividedBy(Factor.of(qualified));
    }

    /**
     * The full monthly OAS pension for the pensioner, including s. 7(5)'s 10% increase from the month after the month
     * the pensioner attains 75 when {@code personalInformation} is given and {@code fullOasPension} is left out.
     */
    private static Money fullOasPension(GisRequest request, OasTables reference, YearMonth month) {
        return request.findFullOasPension().orElseGet(() -> {
            Money base = reference.getMaximumMonthly();
            boolean older = request.findPersonalInformation()
                    .filter(info ->
                            month.isAfter(YearMonth.from(info.getBirthDate().plusYears(reference.getOlderAge()))))
                    .isPresent();
            return older ? cents(base.toWorking().times(Rate.ONE.plus(reference.getOlderIncreaseRate()))) : base;
        });
    }

    private static int residenceYears(GisRequest request, OasTables reference) {
        return request.findResidencyYears()
                .orElseGet(() -> request.findPersonalInformation()
                        .map(info -> info.findResidencyYears().orElse(reference.getFullResidencyYears()))
                        .orElse(reference.getFullResidencyYears()));
    }

    private static int spouseResidenceYears(GisRequest request, OasTables reference) {
        return request.findSpouseResidencyYears()
                .orElseGet(() -> request.findSpouseInformation()
                        .map(info -> info.findResidencyYears().orElse(reference.getFullResidencyYears()))
                        .orElse(reference.getFullResidencyYears()));
    }

    /**
     * s. 22(6)'s Part II supplement less the Allowance, which the Act pays as one amount: taken off the base first,
     * then the top-up.
     */
    private static GisAmounts less(GisAmounts partTwo, WorkingMoney allowance) {
        WorkingMoney base = partTwo.base().toWorking();
        return GisAmounts.builder()
                .base(cents(base.minus(allowance).atLeastZero()))
                .topUp(cents(
                        partTwo.topUp().toWorking().minus(allowance.minus(base).atLeastZero())))
                .build();
    }

    /** s. 2 "income" (b.1): the first part whole, the next at the partial rate; unrounded. */
    static WorkingMoney employmentExemption(OasTables.Gis gis, Money employment) {
        Money full = employment.min(gis.getEmploymentExemption());
        WorkingMoney partial = employment
                .minus(full)
                .atLeastZero()
                .min(gis.getEmploymentPartialExemption())
                .toWorking()
                .times(gis.getEmploymentPartialExemptionRate());
        return full.toWorking().plus(partial);
    }

    /** s. 22(3), 22.1(2); unrounded, as s. 22(6) takes it off Part II's supplement. */
    private static WorkingAllowance spouseAllowance(OasTables reference, WorkingMoney joint, Factor factor) {
        var gis = reference.getGis();
        var level = gis.getSpouseReceivesOas();
        Money supplement = level.getMaximumMonthly().minus(level.getTopUpMaximumMonthly());
        WorkingMoney topUp = level.getTopUpMaximumMonthly()
                .toWorking()
                .times(factor)
                .minus(down(
                                joint.minus(gis.getTopUpExemptionCouple().toWorking())
                                        .atLeastZero()
                                        .dividedBy(TWENTY_FOUR),
                                FOUR)
                        .toWorking()
                        .times(gis.getTopUpReductionRate()))
                .atLeastZero();
        return minimum(
                gis,
                WorkingAllowance.builder()
                        .base(allowance(reference.getMaximumMonthly(), supplement, factor, joint.dividedBy(TWELVE), 4))
                        .topUp(topUp)
                        .build());
    }

    /** s. 22(4), 22.1(3). */
    private static AllowanceAmounts survivorAllowance(OasTables reference, WorkingMoney own, Factor factor) {
        var gis = reference.getGis();
        WorkingMoney topUp = gis.getSingle()
                .getTopUpMaximumMonthly()
                .toWorking()
                .times(factor)
                .minus(down(
                                own.minus(gis.getTopUpExemptionSingle().toWorking())
                                        .atLeastZero()
                                        .dividedBy(TWELVE),
                                FOUR)
                        .toWorking()
                        .times(gis.getTopUpReductionRate()))
                .atLeastZero();
        return minimum(
                        gis,
                        WorkingAllowance.builder()
                                .base(cents(allowance(
                                                reference.getMaximumMonthly(),
                                                gis.getSurvivorAllowanceSupplementMonthly(),
                                                factor,
                                                own.dividedBy(TWELVE),
                                                2))
                                        .toWorking())
                                .topUp(cents(topUp).toWorking())
                                .build())
                .shown();
    }

    /**
     * OAS Regulations s. 6: an Allowance over nil and not over the minimum is paid the minimum, base and top-up
     * together, made up on the base.
     */
    @Statute(act = Act.OLD_AGE_SECURITY_REGULATIONS, section = "6", name = "Minimum Allowance")
    private static WorkingAllowance minimum(OasTables.Gis gis, WorkingAllowance allowance) {
        Money topUp = cents(allowance.topUp());
        Money payable = cents(allowance.base()).plus(topUp);
        if (!payable.isPositive() || payable.isGreaterThan(gis.getMinimumAllowanceMonthly())) {
            return allowance;
        }
        return allowance.toBuilder()
                .base(gis.getMinimumAllowanceMonthly().minus(topUp).toWorking())
                .topUp(topUp.toWorking())
                .build();
    }

    /** OAS Act s. 22(3) and (4); {@code divisor} is $4 for a spouse, $2 for a survivor; unrounded. */
    private static WorkingMoney allowance(
            Money pension, Money supplement, Factor factor, WorkingMoney monthlyIncome, int divisor) {
        Money share = pensionEquivalentShare(pension, factor);
        if (!monthlyIncome.isGreaterThan(share.toWorking())) {
            return supplement
                    .toWorking()
                    .times(factor)
                    .plus(pension.toWorking()
                            .times(factor)
                            .minus(down(monthlyIncome, FOUR).times(3).dividedBy(BigDecimal.valueOf(4)))
                            .atLeastZero());
        }
        return supplement
                .toWorking()
                .times(factor)
                .minus(down(monthlyIncome.minus(share.toWorking()), Money.of(divisor))
                        .toWorking()
                        .dividedBy(BigDecimal.valueOf(divisor)))
                .atLeastZero();
    }

    /** s. 22(1). */
    static Money pensionEquivalentShare(Money pension, Factor factor) {
        return up(up(pension, THREE).times(4).dividedBy(BigDecimal.valueOf(3)).times(factor), FOUR);
    }

    static Money down(Money amount, Money step) {
        return amount.roundedTo(step, RoundingMode.FLOOR);
    }

    static Money up(Money amount, Money step) {
        return amount.roundedTo(step, RoundingMode.CEILING);
    }

    /** A working figure to the multiple of {@code step} below it: the Act's "rounded ... to the next lower multiple". */
    static Money down(WorkingMoney amount, Money step) {
        return amount.toMoney(step, RoundingMode.FLOOR);
    }

    /** A working figure to the multiple of {@code step} above it. */
    static Money up(WorkingMoney amount, Money step) {
        return amount.toMoney(step, RoundingMode.CEILING);
    }

    /** Half up to the cent, as a benefit is paid and a figure shown. */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * An Allowance worked unrounded, as s. 22(6) takes it off Part II's supplement; shown at the cent. Whether it's
     * paid at all is whether it writes as a cent or more.
     */
    @Builder(toBuilder = true)
    private record WorkingAllowance(WorkingMoney base, WorkingMoney topUp) {

        static final WorkingAllowance NONE = WorkingAllowance.builder()
                .base(WorkingMoney.ZERO)
                .topUp(WorkingMoney.ZERO)
                .build();

        WorkingAllowance {
            requireNonNull(base);
            requireNonNull(topUp);
        }

        WorkingMoney total() {
            return base.plus(topUp);
        }

        boolean isPositive() {
            return cents(base).plus(cents(topUp)).isPositive();
        }

        AllowanceAmounts shown() {
            return AllowanceAmounts.builder()
                    .base(cents(base))
                    .topUp(cents(topUp))
                    .build();
        }
    }

    private static TablesUsed tablesRead(List<GisMonth> months) {
        return months.stream()
                .map(m -> m.gisTables().plus(m.provincialTables()))
                .collect(TablesUsed.summing());
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year,
                y -> IntStream.rangeClosed(1, 12)
                        .mapToObj(month -> byQuarter.used(y.atMonth(month)))
                        .collect(TablesUsed.summing()),
                supplements.all(),
                (supplement, y) -> IntStream.rangeClosed(1, 12)
                        .mapToObj(month -> supplement.tablesUsed(y.atMonth(month)))
                        .collect(TablesUsed.summing()));
    }
}
