package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.debt.CorporateDebt;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.property.Property;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpeningAssetsAndEstateTaxTest {

    @Test
    void corporationOpeningAssetsIncludesHistoricalPropertiesAndExcludesFuturePropertiesAndDebts() {
        var startDate = LocalDate.parse("2026-01-01");
        var corp = Corporation.builder()
                .id(CorporationId.of("holdco"))
                .name("HoldCo")
                .accounts(List.of(ChequingAccount.builder()
                        .id(AccountId.of("cash"))
                        .balance(Money.of(100_000))
                        .build()))
                .properties(List.of(
                        Property.builder()
                                .id(PropertyId.of("historical"))
                                .value(Money.of(500_000))
                                .acquired(PlanDate.Date.builder()
                                        .date(LocalDate.parse("2020-06-01"))
                                        .build())
                                .build(),
                        Property.builder()
                                .id(PropertyId.of("future-prop"))
                                .value(Money.of(300_000))
                                .acquired(PlanDate.Date.builder()
                                        .date(LocalDate.parse("2028-01-01"))
                                        .build())
                                .build()))
                .debts(List.of(
                        CorporateDebt.builder()
                                .id(DebtId.of("existing-debt"))
                                .balance(Money.of(200_000))
                                .build(),
                        CorporateDebt.builder()
                                .id(DebtId.of("future-debt"))
                                .balance(Money.of(150_000))
                                .advanced(PlanDate.Date.builder()
                                        .date(LocalDate.parse("2027-01-01"))
                                        .build())
                                .build()))
                .build();

        // 100k cash + 500k historical property - 200k existing debt = 400k (future property & debt excluded)
        assertThat(corp.openingAssets(startDate, null)).isEqualTo(Money.of(400_000));
    }

    @Test
    void flowAmountsTotalTaxIncludesNonSharesEstateTax() {
        var flows = FlowAmounts.NONE.toBuilder()
                .personalTax(Money.of(1_000))
                .sharesEstateTax(Money.of(500))
                .estateTax(Money.of(250))
                .build();
        assertThat(flows.totalTax()).isEqualTo(Money.of(1_750));
    }
}
