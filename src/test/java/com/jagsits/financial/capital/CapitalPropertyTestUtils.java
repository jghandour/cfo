package com.jagsits.financial.capital;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.capital.CapitalPropertyRequest.Account;
import com.jagsits.financial.capital.CapitalPropertyRequest.Acquisition;
import com.jagsits.financial.capital.CapitalPropertyRequest.Corporation;
import com.jagsits.financial.capital.CapitalPropertyRequest.Disposition;
import com.jagsits.financial.capital.CapitalPropertyRequest.DividendReceived;
import com.jagsits.financial.capital.CapitalPropertyRequest.Holding;
import com.jagsits.financial.capital.CapitalPropertyRequest.LaterDeath;
import com.jagsits.financial.capital.CapitalPropertyRequest.Person;
import com.jagsits.financial.capital.CapitalPropertyRequest.Spouses;
import com.jagsits.financial.capital.CapitalPropertyRequest.Trust;
import com.jagsits.financial.capital.CapitalPropertyRequest.TrustBeneficiaries;
import com.jagsits.financial.capital.CapitalPropertyRequest.WindingUp;
import com.jagsits.financial.capital.CapitalPropertyRequest.YearAffiliations;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Wires the capital property calculator and its normalizer without Spring, as {@link CapitalPropertyBeanConfig} does,
 * and builds the parts of a request the capital property tests share (a part a second test class needs moves here): one
 * security, "X", unless a test names another.
 */
public final class CapitalPropertyTestUtils {

    static final String X = "X";
    static final ShareClassId VOTING = ShareClassId.of("voting");

    static final CapitalPropertyRules RULES = CapitalPropertyBeanConfig.capitalPropertyRules(
                    ReferenceDataTestUtils.of())
            .file();
    static final Rate SMALL_HOLDING_THRESHOLD = RULES.getSmallHoldingThreshold();
    static final CapitalPropertyCalculator CALCULATOR = calculator();
    static final CapitalPropertyNormalizer NORMALIZER = new CapitalPropertyBeanConfig()
            .capitalPropertyNormalizer(ValidatorTestUtils.of(
                    Map.of(
                            KnownCapitalPropertyReferences.Validator.class,
                            () -> new KnownCapitalPropertyReferences.Validator(RULES)),
                    CALCULATOR));

    private CapitalPropertyTestUtils() {}

    public static CapitalPropertyRules rules() {
        return RULES;
    }

