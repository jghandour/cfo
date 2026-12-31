package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.flow.TaxCharacter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.Value;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** Registered Education Savings Plan (ITA s. 146.1; CESA ss. 5–6). */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
@ValidCoOwner
public final class RespAccount extends InvestmentAccount implements JointOwnership {

    /**
     * Joint subscriber (ITA s. 146.1(1) "education savings plan" (a)(ii), (iv)): the owner's spouse or common-law
     * partner, or a former spouse who is also a legal parent of each beneficiary. On the first subscriber's death, the
     * surviving joint subscriber keeps the plan outside the estate by survivorship.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId coOwnerId;

    /**
     * Whether this is a family RESP (ITA s. 146.1(2)(j)): required when the plan has more than one beneficiary; each
     * beneficiary must be related by blood or adoption to each living subscriber, added before age 21, and contributed
     * for only before age 31. Cannot be combined with specifiedPlan.
     */
    boolean family;

    /**
     * Automatic educational assistance payment drawdown policy during a beneficiary's school years: MANUAL draws only
     * on scheduled transfers, school-cost expenses, or household shortfall; LOW_INCOME draws EAPs each school year up
     * to the student's federal basic personal amount (leaving contributions untouched unless the household needs them);
     * FULL_ROOM draws up to the full EAP limit and pool each school year.
     */
    @NotNull
    @Builder.Default
    EapDrawdown eapDrawdown = EapDrawdown.MANUAL;

    /**
     * Dependants who are beneficiaries of this RESP (more than one requires family: true, ITA s. 146.1(2)(j)).
     */
    @NotNull
    @NotEmpty
    @Builder.Default
    List<@NotNull PersonId> beneficiaryIds = List.of();

    /**
     * Calendar year this RESP was opened; empty: taken as the projection's start year (for the 35-year / 40-year
     * termination rule, ITA s. 146.1(2)(i)).
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(i)", name = "RESP termination deadline")
    @Nullable
    Year openedYear;

    /**
     * Specified plan for a DTC-eligible beneficiary (ITA s. 146.1(1) "specified plan"): extends plan termination to the
     * 40th year after opening.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(i)", name = "RESP termination deadline")
    boolean specifiedPlan;

    /** Opening CESG grant balance held inside this RESP. */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(2)", name = "Amount of CES grant")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money grantBalance = Money.ZERO;

