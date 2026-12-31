package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.RefusedField.ClaimsLine;
import com.jagsits.financial.personal.tax.RefusedField.ClaimsReturn;
import com.jagsits.financial.personal.tax.RefusedField.MedicalExpenseFact;
import com.jagsits.financial.personal.tax.RefusedField.MedicalExpenseField;
import com.jagsits.financial.personal.tax.RefusedField.TaxpayerField;
import java.math.RoundingMode;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The refusals of the amounts a request gives past what the law lets the return take, before the year is filed: the
 * foreign tax deductions and credits, the pools' claims (losses, the minimum tax carryover), the net capital losses
 * against any income, the gifts, the pension splits, a T3's qualifying pension income, and the disability and medical
 * entries. {@link ClaimRefusals} refuses who claims, and {@link SeparateReturnLimits} the separate return's claims past
 * its entitlement as the engine files it.
 */
@RequiredArgsConstructor
final class LimitRefusals {

    private final DefaultPersonalTaxEngine taxEngine;
    private final PersonalTaxRules rules;

    /** T3 box 31 (qualifying pension income, s. 104(27)) is part of box 26 (other income), so never past it. */
    static void refuseT3QualifyingPensionPastOtherIncome(PersonalTaxRequest request, List<Refusal> errors) {
        var people = request.getPeople();
        for (int i = 0; i < people.size(); i++) {
            var slips = people.get(i).getT3Slips();
            for (int k = 0; k < slips.size(); k++) {
                var slip = slips.get(k);
                if (slip.getQualifyingPensionIncome().isGreaterThan(slip.getOtherIncome())) {
                    errors.add(Refusal.of(
                            RefusedField.person(i, RefusedField.T3SlipLine.of(k)),
                            "must not be more than otherIncome (T3 box 26), which includes it: $"
                                    + slip.getOtherIncome()));
                }
            }
        }
    }

