package com.jagsits.financial.common.specification.personal;

import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Published personal tax, CPP, EI, payment and loss reference data read directly from {@code
 * src/main/resources/reference/} as raw JSON trees, independent of production table loaders and rules classes.
 *
 * <p>Stored year files ({@code tax/personal/<year>/federal.json}, {@code tax/personal/<year>/on.json}, {@code
 * cpp/<year>.json}, {@code ei/<year>.json}) are discovered dynamically so adding a new year's JSON file feeds the
 * models without Java table edits. For years beyond the latest stored year, indexed amounts project from the latest
 * stored year's {@code unrounded} value via {@link Indexation#projected}.
 */
public final class PersonalReferenceData {

    private static final Path REFERENCE_ROOT = Path.of("src/main/resources/reference");

    private static final JsonMapper JSON = Json.configure(JsonMapper.builder())
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private static final NavigableMap<Integer, FederalYear> FEDERAL = loadFederalYears();
    private static final NavigableMap<Integer, OntarioYear> ONTARIO = loadOntarioYears();
    private static final NavigableMap<Integer, CppYear> CPP = loadCppYears();
    private static final NavigableMap<Integer, EiYear> EI = loadEiYears();
    private static final Payments PAYMENTS = loadPayments();
    private static final Losses LOSSES = loadLosses();

    private PersonalReferenceData() {}

    /** A published indexed amount and its unrounded value (the base for indexing the following year). */
    public record Amount(BigDecimal published, BigDecimal unrounded) {}

    /** A tax bracket threshold, its marginal rate, and whether the threshold is indexed. */
    public record Bracket(Amount from, BigDecimal rate, boolean indexed) {}

    /** An Ontario surtax tier. */
    public record SurtaxTier(Amount threshold, BigDecimal rate) {}

    /** An Ontario Health Premium tier. */
    public record HealthPremiumTier(BigDecimal from, BigDecimal base, BigDecimal rate, BigDecimal cap) {}

    /** An Ontario CARE credit band. */
    public record CareBand(
            BigDecimal over, BigDecimal rate, @Nullable BigDecimal step) {}

    /** Published federal personal tax data for one taxation year. */
    public record FederalYear(
            List<Bracket> brackets,
            BigDecimal creditRate,
            Amount basicPersonalMax,
            Amount basicPersonalMin,
            Amount spouseInfirmAddition,
            int ageFromAge,
            Amount ageAmount,
            Amount ageThreshold,
            BigDecimal ageReductionRate,
            BigDecimal pensionIncomeMax,
            Amount disability,
            Amount disabilitySupplement,
            Amount disabilityCareThreshold,
            BigDecimal homeBuyersAmount,
            BigDecimal tuitionTransferMax,
            Amount adoptionExpensesMax,
            Amount canadaEmployment,
            Amount medicalExpenseThreshold,
            BigDecimal medicalExpenseIncomeRate,
            BigDecimal medicalAttendantCareCap,
            BigDecimal medicalAttendantCareDeathCap,
            BigDecimal donationFirstTier,
            BigDecimal donationAboveFirstTierRate,
            BigDecimal donationHighIncomeRate,
            BigDecimal donationNetIncomeLimitShare,
            Amount caregiverAdultAmount,
            Amount caregiverAdultThreshold,
            Amount caregiverChildUnder18,
            BigDecimal eligibleDividendCreditRate,
            BigDecimal nonEligibleDividendCreditRate,
            BigDecimal eligibleDividendGrossUpRate,
            BigDecimal nonEligibleDividendGrossUpRate,
            BigDecimal capitalGainsInclusionRate,
            BigDecimal usSocialSecurityExemptRate,
            BigDecimal usSocialSecurityDeductionRate,
            BigDecimal mealsAndEntertainmentDeductibleShare,
            BigDecimal longHaulTruckDriverMealsDeductibleShare,
            BigDecimal topUpRate,
            BigDecimal topUpDonationsUpTo,
            int topUpLastYear,
            Amount oasRecoveryThreshold,
            BigDecimal oasRecoveryRate,
            BigDecimal minimumTaxRate,
            int minimumTaxExemptionBracket,
            BigDecimal minimumTaxGiftedSecuritiesInclusionRate,
            BigDecimal minimumTaxDeductionsDisallowedShare,
            BigDecimal minimumTaxCreditsAllowedShare,
            BigDecimal minimumTaxDonationCreditAllowedShare,
            BigDecimal pre1986CapitalLossLimit,
            BigDecimal cwbPhaseInRate,
            BigDecimal cwbWorkingIncomeThreshold,
            Amount cwbSingleMax,
            Amount cwbFamilyMax,
            BigDecimal cwbPhaseOutRate,
            Amount cwbSingleThreshold,
            Amount cwbFamilyThreshold,
            Amount cwbSecondaryEarnerExemption,
            Amount cwbDisabilityMax,
            BigDecimal cwbDisabilityWorkingIncomeThreshold,
            Amount cwbDisabilitySingleThreshold,
            Amount cwbDisabilityFamilyThreshold,
            BigDecimal cwbDisabilityBothPhaseOutRate,
            int cwbEligibleFromAge,
            Amount mesMaximum,
            Amount mesIncomeFloor,
            Amount mesIncomeThreshold,
            BigDecimal mesRate,
            BigDecimal mesReductionRate,
            int mesFromAge) {}

