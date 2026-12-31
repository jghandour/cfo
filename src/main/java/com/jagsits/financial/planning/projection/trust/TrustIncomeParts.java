package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.personal.tax.EstateT3Slip;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A trust's year's T3 slips' parts of their payouts that are of its income (EstateT3Slip.incomePayable), by slip and
 * kind, where its payouts passed its income; none elsewhere, each payout then the beneficiary's income whole.
 *
 * @param share the T3's one share of a payout on no slip (GraduatedRateEstateTax.incomeShareOfPayouts): one weighed
 *     before it is allocated, what the trust keeps, a loss
 */
@Builder
record TrustIncomeParts(Map<Slip, Part> parts, Rate share) {

    static final TrustIncomeParts WHOLE =
            builder().parts(Map.of()).share(Rate.ONE).build();

    /** Past Rate's places a share found from cents can't be told apart. */
    private static final BigDecimal SAME_SHARE = new BigDecimal("1e-12");

    TrustIncomeParts {
        parts = Map.copyOf(parts);
        requireNonNull(share);
    }

    /** A slip but s. 75(2)'s and a kind of its payouts. */
    @Builder
    record Slip(RecipientId taxpayerId, boolean thatDeath, TaxCharacter kind) {

        Slip {
            requireNonNull(taxpayerId);
            requireNonNull(kind);
        }

        static Slip of(PartyId taxpayerId, boolean thatDeath, TaxCharacter kind) {
            return of(RecipientId.of(taxpayerId), thatDeath, kind);
        }

        /** The slip of an allocation's recipient, as the T3 request names them. */
        static Slip of(RecipientId taxpayerId, boolean thatDeath, TaxCharacter kind) {
            return builder()
                    .taxpayerId(taxpayerId)
                    .thatDeath(thatDeath)
                    .kind(kind)
                    .build();
        }

        static Slip of(PartyId taxpayerId, boolean thatDeath, DividendType type) {
            return of(
                    taxpayerId,
                    thatDeath,
                    type == DividendType.ELIGIBLE
                            ? TaxCharacter.TRUST_ELIGIBLE_DIVIDEND
                            : TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND);
        }
    }

    /**
     * @param part    the slip's part of the kind that is of the trust's income
     * @param payouts the slip's payouts of the kind, as its allocation gave them
     */
    @Builder
    record Part(Money part, Money payouts) {

        Part {
            requireNonNull(part);
            requireNonNull(payouts);
        }

        /** Whether {@code other}'s part is the same share of its payouts: part over payouts, exactly. */
        private boolean sameShare(@Nullable Part other) {
            if (other == null) {
                return false;
            }
            if (payouts.isZero() || other.payouts.isZero()) {
                // part × other's payouts = other's part × payouts, one side nil.
                return (payouts.isZero() || other.part.isZero()) && (other.payouts.isZero() || part.isZero());
            }
            return share().equals(other.share());
        }

        private Ratio share() {
            return payouts.isPositive() ? Ratio.of(part, payouts) : Ratio.of(part.negate(), payouts.negate());
        }
    }

    /** The kinds of a payout as the projection books them, each with its allocation's and slip's figure. */
    private static final List<Kind> KINDS = List.of(
            Kind.builder()
                    .character(TaxCharacter.TRUST_INCOME)
                    .paid(EstateIncomeTaxRequest.Allocation::getOtherIncome)
                    .ofIncome(EstateT3Slip.IncomePayable::otherIncome)
                    .build(),
            Kind.builder()
                    .character(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND)
                    .paid(EstateIncomeTaxRequest.Allocation::getEligibleDividends)
                    .ofIncome(EstateT3Slip.IncomePayable::eligibleDividends)
                    .build(),
            Kind.builder()
                    .character(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND)
                    .paid(EstateIncomeTaxRequest.Allocation::getNonEligibleDividends)
                    .ofIncome(EstateT3Slip.IncomePayable::nonEligibleDividends)
                    .build(),
            Kind.builder()
                    .character(TaxCharacter.TRUST_CAPITAL_GAIN)
                    .paid(EstateIncomeTaxRequest.Allocation::getCapitalGains)
                    .ofIncome(EstateT3Slip.IncomePayable::capitalGains)
                    .build(),
            Kind.builder()
                    .character(TaxCharacter.INTEREST)
                    .paid(EstateIncomeTaxRequest.Allocation::getForeignIncome)
                    .ofIncome(EstateT3Slip.IncomePayable::foreignIncome)
                    .build());

    @Builder
    private record Kind(
            TaxCharacter character,
            Function<EstateIncomeTaxRequest.Allocation, Money> paid,
            Function<EstateT3Slip.IncomePayable, Money> ofIncome) {}

    /** Each slip's parts as the T3 wrote them, its slips in its request's allocations' order. */
    static TrustIncomeParts of(EstateIncomeTaxRequest request, GraduatedRateEstateTax tax) {
        var allocations = request.getAllocations();
        var parts = new HashMap<Slip, Part>();
        boolean passed = false;
        for (int i = 0; i < allocations.size(); i++) {
            var allocation = allocations.get(i);
            var payable = tax.slips().get(i).incomePayable();
            if (payable == null || allocation.getRecipientId() == null) {
                continue;
            }
            for (var kind : KINDS) {
                var part = Part.builder()
                        .part(kind.ofIncome().apply(payable))
                        .payouts(kind.paid().apply(allocation))
                        .build();
                passed |= part.part().isLessThan(part.payouts());
                parts.put(
                        Slip.of(
                                allocation.getRecipientId(),
                                allocation.isIndividualWhoseDeathIsThatDeath(),
                                kind.character()),
                        part);
            }
        }
        Rate share = tax.incomeShareOfPayouts();
        return passed || share.compareTo(Rate.ONE) < 0
                ? builder().parts(parts).share(share).build()
                : WHOLE;
    }

    /**
     * The same parts of the payouts, slip by slip: each part's share of its payouts the same, as a round reads them
     * (the payouts themselves may differ between rounds).
     */
    boolean same(TrustIncomeParts other) {
        if (!parts.keySet().equals(other.parts.keySet())
                || share.minus(other.share).value().abs().compareTo(SAME_SHARE) > 0) {
            return false;
        }
        return parts.entrySet().stream().allMatch(e -> e.getValue().sameShare(other.parts.get(e.getKey())));
    }

    /** Whether its payouts passed its income, so only a part of some is. */
    @SuppressWarnings("ReferenceEquality") // WHOLE is the one instance of the whole
    boolean passed() {
        return this != WHOLE;
    }

    /**
     * The part of a payout of the slip's that is of the trust's income: of the slip's part, that of its payouts through
     * this one less that of those before it (GraduatedRateEstateTax.partOfIncome); the whole where the slip's is. A
     * payout on no slip of the T3's takes its share.
     *
     * @param before the slip's payouts of the kind before this one, in the order TrustYears.allocations adds them
     */
    Money of(Slip slip, Money before, Money paid) {
        var part = parts.get(slip);
        return part == null
                ? GraduatedRateEstateTax.partOfIncome(share, before, paid)
                : GraduatedRateEstateTax.partOfIncome(part.part(), part.payouts(), before, paid);
    }

    /** The part of a payout no slip takes (what the trust keeps, a loss) that is of the trust's income: its share. */
    Money ofNoSlip(Money paid) {
        return GraduatedRateEstateTax.partOfIncome(share, Money.ZERO, paid);
    }
}
