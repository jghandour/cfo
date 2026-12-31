package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Deflatable.deflateNullable;
import static com.jagsits.financial.common.form.Form.ON428;
import static com.jagsits.financial.common.form.Form.ON479;
import static com.jagsits.financial.common.form.Form.ON_S11;
import static com.jagsits.financial.common.form.Form.T1;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.OnForm;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Ontario's tax (ON428): total is its income tax and its other items (the health premium).
 *
 * @param splitIncomeTax    gross Ontario tax on split income (ON428 line 61510)
 * @param dividendTaxCredit full Ontario dividend tax credit on all dividends (ON428 line 61520)
 * @param carryoverRoom     what the minimum tax carryover may take off (s. 15(1)(a)): the basic tax after the credits
 *                          less the dividend tax credits, the split dividends' too, never below nil
 * @param minimumTax        its additional tax for minimum tax purposes, with the surtax that adds
 * @param spouseOrDependantChosen of the return's choices of s. 9(3) or (4), the claims chosen; null where it had one
 */
@JsonTypeName("ON")
@Builder(toBuilder = true)
public record OntarioTaxAmounts(
        @FormLine(form = ON428, line = "8", name = "Ontario tax on taxable income", precision = Precision.CENTS)
        Money taxOnTaxableIncome,

        Credits credits,

        @JsonIgnore
        @FormLine(
                form = ON_S11,
                line = "1",
                name = "Unused Ontario tuition and education amounts from your notice of assessment",
                precision = Precision.CENTS)
        @Statute(
                act = Act.ONTARIO_TAXATION_ACT,
                section = "9(14)",
                name = "Tax credit for unused tuition and education tax credits")
        Money tuitionCarriedIn,

        @Nullable OntarioSchedule2Lines onS2,

        @Nullable OntarioSchedule11Lines onS11,

        @Nullable T2036Lines t2036,

        @FormLine(
                form = ON428,
                line = "58840",
                name = "Ontario non-refundable tax credits at the lowest rate",
                precision = Precision.CENTS)
        Money creditsAtRate,

        @FormLine(form = ON428, line = "58969", name = "Donations and gifts", precision = Precision.CENTS)
        Money donationCredit,

        @FormLine(form = ON428, line = "61510", name = "Ontario tax on split income", precision = Precision.CENTS)
        Money splitIncomeTax,

        @FormLine(form = ON428, line = "61520", name = "Ontario dividend tax credit", precision = Precision.CENTS)
        Money dividendTaxCredit,

        @JsonIgnore @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "15(1)", name = "Tax credit for minimum tax")
        Money carryoverRoom,

        @FormLine(form = ON428, line = "61540", name = "Ontario minimum tax carryover", precision = Precision.CENTS)
        Money minimumTaxCredit,

        @FormLine(form = ON428, line = "68", name = "Ontario surtax", precision = Precision.CENTS)
        Money surtax,

        @JsonIgnore boolean atTopSurtaxTier,

        @FormLine(
                form = ON428,
                line = "72",
                name = "Ontario additional tax for minimum tax purposes",
                precision = Precision.CENTS)
        Money minimumTax,

        @FormLine(form = ON428, line = "80", name = "Ontario tax reduction", precision = Precision.CENTS)
        Money taxReduction,

        @FormLine(form = ON428, line = "82", name = "Provincial foreign tax credit", precision = Precision.CENTS)
        Money foreignTaxCredit,

        @FormLine(
                form = ON428,
                line = "62140",
                name = "Low-income individuals and families (LIFT) tax credit",
                precision = Precision.CENTS)
        Money liftCredit,

        @FormLine(
                form = ON428,
                line = "88",
                name = "Ontario tax before the health premium",
                precision = Precision.CENTS)
        Money tax,

        @FormLine(form = ON428, line = "89", name = "Ontario health premium", precision = Precision.CENTS)
        Money healthPremium,

        @FormLine(
                form = ON479,
                line = "63050",
                name = "Ontario childcare access and relief from expenses (CARE) tax credit",
                precision = Precision.CENTS)
        @Statute(
                act = Act.ONTARIO_TAXATION_ACT,
                section = "103.0.2(2)",
                name = "Ontario childcare access and relief from expenses tax credit")
        Money careCredit,

        @JsonIgnore
        @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(3)", name = "Tax credit for spouse or common-law partner")
        @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(4)", name = "Tax credit for wholly dependent person")
        TaxpayerIncome.@Nullable Claims spouseOrDependantChosen)
        implements PersonalTax.Provincial {

    public OntarioTaxAmounts {
        requireNonNull(taxOnTaxableIncome);
        requireNonNull(credits);
        requireNonNull(tuitionCarriedIn);
        requireNonNull(creditsAtRate);
        requireNonNull(donationCredit);
        requireNonNull(splitIncomeTax);
        requireNonNull(dividendTaxCredit);
        requireNonNull(carryoverRoom);
        requireNonNull(minimumTaxCredit);
        requireNonNull(surtax);
        requireNonNull(minimumTax);
        requireNonNull(taxReduction);
        requireNonNull(foreignTaxCredit);
        requireNonNull(liftCredit);
        requireNonNull(tax);
        requireNonNull(healthPremium);
        requireNonNull(careCredit);
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(12)", name = "Mental or physical impairment tax credit")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "9(13)",
            name = "Tax credit for dependant with a mental or physical impairment")
    public Money disabilityAmounts() {
        return credits.amounts().sum(CreditAmounts.DISABILITY_AMOUNTS);
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(12)", name = "Mental or physical impairment tax credit")
    public Money ownDisabilityAmount() {
        return credits.amounts().disability();
    }

    @Override
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "9(13)",
            name = "Tax credit for dependant with a mental or physical impairment")
    public Money dependantDisabilityAmount() {
        return credits.amounts().dependantDisability();
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(3)", name = "Tax credit for spouse or common-law partner")
    public Money spouseAmount() {
        return credits.amounts().spouse();
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(4)", name = "Tax credit for wholly dependent person")
    public Money eligibleDependantAmount() {
        return credits.amounts().eligibleDependant();
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(20)", name = "Medical expense tax credit")
    public Money medicalExpenseAmount() {
        return credits.amounts().medicalExpenses();
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(11)", name = "Adoption expense tax credit")
    public Money adoptionExpensesAmount() {
        return credits.amounts().adoptionExpenses();
    }

    /** T2036's limit on the credit. */
    @Override
    public Money foreignTaxLimit() {
        return t2036 == null ? Money.ZERO : t2036.provincialTaxLimit();
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "9(10)", name = "Pension tax credit")
    public Money pensionAmount() {
        return credits.amounts().pension();
    }

    @Override
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "9(17)",
            name = "Transfer of tax credits from a spouse or common-law partner")
    public Money transferFromSpouse() {
        return credits.amounts().transferFromSpouse();
    }

    /**
     * Lines 58240, 58280 and 58300: all of s. 9(9) (CPP on employment, CPP on self-employment and EI premiums), which a
     * separate return of rights or things may share with the final return within one total (TA 2007 s. 8 para. 11).
     */
    @Override
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "9(9)",
            name = "Tax credit for EI premiums and CPP / QPP contributions")
    public Money cppEiAmounts() {
        return credits.amounts()
                .cppContributions()
                .plus(credits.amounts().selfEmployedCppContributions())
                .plus(credits.amounts().eiPremiums());
    }

    @Override
    @JsonIgnore
    @FormLine(
            form = ON_S11,
            line = "5",
            name = "Unused Ontario tuition and education amounts claimed",
            precision = Precision.CENTS)
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "9(14)",
            name = "Tax credit for unused tuition and education tax credits")
    public Money tuitionClaimed() {
        return credits.amounts().tuition();
    }

    @Override
    @JsonIgnore
    public @Nullable Money tuitionRoom() {
        return onS11 == null ? null : onS11.room();
    }

    @Override
    @JsonIgnore
    public boolean hasSurtax() {
        return surtax.isPositive();
    }

    @Override
    @JsonProperty
    @FormLine(form = ON428, line = "90", name = "Ontario tax", precision = Precision.CENTS)
    @FormLine(form = T1, line = "42800", name = "Provincial or territorial tax", precision = Precision.CENTS)
    public Money total() {
        return tax.plus(healthPremium);
    }

    @Override
    public Money nonDecreasingTaxFloor() {
        return healthPremium;
    }

    /** Deemed paid on account of the year's tax on the balance-due day: Step 6's, never the tax. */
    @Override
    @JsonProperty
    @FormLine(form = ON479, line = "21", name = "Ontario credits", precision = Precision.CENTS)
    @FormLine(form = T1, line = "47900", name = "Provincial or territorial credits", precision = Precision.CENTS)
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "84(1)",
            name = "Refundable tax credits, deemed payments on account of tax")
    public Money refundableCredits() {
        return careCredit;
    }

    @JsonProperty
    @FormLine(form = ON428, line = "61500", name = "Ontario non-refundable tax credits", precision = Precision.CENTS)
    public Money nonRefundableCredits() {
        return creditsAtRate.plus(donationCredit);
    }

    /**
     * Its tax otherwise payable (s. 21(2)) is the basic tax and surtax before the dividend tax credit: the same as the
     * tax where the reduction (s. 20), the carryover's credit (s. 15(1)) and the additional tax (s. 19.2) are nil. The
     * reduction, nil on the tax after the dividend tax credit, is nil on the larger tax before it too.
     */
    @Override
    public boolean foreignTaxRoomFollowsTax() {
        return taxReduction.isZero() && minimumTaxCredit.isZero() && minimumTax.isZero();
    }

    @Override
    public boolean claimsUnchanged(PersonalTax.Provincial other) {
        return other instanceof OntarioTaxAmounts o
                && partnerClaimsUnchanged(o)
                && credits.caregiverAdults().equals(o.credits.caregiverAdults())
                && credits.medicalExpenses().equals(o.credits.medicalExpenses())
                && donationCredit.equals(o.donationCredit);
    }

    @Override
    public boolean partnerClaimsUnchanged(PersonalTax.Provincial other) {
        return other instanceof OntarioTaxAmounts o
                && credits.spouse().equals(o.credits.spouse())
                && credits.eligibleDependant().equals(o.credits.eligibleDependant())
                && credits.transferFromSpouse().equals(o.credits.transferFromSpouse())
                && liftCredit.equals(o.liftCredit);
    }

    @Override
    public OntarioTaxAmounts deflate(Factor inflationFactor) {
        return OntarioTaxAmounts.builder()
                .taxOnTaxableIncome(taxOnTaxableIncome.deflate(inflationFactor))
                .credits(credits.deflate(inflationFactor))
                .tuitionCarriedIn(tuitionCarriedIn.deflate(inflationFactor))
                .onS2(onS2 == null ? null : onS2.deflate(inflationFactor))
                .onS11(deflateNullable(onS11, inflationFactor))
                .t2036(deflateNullable(t2036, inflationFactor))
                .creditsAtRate(creditsAtRate.deflate(inflationFactor))
                .donationCredit(donationCredit.deflate(inflationFactor))
                .splitIncomeTax(splitIncomeTax.deflate(inflationFactor))
                .dividendTaxCredit(dividendTaxCredit.deflate(inflationFactor))
                .carryoverRoom(carryoverRoom.deflate(inflationFactor))
                .minimumTaxCredit(minimumTaxCredit.deflate(inflationFactor))
                .surtax(surtax.deflate(inflationFactor))
                .minimumTax(minimumTax.deflate(inflationFactor))
                .taxReduction(taxReduction.deflate(inflationFactor))
                .foreignTaxCredit(foreignTaxCredit.deflate(inflationFactor))
                .liftCredit(liftCredit.deflate(inflationFactor))
                .tax(tax.deflate(inflationFactor))
                .healthPremium(healthPremium.deflate(inflationFactor))
                .careCredit(careCredit.deflate(inflationFactor))
                .spouseOrDependantChosen(spouseOrDependantChosen)
                .build();
    }

    @Builder(toBuilder = true)
    public record Credits(@JsonIgnore @OnForm(ON428) CreditAmounts amounts) implements Deflatable<Credits> {

        public Credits {
            requireNonNull(amounts);
        }

        @JsonProperty
        @FormLine(form = ON428, line = "58040", name = "Basic personal amount", precision = Precision.CENTS)
        public Money basicPersonal() {
            return amounts.basicPersonal();
        }

        @JsonProperty
        @FormLine(form = ON428, line = "58080", name = "Age amount", precision = Precision.CENTS)
        public Money age() {
            return amounts.age();
        }

        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58120",
                name = "Spouse or common-law partner amount",
                precision = Precision.CENTS)
        public Money spouse() {
            return amounts.spouse();
        }

        @JsonProperty
        @FormLine(form = ON428, line = "58160", name = "Amount for an eligible dependant", precision = Precision.CENTS)
        public Money eligibleDependant() {
            return amounts.eligibleDependant();
        }

        /**
         * s. 9(6.1)'s and, for an eligible dependant, s. 9(7.1)'s (the line's worksheet, line 4).
         */
        @JsonProperty
        @FormLine(form = ON428, line = "58185", name = "Ontario caregiver amount", precision = Precision.CENTS)
        public Money caregiverAdults() {
            return amounts.caregiverAdults().plus(amounts.caregiverEligibleDependant());
        }

        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58240",
                name = "CPP or QPP contributions through employment",
                precision = Precision.CENTS)
        public Money cppContributions() {
            return amounts.cppContributions();
        }

        /** Taxation Act, 2007 s. 9(9): the federal line 31000's contributions, at the lowest rate. */
        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58280",
                name = "CPP or QPP contributions on self-employment income",
                precision = Precision.CENTS)
        public Money selfEmployedCppContributions() {
            return amounts.selfEmployedCppContributions();
        }

        @JsonProperty
        @FormLine(form = ON428, line = "58300", name = "Employment insurance premiums", precision = Precision.CENTS)
        public Money eiPremiums() {
            return amounts.eiPremiums();
        }

        @JsonProperty
        @FormLine(form = ON428, line = "58330", name = "Adoption expenses", precision = Precision.CENTS)
        public Money adoptionExpenses() {
            return amounts.adoptionExpenses();
        }

        @JsonProperty
        @FormLine(form = ON428, line = "58360", name = "Pension income amount", precision = Precision.CENTS)
        public Money pension() {
            return amounts.pension();
        }

        @JsonProperty
        @FormLine(form = ON428, line = "58440", name = "Disability amount for self", precision = Precision.CENTS)
        public Money disability() {
            return amounts.disability();
        }

        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58480",
                name = "Disability amount transferred from a dependant",
                precision = Precision.CENTS)
        public Money dependantDisability() {
            return amounts.dependantDisability();
        }

        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58560",
                name = "Your unused tuition and education amounts",
                precision = Precision.CENTS)
        public Money tuition() {
            return amounts.tuition();
        }

        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58640",
                name = "Amounts transferred from your spouse or common-law partner",
                precision = Precision.CENTS)
        public Money transferFromSpouse() {
            return amounts.transferFromSpouse();
        }

        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58769",
                name = "Allowable amount of medical expenses",
                precision = Precision.CENTS)
        public Money medicalExpenses() {
            return amounts.medicalExpenses();
        }

        @JsonProperty
        @FormLine(
                form = ON428,
                line = "58800",
                name = "Total Ontario non-refundable tax credit amounts",
                precision = Precision.CENTS)
        public Money total() {
            return amounts.total();
        }

        @Override
        public Credits deflate(Factor inflationFactor) {
            return toBuilder().amounts(amounts.deflate(inflationFactor)).build();
        }
    }
}
