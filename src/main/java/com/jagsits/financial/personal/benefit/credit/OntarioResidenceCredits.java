package com.jagsits.financial.personal.benefit.credit;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.credit.OntarioTrilliumBenefit.EnergyAndPropertyTaxCredit;
import com.jagsits.financial.personal.benefit.credit.OntarioTrilliumBenefit.NorthernEnergyCredit;
import com.jagsits.financial.personal.benefit.credit.ProvincialSalesTaxCredit.BenefitCredits;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Payments;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.PaidTo;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.ProvincialBenefit;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.util.function.SingletonSupplier;

/**
 * The Ontario trillium benefit's energy and property tax credit (Taxation Act, 2007 ss. 103.9 to 103.11) and Northern
 * Ontario energy credit (s. 103.12) for a benefit year, month by month, each to the one of the couple who has it.
 *
 * <p>The couple is the one at the base year's end, for each of the 12 months (s. 103.6(2), (3)); the occupancy cost the
 * person's own payments and a partner's for the base year's months they were qualified relations (s. 98(4)). A
 * dependant counts under 18, or under 18 at the base year's end (s. 103.5(2), (3)). One who dies after the base year
 * with a qualified relation keeps the credits as if they hadn't (s. 103.14). Each month's credit is held as twelve
 * times itself, the year's formula, and divided by 12 only for a payment.
 */
final class OntarioResidenceCredits implements BenefitCredits {

    private final SalesTaxCreditsRequest request;
    private final OntarioSalesTaxCreditTables tables;
    private final SingletonSupplier<Money> seniorsIncomeThreshold;
    /**
     * Who the province designates for its sales tax credit, which the credits follow where nothing else decides.
     */
    private final boolean salesTaxCreditToSpouse;

    private final LocalDate baseYearEnd;

    private final TablesUsed seniorsTables;

    OntarioResidenceCredits(
            SalesTaxCreditsRequest request,
            OntarioSalesTaxCreditTables tables,
            SingletonSupplier<Money> seniorsIncomeThreshold,
            boolean salesTaxCreditToSpouse,
            TablesUsed seniorsTables) {
        this.request = request;
        this.tables = tables;
        this.seniorsIncomeThreshold = seniorsIncomeThreshold;
        this.salesTaxCreditToSpouse = salesTaxCreditToSpouse;
        this.seniorsTables = seniorsTables;
        this.baseYearEnd = request.getBenefitYear().startYear().atDay(1);
    }

    @Override
    public Map<PaidTo, WorkingMoney> forMonth(YearMonth month) {
        var credits = new EnumMap<PaidTo, WorkingMoney>(PaidTo.class);
        var northernPayee = northernPayee(month);
        northernPayee.ifPresent(who -> credits.merge(who, northern(who, month), WorkingMoney::plus));
        energyAndPropertyPayee(month, northernPayee.orElse(null))
                .ifPresent(who -> credits.merge(who, energyAndProperty(who, month), WorkingMoney::plus));
        return credits;
    }

    @Override
    public ProvincialBenefit benefit(
            YearMonth month, Money paid, Money paidToSpouse, @Nullable LocalDate paymentDate, TablesUsed tablesUsed) {
        var northernPayee = northernPayee(month);
        var energyPayee = energyAndPropertyPayee(month, northernPayee.orElse(null));
        boolean senior = energyPayee.filter(this::isSenior).isPresent();
        return OntarioTrilliumBenefit.builder()
                .energyAndPropertyTaxCredit(energyPayee
                        .map(who -> EnergyAndPropertyTaxCredit.builder()
                                .paidTo(who)
                                .annual(cents(energyAndProperty(who, month)))
                                .build())
                        .orElse(null))
                .northernEnergyCredit(northernPayee
                        .map(who -> NorthernEnergyCredit.builder()
                                .paidTo(who)
                                .annual(cents(northern(who, month)))
                                .build())
                        .orElse(null))
                .paid(paid)
                .paidToSpouse(paidToSpouse)
                .paymentDate(paymentDate)
                .tables(senior ? tablesUsed.plus(seniorsTables) : tablesUsed)
                .build();
    }

