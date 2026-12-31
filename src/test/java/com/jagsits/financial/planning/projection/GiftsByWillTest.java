package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A will's gifts to charities through the whole projection (docs/model/estates.md): paid once, on the day the estate
 * certificate is applied for, from the cash-flow account at a death with a survivor and by the estate at the last; and
 * claimed on the final return, the year before and the estate's T3, which with what the T3 carries forward add up to
 * the gift, each dollar deducted once (s. 118.1(1) "total charitable gifts"). The figures are the scenarios' hand
 * checks'.
 */
class GiftsByWillTest implements WithAssertions {

    private static final Money GIFT = Money.of(100_000);

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final FromPlan fromPlan = PlanningTestUtils.fromPlan();
    private final PersonalTaxCalculator personalTaxCalculator = PlanningTestUtils.personalTaxCalculator();

    /** Alex dies at the end of 2027, Sam surviving: probate applied for on January 1, 2028. */
    @Test
    void atADeathWithASurvivorTheGiftIsPaidOnceFromTheCashFlowAccountAndClaimedOnce() {
        var response = explained("gifts-by-will-survivor");

        var gifts = flows(response, "GiftByWill");
        assertThat(gifts).hasSize(1);
        var gift = gifts.getFirst();
        assertThat(gift.path("date").asString()).isEqualTo("2028-01-01");
        assertThat(gift.path("personId").asString()).isEqualTo("p1");
        assertThat(money(gift, "amount")).isEqualTo(GIFT);
        var paid = flows(response, "Withdrawal").stream()
                .filter(w -> w.path("date").asString().equals("2028-01-01")
                        && money(w, "amount").equals(GIFT))
                .toList();
        assertThat(paid).hasSize(1);
        assertThat(paid.getFirst().path("fromAccountId").asString()).isEqualTo("chequing");
        assertThat(paid.getFirst().path("origin").asString()).isEqualTo("MANDATORY");

        var estate = estate(response);
        assertThat(money(estate, "charitableGiftsByWill")).isEqualTo(GIFT);
        Money finalReturn = money(tax(response, 2027, "p1"), "allowableDonations");
        Money yearBefore = carriedBack(response, 2027, "p1");
        Money t3 = money(estate.path("estateReturn"), "donationsClaimed");
        Money lost = money(estate.path("estateReturn"), "donationsCarriedForward");
        assertThat(finalReturn).isEqualTo(Money.of(new BigDecimal("50091.63")));
        assertThat(yearBefore).isEqualTo(Money.of(new BigDecimal("49908.29")));
        assertThat(t3).isEqualTo(Money.ZERO);
        assertThat(lost).isEqualTo(Money.of(new BigDecimal("0.08")));
        assertThat(finalReturn.plus(yearBefore).plus(t3).plus(lost)).isEqualTo(GIFT);
        // Never the couple's pool: Sam's returns claim none of it.
        for (var year : List.of(2026, 2027, 2028)) {
            assertThat(money(tax(response, year, "p2"), "allowableDonations"))
                    .as("Sam's %s", year)
                    .isEqualTo(Money.ZERO);
        }
    }