    /** Opening Canada Learning Bond balance held inside this RESP. */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2)", name = "Amount of Canada Learning Bond")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money clbBalance = Money.ZERO;

    /** Opening accumulated investment income held inside this RESP. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.94(2)", name = "Additional tax on accumulated income payments")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money accumulatedIncomeBalance = Money.ZERO;

    /**
     * Opening assisted contributions: those of the contributions a CES grant was paid on (CESR s. 1), withdrawn before
     * the rest (s. 2(a)), on which a refund repays the grant pro rata (s. 11(1)). Empty: every contribution in the plan
     * is taken as assisted.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @PositiveOrZero
    @Statute(
            act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
            section = "1 \"assisted contribution\"",
            name = "Assisted contribution")
    Money assistedContributionsBalance;

    /**
     * Opening CESG each beneficiary has already received in educational assistance payments, under any plan: CESR s.
     * 10(2)'s lifetime $7,200 counts them.
     */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "10(2)", name = "EAP CESG portion")
    @Builder.Default
    Map<PersonId, @NotNull @PositiveOrZero Money> eapCesgByBeneficiary = Map.of();

    /**
     * The educational assistance payments each beneficiary was paid in the 12 months before the projection's start,
     * dated: s. 146.1(2)(g.1)(ii) counts them in the 12 months or 13 weeks ending at a payment.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(g.1)(ii)(A)(II)", name = "EAP 12-month limit")
    @Builder.Default
    Map<PersonId, List<@NotNull @Valid PaidEap>> recentEapsByBeneficiary = Map.of();

    /** Opening lifetime RESP contributions made per beneficiary across all plans (toward the $50,000 cap). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.9(1)", name = "RESP lifetime limit")
    @Builder.Default
    Map<PersonId, @NotNull @PositiveOrZero Money> lifetimeContributionsByBeneficiary = Map.of();

    /**
     * The plan's subscriber's excess contributions for each beneficiary remaining at the end of the year before the
     * start (Form T1E-OVP Part 3 line 1 for January: the gross cumulative excess less the portion withdrawn, ITA s.
     * 204.91(1)), theirs across their plans for the beneficiary; at most the beneficiary's lifetime contributions. Left
     * out for one, none.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.91(1)", name = "Tax payable on RESP excess contributions")
    @Builder.Default
    Map<PersonId, @NotNull @PositiveOrZero Money> excessContributionsByBeneficiary = Map.of();

    /**
     * Each beneficiary's contributions made to, and not withdrawn from, RESPs before the year they attain 16 (CESR s.
     * 4(1)(c)(i)), at the start. Left out for one, their lifetime contributions: every one made before the year of 16
     * where the start is no later, none withdrawn where the plan states none. Required for one who attains 17 in the
     * start year with lifetime contributions, whose lifetime figure holds the year of 16's.
     */
    @Statute(
            act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
            section = "4(1)(c)(i)",
            name = "Contributions before the year of 16")
    @Builder.Default
    Map<PersonId, @NotNull @PositiveOrZero Money> contributionsBeforeYearOf16NotWithdrawnByBeneficiary = Map.of();

    /**
     * Each beneficiary's years before the year they attain 16 with at least $100 of the year's own contributions made
     * to, and not withdrawn from, RESPs (CESR s. 4(1)(c)(ii)), at the start. Left out for one, none.
     */
    @Statute(
            act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
            section = "4(1)(c)(ii)",
            name = "Annual contributions before age 16")
    @Builder.Default
    Map<PersonId, @NotNull @Min(0) Integer> yearsWithMin100BeforeAge16ByBeneficiary = Map.of();

    /**
     * The last year before the start in which assisted contributions were withdrawn from this RESP other than as CESR
     * s. 4(3)(a) to (c) except (a beneficiary eligible for an EAP, an eligible transfer, an excess of $4,000 or less):
     * no additional grant for its beneficiaries through the second year following. Empty: none in the two years before
     * the start.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Statute(
            act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
            section = "4(3)",
            name = "Assisted contributions withdrawn")
    @Nullable
    Year assistedContributionsWithdrawnYear;

    /** Opening unused CESG carryforward room per beneficiary. */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(3)", name = "Unused CES grant room")
    @Builder.Default
    Map<PersonId, @NotNull @PositiveOrZero Money> unusedCesgRoomByBeneficiary = Map.of();

    /** Opening cumulative CESG received per beneficiary (toward the $7,200 lifetime cap). */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(10)", name = "Lifetime CESG cap")
    @Builder.Default
    Map<PersonId, @NotNull @PositiveOrZero Money> lifetimeCesgByBeneficiary = Map.of();

    /** Opening cumulative CLB received per beneficiary (toward the $2,000 lifetime cap). */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2)", name = "Amount of Canada Learning Bond")
    @Builder.Default
    Map<PersonId, @NotNull @PositiveOrZero Money> lifetimeClbByBeneficiary = Map.of();

    /**
     * At plan termination, whether to roll accumulated income into the subscriber's RRSP up to $50,000 and available
     * RRSP room (ITA s. 204.94(2) / s. 146(5)) before taxing any remainder as an AIP with 20% Part X.5 tax.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.94(2)", name = "Additional tax on accumulated income payments")
    @Builder.Default
    boolean rollAipToRrsp = true;

    public Optional<Money> findAssistedContributionsBalance() {
        return Optional.ofNullable(assistedContributionsBalance);
    }

    public Optional<Year> findAssistedContributionsWithdrawnYear() {
        return Optional.ofNullable(assistedContributionsWithdrawnYear);
    }

    public Optional<Year> findOpenedYear() {
        return Optional.ofNullable(openedYear);
    }

    @Override
    public @Nullable PersonId getCoOwnerId() {
        return coOwnerId;
    }

    @Override
    public Optional<PersonId> findCoOwnerId() {
        return Optional.ofNullable(coOwnerId);
    }

    @Override
    public Map<PersonId, Rate> holderShares() {
        return JointOwnership.holderShares(getOwnerId(), coOwnerId, Rate.of("0.5"));
    }

    @Override
    public Account withSoleOwner(PersonId owner) {
        return toBuilder().ownerId(owner).coOwnerId(null).build();
    }

    @Override
    public AccountType getType() {
        return AccountType.RESP;
    }

    /** Policy for drawing educational assistance payments automatically during beneficiaries' school years. */
    public enum EapDrawdown {
        /** Draw only on scheduled transfers, school-cost expenses, or household funding shortfall. */
        MANUAL,
        /** Draw EAPs each school year up to the student's federal basic personal amount; keep contributions until needed. */
        LOW_INCOME,
        /** Draw EAPs each school year up to full available EAP room and grant/income pool; keep contributions until needed. */
        FULL_ROOM
    }

    @Override
    public TaxCharacter withdrawalCharacter(AccountStage stage) {
        return TaxCharacter.NON_TAXABLE;
    }

    @Override
    public boolean heldByPeople() {
        return true;
    }

    /** An educational assistance payment made before the projection's start. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PaidEap {

        /** The day it was paid. */
        @NotNull
        LocalDate date;

        /** What was paid (T4A box 042). */
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(g.1)(ii)(A)(II)", name = "EAP 12-month limit")
        Money amount;
    }
}
