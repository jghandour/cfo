package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tosi.TosiRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The projection's TOSI requests on plans worked by hand, each from a projection scenario changed for the case, checked
 * as TosiRequestsChecks checks every plan's and on what the case turns on.
 */
@SpringBootTest(classes = {CfoApplication.class, TosiRequestsChecks.Recording.class})
class TosiRequestsTest implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    AutowireCapableBeanFactory beans;

    final JsonMapper json = Json.mapper();

    private TosiRequestsChecks checks;

    @BeforeEach
    void checks() {
        checks = beans.createBean(TosiRequestsChecks.class);
    }

    private static List<TosiRequest> asked() {
        return RecordedCalls.of(TosiRequest.class);
    }

    /**
     * Hand-worked from s. 120.4(1) "specified individual" (a)(ii), "resident in Canada ... at the end of the year", and
     * "source individual", "at any time in the year ... (a) resident in Canada", before the engine ran. Alex and Sam,
     * 66 (a plan's periods of non-residence end after 65), each with one share of OpCo, a specified investment
     * business with $100,000 in cash, Alex not active in it (so no spouse's exclusion: none would be Alex's); Sam's $10,000 dividend each
     * December 31 to 2029. Sam, back on December 31, 2026 from a period of having ceased to reside, is resident at the
     * end of 2026 (the day back is spent resident), so it's split income ($11,500 grossed up); gone from March 1, 2027
     * and back January 1, 2028, Sam isn't at the end of 2027: no split income; resident at the end of 2028, but Alex,
     * Sam's spouse and 64 before it, gone from December 1, 2028, isn't, so isn't a specified individual: with no related
     * business ("related business" is "in respect of a specified individual") the dividend would be excluded for Alex
     * ((e)(i)), so for Sam ((1.1)(c)(i)): nil (reworked 2026-11-11, the engine's $11,500 before); in 2029 Alex, Sam's
     * only source individual, is away the whole year (to January 2, 2030), so no related business: nil. The mapping
     * took one back on the year's last day as away at its end (ResidenceInCanada.ceasedOnOrBefore) until this test.
     */
    @Test
    void residenceIsReadFromThePeriodsAbroad() {
        var tree = (ObjectNode) json.readTree(
                Path.of(ProjectionScenarios.ROOT.toString(), "corporations/corporate-tosi-business-ends/request.json")
                        .toFile());
        for (var person : tree.withArray("people")) {
            ((ObjectNode) person).put("birthDate", "1960-01-01").put("lifeExpectancy", 75);
        }
        ((ObjectNode) tree.withArray("people").get(1)).set("oas", json.readTree("""
                                {"periodsAbroad": [
                                  {"type": "CEASED_TO_RESIDE", "from": "2025-06-01", "to": "2026-12-31"},
                                  {"type": "CEASED_TO_RESIDE", "from": "2027-03-01", "to": "2028-01-01"}]}"""));
        ((ObjectNode) tree.withArray("people").get(0)).set("oas", json.readTree("""
                        {"periodsAbroad": [
                          {"type": "CEASED_TO_RESIDE", "from": "2028-12-01", "to": "2030-01-02"}]}"""));
        ((ObjectNode) tree.withArray("incomes").get(0).path("ends")).put("date", "2029-12-31");
        var opco = (ObjectNode) tree.withArray("corporations").get(0);
        ((ObjectNode) opco.withArray("shareholders").get(0)).remove("activeInBusiness");
        ((ObjectNode) opco.withArray("accounts").get(0)).put("balance", 100000);
        ((ObjectNode) tree.withArray("corporations").get(0)).remove("businessIncome");
        ((ObjectNode) tree.withArray("corporations").get(0)).put("specifiedInvestmentBusiness", true);
        var request = json.treeToValue(tree, ProjectionRequest.class);
        RecordedCalls.clear();
        var projected = json.valueToTree(engine.project(request, false));
        checks.asksThePlansFacts(request, projected, asked());
        var sam = PersonId.of("p2");
        var alex = PersonId.of("p1");
        Map<Integer, Boolean> notResident = new HashMap<>();
        Map<Integer, Boolean> alexASource = new HashMap<>();
        asked().stream().filter(r -> r.getIndividual().getId().equals(sam)).forEach(r -> {
            notResident.put(r.getYear().getValue(), r.getIndividual().isNotResidentInCanada());
            alexASource.put(
                    r.getYear().getValue(),
                    r.getIndividual().getSourceIndividuals().contains(alex));
        });
        assertThat(notResident)
                .containsEntry(2026, false)
                .containsEntry(2027, true)
                .containsEntry(2028, false);
        assertThat(alexASource).containsEntry(2028, true).containsEntry(2029, false);
        var split = new HashMap<Integer, BigDecimal>();
        projected
                .path("years")
                .forEach(row -> split.put(
                        row.path("year").asInt(),
                        row.path("household")
                                .path("taxes")
                                .path("p2")
                                .path("nominal")
                                .path("splitIncome")
                                .decimalValue()));
        assertThat(split.get(2026)).isEqualByComparingTo("11500");
        assertThat(split.get(2027)).isEqualByComparingTo("0");
        assertThat(split.get(2028)).isEqualByComparingTo("0");
        assertThat(split.get(2029)).isEqualByComparingTo("0");
    }

    /**
     * Hand-worked from s. 120.4(1) "excluded amount" (e)(ii), "excluded business" (a) and (1.1)(a), before the engine
     * ran (2026-11-11). Alex (46 in 2026) and Sam, spouses, each own one share of HoldCo, which only invests (no business
     * income, not a specified investment business) and owns OpCo, which carries on a business; Alex works 30 hours a
     * week in OpCo's business in 2026 and 2027 (hoursWorked) and holds none of OpCo's shares directly. Sam, related and
     * resident, owns through HoldCo 50% of OpCo's value ("related business" (c), C): OpCo's business is a related
     * business, and HoldCo has none of its own. Alex's 30 hours are 20 or more ((1.1)(a)): OpCo's business is his
     * excluded business, and HoldCo's $10,000 dividend to him derives only from it ((e)(ii)): split income nil both
     * years. The projection dropped hours in a corporation held only through others (no holding asked), so 0 hours:
     * $11,500 split income each year.
     */
    @Test
    void hoursInACorporationHeldThroughAnotherCount() {
        var tree = (ObjectNode) json.readTree(
                Path.of(ProjectionScenarios.ROOT.toString(), "corporations/tosi-hours-worked/request.json")
                        .toFile());
        ((ObjectNode) tree.withArray("people").get(0)).set("hoursWorked", json.readTree("""
                [{"corporationId": "opco", "year": 2026, "averageWeeklyHours": 30},
                 {"corporationId": "opco", "year": 2027, "averageWeeklyHours": 30}]"""));
        ((ObjectNode) tree.withArray("people").get(1)).remove("hoursWorked");
        ((ObjectNode) tree.withArray("incomes").get(0)).put("personId", "p1").put("payerId", "holdco");
        tree.set("corporations", json.readTree("""
                [{"id": "holdco", "name": "HoldCo", "shareholders": [{"holderId": "p1"}, {"holderId": "p2"}],
                  "accounts": [{"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING",
                                "balance": 100000, "annualReturnRate": 0}]},
                 {"id": "opco", "name": "OpCo", "shareholders": [{"holderId": "holdco"}],
                  "businessIncome": {"amount": {"_type": "FIXED", "value": 100000}},
                  "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING",
                                "balance": 0, "annualReturnRate": 0}]}]"""));
        var request = json.treeToValue(tree, ProjectionRequest.class);
        RecordedCalls.clear();
        var projected = json.valueToTree(engine.project(request, false));
        checks.asksThePlansFacts(request, projected, asked());
        var split = new HashMap<Integer, BigDecimal>();
        projected
                .path("years")
                .forEach(row -> split.put(
                        row.path("year").asInt(),
                        row.path("household")
                                .path("taxes")
                                .path("p1")
                                .path("nominal")
                                .path("splitIncome")
                                .decimalValue()));
        assertThat(split.get(2026)).isEqualByComparingTo("0");
        assertThat(split.get(2027)).isEqualByComparingTo("0");
    }

    /**
     * Hand-worked from s. 120.4(1) "excluded business" (b) and the plan's convention (Taxpayer.hoursWorked: where no
     * hours are given for a year, a holding marked active stands for 20), before the engine ran (2026-11-11). As
     * corporations/tosi-hours-worked, but Sam's share of OpCo marked active and the plan giving her 5 hours a week in
     * 2026 and 2027: in 2027 her given years are under 20 (2026's 5, and 2027's for (a)), but her years before the plan,
     * OpCo's business income starting with it (so taken as already carried on, a convention), stand for 20 from the
     * year she attained 18, 2003 to 2025, 23 years: OpCo's business is her excluded business ((b)) and her $10,000
     * dividend excluded ((e)(ii)), split income nil both years. (Re-worked 2026-11-11 for the years before the plan,
     * 23 where the birth year gave 41.)
     */
    @Test
    void anActiveHoldingsYearsWithNoHoursGivenStandFor20() {
        var tree = (ObjectNode) json.readTree(
                Path.of(ProjectionScenarios.ROOT.toString(), "corporations/tosi-hours-worked/request.json")
                        .toFile());
        ((ObjectNode) tree.withArray("people").get(1)).set("hoursWorked", json.readTree("""
                [{"corporationId": "opco", "year": 2026, "averageWeeklyHours": 5},
                 {"corporationId": "opco", "year": 2027, "averageWeeklyHours": 5}]"""));
        var opco = (ObjectNode) tree.withArray("corporations").get(0);
        ((ObjectNode) opco.withArray("shareholders").get(1)).put("activeInBusiness", true);
        var request = json.treeToValue(tree, ProjectionRequest.class);
        RecordedCalls.clear();
        var projected = json.valueToTree(engine.project(request, false));
        checks.asksThePlansFacts(request, projected, asked());
        assertThat(asked().stream()
                        .filter(r -> r.getIndividual().getId().equals(PersonId.of("p2"))
                                && r.getYear().getValue() == 2027)
                        .flatMap(r -> r.getIndividual().getHoldings().stream())
                        .map(TosiRequest.Holding::getPriorYearsActivelyEngaged))
                .contains(23);
        var split = new HashMap<Integer, BigDecimal>();
        projected
                .path("years")
                .forEach(row -> split.put(
                        row.path("year").asInt(),
                        row.path("household")
                                .path("taxes")
                                .path("p2")
                                .path("nominal")
                                .path("splitIncome")
                                .decimalValue()));
        assertThat(split.get(2026)).isEqualByComparingTo("0");
        assertThat(split.get(2027)).isEqualByComparingTo("0");
    }

    /**
     * Hand-worked from s. 120.4(1) "excluded business" (b), "actively engaged on a regular, continuous and substantial
     * basis in the activities of the business in ... any five prior taxation years", and (1.1)(a), 20 hours a week
     * "during the portion of the year in which the business operates", before the engine ran (2026-11-11). As
     * corporations/tosi-hours-worked, the plan from 2026 to 2032, but OpCo's business income starting January 1, 2030,
     * Sam's share marked active, the plan giving her 10 hours a week in 2030, and her $10,000 dividend paid December
     * 15, 2030 only. In 2030 her 10 hours are under 20 ((a) fails); before 2030 OpCo carried on no business, in the plan
     * (2026 to 2029) or before it (its income starts after the plan's first year), so she had no prior years: not an
     * excluded business. Alex, her spouse, related (s. 251(2)(a), (6)(b)) and resident, holds half of OpCo's value:
     * a related business ("related business" (c)), and OpCo's services income fails "excluded shares" (a)(i): $11,500
     * split income in 2030. The projection counted her years from her birth year, 45: excluded, nil.
     */
    @Test
    void activeYearsAreThoseTheBusinessRuns() {
        var tree = (ObjectNode) json.readTree(
                Path.of(ProjectionScenarios.ROOT.toString(), "corporations/tosi-hours-worked/request.json")
                        .toFile());
        ((ObjectNode) tree.withArray("people").get(0)).put("lifeExpectancy", 52);
        var sam = (ObjectNode) tree.withArray("people").get(1);
        sam.put("lifeExpectancy", 47);
        sam.set("hoursWorked", json.readTree("""
                [{"corporationId": "opco", "year": 2030, "averageWeeklyHours": 10}]"""));
        ((ObjectNode) tree.withArray("incomes").get(0)).set("starts", json.readTree("""
                {"_type": "DATE", "date": "2030-12-15"}"""));
        ((ObjectNode) tree.withArray("incomes").get(0)).set("ends", json.readTree("""
                {"_type": "DATE", "date": "2030-12-31"}"""));
        var opco = (ObjectNode) tree.withArray("corporations").get(0);
        ((ObjectNode) opco.withArray("shareholders").get(1)).put("activeInBusiness", true);
        ((ObjectNode) opco.get("businessIncome")).set("starts", json.readTree("""
                {"_type": "DATE", "date": "2030-01-01"}"""));
        var request = json.treeToValue(tree, ProjectionRequest.class);
        RecordedCalls.clear();
        var projected = json.valueToTree(engine.project(request, false));
        checks.asksThePlansFacts(request, projected, asked());
        assertThat(asked().stream()
                        .filter(r -> r.getIndividual().getId().equals(PersonId.of("p2"))
                                && r.getYear().getValue() == 2030)
                        .flatMap(r -> r.getIndividual().getHoldings().stream())
                        .map(TosiRequest.Holding::getPriorYearsActivelyEngaged))
                .containsOnly(0);
        var split = new HashMap<Integer, BigDecimal>();
        projected
                .path("years")
                .forEach(row -> split.put(
                        row.path("year").asInt(),
                        row.path("household")
                                .path("taxes")
                                .path("p2")
                                .path("nominal")
                                .path("splitIncome")
                                .decimalValue()));
        assertThat(split.get(2030)).isEqualByComparingTo("11500");
    }

    /**
     * corporations/tosi-spouse-excluded-shares (Alex, 64 before 2026, holding OpCo's shares as excluded shares; Sam,
     * Alex's spouse, 56, a $10,000 dividend from OpCo each year), with Kim, Sam's adult child, holding a third of OpCo
     * (so OpCo's business is a related business of Sam's whoever else is a source individual), and the union and the
     * dividend's day as each case gives them.
     */
    private ObjectNode spouseCase(String union, String dividendStarts) {
        var tree = (ObjectNode) json.readTree(
                Path.of(ProjectionScenarios.ROOT.toString(), "corporations/tosi-spouse-excluded-shares/request.json")
                        .toFile());
        tree.withArray("people").add(json.readTree("""
                {"_type": "DEPENDANT", "id": "kim", "name": "Kim", "birthDate": "2000-01-01"}"""));
        tree.set("relationships", json.readTree("[" + union + """
                , {"_type": "PARENT", "parentId": "p2", "childId": "kim"}]"""));
        var opco = (ObjectNode) tree.withArray("corporations").get(0);
        opco.withArray("shareholders").add(json.readTree("""
                {"holderId": "kim"}"""));
        ((ObjectNode) tree.withArray("incomes").get(0)).set("starts", json.readTree("""
                {"_type": "DATE", "date": "%s"}""".formatted(dividendStarts)));
        return tree;
    }

    private Map<Integer, BigDecimal> samsSplitIncome(ObjectNode tree) {
        var request = json.treeToValue(tree, ProjectionRequest.class);
        RecordedCalls.clear();
        var projected = json.valueToTree(engine.project(request, false));
        checks.asksThePlansFacts(request, projected, asked());
        var split = new HashMap<Integer, BigDecimal>();
        projected
                .path("years")
                .forEach(row -> split.put(
                        row.path("year").asInt(),
                        row.path("household")
                                .path("taxes")
                                .path("p2")
                                .path("nominal")
                                .path("splitIncome")
                                .decimalValue()));
        return split;
    }

    private List<TosiRequest> samsIn(int year) {
        return asked().stream()
                .filter(r -> r.getIndividual().getId().equals(PersonId.of("p2"))
                        && r.getYear().getValue() == year)
                .toList();
    }

    /**
     * Hand-worked from s. 120.4(1.1)(c)(i) and (e) before the engine ran (2026-12-12). As {@link #spouseCase}, Alex
     * and Sam married and living apart from July 1, 2026 because of a breakdown, never divorced; Sam's dividend each
     * December 15. (1.1)(e) deems Sam "not to be related" to Alex "at any time in a year if, at the end of the year,"
     * Sam is "living separate and apart" from Alex: Alex is no source individual of Sam's for 2026 or 2027, Kim still is
     * (Sam's child, s. 251(6)(a)). It leaves "spouse" alone: a married spouse is one until a divorce, so Alex, 64 before
     * each year, is Sam's spouse when each dividend is received ((1.1)(c)(i)), and each would be excluded for Alex, on
     * Alex's excluded shares ((g)(i)): split income nil both years. The plan gave no spouse from the separation's year
     * (the engine's $11,500 each year before), and kept Alex a source individual.
     */
    @Test
    void aMarriedSpouseLivingApartIsStillTheSpouseButNoSourceIndividual() {
        var split = samsSplitIncome(spouseCase("""
                {"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "1995-01-01", "endDate": "2026-07-01"}""", "2026-12-15"));
        for (int year : List.of(2026, 2027)) {
            assertThat(samsIn(year)).isNotEmpty().allSatisfy(r -> {
                assertThat(r.getIndividual().getSourceIndividuals())
                        .contains(PersonId.of("kim"))
                        .doesNotContain(PersonId.of("p1"));
                assertThat(r.findSpouse().map(TosiRequest.Individual::getId)).contains(PersonId.of("p1"));
                assertThat(r.findSpouse().flatMap(TosiRequest.Individual::findUnionEndDate))
                        .isEmpty();
            });
            assertThat(split.get(year)).isEqualByComparingTo("0");
        }
    }

    /**
     * Hand-worked from s. 120.4(1.1)(c)(i) before the engine ran (2026-12-12). As {@link #spouseCase}, Alex and Sam
     * married, living apart from March 1, 2026, divorced December 1, 2026; Sam's dividend each June 15. The spouse is
     * read when the amount is received: on June 15, 2026 Alex is still Sam's spouse (married until the divorce), 64
     * before the year, and the dividend would be excluded for Alex: nil. On June 15, 2027 Alex is no longer Sam's
     * spouse; Kim's third makes OpCo's business related, Sam works none in it and holds no excluded shares: $11,500 of
     * split income (the $10,000 grossed up). The plan's request for 2026 gives Alex with the union's end, December 1,
     * and asks the part of the year before it on November 30.
     */
    @Test
    void aDivorceEndsTheSpousesExclusionOnItsDay() {
        var split = samsSplitIncome(spouseCase("""
                {"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "1995-01-01", "endDate": "2026-03-01",
                 "divorceDate": "2026-12-01"}""", "2026-06-15"));
        assertThat(samsIn(2026))
                .anySatisfy(r -> assertThat(r.findSpouse().flatMap(TosiRequest.Individual::findUnionEndDate))
                        .contains(java.time.LocalDate.parse("2026-12-01")));
        assertThat(samsIn(2026).stream().flatMap(r -> r.getDividends().stream()))
                .anySatisfy(d -> assertThat(d.findReceivedOn()).contains(java.time.LocalDate.parse("2026-11-30")));
        assertThat(samsIn(2027)).allSatisfy(r -> assertThat(r.findSpouse()).isEmpty());
        assertThat(split.get(2026)).isEqualByComparingTo("0");
        assertThat(split.get(2027)).isEqualByComparingTo("11500");
    }

    /**
     * Hand-worked from s. 120.4(1.1)(c)(i) and s. 248(1) "common-law partner" before the engine ran (2026-12-12). As
     * {@link #spouseCase}, Sam's dividend each June 15. Married since 1995, divorced March 1, 2026 and married again
     * September 1, 2026: on June 15, 2026 Alex is not Sam's spouse (a married spouse is one until the divorce, and again
     * from the marriage), so the dividend isn't excluded for Alex's sake; Kim's third makes OpCo's business related,
     * Sam works none in it and holds no excluded shares: $11,500 of split income; on June 15, 2027 Alex is Sam's spouse
     * again: nil. The plan merged the two marriages into one from 1995 (nil in 2026). Common-law partners separated
     * February 1, 2026 and together again as partners from October 1, 2026 (more than 90 days apart, so the partnership
     * ended, "living separate and apart ... for a period of at least 90 days"): the same, $11,500 in 2026. Back
     * together from April 1, 2026, 59 days apart: deemed cohabiting throughout, Alex Sam's common-law partner all year:
     * nil.
     */
    @Test
    void aReconciliationAfterADivorceOr90DaysApartIsANewUnion() {
        var remarried = samsSplitIncome(spouseCase("""
                {"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "1995-01-01", "endDate": "2026-01-15",
                 "divorceDate": "2026-03-01"},
                {"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "2026-09-01"}""", "2026-06-15"));
        assertThat(remarried.get(2026)).isEqualByComparingTo("11500");
        assertThat(remarried.get(2027)).isEqualByComparingTo("0");
        var apart = samsSplitIncome(spouseCase("""
                {"_type": "UNION", "type": "COMMON_LAW", "personIds": ["p1", "p2"], "startDate": "1995-01-01",
                 "endDate": "2026-02-01"},
                {"_type": "UNION", "type": "COMMON_LAW", "personIds": ["p1", "p2"], "startDate": "2026-10-01"}""", "2026-06-15"));
        assertThat(apart.get(2026)).isEqualByComparingTo("11500");
        var back = samsSplitIncome(spouseCase("""
                {"_type": "UNION", "type": "COMMON_LAW", "personIds": ["p1", "p2"], "startDate": "1995-01-01",
                 "endDate": "2026-02-01"},
                {"_type": "UNION", "type": "COMMON_LAW", "personIds": ["p1", "p2"], "startDate": "2026-04-01"}""", "2026-06-15"));
        assertThat(back.get(2026)).isEqualByComparingTo("0");
    }

    /**
     * Hand-worked from s. 120.4(1.1)(c)(i) before the engine ran (2026-12-12). corporations/family-trust-tosi-spouse-64
     * (the family trust holds all of OpCo's shares; Alex, 64 before 2026, active in OpCo's business, and Sam are its
     * beneficiaries, each paid $60,000 on December 31, 2026), with Alex and Sam marrying on June 1, 2026. Alex is
     * related to Sam in the year, so a source individual, and active in OpCo's business: a related business of Sam's,
     * not Sam's excluded business, no excluded shares (the share is the trust's). The payout is received on December
     * 31, when Alex is Sam's spouse, and it would be excluded for Alex (Alex's excluded business): an excluded amount
     * for Sam, split income nil. The plan asked it on January 1, before the marriage ($69,000 of split income, the
     * $60,000 grossed up): the trust's holders are January 1's, the spouse the payout's day's.
     */
    @Test
    void aTrustsPayoutIsAskedOfOnTheSpouseOnTheDayItsReceived() {
        var tree = (ObjectNode) json.readTree(
                Path.of(ProjectionScenarios.ROOT.toString(), "corporations/family-trust-tosi-spouse-64/request.json")
                        .toFile());
        ((ObjectNode) tree.withArray("relationships").get(0)).put("startDate", "2026-06-01");
        var split = samsSplitIncome(tree);
        assertThat(samsIn(2026).stream().flatMap(r -> r.getDividends().stream()))
                .anySatisfy(d -> assertThat(d.findReceivedOn()).contains(java.time.LocalDate.parse("2026-12-31")));
        assertThat(split.get(2026)).isEqualByComparingTo("0");
    }

    /**
     * Hand-worked from s. 120.4(1.1)(c)(ii) before the engine ran (2026-12-12). As {@link #spouseCase}, Alex born 1976
     * (49 before 2026, so not 64: (c)(i) doesn't reach), dying on December 31, 2026, the plan's day of death; married to
     * Sam throughout; Sam's dividend December 15, 2026. Alex was, "immediately before their death", Sam's spouse, and the
     * dividend would be excluded for Alex in Alex's last taxation year, 2026, on Alex's excluded shares: nil. The plan
     * sends Alex as the spouse with the death's day.
     */
    @Test
    void aSpouseDyingInTheYearGivesTheDeceasedSpousesExclusion() {
        var tree = spouseCase("""
                {"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "1995-01-01"}""", "2026-12-15");
        ((ObjectNode) tree.withArray("people").get(0))
                .put("birthDate", "1976-01-01")
                .put("lifeExpectancy", 50);
        var split = samsSplitIncome(tree);
        assertThat(samsIn(2026))
                .isNotEmpty()
                .allSatisfy(r -> assertThat(r.findSpouse().flatMap(TosiRequest.Individual::findDeathDate))
                        .contains(java.time.LocalDate.parse("2026-12-31")));
        assertThat(split.get(2026)).isEqualByComparingTo("0");
    }
}
