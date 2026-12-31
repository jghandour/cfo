package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.util.function.BinaryOperator;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What an estate paid or made payable to a beneficiary in the year, by kind: off the estate's income and the
 * beneficiary's, the kind kept (designated dividends, s. 104(19); designated net capital gains, s. 104(21)).
 *
 * @param capitalGains  net capital gains, the whole amount, not the taxable part
 * @param otherIncome   out of interest, other investment income and other income
 * @param recipientId the slip's recipient, as the caller identifies them, given back on it
 * @param beneficiaryCode the slip's box 18: a corporation's slip has no taxable amounts or credits of its dividends
 * @param foreignIncome foreign non-business income, before the foreign tax withheld, which goes with it in proportion
 * @param foreignTaxPaid s. 75(2)'s alone: the foreign tax withheld on its foreign income
 * @param individualWhoseDeathIsThatDeath an alter ego or joint trust's beneficiary whose death is the one s. 104(4)(a)
 *     fixes (s. 104(6)(b) B(i)(A)); read only where EstateIncome.lifetimeBenefitBeforeDeath
 * @param dividendsDesignated false where s. 104(19) can't designate them (a beneficiary with no taxation year in which
 *     the trust's ends): paid but not designated, on box 26, the trust's for their gross-up and credit
 * @param deemedIncomeOfThePerson s. 75(2)'s, a contributor's: not the estate's income, so outside s. 104(6)(b)'s B;
 *     its foreign income (net of its tax, s. 20(11), (12)) and a loss (negative capitalGains) on their slip alone
 * @param incomeOfTheTrust s. 104(13.1)'s A, their share of the trust's income "computed without reference to this
 *     Act"; null: what it paid them of it, the gains whole
 * @param slip          the part of the payout that is income, as designated, before line 28; null: one share of every
 *     kind leaving the income paid out, each designated in full
 */
