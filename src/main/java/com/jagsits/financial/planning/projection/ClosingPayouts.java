package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.projector.ClosingFreezeClasses;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * What closing corporations paid out to individual shareholders (wind-up dividends, paid-up capital returned, capital
 * gain or loss on their shares, and shareholder loans repaid before wind-up distributions), and any closing
 * corporation's freeze share classes at its closing day: found by running the plan and fed into the household's year
 * across {@link PaymentRounds} until settled.
 */
final class ClosingPayouts {

    private Map<CorporationId, List<CorporateYear.ClosingPayout>> payouts = Map.of();
    private Map<CorporationId, List<CorporateYear.ClosingLoan>> loans = Map.of();
    private Map<CorporationId, ClosingFreezeClasses> freezes = Map.of();

    Map<CorporationId, ClosingFreezeClasses> freezes() {
        return freezes;
    }

    ClosingPayouts copy() {
        var out = new ClosingPayouts();
        out.payouts = payouts;
        out.loans = loans;
        out.freezes = freezes;
        return out;
    }

    List<HouseholdFlow.Scheduled> flows(
            Year year,
            DatedPlan plan,
            Map<CorporationId, TosiFree> tosiFree,
            HouseholdTax tax,
            AccountId cashFlowAccountId) {
        if (payouts.isEmpty() && loans.isEmpty()) {
            return List.of();
        }
        var flows = new ArrayList<HouseholdFlow.Scheduled>();
        var request = plan.request();
        var events = plan.events();
        for (var list : loans.values()) {
            for (var loan : list) {
                if (!Year.from(loan.date()).equals(year)
                        || request.findTaxpayer(loan.shareholderId()).isEmpty()
                        || Year.from(events.getDeath(loan.shareholderId())).isBefore(year)) {
                    continue;
                }
                flows.add(HouseholdFlow.Deposit.builder()
                        .date(loan.date())
                        .amount(loan.amount())
                        .toAccountId(targetAccount(request, loan.shareholderId(), cashFlowAccountId))
                        .reason(HouseholdFlow.Reason.LOAN_REPAYMENT)
                        .origin(FlowOrigin.MANDATORY)
                        .character(TaxCharacter.NON_TAXABLE)
                        .loanAccountId(loan.loanAccountId())
                        .payerId(loan.corporationId())
                        .build());
            }
        }
        for (var list : payouts.values()) {
            for (var payout : list) {
                if (!Year.from(payout.date()).equals(year)) {
                    continue;
                }
                var taxpayer = request.findTaxpayer(payout.personId());
                if (taxpayer.isPresent()) {
                    if (Year.from(events.getDeath(payout.personId())).isBefore(year)) {
                        continue;
                    }
                } else {
                    var dependant = request.findDependant(payout.personId());
                    if (dependant.isEmpty()
                            || dependant.get().ageIn(year) < 0
                            || !dependant.get().isAliveIn(year)) {
                        continue;
                    }
                }
                AccountId target = targetAccount(request, payout.personId(), cashFlowAccountId);
                if (payout.paidUpCapitalReturned().isPositive()) {
                    flows.add(HouseholdFlow.Deposit.builder()
                            .date(payout.date())
                            .amount(payout.paidUpCapitalReturned())
                            .toAccountId(target)
                            .reason(HouseholdFlow.Reason.WIND_UP_CAPITAL)
                            .origin(FlowOrigin.MANDATORY)
                            .character(TaxCharacter.NON_TAXABLE)
                            .build());
                }
                for (var type : List.of(DividendType.CAPITAL, DividendType.ELIGIBLE, DividendType.NON_ELIGIBLE)) {
                    Money amount = payout.dividends().amountOf(type);
                    if (!amount.isPositive()) {
                        continue;
                    }
                    flows.add(HouseholdFlow.Income.builder()
                            .date(payout.date())
                            .amount(amount)
                            .toAccountId(target)
                            .personId(payout.personId())
                            .payerId(payout.corporationId())
                            .gross(amount)
                            .withheld(Money.ZERO)
                            .deductions(TaxableAmounts.NONE)
                            .origin(FlowOrigin.MANDATORY)
                            .character(TaxCharacter.of(type))
                            .build());
                    if (taxpayer.isPresent()
                            && !getRequired(tosiFree, payout.corporationId())
                                    .isFree(payout.personId(), payout.date())) {
                        tax.addSplit(year, payout.personId(), SplitDividends.of(type, amount));
                    }
                }
                if (!payout.shareGainOrLoss().isZero()) {
                    flows.add(HouseholdFlow.DeemedIncome.builder()
                            .date(payout.date())
                            .amount(payout.shareGainOrLoss())
                            .personId(payout.personId())
                            .character(TaxCharacter.CAPITAL_GAIN)
                            .build());
                }
            }
        }
        return flows;
    }

