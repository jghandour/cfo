package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.personal.tax.PersonalTaxRequest.T2125.Type.BUSINESS;
import static com.jagsits.financial.personal.tax.PersonalTaxRequest.T2125.Type.COMMISSION;
import static com.jagsits.financial.personal.tax.PersonalTaxRequest.T2125.Type.PROFESSIONAL;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.payroll.PayrollDeductions;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates;
import com.jagsits.financial.personal.tax.RefusedField.TaxpayerField;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The pure calculator, over the pure engine: every election the request makes given ({@link Elected}), each filed from
 * its field alone, child care's first pass with the year's own. {@link ElectingPersonalTaxCalculator} chooses those a
 * request leaves out ({@link #chosen}) and writes them in.
 */
class DefaultPersonalTaxCalculator implements Calculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final DefaultPersonalTaxEngine taxEngine;
    private final PersonalTaxRules rules;
    /**
     * The page enters employment income, not CPP and EI, so the calculator works them out as the return would.
     */
    private final PayrollDeductionCalculator payrollDeductions;

    private final TaxPayments taxPayments;

    private final String engineVersion;

    private final MarginalRateScan marginalRates;
    private final ClaimRefusals claimRefusals;
    private final LimitRefusals limitRefusals;

    DefaultPersonalTaxCalculator(
            DefaultPersonalTaxEngine taxEngine,
            PersonalTaxRules rules,
            PayrollDeductionCalculator payrollDeductions,
            TaxPayments taxPayments,
            String engineVersion) {
        this.taxEngine = taxEngine;
        this.rules = rules;
        this.payrollDeductions = payrollDeductions;
        this.taxPayments = taxPayments;
        this.engineVersion = engineVersion;
        marginalRates = new MarginalRateScan(taxEngine, rules, engineVersion);
        claimRefusals = new ClaimRefusals(rules);
        limitRefusals = new LimitRefusals(taxEngine, rules);
    }

    /**
     * A calculation's response, and the year's returns as filed.
     *
     * @param year      the year as filed, each election on its incomes and dependants
     * @param claimants who claims what in the year's filing; null where there are no returns
     * @param claimed   each return's income with the year's claims, as filed
     */
    @Builder(toBuilder = true)
    record Calculated(
            PersonalTaxResponse response,
            FilingYear year,
            HouseholdClaims.@Nullable Claimants claimants,
            Map<PersonId, TaxpayerIncome> claimed,
            PersonalTaxEngine.Household household,
            InflationIndex inflation) {

        Calculated {
            claimed = Maps.copyOf(claimed);
        }
    }

    /**
     * The returns as the request gives its elections, with the year as filed, and the preceding years {@code preceding}
     * files.
     *
     * @throws RefusedRequest where the request refuses
     * @throws IllegalArgumentException where the request leaves an election out: {@link ElectingPersonalTaxCalculator}
     *     chooses it
     */
    Calculated calculated(Elected<PersonalTaxRequest> elected, PrecedingYears.@Nullable Session preceding) {
        return calculated(elected.request(), null, taxEngine, preceding, true);
    }

    /** Same as {@link #calculated}, omitting marginal rates for trial runs that never read them. */
    Calculated calculatedWithoutMarginalRates(
            Elected<PersonalTaxRequest> elected, PrecedingYears.@Nullable Session preceding) {
        return calculated(elected.request(), null, taxEngine, preceding, false);
    }

    /**
     * The calculation of a request that may leave elections out, each chosen by {@code electing} (the electing
     * engine), for {@link ElectingPersonalTaxCalculator} to write in.
     *
     * @param withoutChildCare the request whose elections child care's first pass files (s. 63(2), the supporting
     *     person's incomes as filed), the same facts as {@code request}'s; null, the pass chooses its own
     */
    Calculated chosen(
            PersonalTaxRequest request,
            PersonalTaxEngine electing,
            @Nullable PersonalTaxRequest withoutChildCare,
            PrecedingYears.@Nullable Session preceding) {
        return calculated(request, withoutChildCare, electing, preceding, true);
    }

    /**
     * Same as {@link #chosen}, omitting the marginal-rate pass so intermediate choosing steps (child care, gift
     * carry-back, lost-gifts raise) pay for marginal rates only once on the final calculation via
     * {@link #withMarginalRates(Calculated, PersonalTaxEngine)}.
     */
    Calculated chosenWithoutMarginalRates(
            PersonalTaxRequest request,
            PersonalTaxEngine electing,
            @Nullable PersonalTaxRequest withoutChildCare,
            PrecedingYears.@Nullable Session preceding) {
        return calculated(request, withoutChildCare, electing, preceding, false);
    }

    /** Attaches {@code filer}'s marginal rates to a calculation built by {@link #chosenWithoutMarginalRates}. */
    Calculated withMarginalRates(Calculated calculated, PersonalTaxEngine filer) {
        var withRates =
                filer.withMarginalRates(calculated.year().year(), calculated.household(), calculated.inflation());
        var oldResponse = calculated.response();
        var people = new LinkedHashMap<PersonId, PersonalTaxResponse.Person>(
                oldResponse.people().size());
        oldResponse
                .people()
                .forEach((id, person) -> people.put(
                        id,
                        person.withTax(person.tax()
                                .withMarginalRate(getRequired(withRates, id).marginalRate()))));
        return calculated.toBuilder().response(oldResponse.withPeople(people)).build();
    }

    /**
     * The household's total tax on {@code request} as {@code filer} chooses its elections (including any preceding
     * years' tax changes), skipping marginal-rate re-filing and response-only schedules (step 6, instalments,
     * carry-forwards) for inner search steps such as {@code LostGiftsRaise}.
     */
    Money chosenTax(PersonalTaxRequest request, PersonalTaxEngine filer, PrecedingYears.@Nullable Session preceding) {
        if (preceding == null && !request.getPrecedingYears().isEmpty()) {
            throw new IllegalArgumentException("The preceding years are filed by the electing calculator");
        }
        try {
            var giftsRefused = giftsCarriedBackRefused(request, preceding, filer);
            var reassessed = reassessed(request, null, filer, preceding, true, giftsRefused);
            var filing = preceding == null ? request : preceding.lossYear(request, reassessed);
            var given = given(filing);
            var refused = withClaimsAsGiven(
                    refusals(filing, null, filer, preceding, given), request, null, filer, preceding, reassessed);
            refused.addAll(giftsRefused);
            if (!refused.isEmpty()) {
                return householdTax(chosenWithoutMarginalRates(request, filer, null, preceding)
                        .response());
            }
            var filed = filed(filing, null, filer, given, reassessed.gifts() != null);
            var taxes = filed.household().taxes();
            refuseForeignTaxCreditsPastTheReturnsLine1(filing, taxes);
            Money total = Money.ZERO;
            for (var tax : taxes.values()) {
                total = total.plus(tax.everyReturnsTax());
            }
            for (var year : reassessed.reassessedYears()) {
                for (var reassessedPerson : year.people().values()) {
                    total = total.plus(reassessedPerson.taxChange());
                }
            }
            return total;
        } catch (RefusedRequest refused) {
            return householdTax(
                    chosenWithoutMarginalRates(request, filer, null, preceding).response());
        }
    }

    private static Money householdTax(PersonalTaxResponse response) {
        Money total = Money.ZERO;
        for (var person : response.people().values()) {
            total = total.plus(person.tax().everyReturnsTax());
        }
        for (var year : response.precedingYears()) {
            for (var reassessed : year.people().values()) {
                total = total.plus(reassessed.taxChange());
            }
        }
        return total;
    }

    /**
     * The year as {@link #pass} works it, its refusals gathered (docs/testing.md, Reference models): R0, the refusals
     * of the request as given, and R1, those of the request with every field R0 refuses read as not given
     * ({@link RefusedNotGiven}), worked once; the request refuses the fields of both, each once, with no third pass.
     *
     * @param filer each pass's household filed, and its year as filed, and its marginal rates: the pure engine, or the
     *     electing engine choosing again for the marginal rate a deduction it chose
     */
    private Calculated calculated(
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            PrecedingYears.@Nullable Session preceding,
            boolean computeMarginalRates) {
        try {
            return pass(request, withoutChildCare, filer, preceding, true, computeMarginalRates);
        } catch (RefusedRequest r0) {
            var notGiven = RefusedNotGiven.read(request, r0.refusals(), rules::ownSpouseOrDependantChoice);
            var gathered = onceEach(r0.refusals());
            var r1Refusals = new ArrayList<Refusal>();
            // R1 reading the request R0 did refuses what R0 did.
            if (!notGiven.equals(request)) {
                try {
                    pass(notGiven, null, filer, preceding == null ? null : preceding.of(notGiven), false, false);
                } catch (RefusedRequest r1) {
                    r1Refusals.addAll(r1.refusals());
                }
            }
            // A field R0 refuses is refused once, with R0's reasons: R1 reads another request.
            onceEach(r1Refusals).stream()
                    .filter(r -> gathered.stream().noneMatch(g -> g.field().equals(r.field())))
                    .forEach(gathered::add);
            throw new RefusedRequest(gathered);
        }
    }

    /**
     * The refusals, each field once: one refused for two reasons gives both in one message, in order, and the least of
     * their figures where each names the most the field may claim ({@link Refusal#most}), none where one doesn't.
     */
    private static List<Refusal> onceEach(Collection<Refusal> refusals) {
        var reasons = new LinkedHashMap<RefusedField, List<Refusal>>();
        refusals.forEach(
                r -> reasons.computeIfAbsent(r.field(), _ -> new ArrayList<>()).add(r));
        var once = new ArrayList<Refusal>();
        reasons.forEach((field, theirs) -> {
            var figures = theirs.stream().flatMap(r -> r.findMost().stream()).toList();
            once.add(Refusal.builder()
                    .field(field)
                    .message(String.join(
                            "; ",
                            new TreeSet<>(theirs.stream().map(Refusal::message).toList())))
                    .most(figures.size() == theirs.size() ? Collections.min(figures) : null)
                    .yearBeforeMayTake(
                            figures.size() == theirs.size() && theirs.stream().allMatch(Refusal::yearBeforeMayTake))
                    .build());
        });
        return once;
    }

    /** {@link T1Return#lineNoise}. */
    WorkingMoney lineNoise(Province province) {
        return taxEngine.lineNoise(province);
    }

    /** {@link T1Return#lineNoiseWithClaims}. */
    WorkingMoney lineNoiseWithClaims(Province province) {
        return taxEngine.lineNoiseWithClaims(province);
    }

    /** {@link ProvincialTax#solverBounds}. */
    PersonalTaxCalculator.ProvincialSolverBounds solverBounds(Province province) {
        return taxEngine.solverBounds(province);
    }

    /**
     * Form T1A's amounts L and R of each one's year as {@link #pass} works them before filing it, from income alone
     * ({@link DefaultPersonalTaxEngine#yearsLosses}).
     */
    Map<PersonId, DefaultPersonalTaxEngine.YearsLosses> yearsLosses(PersonalTaxRequest request) {
        var given = given(request);
        return taxEngine.yearsLosses(filingYear(request, given, given.incomes()));
    }

    /**
     * Those whose carried-in claim given takes a later loss year's balance in the year of death or the year before
     * (s. 111(3)(b)(ii)): beside it the only claim of the year's own loss is all of it.
     */
    Set<PersonId> takingLaterYearsBalances(PersonalTaxRequest request) {
        var ids = new HashSet<PersonId>();
        Map<PersonId, DefaultPersonalTaxEngine.YearsCapital> capital = null;
        for (var p : request.getPeople()) {
            if (p.findNetCapitalLossesClaimed().isEmpty()
                    || p.getNetCapitalLosses().isEmpty()) {
                continue;
            }
            if (capital == null) {
                var given = given(request);
                capital = taxEngine.yearsCapital(filingYear(request, given, given.incomes()));
            }
            if (limitRefusals.takesLaterYearsBalance(request, p, getRequired(capital, p.getId()))) {
                ids.add(p.getId());
            }
        }
        return ids;
    }

    private static InflationIndex inflation(PersonalTaxRequest request) {
        var prices = request.findPrices();
        return prices.isPresent()
                ? prices.get().index()
                : InflationIndex.of(request.getYear(), request.getInflationRate());
    }

    /**
     * Whether the year as the request gives it, before any gift goes back to the year before, has gifts {@code p}'s
     * returns could claim or a claim of them given: where it has, the pure engine asks a separate return of rights or
     * things its own claim ({@link FilingYear#givesSeparateReturnGifts}) in every filing of the year as given.
     */
    boolean hasGiftsAsGiven(PersonalTaxRequest request, PersonalTaxRequest.Taxpayer p) {
        var opening = opening(request);
        return householdGifts(request, opening)
                .plus(ownGifts(p, opening))
                .plus(p.findGiftsClaimed().orElse(Money.ZERO))
                .isPositive();
    }

    /**
     * The year's opening carry-forwards of gifts and minimum tax, and the non-capital losses expired before it (s.
     * 111(1)(a)).
     */
    private CarriedForward opening(PersonalTaxRequest request) {
        var openingMinimumTax = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var openingOwnGifts = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var nonCapitalExpired = new LinkedHashMap<PersonId, Money>();
        request.getPeople().forEach(p -> {
            openingMinimumTax.put(p.getId(), p.getMinimumTaxCarriedForward());
            openingOwnGifts.put(p.getId(), p.getOwnGiftsCarriedForward());
            Money expired = NonCapitalLosses.expiredBefore(request.getYear(), p.getNonCapitalLosses());
            if (expired.isPositive()) {
                nonCapitalExpired.put(p.getId(), expired);
            }
        });
        return taxEngine
                .carriedIn(request.getYear(), request.getDonationsCarriedForward(), openingOwnGifts, openingMinimumTax)
                .toBuilder()
                .nonCapitalLossesExpired(nonCapitalExpired)
                .build();
    }

    /**
     * One pass of the year: its refusals ({@link #refusals}), else its returns filed ({@link #filed}) and the
     * response.
     */
    private Calculated pass(
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            PrecedingYears.@Nullable Session preceding,
            boolean asGiven,
            boolean computeMarginalRates) {
        if (preceding == null && !request.getPrecedingYears().isEmpty()) {
            throw new IllegalArgumentException("The preceding years are filed by the electing calculator");
        }
        // The carry-back's refusals, worked once: the reassessment reads them, and the year gathers them.
        var giftsRefused = giftsCarriedBackRefused(request, preceding, filer);
        var reassessed = reassessed(request, withoutChildCare, filer, preceding, asGiven, giftsRefused);
        // The year filed as its reassessed years leave what it carries in (s. 152(6)(c)), its refusals read on it.
        var filing = preceding == null ? request : preceding.lossYear(request, reassessed);
        var filingWithoutChildCare = preceding == null || withoutChildCare == null
                ? withoutChildCare
                : preceding.lossYear(withoutChildCare, reassessed);
        var given = given(filing);
        var refused = withClaimsAsGiven(
                refusals(filing, filingWithoutChildCare, filer, preceding, given),
                request,
                withoutChildCare,
                filer,
                preceding,
                reassessed);
        refused.addAll(giftsRefused);
        if (!refused.isEmpty()) {
            // Each a field the request can give as not given: R1 files the year with them so (calculated).
            throw new RefusedRequest(refused);
        }
        // The returns' claims a carry-back of gifts moves are refused as given (withClaimsAsGiven), not as it files.
        var filed = filed(filing, filingWithoutChildCare, filer, given, reassessed.gifts() != null);
        var taxes = computeMarginalRates
                ? filer.withMarginalRates(given.year(), filed.household(), given.inflation())
                : filed.household().taxes();
        refuseForeignTaxCreditsPastTheReturnsLine1(filing, taxes);
        return Calculated.builder()
                .response(response(filing, reassessed, given, filed.household(), taxes))
                .year(filed.year())
                .claimants(filed.claimants())
                .claimed(filed.household().claimed())
                .household(filed.household())
                .inflation(given.inflation())
                .build();
    }

    /**
     * The preceding years reassessed for the T1A the request gives, before the year is filed: what the last of them
     * carries on is what the year carries in. A preceding year that refuses refuses with the year's own refusals (its
     * T1A's among them), or alone where the year has none. In R0 ({@code asGiven}) they're gathered on the year as the
     * preceding years reassessed with every refused field of theirs read as not given leave it (a total held to a
     * limit counts only the claims no other rule refuses, docs/testing.md; s. 120.2(1)(a): a claim of minimum tax is
     * held to what those years didn't deduct), or on the year as given where that reading refuses too (a refusal only
     * a reworked year makes); in R1, on its request as given, with no further reading.
     *
     * @param giftsRefused the request's refusals of its gifts carried back ({@link #giftsCarriedBackRefused})
     */
    private PrecedingYears.Applied reassessed(
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            PrecedingYears.@Nullable Session preceding,
            boolean asGiven,
            List<Refusal> giftsRefused) {
        if (preceding == null) {
            return PrecedingYears.Applied.NONE;
        }
        try {
            // A claim of the year before refused files no carry-back of gifts: the year's refusals read it.
            if (!giftsRefused.isEmpty()) {
                throw new RefusedRequest(giftsRefused);
            }
            return preceding.reassess(lossCarrybacks(request), giftsPlanned(request, preceding, filer));
        } catch (RefusedRequest refused) {
            var applied = asGiven
                    ? reassessedWithoutRefused(request, refused, preceding, filer)
                    : PrecedingYears.Applied.NONE;
            var filing = preceding.lossYear(request, applied);
            var filingWithoutChildCare =
                    withoutChildCare == null ? null : preceding.lossYear(withoutChildCare, applied);
            var own = withClaimsAsGiven(
                    refusals(filing, filingWithoutChildCare, filer, preceding, given(filing)),
                    request,
                    withoutChildCare,
                    filer,
                    preceding,
                    applied);
            own.addAll(giftsRefused);
            throw own.isEmpty() ? refused : new RefusedRequest(own);
        }
    }

    /**
     * The year's refusals with its returns' claims read as the request gives them, on the year before its gifts go back
     * (its carry-in as the losses alone leave it, with the earlier gifts the year before took back): the claims of
     * gifts (s. 118.1(1) "total charitable gifts": a claim past them, or a couple's together past the household's) and
     * the final and separate returns' lines and their caps (s. 118.93), which the carry-back's cut of a claim of gifts
     * would move; the cut can't make a claim refused as given valid.
     */
    private List<Refusal> withClaimsAsGiven(
            List<Refusal> refused,
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            PrecedingYears.@Nullable Session preceding,
            PrecedingYears.Applied applied) {
        var gifts = applied.gifts();
        if (preceding == null || gifts == null) {
            return refused;
        }
        // Before the gifts go back, the year carries in the earlier gifts the year before took back too: what the
        // losses alone leave it (the 20,000-case run's try 13086, seed 1624469713198209064).
        var beforeGifts = applied.toBuilder()
                .gifts(null)
                .carriedOn(applied.carriedOn().withGiftsTakenBack(gifts))
                .build();
        var year = withoutGiftsBack(preceding.lossYear(request, beforeGifts));
        var yearWithoutChildCare =
                withoutChildCare == null ? null : withoutGiftsBack(preceding.lossYear(withoutChildCare, beforeGifts));
        var kept = new ArrayList<Refusal>();
        for (var r : refused) {
            if (!isReturnsClaim(r.field())) {
                kept.add(r);
            }
        }
        var given = given(year);
        var asGiven = refusals(year, yearWithoutChildCare, filer, preceding, given);
        // The lines and caps only filing finds (s. 118.93), found here though nothing else refuses: the year as given
        // isn't filed.
        asGiven.addAll(separateReturnLinesRefused(
                year, yearWithoutChildCare, filer, given.opening(), given.inflation(), asGiven));
        asGiven.stream()
                .filter(r -> isReturnsClaim(r.field()))
                .filter(r -> kept.stream().noneMatch(k -> k.field().equals(r.field())))
                .forEach(kept::add);
        return kept;
    }

    /** The year with no gifts carried back: each year before's claim left out. */
    private static PersonalTaxRequest withoutGiftsBack(PersonalTaxRequest year) {
        return year.withPeople(year.getPeople().stream()
                .map(p -> p.withGiftsClaimedInYearBefore(null))
                .toList());
    }

    /**
     * Whether {@code field} is one of a return's claims a carry-back of gifts moves: a final return's line 34000, a
     * final or separate return's lines, and the separate return's caps (s. 118.93).
     */
    private static boolean isReturnsClaim(RefusedField field) {
        return switch (field) {
            case RefusedField.OfPerson person ->
                person.field() == TaxpayerField.GIFTS_CLAIMED
                        || person.field() == TaxpayerField.RIGHTS_OR_THINGS_CLAIMS
                        || person.field() == TaxpayerField.FINAL_RETURN_CLAIMS
                        || person.field() instanceof RefusedField.ReturnLine;
            case RefusedField.OfDependant _, RefusedField.OfPrecedingYear _ -> false;
        };
    }

    /**
     * A final return's gifts carried back to the year before (s. 118.1(1) "total charitable gifts" (c)(i)(B)), refused:
     * the year before's claim on a person not dying in the year, dead in a preceding year, or not filing the year
     * before, below its claim as last assessed (s. 152(6)(c) reassesses for a deduction claimed), above it with no
     * gifts of the year of death, past what it may claim, or past what it may take, each gift deducted once
     * ({@link YearBeforeGifts}); the gifts made by them on a person not dying, or, with the dying others', past the
     * household's of the year. The pools count only the gifts and claims no other rule refuses: where a preceding year
     * as last assessed refuses, they're worked with what it refuses read as not given (its refusals gathered with the
     * year's, not in place of them); where that reading refuses too, the year before's figures aren't known and none is
     * refused.
     */
    private List<Refusal> giftsCarriedBackRefused(
            PersonalTaxRequest request, PrecedingYears.@Nullable Session preceding, PersonalTaxEngine filer) {
        try {
            return giftsCarriedBackRefusedOn(request, preceding, filer);
        } catch (RefusedRequest refused) {
            var theirs = new ArrayList<>(refused.refusals());
            theirs.addAll(requireNonNull(preceding).baseRefusals());
            var notGiven = RefusedNotGiven.read(request, onceEach(theirs), rules::ownSpouseOrDependantChoice);
            try {
                return giftsCarriedBackRefusedOn(notGiven, preceding.of(notGiven), filer);
            } catch (RefusedRequest again) {
                return List.of();
            }
        }
    }

    private List<Refusal> giftsCarriedBackRefusedOn(
            PersonalTaxRequest request, PrecedingYears.@Nullable Session preceding, PersonalTaxEngine filer) {
        var errors = new ArrayList<Refusal>();
        var people = request.getPeople();
        String onlyAtDeath =
                "must be left out: only a final return carries gifts back (s. 118.1(1) \"total charitable gifts\" (c)(i)(B))";
        // A pooled gift is made by one person ("by the individual", s. 118.1(1) "total charitable gifts" (c)(i)(B)):
        // the dying people's together are within the household's gifts, each one's refused past them.
        Money madeTogether = people.stream()
                .filter(p -> p.findDateOfDeath().isPresent())
                .map(PersonalTaxRequest.Taxpayer::getGiftsMadeByThem)
                .reduce(Money.ZERO, Money::plus);
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            boolean dies = p.findDateOfDeath().isPresent();
            Money made = p.getGiftsMadeByThem();
            if (made.isPositive() && !dies) {
                errors.add(Refusal.of(RefusedField.person(i, TaxpayerField.GIFTS_MADE_BY_THEM), onlyAtDeath));
                made = Money.ZERO;
            } else if (made.isPositive() && madeTogether.isGreaterThan(request.getDonations())) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.GIFTS_MADE_BY_THEM),
                        "must be, with the others' gifts made by them, at most the household's gifts of the year: $"
                                + request.getDonations() + " (a gift is made by one person, s. 118.1(1) \"total"
                                + " charitable gifts\" (c)(i)(B))"));
                made = Money.ZERO;
            }
            var claim = p.findGiftsClaimedInYearBefore();
            if (claim.isEmpty()) {
                continue;
            }
            var at = RefusedField.person(i, TaxpayerField.GIFTS_CLAIMED_IN_YEAR_BEFORE);
            if (!dies) {
                errors.add(Refusal.of(at, onlyAtDeath));
            } else if (PrecedingYears.diedBefore(request, p.getId())) {
                errors.add(Refusal.of(at, "must be left out: the person died in a preceding year"));
            } else if (preceding == null || !preceding.filed(request.getYear().minusYears(1), p.getId())) {
                errors.add(Refusal.of(at, "must carry back only to a preceding year the person filed in"));
            } else {
                Money assessed = preceding.yearBeforeClaim(p.getId());
                if (claim.get().isLessThan(assessed)) {
                    errors.add(Refusal.of(
                            at,
                            "must claim at least the $" + assessed + " the year before claimed: a lower claim isn't a"
                                    + " carry-back (s. 152(6)(c) reassesses for a deduction claimed; lowering one is a"
                                    + " request under s. 152(4))"));
                    continue;
                }
                Money ofTheYear = p.getOwnGifts().plus(made).plus(p.getEstateGifts());
                // s. 152(6)(c) reassesses for a deduction "in respect of a gift made in a subsequent taxation year":
                // with none of the year of death's, a raise is no carry-back. A claim past line 9's limit is taken to
                // it, so one the limit brings to the line as assessed raises nothing.
                if (!ofTheYear.isPositive()
                        && claim.get().isGreaterThan(assessed)
                        && claim.get()
                                .min(preceding.yearBeforeLimit(p.getId(), lossCarrybacks(request)))
                                .isGreaterThan(assessed)) {
                    errors.add(Refusal.of(
                            at,
                            "must be the $" + assessed + " the year before claimed: with no gifts of the year of death,"
                                    + " nothing is carried back (s. 118.1(1) \"total charitable gifts\" (c)(i)(B), s."
                                    + " 152(6)(c))"));
                    continue;
                }
                Money pool = preceding.yearBeforePool(p.getId(), ofTheYear, lossCarrybacks(request));
                if (claim.get().isGreaterThan(pool)) {
                    errors.add(Refusal.past(
                            at, pool, "must claim no more than the $" + pool + " of gifts the year before may claim"));
                }
            }
        }
        if (preceding != null) {
            errors.addAll(pastWhatTheYearBeforeMayTake(request, preceding, filer, errors));
        }
        return errors;
    }

    /**
     * Each claim of the year before past what it may take (s. 118.1(1) "total charitable gifts": a gift counts "to the
     * extent it is not otherwise included in determining an amount that is deducted ... for any taxation year"), of
     * the claims no other rule refuses ({@code refused}), the others read as not given.
     */
    private List<Refusal> pastWhatTheYearBeforeMayTake(
            PersonalTaxRequest request,
            PrecedingYears.Session preceding,
            PersonalTaxEngine filer,
            List<Refusal> refused) {
        var people = new ArrayList<PersonalTaxRequest.Taxpayer>();
        for (int i = 0; i < request.getPeople().size(); i++) {
            var p = request.getPeople().get(i);
            var claimAt = RefusedField.person(i, TaxpayerField.GIFTS_CLAIMED_IN_YEAR_BEFORE);
            var madeAt = RefusedField.person(i, TaxpayerField.GIFTS_MADE_BY_THEM);
            if (refused.stream().anyMatch(r -> r.field().equals(claimAt))) {
                p = p.withGiftsClaimedInYearBefore(null);
            }
            if (refused.stream().anyMatch(r -> r.field().equals(madeAt))) {
                p = p.withGiftsMadeByThem(Money.ZERO);
            }
            people.add(p);
        }
        var claiming = request.withPeople(people);
        YearBeforeGifts.Plan plan;
        try {
            plan = giftsPlanned(claiming, preceding, filer);
        } catch (RefusedRequest e) {
            // The preceding years or the losses refused: worked with what they refuse read as not given, as the
            // year's own reassessment reads them (reassessedWithoutRefused); where that refuses too, the year before
            // as they'd leave it isn't known and their refusals stand.
            var theirs = new ArrayList<>(e.refusals());
            theirs.addAll(preceding.baseRefusals());
            var notGiven = RefusedNotGiven.read(claiming, onceEach(theirs), rules::ownSpouseOrDependantChoice);
            try {
                plan = giftsPlanned(notGiven, preceding.of(notGiven), filer);
            } catch (RefusedRequest again) {
                return List.of();
            }
        }
        if (plan == null) {
            return List.of();
        }
        var errors = new ArrayList<Refusal>();
        for (int i = 0; i < people.size(); i++) {
            var id = people.get(i).getId();
            if (plan.shortfall().containsKey(id)) {
                Money mayTake = getRequired(plan.mayTake(), id);
                errors.add(Refusal.pastYearBeforeMayTake(
                        RefusedField.person(i, TaxpayerField.GIFTS_CLAIMED_IN_YEAR_BEFORE),
                        mayTake,
                        "must claim no more than the $" + mayTake
                                + " of gifts the year before may take: its earlier gifts no return claims and the"
                                + " person's own of the year of death, each deducted once (s. 118.1(1) \"total"
                                + " charitable gifts\", s. 118.1(2.1))"));
            } else if (plan.claims().containsKey(id) && !plan.carriesBack(id)) {
                // s. 152(6)(c) reassesses for a deduction "in respect of a gift made in a subsequent taxation year";
                // s. 118.1(2.1) gives a rise the earlier gifts first, so one within them carries none back.
                Money assessed = preceding.yearBeforeClaim(id);
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.GIFTS_CLAIMED_IN_YEAR_BEFORE),
                        "must be the $" + assessed + " the year before claimed, or more than the $"
                                + assessed.plus(getRequired(plan.earlier(), id))
                                + " its earlier gifts reach: s. 118.1(2.1) gives a rise within them only earlier"
                                + " gifts, so nothing is carried back (s. 118.1(1) \"total charitable gifts\""
                                + " (c)(i)(B), s. 152(6)(c); claiming earlier gifts is a request under s. 152(4))"));
            }
        }
        return errors;
    }

    /** The final returns' gifts {@code request} carries back, worked out once by the session. */
    private YearBeforeGifts.@Nullable Plan giftsPlanned(
            PersonalTaxRequest request, PrecedingYears.Session preceding, PersonalTaxEngine filer) {
        return preceding.planned(request, year -> claimsAsFiled(year, filer));
    }

    /**
     * The year's returns' claims of gifts as {@code filer} files them: each line 34000 as the return writes it (taken
     * to line 9's limit), the year read with its own refusals as the request gives it ({@link #refusals}) as not
     * given. Where the year's filing refuses, as it files with what it refuses read as not given, and
     * where that refuses too, with what both refuse read so (a refused claim is none claimed, docs/testing.md,
     * Reference models: R0 and R1, no third pass); where that refuses again, the year's claims aren't known: none, so
     * no gifts are planned back and nothing is refused for them ({@link PrecedingYears.Session#planned}), the third
     * reading's refusal never the request's (only R0's and R1's are). Filing refuses only the returns' claims (the
     * final and separate returns' lines and their caps, the provincial claims and the dependants'), never the
     * carry-back's own {@code giftsClaimedInYearBefore} or {@code giftsMadeByThem} ({@link #giftsCarriedBackRefused}
     * refuses those), so neither is read as not given here, as the model leaves them out of its own. Filed as given
     * (the pure engine), a return's claim the request leaves out is nil: the elections are written from the year as
     * its gifts carried back leave it, which leaves a return with no gifts to claim without one.
     */
    private YearBeforeGifts.@Nullable Claims claimsAsFiled(PersonalTaxRequest year, PersonalTaxEngine filer) {
        var asGiven = !filer.choosesElections()
                ? year.withPeople(year.getPeople().stream()
                        .map(p -> p.findGiftsClaimed().isPresent() ? p : p.withGiftsClaimed(Money.ZERO))
                        .toList())
                : year;
        // The year's own refusals as the request gives it, each read as not given before it is filed: one a filing
        // doesn't find (a deduction past its limit) still moves a return's net income, and line 9's limit with it.
        var own = refusals(asGiven, null, filer, null, given(asGiven));
        var filing = own.isEmpty()
                ? asGiven
                : RefusedNotGiven.read(asGiven, onceEach(own), rules::ownSpouseOrDependantChoice);
        try {
            return claimsOf(filing, filer);
        } catch (RefusedRequest r0) {
            try {
                return claimsOf(
                        RefusedNotGiven.read(filing, onceEach(r0.refusals()), rules::ownSpouseOrDependantChoice),
                        filer);
            } catch (RefusedRequest r1) {
                var both = new ArrayList<>(r0.refusals());
                both.addAll(r1.refusals());
                try {
                    return claimsOf(
                            RefusedNotGiven.read(filing, onceEach(both), rules::ownSpouseOrDependantChoice), filer);
                } catch (RefusedRequest third) {
                    return null;
                }
            }
        }
    }

    /** The claims of gifts on {@code year}'s returns as {@code filer} files them, each final and separate return's. */
    private YearBeforeGifts.Claims claimsOf(PersonalTaxRequest year, PersonalTaxEngine filer) {
        var finalReturn = new LinkedHashMap<PersonId, Money>();
        var separate = new LinkedHashMap<PersonId, Money>();
        filed(year, null, filer, given(year), false).household().taxes().forEach((id, tax) -> {
            finalReturn.put(id, tax.findAllowableDonations().orElse(Money.ZERO));
            separate.put(id, tax.findRightsOrThingsDonations().orElse(Money.ZERO));
        });
        return YearBeforeGifts.Claims.builder()
                .finalReturn(finalReturn)
                .separate(separate)
                .build();
    }

    /**
     * The preceding years reassessed with every field they refuse read as not given: the one {@code refused} names,
     * which stopped the reassessment, and each year's own as last assessed; none reassessed where that reading refuses
     * too.
     */
    private PrecedingYears.Applied reassessedWithoutRefused(
            PersonalTaxRequest request,
            RefusedRequest refused,
            PrecedingYears.Session preceding,
            PersonalTaxEngine filer) {
        var theirs = new ArrayList<>(refused.refusals());
        theirs.addAll(preceding.baseRefusals());
        var notGiven = RefusedNotGiven.read(request, onceEach(theirs), rules::ownSpouseOrDependantChoice);
        try {
            var session = preceding.of(notGiven);
            return session.reassess(lossCarrybacks(notGiven), giftsPlanned(notGiven, session, filer));
        } catch (RefusedRequest again) {
            return PrecedingYears.Applied.NONE;
        }
    }

    /**
     * The year as the request gives it, before a claim is refused or filed.
     *
     * @param payroll  the payroll deductions the calculator worked out: only those with pay and none given
     * @param deducted each one's CPP and EI deducted, given or worked
     */
    @Builder(toBuilder = true)
    private record Given(
            Year year,
            InflationIndex inflation,
            CarriedForward opening,
            Map<PersonId, TaxpayerIncome> incomes,
            Map<PersonId, PayrollDeductions> payroll,
            Map<PersonId, PersonalTaxRequest.PayDeductions> deducted,
            Map<PersonId, PayrollDeductionCalculator.ReturnContributions> fromT4Slips,
            List<ClaimedDependant> dependants) {

        Given {
            requireNonNull(year);
            requireNonNull(inflation);
            requireNonNull(opening);
            incomes = unmodifiableMap(new LinkedHashMap<>(incomes));
            payroll = unmodifiableMap(new LinkedHashMap<>(payroll));
            deducted = unmodifiableMap(new LinkedHashMap<>(deducted));
            fromT4Slips = unmodifiableMap(new LinkedHashMap<>(fromT4Slips));
            dependants = List.copyOf(dependants);
        }
    }

    private Given given(PersonalTaxRequest request) {
        var inflation = inflation(request);
        var opening = opening(request);
        var mapped = mapIncomes(request, inflation, opening);
        return Given.builder()
                .year(request.getYear())
                .inflation(inflation)
                .opening(opening)
                .incomes(mapped.incomes())
                .payroll(mapped.payroll())
                .deducted(mapped.deducted())
                .fromT4Slips(mapped.fromT4Slips())
                .dependants(claimedDependants(request, mapped.incomes()))
                .build();
    }

    /** The given year for the engine, its elections as the request gives them, its incomes {@code incomes}. */
    private static FilingYear filingYear(
            PersonalTaxRequest request, Given given, Map<PersonId, TaxpayerIncome> incomes) {
        return filingYear(request, incomes, given.dependants(), given.opening(), given.inflation());
    }

    /**
     * R0's refusals: every refusal of the request as given, both returns' together (as the validators gather
     * theirs), with the separate returns' lines a filing finds with the fields refused read as not given.
     */
    private List<Refusal> refusals(
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            PrecedingYears.@Nullable Session preceding,
            Given given) {
        Year year = given.year();
        var opening = given.opening();
        var incomes = given.incomes();
        var dependants = given.dependants();
        var refused = new ArrayList<Refusal>();
        LimitRefusals.refuseT3QualifyingPensionPastOtherIncome(request, refused);
        LimitRefusals.refuseLossesOfDeathOnTheLiving(request, refused);
        limitRefusals.refuseForeignTaxDeductionsPastTheTaxPaid(year, request, refused);
        LimitRefusals.refuseForeignTaxCreditsPastLine1(
                request, p -> limitRefusals.foreignTaxCreditableAsDeducted(year, p), refused);
        limitRefusals.refuseClaimsPastThePools(request, opening.minimumTax(), refused);
        ClaimRefusals.refuseSpouseAmountsWithoutASpouse(request, refused);
        ClaimRefusals.refuseRightsOrThingsReturnsWithoutRightsOrThings(request, refused);
        if (preceding != null) {
            refused.addAll(preceding.baseRefusals());
        }
        limitRefusals.refusePensionSplitsPastWhatMayBeElected(year, request, incomes, given.inflation(), refused);
        int adultFromAge = adultFromAge(year, dependants);
        claimRefusals.refuseEligibleDependantClaims(adultFromAge, request, incomes, dependants, refused);
        claimRefusals.refuseOwnAmountsClaims(adultFromAge, request, dependants, refused);
        claimRefusals.refuseProvincialClaims(adultFromAge, request, incomes, dependants, refused);
        limitRefusals.refuseDisabilityAndMedical(adultFromAge, request, dependants, refused);
        // s. 111(1)(b), s. 111(2): read any field refused so far (such as capitalLossesTransferred on the living) as
        // not given, so netCapitalLossForYearClaimed is checked against the year's actual net capital loss in R0.
        var beforeLosses = onceEach(refused);
        limitRefusals.refuseNetCapitalClaimsAgainstAnyIncome(
                request,
                () -> {
                    if (beforeLosses.isEmpty()) {
                        return taxEngine.yearsCapital(filingYear(request, given, incomes));
                    }
                    // The incomes too as the request so read gives them: a refused transfer is in none of them.
                    var read = RefusedNotGiven.read(request, beforeLosses, rules::ownSpouseOrDependantChoice);
                    var asRead = given(read);
                    return taxEngine.yearsCapital(filingYear(read, asRead, asRead.incomes()));
                },
                refused);
        // Line 9's limit counts only the claims no other rule refuses (docs/testing.md, Reference models: R0 and R1):
        // its net income with each field refused so far read as not given.
        var beforeGifts = onceEach(refused);
        LimitRefusals.refuseGiftsPastWhatMayBeClaimed(
                request,
                opening,
                () -> finalReturnsGiftsAsFiled(
                        beforeGifts.isEmpty()
                                ? request
                                : RefusedNotGiven.read(request, beforeGifts, rules::ownSpouseOrDependantChoice),
                        filer),
                refused);
        if (preceding != null) {
            // Form T1A's amounts L and R are the year's facts, which no refused claim moves (s. 111(8)): worked from
            // its income, as its returns file it, each field refused so far read as not given.
            var standing = List.copyOf(refused);
            refused.addAll(preceding.refused(
                    request,
                    () -> standing.isEmpty()
                            ? taxEngine.yearsLosses(filingYear(request, given, incomes))
                            : yearsLosses(RefusedNotGiven.read(request, standing, rules::ownSpouseOrDependantChoice))));
        }
        // What no option of the household's claims can file, whatever else the year refuses (R0 is every refusal
        // of the request as given), entitlement read from the facts and the claims that stand: where a claim it reads
        // is refused, R1 reads it as not given and works this.
        if (refused.stream().noneMatch(r -> r.field().readsEntitlement())) {
            ClaimRefusals.householdDependantRefusals(request, incomes, dependants, adultFromAge).stream()
                    .filter(err -> refused.stream().noneMatch(r -> r.field().equals(err.field())))
                    .forEach(refused::add);
        }
        if (!refused.isEmpty()) {
            refused.addAll(
                    separateReturnLinesRefused(request, withoutChildCare, filer, opening, given.inflation(), refused));
        }
        return refused;
    }

    /**
     * The most each final return's line 34000 takes of a claim given: the line as the year files it as {@code request}
     * gives it (its net income, and line 9's limit, after the deductions only a filing settles; the caller reads each
     * field another rule refuses as not given). Where the year as given doesn't file,
     * the line as it files with what the filing refuses read as not given: a return's claims (s. 118.93's lines and
     * caps, a claim no option of the returns leaves), which move no net income, so line 9's limit is the year's as
     * given. Where that doesn't file either, line 9's limit from its income alone, the income of {@code request} as the
     * caller read it.
     */
    private Map<PersonId, Money> finalReturnsGiftsAsFiled(PersonalTaxRequest request, PersonalTaxEngine filer) {
        try {
            return claimsOf(request, filer).finalReturn();
        } catch (RefusedRequest refused) {
            try {
                return claimsOf(
                                RefusedNotGiven.read(
                                        request, onceEach(refused.refusals()), rules::ownSpouseOrDependantChoice),
                                filer)
                        .finalReturn();
            } catch (RefusedRequest again) {
                var asRead = given(request);
                return taxEngine.giftsLimits(filingYear(request, asRead, asRead.incomes()));
            }
        }
    }

    /** s. 118(1)(b)(ii)(D), (b.1), (d)'s age, read where there are dependants. */
    private int adultFromAge(Year year, List<ClaimedDependant> dependants) {
        return dependants.isEmpty() ? 0 : rules.adultFromAge(year);
    }

    /** A credit claimed past T2209 line 1 as the returns filed work it, where line 1 needs them (s. 126(1)(a)). */
    private void refuseForeignTaxCreditsPastTheReturnsLine1(
            PersonalTaxRequest request, Map<PersonId, PersonalTax> taxes) {
        var refused = new ArrayList<Refusal>();
        LimitRefusals.refuseForeignTaxCreditsPastLine1(
                request,
                p -> p.findForeignNonBusinessIncomeTaxDeducted().isEmpty()
                        ? Optional.of(
                                limitRefusals.foreignTaxCreditable(request.getYear(), p, getRequired(taxes, p.getId())))
                        : Optional.empty(),
                refused);
        if (!refused.isEmpty()) {
            throw new RefusedRequest(refused);
        }
    }

    /** The year's response: each one's tax, step 6 and instalments, the carry-forwards and the warnings. */
    private PersonalTaxResponse response(
            PersonalTaxRequest request,
            PrecedingYears.Applied reassessed,
            Given given,
            PersonalTaxEngine.Household returned,
            Map<PersonId, PersonalTax> taxes) {
        Year year = given.year();
        var carrybacks = lossCarrybacks(request);
        var tables = Stream.concat(
                        given.payroll().values().stream().map(PayrollDeductions::tables),
                        taxes.values().stream().map(PersonalTax::tables))
                .collect(TablesUsed.summing())
                .plus(rules.tablesUsed(year))
                .plus(reassessed.tables())
                .plus(selfEmployedTables(year, given));
        var people = new LinkedHashMap<PersonId, PersonalTaxResponse.Person>();
        for (var p : request.getPeople()) {
            people.put(p.getId(), person(year, p, given, getRequired(taxes, p.getId())));
        }
        var carriedForward = taxEngine
                .carriedForward(
                        year,
                        PersonalTaxEngine.CarryForwardInputs.builder()
                                .donations(given.opening().donations())
                                .donated(request.getDonations())
                                .ownDonations(given.opening().ownDonations())
                                .ownDonated(ownGifts(request))
                                .minimumTax(given.opening().minimumTax())
                                .carrybacks(carrybacks)
                                .build(),
                        returned)
                .withExpiredBefore(given.opening());
        var warnings = new ArrayList<Warning>();
        taxes.values().stream()
                .map(PersonalTax::pensionSplitSearch)
                .filter(c -> !c.settled())
                .limit(1)
                .map(c -> Solver.PENSION_SPLIT.notSettled(year, List.copyOf(taxes.keySet()), c))
                .forEach(warnings::add);
        taxes.forEach((id, tax) -> {
            if (!tax.foreignTaxSearch().settled()) {
                warnings.add(Solver.FOREIGN_TAX_DEDUCTION.notSettled(year, List.of(id), tax.foreignTaxSearch()));
            }
            if (!tax.workersBenefitAddBackSearch().settled()) {
                warnings.add(Solver.WORKERS_BENEFIT_ADD_BACK.notSettled(
                        year, List.of(id), tax.workersBenefitAddBackSearch()));
            }
        });
        // The preceding years' filings' searches, each once: one this year's filing reported (the same split searched)
        // not again.
        reassessed.unsettled().stream().filter(w -> !warnings.contains(w)).forEach(warnings::add);
        warnings.addAll(carrybacksCut(year, carrybacks, carriedForward.lossCarrybacks()));
        warnings.addAll(foreignTaxCreditsCut(year, request, taxes));
        return PersonalTaxResponse.builder()
                .engine(Engine.of(engineVersion, tables))
                .year(year)
                .people(people)
                .carriedForward(carriedForward)
                .precedingYears(reassessed.reassessedYears())
                .warnings(warnings)
                .build();
    }

    /** The CPP and EI tables Schedule 8 Part 3, 4 or 5 read, where anyone has T4 slips or self-employed earnings. */
    private TablesUsed selfEmployedTables(Year year, Given given) {
        return !given.fromT4Slips().isEmpty()
                        || given.incomes().values().stream()
                                .anyMatch(income ->
                                        income.lines().netSelfEmploymentIncome().isPositive())
                ? payrollDeductions.tablesUsed(year)
                : TablesUsed.NONE;
    }

    /** One's response: their return, with step 6, instalments and the balance-due day. */
    private PersonalTaxResponse.Person person(Year year, PersonalTaxRequest.Taxpayer p, Given given, PersonalTax tax) {
        var fromT4 = given.fromT4Slips().get(p.getId());
        Money cppOverpayment =
                fromT4 != null && p.getCppOverpayment().isZero() ? fromT4.cppOverpayment() : p.getCppOverpayment();
        Money eiOverpayment =
                fromT4 != null && p.getEiOverpayment().isZero() ? fromT4.eiOverpayment() : p.getEiOverpayment();
        var filed = tax.withStep6Lines(cppOverpayment);
        var income = getRequired(given.incomes(), p.getId());
        Money selfEmployedContributions =
                filed.schedule8() == null ? Money.ZERO : filed.schedule8().selfEmployedContributions();
        return PersonalTaxResponse.Person.builder()
                .name(p.getName())
                .grossIncome(grossIncome(income))
                .payroll(given.payroll().get(p.getId()))
                .deducted(getRequired(given.deducted(), p.getId()).total())
                .tax(filed)
                .step6(T1Step6.builder()
                        .totalPayable(tax.totalTax())
                        .incomeTaxDeducted(p.getIncomeTaxDeducted())
                        .cppOverpayment(cppOverpayment)
                        .eiOverpayment(eiOverpayment)
                        .workersBenefit(tax.workersBenefitDeemedPaid())
                        .medicalExpenseSupplement(tax.medicalExpenseSupplementDeemedPaid())
                        .instalmentsPaid(p.getInstalmentsPaid())
                        .provincialCredits(tax.provincial().refundableCredits())
                        .build())
                .instalments(taxPayments.instalments(
                        year,
                        Instalments.Facts.builder()
                                .estimated(tax.instalmentBases())
                                .netTaxOwing(filed.netTaxOwing(p.getIncomeTaxDeducted()))
                                .lastYear(p.getInstalmentBasesLastYear())
                                .yearBefore(p.getInstalmentBasesYearBefore())
                                .lastYearNetTaxOwing(p.getNetTaxOwingLastYear())
                                .yearBeforeNetTaxOwing(p.getNetTaxOwingYearBefore())
                                .dateOfDeath(p.findDateOfDeath().orElse(LocalDate.MAX))
                                .contributions(selfEmployedContributions)
                                .contributionsLastYear(p.getSelfEmployedContributionsLastYear())
                                .contributionsYearBefore(p.getSelfEmployedContributionsYearBefore())
                                .build()))
                .instalmentReminder(taxEngine.instalmentReminder(
                        year,
                        InstalmentReminder.Facts.builder()
                                .instalmentBases(filed.instalmentBases())
                                .netTaxOwing(filed.netTaxOwing(p.getIncomeTaxDeducted()))
                                .netTaxOwingLastYear(p.getNetTaxOwingLastYear())
                                .dateOfDeath(p.findDateOfDeath().orElse(LocalDate.MAX))
                                .selfEmployedContributions(selfEmployedContributions)
                                .selfEmployedContributionsLastYear(p.getSelfEmployedContributionsLastYear())
                                .build()))
                .balanceDueDay(
                        taxPayments.balanceDueDay(year, p.findDateOfDeath().orElse(LocalDate.MAX)))
                .build();
    }

    /** What the person received in the year, before Canadian tax, on every return filed for them. */
    private static Money grossIncome(TaxpayerIncome income) {
        var lines = income.lines();
        var split = income.splitIncome();
        return lines.atFaceValue()
                .plus(income.separateReturns().rightsOrThings())
                .plus(income.pension().rrifPayments())
                .plus(lines.eligibleDividends())
                .plus(lines.nonEligibleDividends())
                .plus(split.eligible())
                .plus(split.nonEligible())
                .plus(split.other())
                .plus(lines.totalCapitalGains())
                .plus(lines.findCapitalLossesTransferred().orElse(Money.ZERO))
                .plus(income.credits().giftedSecuritiesCapitalGains())
                .minus(lines.foreignNonBusinessTaxPaid())
                .minus(income.usSocialSecurity().stateTaxPaid());
    }

    @Builder(toBuilder = true)
    private record MappedIncomes(
            @SharedMutable("transient read-once parameter record")
            Map<PersonId, TaxpayerIncome> incomes,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, PayrollDeductions> payroll,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, PersonalTaxRequest.PayDeductions> deducted,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, PayrollDeductionCalculator.ReturnContributions> fromT4Slips) {

        MappedIncomes {
            requireNonNull(incomes);
            requireNonNull(payroll);
            requireNonNull(deducted);
            requireNonNull(fromT4Slips);
        }
    }

    /** Each person's return as the request gives it, and their payroll deductions, worked or given. */
    private MappedIncomes mapIncomes(PersonalTaxRequest request, InflationIndex inflation, CarriedForward opening) {
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var payroll = new LinkedHashMap<PersonId, PayrollDeductions>();
        var deducted = new LinkedHashMap<PersonId, PersonalTaxRequest.PayDeductions>();
        var fromT4Slips = new LinkedHashMap<PersonId, PayrollDeductionCalculator.ReturnContributions>();
        Year year = request.getYear();
        InflationIndex wages =
                request.findWages().map(InflationIndexRequest::index).orElse(inflation);
        for (var p : request.getPeople()) {
            var given = p.findPayDeductions();
            boolean hasT4Slips = !p.getT4Slips().isEmpty();
            var worked =
                    given.isPresent() || hasT4Slips || !p.getEmploymentIncome().isPositive()
                            ? null
                            : requiredDeductions(year, p, wages);
            var businesses = p.getBusinesses().stream()
                    .map(form -> rules.t2125(year, form))
                    .toList();
            var onReturn = hasT4Slips
                    ? returnContributionsFromSlips(year, p, netSelfEmploymentIncome(businesses), wages)
                    : selfEmployedContributions(year, p, worked, netSelfEmploymentIncome(businesses), wages);
            if (hasT4Slips && onReturn != null) {
                fromT4Slips.put(p.getId(), onReturn);
            }
            // No pay, no payroll: nothing to deduct, and no CPP or EI table decides anything.
            var deductions = given.orElseGet(() -> hasT4Slips && onReturn != null
                    ? PersonalTaxRequest.PayDeductions.builder()
                            .baseCppContributions(onReturn.baseCpp())
                            .enhancedCppContributions(onReturn.enhancedCpp())
                            .eiPremiums(onReturn.eiPremiums())
                            .build()
                    : worked == null
                            ? PersonalTaxRequest.PayDeductions.builder().build()
                            : PersonalTaxRequest.PayDeductions.of(worked));
            // Pay deductions given are the lines claimed (30800, 22215): Part 5, which reworks them, is the worked
            // pay's or T4 slips' alone (SelfEmployedWithPayWorked), and Part 4 claims none of its own.
            if (onReturn != null && given.isEmpty() && !hasT4Slips) {
                deductions = deductions.toBuilder()
                        .baseCppContributions(onReturn.baseCpp())
                        .enhancedCppContributions(onReturn.enhancedCpp())
                        .build();
            }
            if (worked != null) {
                payroll.put(p.getId(), worked);
            }
            deducted.put(p.getId(), deductions);
            Money t3Pension = p.getSlipQualifyingPensionIncome();
            incomes.put(
                    p.getId(),
                    TaxpayerIncome.builder()
                            .lawChanges(request.getLawChanges())
                            .province(p.getProvince())
                            .age(p.getAge())
                            .calendarYearEndAge(
                                    p.getDateOfDeath() != null && p.getBirthDate() != null
                                            ? TaxpayerIncome.ageAtYearEnd(year, p.getBirthDate())
                                            : null)
                            .lines(T1Income.builder()
                                    .capitalLossesTransferred(p.getCapitalLossesTransferred())
                                    .employmentIncome(p.getEmploymentIncome())
                                    .oasPension(p.getOasPension())
                                    .cppBenefits(p.getCppBenefits())
                                    .pensionIncome(p.getPensionPlanIncome()
                                            .plus(t3Pension)
                                            .plus(p.getUsSocialSecurityBenefits()))
                                    .interestAndInvestmentIncome(p.getInterestAndInvestmentIncome()
                                            .plus(p.getSlipInterest())
                                            .plus(p.getSlipForeignIncome()))
                                    .rentalIncome(p.getRentalIncome())
                                    .grossBusinessIncome(incomeOf(businesses, BUSINESS, T2125Lines::grossIncome))
                                    .businessIncome(incomeOf(businesses, BUSINESS, T2125Lines::netIncome))
                                    .grossProfessionalIncome(
                                            incomeOf(businesses, PROFESSIONAL, T2125Lines::grossIncome))
                                    .professionalIncome(incomeOf(businesses, PROFESSIONAL, T2125Lines::netIncome))
                                    .grossCommissionIncome(incomeOf(businesses, COMMISSION, T2125Lines::grossIncome))
                                    .commissionIncome(incomeOf(businesses, COMMISSION, T2125Lines::netIncome))
                                    .rrspIncome(p.getRrspIncome())
                                    .fhsaIncome(p.getFhsaIncome())
                                    .fhsaOtherIncome(p.getFhsaOtherIncome())
                                    .otherIncome(p.getOtherIncome()
                                            .plus(p.getSlipOtherIncome())
                                            .minus(p.getSplitOtherIncome()))
                                    .netFederalSupplements(p.getNetFederalSupplements())
                                    .eligibleDividends(p.getEligibleDividends())
                                    .nonEligibleDividends(p.getNonEligibleDividends())
                                    .sharesGainOrLoss(p.getSharesGainOrLoss())
                                    .realEstateGainOrLoss(p.getRealEstateGainOrLoss())
                                    .bondsGainOrLoss(p.getBondsGainOrLoss())
                                    .personalUseGain(p.getPersonalUseGain())
                                    .slipCapitalGains(p.getSlipCapitalGains().plus(p.getSlipCapitalGainsFromT5()))
                                    .trustCapitalGains(p.getTrustCapitalGains().plus(p.getSlipCapitalGainsFromT3()))
                                    .foreignNonBusinessIncome(p.getTotalForeignNonBusinessIncome())
                                    .foreignNonBusinessTaxPaid(p.getTotalForeignNonBusinessTaxPaid())
                                    .build())
                            .status(TaxpayerIncome.Status.builder()
                                    .marriedMonthsFactor(MarriageInYear.splitMonths(
                                            year,
                                            request.getMonthsMarried(),
                                            p.getDateOfDeath(),
                                            spouseDeath(request, p)))
                                    .widowed(request.isCouple()
                                            && MarriageInYear.widowed(
                                                    year, p.getDateOfDeath(), spouseDeath(request, p)))
                                    .unmarriedBeforeUnion(
                                            request.findUnionDate().isPresent())
                                    .separationIncome(request.findSeparationIncome(p.getId())
                                            .map(s -> TaxpayerIncome.SeparationIncome.builder()
                                                    .income(s.getIncome())
                                                    .rrspPremiumsWhileMarried(s.getRrspPremiumsWhileMarried())
                                                    .oasPensionWhileMarried(s.getOasPensionWhileMarried())
                                                    .build())
                                            .orElse(null))
                                    .fullTimeStudentOver13Weeks(p.isFullTimeStudentOver13Weeks())
                                    .diesThisYear(p.findDateOfDeath().isPresent())
                                    .diesThisYearOrNext(p.findDateOfDeath().isPresent() || p.isDiesNextYear())
                                    .diesBeforeJuly(p.findDateOfDeath()
                                            .filter(d -> d.getMonthValue() < Month.JULY.getValue())
                                            .isPresent())
                                    .diesBeforeYearEnd(p.findDateOfDeath()
                                            .filter(d -> d.isBefore(
                                                    year.atMonth(Month.DECEMBER).atEndOfMonth()))
                                            .isPresent())
                                    .build())
                            .sources(TaxpayerIncome.Sources.builder()
                                    .t5Slips(p.getT5Slips())
                                    .t3Slips(p.getT3Slips())
                                    .businesses(businesses)
                                    .build())
                            .splitIncome(SplitDividends.of(
                                    p.getSplitEligibleDividends(),
                                    p.getSplitNonEligibleDividends(),
                                    p.getSplitOtherIncome()))
                            .pension(TaxpayerIncome.Pension.builder()
                                    .rrifPayments(p.getRrifPayments())
                                    .eligible(p.getPensionPlanIncome().plus(t3Pension))
                                    .qualified(p.getPensionPlanIncome().plus(t3Pension))
                                    .splitDeductionLastYear(p.getSplitPensionDeductionLastYear())
                                    .cppDisabilityBenefits(p.getCppDisabilityBenefits())
                                    .build())
                            .usSocialSecurity(TaxpayerIncome.UsSocialSecurity.builder()
                                    .benefits(p.getUsSocialSecurityBenefits())
                                    .sinceBefore1996(p.isUsSocialSecurityBenefitsSinceBefore1996())
                                    .stateTaxPaid(p.getUsSocialSecurityStateTaxPaid())
                                    .benefitsStateTaxed(p.getUsSocialSecurityBenefitsStateTaxed())
                                    .build())
                            .deductions(TaxpayerIncome.Deductions.builder()
                                    .baseCppContributions(deductions.getBaseCppContributions())
                                    .enhancedCppContributions(deductions.getEnhancedCppContributions())
                                    .selfEmployedCpp(selfEmployedCpp(year, p, worked, businesses, onReturn, wages))
                                    .eiPremiums(deductions.getEiPremiums())
                                    .rrsp(p.getRrspDeduction())
                                    .fhsa(p.getFhsaDeduction())
                                    .carryingCharges(p.getCarryingCharges())
                                    .foreignCarryingCharges(p.getForeignCarryingCharges())
                                    .unionDues(p.getUnionDues())
                                    .employmentExpenses(p.getEmploymentExpenses())
                                    .commissionEmployeeExpenses(p.getCommissionEmployeeExpenses())
                                    .disabilitySupports(p.getDisabilitySupportsDeduction())
                                    .movingExpenses(p.getMovingExpenses())
                                    .shareholderLoanRepaid(p.getShareholderLoanRepaid())
                                    .terminalLossTransferred(p.getTerminalLossTransferred())
                                    .rentalTerminalLossTransferred(p.getRentalTerminalLossTransferred())
                                    .build())
                            .taxableDeductions(TaxpayerIncome.TaxableDeductions.builder()
                                    .netCapitalLosses(NetCapitalLosses.of(p.getNetCapitalLosses()))
                                    .pre1986CapitalLossBalance(p.getPre1986CapitalLossBalance())
                                    .nonCapitalLosses(NonCapitalLosses.claimable(year, p.getNonCapitalLosses()))
                                    .build())
                            .tuition(TaxpayerIncome.Tuition.builder()
                                    .fees(p.getEligibleTuitionFees())
                                    .carriedForward(p.getTuitionCarriedForward())
                                    .provincialCarriedForward(p.getProvincialTuitionCarriedForward())
                                    .designated(p.getTuitionDesignated())
                                    .fromChildren(p.getTuitionTransfersFromChildren())
                                    .build())
                            .credits(TaxpayerIncome.Credits.builder()
                                    .disability(p.isDisability())
                                    .claimsDisabilityAmount(
                                            p.findClaimsDisabilityAmount().orElse(null))
                                    .medicalExpenses(p.getMedicalExpenses())
                                    .infirm(p.isInfirm())
                                    .supportsSpouse(p.isSupportsSpouse())
                                    .adoptionExpenses(p.getAdoptions().stream()
                                            .map(PersonalTaxRequest.Adoption::net)
                                            .toList())
                                    .homeBuyersAmount(p.getHomeBuyersAmount())
                                    .ownGifts(ownGifts(p, opening))
                                    .estateGifts(p.getEstateGiftsItMayClaim())
                                    .workersBenefitAdvancesPaid(p.getAdvancesPaid())
                                    .minimumTaxCarryover(Money.sum(getRequired(opening.minimumTax(), p.getId())
                                            .values()))
                                    .giftedSecuritiesCapitalGains(p.getGiftedSecuritiesCapitalGains())
                                    .respAipAdditionalTax(p.getRespAipAdditionalTax())
                                    .build())
                            .separateReturns(TaxpayerIncome.SeparateReturns.builder()
                                    .rightsOrThings(p.getEmploymentIncomeOwedAtDeath())
                                    .elected(p.findRightsOrThingsReturn()
                                            .map(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                                            .orElse(null))
                                    .finalReturnClaims(p.findFinalReturnClaims().orElse(null))
                                    .rightsOrThingsClaims(p.findRightsOrThingsReturn()
                                            .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                                            .orElse(null))
                                    .claimsSpouseAmount(p.findRightsOrThingsReturn()
                                            .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaimsSpouseAmount)
                                            .orElse(null))
                                    .build())
                            .elections(TaxpayerIncome.Elections.builder()
                                    .foreignTaxDeduction(p.findForeignNonBusinessIncomeTaxDeducted()
                                            .orElse(null))
                                    .foreignTaxCredit(Claim.of(
                                            p.findForeignTaxCreditClaimed().orElse(null)))
                                    .netCapitalLossForYear(Claim.of(
                                            p.findNetCapitalLossForYearClaimed().orElse(null)))
                                    .netCapitalLosses(Claim.of(
                                            p.findNetCapitalLossesClaimed().orElse(null)))
                                    .nonCapitalLosses(Claim.of(
                                            p.findNonCapitalLossesClaimed().orElse(null)))
                                    .minimumTaxCarryover(Claim.of(
                                            p.findMinimumTaxCarryoverClaimed().orElse(null)))
                                    .gifts(Claim.of(p.findGiftsClaimed().orElse(null)))
                                    .splitPensionAmount(p.findT1032()
                                            .map(PersonalTaxRequest.PensionSplitElection::getSplitPensionAmount)
                                            .orElse(null))
                                    .claimsSpouseAmount(
                                            p.findClaimsSpouseAmount().orElse(null))
                                    .build())
                            .build());
        }
        return MappedIncomes.builder()
                .incomes(incomes)
                .payroll(payroll)
                .deducted(deducted)
                .fromT4Slips(fromT4Slips)
                .build();
    }

    /** The request's year for the engine, its elections as the request gives them. */
    private static FilingYear filingYear(
            PersonalTaxRequest request,
            Map<PersonId, TaxpayerIncome> incomes,
            List<ClaimedDependant> dependants,
            CarriedForward opening,
            InflationIndex inflation) {
        return FilingYear.of(PersonalTaxEngine.HouseholdYear.builder()
                .year(request.getYear())
                .incomes(incomes)
                .policy(request.getPolicy())
                .couple(request.twoOfACouple())
                .donations(householdGifts(request, opening).minus(householdGiftsClaimed(request, opening)))
                .dependants(dependants)
                .childCare(childCare(request))
                .inflation(inflation)
                .build());
    }

    /** {@code request}'s year with the elections {@code held} gives it, the same facts. */
    private FilingYear heldYear(PersonalTaxRequest held, CarriedForward opening, InflationIndex inflation) {
        var incomes = mapIncomes(held, inflation, opening).incomes();
        var dependants = claimedDependants(held, incomes);
        return filingYear(held, withProvincialClaims(held, incomes, dependants), dependants, opening, inflation);
    }

    /**
     * The year's returns, each return's province's claim given on its income; what filing finds refused.
     *
     * @param claimsReadAsGiven whether the returns' claims were refused as given ({@link FilingYear#claimsReadAsGiven})
     */
    private DefaultPersonalTaxEngine.FiledYear filed(
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            Given given,
            boolean claimsReadAsGiven) {
        var opening = given.opening();
        var inflation = given.inflation();
        var dependants = given.dependants();
        var incomes = withProvincialClaims(request, given.incomes(), dependants);
        try {
            return filer.householdReturns(
                    filingYear(request, given, incomes).toBuilder()
                            .claimsReadAsGiven(claimsReadAsGiven)
                            .build(),
                    withoutChildCare == null
                            ? null
                            : heldYear(withoutChildCare, opening, inflation).toBuilder()
                                    .claimsReadAsGiven(claimsReadAsGiven)
                                    .build());
        } catch (FinalReturnClaimsPastEntitlement e) {
            throw new RefusedRequest(withTheCaps(
                    RefusalFiling.builder()
                            .request(request)
                            .withoutChildCare(withoutChildCare)
                            .filer(filer)
                            .opening(opening)
                            .inflation(inflation)
                            .build(),
                    List.of(),
                    ClaimRefusals.finalReturnClaimsRefused(request, e)));
        } catch (RightsOrThingsClaimUnfileable e) {
            throw new RefusedRequest(ClaimRefusals.rightsOrThingsClaimsRefused(request, e));
        } catch (ProvincialClaimUnfileable e) {
            // The one the search met first, with every dependant's claim no option can file.
            var gathered = new ArrayList<>(ClaimRefusals.provincialClaimRefused(request, e));
            ClaimRefusals.householdDependantRefusals(
                            request, incomes, dependants, adultFromAge(given.year(), dependants))
                    .stream()
                    .filter(err -> !gathered.contains(err))
                    .forEach(gathered::add);
            throw new RefusedRequest(gathered);
        } catch (RefusedRequest e) {
            if (!e.refusals().isEmpty()) {
                throw e;
            }
            // No option of the household's claims files the dependants' given claims and none is barred by a caregiver
            // or disability amount: an amount for an eligible dependant named for one not entitled to it (s. 118(1)(b),
            // (4)), the province's with it. The pass refuses them before filing; a year filed unchecked (the year of
            // death's claims of gifts, claimsAsFiled) finds them here, so they can be read as not given (the
            // 20,000-case
            // run's try 5229, seed 3396698744772998921: with none named, no gifts went back, and the minimum tax they
            // leave the year before wasn't in the pool its line 40427 claim is held to).
            var gathered = new ArrayList<Refusal>();
            int adultFromAge = adultFromAge(given.year(), dependants);
            claimRefusals.refuseEligibleDependantClaims(adultFromAge, request, given.incomes(), dependants, gathered);
            claimRefusals.refuseProvincialClaims(adultFromAge, request, given.incomes(), dependants, gathered);
            throw gathered.isEmpty() ? e : new RefusedRequest(gathered);
        }
    }

    /**
     * A final or separate return's lines given past what the return may deduct, and the caps then (s. 118.93), where
     * the pass refuses fields before the year is filed: those lines are refusals of the request as it reads them (a
     * pass's refusals are all of them), which only filing finds, so the year is filed with the fields refused read as
     * not given.
     */
    private List<Refusal> separateReturnLinesRefused(
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            CarriedForward opening,
            InflationIndex inflation,
            List<Refusal> refused) {
        boolean claims = request.getPeople().stream()
                .anyMatch(p -> p.findFinalReturnClaims().isPresent()
                        || p.findRightsOrThingsReturn()
                                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                                .isPresent());
        if (!claims) {
            return List.of();
        }
        var filing = RefusalFiling.builder()
                .request(request)
                .withoutChildCare(withoutChildCare)
                .filer(filer)
                .opening(opening)
                .inflation(inflation)
                .build();
        var past = pastEntitlement(filing, refused);
        return withTheCaps(filing, refused, past).stream()
                .filter(e -> refused.stream().noneMatch(r -> r.field().equals(e.field())))
                .toList();
    }

    @Builder(toBuilder = true)
    private record RefusalFiling(
            PersonalTaxRequest request,
            @Nullable PersonalTaxRequest withoutChildCare,
            PersonalTaxEngine filer,
            CarriedForward opening,
            InflationIndex inflation) {

        RefusalFiling {
            requireNonNull(request);
            requireNonNull(filer);
            requireNonNull(opening);
            requireNonNull(inflation);
        }
    }

    /** Whether {@code field} is the cross-return credit-total caps' (ITA s. 118.93 and the province's counterpart). */
    private static boolean isTheCaps(RefusedField field) {
        return switch (field) {
            case RefusedField.OfPerson person -> person.field() == TaxpayerField.RIGHTS_OR_THINGS_CLAIMS;
            case RefusedField.OfDependant _, RefusedField.OfPrecedingYear _ -> false;
        };
    }

    /**
     * A return's lines {@code past} what it may deduct, and the caps (s. 118.93 and the province's counterpart) on the
     * request with those lines nil too: the caps count only claims no other rule refuses, and a refused line
     * deducts none ({@link RefusedNotGiven}), whichever reading it is.
     *
     * @param notGiven the fields the filing that found {@code past} read as not given
     */
    private List<Refusal> withTheCaps(RefusalFiling filing, List<Refusal> notGiven, List<Refusal> past) {
        var lines = past.stream().filter(e -> !isTheCaps(e.field())).toList();
        if (lines.isEmpty()) {
            return past;
        }
        var gathered = new ArrayList<>(past);
        var linesNil = Stream.concat(notGiven.stream(), lines.stream()).toList();
        pastEntitlement(filing, linesNil).stream()
                .filter(e -> isTheCaps(e.field()))
                .filter(e -> gathered.stream().noneMatch(g -> g.field().equals(e.field())))
                .forEach(gathered::add);
        return gathered;
    }

    /**
     * What a filing of the year with {@code notGiven} read as not given finds past what a final or separate return may
     * deduct (s. 118.93): a return's lines, else the caps; none where it files. What else it can't file (a dependant's
     * claim that leaves the returns no option) is the other reading's to refuse (R1): this filing reads R1's
     * request, and its refusals are R1's, never R0's in their place.
     */
    private List<Refusal> pastEntitlement(RefusalFiling filing, List<Refusal> notGiven) {
        var read = RefusedNotGiven.read(filing.request(), notGiven, rules::ownSpouseOrDependantChoice);
        try {
            filing.filer()
                    .householdReturns(
                            heldYear(read, filing.opening(), filing.inflation()),
                            filing.withoutChildCare() == null
                                    ? null
                                    : heldYear(
                                            RefusedNotGiven.read(
                                                    filing.withoutChildCare(),
                                                    notGiven,
                                                    rules::ownSpouseOrDependantChoice),
                                            filing.opening(),
                                            filing.inflation()));
            return List.of();
        } catch (FinalReturnClaimsPastEntitlement past) {
            return ClaimRefusals.finalReturnClaimsRefused(read, past);
        } catch (RightsOrThingsClaimUnfileable
                | ProvincialClaimUnfileable
                | HouseholdClaims.DependantDisabilityPastEntitlement
                | RefusedRequest other) {
            return List.of();
        }
    }

    /**
     * A credit claimed past what s. 126(1) allows or the tax left for it to come off is taken to the most deducted
     * (line 40500), but a claim of T2209 line 1 in full.
     */
    private List<Warning> foreignTaxCreditsCut(
            Year year, PersonalTaxRequest request, Map<PersonId, PersonalTax> taxes) {
        var warnings = new ArrayList<Warning>();
        for (var p : request.getPeople()) {
            var tax = getRequired(taxes, p.getId());
            p.findForeignTaxCreditClaimed()
                    .filter(claimed -> claimed.isGreaterThan(tax.federalForeignTaxCredit()))
                    .filter(claimed -> !claimed.equals(limitRefusals.foreignTaxCreditable(year, p, tax)))
                    .ifPresent(claimed -> warnings.add(Warning.builder()
                            .year(year)
                            .code(FOREIGN_TAX_CREDIT_PAST_THE_LIMIT)
                            .about(List.of(p.getId()))
                            .amount(claimed.minus(tax.federalForeignTaxCredit()))
                            .message(
                                    "claims more foreign tax credit (T1 line 40500) than s. 126(1) allows or the tax"
                                            + " left for it to come off: the credit is taken as the most deducted (line 40500).")
                            .build()));
        }
        return warnings;
    }

    static final String FOREIGN_TAX_CREDIT_PAST_THE_LIMIT = "FOREIGN_TAX_CREDIT_PAST_THE_LIMIT";

    /**
     * Each T1A that asks for more than the year's loss, by kind: the form caps the total, so the lines past it are cut
     * (the last first, {@link com.jagsits.financial.common.CarryBackWindow#granted}).
     */
    private static List<Warning> carrybacksCut(
            Year year, Map<PersonId, T1ALossCarryback> asked, Map<PersonId, T1ALossCarryback> granted) {
        var warnings = new ArrayList<Warning>();
        asked.forEach((id, carryback) -> {
            var given = granted.getOrDefault(id, T1ALossCarryback.NONE);
            Money nonCapital = carryback.nonCapitalLoss().minus(given.nonCapitalLoss());
            Money netCapital = carryback.netCapitalLoss().minus(given.netCapitalLoss());
            if (nonCapital.isPositive()) {
                warnings.add(cut(year, id, nonCapital, "non-capital loss"));
            }
            if (netCapital.isPositive()) {
                warnings.add(cut(year, id, netCapital, "net capital loss"));
            }
        });
        return warnings;
    }

    private static Warning cut(Year year, PersonId id, Money excess, String kind) {
        return Warning.builder()
                .year(year)
                .code(CarryBackWindow.PAST_THE_LOSS)
                .about(List.of(id))
                .amount(excess)
                .message(CarryBackWindow.pastTheLossMessage("T1A", kind))
                .build();
    }

    /**
     * CPP and EI on the year's pay as one employer's: on all of it by the age alone, none under an election to stop
     * made before the year and not revoked, but in a year CPP covers only some months of (the 18th or 70th birthday's,
     * a death's, one with months a disability excludes or an election to stop made or revoked in it), on the pay
     * received in the months CPP covers, its basic exemption and maximums prorated by them (CPP Act ss. 12(1), 17, 19;
     * validated as given, {@link CppMonthsKnown}). In the year a retirement pension becomes payable, the basic
     * exemption is s. 19(d)'s.
     */
    private PayrollDeductions requiredDeductions(Year year, PersonalTaxRequest.Taxpayer p, InflationIndex inflation) {
        Money employment = p.getEmploymentIncome();
        Money insurable = p.isEiExempt() ? Money.ZERO : employment;
        boolean stopped = CppMonthsKnown.Validator.stoppedBefore(p, year);
        boolean partYear =
                CppMonthsKnown.Validator.partYear(p, year, payrollDeductions.coversPartOfYearAt(year, p.getAge()));
        var pensionPayable = p.findCppRetirementPensionFirstPayment()
                .filter(month -> Year.from(month).equals(year));
        if (stopped || (!partYear && pensionPayable.isEmpty())) {
            return payrollDeductions.deductions(year, p.getAge(), stopped, employment, insurable, inflation);
        }
        Money contributory = partYear ? requireNonNull(p.getPensionableEarnings()) : employment;
        Factor factor = Factor.of(contributoryMonths(year, p, partYear)).dividedBy(Factor.of(12));
        return pensionPayable
                .map(first -> payrollDeductions.deductions(
                        year,
                        contributory,
                        factor,
                        payrollDeductions.basicExemptionInPensionYear(
                                year, contributor(p), first, contributory, inflation),
                        insurable,
                        inflation))
                .orElseGet(() -> payrollDeductions.deductions(year, contributory, factor, insurable, inflation));
    }

    /** Line 27: the businesses' net incomes, a loss netted (CPP Act s. 14). */
    private static Money netSelfEmploymentIncome(List<T2125Lines> businesses) {
        return businesses.stream().map(T2125Lines::netIncome).collect(Money.summing());
    }

    /** One T1 line of the T2125s of a type: their line 8299s (13499, 13699, 13899) or 9946s (13500, 13700, 13900). */
    private static Money incomeOf(
            List<T2125Lines> businesses, PersonalTaxRequest.T2125.Type type, Function<T2125Lines, Money> line) {
        if (businesses.isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (int i = 0; i < businesses.size(); i++) {
            var b = businesses.get(i);
            if (b.type() == type) {
                total = total.plus(line.apply(b));
            }
        }
        return total;
    }

    private PayrollDeductionCalculator.ReturnContributions returnContributionsFromSlips(
            Year year, PersonalTaxRequest.Taxpayer p, Money earnings, InflationIndex inflation) {
        var contributor = contributor(p);
        var slips = p.getT4Slips().stream()
                .map(s -> PayrollDeductionCalculator.T4Earnings.builder()
                        .pensionableEarnings(s.getPensionableEarnings())
                        .insurableEarnings(s.getInsurableEarnings())
                        .deducted(PayrollDeductionCalculator.Deducted.NONE.toBuilder()
                                .cpp(s.getCpp())
                                .secondAdditionalCpp(s.getSecondAdditionalCpp())
                                .eiPremiums(s.getEiPremiums())
                                .build())
                        .build())
                .toList();
        Money contributory = slips.stream()
                .map(PayrollDeductionCalculator.T4Earnings::pensionableEarnings)
                .collect(Money.summing());
        Money selfEmployed = earnings.atLeastZero();
        Money contributorySe = selfEmployed.isPositive()
                ? payrollDeductions.pensionableSelfEmploymentEarnings(
                        year, contributor, contributory.isPositive(), selfEmployed, inflation)
                : Money.ZERO;
        var pensionFirst = p.findCppRetirementPensionFirstPayment()
                .filter(month -> Year.from(month).equals(year));
        Money exemption = pensionFirst
                .map(first -> payrollDeductions.basicExemptionInPensionYear(
                        year,
                        contributor,
                        contributory.isPositive(),
                        first,
                        contributory.plus(contributorySe),
                        inflation))
                .orElse(null);
        Money employerExemption = !contributory.isPositive()
                ? null
                : pensionFirst
                        .map(first -> payrollDeductions.basicExemptionInPensionYear(
                                year, contributor, true, first, contributory, inflation))
                        .orElse(null);
        return payrollDeductions.onReturn(
                year,
                contributor,
                slips,
                selfEmployed,
                PayrollDeductionCalculator.BasicExemptions.builder()
                        .combined(exemption)
                        .employer(employerExemption)
                        .build(),
                inflation);
    }

    /**
     * Schedule 8 Part 4 or 5 on line 27 (CPP Act s. 14), payroll's: s. 13's months and s. 10's contributions, with the
     * year's pay as one employer's T4, its CPP and EI deducted as required ({@link #requiredDeductions}); in the year a
     * retirement pension becomes payable, s. 19(d)'s exemption. None where line 27 is nil or less: no self-employed
     * earnings (s. 14).
     */
    private PayrollDeductionCalculator.@Nullable ReturnContributions selfEmployedContributions(
            Year year,
            PersonalTaxRequest.Taxpayer p,
            @Nullable PayrollDeductions worked,
            Money earnings,
            InflationIndex inflation) {
        if (!earnings.isPositive()) {
            return null;
        }
        var contributor = contributor(p);
        var slips = worked == null
                ? List.<PayrollDeductionCalculator.T4Earnings>of()
                : List.of(PayrollDeductionCalculator.T4Earnings.builder()
                        .pensionableEarnings(worked.pensionableEarnings())
                        .insurableEarnings(worked.insurableEarnings())
                        .deducted(PayrollDeductionCalculator.Deducted.NONE.toBuilder()
                                .cpp(worked.cpp().first())
                                .secondAdditionalCpp(worked.cpp().secondAdditional())
                                .eiPremiums(worked.eiPremiums())
                                .build())
                        .build());
        Money contributory = worked == null ? Money.ZERO : worked.pensionableEarnings();
        Money contributorySe = payrollDeductions.pensionableSelfEmploymentEarnings(
                year, contributor, contributory.isPositive(), earnings, inflation);
        var pensionFirst = p.findCppRetirementPensionFirstPayment()
                .filter(month -> Year.from(month).equals(year));
        // CPP Act s. 19(d): the pension-year basic exemption reads the aggregate of contributory salary and
        // contributory self-employed earnings; the employer deducted on the salary alone (s. 8(2)(a)(i), s.
        // 10(1)(a)(i)).
        Money exemption = pensionFirst
                .map(first -> payrollDeductions.basicExemptionInPensionYear(
                        year,
                        contributor,
                        contributory.isPositive(),
                        first,
                        contributory.plus(contributorySe),
                        inflation))
                .orElse(null);
        Money employerExemption = worked == null
                ? null
                : pensionFirst
                        .map(first -> payrollDeductions.basicExemptionInPensionYear(
                                year, contributor, true, first, contributory, inflation))
                        .orElse(null);
        return payrollDeductions.onReturn(
                year,
                contributor,
                slips,
                earnings,
                PayrollDeductionCalculator.BasicExemptions.builder()
                        .combined(exemption)
                        .employer(employerExemption)
                        .build(),
                inflation);
    }

    /**
     * What the return reads of Schedule 8 Part 4 or 5: line 1, the form's (line 27 prorated by Part 2 line A's months,
     * a loss kept: payroll's), wherever there's a business; s. 10's contributions, lines 31000, 22200, 42100, where
     * line 27 is more than nil.
     */
    private TaxpayerIncome.SelfEmployedCpp selfEmployedCpp(
            Year year,
            PersonalTaxRequest.Taxpayer p,
            @Nullable PayrollDeductions worked,
            List<T2125Lines> businesses,
            PayrollDeductionCalculator.@Nullable ReturnContributions onReturn,
            InflationIndex inflation) {
        if (businesses.isEmpty()) {
            return TaxpayerIncome.SelfEmployedCpp.NONE;
        }
        boolean hasEmploymentPensionable = worked != null
                ? worked.pensionableEarnings().isPositive()
                : p.getT4Slips().stream()
                        .anyMatch(s -> s.getPensionableEarnings().isPositive());
        Money lineOne = payrollDeductions.pensionableSelfEmploymentEarnings(
                year, contributor(p), hasEmploymentPensionable, netSelfEmploymentIncome(businesses), inflation);
        if (onReturn == null || !netSelfEmploymentIncome(businesses).isPositive()) {
            return TaxpayerIncome.SelfEmployedCpp.NONE.toBuilder()
                    .earnings(lineOne)
                    .build();
        }
        return TaxpayerIncome.SelfEmployedCpp.builder()
                .earnings(lineOne)
                .required(onReturn.selfEmployedRequired())
                .credit(onReturn.selfEmployedBaseCpp())
                .deduction(onReturn.selfEmployedDeduction())
                .payable(onReturn.selfEmployedPayable())
                .build();
    }

    /**
     * The months the maximums are prorated by: in a part year those given (pensionableMonths), else the contributor's;
     * in a whole year they're the contributor's too, 12 or none by the age.
     */
    private int contributoryMonths(Year year, PersonalTaxRequest.Taxpayer p, boolean partYear) {
        return p.findPensionableMonths()
                .filter(given -> partYear)
                .orElseGet(() -> payrollDeductions.contributoryMonths(year, contributor(p)));
    }

    /**
     * What the contributory months and s. 19(d) read: the birth date (validated given), the death, an election and its
     * revocation, the disability.
     */
    private static PayrollDeductionCalculator.Contributor contributor(PersonalTaxRequest.Taxpayer p) {
        return PayrollDeductionCalculator.Contributor.builder()
                .birthDate(requireNonNull(p.getBirthDate()))
                .dateOfDeath(p.getDateOfDeath())
                .electedToStop(p.findCppElectedToStop().orElse(null))
                .electionRevoked(p.findCppElectionRevoked().orElse(null))
                .disabledMonths(p.getDisabledMonths())
                .build();
    }

    /** The year's gifts each return alone claims. */
    private static Map<PersonId, Money> ownGifts(PersonalTaxRequest request) {
        var own = new LinkedHashMap<PersonId, Money>();
        request.getPeople().forEach(p -> own.put(p.getId(), p.getOwnGifts()));
        return own;
    }

    /** Each one's T1A. */
    private static Map<PersonId, T1ALossCarryback> lossCarrybacks(PersonalTaxRequest request) {
        var carrybacks = new LinkedHashMap<PersonId, T1ALossCarryback>();
        request.getPeople()
                .forEach(p -> carrybacks.put(p.getId(), p.findLossCarryback().orElse(T1ALossCarryback.NONE)));
        return carrybacks;
    }

    /** The request's child care expenses (s. 63), or null where none are paid. */
    static PersonalTaxEngine.@Nullable ChildCare childCare(PersonalTaxRequest request) {
        var people = request.getPeople();
        boolean any = false;
        outer:
        for (int i = 0; i < people.size(); i++) {
            var childCarePayments = people.get(i).getChildCarePayments();
            for (int j = 0; j < childCarePayments.size(); j++) {
                if (childCarePayments.get(j).getAmount().isPositive()) {
                    any = true;
                    break outer;
                }
            }
        }
        if (!any) {
            return null;
        }
        var payments =
                LinkedHashMap.<PersonId, List<PersonalTaxRequest.ChildCarePayment>>newLinkedHashMap(people.size());
        var weeks = LinkedHashMap.<PersonId, Integer>newLinkedHashMap(people.size());
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            payments.put(p.getId(), p.getChildCarePayments());
            weeks.put(p.getId(), p.getWeeksSupportingPersonUnavailable());
        }
        return PersonalTaxEngine.ChildCare.builder()
                .payments(payments)
                .supportingPersons(request.areSupportingPersons())
                .electedHigherIncome(
                        request.findChildCareElectedHigherIncomeId().orElse(null))
                .weeks(weeks)
                .build();
    }

    /** The other spouse's day of death on a couple's return, if they died in the year. */
    private static @Nullable LocalDate spouseDeath(PersonalTaxRequest request, PersonalTaxRequest.Taxpayer person) {
        var people = request.getPeople();
        PersonId id = person.getId();
        for (int i = 0; i < people.size(); i++) {
            var other = people.get(i);
            if (!other.getId().equals(id)) {
                LocalDate death = other.getDateOfDeath();
                if (death != null) {
                    return death;
                }
            }
        }
        return null;
    }

    /** The request's dependants as the household's returns claim them. */
    private static List<ClaimedDependant> claimedDependants(
            PersonalTaxRequest request, Map<PersonId, TaxpayerIncome> incomes) {
        return request.getDependants().stream()
                .map(d -> {
                    Set<PersonId> claimants =
                            d.getClaimantIds().isEmpty() ? incomes.keySet() : Set.copyOf(d.getClaimantIds());
                    var barred = d.getNotEligibleDependantClaimantIds();
                    return ClaimedDependant.builder()
                            .id(d.findId().orElse(null))
                            .age(d.getAge())
                            .type(d.getType())
                            .disabilityTaxCredit(d.isDisabilityTaxCredit())
                            .infirm(d.isInfirm())
                            .netIncome(d.getNetIncome())
                            .medicalExpenses(d.getMedicalExpenses())
                            .claimants(claimants)
                            .eligibleDependantClaimants(
                                    barred.isEmpty()
                                            ? null
                                            : claimants.stream()
                                                    .filter(id -> !barred.contains(id))
                                                    .collect(Collectors.toSet()))
                            .eligibleIndividual(d.findEligibleIndividualId().orElse(null))
                            .claimsGiven(d.findClaims().isPresent())
                            .eligibleDependantClaimant(d.findClaims()
                                    .flatMap(PersonalTaxRequest.Dependant.Claims::findEligibleDependantClaimantId)
                                    .orElse(null))
                            .caregiverClaimant(d.findClaims()
                                    .flatMap(PersonalTaxRequest.Dependant.Claims::findCaregiverClaimantId)
                                    .orElse(null))
                            .disabilityClaimant(d.findClaims()
                                    .flatMap(PersonalTaxRequest.Dependant.Claims::findDisabilityClaimantId)
                                    .orElse(null))
                            .rightsOrThingsClaimant(d.findClaims()
                                    .flatMap(
                                            PersonalTaxRequest.Dependant.Claims
                                                    ::findRightsOrThingsEligibleDependantClaimantId)
                                    .orElse(null))
                            .finalReturnProvincialClaimant(d.findClaims()
                                    .flatMap(
                                            PersonalTaxRequest.Dependant.Claims
                                                    ::findProvincialEligibleDependantClaimantId)
                                    .orElse(null))
                            .rightsOrThingsProvincialClaimant(d.findClaims()
                                    .flatMap(
                                            PersonalTaxRequest.Dependant.Claims
                                                    ::findRightsOrThingsProvincialEligibleDependantClaimantId)
                                    .orElse(null))
                            .build();
                })
                .toList();
    }

    /** Each return's income with its province's claim given. */
    private static Map<PersonId, TaxpayerIncome> withProvincialClaims(
            PersonalTaxRequest request, Map<PersonId, TaxpayerIncome> incomes, List<ClaimedDependant> dependants) {
        var claimed = new LinkedHashMap<PersonId, TaxpayerIncome>();
        for (var p : request.getPeople()) {
            var income = getRequired(incomes, p.getId());
            claimed.put(
                    p.getId(),
                    income.toBuilder()
                            .separateReturns(income.separateReturns().toBuilder()
                                    .provincialClaim(provincialClaim(p, false, dependants))
                                    .rightsOrThingsProvincialClaim(provincialClaim(p, true, dependants))
                                    .build())
                            .build());
        }
        return claimed;
    }

    private static TaxpayerIncome.@Nullable ProvincialClaim provincialClaim(
            PersonalTaxRequest.Taxpayer p, boolean rightsOrThings, List<ClaimedDependant> dependants) {
        var spouse = p.findClaimsProvincialSpouseAmount(rightsOrThings).orElse(null);
        if (spouse == null) {
            return null;
        }
        boolean named = dependants.stream().anyMatch(d -> p.getId().equals(d.provincialClaimant(rightsOrThings)));
        return TaxpayerIncome.ProvincialClaim.builder()
                .claimant(p.getId())
                .rightsOrThings(rightsOrThings)
                .spouse(spouse)
                .dependantNamed(named)
                .build();
    }

    /** The household's gifts, the year's and those carried in not expired. */
    static Money householdGifts(PersonalTaxRequest request, CarriedForward opening) {
        return request.getDonations().plus(Money.sum(opening.donations().values()));
    }

    /** Of the household's gifts, what the claims given take: each past the claimant's own (claimed first). */
    static Money householdGiftsClaimed(PersonalTaxRequest request, CarriedForward opening) {
        return Money.sum(request.getPeople().stream()
                .flatMap(p -> p.findGiftsClaimed().stream()
                        .map(claimed -> claimed.minus(ownGifts(p, opening)).atLeastZero()))
                .toList());
    }

    /**
     * The gifts only a person's return claims: their own, the year's and those carried in not expired, and their
     * estate's (s. 118.1(1) "total charitable gifts" (c)(i)(C)) on a return that may claim them.
     */
    static Money ownGifts(PersonalTaxRequest.Taxpayer p, CarriedForward opening) {
        return p.getOwnGifts()
                .plus(p.getEstateGiftsItMayClaim())
                .plus(Money.sum(
                        opening.ownDonations().getOrDefault(p.getId(), Map.of()).values()));
    }

    public MarginalRates marginalRates(Year year, Province province, int age) {
        return marginalRates.marginalRates(year, province, age);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year, y -> taxEngine.tablesUsed(y).plus(rules.tablesUsed(y)).plus(payrollDeductions.tablesUsed(y)));
    }
}
