package com.jagsits.financial.capital;

import static com.jagsits.financial.capital.CapitalPropertyTestUtils.X;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.account;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.beneficiaries;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.buy;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.corporation;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.dividend;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.held;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.holding;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.passing;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.person;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.registered;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sale;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sell;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.shareClass;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.shares;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.spouses;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.then;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.trust;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.year;
import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.capital.CapitalPropertyRequest.Account;
import com.jagsits.financial.capital.CapitalPropertyRequest.ConnectedIndividuals;
import com.jagsits.financial.capital.CapitalPropertyRequest.DividendReceived;
import com.jagsits.financial.capital.CapitalPropertyRequest.DividendReceived.Kind;
import com.jagsits.financial.capital.CapitalPropertyRequest.MajorityInterestGroup;
import com.jagsits.financial.capital.CapitalPropertyRequest.NotAtArmsLength;
import com.jagsits.financial.capital.CapitalPropertyRequest.Owned;
import com.jagsits.financial.capital.CapitalPropertyRequest.Property;
import com.jagsits.financial.capital.CapitalPropertyRequest.Trust;
import com.jagsits.financial.capital.CapitalPropertyRequest.Unrealized;
import com.jagsits.financial.capital.CapitalPropertyRequest.WindingUp;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * What the capital property request's constraints refuse, each on its field with its message, and what they let
 * through; and the normalizer naming each bare id as the person, corporation or trust of the request it is. A request
 * with a fact missing is refused for the fact alone: the constraints that read it stand aside.
 */
class CapitalPropertyValidationTest implements WithAssertions {

    private static final String OWN = "must name one of the request's own";
    private static final String NOT_NULL = "must not be null";

    private static final List<Account> BASE_ACCOUNTS = List.of(
            account("alex-n", "alex"),
            account("sam-n", "sam"),
            registered("sam-tfsa", "sam"),
            account("holdco-n", "holdco"),
            account("family-n", "family"),
            account("estate-n", "estate"));

    /**
     * Alex (dies June 15, 2026), Sam and Kit; HoldCo and OpCo; a family trust and an estate (a graduated rate
     * estate); each with an account, and Sam's TFSA.
     */
    private static CapitalPropertyRequest.CapitalPropertyRequestBuilder valid() {
        return CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-15"), person("sam"), person("kit")))
                .corporations(List.of(corporation("holdco"), corporation("opco")))
                .trusts(List.of(
                        trust("family"),
                        Trust.builder()
                                .id(TrustId.of("estate"))
                                .graduatedRateEstate(true)
                                .build()))
                .accounts(BASE_ACCOUNTS);
    }

    private static CapitalPropertyRequest.CapitalPropertyRequestBuilder valid(Account extra) {
        var accounts = new ArrayList<>(BASE_ACCOUNTS);
        accounts.add(extra);
        return valid().accounts(accounts);
    }

