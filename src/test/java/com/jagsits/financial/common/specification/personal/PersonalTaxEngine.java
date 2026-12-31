package com.jagsits.financial.common.specification.personal;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.tax.CarriedForward;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxNormalizer;
import com.jagsits.financial.personal.tax.PersonalTaxPolicy;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import com.jagsits.financial.personal.tax.T1ALossCarryback;
import com.jagsits.financial.personal.tax.T3Slip;
import com.jagsits.financial.personal.tax.T5Slip;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.util.function.SingletonSupplier;

/**
 * The one class of the specification that knows the engine (SpecificationIsolationTest): the case as the personal tax
 * calculator's request for one person not in a couple, a couple splitting an elected pension amount (T1032 line 22, or
 * the SHARE_OF_THE_MAXIMUM policy's share of line 21 where the case gives it so), or two who aren't a couple, each
 * filing alone, normalized as its endpoint does, and the return's lines back under the model's names, to the cent. The
 * contributions and premiums are the request's pay deductions, or, where the case leaves them to be worked, its pay
 * alone (PayDeductionsModel's), the pension its qualified pension income ({@code pensionPlanIncome}); every other T1
 * and ON428 line is read as {@code <form>.<line>}, a line written twice once.
 */
public final class PersonalTaxEngine {

    private static final SingletonSupplier<ApplicationContext> CONTEXT =
            SingletonSupplier.of(SpecificationContextEngine::context);
    private static final Supplier<PersonalTaxCalculator> CALCULATOR =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(PersonalTaxCalculator.class));
    private static final Supplier<PersonalTaxNormalizer> NORMALIZER =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(PersonalTaxNormalizer.class));

    public static final PersonId ID = PersonId.of("person");
    public static final PersonId SPOUSE = PersonId.of("spouse");
    public static final PersonId FIRST_CHILD_ID = PersonId.of("child-1");
    public static final PersonId SECOND_CHILD_ID = PersonId.of("child-2");
    public static final PersonId FIRST_ADULT_ID = PersonId.of("adult-1");
    public static final PersonId SECOND_ADULT_ID = PersonId.of("adult-2");
    private static final PersonId UNKNOWN_DEPENDANT_ID = PersonId.of("unknown-dependant");
    private static final PersonId ELSEWHERE_ID = PersonId.of("elsewhere");

    private PersonalTaxEngine() {}

    /** The response's name for the year before's line 34000 it chose where the request left it out. */
    private static final String GIFTS_CARRIED_BACK_ELECTION = "Schedule 9 line 34000, the year before";

    /**
     * The key under which a carry-back's person gives the {@code giftsClaimedInYearBefore} the engine chose where the
     * case left it out ({@code elections[]}): given to the model in turn, which chooses nothing.
     */
    public static final String CHOSEN_GIFTS_CLAIMED_IN_YEAR_BEFORE = "CHOSEN.giftsClaimedInYearBefore";

    /** The key under which a refused request gives its refusals ({@link #refusals}). */
    public static final String REFUSED = "REFUSED";

    public static Map<String, String> compare(PersonalTaxCase c) {
        return compared(request(c), 1).getFirst();
    }

    /**
     * The return with the s. 20(12) deduction and the s. 126(1)(a) claim left out, as the engine's rule chooses them:
     * its policy's figures, which the model doesn't choose.
     */
    public static Map<String, String> compareChosen(PersonalTaxCase c) {
        return compared(leftToTheRule(request(c)), 1).getFirst();
    }

    /** The couple's the same, each spouse's lines. */
    public static List<Map<String, String>> compareChosen(CoupleCase c) {
        return compared(leftToTheRule(request(c)), 2);
    }

    /** The case with the s. 20(12) deduction the engine's rule chooses, to compare as given. */
    public static PersonalTaxCase asChosen(PersonalTaxCase c) {
        var response = CALCULATOR.get().calculate(NORMALIZER.get().normalize(leftToTheRule(request(c))));
        return withChosen(c, response, ID);
    }

    /** Each spouse's the same. */
    public static CoupleCase asChosen(CoupleCase c) {
        var response = CALCULATOR.get().calculate(NORMALIZER.get().normalize(leftToTheRule(request(c))));
        return c.withPeople(withChosen(c.first(), response, ID), withChosen(c.second(), response, SPOUSE));
    }

    private static PersonalTaxCase withChosen(PersonalTaxCase c, PersonalTaxResponse response, PersonId id) {
        Money deducted = Objects.requireNonNull(response.people().get(id)).tax().foreignNonBusinessIncomeTaxDeducted();
        return c.toBuilder()
                .foreignTaxDeducted(deducted == null ? BigDecimal.ZERO : deducted.amount())
                .foreignTaxCreditClaimed(null)
                .build();
    }

    private static PersonalTaxRequest leftToTheRule(PersonalTaxRequest request) {
        return request.toBuilder()
                .people(request.getPeople().stream()
                        .map(p -> p.toBuilder()
                                .foreignNonBusinessIncomeTaxDeducted(null)
                                .foreignTaxCreditClaimed(null)
                                .build())
                        .toList())
                .build();
    }

    /** Each person's lines, in the request's order; each one's {@link #REFUSED} alone where it is refused. */
    private static List<Map<String, String>> compared(PersonalTaxRequest request, int people) {
        PersonalTaxResponse response;
        try {
            response = CALCULATOR.get().calculate(NORMALIZER.get().normalize(request));
        } catch (InvalidRequestException refused) {
            var refusal = Map.of(REFUSED, refusals(refused));
            return java.util.Collections.nCopies(people, refusal);
        }
        var all = new java.util.ArrayList<Map<String, String>>();
        int year = request.getYear().getValue();
        for (PersonId id : List.of(ID, SPOUSE).subList(0, people)) {
            all.add(personLines(response, id, year));
        }
        return all;
    }

    /** One person's lines: the return's, step 6 and instalments, what the year carries forward, the warnings'. */
    private static Map<String, String> personLines(PersonalTaxResponse response, PersonId id, int year) {
        var person = Objects.requireNonNull(response.people().get(id));
        var lines = lines(person.tax());
        lines.putAll(step6Lines(person));
        lines.putAll(instalmentLines(person));
        lines.putAll(lossesCarried(response.carriedForward(), id));
        person.tax().nonCapitalLosses().forEach((lossYear, balance) -> {
            if (balance.isPositive()) {
                lines.put(PersonalTaxModel.RETURNS_NON_CAPITAL_LOSSES + "." + lossYear.getValue(), cents(balance));
            }
        });
        lines.putAll(donationsCarried(response.carriedForward(), id, year));
        for (Warning w : response.warnings()) {
            if (w.code().equals("FOREIGN_TAX_CREDIT_PAST_THE_LIMIT")
                    && w.about().contains(id)) {
                lines.put(FederalTaxModel.PAST_THE_LIMIT, cents(w.amount()));
            }
        }
        lines.putIfAbsent(FederalTaxModel.PAST_THE_LIMIT, "0.00");
        for (var made : person.elections()) {
            var amount = made.amount();
            lines.put(CHOSEN + made.election(), amount == null ? String.valueOf(made.option()) : cents(amount));
        }
        return lines;
    }

    /** The prefix under which a person's lines give each election the request left out, as the engine chose it. */
    public static final String CHOSEN = "CHOSEN.";

    /** Each refused field as {@code people[<i>].<field>}, sorted, joined. */
    private static String refusals(InvalidRequestException refused) {
        return refused.getErrors().stream()
                .map(e -> e.field())
                .sorted()
                .collect(java.util.stream.Collectors.joining("; "));
    }

    /**
     * The closing loss pools, the tuition carried forward and T1A as granted, under the model's names; nil where the
     * response leaves them out.
     */
    private static Map<String, String> lossesCarried(CarriedForward carried, PersonId id) {
        var lines = new LinkedHashMap<String, String>();
        var nonCapital = carried.nonCapitalLosses().getOrDefault(id, Map.of());
        lines.put(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD, cents(Money.sum(nonCapital.values())));
        nonCapital.forEach((year, balance) -> {
            if (balance.isPositive()) {
                lines.put(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD + "." + year.getValue(), cents(balance));
            }
        });
        lines.put(
                PersonalTaxModel.NON_CAPITAL_LOSSES_EXPIRED,
                cents(carried.nonCapitalLossesExpired().getOrDefault(id, Money.ZERO)));
        carried.netCapitalLosses().getOrDefault(id, Map.of()).forEach((year, balance) -> {
            if (balance.isPositive()) {
                lines.put(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + "." + year.getValue(), cents(balance));
            }
        });
        lines.put(
                PersonalTaxModel.PRE_1986_CAPITAL_LOSS_BALANCE_CARRIED_FORWARD,
                cents(carried.pre1986CapitalLossBalance().getOrDefault(id, Money.ZERO)));
        lines.put(
                PersonalTaxModel.MINIMUM_TAX_CARRIED_FORWARD,
                cents(carried.minimumTax().getOrDefault(id, Map.of()).values().stream()
                        .reduce(Money.ZERO, Money::plus)));
        lines.put(
                PersonalTaxModel.TUITION_CARRIED_FORWARD,
                cents(carried.tuition().getOrDefault(id, Money.ZERO)));
        lines.put(
                PersonalTaxModel.PROVINCIAL_TUITION_CARRIED_FORWARD,
                cents(carried.provincialTuition().getOrDefault(id, Money.ZERO)));
        lines.put(
                PersonalTaxModel.MINIMUM_TAX_EXPIRED,
                cents(carried.minimumTaxExpired().getOrDefault(id, Money.ZERO)));
        T1ALossCarryback granted = carried.lossCarrybacks().getOrDefault(id, T1ALossCarryback.NONE);
        lines.put(PersonalTaxModel.NON_CAPITAL_LOSS_CARRIED_BACK, cents(granted.nonCapitalLoss()));
        lines.put(PersonalTaxModel.NET_CAPITAL_LOSS_CARRIED_BACK, cents(granted.netCapitalLoss()));
        var nonCapitalLines = granted.nonCapitalLosses();
        var netCapital = granted.netCapitalLosses();
        for (int i = 0; i < 3; i++) {
            lines.put(PersonalTaxModel.NON_CAPITAL_LINES.get(i), cents(nonCapitalLines.get(i)));
            lines.put(PersonalTaxModel.NET_CAPITAL_LINES.get(i), cents(netCapital.get(i)));
        }
        return lines;
    }

    /** Step 6 lines and balance-due day from the response. */
    private static Map<String, String> step6Lines(PersonalTaxResponse.Person person) {
        var lines = new LinkedHashMap<String, String>();
        var s6 = person.step6();
        lines.put("T1.43500", cents(s6.totalPayable()));
        lines.put("T1.41500", cents(person.tax().advancedWorkersBenefitAddBack()));
        lines.put("T1.43700", cents(s6.incomeTaxDeducted()));
        lines.put("T1.44800", cents(s6.cppOverpayment()));
        lines.put("T1.45000", cents(s6.eiOverpayment()));
        lines.put(Step6Model.STEP6_SUPPLEMENT, cents(s6.medicalExpenseSupplement()));
        lines.put("T1.47600", cents(s6.instalmentsPaid()));
        lines.put("T1.47900", cents(s6.provincialCredits()));
        lines.put("T1.48200", cents(s6.totalCredits()));
        lines.put("T1.48400", cents(s6.refund()));
        lines.put("T1.48500", cents(s6.balanceOwing()));
        lines.put("balanceDueDay.dueDate", person.balanceDueDay().dueDate().toString());
        lines.put(
                "balanceDueDay.paymentDate",
                person.balanceDueDay().paymentDate().toString());
        return lines;
    }

    /** Quarterly instalments and next year's reminder from the response. */
    private static Map<String, String> instalmentLines(PersonalTaxResponse.Person person) {
        var lines = new LinkedHashMap<String, String>();
        var inst = person.instalments();
        lines.put("instalments.required", Boolean.toString(inst.required()));
        lines.put("instalments.precedingYearsOverThreshold", Boolean.toString(inst.precedingYearsOverThreshold()));
        lines.put("instalments.count", Integer.toString(inst.instalments().size()));
        for (int i = 0; i < inst.instalments().size(); i++) {
            var item = inst.instalments().get(i);
            String prefix = "instalments[" + i + "].";
            lines.put(prefix + "dueDate", item.dueDate().toString());
            lines.put(prefix + "paymentDate", item.paymentDate().toString());
            lines.put(prefix + "currentYear", cents(item.currentYear()));
            lines.put(prefix + "priorYear", cents(item.priorYear()));
            lines.put(prefix + "noCalculation", cents(item.noCalculation()));
            lines.put(prefix + "reminders", cents(item.reminders()));
            var contributions = item.contributions();
            lines.put(prefix + "contributions.currentYear", cents(contributions.currentYear()));
            lines.put(prefix + "contributions.priorYear", cents(contributions.priorYear()));
            lines.put(prefix + "contributions.noCalculation", cents(contributions.noCalculation()));
            lines.put(prefix + "contributions.reminders", cents(contributions.reminders()));
        }
        lines.put(
                "instalments.selfEmployedContributionsByInstalments",
                Boolean.toString(inst.selfEmployedContributionsByInstalments()));
        var bases = person.tax().instalmentBases();
        lines.put("instalmentBases.partI", cents(bases.getPartI()));
        lines.put("instalmentBases.partI2", cents(bases.getPartI2()));
        lines.put("instalmentBases.partX5", cents(bases.getPartX5()));
        lines.put("instalmentBases.provincial", cents(bases.getProvincial()));
        var rem = person.instalmentReminder();
        lines.put("reminder.year", Integer.toString(rem.year().getValue()));
        lines.put("reminder.netTaxOwing", cents(rem.netTaxOwing()));
        lines.put("reminder.sent", Boolean.toString(rem.sent()));
        lines.put("reminder.count", Integer.toString(rem.instalments().size()));
        for (int i = 0; i < rem.instalments().size(); i++) {
            var item = rem.instalments().get(i);
            String prefix = "reminder[" + i + "].";
            lines.put(prefix + "dueDate", item.dueDate().toString());
            lines.put(prefix + "paymentDate", item.paymentDate().toString());
            lines.put(prefix + "reminders", cents(item.reminders()));
            lines.put(prefix + "priorYear", cents(item.priorYear()));
            var contributions = item.contributions();
            lines.put(
                    prefix + "contributions.reminders",
                    cents(contributions == null ? Money.ZERO : contributions.reminders()));
            lines.put(
                    prefix + "contributions.priorYear",
                    cents(contributions == null ? Money.ZERO : contributions.priorYear()));
        }
        return lines;
    }

    /** Closing charitable donation carry-forwards and expired amounts from the response. */
    private static Map<String, String> donationsCarried(CarriedForward carried, PersonId id, int year) {
        var lines = new LinkedHashMap<String, String>();
        var own = carried.ownDonations().getOrDefault(id, Map.of());
        for (int y = year - 4; y <= year; y++) {
            Year yr = Year.of(y);
            lines.put("carriedForward.donations." + y, cents(carried.donations().getOrDefault(yr, Money.ZERO)));
            lines.put("carriedForward.ownDonations." + y, cents(own.getOrDefault(yr, Money.ZERO)));
        }
        lines.put("carriedForward.donationsExpired", cents(carried.donationsExpired()));
        lines.put(
                PersonalTaxModel.ESTATE_GIFTS_CARRIED_FORWARD,
                cents(carried.estateGifts().getOrDefault(id, Money.ZERO)));
        return lines;
    }

    /** The case's carryover by the year it was paid; none, none. */
    private static Map<Year, Money> minimumTaxCarriedIn(PersonalTaxCase c) {
        var carried = new java.util.TreeMap<Year, Money>();
        c.minimumTaxCarryovers().forEach((year, amount) -> {
            if (amount.signum() > 0) {
                carried.put(Year.of(year), money(amount));
            }
        });
        return carried;
    }

    /** The case's T1A lines, the first previous year's first; none drawn, none asked. */
    private static T1ALossCarryback lossCarryback(PersonalTaxCase c) {
        if (c.nonCapitalLossCarriedBack().isEmpty()
                && c.netCapitalLossCarriedBack().isEmpty()) {
            return T1ALossCarryback.NONE;
        }
        return T1ALossCarryback.of(
                threeYears(c.nonCapitalLossCarriedBack()), threeYears(c.netCapitalLossCarriedBack()));
    }

    private static List<Money> threeYears(List<BigDecimal> lines) {
        var years = new java.util.ArrayList<Money>();
        for (int i = 0; i < 3; i++) {
            years.add(i < lines.size() ? money(lines.get(i)) : Money.ZERO);
        }
        return years;
    }

    /** Each spouse's lines, the first's then the second's. */
    public static List<Map<String, String>> compare(CoupleCase c) {
        return compared(request(c), 2);
    }

    /** Two who aren't a couple, each one's lines in turn. */
    public static List<Map<String, String>> compare(PersonalTaxCase first, PersonalTaxCase second) {
        return compared(request(first, second), 2);
    }

    /**
     * Two who aren't a couple ({@code couple: false}), the first {@link #ID}: each with only their own credits and
     * gifts, no dependant between them; separated in the year, each one's income while married where the case gives
     * it, and the other's support of them.
     */
    public static PersonalTaxRequest request(PersonalTaxCase first, PersonalTaxCase second) {
        return PersonalTaxRequest.builder()
                .year(Year.of(first.year()))
                .lawChanges(lawChanges(first.inclusionChange()))
                .inflationRate(Rate.of(first.inflation()))
                .prices(prices(first))
                .wages(wages(first))
                .couple(false)
                .people(List.of(
                        taxpayer(first, ID, null).withSupportsSpouse(PersonalTaxModel.supportsSpouse(first)),
                        taxpayer(second, SPOUSE, null).withSupportsSpouse(PersonalTaxModel.supportsSpouse(second))))
                .netIncomesBeforeSeparation(separationIncomes(List.of(first, second)))
                .build();
    }

    /** The lines of a couple's request kept as a fixture (a survey seed's), the first's then the second's. */
    public static List<Map<String, String>> compare(Path request) throws IOException {
        return compared(Json.mapper().readValue(Files.readString(request), PersonalTaxRequest.class), 2);
    }

    /** Each one's income while married and not separated, where the case gives it (s. 118(1)(a) C.1). */
    private static List<PersonalTaxRequest.SeparationIncome> separationIncomes(List<PersonalTaxCase> people) {
        var incomes = new java.util.ArrayList<PersonalTaxRequest.SeparationIncome>();
        for (int i = 0; i < people.size(); i++) {
            var given = people.get(i).separationIncome();
            if (given != null) {
                incomes.add(PersonalTaxRequest.SeparationIncome.builder()
                        .personId(i == 0 ? ID : SPOUSE)
                        .income(money(given.income()))
                        .rrspPremiumsWhileMarried(money(given.rrspPremiumsWhileMarried()))
                        .oasPensionWhileMarried(money(given.oasPensionWhileMarried()))
                        .build());
            }
        }
        return incomes;
    }

    /** The couple's request, the first {@link #ID}. */
    public static PersonalTaxRequest request(CoupleCase c) {
        if (c.first().donations().signum() > 0 && c.second().donations().signum() > 0) {
            throw new IllegalArgumentException("a couple's gifts given to one spouse only: " + c);
        }
        PersonId defaultChildId = defaultChildCareTarget(
                c.childAge(),
                c.childInfirm() || c.first().childDisabled(),
                c.first().secondChildAge(),
                c.first().secondChildInfirm() || c.first().secondChildDisabled(),
                c.parentIncome());
        var first = taxpayer(c.firstReturnFacts(), ID, defaultChildId).toBuilder()
                .supportsSpouse(c.supporterGiven() && (c.firstSupports() || c.bothSupport()));
        boolean elected = !c.shareOfTheMaximum();
        if (elected && eligiblePension(c.first()).signum() > 0) {
            first.t1032(PersonalTaxRequest.PensionSplitElection.builder()
                    .splitPensionAmount(c.secondSplits() ? Money.ZERO : money(c.split()))
                    .build());
        }
        var second = taxpayer(c.secondReturnFacts(), SPOUSE, defaultChildId).toBuilder()
                .infirm(c.secondInfirm())
                .supportsSpouse(c.supporterGiven() && (!c.firstSupports() || c.bothSupport()));
        if (elected && eligiblePension(c.second()).signum() > 0) {
            second.t1032(PersonalTaxRequest.PensionSplitElection.builder()
                    .splitPensionAmount(c.secondSplits() ? money(c.split()) : Money.ZERO)
                    .build());
        }
        Boolean electedHigher = c.first().childCareElectedHigherIncomeFirst() != null
                ? c.first().childCareElectedHigherIncomeFirst()
                : c.second().childCareElectedHigherIncomeFirst();
        var mergedDonationsCf = new LinkedHashMap<Year, Money>();
        c.first()
                .donationsCarriedForward()
                .forEach((y, a) -> mergedDonationsCf.merge(Year.of(y), money(a), Money::plus));
        c.second()
                .donationsCarriedForward()
                .forEach((y, a) -> mergedDonationsCf.merge(Year.of(y), money(a), Money::plus));
        return PersonalTaxRequest.builder()
                .year(Year.of(c.first().year()))
                .lawChanges(lawChanges(c.first().inclusionChange()))
                .inflationRate(Rate.of(c.first().inflation()))
                .prices(prices(c.first()))
                .wages(wages(c.first()))
                .couple(true)
                .supportingPersons(c.supportingPersons())
                .monthsMarried(c.first().effectiveMonthsMarried())
                .unionDate(c.first().unionDate())
                .childCareElectedHigherIncomeId(
                        c.supportingPersons() && electedHigher != null ? (electedHigher ? ID : SPOUSE) : null)
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(
                                elected
                                        ? PensionSplitting.NOT_ELECTED
                                        : PensionSplitting.ShareOfTheMaximum.builder()
                                                .pensionerId(c.secondSplits() ? SPOUSE : ID)
                                                .share(Rate.of(c.policyShare()))
                                                .build())
                        .build())
                .people(List.of(first.build(), second.build()))
                .dependants(coupleDependants(c))
                // The household's gifts, either spouse's to claim (s. 118.1(1) "total charitable gifts"); the model
                // claims each one's on their own return, the same answer only where one spouse alone has gifts.
                .donations(money(c.first().donations().add(c.second().donations())))
                .donationsCarriedForward(mergedDonationsCf)
                .build();
    }

    private static BigDecimal eligiblePension(PersonalTaxCase c) {
        BigDecimal t3Pension = c.t3Slips().stream()
                .map(PersonalTaxCase.T3Slip::qualifyingPensionIncome)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return c.pensionIncome().add(t3Pension).add(c.age() >= 65 ? c.rrifPayments() : BigDecimal.ZERO);
    }

    public static Map<String, String> lines(PersonalTax tax) {
        var lines = new LinkedHashMap<String, String>();
        // The separate return's own lines apart, so none stands in for one the final return leaves out.
        var finalReturn = tax.toBuilder()
                .rightsOrThingsCredits(null)
                .rightsOrThingsProvincial(null)
                .build();
        lines.putAll(separateReturnLines(tax));
        for (FormAmount amount : FormAmounts.of(finalReturn)) {
            if (amount.form() == Form.T1
                    || amount.form() == Form.T1_SCHEDULE_3
                    || amount.form() == Form.ON428
                    || amount.form() == Form.ON479
                    || amount.form() == Form.T691
                    || amount.form() == Form.T1206) {
                lines.putIfAbsent(amount.form().name() + "." + amount.line(), cents(amount.amount()));
            }
        }
        // The losses claimed and the split are left out of the response when nil.
        lines.putIfAbsent("T1.20805", "0.00");
        lines.putIfAbsent("T1.21200", "0.00");
        lines.putIfAbsent("T1.22000", "0.00");
        lines.putIfAbsent("T1.23200", "0.00");
        lines.put(PersonalTaxModel.LINE_23200 + "splitIncome", nilOrCents(tax.splitIncome()));
        lines.put(PersonalTaxModel.LINE_23200 + "foreignTaxDeduction", nilOrCents(tax.foreignTaxDeduction()));
        lines.put(PersonalTaxModel.LINE_23200 + "shareholderLoanDeduction", nilOrCents(tax.shareholderLoanDeduction()));
        lines.put(PersonalTaxModel.LINE_23200 + "terminalLossTransferred", nilOrCents(tax.terminalLossTransferred()));
        lines.putIfAbsent("T1.25000", "0.00");
        lines.putIfAbsent("T1.25600", "0.00");
        Money additional = tax.additionalDeductions() == null ? Money.ZERO : tax.additionalDeductions();
        Money usSs = tax.usSocialSecurityDeduction() == null ? Money.ZERO : tax.usSocialSecurityDeduction();
        lines.put("T1.25600.h", cents(usSs));
        lines.put("T1.25600.f", cents(additional.minus(usSs).atLeastZero()));
        lines.putIfAbsent("T1.25200", "0.00");
        lines.putIfAbsent("T1.21500", "0.00");
        lines.putIfAbsent("T1.21900", "0.00");
        lines.putIfAbsent(PersonalTaxModel.WORKERS_BENEFIT, "0.00");
        lines.putIfAbsent(MedicalExpenseSupplementModel.SUPPLEMENT, "0.00");
        lines.putIfAbsent(CareCreditModel.CARE_CREDIT, "0.00");
        lines.putIfAbsent("T1.25300", "0.00");
        lines.putIfAbsent("T1.11600", "0.00");
        lines.putIfAbsent("T1.21000", "0.00");
        lines.putIfAbsent("T1.32600", "0.00");
        lines.putIfAbsent("ON428.58640", "0.00");
        lines.putIfAbsent("T1.31600", "0.00");
        lines.putIfAbsent("T1.31300", "0.00");
        lines.putIfAbsent("T1.31270", "0.00");
        lines.putIfAbsent("T1.32300", "0.00");
        lines.putIfAbsent("T1.32400", "0.00");
        lines.putIfAbsent("ON428.58330", "0.00");
        lines.putIfAbsent("ON428.58560", "0.00");
        lines.putIfAbsent("T1.30400", "0.00");
        lines.putIfAbsent("T1.30500", "0.00");
        lines.putIfAbsent("T1.30450", "0.00");
        lines.putIfAbsent("T1.30425", "0.00");
        lines.putIfAbsent("T1.31800", "0.00");
        lines.putIfAbsent("T1.34900", "0.00");
        lines.putIfAbsent("T1.40500", "0.00");
        lines.putIfAbsent("T1.40424", "0.00");
        lines.putIfAbsent("T1206.8", "0.00");
        lines.putIfAbsent("T1206.19", "0.00");
        lines.putIfAbsent("T1206.20", "0.00");
        lines.putIfAbsent("T1206.21", "0.00");
        lines.putIfAbsent("T1206.22", "0.00");
        lines.putIfAbsent("T1.40427", "0.00");
        lines.putIfAbsent("ON428.61540", "0.00");
        lines.putIfAbsent("ON428.61510", "0.00");
        lines.putIfAbsent("ON428.82", "0.00");
        lines.putIfAbsent("ON428.58969", "0.00");
        lines.putIfAbsent("T691.Part 1 line 99", "0.00");
        lines.putIfAbsent("ON428.58480", "0.00");
        lines.putIfAbsent("ON428.58185", "0.00");
        lines.putIfAbsent("ON428.58160", "0.00");
        lines.putIfAbsent("ON428.58440", "0.00");
        lines.put(
                PersonalTaxModel.RIGHTS_OR_THINGS_TAX,
                cents(tax.findRightsOrThingsTax().orElse(Money.ZERO)));
        lines.put(PersonalTaxModel.TOTAL_INCOME, cents(tax.totalIncome()));
        lines.put(PersonalTaxModel.NET_INCOME, cents(tax.netIncome()));
        lines.put(PersonalTaxModel.TAXABLE_INCOME, cents(tax.taxableIncome()));
        lines.putAll(line45200Worksheet(tax));
        selfEmploymentLines(tax).forEach(lines::putIfAbsent);
        return lines;
    }

    /**
     * Each T2125's lines as {@code T2125[<i>].<line>} under Part 3A's names (a profession's 3J, 3M and 3N being the
     * same amounts as 3C, 3F and 3G), and Schedule 8's lines on self-employed earnings under Part 4's (Part 5's lines
     * 1 and 43 to 45 the same amounts); the T1's self-employment lines nil where the response leaves them out.
     */
    private static Map<String, String> selfEmploymentLines(PersonalTax tax) {
        var lines = new LinkedHashMap<String, String>();
        var businesses = tax.businesses();
        if (businesses != null) {
            for (int i = 0; i < businesses.size(); i++) {
                String at = T2125Model.T2125 + "[" + i + "].";
                for (FormAmount amount : FormAmounts.of(businesses.get(i))) {
                    if (!List.of("3J", "3M", "3N").contains(amount.line())) {
                        lines.putIfAbsent(at + amount.line(), cents(amount.amount()));
                    }
                }
            }
        }
        var schedule8 = tax.schedule8();
        if (schedule8 != null) {
            for (FormAmount amount : FormAmounts.of(schedule8)) {
                if (amount.line().startsWith("Part 4 line ")) {
                    lines.put(amount.form().name() + "." + amount.line(), cents(amount.amount()));
                }
            }
        }
        for (String line : List.of("1", "10", "11", "12")) {
            lines.putIfAbsent(PersonalTaxModel.SCHEDULE_8_PART_4 + line, "0.00");
        }
        for (String line : List.of(
                "T1.13499",
                "T1.13500",
                "T1.13699",
                "T1.13700",
                "T1.13899",
                "T1.13900",
                T2125Model.LINE_27,
                "T1.22200",
                PersonalTaxModel.SELF_EMPLOYED_CONTRIBUTIONS,
                "T1.31000",
                "ON428.58280")) {
            lines.putIfAbsent(line, "0.00");
        }
        return lines;
    }

    /**
     * The separate return of rights or things' Schedule 1 and ON428 credit lines (the response's rightsOrThingsCredits
     * and rightsOrThingsProvincial), under the model's names ({@link RightsOrThingsModel#lines}); none without one.
     */
    private static Map<String, String> separateReturnLines(PersonalTax tax) {
        var lines = new LinkedHashMap<String, String>();
        var credits = tax.rightsOrThingsCredits();
        if (credits == null) {
            return lines;
        }
        var found = new LinkedHashMap<String, Money>();
        for (FormAmount amount : FormAmounts.of(credits)) {
            found.putIfAbsent("T1." + amount.line(), amount.amount());
        }
        var provincial = tax.rightsOrThingsProvincial();
        if (provincial != null) {
            for (FormAmount amount : FormAmounts.of(provincial)) {
                if (amount.form() == Form.ON428) {
                    found.putIfAbsent("ON428." + amount.line(), amount.amount());
                }
            }
        }
        String p = RightsOrThingsModel.SEPARATE;
        for (String line : List.of(
                "T1.30000",
                "T1.30100",
                "T1.31260",
                "T1.31270",
                "T1.31300",
                "T1.31400",
                "T1.31600",
                "T1.31800",
                "T1.32300",
                "T1.32400",
                "T1.33200",
                "T1.33500",
                "ON428.58040",
                "ON428.58080",
                "ON428.58330",
                "ON428.58360",
                "ON428.58440",
                "ON428.58480",
                "ON428.58560",
                "ON428.58769",
                "ON428.58800")) {
            lines.put(p + line, cents(found.getOrDefault(line, Money.ZERO)));
        }
        lines.put(p + "T1.30300 to 30500", sumOf(found, "T1.30300", "T1.30400", "T1.30425", "T1.30450", "T1.30500"));
        lines.put(p + "T1.30800, 31000 and 31200", sumOf(found, "T1.30800", "T1.31000", "T1.31200"));
        lines.put(p + "ON428.58120 to 58185", sumOf(found, "ON428.58120", "ON428.58160", "ON428.58185"));
        lines.put(p + "ON428.58240, 58280 and 58300", sumOf(found, "ON428.58240", "ON428.58280", "ON428.58300"));
        lines.put(p + "T1.25000", nilOrCents(tax.rightsOrThingsOtherPaymentsDeduction()));
        lines.put(p + "T1.25600.f", nilOrCents(tax.rightsOrThingsTreatyExemptDeduction()));
        lines.put(p + "T1.25600.h", nilOrCents(tax.rightsOrThingsUsSocialSecurityDeduction()));
        return lines;
    }

    private static String sumOf(Map<String, Money> found, String... lines) {
        Money total = Money.ZERO;
        for (String line : lines) {
            total = total.plus(found.getOrDefault(line, Money.ZERO));
        }
        return cents(total);
    }

    /** The Federal Worksheet's lines for line 45200, by their names in the response ({@code WORKSHEET} 1 or 0). */
    private static Map<String, String> line45200Worksheet(PersonalTax tax) {
        var lines = new LinkedHashMap<String, String>();
        var w = tax.line45200Worksheet();
        String prefix = MedicalExpenseSupplementModel.WORKSHEET + ".";
        lines.put(MedicalExpenseSupplementModel.WORKSHEET, w == null ? "0.00" : "1.00");
        if (w == null) {
            return lines;
        }
        var you = w.you();
        column(
                lines,
                prefix + "you.",
                you.netIncome(),
                you.deductionsAddedBack(),
                you.incomeWithAddBacks(),
                you.incomeTakenOut(),
                you.adjustedIncome());
        var spouse = w.spouse();
        if (spouse != null) {
            column(
                    lines,
                    prefix + "spouse.",
                    spouse.netIncome(),
                    spouse.deductionsAddedBack(),
                    spouse.incomeWithAddBacks(),
                    spouse.incomeTakenOut(),
                    spouse.adjustedIncome());
        }
        lines.put(prefix + "adjustedFamilyNetIncome", worksheetCents(w.adjustedFamilyNetIncome()));
        lines.put(prefix + "incomeThreshold", worksheetCents(w.incomeThreshold()));
        lines.put(prefix + "incomeOverThreshold", worksheetCents(w.incomeOverThreshold()));
        lines.put(prefix + "disabilitySupportsDeduction", worksheetCents(w.disabilitySupportsDeduction()));
        lines.put(prefix + "medicalExpenses", worksheetCents(w.medicalExpenses()));
        lines.put(prefix + "expenses", worksheetCents(w.expenses()));
        lines.put(
                prefix + "rate",
                w.rate().value().setScale(2, java.math.RoundingMode.UNNECESSARY).toPlainString());
        lines.put(prefix + "expensesAtRate", worksheetCents(w.expensesAtRate()));
        lines.put(prefix + "lesserOfMaximum", worksheetCents(w.lesserOfMaximum()));
        lines.put(prefix + "reduction", worksheetCents(w.reduction()));
        lines.put(prefix + "supplement", worksheetCents(w.supplement()));
        lines.put(prefix + "incomeFromSources", worksheetCents(w.incomeFromSources()));
        return lines;
    }

    /** A column of the worksheet's lines 1 to 5. */
    private static void column(
            Map<String, String> lines,
            String at,
            Money netIncome,
            Money deductionsAddedBack,
            Money incomeWithAddBacks,
            Money incomeTakenOut,
            Money adjustedIncome) {
        lines.put(at + "netIncome", worksheetCents(netIncome));
        lines.put(at + "deductionsAddedBack", worksheetCents(deductionsAddedBack));
        lines.put(at + "incomeWithAddBacks", worksheetCents(incomeWithAddBacks));
        lines.put(at + "incomeTakenOut", worksheetCents(incomeTakenOut));
        lines.put(at + "adjustedIncome", worksheetCents(adjustedIncome));
    }

    /** A worksheet line at the cent, whatever scale the response's amount carries (a dollar amount's included). */
    private static String worksheetCents(Money amount) {
        return amount.amount().setScale(2, java.math.RoundingMode.UNNECESSARY).toPlainString();
    }

    /**
     * The loss year with its preceding years, each person's in the household's order: the loss year's lines (as
     * {@link #compare(PersonalTaxCase)} gives them), and each reassessed year's under {@code PRECEDING.<year>.}
     * ({@code totalTaxBefore}, {@code totalTaxAfter}, {@code taxChange}, the gifts claimed, and with a separate return
     * of rights or things {@code rightsOrThingsTaxBefore} and {@code rightsOrThingsTaxAfter}); {@link #REFUSED} alone where refused. The law change goes as the request's {@code
     * lawChanges}, a single rate with no lower tier. The net capital loss balances go as the case has them, each at its
     * loss year's rate; T1A's lines are the loss year's, at its rate, as both have them. The
     * model chooses nothing, so every person's T1A is given, both kinds.
     */
    public static List<Map<String, String>> compare(LossCarryBackModel.Case c) {
        var lawChanges = lawChanges(c.lawChange());
        var preceding =
                c.precedingYears().stream().map(PersonalTaxEngine::request).toList();
        var lossYear = request(c.lossYear());
        var request = lossYear
                .withPeople(lossYear.getPeople().stream()
                        .map(p -> p.withLossCarryback(p.findLossCarryback().orElse(NIL_CARRYBACK)))
                        .toList())
                .toBuilder()
                .lawChanges(lawChanges)
                .precedingYears(preceding)
                .build();
        int people = c.lossYear().people().size();
        PersonalTaxResponse response;
        try {
            response = CALCULATOR.get().calculate(NORMALIZER.get().normalize(request));
        } catch (InvalidRequestException refused) {
            return java.util.Collections.nCopies(people, Map.of(REFUSED, refusals(refused)));
        }
        var all = new java.util.ArrayList<Map<String, String>>();
        for (PersonId id : List.of(ID, SPOUSE).subList(0, people)) {
            var lines = personLines(response, id, c.lossYear().year());
            for (var made : Objects.requireNonNull(response.people().get(id)).elections()) {
                var amount = made.amount();
                if (made.election().equals(GIFTS_CARRIED_BACK_ELECTION) && amount != null) {
                    lines.put(CHOSEN_GIFTS_CLAIMED_IN_YEAR_BEFORE, cents(amount));
                }
            }
            for (var py : response.precedingYears()) {
                var r = py.people().get(id);
                if (r != null) {
                    String prefix = "PRECEDING." + py.year().getValue() + ".";
                    lines.put(prefix + "totalTaxBefore", cents(r.totalTaxBefore()));
                    lines.put(prefix + "totalTaxAfter", cents(r.totalTaxAfter()));
                    lines.put(prefix + "taxChange", cents(r.taxChange()));
                    putIfGiven(lines, prefix + "rightsOrThingsTaxBefore", r.rightsOrThingsTaxBefore());
                    putIfGiven(lines, prefix + "rightsOrThingsTaxAfter", r.rightsOrThingsTaxAfter());
                    lines.put(prefix + "giftsClaimedBefore", cents(r.giftsClaimedBefore()));
                    lines.put(prefix + "giftsClaimedAfter", cents(r.giftsClaimedAfter()));
                }
            }
            all.add(lines);
        }
        return all;
    }

    private static void putIfGiven(Map<String, String> lines, String field, @Nullable Money amount) {
        if (amount != null) {
            lines.put(field, cents(amount));
        }
    }

    /** A stress case's inclusion rate from its year as the request's {@code lawChanges}. */
    private static LawChanges lawChanges(LossCarryBackModel.@Nullable InclusionChange change) {
        return change == null
                ? LawChanges.NONE
                : LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(change.from()))
                                .rate(Rate.of(change.rate()))
                                .lowerRateUpTo(money(change.lowerRateUpTo()))
                                .lowerRate(change.lowerRate() == null ? null : Rate.of(change.lowerRate()))
                                .build())
                        .build();
    }

    /** The case's balances, a loss year each at its rate, as the request has them. */
    private static Map<Year, Money> netCapitalLosses(PersonalTaxCase c) {
        var balances = new java.util.TreeMap<Year, Money>();
        c.netCapitalLosses().forEach((year, balance) -> balances.put(Year.of(year), money(balance)));
        return balances;
    }

    /** The case's non-capital losses, a balance a loss year. */
    private static Map<Year, Money> nonCapitalLosses(PersonalTaxCase c) {
        var balances = new java.util.TreeMap<Year, Money>();
        c.nonCapitalLosses().forEach((year, balance) -> balances.put(Year.of(year), money(balance)));
        return balances;
    }

    /** T1A's lines, given: nil where the case draws none. */
    private static final T1ALossCarryback NIL_CARRYBACK = T1ALossCarryback.of(
            List.of(Money.ZERO, Money.ZERO, Money.ZERO), List.of(Money.ZERO, Money.ZERO, Money.ZERO));

    /** A year's household as its request: one person's or a couple's. */
    public static PersonalTaxRequest request(LossCarryBackModel.Household h) {
        var couple = h.couple();
        return couple == null ? request(h.people().getFirst()) : request(couple);
    }

    public static PersonalTaxRequest request(PersonalTaxCase c) {
        PersonId defaultChildId = defaultChildCareTarget(
                c.childAge(),
                c.childInfirm() || c.childDisabled(),
                c.secondChildAge(),
                c.secondChildInfirm() || c.secondChildDisabled(),
                c.adultDependantIncome());
        return PersonalTaxRequest.builder()
                .year(Year.of(c.year()))
                .lawChanges(lawChanges(c.inclusionChange()))
                .inflationRate(Rate.of(c.inflation()))
                .prices(prices(c))
                .wages(wages(c))
                .couple(false)
                .people(List.of(taxpayer(c, ID, defaultChildId)))
                .dependants(singleDependants(c))
                .donations(money(c.donations()))
                .donationsCarriedForward(yearMap(c.donationsCarriedForward()))
                .build();
    }

    private static Map<Year, Money> yearMap(Map<Integer, BigDecimal> byYear) {
        var out = new LinkedHashMap<Year, Money>();
        byYear.forEach((y, a) -> out.put(Year.of(y), money(a)));
        return out;
    }

    /** The rates of the projected years with their own, over the plan's: none, the inflation rate alone. */
    private static @Nullable InflationIndexRequest prices(PersonalTaxCase c) {
        if (c.inflationByYear().isEmpty()) {
            return null;
        }
        var rates = new LinkedHashMap<Year, Rate>();
        c.inflationByYear().forEach((year, rate) -> rates.put(Year.of(year), Rate.of(rate)));
        return InflationIndexRequest.builder()
                .base(Year.of(2026))
                .rate(Rate.of(c.inflation()))
                .rates(rates)
                .build();
    }

    /** Wage growth rates when divergent from prices; null when wages track prices. */
    private static @Nullable InflationIndexRequest wages(PersonalTaxCase c) {
        if (c.wageInflation() == null && c.wageInflationByYear().isEmpty()) {
            return null;
        }
        var rates = new LinkedHashMap<Year, Rate>();
        c.wageInflationByYear().forEach((year, rate) -> rates.put(Year.of(year), Rate.of(rate)));
        return InflationIndexRequest.builder()
                .base(Year.of(2026))
                .rate(Rate.of(c.wageInflation() != null ? c.wageInflation() : c.inflation()))
                .rates(rates)
                .build();
    }

    private static PersonalTaxRequest.Taxpayer taxpayer(
            PersonalTaxCase c, PersonId id, @Nullable PersonId defaultChildId) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .province(Province.ON)
                .age(c.ageLeftOut() ? null : c.age())
                .birthDate(c.birthDate())
                .employmentIncome(money(c.employmentIncome()))
                .employmentExpenses(money(c.employmentExpenses()))
                .unionDues(money(c.unionDues()))
                .commissionEmployeeExpenses(money(c.commissionEmployeeExpenses()))
                .disabilitySupportsDeduction(money(c.disabilitySupportsDeduction()))
                .movingExpenses(money(c.movingExpenses()))
                .fullTimeStudentOver13Weeks(c.fullTimeStudentOver13Weeks())
                .payDeductions(
                        c.payDeductionsWorked() || !c.t4Slips().isEmpty()
                                ? null
                                : PersonalTaxRequest.PayDeductions.builder()
                                        .baseCppContributions(money(c.baseCppContributions()))
                                        .enhancedCppContributions(money(c.enhancedCppContributions()))
                                        .eiPremiums(money(c.eiPremiums()))
                                        .build())
                .t4Slips(t4Slips(c))
                .eiExempt(c.eiExempt())
                .pensionableEarnings(c.pensionableEarnings() == null ? null : money(c.pensionableEarnings()))
                .pensionableMonths(c.pensionableMonths())
                .disabledMonths(c.disabledMonths())
                .cppElectedToStop(c.cppElectedToStop())
                .cppElectionRevoked(c.cppElectionRevoked())
                .cppRetirementPensionFirstPayment(c.cppRetirementPensionFirstPayment())
                .pensionPlanIncome(money(c.pensionIncome()))
                .rrifPayments(money(c.rrifPayments()))
                .interestAndInvestmentIncome(money(c.interest()))
                .foreignNonBusinessIncome(money(c.foreignIncome()))
                .foreignNonBusinessTaxPaid(money(c.foreignTaxPaid()))
                .foreignNonBusinessIncomeTaxDeducted(money(c.foreignTaxDeducted()))
                .foreignTaxCreditClaimed(
                        c.foreignTaxCreditClaimed() == null ? null : money(c.foreignTaxCreditClaimed()))
                .giftsClaimed(c.giftsClaim() == null ? null : money(c.giftsClaim()))
                .ownGifts(money(c.ownGifts()))
                .ownGiftsCarriedForward(yearMap(c.ownGiftsCarriedForward()))
                .giftsMadeByThem(money(c.giftsMadeByThem()))
                .giftsClaimedInYearBefore(
                        c.giftsClaimedInYearBefore() == null ? null : money(c.giftsClaimedInYearBefore()))
                .estateGifts(money(c.estateGifts()))
                .claimsSpouseAmount(c.claimsSpouseAmount())
                .claimsProvincialSpouseAmount(c.claimsProvincialSpouseAmount())
                .claimsDisabilityAmount(c.claimsDisabilityAmount())
                .medicalExpenses(taxpayerMedicalExpenses(c, id))
                .childCarePayments(childCarePayments(c, defaultChildId))
                .finalReturnClaims(separateReturnClaims(c.finalReturnClaims()))
                .rightsOrThingsReturn(rightsOrThingsReturn(c))
                .t5Slips(t5Slips(c))
                .t3Slips(t3Slips(c))
                .splitEligibleDividends(money(c.splitEligibleDividends()))
                .splitNonEligibleDividends(money(c.splitNonEligibleDividends()))
                .splitOtherIncome(money(c.splitOtherIncome()))
                .sharesGainOrLoss(money(c.capitalGains()))
                .giftedSecuritiesCapitalGains(money(c.giftedSecuritiesCapitalGains()))
                .rrspDeduction(money(c.rrspDeduction()))
                .fhsaDeduction(money(c.fhsaDeduction()))
                .carryingCharges(money(c.carryingCharges()))
                .foreignCarryingCharges(money(c.foreignCarryingCharges()))
                .shareholderLoanRepaid(money(c.shareholderLoanRepaid()))
                .rrspIncome(money(c.rrspIncome()))
                .fhsaOtherIncome(money(c.fhsaOtherIncome()))
                .netFederalSupplements(money(c.netFederalSupplements()))
                .usSocialSecurityBenefits(money(c.usSocialSecurityBenefits()))
                .usSocialSecurityBenefitsSinceBefore1996(c.usSocialSecurityBenefitsSinceBefore1996())
                .usSocialSecurityStateTaxPaid(money(c.usSocialSecurityStateTaxPaid()))
                .usSocialSecurityBenefitsStateTaxed(money(c.usSocialSecurityBenefitsStateTaxed()))
                .oasPension(money(c.oasPension()))
                .cppBenefits(money(c.cppBenefits()))
                .cppDisabilityBenefits(money(c.cppDisabilityBenefits()))
                .otherIncome(money(c.otherIncome().add(c.splitOtherIncome())))
                .rentalIncome(money(c.rentalIncome()))
                .businesses(businesses(c))
                .nonCapitalLosses(nonCapitalLosses(c))
                .netCapitalLosses(netCapitalLosses(c))
                .nonCapitalLossesClaimed(c.nonCapitalLossesClaim() == null ? null : money(c.nonCapitalLossesClaim()))
                .netCapitalLossesClaimed(c.netCapitalLossesClaim() == null ? null : money(c.netCapitalLossesClaim()))
                .netCapitalLossForYearClaimed(
                        c.netCapitalLossForYearClaimed() == null ? null : money(c.netCapitalLossForYearClaimed()))
                .capitalLossesTransferred(money(c.capitalLossesTransferred()))
                .terminalLossTransferred(money(c.terminalLossTransferred()))
                .rentalTerminalLossTransferred(money(c.rentalTerminalLossTransferred()))
                .pre1986CapitalLossBalance(money(c.pre1986CapitalLossBalance()))
                .minimumTaxCarriedForward(minimumTaxCarriedIn(c))
                .minimumTaxCarryoverClaimed(
                        money(PersonalTaxModel.claimOf(c.minimumTaxCarryoverClaim(), c.minimumTaxCarryover())))
                .lossCarryback(lossCarryback(c))
                .disability(c.disability())
                .diesNextYear(c.diesNextYear())
                .weeksSupportingPersonUnavailable(c.weeksSupportingPersonUnavailable())
                // A final return: a day of death in the year, before the balance-due day moves (s. 248(1)).
                .dateOfDeath(c.dateOfDeath())
                .employmentIncomeOwedAtDeath(money(c.employmentOwedAtDeath()))
                .basicAdvancedWorkersBenefit(money(c.basicAdvancedWorkersBenefit()))
                .advancedWorkersBenefitDisabilitySupplement(money(c.advancedWorkersBenefitDisabilitySupplement()))
                .incomeTaxDeducted(money(c.incomeTaxDeducted()))
                .cppOverpayment(c.t4Slips().isEmpty() ? money(c.cppOverpayment()) : Money.ZERO)
                .eiOverpayment(c.t4Slips().isEmpty() ? money(c.eiOverpayment()) : Money.ZERO)
                .instalmentsPaid(money(c.instalmentsPaid()))
                .instalmentBasesLastYear(instalmentBases(c.instalmentBasesLastYear()))
                .instalmentBasesYearBefore(instalmentBases(c.instalmentBasesYearBefore()))
                .netTaxOwingLastYear(money(c.netTaxOwingLastYear()))
                .netTaxOwingYearBefore(money(c.netTaxOwingYearBefore()))
                .selfEmployedContributionsLastYear(money(c.selfEmployedContributionsLastYear()))
                .selfEmployedContributionsYearBefore(money(c.selfEmployedContributionsYearBefore()))
                .splitPensionDeductionLastYear(money(c.splitPensionDeductionLastYear()))
                .adoptions(
                        c.adoptionExpenses().signum() > 0
                                ? List.of(PersonalTaxRequest.Adoption.builder()
                                        .eligibleAdoptionExpenses(money(c.adoptionExpenses()))
                                        .reimbursements(money(c.adoptionReimbursements()))
                                        .build())
                                : List.of())
                .homeBuyersAmount(money(c.homeBuyersAmount()))
                .eligibleTuitionFees(money(c.tuitionFees()))
                .tuitionCarriedForward(money(c.tuitionCarriedForward()))
                .provincialTuitionCarriedForward(money(c.ontarioTuitionCarriedForward()))
                .tuitionDesignated(money(c.tuitionDesignated()))
                .tuitionTransfersFromChildren(
                        c.tuitionFromChild().signum() > 0 ? List.of(money(c.tuitionFromChild())) : List.of())
                .build();
    }

    /** Each T2125, named by its place among the person's. */
    private static List<PersonalTaxRequest.T2125> businesses(PersonalTaxCase c) {
        var out = new java.util.ArrayList<PersonalTaxRequest.T2125>();
        for (int i = 0; i < c.businesses().size(); i++) {
            var b = c.businesses().get(i);
            out.add(PersonalTaxRequest.T2125
                    .builder()
                    .name("Business " + (i + 1))
                    .type(PersonalTaxRequest.T2125.Type.valueOf(b.type().name()))
                    .grossSales(money(b.grossSales()))
                    .salesTaxAndAdjustments(money(b.salesTaxAndAdjustments()))
                    .quickMethodTaxCollected(money(b.quickMethodTaxCollected()))
                    .quickMethodTaxRemitted(money(b.quickMethodTaxRemitted()))
                    .reservesDeductedLastYear(money(b.reservesDeductedLastYear()))
                    .otherIncome(money(b.otherIncome()))
                    .openingInventory(money(b.openingInventory()))
                    .purchases(money(b.purchases()))
                    .directWageCosts(money(b.directWageCosts()))
                    .subcontracts(money(b.subcontracts()))
                    .otherCosts(money(b.otherCosts()))
                    .closingInventory(money(b.closingInventory()))
                    .advertising(money(b.advertising()))
                    .mealsAndEntertainment(money(b.mealsAndEntertainment()))
                    .longHaulTruckDriverMeals(money(b.longHaulTruckDriverMeals()))
                    .badDebts(money(b.badDebts()))
                    .insurance(money(b.insurance()))
                    .interestAndBankCharges(money(b.interestAndBankCharges()))
                    .businessTaxesLicencesAndMemberships(money(b.businessTaxesLicencesAndMemberships()))
                    .officeExpenses(money(b.officeExpenses()))
                    .officeStationeryAndSupplies(money(b.officeStationeryAndSupplies()))
                    .professionalFees(money(b.professionalFees()))
                    .managementAndAdministrationFees(money(b.managementAndAdministrationFees()))
                    .rent(money(b.rent()))
                    .repairsAndMaintenance(money(b.repairsAndMaintenance()))
                    .salariesWagesAndBenefits(money(b.salariesWagesAndBenefits()))
                    .propertyTaxes(money(b.propertyTaxes()))
                    .travelExpenses(money(b.travelExpenses()))
                    .utilities(money(b.utilities()))
                    .fuelCosts(money(b.fuelCosts()))
                    .deliveryFreightAndExpress(money(b.deliveryFreightAndExpress()))
                    .motorVehicleExpenses(money(b.motorVehicleExpenses()))
                    .capitalCostAllowance(money(b.capitalCostAllowance()))
                    .otherExpenses(money(b.otherExpenses()))
                    .workSpaceInHomeExpenses(money(b.workSpaceInHomeExpenses()))
                    .workSpaceInHomeCapitalCostAllowance(money(b.workSpaceInHomeCapitalCostAllowance()))
                    .workSpaceInHomeCarriedForward(money(b.workSpaceInHomeCarriedForward()))
                    .build());
        }
        return out;
    }

    private static @Nullable PersonId defaultChildCareTarget(
            @Nullable Integer childAge,
            boolean childInfirmOrDisabled,
            @Nullable Integer secondChildAge,
            boolean secondChildInfirmOrDisabled,
            @Nullable BigDecimal adultIncome) {
        var target = PersonalTaxCase.childCareTarget(
                childAge, childInfirmOrDisabled, secondChildAge, secondChildInfirmOrDisabled, adultIncome != null);
        return target == null ? null : childTargetId(target);
    }

    private static List<PersonalTaxRequest.MedicalExpense> taxpayerMedicalExpenses(PersonalTaxCase c, PersonId selfId) {
        var list = new java.util.ArrayList<PersonalTaxRequest.MedicalExpense>();
        if (c.medicalExpenses().signum() > 0) {
            list.add(PersonalTaxRequest.MedicalExpense.builder()
                    .payerId(selfId)
                    .amount(money(c.medicalExpenses()))
                    .build());
        }
        for (var e : c.ownMedicalExpenses()) {
            list.add(medicalExpense(e));
        }
        return list;
    }

    private static List<PersonalTaxRequest.MedicalExpense> medicalExpenses(
            List<PersonalTaxCase.MedicalExpense> entries) {
        return entries.stream().map(PersonalTaxEngine::medicalExpense).toList();
    }

    private static PersonalTaxRequest.MedicalExpense medicalExpense(PersonalTaxCase.MedicalExpense e) {
        return PersonalTaxRequest.MedicalExpense.builder()
                .payerId(Objects.requireNonNullElse(claimantId(e.payer()), ELSEWHERE_ID))
                .amount(money(e.amount()))
                .kind(MedicalExpenseKind.valueOf(e.kind().name()))
                .careOrSupervision(money(e.careOrSupervision()))
                .build();
    }

    private static List<PersonalTaxRequest.ChildCarePayment> childCarePayments(
            PersonalTaxCase c, @Nullable PersonId defaultChildId) {
        if (!c.childCarePayments().isEmpty()) {
            return c.childCarePayments().stream()
                    .map(cp -> PersonalTaxRequest.ChildCarePayment.builder()
                            .dependantId(childTargetId(cp.target()))
                            .amount(money(cp.amount()))
                            .build())
                    .toList();
        }
        if (c.childCareExpenses().signum() > 0 && defaultChildId != null) {
            return List.of(PersonalTaxRequest.ChildCarePayment.builder()
                    .dependantId(defaultChildId)
                    .amount(money(c.childCareExpenses()))
                    .build());
        }
        return List.of();
    }

    private static PersonId childTargetId(PersonalTaxCase.@Nullable ChildTarget target) {
        if (target == null) {
            return UNKNOWN_DEPENDANT_ID;
        }
        return switch (target) {
            case FIRST_CHILD -> FIRST_CHILD_ID;
            case SECOND_CHILD -> SECOND_CHILD_ID;
            case FIRST_ADULT -> FIRST_ADULT_ID;
            case SECOND_ADULT -> SECOND_ADULT_ID;
            case UNKNOWN -> UNKNOWN_DEPENDANT_ID;
        };
    }

    private static @Nullable PersonId claimantId(PersonalTaxCase.@Nullable Claimant claimant) {
        if (claimant == null || claimant == PersonalTaxCase.Claimant.NOBODY) {
            return null;
        }
        return switch (claimant) {
            case FIRST -> ID;
            case SECOND -> SPOUSE;
            case ELSEWHERE -> ELSEWHERE_ID;
            case NOBODY -> null;
        };
    }

    /** A line the response leaves out where nil, at the cent. */
    private static String nilOrCents(@Nullable Money amount) {
        return cents(amount == null ? Money.ZERO : amount);
    }

    private static InstalmentBases instalmentBases(PersonalTaxCase.InstalmentBases bases) {
        return InstalmentBases.builder()
                .partI(money(bases.partI()))
                .partI2(money(bases.partI2()))
                .partX5(money(bases.partX5()))
                .provincial(money(bases.provincial()))
                .build();
    }

    private static PersonalTaxRequest.@Nullable RightsOrThingsReturn rightsOrThingsReturn(PersonalTaxCase c) {
        if (c.electsRightsOrThings() == null
                && c.rightsOrThingsClaims() == null
                && c.rightsOrThingsClaimsSpouseAmount() == null
                && c.rightsOrThingsClaimsProvincialSpouseAmount() == null) {
            return null;
        }
        boolean elected = c.electsRightsOrThings() == null || c.electsRightsOrThings();
        return PersonalTaxRequest.RightsOrThingsReturn.builder()
                .elected(elected)
                .claimsSpouseAmount(c.rightsOrThingsClaimsSpouseAmount())
                .claimsProvincialSpouseAmount(c.rightsOrThingsClaimsProvincialSpouseAmount())
                .claims(separateReturnClaims(c.rightsOrThingsClaims()))
                .build();
    }

    private static PersonalTaxRequest.@Nullable SeparateReturnClaims separateReturnClaims(
            PersonalTaxCase.@Nullable SeparateReturnClaims s) {
        if (s == null) {
            return null;
        }
        return PersonalTaxRequest.SeparateReturnClaims.builder()
                .disabilityAmount(nullableMoney(s.disabilityAmount()))
                .disabilityAmountTransferredFromDependant(nullableMoney(s.disabilityAmountTransferredFromDependant()))
                .allowableMedicalExpenses(nullableMoney(s.allowableMedicalExpenses()))
                .canadaEmploymentAmount(nullableMoney(s.canadaEmploymentAmount()))
                .tuitionAmount(nullableMoney(s.tuitionAmount()))
                .tuitionTransferredFromChild(nullableMoney(s.tuitionTransferredFromChild()))
                .homeBuyersAmount(nullableMoney(s.homeBuyersAmount()))
                .adoptionExpenses(nullableMoney(s.adoptionExpenses()))
                .pensionAmount(nullableMoney(s.pensionAmount()))
                .cppEiAmounts(nullableMoney(s.cppEiAmounts()))
                .giftsClaimed(nullableMoney(s.giftsClaimed()))
                .otherPaymentsDeduction(nullableMoney(s.otherPaymentsDeduction()))
                .treatyExemptDeduction(nullableMoney(s.treatyExemptDeduction()))
                .usSocialSecurityDeduction(nullableMoney(s.usSocialSecurityDeduction()))
                .provincialDisabilityAmount(nullableMoney(s.ontarioDisabilityAmount()))
                .provincialDisabilityAmountTransferredFromDependant(nullableMoney(s.ontarioDependantDisabilityAmount()))
                .provincialAllowableMedicalExpenses(nullableMoney(s.ontarioMedicalExpenses()))
                .provincialTuitionAmount(nullableMoney(s.ontarioTuitionAmount()))
                .provincialAdoptionExpenses(nullableMoney(s.ontarioAdoptionExpenses()))
                .provincialPensionAmount(nullableMoney(s.ontarioPensionAmount()))
                .provincialCppEiAmounts(nullableMoney(s.ontarioCppEiAmounts()))
                .build();
    }

    private static @Nullable Money nullableMoney(@Nullable BigDecimal amount) {
        return amount == null ? null : money(amount);
    }

    private static PersonalTaxRequest.Dependant.@Nullable Claims dependantClaims(
            PersonalTaxCase.@Nullable DependantClaims c) {
        if (c == null) {
            return null;
        }
        return PersonalTaxRequest.Dependant.Claims.builder()
                .eligibleDependantClaimantId(claimantId(c.eligibleDependantClaimant()))
                .caregiverClaimantId(claimantId(c.caregiverClaimant()))
                .disabilityClaimantId(claimantId(c.disabilityClaimant()))
                .rightsOrThingsEligibleDependantClaimantId(claimantId(c.rightsOrThingsEligibleDependantClaimant()))
                .provincialEligibleDependantClaimantId(claimantId(c.provincialEligibleDependantClaimant()))
                .rightsOrThingsProvincialEligibleDependantClaimantId(
                        claimantId(c.rightsOrThingsProvincialEligibleDependantClaimant()))
                .build();
    }

    private static void applyClaimsIds(
            PersonalTaxRequest.Dependant.DependantBuilder b, PersonalTaxCase.@Nullable DependantClaims c) {
        if (c == null) {
            return;
        }
        if (!c.claimantIds().isEmpty()) {
            b.claimantIds(c.claimantIds().stream()
                    .map(PersonalTaxEngine::claimantId)
                    .filter(Objects::nonNull)
                    .toList());
        }
        if (c.eligibleDependantClaimantIds() != null) {
            // The request names those of the claimants who may not.
            var may = c.eligibleDependantClaimantIds().stream()
                    .map(PersonalTaxEngine::claimantId)
                    .filter(Objects::nonNull)
                    .toList();
            b.notEligibleDependantClaimantIds(b.build().getClaimantIds().stream()
                    .filter(id -> !may.contains(id))
                    .toList());
        }
        b.claims(dependantClaims(c));
    }

    private static List<PersonalTaxRequest.Dependant> singleDependants(PersonalTaxCase c) {
        var list = new java.util.ArrayList<PersonalTaxRequest.Dependant>();
        if (c.childAge() != null) {
            var b = PersonalTaxRequest.Dependant.builder()
                    .id(FIRST_CHILD_ID)
                    .age(c.childAge())
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.effectiveChildRelationship().name()))
                    .netIncome(money(c.childNetIncome()))
                    .infirm(c.childInfirm())
                    .disabilityTaxCredit(c.childDisabled())
                    .medicalExpenses(medicalExpenses(c.firstChildMedicalExpenses()))
                    .claimantIds(List.of(ID));
            applyClaimsIds(b, c.firstChildClaims());
            list.add(b.build());
        }
        if (c.secondChildAge() != null) {
            var b = PersonalTaxRequest.Dependant.builder()
                    .id(SECOND_CHILD_ID)
                    .age(c.secondChildAge())
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.effectiveSecondChildRelationship().name()))
                    .netIncome(money(c.secondChildNetIncome()))
                    .infirm(c.secondChildInfirm())
                    .disabilityTaxCredit(c.secondChildDisabled())
                    .medicalExpenses(medicalExpenses(c.secondChildMedicalExpenses()))
                    .claimantIds(List.of(ID));
            applyClaimsIds(b, c.secondChildClaims());
            list.add(b.build());
        }
        if (c.adultDependantIncome() != null) {
            var b = PersonalTaxRequest.Dependant.builder()
                    .id(FIRST_ADULT_ID)
                    .age(c.adultDependantAge())
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.effectiveAdultRelationship().name()))
                    .netIncome(money(c.adultDependantIncome()))
                    .infirm(c.effectiveAdultInfirm())
                    .disabilityTaxCredit(c.adultDependantDisabled())
                    .medicalExpenses(medicalExpenses(c.firstAdultMedicalExpenses()))
                    .claimantIds(List.of(ID));
            applyClaimsIds(b, c.firstAdultClaims());
            list.add(b.build());
        }
        if (c.secondAdultDependantIncome() != null) {
            int age = c.secondAdultDependantAgeAtYearEnd() == null ? 80 : c.secondAdultDependantAgeAtYearEnd();
            var b = PersonalTaxRequest.Dependant.builder()
                    .id(SECOND_ADULT_ID)
                    .age(age)
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.effectiveSecondAdultRelationship().name()))
                    .netIncome(money(c.secondAdultDependantIncome()))
                    .infirm(c.effectiveSecondAdultInfirm())
                    .disabilityTaxCredit(c.secondAdultDependantDisabled())
                    .medicalExpenses(medicalExpenses(c.secondAdultMedicalExpenses()))
                    .claimantIds(List.of(ID));
            applyClaimsIds(b, c.secondAdultClaims());
            list.add(b.build());
        }
        return list;
    }

    /** The couple's dependants (children and parents), matching {@code PersonalTaxModel.dependantSlots} order. */
    private static List<PersonalTaxRequest.Dependant> coupleDependants(CoupleCase c) {
        var list = new java.util.ArrayList<PersonalTaxRequest.Dependant>();
        if (c.childAge() != null) {
            var child = PersonalTaxRequest.Dependant.builder()
                    .id(FIRST_CHILD_ID)
                    .age(c.childAge())
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.first().effectiveChildRelationship().name()))
                    .netIncome(money(c.first().childNetIncome()))
                    .infirm(c.childInfirm())
                    .disabilityTaxCredit(c.first().childDisabled())
                    .medicalExpenses(medicalExpenses(c.first().firstChildMedicalExpenses()));
            Boolean toFirst = c.childToFirst();
            var claimantIds = new java.util.ArrayList<PersonId>();
            if (toFirst == null || toFirst) {
                claimantIds.add(ID);
            }
            if (toFirst == null || !toFirst) {
                claimantIds.add(SPOUSE);
            }
            child.claimantIds(List.copyOf(claimantIds));
            Boolean firstEligible = c.first().childEligibleIndividual();
            if (firstEligible != null) {
                child.eligibleIndividualId(firstEligible ? ID : SPOUSE);
            }
            applyClaimsIds(child, c.first().firstChildClaims());
            list.add(child.build());
        }
        if (c.first().secondChildAge() != null) {
            var second = PersonalTaxRequest.Dependant.builder()
                    .id(SECOND_CHILD_ID)
                    .age(c.first().secondChildAge())
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.first().effectiveSecondChildRelationship().name()))
                    .netIncome(money(c.first().secondChildNetIncome()))
                    .infirm(c.first().secondChildInfirm())
                    .disabilityTaxCredit(c.first().secondChildDisabled())
                    .medicalExpenses(medicalExpenses(c.first().secondChildMedicalExpenses()));
            Boolean secondToFirst = c.secondChildToFirst();
            var claimantIds = new java.util.ArrayList<PersonId>();
            if (secondToFirst == null || secondToFirst) {
                claimantIds.add(ID);
            }
            if (secondToFirst == null || !secondToFirst) {
                claimantIds.add(SPOUSE);
            }
            second.claimantIds(List.copyOf(claimantIds));
            applyClaimsIds(second, c.first().secondChildClaims());
            list.add(second.build());
        }
        if (c.parentIncome() != null) {
            var p1 = PersonalTaxRequest.Dependant.builder()
                    .id(FIRST_ADULT_ID)
                    .age(c.first().adultDependantAge())
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.first().effectiveAdultRelationship().name()))
                    .infirm(c.first().effectiveAdultInfirm())
                    .disabilityTaxCredit(c.parentDisabled())
                    .netIncome(money(c.parentIncome()))
                    .medicalExpenses(medicalExpenses(c.first().firstAdultMedicalExpenses()))
                    .claimantIds(List.of(ID));
            applyClaimsIds(p1, c.first().firstAdultClaims());
            list.add(p1.build());
        }
        if (c.secondParentIncome() != null) {
            int age = c.first().secondAdultDependantAgeAtYearEnd() == null
                    ? 80
                    : c.first().secondAdultDependantAgeAtYearEnd();
            var p2 = PersonalTaxRequest.Dependant.builder()
                    .id(SECOND_ADULT_ID)
                    .age(age)
                    .type(PersonalTaxRequest.Dependant.Type.valueOf(
                            c.first().effectiveSecondAdultRelationship().name()))
                    .infirm(c.first().effectiveSecondAdultInfirm())
                    .disabilityTaxCredit(c.secondParentDisabled())
                    .netIncome(money(c.secondParentIncome()))
                    .medicalExpenses(medicalExpenses(c.first().secondAdultMedicalExpenses()))
                    .claimantIds(List.of(ID));
            applyClaimsIds(p2, c.first().secondAdultClaims());
            list.add(p2.build());
        }
        return list;
    }

    private static List<PersonalTaxRequest.T4Slip> t4Slips(PersonalTaxCase c) {
        return c.t4Slips().stream()
                .map(s -> PersonalTaxRequest.T4Slip.builder()
                        .pensionableEarnings(money(s.pensionableEarnings()))
                        .insurableEarnings(money(s.insurableEarnings()))
                        .cpp(money(s.cpp()))
                        .secondAdditionalCpp(money(s.secondAdditionalCpp()))
                        .eiPremiums(money(s.eiPremiums()))
                        .build())
                .toList();
    }

    private static List<T5Slip> t5Slips(PersonalTaxCase c) {
        var slips = new java.util.ArrayList<T5Slip>();
        boolean hasRegular =
                c.eligibleDividends().signum() > 0 || c.nonEligibleDividends().signum() > 0;
        boolean hasSplit = c.splitEligibleDividends().signum() > 0
                || c.splitNonEligibleDividends().signum() > 0;
        if (hasRegular || (!hasSplit && c.t5Slips().isEmpty() && c.t3Slips().isEmpty())) {
            slips.add(T5Slip.builder()
                    .payerId(PayerId.of("payer"))
                    .eligibleDividends(money(c.eligibleDividends()))
                    .nonEligibleDividends(money(c.nonEligibleDividends()))
                    .build());
        }
        if (hasSplit) {
            slips.add(T5Slip.builder()
                    .payerId(PayerId.of("split-payer"))
                    .eligibleDividends(money(c.splitEligibleDividends()))
                    .nonEligibleDividends(money(c.splitNonEligibleDividends()))
                    .build());
        }
        for (int i = 0; i < c.t5Slips().size(); i++) {
            var s = c.t5Slips().get(i);
            slips.add(T5Slip.builder()
                    .payerId(PayerId.of("t5-" + i))
                    .interest(money(s.interest()))
                    .foreignIncome(money(s.foreignIncome()))
                    .foreignTaxPaid(money(s.foreignTaxPaid()))
                    .capitalGainsDividends(money(s.capitalGainsDividends()))
                    .eligibleDividends(money(s.eligibleDividends()))
                    .nonEligibleDividends(money(s.nonEligibleDividends()))
                    .build());
        }
        return slips;
    }

    private static List<T3Slip> t3Slips(PersonalTaxCase c) {
        var slips = new java.util.ArrayList<T3Slip>();
        for (int i = 0; i < c.t3Slips().size(); i++) {
            var s = c.t3Slips().get(i);
            slips.add(T3Slip.builder()
                    .payerId(PayerId.of("t3-" + i))
                    .capitalGains(money(s.capitalGains()))
                    .foreignNonBusinessIncome(money(s.foreignNonBusinessIncome()))
                    .foreignNonBusinessIncomeTaxPaid(money(s.foreignNonBusinessIncomeTaxPaid()))
                    .otherIncome(money(s.otherIncome()))
                    .qualifyingPensionIncome(money(s.qualifyingPensionIncome()))
                    .eligibleDividends(money(s.eligibleDividends()))
                    .nonEligibleDividends(money(s.nonEligibleDividends()))
                    .build());
        }
        return slips;
    }

    private static Money money(BigDecimal amount) {
        return Money.of(amount);
    }

    private static String cents(@Nullable Money amount) {
        return amount == null ? "absent" : amount.amount().toPlainString();
    }
}
