package com.jagsits.financial.estate;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * One run's estates' T3s: each estate's return in its taxation year with the wind-ups, filed once for the asking, and
 * its tax on its other income alone.
 */
@RequiredArgsConstructor
final class EstateReturns {

    private final RunContext context;
    private final EstateIncomeTaxCalculator estateIncomeTaxCalculator;

    /** The request's prices, its T3s'. */
    private final InflationIndex inflation;

    /**
     * The estate's T3 with the wind-ups' {@code dividends}, its other income (line 12) and its gifts, for its
     * taxation year with the wind-ups, and its {@code capitalGains} on the shares (Schedule 1, a net loss
     * negative): a graduated rate estate's, resident where the deceased was, its prices the request's. The year
     * ends as the request's estate gives it; else the twelve months from the death holding the last closing
     * (closingsYearEnds), within its first three (the estate a graduated rate estate throughout, s. 248(1)
     * "graduated rate estate" (a), no more than 36 months after the death). Its gifts are those the deceased's
     * returns beside it, {@code finalReturns}, leave (s. 118.1(1) "total charitable gifts" (c)(ii), "to the extent
     * it is not otherwise included"), the request's claim taken to them.
     */
    EstateIncomeTaxRequest estateReturnRequest(
            PersonId person,
            Province province,
            List<WindUpPaidOut> dividends,
            Money capitalGains,
            PersonalTaxResponse finalReturns) {
        var death = context.deathOf(person).orElseThrow();
        var estate = estate(person);
        Money donations =
                estate.map(SharesAtDeathCalculator.Estate::getDonations).orElse(Money.ZERO);
        Money claimedByTheDeceased = estateGiftsDeducted(person, finalReturns);
        return EstateIncomeTaxRequest.builder()
                .year(estateYear(person))
                .inflationRate(context.request().getInflationRate())
                .prices(InflationIndexRequest.of(inflation))
                .province(province)
                .trustType(EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE)
                .dateOfDeath(death)
                .taxYearEnd(closingsYearEnds(person))
                .otherIncome(otherIncome(person))
                .capitalGains(capitalGains)
                .eligibleDividends(dividends.stream()
                        .map(WindUpPaidOut::eligibleDividend)
                        .reduce(
                                estate(person)
                                        .map(SharesAtDeathCalculator.Estate::getEligibleDividends)
                                        .orElse(Money.ZERO),
                                Money::plus))
                .nonEligibleDividends(dividends.stream()
                        .map(WindUpPaidOut::nonEligibleDividend)
                        .reduce(
                                estate(person)
                                        .map(SharesAtDeathCalculator.Estate::getNonEligibleDividends)
                                        .orElse(Money.ZERO),
                                Money::plus))
                .donations(donations)
                .donationsClaimedByTheDeceased(claimedByTheDeceased)
                .donationsClaimed(estate.flatMap(SharesAtDeathCalculator.Estate::findDonationsClaimed)
                        .map(claimed -> claimed.min(donations.minus(claimedByTheDeceased)))
                        .orElse(null))
                .build();
    }

    /**
     * Of the estate's gifts, those the deceased's returns deducted (s. 118.1(1) "total charitable gifts" (c)(i)(C)):
     * the year before's, as the request's estate gives them, and what {@code finalReturns} claim of the estateGifts
     * the request brings to them, as their response carries the rest forward; none where the request gives no
     * estate, whose T3 then has no gifts.
     */
    private Money estateGiftsDeducted(PersonId person, PersonalTaxResponse finalReturns) {
        var estate = estate(person);
        if (estate.isEmpty()) {
            return Money.ZERO;
        }
        Money brought = context.request().getFinalReturns().getPeople().stream()
                .filter(p -> p.getId().equals(person))
                .map(PersonalTaxRequest.Taxpayer::getEstateGifts)
                .findFirst()
                .orElse(Money.ZERO);
        Money left = finalReturns.carriedForward().estateGifts().getOrDefault(person, Money.ZERO);
        return estate.get().getDonationsClaimedInYearBefore().plus(brought.minus(left));
    }

    /**
     * The estate's T3 for {@code request}, filed once: its gifts claimed as the request's estate gives, else as the
     * estate T3 calculator chooses, nothing else to elect on (no payouts, losses, foreign tax).
     */
    EstateIncomeTax estateReturn(EstateIncomeTaxRequest request) {
        var filed = context.asking().estateReturnsCache.get(request);
        if (filed == null) {
            filed = estateIncomeTaxCalculator.calculate(request);
            context.asking().estateReturnsCache.put(request, filed);
            context.asking().tables = context.asking().tables.plus(filed.tax().tables());
        }
        return filed;
    }