    /**
     * Who of the couple at the base year's end receives the energy and property tax credit for the month, if anyone
     * may: under s. 103.13(2), an individual whose OTB for the month includes a Northern Ontario energy credit — and
     * not their qualified relation — receives the OEPTC for the month (subject to s. 103.11(2), which restricts OEPTC
     * to the senior when only one spouse is a senior, so if only the non-senior receives NOEC neither receives OEPTC).
     * Otherwise s. 103.13(1) (senior homeowners' grant), s. 103.11(2) (sole senior), or the couple's election/OSTC
     * payee decides.
     */
    private Optional<PaidTo> energyAndPropertyPayee(YearMonth month, @Nullable PaidTo northernPayee) {
        if (northernPayee != null
                && northern(northernPayee, month).isPositive()
                && relationAtYearEnd(PaidTo.INDIVIDUAL).isPresent()) {
            boolean oneSenior = isSenior(PaidTo.INDIVIDUAL) != isSenior(PaidTo.SPOUSE);
            if (oneSenior && !isSenior(northernPayee)) {
                return Optional.empty();
            }
            return Optional.of(northernPayee);
        }
        return payee(month, true, this::isEligibleForEnergyAndProperty);
    }

    /**
     * Who receives the Northern Ontario energy credit for the month, if anyone may: resolved before OEPTC so s.
     * 103.13(2) directs OEPTC to the NOEC recipient.
     */
    private Optional<PaidTo> northernPayee(YearMonth month) {
        return payee(month, false, this::isEligibleForNorthern);
    }

    /**
     * Of a couple, one receives each credit (s. 103.7, ITA s. 122.5(5), where both are eligible): the one who received
     * the senior homeowners' grant for the base year, and not the other (s. 103.13(1)); else the senior when only one
     * is (s. 103.11(2)); else the one the request says applies; else the one the province designates for its sales tax
     * credit. Where the designation is the Minister's and the one designated isn't eligible, the other may have it,
     * s. 122.5(5) applying only where both are; where s. 103.11(2) or 103.13(1) names the one, no one else may.
     */
    private Optional<PaidTo> payee(YearMonth month, boolean onlyTheSenior, BiPredicate<PaidTo, YearMonth> eligible) {
        if (relationAtYearEnd(PaidTo.INDIVIDUAL).isEmpty()) {
            return Optional.of(PaidTo.INDIVIDUAL).filter(who -> eligible.test(who, month));
        }
        boolean individualGrant = receivedGrant(PaidTo.INDIVIDUAL);
        boolean individualSenior = isSenior(PaidTo.INDIVIDUAL);
        PaidTo designated;
        boolean named;
        if (individualGrant != receivedGrant(PaidTo.SPOUSE)) {
            designated = individualGrant ? PaidTo.INDIVIDUAL : PaidTo.SPOUSE;
            named = true;
        } else if (individualSenior != isSenior(PaidTo.SPOUSE)) {
            designated = individualSenior ? PaidTo.INDIVIDUAL : PaidTo.SPOUSE;
            named = onlyTheSenior;
        } else {
            designated = request.findSpouseClaimsResidenceCredits().orElse(salesTaxCreditToSpouse)
                    ? PaidTo.SPOUSE
                    : PaidTo.INDIVIDUAL;
            named = false;
        }
        if (eligible.test(designated, month)) {
            return Optional.of(designated);
        }
        PaidTo other = otherOf(designated);
        return named || !eligible.test(other, month) ? Optional.empty() : Optional.of(other);
    }

    /**
     * s. 103.9(2) (and s. 103.10(2)), every return taken as filed: resident in Ontario at the month's beginning, an
     * eligible individual with 19 read as 18 (s. 103.9(2) para. 2), alive (or s. 103.14's), and on the base year's last
     * day resident in Ontario (the base year's province, and not a non-resident of Canada) with a principal residence
     * there (para. 4).
     */
    private boolean isEligibleForEnergyAndProperty(PaidTo who, YearMonth month) {
        var person = person(who);
        LocalDate beginning = month.atDay(1);
        boolean adult =
                person.getBirthDate().plusYears(tables.getResidenceCreditAge()).isBefore(beginning);
        boolean marriedOrParent = person.findMarriedOrParentSince()
                .filter(since -> since.isBefore(beginning))
                .isPresent();
        boolean alive = person.isAliveAt(beginning) || continues(who, month);
        boolean atYearEnd = person.getBaseYearProvince() == Province.ON
                && person.isResidentAt(baseYearEnd)
                && occupancy(who).filter(o -> o.residence().isHeldAtYearEnd()).isPresent();
        return person.getProvince() == Province.ON
                && alive
                && person.isResidentAt(beginning)
                && (adult || marriedOrParent)
                && atYearEnd;
    }