    /** Published Ontario personal tax data for one taxation year. */
    public record OntarioYear(
            List<Bracket> brackets,
            BigDecimal creditRate,
            Amount basicPersonal,
            Amount spouseBase,
            Amount spouseThreshold,
            int ageFromAge,
            Amount ageAmount,
            Amount ageThreshold,
            BigDecimal ageReductionRate,
            Amount pensionIncomeMax,
            Amount disability,
            Amount disabilitySupplement,
            Amount disabilityCareThreshold,
            Amount adoptionExpensesMax,
            Amount medicalExpenseThreshold,
            BigDecimal medicalExpenseIncomeRate,
            Amount medicalAttendantCareCap,
            Amount medicalAttendantCareDeathCap,
            Amount medicalDependantCap,
            BigDecimal donationFirstTier,
            BigDecimal donationAboveFirstTierRate,
            Amount caregiverAdultBase,
            Amount caregiverAdultThreshold,
            BigDecimal eligibleDividendCreditRate,
            BigDecimal nonEligibleDividendCreditRate,
            List<SurtaxTier> surtaxTiers,
            List<HealthPremiumTier> healthPremiumTiers,
            Amount basicReduction,
            Amount dependantReduction,
            BigDecimal liftRate,
            BigDecimal liftMaximum,
            BigDecimal liftReductionRate,
            BigDecimal liftIndividualThreshold,
            BigDecimal liftFamilyThreshold,
            BigDecimal careStepRate,
            List<CareBand> careBands,
            BigDecimal splitIncomeRate) {}

    /** Published CPP data for one calendar year. */
    public record CppYear(
            BigDecimal ympe,
            BigDecimal ympeBeforeRounding,
            BigDecimal yampeFactor,
            BigDecimal basicExemption,
            BigDecimal employeeBaseRate,
            BigDecimal employeeFirstAdditionalRate,
            BigDecimal employeeSecondAdditionalRate,
            BigDecimal employerFactor,
            BigDecimal actualBaseContributionShare) {}

    /** Published EI data for one calendar year. */
    public record EiYear(
            BigDecimal maxInsurableEarnings,
            BigDecimal maxInsurableEarningsBeforeRounding,
            BigDecimal employeeRate,
            BigDecimal premiumsRefundedEarnings,
            BigDecimal overpaymentRefundedOver) {}

    /** Personal tax payment dates and instalment thresholds. */
    public record Payments(
            String balanceDue,
            BigDecimal instalmentThreshold,
            BigDecimal selfEmployedContributionsThreshold,
            List<String> instalmentDates) {}

