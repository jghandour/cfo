package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.Year;
import java.util.*;
import org.jspecify.annotations.Nullable;

/**
 * The pure calculator: a request every election of which is given ({@link Elected}) in, its forms out. One year of one
 * or more corporations, each its return ({@link T2Return}) on its share of its group's business limit
 * ({@link BusinessLimits}), then what the group's totals give ({@link AssociatedGroup}): the group's limit, next year's,
 * and when the tax is paid ({@link CorporateInstalments}). What it models and what it doesn't:
 * docs/model/corporate-tax.md.
 */
class DefaultCorporateTaxCalculator implements Calculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final ByYear<CorporateTaxTables> tablesByYear;
    private final ByProvince<ProvincialCorporateTax> provinces;
    private final TimeLimits timeLimits;
    private final Undated<PrescribedRates> prescribedRates;
    private final Rate smallHoldingThreshold;
    private final TablesUsed capitalPropertyRulesUsed;
    private final String engineVersion;
    private final T2Return returns;
    private final CorporateInstalments payments;

    DefaultCorporateTaxCalculator(
            ByYear<CorporateTaxTables> tablesByYear,
            ByProvince<ProvincialCorporateTax> provinces,
            TimeLimits timeLimits,
            Undated<PrescribedRates> prescribedRates,
            Rate smallHoldingThreshold,
            TablesUsed capitalPropertyRulesUsed,
            String engineVersion) {
        this.tablesByYear = tablesByYear;
        this.provinces = provinces;
        this.timeLimits = timeLimits;
        this.prescribedRates = prescribedRates;
        this.smallHoldingThreshold = smallHoldingThreshold;
        this.capitalPropertyRulesUsed = capitalPropertyRulesUsed;
        this.engineVersion = engineVersion;
        this.returns = new T2Return(tablesByYear, provinces, timeLimits);
        this.payments = new CorporateInstalments(tablesByYear, provinces, timeLimits);
    }

    private Ratio substantiallyAll(Year year) {
        var share = tablesByYear.forYear(year).federal().getSubstantiallyAllPropertyShare();
        return Ratio.of(share.numerator(), share.denominator());
    }

    /**
     * The year worked, never refused: what it refuses of the elections given is {@link #refused}'s, read once the
     * elections are chosen.
     */
    CorporateTaxResponse worked(Elected<CorporateTaxRequest> elected) {
        return worked(elected, null, null);
    }

    CorporateTaxResponse worked(Elected<CorporateTaxRequest> elected, PrecedingYears.@Nullable Session preceding) {
        return worked(elected, preceding, null);
    }

    /**
     * The year worked with optional {@code preceding} session and {@code unpaidCache}: when {@code precedingYears} and
     * a positive carry-back are present, reassesses the preceding years and applies their opening RDTOH changes,
     * Schedule 53 Part 2 prior-year rows, and wind-up cash refund changes to the loss year without mutating {@code
     * elected}.
     */
    CorporateTaxResponse worked(
            Elected<CorporateTaxRequest> elected,
            PrecedingYears.@Nullable Session preceding,
            @Nullable Map<CorporateTaxRequest, WindingUp.Unpaid> unpaidCache) {
        return worked(elected, preceding, unpaidCache, true);
    }

    /**
     * As {@link #worked}, omitting instalments, next-year business limits, wound-up subsidiary carry-forwards and
     * {@link TablesUsed}: for {@link ElectingCorporateTaxCalculator}'s inner search steps, which read none of them.
     */
    CorporateTaxResponse workedForSearch(
            Elected<CorporateTaxRequest> elected,
            PrecedingYears.@Nullable Session preceding,
            Map<CorporateTaxRequest, WindingUp.Unpaid> unpaidCache) {
        return worked(elected, preceding, unpaidCache, false);
    }

    private CorporateTaxResponse worked(
            Elected<CorporateTaxRequest> elected,
            PrecedingYears.@Nullable Session preceding,
            @Nullable Map<CorporateTaxRequest, WindingUp.Unpaid> unpaidCache,
            boolean finalize) {
        // Each row s. 55(2) reads by its payer's account given its part, read as given from here on; where a payer's
        // return makes some of its capital dividends separate taxable dividends (s. 184(3)(c)), they're among what it
        // paid, so the parts are given again with them.
        var given = elected.request();
        var response = withParts(SafeIncome.attributed(given, null), preceding, unpaidCache, finalize);
        return SafeIncome.separateDividendsPaid(given, response)
                ? withParts(SafeIncome.attributed(given, response), preceding, unpaidCache, finalize)
                : response;
    }

    /**
     * The workings of a year with a net capital loss carried back, at most: the rate by the year, the rate it filed at,
     * and once more where that working filed yet another.
     */
    private static final int LOSS_YEAR_RATE_WORKINGS = 3;

    /**
     * The year worked from {@code base}, its rows given their parts of their payers' safe income on hand. A net capital
     * loss carried back is at the loss year's own inclusion rate (s. 111(8) "net capital loss"), C of s. 111(1.1)(a)
     * in the years it goes to, which is its gains' (Schedule 6): first at the rate in force by the year, and where the
     * year files another (a stress case's change falling inside it, at its blended rate), again at that one, until the
     * rate each loss year files at is the one its working used. What the reassessment brings the year (opening RDTOH,
     * Schedule 53's rows) doesn't move its gains, so the second working holds; one can: a subsidiary's s. 88(1) wind-up
     * distributing cash the carry-back refunds, the parent's proceeds of its shares the greater of the lesser of their
     * paid-up capital and the net cost amount, and their cost base (s. 88(1)(b)), so the parent's gain, and its blended
     * rate, follow that cash. That is worked once more, and where the third working still files another rate (the
     * gain and the rate chasing each other), the third working stands with a warning (LOSS_YEAR_RATE_NOT_SETTLED, on
     * each loss year whose rate didn't settle, the amount its net capital loss still moved), as the calculator's other
     * rounds that stop short do (WIND_UP_NOT_SETTLED, REFUND_KEPT_NOT_SETTLED): the carry-back its loss at the rate the
     * third working used, the books approximate (Solver.leavesBooksApproximate), never filed silently. Refusing it
     * instead would be a 400 on the stress case's change that neither a projection's stress case nor its caller can
     * fix: nothing bounds the chase but a count.
     */
    private CorporateTaxResponse withParts(
            CorporateTaxRequest base,
            PrecedingYears.@Nullable Session preceding,
            @Nullable Map<CorporateTaxRequest, WindingUp.Unpaid> unpaidCache,
            boolean finalize) {
        if (preceding == null || preceding.isEmpty() || !PrecedingYears.hasCarryBack(base)) {
            return withParts(base, PrecedingYears.Applied.NONE, unpaidCache, finalize);
        }
        Map<CorporationId, Rate> used = Map.of();
        CorporateTaxResponse before = null;
        for (int working = 1; ; working++) {
            var response = withParts(base, preceding.reassess(base, used), unpaidCache, finalize);
            var filed = preceding.lossYearsRates(response);
            if (filed.equals(used)) {
                return response;
            }
            if (working == LOSS_YEAR_RATE_WORKINGS) {
                return lossYearRateNotSettled(base.getYear(), response, requireNonNull(before), used, filed);
            }
            before = response;
            used = filed;
        }
    }

    /**
     * The last working's year with LOSS_YEAR_RATE_NOT_SETTLED on each loss year whose rate filed isn't the one the
     * working used: the amount its net capital loss moved from the working before (what the chase still changed; less
     * than a cent where it reads $0.00).
     */
    private static CorporateTaxResponse lossYearRateNotSettled(
            Year year,
            CorporateTaxResponse last,
            CorporateTaxResponse before,
            Map<CorporationId, Rate> used,
            Map<CorporationId, Rate> filed) {
        var corporations = new LinkedHashMap<>(last.corporations());
        corporations.forEach((id, tax) -> {
            if (Objects.equals(used.get(id), filed.get(id))) {
                return;
            }
            var earlier = before.corporations().get(id);
            var moved = earlier == null
                    ? tax.netCapitalLoss()
                    : tax.netCapitalLoss().minus(earlier.netCapitalLoss()).abs();
            var warnings = new ArrayList<>(tax.warnings());
            warnings.add(Solver.LOSS_YEAR_RATE.notSettled(
                    year,
                    List.of(id),
                    Convergence.builder()
                            .measure(Convergence.Measure.NO_CHANGE)
                            .steps(LOSS_YEAR_RATE_WORKINGS)
                            .limit(LOSS_YEAR_RATE_WORKINGS)
                            .missed(moved)
                            .build()));
            corporations.put(id, tax.withWarnings(warnings));
        });
        return last.withCorporations(corporations);
    }

    /** The year worked from {@code base} with what {@code applied}, its preceding years reassessed, brings it. */
    private CorporateTaxResponse withParts(
            CorporateTaxRequest base,
            PrecedingYears.Applied applied,
            @Nullable Map<CorporateTaxRequest, WindingUp.Unpaid> unpaidCache,
            boolean finalize) {
        // A subsidiary's cost base and dividends where its wind-up lists the parent by class are its holdings' there.
        var request = PoliciesOnTheWindingUp.withIncome(WindingUp.withOutsideReceived(
                ParentsOfTheWindUps.withListedHoldings(PrecedingYears.applyToLossYear(base, applied)),
                lawInclusionRate(base.getYear())));
        CorporateTaxResponse response;
        if (request.getCorporations().stream().anyMatch(c -> c.findWindUp().isPresent())) {
            response = WindingUp.settle(
                    request,
                    this::yearCore,
                    finalize ? this::withGroupAndTables : null,
                    unpaidCache,
                    substantiallyAll(request.getYear()),
                    smallHoldingThreshold);
        } else {
            response = finalize ? year(request) : yearCore(request);
            // A year as filed: what its subsidiaries passed a parent follows their returns, a level of a chain an
            // answer.
            for (int level = 0; level < request.getCorporations().size(); level++) {
                var again = WindingUp.receivedAsReturned(request, response);
                if (again.isEmpty()) {
                    break;
                }
                request = again.get();
                response = finalize ? year(request) : yearCore(request);
            }
        }
        response = SafeIncome.withAccounts(base, response);
        if (applied.reassessedYears().isEmpty()) {
            return response;
        }
        if (!finalize) {
            return response.withPrecedingYears(applied.reassessedYears()).withOpeningChanges(applied.openingChanges());
        }
        var tables = TablesUsed.of(response.engine().tables()).plus(applied.tables());
        return response.withPrecedingYears(applied.reassessedYears())
                .withOpeningChanges(applied.openingChanges())
                .withEngine(Engine.of(engineVersion, tables));
    }

    /** The law's capital gains inclusion rate for {@code year}, at which losses of other years are carried. */
    Rate lawInclusionRate(Year year) {
        return tablesByYear
                .forYear(year)
                .federal()
                .getCapitalDividendAccount()
                .getCapitalGainsNonTaxableShare()
                .complement();
    }

    /**
     * What {@code response} refuses of what {@code request} gives: its elections, dividends received from a payer in
     * the request past what it paid ({@link #receivedPastPaid}; one given by its figures is the request's own, {@link
     * ReceivedWithinWhatThePayerPaid}), a preceding year without its taxable income where s. 157(1.2)(a) decides the
     * instalments, and a provincial instalment option differing from the federal one in {@code filed} where the
     * province's Act requires the same method when both federal and provincial instalments are required. On a wind-up's
     * route tried rather than filed ({@code tried}: the corporations the ways tried reach), their splits given are paid
     * at most what the route's deemed dividend leaves rather than refused past it ({@link WindingUp#refused}).
     */
    List<ValidationError> refused(
            CorporateTaxRequest request,
            CorporateTaxRequest filed,
            CorporateTaxResponse response,
            Set<CorporationId> tried) {
        var errors = new ArrayList<ValidationError>();
        if (request.getCorporations().stream().anyMatch(c -> c.findWindUp().isPresent())) {
            errors.addAll(WindingUp.refused(request, response, tried));
        }
        var all = request.getCorporations();
        var filedAll = filed.getCorporations();
        var groups = AssociatedMembers.of(request.getYear(), all);
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            if (c.findBusinessLimitShare().isEmpty()
                    && getRequired(groups, AssociatedGroup.key(c)).partlyAgreed()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].businessLimitShare",
                        "must be given on every member: Schedule 23 assigns the group's business limit (s. 125(3))"));
            }
            for (int index : receivedPastPaid(request, c, response)) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].dividendsReceived[" + index + "].dividends",
                        "must be at most the taxable dividends the payer paid in its taxation year (its Schedule 3"
                                + " line 460, its winding-up's deemed dividend among them): s. 186(1)(b) reaches the"
                                + " share of what it paid"));
            }
            var schedule = getRequired(response.corporations(), c.getId()).payments();
            if (c.needsLastYearsTaxableIncome(c.findInstalments().orElse(null), schedule)) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].opening.taxableIncome",
                        "must be given: s. 157(1.2)(a) reads the preceding year's taxable income"));
            }
            if (schedule.federalInstalmentsRequired()
                    && schedule.provincialInstalmentsRequired()
                    && provinces.get(c.getProvince()).requiresFederalInstalmentOption()) {
                var federalOption = filedAll.get(i).findInstalmentOption();
                var provincialOption =
                        c.findProvincialInstalments().flatMap(ProvincialInstalments::findInstalmentOption);
                if (federalOption.isPresent()
                        && provincialOption.isPresent()
                        && !provincialOption.get().equals(federalOption.get())) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].provincialInstalments.instalmentOption",
                            "must match the federal instalment option when instalments are required under both the"
                                    + " federal Act and the province's Act"));
                }
            }
            var charges = schedule.charges();
            if (charges != null
                    && charges.federalInterestOption() != null
                    && charges.provincialInterestOption() != null
                    && provinces.get(c.getProvince()).requiresFederalInstalmentOption()) {
                boolean hasFedSecond = c.getOpening().findSecondInstalmentBase().isPresent();
                boolean hasProvSecond =
                        c.getOpening().findProvincialSecondInstalmentBase().isPresent();
                if (hasFedSecond && !hasProvSecond) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].opening.provincialSecondInstalmentBase",
                            "must be given when opening.secondInstalmentBase and actualInstalments are given and"
                                    + " both federal and provincial instalments are required under the same"
                                    + " option"));
                } else if (!hasFedSecond && hasProvSecond) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].opening.secondInstalmentBase",
                            "must be given when opening.provincialSecondInstalmentBase and actualInstalments are"
                                    + " given and both federal and provincial instalments are required under the"
                                    + " same option"));
                }
            }
        }
        errors.addAll(PrecedingYears.refused(request, response));
        errors.addAll(SafeIncome.refused(request, response));
        return errors;
    }

    /**
     * The places of its dividends received from a connected payer in the request (no figures given) on a Schedule 3 row
     * past what the payer paid: the row's G (its winding-up's part among them, {@link WindingUp}) over the payer's line
     * 460, both in dollars (s. 186(1)(b)).
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "186(1)(b)",
            name = "Part IV tax on dividends from connected corporations")
    private static List<Integer> receivedPastPaid(
            CorporateTaxRequest request, CorporateTaxYear c, CorporateTaxResponse response) {
        var tax = getRequired(response.corporations(), c.getId());
        var past = new ArrayList<Integer>();
        tax.partIV().connected().forEach((payer, row) -> {
            var paid = response.corporations().get(payer);
            if (paid == null) {
                return;
            }
            var received = c.getDividendsReceived();
            Money fromOtherYears = Money.ZERO;
            var otherYears = new LinkedHashMap<PayerYear, Dividends>();
            for (var dividend : received) {
                if (dividend.getFromCorporationId().equals(payer)
                        && dividend.findPayer().isPresent()
                        && Connection.connected(c, dividend)) {
                    otherYears.merge(
                            dividend.findPayer().get(),
                            DividendsAsReceived.of(dividend, c, request.getYear(), null, null, tax.partIVTaxRate())
                                    .dividends(),
                            Dividends::plus);
                }
            }
            for (var dividends : otherYears.values()) {
                fromOtherYears = fromOtherYears.plus(dividends.taxable().roundedToDollar());
            }
            if (!row.taxableDividends()
                    .minus(fromOtherYears)
                    .isGreaterThan(paid.schedule3().taxableDividendsPaid())) {
                return;
            }
            for (int k = 0; k < received.size(); k++) {
                var dividend = received.get(k);
                if (dividend.getFromCorporationId().equals(payer)
                        && dividend.findPayer().isEmpty()
                        && Connection.connected(c, dividend)) {
                    past.add(k);
                }
            }
        });
        return past;
    }

    /**
     * What {@code response} shows {@code request} leaves out of the elections only the year's tax shows it needs: the
     * instalment options, federal and the province's, where the year's instalments are required (s. 157(2.1)), and a
     * wind-up's capital dividend and eligible designation where it pays a deemed dividend, and s. 88(1.1)(f) and
     * (1.2)(d)'s election where a subsidiary's winding-up commenced before the year.
     */
    static List<ValidationError> missing(CorporateTaxRequest request, CorporateTaxResponse response) {
        var errors = new ArrayList<ValidationError>();
        if (request.getCorporations().stream().anyMatch(c -> c.findWindUp().isPresent())) {
            errors.addAll(WindingUp.missing(request, response));
        }
        var all = request.getCorporations();
        var groups = AssociatedMembers.of(request.getYear(), all);
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            var distributions = c.getSubsidiaryDistributions();
            for (int j = 0; j < distributions.size(); j++) {
                var d = distributions.get(j);
                if (d.findLossesToPrecedingYear().isEmpty()
                        && d.lossesToPrecedingYearArise(c.taxYear(request.getYear()))) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].subsidiaryDistributions[" + j + "].lossesToPrecedingYear",
                            "must be given where the winding-up commenced before the corporation's tax year: the pure"
                                    + " calculator chooses no election"));
                }
            }
            if (getRequired(groups, AssociatedGroup.key(c)).unagreed()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].businessLimitShare",
                        "must be given in an associated group (Schedule 23; every member 0 files none, s. 125(2)): the"
                                + " pure calculator chooses no election"));
            }
            var payments = getRequired(response.corporations(), c.getId()).payments();
            if (payments.federalInstalmentsRequired()
                    && c.findInstalmentOption().isEmpty()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].instalmentOption",
                        "must be given where instalments are required: the pure calculator chooses no election"));
            }
            if (payments.provincialInstalmentsRequired()
                    && c.findProvincialInstalments()
                            .flatMap(ProvincialInstalments::findInstalmentOption)
                            .isEmpty()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].provincialInstalments.instalmentOption",
                        "must be given where the province's instalments are required: the pure calculator chooses no"
                                + " election"));
            }
        }
        return errors;
    }

    /**
     * {@code LARGEST_INCOME_FIRST}'s percentages for each member of an associated group none of whose members gives one
     * ({@link BusinessLimits#largestIncomeFirst}).
     */
    Map<CorporationId, Rate> largestIncomeFirst(CorporateTaxRequest request) {
        var tables = tablesByYear.forYear(request.getYear());
        var shares = new LinkedHashMap<CorporationId, Rate>();
        AssociatedMembers.of(request.getYear(), request.getCorporations()).values().stream()
                .filter(AssociatedMembers::unagreed)
                .forEach(group -> shares.putAll(BusinessLimits.largestIncomeFirst(request.getYear(), tables, group)));
        return shares;
    }

    /**
     * {@code LEAST_TAX}'s percentages for each member of an associated group none of whose members gives one ({@link
     * LeastTaxAgreement}).
     */
    Map<CorporationId, Rate> leastTax(CorporateTaxRequest request) {
        var tables = tablesByYear.forYear(request.getYear());
        var shares = new LinkedHashMap<CorporationId, Rate>();
        AssociatedMembers.of(request.getYear(), request.getCorporations()).values().stream()
                .filter(AssociatedMembers::unagreed)
                .forEach(group -> shares.putAll(LeastTaxAgreement.of(request.getYear(), tables, group, provinces)));
        return shares;
    }

    /** The year's federal Part I rates, for line 632's search. */
    CorporateTaxTables.PartI partI(Year year) {
        return tablesByYear.forYear(year).federal().getPartI();
    }

    /** The province's strategy, for its instalments' election. */
    ProvincialCorporateTax province(Province province) {
        return provinces.get(province);
    }

    /** Each wind-up's undistributed amount, signed, on the year worked: never refused, for the choice of a payout. */
    static Map<CorporationId, Money> undistributed(CorporateTaxRequest request, CorporateTaxResponse response) {
        return request.getCorporations().stream().noneMatch(c -> c.findWindUp().isPresent())
                ? Map.of()
                : WindingUp.undistributed(request, response);
    }

    private CorporateTaxResponse year(CorporateTaxRequest request) {
        return withGroupAndTables(request, yearCore(request));
    }

    private CorporateTaxResponse yearCore(CorporateTaxRequest request) {
        Year year = request.getYear();
        var tables = tablesByYear.forYear(year);
        var corporations = request.getCorporations();
        var members = AssociatedMembers.of(year, corporations);
        var limits = BusinessLimits.assign(year, tables, members, provinces);
        var taxes = returns(request, limits);
        return CorporateTaxResponse.builder()
                .engine(Engine.of(engineVersion, TablesUsed.NONE))
                .year(year)
                .corporations(taxes)
                .build();
    }

    /**
     * Recomputes only the instalment schedules (and warnings/reassessment) when a request differs from {@code prior}'s
     * request solely in instalment frequencies: taxes, wind-ups, notional accounts and group limits do not read
     * instalment frequency.
     */
    CorporateTaxResponse withInstalments(
            CorporateTaxRequest previousRequest, CorporateTaxRequest updated, CorporateTaxResponse prior) {
        Year year = updated.getYear();
        var tables = tablesByYear.forYear(year);
        var prevCorps = previousRequest.getCorporations();
        var corporations = updated.getCorporations();
        var taxes = prior.corporations();
        var groups = AssociatedGroup.of(year, tables, AssociatedMembers.of(year, corporations), taxes);
        var distributed = distributed(year, corporations, taxes);
        var byId = new LinkedHashMap<CorporationId, CorporateTax>(corporations.size());
        for (int i = 0; i < corporations.size(); i++) {
            var c = corporations.get(i);
            var tax = getRequired(taxes, c.getId());
            if (c.findInstalments().equals(prevCorps.get(i).findInstalments())) {
                byId.put(c.getId(), tax);
                continue;
            }
            var paid = payments.payments(CorporateInstalments.PaymentInputs.builder()
                    .year(year)
                    .corporation(c)
                    .tax(tax)
                    .group(getRequired(groups, c.getId()))
                    .distributed(getRequired(distributed, c.getId()))
                    .prescribedRates(prescribedRates.file())
                    .beforeFutureTaxConsequences(beforeFutureTaxConsequences(updated, c))
                    .build());
            var warnings = new ArrayList<>(tax.warnings());
            if (c.findInstalments().orElse(null) == InstalmentFrequency.QUARTERLY && !paid.qualifiesForQuarterly()) {
                warnings.add(
                        c.warning(
                                year,
                                "QUARTERLY_INSTALMENTS_NOT_ALLOWED",
                                paid.instalments().isEmpty()
                                        ? Money.ZERO
                                        : paid.instalments().getFirst().amount(),
                                "%s pays quarterly instalments of this amount but isn't a small CCPC that qualifies; CRA expects monthly."));
            }
            var grouped = tax.withPayments(paid).withWarnings(warnings);
            byId.put(
                    c.getId(),
                    grouped.withReassessed(c.findAsAssessed()
                            .map(assessed -> ReassessmentChange.of(assessed, grouped))
                            .orElse(null)));
        }
        return prior.withCorporations(byId);
    }

    private CorporateTaxResponse withGroupAndTables(CorporateTaxRequest request, CorporateTaxResponse core) {
        Year year = request.getYear();
        var tables = tablesByYear.forYear(year);
        var corporations = request.getCorporations();
        var members = AssociatedMembers.of(year, corporations);
        var taxes = core.corporations();
        var groups = AssociatedGroup.of(year, tables, members, taxes);
        var nextLimits = AssociatedGroup.nextBusinessLimits(year, tables, corporations, taxes);
        var distributed = distributed(year, corporations, taxes);
        var byId = new LinkedHashMap<CorporationId, CorporateTax>();
        corporations.forEach(c -> byId.put(
                c.getId(),
                withGroup(
                        request,
                        c,
                        getRequired(taxes, c.getId()),
                        getRequired(groups, c.getId()),
                        getRequired(nextLimits, c.getId()),
                        getRequired(distributed, c.getId()))));
        return core.withEngine(Engine.of(engineVersion, tablesRead(year, corporations)))
                .withCorporations(byId);
    }

    /** Payers of connected dividends before their recipients, whose Part IV tax reads the payers' refunds. */
    private Map<CorporationId, CorporateTax> returns(
            CorporateTaxRequest request, Map<CorporationId, BusinessLimits.Assigned> limits) {
        var corporations = request.getCorporations();
        var taxes = new LinkedHashMap<CorporationId, CorporateTax>();
        for (var corporation : payersFirst(corporations)) {
            taxes.put(
                    corporation.getId(),
                    returns.tax(T2Return.Basis.builder()
                            .year(request.getYear())
                            .law(request.getLawChanges())
                            .corporation(corporation)
                            .limits(getRequired(limits, corporation.getId()))
                            .payers(taxes)
                            .all(corporations)
                            .build()));
        }
        return taxes;
    }

    private CorporateTax withGroup(
            CorporateTaxRequest request,
            CorporateTaxYear c,
            CorporateTax tax,
            AssociatedGroup group,
            Money nextYearBusinessLimit,
            List<CorporateInstalments.Distributed> distributed) {
        Year year = request.getYear();
        var paid = payments.payments(CorporateInstalments.PaymentInputs.builder()
                .year(year)
                .corporation(c)
                .tax(tax)
                .group(group)
                .distributed(distributed)
                .prescribedRates(prescribedRates.file())
                .beforeFutureTaxConsequences(beforeFutureTaxConsequences(request, c))
                .build());
        var warnings = new ArrayList<>(tax.warnings());
        if (c.findInstalments().orElse(null) == InstalmentFrequency.QUARTERLY && !paid.qualifiesForQuarterly()) {
            warnings.add(
                    c.warning(
                            year,
                            "QUARTERLY_INSTALMENTS_NOT_ALLOWED",
                            paid.instalments().isEmpty()
                                    ? Money.ZERO
                                    : paid.instalments().getFirst().amount(),
                            "%s pays quarterly instalments of this amount but isn't a small CCPC that qualifies; CRA expects monthly."));
        }
        var grouped = tax.withNextYearBusinessLimit(nextYearBusinessLimit)
                .withPayments(paid)
                .withNextYearBeforeLast(group.nextYearBeforeLast(c.getOpening()).orElse(null))
                .withAssociated(AssociatedGroup.key(c).associated())
                .withWarnings(warnings);
        // A second or later taxation year ending in the calendar year: next year's grind reads the earlier ones' too.
        var carried = c.lastYearEndedIn(year)
                ? grouped.withEarlierYearsAdjustedAggregateInvestmentIncome(
                        AssociatedGroup.earlierYearsEndedIn(year, c))
                : grouped;
        return carried.withReassessed(c.findAsAssessed()
                .map(assessed -> ReassessmentChange.of(assessed, carried))
                .orElse(null));
    }

    /**
     * Each corporation's subsidiaries distributed to it in the year (Income Tax Regulations s. 5301(6)(a), {@link
     * SubsidiaryDistributions}), each with
     * its first instalment bases for the year, its own subsidiaries' added (the request is validated to have no
     * cycles), the provincial one as the corporation's province's Act reads it.
     */
    private Map<CorporationId, List<CorporateInstalments.Distributed>> distributed(
            Year year, List<CorporateTaxYear> corporations, Map<CorporationId, CorporateTax> taxes) {
        var byId = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        corporations.forEach(c -> byId.put(c.getId(), c));
        var distributed = new LinkedHashMap<CorporationId, List<CorporateInstalments.Distributed>>();
        corporations.forEach(
                c -> distributed.put(c.getId(), distributedTo(year, c, c.getProvince(), byId, corporations, taxes)));
        return distributed;
    }

    private List<CorporateInstalments.Distributed> distributedTo(
            Year year,
            CorporateTaxYear c,
            Province readBy,
            Map<CorporationId, CorporateTaxYear> byId,
            List<CorporateTaxYear> corporations,
            Map<CorporationId, CorporateTax> taxes) {
        return SubsidiaryDistributions.to(c, corporations, taxes, year, substantiallyAll(year)).stream()
                .map(d -> {
                    var outside = d.findTransferred();
                    if (outside.isPresent()) {
                        var figures = outside.get();
                        return CorporateInstalments.Distributed.builder()
                                .day(d.getDistributionDate())
                                .bases(CorporateInstalments.Bases.builder()
                                        .federal(
                                                figures.getFirstInstalmentBase().toWorking())
                                        .provincial(figures.getProvincialFirstInstalmentBase()
                                                .toWorking())
                                        .secondFederal(figures.getSecondInstalmentBase()
                                                .toWorking())
                                        .secondProvincial(figures.getProvincialSecondInstalmentBase()
                                                .toWorking())
                                        .build())
                                .build();
                    }
                    var subsidiary = getRequired(byId, d.getCorporationId());
                    var bases = payments.bases(
                            subsidiary.taxYear(year),
                            readBy,
                            subsidiary.getProvince(),
                            subsidiary.getOpening(),
                            distributedTo(year, subsidiary, readBy, byId, corporations, taxes));
                    return CorporateInstalments.Distributed.builder()
                            .day(d.getDistributionDate())
                            .bases(bases)
                            .build();
                })
                .toList();
    }

    /**
     * ITA ss. 157(2.1)(a), 161(7)(a), and 161(4.1)(a)(i) (and provincial equivalents): instalment thresholds, interest,
     * and penalties ignore loss carry-backs (specified future tax consequences) from subsequent taxation years.
     */
    private CorporateInstalments.@Nullable YearsTax beforeFutureTaxConsequences(
            CorporateTaxRequest request, CorporateTaxYear c) {
        if (!c.getNonCapitalLossesCarriedBack().isPositive() && !c.hasNetCapitalLossesCarriedBack()) {
            return null;
        }
        var stripped = request.getCorporations().stream()
                .map(corp -> corp.getId().equals(c.getId())
                        ? corp.toBuilder()
                                .nonCapitalLossesCarriedBack(Money.ZERO)
                                .netCapitalLossesCarriedBack(Map.of())
                                .claims(corp.findClaimsBeforeFutureTaxConsequences()
                                        .map(claims -> claims.applied(corp.getClaims()))
                                        .orElse(corp.getClaims()))
                                .build()
                        : corp)
                .toList();
        var beforeTax = getRequired(yearCore(request.withCorporations(stripped)).corporations(), c.getId());
        return CorporateInstalments.YearsTax.builder()
                .dividendRefund(beforeTax.dividendRefund().total())
                .federalTax(beforeTax.federal().total())
                .provincialTax(beforeTax.provincial().total())
                .build();
    }

    private TablesUsed tablesRead(Year year, List<CorporateTaxYear> corporations) {
        TablesUsed base = tablesByYear.used(year).plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL));
        if (corporations.stream().anyMatch(c -> c.findWindUp().isPresent())) {
            base = base.plus(capitalPropertyRulesUsed);
        }
        if (corporations.stream().anyMatch(c -> c.findActualInstalments().isPresent())) {
            base = base.plus(prescribedRates.used());
        }
        return corporations.stream()
                .map(c -> provinces.get(c.getProvince()).tablesUsed(year))
                .reduce(base, TablesUsed::plus);
    }

    /** The request is validated to have no cycles. */
    private static List<CorporateTaxYear> payersFirst(List<CorporateTaxYear> corporations) {
        var ordered = new ArrayList<CorporateTaxYear>();
        var pending = new ArrayList<>(corporations);
        while (!pending.isEmpty()) {
            var ready = pending.stream()
                    .filter(c -> c.getDividendsReceived().stream()
                            .filter(d -> d.findPayer().isEmpty())
                            .filter(d -> corporations.stream()
                                    .anyMatch(o -> o.getId().equals(d.getFromCorporationId())))
                            .allMatch(d ->
                                    ordered.stream().anyMatch(o -> o.getId().equals(d.getFromCorporationId()))))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Dividends between corporations form a cycle"));
            ordered.add(ready);
            pending.remove(ready);
        }
        return ordered;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed
                .get(year, tablesByYear::used, provinces.all(), ProvincialCorporateTax::tablesUsed)
                .plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL))
                .plus(capitalPropertyRulesUsed)
                .plus(prescribedRates.used());
    }
}
