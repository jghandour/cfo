package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * An opening's accounts written out read back the same, the CDA's gains part included when it's nil; each dollar line
 * read at its precision; the CDA's capital dividends received and paid left out what the account leaves of its other
 * parts.
 */
class NotionalAccountsTest implements WithAssertions {

    @Test
    void aNilGainsPartReadsBackNil() {
        var accounts = NotionalAccounts.NONE.toBuilder().cda(Money.of(100)).build();
        var json = Json.mapper().writeValueAsString(accounts);
        assertThat(Json.mapper().readValue(json, NotionalAccounts.class)).isEqualTo(accounts);
    }

    @Test
    void aGainsPartLeftOutIsTheWholeCda() {
        var accounts = Json.mapper().readValue("{\"cda\": 100}", NotionalAccounts.class);
        assertThat(accounts.cdaNetGains()).isEqualTo(Money.of(100));
    }

    @Test
    void theDollarLinesReadInDollars() {
        var accounts = Json.mapper()
                .readValue(
                        "{\"grip\": 10.40, \"eligibleRdtoh\": 10.50, \"nonEligibleRdtoh\": 3.49}",
                        NotionalAccounts.class);
        assertThat(List.of(accounts.grip(), accounts.eligibleRdtoh(), accounts.nonEligibleRdtoh()))
                .containsExactly(Money.of(10), Money.of(11), Money.of(3));
    }

    @Test
    void capitalDividendsLeftOutAreWhatTheAccountLeaves() {
        var received = Json.mapper()
                .readValue("{\"cda\": 100, \"cdaNetGains\": 60, \"cdaLifeInsurance\": -5}", NotionalAccounts.class);
        assertThat(List.of(received.cdaCapitalDividendsReceived(), received.cdaCapitalDividendsPaid()))
                .containsExactly(Money.of(40), Money.ZERO);
        var paid = Json.mapper().readValue("{\"cda\": 10, \"cdaNetGains\": 60}", NotionalAccounts.class);
        assertThat(List.of(paid.cdaCapitalDividendsReceived(), paid.cdaCapitalDividendsPaid()))
                .containsExactly(Money.ZERO, Money.of(50));
        var oneGiven = Json.mapper()
                .readValue(
                        "{\"cda\": 10, \"cdaNetGains\": 60, \"cdaCapitalDividendsReceived\": 30}",
                        NotionalAccounts.class);
        assertThat(oneGiven.cdaCapitalDividendsPaid()).isEqualTo(Money.of(80));
        assertThat(oneGiven.isCdaItsParts()).isTrue();
    }

    @Test
    void bothGivenTheAccountMustBeTheirTotal() {
        var accounts = Json.mapper()
                .readValue(
                        "{\"cda\": 10, \"cdaNetGains\": 60, \"cdaCapitalDividendsReceived\": 30,"
                                + " \"cdaCapitalDividendsPaid\": 70}",
                        NotionalAccounts.class);
        assertThat(accounts.isCdaItsParts()).isFalse();
    }
}
