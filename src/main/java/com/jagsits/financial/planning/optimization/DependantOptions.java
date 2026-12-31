package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.TransferId;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.account.LockedInAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.account.SpousalRrspAccount;
import com.jagsits.financial.planning.account.TfsaAccount;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Decisions for dependants and RESPs: RESP annual contribution mode (none, regular annual CESG, CESG catch-up), RESP
 * educational assistance payment drawdown policy during school years, and annual parental gifts to each child
 * dependant's account.
 */
final class DependantOptions {

    private static final List<BigDecimal> GIFT_SCALES =
            Stream.of("0", "0.5", "1.5", "2").map(BigDecimal::new).toList();
    private static final List<Money> DEFAULT_TAXABLE_GIFTS =
            List.of(Money.of(2_500), Money.of(5_000), Money.of(10_000), Money.of(25_000));
    private static final List<Money> DEFAULT_REGISTERED_GIFTS = List.of(Money.of(2_500), Money.of(5_000));

    private DependantOptions() {}

    static List<Offer> offers(ProjectionRequest sent, Variant base, PlanCalendar calendar, RespRules respRules) {
        var plan = calendar.normalized();
        var offers = new ArrayList<Offer>();
        for (var account : plan.getAccounts()) {
            if (account instanceof RespAccount resp) {
                respContribution(resp, sent, plan, base.startYear(), respRules).ifPresent(offers::add);
                respEapDrawdown(resp, plan).ifPresent(offers::add);
                continue;
            }
            var child =
                    account.findOwnerId().flatMap(plan::findDependant).filter(d -> d.getType() == Dependant.Type.CHILD);
            if (child.isPresent()) {
                childGift(account, child.get(), sent, base.lastYear()).ifPresent(offers::add);
            }
        }
        return offers;
    }

    private static Optional<Offer> respContribution(
            RespAccount resp, ProjectionRequest sent, ProjectionRequest plan, Year startYear, RespRules respRules) {
        boolean anyCesgEligible = resp.getBeneficiaryIds().stream()
                .flatMap(id -> plan.findDependant(id).stream())
                .filter(d -> d.getType() == Dependant.Type.CHILD)
                .anyMatch(d -> {
                    Year lastCesgYear = Year.from(d.getBirthDate()).plusYears(respRules.cesgMaxAgeAtPrevYearEnd() + 1L);
                    Money prior = resp.getLifetimeContributionsByBeneficiary().getOrDefault(d.getId(), Money.ZERO);
                    return !lastCesgYear.isBefore(startYear) && prior.isLessThan(respRules.lifetimeContributionLimit());
                });
        if (!anyCesgEligible) {
            return Optional.empty();
        }
        var existing = sent.getBudget().getTransfers().stream()
                .filter(t -> t.getToAccountId().equals(resp.getId()))
                .toList();
        Optional<RespContribution.Mode> own = existing.isEmpty()
                ? Optional.of(RespContribution.Mode.NONE)
                : existing.size() == 1 && existing.getFirst().getAmount() instanceof PlanAmount.CesgMaximum cm
                        ? Optional.of(
                                cm.isCatchUp()
                                        ? RespContribution.Mode.CESG_CATCH_UP
                                        : RespContribution.Mode.ANNUAL_CESG)
                        : Optional.empty();
        var offered = Arrays.stream(RespContribution.Mode.values())
                .filter(m -> own.filter(m::equals).isEmpty())
                .toList();
        if (offered.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Offer.builder()
                .values(RespContribution.builder()
                        .accountId(resp.getId())
                        .modes(offered)
                        .build())
                .own(RespContribution.builder()
                        .accountId(resp.getId())
                        .modes(own.map(List::of).orElse(List.of()))
                        .build())
                .build());
    }

    private static Optional<Offer> respEapDrawdown(RespAccount resp, ProjectionRequest plan) {
        boolean anySchoolYears = resp.getBeneficiaryIds().stream()
                .flatMap(id -> plan.findDependant(id).stream())
                .anyMatch(d -> !d.getSchool().isEmpty());
        if (!anySchoolYears) {
            return Optional.empty();
        }
        var own = resp.getEapDrawdown();
        var offered = Arrays.stream(RespAccount.EapDrawdown.values())
                .filter(p -> p != own)
                .toList();
        return Optional.of(Offer.builder()
                .values(RespEapDrawdown.builder()
                        .accountId(resp.getId())
                        .policies(offered)
                        .build())
                .own(RespEapDrawdown.builder()
                        .accountId(resp.getId())
                        .policies(List.of(own))
                        .build())
                .build());
    }

    private static Optional<Offer> childGift(Account account, Dependant child, ProjectionRequest sent, Year lastYear) {
        boolean adultRegistered = switch (account) {
            case TfsaAccount _ -> true;
            case FhsaAccount _ -> true;
            case NonRegisteredAccount _ -> false;
            case RespAccount _ -> false;
            case RrspAccount _ -> false;
            case SpousalRrspAccount _ -> false;
            case LockedInAccount _ -> false;
            case CashAccount _ -> false;
            case ShareholderLoanAccount _ -> false;
            case DueFromShareholderAccount _ -> false;
        };
        if (adultRegistered && Year.from(child.getBirthDate()).plusYears(18).isAfter(lastYear)) {
            return Optional.empty();
        }
        var defaults = adultRegistered ? DEFAULT_REGISTERED_GIFTS : DEFAULT_TAXABLE_GIFTS;
        var parental = sent.getBudget().getTransfers().stream()
                .filter(t -> t.getToAccountId().equals(account.getId())
                        && !(t.getAmount() instanceof PlanAmount.ChildBenefits))
                .toList();
        if (parental.isEmpty()) {
            return Optional.of(Offer.builder()
                    .values(ChildGift.builder()
                            .accountId(account.getId())
                            .amounts(defaults)
                            .build())
                    .own(ChildGift.builder()
                            .accountId(account.getId())
                            .amounts(List.of(Money.ZERO))
                            .build())
                    .ownAt(0)
                    .build());
        }
        if (parental.size() == 1) {
            var value = parental.getFirst().getAmount().findValue().filter(Money::isPositive);
            if (value.isPresent()) {
                Money own = value.get();
                var amounts = GIFT_SCALES.stream()
                        .map(f -> own.times(f).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .toList();
                return Optional.of(Offer.builder()
                        .values(ChildGift.builder()
                                .accountId(account.getId())
                                .amounts(amounts)
                                .build())
                        .own(ChildGift.builder()
                                .accountId(account.getId())
                                .amounts(List.of(own))
                                .build())
                        .ownAt(Offer.place(amounts, own))
                        .build());
            }
        }
        var initialDefaults = new ArrayList<Money>();
        initialDefaults.add(Money.ZERO);
        initialDefaults.addAll(defaults);
        return Optional.of(Offer.builder()
                .values(ChildGift.builder()
                        .accountId(account.getId())
                        .amounts(initialDefaults)
                        .build())
                .own(ChildGift.builder()
                        .accountId(account.getId())
                        .amounts(List.of())
                        .build())
                .build());
    }

    static TransferId uniqueTransferId(List<Transfer> existing, String base) {
        Set<TransferId> used = existing.stream().map(Transfer::getId).collect(Collectors.toSet());
        var candidate = TransferId.of(base);
        if (!used.contains(candidate)) {
            return candidate;
        }
        int suffix = 2;
        while (used.contains(TransferId.of(base + "-" + suffix))) {
            suffix++;
        }
        return TransferId.of(base + "-" + suffix);
    }
}
