package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.planning.account.Account;
import java.util.List;
import java.util.stream.Stream;

class DefaultDrawdownNormalizer implements DrawdownNormalizer {

    @Override
    public Drawdown normalize(Drawdown drawdown, List<Account> accounts) {
        var registered = entries(accounts.stream().filter(Account::taxedOnWithdrawal));
        return drawdown.withSources(drawdown.findSources().orElseGet(() -> entries(accounts.stream())))
                .withIncomeTargets(drawdown.getIncomeTargets().stream()
                        .map(target -> target.withSources(target.findSources().orElse(registered)))
                        .toList());
    }

    private static List<FundingEntry> entries(Stream<Account> accounts) {
        return accounts.<FundingEntry>map(
                        a -> FundingEntry.Account.builder().accountId(a.getId()).build())
                .toList();
    }
}
