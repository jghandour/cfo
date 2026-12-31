package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.AccountId;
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
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Annual parental gift transferred from the household into a child dependant's account (leaving any child-benefit
 * transfers to that account unchanged).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class ChildGift implements DecisionVariable {

    @NotNull
    @NotBlank
    AccountId accountId;

    @NotEmpty
    @Builder.Default
    @Given
    List<@NotNull @PositiveOrZero Money> amounts = List.of();

    @Override
    public int size() {
        return amounts.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var amount = amounts.get(choice - 1);
        var plan = variant.plan();
        var budget = plan.getBudget();
        var parental =
                budget.getTransfers().stream().filter(this::isParentalGift).toList();
        var updated = new ArrayList<Transfer>();
        for (var transfer : budget.getTransfers()) {
            if (!isParentalGift(transfer)) {
                updated.add(transfer);
            }
        }
        if (amount.isPositive()) {
            if (parental.size() == 1
                    && parental.getFirst().getAmount().findValue().isPresent()) {
                var existing = parental.getFirst();
                updated.add(existing.withAmount(existing.getAmount().withFixedValue(amount)));
            } else {
                var template = parental.isEmpty() ? null : parental.getFirst();
                var starts = template != null && template.findStarts().isPresent()
                        ? template.findStarts().get()
                        : defaultStart(plan, variant);
                updated.add(Transfer.builder()
                        .id(DependantOptions.uniqueTransferId(updated, "child-gift-" + accountId.value()))
                        .name("Gift to child")
                        .amount(PlanAmount.Fixed.builder().value(amount).build())
                        .frequency(Frequency.YEARLY)
                        .starts(starts)
                        .ends(template != null ? template.findEnds().orElse(null) : null)
                        .fromAccountId(
                                template != null ? template.findFromAccountId().orElse(null) : null)
                        .toAccountId(accountId)
                        .build());
            }
        }
        return variant.toBuilder()
                .plan(plan.withBudget(budget.withTransfers(updated)))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withAmounts(choice == 0 ? List.of() : List.of(amounts.get(choice - 1)));
    }

    private boolean isParentalGift(Transfer transfer) {
        return transfer.getToAccountId().equals(accountId)
                && !(transfer.getAmount() instanceof PlanAmount.ChildBenefits);
    }

    private PlanDate defaultStart(ProjectionRequest plan, Variant variant) {
        LocalDate planStart =
                plan.findStartDate().orElseGet(() -> variant.startYear().atDay(1));
        Account account = plan.getAccounts().stream()
                .filter(a -> a.getId().equals(accountId))
                .findFirst()
                .orElse(null);
        if (account == null) {
            return PlanDate.of(planStart);
        }
        boolean adultOnly = switch (account) {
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
        if (adultOnly) {
            LocalDate adultStart = account.findOwnerId()
                    .flatMap(plan::findDependant)
                    .map(Dependant::getBirthDate)
                    .map(b -> LocalDate.of(b.getYear() + 18, 1, 1))
                    .filter(d -> d.isAfter(planStart))
                    .orElse(planStart);
            return PlanDate.of(adultStart);
        }
        return PlanDate.of(planStart);
    }
}