    /** A calculator of its own: a test of what is built at construction takes one, not the shared one. */
    public static CapitalPropertyCalculator calculator() {
        return new CapitalPropertyBeanConfig().capitalPropertyCalculator(ReferenceDataTestUtils.of(), "test");
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static CapitalPropertyResponse calculate(CapitalPropertyRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    /**
     * Alex, Sam and Kit; HoldCo, OpCo and SisterCo; a family trust and a second one; each with an account, Alex with
     * two, and Alex's and Sam's TFSAs. A test names the facts and the trades.
     */
    static CapitalPropertyRequest.CapitalPropertyRequestBuilder household() {
        return CapitalPropertyRequest.builder()
                .people(List.of(person("alex"), person("sam"), person("kit")))
                .corporations(List.of(corporation("holdco"), corporation("opco"), corporation("sisterco")))
                .trusts(List.of(trust("family"), trust("second")))
                .accounts(List.of(
                        account("alex-n", "alex"),
                        account("alex-2", "alex"),
                        registered("alex-tfsa", "alex"),
                        account("sam-n", "sam"),
                        registered("sam-tfsa", "sam"),
                        account("kit-n", "kit"),
                        account("holdco-n", "holdco"),
                        account("opco-n", "opco"),
                        account("sisterco-n", "sisterco"),
                        account("family-n", "family"),
                        account("second-n", "second")));
    }

    static Person person(String id) {
        return Person.builder().id(PersonId.of(id)).build();
    }

    static Person person(String id, String dateOfDeath) {
        return Person.builder()
                .id(PersonId.of(id))
                .dateOfDeath(LocalDate.parse(dateOfDeath))
                .build();
    }

    static Corporation corporation(String id) {
        return Corporation.builder().id(CorporationId.of(id)).build();
    }

    static Trust trust(String id) {
        return Trust.builder().id(TrustId.of(id)).build();
    }

    static Account account(String id, String owner) {
        return Account.builder().id(AccountId.of(id)).ownerId(PartyId.of(owner)).build();
    }

    /** An account its owner's death passes to the taker, and each later death to its own. */
    static Account passing(String id, String owner, String taker, LaterDeath... later) {
        return Account.builder()
                .id(AccountId.of(id))
                .ownerId(PartyId.of(owner))
                .acquiredAtDeathById(PartyId.of(taker))
                .acquiredAtLaterDeaths(List.of(later))
                .build();
    }

    static LaterDeath then(String deceased, String taker) {
        return LaterDeath.builder()
                .deceasedId(PersonId.of(deceased))
                .acquiredById(PartyId.of(taker))
                .build();
    }

    static Account registered(String id, String owner) {
        return Account.builder()
                .id(AccountId.of(id))
                .ownerId(PartyId.of(owner))
                .registered(true)
                .build();
    }

    /** What the account held of X at the end of the day. */
    static Holding holding(String account, String date, int units) {
        return Holding.builder()
                .accountId(AccountId.of(account))
                .security(X)
                .date(LocalDate.parse(date))
                .units(BigDecimal.valueOf(units))
                .build();
    }

    static Acquisition buy(String date, String account, int units) {
        return Acquisition.builder()
                .date(LocalDate.parse(date))
                .accountId(AccountId.of(account))
                .security(X)
                .units(BigDecimal.valueOf(units))
                .build();
    }

    /** A sale of X: its proceeds and the adjusted cost base its owner's records give. */
    static Disposition.DispositionBuilder<?, ?> sale(
            String date, String account, int units, String proceeds, String adjustedCostBase) {
        return Disposition.builder()
                .date(LocalDate.parse(date))
                .accountId(AccountId.of(account))
                .security(X)
                .units(BigDecimal.valueOf(units))
                .proceeds(Money.of(proceeds))
                .adjustedCostBase(Money.of(adjustedCostBase));
    }

    static Disposition sell(String date, String account, int units, String proceeds, String adjustedCostBase) {
        return sale(date, account, units, proceeds, adjustedCostBase).build();
    }

    static DividendReceived.DividendReceivedBuilder dividend(DividendReceived.Kind kind, String amount) {
        return DividendReceived.builder().kind(kind).amount(money(amount));
    }

    static TrustBeneficiaries.TrustBeneficiariesBuilder beneficiaries(String trust) {
        return TrustBeneficiaries.builder().trustId(TrustId.of(trust));
    }

    static ShareClass shareClass(String id, int issued) {
        return ShareClass.builder()
                .id(ShareClassId.of(id))
                .issuedShares(BigDecimal.valueOf(issued))
                .build();
    }

    static Shareholding shares(String holder, String shareClass, int shares) {
        return Shareholding.builder()
                .holderId(PartyId.of(holder))
                .shareClassId(ShareClassId.of(shareClass))
                .shares(BigDecimal.valueOf(shares))
                .build();
    }

    static WindingUp.WindingUpBuilder windingUp(String corporation, String date) {
        return WindingUp.builder().corporationId(CorporationId.of(corporation)).date(day(date));
    }

    static YearAffiliations.YearAffiliationsBuilder year(int year) {
        return YearAffiliations.builder().year(Year.of(year));
    }

    static Spouses spouses(String first, String second) {
        return Spouses.builder()
                .first(PersonId.of(first))
                .second(PersonId.of(second))
                .build();
    }

    /** A corporation's one voting class of 100 shares, held as given; the rest by no one of the request. */
    static Shareholdings held(String corporation, Map<String, Integer> votes) {
        var shareholders = new ArrayList<Shareholding>(votes.size());
        votes.forEach((holder, shares) -> shareholders.add(Shareholding.builder()
                .holderId(PartyId.of(holder))
                .shareClassId(VOTING)
                .shares(BigDecimal.valueOf(shares))
                .build()));
        return Shareholdings.builder()
                .corporationId(CorporationId.of(corporation))
                .shareClasses(List.of(ShareClass.builder()
                        .id(VOTING)
                        .voting(true)
                        .issuedShares(BigDecimal.valueOf(100))
                        .build()))
                .shareholders(shareholders)
                .build();
    }
}
