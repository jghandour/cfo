package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.personal.attribution.CorporateAttributionCalculator;
import com.jagsits.financial.personal.attribution.CorporateAttributionRequest;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.trust.TrustSlip;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class HouseholdIncome {

    private static final Money DOLLAR = Money.of(1);
    /** A deduction's cents to the 2^63 a long holds, so the search always settles. */
    private static final int DEDUCTION_SEARCH_LIMIT = 64;

    private final Year year;
    private final List<Taxpayer> people;
    private final Map<PersonId, Dependant> dependantsById;
    private final LifeEvents events;
    private final Collection<HouseholdLedger> ledgers;
    private final BookedFlows booked;
    private final RrspRules rrspRules;
    private final YearSources sources;
    private final DividendLedger dividends;
    private final RrspRoomBook rrsp;
    private final FhsaRoomBook fhsa;
    private final RespBook resp;
    /** s. 74.4(2). */
    private final List<AccountPlan.CorporateAttribution> attributions;

    private final CorporateAttributionCalculator attributionCalculator;

    private final SpousalAttributionCalculator spousalAttributionCalculator;

    private final TradeRecord trades;
    private final DrawdownPolicy policy;
    private final SpousalLoanBook spousalLoans;
    private final HouseholdState state;
    private final Map<SpousalLoanId, Money> loanDeductions = new LinkedHashMap<>();
    /**
     * What each person deducts of what they can (CRA lets them choose; the rest carries forward). Absent: all of it.
     */
    private final Map<PersonId, Money> chosenDeductions = new HashMap<>();
    /**
     * All they read but the RRIF minimums and the attribution history (unchanged until {@link #commit}) moves only with
     * such a flow; a trial replaces only its own sources'.
     */
    private final Map<PersonId, ReturnAmounts> received = new LinkedHashMap<>();

    /** Real estate gains/losses taxed at death on the deceased's final return. */
    private final Map<PersonId, Money> ownersRealEstateGains = new LinkedHashMap<>();

    private int receivedAt = -1;
    private final Map<HouseholdLedger, AccountPart> accounts = new HashMap<>();
    private final Map<HouseholdLedger, Integer> accountsAt = new HashMap<>();
    private final Map<SpousalAttributionRequest, SpousalAttributionResponse> spousalAttributionCache = new HashMap<>();
    private final Map<CorporationId, DividendSplit> paidBy = new HashMap<>();
    private int paidByAt = -1;
    /**
     * Asked for again and again between bookings (the RRSP deduction's bisection, the settlement's rounds); as of the
     * flow count, none before the first ask.
     */
    private Incomes asBooked = Incomes.NONE;

    private int asBookedAt = -1;

    /**
     * Chooses each person's RRSP deduction from the year's income as booked: all they can deduct while a dollar of it
     * still lowers the household's tax, else the least that brings the tax to its lowest (found by bisection, a whole
     * cent, as line 20800 writes it); the rest carries forward to a year it saves tax. In a year the drawdown holds it
     * to a floor, no more than brings their taxable income down to it, to the cent. A final return deducts all it can:
     * nothing carries past death (and the gains deemed at death come after).
     */
    void chooseRrspDeductions(YearEndTax tax) {
        chosenDeductions.clear();
        chooseDependantRrspDeductions(tax);
        boolean hasAip = resp.hasAipIn(year);
        for (var person : people) {
            var id = person.getId();
            Money most = rrsp.deductible(id);
            if (!most.isPositive() || events.diesIn(id, year)) {
                if (hasAip) {
                    resp.reconcileAipTax(year, id, most);
                }
                continue;
            }
            var floor = policy.findDeductionFloor(person, year, events);
            if (floor.isPresent()) {
                most = downTo(id, most, floor.get(), tax);
                chosenDeductions.put(id, most);
                if (!most.isPositive()) {
                    if (hasAip) {
                        resp.reconcileAipTax(year, id, Money.ZERO);
                    }
                    continue;
                }
            }
            if (hasAip) {
                resp.reconcileAipTax(year, id, most);
            }
            Money lowest = tax.total(year, of(TrialWithdrawals.NONE).byPerson());
            Money belowMost = most.minus(DOLLAR).atLeastZero();
            chosenDeductions.put(id, belowMost);
            if (hasAip) {
                resp.reconcileAipTax(year, id, belowMost);
            }
            if (tax.total(year, of(TrialWithdrawals.NONE).byPerson())
                    .minus(lowest)
                    .isPositive()) {
                chosenDeductions.put(id, most);
                if (hasAip) {
                    resp.reconcileAipTax(year, id, most);
                }
                continue;
            }
            chosenDeductions.put(id, Money.ZERO);
            if (hasAip) {
                resp.reconcileAipTax(year, id, Money.ZERO);
            }
            if (!tax.total(year, of(TrialWithdrawals.NONE).byPerson())
                    .minus(lowest)
                    .isPositive()) {
                continue;
            }
            // Nil leaves more tax and the most none: the least whole cent from a cent up that leaves none.
            Money chosen = Threshold.least(
                            Money.CENT,
                            most,
                            deduction -> {
                                chosenDeductions.put(id, deduction);
                                if (hasAip) {
                                    resp.reconcileAipTax(year, id, deduction);
                                }
                                return !tax.total(
                                                year, of(TrialWithdrawals.NONE).byPerson())
                                        .minus(lowest)
                                        .isPositive();
                            },
                            DEDUCTION_SEARCH_LIMIT)
                    .value();
            chosenDeductions.put(id, chosen);
            if (hasAip) {
                resp.reconcileAipTax(year, id, chosen);
            }
        }
    }

    /**
     * Caps each dependant's RRSP deduction to the least whole cent that leaves their tax payable at its lowest, so
     * unused contributions carry forward (ITA s. 146(5)) instead of being wasted when tax is already zero. A final
     * return deducts all it can.
     */
    private void chooseDependantRrspDeductions(YearEndTax tax) {
        if (dependantsById.isEmpty()) {
            return;
        }
        List<PersonId> candidates = null;
        for (var entry : dependantsById.entrySet()) {
            var id = entry.getKey();
            var dep = entry.getValue();
            if (!rrsp.deductible(id).isPositive()
                    || !dep.isAliveIn(year)
                    || dep.ageIn(year) < 0
                    || dep.findLastYear().filter(year::equals).isPresent()) {
                continue;
            }
            if (candidates == null) {
                candidates = new ArrayList<>();
            }
            candidates.add(id);
        }
        if (candidates == null) {
            return;
        }
        candidates.forEach(chosenDeductions::remove);
        var base = dependantBookedIncome();
        tax.setDependantBookedIncome(year, base);
        var lowestByPerson = tax.dependantTaxes(year);
        var chosenMap = new LinkedHashMap<>(base);
        for (var id : candidates) {
            Money most = rrsp.deductible(id);
            var baseEntry = base.getOrDefault(id, DependantBookedIncome.NONE);
            Function<Money, Money> trialPayable = deduction -> {
                var trial = new LinkedHashMap<>(base);
                var updated = baseEntry.toBuilder()
                        .accountIncome(baseEntry.accountIncome().withRrspDeduction(deduction))
                        .build();
                if (updated.isEmpty()) {
                    trial.remove(id);
                } else {
                    trial.put(id, updated);
                }
                tax.setDependantBookedIncome(year, trial);
                var depTax = tax.dependantTaxes(year).get(id);
                return depTax == null ? Money.ZERO : depTax.totalPayable();
            };
            var atMost = lowestByPerson.get(id);
            Money lowest = atMost == null ? Money.ZERO : atMost.totalPayable();
            Money chosen;
            if (lowest.isZero()) {
                if (!trialPayable.apply(Money.ZERO).isPositive()) {
                    chosen = Money.ZERO;
                } else if (trialPayable.apply(most.minus(DOLLAR).atLeastZero()).isPositive()) {
                    chosen = most;
                } else {
                    chosen = Threshold.least(
                                    Money.CENT,
                                    most,
                                    deduction -> !trialPayable.apply(deduction).isPositive(),
                                    DEDUCTION_SEARCH_LIMIT)
                            .value();
                }
            } else if (trialPayable
                    .apply(most.minus(DOLLAR).atLeastZero())
                    .minus(lowest)
                    .isPositive()) {
                chosen = most;
            } else if (!trialPayable.apply(Money.ZERO).minus(lowest).isPositive()) {
                chosen = Money.ZERO;
            } else {
                chosen = Threshold.least(
                                Money.CENT,
                                most,
                                deduction -> !trialPayable
                                        .apply(deduction)
                                        .minus(lowest)
                                        .isPositive(),
                                DEDUCTION_SEARCH_LIMIT)
                        .value();
            }
            chosenDeductions.put(id, chosen);
            var updated = baseEntry.toBuilder()
                    .accountIncome(baseEntry.accountIncome().withRrspDeduction(chosen))
                    .build();
            if (updated.isEmpty()) {
                chosenMap.remove(id);
            } else {
                chosenMap.put(id, updated);
            }
        }
        tax.setDependantBookedIncome(year, chosenMap);
    }

    /**
     * Corporate dividends (scheduled, closing, pool, and funding draws), closing capital gains, and non-attributed
     * account income booked for dependants in {@link #year}.
     */
    Map<PersonId, DependantBookedIncome> dependantBookedIncome() {
        if (dependantsById.isEmpty()) {
            return Map.of();
        }
        var paidByPerson = new LinkedHashMap<PersonId, List<DependantBookedIncome.DividendPaid>>();
        var gainsByPerson = new LinkedHashMap<PersonId, Money>();
        for (var flow : booked.incomes()) {
            if (!dependantsById.containsKey(flow.personId()) || flow.origin() == FlowOrigin.STRATEGY) {
                continue;
            }
            var payer = flow.findPayerId();
            var type = flow.character().findDividendType();
            if (payer.isPresent() && type.isPresent() && flow.gross().isPositive()) {
                paidByPerson
                        .computeIfAbsent(flow.personId(), _ -> new ArrayList<>())
                        .add(DependantBookedIncome.DividendPaid.builder()
                                .payerId(payer.get())
                                .date(flow.date())
                                .dividends(Dividends.of(type.get(), flow.gross()))
                                .build());
            }
        }
        for (var source : state.plan.corporations()) {
            var split = dividends.split(source);
            for (var part : split.toOthers()) {
                part.holderId().findPerson().filter(dependantsById::containsKey).ifPresent(depId -> {
                    if (part.dividends().total().isPositive()) {
                        paidByPerson
                                .computeIfAbsent(depId, _ -> new ArrayList<>())
                                .add(DependantBookedIncome.DividendPaid.builder()
                                        .payerId(source.corporationId())
                                        .date(part.date())
                                        .dividends(part.dividends())
                                        .build());
                    }
                });
            }
        }
        for (var flow : booked.flows()) {
            if (flow instanceof HouseholdFlow.DeemedIncome deemed
                    && deemed.character() == TaxCharacter.CAPITAL_GAIN
                    && dependantsById.containsKey(deemed.personId())
                    && !deemed.amount().isZero()) {
                gainsByPerson.merge(deemed.personId(), deemed.amount(), Money::plus);
            }
        }
        var accountIncomes = dependantAccountIncome();
        if (paidByPerson.isEmpty() && gainsByPerson.isEmpty() && accountIncomes.isEmpty()) {
            return Map.of();
        }
        var result = new LinkedHashMap<PersonId, DependantBookedIncome>();
        for (var depId : dependantsById.keySet()) {
            var divs = paidByPerson.getOrDefault(depId, List.of());
            Money gain = gainsByPerson.getOrDefault(depId, Money.ZERO);
            var accountIncome = accountIncomes.getOrDefault(depId, ReturnAmounts.NONE);
            if (!divs.isEmpty() || !gain.isZero() || !accountIncome.equals(ReturnAmounts.NONE)) {
                result.put(
                        depId,
                        DependantBookedIncome.builder()
                                .dividends(divs)
                                .sharesGainOrLoss(gain)
                                .accountIncome(accountIncome)
                                .build());
            }
        }
        return result;
    }

    private Money downTo(PersonId id, Money most, Money floor, YearEndTax tax) {
        Predicate<Money> reaches = deduction -> {
            chosenDeductions.put(id, deduction);
            return !getRequired(
                            tax.taxableIncomes(year, of(TrialWithdrawals.NONE).byPerson()), id)
                    .isGreaterThan(floor);
        };
        if (reaches.test(Money.ZERO)) {
            return Money.ZERO;
        }
        if (!reaches.test(most)) {
            return most;
        }
        // Nil fails and the most holds: the least whole cent from a cent up that holds.
        return Threshold.least(Money.CENT, most, reaches, DEDUCTION_SEARCH_LIMIT)
                .value();
    }

    /**
     * Plus a trial's withdrawals; nothing is changed. A spousal RRSP's is attributed to its contributor; then the
     * interest the corporate attribution rule deems and the RRSP deduction.
     */
    Incomes of(TrialWithdrawals trial) {
        var incomes = trial.takes().isEmpty() ? asBooked() : beforeDeductions(trial);
        var income = new LinkedHashMap<>(incomes.byPerson());
        income.replaceAll((personId, inc) -> withRespAip(
                withRepaymentPlanIncome(
                        inc.withRrspDeduction(chosenDeductions
                                        .getOrDefault(personId, rrsp.deductible(personId))
                                        .min(rrsp.deductible(personId)))
                                .withFhsaDeduction(fhsa.deductible(personId)),
                        rrsp.repaymentPlanIncome(personId)),
                resp.aipIncome(year, personId),
                resp.aipAdditionalTax(year, personId)));
        return incomes.toBuilder().byPerson(income).build();
    }

    private static ReturnAmounts withRespAip(ReturnAmounts income, Money aipIncome, Money aipAdditionalTax) {
        if (!aipIncome.isPositive() && !aipAdditionalTax.isPositive()) {
            return income;
        }
        return income.withLines(income.lines().toBuilder()
                        .otherIncome(income.lines().otherIncome().plus(aipIncome))
                        .build())
                .withRespAipAdditionalTax(income.respAipAdditionalTax().plus(aipAdditionalTax));
    }

    /** The HBP's and the LLP's inclusions on line 12900, as the RRSP calculator states them. */
    private static ReturnAmounts withRepaymentPlanIncome(ReturnAmounts income, Money included) {
        if (!included.isPositive()) {
            return income;
        }
        return income.withLines(income.lines().toBuilder()
                .rrspIncome(income.lines().rrspIncome().plus(included))
                .build());
    }

    /**
     * The year's returns as filed: as booked, each person's Schedule 3 lines for shares and units and for bonds the
     * capital property calculator's (its owner's), moved by what s. 74.2 attributes to the spouse who funded them, as
     * the spousal attribution calculator gives it (docs/model/spousal-attribution.md). The year's searches before it
     * read the booked lines, which the calculator's equal (docs/model/projection.md).
     */
    Incomes filed() {
        var incomes = of(TrialWithdrawals.NONE);
        if (filedAt != booked.flows().size()) {
            filedLines = filedLines();
            filedAt = booked.flows().size();
        }
        if (filedLines.isEmpty()) {
            return incomes;
        }
        var people = new LinkedHashSet<>(incomes.byPerson().keySet());
        people.addAll(filedLines.keySet());
        var byPerson = new LinkedHashMap<PersonId, ReturnAmounts>();
        for (var id : people) {
            var as = getRequired(incomes.byPerson(), id);
            var filedOf = filedLines.get(id);
            assert filedOf == null || agrees(as.lines(), filedOf)
                    : year + " " + id + ": booked " + as.lines().sharesGainOrLoss() + ", "
                            + as.lines().bondsGainOrLoss() + "; the calculator's " + filedOf.sharesGainOrLoss()
                            + ", " + filedOf.bondsGainOrLoss();
            byPerson.put(
                    id,
                    filedOf == null
                            ? as
                            : as.withLines(as.lines().toBuilder()
                                    .sharesGainOrLoss(filedOf.sharesGainOrLoss())
                                    .bondsGainOrLoss(filedOf.bondsGainOrLoss())
                                    .build()));
        }
        return incomes.toBuilder().byPerson(byPerson).build();
    }

    /**
     * Each person's shares' and bonds' lines as filed: the calculator's Schedule 3 (its owner's), with what s. 74.2
     * moved, each account's lines as attributed less as its owners hold it; none where nothing was sold.
     */
    private Map<PersonId, T1Income> filedLines() {
        var schedule3 = booked.schedule3();
        var moved = new LinkedHashMap<PersonId, T1Income>();
        for (var ledger : ledgers) {
            // Only an account a spouse funded (s. 74.2) or a revocable in-trust account (s. 75(2)) moves gains.
            if (dependantsById.containsKey(ledger.ownerId())
                    && !ledger.account().isRevocable()) {
                continue;
            }
            if (ledger.findFunders()
                    .filter(f -> !f.isOwn() || ledger.account().findCoOwnerId().isPresent())
                    .isEmpty()) {
                continue;
            }
            var attributed = getRequired(accounts, ledger).byPerson();
            attributing = false;
            var owned = accountPart(ledger, Money.ZERO).byPerson();
            attributing = true;
            attributed.forEach((id, amounts) -> {
                if (!dependantsById.containsKey(id)) {
                    moved.merge(id, gainLines(amounts.lines(), false), T1Income::plus);
                }
            });
            owned.forEach((id, amounts) -> {
                if (!dependantsById.containsKey(id)) {
                    moved.merge(id, gainLines(amounts.lines(), true), T1Income::plus);
                }
            });
        }
        var taxpayerSchedule3 = schedule3.stream()
                .filter(s -> !dependantsById.containsKey(s.personId()))
                .toList();
        if (taxpayerSchedule3.isEmpty()
                && moved.values().stream()
                        .allMatch(l -> l.sharesGainOrLoss().compareTo(Money.ZERO) == 0
                                && l.bondsGainOrLoss().compareTo(Money.ZERO) == 0)) {
            return Map.of();
        }
        var lines = new LinkedHashMap<>(moved);
        taxpayerSchedule3.forEach(s -> lines.merge(
                s.personId(),
                T1Income.builder()
                        .sharesGainOrLoss(s.sharesGainOrLoss())
                        .bondsGainOrLoss(s.bondsGainOrLoss())
                        .build(),
                T1Income::plus));
        // A gain no account of theirs made, one s. 75(2) or s. 74.2 deems theirs, is on their Schedule 3 as booked.
        booked.flows().stream()
                .filter(f -> f instanceof HouseholdFlow.DeemedIncome d
                        && d.character() == TaxCharacter.CAPITAL_GAIN
                        && people.stream().anyMatch(p -> p.getId().equals(d.personId())))
                .map(f -> (HouseholdFlow.DeemedIncome) f)
                .forEach(d -> lines.merge(
                        d.personId(),
                        T1Income.builder().sharesGainOrLoss(d.amount()).build(),
                        T1Income::plus));
        return lines;
    }

    /**
     * The booked lines the year's searches read are the calculator's, within a dollar (its dispositions are in cents):
     * so the searches' figures are the filed return's (docs/model/projection.md). Asserted at every filing the tests
     * project.
     */
    private static boolean agrees(T1Income booked, T1Income filed) {
        Money shares = booked.sharesGainOrLoss().minus(filed.sharesGainOrLoss()).abs();
        Money bonds = booked.bondsGainOrLoss().minus(filed.bondsGainOrLoss()).abs();
        return shares.compareTo(AGREES) <= 0 && bonds.compareTo(AGREES) <= 0;
    }

    private static final Money AGREES = Money.of(1);

    private CorporateSource corporation(CorporationId corporationId) {
        return sources.corporations().stream()
                .map(DividendSource::corporation)
                .filter(c -> c.corporationId().equals(corporationId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No source for " + corporationId));
    }

    /**
     * A taxable dividend received on a private corporation's shares by someone not free of TOSI: their split income
     * (s. 120.4(1) "split income" (a)(i)); a capital dividend isn't taxable.
     */
    private static SplitDividends splitOf(Dividends paid) {
        return SplitDividends.of(paid.eligible(), paid.nonEligible(), Money.ZERO);
    }

    private static ReturnAmounts dividendLines(Dividends paid) {
        return ReturnAmounts.NONE.withLines(T1Income.builder()
                .eligibleDividends(paid.eligible())
                .nonEligibleDividends(paid.nonEligible())
                .build());
    }

    private static T1Income gainLines(T1Income lines, boolean negate) {
        return T1Income.builder()
                .sharesGainOrLoss(negate ? lines.sharesGainOrLoss().negate() : lines.sharesGainOrLoss())
                .bondsGainOrLoss(negate ? lines.bondsGainOrLoss().negate() : lines.bondsGainOrLoss())
                .build();
    }

    private boolean attributing = true;
    private Map<PersonId, T1Income> filedLines = Map.of();
    private int filedAt = -1;

    /**
     * What the corporations' funding dividends add to each person's return as booked (their dividends and split
     * income, and the interest the corporate attribution rule deems on them): what a retype of them moves.
     */
    Map<PersonId, ReturnAmounts> corporateIncome() {
        refreshPaidBy();
        var income = new LinkedHashMap<PersonId, ReturnAmounts>();
        addCorporateIncome(TrialWithdrawals.NONE, income);
        return income;
    }

    /**
     * Adds the corporations' funding dividends to each person's income, a trial's take among them, and the interest the
     * corporate attribution rule deems on them; returns that interest.
     */
    private Map<PersonId, Money> addCorporateIncome(TrialWithdrawals trial, Map<PersonId, ReturnAmounts> income) {
        var paid = new HashMap<CorporationId, DividendSplit>();
        for (var source : sources.corporations()) {
            var corporation = source.corporation();
            var split = trial.findTake(source)
                    .map(take -> this.dividends.splitWith(corporation, take.personId(), take.amount(), take.date()))
                    .orElseGet(() -> getRequired(paidBy, corporation.corporationId()));
            var dividends = split.received();
            split.shareGains().forEach((personId, gain) -> {
                if (!gain.isZero()) {
                    income.merge(
                            personId,
                            ReturnAmounts.NONE.withLines(
                                    T1Income.builder().sharesGainOrLoss(gain).build()),
                            ReturnAmounts::plus);
                }
            });
            // A trial's trust payouts, designated with what's booked on each slip as its T3 designates the year's.
            split.throughTrustsWith()
                    .forEach((trustId, byPerson) -> byPerson.forEach((personId, bySlip) -> income.merge(
                            personId,
                            booked.income().withTrustPayouts(personId, PayerId.of(trustId.value()), bySlip),
                            ReturnAmounts::plus)));
            var payerId = PayerId.of(corporation.corporationId().value());
            var splitDividends = split.splitReceived();
            // A taxpayer holder not free of TOSI on the payment date is paid with the class (FundingTiers.tiers):
            // their split income.
            dividends.forEach((personId, paidTo) -> {
                var splitTo = splitDividends.get(personId);
                var lines = dividendLines(paidTo).onT5From(payerId);
                income.merge(
                        personId,
                        splitTo == null ? lines : lines.withSplitIncome(splitOf(splitTo)),
                        ReturnAmounts::plus);
            });
            if (!dividends.isEmpty()
                    || !split.toOthers().isEmpty()
                    || !split.capitalReturned().isEmpty()) {
                paid.put(corporation.corporationId(), split);
            }
        }
        var deemedInterest = deemedInterest(paid);
        deemedInterest.forEach((personId, amount) -> income.merge(
                personId,
                ReturnAmounts.NONE.withLines(
                        T1Income.builder().interestAndInvestmentIncome(amount).build()),
                ReturnAmounts::plus));
        return deemedInterest;
    }

    /**
     * The corporations' dividends were retyped once the year was booked and filed (DividendLedger.retype): {@link
     * #corporateIncome} reads them again; the year's returns as booked stay as they were filed.
     */
    void dividendsRetyped() {
        paidByAt = -1;
    }

    Map<PersonId, ReturnAmounts> soFar() {
        return asBooked().byPerson();
    }

    /**
     * Each dependant's non-attributed investment income, capital gains, registered withdrawals, and RRSP/FHSA
     * deductions from their own accounts in {@link #year}.
     */
    Map<PersonId, ReturnAmounts> dependantAccountIncome() {
        if (dependantsById.isEmpty()) {
            return Map.of();
        }
        refreshParts();
        var byDependant = new LinkedHashMap<PersonId, ReturnAmounts>();
        for (var ledger : ledgers) {
            getRequired(accounts, ledger).byPerson().forEach((personId, amounts) -> {
                if (dependantsById.containsKey(personId)) {
                    byDependant.merge(personId, amounts, ReturnAmounts::plus);
                }
            });
        }
        for (var depId : dependantsById.keySet()) {
            Money maxRrsp = rrsp.deductible(depId);
            Money rrspDed = chosenDeductions.getOrDefault(depId, maxRrsp).min(maxRrsp);
            Money fhsaDed = fhsa.deductible(depId);
            if (!rrspDed.isZero() || !fhsaDed.isZero()) {
                var current = byDependant.getOrDefault(depId, ReturnAmounts.NONE);
                byDependant.put(depId, current.withRrspDeduction(rrspDed).withFhsaDeduction(fhsaDed));
            }
        }
        return byDependant;
    }

    private Incomes asBooked() {
        if (asBookedAt != booked.flows().size()) {
            refreshParts();
            asBooked = beforeDeductions(TrialWithdrawals.NONE);
            asBookedAt = booked.flows().size();
        }
        return asBooked;
    }

    private Incomes beforeDeductions(TrialWithdrawals trial) {
        var income = new LinkedHashMap<>(received);
        boolean spousalTake = false;
        for (var ledger : ledgers) {
            var take = trial.findTake(sources.source(ledger));
            var part = take.map(t -> accountPart(ledger, t.amount())).orElseGet(() -> getRequired(accounts, ledger));
            part.byPerson().forEach((personId, amounts) -> {
                if (!dependantsById.containsKey(personId)) {
                    income.merge(personId, amounts, ReturnAmounts::plus);
                }
            });
            spousalTake |= take.isPresent() && !ledger.spousalTo().isEmpty();
        }
        // A trial's take from no spousal plan leaves what's attributed as booked.
        var attribution = trial.takes().isEmpty() || spousalTake
                ? attribution(trial)
                : asBooked().attribution();
        attribution
                .byLedger()
                .forEach((ledger, byContributor) -> byContributor.forEach((contributor, amount) -> {
                    var character = ledger.withdrawalCharacter();
                    income.merge(
                            contributor,
                            AccountIncome.of(TaxableAmounts.of(character, amount), Rate.ONE),
                            ReturnAmounts::plus);
                    income.merge(
                            ledger.ownerId(),
                            AccountIncome.of(TaxableAmounts.of(character, amount.negate()), Rate.ONE),
                            ReturnAmounts::plus);
                }));
        ownersRealEstateGains.forEach((personId, realEstate) -> income.merge(
                personId,
                ReturnAmounts.NONE.withLines(
                        T1Income.builder().realEstateGainOrLoss(realEstate).build()),
                ReturnAmounts::plus));
        var deemedInterest = addCorporateIncome(trial, income);
        return Incomes.builder()
                .byPerson(income)
                .attribution(attribution)
                .deemedInterest(deemedInterest)
                .build();
    }

    /**
     * What the RRSP calculator attributes of the spousal plans' payments this year, with a trial's takes: one request a
     * pair of the annuitant and a spouse who paid premiums into their plans (s. 146(8.3) pools that pair's plans), the
     * withdrawals from each spousal RRSP and each spousal RRIF's payments with its minimum amount, each spousal on its
     * day where the plan then is one of that spouse's and they're then spouses (a plan becomes one by a transfer), the
     * premiums of the window less what was attributed of them before. None in a year after the contributor's death.
     * The balance at the annuitant's death isn't a withdrawal here.
     */
    private Attribution attribution(TrialWithdrawals trial) {
        var byLedger = new LinkedHashMap<HouseholdLedger, Map<PersonId, Money>>();
        var consumed = new LinkedHashMap<Spousal, Map<Year, Money>>();
        for (var person : people) {
            var annuitant = person.getId();
            var contributors = new LinkedHashSet<PersonId>();
            ledgers.stream()
                    .filter(l -> l.ownerId().equals(annuitant))
                    .forEach(l -> contributors.addAll(l.spousalTo()));
            for (var contributor : contributors) {
                var together = spousePeriods(events, year, annuitant, contributor);
                if (together.isEmpty()
                        || Year.from(events.getDeath(contributor)).isBefore(year)) {
                    continue;
                }
                var spousal = Spousal.builder()
                        .annuitant(annuitant)
                        .contributor(contributor)
                        .build();
                var asked = new SpousalYear(contributor);
                for (var ledger : ledgers) {
                    if (ledger.ownerId().equals(annuitant) && ledger.spousalTo().contains(contributor)) {
                        var take = trial.findTake(sources.source(ledger));
                        asked.add(
                                ledger,
                                booked.withdrawalsFrom(ledger.account().getId()),
                                take.map(TrialWithdrawals.Take::amount).orElse(Money.ZERO),
                                take.map(TrialWithdrawals.Take::date).orElse(LocalDate.MIN));
                    }
                }
                if (!asked.anySpousal()) {
                    continue;
                }
                var premiums = premiums(spousal);
                var plans = RrspRequest.SpousalPlans.builder()
                        .premiums(premiums)
                        .contributorDiesInYear(events.diesIn(contributor, year))
                        .separateAndApartPeriods(separateAndApart(year, together));
                plans.nonResidentPeriods(nonResident(List.of(person.getId(), contributor)));
                var response = rrsp.compute(asked.request(person, year, plans.build()));
                asked.attributed(response).forEach((ledger, amount) -> {
                    if (amount.isPositive()) {
                        byLedger.computeIfAbsent(ledger, _ -> new LinkedHashMap<>())
                                .put(contributor, amount);
                    }
                });
                var used = new LinkedHashMap<Year, Money>();
                premiums.forEach((y, amount) -> {
                    Money take = amount.minus(response.spousalPremiumsLeft().getOrDefault(y, Money.ZERO));
                    if (take.isPositive()) {
                        used.put(y, take);
                    }
                });
                if (!used.isEmpty()) {
                    consumed.put(spousal, used);
                }
            }
        }
        return Attribution.builder().byLedger(byLedger).consumed(consumed).build();
    }

    private List<DatePeriod> nonResident(List<PersonId> ids) {
        return nonResident(year, people, ids);
    }

    /** The times in the year any of them is a non-resident. */
    static List<DatePeriod> nonResident(Year year, List<Taxpayer> people, List<PersonId> ids) {
        return people.stream()
                .filter(p -> ids.contains(p.getId()))
                .flatMap(p -> ResidenceInCanada.of(p).nonResidentPeriodsIn(year).stream())
                .toList();
    }

    /**
     * Where the law cuts the year for spousal attribution (docs/model/spousal-attribution.md), each piece's last day in
     * order, the last December 31: a death (the attribution period ends with it), an absence from Canada (only while
     * resident), a union, a separation or a divorce.
     */
    static List<LocalDate> attributionEnds(Year year, List<Taxpayer> people, LifeEvents events) {
        var starts = new ArrayList<LocalDate>();
        var ids = people.stream().map(Taxpayer::getId).toList();
        for (var id : ids) {
            LocalDate death = events.getDeath(id);
            if (Year.from(death).equals(year)) {
                starts.add(death.plusDays(1));
            }
        }
        for (var abroad : nonResident(year, people, ids)) {
            starts.add(abroad.getFrom());
            starts.add(abroad.getTo());
        }
        for (var union : events.unions()) {
            starts.add(union.date());
            events.findSeparation(union).ifPresent(starts::add);
            events.findDivorce(union).ifPresent(starts::add);
        }
        var ends = new TreeSet<LocalDate>();
        starts.stream()
                .filter(start -> Year.from(start).equals(year) && start.isAfter(year.atDay(1)))
                .forEach(start -> ends.add(start.minusDays(1)));
        ends.add(year.atMonth(12).atEndOfMonth());
        return List.copyOf(ends);
    }

    /**
     * The times in the year they're spouses not living apart (s. 146(8.3): "the taxpayer's spouse ... at that time"):
     * each of their unions from its date (or the year's start) to its separation or divorce (or the year's end), in
     * date order; empty when no union reaches into the year.
     */
    static List<DatePeriod> spousePeriods(LifeEvents events, Year year, PersonId annuitant, PersonId contributor) {
        LocalDate start = year.atDay(1);
        LocalDate next = year.plusYears(1).atDay(1);
        var periods = new ArrayList<DatePeriod>();
        for (var union : events.unions()) {
            if (!Set.of(union.first(), union.second()).equals(Set.of(annuitant, contributor))) {
                continue;
            }
            LocalDate from = union.date().isBefore(start) ? start : union.date();
            LocalDate to = Stream.of(events.findSeparation(union), events.findDivorce(union), Optional.of(next))
                    .flatMap(Optional::stream)
                    .min(naturalOrder())
                    .orElseThrow();
            if (to.isAfter(from)) {
                periods.add(DatePeriod.builder().from(from).to(to).build());
            }
        }
        periods.sort(comparing(DatePeriod::getFrom));
        return periods;
    }

    /** The year's times outside those they're spouses not living apart: the request's separate and apart periods. */
    static List<DatePeriod> separateAndApart(Year year, List<DatePeriod> together) {
        var apart = new ArrayList<DatePeriod>();
        LocalDate from = year.atDay(1);
        for (var period : together) {
            if (period.getFrom().isAfter(from)) {
                apart.add(DatePeriod.builder().from(from).to(period.getFrom()).build());
            }
            if (period.getTo().isAfter(from)) {
                from = period.getTo();
            }
        }
        LocalDate next = year.plusYears(1).atDay(1);
        if (from.isBefore(next)) {
            apart.add(DatePeriod.builder().from(from).to(next).build());
        }
        return apart;
    }

    /**
     * By year of the window (this year and the ones before it), the contributor's premiums to the annuitant's plans
     * they paid into, less what was attributed of them in earlier years (s. 146(8.6)(a), 146.3(5.4)(a)).
     */
    private Map<Year, Money> premiums(Spousal spousal) {
        var premiums = new LinkedHashMap<Year, Money>();
        for (Year y : rrspRules.spousalPremiumYears(year)) {
            Money made = Money.ZERO;
            Money before = Money.ZERO;
            for (var plan : ledgers) {
                if (spousal.holds(plan)) {
                    made = made.plus(plan.contributionsByYear().getOrDefault(y, Money.ZERO))
                            .plus(y.equals(year) ? plan.contributions() : Money.ZERO);
                    before = before.plus(plan.attributedByYear().getOrDefault(y, Money.ZERO));
                }
            }
            Money left = made.minus(before);
            if (left.isPositive()) {
                premiums.put(y, left);
            }
        }
        return premiums;
    }

    private void refreshParts() {
        if (receivedAt != booked.receivedChanges()) {
            var yearIncome = booked.income();
            received.clear();
            ownersRealEstateGains.clear();
            people.forEach(p -> {
                var id = p.getId();
                received.put(
                        id,
                        ReturnAmounts.NONE.toBuilder()
                                .carryingCharges(booked.debtCarryingCharges(id))
                                .lines(T1Income.builder()
                                        .employmentIncome(yearIncome.employment(id))
                                        .rentalIncome(booked.ownersRentalIncome(id))
                                        .interestAndInvestmentIncome(yearIncome.get(id, TaxCharacter.INTEREST))
                                        .oasPension(yearIncome.oas(id))
                                        .cppBenefits(yearIncome.cpp(id))
                                        .pensionIncome(yearIncome.usSocialSecurity(id))
                                        .otherIncome(yearIncome.benefits(id).plus(yearIncome.otherIncome(id)))
                                        .netFederalSupplements(yearIncome.get(id, TaxCharacter.NET_FEDERAL_SUPPLEMENTS))
                                        .eligibleDividends(yearIncome.eligibleDividends(id))
                                        .nonEligibleDividends(yearIncome.nonEligibleDividends(id))
                                        .trustCapitalGains(yearIncome.get(id, TaxCharacter.TRUST_CAPITAL_GAIN))
                                        // A gain no account of theirs made: one s. 75(2) deems theirs (DeemedIncome).
                                        .sharesGainOrLoss(yearIncome.get(id, TaxCharacter.CAPITAL_GAIN))
                                        .build())
                                .baseCppContributions(yearIncome.deducted(id, TaxCharacter.CPP_CONTRIBUTION))
                                .enhancedCppContributions(
                                        yearIncome.deducted(id, TaxCharacter.CPP_ENHANCED_CONTRIBUTION))
                                .eiPremiums(yearIncome.deducted(id, TaxCharacter.EI_PREMIUM))
                                .shareholderLoanRepaid(yearIncome.get(id, TaxCharacter.SHAREHOLDER_LOAN_REPAID))
                                .cppDisabilityBenefits(yearIncome.get(id, TaxCharacter.CPP_DISABILITY))
                                .usSocialSecurityBenefits(yearIncome.usSocialSecurity(id))
                                .t5Slips(yearIncome.t5Slips(id))
                                .t3Slips(yearIncome.t3Slips(id))
                                .splitIncome(yearIncome.splitNotDesignated(id))
                                .build());
                // Real estate gains/losses at death are not part of an account's earnings.
                Money realEstate = booked.ownersRealEstateGains(id);
                if (!realEstate.isZero()) {
                    ownersRealEstateGains.put(id, realEstate);
                }
            });
            receivedAt = booked.receivedChanges();
        }
        for (var ledger : ledgers) {
            int changes = booked.changes(ledger.account().getId())
                    + ledger.findFunders().map(Funders::version).orElse(0)
                    + spousalLoans.version(ledger.account().getId());
            if (!accounts.containsKey(ledger) || getRequired(accountsAt, ledger) != changes) {
                accounts.put(ledger, accountPart(ledger, Money.ZERO));
                accountsAt.put(ledger, changes);
            }
        }
        refreshPaidBy();
    }

    private void refreshPaidBy() {
        if (paidByAt != booked.dividendChanges()) {
            sources.corporations()
                    .forEach(source ->
                            paidBy.put(source.corporation().corporationId(), dividends.split(source.corporation())));
            paidByAt = booked.dividendChanges();
        }
    }

    /** A spousal plan's before what's attributed of them (the household's attribution). */
    private AccountPart accountPart(HouseholdLedger ledger, Money take) {
        var account = ledger.account();
        var character = ledger.withdrawalCharacter();
        var withdrawals = booked.withdrawals(account.getId());
        if (take.isPositive()) {
            withdrawals = withdrawals.plus(character, take);
        }
        var taxable = booked.earnings().earned(account.getId()).plus(withdrawals);
        var byPerson = new LinkedHashMap<PersonId, ReturnAmounts>();
        if (!ledger.spousalTo().isEmpty()) {
            Money withdrawn = withdrawals.get(character);
            // The balance at the annuitant's death is theirs, not attributed: within withdrawn when it's the same
            // character (an RRSP's), apart when it isn't (a RRIF's).
            Money atDeath = withdrawals.get(character.atDeath());
            taxable = TaxableAmounts.of(character, withdrawn);
            if (character.atDeath() != character) {
                taxable = taxable.plus(character.atDeath(), atDeath);
            }
        }
        var superficial = booked.superficialLosses(account.getId());
        taxable = taxable.plus(TaxCharacter.INVESTMENT_EXPENSE, booked.carryingCharges(account.getId()));
        // Paid at the owner's death to a beneficiary (surviving spouse, financially dependent child, or FHSA
        // beneficiary) as theirs (s. 146(8.9), 146.3(6.1), 146.6(14)).
        var beneficiary = booked.findPaidToSpouse(account.getId());
        if (beneficiary.isPresent()) {
            Money refund = booked.taxedAtDeath(account.getId());
            taxable = taxable.plus(character.atDeath(), refund.negate());
            boolean isDependant = dependantsById.containsKey(beneficiary.get());
            ReturnAmounts beneficiaryIncome;
            if (booked.paidAsDesignatedBenefit(account.getId())) {
                // Spouse: qualified pension income on line 11500 (s. 118(7)(b)); child: line 13000 other income.
                beneficiaryIncome = isDependant
                        ? AccountIncome.of(TaxableAmounts.of(TaxCharacter.RRIF_AT_DEATH, refund), Rate.ONE)
                        : ReturnAmounts.NONE.toBuilder()
                                .rrifPaidOnSpouseDeath(refund)
                                .build();
            } else {
                TaxCharacter benefChar =
                        character == TaxCharacter.FHSA_WITHDRAWAL ? TaxCharacter.FHSA_AT_DEATH : character;
                beneficiaryIncome = AccountIncome.of(TaxableAmounts.of(benefChar, refund), Rate.ONE);
            }
            byPerson.merge(beneficiary.get(), beneficiaryIncome, ReturnAmounts::plus);
        }
        Money giftedGains = booked.giftedGains(account.getId());
        var funders = ledger.findFunders();
        if (!taxable.isZero()
                || !giftedGains.isZero()
                || !superficial.isEmpty()
                || funders.filter(f -> !f.sales().isEmpty() || !f.giftedSales().isEmpty())
                        .isPresent()) {
            if (funders.isEmpty()
                    || (funders.get().isOwn() && account.findCoOwnerId().isEmpty())) {
                AccountIncome.addOwned(byPerson, account, taxable);
                superficial.forEach((owner, denied) -> byPerson.merge(
                        owner,
                        ReturnAmounts.NONE.withLines(T1Income.builder()
                                .sharesGainOrLoss(denied.shares())
                                .bondsGainOrLoss(denied.bonds())
                                .build()),
                        ReturnAmounts::plus));
                if (!giftedGains.isZero()) {
                    byPerson.merge(
                            account.getOwnerId(),
                            ReturnAmounts.NONE.withGiftedSecuritiesCapitalGains(giftedGains),
                            ReturnAmounts::plus);
                }
            } else {
                // Its sales' gains go on the returns of whoever funded what was sold, the rest by who funded the
                // account.
                Money onBonds = funders.get().earningsSaleGainsOnBonds();
                var income = taxable.plus(
                                TaxCharacter.CAPITAL_GAIN,
                                funders.get().earningsSaleGains().minus(onBonds).negate())
                        .plus(TaxCharacter.BOND_CAPITAL_GAIN, onBonds.negate());
                attributed(account, funders.get(), income, superficial, byPerson);
            }
        }
        if (attributing && !spousalLoans.isEmpty()) {
            var loans = spousalLoans.forAccount(account.getId());
            if (!loans.isEmpty()) {
                var ends = ledger.findFunders().map(Funders::ends).orElseGet(() -> List.of(LocalDate.MAX));
                for (var terms : loans) {
                    Money deductibleInterest = spousalLoans.deductibleInterest(
                            terms.loan().getId(),
                            booked.loanCarryingCharges(terms.loan().getId()));
                    if (deductibleInterest.isPositive()) {
                        attributeLoanInterest(terms, deductibleInterest, ends, take.isZero(), byPerson);
                    } else if (take.isZero()) {
                        loanDeductions.put(terms.loan().getId(), Money.ZERO);
                    }
                }
            }
        }
        var payerId = PayerId.of(account.getId().value());
        byPerson.replaceAll((_, amounts) -> amounts.onT5From(payerId));
        return AccountPart.builder().byPerson(byPerson).build();
    }

    /**
     * Each owner's part by who funded it, on the funder's return where the spousal attribution calculator says so
     * (ITA ss. 74.1(1), 74.2(1)), else the owner's: each piece of the year's income dated at its last day, the year's
     * lines shared among the pieces as it was earned; each sale's gain on its day, each owner's shared among their
     * funders by their shares of the units it took. A figure a spouse funded part of is asked of the calculator whole,
     * with its holding (every owner and funder of it), once for each owner and funder not the owner: the funder's part
     * is the calculator's transferor and recipient, each owner's own its partsOfTheHolding. A figure no one funded but
     * its owners is theirs as they hold it.
     */
    private void attributed(
            Account account,
            Funders funders,
            TaxableAmounts income,
            Map<PersonId, BookedFlows.SuperficialLoss> superficial,
            Map<PersonId, ReturnAmounts> byPerson) {
        boolean dependant = dependantsById.containsKey(account.getOwnerId());
        boolean revocable = account.isRevocable();
        boolean gainsAttributed = !dependant || revocable;
        var asked = new ArrayList<Asked>();
        var sink = AttributionSink.builder()
                .asked(asked)
                .account(account)
                .byPerson(byPerson)
                .toReturn(PropertyIncomes::toReturn)
                .build();
        var pieces = funders.incomeParts();
        var ends = funders.ends();
        var pieceWeights = pieces.stream()
                .map(piece -> piece.values().stream()
                        .flatMap(byFunder -> byFunder.values().stream())
                        .reduce(Ratio.ZERO, Ratio::plus))
                .toList();
        var incomes = PropertyIncomes.sharedInTime(PropertyIncomes.of(income), toWeights(pieceWeights));
        LocalDate yearEnd = year.atMonth(12).atEndOfMonth();
        for (int i = 0; i < pieces.size(); i++) {
            var parts = new LinkedHashMap<Part, Ratio>();
            pieces.get(i)
                    .forEach((owner, byFunder) -> byFunder.forEach((funder, share) -> {
                        if (share.isPositive()) {
                            parts.put(Part.builder().owner(owner).funder(funder).build(), share);
                        }
                    }));
            LocalDate end = ends.get(i).isAfter(yearEnd) ? yearEnd : ends.get(i);
            var pieceIncome = incomes.get(i);
            if (!gainsAttributed
                    && (!pieceIncome.getSharesGainOrLoss().isZero()
                            || !pieceIncome.getBondsGainOrLoss().isZero())) {
                byPerson.merge(
                        account.getOwnerId(),
                        PropertyIncomes.toReturn(PropertyIncome.NONE
                                .withSharesGainOrLoss(pieceIncome.getSharesGainOrLoss())
                                .withBondsGainOrLoss(pieceIncome.getBondsGainOrLoss())),
                        ReturnAmounts::plus);
                pieceIncome = pieceIncome.withSharesGainOrLoss(Money.ZERO).withBondsGainOrLoss(Money.ZERO);
            }
            ask(sink, end, pieceIncome, toWeights(parts));
        }
        for (var sale : funders.sales()) {
            var gains = new LinkedHashMap<PersonId, WorkingMoney>();
            var onBonds = new LinkedHashMap<PersonId, WorkingMoney>();
            sale.byOwner().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(planOrder()))
                    .forEach(e -> {
                        gains.put(e.getKey(), e.getValue().gain());
                        onBonds.put(e.getKey(), e.getValue().onBonds());
                    });
            var gainsAtTheCent = Money.atTheCent(gains);
            var onBondsAtTheCent = Money.atTheCent(onBonds);
            sale.byOwner().forEach((owner, sold) -> {
                Money bonds = getRequired(onBondsAtTheCent, owner);
                var saleFunders = gainsAttributed ? sold.funders() : Funders.by(owner);
                ask(
                        sink,
                        sale.date(),
                        PropertyIncome.builder()
                                .sharesGainOrLoss(
                                        getRequired(gainsAtTheCent, owner).minus(bonds))
                                .bondsGainOrLoss(bonds)
                                .build(),
                        toWeights(partsOf(owner, saleFunders)));
            });
        }
        if (gainsAttributed) {
            superficial.forEach((owner, denied) -> addSuperficialLoss(sink, funders, owner, denied, yearEnd));
        } else {
            superficial.forEach((owner, denied) -> {
                if (!denied.isZero()) {
                    byPerson.merge(
                            owner,
                            ReturnAmounts.NONE.withLines(T1Income.builder()
                                    .sharesGainOrLoss(denied.shares())
                                    .bondsGainOrLoss(denied.bonds())
                                    .build()),
                            ReturnAmounts::plus);
                }
            });
        }
        resolveAsked(asked, byPerson, PropertyIncomes::toReturn, revocable);
        if (attributing && !funders.giftedSales().isEmpty()) {
            var giftedAsked = new ArrayList<Asked>();
            var giftedSink = AttributionSink.builder()
                    .asked(giftedAsked)
                    .account(account)
                    .byPerson(byPerson)
                    .toReturn(PropertyIncomes::toGiftedReturn)
                    .build();
            for (var sale : funders.giftedSales()) {
                sale.byOwner().forEach((owner, sold) -> {
                    var saleFunders = gainsAttributed ? sold.funders() : Funders.by(owner);
                    ask(
                            giftedSink,
                            sale.date(),
                            PropertyIncome.builder()
                                    .sharesGainOrLoss(sold.gain())
                                    .build(),
                            toWeights(partsOf(owner, saleFunders)));
                });
            }
            resolveAsked(giftedAsked, byPerson, PropertyIncomes::toGiftedReturn, revocable);
        }
    }

    private void addSuperficialLoss(
            AttributionSink sink,
            Funders funders,
            PersonId owner,
            BookedFlows.SuperficialLoss denied,
            LocalDate yearEnd) {
        addSuperficialLossByKind(sink, funders, owner, denied.shares(), false, yearEnd);
        addSuperficialLossByKind(sink, funders, owner, denied.bonds(), true, yearEnd);
    }

    private void addSuperficialLossByKind(
            AttributionSink sink, Funders funders, PersonId owner, Money denied, boolean bond, LocalDate yearEnd) {
        if (denied.isZero()) {
            return;
        }
        var lossDates = new ArrayList<LocalDate>();
        var lossFunders = new ArrayList<Map<HouseholdFlow.Funder, Ratio>>();
        var weights = new LinkedHashMap<Integer, WorkingMoney>();
        for (var sale : funders.sales()) {
            var sold = sale.byOwner().get(owner);
            if (sold != null) {
                WorkingMoney kindGain = bond ? sold.onBonds() : sold.gain().minus(sold.onBonds());
                if (kindGain.isNegative()) {
                    weights.put(lossDates.size(), kindGain.negate());
                    lossDates.add(sale.date());
                    lossFunders.add(sold.funders());
                }
            }
        }
        if (lossDates.isEmpty()) {
            var fallback = funders.compositionByOwner().getOrDefault(owner, Funders.by(owner));
            ask(sink, yearEnd, gainIncome(denied, bond), toWeights(partsOf(owner, fallback)));
            return;
        }
        denied.sharedAtTheCentByFigures(weights).forEach((i, partDenied) -> {
            if (!partDenied.isZero()) {
                ask(
                        sink,
                        lossDates.get(i),
                        gainIncome(partDenied, bond),
                        toWeights(partsOf(owner, lossFunders.get(i))));
            }
        });
    }

    private static PropertyIncome gainIncome(Money amount, boolean bond) {
        return bond
                ? PropertyIncome.builder().bondsGainOrLoss(amount).build()
                : PropertyIncome.builder().sharesGainOrLoss(amount).build();
    }

    private static Map<Part, Ratio> partsOf(PersonId owner, Map<HouseholdFlow.Funder, Ratio> raw) {
        var parts = new LinkedHashMap<Part, Ratio>();
        raw.forEach((funder, share) ->
                parts.put(Part.builder().owner(owner).funder(funder).build(), share));
        return parts;
    }

    private void resolveAsked(
            List<Asked> asked,
            Map<PersonId, ReturnAmounts> byPerson,
            Function<PropertyIncome, ReturnAmounts> toReturn,
            boolean revocable) {
        var pairs = asked.stream()
                .flatMap(a -> a.parts().keySet().stream())
                .filter(part -> !part.isOwn())
                .distinct()
                .sorted(partsOrder())
                .toList();
        @Nullable SpousalAttributionResponse any = null;
        for (var pair : pairs) {
            var response = spousalAttributionCache.computeIfAbsent(
                    attributionRequest(pair, asked, revocable), spousalAttributionCalculator::calculate);
            if (!response.transferor().equals(PropertyIncome.NONE)) {
                byPerson.merge(pair.funder().personId(), toReturn.apply(response.transferor()), ReturnAmounts::plus);
            }
            if (!response.recipient().equals(PropertyIncome.NONE)) {
                byPerson.merge(pair.owner(), toReturn.apply(response.recipient()), ReturnAmounts::plus);
            }
            any = response;
        }
        if (any == null) {
            return;
        }
        // Every request carries every holding whole, so each one's partsOfTheHolding has every part, the owners' own.
        var partsOfTheHolding = any.partsOfTheHolding();
        asked.stream()
                .flatMap(a -> a.parts().keySet().stream())
                .filter(Part::isOwn)
                .distinct()
                .sorted(partsOrder())
                .forEach(own -> {
                    var earned = getRequired(partsOfTheHolding, own.name()).earned();
                    if (!earned.equals(PropertyIncome.NONE)) {
                        byPerson.merge(own.owner(), toReturn.apply(earned), ReturnAmounts::plus);
                    }
                });
    }

    @Builder(toBuilder = true)
    private record AttributionSink(
            @SharedMutable("transient read-once parameter record")
            List<Asked> asked,

            Account account,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, ReturnAmounts> byPerson,

            Function<PropertyIncome, ReturnAmounts> toReturn) {
        AttributionSink {
            requireNonNull(asked);
            requireNonNull(account);
            requireNonNull(byPerson);
            requireNonNull(toReturn);
        }
    }

    /**
     * A figure of the account's on its day, {@code parts} its owners and funders by their weights: asked of the
     * calculator where a funder isn't the owner, else its owners' as they hold it (by their weights, or with none, their
     * shares of the account).
     */
    private void ask(AttributionSink sink, LocalDate date, PropertyIncome amounts, Map<Part, BigDecimal> parts) {
        if (amounts.equals(PropertyIncome.NONE)) {
            return;
        }
        var ordered = new LinkedHashMap<Part, BigDecimal>();
        parts.keySet().stream().sorted(partsOrder()).forEach(part -> ordered.put(part, getRequired(parts, part)));
        if (!ordered.keySet().stream().allMatch(Part::isOwn)) {
            sink.asked()
                    .add(Asked.builder()
                            .date(date)
                            .amounts(amounts)
                            .parts(ordered)
                            .build());
            return;
        }
        var owners = new LinkedHashMap<PersonId, BigDecimal>();
        ordered.forEach((part, weight) -> owners.merge(part.owner(), weight, BigDecimal::add));
        if (owners.values().stream().noneMatch(w -> w.signum() > 0)) {
            owners.clear();
            var holderShares = sink.account().holderShares();
            holderShares.keySet().stream()
                    .sorted(planOrder())
                    .forEach(owner ->
                            owners.put(owner, getRequired(holderShares, owner).value()));
        }
        amounts.sharedAmong(owners)
                .forEach((owner, part) ->
                        sink.byPerson().merge(owner, sink.toReturn().apply(part), ReturnAmounts::plus));
    }

    /** Exact ratios as whole-number weights on their common denominator, so no part is cut before the split. */
    private static List<BigDecimal> toWeights(List<Ratio> ratios) {
        BigInteger lcm = commonDenominator(ratios);
        var weights = new ArrayList<BigDecimal>(ratios.size());
        for (Ratio r : ratios) {
            weights.add(new BigDecimal(r.numerator().multiply(lcm.divide(r.denominator()))));
        }
        return weights;
    }

    private static <K> Map<K, BigDecimal> toWeights(Map<K, Ratio> ratios) {
        BigInteger lcm = commonDenominator(ratios.values());
        var weights = new LinkedHashMap<K, BigDecimal>();
        ratios.forEach((key, r) ->
                weights.put(key, new BigDecimal(r.numerator().multiply(lcm.divide(r.denominator())))));
        return weights;
    }

    private static BigInteger commonDenominator(Collection<Ratio> ratios) {
        BigInteger lcm = BigInteger.ONE;
        for (Ratio r : ratios) {
            BigInteger d = r.denominator();
            if (!d.equals(BigInteger.ONE)) {
                lcm = lcm.divide(lcm.gcd(d)).multiply(d);
            }
        }
        return lcm;
    }

    /** The people in the plan's order, anyone else after them as they come. */
    private Comparator<PersonId> planOrder() {
        var ids = people.stream().map(Taxpayer::getId).toList();
        return Comparator.comparingInt(id -> ids.contains(id) ? ids.indexOf(id) : ids.size());
    }

    /** By owner, then funder person, then direct spousal loan id, each person in the plan's order. */
    private Comparator<Part> partsOrder() {
        var order = planOrder();
        return comparing(Part::owner, order)
                .thenComparing(p -> p.funder().personId(), order)
                .thenComparing(
                        p -> p.funder().findLoanId().map(SpousalLoanId::value).orElse(""));
    }

    /** An owner's part funded by one funder (the owner's own where directly the same person), named for the request. */
    @Builder
    private record Part(PersonId owner, HouseholdFlow.Funder funder) {

        Part {
            requireNonNull(owner);
            requireNonNull(funder);
        }

        boolean isOwn() {
            return funder.isOwn(owner);
        }

        String name() {
            return funder.findLoanId()
                    .map(loan -> owner.value() + "/" + funder.personId().value() + ":" + loan.value())
                    .orElseGet(() -> owner.value() + "/" + funder.personId().value());
        }
    }

    /** A figure asked of the calculator: on its day, whole, with its holding's parts by weight in order. */
    @Builder
    private record Asked(LocalDate date, PropertyIncome amounts, Map<Part, BigDecimal> parts) {

        Asked {
            requireNonNull(date);
            requireNonNull(amounts);
            parts = unmodifiableMap(new LinkedHashMap<>(parts));
        }

        /**
         * As one pair's request takes it: whole, its holding every part, the pair's the property's (a part it lacks at
         * a nil weight, so its request answers nil of it). Every pair's request carries every figure so, which is why
         * attributed reads each owner's own part from any one response's partsOfTheHolding.
         */
        SpousalAttributionRequest.Earned earned(Part pair, SpousalAttributionRequest.@Nullable DirectLoan loan) {
            var holdingParts = new LinkedHashMap<String, BigDecimal>(parts.size() + 1);
            parts.forEach((part, weight) -> holdingParts.put(part.name(), weight));
            if (!parts.containsKey(pair)) {
                holdingParts.put(pair.name(), BigDecimal.ZERO);
            }
            return SpousalAttributionRequest.Earned.builder()
                    .date(date)
                    .amounts(amounts)
                    .holding(SpousalAttributionRequest.Holding.builder()
                            .parts(holdingParts)
                            .propertysParts(List.of(pair.name()))
                            .build())
                    .loan(loan)
                    .build();
        }
    }

    private SpousalAttributionRequest attributionRequest(Part pair, List<Asked> asked, boolean revocable) {
        SpousalAttributionRequest.SpousalAttributionRequestBuilder request;
        if (!attributing) {
            request = SpousalAttributionRequests.forYear(year);
        } else {
            var dependant = dependantsById.get(pair.owner());
            if (dependant != null) {
                request = revocable
                        ? SpousalAttributionRequests.ofRevocable(
                                year, pair.funder().personId(), events, people)
                        : SpousalAttributionRequests.ofMinor(
                                year, pair.funder().personId(), dependant.getBirthDate(), events, people);
            } else {
                request = SpousalAttributionRequests.of(year, pair.funder().personId(), pair.owner(), events, people);
            }
        }
        var loan = pair.funder().findLoanId().map(spousalLoans::directLoan).orElse(null);
        var earnings = new ArrayList<SpousalAttributionRequest.Earned>(asked.size());
        asked.forEach(a -> earnings.add(a.earned(pair, loan)));
        return request.earnings(earnings).build();
    }

    Map<SpousalLoanId, Money> loanDeductions() {
        return unmodifiableMap(loanDeductions);
    }

    /**
     * Attributes a direct spousal loan's paid s. 20(1)(c)(i) carrying charges across active year pieces under s.
     * 74.5(2) / s. 74.1(1): stays on the borrower when the loan qualifies (or living apart), attributes to the lender
     * when disqualified or tainted inside an attribution period.
     */
    private void attributeLoanInterest(
            SpousalLoanBook.LoanTerms terms,
            Money paidInterest,
            List<LocalDate> ends,
            boolean recordDeduction,
            Map<PersonId, ReturnAmounts> byPerson) {
        var loan = terms.loan();
        LocalDate yearStart = year.atDay(1);
        LocalDate yearEnd = year.atMonth(12).atEndOfMonth();
        LocalDate activeFrom = loan.getDate().isAfter(yearStart) ? loan.getDate() : yearStart;
        var weights = new LinkedHashMap<LocalDate, BigDecimal>();
        LocalDate cursor = yearStart;
        for (LocalDate rawEnd : ends) {
            LocalDate pieceEnd = rawEnd.isAfter(yearEnd) ? yearEnd : rawEnd;
            LocalDate segStart = cursor.isAfter(activeFrom) ? cursor : activeFrom;
            if (!pieceEnd.isBefore(segStart)) {
                long days = ChronoUnit.DAYS.between(segStart, pieceEnd.plusDays(1));
                if (days > 0) {
                    weights.put(pieceEnd, BigDecimal.valueOf(days));
                }
            }
            cursor = pieceEnd.plusDays(1);
            if (cursor.isAfter(yearEnd)) {
                break;
            }
        }
        if (weights.isEmpty()) {
            weights.put(yearEnd, BigDecimal.ONE);
        }
        var request = SpousalAttributionRequests.of(year, loan.getLenderId(), loan.getBorrowerId(), events, people);
        var earnings = new ArrayList<SpousalAttributionRequest.Earned>();
        paidInterest.sharedAmong(weights).forEach((pieceEnd, amount) -> {
            if (amount.isPositive()) {
                earnings.add(SpousalAttributionRequest.Earned.builder()
                        .date(pieceEnd)
                        .amounts(
                                PropertyIncome.builder().carryingCharges(amount).build())
                        .loan(terms.directLoan())
                        .build());
            }
        });
        if (!earnings.isEmpty()) {
            request.earnings(earnings);
        }
        var response = spousalAttributionCalculator.calculate(request.build());
        if (!response.transferor().equals(PropertyIncome.NONE)) {
            byPerson.merge(loan.getLenderId(), PropertyIncomes.toReturn(response.transferor()), ReturnAmounts::plus);
        }
        if (!response.recipient().equals(PropertyIncome.NONE)) {
            byPerson.merge(loan.getBorrowerId(), PropertyIncomes.toReturn(response.recipient()), ReturnAmounts::plus);
        }
        if (recordDeduction) {
            loanDeductions.put(loan.getId(), response.recipient().getCarryingCharges());
        }
    }

    private Map<PersonId, Money> deemedInterest(Map<CorporationId, DividendSplit> paid) {
        var deemedInterest = new LinkedHashMap<PersonId, Money>();
        for (var term : attributions) {
            booked.read(term.tables().plus(attributionCalculator.tablesUsed(year)));
            var split = paid.get(term.corporationId());
            var received = split == null
                    ? Dividends.NONE
                    : onReceived(term, split, split.received().getOrDefault(term.transferorId(), Dividends.NONE));
            var paidOnShares = new ArrayList<>(term.fixedDividends());
            paidOnShares.add(dividend(received.eligible(), DividendType.ELIGIBLE));
            paidOnShares.add(dividend(received.nonEligible(), DividendType.NON_ELIGIBLE));
            // A mixed freeze: what redeems shares is a dividend deemed by s. 84 (the redemption cash up to room
            // less tax-free PUC returned); each payment the same share of both.
            Money capitalReturned = booked.capitalReturnedTo(term.corporationId(), term.transferorId())
                    .plus(
                            split == null
                                    ? Money.ZERO
                                    : split.capitalReturned().getOrDefault(term.transferorId(), Money.ZERO));
            Function<Money, Money> onShares = term.findRedeemable()
                    .<Function<Money, Money>>map(redeemable -> {
                        Money deemed = attributionCalculator.deemedDividend(redeemable, capitalReturned);
                        Money paidTo = term.fixedPaid().plus(received.total());
                        return amount -> paidTo.isPositive()
                                ? amount.times(term.designatedShare())
                                        .proRata(paidTo.minus(deemed.min(paidTo)), paidTo)
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                : Money.ZERO;
                    })
                    .orElse(amount ->
                            amount.times(term.designatedShare()).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            var dividendsOnShares = new ArrayList<CorporateAttributionRequest.Dividend>();
            for (var d : paidOnShares) {
                Money onTheShares = onShares.apply(d.getAmount());
                Money redeeming = d.getAmount().minus(onTheShares);
                if (onTheShares.isPositive()) {
                    dividendsOnShares.add(d.withAmount(onTheShares));
                }
                if (redeeming.isPositive()) {
                    dividendsOnShares.add(d.withAmount(redeeming).withDeemedBySection84(true));
                }
            }
            var transfer = term.findTransfer().orElse(null);
            var loan = transfer == null
                    ? loan(
                            term.findLoanAccountId().orElseThrow(),
                            sources.loan(term.findLoanAccountId().orElseThrow()).owed())
                    : null;
            var request = CorporateAttributionRequests.of(
                    year, term.periods(), transfer, loan, dividendsOnShares, designatedPersons(term, split));
            Money deemed = attributionCalculator.calculate(request).deemedInterest();
            if (deemed.isPositive()) {
                deemedInterest.merge(term.transferorId(), deemed, Money::plus);
            }
        }
        return deemedInterest;
    }

    /**
     * A shareholder loan account's advances and repayments (s. 74.4(3)(b)): what's owed on it at the start of the year
     * one advance (or, owed to the corporation, one repayment) on the year before's last day, and each day's credits
     * (an expense the shareholder paid for the corporation, lent that day) and repayments in it.
     */
    private CorporateAttributionRequest.Loan loan(AccountId account, Money opening) {
        var advances = new ArrayList<CorporateAttributionRequest.Advance>();
        var repayments = new ArrayList<CorporateAttributionRequest.Receipt>();
        LocalDate before = year.atDay(1).minusDays(1);
        if (opening.isPositive()) {
            advances.add(advance(before, opening));
        } else if (opening.isNegative()) {
            repayments.add(repayment(before, opening.negate()));
        }
        booked.loanLentByDate(account).forEach((day, lent) -> advances.add(advance(day, lent)));
        booked.loanRepaidByDate(account).forEach((day, repaid) -> repayments.add(repayment(day, repaid)));
        return CorporateAttributionRequest.Loan.builder()
                .advances(advances)
                .repayments(repayments)
                .build();
    }

    private static CorporateAttributionRequest.Advance advance(LocalDate day, Money amount) {
        return CorporateAttributionRequest.Advance.builder()
                .date(day)
                .principalAmount(amount)
                .build();
    }

    private static CorporateAttributionRequest.Receipt repayment(LocalDate day, Money amount) {
        return CorporateAttributionRequest.Receipt.builder()
                .date(day)
                .fairMarketValue(amount)
                .build();
    }

    /**
     * A transferor's funding dividends on the shares they received for the transfer or the freeze (s. 74.4(2)(f)): of
     * those declared on a class, each day's part on those shares; of no class (each taxpayer holding their classes
     * alone, the holders the same all year), their part of all their shares. The funding declares every dividend on a
     * class or none (FundingDividendClasses), and a trust's payouts are its own income, so none is of both kinds.
     */
    private Dividends onReceived(AccountPlan.CorporateAttribution term, DividendSplit split, Dividends received) {
        var receivedPart = term.receivedPart();
        if (!received.total().isPositive()) {
            return received;
        }
        Money paid = Money.ZERO;
        Money onFrozen = Money.ZERO;
        for (var on : split.receivedOnClasses()) {
            if (on.personId().equals(term.transferorId())) {
                paid = paid.plus(on.amount());
                onFrozen = onFrozen.plus(on.amount()
                        .times(receivedPart.on(on.shareClassId(), on.date()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
        }
        Rate share = paid.isPositive() ? onFrozen.shareOf(paid) : receivedPart.on(null, year.atDay(1));
        return received.times(share);
    }

    /**
     * The designated persons, each with their split income from the corporation (s. 74.4(2)(g)): the term's, a
     * designated dependant's part of the funding dividends declared on a class they hold, a designated taxpayer's not
     * free of TOSI (paid with the class, their split income as their return has it), and of what the trusts
     * holding some of the class paid a designated person of theirs in their split income, what each slip designates
     * (s. 104(19)): the taxable dividends they're deemed to receive, not what's paid of them undesignated (box 26).
     */
    private Collection<CorporateAttributionRequest.Person> designatedPersons(
            AccountPlan.CorporateAttribution term, @Nullable DividendSplit split) {
        if (split == null) {
            return term.designatedPersons().values();
        }
        var withFunding = term;
        var free = corporation(term.corporationId()).tosiFree();
        for (var splitTo : split.splitReceived().entrySet()) {
            withFunding = withFunding.withSplitIncome(splitTo.getKey(), dividends(splitTo.getValue()));
        }
        for (var part : split.toOthers()) {
            var person = part.holderId().findPerson();
            if (person.isPresent() && !free.isFree(person.get(), part.date())) {
                withFunding = withFunding.withSplitIncome(person.get(), dividends(part.dividends()));
            }
        }
        for (var paid : split.splitThroughTrusts().entrySet()) {
            withFunding = withFunding.withSplitIncome(paid.getKey(), dividends(designated(paid.getValue())));
        }
        return withFunding.designatedPersons().values();
    }

    /**
     * What the slips designate of these payouts, as the trusts' returns do: a taxpayer's slip as their year's T1 reads
     * it (YearIncome), a dependant's on their own payouts (DividendLedger).
     */
    private Dividends designated(Map<TrustSlip, Dividends> bySlip) {
        var income = booked.income();
        var designated = Dividends.NONE;
        for (var paid : bySlip.entrySet()) {
            var slip = paid.getKey();
            var onSlip = Optional.ofNullable(income.trustPaid().get(slip)).or(() -> dividends.findDependantsSlip(slip));
            designated = designated.plus(onSlip.map(s -> s.designatedOf(slip.part(), paid.getValue()))
                    .orElse(paid.getValue()));
        }
        return designated;
    }

    private static List<CorporateAttributionRequest.Dividend> dividends(Dividends paid) {
        return Stream.of(
                        dividend(paid.eligible(), DividendType.ELIGIBLE),
                        dividend(paid.nonEligible(), DividendType.NON_ELIGIBLE))
                .filter(d -> d.getAmount().isPositive())
                .toList();
    }

    private static CorporateAttributionRequest.Dividend dividend(Money amount, DividendType type) {
        return CorporateAttributionRequest.Dividend.builder()
                .amount(amount)
                .type(type)
                .build();
    }

    @Builder(toBuilder = true)
    private record AccountPart(Map<PersonId, ReturnAmounts> byPerson) {

        private AccountPart {
            byPerson = unmodifiableMap(new LinkedHashMap<>(byPerson));
        }
    }

    void commit(Incomes income) {
        var others = new LinkedHashMap<PropertyTrades.Held, SortedMap<LocalDate, Money>>();
        // Its own holdings took what's dated within the year on its day (HouseholdBooks.addSuperficialCosts): the rest
        // now, a period ending next year's among it.
        var addedInYear = booked.costAddedInYear();
        booked.deniedByProperty()
                .toCostBaseByOwnerOn()
                .forEach((target, days) -> ledgers.stream()
                        .filter(l -> l.account().getId().equals(target.held().account()))
                        .findFirst()
                        .ifPresentOrElse(
                                l -> {
                                    Money rest = Money.sum(List.copyOf(days.values()))
                                            .minus(Money.sum(List.copyOf(addedInYear
                                                    .getOrDefault(target, Collections.emptySortedMap())
                                                    .values())));
                                    l.addToCostBase(
                                            target.held(),
                                            target.owner().findPerson().orElse(null),
                                            rest);
                                },
                                () -> days.forEach(
                                        (day, amount) -> others.computeIfAbsent(target.held(), _ -> new TreeMap<>())
                                                .merge(day, amount, Money::plus))));
        trades.forOthers(others);
        recordLossAttribution();
        booked.filedProperties();
        income.attribution().byLedger().forEach(HouseholdLedger::setAttributed);
        income.attribution()
                .consumed()
                .forEach((spousal, years) -> ledgers.stream()
                        .filter(spousal::holds)
                        .findFirst()
                        .ifPresent(first -> years.forEach(
                                (y, take) -> first.attributedByYear().merge(y, take, Money::plus))));
    }

    /**
     * Persists per-(account, legal owner, asset kind) capital-loss attribution weights for {@link #year} on
     * {@link HouseholdState} so cross-year superficial-loss reassessments ({@link SuperficialRework}) attribute denied
     * losses to the funder/contributor under ITA ss. 74.2(1)(b), (e) and 75(2).
     */
    private void recordLossAttribution() {
        if (!booked.hasLosses()) {
            return;
        }
        LocalDate yearEnd = year.atMonth(12).atEndOfMonth();
        for (var ledger : ledgers) {
            var account = ledger.account();
            boolean gainsAttributed = !dependantsById.containsKey(account.getOwnerId()) || account.isRevocable();
            if (!gainsAttributed) {
                continue;
            }
            var funders = ledger.findFunders().filter(f -> !f.isOwn());
            if (funders.isEmpty()) {
                continue;
            }
            for (var owner : account.holderShares().keySet()) {
                recordLossAttribution(account, funders.get(), owner, false, yearEnd);
                recordLossAttribution(account, funders.get(), owner, true, yearEnd);
            }
        }
    }

    private void recordLossAttribution(
            Account account, Funders funders, PersonId owner, boolean bond, LocalDate yearEnd) {
        WorkingMoney totalLoss = WorkingMoney.ZERO;
        for (var sale : funders.sales()) {
            var sold = sale.byOwner().get(owner);
            if (sold != null) {
                WorkingMoney kindGain = bond ? sold.onBonds() : sold.gain().minus(sold.onBonds());
                if (kindGain.isNegative()) {
                    totalLoss = totalLoss.plus(kindGain.negate());
                }
            }
        }
        Money probe =
                totalLoss.isPositive() ? totalLoss.toMoney(Precision.CENTS, RoundingMode.HALF_UP) : Money.of(10_000);
        if (!probe.isPositive()) {
            probe = Money.of(10_000);
        }
        var asked = new ArrayList<Asked>();
        var attributed = new LinkedHashMap<PersonId, ReturnAmounts>();
        var sink = AttributionSink.builder()
                .asked(asked)
                .account(account)
                .byPerson(attributed)
                .toReturn(PropertyIncomes::toReturn)
                .build();
        addSuperficialLossByKind(sink, funders, owner, probe, bond, yearEnd);
        resolveAsked(asked, attributed, PropertyIncomes::toReturn, account.isRevocable());
        var weights = new LinkedHashMap<PersonId, Money>();
        attributed.forEach((person, amounts) -> {
            Money part =
                    bond ? amounts.lines().bondsGainOrLoss() : amounts.lines().sharesGainOrLoss();
            if (part.isPositive()) {
                weights.put(person, part);
            }
        });
        state.recordLossAttribution(year, account.getId(), owner, bond, weights);
    }

    @Builder(toBuilder = true)
    record Spousal(PersonId annuitant, PersonId contributor) {

        Spousal {
            requireNonNull(annuitant);
            requireNonNull(contributor);
        }

        /**
         * Whether the plan is the annuitant's and one the contributor paid premiums into: one that became their spousal
         * plan by a transfer holds none of their premiums.
         */
        boolean holds(HouseholdLedger ledger) {
            return ledger.ownerId().equals(annuitant)
                    && ledger.account()
                            .findAttributedTo()
                            .filter(contributor::equals)
                            .isPresent();
        }
    }

    /**
     * @param deemedInterest by person: interest deemed by the corporate attribution rule (in byPerson's line 12100)
     */
    @Builder(toBuilder = true)
    record Incomes(
            Map<PersonId, ReturnAmounts> byPerson, Attribution attribution, Map<PersonId, Money> deemedInterest) {
        Incomes {
            byPerson = unmodifiableMap(new LinkedHashMap<>(byPerson));
            requireNonNull(attribution);
            deemedInterest = unmodifiableMap(new LinkedHashMap<>(deemedInterest));
        }

        static final Incomes NONE = Incomes.builder()
                .byPerson(Map.of())
                .attribution(Attribution.NONE)
                .deemedInterest(Map.of())
                .build();
    }

    /**
     * @param byLedger by spousal plan, what of its withdrawals this year is attributed to each contributor
     * @param consumed by pair, the window's premiums by year that attribution took (no longer premiums, s. 146(8.6)(a))
     */
    @Builder(toBuilder = true)
    record Attribution(Map<HouseholdLedger, Map<PersonId, Money>> byLedger, Map<Spousal, Map<Year, Money>> consumed) {

        static final Attribution NONE =
                Attribution.builder().byLedger(Map.of()).consumed(Map.of()).build();

        Attribution {
            byLedger = unmodifiableMap(new LinkedHashMap<>(byLedger));
            consumed = unmodifiableMap(new LinkedHashMap<>(consumed));
        }
    }
}