    /**
     * An estate without shares whose first T3 keeps the $5,000 CPP death benefit (no surviving spouse, never drew CPP,
     * no heirs in the plan): with a $49,000 will gift on {@code gifts-by-will-first-year}'s Alex, the final return
     * claims $45,304.85 at the federal tax (leaving $3,695.15), the T3 takes its share first ($2,517.23, zeroing its
     * $700.00 federal tax via $200 × 14% + $2,317.23 × 29% = $28.00 + $672.00, leaving $1,177.92 lost), and the final
     * return then raises by at most what the T3 leaves, never taking the T3's $2,517.23: $46,482.76 is the least claim
     * giving the same Ontario credit as $46,482.77 ($46,282.76 × 11.16% = $5,165.1560 rounds to $5,165.16), leaving
     * $0.01 carried forward on the T3.
     */
    @Test
    void t3WithCppDeathBenefitClaimsFirstBeforeTheFinalReturnRaises() {
        var tree = (tools.jackson.databind.node.ObjectNode) Json.mapper()
                .readTree(Path.of(
                                "src/test/resources/scenarios/projections/estates/gifts-by-will-first-year/request.json")
                        .toFile());
        var person = (tools.jackson.databind.node.ObjectNode)
                tree.withArray("people").get(0);
        person.put("charitableGiftsByWill", 49000);
        var cpp = person.putObject("cpp");
        cpp.put("_type", "EARNINGS");
        cpp.putObject("starts").put("_type", "DATE").put("date", "2031-07-01");
        var earnings = cpp.putObject("earnings");
        for (int year = 1990; year <= 1999; year++) {
            earnings.put(Integer.toString(year), 50000);
        }
        var request = Json.mapper().treeToValue(tree, ProjectionRequest.class);
        var response = Json.mapper().valueToTree(engine.project(request, false));

        var estate = estate(response);
        Money gift = Money.of(49_000);
        Money finalReturn = money(tax(response, 2027, "p1"), "allowableDonations");
        Money t3Claimed = money(estate.path("estateReturn"), "donationsClaimed");
        Money t3Tax = money(estate.path("estateReturn"), "totalTax");
        Money left = money(estate.path("estateReturn"), "donationsCarriedForward");
        assertThat(money(estate, "cppDeathBenefit")).isEqualTo(Money.of(5_000));
        assertThat(t3Claimed).isEqualTo(Money.of(new BigDecimal("2517.23")));
        assertThat(t3Tax).isEqualTo(Money.ZERO);
        assertThat(finalReturn).isEqualTo(Money.of(new BigDecimal("46482.76")));
        assertThat(left).isEqualTo(Money.of(new BigDecimal("0.01")));
        assertThat(finalReturn.plus(t3Claimed).plus(left)).isEqualTo(gift);
    }

    /**
     * When a dying person with a filed year before gives both a $50,000 lifetime gift in the year of death and a
     * $50,000 will gift (leaving part of the lifetime gift unclaimed after 2027's federal claim), having the year
     * before in the request lets personal tax raise both 2027 (to $50,091.63) and 2026 (to $49,908.29) past the federal
     * tax rather than blocking the raise behind the unclaimed lifetime gift.
     */
    @Test
    void lifetimeGiftAlongsideWillGiftWithYearBeforeRaisesBothReturns() {
        var tree = (tools.jackson.databind.node.ObjectNode) Json.mapper()
                .readTree(Path.of(
                                "src/test/resources/scenarios/projections/estates/gifts-by-will-carried-back/request.json")
                        .toFile());
        var person = (tools.jackson.databind.node.ObjectNode)
                tree.withArray("people").get(0);
        person.put("charitableGiftsByWill", 50000);
        var expenses = ((tools.jackson.databind.node.ObjectNode) tree.path("budget")).putArray("expenses");
        var donation = expenses.addObject();
        donation.put("id", "lifetime-gift");
        donation.put("name", "Charity");
        donation.putObject("amount").put("_type", "FIXED").put("value", 50000);
        donation.put("frequency", "SINGLE");
        donation.putObject("starts").put("_type", "DATE").put("date", "2027-03-01");
        donation.put("credit", "DONATION");
        donation.put("fromAccountId", "chequing");

        var request = Json.mapper().treeToValue(tree, ProjectionRequest.class);
        var response = Json.mapper().valueToTree(engine.project(request, false));

        var estate = estate(response);
        Money finalReturn = money(tax(response, 2027, "p1"), "allowableDonations");
        Money yearBefore = carriedBack(response, 2027, "p1");
        Money left = money(estate.path("estateReturn"), "donationsCarriedForward");
        assertThat(finalReturn).isEqualTo(Money.of(new BigDecimal("50091.63")));
        assertThat(yearBefore).isEqualTo(Money.of(new BigDecimal("49908.29")));
        assertThat(left).isEqualTo(Money.of(new BigDecimal("0.08")));
    }