    /** Statutory transitional years for losses. */
    public record Losses(int nonCapitalLossTwentyYearsFrom, int pre1986CapitalLossBalanceBefore) {}

    public static FederalYear federal(int year) {
        return yearEntry(FEDERAL, year);
    }

    public static FederalYear latestFederal() {
        return Objects.requireNonNull(FEDERAL.lastEntry()).getValue();
    }

    public static int latestFederalYear() {
        return FEDERAL.lastKey();
    }

    public static BigDecimal federalAmount(PersonalTaxCase c, Function<FederalYear, Amount> field) {
        int last = FEDERAL.lastKey();
        if (c.year() <= last) {
            return field.apply(federal(c.year())).published();
        }
        return Indexation.projected(c, field.apply(latestFederal()).unrounded(), last);
    }

    public static BigDecimal federalBracket(PersonalTaxCase c, int bracketIndex) {
        int last = FEDERAL.lastKey();
        if (c.year() <= last) {
            return federal(c.year()).brackets().get(bracketIndex).from().published();
        }
        Bracket b = latestFederal().brackets().get(bracketIndex);
        return b.indexed()
                ? Indexation.projected(c, b.from().unrounded(), last)
                : b.from().published();
    }

    public static OntarioYear ontario(int year) {
        return yearEntry(ONTARIO, year);
    }

    public static OntarioYear latestOntario() {
        return Objects.requireNonNull(ONTARIO.lastEntry()).getValue();
    }

    public static int latestOntarioYear() {
        return ONTARIO.lastKey();
    }

    public static BigDecimal ontarioAmount(PersonalTaxCase c, Function<OntarioYear, Amount> field) {
        int last = ONTARIO.lastKey();
        if (c.year() <= last) {
            return field.apply(ontario(c.year())).published();
        }
        return Indexation.projected(c, field.apply(latestOntario()).unrounded(), last);
    }

    public static BigDecimal ontarioBracket(PersonalTaxCase c, int bracketIndex) {
        int last = ONTARIO.lastKey();
        if (c.year() <= last) {
            return ontario(c.year()).brackets().get(bracketIndex).from().published();
        }
        Bracket b = latestOntario().brackets().get(bracketIndex);
        return b.indexed()
                ? Indexation.projected(c, b.from().unrounded(), last)
                : b.from().published();
    }

    public static BigDecimal ontarioSurtaxThreshold(PersonalTaxCase c, int tierIndex) {
        int last = ONTARIO.lastKey();
        if (c.year() <= last) {
            return ontario(c.year()).surtaxTiers().get(tierIndex).threshold().published();
        }
        return Indexation.projected(
                c, latestOntario().surtaxTiers().get(tierIndex).threshold().unrounded(), last);
    }

    public static CppYear cpp(int year) {
        return yearEntry(CPP, year);
    }

    public static int latestCppYear() {
        return CPP.lastKey();
    }

    public static EiYear ei(int year) {
        return yearEntry(EI, year);
    }

    public static int latestEiYear() {
        return EI.lastKey();
    }

    public static Payments payments() {
        return PAYMENTS;
    }

    public static Losses losses() {
        return LOSSES;
    }

    private static <T> T yearEntry(NavigableMap<Integer, T> map, int year) {
        if (year <= map.firstKey()) {
            return Objects.requireNonNull(map.firstEntry()).getValue();
        }
        if (year >= map.lastKey()) {
            return Objects.requireNonNull(map.lastEntry()).getValue();
        }
        return Objects.requireNonNull(map.get(year), () -> "missing reference year " + year);
    }

