package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryForward;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.NonCapitalLossPeriod;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.DividendSlip;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxPolicy;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.personal.tax.T3Slip;
import com.jagsits.financial.personal.tax.T5Slip;
import com.jagsits.financial.personal.tax.TaxpayerIncome;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.household.projector.DependantBookedIncome;
import com.jagsits.financial.planning.household.projector.DependantTax;
import com.jagsits.financial.planning.household.projector.Reassessment;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.person.Dependant;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The dependants' own returns of each year, each worked alone: what the household's returns read of them (their net
 * income, the tuition a child transfers to a parent), their tax payable and deemed payments for settlement, and the
 * tuition and losses (ITA s. 111(1)(a)–(b)) they carry forward. Kept by all a year's are worked from besides the run's
 * facts: the other income, corporate dividends/gains, superficial-loss rework adjustments, and carry-ins.
 */
@RequiredArgsConstructor
final class DependantReturns {

    /** More than a round's years, each asked with a few other incomes at most. */
    private static final int LIMIT = 1_024;

    private final PersonalTaxEngine taxEngine;
    private final HouseholdTaxFacts facts;
    private @Nullable Set<PersonId> dependantIds;
    /** Year → other income the run added to each dependant's return (such as an RESP's EAP). */
    private final Map<Year, Map<PersonId, Money>> otherIncome = new HashMap<>();
    /** Year → corporate dividends and closing capital gains booked for each dependant. */
    private final Map<Year, Map<PersonId, DependantBookedIncome>> bookedIncome = new HashMap<>();
    /** Taxation year → carry-ins (tuition, net capital losses, non-capital losses) from the prior year. */
    private @Nullable Map<TaxYear, Carried> carriedIn;
    /** Taxation year → cumulative superficial-loss return adjustments (ITA s. 40(2)(g)(i)) applied after commit. */
    private @Nullable Map<TaxYear, Map<PersonId, ReturnAmounts>> reworkedWith;
    /** Taxation years whose returns have been committed and carried out. */
    private @Nullable NavigableSet<TaxYear> committed;

    private final RequestCache<Asked, YearReturns> cache = new RequestCache<>(this::work, LIMIT);

    boolean isDependant(PersonId id) {
        if (facts.dependants().isEmpty()) {
            return false;
        }
        var ids = dependantIds;
        if (ids == null) {
            ids = new HashSet<>(facts.dependants().size() * 2);
            for (var d : facts.dependants()) {
                ids.add(d.getId());
            }
            dependantIds = ids;
        }
        return ids.contains(id);
    }

    /** Committed years from {@code year} onward, in ascending order; includes {@code year} even before commit. */
    List<Year> committedFrom(Year year) {
        var years = new ArrayList<Year>();
        TaxYear start = TaxYear.calendar(year);
        if (committed != null) {
            for (var committedYear : committed.tailSet(start, true)) {
                years.add(committedYear.endsIn());
            }
        }
        if (years.isEmpty() || !years.getFirst().equals(year)) {
            years.addFirst(year);
        }
        return years;
    }

    void addOtherIncome(Year year, PersonId dependantId, Money amount) {
        if (!amount.isPositive()) {
            return;
        }
        var added = new HashMap<>(otherIncome.getOrDefault(year, Map.of()));
        added.merge(dependantId, amount, Money::plus);
        otherIncome.put(year, Map.copyOf(added));
    }

    void setBookedIncome(Year year, Map<PersonId, DependantBookedIncome> income) {
        if (income.isEmpty()) {
            bookedIncome.remove(year);
        } else {
            bookedIncome.put(year, Map.copyOf(income));
        }
    }

    /** Reworks {@code year}'s dependants' returns with updated booked income (after a capital-dividend retype). */
    Reassessment rework(Year year, Map<PersonId, DependantBookedIncome> updated) {
        if (facts.dependants().isEmpty()) {
            return Reassessment.NONE;
        }
        return reworkFrom(year, () -> setBookedIncome(year, updated));
    }

