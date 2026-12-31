package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.ChildOrGrandchild;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.ChildOrGrandchildTransfer;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.DepreciableClass;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.IncomeFrom;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.Property;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.SpouseTransfer;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each property is named once and passes as the law lets its kind: to a spouse only where there is one; to a child or
 * grandchild named in {@code childrenOrGrandchildren} (whose RRSP or RRIF paid to a financially dependent one under s.
 * 146(1.1) transfers only as s. 60(l) and s. 146(2)(b.4) allow); to a spouse trust only capital property (s. 70(6)(b))
 * or treated as the estate; to a successor only a RRIF, TFSA or FHSA (an FHSA only while the spouse is aged 18 to 71 at
 * year-end: s. 146.6(1), (13)(b), (16)(a)(i)); a spouse's transfer only from an RRSP, RRIF or FHSA paid to them (s.
 * 60(l), 146.6(7)), not to an RRSP above the RRSP age limit (s. 146(2)(b.4)) or to an FHSA outside ages 18 to 71 (s.
 * 146.6(1), (16)(a)(i)); the s. 70(6.2) election and vesting only on capital property passing to the spouse or a spouse
 * trust. A residence gives its years owned (s.
 * 40(2)(b)'s C), none before 1982, and the years designated among them, each on one residence only (s. 54 "principal
 * residence" (c)(ii)); an RRSP, RRIF, TFSA or FHSA is the deceased's alone, with no cost base; only a RRIF has a minimum
 * amount and amounts received in the year. Depreciable property gives its capital cost and its class, the id of one of
 * depreciableClasses, each class named once and with property in it (Class 10.1, 14.1 and 54 aren't covered: s.
 * 13(2), 20(16.1)(a), 70(5.1), 13(7)(i)), a business's naming its business; a rental building costing the deceased
 * $50,000 or more is alone in its class (Reg. 1101(1ac)) and other property of its number, the rental's or one
 * business's, in one class (Reg. 1101(1)), and only a building has land, capital property among the properties.
 */
@Documented
@Constraint(validatedBy = PassesAsTheLawAllows.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PassesAsTheLawAllows {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<PassesAsTheLawAllows, PropertyAtDeathRequest> {

        private static final String ONLY_A_RESIDENCE = "must be empty: only a principal residence has one";
        /** s. 60(l)(ii)(B): term annuity up to 18 years minus whole age. */
        private static final int TERM_TO_18_AGE = 18;
        /** s. 146.6(1) "qualifying individual" (b), "maximum participation period" (b)(ii): FHSA holder age bounds. */
        private static final int FHSA_MIN_AGE = 18;

        private static final int FHSA_MAX_AGE = 71;

        private static final Rate MIN_INFLATION = Rate.of("-0.1");
        private static final Rate MAX_INFLATION = Rate.of("0.2");
        private static final Rate MIN_PATH_RATE = Rate.of("-1");
        /** A passenger vehicle's, a business's goodwill and a zero-emission passenger vehicle's: their own rules. */
        private static final Set<String> NOT_COVERED = Set.of("10.1", "14.1", "54");
        /** Reg. 1100(14)(a): rental property is a building used principally to earn rent. */
        private static final Rate HALF = Rate.of("0.5");

        private static final String NO_ROLLOVER =
                "only capital property passing to the spouse or a spouse trust rolls over (s. 70(6), (6.2))";

        private final PropertyAtDeathRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PropertyAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getProperties() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Year death = request.findYear().orElse(null);
            boolean dependencyReady = death != null && rules.supports(death) && validInflation(request);
            spouse(request, death, violations);
            children(request, death, violations);
            var properties = request.getProperties();
            Set<String> seenIds = new HashSet<>();
            for (int i = 0; i < properties.size(); i++) {
                var property = properties.get(i);
                if (property == null) {
                    continue;
                }
                String id = property.getId();
                if (id != null && !id.isBlank() && !seenIds.add(id)) {
                    violations.at("must be another property's: each property once", "properties", i, "id");
                }
                if (property.getType() == null || property.getPassesTo() == null) {
                    continue;
                }
                passes(request, property, death, dependencyReady, i, violations);
                describes(request, property, death, i, violations);
            }
            oneResidenceAYear(properties, death, violations);
            classes(request, violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private void passes(
                PropertyAtDeathRequest request,
                Property property,
                @Nullable Year death,
                boolean dependencyReady,
                int index,
                Violations violations) {
            var passesTo = property.getPassesTo();
            var type = property.getType();
            boolean toSpouseSide =
                    passesTo == PassesTo.SPOUSE || passesTo == PassesTo.SPOUSE_TRUST || passesTo == PassesTo.SUCCESSOR;
            if (toSpouseSide && request.findSpouse().isEmpty()) {
                violations.at("must be ESTATE: the request has no spouse", "properties", index, "passesTo");
            }
            if (passesTo == PassesTo.SUCCESSOR
                    && type != PropertyAtDeathCalculator.Type.RRIF
                    && type != PropertyAtDeathCalculator.Type.TFSA
                    && type != PropertyAtDeathCalculator.Type.FHSA) {
                violations.at(
                        "must not be SUCCESSOR: only a RRIF's, TFSA's or FHSA's is", "properties", index, "passesTo");
            }
            if (passesTo == PassesTo.SUCCESSOR && type == PropertyAtDeathCalculator.Type.FHSA) {
                if (request.findSpouse()
                        .filter(s -> !s.isResidentInCanadaImmediatelyBeforeDeath())
                        .isPresent()) {
                    violations.at(
                            "must not be SUCCESSOR: a non-resident spouse is not a qualifying individual and cannot"
                                    + " become an FHSA successor holder (s. 146.6(1), (13)(b))",
                            "properties",
                            index,
                            "passesTo");
                }
                if (spouseOutsideFhsaSuccessorAgeBounds(request, death)) {
                    violations.at(
                            "must not be SUCCESSOR: a spouse under " + FHSA_MIN_AGE + " at death or over "
                                    + FHSA_MAX_AGE + " at the end of the year cannot become an FHSA successor holder"
                                    + " (s. 146.6(1), (13)(b), (16)(a)(i))",
                            "properties",
                            index,
                            "passesTo");
                }
            }
            childReference(request, property, passesTo, index, violations);
            spouseTransfer(request, property, death, index, violations);
            childTransfer(request, property, death, dependencyReady, index, violations);
        }

        private static boolean spouseOutsideFhsaAgeBounds(PropertyAtDeathRequest request, @Nullable Year death) {
            return death != null
                    && request.findSpouse()
                            .flatMap(s -> s.ageIn(death))
                            .filter(age -> age < FHSA_MIN_AGE || age > FHSA_MAX_AGE)
                            .isPresent();
        }

        /**
         * ITA s. 146.6(1) "qualifying individual" + (13)(b) require the successor holder to be at least 18 immediately
         * after death, while s. 146.6(1) "maximum participation period" + (16)(a)(i) cap participation at the end of
         * the year turning 71.
         */
        private static boolean spouseOutsideFhsaSuccessorAgeBounds(
                PropertyAtDeathRequest request, @Nullable Year death) {
            var spouse = request.findSpouse().orElse(null);
            if (spouse == null || death == null) {
                return false;
            }
            boolean underMin = spouse.findBirthDate()
                    .map(b -> request.getDateOfDeath().isBefore(b.plusYears(FHSA_MIN_AGE)))
                    .orElseGet(() ->
                            spouse.findAge().filter(age -> age < FHSA_MIN_AGE).isPresent());
            boolean overMax =
                    spouse.ageIn(death).filter(age -> age > FHSA_MAX_AGE).isPresent();
            return underMin || overMax;
        }

        @SuppressWarnings("ConstantValue")
        private static void childReference(
                PropertyAtDeathRequest request,
                Property property,
                PassesTo passesTo,
                int index,
                Violations violations) {
            var childId = property.findChildOrGrandchildId();
            if (passesTo == PassesTo.CHILD_OR_GRANDCHILD) {
                if (childId.filter(id -> !id.isBlank()).isEmpty()) {
                    violations.at(
                            "must not be null: identify who in childrenOrGrandchildren it passes to",
                            "properties",
                            index,
                            "childOrGrandchildId");
                    return;
                }
                if (request.getChildrenOrGrandchildren() != null
                        && request.findChildOrGrandchild(childId.get()).isEmpty()) {
                    violations.at(
                            "must be the id of one of childrenOrGrandchildren",
                            "properties",
                            index,
                            "childOrGrandchildId");
                }
            } else if (childId.isPresent()) {
                violations.at(
                        "must be empty: only when passesTo is CHILD_OR_GRANDCHILD",
                        "properties",
                        index,
                        "childOrGrandchildId");
            }
        }

        private void spouseTransfer(
                PropertyAtDeathRequest request,
                Property property,
                @Nullable Year death,
                int index,
                Violations violations) {
            var transfer = property.findSpouseTransfersTo();
            if (transfer.isEmpty()) {
                return;
            }
            var passesTo = property.getPassesTo();
            var type = property.getType();
            if (passesTo != PassesTo.SPOUSE
                    || (type != PropertyAtDeathCalculator.Type.RRSP
                            && type != PropertyAtDeathCalculator.Type.RRIF
                            && type != PropertyAtDeathCalculator.Type.FHSA)) {
                violations.at(
                        "must be empty: only an RRSP, RRIF or FHSA paid to the spouse",
                        "properties",
                        index,
                        "spouseTransfersTo");
                return;
            }
            if (transfer.get() == SpouseTransfer.FHSA) {
                if (type != PropertyAtDeathCalculator.Type.FHSA) {
                    violations.at(
                            "must not be FHSA: only an FHSA may transfer to a spouse's FHSA",
                            "properties",
                            index,
                            "spouseTransfersTo");
                    return;
                }
                if (spouseOutsideFhsaAgeBounds(request, death)) {
                    violations.at(
                            "must not be FHSA: a spouse under " + FHSA_MIN_AGE + " or over " + FHSA_MAX_AGE
                                    + " at the end of the year cannot transfer to an FHSA (s. 146.6(1), (16)(a)(i))",
                            "properties",
                            index,
                            "spouseTransfersTo");
                }
                return;
            }
            if (transfer.get() == SpouseTransfer.RRSP
                    && death != null
                    && request.findSpouse()
                            .flatMap(s -> s.ageIn(death))
                            .filter(age -> age > rules.rrspAgeLimit())
                            .isPresent()) {
                violations
                        .parameter("ageLimit", rules.rrspAgeLimit())
                        .at(
                                "must not be RRSP: a spouse over {ageLimit}"
                                        + " at the end of the year cannot transfer to an RRSP (s. 146(2)(b.4))",
                                "properties",
                                index,
                                "spouseTransfersTo");
            }
        }

        @SuppressWarnings("ConstantValue")
        private void childTransfer(
                PropertyAtDeathRequest request,
                Property property,
                @Nullable Year death,
                boolean dependencyReady,
                int index,
                Violations violations) {
            var maybeTransfer = property.findChildOrGrandchildTransfersTo();
            if (maybeTransfer.isEmpty()) {
                return;
            }
            var passesTo = property.getPassesTo();
            var type = property.getType();
            if (passesTo != PassesTo.CHILD_OR_GRANDCHILD
                    || (type != PropertyAtDeathCalculator.Type.RRSP && type != PropertyAtDeathCalculator.Type.RRIF)) {
                violations.at(
                        "must be empty: only an RRSP or RRIF paid to a child or grandchild",
                        "properties",
                        index,
                        "childOrGrandchildTransfersTo");
                return;
            }
            if (request.getChildrenOrGrandchildren() == null) {
                return;
            }
            var maybeChild = property.findChildOrGrandchildId()
                    .filter(id -> !id.isBlank())
                    .flatMap(request::findChildOrGrandchild);
            if (maybeChild.isEmpty()) {
                return;
            }
            ChildOrGrandchild child = maybeChild.get();
            boolean infirm = child.isInfirm();
            if (death != null
                    && dependencyReady
                    && (child.findFinanciallyDependent().isPresent()
                            || (child.getPreviousYearIncome() != null
                                    && !child.getPreviousYearIncome().isNegative()))) {
                Money threshold = rules.financialDependencyThreshold(death, request.inflationIndex(), infirm);
                if (!child.financiallyDependentAgainst(threshold)) {
                    violations.at(
                            "must be empty: the child or grandchild is not financially dependent (s. 146(1.1))",
                            "properties",
                            index,
                            "childOrGrandchildTransfersTo");
                    return;
                }
            }
            ChildOrGrandchildTransfer transfer = maybeTransfer.get();
            var age = death == null ? child.findAge() : child.ageIn(death);
            if (!infirm) {
                if (transfer != ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY) {
                    violations.at(
                            "must be TERM_TO_18_ANNUITY: a non-infirm child or grandchild may only transfer to a"
                                    + " term-to-18 annuity (s. 60(l)(v)(B.1))",
                            "properties",
                            index,
                            "childOrGrandchildTransfersTo");
                    return;
                }
                if (age.filter(a -> a >= TERM_TO_18_AGE).isPresent()) {
                    violations.at(
                            "must be empty: a term-to-18 annuity requires the child or grandchild to be under "
                                    + TERM_TO_18_AGE + " (s. 60(l)(ii)(B))",
                            "properties",
                            index,
                            "childOrGrandchildTransfersTo");
                }
            } else {
                if (transfer == ChildOrGrandchildTransfer.RRSP
                        && age.filter(a -> a > rules.rrspAgeLimit()).isPresent()) {
                    violations
                            .parameter("ageLimit", rules.rrspAgeLimit())
                            .at(
                                    "must not be RRSP: a child or grandchild over {ageLimit}"
                                            + " at the end of the year cannot transfer to an RRSP (s. 146(2)(b.4))",
                                    "properties",
                                    index,
                                    "childOrGrandchildTransfersTo");
                    return;
                }
                if (transfer == ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY
                        && age.filter(a -> a >= TERM_TO_18_AGE).isPresent()) {
                    violations.at(
                            "must not be TERM_TO_18_ANNUITY: the child or grandchild must be under " + TERM_TO_18_AGE
                                    + " (s. 60(l)(ii)(B))",
                            "properties",
                            index,
                            "childOrGrandchildTransfersTo");
                }
            }
        }

        private static void spouse(PropertyAtDeathRequest request, @Nullable Year death, Violations violations) {
            if (request.findSpouse().isEmpty() || request.getDateOfDeath() == null) {
                return;
            }
            var spouse = request.findSpouse().get();
            var birthDate = spouse.findBirthDate();
            if (birthDate.isEmpty()) {
                return;
            }
            if (birthDate.get().isAfter(request.getDateOfDeath())) {
                violations.at("must not be after dateOfDeath", "spouse", "birthDate");
                return;
            }
            if (death != null
                    && spouse.findAge().isPresent()
                    && spouse.findAge().get()
                            != death.getValue() - birthDate.get().getYear()) {
                violations.at("must match birthDate in the year of death", "spouse", "age");
            }
        }

        @SuppressWarnings("ConstantValue")
        private static void children(PropertyAtDeathRequest request, @Nullable Year death, Violations violations) {
            var children = request.getChildrenOrGrandchildren();
            if (children == null) {
                return;
            }
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < children.size(); i++) {
                var child = children.get(i);
                if (child == null) {
                    continue;
                }
                String id = child.getId();
                if (id != null && !id.isBlank() && !seen.add(id)) {
                    violations.at(
                            "must be another child's or grandchild's: each id once",
                            "childrenOrGrandchildren",
                            i,
                            "id");
                }
                var birthDate = child.findBirthDate();
                if (birthDate.isPresent() && request.getDateOfDeath() != null) {
                    if (birthDate.get().isAfter(request.getDateOfDeath())) {
                        violations.at("must not be after dateOfDeath", "childrenOrGrandchildren", i, "birthDate");
                    } else if (death != null
                            && child.findAge().isPresent()
                            && child.findAge().get()
                                    != death.getValue() - birthDate.get().getYear()) {
                        violations.at("must match birthDate in the year of death", "childrenOrGrandchildren", i, "age");
                    }
                }
            }
        }

        @SuppressWarnings("ConstantValue")
        private boolean validInflation(PropertyAtDeathRequest request) {
            Rate inflation = request.getInflationRate();
            if (inflation == null || inflation.compareTo(MIN_INFLATION) < 0 || inflation.compareTo(MAX_INFLATION) > 0) {
                return false;
            }
            var prices = request.findPrices();
            if (prices.isEmpty()) {
                return true;
            }
            var p = prices.get();
            if (p.getBase() == null
                    || p.getRate() == null
                    || p.getRate().compareTo(MIN_INFLATION) < 0
                    || p.getRate().compareTo(MAX_INFLATION) > 0) {
                return false;
            }
            if (p.getRates() != null) {
                for (var entry : p.getRates().entrySet()) {
                    if (entry.getKey() == null
                            || entry.getValue() == null
                            || entry.getValue().compareTo(MIN_PATH_RATE) <= 0) {
                        return false;
                    }
                }
            }
            return true;
        }

        @SuppressWarnings("ConstantValue")
        private void describes(
                PropertyAtDeathRequest request,
                Property property,
                @Nullable Year death,
                int index,
                Violations violations) {
            if (property.getType() == PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE) {
                residence(property, death, index, violations);
            } else {
                if (property.findYearsOwned().isPresent()) {
                    violations.at(ONLY_A_RESIDENCE, "properties", index, "yearsOwned");
                }
                if (property.findDesignatedYears().isPresent()) {
                    violations.at(ONLY_A_RESIDENCE, "properties", index, "designatedYears");
                }
                if (property.findResidentInCanadaInAcquisitionYear().isPresent()) {
                    violations.at(ONLY_A_RESIDENCE, "properties", index, "residentInCanadaInAcquisitionYear");
                }
            }
            boolean rollsOver = property.getType().isCapitalProperty()
                    && (property.getPassesTo() == PassesTo.SPOUSE || property.getPassesTo() == PassesTo.SPOUSE_TRUST);
            if (!rollsOver && property.isSubsection70_5Elected()) {
                violations.at("must be false: " + NO_ROLLOVER, "properties", index, "subsection70_5Elected");
            }
            if (!rollsOver && !property.isVestedIndefeasibly()) {
                violations.at("must be true: " + NO_ROLLOVER, "properties", index, "vestedIndefeasibly");
            }
            depreciable(request, property, index, violations);
            if (property.getType() != PropertyAtDeathCalculator.Type.RRIF) {
                for (var field : new String[] {"minimumAmount", "receivedInTheYear"}) {
                    var amount = field.equals("minimumAmount")
                            ? property.getMinimumAmount()
                            : property.getReceivedInTheYear();
                    if (amount != null && amount.isPositive()) {
                        violations.at("must be 0: only a RRIF has one", "properties", index, field);
                    }
                }
            }
            if (!property.getType().isCapitalProperty()) {
                if (property.getAdjustedCostBase() != null
                        && property.getAdjustedCostBase().isPositive()) {
                    violations.at("must be 0: only capital property has one", "properties", index, "adjustedCostBase");
                }
                if (property.getDeceasedShare() != null
                        && !property.getDeceasedShare().equals(Rate.ONE)) {
                    violations.at("must be 1: the plan is the deceased's alone", "properties", index, "deceasedShare");
                }
            }
        }
        /** Depreciable property's class, capital cost, building and land; none of them on another kind's. */
        @SuppressWarnings("ConstantValue")
        private void depreciable(PropertyAtDeathRequest request, Property property, int index, Violations violations) {
            if (property.getType() == PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE
                    && property.findIncomeUseShare().isPresent()) {
                incomeUse(request, property, index, violations);
                return;
            }
            if (property.findIncomeUseShare().isPresent()) {
                violations.at(ONLY_A_RESIDENCE, "properties", index, "incomeUseShare");
            }
            if (property.findBuildingFairMarketValue().isPresent()) {
                violations.at(
                        "must be empty: only a residence with incomeUseShare",
                        "properties",
                        index,
                        "buildingFairMarketValue");
            }
            depreciableOnly(request, property, index, violations);
        }

        /**
         * A residence used partly to earn income: its building's class, capital cost (within its cost) and value (within
         * its value), as s. 13(7)(c) splits the building; no land named, its land being its own.
         */
        @SuppressWarnings("ConstantValue")
        private void incomeUse(PropertyAtDeathRequest request, Property property, int index, Violations violations) {
            var classId = property.findClassId();
            if (classId.isEmpty()) {
                violations.at(
                        "must not be null: its building's income share has a class", "properties", index, "classId");
            } else if (request.getDepreciableClasses() != null
                    && request.getDepreciableClasses().stream()
                            .noneMatch(c -> c != null && classId.get().equals(c.getId()))) {
                violations.at("must be the id of one of depreciableClasses", "properties", index, "classId");
            } else if (ownClass(request, property) && sharesItsClass(request, property)) {
                violations
                        .parameter("cost", "$" + rules.separateClassCost().inWholeDollars())
                        .at(
                                "must be a class of its own: a rental building costing {cost}"
                                        + " or more is (Reg. 1101(1ac))",
                                "properties",
                                index,
                                "classId");
            }
            var cost = property.findCapitalCost();
            if (cost.isEmpty()) {
                violations.at("must not be null: its building's", "properties", index, "capitalCost");
            } else if (property.getAdjustedCostBase() != null
                    && cost.get().isGreaterThan(property.getAdjustedCostBase())) {
                violations.at(
                        "must be at most adjustedCostBase: the building's part of it",
                        "properties",
                        index,
                        "capitalCost");
            }
            var buildingValue = property.findBuildingFairMarketValue();
            if (buildingValue.isEmpty()) {
                violations.at("must not be null: its building's", "properties", index, "buildingFairMarketValue");
            } else if (property.getFairMarketValue() != null
                    && buildingValue.get().isGreaterThan(property.getFairMarketValue())) {
                violations.at(
                        "must be at most fairMarketValue: part of it", "properties", index, "buildingFairMarketValue");
            }
            if (property.findSubjacentLandId().isPresent()) {
                violations.at("must be empty: a residence's land is its own", "properties", index, "subjacentLandId");
            }
            if (property.isBuilding()) {
                violations.at("must be false: a residence's building is its own", "properties", index, "building");
            }
            if (property.isSubjacentLandOwnedNotAtArmsLength()) {
                violations.at(
                        "must be false: a residence's land is disposed of with its building under s. 13(21.1)(a),"
                                + " so s. 13(21.1)(b) cannot apply",
                        "properties",
                        index,
                        "subjacentLandOwnedNotAtArmsLength");
            }
        }

        /** Depreciable property, or a residence's building's income share (s. 13(7)(c)). */
        private boolean inAClass(Property property) {
            return property.getType() == PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY
                    || (property.getType() == PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE
                            && property.findIncomeUseShare().isPresent());
        }

        @SuppressWarnings("ConstantValue")
        private void depreciableOnly(
                PropertyAtDeathRequest request, Property property, int index, Violations violations) {
            if (property.getType() != PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY) {
                for (var field : List.of("classId", "capitalCost", "subjacentLandId")) {
                    boolean given = switch (field) {
                        case "classId" -> property.findClassId().isPresent();
                        case "capitalCost" -> property.findCapitalCost().isPresent();
                        default -> property.findSubjacentLandId().isPresent();
                    };
                    if (given) {
                        violations.at("must be empty: only depreciable property has one", "properties", index, field);
                    }
                }
                if (property.isBuilding()) {
                    violations.at("must be false: only depreciable property is one", "properties", index, "building");
                }
                if (property.isSubjacentLandOwnedNotAtArmsLength()) {
                    violations.at(
                            "must be false: only a building's is",
                            "properties",
                            index,
                            "subjacentLandOwnedNotAtArmsLength");
                }
                if (property.getCapitalGainsWithinThreeYears() != null
                        && property.getCapitalGainsWithinThreeYears().isPositive()
                        && request.getProperties().stream()
                                .noneMatch(p -> p != null
                                        && p.findSubjacentLandId()
                                                .filter(property.getId()::equals)
                                                .isPresent())) {
                    violations.at(
                            "must be 0: only a building's land has them (s. 13(21.1)(a)(i)(B))",
                            "properties",
                            index,
                            "capitalGainsWithinThreeYears");
                }
                return;
            }
            if (property.findCapitalCost().isEmpty()) {
                violations.at("must not be null", "properties", index, "capitalCost");
            }
            if (property.getAdjustedCostBase() != null
                    && property.getAdjustedCostBase().isPositive()) {
                violations.at(
                        "must be 0: depreciable property's is its capital cost (s. 54 \"adjusted cost base\" (a))",
                        "properties",
                        index,
                        "adjustedCostBase");
            }
            var classId = property.findClassId();
            if (classId.isEmpty()) {
                violations.at("must not be null", "properties", index, "classId");
            } else if (request.getDepreciableClasses() != null
                    && request.getDepreciableClasses().stream()
                            .noneMatch(c -> c != null && classId.get().equals(c.getId()))) {
                violations.at("must be the id of one of depreciableClasses", "properties", index, "classId");
            } else if (ownClass(request, property) && sharesItsClass(request, property)) {
                violations
                        .parameter("cost", "$" + rules.separateClassCost().inWholeDollars())
                        .at(
                                "must be a class of its own: a rental building costing {cost}"
                                        + " or more is (Reg. 1101(1ac))",
                                "properties",
                                index,
                                "classId");
            }
            var land = property.findSubjacentLandId();
            if (property.isSubjacentLandOwnedNotAtArmsLength() && (land.isPresent() || !property.isBuilding())) {
                violations.at(
                        "must be false: only a building without subjacentLandId has it (s. 13(21.1)(b))",
                        "properties",
                        index,
                        "subjacentLandOwnedNotAtArmsLength");
            }
            if (property.getCapitalGainsWithinThreeYears() != null
                    && property.getCapitalGainsWithinThreeYears().isPositive()) {
                violations.at(
                        "must be 0: only a building's land has them (s. 13(21.1)(a)(i)(B))",
                        "properties",
                        index,
                        "capitalGainsWithinThreeYears");
            }
            if (land.isPresent() && !property.isBuilding()) {
                violations.at("must be empty: only a building has one", "properties", index, "subjacentLandId");
            } else if (land.isPresent()
                    && request.getProperties().stream()
                            .noneMatch(p -> p != null
                                    && land.get().equals(p.getId())
                                    && p.getType() == PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)) {
                violations.at(
                        "must name a CAPITAL_PROPERTY among the properties", "properties", index, "subjacentLandId");
            }
        }

        /**
         * A rental's building, so rental property, whose capital cost to the deceased is $50,000 or more (Reg.
         * 1101(1ac), 1100(14)(a)); a business's building is no rental property, nor a residence's used less than
         * principally to earn rent. A residence's capital cost is its income share's (s. 13(7)(c)).
         */
        @SuppressWarnings("ConstantValue")
        private boolean ownClass(PropertyAtDeathRequest request, Property property) {
            var incomeUse = property.findIncomeUseShare();
            boolean rentalBuilding =
                    incomeUse.isPresent() ? incomeUse.get().compareTo(HALF) > 0 : property.isBuilding();
            return rentalBuilding
                    && request.getDepreciableClasses() != null
                    && request.getDepreciableClasses().stream()
                            .anyMatch(c -> c != null
                                    && c.getIncomeFrom() == IncomeFrom.RENTAL
                                    && property.findClassId()
                                            .filter(c.getId()::equals)
                                            .isPresent())
                    && property.getDeceasedShare() != null
                    && property.findCapitalCost()
                            .filter(cost -> !cost.times(property.getDeceasedShare())
                                    .times(incomeUse.orElse(Rate.ONE))
                                    .isLessThan(rules.separateClassCost().toWorking()))
                            .isPresent();
        }

        @SuppressWarnings("ReferenceEquality") // another property than this one, even one equal to it
        private boolean sharesItsClass(PropertyAtDeathRequest request, Property property) {
            return request.getProperties().stream()
                    .anyMatch(p -> p != null
                            && p != property
                            && inAClass(p)
                            && p.findClassId().equals(property.findClassId()));
        }

        /**
         * Each class's id once, with property in it, and a class the calculator covers; one class of a number for the
         * rental and for each business (Reg. 1101(1)), but those each holding a rental building costing $50,000 or more
         * (Reg. 1101(1ac)).
         */
        @SuppressWarnings("ConstantValue")
        private void classes(PropertyAtDeathRequest request, Violations violations) {
            var classes = request.getDepreciableClasses();
            if (classes == null) {
                return;
            }
            Set<String> seen = new HashSet<>();
            Set<List<@Nullable Object>> pooled = new HashSet<>();
            for (int i = 0; i < classes.size(); i++) {
                var depreciableClass = classes.get(i);
                if (depreciableClass == null) {
                    continue;
                }
                String number = depreciableClass.getClassNumber();
                if (number != null && NOT_COVERED.contains(number)) {
                    violations.at(
                            "isn't covered: Class 10.1, 14.1 and 54 have rules of their own (s. 13(2), 20(16.1)(a);"
                                    + " s. 70(5.1); s. 13(7)(i))",
                            "depreciableClasses",
                            i,
                            "classNumber");
                }
                business(depreciableClass, i, violations);
                String id = depreciableClass.getId();
                if (id == null) {
                    continue;
                }
                if (!seen.add(id)) {
                    violations.at("must be another class's: each class once", "depreciableClasses", i, "id");
                } else if (request.getProperties().stream()
                        .noneMatch(p -> p != null
                                && inAClass(p)
                                && p.findClassId().filter(id::equals).isPresent())) {
                    violations.at(
                            "must have property: all of a class is disposed of at the death",
                            "depreciableClasses",
                            i,
                            "id");
                } else if (number != null
                        && !aBuildingOfItsOwn(request, id)
                        && !pooled.add(Arrays.asList(
                                depreciableClass.getIncomeFrom(),
                                depreciableClass.findBusinessName().orElse(null),
                                number))) {
                    violations.at(
                            "must be another number: the rental's property of one number is one class, and each"
                                    + " business's (Reg. 1101(1)), but for each rental building costing $50,000 or"
                                    + " more (Reg. 1101(1ac)); a separate class elected (Reg. 1101(5b.1), (5p), (5s))"
                                    + " isn't covered",
                            "depreciableClasses",
                            i,
                            "classNumber");
                }
            }
        }

        /** A business's class names its business (its T2125); the rental's names none. */
        @SuppressWarnings("ConstantValue")
        private static void business(DepreciableClass depreciableClass, int index, Violations violations) {
            var incomeFrom = depreciableClass.getIncomeFrom();
            var name = depreciableClass.findBusinessName();
            if (incomeFrom == IncomeFrom.RENTAL && name.isPresent()) {
                violations.at(
                        "must be empty: only a business's class has one", "depreciableClasses", index, "businessName");
                return;
            }
            if (incomeFrom != null
                    && incomeFrom != IncomeFrom.RENTAL
                    && name.filter(n -> !n.isBlank()).isEmpty()) {
                violations.at(
                        "must not be blank: each business's classes are apart (Reg. 1101(1))",
                        "depreciableClasses",
                        index,
                        "businessName");
            }
        }

        /** The class holds one property, a building whose cost to the deceased makes it a class of its own. */
        private boolean aBuildingOfItsOwn(PropertyAtDeathRequest request, String id) {
            var properties = request.getProperties().stream()
                    .filter(p -> p != null
                            && inAClass(p)
                            && p.findClassId().filter(id::equals).isPresent())
                    .toList();
            return properties.size() == 1 && ownClass(request, properties.getFirst());
        }

        /**
         * Its years owned (none before 1982: s. 40(6) isn't covered) and each year designated among them, the last
         * {@code yearsOwned} to the year of death.
         */
        private void residence(Property property, @Nullable Year death, int index, Violations violations) {
            var owned = property.findYearsOwned();
            if (owned.isEmpty()) {
                violations.at("must not be null", "properties", index, "yearsOwned");
                return;
            }
            if (death == null) {
                return;
            }
            if (death.minusYears(owned.get() - 1L).isBefore(rules.principalResidencesFrom())) {
                violations
                        .parameter("from", rules.principalResidencesFrom())
                        .at(
                                "s. 40(6): a residence owned before {from} isn't covered",
                                "properties",
                                index,
                                "yearsOwned");
                return;
            }
            Year first = death.minusYears(owned.get() - 1L);
            var outside = property.findDesignatedYears().orElse(List.of()).stream()
                    .filter(y -> y != null && (y.isBefore(first) || y.isAfter(death)))
                    .findFirst();
            if (outside.isPresent()) {
                violations
                        .parameter("first", first)
                        .parameter("death", death)
                        .parameter("outside", outside.get())
                        .at(
                                "must be years owned, {first} to {death}: {outside} isn't",
                                "properties",
                                index,
                                "designatedYears");
            }
        }

        /**
         * One principal residence a year for the deceased's family unit (s. 54 "principal residence" (c)(ii)): a year
         * designated on one residence is on no other.
         */
        private void oneResidenceAYear(List<Property> properties, @Nullable Year death, Violations violations) {
            if (death == null) {
                return;
            }
            var designated = new HashMap<Year, Integer>();
            for (int i = 0; i < properties.size(); i++) {
                var property = properties.get(i);
                if (property == null
                        || property.getType() != PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE
                        || property.findYearsOwned()
                                .filter(owned ->
                                        !death.minusYears(owned - 1L).isBefore(rules.principalResidencesFrom()))
                                .isEmpty()) {
                    continue;
                }
                var years = property.findDesignatedYears().orElse(List.of());
                for (var year : years) {
                    var other = year == null ? null : designated.putIfAbsent(year, i);
                    if (other != null) {
                        violations
                                .parameter("year", year)
                                .parameter("other", other)
                                .at(
                                        "{year} is designated on properties[{other}] too: one principal residence a"
                                                + " year (s. 54 \"principal residence\" (c)(ii))",
                                        "properties",
                                        i,
                                        "designatedYears");
                        break;
                    }
                }
            }
        }
    }
}