    /**
     * When a dying single parent with salary owed at death (s. 70(2) separate return of rights or things) and an
     * eligible child dependant has a will gift raised past the federal tax, the separate return keeps its eligible
     * dependant credit (never dropping it by writing {@code claimsSpouseAmount = false} without a named dependant) and
     * the raised will gift lowers tax on the returns.
     */
    @Test
    void separateRightsOrThingsReturnWithEligibleDependantKeepsDependantCreditWhenWillGiftRaises() {
        var tree = (tools.jackson.databind.node.ObjectNode) Json.mapper()
                .readTree(Path.of(
                                "src/test/resources/scenarios/projections/corporations/salary-owed-at-death-no-spouse/request.json")
                        .toFile());
        var people = tree.withArray("people");
        var p1 = (tools.jackson.databind.node.ObjectNode) people.get(0);
        p1.put("charitableGiftsByWill", 200000);
        var child = people.addObject();
        child.put("_type", "DEPENDANT");
        child.put("id", "d1");
        child.put("name", "Kid");
        child.put("birthDate", "2018-01-01");
        tree.remove("supporterIds");
        var relationships = tree.putArray("relationships");
        var union = relationships.addObject();
        union.put("_type", "UNION");
        union.putArray("personIds").add("p1").add("p2");
        union.put("startDate", "2015-01-01");
        union.put("endDate", "2022-06-30");
        union.put("divorceDate", "2023-06-30");
        var parent = relationships.addObject();
        parent.put("_type", "PARENT");
        parent.put("parentId", "p1");
        parent.put("childId", "d1");
        var chequing = tree.withArray("accounts").addObject();
        chequing.put("id", "p1-chequing");
        chequing.put("name", "Alex Chequing");
        chequing.put("_type", "CHEQUING");
        chequing.put("ownerId", "p1");
        chequing.put("balance", 150000);
        chequing.put("annualReturnRate", 0);
        // Add regular salary in 2026 so both the final return and the separate return have tax before the will gift.
        var incomes = tree.withArray("incomes");
        var regular = incomes.addObject();
        regular.put("_type", "SALARY");
        regular.put("id", "regular");
        regular.put("name", "Salary");
        regular.put("personId", "p1");
        regular.putObject("amount").put("_type", "FIXED").put("value", 100000);
        regular.put("frequency", "YEARLY");
        regular.putObject("starts").put("_type", "DATE").put("date", "2026-01-01");
        regular.putObject("ends").put("_type", "DATE").put("date", "2026-06-30");
        // Raise OpCo's salary to $120,000 while keeping OpCo's $30,000 cash so ~$91k stays unpaid at death
        // (rights or things under s. 70(2)), leaving both federal and Ontario tax on the separate return even after
        // the basic personal and eligible dependant credits.
        ((tools.jackson.databind.node.ObjectNode) incomes.get(0).path("amount")).put("value", 120000);

        var request = Json.mapper().treeToValue(tree, ProjectionRequest.class);
        var response = Json.mapper().valueToTree(engine.project(request, true));
        var p1Tax = tax(response, 2026, "p1");
        Money finalDonations = money(p1Tax, "allowableDonations");
        Money separateDonations = money(p1Tax, "rightsOrThingsDonations");
        Money separateTax = money(p1Tax, "rightsOrThingsTax");
        // Both returns raise past federal tax (zeroing tax on the separate return; Ontario health premium is only on
        // the final return), and the separate return's taxRequest round-trip keeps d1's eligible dependant credit
        // intact (never writing claimsSpouseAmount = false without naming d1).
        assertThat(finalDonations).isGreaterThan(Money.ZERO);
        assertThat(separateDonations).isGreaterThan(Money.ZERO);
        assertThat(separateTax).isEqualTo(Money.ZERO);
        var taxRequest = requireNonNull(fromPlan.calculatorRequestsOfEachYear(request, RunInputs.PLAN)
                .get(Year.of(2026))
                .personalTax());
        var roundTripped = personalTaxCalculator.optimized(taxRequest);
        var p1RoundTripped =
                roundTripped.result().people().get(PersonId.of("p1")).tax();
        assertThat(p1RoundTripped.findAllowableDonations()).contains(finalDonations);
        assertThat(p1RoundTripped.findRightsOrThingsDonations()).contains(separateDonations);
        assertThat(p1RoundTripped.rightsOrThingsTax()).isEqualTo(separateTax);
        assertThat(roundTripped.request().request().getDependants())
                .singleElement()
                .satisfies(dep -> assertThat(dep.findClaims()
                                .flatMap(
                                        PersonalTaxRequest.Dependant.Claims
                                                ::findRightsOrThingsEligibleDependantClaimantId))
                        .contains(PersonId.of("p1")));
    }