    private static Set<ValidationError> errors(CapitalPropertyRequest request) {
        try {
            CapitalPropertyTestUtils.NORMALIZER.normalize(request);
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    @Test
    void aRequestOfItsOwnPartiesAndAccountsIsValid() {
        assertThat(errors(valid().holdings(List.of(holding("alex-n", "2026-01-31", 100)))
                        .trades(List.of(
                                buy("2026-02-01", "sam-n", 10), sell("2026-03-01", "holdco-n", 10, "100", "90")))
                        .build()))
                .isEmpty();
        assertThat(errors(CapitalPropertyRequest.builder().build())).isEmpty();
    }

    // Accounts

    @Test
    void anAccountsOwnerIsOneOfTheRequests() {
        assertThat(errors(valid(account("x", "nobody")).build())).containsExactly(error("accounts[6].ownerId", OWN));
    }

    @Test
    void aTrustHoldsNoRegisteredPlan() {
        assertThat(errors(valid(registered("x", "family")).build()))
                .containsExactly(error("accounts[6].registered", "a trust holds no registered plan"));
        assertThat(errors(valid(registered("x", "holdco")).build())).isEmpty();
    }

    /** s. 70(5)(b): who takes an account at its owner's death is a person or a trust; its owner a person who dies. */
    @Test
    void whoTakesAnAccountAtItsOwnersDeath() {
        assertThat(errors(valid(passing("x", "alex", "sam")).build())).isEmpty();
        assertThat(errors(valid(passing("x", "alex", "family")).build())).isEmpty();
        assertThat(errors(valid(passing("x", "alex", "holdco")).build()))
                .containsExactly(error("accounts[6].acquiredAtDeathById", OWN));
        assertThat(errors(valid(passing("x", "alex", "nobody")).build()))
                .containsExactly(error("accounts[6].acquiredAtDeathById", OWN));
        String dies = "its owner must be a person of the request with a date of death";
        assertThat(errors(valid(passing("x", "sam", "kit")).build()))
                .containsExactly(error("accounts[6].acquiredAtDeathById", dies));
        assertThat(errors(valid(passing("x", "holdco", "kit")).build()))
                .containsExactly(error("accounts[6].acquiredAtDeathById", dies));
        assertThat(errors(valid(passing("x", "alex", "sam").toBuilder()
                                .registered(true)
                                .build())
                        .build()))
                .containsExactly(error(
                        "accounts[6].acquiredAtDeathById",
                        "a registered plan's property is its trust's, not its owner's (s. 70(5)(a))"));
    }

    /** Alex dies June 15 and Sam, who takes his account, on {@code samDies}; Kit takes it then. */
    private static CapitalPropertyRequest.CapitalPropertyRequestBuilder twoDeaths(String samDies) {
        return CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-15"), person("sam", samDies), person("kit")))
                .corporations(List.of(corporation("holdco")))
                .trusts(List.of(trust("family")));
    }

    /** Each later death an account passes at is its last taker's, a person dying no earlier, to a person or a trust. */
    @Test
    void anAccountPassesAgainAtItsTakersDeath() {
        assertThat(errors(twoDeaths("2026-09-01")
                        .accounts(List.of(passing("x", "alex", "sam", then("sam", "kit"))))
                        .build()))
                .isEmpty();
        // The same day: later in it.
        assertThat(errors(twoDeaths("2026-06-15")
                        .accounts(List.of(passing("x", "alex", "sam", then("sam", "family"))))
                        .build()))
                .isEmpty();
        String noEarlier = "must be a person of the request dying no earlier than the death before";
        assertThat(errors(twoDeaths("2026-06-14")
                        .accounts(List.of(passing("x", "alex", "sam", then("sam", "kit"))))
                        .build()))
                .containsExactly(error("accounts[0].acquiredAtLaterDeaths[0].deceasedId", noEarlier));
        assertThat(errors(twoDeaths("2026-09-01")
                        .accounts(List.of(passing("x", "alex", "sam", then("sam", "holdco"))))
                        .build()))
                .containsExactly(error("accounts[0].acquiredAtLaterDeaths[0].acquiredById", OWN));
        // Kit took nothing at Alex's death, and has no date of death.
        assertThat(errors(twoDeaths("2026-09-01")
                        .accounts(List.of(passing("x", "alex", "sam", then("kit", "sam"))))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "accounts[0].acquiredAtLaterDeaths[0].deceasedId",
                                "must be the one who took it at the death before"),
                        error("accounts[0].acquiredAtLaterDeaths[0].deceasedId", noEarlier));
        assertThat(errors(twoDeaths("2026-09-01")
                        .accounts(List.of(Account.builder()
                                .id(AccountId.of("x"))
                                .ownerId(PartyId.of("alex"))
                                .acquiredAtLaterDeaths(List.of(then("sam", "kit")))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "accounts[0].acquiredAtLaterDeaths",
                                "an account passes again only after it passes at its owner's death"),
                        error(
                                "accounts[0].acquiredAtLaterDeaths[0].deceasedId",
                                "must be the one who took it at the death before"));
    }

    /** Two accounts whose takers put two deaths of one day each before the other are facts at odds. */
    @Test
    void aDaysDeathsAreInOneOrder() {
        String atOdds =
                "dies the same day as the death before, after it here and before it in another account's" + " takers";
        assertThat(errors(twoDeaths("2026-06-15")
                        .accounts(List.of(
                                passing("x", "alex", "sam", then("sam", "kit")),
                                passing("y", "sam", "alex", then("alex", "kit"))))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("accounts[0].acquiredAtLaterDeaths[0].deceasedId", atOdds),
                        error("accounts[1].acquiredAtLaterDeaths[0].deceasedId", atOdds));
        // On different days nothing is at odds, though the second chain's later death comes before its first.
        assertThat(errors(twoDeaths("2026-06-15")
                        .accounts(List.of(
                                passing("x", "alex", "sam", then("sam", "kit")),
                                passing("y", "alex", "sam", then("sam", "family"))))
                        .build()))
                .isEmpty();
    }

    // Holdings and trades

    @Test
    void aHoldingsAndATradesAccountIsOneOfTheRequests() {
        assertThat(errors(valid().holdings(List.of(holding("nowhere", "2026-01-31", 1)))
                        .trades(List.of(buy("2026-02-01", "nowhere", 1), sell("2026-02-02", "nowhere", 1, "1", "1")))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("holdings[0].accountId", OWN),
                        error("trades[0].accountId", OWN),
                        error("trades[1].accountId", OWN));
    }

    private static CapitalPropertyRequest loss(
            String account, UnaryOperator<DividendReceived.DividendReceivedBuilder> facts) {
        return valid().trades(List.of(sale("2026-03-01", account, 10, "100", "500")
                        .dividendsReceived(List.of(
                                facts.apply(dividend(Kind.TAXABLE, "50")).build()))
                        .build()))
                .build();
    }

    /** s. 112(3): dividends reduce a loss on a share alone, never a registered plan's. */
    @Test
    void dividendsAreOfATaxedOwnersShares() {
        assertThat(errors(loss("holdco-n", d -> d))).isEmpty();
        assertThat(errors(loss("sam-tfsa", d -> d)))
                .containsExactly(
                        error("trades[0].dividendsReceived", "a registered plan's loss is no taxpayer's (s. 112(3))"));
        for (var type : List.of(Property.Type.BOND, Property.Type.MUTUAL_FUND_UNIT)) {
            assertThat(errors(loss("holdco-n", d -> d).toBuilder()
                            .properties(List.of(
                                    Property.builder().security(X).type(type).build()))
                            .build()))
                    .containsExactly(error(
                            "trades[0].dividendsReceived", "dividends reduce a loss on a share alone (s. 112(3))"));
        }
        assertThat(errors(loss("holdco-n", d -> d).toBuilder()
                        .properties(List.of(
                                Property.builder()
                                        .security(X)
                                        .type(Property.Type.SHARE)
                                        .build(),
                                Property.builder()
                                        .security("BOND")
                                        .type(Property.Type.BOND)
                                        .build()))
                        .build()))
                .isEmpty();
    }

    /** A trust's facts of a dividend (s. 112(3.2), (3.31), (3.32), (6.1)(b)(iii)) are refused on another owner's. */
    @Test
    void aTrustsDesignationIsATrustsAlone() {
        List<UnaryOperator<DividendReceived.DividendReceivedBuilder>> trustsFacts = List.of(
                d -> d.designatedToACorporationPartnershipOrTrust(true),
                d -> d.receivedByAnIndividual(true),
                d -> d.lessThanFivePercentOfEachClassOwned(true));
        for (var fact : trustsFacts) {
            assertThat(errors(loss("holdco-n", fact)))
                    .containsExactly(error(
                            "trades[0].dividendsReceived[0].designatedToACorporationPartnershipOrTrust",
                            "a trust's designation alone (s. 112(3.2))"));
            assertThat(errors(loss("family-n", fact))).isEmpty();
        }
        // Whom it was designated to is given only with the designation; on another owner's, both are refused.
        List<UnaryOperator<DividendReceived.DividendReceivedBuilder>> beneficiaries = List.of(
                d -> d.designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation(true),
                d -> d.designatedToATrustThatDoesNotDesignateIt(true),
                d -> d.designatedToAPartnershipWhoseMembersQualify(true));
        String described = "a corporation, trust or partnership beneficiary's dividend is one designated to a"
                + " corporation, partnership or trust (designatedToACorporationPartnershipOrTrust)";
        for (var fact : beneficiaries) {
            assertThat(errors(loss("holdco-n", fact)))
                    .containsExactlyInAnyOrder(
                            error(
                                    "trades[0].dividendsReceived[0].designatedToACorporationPartnershipOrTrust",
                                    "a trust's designation alone (s. 112(3.2))"),
                            error(
                                    "trades[0].dividendsReceived[0].designatedWhereItsBeneficiaryIsDescribed",
                                    described));
            assertThat(errors(loss("family-n", fact)))
                    .containsExactly(error(
                            "trades[0].dividendsReceived[0].designatedWhereItsBeneficiaryIsDescribed", described));
            assertThat(errors(loss("family-n", d -> fact.apply(d).designatedToACorporationPartnershipOrTrust(true))))
                    .isEmpty();
        }
    }

    /** s. 112(6.1)(b)(ii) is a corporation's own: a trust's designated dividend gives (b)(iii)(B)(II)'s facts. */
    @Test
    void paidByAPrivateCorporationIsACorporationsAlone() {
        assertThat(errors(loss("holdco-n", d -> d.paidByAPrivateCorporation(true))))
                .isEmpty();
        assertThat(errors(loss("family-n", d -> d.paidByAPrivateCorporation(true))))
                .containsExactly(error(
                        "trades[0].dividendsReceived[0].paidByAPrivateCorporation",
                        "a corporation's s. 84(3) dividend alone (s. 112(6.1)(b)(ii)): a trust's designated one gives"
                                + " designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation"
                                + " ((b)(iii)(B)(II))"));
    }

    /** A dividend's own facts: the part deductible within a taxable dividend, a capital dividend never designated. */
    @Test
    void aDividendsFactsAgree() {
        String deductible = "only a taxable dividend has a part deductible under s. 112, and no more than the dividend";
        assertThat(errors(loss("holdco-n", d -> d.deductibleUnderSection112(money("50")))))
                .isEmpty();
        assertThat(errors(loss("holdco-n", d -> d.deductibleUnderSection112(money("50.01")))))
                .containsExactly(error("trades[0].dividendsReceived[0].deductibleWithinATaxableDividend", deductible));
        assertThat(errors(loss("holdco-n", d -> d.kind(Kind.CAPITAL).deductibleUnderSection112(money("1")))))
                .containsExactly(error("trades[0].dividendsReceived[0].deductibleWithinATaxableDividend", deductible));
        String capital = "a capital dividend's s. 104(20) designation takes nothing off under s. 112(3.2)(b): only a"
                + " taxable dividend (s. 104(19)) or a life insurance capital dividend (s. 104(20)) is given as"
                + " designated";
        assertThat(errors(loss("family-n", d -> d.kind(Kind.CAPITAL).designatedToACorporationPartnershipOrTrust(true))))
                .containsExactly(error(
                        "trades[0].dividendsReceived[0].designatedATaxableOrLifeInsuranceCapitalDividend", capital));
        assertThat(errors(loss(
                        "family-n",
                        d -> d.kind(Kind.LIFE_INSURANCE_CAPITAL).designatedToACorporationPartnershipOrTrust(true))))
                .isEmpty();
        assertThat(errors(loss("family-n", d -> d.kind(Kind.CAPITAL)))).isEmpty();
    }

    /** s. 112(3.01)(b): the shares a dividend was received on were acquired no later than their disposition. */
    @Test
    void sharesAreOwnedBeforeTheirDisposition() {
        assertThat(errors(loss("holdco-n", d -> d.ownedSince(day("2026-03-01")))))
                .isEmpty();
        assertThat(errors(loss("holdco-n", d -> d.ownedSince(day("2026-03-02")))))
                .containsExactly(error(
                        "trades[0].ownedSinceNotAfterTheDisposition",
                        "the shares a dividend was received on can't be acquired after their disposition"));
    }

    /** s. 112(3.3)'s gain is a trust's; (3.2)(a)(iii)'s a graduated rate estate's; never both. */
    @Test
    void theGainsOfATrustsStopLossAreItsOwn() {
        String trusts = "a trust's shares acquired because of s. 104(4) alone (s. 112(3.3))";
        String estates = "a graduated rate estate's shares acquired as a consequence of the death alone (s."
                + " 112(3.2)(a)(iii))";
        assertThat(errors(gains("family-n", "10", null))).isEmpty();
        assertThat(errors(gains("holdco-n", "10", null)))
                .containsExactly(error("trades[0].deemedDispositionGain", trusts));
        assertThat(errors(gains("sam-n", "10", null)))
                .containsExactly(error("trades[0].deemedDispositionGain", trusts));
        assertThat(errors(gains("estate-n", null, "10"))).isEmpty();
        assertThat(errors(gains("family-n", null, "10")))
                .containsExactly(error("trades[0].capitalGainAtDeath", estates));
        assertThat(errors(gains("holdco-n", null, "10")))
                .containsExactly(error("trades[0].capitalGainAtDeath", estates));
        assertThat(errors(gains("estate-n", "10", "10")))
                .containsExactly(error(
                        "trades[0].capitalGainAtDeath",
                        "never with deemedDispositionGain: s. 112(3.3) applies notwithstanding (3.2)"));
        // A registered account's owner is never a trust: neither gain is its own.
        assertThat(errors(valid(registered("x", "estate"))
                        .trades(List.of(sale("2026-03-01", "x", 10, "100", "500")
                                .capitalGainAtDeath(money("10"))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("accounts[6].registered", "a trust holds no registered plan"),
                        error("trades[0].capitalGainAtDeath", estates));

        // An account passed at death to a GRE/trust uses the post-death owner for dispositions after the death date,
        // and keeps the pre-death owner on or before the death date (including chained later deaths).
        assertThat(errors(valid(passing("alex-to-estate", "alex", "estate"))
                        .trades(List.of(sale("2026-07-01", "alex-to-estate", 10, "100", "500")
                                .capitalGainAtDeath(money("10"))
                                .dividendsReceived(List.of(dividend(Kind.TAXABLE, "50")
                                        .designatedToACorporationPartnershipOrTrust(true)
                                        .build()))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(valid(passing("alex-to-family", "alex", "family"))
                        .trades(List.of(sale("2026-07-01", "alex-to-family", 10, "100", "500")
                                .deemedDispositionGain(money("10"))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(valid(passing("alex-to-estate", "alex", "estate"))
                        .trades(List.of(sale("2026-06-15", "alex-to-estate", 10, "100", "500")
                                .capitalGainAtDeath(money("10"))
                                .build()))
                        .build()))
                .containsExactly(error("trades[0].capitalGainAtDeath", estates));
        var gre =
                Trust.builder().id(TrustId.of("gre")).graduatedRateEstate(true).build();
        var chained = twoDeaths("2026-09-01")
                .trusts(List.of(trust("family"), gre))
                .accounts(List.of(passing("x", "alex", "sam", then("sam", "gre"))));
        assertThat(errors(chained.trades(List.of(sale("2026-10-01", "x", 10, "100", "500")
                                .capitalGainAtDeath(money("10"))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(twoDeaths("2026-09-01")
                        .trusts(List.of(trust("family"), gre))
                        .accounts(List.of(passing("x", "alex", "sam", then("sam", "gre"))))
                        .trades(List.of(sale("2026-08-01", "x", 10, "100", "500")
                                .capitalGainAtDeath(money("10"))
                                .build()))
                        .build()))
                .containsExactly(error("trades[0].capitalGainAtDeath", estates));
    }

    private static CapitalPropertyRequest gains(
            String account, String deemedDispositionGain, String capitalGainAtDeath) {
        return valid().trades(List.of(sale("2026-03-01", account, 10, "100", "500")
                        .deemedDispositionGain(deemedDispositionGain == null ? null : money(deemedDispositionGain))
                        .capitalGainAtDeath(capitalGainAtDeath == null ? null : money(capitalGainAtDeath))
                        .build()))
                .build();
    }

    // Affiliations

    @Test
    void spousesAndConnectedIndividualsArePeopleOfTheRequest() {
        assertThat(errors(valid().affiliations(List.of(year(2026)
                                .spouses(List.of(spouses("alex", "sam"), spouses("nobody", "holdco")))
                                .connectedIndividuals(List.of(
                                        ConnectedIndividuals.builder()
                                                .first(PersonId.of("family"))
                                                .second(PersonId.of("kit"))
                                                .build(),
                                        ConnectedIndividuals.builder()
                                                .first(PersonId.of("kit"))
                                                .second(PersonId.of("nobody"))
                                                .build()))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("affiliations[0].spouses[1].first", OWN),
                        error("affiliations[0].spouses[1].second", OWN),
                        error("affiliations[0].connectedIndividuals[0].first", OWN),
                        error("affiliations[0].connectedIndividuals[1].second", OWN));
    }

    @Test
    void aYearsCorporationsAreTheRequestsEachOnce() {
        assertThat(errors(valid().affiliations(List.of(year(2026)
                                .corporations(List.of(
                                        held("holdco", Map.of("alex", 60, "family", 10)),
                                        held("opco", Map.of("holdco", 100))))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(valid().affiliations(List.of(year(2026)
                                .corporations(List.of(
                                        held("holdco", Map.of("nobody", 60)),
                                        held("holdco", Map.of()),
                                        held("nowhere", Map.of())))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("affiliations[0].corporations[0].shareholders[0].holderId", OWN),
                        error("affiliations[0].corporations[1].corporationId", OWN),
                        error("affiliations[0].corporations[2].corporationId", OWN));
    }

    @Test
    void aYearsCorporationShareholdingsAreConsistent() {
        assertThat(errors(valid().affiliations(List.of(year(2026)
                                .corporations(List.of(
                                        Shareholdings.builder()
                                                .corporationId(CorporationId.of("holdco"))
                                                .shareClasses(List.of(
                                                        ShareClass.builder()
                                                                .id(ShareClassId.of("common"))
                                                                .voting(true)
                                                                .issuedShares(BigDecimal.valueOf(100))
                                                                .build(),
                                                        ShareClass.builder()
                                                                .id(ShareClassId.of("s"))
                                                                .voting(true)
                                                                .specifiedClass(true)
                                                                .issuedShares(BigDecimal.ONE)
                                                                .build()))
                                                .shareholders(List.of(
                                                        shares("alex", "x", 120), shares("holdco", "common", 10)))
                                                .build(),
                                        Shareholdings.builder()
                                                .corporationId(CorporationId.of("holdco"))
                                                .shareClasses(List.of(ShareClass.builder()
                                                        .id(ShareClassId.of("common"))
                                                        .voting(true)
                                                        .issuedShares(BigDecimal.valueOf(100))
                                                        .build()))
                                                .shareholders(List.of(shares("alex", "common", 120)))
                                                .build()))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "affiliations[0].corporations[0].shareClasses[1].voting",
                                "a specified class is non-voting"),
                        error(
                                "affiliations[0].corporations[0].shareholders[0].shareClassId",
                                "must be one of the corporation's share classes"),
                        error(
                                "affiliations[0].corporations[0].shareholders[1].holderId",
                                "must not be the corporation itself"),
                        error("affiliations[0].corporations[1].corporationId", OWN),
                        error(
                                "affiliations[0].corporations[1].shareClasses[0].issuedShares",
                                "must be at least the shares its shareholders hold"));
    }

    /** s. 251.1(3): a trust's beneficiaries are people and corporations, its contributors any of the request's. */
    @Test
    void aTrustsBeneficiariesAndContributorsAreOfTheRequest() {
        String trustAsBeneficiary = "a trust as another's beneficiary isn't modelled";
        assertThat(errors(valid().affiliations(List.of(year(2026)
                                .trusts(List.of(beneficiaries("family")
                                        .majorityInterestBeneficiaryIds(
                                                List.of(PartyId.of("alex"), PartyId.of("holdco")))
                                        .majorityInterestGroups(List.of(MajorityInterestGroup.builder()
                                                .beneficiaryIds(List.of(PartyId.of("sam"), PartyId.of("opco")))
                                                .build()))
                                        .contributorIds(
                                                List.of(PartyId.of("alex"), PartyId.of("holdco"), PartyId.of("estate")))
                                        .build()))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(valid().affiliations(List.of(year(2026)
                                .trusts(List.of(
                                        beneficiaries("family")
                                                .majorityInterestBeneficiaryIds(
                                                        List.of(PartyId.of("nobody"), PartyId.of("estate")))
                                                .majorityInterestGroups(List.of(MajorityInterestGroup.builder()
                                                        .beneficiaryIds(
                                                                List.of(PartyId.of("estate"), PartyId.of("nobody")))
                                                        .build()))
                                                .contributorIds(List.of(PartyId.of("nobody")))
                                                .build(),
                                        beneficiaries("family").build(),
                                        beneficiaries("nowhere").build()))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("affiliations[0].trusts[0].majorityInterestBeneficiaryIds[0]", OWN),
                        error("affiliations[0].trusts[0].majorityInterestBeneficiaryIds[1]", trustAsBeneficiary),
                        error(
                                "affiliations[0].trusts[0].majorityInterestGroups[0].beneficiaryIds[0]",
                                trustAsBeneficiary),
                        error("affiliations[0].trusts[0].majorityInterestGroups[0].beneficiaryIds[1]", OWN),
                        error("affiliations[0].trusts[0].contributorIds[0]", OWN),
                        error("affiliations[0].trusts[1].trustId", OWN),
                        error("affiliations[0].trusts[2].trustId", OWN));
        assertThat(errors(valid().affiliations(List.of(year(2026)
                                .trusts(List.of(beneficiaries("family")
                                        .majorityInterestGroups(List.of(
                                                MajorityInterestGroup.builder().build()))
                                        .build()))
                                .build()))
                        .build()))
                .containsExactly(error(
                        "affiliations[0].trusts[0].majorityInterestGroups[0].beneficiaryIds", "must not be empty"));
    }

    // Windings-up

    private static WindingUp.WindingUpBuilder windingUp(String corporation) {
        return WindingUp.builder().corporationId(CorporationId.of(corporation)).date(day("2026-06-30"));
    }

    @Test
    void aWindingUpIsOfTheRequestsCorporationAndItsShares() {
        assertThat(errors(valid().windingUps(List.of(windingUp("opco")
                                .shareClasses(List.of(shareClass("common", 100)))
                                .shareholders(List.of(
                                        shares("holdco", "common", 60),
                                        shares("alex", "common", 30),
                                        shares("family", "common", 10)))
                                .notAtArmsLength(List.of(NotAtArmsLength.builder()
                                        .corporationId(CorporationId.of("holdco"))
                                        .personIds(
                                                List.of(PartyId.of("alex"), PartyId.of("opco"), PartyId.of("family")))
                                        .build()))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(valid().windingUps(List.of(windingUp("nowhere").build()))
                        .build()))
                .containsExactly(error("windingUps[0].corporationId", OWN));
        assertThat(errors(valid().windingUps(List.of(windingUp("opco")
                                .shareClasses(List.of(shareClass("common", 100)))
                                .shareholders(List.of(
                                        shares("opco", "common", 10),
                                        shares("nobody", "common", 10),
                                        shares("holdco", "preferred", 10),
                                        shares("holdco", "common", 50),
                                        shares("alex", "common", 31)))
                                .notAtArmsLength(List.of(
                                        NotAtArmsLength.builder()
                                                .corporationId(CorporationId.of("holdco"))
                                                .personIds(List.of(PartyId.of("nobody")))
                                                .build(),
                                        NotAtArmsLength.builder()
                                                .corporationId(CorporationId.of("holdco"))
                                                .build(),
                                        NotAtArmsLength.builder()
                                                .corporationId(CorporationId.of("nowhere"))
                                                .build()))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("windingUps[0].shareholders[0].holderId", "must not be the corporation itself"),
                        error("windingUps[0].shareholders[1].holderId", OWN),
                        error(
                                "windingUps[0].shareholders[2].shareClassId",
                                "must be one of the corporation's share classes"),
                        error(
                                "windingUps[0].shareClasses[0].issuedShares",
                                "must be at least the shares its shareholders hold"),
                        error("windingUps[0].notAtArmsLength[0].personIds[0]", OWN),
                        error("windingUps[0].notAtArmsLength[1].corporationId", OWN),
                        error("windingUps[0].notAtArmsLength[2].corporationId", OWN));
    }

    // Suspended losses and their states

    private static CapitalPropertyRequest.SuspendedLoss.SuspendedLossBuilder carriedIn(String transferor) {
        return CapitalPropertyRequest.SuspendedLoss.builder()
                .transferorId(PartyId.of(transferor))
                .security(X)
                .disposedOn(day("2025-11-01"))
                .loss(money("400"));
    }

    private static Unrealized unrealized(String account) {
        return Unrealized.builder()
                .through(day("2025-12-31"))
                .loss(money("400"))
                .units(BigDecimal.TEN)
                .ownedProperties(List.of(Owned.builder()
                        .accountId(AccountId.of(account))
                        .acquiredOn(day("2025-11-10"))
                        .units(BigDecimal.TEN)
                        .build()))
                .build();
    }

    /** s. 40(3.3)(a): the transferor is a corporation or a trust; a state names the request's accounts. */
    @Test
    void aSuspendedLossIsACorporationsOrATrusts() {
        assertThat(errors(valid().suspendedLosses(List.of(
                                carriedIn("holdco").build(),
                                carriedIn("family")
                                        .units(BigDecimal.TEN)
                                        .unrealized(unrealized("family-n"))
                                        .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(valid().suspendedLosses(List.of(
                                carriedIn("sam").build(),
                                carriedIn("nobody").build(),
                                carriedIn("holdco")
                                        .units(BigDecimal.TEN)
                                        .unrealized(unrealized("nowhere"))
                                        .build(),
                                carriedIn("holdco")
                                        .unrealized(unrealized("holdco-n"))
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "suspendedLosses[0].transferorId",
                                "must name a corporation or a trust of the request (s. 40(3.3)(a))"),
                        error(
                                "suspendedLosses[1].transferorId",
                                "must name a corporation or a trust of the request (s. 40(3.3)(a))"),
                        error("suspendedLosses[2].unrealized.ownedProperties[0].accountId", OWN),
                        error(
                                "suspendedLosses[3].unitsGivenWhenWorkedOut",
                                "a loss worked out to a day must give the units disposed of that had a substitute"));
    }

    /** A state is known only once the trades reach 30 days past its day. */
    @Test
    void aStateIsAskedNoLaterThanThirtyDaysBeforeTheLastDayKnown() {
        var thirtyDaysEndingBy = day("2026-12-31");
        assertThat(errors(valid().thirtyDayPeriodsEndingBy(thirtyDaysEndingBy)
                        .statesOn(List.of(day("2026-12-01")))
                        .build()))
                .isEmpty();
        assertThat(errors(valid().thirtyDayPeriodsEndingBy(thirtyDaysEndingBy)
                        .statesOn(List.of(day("2026-12-01"), day("2026-12-02")))
                        .build()))
                .containsExactly(error(
                        "statesOn[1]",
                        "must be no later than 2026-12-01, 30 days before thirtyDayPeriodsEndingBy: a later state"
                                + " isn't known yet"));
        // With every trade given, any day's state is known; the affiliated owners' days are never held to it.
        assertThat(errors(valid().statesOn(List.of(day("2030-01-01"))).build())).isEmpty();
        assertThat(errors(valid().thirtyDayPeriodsEndingBy(day("2026-12-31"))
                        .affiliatedOwnersOn(List.of(day("2026-12-31")))
                        .build()))
                .isEmpty();
    }

    // What is missing is named by the field's own constraint, and nothing else fails on it

    @Test
    void aMissingFactIsRefusedForItselfAlone() throws Exception {
        var request = Json.mapper().readValue("""
                        {
                          "people": [null, {"id": null}, {"id": "alex", "dateOfDeath": "2026-06-15"}],
                          "corporations": [null, {"id": null}, {"id": "holdco"}],
                          "trusts": [null, {"id": null, "graduatedRateEstate": true}, {"id": "family"}],
                          "accounts": [
                            null,
                            {"id": null, "ownerId": null},
                            {"id": "a", "ownerId": "alex", "acquiredAtDeathById": "family",
                             "acquiredAtLaterDeaths": [null, {"deceasedId": null, "acquiredById": null}]},
                            {"id": "h", "ownerId": "holdco"},
                            {"id": "b", "ownerId": null, "registered": true},
                            {"id": "c", "ownerId": null, "acquiredAtDeathById": "alex",
                             "acquiredAtLaterDeaths": [{"deceasedId": "alex", "acquiredById": "family"}]}
                          ],
                          "properties": [null, {"security": "B", "type": "BOND"}],
                          "holdings": [null, {"accountId": null, "security": "X", "date": null, "units": null}],
                          "trades": [
                            null,
                            {"_type": "ACQUISITION", "date": null, "accountId": null, "security": "X", "units": null},
                            {"_type": "DISPOSITION", "date": null, "accountId": null, "security": "X", "units": null,
                             "proceeds": null, "adjustedCostBase": null, "outlays": null,
                             "dividendsReceived": [null, {"kind": null, "amount": null, "deductibleUnderSection112": 1}]},
                            {"_type": "DISPOSITION", "date": "2026-03-01", "accountId": "h", "security": "X",
                             "units": 1, "proceeds": 1, "adjustedCostBase": 2,
                             "dividendsReceived": [{"kind": "TAXABLE", "amount": null, "deductibleUnderSection112": 1}]},
                            {"_type": "DISPOSITION", "date": null, "accountId": "c", "security": "X",
                             "units": 1, "proceeds": 1, "adjustedCostBase": 2,
                             "dividendsReceived": [{"kind": "TAXABLE", "amount": 1, "ownedSince": "2026-01-01"}]}
                          ],
                          "affiliations": [
                            null,
                            {"year": null,
                             "spouses": [null, {"first": null, "second": null}],
                             "corporations": [null, {"corporationId": null, "shareClasses": [null],
                               "shareholders": [null, {"holderId": null, "shareClassId": null, "shares": null}]}],
                             "trusts": [null, {"trustId": null, "majorityInterestBeneficiaryIds": [null],
                               "majorityInterestGroups": [null, {"beneficiaryIds": [null]}], "contributorIds": [null]}],
                             "connectedIndividuals": [null, {"first": null, "second": null}]}
                          ],
                          "windingUps": [
                            null,
                            {"corporationId": null, "date": null,
                             "shareClasses": [null, {"id": null, "issuedShares": null}, {"id": "c", "issuedShares": null}],
                             "shareholders": [null, {"holderId": null, "shareClassId": null, "shares": null},
                               {"holderId": "alex", "shareClassId": "c", "shares": null}],
                             "notAtArmsLength": [null, {"corporationId": null, "personIds": [null]}]}
                          ],
                          "suspendedLosses": [
                            null,
                            {"transferorId": null, "security": "X", "disposedOn": null, "loss": null,
                             "unrealized": {"through": null, "loss": null, "units": null,
                               "ownedProperties": [null, {"accountId": null, "acquiredOn": null, "units": null}]}}
                          ],
                          "statesOn": [null],
                          "thirtyDayPeriodsEndingBy": "2026-12-31"
                        }
                        """, CapitalPropertyRequest.class);

        var errors = errors(request);

        assertThat(errors).isNotEmpty();
        assertThat(errors)
                .extracting(ValidationError::message)
                .containsOnly(
                        NOT_NULL, "a loss worked out to a day must give the units disposed of that had a substitute");
        assertThat(errors)
                .contains(
                        error("people[0]", NOT_NULL),
                        error("people[1].id", NOT_NULL),
                        error("accounts[1].ownerId", NOT_NULL),
                        error("accounts[2].acquiredAtLaterDeaths[1].deceasedId", NOT_NULL),
                        error("trades[2].dividendsReceived[1].kind", NOT_NULL),
                        error("trades[3].dividendsReceived[0].amount", NOT_NULL),
                        error("affiliations[1].trusts[1].majorityInterestGroups[1].beneficiaryIds[0]", NOT_NULL),
                        error("windingUps[1].notAtArmsLength[1].personIds[0]", NOT_NULL),
                        error("suspendedLosses[1].unrealized.ownedProperties[1].accountId", NOT_NULL),
                        error("statesOn[0]", NOT_NULL));
    }

    /**
     * A list is never missing from a request read as JSON (a null there is none, as a list left out); a request built
     * without one is refused for the list alone, and nothing else fails on it.
     */
    @Test
    void aMissingListIsRefusedForItself() {
        var request = valid().build();
        assertThat(errors(request.withPeople(null))).containsExactly(error("people", NOT_NULL));
        assertThat(errors(request.withCorporations(null))).containsExactly(error("corporations", NOT_NULL));
        assertThat(errors(request.withAccounts(null))).containsExactly(error("accounts", NOT_NULL));
        var people = CapitalPropertyRequest.builder()
                .people(List.of(person("alex")))
                .accounts(List.of(Account.builder()
                        .id(AccountId.of("alex-n"))
                        .ownerId(PersonId.of("alex"))
                        .build()))
                .build();
        assertThat(errors(people.withAffiliations(null)
                        .withTrusts(null)
                        .withProperties(null)
                        .withHoldings(null)
                        .withTrades(null)
                        .withDeemedGains(null)
                        .withWindingUps(null)
                        .withSuspendedLosses(null)
                        .withStatesOn(null)
                        .withAffiliatedOwnersOn(null)
                        .withThirtyDayPeriodsEndingBy(day("2026-12-31"))))
                .containsExactlyInAnyOrder(
                        error("affiliations", NOT_NULL),
                        error("holdings", NOT_NULL),
                        error("trades", NOT_NULL),
                        error("windingUps", NOT_NULL),
                        error("suspendedLosses", NOT_NULL));
        // The lists a request may leave out are none.
        var optional = CapitalPropertyTestUtils.NORMALIZER.normalize(
                people.withTrusts(null).withWindingUps(null).withSuspendedLosses(null));
        assertThat(optional.getTrusts()).isEmpty();
        assertThat(optional.getWindingUps()).isEmpty();
        assertThat(optional.getSuspendedLosses()).isNullOrEmpty();
    }

    // The normalizer: each bare id named as the person, corporation or trust it is

    @Test
    void idsAreResolvedToTheRequestsParties() {
        var request =
                CapitalPropertyTestUtils.NORMALIZER.normalize(valid(passing("x", "alex", "sam", then("sam", "family")))
                        .affiliations(List.of(year(2026)
                                .corporations(List.of(held("holdco", Map.of("alex", 60, "opco", 20, "family", 20))))
                                .trusts(List.of(beneficiaries("family")
                                        .majorityInterestBeneficiaryIds(List.of(PartyId.of("alex")))
                                        .majorityInterestGroups(List.of(MajorityInterestGroup.builder()
                                                .beneficiaryIds(List.of(PartyId.of("holdco")))
                                                .build()))
                                        .contributorIds(List.of(PartyId.of("estate")))
                                        .build()))
                                .build()))
                        .windingUps(List.of(windingUp("opco")
                                .shareClasses(List.of(shareClass("common", 100)))
                                .shareholders(List.of(shares("holdco", "common", 90)))
                                .notAtArmsLength(List.of(NotAtArmsLength.builder()
                                        .corporationId(CorporationId.of("holdco"))
                                        .personIds(List.of(PartyId.of("family")))
                                        .build()))
                                .build()))
                        .suspendedLosses(List.of(carriedIn("family").build()))
                        .build()
                        .toBuilder()
                        .people(List.of(person("alex", "2026-06-15"), person("sam", "2026-06-20"), person("kit")))
                        .build());

        var account = request.getAccounts().getLast();
        assertThat(account.getOwnerId()).isEqualTo(PersonId.of("alex"));
        assertThat(account.findAcquiredAtDeathById()).contains(PersonId.of("sam"));
        assertThat(account.getAcquiredAtLaterDeaths().getFirst().getAcquiredById())
                .isEqualTo(TrustId.of("family"));
        assertThat(request.getAccounts().get(3).getOwnerId()).isEqualTo(CorporationId.of("holdco"));
        assertThat(request.getAccounts().get(3).findAcquiredAtDeathById()).isEmpty();
        var year = request.getAffiliations().getFirst();
        assertThat(year.getCorporations().getFirst().getShareholders())
                .extracting(Shareholding::getHolderId)
                .containsExactlyInAnyOrder(PersonId.of("alex"), CorporationId.of("opco"), TrustId.of("family"));
        var trust = year.getTrusts().getFirst();
        assertThat(trust.getMajorityInterestBeneficiaryIds()).containsExactly(PersonId.of("alex"));
        assertThat(trust.getMajorityInterestGroups().getFirst().getBeneficiaryIds())
                .containsExactly(CorporationId.of("holdco"));
        assertThat(trust.getContributorIds()).containsExactly(TrustId.of("estate"));
        var windingUp = request.getWindingUps().getFirst();
        assertThat(windingUp.getShareholders().getFirst().getHolderId()).isEqualTo(CorporationId.of("holdco"));
        assertThat(windingUp.getNotAtArmsLength().getFirst().getPersonIds()).containsExactly(TrustId.of("family"));
        // 90% of the one class, the rest held by no one listed, so at arm's length: s. 88(1)'s parent.
        assertThat(windingUp.parent()).contains(CorporationId.of("holdco"));
        assertThat(request.getSuspendedLosses().getFirst().getTransferorId()).isEqualTo(TrustId.of("family"));
        // Already normalized, it stays as it is.
        assertThat(CapitalPropertyTestUtils.NORMALIZER.normalize(request)).isEqualTo(request);
    }
}
