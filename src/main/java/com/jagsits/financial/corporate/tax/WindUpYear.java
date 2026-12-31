package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * What a corporation winding up has at the end of the year, besides the year's income: its shares' paid-up capital
 * is returned tax-free, and the rest it pays out is a deemed dividend (s. 84(2)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ClassesOfTheWindUp
public class WindUpYear {
    /**
     * Cash and its other assets at their value, less what it owes, but before this year's tax (negative: owing
     * more).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @NotNull
    @Builder.Default
    Money cash = Money.ZERO;
    /**
     * Its investments' market value: they're sold, the gain over their cost base joining the year's capital gains.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money investments = Money.ZERO;

    @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money investmentsCostBase = Money.ZERO;

    /** Its shares' paid-up capital, returned first as one; with shareClasses given, theirs (and this left at 0). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money paidUpCapital = Money.ZERO;

    /**
     * Its shares' stated capital account where they're one class (with shareClasses given, theirs, and this left
     * out): what the corporations statute's test of a purchase of its shares reads, which a grind of the paid-up
     * capital (s. 84.1(1)(a), 85(2.1)) leaves above it. Empty: its paid-up capital.
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money statedCapital;
    /**
     * Its classes of shares: what it pays out goes first to each class with a redemption value, as far as it goes,
     * the rest to the other classes' shares alike (to every class's, with none left), each class's paid-up capital
     * returned from its part and the rest a dividend on its shares (s. 84(2), class by class), each holder's part
     * of a class by its shares of it. Where every share is paid and returns alike (no redemption value, and one
     * class held or no paid-up capital), all the classes' paid-up capital is returned first and each holder's part
     * is by its shares of every class. Empty: its paid-up capital, returned as one.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @Builder.Default
    List<@Valid @NotNull ClassOfShares> shareClasses = List.of();
    /**
     * The corporations holding its shares, each with its shares by class (none entered for any: each holds alike):
     * the response gives each one's part. Empty: none given.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @Builder.Default
    List<@Valid @NotNull Shareholder> shareholders = List.of();
    /**
     * The holders of its shares outside the request (taxed elsewhere), each with its shares by class: whether
     * the other shares are owned by persons the parent deals with at arm's length (s. 88(1)). A corporation among
     * them holding 90% of each class is refused: a parent outside the request isn't modelled.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @Builder.Default
    List<@Valid @NotNull OtherShareholder> otherShareholders = List.of();
    /**
     * Wound up into its parent under s. 88(1) (the parent its shares give, a corporation in the request), it
     * sells its investments in its last year and distributes
     * all it has on the winding-up, rather than paying out its paid-up capital and dividends before it: no dividend
     * (s. 88(1)(d.1)), so no refund; the parent's shares disposed of under s. 88(1)(b), the other holders' for all
     * they receive (s. 54); its RDTOH and CDA a parent's winding up with it (s. 87(2)(aa), (z.1)). Not given: paid
     * out before the winding-up (the owner, 2026-11-14).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    boolean distributedOnWindingUp;
    /** This year's tax already paid by instalments. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money taxPaid = Money.ZERO;
    /**
     * Corporations in the request it holds shares of, winding up with it: its part of what each pays out is its
     * cash, the dividends in it connected dividends received (Part IV tax as the payer's refund; a capital dividend
     * joins its CDA, an eligible one its GRIP).
     */
    @Builder.Default
    List<@Valid @NotNull Subsidiary> subsidiaries = List.of();

    /**
     * Shares of other corporations it holds, distributed to its holders on the winding-up as they are, shared as the
     * cash is (each holder's part of each its part of the whole, the cash paid out and their value). To its parent
     * under s. 88(1) at their cost amount, its cost of them (s. 88(1)(a)(iii), (c)); to the other holders at their
     * fair market value (s. 69(5)(a), (b)), its gain on them in its capital gains. With no parent, their value is
     * among the funds distributed (s. 84(2)); with one, s. 84(2) doesn't apply to the winding-up (s. 88(1)(d.1)).
     * The response gives each holder's sharesReceived.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @Statute(act = Act.INCOME_TAX_ACT, section = "69(5)", name = "Property appropriated on winding-up")
    @Builder.Default
    List<@Valid @NotNull SharesDistributed> sharesDistributed = List.of();

    /**
     * Its interests in life insurance policies, disposed of once on the winding-up (PoliciesOnTheWindingUp):
     * distributed to its parent under s. 88(1) in kind, at their value, their cost amount their adjusted cost basis
     * (s. 88(1)(a)(iii); s. 248(1) "cost amount" (f)) in its net cost amount and the parent's cost (s. 88(1)(c));
     * winding up into its parent otherwise, surrendered for their cash surrender value (s. 148(9) "proceeds of the
     * disposition"); to its holders under s. 84(2), distributed at their fair market value (s. 84(2)(a), 148(7)).
     * The disposer's income is the excess of their cash surrender value over their basis (s. 148(1)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "148(7)", name = "Disposition at non-arm's length and similar cases")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @Builder.Default
    List<@Valid @NotNull LifeInsurancePolicy> lifeInsurancePolicies = List.of();

    /** The value of the shares it distributes in kind, all of them. */
    Money sharesDistributedValue() {
        return sharesDistributed.stream().map(SharesDistributed::value).collect(Money.summing());
    }

    /** Their cost amount to it, all of them: their adjusted cost base (s. 248(1) "cost amount" (b)). */
    Money sharesDistributedCostAmount() {
        return sharesDistributed.stream()
                .map(SharesDistributed::getAdjustedCostBase)
                .collect(Money.summing());
    }

    /** Their cost amount to it, all of them: their adjusted cost basis (s. 248(1) "cost amount" (f)). */
    Money lifeInsurancePoliciesCostAmount() {
        return lifeInsurancePolicies.stream()
                .map(LifeInsurancePolicy::getAdjustedCostBasis)
                .collect(Money.summing());
    }

    /**
     * Whether its shares are given whole: every class with its id, every holder with its id (and kind), each
     * holding with its class and shares, and the persons not at arm's length named. A validator reading its shares
     * ({@link #parent}) before @NotNull has refused what's missing asks it first.
     */
    @SuppressWarnings("ConstantValue")
    public boolean sharesGiven() {
        return shareClasses != null
                && shareClasses.stream().allMatch(k -> k != null && k.getId() != null)
                && shareholders != null
                && shareholders.stream()
                        .allMatch(h -> h != null
                                && h.getCorporationId() != null
                                && h.getHoldings() != null
                                && h.getHoldings().stream()
                                        .allMatch(
                                                x -> x != null && x.getShareClassId() != null && x.getShares() != null)
                                && h.getNotAtArmsLengthPersons() != null
                                && h.getNotAtArmsLengthPersons().stream().allMatch(Objects::nonNull))
                && otherShareholders != null
                && otherShareholders.stream()
                        .allMatch(h -> h != null
                                && h.getHolderId() != null
                                && h.getKind() != null
                                && h.getHoldings() != null
                                && h.getHoldings().stream()
                                        .allMatch(x ->
                                                x != null && x.getShareClassId() != null && x.getShares() != null));
    }

    /**
     * The corporation among its shareholders it winds up into under s. 88(1), as its shares immediately before the
     * winding-up give it (the response's parentId); none: s. 84(2) applies.
     */
    public Optional<CorporationId> findParent() {
        return ParentsOfTheWindUps.parent(this);
    }

    /**
     * The corporation in the request its shares make its parent under s. 88(1) ({@link
     * com.jagsits.financial.common.affiliation.WindingUpIntoParent}): 90% of each class's issued shares, every
     * other share held by persons it deals with at arm's length immediately before; none: s. 84(2) applies. The
     * response's {@code parentId}, for a planner that needs it before the calculation.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    public Optional<CorporationId> parent() {
        return ParentsOfTheWindUps.parent(this);
    }

    /**
     * What {@code payout} distributes to each class with shares issued and each listed holder's part of it, as the
     * response's {@code shareClasses} gives them for the payout it works out: for a planner sharing an amount among
     * the shares as a wind-up would, with no wind-up worked out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    public List<WindUpPaidOut.ShareClass> shareClassesPaid(Money payout) {
        return WoundUpClasses.of(this).shareClasses(payout);
    }

    /**
     * The dividend {@code payout} deems each holder the request lists to receive on its shares (s. 84(2): each
     * class's excess over the paid-up capital it returns, by the holder's shares of the class's issued, at the cent
     * within what it's paid), summed over its classes, as the response's {@code shareholders} give it the request's
     * corporations: for a planner sharing a wind-up's lines among its holders.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    public Map<PartyId, Money> dividendsTo(Money payout) {
        return WoundUpClasses.of(this).dividendsToListed(payout);
    }

    /**
     * {@code holder}'s part of {@code payout} on its shares of each class it holds, as {@link #dividendsTo} works
     * its dividend on them: the paid-up capital returned on them and {@code kinds}, its dividend's kinds as the
     * result's parts give them, among its classes by its dividend on each (each kind its own dividend, s. 83(2),
     * 88(2)(b)(i), 89(14)), at the cent: for a planner working a holder's loss share by share (s. 112(3)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    public List<WindUpPaidOut.ClassPart> classPartsOf(Money payout, PartyId holder, Dividends kinds) {
        return WoundUpClasses.of(this).classPartsOf(payout, holder, kinds);
    }

    /**
     * Whether it gives its share classes and lists {@code holder} among its shareholders: its shares there are the
     * ones it holds, each class its own property, their payout split by class (s. 84(2), 54, 112(3)). Safe on a
     * request not yet validated (the validators read it): a missing list, shareholder or id lists nothing.
     */
    @SuppressWarnings("ConstantValue")
    public boolean listsByClass(CorporationId holder) {
        return getShareClasses() != null
                && !getShareClasses().isEmpty()
                && getShareholders() != null
                && getShareholders().stream().anyMatch(h -> h != null && holder.equals(h.getCorporationId()));
    }

    /**
     * What {@code payout} pays each holder the request lists on its shares: each class's part of it among the
     * class's issued shares, at the cent (docs/model/conventions.md), summed over its classes. Under s. 88(1),
     * distributed on the winding-up, the parent's money is what's distributed on its shares of each class.
     */
    public Map<PartyId, Money> paidTo(Money payout) {
        return WoundUpClasses.of(this).paidToListed(payout);
    }

    /**
     * {@code holder}'s part of what it pays out (its fundsDistributed), as its classes pay it ({@link #paidTo}): nil
     * where no payout is set or it pays nothing. The result's own is WindUpPaidOut#partOf.
     */
    public Rate partOf(CorporationId holder) {
        return Rate.of(partRatioOf(holder));
    }

    /** {@link #partOf(CorporationId)}, exact. */
    public Ratio partRatioOf(CorporationId holder) {
        var payout = findFundsDistributed();
        if (payout.isEmpty() || !payout.get().isPositive()) {
            return Ratio.ZERO;
        }
        return paidTo(payout.get()).entrySet().stream()
                .filter(e -> e.getKey().value().equals(holder.value()))
                .map(e -> Ratio.of(e.getValue(), payout.get()))
                .findFirst()
                .orElse(Ratio.ZERO);
    }

    /** Why a wind-up is refused where no class with shares issued has the right to the remaining property. */
    public static final String NO_REMAINING_PROPERTY =
            "one class must have the right to the remaining property on dissolution";

    /**
     * Whether a class with shares issued has the right to the remaining property on dissolution, or none has
     * shares issued (the corporations statute attaches it to one class at least): where it isn't, the wind-up is
     * refused ({@link #NO_REMAINING_PROPERTY}).
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    public boolean remainingPropertyHeld() {
        var issued =
                shareClasses.stream().filter(k -> issuedShares(k).signum() > 0).toList();
        return issued.isEmpty() || issued.stream().anyMatch(k -> holdsRemainingProperty(issued, k));
    }

    /**
     * Its classes, each with shares issued given its right to the remaining property on dissolution as this wind-up
     * resolves it ({@link #holdsRemainingProperty}), so that a class added beside them (a freeze's) changes no one
     * else's.
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    public List<ClassOfShares> shareClassesWithRemainingProperty() {
        var issued =
                shareClasses.stream().filter(k -> issuedShares(k).signum() > 0).toList();
        return shareClasses.stream()
                .map(k -> issuedShares(k).signum() > 0 ? k.withRemainingProperty(holdsRemainingProperty(issued, k)) : k)
                .toList();
    }

    /**
     * Whether the class's shares carry the right to the remaining property on dissolution, of {@code issued}, its
     * classes with shares issued: given on any class, those given it; given on none, a sole class with shares
     * issued, else those without a redemption value (docs/model/corporate-tax.md, Conventions).
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    boolean holdsRemainingProperty(List<ClassOfShares> issued, ClassOfShares shareClass) {
        if (shareClasses.stream().anyMatch(k -> k.findRemainingProperty().isPresent())) {
            return shareClass.findRemainingProperty().orElse(false);
        }
        return issued.size() == 1 || shareClass.findRedemptionValue().isEmpty();
    }

    /**
     * Whether {@code parent} holds every issued share of each class: the only holder listed, and no shares issued
     * that no holder in the request holds (an outside holder's part, appropriated at fair market value, s.
     * 69(5)(a)). Its property is distributed to its parent under s. 88(1) only where it holds them all.
     */
    public boolean heldWhollyBy(CorporationId parent) {
        return otherShareholders.isEmpty()
                && shareholders.stream().allMatch(h -> h.getCorporationId().equals(parent))
                && shareClasses.stream().allMatch(k -> issuedShares(k).compareTo(heldOf(k.getId())) == 0);
    }

    /**
     * The class's issued shares outstanding immediately before the winding-up: as given, else those its
     * shareholders and other shareholders hold.
     */
    public BigDecimal issuedShares(ClassOfShares shareClass) {
        return shareClass.findIssuedShares().orElseGet(() -> heldOf(shareClass.getId()));
    }

    /** The shares of the class its shareholders and other shareholders hold. */
    BigDecimal heldOf(ShareClassId shareClass) {
        BigDecimal held = BigDecimal.ZERO;
        for (var h : shareholders) {
            for (var holding : h.getHoldings()) {
                if (holding.getShareClassId().equals(shareClass)) {
                    held = held.add(holding.getShares());
                }
            }
        }
        for (var h : otherShareholders) {
            for (var holding : h.getHoldings()) {
                if (holding.getShareClassId().equals(shareClass)) {
                    held = held.add(holding.getShares());
                }
            }
        }
        return held;
    }

    /** Its shares' paid-up capital, every class's: given as one, or by class. */
    Money paidUpCapitalOfEveryClass() {
        return shareClasses.stream().map(ClassOfShares::getPaidUpCapital).reduce(paidUpCapital, Money::plus);
    }

    /**
     * Its stated capital of all classes, as the corporations statute's test of a purchase of its shares reads it:
     * every class's account ({@link ClassOfShares#statedCapitalAccount}), or its own where it gives no classes, each
     * its paid-up capital where not given.
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    public Money statedCapitalOfAllClasses() {
        return shareClasses.stream()
                .map(ClassOfShares::statedCapitalAccount)
                .reduce(statedCapitalAccount(), Money::plus);
    }

    public Optional<Money> findStatedCapital() {
        return Optional.ofNullable(statedCapital);
    }

    /** Its own stated capital account, where it gives no classes: given, else its paid-up capital. */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    public Money statedCapitalAccount() {
        return statedCapital != null ? statedCapital : paidUpCapital;
    }

    /**
     * The capital dividend it elects on (in a separate dividend, so the s. 83(2) election covers just that); the
     * rest of what it pays is taxable. Past the CDA (T2054 line 110) the excess bears Part III tax (s. 184(2), line
     * 2A) unless elected a separate taxable dividend ({@link #separateDividend}). Empty: the electing calculator
     * elects its deemed dividend up to the CDA immediately before it (UP_TO_THE_ACCOUNT).
     */
    // At the cent: the dividend paid (s. 83(2) elects on its full amount); T2054 writes it in dollars.
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @FormLine(
            form = Form.T2054,
            line = "100",
            name = "The full amount of the dividend for which this election is made",
            precision = Precision.CENTS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money capitalDividendElected;

    boolean capitalDividendGiven() {
        return capitalDividendElected != null;
    }

    boolean eligibleDividendGiven() {
        return eligibleDividendDesignated != null;
    }

    boolean separateDividendGiven() {
        return separateDividend != null;
    }

    public Optional<Money> findCapitalDividendElected() {
        return Optional.ofNullable(capitalDividendElected);
    }

    /**
     * It elects the excess of its capital dividend past the CDA a separate taxable dividend (s. 184(3)(c)), so no
     * Part III tax on it: not eligible (s. 89(14) designates when the dividend is paid; s. 89(14.1)'s late
     * designation isn't covered), the capital dividend the CDA's part ((a)). Required with {@code
     * capitalDividendElected}; empty: the electing calculator doesn't elect (NOT_ELECTED).
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Boolean separateDividend;

    public Optional<Boolean> findSeparateDividend() {
        return Optional.ofNullable(separateDividend);
    }

    /** Whether it elected under s. 184(3); not given, it didn't. */
    boolean separateDividendElected() {
        return Boolean.TRUE.equals(separateDividend);
    }

    /**
     * All it pays its holders: their shares' paid-up capital returned, then the deemed dividend. Wound up, it has
     * nothing left, so this is all it has after its tax and the dividend refund on what it pays; anything else is
     * refused. The refund lines are in whole dollars, so two amounts a dollar apart can each be all it has: which,
     * the directors choose. Empty: the most of those. Not given where it distributes to its parent on the
     * winding-up: no dividend (s. 88(1)(d.1)), so what it distributes is fixed.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money fundsDistributed;

    public Optional<Money> findFundsDistributed() {
        return Optional.ofNullable(fundsDistributed);
    }

    /**
     * The part of its deemed dividend it designates eligible (Schedule 55 line 150), at most the deemed dividend
     * less the capital dividend; past its GRIP, the excess bears Part III.1 tax. Empty: the electing calculator
     * designates what the capital dividend leaves up to the GRIP left (UP_TO_THE_POOL).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money eligibleDividendDesignated;

    public Optional<Money> findEligibleDividendDesignated() {
        return Optional.ofNullable(eligibleDividendDesignated);
    }

    /**
     * A class of its shares: its issued shares, its paid-up capital (s. 89(1)), fixed, its redemption value, paid it
     * first, and whether it shares in the rest.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ClassOfShares {
        @NotNull
        ShareClassId id;

        /**
         * Its issued shares outstanding immediately before the winding-up: each holder's part of the class's is by
         * its shares of them (s. 84(2)), the part of those no holder in the request holds no one's here. At least
         * its shareholders' and other shareholders' together; none: a class paid nothing. Empty: theirs.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        BigDecimal issuedShares;

        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1) \"paid-up capital\"", name = "Paid-up capital")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money paidUpCapital = Money.ZERO;

        /**
         * Its stated capital account, the corporations statute's for each class: what the test of a purchase of its
         * shares reads, which a grind of the paid-up capital (s. 84.1(1)(a), 85(2.1)) leaves above it. Empty: its
         * paid-up capital.
         */
        @StatuteByJurisdiction(by = CorporationsStatute.class)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money statedCapital;

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money redemptionValue;

        /**
         * Its shares carry the right to receive the remaining property on dissolution: what's left of the payout
         * past the redemption values is the classes' that do, by their issued shares; one class with shares issued
         * at least has it (the corporations statute). Given on any class, the classes given it have it; left out
         * on every class, a sole class with shares issued, else those without a redemption value.
         */
        @StatuteByJurisdiction(by = CorporationsStatute.class)
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Boolean remainingProperty;

        public Optional<Money> findRedemptionValue() {
            return Optional.ofNullable(redemptionValue);
        }

        public Optional<Boolean> findRemainingProperty() {
            return Optional.ofNullable(remainingProperty);
        }

        public Optional<BigDecimal> findIssuedShares() {
            return Optional.ofNullable(issuedShares);
        }

        /** Its stated capital account: given, else its paid-up capital. */
        @StatuteByJurisdiction(by = CorporationsStatute.class)
        public Money statedCapitalAccount() {
            return statedCapital != null ? statedCapital : paidUpCapital;
        }
    }

    /**
     * A corporation holding its shares, and how many of each class: it disposes of them for the paid-up capital
     * they get back (s. 54 "proceeds of disposition" (j)), so a capital gain over their adjusted cost base, or a
     * loss below it less the dividends received on them (s. 112(3)(b)), class by class.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Shareholder {
        @NotNull
        CorporationId corporationId;

        @Builder.Default
        List<@Valid @NotNull Holding> holdings = List.of();
        /**
         * The persons it doesn't deal with at arm's length immediately before the winding-up: where it holds 90%
         * of each class, every other holder dealing with it at arm's length makes it the parent (s. 88(1)), the
         * response's parentId.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        @Builder.Default
        List<@NotNull PartyId> notAtArmsLengthPersons = List.of();

        /**
         * The persons it doesn't deal with at arm's length when it receives the winding-up's dividends, at the
         * distribution: s. 112(3.01)(a) reads them "when it was received". Absent: those immediately before (no
         * change between them given).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.01)",
                name = "Loss on share that is capital property — excluded dividends")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        List<@NotNull PartyId> notAtArmsLengthPersonsAtTheDistribution;

        /** {@link #notAtArmsLengthPersonsAtTheDistribution}, else those immediately before. */
        public List<PartyId> notAtArmsLengthPersonsWhenReceived() {
            return notAtArmsLengthPersonsAtTheDistribution != null
                    ? notAtArmsLengthPersonsAtTheDistribution
                    : notAtArmsLengthPersons;
        }
    }

    /** A holder of its shares outside the request: who it is, and its shares of each class. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class OtherShareholder {
        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        PartyId holderId;

        /** s. 88(1)'s parent is a corporation. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @NotNull
        HolderKind kind;

        @Builder.Default
        List<@Valid @NotNull SharesOfAClass> holdings = List.of();
    }

    /** What kind of person a holder is. */
    public enum HolderKind {
        INDIVIDUAL,
        TRUST,
        CORPORATION;

        /** A resolved id's kind: a corporation's, a trust's, else an individual's. */
        public static HolderKind of(PartyId holder) {
            if (holder.findCorporation().isPresent()) {
                return CORPORATION;
            }
            return holder.findTrust().isPresent() ? TRUST : INDIVIDUAL;
        }
    }

    /** Its interest in a life insurance policy in force immediately before the winding-up. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @WorthAtLeastItsSurrender
    public static class LifeInsurancePolicy {
        /**
         * What its surrender would pay immediately before the winding-up, without regard to policy loans (s.
         * 148(9) "cash surrender value"): its value, and the least proceeds of its disposition (s. 148(7)(a)(i)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"cash surrender value\"",
                name = "Cash surrender value of a life insurance policy")
        @NotNull
        @PositiveOrZero
        Money cashSurrenderValue;

        /**
         * Its adjusted cost basis immediately before the winding-up (s. 148(9)): its cost amount (s. 248(1) "cost
         * amount" (f)), what it passes to a parent at, and what s. 148(1) takes off the proceeds.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"adjusted cost basis\"",
                name = "Adjusted cost basis of a life insurance policy")
        @NotNull
        @PositiveOrZero
        Money adjustedCostBasis;

        /**
         * Its fair market value immediately before the winding-up: what it is among what's distributed in kind (to
         * its holders under s. 84(2), or to its parent under s. 88(1), its cost amount there its basis), not what a
         * surrender pays. Empty: its cash surrender value.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money fairMarketValue;

        public Optional<Money> findFairMarketValue() {
            return Optional.ofNullable(fairMarketValue);
        }

        /** Its value among what's distributed: its fair market value, else its cash surrender value. */
        Money value() {
            return findFairMarketValue().orElse(cashSurrenderValue);
        }

        /**
         * The income its disposition brings its policyholder (s. 148(1)): the proceeds, s. 148(7)(a)'s greatest of
         * its value (its cash surrender value), the consideration (none on a distribution) and its adjusted cost
         * basis, over that basis.
         */
        Money incomeOnDisposition() {
            return cashSurrenderValue.max(adjustedCostBasis).minus(adjustedCostBasis);
        }
    }

    /** Shares of another corporation it holds, distributed on its winding-up as they are. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SharesDistributed {
        /** The corporation whose shares they are. */
        @NotNull
        CorporationId corporationId;

        @NotNull
        @Positive
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        BigDecimal shares;

        /** Their cost amount to it (s. 248(1) "cost amount" (b)): what the parent's part passes at. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money adjustedCostBase = Money.ZERO;

        /**
         * Their fair market value immediately before the winding-up: what any part not the parent's passes at, and
         * with no parent among the funds distributed. Empty: refused but where the parent takes all of them, at
         * their cost amount, which reads no value.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "69(5)", name = "Property appropriated on winding-up")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money fairMarketValue;

        public Optional<Money> findFairMarketValue() {
            return Optional.ofNullable(fairMarketValue);
        }

        /**
         * Their fair market value, as the wind-up reads it; where none is given (only the parent taking all of
         * them, which no figure reads it for), their cost amount.
         */
        Money value() {
            return findFairMarketValue().orElse(adjustedCostBase);
        }

        /**
         * Their figures when the parent last acquired control of it, owned without interruption since: the
         * parent's part of them is bumped (s. 88(1)(c), (d)). Empty: not so owned, no bump.
         */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        AtControl lastAcquiredControl;

        /**
         * The part of the s. 88(1)(d) amount the parent designates in its return on its part of them, at most
         * (d)(ii)'s limit on that part and, with its bumps on the corporation's other property, (iii)'s (refused
         * past them, once the year is worked). Empty: nil where nothing can be bumped; where something can,
         * chosen by the request's policy.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money bumpDesignated;

        public Optional<AtControl> findLastAcquiredControl() {
            return Optional.ofNullable(lastAcquiredControl);
        }

        public Optional<Money> findBumpDesignated() {
            return Optional.ofNullable(bumpDesignated);
        }

        /** The shares' figures when the parent last acquired control (s. 88(1)(d)(ii): A, and B's first). */
        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class AtControl {
            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
            @NotNull
            @PositiveOrZero
            Money fairMarketValue;

            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
            @NotNull
            @PositiveOrZero
            Money costAmount;
        }
    }

    /** Shares of one of its classes. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SharesOfAClass {
        @NotNull
        ShareClassId shareClassId;

        @NotNull
        @Positive
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal shares;
    }

    /** Its shares of one of the classes. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Holding {
        @NotNull
        ShareClassId shareClassId;

        /** A holding of no shares isn't one: a class's holdings, all its shares issued, divide its payout. */
        @NotNull
        @Positive
        BigDecimal shares;

        @Statute(act = Act.INCOME_TAX_ACT, section = "54", name = "Proceeds of disposition")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money adjustedCostBase = Money.ZERO;
        /**
         * The latest day it acquired shares of the holding: the winding-up 365 days or more after it, s.
         * 112(3.01)(b) holds for them. Empty: not established, so every dividend on them counts.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "112(3.01)",
                name = "Loss on share that is capital property — excluded dividends")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        LocalDate ownedSince;
        /**
         * The taxable dividends deductible under s. 112 and the capital dividends received on them before the
         * winding-up, given without s. 112(3.01)'s facts: each counts, with the winding-up's own, against a loss
         * on them.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money dividendsReceived = Money.ZERO;
        /**
         * Those dividends given with s. 112(3.01)'s facts, each on its day: each counts unless the holder, with its
         * persons not at arm's length that day, owned 5% or less of each class of the payer then and the
         * winding-up is 365 days or more after ownedSince.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @Builder.Default
        List<@Valid @NotNull DividendOnShares> dividends = List.of();

        public Optional<LocalDate> findOwnedSince() {
            return Optional.ofNullable(ownedSince);
        }
    }
}