    @Test
    void sharesEstateRaisesFinalReturnPastFederalTaxAfterT3Claims() {
        var response = explained("gifts-by-will-first-year-with-shares");
        var estate = estate(response);
        Money finalReturn = money(tax(response, 2027, "p1"), "allowableDonations");
        Money t3Claimed = money(estate.path("estateReturn"), "donationsClaimed");
        Money lost = money(estate.path("estateReturn"), "donationsCarriedForward");
        assertThat(estate.path("sharesWay").asString()).isEqualTo("DOUBLE_TAX");
        assertThat(finalReturn).isEqualTo(Money.of(new BigDecimal("78072.81")));
        assertThat(t3Claimed).isEqualTo(Money.of(new BigDecimal("6423.53")));
        assertThat(lost).isEqualTo(Money.of(new BigDecimal("15503.66")));
        assertThat(finalReturn.plus(t3Claimed).plus(lost)).isEqualTo(GIFT);
        assertThat(money(estate, "sharesFinalReturnTax")).isEqualTo(Money.of(new BigDecimal("-926.63")));
    }

    @Test
    void sharesEstateRaisesYearBeforeAfterT3ClaimsWhenLossWentTwoYearsBack() {
        var response = explained("gifts-by-will-loss-two-years-back-after-held-gifts");
        Money yearBefore = carriedBack(response, 2028, "p1");
        var estate = estate(response);
        Money t3Claimed = money(estate.path("estateReturn"), "donationsClaimed");
        Money lost = money(estate.path("estateReturn"), "donationsCarriedForward");
        assertThat(yearBefore).isEqualTo(Money.of(new BigDecimal("43195.29")));
        assertThat(t3Claimed).isEqualTo(Money.of(new BigDecimal("16804.71")));
        assertThat(lost).isEqualTo(Money.ZERO);
        assertThat(yearBefore.plus(t3Claimed).plus(lost)).isEqualTo(Money.of(60_000));
    }

