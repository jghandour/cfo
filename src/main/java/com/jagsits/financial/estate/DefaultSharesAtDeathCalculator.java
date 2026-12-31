package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.NeverBelow;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.WindUpGroups;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.FinalReturnsFiler.ChosenKey;
import com.jagsits.financial.estate.FinalReturnsFiler.FinalReturnFiling;
import com.jagsits.financial.estate.FinalReturnsFiler.FinalReturnRefusal;
import com.jagsits.financial.estate.FinalReturnsFiler.FinalReturnsFiled;
import com.jagsits.financial.estate.SharesAtDeath.Payout;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import com.jagsits.financial.estate.SharesAtDeathRules.WindUpDisposition;
import com.jagsits.financial.payroll.PayrollDeductions;
import com.jagsits.financial.personal.tax.*;
import java.math.BigDecimal;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The pure calculator: every election given ({@link Elected}), so it chooses nothing; {@link
 * ElectingSharesAtDeathCalculator} chooses what a request leaves out, its rules here, where the work they share is.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class DefaultSharesAtDeathCalculator {

    /**
     * One evaluation of a candidate line 100 or pipeline note election with its level (Optimum.Levelled): the estate's
     * {@code toHeirs}, the figures through which it reads the election, the corporation's tooth, and, where known, the
     * most the heirs can be left at it or any greater election ({@code ceilingOnward}).
     */
    @Builder(toBuilder = true)
    record LevelledOutcome(
            WorkingMoney value,
            List<Money> level,
            Money tooth,
            @Nullable WorkingMoney ceilingOnward) {

        LevelledOutcome {
            requireNonNull(value);
            level = List.copyOf(level);
            requireNonNull(tooth);
        }
    }

    /** The line 100 election a search chose and its convergence. */
    @Builder(toBuilder = true)
    record CapitalDividendFound(Money value, Convergence convergence) {}

    /** Parameters for an anchored line 100 search ({@link CapitalDividendSearcher#searchAnchored}). */
    @Builder(toBuilder = true)
    record CapitalDividendScope(
            Holding holding,
            WorkingMoney filingNoise,
            Money high,
            @Nullable Money ceiling,
            Optimum.Anchoring anchoring,
            int limit) {

        CapitalDividendScope {
            requireNonNull(holding);
            requireNonNull(filingNoise);
            requireNonNull(high);
            requireNonNull(anchoring);
        }
    }

    /**
     * Searches a holding's 50% solution capital dividend (supplied by {@link ElectingSharesAtDeathCalculator}), from nil
     * to {@code high}; {@code ceiling}, where known, an amount the heirs' amount is never above.
     */
    @FunctionalInterface
    interface CapitalDividendSearcher {
        CapitalDividendFound search(
                Holding holding,
                WorkingMoney filingNoise,
                Money high,
                @Nullable Money ceiling,
                int limit,
                Function<Money, LevelledOutcome> evaluate);

        default CapitalDividendFound searchAnchored(
                CapitalDividendScope search, Function<Money, LevelledOutcome> evaluate) {
            return search(
                    search.holding(), search.filingNoise(), search.high(), search.ceiling(), search.limit(), evaluate);
        }
    }

    /**
     * Searches the part of a deceased's estate's net capital loss {@code excess} carried back (s. 164(6)(c)) where the
     * estate's outcome, the final returns' tax and its T3's ({@code outcomeTax}, of that {@code shape}), is least
     * (supplied by {@link ElectingSharesAtDeathCalculator}), with how its search ended.
     */
    @FunctionalInterface
    interface LossCarriedBackSearcher {
        Solved<Money> search(Money excess, Optimum.Shape shape, Function<Money, WorkingMoney> outcomeTax);
    }

    /** Parameters for a post-mortem pipeline promissory note search ({@link PipelineNoteSearcher#search}). */
    @Builder(toBuilder = true)
    record PipelineNoteSearchScope(
            Holding holding,
            WorkingMoney filingNoise,
            Money low,
            Money high,
            @Nullable Money ceiling,
            boolean levelled,
            int limit) {

        PipelineNoteSearchScope {
            requireNonNull(holding);
            requireNonNull(filingNoise);
            requireNonNull(low);
            requireNonNull(high);
        }
    }

    /**
     * Searches a post-mortem pipeline's promissory note D (supplied by {@link ElectingSharesAtDeathCalculator}): on
     * {@link Optimum#lowestLevelled} when {@code scope.levelled()}, with {@code scope.ceiling()} where known as an
     * upper bound on the heirs' amount; else on {@link Optimum#highestToothed}.
     */
    @FunctionalInterface
    interface PipelineNoteSearcher {
        CapitalDividendFound search(PipelineNoteSearchScope scope, Function<Money, LevelledOutcome> evaluate);
    }

    /** A holding identified by its holder and corporation. */
    @Builder(toBuilder = true)
    record HoldingKey(PersonId holderId, CorporationId corporationId) {
        static HoldingKey of(PersonId holderId, CorporationId corporationId) {
            return HoldingKey.builder()
                    .holderId(holderId)
                    .corporationId(corporationId)
                    .build();
        }
    }

    /** s. 84.1 hard cost E and note limit for a pipeline holding. */
    @Builder
    record PipelineBasis(Money valueAtDeath, Money paidUpCapital, Money groundAcb, Money hardCost, Money noteLimit) {}

    /**
     * Federal lines' cent-rounding noise on the deceased's final return as the gain on the shares moves: income lines
     * (taxable capital gains line 12700, net capital loss balance s. 111(2), 2), federal chart tax (2), credits at
     * rate and top-up credit (2), credit bases at 0.15 (age reduction, medical 3% threshold, basic personal amount
     * reduction, 0.45), and OAS recovery (1): 7.45 half-cents. No minimum tax in the year of death (s. 127.55(c)).
     * Provincial lines are supplied by {@link PersonalTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_FINAL_RETURN_NOISE = WorkingMoney.of(new BigDecimal("0.03725"));

    /**
     * Federal lines' cent-rounding noise on the surviving spouse's return moved by the deceased's income: credits at
     * rate and top-up credit (2), transfer chart tax (2) and amount (0.15), and T691 credits allowed (1): 5.15
     * half-cents. Provincial lines are supplied by {@link PersonalTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_SPOUSE_NOISE = WorkingMoney.of(new BigDecimal("0.02575"));

    /**
     * Federal lines' cent-rounding noise for a minimum tax carryover (s. 120.2(1)): T691 adjusted taxable income at
     * 20.5% (0.21), gross minimum amount, credits allowed and donation credit allowed (1 each): 3.21 half-cents.
     * Provincial share is supplied by {@link PersonalTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_MINIMUM_TAX_CARRYOVER_NOISE = WorkingMoney.of(new BigDecimal("0.01605"));

    /**
     * Federal lines' cent-rounding noise for each preceding year reassessed (s. 152(6)(c)): federal final-return lines
     * (7.45) plus minimum tax lines (adjusted taxable income 0.21, gross minimum amount 1, credits allowed 1): 9.66
     * half-cents. Provincial lines are supplied by {@link PersonalTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_PRECEDING_YEAR_NOISE = WorkingMoney.of(new BigDecimal("0.0483"));

    /**
     * Federal lines' cent-rounding noise for a separate return of rights or things (s. 70(2)): credits at rate and
     * top-up credit (1 each): 2 half-cents. Provincial lines are supplied by
     * {@link PersonalTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_RIGHTS_OR_THINGS_NOISE = WorkingMoney.of(new BigDecimal("0.01"));

    /**
     * Federal lines' cent-rounding noise for tuition carried forward (Schedule 11): chart tax (2) and amount (0.15):
     * 2.15 half-cents. Provincial lines are supplied by {@link PersonalTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_TUITION_NOISE = WorkingMoney.of(new BigDecimal("0.01075"));

    /** Where a law change reduces the taxable capital gains (the 2024 proposal's s. 38.01), its line to the cent: 1. */
    static final WorkingMoney LAW_CHANGE_NOISE = WorkingMoney.of(new BigDecimal("0.005"));

    /**
     * Federal gift lines' cent-rounding noise (s. 118.1(1)): net income limit (1), Schedule 9's three tiers (3), and
     * the least-tax claim searched to the cent (2): 6 half-cents. Provincial gift credit tiers are supplied by
     * {@link PersonalTaxCalculator#solverBounds} or {@link EstateIncomeTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_GIFTS_NOISE = WorkingMoney.of(new BigDecimal("0.03"));

    /**
     * Federal lines' cent-rounding noise on the estate's T3 moved by capital gains: Schedule 1 taxable capital gains at
     * the 33% federal top rate (0.33) and federal tax on taxable income (1): 1.33 half-cents. A graduated rate estate
     * pays no minimum tax (s. 127.55(f)(i)). Provincial lines are supplied by
     * {@link EstateIncomeTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_ESTATE_GAINS_NOISE = WorkingMoney.of(new BigDecimal("0.00665"));

    /**
     * Federal lines' cent-rounding noise on the estate's T3 moved by taxable dividends: gross-up at the 33% federal top
     * rate (0.33), federal tax on taxable income (1), and federal dividend tax credit (1): 2.33 half-cents. Provincial
     * lines are supplied by {@link EstateIncomeTaxCalculator#solverBounds}.
     */
    private static final WorkingMoney FEDERAL_ESTATE_DIVIDENDS_NOISE = WorkingMoney.of(new BigDecimal("0.01165"));

    /**
     * The final return's foreign tax lines, where a person pays foreign non-business tax (s. 126(1), 20(12)): the
     * federal and provincial foreign tax credits, 1 each, and line 23200's deduction, a whole cent searched, 2: 4
     * half-cents.
     */
    static final WorkingMoney FOREIGN_TAX_NOISE = WorkingMoney.of(new BigDecimal("0.02"));

    /** Rounding noise for a deceased's final return in {@code province}. */
    static WorkingMoney finalReturnNoise(PersonalTaxCalculator personalTax, Province province) {
        return FEDERAL_FINAL_RETURN_NOISE.plus(
                personalTax.solverBounds(province).finalReturn().toWorking());
    }

    /** Rounding noise for a surviving spouse's return in {@code province}. */
    static WorkingMoney spouseNoise(PersonalTaxCalculator personalTax, Province province) {
        return FEDERAL_SPOUSE_NOISE.plus(
                personalTax.solverBounds(province).spouse().toWorking());
    }

    /** Rounding noise for a minimum tax carryover in {@code province}. */
    static WorkingMoney minimumTaxCarryoverNoise(PersonalTaxCalculator personalTax, Province province) {
        return FEDERAL_MINIMUM_TAX_CARRYOVER_NOISE.plus(
                personalTax.solverBounds(province).minimumTaxCarryover().toWorking());
    }

    /** Rounding noise for one reassessed preceding year in {@code province}. */
    static WorkingMoney precedingYearNoise(PersonalTaxCalculator personalTax, Province province) {
        return FEDERAL_PRECEDING_YEAR_NOISE.plus(
                personalTax.solverBounds(province).precedingYear().toWorking());
    }

    /** Rounding noise for a separate return of rights or things in {@code province}. */
    static WorkingMoney rightsOrThingsNoise(PersonalTaxCalculator personalTax, Province province) {
        return FEDERAL_RIGHTS_OR_THINGS_NOISE.plus(
                personalTax.solverBounds(province).rightsOrThings().toWorking());
    }

    /** Rounding noise for tuition carried forward in {@code province}. */
    static WorkingMoney tuitionNoise(PersonalTaxCalculator personalTax, Province province) {
        return FEDERAL_TUITION_NOISE.plus(
                personalTax.solverBounds(province).tuition().toWorking());
    }

    /** Rounding noise for charitable gifts on personal returns in {@code province}. */
    static WorkingMoney personalGiftsNoise(PersonalTaxCalculator personalTax, Province province) {
        return FEDERAL_GIFTS_NOISE.plus(
                personalTax.solverBounds(province).gifts().toWorking());
    }

    /** Rounding noise for capital gains on the estate's T3 in {@code province}. */
    static WorkingMoney estateGainsNoise(EstateIncomeTaxCalculator estateTax, Province province) {
        return FEDERAL_ESTATE_GAINS_NOISE.plus(
                estateTax.solverBounds(province).gains().toWorking());
    }

    /** Rounding noise for taxable dividends on the estate's T3 in {@code province}. */
    static WorkingMoney estateDividendsNoise(EstateIncomeTaxCalculator estateTax, Province province) {
        return FEDERAL_ESTATE_DIVIDENDS_NOISE.plus(
                estateTax.solverBounds(province).dividends().toWorking());
    }

    /** Rounding noise for charitable gifts on the estate's T3 in {@code province}. */
    static WorkingMoney estateGiftsNoise(EstateIncomeTaxCalculator estateTax, Province province) {
        return FEDERAL_GIFTS_NOISE.plus(estateTax.solverBounds(province).gifts().toWorking());
    }

    /**
     * The pension split personal tax chooses where the couple may split (T1032, {@code LEAST_TAX}), the couple filing
     * in {@code giver}'s and {@code receiver}'s provinces: the couple's tax within its search's margin of its least
     * ({@link PersonalTaxCalculator#pensionSplitMargin}), and the cent of its tie rule's window; with a split on last
     * year's returns, {@code PensionSplitting.LeastTax.NEAR_THE_LEAST} more ({@link #filingNoise}). The other
     * elections it chooses (the claims the returns share, a rights or things return) take the exact least tax, which
     * keeps the slope and adds none.
     */
    static WorkingMoney pensionSplitNoise(PersonalTaxCalculator personalTax, Province giver, Province receiver) {
        return personalTax.pensionSplitMargin(giver, receiver).plus(Money.CENT).toWorking();
    }

    /**
     * The noise the final returns {@code returns} add to a search's measure beyond the base return noise, from what
     * they can have: gifts (the household's or a person's, given or carried forward), foreign non-business tax paid,
     * and a pension split (personal tax writes a person's T1032 lines where the couple may split, from their ages and
     * pension income, which the gain on the shares doesn't move: read off {@code withoutShares}, the returns filed
     * without the shares), with last year's split nearer the least by {@code NEAR_THE_LEAST}, the split's margin
     * {@code personalTax}'s for the provinces of the two who may split; a spouse's return, a minimum tax carryover,
     * each preceding year reassessed, a return of rights or things, tuition carried forward, and a law change to the
     * gains' inclusion.
     */
    static WorkingMoney filingNoise(
            PersonalTaxRequest returns, PersonalTaxResponse withoutShares, PersonalTaxCalculator personalTax) {
        var people = returns.getPeople();
        WorkingMoney noise = WorkingMoney.ZERO;
        boolean gifts = returns.getDonations().isPositive()
                || returns.getDonationsCarriedForward().values().stream().anyMatch(Money::isPositive)
                || people.stream()
                        .anyMatch(p -> p.getOwnGifts().plus(p.getEstateGifts()).isPositive()
                                || p.getOwnGiftsCarriedForward().values().stream()
                                        .anyMatch(Money::isPositive));
        if (gifts) {
            noise = noise.plus(maxNoise(people, p -> personalGiftsNoise(personalTax, p.getProvince())));
        }
        if (people.stream().anyMatch(p -> p.getTotalForeignNonBusinessTaxPaid().isPositive())) {
            noise = noise.plus(FOREIGN_TAX_NOISE);
        }
        var splitting = people.stream()
                .filter(p -> {
                    var filed = withoutShares.people().get(p.getId());
                    return filed != null && filed.tax().t1032() != null;
                })
                .map(PersonalTaxRequest.Taxpayer::getProvince)
                .toList();
        if (!splitting.isEmpty()) {
            noise = noise.plus(pensionSplitNoise(personalTax, splitting.getFirst(), splitting.getLast()));
            if (people.stream()
                    .anyMatch(p -> p.getSplitPensionDeductionLastYear().isPositive())) {
                noise = noise.plus(PensionSplitting.LeastTax.NEAR_THE_LEAST.toWorking());
            }
        }
        if (people.size() > 1) {
            noise = noise.plus(maxNoise(people, p -> spouseNoise(personalTax, p.getProvince())));
        }
        var withCarryover = people.stream()
                .filter(p -> p.getMinimumTaxCarriedForward().values().stream().anyMatch(Money::isPositive))
                .toList();
        if (!withCarryover.isEmpty()) {
            noise = noise.plus(maxNoise(withCarryover, p -> minimumTaxCarryoverNoise(personalTax, p.getProvince())));
        }
        for (var py : returns.getPrecedingYears()) {
            var pyPeople = py.getPeople().isEmpty() ? people : py.getPeople();
            noise = noise.plus(maxNoise(pyPeople, p -> precedingYearNoise(personalTax, p.getProvince())));
        }
        var withRights = people.stream()
                .filter(p -> p.getEmploymentIncomeOwedAtDeath().isPositive())
                .toList();
        if (!withRights.isEmpty()) {
            noise = noise.plus(maxNoise(withRights, p -> rightsOrThingsNoise(personalTax, p.getProvince())));
        }
        var withTuition = people.stream()
                .filter(p -> p.getTuitionCarriedForward().isPositive()
                        || p.getProvincialTuitionCarriedForward().isPositive())
                .toList();
        if (!withTuition.isEmpty()) {
            noise = noise.plus(maxNoise(withTuition, p -> tuitionNoise(personalTax, p.getProvince())));
        }
        if (!returns.getLawChanges().equals(LawChanges.NONE)) {
            noise = noise.plus(LAW_CHANGE_NOISE);
        }
        return noise;
    }

    private static WorkingMoney maxNoise(
            List<PersonalTaxRequest.Taxpayer> people, Function<PersonalTaxRequest.Taxpayer, WorkingMoney> perPerson) {
        return people.stream().map(perPerson).reduce(WorkingMoney.ZERO, WorkingMoney::max);
    }

    /**
     * The household's tax the final returns' filing has: the year's every return's, and the change in the preceding
     * years it reassesses (s. 152(6)(c): the losses and a final return's gifts carried back to them), so the tax on the
     * shares counts the refund their gain costs there.
     */
    static Money householdTax(PersonalTaxResponse filed) {
        return filed.totalTax()
                .plus(filed.precedingYears().stream()
                        .flatMap(y -> y.people().values().stream())
                        .map(PersonalTaxResponse.Reassessed::taxChange)
                        .collect(Money.summing()));
    }

    /**
     * Whether {@code returns} carries features that can make household tax rise as one deceased's capital gain falls
     * (child-care lower-income allocation s. 63(2), gift-limit cap s. 118.1(1), preceding-year carry-backs, separate
     * rights-or-things return, or a couple's medical claims): without them, carrying back the full s. 164(6) excess
     * minimizes tax.
     */
    static boolean hasNonMonotoneFeature(PersonalTaxRequest returns) {
        var people = returns.getPeople();
        if (!returns.getPrecedingYears().isEmpty()
                || people.stream()
                        .anyMatch(p -> p.getEmploymentIncomeOwedAtDeath().isPositive())) {
            return true;
        }
        boolean gifts = returns.getDonations().isPositive()
                || returns.getDonationsCarriedForward().values().stream().anyMatch(Money::isPositive)
                || people.stream()
                        .anyMatch(p -> p.getOwnGifts().plus(p.getEstateGifts()).isPositive()
                                || p.getOwnGiftsCarriedForward().values().stream()
                                        .anyMatch(Money::isPositive));
        if (gifts) {
            return true;
        }
        if (people.size() <= 1) {
            return false;
        }
        return people.stream()
                        .anyMatch(p -> !p.getChildCarePayments().isEmpty()
                                || !p.getMedicalExpenses().isEmpty())
                || returns.getDependants().stream()
                        .anyMatch(d -> !d.getMedicalExpenses().isEmpty());
    }

    /**
     * Maximum evaluations for one holding's 50% solution capital dividend search, as the beans have it: the stored case
     * of the shares-at-death design's F32, in the history (a 30% holding) took 19,965 with every term the final returns
     * can add to the noise, so this leaves it room.
     */
    static final int CAPITAL_DIVIDEND_LIMIT = 30_000;

    /** The rounds the estates' ways out, each chosen on the others', get to stop changing before every one is tried. */
    private static final int WAY_ROUNDS = 10;

    private final TablesByYear tablesUsed = new TablesByYear();

    private final PersonalTaxCalculator personalTaxCalculator;
    private final EstateIncomeTaxCalculator estateIncomeTaxCalculator;
    private final CorporateTaxCalculator corporateTaxCalculator;
    private final SharesAtDeathRules rules;
    private final String engineVersion;

    /** Evaluations for one holding's 50% solution capital dividend search (a test lowers it to stop one short). */
    private final int capitalDividendLimit;

    /** Rounds for a corporation's refund kept to settle in (a test lowers it to stop one short). */
    private final int refundKeptRounds;

    /**
     * Whether each line 100 the search derives inside a tooth is also filed and checked against the derived wind-up (a
     * test's check of {@code Run.limitedToWithin}; the beans' calculator never checks).
     */
    private final boolean derivedWindUpsChecked;

    DefaultSharesAtDeathCalculator(
            PersonalTaxCalculator personalTaxCalculator,
            EstateIncomeTaxCalculator estateIncomeTaxCalculator,
            CorporateTaxCalculator corporateTaxCalculator,
            SharesAtDeathRules rules,
            String engineVersion) {
        this(
                personalTaxCalculator,
                estateIncomeTaxCalculator,
                corporateTaxCalculator,
                rules,
                engineVersion,
                CAPITAL_DIVIDEND_LIMIT,
                RefundKept.ROUNDS,
                false);
    }

    SharesAtDeath calculate(Elected<SharesAtDeathRequest> elected) {
        return calculate(elected, new Asking());
    }

    /**
     * The request with its wind-ups' classes' figures where they give them (one fact in one place): each fixed claim
     * naming its class that class's redemption value, each share of it its holders' shares of the class and their
     * paid-up capital, and each holding's paid-up capital its holders' part of every class's (s. 84(2), s. 89(1)
     * "paid-up capital" (a)); the request as it is where no wind-up gives its classes.
     */
    static SharesAtDeathRequest classed(SharesAtDeathRequest request) {
        var windUps = new HashMap<CorporationId, WindUpYear>();
        request.getCorporations()
                .forEach(c -> c.findWindUp()
                        .filter(w -> !w.getShareClasses().isEmpty())
                        .ifPresent(w -> windUps.put(c.getId(), w)));
        if (windUps.isEmpty()) {
            return request;
        }
        var claims = new ArrayList<FixedClaim>();
        var classOfClaim = new HashMap<String, ShareClassId>();
        for (var claim : request.getFixedClaims()) {
            claim.findShareClassId().ifPresent(k -> classOfClaim.put(claim.getId(), k));
            claims.add(claim.findShareClassId()
                    .map(k -> claim.toBuilder()
                            .redemptionValue(classOf(request, claim.getCorporationId(), k)
                                    .findRedemptionValue()
                                    .orElseThrow())
                            .build())
                    .orElse(claim));
        }
        var holdings = new ArrayList<Holding>();
        for (var holding : request.getHoldings()) {
            var windUp = windUps.get(holding.getCorporationId());
            holdings.add(
                    windUp == null
                            ? holding
                            : holding.toBuilder()
                                    .sharesPaidUpCapital(paidUpCapitalOf(windUp, holding.heldInTheWindUpBy()))
                                    .fixedClaimShares(classedShares(
                                            windUp,
                                            holding.getFixedClaimShares(),
                                            classOfClaim,
                                            holding.heldInTheWindUpBy()))
                                    .build());
        }
        var others = new ArrayList<OtherHolding>();
        for (var other : request.getOtherHoldings()) {
            var windUp = windUps.get(other.getCorporationId());
            var holders = other.heldInTheWindUpBy().map(List::of).orElse(List.of());
            others.add(
                    windUp == null
                            ? other
                            : other.toBuilder()
                                    .sharesPaidUpCapital(paidUpCapitalOf(windUp, holders))
                                    .fixedClaimShares(
                                            classedShares(windUp, other.getFixedClaimShares(), classOfClaim, holders))
                                    .build());
        }
        return request.toBuilder()
                .fixedClaims(claims)
                .holdings(holdings)
                .otherHoldings(others)
                .build();
    }

    /**
     * The paid-up capital of the shares the wind-up lists {@code holders} holding: each class's by their shares of its
     * issued, at the cent (s. 89(1) "paid-up capital" (a)), summed.
     */
    private static Money paidUpCapitalOf(WindUpYear windUp, List<PartyId> holders) {
        Money capital = Money.ZERO;
        for (var k : windUp.getShareClasses()) {
            capital = capital.plus(classPaidUpCapital(windUp, k, holders));
        }
        return capital;
    }

    private static Money classPaidUpCapital(WindUpYear windUp, WindUpYear.ClassOfShares k, List<PartyId> holders) {
        BigDecimal issued = windUp.issuedShares(k);
        BigDecimal held = ClassedFixedClaims.Validator.held(windUp, k.getId(), holders);
        return issued.signum() <= 0 || held.signum() <= 0
                ? Money.ZERO
                : k.getPaidUpCapital().times(Ratio.of(held, issued));
    }

    /**
     * Each share of a claim naming its class with the wind-up's figures: the shares of the class its wind-up holders
     * hold of the issued, and their paid-up capital; the others as given.
     */
    private static List<FixedClaimShare> classedShares(
            WindUpYear windUp,
            List<FixedClaimShare> shares,
            Map<String, ShareClassId> classOfClaim,
            List<PartyId> holders) {
        var classed = new ArrayList<FixedClaimShare>();
        for (var share : shares) {
            var id = classOfClaim.get(share.getClaimId());
            var k = id == null
                    ? null
                    : windUp.getShareClasses().stream()
                            .filter(c -> c.getId().equals(id))
                            .findFirst()
                            .orElse(null);
            BigDecimal issued = k == null ? BigDecimal.ZERO : windUp.issuedShares(k);
            if (k == null || issued.signum() <= 0) {
                classed.add(share);
                continue;
            }
            classed.add(share.toBuilder()
                    .share(null)
                    .shares(ClassedFixedClaims.Validator.held(windUp, k.getId(), holders))
                    .issuedShares(issued)
                    .sharesPaidUpCapital(classPaidUpCapital(windUp, k, holders))
                    .build());
        }
        return classed;
    }

    /** The corporation's class {@code id} on its wind-up (validated: KnownFixedClaims). */
    static WindUpYear.ClassOfShares classOf(SharesAtDeathRequest request, CorporationId corporation, ShareClassId id) {
        return request.getCorporations().stream()
                .filter(c -> c.getId().equals(corporation))
                .flatMap(c -> c.findWindUp().stream())
                .flatMap(w -> w.getShareClasses().stream())
                .filter(k -> k.getId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    /**
     * The request with its corporations route-free years written from the routes it gives (routesWritten): each s. 88(1)
     * subsidiary's {@code payoutShare} and {@code propertyDistributed}, worked by {@link WindUpGroups} from the
     * subsidiary's own wind-up. The request as it is where it gives none, or where no corporation has a subsidiary.
     */
    private SharesAtDeathRequest routed(SharesAtDeathRequest given, Asking asking) {
        var request = classed(given);
        if (!request.routesWritten()
                || request.getCorporations().stream()
                        .allMatch(c -> c.findWindUp()
                                .map(w -> w.getSubsidiaries().isEmpty())
                                .orElse(true))) {
            return request;
        }
        var groups = windUpGroups(request, asking);
        var written = new ArrayList<CorporateTaxYear>();
        for (var c : request.getCorporations()) {
            written.add(getRequired(groups.routed(c.getId()), c.getId()));
        }
        asking.tables = asking.tables.plus(groups.tables());
        return request.toBuilder().corporations(written).build();
    }

    /**
     * The wind-ups' routes the request gives: each subsidiary it lists the way it says, every other not in kind (the
     * pure calculation chooses none), the outside associates added to each group's first member of a named group. A
     * listed subsidiary distributing in kind goes out in kind whatever its {@code distributedOnWindingUp} says (its
     * way out not in kind).
     */
    private WindUpGroups windUpGroups(SharesAtDeathRequest request, Asking asking) {
        if (asking.groups == null) {
            var inKind = new HashSet<CorporationId>();
            request.getSubsidiariesWoundUp().stream()
                    .filter(s -> s.findPropertyDistributed().orElse(false))
                    .forEach(s -> inKind.add(s.getCorporationId()));
            var byId = new LinkedHashMap<CorporationId, CorporateTaxYear>();
            request.getCorporations()
                    .forEach(c -> byId.put(
                            c.getId(),
                            inKind.contains(c.getId())
                                    ? c.withWindUp(c.getWindUp().withDistributedOnWindingUp(false))
                                    : c));
            var routes = new HashMap<CorporationId, Boolean>();
            byId.keySet().forEach(id -> routes.put(id, false));
            request.getSubsidiariesWoundUp()
                    .forEach(s -> routes.put(
                            s.getCorporationId(), s.findPropertyDistributed().orElseThrow()));
            asking.groups = new WindUpGroups(
                    corporateTaxCalculator,
                    request.getWindUpYear(),
                    request.getLawChanges(),
                    List.copyOf(byId.keySet()),
                    id -> getRequired(byId, id),
                    request::getPrecedingYears,
                    outsideAssociates(request),
                    routes,
                    false);
        }
        return asking.groups;
    }

    /**
     * A group's years with each named associated group's members outside it given on its first (s. 125(3), (5.1)):
     * the request's {@code outsideAssociates} of the group, and the request's own corporations of the group filed
     * outside this one (a sibling wound up in its own group), from their years.
     */
    static Function<Collection<CorporateTaxYear>, List<CorporateTaxYear>> outsideAssociates(
            SharesAtDeathRequest request) {
        return group -> withOutsideAssociates(request, group);
    }

    static List<CorporateTaxYear> withOutsideAssociates(
            SharesAtDeathRequest request, Collection<CorporateTaxYear> group) {
        var filed = new HashSet<CorporationId>();
        group.forEach(c -> filed.add(c.getId()));
        var given = new HashSet<String>();
        var years = new ArrayList<CorporateTaxYear>();
        for (var c : group) {
            var name = c.getAssociatedGroup();
            if (name == null || !given.add(name)) {
                years.add(c);
                continue;
            }
            var outside = request.getOutsideAssociates().stream()
                    .filter(o -> name.equals(o.getAssociatedGroup()))
                    .toList();
            var others = request.getCorporations().stream()
                    .filter(o -> name.equals(o.getAssociatedGroup()) && !filed.contains(o.getId()))
                    .toList();
            var members = OutsideAssociates.of(request.getWindUpYear(), others);
            years.add(
                    outside.isEmpty() && others.isEmpty()
                            ? c
                            : c.toBuilder()
                                    .outsideAssociates(OutsideAssociates.builder()
                                            .businessLimitShare(OutsideAssociates.totalShare(Stream.concat(
                                                    outside.stream()
                                                            .map(
                                                                    SharesAtDeathCalculator.OutsideAssociate
                                                                            ::findBusinessLimitShare),
                                                    Stream.of(members.findBusinessLimitShare()))))
                                            .adjustedAggregateInvestmentIncome(outside.stream()
                                                    .map(
                                                            SharesAtDeathCalculator.OutsideAssociate
                                                                    ::getAdjustedAggregateInvestmentIncome)
                                                    .reduce(
                                                            members.getAdjustedAggregateInvestmentIncome(),
                                                            Money::plus))
                                            .taxableCapital(outside.stream()
                                                    .map(SharesAtDeathCalculator.OutsideAssociate::getTaxableCapital)
                                                    .reduce(members.getTaxableCapital(), Money::plus))
                                            .build())
                                    .build());
        }
        return years;
    }

    /**
     * The request's forms, from what {@code asking} has already worked out for it: the FINAL_RETURNS rule's own
     * calculation where the request is the one it wrote (each entry it wrote its filing's complete request's, so the
     * calculation again would file each as a hit on it).
     */
    SharesAtDeath calculate(Elected<SharesAtDeathRequest> elected, Asking asking) {
        var written = asking.finalReturnsWritten;
        if (written != null && written.request().equals(elected.request())) {
            return written.result();
        }
        return calculated(elected.request(), asking);
    }

    /**
     * The request's forms: the holdings passing to the spouse or a spouse trust each its row, the rest the estate's
     * ({@link #estatesCalculated}).
     */
    SharesAtDeath calculated(SharesAtDeathRequest given, Asking asking) {
        return withTheSpouse(given, asking, estate -> estatesCalculated(estate, asking));
    }

    /**
     * The request's forms with its holdings passing to the spouse or a spouse trust (SpouseRollovers): their rows, and
     * the estate's ({@code estates}, the pure calculation's or the electing one's) worked on the request without them,
     * its final returns with the rows' gains, so its ways are measured with them on both sides; {@code withoutShares}
     * filed without any. A request with none is the estate's as it is; one with no holding passing to the estate files
     * the final returns with the rows' gains alone, a filing of its own ({@link FinalReturnFiling#withTheSpouse}),
     * with its finalReturnElections entry where given, else as personal tax chooses.
     */
    SharesAtDeath withTheSpouse(
            SharesAtDeathRequest given, Asking asking, Function<SharesAtDeathRequest, SharesAtDeath> estates) {
        if (!SpouseRollovers.anyToTheSpouse(given)) {
            var result = estates.apply(given);
            return result.toBuilder()
                    .schedule3(SpouseRollovers.schedule3(result.deceased(), Map.of()))
                    .build();
        }
        var context = RunContext.builder()
                .request(given)
                .asking(asking)
                .choosing(false)
                .holdings(Map.of())
                .build();
        var value = new ValueAtDeath(context, new PayoutParts(context), given.getWindUpYear(), corporateTaxCalculator);
        var rows = SpouseRollovers.rows(
                given,
                holding -> holding.findSharesFairMarketValue().orElseGet(() -> value.classValueAtDeath(holding)));
        var gains = SpouseRollovers.gains(rows);
        var filer = new FinalReturnsFiler(context, given.getFinalReturnElections(), personalTaxCalculator);
        boolean nothingWoundUp = given.getHoldings().stream().noneMatch(given::passesToTheEstate);
        // One deceased: a second death in the request is the spouse's, whose passing to them is refused.
        var withTheSpouse = nothingWoundUp
                ? FinalReturnFiling.withTheSpouse(rows.keySet().iterator().next())
                : null;
        if (withTheSpouse != null) {
            filer.refuseUnmatchedFinalReturns(Set.of(FinalReturnFiling.WITHOUT_SHARES, withTheSpouse));
        }
        var withoutShares = filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
        var withoutSharesTax = new LinkedHashMap<PersonId, PersonalTax>();
        withoutShares.people().forEach((id, person) -> withoutSharesTax.put(id, person.tax()));
        if (withTheSpouse != null) {
            var spouseGains = new LinkedHashMap<PersonId, SharesOnFinalReturn>();
            gains.forEach((person, gain) -> spouseGains.put(person, SharesOnFinalReturn.gain(gain)));
            var finalReturns = filer.finalReturns(spouseGains, withTheSpouse);
            asking.refuseFinalReturns();
            return SharesAtDeath.builder()
                    .engine(Engine.of(
                            engineVersion,
                            filedTables(asking.tables, withoutShares).plus(filedTables(TablesUsed.NONE, finalReturns))))
                    .year(given.getYear())
                    .corporations(Map.of())
                    .withoutShares(withoutSharesTax)
                    .finalReturns(finalReturns)
                    .deceased(Map.of())
                    .rolledOver(rows)
                    .schedule3(SpouseRollovers.schedule3(Map.of(), rows))
                    .otherHoldings(SpouseRollovers.others(
                            given,
                            SpouseRollovers.ToTheEstate.builder()
                                    .request(given)
                                    .holdings(List.of())
                                    .others(List.of())
                                    .build(),
                            List.of()))
                    .build();
        }
        var estate = SpouseRollovers.toTheEstate(given, gains);
        SharesAtDeath result;
        try {
            result = estates.apply(estate.request());
        } catch (InvalidRequestException refused) {
            throw estate.onTheRequest(refused);
        }
        return result.toBuilder()
                .engine(Engine.of(
                        engineVersion, result.engine().tablesUsed().plus(filedTables(asking.tables, withoutShares))))
                .withoutShares(withoutSharesTax)
                .rolledOver(rows)
                .schedule3(SpouseRollovers.schedule3(result.deceased(), rows))
                .otherHoldings(SpouseRollovers.others(given, estate, result.otherHoldings()))
                .build();
    }

    /** The tables a filing of the household's returns read, with {@code used}. */
    private TablesUsed filedTables(TablesUsed used, PersonalTaxResponse filed) {
        for (var person : filed.people().values()) {
            used = Optional.ofNullable(person.payroll())
                    .map(PayrollDeductions::tables)
                    .orElse(TablesUsed.NONE)
                    .plus(used)
                    .plus(person.tax().tables());
        }
        return used.plus(rules.tablesUsed());
    }

    /**
     * The estate's forms, each reported final return filing taking its finalReturnElections entry, one left out filed
     * as personal tax chooses (the FINAL_RETURNS rule's calculation, every other election given).
     */
    SharesAtDeath estatesCalculated(SharesAtDeathRequest given, Asking asking) {
        var request = routed(given, asking);
        var run = new Run(request, asking, false);
        var wound = run.windUps.windUp();
        run.redemptions.refuse();
        run.windUps.refuseUnmatched();
        run.filer.refuseUnmatchedFinalReturns();
        run.pipeline.refusePipelineNotes(wound);
        asking.lossCarriedBackRefused.clear();
        var withoutShares = run.filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
        var asked = run.ways(wound, withoutShares);
        var settled = RefundKeptSettling.settled(request, wound, asked, refundKeptRounds);
        var answering = settled.cut() ? run.again(settled.request()) : run;
        var answeredWays = settled.cut() ? answering.ways(wound, withoutShares) : asked;
        // The joint filing reported is the answered run's: the first run's, where the refund kept cuts, is a working
        // filing, never filed (only the reported filings are filed).
        var joint = answering.jointly(answeredWays.paid(), answeredWays.deceased(), answeredWays.ways(), withoutShares);
        TablesUsed tables = run.tables(withoutShares);
        if (settled.cut()) {
            tables = tables.plus(answering.asking.tables);
        }
        var withoutSharesTax = new LinkedHashMap<PersonId, PersonalTax>();
        withoutShares.people().forEach((id, person) -> withoutSharesTax.put(id, person.tax()));
        var refundKept = new ArrayList<Warning>(settled.warnings());
        var settledWays = run.settledEachWay(
                asked.held().keySet(),
                Run.WaysContext.builder()
                        .wound(wound)
                        .held(asked.held())
                        .deceased(asked.deceased())
                        .withoutShares(withoutShares)
                        .build(),
                asked.ways(),
                false);
        refundKept.addAll(settledWays.warnings());
        var reported = RefundKeptSettling.merged(asked, joint.deceased(), settled, settledWays.outcomes());
        run.refuseLossCarriedBack(reported);
        var finalHeld = answeredWays.paid();
        var finalReturnsFiled = answering.withSharesFiled(finalHeld, reported);
        if (reported.size() > 1) {
            asking.jointlyComplete = finalReturnsFiled.complete();
        }
        var finalReturns = finalReturnsFiled.response();
        var corporations = new LinkedHashMap<>(wound);
        reported.forEach((person, d) -> {
            if (d.way() == Way.PIPELINE) {
                getRequired(finalHeld, person).forEach(h -> {
                    if (h.pipeline() != null) {
                        corporations.putAll(h.pipeline().group());
                    }
                });
            }
        });
        var warnings =
                run.filingsWarnings(corporations, withoutShares, reported, joint.warnings(), finalReturns, refundKept);
        // After the last filing: the warnings' read filings too. A route tried's are raised where its run is kept.
        if (!asking.routeTried) {
            asking.refuseLossCarriedBack();
            asking.refuseFinalReturns();
        }
        return SharesAtDeath.builder()
                .engine(Engine.of(engineVersion, tables))
                .year(request.getYear())
                .corporations(corporations)
                .withoutShares(withoutSharesTax)
                .finalReturns(finalReturns)
                .deceased(reported)
                .otherHoldings(settled.others())
                .warnings(warnings)
                .build();
    }

    /**
     * The request with each deceased's way out chosen where their holdings name none, by today's rounds (Run.ways):
     * every holding of theirs naming it.
     */
    SharesAtDeathRequest withWaysOut(SharesAtDeathRequest request, Asking asking, CapitalDividendSearcher searcher) {
        return withWaysOut(request, asking, searcher, null, null);
    }

    SharesAtDeathRequest withWaysOut(
            SharesAtDeathRequest request,
            Asking asking,
            CapitalDividendSearcher searcher,
            @Nullable LossCarriedBackSearcher lossSearcher) {
        return withWaysOut(request, asking, searcher, lossSearcher, null);
    }

    SharesAtDeathRequest withWaysOut(
            SharesAtDeathRequest request,
            Asking asking,
            CapitalDividendSearcher searcher,
            @Nullable LossCarriedBackSearcher lossSearcher,
            @Nullable PipelineNoteSearcher noteSearcher) {
        var run = new Run(request, asking, true, searcher, lossSearcher, noteSearcher);
        var wound = run.windUps.windUp();
        run.pipeline.refusePipelineNotes(wound);
        var ways = run.ways(wound, run.filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES))
                .ways();
        return request.withHoldings(request.getHoldings().stream()
                .map(h -> h.withWay(getRequired(ways, h.getHolderId())))
                .toList());
    }

    /**
     * The request with each holding's 50% solution capital dividend (T2054 line 100) set where it's left out and the
     * wind-up can pay one: the one leaving the estate the most (Run.withBestCapitalDividends), or the one the given
     * distributions work back to.
     */
    SharesAtDeathRequest withCapitalDividends(
            SharesAtDeathRequest request, Asking asking, CapitalDividendSearcher searcher) {
        return withCapitalDividends(request, asking, searcher, null);
    }

    SharesAtDeathRequest withCapitalDividends(
            SharesAtDeathRequest request,
            Asking asking,
            CapitalDividendSearcher searcher,
            @Nullable LossCarriedBackSearcher lossSearcher) {
        var run = new Run(request, asking, true, searcher, lossSearcher);
        var wound = run.windUps.windUp();
        run.pipeline.refusePipelineNotes(wound);
        var withoutShares = run.filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
        var left = run.windUps.capitalDividendsLeft(wound);
        var limits = new HashMap<Holding, Money>();
        run.holdings.forEach((person, holdings) -> {
            if (run.redeems(person)) {
                return;
            }
            run.capitalDividends.withBestCapitalDividends(
                    person, holdings.stream().map(h -> run.held(h, wound)).toList(), withoutShares);
            var chosen = getRequired(asking.capitalDividendLimits, person);
            for (int j = 0; j < holdings.size(); j++) {
                var limit = chosen.get(j);
                if (limit != null && left.contains(holdings.get(j))) {
                    limits.put(holdings.get(j), limit);
                }
            }
        });
        var changed = alignCoHoldersLine100(request, left, limits, asking);
        var aligned = request.withHoldings(request.getHoldings().stream()
                .map(h -> limits.containsKey(h) ? h.withFiftyPercentSolutionCapitalDividend(getRequired(limits, h)) : h)
                .toList());
        if (!changed.isEmpty()) {
            var reRun = new Run(aligned, asking, true, searcher, lossSearcher);
            for (var person : changed) {
                var personHoldings = getRequired(run.holdings, person);
                if (personHoldings.size() < 2) {
                    continue;
                }
                var updatedHoldings = getRequired(reRun.holdings, person);
                reRun.capitalDividends.withBestCapitalDividends(
                        person,
                        updatedHoldings.stream().map(h -> reRun.held(h, wound)).toList(),
                        withoutShares);
                var chosen = getRequired(asking.capitalDividendLimits, person);
                for (int j = 0; j < personHoldings.size(); j++) {
                    var orig = personHoldings.get(j);
                    var limit = chosen.get(j);
                    if (limit != null && left.contains(orig)) {
                        limits.put(orig, limit);
                    }
                }
            }
            aligned = request.withHoldings(request.getHoldings().stream()
                    .map(h -> limits.containsKey(h)
                            ? h.withFiftyPercentSolutionCapitalDividend(getRequired(limits, h))
                            : h)
                    .toList());
        }
        return aligned;
    }

    /**
     * Where two or more holdings of one corporation all take the 50% solution, the corporation files one T2054 (s.
     * 84(2), s. 88(2)(b)(iv)): any of those holdings that left line 100 out takes the one given (if one was) or the
     * lowest of those chosen. Two different given line 100s are left alone for {@link WindUpFiler#refuseConflictingLine100s}.
     *
     * @return the holders whose limit changed from what was cached
     */
    private static Set<PersonId> alignCoHoldersLine100(
            SharesAtDeathRequest request, List<Holding> left, Map<Holding, Money> limits, Asking asking) {
        var fiftyByCorp = new LinkedHashMap<CorporationId, List<Holding>>();
        for (var holding : request.getHoldings()) {
            if (holding.findWay().filter(w -> w == Way.FIFTY_PERCENT_SOLUTION).isPresent()) {
                fiftyByCorp
                        .computeIfAbsent(holding.getCorporationId(), _ -> new ArrayList<>())
                        .add(holding);
            }
        }
        var leftSet = new HashSet<>(left);
        var changed = new LinkedHashSet<PersonId>();
        for (var group : fiftyByCorp.values()) {
            if (group.size() < 2) {
                continue;
            }
            var given = new LinkedHashSet<Money>();
            for (var h : group) {
                h.findFiftyPercentSolutionCapitalDividend().ifPresent(given::add);
            }
            if (given.size() > 1) {
                continue;
            }
            Money binding = null;
            if (given.size() == 1) {
                binding = given.getFirst();
            } else {
                for (var h : group) {
                    Money limit = limits.get(h);
                    if (limit != null && (binding == null || limit.isLessThan(binding))) {
                        binding = limit;
                    }
                }
            }
            if (binding == null) {
                continue;
            }
            for (var h : group) {
                if (leftSet.contains(h) && !binding.equals(limits.get(h))) {
                    limits.put(h, binding);
                    asking.heldCache.remove(h.getHolderId());
                    asking.capitalDividendLimits.remove(h.getHolderId());
                    asking.capitalDividendSearches.remove(h.getHolderId());
                    asking.waysCache.clear();
                    changed.add(h.getHolderId());
                }
            }
        }
        return changed;
    }

    /** The holdings whose 50% solution capital dividend the request leaves out where the wind-up can pay one. */
    List<Holding> capitalDividendsLeft(SharesAtDeathRequest request, Asking asking) {
        var run = new Run(request, asking, true);
        return run.windUps.capitalDividendsLeft(run.windUps.windUp());
    }

    /** The holdings leaving out their pipeline route (s. 88(1)(a)). */
    List<Holding> pipelineRoutesLeft(SharesAtDeathRequest request) {
        return request.getHoldings().stream()
                .filter(h -> h.findPipeline()
                        .filter(p -> p.findPropertyDistributed().isEmpty())
                        .isPresent())
                .toList();
    }

    /**
     * The request with each pipeline holding's {@code propertyDistributed} set where left out, chosen by {@code
     * policy.propertyDistributed} (false then true, ties false).
     */
    SharesAtDeathRequest withPipelineRoutes(
            SharesAtDeathRequest request,
            Asking asking,
            CapitalDividendSearcher searcher,
            @Nullable LossCarriedBackSearcher lossSearcher,
            @Nullable PipelineNoteSearcher noteSearcher) {
        var run = new Run(request, asking, true, searcher, lossSearcher, noteSearcher);
        var wound = run.windUps.windUp();
        run.pipeline.refusePipelineNotes(wound);
        var withoutShares = run.filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
        run.pipeline.ensurePipelineChosen(wound, withoutShares);
        return request.withHoldings(request.getHoldings().stream()
                .map(h -> {
                    var p = h.findPipeline().orElse(null);
                    if (p == null || p.findPropertyDistributed().isPresent()) {
                        return h;
                    }
                    Boolean chosen = asking.pipelineRoutes.get(HoldingKey.of(h.getHolderId(), h.getCorporationId()));
                    return chosen == null ? h : h.withPipeline(p.withPropertyDistributed(chosen));
                })
                .toList());
    }

    /** The holdings leaving out their pipeline promissory note D (s. 84.1(1)(b)). */
    List<Holding> pipelineNotesLeft(SharesAtDeathRequest request) {
        return request.getHoldings().stream()
                .filter(h ->
                        h.findPipeline().filter(p -> p.findNote().isEmpty()).isPresent())
                .toList();
    }

    /**
     * The request with each pipeline holding's {@code note} set where left out, chosen by {@code policy.pipelineNote}.
     */
    SharesAtDeathRequest withPipelineNotes(
            SharesAtDeathRequest request,
            Asking asking,
            CapitalDividendSearcher searcher,
            @Nullable LossCarriedBackSearcher lossSearcher,
            @Nullable PipelineNoteSearcher noteSearcher) {
        var run = new Run(request, asking, true, searcher, lossSearcher, noteSearcher);
        var wound = run.windUps.windUp();
        run.pipeline.refusePipelineNotes(wound);
        var withoutShares = run.filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
        run.pipeline.ensurePipelineChosen(wound, withoutShares);
        return request.withHoldings(request.getHoldings().stream()
                .map(h -> {
                    var p = h.findPipeline().orElse(null);
                    if (p == null || p.findNote().isPresent()) {
                        return h;
                    }
                    Money chosen = asking.pipelineNotes.get(HoldingKey.of(h.getHolderId(), h.getCorporationId()));
                    return chosen == null ? h : h.withPipeline(p.withNote(chosen));
                })
                .toList());
    }

    /**
     * The deceased taking a s. 164(6) way ({@code LOSS_CARRY_BACK}, {@code FIFTY_PERCENT_SOLUTION}, or {@code
     * PIPELINE}) whose estate leaves {@code lossCarriedBack} out when {@code MOST_TO_ESTATE} carries back a strictly
     * partial {@code s. 164(6)(c)} part.
     */
    List<PersonId> lossCarriedBackLeft(
            SharesAtDeathRequest request, Asking asking, @Nullable LossCarriedBackSearcher lossSearcher) {
        // Without a feature that can make the final returns' tax rise as the gain falls, or a pipeline (whose estate
        // can keep the loss against a closing's gain), the whole excess stands
        // (LossCarriedBackChosen.wholeExcessStands).
        if (request.getPolicy().getLossCarriedBack() == SharesAtDeathPolicy.LossCarriedBack.IN_FULL
                || (!hasNonMonotoneFeature(request.getFinalReturns())
                        && request.getHoldings().stream()
                                .noneMatch(h -> h.findPipeline().isPresent()))) {
            return List.of();
        }
        var run = new Run(request, asking, true, null, lossSearcher);
        var left = request.getHoldings().stream()
                .filter(h -> h.findWay().map(Way::carriesTheLossBack).orElse(true))
                .map(Holding::getHolderId)
                .distinct()
                .filter(person -> run.context.givenLossCarriedBack(person) == null)
                .toList();
        if (left.isEmpty()) {
            return List.of();
        }
        boolean waysGiven =
                request.getHoldings().stream().allMatch(h -> h.findWay().isPresent());
        if (!waysGiven
                || !run.windUps.capitalDividendsLeft(run.windUps.windUp()).isEmpty()) {
            return left;
        }
        var answered = answeredWays(run, request);
        return left.stream()
                .filter(person -> {
                    var way = getRequired(answered.ways(), person);
                    if (!way.carriesTheLossBack()) {
                        return false;
                    }
                    var outcome = getRequired(answered.deceased(), person).outcome(way);
                    return outcome.capitalLossesTransferred().isLessThan(outcome.capitalLossesTransferable());
                })
                .toList();
    }

    /** Each deceased's ways out after settling any refund kept, choosing with {@code run}. */
    private Ways answeredWays(Run run, SharesAtDeathRequest request) {
        var wound = run.windUps.windUp();
        var withoutShares = run.filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
        var asked = run.ways(wound, withoutShares);
        var settled = RefundKeptSettling.settled(request, wound, asked, refundKeptRounds);
        return settled.cut() ? run.again(settled.request()).ways(wound, withoutShares) : asked;
    }

    /**
     * The request with each deceased taking a s. 164(6) way whose {@code estates[].lossCarriedBack} is left out set to
     * the part {@code MOST_TO_ESTATE} carries back where it's less than the whole excess.
     */
    SharesAtDeathRequest withLossCarriedBack(
            SharesAtDeathRequest request, Asking asking, LossCarriedBackSearcher lossSearcher) {
        var run = new Run(request, asking, true, null, lossSearcher);
        var answered = answeredWays(run, request);
        var chosen = new LinkedHashMap<PersonId, Money>();
        answered.deceased().forEach((person, d) -> {
            var way = getRequired(answered.ways(), person);
            var outcome = d.outcome(way);
            if (way.carriesTheLossBack()
                    && run.context.givenLossCarriedBack(person) == null
                    && outcome.capitalLossesTransferred().isLessThan(outcome.capitalLossesTransferable())) {
                chosen.put(person, outcome.capitalLossesTransferred());
            }
        });
        if (chosen.isEmpty()) {
            return request;
        }
        var estates = new ArrayList<>(request.getEstates());
        for (int i = 0; i < estates.size(); i++) {
            var estate = estates.get(i);
            Money picked = chosen.remove(estate.getDeceasedId());
            if (picked != null) {
                estates.set(i, estate.withLossCarriedBack(picked));
            }
        }
        chosen.forEach((person, picked) -> estates.add(SharesAtDeathCalculator.Estate.builder()
                .deceasedId(person)
                .lossCarriedBack(picked)
                .build()));
        return request.withEstates(estates);
    }

    /**
     * The request with each redemption not elected whose eligible designation is left out given the policy's
     * UP_TO_THE_ROOM: its taxable dividends designated eligible up to the GRIP's room (Redemptions.eligibleRoom); an
     * elected one's as it is (its excess non-eligible, s. 184(3)).
     */
    SharesAtDeathRequest withRedemptionEligibleDividends(SharesAtDeathRequest request, Asking asking) {
        if (request.getHoldings().stream()
                .noneMatch(h -> h.findRedemption()
                        .filter(r -> !r.isElected()
                                && r.findEligibleDividendDesignated().isEmpty())
                        .isPresent())) {
            return request;
        }
        var run = new Run(request, asking, true);
        return request.withHoldings(request.getHoldings().stream()
                .map(h -> h.findRedemption()
                        .filter(r -> !r.isElected()
                                && r.findEligibleDividendDesignated().isEmpty())
                        .map(r -> h.withRedemption(r.withEligibleDividendDesignated(run.redemptions.eligibleRoom(h))))
                        .orElse(h))
                .toList());
    }

    /** Whether finalReturnElections gives every final return filing the response reports. */
    boolean finalReturnsGiven(SharesAtDeathRequest request, Asking asking) {
        var run = new Run(request, asking, true);
        return run.filer.given().containsAll(run.filer.reportedFinalReturns());
    }

    /**
     * The request with each reported final return filing finalReturnElections leaves out given the elections personal
     * tax's electing calculator chose for it, by the policy finalReturns carries: each at the gains the response
     * reports, worked with every other election given (only the reported filings are filed), its filing kept (Asking),
     * so the pure calculation's with the entry applied is a hit.
     */
    SharesAtDeathRequest withFinalReturnElections(SharesAtDeathRequest request, Asking asking) {
        var worked = calculated(request, asking);
        var run = new Run(request, asking, true);
        var entries = new ArrayList<>(request.getFinalReturnElections());
        for (var filing : run.filer.reportedFinalReturns()) {
            if (run.filer.gives(filing)) {
                continue;
            }
            PersonalTaxElections elections;
            if (filing.jointly()) {
                elections = PersonalTaxElections.of(requireNonNull(asking.jointlyComplete));
            } else if (filing.deceased() != null) {
                var d = getRequired(worked.deceased(), filing.deceased());
                elections = d.outcome(Objects.requireNonNull(filing.way())).finalReturnElections();
            } else {
                elections = PersonalTaxElections.of(
                        run.filer.finalReturnsFiled(Map.of(), filing).complete());
            }
            entries.add(FinalReturnElections.builder()
                    .deceasedId(filing.deceased())
                    .way(filing.way())
                    .jointly(filing.jointly() ? true : null)
                    .elections(elections)
                    .build());
        }
        var written = request.withFinalReturnElections(entries);
        asking.finalReturnsWritten =
                Calculated.builder().request(written).result(worked).build();
        return written;
    }

    /** Whether windUpElections gives every wind-up the calculation files. */
    boolean windUpsGiven(SharesAtDeathRequest request, Asking asking) {
        var run = new Run(request, asking, true);
        return run.windUps.given().containsAll(run.windUps.filings());
    }

    /**
     * The request with each wind-up it files that windUpElections leaves out given the elections corporate tax's
     * electing calculator chose for it, as the rules filed it (or files it now, where none did).
     */
    SharesAtDeathRequest withWindUpElections(SharesAtDeathRequest request, Asking asking) {
        var run = new Run(request, asking, true);
        var wound = run.windUps.windUp();
        run.pipeline.refusePipelineNotes(wound);
        var entries = new ArrayList<>(request.getWindUpElections());
        for (var filing : run.windUps.filings()) {
            if (run.windUps.placeOf(filing) != null) {
                continue;
            }
            var filed = asking.filedCache.get(filing);
            if (filed == null) {
                run.windUps.filed(filing);
                filed = getRequired(asking.filedCache, filing);
            }
            entries.add(WindUpElections.builder()
                    .corporationId(filing.corporationId())
                    .fiftyPercentSolutionCapitalDividend(filing.fiftyPercentSolutionCapitalDividend())
                    .corporations(filed.request().getCorporations().stream()
                            .map(c -> {
                                var elected = CorporateTaxElections.of(c);
                                if (filing.fiftyPercentSolutionCapitalDividend() != null
                                        && c.getId().equals(filing.corporationId())
                                        && elected.findWindUp().isPresent()) {
                                    return elected.withWindUp(
                                            elected.findWindUp().get().withCapitalDividendElected(null));
                                }
                                return elected;
                            })
                            .toList())
                    .build());
        }
        return request.withWindUpElections(entries);
    }

    /**
     * A wind-up filed: a group's whole one (no line 100) or a 50% solution's at the corporation's T2054 line 100.
     *
     * @param fiftyPercentSolutionCapitalDividend empty for the whole wind-up
     */
    @Builder(toBuilder = true)
    record Filing(CorporationId corporationId, @Nullable Money fiftyPercentSolutionCapitalDividend) {

        Filing {
            Objects.requireNonNull(corporationId);
        }

        static Filing of(WindUpElections entry) {
            return Filing.builder()
                    .corporationId(entry.getCorporationId())
                    .fiftyPercentSolutionCapitalDividend(
                            entry.findFiftyPercentSolutionCapitalDividend().orElse(null))
                    .build();
        }
    }

    /** A wind-up as filed: its complete request, every election given, and corporate tax's response. */
    @Builder(toBuilder = true)
    record Filed(CorporateTaxRequest request, CorporateTaxResponse response) {}

    /**
     * The corporations' years as they stood immediately before a death, each policy at its value then, with their
     * outside associates, the years before the value's wind-up year and that year: what the value at death is worked
     * from.
     */
    @Builder(toBuilder = true)
    record AsStood(
            List<CorporateTaxYear> corporations,
            List<SharesAtDeathCalculator.OutsideAssociate> outsideAssociates,
            List<CorporateTaxRequest> precedingYears,
            Year windUpYear) {

        AsStood {
            corporations = List.copyOf(corporations);
            outsideAssociates = List.copyOf(outsideAssociates);
            precedingYears = List.copyOf(precedingYears);
            requireNonNull(windUpYear);
        }
    }

    /** A request with every election given, and its forms. */
    @Builder
    private record Calculated(SharesAtDeathRequest request, SharesAtDeath result) {}

    /**
     * One request's work shared by the electing calculator's rules and the pure calculation after them: what no
     * election moves (the wind-ups, the final returns, the estates' tax on their other income, the tables read) and
     * what the rules found (each deceased's 50% solutions, their ways), worked once. Asked again (the refund kept), only
     * the final returns and the capital dividends carry over, as one calculation has always shared them.
     */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Asking {

        @Nullable
        Map<CorporationId, CorporateTax> wound;

        /** The routes' wind-ups worked from the request's route-free corporations (routesWritten), once. */
        private @Nullable WindUpGroups groups;

        /** By deceased, the wind-ups their holdings' value immediately before the death is worked from (valueAtDeath). */
        final Map<PersonId, WindUpGroups> valueGroups = new HashMap<>();

        /**
         * The value's wind-ups by the corporations as they stood, so deceased whose corporations stood the same (no
         * {@code atDeaths} entry of their own, no policy on their life) share one.
         */
        final Map<AsStood, WindUpGroups> valueGroupsAsStood = new HashMap<>();

        TablesUsed tables = TablesUsed.NONE;
        /** Each household's returns filed as given, by the complete request filed: a pure filing a hit on a chosen one's. */
        final Map<PersonalTaxRequest, PersonalTaxResponse> finalReturnsCache;

        /** Total tax across all preceding years as last assessed (the most carry-backs can refund); worked once. */
        @Nullable
        Money precedingTotalTax;

        /**
         * Each household's returns filed as personal tax chooses, by the request before its elections are chosen and
         * any estate gifts reserved for the T3: its complete request, and personal tax's response to it as given (so a
         * pure filing of it is the same, hit or miss).
         */
        final Map<ChosenKey, FinalReturnsFiled> finalReturnsChosen;

        /** Bounded trial cache shared across search trials while choosing (never read by reported filings). */
        private static final int TRIAL_CACHE_SIZE = 2048;

        final Cache<ChosenKey, FinalReturnsFiled> finalReturnsTrialCache;

        /** The joint filing's complete request with two deaths, kept for {@link #withFinalReturnElections}. */
        @Nullable
        PersonalTaxRequest jointlyComplete;

        /**
         * The FINAL_RETURNS rule's request, every filing's entry written, and its forms: the pure calculation of that
         * request files each final return as a hit on the rule's filing, so it's the rule's calculation itself.
         */
        private @Nullable Calculated finalReturnsWritten;

        /**
         * What personal tax refuses of the final returns filed with their entries, each error with the entries whose
         * filings refuse it: every filing's gathered, the request refused once they're all filed, or with what a filing
         * as personal tax chooses refuses (no entry naming it), which leaves no returns to go on with.
         */
        final Map<ValidationError, SortedSet<Integer>> finalReturnsRefused;

        /**
         * Whether this is a route tried (route()): its run's refusals are its own, raised only where its run is kept
         * (ElectingSharesAtDeathCalculator), not at the end of each calculation.
         */
        private final boolean routeTried;

        /** What personal tax refused of each filing with an entry's elections, for every entry naming it. */
        final Map<PersonalTaxRequest, List<FinalReturnRefusal>> finalReturnsRefusals;

        /**
         * Each deceased's holdings' 50% solution capital dividend limits, as the first asking searched them, reused by
         * every later asking: the reading is that the corporation's s. 83(2) amount is chosen before the refund kept
         * (on its own wind-up, distributions given measured against it after), so another asking's holdings don't
         * choose it again.
         */
        final Map<PersonId, List<@Nullable Money>> capitalDividendLimits;

        /** How each of those searches ended, a holding's own (none where it searched nothing), kept beside its limit. */
        final Map<PersonId, List<@Nullable Convergence>> capitalDividendSearches;

        /** Each wind-up filed, by its filing: the rules' choosing it, and the pure filing a hit on the same request. */
        final Map<Filing, Filed> filedCache;

        /** Pipeline wind-ups filed, by unelected {@link CorporateTaxRequest} so changing note or route never collides. */
        final Map<CorporateTaxRequest, Filed> pipelineFiledCache;

        /** Chosen pipeline routes by holding (whether NewCo receives OpCo's property in kind under s. 88(1)(a)). */
        final Map<HoldingKey, Boolean> pipelineRoutes;

        /** Chosen pipeline notes by holding (s. 84.1(1)(b) D). */
        final Map<HoldingKey, Money> pipelineNotes;

        /** Each estate's tax on its other income alone: no wind-up moves it, so the routes tried share it. */
        final Map<PersonId, Money> otherIncomeTaxCache;

        /** Each estate's T3 filed, by its request: a way's, and the way taken's again (Deceased.estateReturn). */
        final Map<EstateIncomeTaxRequest, EstateIncomeTax> estateReturnsCache = new HashMap<>();

        /**
         * Chosen elections on OpCo, its subsidiaries, and NewCo's s. 88(1)(d) bump for one pipeline route and note: the
         * note moves NewCo's shares' cost and so the stop-loss on the capital dividends it pays the estate (s.
         * 112(3.2)), which the dividends OpCo pays NewCo feed, so none of them is taken as the same for another note.
         */
        final Map<List<Object>, Map<CorporationId, CorporateTaxElections>> pipelineBaseElections = new HashMap<>();

        final Map<PersonId, List<Held>> heldCache = new HashMap<>();

        /** Each redeeming corporation as its year closed, carrying on (Redemptions.closed): no election moves it. */
        final Map<CorporationId, Redemptions.Closed> redeemingYears = new HashMap<>();
        /** Each run's ways, by the ways given, losses carried back given, and the final return entries the run reads. */
        private final Map<List<Object>, Ways> waysCache = new HashMap<>();

        /** The s. 164(6)(c) losses carried back chosen, by person, way, death gain, excess and the T3's year. */
        final Map<List<Object>, Money> lossCarriedBackLimits = new HashMap<>();

        /**
         * The s. 164(6)(c) searches that stopped short with a cent at stake, by the part they chose
         * (LossCarriedBackChosen.searchedKey): how much lower the estate's outcome could still be.
         */
        final Map<List<Object>, Convergence> lossCarriedBackSearches = new HashMap<>();

        /**
         * What's proved of the household's tax on the final returns by the loss carried back, by person, way, death
         * gain and the filing's entry, if the request gives one (LossCarriedBackChosen.wholeExcessStands).
         */
        final Map<List<Object>, NeverBelow> finalReturnsTaxCarriedBack = new HashMap<>();

        /**
         * The excesses each of {@link #finalReturnsTaxCarriedBack}'s proofs let stand whole, by its key, until its shape
         * is seen not to hold (LossCarriedBackChosen.wholeExcessStands then warns on each).
         */
        final Map<List<Object>, List<Money>> wholeExcessesProved = new HashMap<>();

        /**
         * The least each of {@link #finalReturnsTaxCarriedBack}'s proofs showed the final returns' tax never below
         * with any part carried back up to a figure, by its key and the figure (LossCarriedBackChosen.floorUpTo).
         */
        final Map<List<Object>, TreeMap<Money, WorkingMoney>> floorsCarriedBack = new HashMap<>();

        /** Proof C reserve levels already started per {@code (person, way, gainAtDeath, elections)} prefix. */
        final Map<List<Object>, TreeSet<Money>> proofKeptsCarriedBack = new HashMap<>();

        /** Refusals where an explicit {@code estates[].lossCarriedBack} exceeds the estate's net capital loss excess. */
        private final List<ValidationError> lossCarriedBackRefused = new ArrayList<>();

        Asking() {
            this(
                    new HashMap<>(),
                    new HashMap<>(),
                    Caffeine.newBuilder().maximumSize(TRIAL_CACHE_SIZE).build(),
                    new LinkedHashMap<>(),
                    false,
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>());
        }

        Asking again() {
            var again = new Asking(
                    finalReturnsCache,
                    finalReturnsChosen,
                    finalReturnsTrialCache,
                    finalReturnsRefused,
                    routeTried,
                    finalReturnsRefusals,
                    capitalDividendLimits,
                    capitalDividendSearches,
                    filedCache,
                    pipelineFiledCache,
                    pipelineRoutes,
                    pipelineNotes,
                    new HashMap<>());
            again.groups = groups;
            again.redeemingYears.putAll(redeemingYears);
            again.lossCarriedBackLimits.putAll(lossCarriedBackLimits);
            again.lossCarriedBackSearches.putAll(lossCarriedBackSearches);
            again.finalReturnsTaxCarriedBack.putAll(finalReturnsTaxCarriedBack);
            again.wholeExcessesProved.putAll(wholeExcessesProved);
            again.floorsCarriedBack.putAll(floorsCarriedBack);
            proofKeptsCarriedBack.forEach((k, v) -> again.proofKeptsCarriedBack.put(k, new TreeSet<>(v)));
            return again;
        }

        /**
         * A route's own asking (the ROUTES step): a route changes every wind-up, so each route tried works its own
         * wind-ups, their filings, capital dividends and ways, sharing only what no wind-up moves: the final returns'
         * filings (each by its complete request) and the estates' tax on their other income alone. What personal tax
         * refuses of its filings is its own (each filing's refusals kept by its complete request, so a filing shared is
         * refused in each route filing it), raised only where its run is kept.
         */
        Asking route() {
            var routed = new Asking(
                    finalReturnsCache,
                    finalReturnsChosen,
                    finalReturnsTrialCache,
                    new LinkedHashMap<>(),
                    true,
                    finalReturnsRefusals,
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    otherIncomeTaxCache);
            routed.lossCarriedBackLimits.putAll(lossCarriedBackLimits);
            routed.lossCarriedBackSearches.putAll(lossCarriedBackSearches);
            routed.finalReturnsTaxCarriedBack.putAll(finalReturnsTaxCarriedBack);
            routed.wholeExcessesProved.putAll(wholeExcessesProved);
            routed.floorsCarriedBack.putAll(floorsCarriedBack);
            proofKeptsCarriedBack.forEach((k, v) -> routed.proofKeptsCarriedBack.put(k, new TreeSet<>(v)));
            return routed;
        }

        void refuseLossCarriedBack() {
            if (!lossCarriedBackRefused.isEmpty()) {
                throw new InvalidRequestException(lossCarriedBackRefused);
            }
        }

        /** The final returns' refusals, one error a field and message, its message naming the entries refusing it. */
        void refuseFinalReturns() {
            if (finalReturnsRefused.isEmpty()) {
                return;
            }
            var errors = new ArrayList<ValidationError>();
            finalReturnsRefused.forEach((error, places) -> {
                // A field beneath the one entry refusing it names it already; one refused of finalReturns itself, as
                // personal tax chooses, names none.
                if (places.isEmpty()) {
                    errors.add(error);
                    return;
                }
                if (places.size() == 1 && error.field().startsWith("finalReturnElections[" + places.first() + "]")) {
                    errors.add(error);
                    return;
                }
                var named = new StringJoiner(", ");
                places.forEach(f -> named.add(named.length() == 0 ? "finalReturnElections[" + f + "]" : "[" + f + "]"));
                errors.add(error.withMessage(error.message() + " (" + named + ")"));
            });
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * Each deceased's holdings and ways, on what the wind-ups pay before the refund kept.
     *
     * @param held each deceased's holdings, each on its corporation's wind-up as their own way alone makes it
     * @param paid the same on the wind-ups every deceased's way taken makes (Run.onTheWindUps)
     * @param ways each deceased's way taken: the request's, else its policy.wayOut's
     * @param deceased each deceased's ways out on {@code paid}, each way's final return filed where it's read
     */
    @Builder(toBuilder = true)
    record Ways(
            Map<PersonId, List<Held>> held,
            Map<PersonId, List<Held>> paid,
            Map<PersonId, Way> ways,
            Map<PersonId, DeceasedDraft> deceased) {

        Ways {
            held = Maps.copyOf(held);
            paid = Maps.copyOf(paid);
            ways = Maps.copyOf(ways);
            deceased = Maps.copyOf(deceased);
        }
    }

    /** The deceased with the joint filing's tax shared among them, and that filing's warnings. */
    @Builder
    private record Jointly(Map<PersonId, DeceasedDraft> deceased, List<Warning> warnings) {

        Jointly {
            deceased = Maps.copyOf(deceased);
            warnings = List.copyOf(warnings);
        }
    }

    /** Pipeline wind-up state for a deceased's wholly held corporation. */
    @Builder(toBuilder = true)
    record PipelineHeld(
            CorporationId purchaserCorporationId,
            boolean distributedOnWindingUp,
            boolean propertyDistributed,
            Money hardCost,
            Money adjustedCostBase,
            Money note,
            Money paidUpCapital,
            Money paidUpCapitalDeducted,
            Money costs,
            Money noteRepaid,
            Map<CorporationId, CorporateTax> group,
            CorporateTaxYear purchaserYear,
            WindUpPaidOut purchaserPaid,
            boolean given) {

        PipelineHeld {
            requireNonNull(purchaserCorporationId);
            requireNonNull(hardCost);
            requireNonNull(adjustedCostBase);
            requireNonNull(note);
            requireNonNull(paidUpCapital);
            requireNonNull(paidUpCapitalDeducted);
            requireNonNull(costs);
            requireNonNull(noteRepaid);
            group = Maps.copyOf(group);
            requireNonNull(purchaserYear);
            requireNonNull(purchaserPaid);
        }

        CorporateTax purchaserTax() {
            return getRequired(group, purchaserCorporationId);
        }

        WindUpPaidOut purchaserWhole() {
            return purchaserTax().getWindUp();
        }

        WindUpPaidOut opCoWhole(CorporationId opCoId) {
            return getRequired(group, opCoId).getWindUp();
        }

        Money notePaidForHeirs() {
            return distributedOnWindingUp ? Money.ZERO : noteRepaid;
        }

        /** What the pipeline pays the estate before the refund NewCo keeps: the note, its winding-up, less outlays. */
        Money payout() {
            return paidToEstate(purchaserPaid.fundsDistributed());
        }

        /** The same with NewCo's winding-up paying its shares {@code paid}, the refund kept settled. */
        Money paidToEstate(Money paid) {
            return notePaidForHeirs().plus(paid).minus(costs);
        }
    }

    /**
     * A deceased's shares of one corporation.
     *
     * @param value             their value immediately before the death: the final return's proceeds (s. 70(5)) and
     *                          the estate's cost
     * @param windUp            what the wind-up pays them, by kind
     * @param limitedWindUp     the same with the corporation's capital dividend within their stop-loss limit (the 50%
     *                          solution)
     * @param windUpClasses     windUp by the holding's classes, which the stop-loss rule takes one by one
     * @param limitedClasses    limitedWindUp by the holding's classes
     * @param wholeTax          the corporation's return for its wind-up
     * @param limitedGroup      the corporation's group's returns with its capital dividend so limited
     * @param residual          what of their part of the corporation's wind-up is on the residual shares, after its
     *                          fixed claims: what the refund kept comes off
     * @param limitedResidual   the same of the corporation's wind-up so limited
     * @param residualShare     their part of the residual shares (the holding's payoutShare)
     * @param windUpGiven       whether windUp is the request's, its designations made (else the calculator's)
     * @param limitedGiven      the same of limitedWindUp
     * @param pipeline          the post-mortem pipeline's state when {@code holding.pipeline} is present
     * @param redemption        where the corporation redeems the shares (s. 84(3)), its rows, windUp then what it
     *                          pays them (Redemptions), every way's, no wind-up's
     * @param affiliated        whether the estate is affiliated with a redeeming corporation immediately after (s.
     *                          40(3.6))
     */
    @Builder(toBuilder = true)
    record Held(
            CorporationId corporationId,
            Money value,
            Money adjustedCostBase,
            Money gain,
            WindUpPaidOut windUp,
            WindUpPaidOut limitedWindUp,
            List<ClassPart> windUpClasses,
            List<ClassPart> limitedClasses,
            CorporateTax wholeTax,
            Map<CorporationId, CorporateTax> limitedGroup,
            Money residual,
            Money limitedResidual,
            Ratio residualShare,
            boolean windUpGiven,
            boolean limitedGiven,
            @Nullable PipelineHeld pipeline,
            SharesAtDeath.@Nullable Redeemed redemption,
            boolean affiliated) {

        Held {
            requireNonNull(corporationId);
            requireNonNull(value);
            requireNonNull(adjustedCostBase);
            requireNonNull(gain);
            requireNonNull(windUp);
            requireNonNull(limitedWindUp);
            windUpClasses = List.copyOf(windUpClasses);
            limitedClasses = List.copyOf(limitedClasses);
            requireNonNull(wholeTax);
            limitedGroup = Maps.copyOf(limitedGroup);
            requireNonNull(residual);
            requireNonNull(limitedResidual);
            requireNonNull(residualShare);
        }

        CorporateTax limitedTax() {
            return getRequired(limitedGroup, corporationId);
        }

        WindUpPaidOut whole() {
            return wholeTax.getWindUp();
        }

        WindUpPaidOut limitedWhole() {
            return limitedTax().getWindUp();
        }

        /** The holding as the refund kept takes it (RefundKept). */
        RefundKept.Payee payee(Way way) {
            if (way.paidBy() == Payout.PIPELINE) {
                var p = Objects.requireNonNull(pipeline);
                return RefundKept.Payee.builder()
                        .corporationId(p.purchaserCorporationId())
                        .paid(RefundKeptSettling.distribution(p.purchaserPaid()))
                        .residual(p.purchaserPaid().fundsDistributed())
                        .residualShare(Ratio.ONE)
                        .given(p.given())
                        .build();
            }
            boolean limited = way.paidBy() == Payout.FIFTY_PERCENT_SOLUTION;
            return RefundKept.Payee.builder()
                    .corporationId(corporationId)
                    .paid(RefundKeptSettling.distribution(dividendsPaid(way)))
                    .residual(limited ? limitedResidual : residual)
                    .residualShare(residualShare)
                    .given(limited ? limitedGiven : windUpGiven)
                    .build();
        }

        @Nullable
        WindUpPaidOut corporationWindUp(Way way) {
            if (redemption != null) {
                return null;
            }
            return switch (way.paidBy()) {
                case WIND_UP -> whole();
                case FIFTY_PERCENT_SOLUTION -> limitedWhole();
                case PIPELINE -> Objects.requireNonNull(pipeline).opCoWhole(corporationId);
            };
        }

        /** The estate's loss on the shares carried back, class by class (s. 112(3.2), 164(6)). */
        List<ClassPart> classes(Way way) {
            return way.paidBy() == Payout.FIFTY_PERCENT_SOLUTION ? limitedClasses : windUpClasses;
        }

        WindUpPaidOut dividendsPaid(Way way) {
            return switch (way.paidBy()) {
                case WIND_UP -> windUp;
                case FIFTY_PERCENT_SOLUTION -> limitedWindUp;
                case PIPELINE -> Objects.requireNonNull(pipeline).purchaserPaid();
            };
        }
    }

    /**
     * One class of a holding's shares: their value immediately before the death, its gain, what the wind-up pays them,
     * and the dividends the estate received on them before it (s. 112(3.2)(a)(i), (ii)).
     */
    @Builder(toBuilder = true)
    record ClassPart(
            Money value,
            Money gain,
            WindUpPaidOut dividends,
            Money capitalReceivedByTheEstate,
            Money taxableReceivedByTheEstate) {}

    /** One request's work: the wind-ups and final returns it asks for, and the tables they read. */
    private final class Run
            implements DeceasedDraft.Work,
                    WindUpFiler.Pipelines,
                    Pipeline.Work,
                    CapitalDividendsChosen.Work,
                    Redemptions.Work {

        private final SharesAtDeathRequest request;
        private final Year windUpYear;
        private final Asking asking;

        /** Each deceased's holdings, in the request's order: the context's. */
        private final Map<PersonId, List<Holding>> holdings;

        /** What the run shares with the parts of its work. */
        private final RunContext context;

        /** The run's final returns filed. */
        private final FinalReturnsFiler filer;

        /** The run's estates' T3s. */
        private final EstateReturns estateReturns;

        /** The holdings' parts of the wind-ups' payouts. */
        private final PayoutParts parts;

        /** The holdings' values immediately before the deaths. */
        private final ValueAtDeath values;

        /** The run's wind-ups filed. */
        private final WindUpFiler windUps;

        /** The run's pipelines. */
        private final Pipeline pipeline;

        /** The run's line 100 searches. */
        private final CapitalDividendsChosen capitalDividends;

        /** The run's loss carried back. */
        private final LossCarriedBackChosen lossCarriedBack;

        /** The run's redemptions (s. 84(3)). */
        private final Redemptions redemptions;

        /** Whether a wind-up windUpElections leaves out is chosen (the rules), or refused (the pure calculation). */
        private final boolean choosing;

        private final @Nullable CapitalDividendSearcher searcher;
        private final @Nullable LossCarriedBackSearcher lossSearcher;
        private final @Nullable PipelineNoteSearcher noteSearcher;

        Run(SharesAtDeathRequest request, Asking asking, boolean choosing) {
            this(request, asking, choosing, null, null, null);
        }

        Run(
                SharesAtDeathRequest request,
                Asking asking,
                boolean choosing,
                @Nullable CapitalDividendSearcher searcher,
                @Nullable LossCarriedBackSearcher lossSearcher) {
            this(request, asking, choosing, searcher, lossSearcher, null);
        }

        Run(
                SharesAtDeathRequest request,
                Asking asking,
                boolean choosing,
                @Nullable CapitalDividendSearcher searcher,
                @Nullable LossCarriedBackSearcher lossSearcher,
                @Nullable PipelineNoteSearcher noteSearcher) {
            this.request = routed(request, asking);
            this.asking = asking;
            this.choosing = choosing;
            this.searcher = searcher;
            this.lossSearcher = lossSearcher;
            this.noteSearcher = noteSearcher;
            this.windUpYear = request.getWindUpYear();
            var holdings = new LinkedHashMap<PersonId, List<Holding>>();
            request.getHoldings()
                    .forEach(h -> holdings.computeIfAbsent(h.getHolderId(), _ -> new ArrayList<>())
                            .add(h));
            this.context = RunContext.builder()
                    .request(this.request)
                    .asking(asking)
                    .choosing(choosing)
                    .holdings(holdings)
                    .build();
            this.holdings = context.holdings();
            this.filer = new FinalReturnsFiler(context, request.getFinalReturnElections(), personalTaxCalculator);
            this.parts = new PayoutParts(context);
            this.values = new ValueAtDeath(context, parts, windUpYear, corporateTaxCalculator);
            this.windUps =
                    new WindUpFiler(context, request.getWindUpElections(), windUpYear, corporateTaxCalculator, this);
            this.estateReturns = new EstateReturns(
                    context,
                    estateIncomeTaxCalculator,
                    request.findPrices()
                            .map(InflationIndexRequest::index)
                            .orElseGet(() -> InflationIndex.of(request.getYear(), request.getInflationRate())));
            this.lossCarriedBack = new LossCarriedBackChosen(context, filer, estateReturns, lossSearcher);
            this.pipeline = new Pipeline(
                    context,
                    windUps,
                    values,
                    estateReturns,
                    lossCarriedBack,
                    rules,
                    corporateTaxCalculator,
                    noteSearcher,
                    windUpYear,
                    capitalDividendLimit,
                    derivedWindUpsChecked,
                    refundKeptRounds,
                    this);
            this.redemptions = new Redemptions(context, values, corporateTaxCalculator, rules, windUpYear, this);
            this.capitalDividends = new CapitalDividendsChosen(
                    context,
                    windUps,
                    estateReturns,
                    lossCarriedBack,
                    searcher,
                    capitalDividendLimit,
                    derivedWindUpsChecked,
                    this);
        }

        /**
         * The warnings of the filings the response reports, each once: the household's returns without the shares, each
         * deceased's final return in each way (as {@code reported} files it), the joint filing, the returns with every
         * gain the way taken ({@code finalReturns}), the refund kept's
         * ({@code refundKept}), the wind-ups, then the line 100 searches' ({@link #capitalDividendWarnings}) and the loss
         * carried back's ({@link #lossCarriedBackWarnings}).
         */
        List<Warning> filingsWarnings(
                Map<CorporationId, CorporateTax> wound,
                PersonalTaxResponse withoutShares,
                Map<PersonId, SharesAtDeath.Deceased> reported,
                List<Warning> joint,
                PersonalTaxResponse finalReturns,
                List<Warning> refundKept) {
            var warnings = new LinkedHashSet<>(withoutShares.warnings());
            reported.forEach((person, d) -> {
                for (var way : Way.values()) {
                    var out = d.findOutcome(way);
                    if (out.isPresent()) {
                        warnings.addAll(filer.finalReturnsCached(
                                        Map.of(person, SharesOnFinalReturn.of(out.get())),
                                        FinalReturnFiling.of(person, way),
                                        out.get().finalReturnElections())
                                .warnings());
                    }
                }
            });
            warnings.addAll(joint);
            warnings.addAll(finalReturns.warnings());
            warnings.addAll(refundKept);
            wound.values().forEach(c -> warnings.addAll(c.warnings()));
            warnings.addAll(capitalDividendWarnings());
            warnings.addAll(lossCarriedBackWarnings(reported));
            return List.copyOf(warnings);
        }

        /**
         * The loss carried back's searches' warnings: each deceased whose part carried back the way taken a search
         * chose and stopped short with a cent still at stake (Solver.LOSS_CARRIED_BACK), naming the deceased.
         */
        private List<Warning> lossCarriedBackWarnings(Map<PersonId, SharesAtDeath.Deceased> reported) {
            var warnings = new ArrayList<Warning>();
            reported.forEach((person, d) -> {
                var outcome = d.outcome(d.way());
                Money carriedBack = outcome.capitalLossesTransferred();
                var search = asking.lossCarriedBackSearches.get(
                        LossCarriedBackChosen.searchedKey(person, d.way(), outcome.capitalGain(), carriedBack));
                if (search != null) {
                    warnings.add(Solver.LOSS_CARRIED_BACK.notSettled(request.getYear(), List.of(person), search));
                }
            });
            return warnings;
        }

        /**
         * The line 100 searches' warnings: each holding whose search stopped short (Solver.CAPITAL_DIVIDEND), naming the
         * deceased and the holding's corporation, in the request's order. Stopped short is any cent still at stake: the
         * law asks the line 100 that leaves the most to the cent (s. 83(2)), so the dollar the search's measure lets
         * settle (Measure.UNEXPLORED's tolerance) is not this search's.
         */
        List<Warning> capitalDividendWarnings() {
            var warnings = new ArrayList<Warning>();
            holdings.forEach((person, held) -> {
                var searches = asking.capitalDividendSearches.get(person);
                for (int j = 0; searches != null && j < searches.size(); j++) {
                    var search = searches.get(j);
                    if (search != null && (!search.settled() || search.missed().isPositive())) {
                        warnings.add(Solver.CAPITAL_DIVIDEND.notSettled(
                                request.getYear(), List.of(person, held.get(j).getCorporationId()), search));
                    }
                }
            });
            return warnings;
        }

        /** The same final returns and capital dividends, asked {@code again} (its holdings' ways and distributions). */
        Run again(SharesAtDeathRequest again) {
            return new Run(again, asking.again(), choosing, searcher, lossSearcher, noteSearcher);
        }

        /** Each deceased's ways, as {@link #waysFound}, worked once for the ways a request's elections settle (Asking). */
        Ways ways(Map<CorporationId, CorporateTax> wound, PersonalTaxResponse withoutShares) {
            var givenWays = new HashMap<PersonId, Way>();
            request.getHoldings()
                    .forEach(holding -> holding.findWay().ifPresent(way -> givenWays.put(holding.getHolderId(), way)));
            // A run files its drafts' returns with the entries it's given: its ways are theirs.
            var read = request.getFinalReturnElections();
            var carried = givenLossesCarriedBack();
            var pipelineChoices = givenPipelineChoices();
            var found = asking.waysCache.get(List.of(givenWays, read, carried, pipelineChoices));
            if (found != null) {
                return found;
            }
            var asked = waysFound(wound, withoutShares);
            asking.waysCache.putIfAbsent(List.of(asked.ways(), read, carried, pipelineChoices), asked);
            return asked;
        }

        private List<List<Object>> givenPipelineChoices() {
            return request.getHoldings().stream()
                    .map(h -> h.findPipeline()
                            .<List<Object>>map(p -> List.of(
                                    h.getHolderId(), h.getCorporationId(), p.findPropertyDistributed(), p.findNote()))
                            .orElse(List.of()))
                    .toList();
        }

        private Map<PersonId, Money> givenLossesCarriedBack() {
            var given = new HashMap<PersonId, Money>();
            request.getEstates().forEach(e -> e.findLossCarriedBack().ifPresent(v -> given.put(e.getDeceasedId(), v)));
            return given;
        }

        /**
         * Refuses explicit {@code estates[].lossCarriedBack} past the estate's net capital loss excess (s. 164(6)(a)).
         */
        void refuseLossCarriedBack(Map<PersonId, SharesAtDeath.Deceased> reported) {
            var estates = request.getEstates();
            for (int i = 0; i < estates.size(); i++) {
                var estate = estates.get(i);
                var given = estate.findLossCarriedBack().orElse(null);
                if (given == null) {
                    continue;
                }
                var deceased = reported.get(estate.getDeceasedId());
                if (deceased == null) {
                    continue;
                }
                Money maxAllowed = !deceased.way().carriesTheLossBack()
                        ? Arrays.stream(Way.values())
                                .filter(Way::carriesTheLossBack)
                                .map(deceased::findOutcome)
                                .flatMap(Optional::stream)
                                .map(o -> o.capitalLossesTransferable())
                                .max(Comparator.naturalOrder())
                                .orElse(Money.ZERO)
                        : deceased.outcome(deceased.way()).capitalLossesTransferable();
                if (given.isGreaterThan(maxAllowed)) {
                    asking.lossCarriedBackRefused.add(ValidationError.of(
                            "estates[" + i + "].lossCarriedBack",
                            "must be at most the estate's net capital loss (s. 164(6)(a)): $" + maxAllowed));
                }
            }
        }

        /** Each deceased's holdings, their ways out on the household's final returns, and the way each takes. */
        // Identity on purpose: a holder's list left as it was is worked out again only if it's another list.
        @SuppressWarnings("ReferenceEquality")
        private Ways waysFound(Map<CorporationId, CorporateTax> wound, PersonalTaxResponse withoutShares) {
            var byHolder = new LinkedHashMap<PersonId, List<Held>>();
            for (var holding : request.getHoldings()) {
                byHolder.computeIfAbsent(holding.getHolderId(), _ -> new ArrayList<>())
                        .add(held(holding, wound));
            }
            byHolder.replaceAll((person, held) ->
                    redeems(person) ? held : capitalDividends.withBestCapitalDividends(person, held, withoutShares));
            pipeline.choosePipelineFor(byHolder, withoutShares);
            var taken = new HashMap<PersonId, Way>();
            request.getHoldings()
                    .forEach(holding -> holding.findWay().ifPresent(way -> taken.put(holding.getHolderId(), way)));
            var deceased = new LinkedHashMap<PersonId, DeceasedDraft>();
            byHolder.forEach((person, held) ->
                    deceased.put(person, new DeceasedDraft(this, person, held, withoutShares, taken.get(person))));
            var ways = new LinkedHashMap<PersonId, Way>();
            deceased.forEach((person, d) -> ways.put(person, d.way()));
            if (taken.size() < deceased.size()) {
                var choosing = deceased.keySet().stream()
                        .filter(person -> !taken.containsKey(person))
                        .toList();
                var wayOut = request.getPolicy().getWayOut();
                var waysContext = WaysContext.builder()
                        .wound(wound)
                        .held(byHolder)
                        .deceased(deceased)
                        .withoutShares(withoutShares)
                        .build();
                ways.putAll(chosen(choosing, ways, at -> measured(choosing, waysContext, at, wayOut), wayOut));
            }
            windUps.refuseConflictingLine100s(ways);
            var paid = onTheWindUps(byHolder, ways);
            ways.forEach((person, way) -> {
                var own = getRequired(paid, person);
                if (way != getRequired(deceased, person).way() || own != getRequired(byHolder, person)) {
                    deceased.put(person, new DeceasedDraft(this, person, own, withoutShares, way));
                }
            });
            return Ways.builder()
                    .held(byHolder)
                    .paid(paid)
                    .ways(ways)
                    .deceased(deceased)
                    .build();
        }

        @Builder(toBuilder = true)
        record WaysContext(
                @SharedMutable("transient read-once parameter record")
                Map<CorporationId, CorporateTax> wound,

                @SharedMutable("transient read-once parameter record")
                Map<PersonId, List<Held>> held,

                @SharedMutable("transient read-once parameter record")
                Map<PersonId, DeceasedDraft> deceased,

                PersonalTaxResponse withoutShares) {

            WaysContext {
                requireNonNull(wound);
                requireNonNull(held);
                requireNonNull(deceased);
                requireNonNull(withoutShares);
            }
        }

        /**
         * Each of {@code persons}' outcome each way, settled with the others at their ways {@code taken}: for
         * {@link SharesAtDeathPolicy.WayOut#MOST_TO_HEIRS}, the estate's toHeirs with what the family's other holdings
         * lose or gain; for {@link SharesAtDeathPolicy.WayOut#MOST_TO_ESTATE} and
         * {@link SharesAtDeathPolicy.WayOut#LEAST_TAX}, the estate's own outcomes alone.
         */
        private Map<PersonId, Map<Way, SharesAtDeath.Outcome>> measured(
                List<PersonId> persons,
                WaysContext waysContext,
                Map<PersonId, Way> taken,
                SharesAtDeathPolicy.WayOut wayOut) {
            var settledWays = settledEachWay(persons, waysContext, taken, true);
            if (wayOut != SharesAtDeathPolicy.WayOut.MOST_TO_HEIRS) {
                return settledWays.outcomes();
            }
            var measured = new LinkedHashMap<PersonId, Map<Way, SharesAtDeath.Outcome>>();
            for (var person : persons) {
                var byWay = new EnumMap<Way, SharesAtDeath.Outcome>(Way.class);
                getRequired(settledWays.outcomes(), person)
                        .forEach((way, outcome) -> byWay.put(
                                way,
                                outcome.toBuilder()
                                        .toHeirs(outcome.toHeirs()
                                                .minus(getRequired(getRequired(settledWays.familyKept(), person), way)))
                                        .build()));
                measured.put(person, byWay);
            }
            return measured;
        }

        /**
         * Each of {@code persons}' outcome each way they could take their shares out, the refund kept settled with them
         * taking it and the others theirs ({@code taken}): where it cuts or redesignates their dividends, the way's tax
         * on the dividends as paid (the loss carried back's stop-loss limit with them, s. 112(3.2)(a)); what the heirs
         * get, the payout less what's kept and that tax. {@code familyKept} takes, for each, what the refund kept takes
         * off the family's other holdings (negative, what it pays them more). The way each takes is worked only where
         * {@code takenToo}: else it's the asking's own, and its working filing isn't made.
         */
        // Identity on purpose: a holder's list left as it was is worked out again only if it's another list.
        @SuppressWarnings("ReferenceEquality")
        SettledWays settledEachWay(
                Collection<PersonId> persons, WaysContext waysContext, Map<PersonId, Way> taken, boolean takenToo) {
            var wound = waysContext.wound();
            var held = waysContext.held();
            var deceased = waysContext.deceased();
            var withoutShares = waysContext.withoutShares();
            int deceasedPayees = held.values().stream().mapToInt(List::size).sum();
            var byWay = new LinkedHashMap<PersonId, Map<Way, SharesAtDeath.Outcome>>();
            var familyKept = new HashMap<PersonId, Map<Way, Money>>();
            var warnings = new ArrayList<Warning>();
            for (var person : persons) {
                int from = 0;
                for (var entry : held.entrySet()) {
                    if (entry.getKey().equals(person)) {
                        break;
                    }
                    from += entry.getValue().size();
                }
                var each = new EnumMap<Way, SharesAtDeath.Outcome>(Way.class);
                var family = new EnumMap<Way, Money>(Way.class);
                for (var way : getRequired(deceased, person).ways()) {
                    var ways = new LinkedHashMap<>(taken);
                    ways.put(person, way);
                    var onThem = onTheWindUps(held, ways);
                    var own = getRequired(onThem, person);
                    var settlement = RefundKeptSettling.kept(request, wound, onThem, ways, refundKeptRounds);
                    warnings.addAll(settlement.warnings());
                    var all = settlement.paid();
                    Money familyOff = Money.ZERO;
                    for (int j = 0; j < request.getOtherHoldings().size(); j++) {
                        if (request.getOtherHoldings().get(j).isFamily()) {
                            familyOff =
                                    familyOff.plus(all.get(deceasedPayees + j).off());
                        }
                    }
                    family.put(way, familyOff);
                    if (!takenToo && way == taken.get(person)) {
                        continue;
                    }
                    var parts = all.subList(from, from + own.size());
                    var before = own == getRequired(held, person)
                            ? getRequired(deceased, person)
                            : new DeceasedDraft(this, person, own, withoutShares, way);
                    Money partIII1Tax =
                            parts.stream().map(RefundKept.Paid::partIII1).collect(Money.summing());
                    Money notPaid =
                            parts.stream().map(RefundKept.Paid::pastMeans).collect(Money.summing());
                    Money kept = parts.stream()
                            .map(RefundKept.Paid::off)
                            .collect(Money.summing())
                            .minus(partIII1Tax)
                            .minus(notPaid);
                    boolean redesignated = false;
                    for (int j = 0; j < own.size(); j++) {
                        redesignated |= !parts.get(j)
                                .dividends()
                                .equals(own.get(j).payee(way).paid());
                    }
                    if (kept.equals(Money.ZERO)
                            && partIII1Tax.equals(Money.ZERO)
                            && notPaid.equals(Money.ZERO)
                            && !redesignated) {
                        each.put(way, RefundKeptSettling.withKept(before.outcome(way), kept, partIII1Tax));
                        continue;
                    }
                    var holdings = getRequired(this.holdings, person);
                    var paid = new ArrayList<Held>();
                    for (int j = 0; j < own.size(); j++) {
                        paid.add(paidAs(
                                holdings.get(j), own.get(j), way, parts.get(j).dividends()));
                    }
                    var after = outcome(way, person, paid, context.province(person), withoutShares);
                    each.put(
                            way,
                            after.toBuilder()
                                    .dividendRefundForgone(kept)
                                    .partIII1Tax(partIII1Tax)
                                    .toHeirs(before.payout(way)
                                            .minus(kept)
                                            .minus(partIII1Tax)
                                            .minus(notPaid)
                                            .minus(after.taxOnShares()))
                                    .build());
                }
                byWay.put(person, each);
                familyKept.put(person, family);
            }
            return SettledWays.builder()
                    .outcomes(byWay)
                    .familyKept(familyKept)
                    .warnings(warnings)
                    .build();
        }

        @Builder(toBuilder = true)
        record SettledWays(
                @SharedMutable("transient read-once parameter record")
                Map<PersonId, Map<Way, SharesAtDeath.Outcome>> outcomes,

                @SharedMutable("transient read-once parameter record")
                Map<PersonId, Map<Way, Money>> familyKept,

                @SharedMutable("transient read-once parameter record")
                List<Warning> warnings) {

            SettledWays {
                requireNonNull(outcomes);
                requireNonNull(familyKept);
                requireNonNull(warnings);
            }
        }

        /** The holding with {@code way}'s dividends as {@code paid}, as held() takes them given; the others as they are. */
        @Override
        public Held paidAs(Holding holding, Held held, Way way, SharesAtDeathCalculator.Distribution paid) {
            if (held.redemption() != null) {
                // A redemption pays its price whole: nothing kept.
                return held;
            }
            return switch (way.paidBy()) {
                case WIND_UP -> {
                    var given = RefundKeptSettling.paid(parts.part(held.whole(), holding), paid);
                    yield held.toBuilder()
                            .windUp(given)
                            .windUpClasses(classes(holding, given, held.value()))
                            .build();
                }
                case FIFTY_PERCENT_SOLUTION -> {
                    var given = RefundKeptSettling.paid(parts.part(held.whole(), holding), paid);
                    yield held.toBuilder()
                            .limitedWindUp(given)
                            .limitedClasses(classes(holding, given, held.value()))
                            .build();
                }
                case PIPELINE -> {
                    var p = Objects.requireNonNull(held.pipeline());
                    var cutPaid = RefundKeptSettling.paid(p.purchaserWhole(), paid);
                    Money noteRepaid = p.distributedOnWindingUp()
                            ? p.note().min(cutPaid.fundsDistributed()).atLeastZero()
                            : p.noteRepaid();
                    yield held.toBuilder()
                            .pipeline(p.toBuilder()
                                    .purchaserPaid(cutPaid)
                                    .noteRepaid(noteRepaid)
                                    .build())
                            .build();
                }
            };
        }

        @Override
        public CorporateTaxRequest pipelineAsked(Holding holding, @Nullable WindUpElections entry) {
            return pipeline.pipelineAsked(holding, entry);
        }

        /** What the wind-ups pay the holding each way: as given, else worked out from the corporation's. */
        @Override
        public Held held(Holding holding, Map<CorporationId, CorporateTax> wound) {
            if (holding.isRedeemed()) {
                return redemptions.held(holding);
            }
            var wholeTax = getRequired(wound, holding.getCorporationId());
            Money value = values.holdingValue(holding, wound);
            return held(holding, value, wholeTax, Map.of(holding.getCorporationId(), wholeTax));
        }

        /** The noise the request's final returns add to the line 100 search's ({@link #filingNoise}). */
        @Override
        public WorkingMoney filingNoise() {
            return filer.filingNoise(filer.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES));
        }

        @Override
        public WorkingMoney baseReturnNoise(PersonId person, Province province) {
            return filer.finalReturnNoise(person).plus(estateReturns.dividendsNoise(province));
        }

        /**
         * The most the estate's net capital loss (s. 164(6)(a)) can be on the 50% solution of {@code held}, whatever
         * the wind-up pays the holding {@code searched}: the other holdings' gains and losses as they are, and the
         * searched one's loss at most its shares' value at the death (its adjusted cost base, s. 70(5)(b)), the
         * proceeds (the paid-up capital returned, s. 84(2)) never below nil and the stop-loss (s. 112(3.2)) only
         * reducing the loss.
         */
        @Override
        public Money mostCarriedBack(List<Held> held, int searched) {
            var others = new ArrayList<>(held);
            var holding = others.remove(searched);
            Money value = holding.classes(Way.FIFTY_PERCENT_SOLUTION).stream()
                    .map(ClassPart::value)
                    .collect(Money.summing());
            return value.minus(disposition(Way.FIFTY_PERCENT_SOLUTION, others).capitalGain())
                    .atLeastZero();
        }

        /**
         * {@code held} on {@code corporation}, the wind-up another estate's 50% solution makes: the corporation's one
         * wind-up whatever way the holder takes, their own 50% solution's the lower of its limit and the other's.
         */
        private Held on(Holding holding, Held held, Map<CorporationId, CorporateTax> group) {
            var id = holding.getCorporationId();
            return held(
                    holding,
                    held.value(),
                    getRequired(group, id),
                    lower(id, held.limitedGroup(), group),
                    held.pipeline());
        }

        private Held held(
                Holding holding, Money value, CorporateTax wholeTax, Map<CorporationId, CorporateTax> limitedGroup) {
            return held(holding, value, wholeTax, limitedGroup, pipeline.pipelineHeldIfReady(holding, value));
        }

        @Override
        public Held held(
                Holding holding,
                Money value,
                CorporateTax wholeTax,
                Map<CorporationId, CorporateTax> limitedGroup,
                @Nullable PipelineHeld pipeline) {
            var whole = wholeTax.getWindUp();
            var limitedWhole =
                    getRequired(limitedGroup, holding.getCorporationId()).getWindUp();
            var own = parts.part(whole, holding);
            var given = holding.findDistributions();
            Money gain = gainAtDeath(holding, value);
            var givenWindUp = given.flatMap(SharesAtDeathCalculator.Distributions::findWindUp);
            var givenLimited = given.flatMap(SharesAtDeathCalculator.Distributions::findFiftyPercentSolution);
            var windUp =
                    givenWindUp.map(paid -> RefundKeptSettling.paid(own, paid)).orElse(own);
            var limited = givenLimited
                    .map(paid -> RefundKeptSettling.paid(own, paid))
                    .orElseGet(() -> parts.part(limitedWhole, holding));
            return Held.builder()
                    .corporationId(holding.getCorporationId())
                    .value(value)
                    .adjustedCostBase(holding.getSharesAdjustedCostBase())
                    .gain(gain)
                    .windUp(windUp)
                    .limitedWindUp(limited)
                    .windUpClasses(classes(holding, windUp, value))
                    .limitedClasses(classes(holding, limited, value))
                    .wholeTax(wholeTax)
                    .limitedGroup(limitedGroup)
                    .residual(parts.partOf(whole, holding).residual())
                    .limitedResidual(parts.partOf(limitedWhole, holding).residual())
                    .residualShare(holding.getPayoutRatio())
                    .windUpGiven(givenWindUp.isPresent())
                    .limitedGiven(givenLimited.isPresent())
                    .pipeline(pipeline)
                    .build();
        }

        /** Each deceased's holdings {@code held} on the wind-ups {@code ways} make (onTheWindUps). */
        Map<PersonId, List<Held>> onTheWindUps(Map<PersonId, List<Held>> held, Map<PersonId, Way> ways) {
            var paid = new LinkedHashMap<PersonId, List<Held>>();
            held.keySet().forEach(person -> paid.put(person, onTheWindUps(person, held, ways)));
            return paid;
        }

        /**
         * {@code person}'s holdings on the wind-ups the other deceased's {@code ways} make: a corporation's
         * distribution on its winding-up is a dividend on the shares of each class, each holder's by their number of
         * them (s. 84(2)), its part within the CDA a separate dividend the s. 83(2) election is made on in full (s.
         * 88(2)(b)(i)), so one wind-up pays every share of a class one capital dividend. Where another estate takes the
         * 50% solution its limit is the corporation's, whatever way this one takes (a loss carried back, s. 164(6), and
         * its stop-loss rule, s. 112(3.2)(a), on the capital dividends it is paid); with several, the lowest, within
         * each one's. The holdings as they are, the same list, where no other estate's 50% solution limits theirs.
         */
        // Identity on purpose: a holder's list left as it was is worked out again only if it's another list.
        @SuppressWarnings("ReferenceEquality")
        private List<Held> onTheWindUps(PersonId person, Map<PersonId, List<Held>> held, Map<PersonId, Way> ways) {
            var own = getRequired(held, person);
            var ownReqs = getRequired(holdings, person);
            List<Held> paid = own;
            for (int j = 0; j < own.size(); j++) {
                var holding = own.get(j);
                var ownReq = ownReqs.get(j);
                Map<CorporationId, CorporateTax> givenByFifty = null;
                Map<CorporationId, CorporateTax> givenByOtherFifty = null;
                Map<CorporationId, CorporateTax> limitedByOthers = null;
                var corpId = holding.corporationId();
                for (var entry : held.entrySet()) {
                    if (getRequired(ways, entry.getKey()) != Way.FIFTY_PERCENT_SOLUTION) {
                        continue;
                    }
                    var otherReqs = getRequired(holdings, entry.getKey());
                    var otherList = entry.getValue();
                    for (int k = 0; k < otherList.size(); k++) {
                        var other = otherList.get(k);
                        if (!other.corporationId().equals(corpId)) {
                            continue;
                        }
                        if (otherReqs
                                .get(k)
                                .findFiftyPercentSolutionCapitalDividend()
                                .isPresent()) {
                            givenByFifty = givenByFifty == null
                                    ? other.limitedGroup()
                                    : lower(corpId, givenByFifty, other.limitedGroup());
                            if (!entry.getKey().equals(person)) {
                                givenByOtherFifty = givenByOtherFifty == null
                                        ? other.limitedGroup()
                                        : lower(corpId, givenByOtherFifty, other.limitedGroup());
                            }
                        }
                        if (!entry.getKey().equals(person)) {
                            limitedByOthers = limitedByOthers == null
                                    ? other.limitedGroup()
                                    : lower(corpId, limitedByOthers, other.limitedGroup());
                        }
                    }
                }
                if (givenByFifty != null) {
                    boolean ownGiven =
                            ownReq.findFiftyPercentSolutionCapitalDividend().isPresent();
                    CorporateTax targetWhole =
                            givenByOtherFifty != null ? getRequired(givenByOtherFifty, corpId) : holding.wholeTax();
                    var targetLimited = ownGiven ? lower(corpId, holding.limitedGroup(), givenByFifty) : givenByFifty;
                    if (targetWhole.getWindUp().equals(holding.whole())
                            && getRequired(targetLimited, corpId).getWindUp().equals(holding.limitedWhole())) {
                        continue;
                    }
                    if (paid == own) {
                        paid = new ArrayList<>(own);
                    }
                    paid.set(j, held(ownReq, holding.value(), targetWhole, targetLimited, holding.pipeline()));
                    continue;
                }
                if (limitedByOthers == null
                        || getRequired(limitedByOthers, corpId).getWindUp().equals(holding.whole())) {
                    continue;
                }
                if (paid == own) {
                    paid = new ArrayList<>(own);
                }
                paid.set(j, on(ownReq, holding, limitedByOthers));
            }
            return paid;
        }

        /** The group whose {@code id}'s wind-up pays the lower capital dividend; {@code first} where they're the same. */
        private static Map<CorporationId, CorporateTax> lower(
                CorporationId id, Map<CorporationId, CorporateTax> first, Map<CorporationId, CorporateTax> second) {
            return getRequired(second, id)
                            .getWindUp()
                            .capitalDividend()
                            .isLessThan(getRequired(first, id).getWindUp().capitalDividend())
                    ? second
                    : first;
        }

        /**
         * The deceased's capital gain on the holding's shares deemed disposed of at their {@code value} immediately before
         * the death (s. 70(5)(a)), a loss negative: a loss on a share less the lesser of the capital dividends received
         * on it and the loss less the taxable dividends received on it (s. 112(3)(a), {@link ShareLoss#ofAnIndividual}),
         * share by share: each fixed claim share worked as a class of its own ({@link #classes}) on its own, at its part
         * of the value and with its own cost and dividends, the residual shares with the rest. A fixed claim share
         * acquired in exchange for old shares counts the old shares' dividends too, what they take off no more than the
         * old shares' cost (s. 112(7), {@link ShareLoss#ofAnIndividualOnAnExchangedShare}); the classes taken together,
         * all of them on the holding.
         */
        @Override
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        public Money gainAtDeath(Holding holding, Money value) {
            var shares = holding.getFixedClaimShares();
            if (shares.isEmpty()
                    || shares.stream()
                            .anyMatch(s -> s.findSharesAdjustedCostBase().isEmpty())) {
                Money oldCapital = shares.stream()
                        .map(FixedClaimShare::getOldShareCapitalDividendsReceived)
                        .collect(Money.summing());
                Money oldTaxable = shares.stream()
                        .map(FixedClaimShare::getOldShareTaxableDividendsReceived)
                        .collect(Money.summing());
                Money oldCost = shares.stream()
                        .map(s -> s.findOldShareAdjustedCostBase().orElse(Money.ZERO))
                        .collect(Money.summing());
                return ShareLoss.ofAnIndividualOnAnExchangedShare(
                        value.minus(holding.getSharesAdjustedCostBase()),
                        holding.getCapitalDividendsReceived().minus(oldCapital),
                        holding.getTaxableDividendsReceived().minus(oldTaxable),
                        oldCapital,
                        oldTaxable,
                        oldCost);
            }
            var classValues = PayoutSplit.paidFirst(
                    shares.stream().map(share -> claimed(holding, share)).toList(), value);
            Money gain = Money.ZERO;
            Money valueLeft = value;
            Money costLeft = holding.getSharesAdjustedCostBase();
            Money capitalLeft = holding.getCapitalDividendsReceived();
            Money taxableLeft = holding.getTaxableDividendsReceived();
            for (int k = 0; k < shares.size(); k++) {
                var share = shares.get(k);
                Money cost = share.findSharesAdjustedCostBase().orElseThrow();
                gain = gain.plus(ShareLoss.ofAnIndividualOnAnExchangedShare(
                        classValues.get(k).minus(cost),
                        share.getCapitalDividendsReceived(),
                        share.getTaxableDividendsReceived(),
                        share.getOldShareCapitalDividendsReceived(),
                        share.getOldShareTaxableDividendsReceived(),
                        share.findOldShareAdjustedCostBase().orElse(Money.ZERO)));
                valueLeft = valueLeft.minus(classValues.get(k));
                costLeft = costLeft.minus(cost);
                capitalLeft = capitalLeft
                        .minus(share.getCapitalDividendsReceived())
                        .minus(share.getOldShareCapitalDividendsReceived());
                taxableLeft = taxableLeft
                        .minus(share.getTaxableDividendsReceived())
                        .minus(share.getOldShareTaxableDividendsReceived());
            }
            return gain.plus(ShareLoss.ofAnIndividual(valueLeft.minus(costLeft), capitalLeft, taxableLeft));
        }

        /**
         * The holding's classes, each with its value, gain and dividends: the stop-loss rule works share by share (s.
         * 112(3.2)), and the shares of one class are alike. Each fixed claim share giving its class's cost and paid-up
         * capital is a class, worth its part of the claim first out of the holding's {@code value} at death (its fair
         * market value immediately before the death and the estate's cost, s. 70(5)(a), (b)), and paid its part of the
         * claim first out of what the holding is {@code paid} (up to the claim, as the claims take the payout first;
         * short of them, pro rata to them, {@link PayoutSplit#paidFirst}), the rest the residual shares'; else the holding as one. Each
         * class's deemed dividend is what is distributed to it less the paid-up capital it's returned, up to its own
         * and what it's paid (s. 84(2)); its capital and eligible dividends its part of the holding's by that dividend,
         * each within it (WindUpPaidOut.kindsWithin; a convention, docs/model/shares-at-death.md), the rest
         * non-eligible, never below nil.
         */
        @Override
        public List<ClassPart> classes(Holding holding, WindUpPaidOut paid, Money value) {
            var shares = holding.getFixedClaimShares();
            if (shares.isEmpty()
                    || shares.stream()
                            .anyMatch(s -> s.findSharesAdjustedCostBase().isEmpty())) {
                return List.of(ClassPart.builder()
                        .value(value)
                        .gain(value.minus(holding.getSharesAdjustedCostBase()))
                        .dividends(paid)
                        .capitalReceivedByTheEstate(holding.getCapitalDividendsReceivedByTheEstate())
                        .taxableReceivedByTheEstate(holding.getTaxableDividendsReceivedByTheEstate())
                        .build());
            }
            var values = new ArrayList<Money>();
            var gains = new ArrayList<Money>();
            var paidTo = new ArrayList<Money>();
            var returned = new ArrayList<Money>();
            Money valueLeft = value;
            Money costLeft = holding.getSharesAdjustedCostBase();
            Money paidLeft = paid.fundsDistributed().atLeastZero();
            Money capitalLeft = paid.paidUpCapitalReturned();
            var claimed = shares.stream().map(share -> claimed(holding, share)).toList();
            var classValues = PayoutSplit.paidFirst(claimed, value);
            var classPaids = PayoutSplit.paidFirst(claimed, paidLeft);
            for (int k = 0; k < shares.size(); k++) {
                var share = shares.get(k);
                Money classValue = classValues.get(k);
                Money cost = share.findSharesAdjustedCostBase().orElseThrow();
                values.add(classValue);
                gains.add(classValue.minus(cost));
                valueLeft = valueLeft.minus(classValue);
                costLeft = costLeft.minus(cost);
                Money classPaid = classPaids.get(k);
                Money classReturned = share.findSharesPaidUpCapital()
                        .orElseThrow()
                        .min(classPaid)
                        .min(capitalLeft)
                        .atLeastZero();
                paidTo.add(classPaid);
                returned.add(classReturned);
                paidLeft = paidLeft.minus(classPaid);
                capitalLeft = capitalLeft.minus(classReturned);
            }
            values.add(valueLeft);
            gains.add(valueLeft.minus(costLeft));
            paidTo.add(paidLeft);
            returned.add(capitalLeft.min(paidLeft).atLeastZero());
            // Each kind within each class's dividend (WindUpPaidOut.kindsWithin), the residual shares' the rest.
            var deemed = new LinkedHashMap<Integer, Money>();
            for (int i = 0; i < paidTo.size(); i++) {
                deemed.put(i, paidTo.get(i).minus(returned.get(i)).atLeastZero());
            }
            var kinds = WindUpPaidOut.kindsWithin(
                    Dividends.builder()
                            .capital(paid.capitalDividend())
                            .eligible(paid.eligibleDividend())
                            .nonEligible(paid.nonEligibleDividend())
                            .build(),
                    deemed,
                    paidTo.size() - 1);
            // The estate's receipts before the wind-up: each fixed claim share's on its class, the rest the residual
            // shares'.
            var capitalBefore = new ArrayList<Money>();
            var taxableBefore = new ArrayList<Money>();
            shares.forEach(share -> {
                capitalBefore.add(share.getCapitalDividendsReceivedByTheEstate());
                taxableBefore.add(share.getTaxableDividendsReceivedByTheEstate());
            });
            capitalBefore.add(
                    holding.getCapitalDividendsReceivedByTheEstate().minus(Money.sum(List.copyOf(capitalBefore))));
            taxableBefore.add(
                    holding.getTaxableDividendsReceivedByTheEstate().minus(Money.sum(List.copyOf(taxableBefore))));
            var parts = new ArrayList<ClassPart>();
            for (int i = 0; i < paidTo.size(); i++) {
                Money dividend = paidTo.get(i).minus(returned.get(i));
                Money capital = getRequired(kinds, i).capital();
                Money eligible = getRequired(kinds, i).eligible();
                parts.add(ClassPart.builder()
                        .value(values.get(i))
                        .gain(gains.get(i))
                        .dividends(paid.toBuilder()
                                .fundsDistributed(paidTo.get(i))
                                .paidUpCapitalReturned(returned.get(i))
                                .capitalDividend(capital)
                                .eligibleDividend(eligible)
                                .nonEligibleDividend(dividend.minus(capital).minus(eligible))
                                .build())
                        .capitalReceivedByTheEstate(capitalBefore.get(i))
                        .taxableReceivedByTheEstate(taxableBefore.get(i))
                        .build());
            }
            return parts;
        }

        /** The holding's {@code share} of its claim's redemption value: what it's paid first, as far as it goes. */
        private Money claimed(Holding holding, SharesAtDeathCalculator.FixedClaimShare share) {
            for (var claim : request.getFixedClaims()) {
                if (claim.getCorporationId().equals(holding.getCorporationId())
                        && claim.getId().equals(share.getClaimId())) {
                    // Its class's where it names one (classed).
                    return claim.findRedemptionValue().orElseThrow().times(share.getShareRatio());
                }
            }
            return Money.ZERO;
        }

        @Override
        public SharesAtDeath.Outcome outcome(
                Way way, PersonId person, List<Held> held, PersonalTaxResponse withoutShares) {
            return outcome(way, person, held, context.province(person), withoutShares);
        }

        @Override
        public EstateIncomeTax estateReturnTaken(
                PersonId person, List<Held> held, Way way, SharesAtDeath.Outcome chosen) {
            return filedWithEstate(
                            person,
                            SharesOnFinalReturn.of(chosen),
                            FinalReturnFiling.of(person, way),
                            EstateInputs.builder()
                                    .province(context.province(person))
                                    .dividends(dividendsPaid(held, way))
                                    .estateGains(estateGains(chosen)
                                            .plus(lossDenied(held, chosen.capitalLossesTransferred())))
                                    .build(),
                            false)
                    .estate();
        }

        /** Whether one of {@code person}'s holdings is redeemed: their ways take neither the 50% solution nor a pipeline. */
        boolean redeems(PersonId person) {
            return getRequired(holdings, person).stream().anyMatch(Holding::isRedeemed);
        }

        /** The estate's loss s. 40(3.6) denies, every redeemed class's together ({@link #lossesDenied}). */
        private Money lossDenied(List<Held> held, Money carriedBack) {
            return lossesDenied(held, carriedBack).stream()
                    .flatMap(List::stream)
                    .collect(Money.summing());
        }

        /**
         * Each redeemed class's loss s. 40(3.6)(a) deems nil, by holding: where the estate is affiliated with the
         * corporation immediately after, its loss after the stop-loss rule past what's elected of it under s. 164(6)
         * (s. 40(3.61)), the part {@code carriedBack} taken from those losses first, in the holdings' and classes'
         * order (a convention, docs/model/shares-at-death.md: a loss denied but for its election saved first); a
         * holding not so redeemed none.
         */
        @Override
        public List<List<Money>> lossesDenied(List<Held> held, Money carriedBack) {
            Money elected = carriedBack;
            var denied = new ArrayList<List<Money>>();
            for (var h : held) {
                var redemption = h.redemption();
                if (redemption == null || !h.affiliated()) {
                    denied.add(List.of());
                    continue;
                }
                var classes = new ArrayList<Money>();
                for (var row : redemption.classes()) {
                    Money loss = row.adjustedCostBase()
                            .minus(row.proceedsOfDisposition())
                            .atLeastZero()
                            .minus(row.stopLossReduction())
                            .atLeastZero();
                    Money saved = loss.min(elected);
                    elected = elected.minus(saved);
                    classes.add(loss.minus(saved));
                }
                denied.add(classes);
            }
            return denied;
        }

        private enum OutcomeMode {
            REPORTED,
            TRIAL,
            WHOLE_CARRIED_BACK
        }

        @Override
        public SharesAtDeath.Outcome outcome(
                Way way, PersonId person, List<Held> held, Province province, PersonalTaxResponse withoutShares) {
            return outcome(way, person, held, province, withoutShares, OutcomeMode.REPORTED)
                    .outcome();
        }

        @Override
        public SharesAtDeath.Outcome trialOutcome(
                Way way, PersonId person, List<Held> held, Province province, PersonalTaxResponse withoutShares) {
            return outcome(way, person, held, province, withoutShares, OutcomeMode.TRIAL)
                    .outcome();
        }

        @Override
        public CapitalDividendsChosen.WholeCarriedBack wholeCarriedBack(
                Way way, PersonId person, List<Held> held, Province province, PersonalTaxResponse withoutShares) {
            var filed = outcome(way, person, held, province, withoutShares, OutcomeMode.WHOLE_CARRIED_BACK);
            return CapitalDividendsChosen.WholeCarriedBack.builder()
                    .toHeirs(filed.outcome().toHeirs())
                    .excess(filed.outcome().capitalLossesTransferred())
                    .finalReturnsTax(householdTax(filed.finalReturns()))
                    .payout(filed.outcome().toHeirs().plus(filed.outcome().taxOnShares()))
                    .raiseBound(filed.raiseBound())
                    .build();
        }

        @Override
        public List<Money> stopLossReductions(Held held) {
            return held.classes(Way.FIFTY_PERCENT_SOLUTION).stream()
                    .map(c -> rules.windUpDisposition(
                                    c.value(),
                                    c.gain(),
                                    c.dividends(),
                                    c.capitalReceivedByTheEstate(),
                                    c.taxableReceivedByTheEstate())
                            .stopLossReduction())
                    .toList();
        }

        /** A deceased's final returns and estate T3 filed together, raising lost will gifts after the T3 claims. */
        @Builder(toBuilder = true)
        private record FiledWithEstate(
                FinalReturnsFiled finalReturns, EstateIncomeTax estate, WorkingMoney raiseBound) {}

        @Builder(toBuilder = true)
        private record EstateInputs(
                Province province,

                @SharedMutable("transient read-once parameter record")
                List<WindUpPaidOut> dividends,

                Money estateGains) {

            private EstateInputs {
                requireNonNull(province);
                requireNonNull(dividends);
                requireNonNull(estateGains);
            }
        }

        /**
         * Files {@code person}'s final returns with {@code shares} and their estate's T3 together: first to the federal
         * tax, then the T3 within its limit, then (when {@code filing} has no explicit {@code finalReturnElections}
         * entry and the T3 leaves gifts lost) re-files the final returns with what the T3 needs reserved so personal
         * tax raises past the federal tax, and re-runs the T3 with the updated {@code donationsClaimedByTheDeceased}.
         */
        private FiledWithEstate filedWithEstate(
                PersonId person,
                SharesOnFinalReturn shares,
                FinalReturnFiling filing,
                EstateInputs estateInputs,
                boolean trial) {
            var province = estateInputs.province();
            var dividends = estateInputs.dividends();
            var estateGains = estateInputs.estateGains();
            var gains = Map.of(person, shares);
            var filed = trial ? filer.finalReturnsTriedFiled(gains, filing) : filer.finalReturnsFiled(gains, filing);
            var estateReq =
                    estateReturns.estateReturnRequest(person, province, dividends, estateGains, filed.response());
            var estate = trial ? estateReturns.estateReturnTried(estateReq) : estateReturns.estateReturn(estateReq);
            WorkingMoney raiseBound = WorkingMoney.ZERO;
            if (estateReturns.hasGifts(person) && !filer.gives(filing)) {
                Money estateLeft =
                        filed.response().carriedForward().estateGifts().getOrDefault(person, Money.ZERO);
                Money lost = estate.tax().donationsCarriedForward();
                raiseBound = LossCarriedBackChosen.raiseBound(
                        lost,
                        !estateLeft.isPositive(),
                        filer.maxProvincialGiftRate(person),
                        estateReturns.giftRoundingStep(province));
                if (estateLeft.isPositive() && lost.isPositive()) {
                    Money keptForT3 = estateLeft.minus(lost).atLeastZero();
                    var claims = Map.of(person, keptForT3);
                    filed = trial
                            ? filer.finalReturnsTriedFiled(gains, filing, claims)
                            : filer.finalReturnsFiled(gains, filing, claims);
                    var raisedReq = estateReturns.estateReturnRequest(
                            person, province, dividends, estateGains, filed.response());
                    estate = trial ? estateReturns.estateReturnTried(raisedReq) : estateReturns.estateReturn(raisedReq);
                }
            }
            return FiledWithEstate.builder()
                    .finalReturns(filed)
                    .estate(estate)
                    .raiseBound(raiseBound)
                    .build();
        }

        /** An outcome and the final returns it filed. */
        @Builder(toBuilder = true)
        private record OutcomeFiled(
                SharesAtDeath.Outcome outcome, PersonalTaxResponse finalReturns, WorkingMoney raiseBound) {}

        /** {@code way}'s outcome, the part carried back chosen, or the whole excess under {@code WHOLE_CARRIED_BACK}. */
        private OutcomeFiled outcome(
                Way way,
                PersonId person,
                List<Held> held,
                Province province,
                PersonalTaxResponse withoutShares,
                OutcomeMode mode) {
            boolean whole = mode == OutcomeMode.WHOLE_CARRIED_BACK;
            boolean trial = mode != OutcomeMode.REPORTED;
            var disposition = disposition(way, held);
            Money gainAtDeath = held.stream().map(Held::gain).collect(Money.summing());
            // The pipeline's sale, in the estate's first taxation year: in the closing's, or one of its own before it.
            var sale = way == Way.PIPELINE ? sale(held) : null;
            var earlierSale = sale != null && saleBeforeTheClosingsYear(person) ? sale : null;
            if (sale != null && earlierSale == null) {
                disposition = disposition.plus(sale);
            }
            // s. 164(6)(a), year by year: the sale's year's excess, its loss; the closing's had all of it been elected.
            Money transferable = earlierSale != null
                    ? earlierSale.carriedBack().plus(disposition.carriedBack())
                    : disposition.carriedBack();
            var dividends = dividendsPaid(held, way);
            Money capitalLossesTransferred = whole
                    ? transferable
                    : lossCarriedBack.capitalLossesTransferred(
                            way,
                            person,
                            transferable,
                            gainAtDeath,
                            LossCarriedBackChosen.EstatesYear.builder()
                                    .province(province)
                                    .dividends(dividends)
                                    .gainsWithAllCarriedBack(kept(disposition, earlierSale, transferable)
                                            .gains()
                                            .plus(lossDenied(held, transferable)))
                                    .lossDenied(lossDenied(held, Money.ZERO))
                                    .build(),
                            withoutShares);
            var kept = kept(disposition, earlierSale, capitalLossesTransferred);
            disposition = kept.disposition();
            Money fromSale = kept.fromSale();
            Money estateGains = kept.gains().plus(lossDenied(held, capitalLossesTransferred));
            var filedEstate = filedWithEstate(
                    person,
                    SharesOnFinalReturn.of(gainAtDeath, capitalLossesTransferred),
                    FinalReturnFiling.of(person, way),
                    EstateInputs.builder()
                            .province(province)
                            .dividends(dividends)
                            .estateGains(estateGains)
                            .build(),
                    trial);
            var filedWithGain = filedEstate.finalReturns();
            var withGain = filedWithGain.response();
            var estate = filedEstate.estate().tax();
            // The estate's tax on the shares: its return's with them less with its other income alone.
            Money estateTax = estate.totalTax().minus(estateReturns.otherIncomeTax(person, province, withoutShares));
            Money tax =
                    householdTax(withGain).minus(householdTax(withoutShares)).plus(estateTax);
            Money rawPayout = held.stream()
                    .map(h -> way == Way.PIPELINE
                            ? Objects.requireNonNull(h.pipeline()).payout()
                            : h.dividendsPaid(way).fundsDistributed())
                    .collect(Money.summing());
            return OutcomeFiled.builder()
                    .outcome(SharesAtDeath.Outcome.builder()
                            .finalReturn(getRequired(withGain.people(), person).tax())
                            .estate(estate)
                            .capitalDividend(held.stream()
                                    .map(h -> h.dividendsPaid(way).capitalDividend())
                                    .collect(Money.summing()))
                            .estateDisposition(disposition)
                            .capitalLossesTransferred(capitalLossesTransferred)
                            .saleDisposition(earlierSale)
                            .saleCapitalLossesTransferred(fromSale)
                            .capitalGain(gainAtDeath)
                            .estateTax(estateTax)
                            .taxOnShares(tax)
                            .toHeirs(rawPayout.minus(tax))
                            .dividendRefundForgone(Money.ZERO)
                            .partIII1Tax(Money.ZERO)
                            .finalReturnElections(PersonalTaxElections.of(filedWithGain.complete()))
                            .build())
                    .finalReturns(withGain)
                    .raiseBound(filedEstate.raiseBound())
                    .build();
        }

        /**
         * What the estate keeps of its loss with {@code carriedBack} of it carried back: its dispositions in the
         * closing's year, what's elected from the sale's year where it's earlier, and its gains and losses there (s.
         * 3(b)): a net loss negative.
         */
        private Kept kept(WindUpDisposition disposition, @Nullable WindUpDisposition earlierSale, Money carriedBack) {
            Money fromSale = null;
            if (earlierSale != null) {
                // What isn't elected from the sale's year is its loss released at the closing (s. 40(3.4)(b), (3.61)).
                fromSale = carriedBack.min(earlierSale.carriedBack());
                disposition = disposition.plus(
                        rules.pipelineLossReleased(earlierSale.carriedBack().minus(fromSale)));
            }
            Money gains = disposition.capitalGain().plus(carriedBack).minus(fromSale == null ? Money.ZERO : fromSale);
            return Kept.builder()
                    .disposition(disposition)
                    .fromSale(fromSale)
                    .gains(gains)
                    .build();
        }

        @Builder
        private record Kept(
                WindUpDisposition disposition, @Nullable Money fromSale, Money gains) {}

        /** What the wind-ups pay the estate {@code way}, holding by holding. */
        private static List<WindUpPaidOut> dividendsPaid(List<Held> held, Way way) {
            return held.stream().map(h -> h.dividendsPaid(way)).toList();
        }

        /** The pipeline's sale of every holding to NewCo, immediately after the death (s. 84.1, 40(1)). */
        private WindUpDisposition sale(List<Held> held) {
            return held.stream()
                    .map(h -> rules.pipelineSale(
                            h.value(), Objects.requireNonNull(h.pipeline()).costs()))
                    .reduce(WindUpDisposition.NONE, WindUpDisposition::plus);
        }

        /**
         * Whether the estate's taxation year with the closing is after its first, the sale's: it ends more than twelve
         * months after the death, so it can't have begun at it (s. 249(1)(b), (5)).
         */
        private boolean saleBeforeTheClosingsYear(PersonId person) {
            var death = context.deathOf(person).orElseThrow();
            return estateReturns
                    .closingsYearEnds(person)
                    .isAfter(EstateTaxationYears.from(death).firstEnds());
        }

        /** The estate's gains on the shares in its taxation year with the closing: what it keeps of them. */
        private static Money estateGains(SharesAtDeath.Outcome outcome) {
            return outcome.estateDisposition()
                    .capitalGain()
                    .plus(outcome.capitalLossesTransferred())
                    .minus(Optional.ofNullable(outcome.saleCapitalLossesTransferred())
                            .orElse(Money.ZERO));
        }

        /** The estate's gains and losses on the shares it winds up, every holding's (s. 164(6)(a): the year's). */
        private WindUpDisposition disposition(Way way, List<Held> held) {
            if (way == Way.PIPELINE) {
                return held.stream()
                        .map(h -> {
                            var p = Objects.requireNonNull(h.pipeline());
                            return rules.pipelineDisposition(h.value(), p.note(), p.purchaserPaid());
                        })
                        .reduce(WindUpDisposition.NONE, WindUpDisposition::plus);
            }
            return held.stream()
                    .flatMap(h -> h.classes(way).stream())
                    .map(c -> rules.windUpDisposition(
                            c.value(),
                            c.gain(),
                            c.dividends(),
                            c.capitalReceivedByTheEstate(),
                            c.taxableReceivedByTheEstate()))
                    .reduce(WindUpDisposition.NONE, WindUpDisposition::plus);
        }

        /**
         * Two deaths in one year: each one's way is taken (or chosen) on their own gain, and the household's tax on every chosen
         * gain is shared by each one's own by the largest remainder (the parts add up to it), where their own add
         * up to more than nil; else each keeps their own (a convention: docs/model/shares-at-death.md).
         */
        Jointly jointly(
                Map<PersonId, List<Held>> paid,
                Map<PersonId, DeceasedDraft> deceased,
                Map<PersonId, Way> ways,
                PersonalTaxResponse withoutShares) {
            Money alone = deceased.values().stream()
                    .map(DeceasedDraft::finalReturnTax)
                    .collect(Money.summing());
            if (deceased.size() < 2 || !alone.isGreaterThan(Money.ZERO)) {
                return Jointly.builder().deceased(deceased).warnings(List.of()).build();
            }
            var outcomes = new LinkedHashMap<PersonId, SharesAtDeath.Outcome>();
            deceased.forEach((person, d) -> outcomes.put(person, d.outcome(getRequired(ways, person))));
            var filed = jointlyFiled(paid, ways, outcomes).response();
            Money joint = householdTax(filed).minus(householdTax(withoutShares));
            // Each one's own may be below nil (a loss), so the parts are signed working figures that add up to the
            // joint tax, written at the cent by the largest remainder (a tie to the larger part, then the first
            // listed).
            var exact = new LinkedHashMap<PersonId, WorkingMoney>();
            deceased.forEach((person, d) -> exact.put(person, joint.proRata(d.finalReturnTax(), alone)));
            var parts = Money.atTheCent(exact);
            var shared = new LinkedHashMap<PersonId, DeceasedDraft>();
            deceased.forEach((person, d) -> shared.put(person, d.shared(getRequired(parts, person))));
            return Jointly.builder().deceased(shared).warnings(filed.warnings()).build();
        }

        /**
         * The joint filing of two deaths in one year, raising each deceased's lost will gifts past the federal tax
         * after their estate's T3 takes its share (when {@code JOINTLY} has no explicit {@code finalReturnElections}
         * entry).
         */
        private FinalReturnsFiled jointlyFiled(
                Map<PersonId, List<Held>> paid,
                Map<PersonId, Way> ways,
                Map<PersonId, SharesAtDeath.Outcome> outcomes) {
            var gains = new LinkedHashMap<PersonId, SharesOnFinalReturn>();
            outcomes.forEach((person, out) -> gains.put(person, SharesOnFinalReturn.of(out)));
            var base = filer.finalReturnsFiled(gains, FinalReturnFiling.JOINTLY);
            if (!filer.gives(FinalReturnFiling.JOINTLY)) {
                var t3Claims = new LinkedHashMap<PersonId, Money>();
                outcomes.forEach((person, out) -> {
                    if (!estateReturns.hasGifts(person)) {
                        return;
                    }
                    Money estateLeft =
                            base.response().carriedForward().estateGifts().getOrDefault(person, Money.ZERO);
                    if (!estateLeft.isPositive()) {
                        return;
                    }
                    var held = getRequired(paid, person);
                    var way = getRequired(ways, person);
                    var t3 = estateReturns
                            .estateReturn(estateReturns.estateReturnRequest(
                                    person,
                                    context.province(person),
                                    dividendsPaid(held, way),
                                    estateGains(out).plus(lossDenied(held, out.capitalLossesTransferred())),
                                    base.response()))
                            .tax();
                    Money lost = t3.donationsCarriedForward();
                    if (lost.isPositive()) {
                        t3Claims.put(person, estateLeft.minus(lost).atLeastZero());
                    }
                });
                if (!t3Claims.isEmpty()) {
                    return filer.finalReturnsFiled(gains, FinalReturnFiling.JOINTLY, t3Claims);
                }
            }
            return base;
        }

        /**
         * The household's returns with every deceased's gain the way taken: the filing the joint tax was shared from
         * (jointly), the way taken's own with one death, filed afresh only where two deaths' own add up to nil or less.
         */
        FinalReturnsFiled withSharesFiled(
                Map<PersonId, List<Held>> paid, Map<PersonId, SharesAtDeath.Deceased> deceased) {
            if (deceased.size() > 1) {
                var ways = new LinkedHashMap<PersonId, Way>();
                var outcomes = new LinkedHashMap<PersonId, SharesAtDeath.Outcome>();
                deceased.forEach((person, d) -> {
                    ways.put(person, d.way());
                    outcomes.put(person, d.outcome(d.way()));
                });
                return jointlyFiled(paid, ways, outcomes);
            }
            var only = deceased.entrySet().iterator().next();
            var person = only.getKey();
            var d = only.getValue();
            var way = d.way();
            var out = d.outcome(way);
            var held = getRequired(paid, person);
            return filedWithEstate(
                            person,
                            SharesOnFinalReturn.of(out),
                            FinalReturnFiling.of(person, way),
                            EstateInputs.builder()
                                    .province(context.province(person))
                                    .dividends(dividendsPaid(held, way))
                                    .estateGains(
                                            estateGains(out).plus(lossDenied(held, out.capitalLossesTransferred())))
                                    .build(),
                            false)
                    .finalReturns();
        }

        TablesUsed tables(PersonalTaxResponse withoutShares) {
            TablesUsed used = asking.tables;
            for (var person : withoutShares.people().values()) {
                used = Optional.ofNullable(person.payroll())
                        .map(PayrollDeductions::tables)
                        .orElse(TablesUsed.NONE)
                        .plus(used)
                        .plus(person.tax().tables());
            }
            return used.plus(rules.tablesUsed());
        }
    }

    /**
     * The ways {@code choosing} take, each their policy.wayOut's on the others' ways ({@code measured} at them): from
     * {@code start}, each estate's choice taken again on the others' until none changes (with one choosing, the first is
     * final; from the second round a way chosen is kept while it ties the best, WayOut.again). Where the choices keep
     * moving one another, the ways are found over every combination of them instead: the first, in the order of Way,
     * that each estate would keep on the others' (docs/model/shares-at-death.md, Conventions).
     */
    static Map<PersonId, Way> chosen(
            List<PersonId> choosing,
            Map<PersonId, Way> start,
            Function<Map<PersonId, Way>, Map<PersonId, Map<Way, SharesAtDeath.Outcome>>> measured,
            SharesAtDeathPolicy.WayOut wayOut) {
        var ways = new LinkedHashMap<>(start);
        Map<PersonId, Map<Way, SharesAtDeath.Outcome>> firstMeasures = Map.of();
        for (int round = 0; round < WAY_ROUNDS; round++) {
            var measures = measured.apply(ways);
            if (round == 0) {
                firstMeasures = measures;
            }
            boolean changed = false;
            for (var person : choosing) {
                var outcomes = getRequired(measures, person);
                var way = round == 0 ? wayOut.choose(outcomes) : wayOut.again(outcomes, getRequired(ways, person));
                changed |= ways.put(person, way) != way;
            }
            if (!changed || choosing.size() == 1) {
                return ways;
            }
        }
        return keptByEach(choosing, start, measured, firstMeasures, wayOut);
    }

    /** The first combination of {@code choosing}'s ways, in the order of Way, that each would keep on the others'. */
    private static Map<PersonId, Way> keptByEach(
            List<PersonId> choosing,
            Map<PersonId, Way> start,
            Function<Map<PersonId, Way>, Map<PersonId, Map<Way, SharesAtDeath.Outcome>>> measured,
            Map<PersonId, Map<Way, SharesAtDeath.Outcome>> firstMeasures,
            SharesAtDeathPolicy.WayOut wayOut) {
        var choices = choosing.stream()
                .map(person -> Arrays.stream(Way.values())
                        .filter(getRequired(firstMeasures, person)::containsKey)
                        .toList())
                .toList();
        int combinations = 1;
        for (var options : choices) {
            combinations *= options.size();
        }
        for (int combination = 0; combination < combinations; combination++) {
            var ways = new LinkedHashMap<>(start);
            int rest = combination;
            for (int i = choosing.size() - 1; i >= 0; i--) {
                var options = choices.get(i);
                ways.put(choosing.get(i), options.get(rest % options.size()));
                rest /= options.size();
            }
            var measures = measured.apply(ways);
            if (choosing.stream().allMatch(person -> {
                var way = getRequired(ways, person);
                return wayOut.again(getRequired(measures, person), way) == way;
            })) {
                return ways;
            }
        }
        throw new InvalidRequestException(List.of(ValidationError.of(
                "holdings",
                "no combination of ways out is one each estate would keep on the others': "
                        + choosing.stream().map(PersonId::value).toList()
                        + "; give the ways out (holdings[].way) to settle it")));
    }

    TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year,
                y -> personalTaxCalculator
                        .tablesUsed(y)
                        .plus(estateIncomeTaxCalculator.tablesUsed(y))
                        .plus(corporateTaxCalculator.tablesUsed(y))
                        .plus(rules.tablesUsed()));
    }
}
