package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionTestDouble;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.projection.PlanProjection;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** The parts of a family trust's income s. 75(2) is asked about, worked from the Act before the engine ran. */
class TrustPayoutsTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final SpousalAttributionCalculator spousalAttribution = PlanningTestUtils.spousalAttributionCalculator();
    private final int designatedPersonUnderAge =
            PlanningTestUtils.corporateAttributionRules().getDesignatedPersonUnderAge();

    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final PersonId SAM = PersonId.of("p2");

    /**
     * Alex gives the trust $100 for OpCo's shares, a capital beneficiary to whom the gift may revert (s. 75(2)(a)(i));
     * Sam lends it $50,000 for them at 4%, paid each year: 2026's interest is $2,000, deducted from the trust's income
     * (s. 20(1)(c)) and kept back out of the part of its taxable dividends s. 75(2) doesn't reach, in date order (s.
     * 104(6)(b) deducts only what's payable out of the income; docs/model/trusts.md, Conventions). OpCo pays the trust
     * $1,500 on June 30 and $10,000 on December 31; the trust pays Sam half of its income and Casey, a dependant, a
     * quarter, and keeps the rest.
     *
     * <p>The gift's shares earn their part of each dividend, $100 of $50,100, with no expense, as the $2,000 of
     * interest is the borrowed money's shares' (s. 20(1)(c)). June 30: the loan's shares' $1,497.01 all kept back, the
     * gift's $2.99 the trust's income from it ($2.994012, its payouts out of it to the cent, rounded down so none
     * passes it), shared at the cent by the largest remainder (docs/model/conventions.md): $1.495, $0.7475 and $0.7475
     * floored to $1.49, $0.74 and $0.74, the two cents left to the largest fractions: Sam $1.49, Casey $0.75, $0.75
     * kept.
     * December 31: $502.99 of the interest left, kept back out of the loan's shares' $9,980.04, $9,497.01 income; Sam
     * is paid $4,748.50 (s. 104(13)), free of TOSI that year, Casey $2,374.25, a dependant's, split income (s. 120.4(1)
     * "split income" (a)(i)) which s. 75(2) doesn't reach (s. 74.5(13)), and the trust keeps $2,374.26 ($9,497.005988
     * less the $7,122.75 paid out of it to the cent), which is no one's split income. Each part is from Alex's gift by
     * the gift's share of the trust's income from its dividend ("any income ... from the property or from property
     * substituted for the property"): all of June's, December's $19.96 of $9,497.01; Alex alive and resident
     * throughout.
     */
    @Test
    void eachDividendsPartsArePaidThenKeptAndAddUpToItsIncomeNetOfInterest() throws Exception {
        var plan = dated();
        var trust = plan.request().getTrusts().getFirst();
        var asking = SpousalAttributionTestDouble.delegating(spousalAttribution);
        var received = List.of(
                dividend(LocalDate.parse("2026-06-30"), 1_500), dividend(LocalDate.parse("2026-12-31"), 10_000));

        TrustPayouts.decided(
                trust,
                Year.of(2026),
                received,
                plan,
                Map.of(OPCO, TosiFree.builder().from(Map.of(SAM, Year.of(2026))).build()),
                new TrustAttributions(asking, designatedPersonUnderAge));

        assertThat(asking.requests()).singleElement().satisfies(request -> {
            var property = request.findTrust()
                    .orElseThrow()
                    .getLentOrTransferredProperty()
                    .getFirst();
            assertThat(property.getIncomesOrLosses())
                    .extracting(p -> p.getAmount(), p -> p.isSplitIncome())
                    .containsExactly(
                            tuple(Money.of("1.49"), false),
                            tuple(Money.of("0.75"), true),
                            tuple(Money.of("0.75"), false),
                            tuple(Money.of("4748.50"), false),
                            tuple(Money.of("2374.25"), true),
                            tuple(Money.of("2374.26"), false));
            assertThat(property.getIncomesOrLosses())
                    .extracting(
                            p -> p.getActualAmountOfDividend(),
                            p -> p.getIncomeFromTheDividend(),
                            p -> weights(p.findHolding().orElseThrow()),
                            p -> p.findHolding().orElseThrow().getPropertysParts())
                    .containsExactly(
                            tuple(
                                    Money.of(1_500),
                                    Money.of("2.99"),
                                    Map.of(
                                            "contribution gift-1",
                                            Money.of(100),
                                            "contribution loan-1",
                                            Money.of(50_000)),
                                    List.of("contribution gift-1")),
                            tuple(
                                    Money.of(1_500),
                                    Money.of("2.99"),
                                    Map.of(
                                            "contribution gift-1",
                                            Money.of(100),
                                            "contribution loan-1",
                                            Money.of(50_000)),
                                    List.of("contribution gift-1")),
                            tuple(
                                    Money.of(1_500),
                                    Money.of("2.99"),
                                    Map.of(
                                            "contribution gift-1",
                                            Money.of(100),
                                            "contribution loan-1",
                                            Money.of(50_000)),
                                    List.of("contribution gift-1")),
                            tuple(
                                    Money.of(10_000),
                                    Money.of("9497.01"),
                                    Map.of(
                                            "contribution gift-1",
                                            Money.of(100),
                                            "contribution loan-1",
                                            Money.of(50_000)),
                                    List.of("contribution gift-1")),
                            tuple(
                                    Money.of(10_000),
                                    Money.of("9497.01"),
                                    Map.of(
                                            "contribution gift-1",
                                            Money.of(100),
                                            "contribution loan-1",
                                            Money.of(50_000)),
                                    List.of("contribution gift-1")),
                            tuple(
                                    Money.of(10_000),
                                    Money.of("9497.01"),
                                    Map.of(
                                            "contribution gift-1",
                                            Money.of(100),
                                            "contribution loan-1",
                                            Money.of(50_000)),
                                    List.of("contribution gift-1")));
            assertThat(property.getIncomesOrLosses())
                    .allSatisfy(p -> assertThat(p.isPersonExistsAndResident()).isTrue());
        });
    }

    /**
     * Mid-year TOSI status change (ITA s. 120.4(1.1)(c)(i), s. 74.5(13)): Sam is not free of TOSI through July 1,
     * then becomes free for the rest of 2026. The June 30 payout is split income (both in the s. 75(2) attribution
     * request and on the decided payout), while the December 31 payout is not.
     */
    @Test
    void midYearTosiChangeTestsEachPayoutOnItsDate() throws Exception {
        var plan = dated();
        var trust = plan.request().getTrusts().getFirst();
        var asking = SpousalAttributionTestDouble.delegating(spousalAttribution);
        var june = LocalDate.parse("2026-06-30");
        var december = LocalDate.parse("2026-12-31");
        var received = List.of(dividend(june, 1_500), dividend(december, 10_000));
        var midYearFree = TosiFree.builder()
                .from(Map.of(SAM, Year.of(2026)))
                .parts(Map.of(LocalDate.parse("2026-07-01"), Set.of()))
                .build();

        var decided = TrustPayouts.decided(
                trust,
                Year.of(2026),
                received,
                plan,
                Map.of(OPCO, midYearFree),
                new TrustAttributions(asking, designatedPersonUnderAge));

        assertThat(asking.requests()).singleElement().satisfies(request -> {
            var property = request.findTrust()
                    .orElseThrow()
                    .getLentOrTransferredProperty()
                    .getFirst();
            assertThat(property.getIncomesOrLosses())
                    .extracting(p -> p.getAmount(), p -> p.isSplitIncome())
                    .containsExactly(
                            tuple(Money.of("1.49"), true),
                            tuple(Money.of("0.75"), true),
                            tuple(Money.of("0.75"), false),
                            tuple(Money.of("4748.50"), false),
                            tuple(Money.of("2374.25"), true),
                            tuple(Money.of("2374.26"), false));
        });
        assertThat(decided.payouts().stream()
                        .filter(p -> p.personId().equals(SAM) && p.beneficiarys())
                        .toList())
                .extracting(TrustPayout::date, TrustPayout::split)
                .containsExactly(tuple(june, true), tuple(december, false));
    }

    /**
     * Worked from the Act before the engine ran. Alex lends the trust $50,000 at 1% for all of OpCo's shares (under the
     * 3% prescribed rate, so s. 56(4.2) doesn't save it; one of its main reasons to split income, by default): 2026's
     * interest is $500 (s. 20(1)(c): an expense of the OpCo shares alone). Someone outside the plan gave it $100 for all
     * of HoldCo's. Jo, Alex's adult child (not a designated person, so s. 74.3 doesn't reach Jo), is the one
     * beneficiary and is paid everything, free of TOSI. HoldCo pays $1,000 on June 30, the interest kept back out of it
     * first (docs/model/trusts.md, Conventions), so $500 is paid; OpCo pays $10,000 on December 31, all paid.
     *
     * <p>s. 56(4.1)(c): Jo's income from the property the loan enabled the trust to acquire, measured as s.
     * 74.3(1)(a)(ii) measures the trust's income from it: the OpCo shares' $10,000 less the loan's $500, $9,500, of the
     * $10,000 Jo is paid of OpCo's dividends, a share of 0.95. The interest kept back out of HoldCo's dividend changes
     * what's paid of it, not the OpCo shares' income.
     */
    @Test
    void aLoansShareIsOfWhatItsPayersDividendsPayAfterTheInterestKeptBackOutOfAnothers() throws Exception {
        var request = Json.mapper().readValue(TWO_PAYERS, ProjectionRequest.class);
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        var plan = projection.dated(request, RunInputs.PLAN);
        var asking = SpousalAttributionTestDouble.delegating(spousalAttribution);
        var holdco = CorporationId.of("holdco");
        var received = List.of(
                TrustReceipt.builder()
                        .trustId(TRUST)
                        .payerId(holdco)
                        .date(LocalDate.parse("2026-06-30"))
                        .type(DividendType.NON_ELIGIBLE)
                        .amount(Money.of(1_000))
                        .build(),
                dividend(LocalDate.parse("2026-12-31"), 10_000));
        var jo = PersonId.of("p3");

        var free = Map.of(
                OPCO, TosiFree.builder().from(Map.of(jo, Year.of(2026))).build(),
                holdco, TosiFree.builder().from(Map.of(jo, Year.of(2026))).build());
        var attributions = new TrustAttributions(asking, designatedPersonUnderAge);
        var order = received;
        for (var trust : plan.request().getTrusts()) {
            TrustPayouts.decided(trust, Year.of(2026), order, plan, free, attributions);
        }

        var lent = asking.requests().stream()
                .map(r -> r.findTrust().orElseThrow())
                .filter(t -> t.getLentOrTransferredProperty().stream()
                        .anyMatch(p -> p.findLoan().isPresent()))
                .toList();
        assertThat(lent.stream().flatMap(t -> t.getPayers().stream()))
                .extracting(
                        SpousalAttributionRequest.Payer::getPayer,
                        SpousalAttributionRequest.Payer::getTrustsIncomeFromTheHolding)
                .contains(tuple(OPCO.value(), Money.of(10_000)));
        assertThat(lent.stream()
                        .flatMap(t -> t.getLentOrTransferredProperty().stream())
                        .flatMap(p -> p.findLoan().stream())
                        .flatMap(l -> l.getBeneficiariesIncome().stream())
                        .flatMap(i -> i.getPayouts().stream()))
                .extracting(
                        SpousalAttributionRequest.Payout::getAmount,
                        p -> p.findPayer().orElseThrow())
                .contains(tuple(Money.of(10_000), OPCO.value()));
    }

    /**
     * Worked from the Act before the engine ran (the beneficiary-income design's hand case 1, no other designated
     * person). Alex, married to Sam all year and resident, lends the trust $50,000 interest-free for all of OpCo's
     * shares (s. 56(4.1)(b), by default one of its main reasons); someone outside the plan gives it $100 for all of
     * HoldCo's. Sam, the one beneficiary, is paid everything, free of TOSI: OpCo's $50,000 on March 31, HoldCo's
     * $50,000 on October 31.
     *
     * <p>s. 74.3(1)(a): (i) $100,000, (ii) the trust's income from the loan's property, $50,000, x (i) / (i): D
     * $50,000. D is Sam's income from Alex's property, so it falls on the earnings by their income from it: all of
     * March's (OpCo's whole is the loan's), none of October's (an outsider's gift's): Alex's non-eligible dividends
     * $50,000, booked off the two payouts by amount within their type (TrustAttributions.Moved.part: the lines are the
     * calculator's, the payout they sit on the projection's), $25,000 each. s. 56(4.1)(c)(i)(A): Sam one beneficiary, the year their period, D
     * $50,000 whole, both payouts with their payers and days; I_L = I_R = $50,000, s. 74.1 applies to all of it, so
     * s. 56(4.1) makes none of either payout Alex's.
     */
    @Test
    void aSpousesDIsWholeAndFallsOnTheLoansPayer() throws Exception {
        var request = Json.mapper().readValue(SPOUSE_TWO_PAYERS, ProjectionRequest.class);
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        var plan = projection.dated(request, RunInputs.PLAN);
        var asking = SpousalAttributionTestDouble.delegating(spousalAttribution);
        var holdco = CorporationId.of("holdco");
        var received = List.of(
                TrustReceipt.builder()
                        .trustId(TRUST)
                        .payerId(OPCO)
                        .date(LocalDate.parse("2026-03-31"))
                        .type(DividendType.NON_ELIGIBLE)
                        .amount(Money.of(50_000))
                        .build(),
                TrustReceipt.builder()
                        .trustId(TRUST)
                        .payerId(holdco)
                        .date(LocalDate.parse("2026-10-31"))
                        .type(DividendType.NON_ELIGIBLE)
                        .amount(Money.of(50_000))
                        .build());
        var free = Map.of(
                OPCO, TosiFree.builder().from(Map.of(SAM, Year.of(2026))).build(),
                holdco, TosiFree.builder().from(Map.of(SAM, Year.of(2026))).build());

        var payouts = TrustPayouts.decided(
                plan.request().getTrusts().getFirst(),
                Year.of(2026),
                received,
                plan,
                free,
                new TrustAttributions(asking, designatedPersonUnderAge));

        var beneficiaries = asking.requests().stream()
                .flatMap(r -> r.findTrust().orElseThrow().getLentOrTransferredProperty().stream())
                .flatMap(p -> p.findLoan().stream())
                .flatMap(l -> l.getBeneficiariesIncome().stream())
                .toList();
        assertThat(beneficiaries).singleElement().satisfies(sam -> {
            assertThat(sam.getDeemedIncomeFromTheProperty()).isEqualTo(Money.of(50_000));
            assertThat(sam.getAttributionPeriods())
                    .extracting(
                            SpousalAttributionRequest.Period::getStartDate,
                            SpousalAttributionRequest.Period::getEndDate)
                    .containsExactly(tuple(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31")));
            assertThat(sam.getPayouts())
                    .extracting(
                            SpousalAttributionRequest.Payout::getDate,
                            SpousalAttributionRequest.Payout::getAmount,
                            p -> p.findPayer().orElseThrow(),
                            SpousalAttributionRequest.Payout::isNotDealingAtArmsLength)
                    .containsExactly(
                            tuple(LocalDate.parse("2026-03-31"), Money.of(50_000), "opco", true),
                            tuple(LocalDate.parse("2026-10-31"), Money.of(50_000), "holdco", true));
        });
        assertThat(payouts.payouts().stream().filter(p -> p.attributedBy() != null))
                .extracting(TrustPayout::attributedBy, TrustPayout::date, TrustPayout::amount)
                .containsExactly(
                        tuple(TrustPayout.AttributedBy.SECTION_74_3, LocalDate.parse("2026-03-31"), Money.of(25_000)),
                        tuple(TrustPayout.AttributedBy.SECTION_74_3, LocalDate.parse("2026-10-31"), Money.of(25_000)));
    }

    /**
     * A payer's dividends of a day are one payment: OpCo pays the trust $20,001 on December 31, typed first as $10,000.51
     * eligible and $10,000.49 non-eligible, or, in another run of the plan (its year-end election or its draws moved),
     * $12,000.51 and $8,000.49. Each beneficiary is paid the same cash at the cent either way, its allocation's part of the day's
     * income, every type's together, rounded down (s. 104(6)(b)); the types only designate it (s. 104(19)), each within
     * its own income.
     */
    @Test
    void aRetypeMovesAPaymentsDesignationsNotItsCash() throws Exception {
        var plan = dated();
        var trust = plan.request().getTrusts().getFirst();
        var free =
                Map.of(OPCO, TosiFree.builder().from(Map.of(SAM, Year.of(2026))).build());
        var attributions = new TrustAttributions(spousalAttribution, designatedPersonUnderAge);
        var day = LocalDate.parse("2026-12-31");
        var first = List.of(
                dividend(day, DividendType.ELIGIBLE, "10000.51"), dividend(day, DividendType.NON_ELIGIBLE, "10000.49"));
        var retyped = List.of(
                dividend(day, DividendType.ELIGIBLE, "12000.51"), dividend(day, DividendType.NON_ELIGIBLE, "8000.49"));

        var before = TrustPayouts.decided(trust, Year.of(2026), first, plan, free, attributions)
                .payouts();
        var after = TrustPayouts.decided(trust, Year.of(2026), retyped, plan, free, attributions)
                .payouts();

        assertThat(cash(after)).isEqualTo(cash(before)).isNotEmpty();
        assertThat(cash(before).values()).allSatisfy(paid -> assertThat(paid).isEqualTo(paid));
        var runs = List.of(before, after);
        var receipts = List.of(first, retyped);
        for (int run = 0; run < runs.size(); run++) {
            var payouts = runs.get(run);
            var received = receipts.get(run);
            for (var dividend : received) {
                Money designated = Money.sum(payouts.stream()
                        .filter(p -> !p.kept() && p.type() == dividend.type())
                        .map(TrustPayout::amount)
                        .toList());
                assertThat(designated).isLessThanOrEqualTo(dividend.amount());
            }
        }
    }

    /**
     * Worked from the Act before the engine ran. OpCo pays the trust $10,000 of non-eligible dividends and $1,002 of
     * capital dividends on December 31; its year finds the CDA immediately before them less, and pays the $1,002
     * non-eligible instead (s. 83(2)(a)). The trust decided its payouts on the day on the dividends as received: the
     * capital dividend no income to pay out (s. 83(2)), so nothing of the $1,002 was paid or payable in the year (s.
     * 104(24)), and it's the trust's income kept. It's income from OpCo's shares all the same, and s. 75(2) deems "any
     * income ... from the property or from property substituted for the property" the contributor's: Alex's gift bought
     * $100 of the $50,100 the shares cost, so $1,002 x 100 / 50,100 = $2.00 of it is Alex's, kept, a non-eligible
     * dividend on a slip in Alex's name; the loan's $1,000 the trust's (the interest is kept back out of the dividends
     * it decided its payouts on, not out of what it never could pay). The payouts as decided don't move.
     */
    @Test
    void aRetypedPartOnAReversionaryGiftsSharesIsItsContributorsKept() throws Exception {
        var plan = dated();
        var trust = plan.request().getTrusts().getFirst();
        var free =
                Map.of(OPCO, TosiFree.builder().from(Map.of(SAM, Year.of(2026))).build());
        var attributions = new TrustAttributions(spousalAttribution, designatedPersonUnderAge);
        var day = LocalDate.parse("2026-12-31");
        var asDecided = List.of(dividend(day, 10_000));

        var without = TrustPayouts.decided(trust, Year.of(2026), asDecided, plan, free, attributions);
        var with = TrustPayouts.decided(
                trust,
                Year.of(2026),
                TrustPayouts.Receipts.builder()
                        .received(asDecided)
                        .retyped(List.of(dividend(day, 1_002)))
                        .build(),
                plan,
                free,
                attributions);

        assertThat(with.ofRetyped()).singleElement().satisfies(p -> {
            assertThat(p.taxpayerId()).isEqualTo(PersonId.of("p1"));
            assertThat(p.kept()).isTrue();
            assertThat(p.contributors()).isTrue();
            assertThat(p.type()).isEqualTo(DividendType.NON_ELIGIBLE);
            assertThat(p.date()).isEqualTo(day);
            assertThat(p.amount()).isEqualTo(Money.of("2.00"));
            assertThat(p.income()).isEqualTo(Money.of("2.00"));
        });
        assertThat(with.payouts()).containsExactlyElementsOf(concat(without.payouts(), with.ofRetyped()));
        // Before the year's weighing: as paidOrKept made it, whose death s. 104(4)(a) fixes not yet asked.
        assertThat(with.unweighed().subList(0, without.unweighed().size()))
                .containsExactlyElementsOf(without.unweighed());
        assertThat(with.unweighed()
                        .subList(without.unweighed().size(), with.unweighed().size()))
                .extracting(TrustPayout::taxpayerId, TrustPayout::amount, TrustPayout::kept, TrustPayout::contributors)
                .containsExactly(tuple(PersonId.of("p1"), Money.of("2.00"), true, true));
        assertThat(without.ofRetyped()).isEmpty();
    }

    private static List<TrustPayout> concat(List<TrustPayout> a, List<TrustPayout> b) {
        var all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    /** Each beneficiary's cash: what's paid them, whoever's income its parts are. */
    private static Map<PersonId, Money> cash(List<TrustPayout> payouts) {
        var cash = new TreeMap<PersonId, Money>(Comparator.comparing(PersonId::value));
        payouts.stream()
                .filter(p -> !p.kept())
                .forEach(p -> cash.merge(p.personId().requirePerson(), p.amount(), Money::plus));
        return cash;
    }

    private static TrustReceipt dividend(LocalDate date, DividendType type, String amount) {
        return dividend(date, 0).toBuilder().type(type).amount(Money.of(amount)).build();
    }

    private static TrustReceipt dividend(LocalDate date, long amount) {
        return TrustReceipt.builder()
                .trustId(TRUST)
                .payerId(OPCO)
                .date(date)
                .type(DividendType.NON_ELIGIBLE)
                .amount(Money.of(amount))
                .build();
    }

    private DatedPlan dated() throws Exception {
        var request = Json.mapper().readValue(PLAN, ProjectionRequest.class);
        // The engine's own dating (PlanProjection#dated), the only maker of a DatedPlan.
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        return projection.dated(request, RunInputs.PLAN);
    }

    private static final String PLAN = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 90},
                {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 90},
                {"_type": "DEPENDANT", "id": "kid", "name": "Casey", "birthDate": "2016-01-01"}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "corporations": [
                {"id": "opco", "name": "OpCo",
                 "shareholders": [{"holderId": "family-trust", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]}
              ],
              "trusts": [
                {"id": "family-trust", "name": "Family trust", "created": "2026-01-01",
                 "beneficiaries": [
                   {"beneficiaryId": "p1", "income": false},
                   {"beneficiaryId": "p2"},
                   {"beneficiaryId": "kid"}
                 ],
                 "allocation": {"_type": "SHARES", "shares": [
                   {"beneficiaryId": "p2", "share": 0.5},
                   {"beneficiaryId": "kid", "share": 0.25}
                 ]},
                 "contributions": [
                   {"_type": "GIFT", "id": "gift-1", "contributorId": "p1", "date": "2026-01-01", "amount": 100,
                    "corporationId": "opco"},
                   {"_type": "LOAN", "id": "loan-1", "contributorId": "p2", "date": "2026-01-01", "amount": 50000,
                    "corporationId": "opco", "interestRate": 0.04}
                 ]}
              ]
            }
            """;

    private static final String SPOUSE_TWO_PAYERS = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 90},
                {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 90}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "corporations": [
                {"id": "opco", "name": "OpCo",
                 "shareholders": [{"holderId": "family-trust", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]},
                {"id": "holdco", "name": "HoldCo",
                 "shareholders": [{"holderId": "family-trust", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]}
              ],
              "trusts": [
                {"id": "family-trust", "name": "Family trust", "created": "2026-01-01",
                 "beneficiaries": [{"beneficiaryId": "p2"}],
                 "contributions": [
                   {"_type": "LOAN", "id": "loan-2", "contributorId": "p1", "date": "2026-01-01", "amount": 50000,
                    "corporationId": "opco", "interestRate": 0},
                   {"_type": "GIFT", "id": "gift-2", "date": "2026-01-01", "amount": 100, "corporationId": "holdco"}
                 ]}
              ],
              "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "2000-01-01"}]
            }
            """;

    private static final String TWO_PAYERS = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 90},
                {"_type": "TAXPAYER", "id": "p3", "name": "Jo", "birthDate": "2000-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 90}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "corporations": [
                {"id": "opco", "name": "OpCo",
                 "shareholders": [{"holderId": "family-trust", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]},
                {"id": "holdco", "name": "HoldCo",
                 "shareholders": [{"holderId": "family-trust", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]}
              ],
              "trusts": [
                {"id": "family-trust", "name": "Family trust", "created": "2026-01-01",
                 "beneficiaries": [{"beneficiaryId": "p3"}],
                 "contributions": [
                   {"_type": "LOAN", "id": "loan-3", "contributorId": "p1", "date": "2026-01-01", "amount": 50000,
                    "corporationId": "opco", "interestRate": 0.01},
                   {"_type": "GIFT", "id": "gift-3", "date": "2026-01-01", "amount": 100, "corporationId": "holdco"}
                 ]}
              ]
            }
            """;

    /** A holding's weights as the amounts each contribution gave. */
    private static Map<String, Money> weights(SpousalAttributionRequest.Holding holding) {
        var amounts = new LinkedHashMap<String, Money>();
        holding.getParts().forEach((name, weight) -> amounts.put(name, Money.of(weight)));
        return amounts;
    }
}