    /**
     * Reworks {@code year}'s dependants' returns with cross-year superficial-loss denials (ITA s. 40(2)(g)(i)),
     * updating carry-forwards through any later committed years and returning the combined reassessment.
     */
    Reassessment reworkLosses(Year year, Map<PersonId, ReturnAmounts> changes) {
        if (facts.dependants().isEmpty() || changes.isEmpty()) {
            return Reassessment.NONE;
        }
        return reworkFrom(year, () -> {
            var reworked = reworkedWith;
            if (reworked == null) {
                reworked = new HashMap<>();
                reworkedWith = reworked;
            }
            var forYear = reworked.computeIfAbsent(TaxYear.calendar(year), _ -> new HashMap<>());
            changes.forEach((id, change) -> forYear.merge(id, change, ReturnAmounts::plus));
        });
    }

    private Reassessment reworkFrom(Year year, Runnable apply) {
        TaxYear start = TaxYear.calendar(year);
        boolean wasCommitted = committed != null && committed.contains(start);
        var years = committedFrom(year);
        var beforeTax = new LinkedHashMap<PersonId, Money>();
        var beforeDeemed = new LinkedHashMap<PersonId, Money>();
        for (var y : years) {
            taxes(y).forEach((id, t) -> {
                beforeTax.merge(id, t.totalPayable(), Money::plus);
                beforeDeemed.merge(id, t.paymentsDeemed().total(), Money::plus);
            });
        }
        apply.run();
        for (var y : years) {
            if (wasCommitted || !y.equals(year)) {
                carryOut(y);
            }
        }
        var afterTax = new LinkedHashMap<PersonId, Money>();
        var afterDeemed = new LinkedHashMap<PersonId, Money>();
        for (var y : years) {
            taxes(y).forEach((id, t) -> {
                afterTax.merge(id, t.totalPayable(), Money::plus);
                afterDeemed.merge(id, t.paymentsDeemed().total(), Money::plus);
            });
        }
        var ids = new LinkedHashSet<>(beforeTax.keySet());
        ids.addAll(afterTax.keySet());
        var taxDiff = new LinkedHashMap<PersonId, Money>();
        var deemedDiff = new LinkedHashMap<PersonId, Money>();
        for (var id : ids) {
            Money dTax = afterTax.getOrDefault(id, Money.ZERO).minus(beforeTax.getOrDefault(id, Money.ZERO));
            if (!dTax.isZero()) {
                taxDiff.put(id, dTax);
            }
            Money dDeemed = beforeDeemed.getOrDefault(id, Money.ZERO).minus(afterDeemed.getOrDefault(id, Money.ZERO));
            if (!dDeemed.isZero()) {
                deemedDiff.put(id, dDeemed);
            }
        }
        if (taxDiff.isEmpty() && deemedDiff.isEmpty()) {
            return Reassessment.NONE;
        }
        return Reassessment.NONE.toBuilder()
                .tax(taxDiff)
                .paymentsDeemed(deemedDiff)
                .build();
    }

    /** Carries what the year's returns leave of each dependant's tuition and losses into the next. */
    void carryOut(Year year) {
        if (facts.dependants().isEmpty()) {
            return;
        }
        var committedYears = committed;
        if (committedYears == null) {
            committedYears = new TreeSet<>();
            committed = committedYears;
        }
        committedYears.add(TaxYear.calendar(year));
        var out = in(year).carriedOut();
        TaxYear next = TaxYear.calendar(year.plusYears(1));
        if (out.isEmpty()) {
            if (carriedIn != null) {
                carriedIn.remove(next);
            }
        } else {
            var map = carriedIn;
            if (map == null) {
                map = new HashMap<>();
                carriedIn = map;
            }
            map.put(next, out);
        }
    }

    YearReturns in(Year year) {
        if (facts.dependants().isEmpty()) {
            return YearReturns.NONE;
        }
        var carried = carriedIn == null ? Carried.NONE : carriedIn.getOrDefault(TaxYear.calendar(year), Carried.NONE);
        return cache.answer(Asked.builder()
                .year(year)
                .otherIncome(otherIncome.getOrDefault(year, Map.of()))
                .resolved(resolve(year))
                .carriedIn(carried)
                .build());
    }

