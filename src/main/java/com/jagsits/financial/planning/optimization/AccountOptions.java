package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.account.LockedInRequests;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** When each RRSP and LIRA may convert, and whether a locked-in account may unlock. */
final class AccountOptions {

    private AccountOptions() {}

    /**
     * Each account's conversion ages, beside the owner's retirement and the latest the RRSP rules allow: an RRSP's
     * {@link OptionAges#rrifConversions}; a LIRA's also the earliest age its jurisdiction lets the owner hold a LIF, as
     * the withdrawal limits calculator has it (lifAges), which the projection holds a conversion to where it's later.
     */
    static List<Offer> offers(
            Variant base,
            PlanCalendar calendar,
            OptionAges ages,
            RrspRules rrspRules,
            WithdrawalLimitsCalculator withdrawalLimits) {
        var plan = calendar.normalized();
        var offers = new ArrayList<Offer>();
        for (var account : plan.getAccounts()) {
            var owner = account.findOwnerId().flatMap(plan::findTaxpayer);
            // One that doesn't convert, or already converted before the plan starts.
            if (owner.isEmpty()
                    || account.convertedType() == account.getType()
                    || calendar.events().isConverted(account.getId(), base.startYear())) {
                continue;
            }
            List<PlanDate> own = plan.getDrawdown().getConversions().stream()
                    .filter(r -> r.getAccountId().equals(account.getId()))
                    .flatMap(r -> Optional.ofNullable(r.getConverts()).stream())
                    .toList();
            var offered = conversionDates(
                    owner.get(),
                    account,
                    account.becomesRrif()
                            ? ages.rrifConversions()
                            : lifAges(withdrawalLimits, owner.get(), account, base.startYear(), ages),
                    base.startYear(),
                    calendar,
                    rrspRules);
            if (!offered.isEmpty()) {
                offers.add(
                        account.becomesRrif()
                                ? RrifConversion.open(account.getId(), offered, own)
                                : LifConversion.open(account.getId(), offered, own));
            }
            if (account.lockedIn()) {
                LifUnlock.open(account, plan).ifPresent(offers::add);
            }
        }
        return offers;
    }

    private static List<Integer> lifAges(
            WithdrawalLimitsCalculator withdrawalLimits, Taxpayer owner, Account account, Year start, OptionAges ages) {
        var jurisdiction = account.getLockedInJurisdiction();
        int earliest = LockedInRequests.unlocking(
                                withdrawalLimits,
                                owner,
                                jurisdiction,
                                account.findLockedInFund().orElse(null),
                                start)
                        .earliestLifYear()
                        .getValue()
                - owner.getBirthDate().getYear();
        return Stream.concat(Stream.of(earliest), ages.rrifConversions().stream())
                .distinct()
                .toList();
    }

    /**
     * When an account of the owner's may convert: at their retirement and at each age, then at the latest the RRSP
     * rules allow, each falling from the plan's first year to that latest one or the year before the owner's death
     * (an account doesn't convert in the year its owner dies), one a year (the conversion's), but the year it converts
     * in the plan.
     */
    private static List<PlanDate> conversionDates(
            Taxpayer owner,
            Account account,
            List<Integer> ages,
            Year start,
            PlanCalendar calendar,
            RrspRules rrspRules) {
        int latest = rrspRules.latestConversionAge();
        var born = Year.from(owner.getBirthDate());
        var maturity = born.plusYears(latest);
        var lastAlive = Year.from(calendar.events().getDeath(owner.getId())).minusYears(1);
        var deadline = lastAlive.isBefore(maturity) ? lastAlive : maturity;
        var years = new LinkedHashMap<Year, PlanDate>();
        years.put(
                Year.from(calendar.events().getRetirement(owner.getId())),
                PlanDate.Retirement.builder().personId(owner.getId()).build());
        Stream.concat(ages.stream(), Stream.of(latest))
                .forEach(age -> years.putIfAbsent(
                        born.plusYears(age),
                        PlanDate.Age.builder().personId(owner.getId()).age(age).build()));
        return years.entrySet().stream()
                .filter(e -> !e.getKey().isBefore(start)
                        && !e.getKey().isAfter(deadline)
                        && !calendar.events().convertsIn(account.getId(), e.getKey()))
                .map(Map.Entry::getValue)
                .toList();
    }
}
