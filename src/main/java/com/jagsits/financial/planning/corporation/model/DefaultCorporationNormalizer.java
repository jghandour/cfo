package com.jagsits.financial.planning.corporation.model;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.event.PlanDate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

class DefaultCorporationNormalizer implements CorporationNormalizer {

    @Override
    public Normalized<Corporation> normalize(
            Corporation corporation,
            Set<AccountId> taken,
            LocalDate startDate,
            Province province,
            List<PersonId> dependants) {
        Year startYear = Year.from(startDate);
        var added = new ArrayList<Warning>();
        var freeze = corporation
                .findFreeze()
                .filter(f -> f.getShareholders().isEmpty())
                .map(f -> {
                    added.add(Warning.of(
                            startYear,
                            "FREEZE_SHARES_ADDED",
                            List.of(corporation.getId()),
                            String.format(
                                    "%s's estate freeze names no one for its new common shares, so each dependant subscribes for"
                                            + " 100 of them for $100.",
                                    corporation.displayName())));
                    return f.withShareholders(dependants.stream()
                            .map(Corporation.Freeze::nominalSubscription)
                            .toList());
                });
        var businessIncome = corporation.getBusinessIncome();
        // An undated running cost runs from its taxation year's first day, as an undated business income accrues.
        var runningFrom = PlanDate.of(corporation.taxYearContaining(startDate).start());
        var normalized = corporation
                .withProvince(province)
                .withDividends(corporation.getDividends().stream()
                        .map(d -> d.withStarts(d.findStarts().orElse(PlanDate.of(startYear.atDay(1))))
                                .withAmount(d.getAmount().normalized(Growth.none())))
                        .toList())
                .withBusinessIncome(
                        businessIncome == null
                                ? null
                                : businessIncome.withAmount(
                                        businessIncome.getAmount().normalized(Growth.none())))
                .withRunningCosts(corporation.getRunningCosts().stream()
                        .map(r -> r.withStarts(r.findStarts().orElse(runningFrom))
                                .withAmount(r.getAmount().normalized(Growth.inflation())))
                        .toList());
        if (freeze.isPresent()) {
            normalized = normalized.withFreeze(freeze.get());
        }
        // What a shareholder owes it at the start is read against the start and its last year end before it (s.
        // 12(3)'s interest accrued by then).
        LocalDate lastYearEnd = corporation.taxYearContaining(startDate).start().minusDays(1);
        List<Account> started = corporation.getAccounts().stream()
                .map(a -> a instanceof DueFromShareholderAccount debt ? debt.startingOn(startDate, lastYearEnd) : a)
                .toList();
        var flagged = CashAccount.withCashFlowAccount(started);
        if (flagged.isPresent()) {
            return Normalized.<Corporation>builder()
                    .value(normalized.withAccounts(flagged.get()))
                    .added(added)
                    .build();
        }
        var chequing =
                CashAccount.addedChequing(AccountId.unused(corporation.getId().value() + "-chequing", taken), null);
        added.add(Warning.of(
                startYear,
                "CHEQUING_ADDED",
                List.of(chequing.getId(), corporation.getId()),
                String.format(
                        "%s had no cash account, so a chequing account was added (%s): its income and payments go through it.",
                        corporation.displayName(), chequing.getId().value())));
        var accounts = Stream.concat(Stream.of(chequing), started.stream()).toList();
        return Normalized.<Corporation>builder()
                .value(normalized.withAccounts(accounts))
                .added(added)
                .build();
    }

    @Override
    public Normalized<Map<CorporationId, Province>> provinces(
            List<Corporation> corporations, Map<PersonId, Province> people, Set<Province> listed, Year startYear) {
        var derivation = new Provinces(
                corporations.stream().collect(toMap(Corporation::getId, identity())), people, listed, startYear);
        corporations.forEach(c -> derivation.of(c, new HashSet<>()));
        return Normalized.<Map<CorporationId, Province>>builder()
                .value(Collections.unmodifiableMap(derivation.provinces))
                .added(derivation.guesses)
                .build();
    }

    @RequiredArgsConstructor
    private static final class Provinces {
        private final Map<CorporationId, Corporation> corporations;
        private final Map<PersonId, Province> people;
        private final Set<Province> listed;
        private final Year startYear;
        private final Map<CorporationId, Province> provinces = new LinkedHashMap<>();
        private final List<Warning> guesses = new ArrayList<>();

        /**
         * Empty for a corporation among those {@code seen} on the way to it: corporations holding each other say
         * nothing of each other's province.
         */
        Optional<Province> of(Corporation corporation, Set<CorporationId> seen) {
            var id = corporation.getId();
            var known = Optional.ofNullable(provinces.get(id)).or(corporation::findProvince);
            if (known.isPresent()) {
                provinces.put(id, known.get());
                return known;
            }
            if (!seen.add(id)) {
                return Optional.empty();
            }
            var votes = new EnumMap<Province, BigDecimal>(Province.class);
            corporation.votes().forEach((holder, shares) -> {
                if (shares.signum() > 0) {
                    holderProvince(holder, seen).ifPresent(p -> votes.merge(p, shares, BigDecimal::add));
                }
            });
            var province = votes.entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .orElse(Province.DEFAULT);
            if (votes.size() > 1 || (votes.isEmpty() && !listed.stream().allMatch(Province.DEFAULT::equals))) {
                guesses.add(Warning.of(
                        startYear,
                        "PROVINCE_ASSUMED",
                        List.of(id),
                        String.format(
                                "%s gives no province, so it's taken to be in %s, where %s: give its province.",
                                corporation.displayName(),
                                province,
                                votes.isEmpty()
                                        ? "nothing says its shareholders live"
                                        : "the holders of most of its votes live")));
            }
            provinces.put(id, province);
            return Optional.of(province);
        }

        private Optional<Province> holderProvince(PartyId holder, Set<CorporationId> seen) {
            return switch (holder) {
                case PersonId person -> Optional.ofNullable(people.get(person));
                case CorporationId parent ->
                    Optional.ofNullable(corporations.get(parent)).flatMap(c -> of(c, seen));
                case TrustId _, UnresolvedId _ -> Optional.empty();
            };
        }
    }
}
