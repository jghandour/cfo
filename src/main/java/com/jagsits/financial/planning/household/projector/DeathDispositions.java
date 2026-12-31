package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a death does to what the deceased held, as the property at death calculator works it out (the projection's):
 * their RRSPs and RRIFs (LIRAs and LIFs among them), and each account of theirs that's capital property or a TFSA.
 */
public interface DeathDispositions {

    DeathDispositions NONE = new DeathDispositions() {
        @Override
        public List<Paid> plans(Death death, List<Plan> plans) {
            throw new IllegalStateException(NEEDS_THE_CALCULATOR);
        }

        @Override
        public Sold account(Death death, Held held) {
            throw new IllegalStateException(NEEDS_THE_CALCULATOR);
        }
    };

    String NEEDS_THE_CALCULATOR = "a death in the plan needs the property at death calculator";

    /** One {@link Paid} for each of the death's plans, in their order. */
    List<Paid> plans(Death death, List<Plan> plans);

    /** The deceased's interest in one account. */
    Sold account(Death death, Held held);

    /**
     * A child or grandchild beneficiary for RRSP/RRIF financial dependency and s. 60(l) transfer eligibility.
     */
    @Builder(toBuilder = true)
    record Child(String id, LocalDate birthDate, boolean infirm, Money previousYearIncome) {

        public Child {
            requireNonNull(id);
            requireNonNull(birthDate);
            requireNonNull(previousYearIncome);
        }
    }

    /**
     * The death: its date, inflation indexation, surviving spouse's residence and birth date, and any child
     * beneficiaries.
     *
     * @param resident        the deceased, resident in Canada immediately before the death
     * @param spouseResident  the surviving spouse's, where there is one
     * @param spouseBirthDate the surviving spouse's birth date, where known
     * @param children        child beneficiaries receiving registered plans or FHSAs
     * @param indexation      plan price indexation for s. 146(1.1) thresholds in projected years; null for zero
     */
    @Builder(toBuilder = true)
    record Death(
            LocalDate date,
            boolean resident,
            @Nullable Boolean spouseResident,
            @Nullable LocalDate spouseBirthDate,
            List<Child> children,
            @Nullable InflationIndex indexation) {

        public static DeathBuilder builder() {
            return new DeathBuilder().children(List.of());
        }

        public Death {
            requireNonNull(date);
            children = children == null ? List.of() : List.copyOf(children);
        }

        public Optional<Boolean> findSpouseResident() {
            return Optional.ofNullable(spouseResident);
        }

        public Optional<LocalDate> findSpouseBirthDate() {
            return Optional.ofNullable(spouseBirthDate);
        }

        public Optional<InflationIndex> findIndexation() {
            return Optional.ofNullable(indexation);
        }
    }

    /**
     * One registered plan at the death.
     *
     * @param fund               a RRIF or LIF, else an RRSP or LIRA
     * @param toSpouse           paid to the surviving spouse as its beneficiary, else to a child or the estate
     * @param spouseTransfers    the spouse transferring what they may into their own RRSP (or the RRIF it has become)
     * @param toFund             that RRSP of theirs a RRIF by then (line 23200, not 20800)
     * @param childBeneficiaryId paid to this child in {@link Death#children()} (s. 146(1), 146.3(1)), when not toSpouse
     * @param minimum            a fund's minimum amount for the year
     * @param received           what the deceased received out of a fund in the year
     */
    @Builder(toBuilder = true)
    record Plan(
            String id,
            boolean fund,
            Money balance,
            boolean toSpouse,
            boolean spouseTransfers,
            boolean toFund,
            @Nullable String childBeneficiaryId,
            Money minimum,
            Money received) {

        public Plan {
            requireNonNull(id);
            requireNonNull(balance);
            requireNonNull(minimum);
            requireNonNull(received);
        }

        public Optional<String> findChildBeneficiaryId() {
            return Optional.ofNullable(childBeneficiaryId);
        }
    }

    /**
     * What a plan's value is, and whose.
     *
     * @param toDeceased        the deceased's income on the final return
     * @param refundOfPremiums  an RRSP's paid to the spouse, their income (line 12900)
     * @param designatedBenefit a RRIF's paid to the spouse, their pension income (line 11500)
     * @param transferable      what of either the spouse may transfer to their own plan (s. 60(l))
     */
    @Builder(toBuilder = true)
    record Paid(Money toDeceased, Money refundOfPremiums, Money designatedBenefit, Money transferable) {

        public Paid {
            requireNonNull(toDeceased);
            requireNonNull(refundOfPremiums);
            requireNonNull(designatedBenefit);
            requireNonNull(transferable);
        }
    }

    /**
     * An account's at a death: a TFSA, an FHSA, or capital property, each holding the deceased's interest in it.
     *
     * @param toSpouse           it passes to the surviving spouse (a TFSA or FHSA as its successor holder)
     * @param childBeneficiaryId for an FHSA passing to a named child in {@link Death#children()}
     */
    @Builder(toBuilder = true)
    record Held(
            String id,
            boolean tfsa,
            boolean fhsa,
            boolean toSpouse,
            @Nullable String childBeneficiaryId,
            List<Holding> holdings) {

        public Held {
            requireNonNull(id);
            holdings = List.copyOf(holdings);
        }

        public Optional<String> findChildBeneficiaryId() {
            return Optional.ofNullable(childBeneficiaryId);
        }
    }

    /**
     * One holding: the deceased's share of it.
     *
     * @param value   its whole value immediately before the death
     * @param cost    its whole adjusted cost base
     * @param share   the deceased's share of it
     * @param elected of that share, what capital property passing to a spouse elects out of s. 70(6) into s. 70(5)
     *                (s. 70(6.2))
     */
    @Builder(toBuilder = true)
    record Holding(Money value, Money cost, Rate share, Rate elected) {

        public Holding {
            requireNonNull(value);
            requireNonNull(cost);
            requireNonNull(share);
            requireNonNull(elected);
        }

        public static HoldingBuilder builder() {
            return new HoldingBuilder().elected(Rate.ZERO);
        }
    }

    /**
     * What the death did to an account.
     *
     * @param rolledOver                it passed to the spouse at its cost (s. 70(6)), or a TFSA/FHSA to its successor
     *                                  holder, in part at least
     * @param gains                     each holding's capital gain (or loss), in order: nil on what rolled over
     * @param sold                      of each holding's deceased's share, in order, what was deemed sold at its value
     *                                  (s. 70(5)): the rest rolled over
     * @param fhsaBeneficiaryDistribution taxable FHSA beneficiary distribution (ITA s. 146.6(14), T4FHSA box 24)
     */
    @Builder(toBuilder = true)
    record Sold(boolean rolledOver, List<Money> gains, List<Rate> sold, Money fhsaBeneficiaryDistribution) {

        public static SoldBuilder builder() {
            return new SoldBuilder().fhsaBeneficiaryDistribution(Money.ZERO);
        }

        public Sold {
            gains = List.copyOf(gains);
            sold = List.copyOf(sold);
            fhsaBeneficiaryDistribution =
                    fhsaBeneficiaryDistribution == null ? Money.ZERO : fhsaBeneficiaryDistribution;
        }

        /** Every holding deemed sold whole, as an account with nothing rolled over is. */
        public boolean soldWhole() {
            return !rolledOver;
        }

        /** Part of some holding deemed sold, part rolled over. */
        public boolean soldInPart() {
            return rolledOver && sold.stream().anyMatch(Rate::isPositive);
        }
    }
}