    /**
     * The same, for a search's trial (LossCarriedBackChosen): a hit where the asking filed it before, but nothing
     * kept for the asking while the rules choose so a search over thousands of trial losses cannot outgrow the heap.
     */
    EstateIncomeTax estateReturnTried(EstateIncomeTaxRequest request) {
        var filed = context.asking().estateReturnsCache.get(request);
        if (filed != null) {
            return filed;
        }
        if (!context.choosing()) {
            return estateReturn(request);
        }
        return estateIncomeTaxCalculator.calculate(request);
    }

    /**
     * The last day of the estate's taxation year with the wind-ups: the request's estate's; else the twelve months
     * from the death holding the last closing (SharesAtDeathRequest.closingsYearEndOf).
     */
    LocalDate closingsYearEnds(PersonId person) {
        return context.request().closingsYearEndOf(person).orElseThrow();
    }

    /** The year the estate's taxation year with the wind-ups ends in, whose tables its T3 is under. */
    private Year estateYear(PersonId person) {
        return Year.from(closingsYearEnds(person));
    }

    /** The estate's other income in its first year (the CPP death benefit, s. 56(1)(a.1)), apart from the shares'. */
    private Money otherIncome(PersonId person) {
        return estate(person)
                .map(SharesAtDeathCalculator.Estate::getOtherIncome)
                .orElse(Money.ZERO);
    }

    /**
     * Whether {@code person}'s estate has gifts its T3 may claim (Schedule 9, s. 118.1(1) "total charitable gifts"
     * (c)(ii)): its claim's limit then moves with its income ({@link #estateReturnRequest}).
     */
    boolean hasGifts(PersonId person) {
        return estate(person)
                .map(SharesAtDeathCalculator.Estate::getDonations)
                .filter(Money::isPositive)
                .isPresent();
    }

    /** The request's estate of {@code person}, where it gives one. */
    private Optional<SharesAtDeathCalculator.Estate> estate(PersonId person) {
        return context.request().getEstates().stream()
                .filter(e -> e.getDeceasedId().equals(person))
                .findFirst();
    }

    /**
     * The estate's tax on its other income alone, the dividends it received in the year before the wind-ups with
     * it: what the shares' wind-up dividends aren't charged for. Its gifts are those the household's returns
     * without the shares leave, {@code withoutShares}: the same filing for every way and route.
     */
    Money otherIncomeTax(PersonId person, Province province, PersonalTaxResponse withoutShares) {
        var estate = estate(person);
        if (estate.isEmpty()
                || (!estate.get().getOtherIncome().isPositive()
                        && !estate.get().getEligibleDividends().isPositive()
                        && !estate.get().getNonEligibleDividends().isPositive())) {
            return Money.ZERO;
        }
        return context.asking()
                .otherIncomeTaxCache
                .computeIfAbsent(
                        person,
                        _ -> estateReturn(estateReturnRequest(person, province, List.of(), Money.ZERO, withoutShares))
                                .tax()
                                .totalTax());
    }

    /** Rounding noise on the estate's T3 moved by capital gains in {@code province}. */
    WorkingMoney gainsNoise(Province province) {
        return DefaultSharesAtDeathCalculator.estateGainsNoise(estateIncomeTaxCalculator, province);
    }

    /** Rounding noise on the estate's T3 moved by taxable dividends in {@code province}. */
    WorkingMoney dividendsNoise(Province province) {
        return DefaultSharesAtDeathCalculator.estateDividendsNoise(estateIncomeTaxCalculator, province);
    }

    /** Rounding noise on the estate's T3 moved by charitable gifts in {@code province}. */
    WorkingMoney giftsNoise(Province province) {
        return DefaultSharesAtDeathCalculator.estateGiftsNoise(estateIncomeTaxCalculator, province);
    }

    /** Rounding noise on the estate's T3 moved by gains and gifts in {@code province}. */
    WorkingMoney lossCarryBackNoise(Province province) {
        return gainsNoise(province).plus(giftsNoise(province));
    }

    /** Widest flat cent-rounding step on the estate's T3 donation credit in {@code province}. */
    Money giftRoundingStep(Province province) {
        return estateIncomeTaxCalculator.solverBounds(province).giftRoundingStep();
    }
}
