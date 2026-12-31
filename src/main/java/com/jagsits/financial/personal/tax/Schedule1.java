package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.Year;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Schedule 1, federal tax: Step 2's credit amounts, which each Form 428's Part B lists on the province's tables; the
 * walk every jurisdiction takes ({@link JurisdictionTax}) with the federal claims (the donations Schedule 9 claims, the
 * top-up credit), then the foreign tax credit (T2209), the minimum tax (T691 Parts 4, 5 and 8) and the floor the tax on
 * split income (T1206), which is apart from it, keeps.
 */
final class Schedule1 {

    private Schedule1() {}

    /** @param splitIncomeTax the federal tax on split income less its dividend tax credit (T1206) */
    static JurisdictionTax.Credits credits(
            Year year, TaxTables.Federal federal, JurisdictionTax.Basis basis, Money splitIncomeTax) {
        return JurisdictionTax.credits(
                FederalTuitionAndTransfers.of(federal),
                basis,
                Claims.builder()
                        .year(year)
                        .federal(federal)
                        .income(basis.income())
                        .netIncome(basis.netIncome())
                        .taxableIncome(basis.taxableIncome())
                        .dividendTaxCredit(basis.dividendTaxCredit())
                        .splitIncomeTax(splitIncomeTax)
                        .build());
    }

    /**
     * Step 2's non-refundable credit amounts, and each Form 428 Part B's on the province's tables, with {@code basis}'s
     * spouse transfer and no tuition yet ({@link JurisdictionTax#credits}).
     */
    static CreditAmounts creditAmounts(TaxTables tables, JurisdictionTax.Basis basis) {
        return creditAmountsBuilder(
                        tables,
                        basis.income(),
                        basis.netIncome().atLeastZero(),
                        basis.adjustedIncome(),
                        basis.medical(),
                        basis.lineCaps())
                .transferFromSpouse(basis.transferFromSpouse())
                .build();
    }

    /**
     * Step 2's non-refundable credit amounts, and each Form 428 Part B's on the province's tables, with no spouse
     * transfer and no tuition yet. {@code returnNet} is net income, read by the medical expense threshold (s. 118.2(1)
     * D); {@code returnAdjusted} is net income as if nothing were deductible under s. 20(1)(ww), read by the income
     * tests of s. 118(1) (s. 118(4)(a.2), 118(1.1); the age amount s. 118(2) B). Asked for every return, so the
     * dependants are read by index and the adoption expenses and the children's tuition not at all when empty: no
     * iterator each time. A separate return of rights or things works them on the deceased's own figures instead
     * ({@link TaxpayerIncome.TaxpayersFigures}).
     */
    static CreditAmounts creditAmounts(
            TaxTables tables,
            TaxpayerIncome income,
            Money returnNet,
            Money returnAdjusted,
            TaxpayerIncome.MedicalAmounts medical,
            TaxpayerIncome.LineCaps caps) {
        return creditAmountsBuilder(tables, income, returnNet, returnAdjusted, medical, caps)
                .transferFromSpouse(Money.ZERO)
                .build();
    }

    private static CreditAmounts.CreditAmountsBuilder creditAmountsBuilder(
            TaxTables tables,
            TaxpayerIncome income,
            Money returnNet,
            Money returnAdjusted,
            TaxpayerIncome.MedicalAmounts medical,
            TaxpayerIncome.LineCaps caps) {
        var taxpayers = income.claims().taxpayersFigures();
        Money net = taxpayers == null ? returnNet : taxpayers.netIncome().atLeastZero();
        Money adjusted = taxpayers == null ? returnAdjusted : taxpayers.adjustedIncome();
        Money spouse = spouse(tables, income.claims(), adjusted);
        Money eligibleDependant = eligibleDependant(tables, income.claims(), adjusted);
        Money disability = claimedOf(ownDisability(tables, income), caps.disability());
        Money dependantDisability = claimedOf(dependantDisability(tables, income.claims()), caps.dependantDisability());
        var deductions = income.deductions();
        Money cpp = deductions.baseCppContributions();
        Money selfEmployedCpp = deductions.selfEmployedCpp().credit();
        Money ei = deductions.eiPremiums();
        if (caps.cppEi() != null) {
            cpp = cpp.min(caps.cppEi());
            Money afterCpp = caps.cppEi().minus(cpp);
            selfEmployedCpp = selfEmployedCpp.min(afterCpp);
            ei = ei.min(afterCpp.minus(selfEmployedCpp));
        }
        return CreditAmounts.builder()
                .basicPersonal(tables.getCredits().getBasicPersonal().at(adjusted, tables.getBrackets()))
                .age(age(tables, income.age(), adjusted))
                .spouse(spouse)
                .eligibleDependant(eligibleDependant)
                .caregiverEligibleDependant(caregiverExcess(tables, income, adjusted, spouse, eligibleDependant))
                .caregiverAdults(caregiverAdults(tables, income.claims()))
                .caregiverChildren(caregiverChildren(tables, income.claims()))
                .cppContributions(cpp)
                .selfEmployedCppContributions(selfEmployedCpp)
                .eiPremiums(ei)
                .canadaEmployment(claimedOf(
                        canadaEmployment(tables, income, caps.canadaEmployment() != null), caps.canadaEmployment()))
                .homeBuyers(claimedOf(homeBuyers(tables, income), caps.homeBuyers()))
                .adoptionExpenses(claimedOf(adoptionExpenses(tables, income), caps.adoptionExpenses()))
                .pension(claimedOf(pension(tables, income), caps.pension()))
                .disability(disability)
                .dependantDisability(dependantDisability)
                .tuitionFromChildren(claimedOf(tuitionFromChildren(tables, income), caps.tuitionFromChildren()))
                .medicalExpenses(claimedOf(medicalExpenses(tables, medical, net), caps.medicalExpenses()));
    }