    private static NavigableMap<Integer, FederalYear> loadFederalYears() {
        NavigableMap<Integer, FederalYear> out = new TreeMap<>();
        Path dir = REFERENCE_ROOT.resolve("tax/personal");
        for (int year : discoverYearDirs(dir)) {
            Path file = dir.resolve(Integer.toString(year)).resolve("federal.json");
            if (Files.isRegularFile(file)) {
                out.put(year, parseFederal(readJson(file)));
            }
        }
        if (out.isEmpty()) {
            throw new IllegalStateException("no federal personal tax reference files found under " + dir);
        }
        return Collections.unmodifiableNavigableMap(out);
    }

    private static NavigableMap<Integer, OntarioYear> loadOntarioYears() {
        NavigableMap<Integer, OntarioYear> out = new TreeMap<>();
        Path dir = REFERENCE_ROOT.resolve("tax/personal");
        for (int year : discoverYearDirs(dir)) {
            Path file = dir.resolve(Integer.toString(year)).resolve("on.json");
            if (Files.isRegularFile(file)) {
                out.put(year, parseOntario(readJson(file)));
            }
        }
        if (out.isEmpty()) {
            throw new IllegalStateException("no Ontario personal tax reference files found under " + dir);
        }
        return Collections.unmodifiableNavigableMap(out);
    }

    private static NavigableMap<Integer, CppYear> loadCppYears() {
        NavigableMap<Integer, CppYear> out = new TreeMap<>();
        Path dir = REFERENCE_ROOT.resolve("cpp");
        for (int year : discoverYearFiles(dir)) {
            JsonNode root = readJson(dir.resolve(year + ".json"));
            JsonNode rates = req(root, "employeeRates");
            out.put(
                    year,
                    new CppYear(
                            dec(root, "ympe"),
                            dec(root, "ympeBeforeRounding"),
                            dec(root, "yampeFactor"),
                            dec(root, "basicExemption"),
                            dec(rates, "baseRate"),
                            dec(rates, "firstAdditionalRate"),
                            dec(rates, "secondAdditionalRate"),
                            dec(root, "employerFactor"),
                            dec(root, "actualBaseContributionShare")));
        }
        if (out.isEmpty()) {
            throw new IllegalStateException("no CPP reference files found under " + dir);
        }
        return Collections.unmodifiableNavigableMap(out);
    }

    private static NavigableMap<Integer, EiYear> loadEiYears() {
        NavigableMap<Integer, EiYear> out = new TreeMap<>();
        Path dir = REFERENCE_ROOT.resolve("ei");
        for (int year : discoverYearFiles(dir)) {
            JsonNode root = readJson(dir.resolve(year + ".json"));
            out.put(
                    year,
                    new EiYear(
                            dec(root, "maxInsurableEarnings"),
                            dec(root, "maxInsurableEarningsBeforeRounding"),
                            dec(root, "employeeRate"),
                            dec(root, "premiumsRefundedEarnings"),
                            dec(root, "overpaymentRefundedOver")));
        }
        if (out.isEmpty()) {
            throw new IllegalStateException("no EI reference files found under " + dir);
        }
        return Collections.unmodifiableNavigableMap(out);
    }

    private static Payments loadPayments() {
        JsonNode root = readJson(REFERENCE_ROOT.resolve("tax/personal/payments.json"));
        JsonNode inst = req(root, "instalments");
        List<String> dates = new ArrayList<>();
        for (JsonNode d : req(inst, "dates")) {
            dates.add(d.asString());
        }
        return new Payments(
                req(root, "balanceDue").asString(),
                dec(inst, "threshold"),
                dec(inst, "selfEmployedContributionsThreshold"),
                List.copyOf(dates));
    }

    private static Losses loadLosses() {
        JsonNode root = readJson(REFERENCE_ROOT.resolve("tax/losses.json"));
        return new Losses(
                req(root, "nonCapitalLossTwentyYearsFrom").asInt(),
                req(root, "pre1986CapitalLossBalanceBefore").asInt());
    }