    /**
     * s. 103.12(2): eligible as for the energy and property tax credit, resident in Northern Ontario at the month's
     * beginning with the principal residence there, for which rent, property tax, a reserve's energy or a long-term
     * care home's accommodation was paid for the base year.
     */
    private boolean isEligibleForNorthern(PaidTo who, YearMonth month) {
        var occupancy = occupancy(who);
        return isEligibleForEnergyAndProperty(who, month)
                && occupancy
                        .filter(o -> o.ontario().isNorthernAtTheBeginningOf(month))
                        .isPresent()
                && occupancy.filter(o -> isPaidForANorthernResidence(who, o)).isPresent();
    }

    /**
     * s. 103.12(2) para. 5: the individual or their qualified relation (the year-end one, s. 103.6(2)) paid rent or
     * property tax their occupancy cost includes (a student residence being excluded premises, s. 103.12(4)), a
     * reserve's energy or a long-term care home's accommodation: a former partner's payments count in the cost, not
     * here.
     */
    private boolean isPaidForANorthernResidence(PaidTo who, Occupancy occupancy) {
        var relation = relationAtYearEnd(who).isPresent() ? partnersIncluded(who) : Payments.NONE;
        return ownPayments(who).plus(relation).isAnyPaid()
                || occupancy.ontario().getLongTermCare().isPositive()
                || occupancy.ontario().getReserveEnergyCosts().isPositive();
    }

    /**
     * s. 103.14(1)(a), (2): died after the base year and before the month, with a qualified relation at its beginning
     * but for the death (s. 103.6(1): cohabiting, the other alive and resident).
     */
    private boolean continues(PaidTo who, YearMonth month) {
        var person = person(who);
        return person.findDied().filter(died -> !died.isBefore(baseYearEnd)).isPresent()
                && !person.isAliveAt(month.atDay(1))
                && qualifiedRelation(who, month).isPresent();
    }

    /**
     * ss. 103.9(3), (4), 103.10(3) to (6): the month's energy and property tax credit, if any, as twelve times itself
     * (the year's formula), divided only for a payment.
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.9(3)", name = "Energy and property tax credit")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.10(3)", name = "Energy and property tax credit, senior")
    private WorkingMoney energyAndProperty(PaidTo who, YearMonth month) {
        var occupancy = occupancy(who).orElseThrow();
        var household = household(who, month);
        var r = tables.getResidenceAmounts();
        WorkingMoney payments = occupancyPayments(who);
        WorkingMoney cost = payments.plus(studentResidence(who).toWorking());
        WorkingMoney energy = energyComponent(occupancy, payments);
        boolean senior = isSenior(who);
        WorkingMoney propertyTax = senior
                ? propertyTaxComponent(cost, r.getSeniorPropertyTax(), r.getSeniorPropertyTaxBase())
                : propertyTaxComponent(cost, r.getPropertyTax(), r.getPropertyTaxBase());
        WorkingMoney excess = senior ? seniorExcess(household) : excess(household);
        WorkingMoney annual = energy.plus(propertyTax)
                .minus(excess.times(tables.getEnergyAndPropertyRate()))
                .atLeastZero();
        if (senior && occupancy.ontario().isSeniorHomeownersGrantForBaseYear()) {
            annual = annual.minus(grantReduction(annual, energy, occupancy, cost))
                    .atLeastZero();
        }
        return annual;
    }

    /**
     * s. 103.10(6): S + T − U, if positive: S the year's credit over its energy component, T the grant for the year
     * after the base year, U the occupancy cost.
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.10(6)", name = "Reduction in tax credit")
    private static WorkingMoney grantReduction(
            WorkingMoney annual, WorkingMoney energy, Occupancy occupancy, WorkingMoney cost) {
        return annual.minus(energy)
                .atLeastZero()
                .plus(occupancy.ontario().getSeniorHomeownersGrant().toWorking())
                .minus(cost)
                .atLeastZero();
    }

    /**
     * s. 98(2) to (4) paras. 1 and 3, read by s. 103.4(3) with a qualified relation for a qualifying spouse, which s.
     * 103.6(1) makes month by month: the property tax and a fifth of the rent the person paid, and their partner paid
     * for the base year's months they were qualified relations (all of it in every month, none in none, else what was
     * paid for those months), and a former partner's for theirs. s. 103.6(2), (3) deem the year-end relation only for
     * the benefit year's months, not the base year's.
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "98(2)", name = "Occupancy cost")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "98(4)",
            name = "Occupancy cost, if not spouse or partner for entire year")
    private WorkingMoney occupancyPayments(PaidTo who) {
        var former = person(who)
                .findResidence()
                .flatMap(Residence::findFormerPartner)
                .orElse(Payments.NONE);
        var paid = ownPayments(who).plus(partnersIncluded(who)).plus(former);
        return paid.getPropertyTax().toWorking().plus(paid.getRent().toWorking().times(tables.getRentShare()));
    }

    private Payments ownPayments(PaidTo who) {
        return person(who).findResidence().map(Residence::getPayments).orElse(Payments.NONE);
    }

    /**
     * What of the request's other person's payments s. 98(3), (4) para. 2 put in the person's occupancy cost: all
     * where they were qualified relations at the beginning of every month of the base year, none where of none, else
     * what was paid for those months (validated given where they paid any).
     */
    private Payments partnersIncluded(PaidTo who) {
        int months = request.baseYearMonthsRelated();
        var residence = other(who).flatMap(Person::findResidence);
        if (residence.isEmpty() || months == 0) {
            return Payments.NONE;
        }
        if (months == 12) {
            return residence.get().getPayments();
        }
        return residence.get().findPaidWhileRelated().orElse(Payments.NONE);
    }

