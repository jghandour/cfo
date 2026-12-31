package com.jagsits.financial.planning.household.account;

import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

class DefaultHouseholdAccountsNormalizer implements HouseholdAccountsNormalizer {

    @Override
    public Normalized<List<Account>> normalize(
            List<Account> accounts, Taxpayer owner, Set<PersonId> taxpayers, Set<AccountId> taken, Year startYear) {
        var flagged = CashAccount.withCashFlowAccount(
                accounts, c -> c.findOwnerId().filter(taxpayers::contains).isPresent());
        if (flagged.isPresent()) {
            return Normalized.of(flagged.get());
        }
        var chequing = CashAccount.addedChequing(AccountId.unused("chequing", taken), owner.getId());
        var added = Warning.of(
                startYear,
                "CHEQUING_ADDED",
                List.of(chequing.getId(), owner.getId()),
                String.format(
                        "The household had no cash account, so a chequing account was added for %s (%s): pay, refunds and "
                                + "payments without an account go there.",
                        owner.displayName(), chequing.getId().value()));
        return Normalized.<List<Account>>builder()
                .value(Stream.concat(Stream.of(chequing), accounts.stream()).toList())
                .added(List.of(added))
                .build();
    }
}