    /**
     * The losses only a year of death takes: the year's own net capital loss claimed in it, only there and in the year
     * before (s. 111(2)); the estate's capital losses and terminal loss transferred, only to the last taxation year (s.
     * 164(6)(c), (d)).
     */
    static void refuseLossesOfDeathOnTheLiving(PersonalTaxRequest request, List<Refusal> errors) {
        var people = request.getPeople();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            boolean dies = p.findDateOfDeath().isPresent();
            if (!dies
                    && !p.isDiesNextYear()
                    && p.findNetCapitalLossForYearClaimed()
                            .filter(Money::isPositive)
                            .isPresent()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.NET_CAPITAL_LOSS_FOR_YEAR_CLAIMED),
                        "must be nil: the year's own net capital loss is deducted in its year only in the year of"
                                + " death and the year before, s. 111(2)"));
            }
            if (!dies && p.getCapitalLossesTransferred().isPositive()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.CAPITAL_LOSSES_TRANSFERRED),
                        "must be nil: capital losses are transferred only to the last taxation year, s. 164(6)(c)"));
            }
            if (!dies && p.getTerminalLossTransferred().isPositive()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.TERMINAL_LOSS_TRANSFERRED),
                        "must be nil: a terminal loss is transferred only to the last taxation year, s. 164(6)(d)"));
            }
            if (!dies && p.getRentalTerminalLossTransferred().isPositive()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.RENTAL_TERMINAL_LOSS_TRANSFERRED),
                        "must be nil: a terminal loss is transferred only to the last taxation year, s. 164(6)(d)"));
            }
        }
    }

    /**
     * s. 20(12) deducts "any amount that the taxpayer claims that does not exceed the non-business-income tax paid ...
     * in respect of that income" that s. 20(11) doesn't: at most the foreign tax paid less what s. 20(11) deducts, nil
     * without the income.
     */
    void refuseForeignTaxDeductionsPastTheTaxPaid(Year year, PersonalTaxRequest request, List<Refusal> errors) {
        var people = request.getPeople();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            var claimed = p.findForeignNonBusinessIncomeTaxDeducted();
            if (claimed.isEmpty()) {
                continue;
            }
            Money limit = afterTheFifteenPercent(year, p);
            if (claimed.get().isGreaterThan(limit)) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.FOREIGN_NON_BUSINESS_INCOME_TAX_DEDUCTED),
                        "must be at most the foreign non-business-income tax paid on the income, less what s. 20(11)"
                                + " deducts: $" + limit));
            }
        }
    }

    /**
     * A loss or carryover claimed is "such portion as the taxpayer may claim" of the pool (s. 111(1)(a), (b); s.
     * 120.2(1), the seven years' not expired): past it, refused. The net capital losses are kept at each loss year's
     * inclusion rate and claimed at the year's (s. 111(1.1)(a)), so the claim is held to the balances at the year's; in
     * the year of death and the year before, where it depends on the year's gains, once the year is worked out ({@link
     * #refuseNetCapitalClaimsAgainstAnyIncome}).
     */
    void refuseClaimsPastThePools(
            PersonalTaxRequest request, Map<PersonId, Map<Year, Money>> minimumTaxCarriedIn, List<Refusal> errors) {
        var people = request.getPeople();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            int person = i;
            if (!againstAnyIncome(p)) {
                pastThePool(
                                p.findNetCapitalLossesClaimed().orElse(null),
                                NetCapitalLosses.of(p.getNetCapitalLosses()).atTheYearsRate(inclusionRates(request)),
                                "net capital losses of other years")
                        .ifPresent(m -> errors.add(
                                Refusal.of(RefusedField.person(person, TaxpayerField.NET_CAPITAL_LOSSES_CLAIMED), m)));
            }
            pastThePool(
                            p.findNonCapitalLossesClaimed().orElse(null),
                            Money.sum(NonCapitalLosses.claimable(request.getYear(), p.getNonCapitalLosses())
                                    .values()),
                            "non-capital losses of other years not expired")
                    .ifPresent(m -> errors.add(
                            Refusal.of(RefusedField.person(person, TaxpayerField.NON_CAPITAL_LOSSES_CLAIMED), m)));
            pastThePool(
                            p.findMinimumTaxCarryoverClaimed().orElse(null),
                            Money.sum(minimumTaxCarriedIn
                                    .getOrDefault(p.getId(), Map.of())
                                    .values()),
                            "minimum tax carried forward and not expired")
                    .ifPresent(m -> errors.add(
                            Refusal.of(RefusedField.person(person, TaxpayerField.MINIMUM_TAX_CARRYOVER_CLAIMED), m)));
        }
    }

    /**
     * In the year of death and the year before, a net capital loss claim is held to what the year may deduct of the
     * balances (s. 111(2)(b)'s (1.1)): what its taxable gains (line 12700, the s. 3(b) amount) take at the year's rate,
     * and the rest at the loss years' own. The year's own loss claimed is held to the loss, and refused beside a
     * carried-in claim given short of the preceding years' balances' most, and a carried-in claim given taking a later
     * year's balance is refused beside the year's own given short of its loss (s. 111(3)(b)(ii)). The gains and the loss are the year's income's
     * ({@code capital}, worked from income alone), so the claims are refused before the year is filed, their refusals
     * R0's (no figure is read off a refused claim).
     */
    void refuseNetCapitalClaimsAgainstAnyIncome(
            PersonalTaxRequest request,
            Supplier<Map<PersonId, DefaultPersonalTaxEngine.YearsCapital>> capital,
            List<Refusal> errors) {
        var people = request.getPeople();
        Map<PersonId, DefaultPersonalTaxEngine.YearsCapital> years = null;
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            var ownClaim = p.findNetCapitalLossForYearClaimed().filter(Money::isPositive);
            if (!againstAnyIncome(p) || (p.findNetCapitalLossesClaimed().isEmpty() && ownClaim.isEmpty())) {
                continue;
            }
            if (years == null) {
                years = capital.get();
            }
            var year = getRequired(years, p.getId());
            int person = i;
            var losses = NetCapitalLosses.of(p.getNetCapitalLosses());
            var rates = inclusionRates(request);
            Money most = losses.mostAgainstAnyIncome(year.taxableGains(), rates);
            var carriedIn = p.findNetCapitalLossesClaimed();
            var pastThePool = pastThePool(carriedIn.orElse(null), most, "net capital losses of other years");
            pastThePool.ifPresent(m ->
                    errors.add(Refusal.of(RefusedField.person(person, TaxpayerField.NET_CAPITAL_LOSSES_CLAIMED), m)));
            Money earlierMost = losses.before(request.getYear()).mostAgainstAnyIncome(year.taxableGains(), rates);
            // Nothing of a later year's balance (a loss carried back) until the year's own loss, a preceding year's to
            // it, is deducted (s. 111(3)(b)(ii)): the claim takes the oldest first, so past the earlier balances' most
            // it takes the later's. Left out, the year's own claim is then chosen as all of it.
            var ownGiven = p.findNetCapitalLossForYearClaimed();
            if (pastThePool.isEmpty()
                    && takesLaterYearsBalance(request, p, year)
                    && ownGiven.isPresent()
                    && ownGiven.get().isLessThan(year.netCapitalLoss())) {
                errors.add(Refusal.of(
                        RefusedField.person(person, TaxpayerField.NET_CAPITAL_LOSSES_CLAIMED),
                        "must take nothing of a later year's net capital loss while the year's own is left"
                                + " unclaimed, s. 111(3)(b)(ii)"));
            }
            if (ownClaim.isEmpty()) {
                continue;
            }
            // s. 111(2)(a) reads (1)(b) as every year's loss "not claimed ... for any other taxation year", the year's
            // own among them; none of it until the balances of preceding years are deducted (s. 111(3)(b)(ii)), the
            // claim taking the oldest first. A later year's balance (carried back) comes after it.
            pastThePool(ownClaim.get(), year.netCapitalLoss(), "year's net capital loss")
                    .ifPresent(m -> errors.add(Refusal.of(
                            RefusedField.person(person, TaxpayerField.NET_CAPITAL_LOSS_FOR_YEAR_CLAIMED), m)));
            if (pastThePool.isEmpty()
                    && carriedIn.isPresent()
                    && carriedIn.get().isLessThan(earlierMost)) {
                errors.add(Refusal.of(
                        RefusedField.person(person, TaxpayerField.NET_CAPITAL_LOSS_FOR_YEAR_CLAIMED),
                        "must be nil while net capital losses of earlier years are left unclaimed, s."
                                + " 111(3)(b)(ii)"));
            }
        }
    }

    /**
     * Whether, in the year of death or the year before, the carried-in claim given takes any of a later loss year's
     * balance (a loss carried back): past the most of the preceding years' balances, the claim taking the oldest first.
     * s. 111(3)(b)(ii) then has the year's own loss all deducted before it.
     */
    boolean takesLaterYearsBalance(
            PersonalTaxRequest request, PersonalTaxRequest.Taxpayer p, DefaultPersonalTaxEngine.YearsCapital year) {
        return againstAnyIncome(p)
                && p.findNetCapitalLossesClaimed()
                        .filter(claim -> claim.isGreaterThan(NetCapitalLosses.of(p.getNetCapitalLosses())
                                .before(request.getYear())
                                .mostAgainstAnyIncome(year.taxableGains(), inclusionRates(request))))
                        .isPresent();
    }

    /** The year of death and the year before, when net capital losses come off any income (s. 111(2)). */
    private static boolean againstAnyIncome(PersonalTaxRequest.Taxpayer p) {
        return p.findDateOfDeath().isPresent() || p.isDiesNextYear();
    }

    private NetCapitalLossBalances.InclusionRates<Year> inclusionRates(PersonalTaxRequest request) {
        return NetCapitalLossBalances.InclusionRates.ofCalendarYears(
                request.getYear(), rules.capitalGainsInclusionRate(request.getYear()), request.getLawChanges());
    }

    /**
     * A return claims of its own gifts and the household's (s. 118.1(1) "total charitable gifts" (c)(i)), the couple's
     * claims together at most the household's (Schedule 9 line 34000): past either, refused. A claim past its own cap
     * (the separate return's with the final return's) is refused on its own and counts in no total that decides
     * another's. A final return's claim counts as it files it, taken to line 9's limit ({@code limits}, the most each
     * final return's line 34000 takes, read only where the claims as given would overdraw or a separate return
     * claims): a gift is another's to claim "to the extent it is not otherwise included in determining an amount that
     * is deducted" (s. 118.1(1) "total charitable gifts"), so what a claim past the limit doesn't deduct is left for
     * the spouse's return and the separate return (s. 118.1(3) "there may be deducted", s. 118.93).
     */
    static void refuseGiftsPastWhatMayBeClaimed(
            PersonalTaxRequest request,
            CarriedForward opening,
            Supplier<Map<PersonId, Money>> limits,
            List<Refusal> errors) {
        Money household = DefaultPersonalTaxCalculator.householdGifts(request, opening);
        var people = request.getPeople();
        boolean pastTheHousehold = Stream.of(false, true)
                .allMatch(asFiled -> Money.sum(people.stream()
                                .map(p -> giftsFromTheHousehold(
                                        p,
                                        DefaultPersonalTaxCalculator.ownGifts(p, opening),
                                        household,
                                        limits,
                                        asFiled))
                                .toList())
                        .isGreaterThan(household));
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            Money own = DefaultPersonalTaxCalculator.ownGifts(p, opening);
            int person = i;
            if (p.getEstateGifts().isPositive() && !againstAnyIncome(p)) {
                errors.add(Refusal.of(
                        RefusedField.person(person, TaxpayerField.ESTATE_GIFTS),
                        "must be left out: only a final return or the year before it claims an estate's gifts (s."
                                + " 118.1(1) \"total charitable gifts\" (c)(i)(C))"));
            }
            p.findGiftsClaimed()
                    .flatMap(claimed -> giftsRefusal(
                            RefusedField.person(person, TaxpayerField.GIFTS_CLAIMED),
                            claimed,
                            pastTheHousehold ? claimed.min(getRequired(limits.get(), p.getId())) : claimed,
                            own,
                            household,
                            pastTheHousehold))
                    .ifPresent(errors::add);
            // The separate return's claim overdraws the household's gifts by what the two returns take of them: none
            // where the final return's claim, past its own cap, counts in no total.
            giftsClaimedWithTheSeparateReturn(p, limits)
                    .flatMap(claimed -> giftsRefusal(
                            ClaimRefusals.returnLine(
                                    person, ClaimsReturn.RIGHTS_OR_THINGS_RETURN, ClaimsLine.GIFTS_CLAIMED),
                            claimed,
                            claimed,
                            own,
                            household,
                            pastTheHousehold
                                    && giftsFromTheHousehold(p, own, household, limits, true)
                                            .isPositive()))
                    .ifPresent(errors::add);
        }
    }

    /**
     * The final return's gifts claim as it files it (to line 9's limit) and an elected separate return's together,
     * where the separate return claims.
     */
    private static Optional<Money> giftsClaimedWithTheSeparateReturn(
            PersonalTaxRequest.Taxpayer p, Supplier<Map<PersonId, Money>> limits) {
        return p.findRightsOrThingsReturn()
                .filter(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                .map(separate -> p.findGiftsClaimed()
                        .map(claimed -> claimed.min(getRequired(limits.get(), p.getId())))
                        .orElse(Money.ZERO)
                        .plus(separate));
    }

    /**
     * Of the household's gifts, what a person's claims that pass their own cap (at most their own gifts and the
     * household's) take: past their own, claimed first. None where the final return's claim passes it; else the two
     * returns' together where they pass, else the final return's, {@code asFiled} taken to line 9's limit.
     */
    private static Money giftsFromTheHousehold(
            PersonalTaxRequest.Taxpayer p,
            Money own,
            Money household,
            Supplier<Map<PersonId, Money>> limits,
            boolean asFiled) {
        if (p.findGiftsClaimed()
                .filter(claimed -> claimed.isGreaterThan(own.plus(household)))
                .isPresent()) {
            return Money.ZERO;
        }
        return Stream.of(
                        giftsClaimedWithTheSeparateReturn(p, limits),
                        p.findGiftsClaimed()
                                .map(claimed -> asFiled ? claimed.min(getRequired(limits.get(), p.getId())) : claimed))
                .flatMap(Optional::stream)
                .filter(claimed -> !claimed.isGreaterThan(own.plus(household)))
                .findFirst()
                .orElse(Money.ZERO)
                .minus(own)
                .atLeastZero();
    }

    /**
     * A gifts claim's refusal: past its own cap as given, else drawing, as {@code filed}, on a household's gifts the
     * couple's claims overdraw.
     */
    private static Optional<Refusal> giftsRefusal(
            RefusedField at, Money claimed, Money filed, Money own, Money household, boolean pastTheHousehold) {
        Money gifts = own.plus(household);
        if (claimed.isGreaterThan(gifts)) {
            return Optional.of(
                    Refusal.past(at, gifts, "must be at most their own gifts and the household's: $" + gifts));
        }
        return pastTheHousehold && filed.minus(own).isPositive()
                ? Optional.of(Refusal.of(
                        at, "with the other's, must claim at most the household's gifts past their own: $" + household))
                : Optional.empty();
    }

    /**
     * A split-pension amount is a pensioner's joint election with a pension transferee, "not exceeding" T1032 line 21
     * (s. 60.03(1)); each of a couple may make one (s. 60.03(3)), the other's then given too where they may.
     */
    void refusePensionSplitsPastWhatMayBeElected(
            Year year,
            PersonalTaxRequest request,
            Map<PersonId, TaxpayerIncome> incomes,
            InflationIndex inflation,
            List<Refusal> errors) {
        var people = request.getPeople();
        if (people.stream().allMatch(p -> p.findT1032().isEmpty())) {
            return;
        }
        boolean couple = request.twoOfACouple();
        var maximums = taxEngine.maximumSplitPensionAmounts(year, incomes, inflation);
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            Money maximum = maximums.get(p.getId());
            var elected = p.findT1032();
            if (elected.isEmpty()) {
                if (couple && maximum != null) {
                    errors.add(Refusal.of(
                            RefusedField.person(i, TaxpayerField.T1032),
                            "must be given with the spouse's: each pensioner's split-pension amount, or neither"));
                }
                continue;
            }
            var at = RefusedField.person(i, TaxpayerField.T1032_SPLIT_PENSION_AMOUNT);
            Money amount = elected.get().getSplitPensionAmount();
            if (!couple) {
                errors.add(Refusal.of(at, "must be one of the couple: a split needs a pension transferee"));
            } else if (maximum == null) {
                if (amount.isPositive()) {
                    errors.add(Refusal.of(at, "has no eligible pension income to split"));
                }
            } else if (amount.isGreaterThan(maximum)) {
                errors.add(
                        Refusal.of(at, "must be at most the maximum split-pension amount, T1032 line 21: $" + maximum));
            }
        }
    }

    private static Optional<String> pastThePool(@Nullable Money claimed, Money pool, String what) {
        return claimed != null && claimed.isGreaterThan(pool)
                ? Optional.of("must be at most the " + what + ": $" + pool)
                : Optional.empty();
    }

    /**
     * The foreign tax paid less s. 20(11)'s deduction across each foreign property (each T5 and T3 slip on its own, and
     * any unslipped foreign income and tax together), each excess over 15% written to the cent (half up), the 15%
     * unrounded.
     */
    private Money afterTheFifteenPercent(Year year, PersonalTaxRequest.Taxpayer p) {
        var limitRate = rules.foreignPropertyIncomeLimitRate(year);
        Money creditable =
                afterTheFifteenPercent(limitRate, p.getForeignNonBusinessIncome(), p.getForeignNonBusinessTaxPaid());
        for (var slip : p.getT5Slips()) {
            creditable = creditable.plus(
                    afterTheFifteenPercent(limitRate, slip.getForeignIncome(), slip.getForeignTaxPaid()));
        }
        for (var slip : p.getT3Slips()) {
            creditable = creditable.plus(afterTheFifteenPercent(
                    limitRate, slip.getForeignNonBusinessIncome(), slip.getForeignNonBusinessIncomeTaxPaid()));
        }
        return creditable;
    }

    private static Money afterTheFifteenPercent(Rate limitRate, Money foreignIncome, Money foreignTaxPaid) {
        return foreignTaxPaid.minus(foreignTaxPaid
                .toWorking()
                .minus(foreignIncome.times(limitRate))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .atLeastZero());
    }

    /**
     * T2209 line 1 where the s. 20(12) deduction is given and within its bound: the tax paid less s. 20(11)'s and it;
     * otherwise unknown before the returns.
     */
    Optional<Money> foreignTaxCreditableAsDeducted(Year year, PersonalTaxRequest.Taxpayer p) {
        Money afterTheFifteenPercent = afterTheFifteenPercent(year, p);
        return p.findForeignNonBusinessIncomeTaxDeducted()
                .filter(deducted -> !deducted.isGreaterThan(afterTheFifteenPercent))
                .map(afterTheFifteenPercent::minus)
                .map(line1 -> line1.plus(usSocialSecurityForeignTax(year, p)));
    }

    /**
     * T2209 line 1: the non-business-income tax paid less what s. 20(11) and (12) deduct (s. 126(7)), and a U.S.
     * state's on the U.S. social security benefits.
     */
    Money foreignTaxCreditable(Year year, PersonalTaxRequest.Taxpayer p, PersonalTax tax) {
        return p.getTotalForeignNonBusinessTaxPaid()
                .minus(Objects.requireNonNullElse(tax.foreignTaxDeduction(), Money.ZERO))
                .plus(usSocialSecurityForeignTax(year, p));
    }

    /**
     * A U.S. state's tax on the U.S. social security benefits less its part relating to s. 110(1)(f)(i)'s exempt share
     * (s. 126(7) "non-business-income tax" (i)), as the return works it ({@link T1NetIncome#usSocialSecurityForeignTax}).
     */
    private Money usSocialSecurityForeignTax(Year year, PersonalTaxRequest.Taxpayer p) {
        Money paid = p.getUsSocialSecurityStateTaxPaid();
        return paid.minus(
                paid.times(rules.usSocialSecurityExemptRate(year)).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    /**
     * s. 126(1)(a) credits "such part of any non-business-income tax paid": a claim past T2209 line 1 is refused, line 1
     * each one's where {@code line1} knows it.
     */
    static void refuseForeignTaxCreditsPastLine1(
            PersonalTaxRequest request,
            Function<PersonalTaxRequest.Taxpayer, Optional<Money>> line1,
            List<Refusal> errors) {
        var people = request.getPeople();
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            var claimed = p.findForeignTaxCreditClaimed();
            if (claimed.isEmpty()) {
                continue;
            }
            var limit = line1.apply(p);
            if (limit.isPresent() && claimed.get().isGreaterThan(limit.get())) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.FOREIGN_TAX_CREDIT_CLAIMED),
                        "must be at most the non-business-income tax paid less what s. 20(11) and (12) deduct, T2209"
                                + " line 1: $" + limit.get()));
            }
        }
    }

    /**
     * Refusals for {@code claimsDisabilityAmount} without certified disability (s. 118.3(1)) and medical expense
     * entries across taxpayers and dependants: payer relationship, {@code careOrSupervision <= amount}, DTC-required
     * kinds ({@code s. 118.2(2)(b), (b.1)}), and mutual exclusion with {@code s. 118.3(1)(c)/(2)(b)}.
     */
    void refuseDisabilityAndMedical(
            int adultFromAge, PersonalTaxRequest request, List<ClaimedDependant> dependants, List<Refusal> errors) {
        var people = request.getPeople();
        boolean couple = request.twoOfACouple();
        var peopleIds = new LinkedHashSet<PersonId>(people.size());
        for (var p : people) {
            peopleIds.add(p.getId());
        }
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            if (Boolean.TRUE.equals(p.findClaimsDisabilityAmount().orElse(null)) && !p.isDisability()) {
                errors.add(Refusal.of(
                        RefusedField.person(i, TaxpayerField.CLAIMS_DISABILITY_AMOUNT),
                        "must not be true: the person is not eligible for the disability tax credit (s. 118.3(1))"));
            }
            if (!p.getMedicalExpenses().isEmpty()) {
                Set<PersonId> allowed = couple ? peopleIds : Set.of(p.getId());
                int person = i;
                refuseMedicalEntries(
                        p.getMedicalExpenses(),
                        expense -> RefusedField.person(person, expense),
                        allowed,
                        p.isDisability(),
                        taxpayerClaims31600(p),
                        errors);
            }
        }
        var reqDependants = request.getDependants();
        for (int j = 0; j < reqDependants.size(); j++) {
            var d = reqDependants.get(j);
            if (d.getMedicalExpenses().isEmpty()) {
                continue;
            }
            var cd = dependants.get(j);
            var allowed = new LinkedHashSet<PersonId>(peopleIds.size());
            for (var id : peopleIds) {
                if (cd.claimants().contains(id)) {
                    allowed.add(id);
                }
            }
            int dependant = j;
            refuseMedicalEntries(
                    d.getMedicalExpenses(),
                    expense -> RefusedField.dependant(dependant, expense),
                    allowed,
                    d.isDisabilityTaxCredit(),
                    dependantClaims31800(people, d, cd, adultFromAge),
                    errors);
        }
    }

    private static void refuseMedicalEntries(
            List<PersonalTaxRequest.MedicalExpense> entries,
            Function<MedicalExpenseField, RefusedField> of,
            Set<PersonId> allowedPayers,
            boolean patientDisabled,
            boolean patientClaimsDisability,
            List<Refusal> errors) {
        for (int k = 0; k < entries.size(); k++) {
            var e = entries.get(k);
            var payer = of.apply(MedicalExpenseField.of(k, MedicalExpenseFact.PAYER_ID));
            var careOrSupervision = of.apply(MedicalExpenseField.of(k, MedicalExpenseFact.CARE_OR_SUPERVISION));
            var kind = of.apply(MedicalExpenseField.of(k, MedicalExpenseFact.KIND));
            if (!allowedPayers.contains(e.getPayerId())) {
                errors.add(
                        Refusal.of(payer, "must be a person in the request who may claim medical expenses for them"));
            }
            if (e.getCareOrSupervision().isGreaterThan(e.getAmount())) {
                errors.add(Refusal.of(careOrSupervision, "must not be more than the medical expense amount"));
            } else if (e.getKind() != MedicalExpenseKind.OTHER
                    && e.getCareOrSupervision().isPositive()) {
                errors.add(
                        Refusal.of(
                                careOrSupervision,
                                "must be zero for attendant care or nursing home kinds (their allowed amount counts automatically)"));
            }
            if (e.getAmount().isPositive()) {
                if (e.getKind().requiresDisabilityTaxCredit() && !patientDisabled) {
                    errors.add(
                            Refusal.of(
                                    kind,
                                    "requires the patient to be eligible for the disability tax credit (s. 118.2(2)(b), (b.1))"));
                } else if (e.getKind().barsDisabilityAmount() && patientClaimsDisability) {
                    errors.add(
                            Refusal.of(
                                    kind,
                                    "cannot be claimed alongside the disability amount for the patient (s. 118.3(1)(c), (2)(b))"));
                }
            }
        }
    }

    private static boolean taxpayerClaims31600(PersonalTaxRequest.Taxpayer p) {
        if (!p.isDisability()
                || Boolean.FALSE.equals(p.findClaimsDisabilityAmount().orElse(null))) {
            return false;
        }
        boolean rotActive = p.getEmploymentIncomeOwedAtDeath().isPositive()
                && p.findRightsOrThingsReturn()
                        .map(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                        .orElse(true);
        if (!rotActive) {
            return true;
        }
        boolean finalZero = p.findFinalReturnClaims()
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findDisabilityAmount)
                .map(Money::isZero)
                .orElse(false);
        boolean rotZero = p.findRightsOrThingsReturn()
                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findDisabilityAmount)
                .map(Money::isZero)
                .orElse(false);
        return !(finalZero && rotZero);
    }

    private static boolean dependantClaims31800(
            List<PersonalTaxRequest.Taxpayer> people,
            PersonalTaxRequest.Dependant d,
            ClaimedDependant cd,
            int adultFromAge) {
        if (!d.isDisabilityTaxCredit()) {
            return false;
        }
        var claims = d.findClaims();
        if (claims.isPresent()) {
            var disId = claims.get().findDisabilityClaimantId().orElse(null);
            if (disId == null) {
                return false;
            }
            if ((cd.eligibleDependantClaimant() != null
                            && !cd.eligibleDependantClaimant().equals(disId))
                    || (cd.rightsOrThingsClaimant() != null
                            && !cd.rightsOrThingsClaimant().equals(disId))) {
                return false;
            }
            return people.stream()
                    .filter(p -> p.getId().equals(disId))
                    .findFirst()
                    .map(LimitRefusals::claimantDependantDisabilityPositive)
                    .orElse(false);
        }
        if (!mayHaveClaimedForThem(cd, adultFromAge)) {
            return false;
        }
        return people.stream()
                .filter(p -> cd.claimants().contains(p.getId()))
                .anyMatch(LimitRefusals::claimantDependantDisabilityPositive);
    }

    /**
     * s. 118.3(2)(a): a dependant for whom a claimant claimed or could have claimed s. 118(1)(b) ({@link
     * DependantClaimants#mayBeEligibleDependant}) or (d) (infirm).
     */
    static boolean mayHaveClaimedForThem(ClaimedDependant dependant, int adultFromAge) {
        return dependant.infirm() || DependantClaimants.mayBeEligibleDependant(dependant, adultFromAge);
    }

    private static boolean claimantDependantDisabilityPositive(PersonalTaxRequest.Taxpayer p) {
        boolean rotActive = p.getEmploymentIncomeOwedAtDeath().isPositive()
                && p.findRightsOrThingsReturn()
                        .map(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                        .orElse(true);
        if (!rotActive) {
            return true;
        }
        boolean finalZero = p.findFinalReturnClaims()
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findDisabilityAmountTransferredFromDependant)
                .map(Money::isZero)
                .orElse(false);
        boolean rotZero = p.findRightsOrThingsReturn()
                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findDisabilityAmountTransferredFromDependant)
                .map(Money::isZero)
                .orElse(false);
        return !(finalZero && rotZero);
    }
}