    /**
     * When a shares estate has a filed year before and unclaimed lifetime gifts in the year of death (so {@code
     * SharesAtDeathCalculator}, without {@code precedingYears}, keeps the final return at the federal tax), {@code
     * CarryBackBook} holds the death-year final return where {@code SharesAtDeath} filed it instead of letting {@code
     * FINAL_RETURN} consume and discard lost gifts ahead of {@code YEAR_BEFORE}: {@code YEAR_BEFORE} still raises past
     * its federal tax to wipe out its basic provincial tax.
     */
    @Test
    void sharesEstateRaisesYearBeforeWhenLifetimeGiftBlocksFinalReturnRaise() {
        var tree = (tools.jackson.databind.node.ObjectNode) Json.mapper()
                .readTree(Path.of(
                                "src/test/resources/scenarios/projections/estates/gifts-by-will-double-tax-leaves-year-before-room/request.json")
                        .toFile());
        var person = (tools.jackson.databind.node.ObjectNode)
                tree.withArray("people").get(0);
        person.put("charitableGiftsByWill", 40000);
        var expenses = tree.path("budget").withArray("expenses");
        ((tools.jackson.databind.node.ObjectNode) expenses.get(0).path("amount")).put("value", 50000);
        var donation = expenses.addObject();
        donation.put("id", "lifetime-gift");
        donation.put("name", "Charity");
        donation.putObject("amount").put("_type", "FIXED").put("value", 45000);
        donation.put("frequency", "SINGLE");
        donation.putObject("starts").put("_type", "DATE").put("date", "2027-03-01");
        donation.put("credit", "DONATION");
        donation.put("fromAccountId", "chequing");

        var request = Json.mapper().treeToValue(tree, ProjectionRequest.class);
        var response = Json.mapper().valueToTree(engine.project(request, false));

        // 2027 has unclaimed lifetime ownGifts, so SharesAtDeath keeps 2027 at its federal tax claim; CarryBackBook
        // holds 2027 there so every remaining lost dollar goes to 2026 (raising 2026 past its $31,185.30 federal tax
        // claim, leaving only $0.04 of provincial credit rounding carried forward on the estate's T3 rather than
        // wasting lost gifts on a discarded FINAL_RETURN raise).
        Money finalReturn = money(tax(response, 2027, "p1"), "allowableDonations");
        Money yearBefore = carriedBack(response, 2027, "p1");
        var estate = estate(response);
        Money t3Claimed = money(estate.path("estateReturn"), "donationsClaimed");
        Money lost = money(estate.path("estateReturn"), "donationsCarriedForward");
        assertThat(yearBefore).isGreaterThan(Money.of(44_000));
        assertThat(lost).isEqualTo(Money.of(new BigDecimal("0.04")));
        assertThat(finalReturn.plus(yearBefore).plus(t3Claimed).plus(lost)).isEqualTo(Money.of(85_000));
    }

    private JsonNode explained(String scenario) {
        var request = Json.mapper()
                .readValue(
                        Path.of("src/test/resources/scenarios/projections/estates", scenario, "request.json")
                                .toFile(),
                        ProjectionRequest.class);
        return Json.mapper().valueToTree(engine.project(request, true));
    }

    private static List<JsonNode> flows(JsonNode response, String type) {
        var found = new ArrayList<JsonNode>();
        for (var year : response.path("years")) {
            for (var flow : year.path("trace").path("household")) {
                if (type.equals(flow.path("_type").asString())) {
                    found.add(flow);
                }
            }
        }
        return found;
    }

    private static JsonNode estate(JsonNode response) {
        for (var estate : response.path("summary").path("estates")) {
            if (estate.path("nominal").path("personId").asString().equals("p1")) {
                return estate.path("nominal");
            }
        }
        throw new AssertionError("No estate of p1");
    }

    private static JsonNode year(JsonNode response, int year) {
        for (var y : response.path("years")) {
            if (y.path("year").asInt() == year) {
                return y;
            }
        }
        throw new AssertionError("No year " + year);
    }

    private static JsonNode tax(JsonNode response, int year, String personId) {
        return year(response, year)
                .path("household")
                .path("taxes")
                .path(personId)
                .path("nominal");
    }

    /** What the person's final return of the year carried back to the year before. */
    private static Money carriedBack(JsonNode response, int year, String personId) {
        for (var y : response.path("years")) {
            if (y.path("year").asInt() == year) {
                return money(
                        y.path("household")
                                .path("giftCarryBacks")
                                .path(personId)
                                .path("nominal"),
                        "gifts");
            }
        }
        throw new AssertionError("No year " + year);
    }

    private static Money money(JsonNode node, String field) {
        var value = node.path(field);
        return value.isMissingNode() || value.isNull() ? Money.ZERO : Money.of(value.decimalValue());
    }
}