    private static FederalYear parseFederal(JsonNode root) {
        JsonNode u = req(root, "unrounded");
        JsonNode credits = req(root, "credits");
        JsonNode uCredits = req(u, "credits");
        JsonNode bpa = req(credits, "basicPersonal");
        JsonNode uBpa = req(uCredits, "basicPersonal");
        JsonNode spouse = req(credits, "spouse");
        JsonNode uSpouse = req(uCredits, "spouse");
        JsonNode age = req(credits, "age");
        JsonNode uAge = req(uCredits, "age");
        JsonNode disSupp = req(credits, "disabilitySupplement");
        JsonNode uDisSupp = req(uCredits, "disabilitySupplement");
        JsonNode donations = req(credits, "donations");
        JsonNode caregiver = req(credits, "caregiver");
        JsonNode uCaregiver = req(uCredits, "caregiver");
        JsonNode cgAdult = req(caregiver, "infirmAdult");
        JsonNode uCgAdult = req(uCaregiver, "infirmAdult");
        JsonNode dtc = req(root, "dividendTaxCredit");
        JsonNode grossUp = req(root, "dividendGrossUp");
        JsonNode topUp = req(root, "topUpCredit");
        JsonNode oas = req(root, "oasRecovery");
        JsonNode uOas = req(u, "oasRecovery");
        JsonNode amt = req(root, "minimumTax");
        JsonNode cwb = req(root, "workersBenefit");
        JsonNode uCwb = req(u, "workersBenefit");
        JsonNode mes = req(root, "medicalExpenseSupplement");
        JsonNode uMes = req(u, "medicalExpenseSupplement");

        return new FederalYear(
                parseBrackets(req(root, "brackets"), req(u, "brackets")),
                dec(root, "creditRate"),
                amount(bpa, uBpa, "max"),
                amount(bpa, uBpa, "min"),
                amount(spouse, uSpouse, "infirmAddition"),
                req(age, "fromAge").asInt(),
                amount(age, uAge, "amount"),
                amount(age, uAge, "incomeThreshold"),
                dec(age, "reductionRate"),
                dec(credits, "pensionIncomeMax"),
                amount(credits, uCredits, "disability"),
                amount(disSupp, uDisSupp, "amount"),
                amount(disSupp, uDisSupp, "careExpenseThreshold"),
                dec(credits, "homeBuyersAmount"),
                dec(credits, "tuitionTransferMax"),
                amount(credits, uCredits, "adoptionExpensesMax"),
                amount(credits, uCredits, "canadaEmployment"),
                amount(credits, uCredits, "medicalExpenseThreshold"),
                dec(credits, "medicalExpenseIncomeRate"),
                dec(credits, "medicalAttendantCareCap"),
                dec(credits, "medicalAttendantCareDeathCap"),
                dec(donations, "firstTier"),
                dec(donations, "aboveFirstTierRate"),
                dec(donations, "highIncomeRate"),
                dec(donations, "netIncomeLimitShare"),
                amount(cgAdult, uCgAdult, "amount"),
                amount(cgAdult, uCgAdult, "reducedWhenIncomeExceeds"),
                amount(caregiver, uCaregiver, "infirmChildUnder18"),
                dec(req(dtc, "eligible"), "grossUpCreditRate"),
                dec(req(dtc, "nonEligible"), "grossUpCreditRate"),
                dec(grossUp, "eligibleRate"),
                dec(grossUp, "nonEligibleRate"),
                dec(root, "capitalGainsInclusionRate"),
                dec(root, "usSocialSecurityExemptRate"),
                dec(root, "usSocialSecurityDeductionRate"),
                dec(root, "mealsAndEntertainmentDeductibleShare"),
                dec(root, "longHaulTruckDriverMealsDeductibleShare"),
                dec(topUp, "rate"),
                dec(topUp, "donationsUpTo"),
                req(topUp, "lastYear").asInt(),
                amount(oas, uOas, "threshold"),
                dec(oas, "rate"),
                dec(amt, "taxRate"),
                req(amt, "basicExemptionBracket").asInt(),
                dec(amt, "giftedSecuritiesInclusionRate"),
                dec(amt, "deductionsDisallowedShare"),
                dec(amt, "creditsAllowedShare"),
                dec(amt, "donationCreditAllowedShare"),
                dec(root, "pre1986CapitalLossLimit"),
                dec(cwb, "phaseInRate"),
                dec(cwb, "workingIncomeThreshold"),
                amount(cwb, uCwb, "singleMax"),
                amount(cwb, uCwb, "familyMax"),
                dec(cwb, "phaseOutRate"),
                amount(cwb, uCwb, "singleThreshold"),
                amount(cwb, uCwb, "familyThreshold"),
                amount(cwb, uCwb, "secondaryEarnerExemption"),
                amount(cwb, uCwb, "disabilityMax"),
                dec(cwb, "disabilityWorkingIncomeThreshold"),
                amount(cwb, uCwb, "disabilitySingleThreshold"),
                amount(cwb, uCwb, "disabilityFamilyThreshold"),
                dec(cwb, "disabilityBothPhaseOutRate"),
                req(cwb, "eligibleFromAge").asInt(),
                amount(mes, uMes, "maximum"),
                amount(mes, uMes, "incomeFloor"),
                amount(mes, uMes, "incomeThreshold"),
                dec(mes, "rate"),
                dec(mes, "reductionRate"),
                req(mes, "fromAge").asInt());
    }