    /** Each filing dependant's tax payable and deemed payments for {@code year}; empty when none filed. */
    Map<PersonId, DependantTax> taxes(Year year) {
        var households = in(year).households();
        if (households.isEmpty()) {
            return Map.of();
        }
        var result = new LinkedHashMap<PersonId, DependantTax>();
        households.forEach((id, household) -> {
            var tax = getRequired(household.taxes(), id);
            result.put(
                    id,
                    DependantTax.builder()
                            .totalPayable(tax.everyReturnsTax())
                            .paymentsDeemed(tax.paymentsDeemed())
                            .build());
        });
        return result;
    }

    /** Each dependant's return for {@code year} without marginal rates; empty when no dependant filed. */
    Map<PersonId, PersonalTax> personalTaxes(Year year) {
        var households = in(year).households();
        if (households.isEmpty()) {
            return Map.of();
        }
        var result = new LinkedHashMap<PersonId, PersonalTax>();
        households.forEach((id, household) -> result.put(id, getRequired(household.taxes(), id)));
        return result;
    }

    /** Each dependant's return for {@code year} with marginal rates; empty when no dependant filed. */
    Map<PersonId, PersonalTax> reported(Year year) {
        var result = new LinkedHashMap<PersonId, PersonalTax>();
        in(year).households().forEach((id, household) -> {
            var withRates =
                    taxEngine.withMarginalRates(year, household, facts.market().indexation());
            result.put(id, getRequired(withRates, id));
        });
        return result;
    }

