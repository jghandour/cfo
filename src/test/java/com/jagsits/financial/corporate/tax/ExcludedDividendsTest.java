package com.jagsits.financial.corporate.tax;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** s. 112(3.01) on each dividend: left out only where both tests hold (the tests at their edges: ShareLossTest). */
class ExcludedDividendsTest {

    private static final Rate SMALL_HOLDING_THRESHOLD = CapitalPropertyBeanConfig.capitalPropertyRules(
                    ReferenceDataTestUtils.of())
            .file()
            .getSmallHoldingThreshold();

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId PREFERRED = ShareClassId.of("preferred");

    /** 1,000 common and 100 preferred issued; HoldCo holds {@code common} and {@code preferred}, Alex 10 common. */
    private static Shareholdings payer(String common, String preferred) {
        return Shareholdings.builder()
                .corporationId(CorporationId.of("opco"))
                .shareClasses(List.of(
                        ShareClass.builder()
                                .id(COMMON)
                                .issuedShares(new BigDecimal(1000))
                                .build(),
                        ShareClass.builder()
                                .id(PREFERRED)
                                .issuedShares(new BigDecimal(100))
                                .build()))
                .shareholders(List.of(
                        holding(HOLDCO, COMMON, common),
                        holding(HOLDCO, PREFERRED, preferred),
                        holding(ALEX, COMMON, "10")))
                .build();
    }

    private static Shareholding holding(PartyId holder, ShareClassId shareClass, String shares) {
        return Shareholding.builder()
                .holderId(holder)
                .shareClassId(shareClass)
                .shares(new BigDecimal(shares))
                .build();
    }

    @Test
    void eachDividendLeftOutOnlyWhereBothHold() {
        var disposition = LocalDate.parse("2027-12-31");
        var small = DividendOnShares.builder()
                .date(LocalDate.parse("2027-03-01"))
                .amount(Money.of(100))
                .payerShareholdings(payer("50", "5"))
                .build();
        var large = small.withPayerShareholdings(payer("60", "5")).withAmount(Money.of(20));
        var noFacts = small.withPayerShareholdings(null).withAmount(Money.of(3));
        var dividends = List.of(small, large, noFacts);

        assertThat(ExcludedDividends.counted(
                        Money.of(7),
                        dividends,
                        HOLDCO,
                        disposition.minusDays(365),
                        disposition,
                        SMALL_HOLDING_THRESHOLD))
                .isEqualTo(Money.of(30));
        assertThat(ExcludedDividends.counted(
                        Money.of(7),
                        dividends,
                        HOLDCO,
                        disposition.minusDays(364),
                        disposition,
                        SMALL_HOLDING_THRESHOLD))
                .isEqualTo(Money.of(130));
        assertThat(ExcludedDividends.all(Money.of(7), dividends)).isEqualTo(Money.of(130));
    }
}