    private static OntarioYear parseOntario(JsonNode root) {
        JsonNode u = req(root, "unrounded");
        JsonNode credits = req(root, "credits");
        JsonNode uCredits = req(u, "credits");
        JsonNode bpa = req(credits, "basicPersonal");
        JsonNode uBpa = req(uCredits, "basicPersonal");
        JsonNode spouse = req(credits, "spouse");
        JsonNode uSpouse = req(uCredits, "spouse");
        JsonNode age = req(credits, "age");
        JsonNode uAge = req(uCredits, "age");
        JsonNode disSupp = req(credits, "disabilitySupplement");
        JsonNode uDisSupp = req(uCredits, "disabilitySupplement");
        JsonNode donations = req(credits, "donations");
        JsonNode cgAdult = req(req(credits, "caregiver"), "infirmAdult");
        JsonNode uCgAdult = req(req(uCredits, "caregiver"), "infirmAdult");
        JsonNode dtc = req(root, "dividendTaxCredit");
        JsonNode surtaxTiers = req(req(root, "surtax"), "tiers");
        JsonNode uSurtaxTiers = req(req(u, "surtax"), "tiers");
        List<SurtaxTier> surtax = new ArrayList<>();
        for (int i = 0; i < surtaxTiers.size(); i++) {
            surtax.add(new SurtaxTier(
                    amount(surtaxTiers.get(i), uSurtaxTiers.get(i), "onProvincialTaxOver"),
                    dec(surtaxTiers.get(i), "rate")));
        }
        List<HealthPremiumTier> ohp = new ArrayList<>();
        for (JsonNode t : req(req(root, "healthPremium"), "tiers")) {
            ohp.add(new HealthPremiumTier(dec(t, "from"), dec(t, "base"), dec(t, "rate"), dec(t, "cap")));
        }
        JsonNode reduction = req(root, "taxReduction");
        JsonNode uReduction = req(u, "taxReduction");
        JsonNode lift = req(root, "lift");
        JsonNode care = req(root, "care");
        List<CareBand> careBands = new ArrayList<>();
        for (JsonNode b : req(care, "bands")) {
            JsonNode step = b.get("step");
            careBands.add(new CareBand(
                    dec(b, "over"), dec(b, "rate"), step == null || step.isNull() ? null : step.decimalValue()));
        }

        return new OntarioYear(
                parseBrackets(req(root, "brackets"), req(u, "brackets")),
                dec(root, "creditRate"),
                amount(bpa, uBpa, "amount"),
                amount(req(spouse, "base"), req(uSpouse, "base"), "amount"),
                amount(spouse, uSpouse, "reducedWhenDependantIncomeExceeds"),
                req(age, "fromAge").asInt(),
                amount(age, uAge, "amount"),
                amount(age, uAge, "incomeThreshold"),
                dec(age, "reductionRate"),
                amount(credits, uCredits, "pensionIncomeMax"),
                amount(credits, uCredits, "disability"),
                amount(disSupp, uDisSupp, "amount"),
                amount(disSupp, uDisSupp, "careExpenseThreshold"),
                amount(credits, uCredits, "adoptionExpensesMax"),
                amount(credits, uCredits, "medicalExpenseThreshold"),
                dec(credits, "medicalExpenseIncomeRate"),
                amount(credits, uCredits, "medicalAttendantCareCap"),
                amount(credits, uCredits, "medicalAttendantCareDeathCap"),
                amount(credits, uCredits, "medicalDependantCap"),
                dec(donations, "firstTier"),
                dec(donations, "aboveFirstTierRate"),
                amount(cgAdult, uCgAdult, "base"),
                amount(cgAdult, uCgAdult, "reducedWhenIncomeExceeds"),
                dec(req(dtc, "eligible"), "grossUpCreditRate"),
                dec(req(dtc, "nonEligible"), "grossUpCreditRate"),
                List.copyOf(surtax),
                List.copyOf(ohp),
                amount(reduction, uReduction, "basic"),
                amount(reduction, uReduction, "perDependant"),
                dec(lift, "rate"),
                dec(lift, "maximum"),
                dec(lift, "reductionRate"),
                dec(lift, "individualThreshold"),
                dec(lift, "familyThreshold"),
                dec(care, "stepRate"),
                List.copyOf(careBands),
                dec(root, "splitIncomeRate"));
    }