    /**
     * s. 103.9(3) F: the lesser of its amount and the occupancy cost less a student residence's, a reserve's energy and
     * a share of a long-term care home's accommodation.
     */
    private WorkingMoney energyComponent(Occupancy occupancy, WorkingMoney payments) {
        var ontario = occupancy.ontario();
        return tables.getResidenceAmounts()
                .getEnergy()
                .toWorking()
                .min(payments.plus(ontario.getReserveEnergyCosts().toWorking())
                        .plus(ontario.getLongTermCare().toWorking().times(tables.getLongTermCareShare())));
    }

    /**
     * s. 98(2), (3) para. 5: the prescribed amount where the person lived in a student residence, or their partner did
     * while they were qualified relations (a designated principal residence being either's, s. 98(1)): once, O. Reg.
     * 37/09 s. 2(4) prescribing it "for a taxation year", not for each of s. 98(4)'s periods.
     */
    private Money studentResidence(PaidTo who) {
        boolean own = ontarioPart(person(who)).isStudentResidence();
        boolean partner = request.baseYearMonthsRelated() > 0
                && other(who).map(o -> ontarioPart(o).isStudentResidence()).orElse(false);
        return own || partner ? tables.getStudentResidenceCost() : Money.ZERO;
    }

    private static OntarioResidence ontarioPart(Person person) {
        return person.findResidence()
                .map(OntarioResidenceCredits::occupancy)
                .map(Occupancy::ontario)
                .orElseGet(() -> OntarioResidence.builder().build());
    }

    /**
     * s. 103.9(3) G, 103.10(3) M: the least of (a) its amount, (b) the occupancy cost and (c) its base (or the
     * occupancy cost, if less) and a share of the occupancy cost.
     */
    private WorkingMoney propertyTaxComponent(WorkingMoney cost, Money amount, Money base) {
        return amount.toWorking()
                .min(cost)
                .min(base.toWorking().min(cost).plus(cost.times(tables.getPropertyTaxShare())));
    }

    /**
     * s. 103.9(3) H − J, or (4)'s for a shared-custody parent whose dependants are all shared and who has no qualified
     * relation: the average of H on each threshold, less its own; as written, it can be negative.
     */
    private WorkingMoney excess(Household household) {
        var r = tables.getResidenceAmounts();
        if (household.sharedOnly()) {
            return averageOver(household.income(), r.getSingleThreshold().toWorking(), r.getFamilyThreshold())
                    .minus(r.getSharedThreshold().toWorking());
        }
        return over(household.income(), household.family() ? r.getFamilyThreshold() : r.getSingleThreshold())
                .toWorking();
    }