    RoundChange recap(
            PlanRun run, DatedPlan plan, @Nullable Supplier<Map<CorporationId, ClosingFreezeClasses>> freezeSupplier) {
        var nextPayouts = new LinkedHashMap<CorporationId, List<CorporateYear.ClosingPayout>>();
        var nextLoans = new LinkedHashMap<CorporationId, List<CorporateYear.ClosingLoan>>();
        for (var cy : run.corporations()) {
            cy.corporations().forEach((id, corp) -> {
                if (!corp.closingPayouts().isEmpty()) {
                    nextPayouts.put(id, corp.closingPayouts());
                }
                if (!corp.closingLoans().isEmpty()) {
                    nextLoans.put(id, corp.closingLoans());
                }
            });
        }
        var change = RoundChange.NONE;
        if (!Objects.equals(payouts, nextPayouts)) {
            change = change.plus(payoutDiff(payouts, nextPayouts));
            payouts = Map.copyOf(nextPayouts);
        }
        if (!Objects.equals(loans, nextLoans)) {
            change = change.plus(loanDiff(loans, nextLoans));
            loans = Map.copyOf(nextLoans);
        }
        if (freezeSupplier != null) {
            var nextFreezes = Map.copyOf(freezeSupplier.get());
            if (!Objects.equals(freezes, nextFreezes)) {
                for (var c : plan.request().getCorporations()) {
                    var id = c.getId();
                    if (!Objects.equals(freezes.get(id), nextFreezes.get(id))) {
                        plan.events().findClosing(id).ifPresent(day -> {
                            // Trigger another round so the closing uses the updated freeze classes.
                        });
                    }
                }
                Year firstClosing = plan.request().getCorporations().stream()
                        .filter(c -> !Objects.equals(freezes.get(c.getId()), nextFreezes.get(c.getId())))
                        .flatMap(c -> plan.events().findClosing(c.getId()).stream())
                        .map(Year::from)
                        .min(Year::compareTo)
                        .orElse(plan.timeline().getStartYear());
                change = change.plus(RoundChange.of(firstClosing, Money.CENT));
                freezes = nextFreezes;
            }
        }
        return change;
    }

    private static RoundChange payoutDiff(
            Map<CorporationId, List<CorporateYear.ClosingPayout>> before,
            Map<CorporationId, List<CorporateYear.ClosingPayout>> after) {
        var change = RoundChange.NONE;
        var ids = new java.util.LinkedHashSet<CorporationId>(before.keySet());
        ids.addAll(after.keySet());
        for (var id : ids) {
            var a = indexPayouts(before.getOrDefault(id, List.of()));
            var b = indexPayouts(after.getOrDefault(id, List.of()));
            var people = new java.util.LinkedHashSet<PersonId>(a.keySet());
            people.addAll(b.keySet());
            for (var p : people) {
                var x = a.get(p);
                var y = b.get(p);
                if (Objects.equals(x, y)) {
                    continue;
                }
                Year year = Year.from(requireNonNull(y != null ? y : x).date());
                Money diff = payoutAmount(y).minus(payoutAmount(x)).abs().max(Money.CENT);
                change = change.plus(RoundChange.of(year, diff));
            }
        }
        return change;
    }

    private static RoundChange loanDiff(
            Map<CorporationId, List<CorporateYear.ClosingLoan>> before,
            Map<CorporationId, List<CorporateYear.ClosingLoan>> after) {
        var change = RoundChange.NONE;
        var ids = new java.util.LinkedHashSet<CorporationId>(before.keySet());
        ids.addAll(after.keySet());
        for (var id : ids) {
            var a = indexLoans(before.getOrDefault(id, List.of()));
            var b = indexLoans(after.getOrDefault(id, List.of()));
            var accounts = new java.util.LinkedHashSet<AccountId>(a.keySet());
            accounts.addAll(b.keySet());
            for (var acc : accounts) {
                var x = a.get(acc);
                var y = b.get(acc);
                if (Objects.equals(x, y)) {
                    continue;
                }
                Year year = Year.from(requireNonNull(y != null ? y : x).date());
                Money diff = (y != null ? y.amount() : Money.ZERO)
                        .minus(x != null ? x.amount() : Money.ZERO)
                        .abs()
                        .max(Money.CENT);
                change = change.plus(RoundChange.of(year, diff));
            }
        }
        return change;
    }

    private static Map<PersonId, CorporateYear.ClosingPayout> indexPayouts(List<CorporateYear.ClosingPayout> list) {
        var map = new LinkedHashMap<PersonId, CorporateYear.ClosingPayout>();
        list.forEach(p -> map.put(p.personId(), p));
        return map;
    }

    private static Map<AccountId, CorporateYear.ClosingLoan> indexLoans(List<CorporateYear.ClosingLoan> list) {
        var map = new LinkedHashMap<AccountId, CorporateYear.ClosingLoan>();
        list.forEach(l -> map.put(l.loanAccountId(), l));
        return map;
    }

    private static Money payoutAmount(CorporateYear.@Nullable ClosingPayout p) {
        return p == null
                ? Money.ZERO
                : p.paidUpCapitalReturned()
                        .plus(p.dividends().total())
                        .plus(p.shareGainOrLoss().abs());
    }

    private static AccountId targetAccount(ProjectionRequest request, PersonId personId, AccountId cashFlowAccountId) {
        return CashAccount.findSoleCashAccount(request.getAccounts(), personId)
                .map(Account::getId)
                .orElse(cashFlowAccountId);
    }
}
