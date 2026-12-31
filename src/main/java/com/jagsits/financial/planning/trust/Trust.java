package com.jagsits.financial.planning.trust;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TrustDispositionDays;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.NoOasRecoveryBase;
import com.jagsits.financial.common.validation.UniqueIds;
import com.jagsits.financial.planning.common.Elements;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.investment.Holdings;
import com.jagsits.financial.planning.person.InstalmentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * An inter vivos trust holding a corporation's shares: a discretionary one (a family trust, the T3's type of trust code
 * 300), each beneficiary's share of its income and capital at the trustees' discretion (s. 248(1) "specified
 * shareholder" (e), s. 256(1.2)(f)(ii)), or an alter ego or joint spousal or common-law partner trust (s. 248(1)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@BeneficiariesWithShares
public class Trust implements Named<TrustId> {

    @NotNull
    @NotBlank
    TrustId id;

    @Nullable
    String name;

    /** The T3's type of trust. Left out, INTER_VIVOS_TRUST. */
    @NotNull
    @Builder.Default
    TrustType trustType = TrustType.INTER_VIVOS_TRUST;

    /**
     * An alter ego or joint trust's settlor, a taxpayer in the plan who created it at 65 or older (s. 104(4)(a)(iv)):
     * its deemed disposition is at the end of the day they die, a joint trust's at the later of their and their
     * spouse's or common-law partner's deaths (s. 104(4)(a)).
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PersonId settlorId;

    /**
     * The T3's date the trust was created: its 21-year day is 21 years after it (s. 104(4)(b)), an alter ego or joint
     * trust's 21 years after the death ((b)(iii)).
     */
    @NotNull
    LocalDate created;

    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Beneficiary> beneficiaries = List.of();

    /**
     * Its trustees, whom a reference to the trust is read to include (ITA s. 104(1)): its shares are owned by them,
     * together where there are several, for s. 256 and s. 251 (docs/model/association.md), while they live: the
     * association request's periods from the death's day leave them out. Each the plan's person or one of its
     * outsidePeople. Left out, none named.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(1)", name = "Reference to trust or estate")
    @Builder.Default
    List<
                    @NotNull @NotBlank
                    @PlanReference(
                            value = PlanReference.Kind.PERSON_OR_OUTSIDE_PERSON,
                            message = "must be a person id or an outsidePeople id")
                    PersonId>
            trusteeIds = List.of();

    /**
     * The new trustees appointed in place of the last of its trustees to die (by whoever the province's trustee law
     * empowers: the deed's nominee, the remaining trustees' representatives, the last trustee's will, a court), whom the
     * trust is read to include from that death (ITA s. 104(1); the plan gives no day of its own, a convention), in place
     * of the last trustee's personal representatives. Each the plan's person or one of its outsidePeople, none of its
     * trusteeIds. Left out, none appointed.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(1)", name = "Reference to trust or estate")
    @Builder.Default
    List<@NotNull @NotBlank PersonId> newTrusteeIds = List.of();

    /** Left out, EQUAL. */
    @NotNull
    @Valid
    @Builder.Default
    TrustAllocation allocation = EqualAllocation.builder().build();

    /**
     * Its terms bar a beneficiary from its income and capital while they're a designated person (s. 74.4(4)(b): a
     * spouse or common-law partner, or under 18 and not at arm's length or a niece or nephew, s. 74.5(5)): it pays
     * them nothing meanwhile.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(4)(b)", name = "Benefit not granted to a designated person")
    boolean designatedPersonsExcluded;

    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Contribution> contributions = List.of();

    /**
     * Its investments at the plan's start (or its creation, if later), as an account's: what it keeps is invested in
     * them, their income and gains on its T3. Left out, its cash earns nothing.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Valid
    Holdings holdings;

    public Optional<Holdings> findHoldings() {
        return Optional.ofNullable(holdings);
    }

    /**
     * The household's accounts' holdings transferred to it, its investments in place of holdings: each a transfer by
     * each of the account's owners of their share (a co-owned account's co-owners each their own), at its cost to an
     * alter ego or joint trust its settlor created (s. 73(1.01)(c)(ii), (iii), s. 73(1)), at its fair market value
     * otherwise (a gift, s. 69(1)(b)(ii), (c)).
     */
    @Builder.Default
    List<@NotNull @Valid Transfer> transfers = List.of();

    /** A transfer of a NON_REGISTERED account's holdings to the trust. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Transfer {

        @NotNull
        @NotBlank
        AccountId fromAccountId;

        /** Its day; left out, the trust's creation. */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate date;

        /** What of the account is transferred, at its value that day; left out, everything it holds then. */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @Positive
        @Given
        Money amount;

        public Optional<LocalDate> findDate() {
            return Optional.ofNullable(date);
        }

        public Optional<Money> findAmount() {
            return Optional.ofNullable(amount);
        }
    }

    /** The transfer's day: its own, else the trust's creation. */
    public LocalDate dateOf(Transfer transfer) {
        return transfer.findDate().orElse(created);
    }

    /** Its shares distributed to its capital beneficiaries (s. 107(2)); left out, none (docs/model/trusts.md). */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rollout rollout;

    public Optional<Rollout> findRollout() {
        return Optional.ofNullable(rollout);
    }

    /**
     * How it pays its tax by instalments, as a taxpayer chooses theirs (s. 156(1), 161(4.01)). Left out, AUTO: where
     * CRA's reminders ask them and the year's own tax is over the threshold too (s. 156.1(2)(b)).
     */
    @NotNull
    @Builder.Default
    InstalmentMethod instalments = InstalmentMethod.AUTO;

    /** Its values carried in from its last T3s, a trust created before the plan's first year's. */
    @NotNull
    @Valid
    @Builder.Default
    Opening opening = Opening.builder().build();

    /**
     * A trust's last two T3s before the plan's first year: with each later year's, whether that year's instalments are
     * due and what they are (s. 156(1), 156.1(2)(b); no tax is withheld from a plan's trust, so its net tax owing is its
     * instalment bases' total). Ignored for a trust created in or after that year, which has none.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Opening {

        /**
         * Last year's instalment bases, one a tax: Part I's (Reg. 5300: T3 line 47), Part X.5's (s. 204.94(4)) and the
         * province's under its own Act.
         */
        @NotNull
        @Valid
        @NoOasRecoveryBase
        @Builder.Default
        InstalmentBases instalmentBases = InstalmentBases.NONE;

        /** The year before last's. */
        @NotNull
        @Valid
        @NoOasRecoveryBase
        @Builder.Default
        InstalmentBases instalmentBasesYearBefore = InstalmentBases.NONE;

        /**
         * Last year's T3 balance still owing at the start (line 78; negative, a refund due), settled from its cash and
         * investments on that return's balance-due day in the plan's first year (as a taxpayer's opening tax owing is).
         */
        @FormLine(form = Form.T3, line = "78", name = "Balance owing or refund", precision = Precision.CENTS)
        @NotNull
        @Builder.Default
        Money balanceOwing = Money.ZERO;

        /**
         * Alternative minimum tax of earlier taxation years not yet deducted, by the taxation year in which it arose
         * (T3 Schedule 12 line 89): deducted against later regular tax above the minimum amount (s. 120.2(1)), oldest
         * first, until seven years after.
         */
        @FormLine(
                form = Form.T3_SCHEDULE_12,
                line = "12680",
                name = "Minimum tax carryover from the seven previous tax years",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> minimumTaxCarryover = Map.of();

        /**
         * What the trust received on each of its shares of a corporation before the plan's first year, as s. 112(3.2)
         * and (3.3) count it against a loss on them: since it acquired them, or since the end of the last s. 104(4) day
         * before the plan, with that day's capital gain on each. A corporation each, its shares held at the plan's
         * start. Left out, none received.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
        @Builder.Default
        List<@Valid @NotNull DividendsOnTheShares> dividendsOnTheShares = List.of();
    }

    /** What the trust received on each of its shares of a corporation before the plan's first year. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DividendsOnTheShares {

        @NotNull
        CorporationId corporationId;

        /** (a)(i): capital dividends, s. 83(2) elected and not deemed taxable by s. 83(2.1). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice capitalDividendsPerShare = UnitPrice.ZERO;

        /** (a)(ii)(A), (B): taxable dividends kept, or designated under s. 104(19) to an individual (other than a trust). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice taxableDividendsPerShare = UnitPrice.ZERO;

        /** (b)(i): taxable dividends designated under s. 104(19) to a corporation, partnership or trust. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice designatedToCorporationsPartnershipsOrTrustsPerShare = UnitPrice.ZERO;

        /** (3.2)(b)(ii): life insurance capital dividends designated under s. 104(20) to one ((3.3) has none). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        UnitPrice lifeInsuranceCapitalDividendsDesignatedPerShare = UnitPrice.ZERO;

        /**
         * s. 112(3.3)(a)(iii)(B): acquired because of s. 104(4) at a day before the plan, the trust's capital gain on
         * each of them from that day's deemed disposition (nil where it gave a loss); the figures above then since the
         * end of that day. Left out, nil.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @PositiveOrZero
        @Nullable
        UnitPrice deemedDispositionGainPerShare;

        public Optional<UnitPrice> findDeemedDispositionGainPerShare() {
            return Optional.ofNullable(deemedDispositionGainPerShare);
        }
    }

    /**
     * The last s. 104(4) day before the year, its lifetime beneficiary, where (a) reaches it, alive through the years
     * before (TrustDispositionDays): the day a gain on its shares before the plan is from (s. 112(3.3)).
     */
    public Optional<LocalDate> findLastDeemedDispositionDayBefore(Year year) {
        return TrustDispositionDays.lastBefore(year, created, trustType.isLifetimeBenefit());
    }

    public Optional<PersonId> findSettlorId() {
        return Optional.ofNullable(settlorId);
    }

    /**
     * The death s. 104(4)(a) fixes for an alter ego or joint trust: its settlor's, a joint trust's the later of theirs
     * and their spouse's or common-law partner's (its beneficiaries with an income interest, LifetimeBenefitTrusts).
     * Empty for another trust, or where one of their deaths isn't known (a beneficiary with an income interest that isn't
     * a person among them: one the validation refuses).
     *
     * @param deathOf each person's death
     */
    public Optional<LocalDate> lifetimeBeneficiaryDeath(Function<PersonId, Optional<LocalDate>> deathOf) {
        if (!trustType.isLifetimeBenefit()) {
            return Optional.empty();
        }
        var deaths = new ArrayList<LocalDate>();
        for (var beneficiary : beneficiaries) {
            if (beneficiary.isIncome()) {
                var death = beneficiary.getBeneficiaryId().findPerson().flatMap(deathOf);
                if (death.isEmpty()) {
                    return Optional.empty();
                }
                deaths.add(death.get());
            }
        }
        return deaths.stream().max(LocalDate::compareTo);
    }

    /** The T3's codes for the type of trust (T4013) a plan's trust can be. */
    public enum TrustType {
        /** Code 300: an inter vivos trust (other trust), such as a family trust. */
        INTER_VIVOS_TRUST,
        /**
         * Code 336: an alter ego trust (s. 248(1)): created after 1999 by a settlor 65 or older, who alone receives its
         * income and may use its capital while alive (s. 104(4)(a)(iv)(A)).
         */
        ALTER_EGO_TRUST,
        /**
         * Code 335: a joint spousal or common-law partner trust (s. 248(1)): created after 1999 by a settlor 65 or
         * older, the settlor and their spouse or common-law partner together receiving all its income, and alone using
         * its capital, until the later of their deaths (s. 104(4)(a)(iv)(B), (C)).
         */
        JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST;

        /** A trust s. 104(4)(a) reaches through (iv): its deemed disposition is at the lifetime beneficiary's death. */
        public boolean isLifetimeBenefit() {
            return this != INTER_VIVOS_TRUST;
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Beneficiary {

        /**
         * A taxpayer or a dependant in the plan, or one of its corporations (a corporate beneficiary: paid as a person
         * is, the dividends designated to it under s. 104(19) on its return; deemed to own the trust's shares for
         * association, s. 256(1.2)(f)(ii); a family trust's alone, INTER_VIVOS_TRUST).
         */
        @NotNull
        @NotBlank
        PartyId beneficiaryId;

        /** An interest in its income: what's paid out goes only to those with one. */
        @Builder.Default
        boolean income = true;

        /** An interest in its capital: a contributor with one may have the property revert to them (s. 75(2)(a)(i)). */
        @Builder.Default
        boolean capital = true;

        /**
         * Their interest's fair market value as a share of the trust's (s. 120.4(1) "related business" (c), C), a fact
         * the Act deems nothing for; left out, the trust's whole value (docs/model/trusts.md, Conventions).
         */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        @DecimalMin("0")
        @DecimalMax("1")
        @Given
        Rate interestValue;

        public Optional<Rate> findInterestValue() {
            return Optional.ofNullable(interestValue);
        }
    }
}