    /**
     * s. 103.10(3) N − P, or (4)'s, read as s. 103.10(5) says where the family threshold is under the seniors' income
     * threshold: that threshold for the family's, and (4)'s P the average of the single one and it.
     */
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "103.10(5)",
            name = "Energy and property tax credit, seniors' income threshold")
    private WorkingMoney seniorExcess(Household household) {
        var r = tables.getResidenceAmounts();
        Money family = r.getSeniorFamilyThreshold();
        WorkingMoney shared = r.getSeniorSharedThreshold().toWorking();
        if (household.family() && family.isLessThan(seniorsIncomeThreshold.obtain())) {
            family = seniorsIncomeThreshold.obtain();
            shared = r.getSeniorSingleThreshold().plus(family).toWorking().dividedBy(2);
        }
        if (household.sharedOnly()) {
            return averageOver(household.income(), r.getSeniorSingleThreshold().toWorking(), family)
                    .minus(shared);
        }
        return over(household.income(), household.family() ? family : r.getSeniorSingleThreshold())
                .toWorking();
    }

    private static WorkingMoney averageOver(Money income, WorkingMoney single, Money family) {
        WorkingMoney own = income.toWorking();
        return single.max(own).plus(family.toWorking().max(own)).dividedBy(2);
    }

    private static Money over(Money income, Money threshold) {
        return income.minus(threshold).atLeastZero();
    }

    /**
     * s. 103.12(3): a single person's amount, a family's, or for a shared-custody parent of only shared dependants
     * without a qualified relation half of each (its parts unfloored, a formula of its own); the month's, if any, as
     * twelve times itself.
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.12(3)", name = "Northern Ontario energy credit amount")
    private WorkingMoney northern(PaidTo who, YearMonth month) {
        var household = household(who, month);
        var r = tables.getResidenceAmounts();
        WorkingMoney single = northernAmount(household.income(), r.getNorthernSingle(), r.getNorthernSingleThreshold());
        WorkingMoney family = northernAmount(household.income(), r.getNorthernFamily(), r.getNorthernFamilyThreshold());
        WorkingMoney annual =
                household.sharedOnly() ? single.plus(family).dividedBy(2) : household.family() ? family : single;
        return annual.atLeastZero();
    }

    private WorkingMoney northernAmount(Money income, Money amount, Money threshold) {
        return amount.toWorking().minus(over(income, threshold).toWorking().times(tables.getNorthernRate()));
    }

    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * The household the person's credit for the month is worked out on: their qualified relation at the base year's
     * end, and the dependants then living with them, born before the month and under 18 at the base year's end or
     * after; not one that died in or before the base year (s. 103.5(2)(b), ITA s. 122.5(2)(a)), one that died after it
     * counted as if alive (s. 103.14).
     */
    private Household household(PaidTo who, YearMonth month) {
        var person = person(who);
        var relation = relationAtYearEnd(who);
        LocalDate beginning = month.atDay(1);
        LocalDate lastDay = baseYearEnd.minusDays(1);
        List<Child> dependants =
                person.childrenLivingWith(relation.orElse(null), other(who).orElse(null), month).stream()
                        .filter(child -> child.getBirthDate().isBefore(beginning)
                                && child.getBirthDate()
                                        .plusYears(tables.getResidenceCreditAge())
                                        .isAfter(lastDay)
                                && child.findDied()
                                        .filter(died -> died.isBefore(baseYearEnd))
                                        .isEmpty())
                        .toList();
        return Household.builder()
                .family(relation.isPresent() || !dependants.isEmpty())
                .sharedOnly(relation.isEmpty()
                        && !dependants.isEmpty()
                        && dependants.stream().allMatch(child -> child.isSharedIn(month)))
                .income(person.getAdjustedIncome()
                        .plus(relation.map(Person::getAdjustedIncome).orElse(Money.ZERO)))
                .build();
    }

    /**
     * The residence the person's credits read: theirs with their qualified relation's payments at the base year's end
     * (s. 98(3)), or the relation's alone where they have none.
     */
    private Optional<Occupancy> occupancy(PaidTo who) {
        var own = person(who).findResidence().map(OntarioResidenceCredits::occupancy);
        var theirs = relationAtYearEnd(who).flatMap(Person::findResidence).map(OntarioResidenceCredits::occupancy);
        if (own.isEmpty()) {
            // The relation's care home accommodation was for them, not this person (s. 103.9(3) F (b)(iii)).
            return theirs.map(o -> o.toBuilder()
                    .ontario(o.ontario().withLongTermCare(Money.ZERO))
                    .build());
        }
        return Optional.of(theirs.map(own.get()::with).orElse(own.get()));
    }

    /**
     * A residence with its Ontario facts, none where it has no provincial part (validated to be Ontario's where it has
     * one, ResidenceInProvince).
     */
    private static Occupancy occupancy(Residence residence) {
        return Occupancy.builder()
                .residence(residence)
                .ontario(residence
                        .findProvincial()
                        .filter(OntarioResidence.class::isInstance)
                        .map(OntarioResidence.class::cast)
                        .orElseGet(() -> OntarioResidence.builder().build()))
                .build();
    }

    /**
     * s. 103.6(2), (3): the other of the couple, if a qualified relation at the base year's end, for each month.
     */
    private Optional<Person> relationAtYearEnd(PaidTo who) {
        return other(who)
                .filter(other -> request.cohabitsAtTheBeginningOf(YearMonth.from(baseYearEnd))
                        && other.isAliveAt(baseYearEnd)
                        && other.isResidentAt(baseYearEnd));
    }

    /**
     * s. 103.6(1): the other of the couple, cohabiting, alive and resident at the month's beginning.
     */
    private Optional<Person> qualifiedRelation(PaidTo who, YearMonth month) {
        return other(who)
                .filter(other -> request.cohabitsAtTheBeginningOf(month)
                        && other.isAliveAt(month.atDay(1))
                        && other.isResidentAtTheBeginningOf(month));
    }

    private boolean receivedGrant(PaidTo who) {
        return person(who)
                .findResidence()
                .map(OntarioResidenceCredits::occupancy)
                .filter(o -> o.ontario().isSeniorHomeownersGrantForBaseYear())
                .isPresent();
    }

    /**
     * A senior (s. 103.4(1)) at the end of the base year.
     */
    private boolean isSenior(PaidTo who) {
        return !person(who).getBirthDate().plusYears(tables.getSeniorAge()).isAfter(baseYearEnd.minusDays(1));
    }

    private Person person(PaidTo who) {
        return who == PaidTo.INDIVIDUAL
                ? request.getIndividual()
                : request.findSpouse().orElseThrow(() -> new IllegalStateException("No spouse"));
    }

    private Optional<Person> other(PaidTo who) {
        return who == PaidTo.INDIVIDUAL ? request.findSpouse() : Optional.of(request.getIndividual());
    }

    private static PaidTo otherOf(PaidTo who) {
        return who == PaidTo.INDIVIDUAL ? PaidTo.SPOUSE : PaidTo.INDIVIDUAL;
    }

    @Builder(toBuilder = true)
    private record Occupancy(Residence residence, OntarioResidence ontario) {

        private Occupancy {
            requireNonNull(residence);
            requireNonNull(ontario);
        }

        /**
         * A couple's household at the base year's end: both of their reserve energy payments (F (b)(ii)), this one's
         * care home accommodation alone (F (b)(iii): paid "for accommodation for the individual"); held at the year's
         * end or a student residence if either's says so, a "designated principal residence" being the individual's,
         * their spouse's or both's (s. 98(1)); living in Northern Ontario and the senior homeowners' grant this one's
         * own, as s. 103.12(2) paras. 1 and 2 ask that "the individual" is resident there and s. 103.10(6), 103.13(1)
         * ask what the individual received.
         */
        Occupancy with(Occupancy other) {
            return toBuilder()
                    .residence(residence.toBuilder()
                            .heldAtYearEnd(residence.isHeldAtYearEnd()
                                    || other.residence().isHeldAtYearEnd())
                            .build())
                    .ontario(ontario.toBuilder()
                            .studentResidence(ontario.isStudentResidence()
                                    || other.ontario().isStudentResidence())
                            .reserveEnergyCosts(ontario.getReserveEnergyCosts()
                                    .plus(other.ontario().getReserveEnergyCosts()))
                            .build())
                    .build();
        }
    }

    /** @param sharedOnly a shared-custody parent of every dependant, without a qualified relation (s. 103.9(4)) */
    @Builder(toBuilder = true)
    private record Household(boolean family, boolean sharedOnly, Money income) {

        private Household {
            requireNonNull(income);
        }
    }
}
