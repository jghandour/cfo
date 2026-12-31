package com.jagsits.financial.planning.account;

import com.jagsits.financial.planning.common.AccountType;
import java.util.List;
import java.util.stream.Stream;

/** One account of each kind a request enters, with nothing else set. */
public final class AccountKinds {

    private static final List<Account> KINDS = List.of(
            ChequingAccount.builder().build(),
            SavingsAccount.builder().build(),
            NonRegisteredAccount.builder().build(),
            TfsaAccount.builder().build(),
            FhsaAccount.builder().build(),
            RespAccount.builder().build(),
            RrspAccount.builder().build(),
            GroupRrspAccount.builder().build(),
            SpousalRrspAccount.builder().build(),
            LiraAccount.builder().build(),
            LifAccount.builder().build(),
            ShareholderLoanAccount.builder().build(),
            DueFromShareholderAccount.builder().build());

    private AccountKinds() {}

    static List<Account> kinds() {
        return KINDS;
    }

    public static List<AccountType> taxedOnWithdrawal() {
        return KINDS.stream()
                .filter(Account::taxedOnWithdrawal)
                .flatMap(kind -> Stream.of(kind.getType(), kind.convertedType()))
                .distinct()
                .toList();
    }
}