@Builder(toBuilder = true)
public record EstateAllocation(
        @Nullable String name,
        @Nullable RecipientId recipientId,
        BeneficiaryCode beneficiaryCode,
        Money capitalGains,
        Money eligibleDividends,
        Money nonEligibleDividends,
        Money otherIncome,
        Money foreignIncome,
        Money foreignTaxPaid,
        boolean individualWhoseDeathIsThatDeath,
        boolean dividendsDesignated,
        boolean deemedIncomeOfThePerson,
        @Nullable Money incomeOfTheTrust,
        @Nullable Slip slip) {

    public EstateAllocation {
        requireNonNull(beneficiaryCode);
        requireNonNull(capitalGains);
        requireNonNull(eligibleDividends);
        requireNonNull(nonEligibleDividends);
        requireNonNull(otherIncome);
        requireNonNull(foreignIncome);
        requireNonNull(foreignTaxPaid);
    }

    public static EstateAllocationBuilder builder() {
        return new EstateAllocationBuilder()
                .beneficiaryCode(BeneficiaryCode.INDIVIDUAL)
                .capitalGains(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .otherIncome(Money.ZERO)
                .foreignIncome(Money.ZERO)
                .foreignTaxPaid(Money.ZERO)
                .individualWhoseDeathIsThatDeath(true)
                .dividendsDesignated(true)
                .deemedIncomeOfThePerson(false);
    }

    /**
     * The payout's part that is income as its slip gives it, each box designated in full: box 26 is the rest of the
     * s. 104(13)(a) inclusion, whatever its source (docs/model/estate-tax.md, Readings).
     */
    EstateAllocation asItsSlip() {
        if (slip == null) {
            return this;
        }
        return toBuilder()
                .capitalGains(slip.capitalGains())
                .eligibleDividends(slip.eligibleDividends())
                .nonEligibleDividends(slip.nonEligibleDividends())
                .otherIncome(slip.otherIncome())
                .foreignIncome(slip.foreignIncome())
                .slip(null)
                .build();
    }

    /**
     * A T3 slip's boxes as the trust designates them, before line 28 (s. 104(13.1) C, (13.2)(i)).
     *
     * @param capitalGains box 21, the s. 104(21) designation's whole gains
     * @param otherIncome  box 26
     */
    @Builder(toBuilder = true)
    public record Slip(
            Money capitalGains,
            Money nonEligibleDividends,
            Money eligibleDividends,
            Money foreignIncome,
            Money otherIncome) {

        public Slip {
            requireNonNull(capitalGains);
            requireNonNull(nonEligibleDividends);
            requireNonNull(eligibleDividends);
            requireNonNull(foreignIncome);
            requireNonNull(otherIncome);
        }
    }

    /**
     * What the T3's own lines take of it: of s. 75(2)'s, not its foreign income, which s. 104(22) designates none of,
     * nor a loss, which is the person's (s. 75(2) "allowable capital loss ... of the person"), each on their slip only.
     */
    EstateAllocation onTheTrustsLines() {
        return deemedIncomeOfThePerson
                ? toBuilder()
                        .capitalGains(capitalGains.atLeastZero())
                        .foreignIncome(Money.ZERO)
                        .foreignTaxPaid(Money.ZERO)
                        .build()
                : this;
    }

    /**
     * Its dividends as the return designates them (DividendsDesignated), s. 75(2)'s the contributor's whole; none where
     * s. 104(19) can't designate them, all paid but not designated.
     */
    DividendsDesignated designated() {
        if (!dividendsDesignated && !deemedIncomeOfThePerson) {
            return DividendsDesignated.builder()
                    .eligible(Money.ZERO)
                    .nonEligible(Money.ZERO)
                    .notDesignated(eligibleDividends.plus(nonEligibleDividends))
                    .build();
        }
        return DividendsDesignated.of(eligibleDividends, nonEligibleDividends, deemedIncomeOfThePerson);
    }

    /**
     * s. 104(13.1)'s A: as given, else what the trust paid them of its income as its own accounts have it, a gain
     * whole and a dividend as received; none of s. 75(2)'s, the person's income and not the trust's.
     */
    Money shareOfTheTrustsIncome() {
        if (deemedIncomeOfThePerson) {
            return Money.ZERO;
        }
        return incomeOfTheTrust != null
                ? incomeOfTheTrust
                : capitalGains
                        .plus(eligibleDividends)
                        .plus(nonEligibleDividends)
                        .plus(otherIncome)
                        .plus(foreignIncome);
    }

    /** The part of the estate's income it is (s. 104(6)(b) A): its taxable capital gains, the rest at its amount. */
    WorkingMoney income(Rate inclusion) {
        return capitalGains
                .toWorking()
                .times(inclusion)
                .plus(eligibleDividends
                        .plus(nonEligibleDividends)
                        .plus(otherIncome)
                        .plus(foreignIncome)
                        .toWorking());
    }

    /** Its part of the trust's income at the share of each payout that is (GraduatedRateEstateTax.ofIncome). */
    EstateAllocation ofIncome(Rate share) {
        return toBuilder()
                .capitalGains(GraduatedRateEstateTax.ofIncome(share, capitalGains))
                .eligibleDividends(GraduatedRateEstateTax.ofIncome(share, eligibleDividends))
                .nonEligibleDividends(GraduatedRateEstateTax.ofIncome(share, nonEligibleDividends))
                .otherIncome(GraduatedRateEstateTax.ofIncome(share, otherIncome))
                .foreignIncome(GraduatedRateEstateTax.ofIncome(share, foreignIncome))
                .build();
    }

    EstateAllocation plus(EstateAllocation other) {
        return combine(other, Money::plus);
    }

    private EstateAllocation combine(EstateAllocation other, BinaryOperator<Money> f) {
        return toBuilder()
                .capitalGains(f.apply(capitalGains, other.capitalGains))
                .eligibleDividends(f.apply(eligibleDividends, other.eligibleDividends))
                .nonEligibleDividends(f.apply(nonEligibleDividends, other.nonEligibleDividends))
                .otherIncome(f.apply(otherIncome, other.otherIncome))
                .foreignIncome(f.apply(foreignIncome, other.foreignIncome))
                .foreignTaxPaid(f.apply(foreignTaxPaid, other.foreignTaxPaid))
                .build();
    }
}