    private Map<PersonId, Resolved> resolve(Year year) {
        var booked = bookedIncome.getOrDefault(year, Map.of());
        var reworked = reworkedWith == null
                ? Map.<PersonId, ReturnAmounts>of()
                : reworkedWith.getOrDefault(TaxYear.calendar(year), Map.of());
        var resolved = new LinkedHashMap<PersonId, Resolved>();
        for (var d : facts.dependants()) {
            var id = d.getId();
            var entered = facts.dependantIncomes().in(year, id);
            var run = booked.getOrDefault(id, DependantBookedIncome.NONE);
            var adj = reworked.getOrDefault(id, ReturnAmounts.NONE);
            if (entered.otherT5Slips().isEmpty() && run.isEmpty() && adj.equals(ReturnAmounts.NONE)) {
                continue;
            }
            var slips = new LinkedHashMap<>(entered.otherT5Slips());
            var t3SlipsMap = new LinkedHashMap<PayerId, T3Slip>();
            var acct = run.accountIncome();
            acct.t5Slips().forEach((payerId, slip) -> slips.merge(payerId, slip, T5Slip::plus));
            acct.t3Slips().forEach((payerId, slip) -> t3SlipsMap.merge(payerId, slip, T3Slip::plus));
            Money splitEligible = Money.ZERO;
            Money splitNonEligible = Money.ZERO;
            for (var paid : run.dividends()) {
                var divs = paid.dividends();
                Money eligible = divs.eligible();
                Money nonEligible = divs.nonEligible();
                if (!eligible.isPositive() && !nonEligible.isPositive()) {
                    continue;
                }
                var payerId = PayerId.of(paid.payerId().value());
                slips.merge(
                        payerId,
                        T5Slip.builder()
                                .payerId(payerId)
                                .eligibleDividends(eligible)
                                .nonEligibleDividends(nonEligible)
                                .build(),
                        T5Slip::plus);
                var free = facts.tosiFree().get(paid.payerId());
                if (free == null || !free.isFree(id, paid.date())) {
                    splitEligible = splitEligible.plus(eligible);
                    splitNonEligible = splitNonEligible.plus(nonEligible);
                }
            }
            var sortedSlips = slips.values().stream()
                    .sorted(comparing(s -> s.getPayerId().value()))
                    .toList();
            var sortedT3Slips = t3SlipsMap.values().stream()
                    .sorted(comparing(s -> s.getPayerId().value()))
                    .toList();
            var acctLines = acct.lines();
            var adjLines = adj.lines();
            Money sharesGain =
                    run.sharesGainOrLoss().plus(acctLines.sharesGainOrLoss()).plus(adjLines.sharesGainOrLoss());
            Money bondsGain = acctLines.bondsGainOrLoss().plus(adjLines.bondsGainOrLoss());
            Money fhsaIncome = acctLines.fhsaIncome() == null ? Money.ZERO : acctLines.fhsaIncome();
            Money fhsaOtherIncome = acctLines.fhsaOtherIncome() == null ? Money.ZERO : acctLines.fhsaOtherIncome();
            if (!sortedSlips.isEmpty()
                    || !sortedT3Slips.isEmpty()
                    || !sharesGain.isZero()
                    || !bondsGain.isZero()
                    || !acctLines.trustCapitalGains().isZero()
                    || !acctLines.interestAndInvestmentIncome().isZero()
                    || !acctLines.foreignNonBusinessIncome().isZero()
                    || !acctLines.foreignNonBusinessTaxPaid().isZero()
                    || !acctLines.rrspIncome().isZero()
                    || !acct.rrifWithdrawals().isZero()
                    || !fhsaIncome.isZero()
                    || !fhsaOtherIncome.isZero()
                    || !acctLines.otherIncome().isZero()
                    || !acct.rrspDeduction().isZero()
                    || !acct.fhsaDeduction().isZero()
                    || !acct.carryingCharges().isZero()) {
                resolved.put(
                        id,
                        Resolved.builder()
                                .t5Slips(sortedSlips)
                                .t3Slips(sortedT3Slips)
                                .splitEligibleDividends(splitEligible)
                                .splitNonEligibleDividends(splitNonEligible)
                                .interestAndInvestmentIncome(acctLines.interestAndInvestmentIncome())
                                .foreignNonBusinessIncome(acctLines.foreignNonBusinessIncome())
                                .foreignNonBusinessTaxPaid(acctLines.foreignNonBusinessTaxPaid())
                                .sharesGainOrLoss(sharesGain)
                                .bondsGainOrLoss(bondsGain)
                                .trustCapitalGains(acctLines.trustCapitalGains())
                                .rrspIncome(acctLines.rrspIncome())
                                .rrifIncome(acct.rrifWithdrawals())
                                .fhsaIncome(fhsaIncome)
                                .fhsaOtherIncome(fhsaOtherIncome)
                                .otherIncome(acctLines.otherIncome())
                                .rrspDeduction(acct.rrspDeduction())
                                .fhsaDeduction(acct.fhsaDeduction())
                                .carryingCharges(acct.carryingCharges())
                                .build());
            }
        }
        return resolved;
    }

