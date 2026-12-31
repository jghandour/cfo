package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.request;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The payer's safe income on hand kept by the calculator (s. 55(2.1)(c), (5)(f)): each holder's part, the year's account. */
class SafeIncomeAccountTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId MIDCO = CorporationId.of("midco");

    private static final String SHAREHOLDINGS = """
            {"corporationId": "opco",
             "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100,
                               "fairMarketValuePerShare": 0}],
             "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 60},
                              {"holderId": "midco", "shareClassId": "common", "shares": 40}]}""";

    /**
     * OpCo opens with $50,000 and pays $100,000 of non-eligible dividends, $60,000 to HoldCo (on March 1 and June 1)
     * and $40,000 to MidCo: HoldCo's part is $30,000 (60%), taken by March's $20,000 first and then $10,000 of June's;
     * MidCo's $20,000. HoldCo controls OpCo (s. 186(2)) and OpCo has no refund, so no Part IV in respect of its dividends
     * (s. 186(1)(b)) and all of its excess is a gain (s. 55(2)(c)): $30,000 (June's). OpCo's shares are stated worth
     * nil, so MidCo's 40% of the votes has no more than 10% of a nil value and it isn't connected (s. 186(4)(b)): all of
     * its dividend bears Part IV at 38 1/3% (s. 186(1)(a)), none refunded in the series, and s. 55(2) leaves it a
     * dividend.
     */
    @Test
    void eachHolderTakesItsPartOfThePayersAccount() {
        var response = calculate("""
                {"id": "opco", "name": "OpCo", "activeBusinessIncome": 200000, "openingSafeIncome": 50000,
                 "dividendsPaid": {"nonEligible": 100000}},
                {"id": "holdco", "name": "HoldCo",
                 "dividendsReceived": [
                   {"fromCorporationId": "opco", "payerShareholdings": %1$s, "dividends": {"nonEligible": 20000},
                    "receivedOn": "2026-03-01"},
                   {"fromCorporationId": "opco", "payerShareholdings": %1$s, "dividends": {"nonEligible": 40000},
                    "receivedOn": "2026-06-01"}]},
                {"id": "midco", "name": "MidCo",
                 "dividendsReceived": [
                   {"fromCorporationId": "opco", "payerShareholdings": %1$s, "dividends": {"nonEligible": 40000}}]}
                """.formatted(SHAREHOLDINGS));
        var opco = getRequired(response.corporations(), OPCO);
        assertThat(opco.safeIncomeByHolder())
                .extracting(
                        SafeIncomeOfAHolder::corporationId,
                        SafeIncomeOfAHolder::receivedOn,
                        SafeIncomeOfAHolder::safeIncome)
                .containsExactly(
                        tuple(HOLDCO, LocalDate.parse("2026-03-01"), Money.of("20000")),
                        tuple(HOLDCO, LocalDate.parse("2026-06-01"), Money.of("10000")),
                        tuple(MIDCO, null, Money.of("20000")));
        var account = opco.safeIncomeOnHand();
        assertThat(account).isNotNull();
        assertThat(account.opening()).isEqualTo(Money.of("50000"));
        assertThat(account.closing())
                .isEqualTo(account.opening().plus(account.additions()).minus(account.reductions()));
        assertThat(getRequired(response.corporations(), HOLDCO).safeIncomeCapitalGain())
                .isEqualTo(Money.of("30000"));
        assertThat(getRequired(response.corporations(), MIDCO).safeIncomeCapitalGain())
                .isNull();
    }

    /**
     * A loss comes off the account below nil (s. 55(5)(c): the period's income nets it), where dividends take the
     * opening to nil at most, the year's income entering at its end: OpCo's $10,000 dividend takes $10,000 of its $30,000
     * opening and its $50,000 loss leaves $-30,000; opening there next year no holder has a part, the whole of its next
     * dividend past it.
     */
    @Test
    void aLossTakesTheAccountBelowNil() {
        var lossYear = getRequired(
                        calculate(withOpco("\"activeBusinessIncome\": -50000, \"openingSafeIncome\": 30000"))
                                .corporations(),
                        OPCO)
                .safeIncomeOnHand();
        assertThat(lossYear).isNotNull();
        assertThat(lossYear.additions()).isEqualTo(Money.of("-50000"));
        assertThat(lossYear.reductions()).isEqualTo(Money.of("10000"));
        assertThat(lossYear.closing()).isEqualTo(Money.of("-30000"));
        var next = calculate(withOpco("\"activeBusinessIncome\": 5000, \"openingSafeIncome\": -30000"));
        assertThat(getRequired(next.corporations(), OPCO).safeIncomeByHolder())
                .singleElement()
                .satisfies(h -> assertThat(h.safeIncome()).isEqualTo(Money.ZERO));
        assertThat(getRequired(next.corporations(), HOLDCO).safeIncomeCapitalGain())
                .isEqualTo(Money.of("10000"));
    }

    /** OpCo, with {@code fields}, paying HoldCo, which holds all its shares, a $10,000 non-eligible dividend. */
    private static String withOpco(String fields) {
        return """
                {"id": "opco", "name": "OpCo", %s, "dividendsPaid": {"nonEligible": 10000}},
                {"id": "holdco", "name": "HoldCo",
                 "dividendsReceived": [
                   {"fromCorporationId": "opco",
                    "payerShareholdings": {"corporationId": "opco",
                      "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100}],
                      "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]},
                    "dividends": {"nonEligible": 10000}}]}
                """.formatted(fields);
    }

    /** A payer that keeps the account gives each holder its part: a row's own safe income from it is refused. */
    @Test
    void aRowsOwnSafeIncomeFromAPayerKeepingTheAccountIsRefused() {
        assertThatThrownBy(() -> calculate("""
                        {"id": "opco", "name": "OpCo", "activeBusinessIncome": 200000, "openingSafeIncome": 50000,
                         "dividendsPaid": {"nonEligible": 100000}},
                        {"id": "holdco", "name": "HoldCo",
                         "dividendsReceived": [
                           {"fromCorporationId": "opco", "payerShareholdings": %s,
                            "dividends": {"nonEligible": 60000}, "safeIncome": 1000}]}
                        """.formatted(SHAREHOLDINGS)))
                .hasMessageContaining("corporations[1].dividendsReceived[0].safeIncome");
    }

    /**
     * The refused row is read as giving none (a refused claim is none claimed), so the year the refusal sits beside is
     * worked with the account's part: OpCo opens with $50,000 and pays $100,000, $60,000 of it to HoldCo, whose part is
     * $50,000 × 60,000 / 100,000 = $30,000, not the $1,000 the row gave.
     */
    @Test
    void aRowsRefusedOwnSafeIncomeIsReadAsTheAccountsPart() {
        var request = request("""
                {"id": "opco", "name": "OpCo", "activeBusinessIncome": 200000, "openingSafeIncome": 50000,
                 "dividendsPaid": {"nonEligible": 100000}},
                {"id": "holdco", "name": "HoldCo",
                 "dividendsReceived": [
                   {"fromCorporationId": "opco", "payerShareholdings": %s,
                    "dividends": {"nonEligible": 60000}, "safeIncome": 1000}]}
                """.formatted(SHAREHOLDINGS));
        var holdco = SafeIncome.attributed(request, null).getCorporations().get(1);
        assertThat(holdco.getDividendsReceived().getFirst().findSafeIncome()).contains(Money.of("30000"));
    }

    /**
     * A winding-up s. 184(3) separate capital dividend is already in {@code windUp.nonEligibleDividend()}: it must
     * reduce safe income on hand once, not twice.
     */
    @Test
    void windingUpSeparateCapitalDividendIsCountedOnceInSafeIncomeReductions() {
        var req = request("""
                {"id": "opco", "name": "OpCo", "openingSafeIncome": 100000,
                 "windUp": {"cash": 50000, "fundsDistributed": 50000,
                   "capitalDividendElected": 30000, "eligibleDividendDesignated": 0, "separateDividend": true,
                   "shareClasses": [{"id": "common", "paidUpCapital": 0, "issuedShares": 100}]}}
                """);
        var opco = CorporateTaxTestUtils.calculate(req).corporations().get(CorporationId.of("opco"));

        assertThat(opco.getWindUp().capitalDividend()).isEqualTo(Money.ZERO);
        assertThat(opco.getWindUp().nonEligibleDividend()).isEqualTo(Money.of(50_000));
        assertThat(opco.safeIncomeOnHand().reductions()).isEqualTo(Money.of(50_000));
    }

    private static CorporateTaxResponse calculate(String corporations) {
        return CorporateTaxTestUtils.calculate(request(corporations));
    }
}