    /**
     * The spouse amount and, for an infirm spouse, what the caregiver amount for them exceeds it by (line 30425).
     * infirmSpouseIncome is the spouse's income when infirm (s. 118(1)(d) E), else null.
     */
    static Money spouseClaim(
            TaxTables tables, Money claimantIncome, Money spouseIncome, @Nullable Money infirmSpouseIncome) {
        Money spouse = spouseAmount(tables, claimantIncome, spouseIncome, infirmSpouseIncome);
        return spouse.plus(infirmSpouseExcess(tables, spouse, infirmSpouseIncome));
    }

    private static Money age(TaxTables tables, int age, Money income) {
        var ageCredit = tables.getCredits().getAge();
        if (age < ageCredit.getFromAge()) {
            return Money.ZERO;
        }
        // The worksheet's reduction and its amount (line 30100, the province's like line), each written to the cent.
        Money reduction = income.minus(ageCredit.getIncomeThreshold())
                .atLeastZero()
                .times(ageCredit.getReductionRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return ageCredit.getAmount().minus(reduction).atLeastZero();
    }

    private static Money spouse(TaxTables tables, TaxpayerIncome.Claims claims, Money adjusted) {
        var spouseIncome = claims.spouseIncome();
        return spouseIncome == null
                ? Money.ZERO
                : spouseAmount(tables, adjusted, spouseIncome, claims.infirmSpouseIncome());
    }

    /** s. 118(1)(a); infirmAddition for a spouse dependent by reason of infirmity (s. 118(1)(a) C). */
    private static Money spouseAmount(
            TaxTables tables, Money claimantIncome, Money spouseIncome, @Nullable Money infirmSpouseIncome) {
        var spouse = tables.getCredits().getSpouse();
        return spouse.amount(
                claimantIncome,
                spouseIncome,
                infirmSpouseIncome != null ? spouse.getInfirmAddition() : Money.ZERO,
                tables.getBrackets());
    }

    /** s. 118(1)(b)(iv) D(I), and (II) for an infirm one under 18 whom (b.1) doesn't take: not one's own child. */
    private static Money eligibleDependant(TaxTables tables, TaxpayerIncome.Claims claims, Money adjusted) {
        var dependant = claims.eligibleDependant();
        if (dependant == null) {
            return Money.ZERO;
        }
        boolean infirmAddition = infirmAdult(tables, dependant)
                || (dependant.infirm() && !dependant.type().isChild());
        var spouse = tables.getCredits().getSpouse();
        return spouse.amount(
                adjusted,
                dependant.netIncome(),
                infirmAddition ? spouse.getInfirmAddition() : Money.ZERO,
                tables.getBrackets());
    }

    private static boolean infirmAdult(TaxTables tables, ClaimedDependant dependant) {
        return dependant.infirm()
                && dependant.age() >= tables.getCredits().getCaregiver().getAdultFromAge();
    }

    /**
     * s. 118(1)(e) reads who "is entitled to a deduction because of paragraph (a)", not who claims it: a return not
     * claiming the spouse amount (line 30300) still has the excess for an infirm spouse it is entitled to.
     */
    private static Money declinedSpouseExcess(TaxTables tables, TaxpayerIncome income, Money adjusted) {
        var claims = income.claims();
        var entitled = claims.entitledSpouseIncome();
        if (entitled == null) {
            return Money.ZERO;
        }
        var infirm = claims.entitledInfirmSpouseIncome();
        return infirmSpouseExcess(tables, spouseAmount(tables, adjusted, entitled, infirm), infirm);
    }

    /**
     * Line 30425: the caregiver amount for an infirm adult is barred where one is entitled to the amount for an
     * eligible dependant (s. 118(1)(e), (4)(c)), its excess claimed instead, for the one claimed and for any the person
     * remains entitled to when declining (b) altogether (s. 118(4)(a) ends entitlement for other dependants once (b) is
     * claimed for one, so they take line 30450 instead). The province's own excess stands where the federal one is nil,
     * as the province's form works its excess from its own eligible-dependant line alone. The same for an infirm spouse
     * and the spouse amount where the jurisdiction's caregiver amount takes a spouse.
     */
    private static Money caregiverExcess(
            TaxTables tables, TaxpayerIncome income, Money adjusted, Money spouse, Money eligibleDependant) {
        var claims = income.claims();
        Money excess = claims.spouseIncome() == null
                ? declinedSpouseExcess(tables, income, adjusted)
                : infirmSpouseExcess(tables, spouse, claims.infirmSpouseIncome());
        var dependant = claims.eligibleDependant();
        if (dependant != null && infirmAdult(tables, dependant)) {
            excess = excess.plus(caregiverAdult(tables, dependant.netIncome())
                    .minus(eligibleDependant)
                    .atLeastZero());
        }
        var amount = tables.getCredits().getSpouse();
        for (var barred : claims.barredCaregivers()) {
            Money eligible =
                    amount.amount(adjusted, barred.netIncome(), amount.getInfirmAddition(), tables.getBrackets());
            excess = excess.plus(
                    caregiverAdult(tables, barred.netIncome()).minus(eligible).atLeastZero());
        }
        return excess;
    }

    /**
     * s. 118(1)(e), the caregiver amount itself barred by s. 118(4)(c); nil for a spouse not infirm or where the
     * jurisdiction's caregiver amount takes no spouse (Caregiver.infirmSpouse).
     */
    private static Money infirmSpouseExcess(TaxTables tables, Money spouseAmount, @Nullable Money infirmSpouseIncome) {
        if (infirmSpouseIncome == null || !tables.getCredits().getCaregiver().isInfirmSpouse()) {
            return Money.ZERO;
        }
        return caregiverAdult(tables, infirmSpouseIncome).minus(spouseAmount).atLeastZero();
    }

    private static Money caregiverAdults(TaxTables tables, TaxpayerIncome.Claims claims) {
        Money adults = Money.ZERO;
        var dependants = claims.dependants();
        for (int i = 0; i < dependants.size(); i++) {
            var dependant = dependants.get(i);
            if (dependant.infirm() && !dependant.caregiverBarred() && infirmAdult(tables, dependant)) {
                adults = adults.plus(caregiverAdult(tables, dependant.netIncome()));
            }
        }
        return adults;
    }

    /** ITA s. 118(1)(d), or the province's like amount. */
    private static Money caregiverAdult(TaxTables tables, Money income) {
        return tables.getCredits().getCaregiver().getInfirmAdult().at(income);
    }

    /** ITA s. 118(1)(b.1). */
    private static Money caregiverChildren(TaxTables tables, TaxpayerIncome.Claims claims) {
        var caregiver = tables.getCredits().getCaregiver();
        return caregiver.getInfirmChildUnder18().times(caregiverChildrenCount(tables, claims));
    }

    @FormLine(
            form = Form.T1,
            line = "30499",
            name = "Number of infirm children under 18 claimed for the Canada caregiver amount")
    private static int caregiverChildrenCount(TaxTables tables, TaxpayerIncome.Claims claims) {
        var caregiver = tables.getCredits().getCaregiver();
        int count = 0;
        var dependants = claims.dependants();
        for (int i = 0; i < dependants.size(); i++) {
            var dependant = dependants.get(i);
            if (dependant.infirm()
                    && !dependant.caregiverBarred()
                    && dependant.age() < caregiver.getAdultFromAge()
                    && dependant.type().isChild()) {
                count++;
            }
        }
        return count;
    }

    /**
     * s. 118(10) on the return's employment income, a separate return of rights or things' on the deceased's own (s.
     * 70(2)(c)); with no line cap given (a separate return filed beside a final return claiming all it shares), that
     * return's within what the final return leaves of one return's amount (s. 118.93). Its claims given or filled by
     * the convention cap it at the deceased's own, s. 118.93 holding the total.
     */
    private static Money canadaEmployment(TaxTables tables, TaxpayerIncome income, boolean explicitCap) {
        Money own = canadaEmploymentEntitled(tables, income);
        var claims = income.claims();
        if (explicitCap || claims.employmentAmountEntitled() == null) {
            return own;
        }
        return own.min(tables.getCredits()
                .getCanadaEmployment()
                .min(claims.employmentAmountEntitled())
                .minus(claims.employmentAmountClaimed())
                .atLeastZero());
    }

    /** s. 118(10): what the return may deduct, before s. 118.93. */
    static Money canadaEmploymentEntitled(TaxTables tables, TaxpayerIncome income) {
        var taxpayers = income.claims().taxpayersFigures();
        Money employment = taxpayers == null ? income.lines().employmentIncome() : taxpayers.employmentIncome();
        return tables.getCredits().getCanadaEmployment().min(employment).atLeastZero();
    }

    /** ITA s. 118.05(3): the share of its amount this return claims (s. 118.05(4)). */
    private static Money homeBuyers(TaxTables tables, TaxpayerIncome income) {
        Money homeBuyers = income.credits().homeBuyersAmount();
        return homeBuyers.isPositive() ? homeBuyers.min(tables.getCredits().getHomeBuyersAmount()) : Money.ZERO;
    }

    /** ITA s. 118.01(2) B: each child's C − D up to the year's maximum. */
    private static Money adoptionExpenses(TaxTables tables, TaxpayerIncome income) {
        var expensesList = income.credits().adoptionExpenses();
        if (expensesList.isEmpty()) {
            return Money.ZERO;
        }
        Money adoption = Money.ZERO;
        for (Money expenses : expensesList) {
            adoption = adoption.plus(expenses.min(tables.getCredits().getAdoptionExpensesMax()));
        }
        return adoption;
    }

    /** ITA s. 118(3), (7). */
    private static Money pension(TaxTables tables, TaxpayerIncome income) {
        var c = tables.getCredits();
        var pensionIncome = income.pension();
        Money pension =
                income.age() >= c.getPensionIncomeFromAge() ? pensionIncome.eligible() : pensionIncome.qualified();
        return pension.isPositive() ? pension.min(c.getPensionIncomeMax()) : Money.ZERO;
    }

    private static Money claimedOf(Money amount, @Nullable Money claimed) {
        return claimed == null ? amount : amount.min(claimed);
    }

    /** The s. 118.3 amounts the person may claim, theirs and a dependant's (s. 118.3(1), (2)), before disabilityClaimed. */
    static Money disabilityAmounts(TaxTables tables, TaxpayerIncome income) {
        return ownDisability(tables, income).plus(dependantDisability(tables, income.claims()));
    }

    private static Money ownDisability(TaxTables tables, TaxpayerIncome income) {
        var taxCredits = income.credits();
        if (!taxCredits.disability()
                || Boolean.FALSE.equals(taxCredits.claimsDisabilityAmount())
                || (taxCredits.claimsDisabilityAmount() == null && income.hasAttendantMedical())) {
            return Money.ZERO;
        }
        var c = tables.getCredits();
        Money amount = c.getDisability();
        var sup = c.getDisabilitySupplement();
        if (income.age() < sup.getUnderAge()) {
            Money excess = taxCredits
                    .disabilityCareExpenses()
                    .minus(sup.getCareExpenseThreshold())
                    .atLeastZero();
            amount = amount.plus(sup.getAmount().minus(excess).atLeastZero());
        }
        return amount;
    }

    static Money dependantDisability(TaxTables tables, TaxpayerIncome.Claims claims) {
        Money amount = Money.ZERO;
        var dependants = claims.dependants();
        for (int i = 0; i < dependants.size(); i++) {
            var dependant = dependants.get(i);
            if (dependant.disabilityTaxCredit() && !dependant.disabilityBarred()) {
                amount = amount.plus(dependantDisability(tables, dependant));
            }
        }
        return amount;
    }

    /**
     * ITA s. 118.3(2): the credit (with the supplement under 18, reduced by child care and medical care/supervision
     * expenses over the threshold, s. 118.3(1) C(a)) less the dependant's own tax after the basic personal and age
     * credits (s. 118.3(2)(d)), as the amount whose credit it is. Their net income stands for their taxable income, and
     * they're taken to have none of the other credits those name: the engine knows nothing else of them.
     */
    private static Money dependantDisability(TaxTables tables, ClaimedDependant dependant) {
        var c = tables.getCredits();
        Money amount = c.getDisability();
        var sup = c.getDisabilitySupplement();
        if (dependant.age() < sup.getUnderAge()) {
            Money excess = dependant
                    .careExpenses()
                    .minus(sup.getCareExpenseThreshold())
                    .atLeastZero();
            amount = amount.plus(sup.getAmount().minus(excess).atLeastZero());
        }
        Money net = dependant.netIncome().atLeastZero();
        WorkingMoney ownTax = tables.workingBracketTax(net.toWorking())
                .minus(c.getBasicPersonal()
                        .at(net, tables.getBrackets())
                        .plus(age(tables, dependant.age(), net))
                        .toWorking()
                        .times(tables.getCreditRate()))
                .atLeastZero();
        if (!ownTax.isGreaterThan(WorkingMoney.ZERO)) {
            return amount;
        }
        Rate rate = tables.getCreditRate();
        // Line 31800's worksheet, the amount written to the cent.
        return amount.toWorking()
                .times(rate)
                .minus(ownTax)
                .atLeastZero()
                .dividedBy(rate)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Money tuitionFromChildren(TaxTables tables, TaxpayerIncome income) {
        var fromChildrenList = income.tuition().fromChildren();
        if (fromChildrenList.isEmpty()) {
            return Money.ZERO;
        }
        Money fromChildren = Money.ZERO;
        for (Money designated : fromChildrenList) {
            fromChildren = fromChildren.plus(designated.min(tables.getCredits().getTuitionTransferMax()));
        }
        return fromChildren;
    }

    /**
     * s. 118.2(1)'s (B − C) + D, and a province's own credit's alike: only the whole is nil where negative (s. 257), so C
     * beyond B reduces D; Schedule 1 floors line 33099's part at nil before adding line 33199 (docs/model/personal-tax.md,
     * Medical expenses). The amount the formula determines, over the appropriate percentage, on {@code net} (the
     * return's line 23600 at least nil): line 33200 where the return claims all of it.
     */
    static Money medicalExpenses(TaxTables tables, TaxpayerIncome.MedicalAmounts medical, Money net) {
        Money expenses = medical.selfAndChildren().plus(medical.otherDependants());
        if (!expenses.isPositive()) {
            return Money.ZERO;
        }
        var c = tables.getCredits();
        // Line 33099's 3% of line 23600, written to the cent.
        Money threshold = c.getMedicalExpenseThreshold()
                .min(net.times(c.getMedicalExpenseIncomeRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        return expenses.minus(threshold).atLeastZero();
    }

    /**
     * Schedule 1's own claims: the donations its tax can use (Schedule 9), and the top-up credit (s. 118(11)), which
     * keeps the credits past the first bracket's threshold near 15% while it lasts; its donations part waits for the
     * donation credit, which the credits' part limits.
     *
     * @param taxableIncome not below 0
     */
    @Builder(toBuilder = true)
    private record Claims(
            Year year,
            TaxTables.Federal federal,
            TaxpayerIncome income,
            Money netIncome,
            Money taxableIncome,
            Money dividendTaxCredit,
            Money splitIncomeTax)
            implements JurisdictionTax.CreditRules {

        Claims {
            requireNonNull(year);
            requireNonNull(federal);
            requireNonNull(income);
            requireNonNull(netIncome);
            requireNonNull(taxableIncome);
            requireNonNull(dividendTaxCredit);
            requireNonNull(splitIncomeTax);
        }

        /** Up to {@link #giftsRoom}. */
        @Override
        public Money donations(Money taxOnTaxableIncome, Money creditsAtRate, CreditAmounts credits) {
            Money donations = Schedule9.allowable(federal, income, Schedule9.giftsIncome(income, netIncome));
            // A claim given is line 34000, up to line 9's limit (s. 118.1(3) "there may be deducted").
            if (!donations.isPositive() || income.elections().gifts().isGiven()) {
                return donations;
            }
            // LEAST_TAX. A separate return of rights or things' own income has no rules: its claim
            // left out is refused from the year as given (DefaultPersonalTaxEngine.filings).
            if (!income.separateReturns().separateReturn()) {
                ReturnRules.require(income.rules(), ReturnRules.GIFTS);
            }
            Money credit = giftsCreditFor(giftsRoom(taxOnTaxableIncome, creditsAtRate, credits), creditsAtRate);
            Money creditLeft = income.claims().donationCreditLeft();
            return Schedule9.claimed(
                    federal,
                    donations,
                    creditLeft == null ? credit : credit.min(creditLeft),
                    Schedule9.amountTaxable(income, taxableIncome));
        }

        /**
         * The tax the other credits, their top-up and the dividend tax credit leave, the tax on split income in it
         * above s. 120.4(3)'s floor A − (C + D): with D's s. 118.3 credits, that tax's part as far as they reach.
         */
        private Money giftsRoom(Money taxOnTaxableIncome, Money creditsAtRate, CreditAmounts credits) {
            Money creditsTopUp = toppedUp()
                    ? creditsAtRate
                            .minus(topUpThreshold())
                            .atLeastZero()
                            .times(federal.getTopUpCredit().getRate())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : Money.ZERO;
            Money splitAboveFloor = splitIncomeTax.min(credits.sum(CreditAmounts.DISABILITY_AMOUNTS)
                    .times(federal.getCreditRate())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            return taxOnTaxableIncome
                    .minus(creditsAtRate)
                    .minus(creditsTopUp)
                    .minus(dividendTaxCredit)
                    .plus(splitAboveFloor)
                    .atLeastZero();
        }

        /**
         * The gifts' credit that, with the top-up it brings (on the gifts' credit up to its limit, s. 118(11)), takes
         * {@code room}: more would save no federal tax and spend the carry-forward (a final return's raise past it, for
         * the province's credit on gifts that are lost, is the electing calculator's: lostGiftsClaimed).
         */
        private Money giftsCreditFor(Money room, Money creditsAtRate) {
            if (!toppedUp()) {
                return room;
            }
            var topUp = federal.getTopUpCredit();
            Rate rate = topUp.getRate();
            Money cap = topUp.getDonationsUpTo()
                    .times(federal.getCreditRate())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money excess = creditsAtRate.minus(topUpThreshold());
            Money withoutGifts = excess.atLeastZero().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money pastCap = room.minus(excess.plus(cap)
                    .atLeastZero()
                    .times(rate)
                    .minus(withoutGifts.toWorking())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            if (!pastCap.isLessThan(cap)) {
                return pastCap;
            }
            // Below the cap: all of the credit past the threshold is topped up.
            Money belowThreshold = excess.negate().atLeastZero();
            if (!room.isGreaterThan(belowThreshold)) {
                return room;
            }
            Money topped = room.minus(belowThreshold)
                    .dividedBy(Rate.ONE.plus(rate))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            return belowThreshold.plus(topped).min(cap);
        }

        @Override
        public Money creditsAdded(Money creditsAtRate, Money donationCredit) {
            var topUp = federal.getTopUpCredit();
            return toppedUp()
                    ? creditsAtRate
                            .plus(donationCredit.min(topUp.getDonationsUpTo()
                                    .times(federal.getCreditRate())
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                            .minus(topUpThreshold())
                            .atLeastZero()
                            .times(topUp.getRate())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : Money.ZERO;
        }

        private boolean toppedUp() {
            return Schedule1.toppedUp(year, federal);
        }

        private Money topUpThreshold() {
            return Schedule1.topUpThreshold(federal);
        }
    }

    static boolean toppedUp(Year year, TaxTables.Federal federal) {
        return !year.isAfter(federal.getTopUpCredit().getLastYear());
    }

    /** ITA s. 118(11) B × C: the lowest rate on the first bracket's threshold, written to the cent. */
    @FormLine(
            form = Form.T1_FEDERAL_WORKSHEET,
            line = "34990 line 4",
            name = "Top-up tax credit threshold",
            precision = Precision.CENTS)
    static Money topUpThreshold(TaxTables.Federal federal) {
        return federal.getBrackets()
                .get(1)
                .getFrom()
                .times(federal.getCreditRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** ITA s. 118(11) A's cap on the donation credit included in the top-up base. */
    static Money topUpDonationCap(TaxTables.Federal federal) {
        return federal.getTopUpCredit()
                .getDonationsUpTo()
                .times(federal.getCreditRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Builder(toBuilder = true)
    record Tax(
            Money basicFederalTax,
            Money federalForeignTaxLimit,
            Money federalForeignTaxCredit,

            @FormLine(
                    form = Form.T691,
                    line = "Part 7 line 10",
                    name = "Federal foreign tax credit from Part 3",
                    precision = Precision.CENTS)
            Money federalForeignTaxDeductible,

            Money specialForeignTaxCredit,
            Money minimumTax,
            Money additionalTaxes,
            Money minimumTaxCarryoverRoom,
            Money minimumTaxCarryoverApplied,
            Money splitIncomeDisabilityCredit,

            @FormLine(
                    form = Form.T1206,
                    line = "24",
                    name = "Federal tax on split income floor",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T691,
                    line = "Part 6 line 13",
                    name = "Amount from line 24 of Form T1206",
                    precision = Precision.CENTS)
            Money splitIncomeFloor,

            Money federal) {

        Tax {
            requireNonNull(basicFederalTax);
            requireNonNull(federalForeignTaxLimit);
            requireNonNull(federalForeignTaxCredit);
            requireNonNull(federalForeignTaxDeductible);
            requireNonNull(specialForeignTaxCredit);
            requireNonNull(minimumTax);
            requireNonNull(additionalTaxes);
            requireNonNull(minimumTaxCarryoverRoom);
            requireNonNull(minimumTaxCarryoverApplied);
            requireNonNull(splitIncomeDisabilityCredit);
            requireNonNull(splitIncomeFloor);
            requireNonNull(federal);
        }
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(3)", name = "Tax payable by a specified individual")
    static Tax tax(
            TaxTables.Federal federal,
            T1NetIncome net,
            JurisdictionTax.Basis basis,
            JurisdictionTax.Credits credits,
            T1206 split,
            T691Lines minimum) {
        var claimed = basis.income();
        Money fedSplit = split.federal();
        // Minimum tax carryover (T691 Part 8, line 40427): down to the year's minimum amount from the tax "but for this
        // section, section 120 and subsection 120.4(2)" without s. 126 (s. 120.2(1)(b)): the regular tax less the
        // whole dividend tax credit, the split dividends' too, never below nil; the tax on split income no part of it.
        Money splitDividendTaxCredit = split.federalDividendTaxCredit();
        Money minTaxCarryover = claimed.credits().minimumTaxCarryover();
        Money carryover = switch (claimed.elections().minimumTaxCarryover()) {
            case Claim.Given(var given) -> given.min(minTaxCarryover);
            case Claim.LeftOut _ -> mostTheYearCanUse(claimed, minTaxCarryover);
        };
        var walked = JurisdictionTax.tax(
                credits,
                basis,
                FederalCarryover.builder()
                        .claimed(carryover)
                        .splitDividendTaxCredit(splitDividendTaxCredit)
                        .minimumAmount(minimum.minimumAmount())
                        .build());
        // Tax payable is never less than the tax on split income less the disability credit and the split income's
        // dividend and foreign tax credits (s. 120.4(3): (A + B) − (C + D), B in the tax payable it floors too, so
        // left out on both sides), so the tax on split income above that floor, as far as the disability credit
        // reaches, takes what the regular tax couldn't of the credits and the dividend tax credit, and then of the
        // foreign tax credit, which is claimed so (line 40500) and taken off the tax.
        Money regular = credits.regular();
        Money unused = regular.negate()
                .atLeastZero()
                .plus(regular.atLeastZero()
                        .minus(basis.dividendTaxCredit())
                        .negate()
                        .atLeastZero());
        Money disabilityCredit = credits.credits()
                .sum(CreditAmounts.DISABILITY_AMOUNTS)
                .times(federal.getCreditRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money splitRoom = disabilityCredit.min(fedSplit);
        Money splitDisability = unused.min(splitRoom);
        // s. 126(7)'s A: the tax payable before the dividend tax credit (s. 121), the s. 118 credits off the tax on
        // taxable income and the tax on split income together, without s. 117(2.1)'s addition (made "except for the
        // purposes of ... Subdivision C"), kept at s. 120.4(3)'s floor (A + B) − C. D is nil "before making any
        // deduction" under ss. 121 and 126; B, "the lesser of the amounts determined under paragraphs 117(2.1)(a) and
        // (b)", is those paragraphs' amounts, not the amount added, so the exception doesn't reach it.
        // Every return's person is taken as a specified individual (s. 120.4(1)): resident throughout, as the engine
        // taxes everyone (docs/model/README.md, Scope), with a parent resident in Canada where under 17.
        Money splitBeforeCredit = basis.splitOtherwisePayable();
        Money otherwisePayable = regular.minus(walked.carryover())
                .plus(splitBeforeCredit)
                .max(splitBeforeCredit
                        .plus(claimed.credits().workersBenefitAddBack())
                        .minus(disabilityCredit))
                .atLeastZero();
        Money foreignLimit = otherwisePayable.times(basis.foreignShare());
        // The amount deductible under s. 126(1) (T2209 line 3): the lesser of (a) the non-business-income tax, what s.
        // 20(12) leaves of it (s. 126(7)(c)), and (b) the share of s. 126(7)'s tax otherwise payable, before the
        // dividend tax credit, with no other cap; the province's credit, s. 127.54(2)(a) and s. 120.2(3)(c)(ii) read it
        // ("deductible"), whatever is claimed.
        Money fedForeignDeductible = net.creditableForeignTax().min(foreignLimit);
        // The amount deducted (line 40500): the claim (s. 126(1)(a), "such part ... as the taxpayer may claim") up to
        // what is deductible, and no more than the tax left for it to come off, after the dividend tax credit, the tax
        // on split income above s. 120.4(3)'s floor as far as the disability credit reaches; a non-refundable credit
        // gives no refund. Its room is the foreign tax left to credit, all of it where CREDIT_FIRST measures what the
        // credit could take (T1Return.withRoom), else what is deductible.
        Money splitLeft = splitRoom.minus(splitDisability);
        Money fedForeignCredit = foreignTaxCreditDeducted(
                claimed, basis.foreignTaxLeft().min(foreignLimit), walked.basicTax(), splitLeft);
        // The return as filed deducts at most what is deductible: the same credit where the room is the foreign tax
        // left, less where CREDIT_FIRST measures the credit on all of it. Line 40500 alone shows the measuring room;
        // the tax, the minimum tax test and what follows from it (the province's additional tax and carryover) read
        // the filed credit, so the measuring return is the filed one at every deduction but for that line.
        Money fedTax = walked.basicTax()
                .minus(foreignTaxCreditDeducted(claimed, fedForeignDeductible, walked.basicTax(), splitLeft));
        // s. 127.54(2)(a): "all amounts deductible under section 126", whatever is claimed.
        Money specialForeignCredit = T691.specialForeignTaxCredit(federal, net, fedForeignDeductible);
        // s. 127.55(c): no minimum tax in the year of death, nor the additional taxes it would carry, though Part 1 is
        // worked there for line 40427 (T691.of).
        boolean dies = claimed.status().diesThisYear();
        Money minimumTax = dies
                ? Money.ZERO
                : T691.minimumTax(
                        minimum,
                        specialForeignCredit,
                        fedTax,
                        fedSplit.minus(splitDisability),
                        claimed.credits().workersBenefitAddBack());
        Money additionalTaxes = dies
                ? Money.ZERO
                : T691.additionalTaxes(
                        federal,
                        minimum,
                        specialForeignCredit,
                        fedForeignDeductible,
                        walked.basicTax().plus(fedSplit).minus(splitDisability));
        return Tax.builder()
                .basicFederalTax(walked.basicTax())
                .federalForeignTaxLimit(foreignLimit)
                .federalForeignTaxCredit(fedForeignCredit)
                .federalForeignTaxDeductible(fedForeignDeductible)
                .specialForeignTaxCredit(specialForeignCredit)
                .minimumTax(minimumTax)
                .additionalTaxes(additionalTaxes)
                .minimumTaxCarryoverRoom(walked.carryoverRoom())
                .minimumTaxCarryoverApplied(walked.carryover())
                .splitIncomeDisabilityCredit(splitDisability)
                .splitIncomeFloor(fedSplit.minus(disabilityCredit).atLeastZero())
                .federal(fedTax.plus(minimumTax))
                .build();
    }

    /**
     * T691 Part 8: the carryover claimed, down to its room, the tax less the dividend tax credit, the split dividends'
     * too, less the year's minimum amount, never below nil (s. 120.2(1)(b)).
     */
    @Builder(toBuilder = true)
    private record FederalCarryover(
            Money claimed,
            Money splitDividendTaxCredit,

            @FormLine(
                    form = Form.T691,
                    line = "Part 8 line 10",
                    name = "Minimum amount from Part 1 (Part 8)",
                    precision = Precision.CENTS)
            Money minimumAmount)
            implements JurisdictionTax.TaxRules {

        private FederalCarryover {
            requireNonNull(claimed);
            requireNonNull(splitDividendTaxCredit);
            requireNonNull(minimumAmount);
        }

        @Override
        public Money carryoverRoom(Money room) {
            return room.minus(splitDividendTaxCredit)
                    .atLeastZero()
                    .minus(minimumAmount)
                    .atLeastZero();
        }

        @Override
        public Money carryover(Money room) {
            return claimed.min(room);
        }
    }

    /**
     * Line 40500: the claim, or all where none is given, up to what the {@code room} allows, off the basic federal tax
     * and then the tax on split income {@code splitLeft} leaves past s. 120.4(3)'s floor.
     */
    private static Money foreignTaxCreditDeducted(TaxpayerIncome claimed, Money room, Money basicTax, Money splitLeft) {
        Money onRegular = room.min(basicTax).atLeastZero();
        Money onSplit = room.minus(onRegular).atLeastZero().min(splitLeft);
        Money allowed = onRegular.plus(onSplit);
        return switch (claimed.elections().foreignTaxCredit()) {
            case Claim.Given(var given) -> allowed.min(given);
            case Claim.LeftOut _ -> inFull(claimed, allowed);
        };
    }

    /**
     * The carryover a return leaves its claim of out, by {@link PersonalTaxPolicy.LossesClaimed#MOST_THE_YEAR_CAN_USE}:
     * all of it, the year's room taking it down.
     */
    private static Money mostTheYearCanUse(TaxpayerIncome income, Money carryover) {
        if (carryover.isPositive()) {
            ReturnRules.require(income.rules(), ReturnRules.LOSSES);
        }
        return carryover;
    }

    /**
     * The foreign tax credit a return leaves its claim of out, by {@link PersonalTaxPolicy.ForeignTaxCredit#IN_FULL}:
     * T2209 line 1, so line 40500 is all s. 126(1) allows.
     */
    private static Money inFull(TaxpayerIncome income, Money deductible) {
        if (income.paysForeignNonBusinessTax()) {
            ReturnRules.require(income.rules(), ReturnRules.FOREIGN_TAX_CREDIT);
        }
        return deductible;
    }
}
