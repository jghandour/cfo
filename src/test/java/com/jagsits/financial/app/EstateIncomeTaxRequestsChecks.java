package com.jagsits.financial.app;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.TrustDispositionDays;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.personal.tax.BeneficiaryCode;
import com.jagsits.financial.personal.tax.EstateT3Slip;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.UnionRelationship;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.LoanContribution;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each trust's T3 request from a plan (EstateIncomeTaxRequests, what the estate income tax page fills from the plan),
 * field by field against the plan and the projection across every active trust year: the first taxpayer's province, the
 * plan's indexation, the dividends the corporations paid it by type in the explained trace, opening and multi-year
 * closing-to-opening carry-forwards (net capital losses adjusted for carry-backs, non-capital losses, donations, and
 * minimum tax carryover), s. 104(4) deemed disposition days (21-year anniversaries and lifetime-beneficiary deaths) and
 * their {@code TRUST_21_YEAR_DISPOSITION} warnings, its allocations to dependants in all what left the plan to them; by
 * name, each taxpayer's slips (their own and one in their name for a payout s. 75(2), s. 74.3 or s. 56(4.1) makes
 * theirs, T4013) against what the trace books them of the trust's payouts (trustId), by type, their gains against its
 * gains and a net capital loss only a contributor's or the funding account's owner's spouse's (s. 75(2), then s.
 * 74.2(1)(b), on a slip of its own), their foreign income less its foreign tax against what s. 75(2) makes theirs
 * (INTEREST); each dependant's slips at most its warning says was paid, what they don't carry (attributed, on a
 * taxpayer's slip) within the taxpayers' income from the trust with no money; each corporate beneficiary's slips (by
 * recipientId) against what its year books of the trust's payouts (FromTrust, FromTrustInvestments), by type; every
 * trust payout the household books naming its trust; and its answer is the projection's trusts[] row for that year. A
 * trust with investments of its own (holdings or an account's) has its dividends and its allocations to dependants in
 * all compared by its hand-checked scenarios, whose income the dividends' figures don't hold.
 */
final class EstateIncomeTaxRequestsChecks implements WithAssertions {

    @Autowired
    EstateIncomeTaxCalculator calculator;

    @Autowired
    PersonalTaxRules taxRules;

    final JsonMapper json = Json.mapper();

    void theMappedRequestIsThePlansTrustYear(PlanCase plan) {
        var request = plan.request();
        if (request.getTrusts().isEmpty()) {
            return;
        }
        var response = plan.projectionWithExplanationTree();
        var differences = new ArrayList<String>();
        for (var trust : request.getTrusts()) {
            Year start = Year.from(request.getStartDate());
            Year created = Year.from(trust.getCreated());
            Year firstYear = created.isAfter(start) ? created : start;
            var activeYears = new ArrayList<Year>();
            for (var y : response.path("years")) {
                if (!y.path("trusts").path(trust.getId().value()).isMissingNode()) {
                    activeYears.add(Year.of(y.path("year").asInt()));
                }
            }
            if (activeYears.isEmpty()) {
                activeYears.add(firstYear);
            }
            @Nullable LocalDate lifetimeDeath = lifetimeBeneficiaryDeath(trust, plan);
            Map<LocalDate, Money> expectedNetCapitalLosses = Map.of();
            Map<LocalDate, Money> expectedNonCapitalLosses = Map.of();
            Money expectedDonations = Money.ZERO;
            Map<LocalDate, Money> expectedMinimumTax = expectedOpeningMinimumTax(trust, created, firstYear);
            for (Year year : activeYears) {
                var asked = Objects.requireNonNull(plan.calculatorRequests(FromPlanRequest.Subject.OfTrust.builder()
                                .trustId(trust.getId())
                                .year(year.equals(firstYear) ? null : year)
                                .build())
                        .estateIncomeTax());
                var first = request.getTaxpayers().getFirst();
                check(differences, "year", asked.getYear(), year);
                check(
                        differences,
                        "trustType",
                        asked.getTrustType().name(),
                        trust.getTrustType().name());
                var askedTree = json.valueToTree(asked);
                check(
                        differences,
                        "trustCreated",
                        askedTree.path("trustCreated").asString(""),
                        trust.getCreated().toString());
                check(
                        differences,
                        "settlorDateOfBirth",
                        askedTree.path("settlorDateOfBirth").asString(""),
                        trust.findSettlorId()
                                .map(id ->
                                        request.getTaxpayer(id).getBirthDate().toString())
                                .orElse(""));
                check(
                        differences,
                        year + " lifetimeBeneficiaryDateOfDeath",
                        askedTree.path("lifetimeBeneficiaryDateOfDeath").asString(""),
                        lifetimeDeath != null && !lifetimeDeath.isAfter(Years.lastDay(year))
                                ? lifetimeDeath.toString()
                                : "");
                // The projection passes holdings and dates so the T3 calculator computes s. 104(4) deemed dispositions
                // itself rather than pre-populating deemedDispositionGains, and carries per-year
                // minimumTaxCarriedForward rather than the lump minimumTaxCarryover.
                check(differences, year + " deemedDispositionGains", asked.getDeemedDispositionGains(), Money.ZERO);
                check(differences, year + " minimumTaxCarryover", asked.getMinimumTaxCarryover(), Money.ZERO);
                check(differences, year + " netCapitalLosses", asked.getNetCapitalLosses(), expectedNetCapitalLosses);
                check(differences, year + " nonCapitalLosses", asked.getNonCapitalLosses(), expectedNonCapitalLosses);
                check(differences, year + " donations", asked.getDonations(), expectedDonations);
                check(
                        differences,
                        year + " minimumTaxCarriedForward",
                        asked.getMinimumTaxCarriedForward(),
                        expectedMinimumTax);
                String expectedProvince =
                        provinceOf(response, year, first.getId().value());
                if (!expectedProvince.isEmpty()) {
                    check(differences, "province", asked.getProvince().name(), expectedProvince);
                }
                var assumptions = request.getAssumptions();
                check(
                        differences,
                        "inflationRate",
                        asked.getInflationRate(),
                        assumptions.findIndexationRate().orElse(assumptions.getInflationRate()));
                check(differences, "carryingCharges", cents(asked.getCarryingCharges()), interest(trust, year));
                // What the trust receives of the corporations' dividends, and pays out of them in all: to the taxpayers
                // as
                // the household's trust dividends (paid or deemed, whoever's income the law makes them), to dependants
                // as
                // the warnings say. Where its investments (its own holdings or an account's) earn income of their own,
                // its
                // hand-checked scenarios pin it.
                if (trust.findHoldings().isEmpty() && trust.getTransfers().isEmpty()) {
                    check(
                            differences,
                            "eligibleDividends",
                            cents(asked.getEligibleDividends()),
                            paid(response, year, trust.getId().value(), "ELIGIBLE"));
                    check(
                            differences,
                            "nonEligibleDividends",
                            cents(asked.getNonEligibleDividends()),
                            paid(response, year, trust.getId().value(), "NON_ELIGIBLE"));
                    var dependantNames = request.getDependants().stream()
                            .map(Dependant::displayName)
                            .toList();
                    Money toDependants = Money.ZERO;
                    for (var allocation : asked.getAllocations()) {
                        if (dependantNames.contains(allocation.getName())) {
                            toDependants = toDependants
                                    .plus(allocation.getEligibleDividends())
                                    .plus(allocation.getNonEligibleDividends());
                        }
                    }
                    // Their own slips, what of it isn't a contributor's (s. 75(2) reaches a dependant's payout that
                    // isn't
                    // split income, s. 74.5(13)): each dependant's, and the rest on taxpayers' slips, checked below.
                    BigDecimal left = leftThePlan(response, year, trust.getId().value(), null);
                    if (cents(toDependants).subtract(left).compareTo(BigDecimal.ZERO) > 0) {
                        differences.add(
                                "allocations to dependants: the request " + cents(toDependants) + ", the plan " + left);
                    }
                }
                var calculated = calculator.calculate(asked);
                var tax = calculated.tax();
                Optional<LocalDate> expectedDeemedOn = TrustDispositionDays.in(
                        year, trust.getCreated(), trust.getTrustType().isLifetimeBenefit(), lifetimeDeath);
                check(
                        differences,
                        year + " deemedDisposition.date",
                        calculated.findDeemedDisposition().map(EstateIncomeTaxCalculator.DeemedDisposition::date),
                        expectedDeemedOn);
                boolean isLifetimeDeathYear =
                        lifetimeDeath != null && Year.from(lifetimeDeath).equals(year);
                boolean has21YearWarning =
                        hasWarning(response, year, trust.getId().value(), "TRUST_21_YEAR_DISPOSITION");
                if (expectedDeemedOn.isEmpty() || isLifetimeDeathYear) {
                    if (has21YearWarning) {
                        differences.add(
                                year + " TRUST_21_YEAR_DISPOSITION warned without a 21-year deemed disposition day");
                    }
                } else {
                    var deemed = calculated.findDeemedDisposition().orElse(null);
                    if (has21YearWarning
                            && (deemed == null || deemed.properties().isEmpty())) {
                        differences.add(
                                year + " TRUST_21_YEAR_DISPOSITION warned with no deemed disposition properties");
                    }
                    if (deemed != null) {
                        Money totalDeemedGain = Money.sum(deemed.properties().stream()
                                .map(EstateIncomeTaxCalculator.DisposedProperty::gain)
                                .toList());
                        if (!totalDeemedGain.isZero() && !has21YearWarning) {
                            differences.add(year + " missing TRUST_21_YEAR_DISPOSITION warning for net deemed gain "
                                    + totalDeemedGain);
                        }
                    }
                }
                // Whose each allocation is by name, against the trace's payouts of the trust that paid them (trustId):
                // each beneficiary, and each taxpayer a slip names or the trace books the trust's payouts to. Where
                // s. 75(2), s. 74.3 or s. 56(4.1) makes a payout a contributor's, it's on a slip in the contributor's
                // name
                // (T4013), counted with what the trace books them; a dependant's so attributed has no slip of its own.
                {
                    int allocated = 0;
                    var names = new LinkedHashSet<PersonId>();
                    var payable = new IdentityHashMap<
                            EstateIncomeTaxRequest.Allocation, EstateT3Slip.@Nullable IncomePayable>();
                    for (int i = 0; i < asked.getAllocations().size(); i++) {
                        payable.put(
                                asked.getAllocations().get(i),
                                tax.slips().get(i).incomePayable());
                    }
                    // The plan as read, its ids unresolved (IdResolution runs in the engine): a beneficiary is a person
                    // or one of the plan's corporations, whose slips are its own (recipientId, box 18 a corporation):
                    // its
                    // year books them
                    // (FromTrust, FromTrustInvestments), not the household's trace.
                    var corporations = request.getCorporations().stream()
                            .map(c -> c.getId().value())
                            .collect(Collectors.toSet());
                    for (var b : trust.getBeneficiaries()) {
                        String id = b.getBeneficiaryId().value();
                        if (!corporations.contains(id)) {
                            names.add(PersonId.of(id));
                            continue;
                        }
                        var theirs = asked.getAllocations().stream()
                                .filter(a -> a.getRecipientId() != null
                                        && a.getRecipientId().value().equals(id))
                                .toList();
                        allocated += theirs.size();
                        for (var a : theirs) {
                            if (a.getBeneficiaryCode() != BeneficiaryCode.CORPORATION) {
                                differences.add(id + "'s slip: beneficiaryCode " + a.getBeneficiaryCode());
                            }
                        }
                        corporationsSlips(
                                differences, response, year, id, trust.getId().value(), theirs, payable);
                    }
                    asked.getAllocations()
                            .forEach(a -> request.getPeople().stream()
                                    .filter(p -> p.displayName().equals(a.getName()))
                                    .forEach(p -> names.add(p.getId())));
                    names.addAll(paidBy(response, year, trust.getId().value()));
                    // What of the dependants' payouts is on no slip of theirs: attributed, on a taxpayer's.
                    BigDecimal attributed = new BigDecimal("0.00");
                    // Of each payout but s. 75(2)'s only its slip's part is of the trust's income, the household's
                    // income,
                    // the rest cash with no income (s. 104(13)(a)).
                    for (var personId : names) {
                        var person = request.getPeople().stream()
                                .filter(p -> p.getId().equals(personId))
                                .findFirst()
                                .orElseThrow(() -> new AssertionError(plan + ": no person " + personId));
                        String id = person.getId().value();
                        String name = person.displayName();
                        // A person's slips: their own, and one in their name for another's payout made theirs.
                        var theirs = asked.getAllocations().stream()
                                .filter(a -> name.equals(a.getName()))
                                .toList();
                        allocated += theirs.size();
                        String paying = trust.getId().value();
                        if (request.getDependants().stream()
                                .anyMatch(d -> d.getId().equals(person.getId()))) {
                            // All the money the warning says was paid, of every type.
                            BigDecimal paid = leftThePlan(response, year, paying, id);
                            BigDecimal slipped = cents(sum(
                                    theirs,
                                    a -> a.getEligibleDividends()
                                            .plus(a.getNonEligibleDividends())
                                            .plus(a.getOtherIncome())
                                            .plus(a.getForeignIncome())
                                            .plus(a.getCapitalGains())));
                            // Their slips are what of it isn't attributed: never more than they were paid.
                            if (slipped.subtract(paid).compareTo(BigDecimal.ZERO) > 0) {
                                differences.add(name + "'s payout: the slips " + slipped + ", paid " + paid);
                            }
                            attributed = attributed.add(paid.subtract(slipped));
                        } else {
                            // Within a cent: the slip's amount is to the cent, the household's its flows' sum.
                            same(
                                    differences,
                                    name + "'s eligibleDividends",
                                    cents(ofIncome(
                                            theirs,
                                            payable,
                                            EstateIncomeTaxRequest.Allocation::getEligibleDividends,
                                            EstateT3Slip.IncomePayable::eligibleDividends)),
                                    received(response, year, id, "TRUST_ELIGIBLE_DIVIDEND", paying));
                            same(
                                    differences,
                                    name + "'s nonEligibleDividends",
                                    cents(ofIncome(
                                            theirs,
                                            payable,
                                            EstateIncomeTaxRequest.Allocation::getNonEligibleDividends,
                                            EstateT3Slip.IncomePayable::nonEligibleDividends)),
                                    received(response, year, id, "TRUST_NON_ELIGIBLE_DIVIDEND", paying));
                            same(
                                    differences,
                                    name + "'s otherIncome",
                                    cents(ofIncome(
                                            theirs,
                                            payable,
                                            EstateIncomeTaxRequest.Allocation::getOtherIncome,
                                            EstateT3Slip.IncomePayable::otherIncome)),
                                    received(response, year, id, "TRUST_INCOME", paying));
                            // Their gains on their slips, a net capital loss s. 75(2) makes a contributor's among them
                            // (on a slip of its own), so a contributor's.
                            same(
                                    differences,
                                    name + "'s capitalGains",
                                    cents(ofIncome(
                                            theirs,
                                            payable,
                                            EstateIncomeTaxRequest.Allocation::getCapitalGains,
                                            EstateT3Slip.IncomePayable::capitalGains)),
                                    received(response, year, id, "TRUST_CAPITAL_GAIN", paying));
                            // s. 75(2)'s foreign income is on the request before its foreign tax, which its slip takes
                            // off (s. 20(11), (12)), and the plan books the slip's: so the request's net against it.
                            same(
                                    differences,
                                    name + "'s foreignIncome less foreignTaxPaid",
                                    cents(ofIncome(
                                            theirs,
                                            payable,
                                            a -> a.getForeignIncome().minus(a.getForeignTaxPaid()),
                                            EstateT3Slip.IncomePayable::foreignIncome)),
                                    received(response, year, id, "INTEREST", paying));
                            same(
                                    differences,
                                    name + "'s payouts of capital",
                                    cents(Money.sum(theirs.stream()
                                            .filter(a -> !a.isDeemedIncomeOfThePerson())
                                            // What of each line isn't income, its income part as the slip writes it.
                                            .map(a -> {
                                                var part = requireNonNull(payable.get(a));
                                                return a.getEligibleDividends()
                                                        .plus(a.getNonEligibleDividends())
                                                        .plus(a.getOtherIncome())
                                                        .plus(a.getForeignIncome())
                                                        .plus(a.getCapitalGains())
                                                        .minus(part.eligibleDividends())
                                                        .minus(part.nonEligibleDividends())
                                                        .minus(part.otherIncome())
                                                        .minus(part.foreignIncome())
                                                        .minus(part.capitalGains());
                                            })
                                            .toList())),
                                    received(response, year, id, "NON_TAXABLE", paying));
                            if (theirs.stream()
                                            .anyMatch(a -> a.getCapitalGains().isNegative())
                                    && !contributors(trust, request).contains(person.getId())) {
                                differences.add(name + "'s capital loss from the trust: not a contributor's");
                            }
                        }
                    }
                    // What the dependants' slips don't carry is taxpayers' income the trace books them with no money (a
                    // slip each to the cent).
                    BigDecimal deemed =
                            deemedToTaxpayers(response, year, trust.getId().value(), request);
                    BigDecimal within = new BigDecimal("0.01")
                            .multiply(BigDecimal.valueOf(asked.getAllocations().size()));
                    if (attributed.subtract(deemed).compareTo(within) > 0) {
                        differences.add("dependants' payouts on no slip of theirs " + attributed
                                + ", the taxpayers' income from the trust with no money " + deemed);
                    }
                    check(differences, "allocations", asked.getAllocations().size(), allocated);
                }
                var row = rowOf(response, trust.getId().value(), year);
                var rowTax = row.path("nominal").path("tax");
                var expectedTax = rowTax.path("totalTax").decimalValue().setScale(2, RoundingMode.HALF_UP);
                check(differences, year + " totalTax", cents(tax.totalTax()), expectedTax);
                check(
                        differences,
                        year + " taxableCapitalGains",
                        cents(tax.taxableCapitalGains()),
                        rowTax.path("taxableCapitalGains").decimalValue().setScale(2, RoundingMode.HALF_UP));
                check(
                        differences,
                        year + " netCapitalLosses (closing)",
                        tax.netCapitalLosses(),
                        dateMoneyMap(rowTax.path("netCapitalLosses")));
                check(
                        differences,
                        year + " nonCapitalLosses (closing)",
                        tax.nonCapitalLosses(),
                        dateMoneyMap(rowTax.path("nonCapitalLosses")));
                check(
                        differences,
                        year + " donationsCarriedForward",
                        cents(tax.donationsCarriedForward()),
                        rowTax.path("donationsCarriedForward").decimalValue().setScale(2, RoundingMode.HALF_UP));
                check(
                        differences,
                        year + " minimumTax.carryoverByYear (closing)",
                        tax.minimumTax().carryoverByYear(),
                        dateMoneyMap(rowTax.path("minimumTax").path("carryoverByYear")));
                // Through the JSON, as the estate income tax page sends it: computed shares and index rates survive
                // unchanged.
                var sent = json.readValue(json.writeValueAsString(asked), EstateIncomeTaxRequest.class);
                if (!json.valueToTree(sent).equals(json.valueToTree(asked))) {
                    differences.add("changed across JSON: " + asked + " -> " + sent);
                }
                check(
                        differences,
                        "totalTax (from JSON)",
                        cents(calculator.calculate(sent).tax().totalTax()),
                        expectedTax);
                expectedNetCapitalLosses = nextNetCapitalLosses(tax.netCapitalLosses(), year, row);
                expectedNonCapitalLosses = tax.nonCapitalLosses();
                expectedDonations = tax.donationsCarriedForward();
                expectedMinimumTax = tax.minimumTax().carryoverByYear();
            }
        }
        // Every trust payout the household books names the trust that paid it, so each is compared by trust above.
        unnamedTrustFlows(response).forEach(f -> differences.add("a trust's payout names no trust: " + f));
        assertThat(differences).isEmpty();
    }

    /**
     * A corporate beneficiary's slips against what its year books of the trust's payouts (CorporateFlow.FromTrust out of
     * the dividends paid it, FromTrustInvestments out of its investments' income): each kind's income part as the slip
     * writes it, of its character, and the rest cash with no income (NON_TAXABLE); a slip whose dividends s. 104(19)
     * can't designate (dividendsDesignated false: the corporation ends before the trust's year) cash whole, the
     * corporation's income none of it (TrustPayout.notDesignated). s. 75(2) never makes its slip a contributor's here: a
     * deemed allocation is in the contributor's name.
     */
    private static void corporationsSlips(
            List<String> differences,
            JsonNode response,
            Year year,
            String corporationId,
            String trustId,
            List<EstateIncomeTaxRequest.Allocation> theirs,
            Map<EstateIncomeTaxRequest.Allocation, EstateT3Slip.@Nullable IncomePayable> payable) {
        var designated = theirs.stream()
                .filter(a -> a.isDividendsDesignated() || a.isDeemedIncomeOfThePerson())
                .toList();
        same(
                differences,
                corporationId + "'s eligibleDividends",
                cents(ofIncome(
                        designated,
                        payable,
                        EstateIncomeTaxRequest.Allocation::getEligibleDividends,
                        EstateT3Slip.IncomePayable::eligibleDividends)),
                bookedByCorporation(
                        response, year, corporationId, trustId, "TRUST_ELIGIBLE_DIVIDEND", "ELIGIBLE_DIVIDEND"));
        same(
                differences,
                corporationId + "'s nonEligibleDividends",
                cents(ofIncome(
                        designated,
                        payable,
                        EstateIncomeTaxRequest.Allocation::getNonEligibleDividends,
                        EstateT3Slip.IncomePayable::nonEligibleDividends)),
                bookedByCorporation(
                        response,
                        year,
                        corporationId,
                        trustId,
                        "TRUST_NON_ELIGIBLE_DIVIDEND",
                        "NON_ELIGIBLE_DIVIDEND"));
        same(
                differences,
                corporationId + "'s otherIncome",
                cents(ofIncome(
                        theirs,
                        payable,
                        EstateIncomeTaxRequest.Allocation::getOtherIncome,
                        EstateT3Slip.IncomePayable::otherIncome)),
                bookedByCorporation(response, year, corporationId, trustId, "TRUST_INCOME"));
        same(
                differences,
                corporationId + "'s capitalGains",
                cents(ofIncome(
                        theirs,
                        payable,
                        EstateIncomeTaxRequest.Allocation::getCapitalGains,
                        EstateT3Slip.IncomePayable::capitalGains)),
                bookedByCorporation(response, year, corporationId, trustId, "TRUST_CAPITAL_GAIN"));
        same(
                differences,
                corporationId + "'s payouts of capital",
                cents(Money.sum(theirs.stream()
                        .map(a -> {
                            var part = requireNonNull(payable.get(a));
                            if (!designated.contains(a)) {
                                part = part.toBuilder()
                                        .eligibleDividends(Money.ZERO)
                                        .nonEligibleDividends(Money.ZERO)
                                        .build();
                            }
                            return a.getEligibleDividends()
                                    .plus(a.getNonEligibleDividends())
                                    .plus(a.getOtherIncome())
                                    .plus(a.getForeignIncome())
                                    .plus(a.getCapitalGains())
                                    .minus(part.eligibleDividends())
                                    .minus(part.nonEligibleDividends())
                                    .minus(part.otherIncome())
                                    .minus(part.foreignIncome())
                                    .minus(part.capitalGains());
                        })
                        .toList())),
                bookedByCorporation(response, year, corporationId, trustId, "NON_TAXABLE"));
        if (theirs.stream().anyMatch(a -> a.getCapitalGains().isNegative())) {
            differences.add(corporationId + "'s capital loss from the trust: never a corporation's");
        }
    }

    /**
     * What the explained trace books the corporation for the trust's payouts of {@code year} (FromTrust,
     * FromTrustInvestments), of the characters: handles Reading 16 split payouts where cash arrives as NON_TAXABLE in
     * an earlier taxation year ending before December 31 and designated dividend income is booked on December 31 with
     * {@code amount = 0} and {@code taxableIncome > 0} in the next taxation year.
     */
    private static BigDecimal bookedByCorporation(
            JsonNode response, Year year, String corporationId, String trustId, String... characters) {
        var total = BigDecimal.ZERO;
        var wanted = List.of(characters);
        boolean wantsNonTaxable = wanted.contains("NON_TAXABLE");
        int targetYear = year.getValue();
        for (var y : response.path("years")) {
            int rowYear = y.path("year").asInt();
            if (rowYear != targetYear && rowYear != targetYear + 1) {
                continue;
            }
            for (var flow : y.path("trace").path("corporations").path(corporationId)) {
                String type = flow.path("_type").asString("");
                if ((!type.equals("FromTrust") && !type.equals("FromTrustInvestments"))
                        || !trustId.equals(flow.path("trustId").asString(""))) {
                    continue;
                }
                String dateStr = flow.has("paidOn") && !flow.path("paidOn").isNull()
                        ? flow.path("paidOn").asString("")
                        : flow.path("date").asString("");
                if (dateStr.length() < 4 || Integer.parseInt(dateStr.substring(0, 4)) != targetYear) {
                    continue;
                }
                String character = flow.path("character").asString("");
                boolean deferredIncome =
                        flow.has("taxableIncome") && !flow.path("taxableIncome").isNull();
                if (wanted.contains(character)) {
                    BigDecimal value = deferredIncome
                            ? flow.path("taxableIncome").decimalValue()
                            : flow.path("amount").decimalValue();
                    total = total.add(value);
                } else if (wantsNonTaxable && deferredIncome) {
                    // Cash arrived in the earlier taxation year as NON_TAXABLE; back out the portion designated here.
                    total = total.subtract(flow.path("taxableIncome").decimalValue());
                }
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private static Money sum(
            List<EstateIncomeTaxRequest.Allocation> slips, Function<EstateIncomeTaxRequest.Allocation, Money> field) {
        return Money.sum(slips.stream().map(field).toList());
    }

    /**
     * The part of the payouts that is of the trust's income: s. 75(2)'s whole, the others' as each slip writes it
     * (EstateT3Slip.incomePayable).
     */
    private static Money ofIncome(
            List<EstateIncomeTaxRequest.Allocation> slips,
            Map<EstateIncomeTaxRequest.Allocation, EstateT3Slip.@Nullable IncomePayable> payable,
            Function<EstateIncomeTaxRequest.Allocation, Money> field,
            Function<EstateT3Slip.IncomePayable, Money> part) {
        return Money.sum(slips.stream()
                .map(a -> a.isDeemedIncomeOfThePerson() ? field.apply(a) : part.apply(requireNonNull(payable.get(a))))
                .toList());
    }

    private static void check(List<String> differences, String field, Object asked, Object expected) {
        if (!asked.equals(expected)) {
            differences.add(field + ": the request " + asked + ", the plan " + expected);
        }
    }

    private static void same(List<String> differences, String field, BigDecimal asked, BigDecimal expected) {
        if (asked.compareTo(expected) != 0) {
            differences.add(field + ": the request " + asked + ", the plan " + expected);
        }
    }

    /** Each loan's simple interest for the days it's outstanding in the year, at its rate. */
    private static BigDecimal interest(Trust trust, Year year) {
        BigDecimal total = BigDecimal.ZERO;
        for (var contribution : trust.getContributions()) {
            if (contribution instanceof LoanContribution loan && loan.isInterestPaid()) {
                LocalDate from = loan.getDate().isBefore(year.atDay(1)) ? year.atDay(1) : loan.getDate();
                long days = Math.max(
                        0, ChronoUnit.DAYS.between(from, year.plusYears(1).atDay(1)));
                total = total.add(loan.getAmount()
                        .amount()
                        .multiply(loan.getInterestRate().value())
                        .multiply(BigDecimal.valueOf(days))
                        .divide(BigDecimal.valueOf(year.length()), 10, RoundingMode.HALF_EVEN));
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal cents(Money amount) {
        return amount.amount();
    }

    /** What the explained trace shows the corporations paid the trust in the year, of the type. */
    private static BigDecimal paid(JsonNode response, Year year, String trustId, String type) {
        var total = BigDecimal.ZERO;
        for (var y : response.path("years")) {
            if (y.path("year").asInt() != year.getValue()) {
                continue;
            }
            for (var payer : y.path("trace").path("corporations").properties()) {
                for (var flow : payer.getValue()) {
                    if ("Dividend".equals(flow.path("_type").asString())
                            && flow.path("corporationId").asString().equals(payer.getKey())
                            && trustId.equals(flow.path("recipientId").asString())
                            && type.equals(flow.path("type").asString())) {
                        total = total.add(flow.path("amount").decimalValue());
                    }
                }
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * What the explained trace shows the trust paid the person in the year, of the character: with its cash, or as
     * deemed income (a top-up's payout whose type moved since).
     */
    private static BigDecimal received(
            JsonNode response, Year year, String personId, String character, String trustId) {
        var total = BigDecimal.ZERO;
        for (var y : response.path("years")) {
            if (y.path("year").asInt() != year.getValue()) {
                continue;
            }
            for (var flow : y.path("trace").path("household")) {
                if (!personId.equals(flow.path("personId").asString())
                        || !character.equals(flow.path("character").asString())
                        || !trustId.equals(flow.path("trustId").asString())) {
                    continue;
                }
                BigDecimal amount = switch (flow.path("_type").asString("")) {
                    case "Income" -> flow.path("gross").decimalValue();
                    case "DeemedIncome" -> flow.path("amount").decimalValue();
                    default -> BigDecimal.ZERO;
                };
                total = total.add(amount);
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * What the explained trace books the taxpayers in the year of the trust's income, with no money (DeemedIncome); a
     * contributor's capital loss (s. 75(2), s. 74.2(1)(b)) is none of a payout's, so left out.
     */
    private static BigDecimal deemedToTaxpayers(
            JsonNode response, Year year, String trustId, ProjectionRequest request) {
        var total = BigDecimal.ZERO;
        for (var y : response.path("years")) {
            if (y.path("year").asInt() != year.getValue()) {
                continue;
            }
            for (var flow : y.path("trace").path("household")) {
                if ("DeemedIncome".equals(flow.path("_type").asString(""))
                        && trustId.equals(flow.path("trustId").asString(""))
                        && request.findTaxpayer(
                                        PersonId.of(flow.path("personId").asString()))
                                .isPresent()
                        && !("TRUST_CAPITAL_GAIN".equals(flow.path("character").asString(""))
                                && flow.path("amount").decimalValue().signum() < 0)) {
                    total = total.add(flow.path("amount").decimalValue());
                }
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Whoever gave the trust property s. 75(2) may reach: a contribution's contributor, or an account's owners (each
     * co-owner their share); and whoever may have funded the account, an owner's spouse (Funders), its part of the
     * owner's loss theirs by s. 74.2(1)(b) (TrustAttributions.ofFunders).
     */
    static Set<PersonId> contributors(Trust trust, ProjectionRequest request) {
        var contributors = new LinkedHashSet<PersonId>();
        trust.getContributions().forEach(c -> c.findContributorId().ifPresent(contributors::add));
        trust.getTransfers().stream()
                .flatMap(t ->
                        request.getAccounts().stream().filter(a -> a.getId().equals(t.getFromAccountId())))
                .flatMap(a -> Stream.concat(Stream.of(a.getOwnerId()), a.findCoOwnerId().stream()))
                .forEach(owner -> {
                    contributors.add(owner);
                    request.getRelationships().stream()
                            .filter(UnionRelationship.class::isInstance)
                            .map(r -> ((UnionRelationship) r).getPersonIds())
                            .filter(ids -> ids.contains(owner))
                            .forEach(contributors::addAll);
                });
        return contributors;
    }

    /**
     * The household's flows of a trust payout's character (TRUST_*) that name no trust, every year's; a fund's
     * distribution in an account (its accountId: a mutual fund trust's, no plan trust's) isn't one.
     */
    private static List<String> unnamedTrustFlows(JsonNode response) {
        var unnamed = new ArrayList<String>();
        for (var y : response.path("years")) {
            for (var flow : y.path("trace").path("household")) {
                if (flow.path("character").asString("").startsWith("TRUST_")
                        && flow.path("trustId").asString("").isEmpty()
                        && flow.path("accountId").asString("").isEmpty()) {
                    unnamed.add(y.path("year").asInt() + " " + flow);
                }
            }
        }
        return unnamed;
    }

    /** Each person the explained trace shows the trust paid in the year, or kept income as theirs. */
    private static Set<PersonId> paidBy(JsonNode response, Year year, String trustId) {
        var paid = new LinkedHashSet<PersonId>();
        for (var y : response.path("years")) {
            if (y.path("year").asInt() == year.getValue()) {
                for (var flow : y.path("trace").path("household")) {
                    String type = flow.path("_type").asString("");
                    if ((type.equals("Income") || type.equals("DeemedIncome"))
                            && trustId.equals(flow.path("trustId").asString(""))) {
                        paid.add(PersonId.of(flow.path("personId").asString()));
                    }
                }
            }
        }
        return paid;
    }

    /** What the trust paid a dependant (any, where null) in the year, as its warning says. */
    private static BigDecimal leftThePlan(JsonNode response, Year year, String trustId, @Nullable String personId) {
        var total = BigDecimal.ZERO;
        for (var warning : response.path("warnings")) {
            var w = warning.path("nominal");
            if ("TRUST_DEPENDANT_ALLOCATION".equals(w.path("code").asString())
                    && w.path("year").asInt() == year.getValue()
                    && trustId.equals(w.path("about").path(0).asString())
                    && (personId == null
                            || personId.equals(w.path("about").path(1).asString()))) {
                total = total.add(w.path("amount").decimalValue());
            }
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /** The household's province of the person in the year, as the response reports it. */
    private static String provinceOf(JsonNode response, Year year, String personId) {
        for (var y : response.path("years")) {
            if (y.path("year").asInt() == year.getValue()) {
                return y.path("household").path("provinces").path(personId).asString();
            }
        }
        throw new AssertionError("No year " + year);
    }

    /** The opening's calendar years, each a taxation year of the trust's, by their last days as the T3 takes them. */
    private Map<LocalDate, Money> expectedOpeningMinimumTax(Trust trust, Year created, Year year) {
        if (!created.isBefore(year)) {
            return Map.of();
        }
        int carryForwardYears = taxRules.minimumTaxCarryForwardYears(year);
        var expected = new TreeMap<LocalDate, Money>();
        trust.getOpening().getMinimumTaxCarryover().forEach((carryYear, amount) -> {
            if (amount.isPositive() && Years.between(carryYear, year) <= carryForwardYears) {
                expected.put(carryYear.atDay(carryYear.length()), amount);
            }
        });
        return expected;
    }

    private static @Nullable LocalDate lifetimeBeneficiaryDeath(Trust trust, PlanCase plan) {
        if (!trust.getTrustType().isLifetimeBenefit()) {
            return null;
        }
        var events = plan.calendar().events();
        LocalDate latest = null;
        for (var beneficiary : trust.getBeneficiaries()) {
            if (!beneficiary.isIncome()) {
                continue;
            }
            var death =
                    events.findDeath(PersonId.of(beneficiary.getBeneficiaryId().value()));
            if (death.isEmpty()) {
                return null;
            }
            if (latest == null || death.get().isAfter(latest)) {
                latest = death.get();
            }
        }
        return latest;
    }

    private static boolean hasWarning(JsonNode response, Year year, String trustId, String code) {
        for (var warning : response.path("warnings")) {
            var w = warning.path("nominal");
            if (code.equals(w.path("code").asString())
                    && w.path("year").asInt() == year.getValue()
                    && trustId.equals(w.path("about").path(0).asString())) {
                return true;
            }
        }
        return false;
    }

    private static Map<LocalDate, Money> dateMoneyMap(JsonNode node) {
        if (node.isMissingNode() || node.isNull()) {
            return Map.of();
        }
        var result = new LinkedHashMap<LocalDate, Money>();
        for (var entry : node.properties()) {
            result.put(
                    LocalDate.parse(entry.getKey()),
                    Money.of(entry.getValue().decimalValue().setScale(2, RoundingMode.HALF_UP)));
        }
        return result;
    }

    private static Map<LocalDate, Money> nextNetCapitalLosses(Map<LocalDate, Money> closing, Year year, JsonNode row) {
        LocalDate lossYear = TaxYear.calendar(year).end();
        if (!closing.containsKey(lossYear)) {
            return closing;
        }
        Money carriedBack =
                Money.sum(dateMoneyMap(row.path("nominal").path("lossCarryBack").path("netCapitalLosses"))
                        .values());
        if (carriedBack.isZero()) {
            return closing;
        }
        var next = new LinkedHashMap<>(closing);
        Money left = getRequired(next, lossYear).minus(carriedBack);
        if (left.isPositive()) {
            next.put(lossYear, left);
        } else {
            next.remove(lossYear);
        }
        return next;
    }

    private static JsonNode rowOf(JsonNode response, String trustId, Year year) {
        for (var y : response.path("years")) {
            var row = y.path("trusts").path(trustId);
            if (y.path("year").asInt() == year.getValue() && !row.isMissingNode()) {
                return row;
            }
        }
        throw new AssertionError("No trusts[] row for " + trustId + " in " + year);
    }
}