    private static List<Bracket> parseBrackets(JsonNode brackets, JsonNode uBrackets) {
        List<Bracket> out = new ArrayList<>(brackets.size());
        for (int i = 0; i < brackets.size(); i++) {
            JsonNode b = brackets.get(i);
            JsonNode ub = i < uBrackets.size() ? uBrackets.get(i) : null;
            BigDecimal published = dec(b, "from");
            BigDecimal unrounded =
                    ub != null && ub.has("from") && !ub.get("from").isNull() ? dec(ub, "from") : published;
            out.add(new Bracket(
                    new Amount(published, unrounded),
                    dec(b, "rate"),
                    req(b, "indexed").asBoolean()));
        }
        return List.copyOf(out);
    }

    private static Amount amount(JsonNode publishedParent, JsonNode unroundedParent, String field) {
        BigDecimal pub = dec(publishedParent, field);
        JsonNode uNode = unroundedParent.get(field);
        BigDecimal unrounded = uNode != null && !uNode.isNull() ? uNode.decimalValue() : pub;
        return new Amount(pub, unrounded);
    }

    private static JsonNode req(JsonNode parent, String field) {
        JsonNode node = parent.get(field);
        if (node == null || node.isNull()) {
            throw new IllegalStateException("missing JSON field: " + field);
        }
        return node;
    }

    private static BigDecimal dec(JsonNode parent, String field) {
        return req(parent, field).decimalValue();
    }

    private static JsonNode readJson(Path file) {
        try {
            return JSON.readTree(Files.readString(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Integer> discoverYearDirs(Path dir) {
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.filter(Files::isDirectory)
                    .map(p -> Objects.requireNonNull(p.getFileName()).toString())
                    .filter(name -> name.matches("\\d{4}"))
                    .map(Integer::parseInt)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Integer> discoverYearFiles(Path dir) {
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.filter(Files::isRegularFile)
                    .map(p -> Objects.requireNonNull(p.getFileName()).toString())
                    .filter(name -> name.matches("\\d{4}\\.json"))
                    .map(name -> Integer.parseInt(name.substring(0, 4)))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