    private YearReturns work(Asked asked) {
        Year year = asked.year();
        var households = new LinkedHashMap<PersonId, PersonalTaxEngine.Household>();
        var netIncomes = new LinkedHashMap<PersonId, Money>();
        var tuitionToParent = new LinkedHashMap<PersonId, List<Money>>();
        var tuitionCarryOut = new LinkedHashMap<PersonId, Money>();
        var netCapitalCarryOut = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var nonCapitalCarryOut = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var policy = PersonalTaxPolicy.builder()
                .pensionSplit(PensionSplitting.NOT_ELECTED)
                .build();
        for (var d : facts.dependants()) {
            int age = d.ageIn(year);
            if (age < 0 || !d.isAliveIn(year)) {
                continue;
            }
            var id = d.getId();
            var baseIncome = facts.dependantIncomes().in(year, id);
            var extra = asked.resolved().getOrDefault(id, Resolved.NONE);
            Money extraOther = asked.otherIncome().getOrDefault(id, Money.ZERO);
            boolean child = d.getType() == Dependant.Type.CHILD;
            Money tuition = child ? d.tuitionIn(year) : Money.ZERO;
            Money carriedIn = child ? asked.carriedIn().tuition(id) : Money.ZERO;
            var netCapitalIn = asked.carriedIn().netCapitalLosses(id);
            var nonCapitalIn = asked.carriedIn().nonCapitalLosses(id);
            if (baseIncome.employmentIncome().isZero()
                    && baseIncome.otherIncome().isZero()
                    && extra.isEmpty()
                    && extraOther.isZero()
                    && tuition.isZero()
                    && carriedIn.isZero()) {
                if (!netCapitalIn.isEmpty()) {
                    netCapitalCarryOut.put(id, netCapitalIn);
                }
                if (!nonCapitalIn.isEmpty()) {
                    var kept = CarryForward.after(
                                    new TreeMap<>(nonCapitalIn), Money.ZERO, year, NonCapitalLossPeriod.YEARS)
                            .carried();
                    if (!kept.isEmpty()) {
                        nonCapitalCarryOut.put(id, kept);
                    }
                }
                continue;
            }
            PersonId claimantParent = child ? facts.claimantParent(id, year) : null;
            Province province = facts.dependantProvince(d, claimantParent, year);
            Money eligible = DividendSlip.sum(extra.t5Slips(), extra.t3Slips(), DividendSlip::getEligibleDividends);
            Money nonEligible =
                    DividendSlip.sum(extra.t5Slips(), extra.t3Slips(), DividendSlip::getNonEligibleDividends);
            Money rrifAt65 = age >= 65 ? extra.rrifIncome() : Money.ZERO;
            Money rrifUnder65 = age < 65 ? extra.rrifIncome() : Money.ZERO;
            var lines = T1Income.builder()
                    .employmentIncome(baseIncome.employmentIncome())
                    .pensionIncome(rrifAt65)
                    .otherIncome(baseIncome
                            .otherIncome()
                            .plus(extraOther)
                            .plus(rrifUnder65)
                            .plus(extra.otherIncome()))
                    .interestAndInvestmentIncome(extra.interestAndInvestmentIncome())
                    .foreignNonBusinessIncome(extra.foreignNonBusinessIncome())
                    .foreignNonBusinessTaxPaid(extra.foreignNonBusinessTaxPaid())
                    .eligibleDividends(eligible)
                    .nonEligibleDividends(nonEligible)
                    .sharesGainOrLoss(extra.sharesGainOrLoss())
                    .bondsGainOrLoss(extra.bondsGainOrLoss())
                    .trustCapitalGains(extra.trustCapitalGains())
                    .rrspIncome(extra.rrspIncome())
                    .fhsaIncome(extra.fhsaIncome())
                    .fhsaOtherIncome(extra.fhsaOtherIncome())
                    .build();
            Money splitEligible = extra.splitEligibleDividends().min(eligible);
            Money splitNonEligible = extra.splitNonEligibleDividends().min(nonEligible);
            boolean fullTimeStudent = child && d.isFullTimeStudentOver13WeeksIn(year);
            boolean disabled = d.isDisabilityTaxCredit();
            boolean isInfirm = d.isInfirmIn(year);
            var income = TaxpayerIncome.builder()
                    .lawChanges(facts.lawChanges())
                    .province(province)
                    .age(TaxpayerIncome.ageAttained(year, d.getBirthDate(), null))
                    .status(
                            fullTimeStudent
                                    ? TaxpayerIncome.Status.builder()
                                            .fullTimeStudentOver13Weeks(true)
                                            .build()
                                    : TaxpayerIncome.Status.NONE)
                    .lines(lines)
                    .sources(
                            extra.t5Slips().isEmpty() && extra.t3Slips().isEmpty()
                                    ? TaxpayerIncome.Sources.NONE
                                    : TaxpayerIncome.Sources.builder()
                                            .t5Slips(extra.t5Slips())
                                            .t3Slips(extra.t3Slips())
                                            .build())
                    .splitIncome(
                            splitEligible.isZero() && splitNonEligible.isZero()
                                    ? SplitDividends.NONE
                                    : SplitDividends.builder()
                                            .eligible(splitEligible)
                                            .nonEligible(splitNonEligible)
                                            .other(Money.ZERO)
                                            .build())
                    .deductions(
                            extra.rrspDeduction().isZero()
                                            && extra.fhsaDeduction().isZero()
                                            && extra.carryingCharges().isZero()
                                    ? TaxpayerIncome.Deductions.NONE
                                    : TaxpayerIncome.Deductions.builder()
                                            .rrsp(extra.rrspDeduction())
                                            .fhsa(extra.fhsaDeduction())
                                            .carryingCharges(extra.carryingCharges())
                                            .build())
                    .taxableDeductions(
                            netCapitalIn.isEmpty() && nonCapitalIn.isEmpty()
                                    ? TaxpayerIncome.TaxableDeductions.NONE
                                    : TaxpayerIncome.TaxableDeductions.builder()
                                            .netCapitalLosses(NetCapitalLosses.of(netCapitalIn))
                                            .nonCapitalLosses(
                                                    nonCapitalIn.isEmpty()
                                                            ? Collections.emptySortedMap()
                                                            : new TreeMap<>(nonCapitalIn))
                                            .build())
                    .credits(
                            !disabled && !isInfirm
                                    ? TaxpayerIncome.Credits.NONE
                                    : TaxpayerIncome.Credits.builder()
                                            .disability(disabled)
                                            .infirm(isInfirm)
                                            .build())
                    .tuition(
                            tuition.isZero() && carriedIn.isZero()
                                    ? TaxpayerIncome.Tuition.NONE
                                    : TaxpayerIncome.Tuition.builder()
                                            .fees(tuition)
                                            .carriedForward(carriedIn)
                                            .designated(
                                                    claimantParent != null && tuition.isPositive()
                                                            ? tuition
                                                            : Money.ZERO)
                                            .build())
                    .build();
            var household = taxEngine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                    .year(year)
                    .incomes(Map.of(id, income))
                    .policy(policy)
                    .inflation(facts.market().indexation())
                    .build());
            var tax = getRequired(household.taxes(), id);
            households.put(id, household);
            netIncomes.put(id, tax.netIncome());
            if (!tax.netCapitalLosses().isEmpty()) {
                netCapitalCarryOut.put(id, tax.netCapitalLosses());
            }
            if (!tax.nonCapitalLosses().isEmpty()) {
                nonCapitalCarryOut.put(id, tax.nonCapitalLosses());
            }
            if (tax.schedule11() != null) {
                Money transferred = tax.schedule11().transferred();
                if (claimantParent != null && transferred.isPositive()) {
                    tuitionToParent
                            .computeIfAbsent(claimantParent, _ -> new ArrayList<>())
                            .add(transferred);
                }
                Money carryOut = tax.schedule11().unusedCarriedForward();
                if (carryOut.isPositive()) {
                    tuitionCarryOut.put(id, carryOut);
                }
            }
        }
        var carriedOut = tuitionCarryOut.isEmpty() && netCapitalCarryOut.isEmpty() && nonCapitalCarryOut.isEmpty()
                ? Carried.NONE
                : Carried.builder()
                        .tuition(tuitionCarryOut)
                        .netCapitalLosses(netCapitalCarryOut)
                        .nonCapitalLosses(nonCapitalCarryOut)
                        .build();
        return YearReturns.builder()
                .households(households)
                .claimed(Claimed.builder()
                        .netIncomes(netIncomes)
                        .tuitionToParent(tuitionToParent)
                        .build())
                .carriedOut(carriedOut)
                .build();
    }

    @Builder(toBuilder = true)
    private record Resolved(
            List<T5Slip> t5Slips,
            List<T3Slip> t3Slips,
            Money splitEligibleDividends,
            Money splitNonEligibleDividends,
            Money interestAndInvestmentIncome,
            Money foreignNonBusinessIncome,
            Money foreignNonBusinessTaxPaid,
            Money sharesGainOrLoss,
            Money bondsGainOrLoss,
            Money trustCapitalGains,
            Money rrspIncome,
            Money rrifIncome,
            Money fhsaIncome,
            Money fhsaOtherIncome,
            Money otherIncome,
            Money rrspDeduction,
            Money fhsaDeduction,
            Money carryingCharges) {

        static final Resolved NONE = Resolved.builder()
                .t5Slips(List.of())
                .t3Slips(List.of())
                .splitEligibleDividends(Money.ZERO)
                .splitNonEligibleDividends(Money.ZERO)
                .interestAndInvestmentIncome(Money.ZERO)
                .foreignNonBusinessIncome(Money.ZERO)
                .foreignNonBusinessTaxPaid(Money.ZERO)
                .sharesGainOrLoss(Money.ZERO)
                .bondsGainOrLoss(Money.ZERO)
                .trustCapitalGains(Money.ZERO)
                .rrspIncome(Money.ZERO)
                .rrifIncome(Money.ZERO)
                .fhsaIncome(Money.ZERO)
                .fhsaOtherIncome(Money.ZERO)
                .otherIncome(Money.ZERO)
                .rrspDeduction(Money.ZERO)
                .fhsaDeduction(Money.ZERO)
                .carryingCharges(Money.ZERO)
                .build();

        Resolved {
            t5Slips = List.copyOf(t5Slips);
            t3Slips = List.copyOf(t3Slips);
            requireNonNull(splitEligibleDividends);
            requireNonNull(splitNonEligibleDividends);
            requireNonNull(interestAndInvestmentIncome);
            requireNonNull(foreignNonBusinessIncome);
            requireNonNull(foreignNonBusinessTaxPaid);
            requireNonNull(sharesGainOrLoss);
            requireNonNull(bondsGainOrLoss);
            requireNonNull(trustCapitalGains);
            requireNonNull(rrspIncome);
            requireNonNull(rrifIncome);
            requireNonNull(fhsaIncome);
            requireNonNull(fhsaOtherIncome);
            requireNonNull(otherIncome);
            requireNonNull(rrspDeduction);
            requireNonNull(fhsaDeduction);
            requireNonNull(carryingCharges);
        }

        boolean isEmpty() {
            return t5Slips.isEmpty()
                    && t3Slips.isEmpty()
                    && interestAndInvestmentIncome.isZero()
                    && foreignNonBusinessIncome.isZero()
                    && foreignNonBusinessTaxPaid.isZero()
                    && sharesGainOrLoss.isZero()
                    && bondsGainOrLoss.isZero()
                    && trustCapitalGains.isZero()
                    && rrspIncome.isZero()
                    && rrifIncome.isZero()
                    && fhsaIncome.isZero()
                    && fhsaOtherIncome.isZero()
                    && otherIncome.isZero()
                    && rrspDeduction.isZero()
                    && fhsaDeduction.isZero()
                    && carryingCharges.isZero();
        }
    }

    @Builder(toBuilder = true)
    private record Asked(
            Year year, Map<PersonId, Money> otherIncome, Map<PersonId, Resolved> resolved, Carried carriedIn) {

        Asked {
            requireNonNull(year);
            otherIncome = Map.copyOf(otherIncome);
            resolved = Map.copyOf(resolved);
            requireNonNull(carriedIn);
        }
    }

    /** What a year's dependant returns carry forward into the next: tuition, net capital losses, non-capital losses. */
    @Builder(toBuilder = true)
    record Carried(
            Map<PersonId, Money> tuition,
            Map<PersonId, Map<Year, Money>> netCapitalLosses,
            Map<PersonId, Map<Year, Money>> nonCapitalLosses) {

        static final Carried NONE = Carried.builder()
                .tuition(Map.of())
                .netCapitalLosses(Map.of())
                .nonCapitalLosses(Map.of())
                .build();

        Carried {
            tuition = tuition.isEmpty() ? Map.of() : Map.copyOf(tuition);
            netCapitalLosses = copyNested(netCapitalLosses);
            nonCapitalLosses = copyNested(nonCapitalLosses);
        }

        boolean isEmpty() {
            return tuition.isEmpty() && netCapitalLosses.isEmpty() && nonCapitalLosses.isEmpty();
        }

        Money tuition(PersonId id) {
            return tuition.getOrDefault(id, Money.ZERO);
        }

        Map<Year, Money> netCapitalLosses(PersonId id) {
            return netCapitalLosses.getOrDefault(id, Map.of());
        }

        Map<Year, Money> nonCapitalLosses(PersonId id) {
            return nonCapitalLosses.getOrDefault(id, Map.of());
        }

        private static Map<PersonId, Map<Year, Money>> copyNested(Map<PersonId, Map<Year, Money>> map) {
            if (map.isEmpty()) {
                return Map.of();
            }
            var out = new LinkedHashMap<PersonId, Map<Year, Money>>();
            map.forEach((id, byYear) -> {
                if (!byYear.isEmpty()) {
                    out.put(id, Collections.unmodifiableSortedMap(new TreeMap<>(byYear)));
                }
            });
            return out.isEmpty() ? Map.of() : unmodifiableMap(out);
        }
    }

    /** A year's dependants' returns: each one's who filed, what the household's read of them, and what they carry. */
    @Builder(toBuilder = true)
    record YearReturns(Map<PersonId, PersonalTaxEngine.Household> households, Claimed claimed, Carried carriedOut) {

        static final YearReturns NONE = YearReturns.builder()
                .households(Map.of())
                .claimed(Claimed.NONE)
                .carriedOut(Carried.NONE)
                .build();

        YearReturns {
            households = unmodifiableMap(new LinkedHashMap<>(households));
            requireNonNull(claimed);
            requireNonNull(carriedOut);
        }
    }

    /**
     * What the household's returns of a year read of its dependants' own.
     *
     * @param netIncomes      each one's who filed
     * @param tuitionToParent the tuition amounts children transfer to each parent (Schedule 11)
     */
    @Builder(toBuilder = true)
    record Claimed(Map<PersonId, Money> netIncomes, Map<PersonId, List<Money>> tuitionToParent) {

        static final Claimed NONE =
                Claimed.builder().netIncomes(Map.of()).tuitionToParent(Map.of()).build();

        Claimed {
            netIncomes = Map.copyOf(netIncomes);
            var transferred = new HashMap<PersonId, List<Money>>();
            tuitionToParent.forEach((parent, amounts) -> transferred.put(parent, List.copyOf(amounts)));
            tuitionToParent = Map.copyOf(transferred);
        }

        Money netIncome(PersonId dependantId) {
            return netIncomes.getOrDefault(dependantId, Money.ZERO);
        }

        List<Money> tuitionTransferredTo(PersonId parentId) {
            return tuitionToParent.getOrDefault(parentId, List.of());
        }
    }

    Snapshot snapshot() {
        return new Snapshot(
                new HashMap<>(otherIncome),
                new HashMap<>(bookedIncome),
                carriedIn == null ? null : new HashMap<>(carriedIn),
                copyReworked(reworkedWith),
                committed == null ? null : new TreeSet<>(committed));
    }

    void restore(Snapshot snapshot) {
        otherIncome.clear();
        otherIncome.putAll(snapshot.otherIncome);
        bookedIncome.clear();
        bookedIncome.putAll(snapshot.bookedIncome);
        carriedIn = snapshot.carriedIn == null ? null : new HashMap<>(snapshot.carriedIn);
        reworkedWith = copyReworked(snapshot.reworkedWith);
        committed = snapshot.committed == null ? null : new TreeSet<>(snapshot.committed);
    }

    private static @Nullable Map<TaxYear, Map<PersonId, ReturnAmounts>> copyReworked(
            @Nullable Map<TaxYear, Map<PersonId, ReturnAmounts>> source) {
        if (source == null) {
            return null;
        }
        var copy = new HashMap<TaxYear, Map<PersonId, ReturnAmounts>>(source.size());
        source.forEach((y, inner) -> copy.put(y, new HashMap<>(inner)));
        return copy;
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<Year, Map<PersonId, Money>> otherIncome;
        private final Map<Year, Map<PersonId, DependantBookedIncome>> bookedIncome;
        private final @Nullable Map<TaxYear, Carried> carriedIn;
        private final @Nullable Map<TaxYear, Map<PersonId, ReturnAmounts>> reworkedWith;
        private final @Nullable NavigableSet<TaxYear> committed;
    }
}
