package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * A corporation in the request whose shares this one holds, winding up with it. Its parent under s. 88(1) is the one
 * its own wind-up's shares give: paid out before the winding-up, the parent's paid-up capital returned comes off the
 * cost base (s. 53(2)(a)(ii)), what's past it a gain (s. 40(3)), and the winding-up disposes of the shares at the cost
 * base left (s. 88(1)(b)); distributed on it (the subsidiary's own distributedOnWindingUp), nothing is returned and the
 * shares are disposed of for the greater of the lesser of their paid-up capital and its net cost amount and their cost
 * base (s. 88(1)(b)). A gain either way, no loss.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@DistributedToItsParent
@SubsidiaryShareRatio
@ShareholdingsOfTheSubsidiary
public class Subsidiary {
    @NotNull
    @NotBlank
    CorporationId corporationId;
    /**
     * Its part of what the subsidiary pays out (paid-up capital returned and dividends alike). Required by a corporate
     * tax request ({@link PayoutSharesGiven}), and by every corporation group another calculator files
     * ({@link CorporateTaxRequest#refused}); a planner that works the wind-ups through {@link WindUpGroups} leaves it out
     * until they give it. Where the subsidiary's wind-up lists the parent by class and it pays out (its property not
     * distributed), its part is what its classes pay it, so this is left out (refused given).
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @DecimalMin("0")
    @DecimalMax("1")
    @JsonSerialize(using = Rate.Exact.class)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rate payoutShare;
    /**
     * The parent's shares of the subsidiary's payout, given with {@code issuedShares} in place of {@code payoutShare}
     * so the ratio is exact in JSON (s. 84(2)).
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    BigDecimal shares;
    /**
     * All issued shares of the subsidiary's payout, given with {@code shares} in place of {@code payoutShare} (s.
     * 84(2)).
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @Positive
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    BigDecimal issuedShares;
    /**
     * Its adjusted cost base of the subsidiary's shares: the paid-up capital it gets back is their proceeds (s. 54
     * "proceeds of disposition" (j)), so a capital gain over it, or a loss below it, joins the year's capital
     * gains. Where the subsidiary's wind-up lists the parent by class, the gain or loss is worked class by class from
     * its holdings there, each class its own property (s. 112(3)), their adjusted cost bases its cost base: this, the
     * dividends received and the holdings are left out (refused given). Empty otherwise: not given, no gain worked out.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "54", name = "Proceeds of disposition")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money sharesAdjustedCostBase;
    /**
     * The paid-up capital of its shares of the subsidiary, which the wind-up returns as far as its part goes, the rest
     * its deemed dividend, and with the net cost amount what its shares are disposed of for under s. 88(1)(b): for a
     * subsidiary whose wind-up doesn't list the parent among its shareholders by class. Where it does, the paid-up
     * capital is its shares' part of each class's there (s. 89(1) "paid-up capital" (a)) and the class-by-class split
     * its part of the payout, so this is left out (refused given). Empty: the payout
     * taken as one class, its dividend its payout share of the excess (s. 84(2): "that proportion of the amount of the
     * excess that the number of the shares of that class held by the person ... is of the number of the issued shares
     * of that class"), at the cent within its part, its capital returned the rest.
     */
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    Money sharesPaidUpCapital;
    /**
     * The subsidiary's share classes and who holds them when it pays out: whether the corporation controls it with the
     * persons it doesn't deal with at arm's length (s. 186(2)), or holds more than 10% of its voting shares and of their
     * value (s. 186(4)(b)), so whether the wind-up's dividends bear its share of the subsidiary's dividend refund (s.
     * 186(1)(b)) or 38 1/3% (s. 186(1)(a)). Empty: one class of voting shares, the corporation's its payout share, the
     * rest held at arm's length; or, its own wind-up listing the parent by class with no payout share given, the shares
     * that listing gives, every class voting (WoundUpClasses.forConnection).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Shareholdings shareholdings;
    /**
     * The taxable dividends deductible under s. 112 and the capital dividends it received on the shares before the
     * wind-up, given without s. 112(3.01)'s facts: each counts, with the wind-up's own, against its loss on them. The
     * subsidiary distributing its property to it, they come off the bump (s. 88(1)(d)(i.1)), as dividends do.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money dividendsReceived = Money.ZERO;
    /**
     * Its shares of the subsidiary by when it last acquired them, each with the dividends received on them given with s.
     * 112(3.01)'s facts. None: not established, so every dividend on them counts.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    @Builder.Default
    List<@Valid @NotNull Holding> holdings = List.of();
    /**
     * Wound up into it under s. 88(1), every share its, the subsidiary distributes its property to it at its cost
     * amount (s. 88(1)(a), (c)) rather than selling it and paying out: no dividend (s. 88(1)(d.1)), its investments'
     * gain the parent's when its wind-up sells them, its RDTOH and CDA the parent's (s. 87(2)(aa), (z.1)), its GRIP
     * and losses none of its wind-up's (s. 89(6), 88(1.1), (1.2)), the shares disposed of under s. 88(1)(b).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    boolean propertyDistributed;
    /**
     * The subsidiary's investments when it last acquired control of the subsidiary, owned without interruption
     * since: distributed to it, its cost of them is bumped (s. 88(1)(c), (d)). Empty: none so owned, no bump.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LastAcquiredControl lastAcquiredControl;
    /**
     * Whether s. 256(7)(a) deems control not acquired for s. 88(1.1) and (1.2) even though s. 88(1)(d.3) deems it
     * last acquired for the s. 88(1)(d) bump (a post-mortem pipeline's NewCo acquiring the deceased's corporation from
     * their estate): an internal setting, never read from JSON.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(7)", name = "Acquiring control")
    @JsonIgnore
    @Builder.Default
    boolean controlNotAcquiredForLosses = false;

    /**
     * The part of the s. 88(1)(d) amount it designates in its return on the investments distributed to it, at most the
     * least of (d)(ii) and (iii) (refused past it, once the year is worked). Empty: nil where nothing can be bumped;
     * where something can, chosen by the request's policy.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money bumpDesignated;

    public Optional<Rate> findPayoutShare() {
        return Optional.ofNullable(payoutShare);
    }

    public Optional<BigDecimal> findShares() {
        return Optional.ofNullable(shares);
    }

    public Optional<BigDecimal> findIssuedShares() {
        return Optional.ofNullable(issuedShares);
    }

    /** Whether the parent's part of the payout is given, as {@code payoutShare} or as {@code shares}/{@code issuedShares}. */
    public boolean hasPayoutShare() {
        return payoutShare != null || (shares != null && issuedShares != null);
    }

    /** Exact part of the payout: {@code shares / issuedShares} when given, else {@code payoutShare}. */
    public Optional<Ratio> findPayoutRatio() {
        if (shares != null && issuedShares != null) {
            return Optional.of(Ratio.of(shares, issuedShares));
        }
        return findPayoutShare().map(Ratio::of);
    }

    @JsonIgnore
    public Ratio getPayoutRatio() {
        return findPayoutRatio().orElseThrow(() -> new IllegalStateException("payoutShare isn't given"));
    }

    @JsonIgnore
    public Rate getPayoutShare() {
        if (shares != null && issuedShares != null) {
            return Rate.of(Ratio.of(shares, issuedShares));
        }
        return findPayoutShare().orElseThrow(() -> new IllegalStateException("payoutShare isn't given"));
    }

    /** A copy carrying {@code ratio} exactly: as {@code payoutShare} for 0 or 1, else as {@code shares}/{@code issuedShares}. */
    Subsidiary withExactPayoutShare(Ratio ratio) {
        if (ratio.signum() == 0) {
            return toBuilder()
                    .payoutShare(Rate.ZERO)
                    .shares(null)
                    .issuedShares(null)
                    .build();
        }
        if (ratio.equals(Ratio.ONE)) {
            return toBuilder()
                    .payoutShare(Rate.ONE)
                    .shares(null)
                    .issuedShares(null)
                    .build();
        }
        return toBuilder()
                .payoutShare(null)
                .shares(new BigDecimal(ratio.numerator()))
                .issuedShares(new BigDecimal(ratio.denominator()))
                .build();
    }

    public Optional<Money> findBumpDesignated() {
        return Optional.ofNullable(bumpDesignated);
    }

    public Optional<LastAcquiredControl> findLastAcquiredControl() {
        return Optional.ofNullable(lastAcquiredControl);
    }

    public Optional<Money> findSharesAdjustedCostBase() {
        return Optional.ofNullable(sharesAdjustedCostBase);
    }

    public Optional<Shareholdings> findShareholdings() {
        return Optional.ofNullable(shareholdings);
    }

    /**
     * Its shares as given, or, not given, one voting class of which {@code parent} holds its payout share, the rest at
     * arm's length: what s. 186(2) and (4) read to tell whether it's connected with the parent.
     */
    public Shareholdings sharesHeldBy(CorporationId parent) {
        return findShareholdings().orElseGet(() -> oneClass(parent, getPayoutRatio()));
    }

    /**
     * {@link #sharesHeldBy(CorporationId)}, or where its own wind-up ({@code own}) lists the parent by class and no
     * shares are given, its shares as that listing gives them, each worth what {@code payout} pays its class
     * (WoundUpClasses.forConnection): its holders' shares of each class, not one class held at its part. A payout share
     * beside the listing is never given (ParentsOfTheWindUps): it's the one worked from what the listing pays it at the
     * cent, whose rounding can carry an exact 10% past the line (s. 186(4)(b): "more than 10%").
     */
    public Shareholdings sharesHeldBy(CorporationId parent, WindUpYear own, Money payout) {
        if (findShareholdings().isEmpty() && own.listsByClass(parent)) {
            return WoundUpClasses.of(own).forConnection(payout);
        }
        return sharesHeldBy(parent);
    }

    /** One voting class of which {@code parent} holds {@code share}, the rest at arm's length. */
    private Shareholdings oneClass(CorporationId parent, Ratio share) {
        return Shareholdings.builder()
                .corporationId(corporationId)
                .shareClasses(List.of(ShareClass.builder()
                        .id(WHOLE)
                        .voting(true)
                        .common(true)
                        .issuedShares(new BigDecimal(share.denominator()))
                        .fairMarketValuePerShare(UnitPrice.of(BigDecimal.ONE))
                        .build()))
                .shareholders(List.of(Shareholding.builder()
                        .holderId(parent)
                        .shareClassId(WHOLE)
                        .shares(new BigDecimal(share.numerator()))
                        .build()))
                .build();
    }

    /** Whether {@code parent}, winding up with it, is connected with it (s. 186(4)). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    public boolean connectedWith(CorporateTaxYear parent) {
        return Connection.connected(parent, sharesHeldBy(parent.getId()));
    }

    /**
     * {@link #connectedWith(CorporateTaxYear)}, where its own wind-up ({@code own}) paying out {@code payout} lists the
     * parent by class, by the shares that listing gives ({@link #sharesHeldBy(CorporationId, WindUpYear,
     * Money)}).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    public boolean connectedWith(CorporateTaxYear parent, WindUpYear own, Money payout) {
        return Connection.connected(parent, sharesHeldBy(parent.getId(), own, payout));
    }

    private static final ShareClassId WHOLE = ShareClassId.of("common");

    public Optional<Money> findSharesPaidUpCapital() {
        return Optional.ofNullable(sharesPaidUpCapital);
    }

    /** Its dividends given with s. 112(3.01)'s facts, all its holdings'. */
    public List<DividendOnShares> dividends() {
        return holdings.stream().flatMap(h -> h.getDividends().stream()).toList();
    }

    /**
     * Shares of the subsidiary it last acquired on one day (s. 112(3.01)(b), share by share), and the dividends received
     * on them.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Holding {
        /** How many: the winding-up's dividends on them their part of its (s. 84(2), alike by share). */
        @NotNull
        @Positive
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal shares;
        /**
         * The latest day it acquired them: the winding-up 365 days or more after it, s. 112(3.01)(b) holds for them.
         * Empty: not established, so every dividend on them counts.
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
         * The dividends received on them given with s. 112(3.01)'s facts, each on its day: each counts against its loss
         * unless it, with its persons not at arm's length that day, owned 5% or less of each class of the subsidiary
         * then and the winding-up is 365 days or more after ownedSince; all come off the bump (s. 88(1)(d)(i.1)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @Builder.Default
        List<@Valid @NotNull DividendOnShares> dividends = List.of();

        public Optional<LocalDate> findOwnedSince() {
            return Optional.ofNullable(ownedSince);
        }
    }

    /**
     * A subsidiary's investments at the time its parent last acquired control of it, which the bump on their cost to
     * the parent reads (s. 88(1)(d)(ii): A, and B's first figure).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class LastAcquiredControl {
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @NotNull
        @PositiveOrZero
        Money investmentsFairMarketValue;

        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @NotNull
        @PositiveOrZero
        Money investmentsCostAmount;
    }
}
