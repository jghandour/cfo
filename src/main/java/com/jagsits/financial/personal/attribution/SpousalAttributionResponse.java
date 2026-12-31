package com.jagsits.financial.personal.attribution;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What a year of the property makes whose: the individual's (ss. 74.1, 74.2) and the recipient's.
 *
 * @param transferor     the income and the dispositions' gains and losses deemed the individual's, by their lines
 * @param recipient      what stays the recipient's
 * @param gainOverLosses of the transferor's, the gains over the losses: its taxable part (s. 38) is (a)'s taxable
 *                       capital gain
 * @param lossesOverGains the losses over the gains: its allowable part (s. 38) is (b)'s allowable capital loss
 * @param lentOrTransferredProperty through a trust, each of the property lent or transferred to it, by its
 *                       name in the request: the provisions that attribute its income (none where it's lent for value), a
 *                       loan's creditor's income, and the income or loss and the capital gains or losses s. 75(2)
 *                       deems the individual's
 * @param holdingShareReached through a trust, at each part of the properties' incomes or losses, by its name (one
 *                       figure for the parts so named across the properties): the share of the trust's holding s. 75(2)
 *                       reaches there, what the properties held on its conditions whose person exists and is resident
 *                       in Canada then weigh, each of its property's holdingOfIncomesAndGains, exactly (a
 *                       share of weights, applied by Money.times(Ratio)); none where no property gives one
 * @param partsOfTheHolding every holding's every part, by the part's name (the names across the request's holdings
 *                       together), the owner's own among them: its share of each figure the holding is the whole of,
 *                       "from the property or from property substituted therefor" only where it is a propertysPart
 */
