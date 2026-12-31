package com.jagsits.financial.planning.household.account;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.funding.LifConversion;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * December 31 of the year the account's converts falls in, so its first RRIF or LIF year with a minimum is the next
 * (ITA s. 146.3(1) "minimum amount": nil "for the year in which the fund was entered into"): an RRSP's no later than
 * the year the owner turns 71 (s. 146(2)(b.4)); a LIRA's not before the year its jurisdiction allows and not after an
 * RRSP must convert. A conversion that follows another's is dated once that one is (validation refuses a loop); one
 * whose date doesn't come in the plan converts as late as allowed. None for an account whose owner dies first, in its
 * year (deaths are December 31 too, and the account is settled at the death as what it was) or before.
 */
@RequiredArgsConstructor
class DefaultAccountConversions implements AccountConversions {

    private static final Year AS_LATE_AS_ALLOWED = Year.of(Year.MAX_VALUE);

    private final RrspRules rrspRules;
    private final WithdrawalLimitsCalculator withdrawalLimits;

    @Override
    public List<LifeEvent> of(
            List<Account> accounts, DrawdownPolicy policy, Timeline timeline, List<LifeEvent> events) {
        var converting =
                accounts.stream().filter(a -> a.becomesRrif() || a.becomesLif()).toList();
        var ids = converting.stream().map(Account::getId).toList();
        var people = LifeEvents.of(events);
        var dated = new LinkedHashMap<AccountId, LifeEvent>();
        var never = new HashSet<AccountId>();
        while (dated.size() + never.size() < converting.size()) {
            var known = LifeEvents.of(
                    Stream.concat(events.stream(), dated.values().stream()).toList());
            var datedBefore = Set.copyOf(dated.keySet());
            var neverBefore = Set.copyOf(never);
            for (var account : converting) {
                var converts = findConverts(account, policy);
                boolean waits = converts.map(c -> c.followed() instanceof PlanDate.Conversion conversion
                                && ids.contains(conversion.getAccountId())
                                && !datedBefore.contains(conversion.getAccountId())
                                && !neverBefore.contains(conversion.getAccountId()))
                        .orElse(false);
                var id = account.getId();
                if (!dated.containsKey(id) && !never.contains(id) && !waits) {
                    var conversion = conversion(
                            account,
                            converts.flatMap(c -> c.findFirstDay(known))
                                    .map(Year::from)
                                    .orElse(AS_LATE_AS_ALLOWED),
                            timeline,
                            people);
                    if (people.findDeath(account.getOwnerId())
                            .orElse(LocalDate.MAX)
                            .isAfter(conversion.date())) {
                        dated.put(id, conversion);
                    } else {
                        never.add(id);
                    }
                }
            }
            if (dated.size() == datedBefore.size() && never.size() == neverBefore.size()) {
                throw new IllegalStateException("Conversions waiting on each other: " + ids);
            }
        }
        return converting.stream()
                .map(Account::getId)
                .filter(dated::containsKey)
                .map(id -> getRequired(dated, id))
                .toList();
    }

    /**
     * @param wanted the year the plan converts it in (a LIF's not before its earliest), none after the latest
     */
    private LifeEvent conversion(Account account, Year wanted, Timeline timeline, LifeEvents people) {
        var owner = timeline.findPerson(account.getOwnerId());
        LocalDate birthDate = owner.map(Taxpayer::getBirthDate)
                .orElseGet(() -> people.findBirthDate(account.getOwnerId()).orElseThrow());
        Year last = Year.from(birthDate).plusYears(rrspRules.latestConversionAge());
        if (account.becomesRrif()) {
            return LifeEvent.RrifConversion.builder()
                    .accountId(account.getId())
                    .date(december31(wanted.isBefore(last) ? wanted : last))
                    .build();
        }
        var jurisdiction = account.getLockedInJurisdiction();
        Year earliest = earliestLifYear(
                owner.orElseThrow(), jurisdiction, account.findLockedInFund().orElse(null), timeline);
        Year year = wanted.isBefore(earliest) ? earliest : wanted;
        return LifeEvent.LifConversion.builder()
                .accountId(account.getId())
                .date(december31(year.isBefore(last) ? year : last))
                .build();
    }

    /** The first year the owner's jurisdiction lets a LIF be held, as the calculator has it, asked in the plan's first. */
    private Year earliestLifYear(
            Taxpayer owner, LockedInJurisdiction jurisdiction, @Nullable String fund, Timeline timeline) {
        return LockedInRequests.unlocking(withdrawalLimits, owner, jurisdiction, fund, timeline.getStartYear())
                .earliestLifYear();
    }

    private static LocalDate december31(Year year) {
        return year.atMonth(Month.DECEMBER).atEndOfMonth();
    }

    private static Optional<PlanDate> findConverts(Account account, DrawdownPolicy policy) {
        return account.becomesRrif()
                ? Optional.ofNullable(policy.rrifConversions().get(account.getId()))
                : policy.lifConversions().stream()
                        .filter(c -> c.accountId().equals(account.getId()))
                        .findFirst()
                        .flatMap(LifConversion::findConverts);
    }
}