@Builder(toBuilder = true)
public record SpousalAttributionResponse(
        Engine engine,
        Year year,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.1(1)",
                name = "Transfers and loans to spouse or common-law partner")
        PropertyIncome transferor,

        PropertyIncome recipient,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.2(1)(a)", name = "Gains deemed the individual's")
        Money gainOverLosses,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.2(1)(b)", name = "Losses deemed the individual's")
        Money lossesOverGains,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)", name = "Transfers or loans to a trust")
        Map<String, Contributed> lentOrTransferredProperty,

        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts") @JsonIgnore
        Map<String, Ratio> holdingShareReached,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "74.1(1)",
                name = "Transfers and loans to spouse or common-law partner")
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.2(1)(a)", name = "Gains deemed the individual's")
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(a)(ii)", name = "Trust's income from the property")
        Map<String, HoldingPart> partsOfTheHolding,

        List<Warning> warnings)
        implements Warned<SpousalAttributionResponse> {

    @Override
    public SpousalAttributionResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static SpousalAttributionResponseBuilder builder() {
        return new SpousalAttributionResponseBuilder()
                .warnings(List.of())
                .holdingShareReached(Map.of())
                .partsOfTheHolding(Map.of());
    }

    public SpousalAttributionResponse {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(year);
        requireNonNull(transferor);
        requireNonNull(recipient);
        requireNonNull(gainOverLosses);
        requireNonNull(lossesOverGains);
        lentOrTransferredProperty = unmodifiableMap(new LinkedHashMap<>(lentOrTransferredProperty));
        holdingShareReached = unmodifiableMap(new LinkedHashMap<>(holdingShareReached));
        partsOfTheHolding = unmodifiableMap(new LinkedHashMap<>(partsOfTheHolding));
    }

    /**
     * A part of the request's holdings: its share of each figure a holding of it is the whole of.
     *
     * @param earned of the earnings (without a trust), by line
     * @param incomeFromProperty of the trust's income from each property whose holding it is part of, by the
     *                       property's name, by line
     * @param gainsFromProperty of the trust's gains from the property (ThroughTrust.holdingOfGainsAndLosses)
     * @param lossesFromProperty of its losses from the property
     */
    @Builder(toBuilder = true)
    public record HoldingPart(
            PropertyIncome earned,
            Map<String, PropertyIncome> incomeFromProperty,

            @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(b)(ii)(A)", name = "Trust's gains from the property")
            Money gainsFromProperty,

            @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)(b)(ii)(B)", name = "Trust's losses from the property")
            Money lossesFromProperty) {

        static final HoldingPart NONE = HoldingPart.builder()
                .earned(PropertyIncome.NONE)
                .incomeFromProperty(Map.of())
                .gainsFromProperty(Money.ZERO)
                .lossesFromProperty(Money.ZERO)
                .build();

        public HoldingPart {
            requireNonNull(earned);
            incomeFromProperty = unmodifiableMap(new LinkedHashMap<>(incomeFromProperty));
            requireNonNull(gainsFromProperty);
            requireNonNull(lossesFromProperty);
        }
    }

    /** What attributes the income from property lent or transferred to a trust. */
    public enum AttributedUnder {
        /**
         * Held on s. 75(2)'s conditions: its income, and its gains and losses, the individual's while they're resident in
         * Canada, and so no income of the trust's for s. 74.3(1)(a)(ii).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
        SUBSECTION_75_2,
        /** A designated person's income from it the individual's (s. 74.3(1), for s. 74.1). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.3(1)", name = "Transfers or loans to a trust")
        SECTION_74_3,
        /**
         * Lent to split income: the income from it of a beneficiary not dealing at arm's length with the lender the
         * lender's, where s. 56(5) leaves it to s. 56(4.1).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)", name = "Interest free or low interest loans")
        SUBSECTION_56_4_1
    }

    /**
     * A property lent or transferred to the trust: what attributes its income.
     *
     * @param attributedUnder empty where it's lent for value (s. 74.5(2), s. 56(4.2))
     * @param creditorsIncome lent, each beneficiary's, by their name in the request
     * @param deemedIncomeOfThePerson each of its incomes or losses, by its name: the part s. 75(2) deems the
     *                        individual's (a loss negative), nil where s. 75(2) doesn't reach it
     * @param deemedCapitalGainOrLossOfThePerson each of its capital gains or losses, by its name: the part
     *                        whose taxable part s. 75(2) deems the individual's taxable capital gain or allowable capital
     *                        loss (a loss negative), nil where s. 75(2) doesn't reach it
     */
    @Builder
    public record Contributed(
            List<AttributedUnder> attributedUnder,

            Map<String, Beneficiary> creditorsIncome,

            @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
            Map<String, Money> deemedIncomeOfThePerson,

            @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
            Map<String, Money> deemedCapitalGainOrLossOfThePerson) {

        public Contributed {
            attributedUnder = List.copyOf(attributedUnder);
            creditorsIncome = unmodifiableMap(new LinkedHashMap<>(creditorsIncome));
            deemedIncomeOfThePerson = unmodifiableMap(new LinkedHashMap<>(deemedIncomeOfThePerson));
            deemedCapitalGainOrLossOfThePerson =
                    unmodifiableMap(new LinkedHashMap<>(deemedCapitalGainOrLossOfThePerson));
        }

        public boolean is(AttributedUnder provision) {
            return attributedUnder.contains(provision);
        }
    }

    /** A loan's beneficiary: each of their payouts, by its name in the request. */
    @Builder
    public record Beneficiary(Map<String, PayoutPart> payouts) {

        public static BeneficiaryBuilder builder() {
            return new BeneficiaryBuilder().payouts(Map.of());
        }

        public Beneficiary {
            payouts = unmodifiableMap(new LinkedHashMap<>(payouts));
        }
    }

    /**
     * A payout of the beneficiary's.
     *
     * @param creditorsIncome its part deemed the individual's (s. 56(4.1)(c)(i)), nil where s. 56(4.1) doesn't reach it
     */
    @Builder
    public record PayoutPart(
            @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(c)(i)", name = "Income of the creditor")
            Money creditorsIncome) {

        public PayoutPart {
            requireNonNull(creditorsIncome);
        }
    }
}
