package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;

/**
 * Every {@link RrspRequest} the plan asks of the RRSP calculator. What no plan has is given as none: a past service
 * pension adjustment or a reversal, an employer's PRPP contributions, the pre-1995 transitional premiums, a group plan
 * amount carried in, contributions of the first 60 days (a plan's contributions are deductible for the year they're
 * paid in), a business's, a rental's or support's earned income, and a fund's payments to an earlier annuitant (a
 * plan's deaths are on December 31).
 */
public final class RrspRequests {

    private RrspRequests() {}

    /**
     * The person's RRSP year at the start as the projection first asks it: the room, unused contributions and
     * undeducted premiums their last notice of assessment carries in (the start year's new room is in the room given,
     * so no last year's earned income), the Home Buyers' Plan's and the Lifelong Learning Plan's periods at the start,
     * and the plan's wages past the published dollar limits.
     */
    public static RrspRequest pageRequest(Taxpayer person, Year year, InflationIndexRequest wages) {
        var opening = person.getOpening();
        return base(person, year, person.provinceIn(year))
                .unusedRoom(opening.getRrspRoom())
                .unusedContributions(opening.getUnusedRrspContributions())
                .undeductedPremiums(opening.findUndeductedRrspPremiums().orElse(null))
                .homeBuyersPlan(RepaymentPlanOpenings.homeBuyersPlan(opening))
                .lifelongLearningPlan(RepaymentPlanOpenings.lifelongLearningPlan(opening))
                .wages(wages)
                .build();
    }

    /** The person's year as carried in, for the book to add what the year books. */
    static RrspRequest.RrspRequestBuilder forYear(LocalDate birthDate, Province province, Year year, Carried carried) {
        return base(birthDate, year, province)
                .unusedRoom(carried.unusedRoom())
                .unusedContributions(carried.unusedContributions())
                .undeductedPremiums(carried.undeductedPremiums())
                .lastYearEarnedIncome(carried.lastYearEarnedIncome())
                .lastYearPensionAdjustment(carried.lastYearPensionAdjustment())
                .earnedIncome(carried.earnedIncome())
                .pensionAdjustment(carried.pensionAdjustment())
                .wages(carried.wages());
    }

    /** One withdrawal from an RRSP, for what is withheld on it where the person lives that day (Reg. 100(4)(b)). */
    static RrspRequest withdrawalOn(LocalDate birthDate, Province province, LocalDate date, Money amount) {
        return base(birthDate, Year.from(date), province)
                .withdrawals(List.of(RrspRequest.OrdinaryWithdrawal.builder()
                        .date(date)
                        .amount(amount)
                        .spousal(false)
                        .build()))
                .build();
    }

    /** A fund's payments of a year, the last the one asked about, for what is withheld on it (Reg. 103(6)(d.1)). */
    static RrspRequest rrifPaymentsOn(
            LocalDate birthDate,
            Province province,
            LocalDate date,
            Money minimumAmount,
            List<RrspRequest.RrifPayment> payments) {
        return base(birthDate, Year.from(date), province)
                .rrifs(List.of(rrif(minimumAmount, payments)))
                .build();
    }

    /**
     * An annuitant's year of payments out of plans that are spousal plans of one contributor (s. 146(8.3),
     * 146.3(5.1)); with none, the times of the year a payment would be attributed.
     */
    static RrspRequest spousalYear(
            Taxpayer annuitant,
            Year year,
            RrspRequest.SpousalPlans spousalPlans,
            List<RrspRequest.Withdrawal> withdrawals,
            List<RrspRequest.Rrif> rrifs) {
        return base(annuitant, year, annuitant.provinceIn(year))
                .spousalPlans(spousalPlans)
                .withdrawals(withdrawals)
                .rrifs(rrifs)
                .build();
    }

    static RrspRequest.Rrif rrif(Money minimumAmount, List<RrspRequest.RrifPayment> payments) {
        return RrspRequest.Rrif.builder()
                .minimumAmount(minimumAmount)
                .paidToEarlierAnnuitant(Money.ZERO)
                .payments(payments)
                .build();
    }

    /**
     * What the plan books of s. 146(1) "earned income": pay and an employer's benefits ((a)(i)) and a CPP disability
     * pension ((b.1)).
     */
    static RrspRequest.EarnedIncome earnedIncome(Money employment, Money cppDisability) {
        return earnedIncome(employment, cppDisability, Money.ZERO);
    }

    static RrspRequest.EarnedIncome earnedIncome(Money employment, Money cppDisability, Money netRentalIncome) {
        return earnedIncome(employment, cppDisability, netRentalIncome, Money.ZERO, Money.ZERO);
    }

    static RrspRequest.EarnedIncome earnedIncome(
            Money employment, Money cppDisability, Money netRentalIncome, Money businessIncome, Money businessLoss) {
        return RrspRequest.EarnedIncome.builder()
                .employment(employment)
                .cppDisability(cppDisability)
                .business(businessIncome)
                .rentalAndRoyalties(netRentalIncome.atLeastZero())
                .supportAndOther(Money.ZERO)
                .businessLoss(businessLoss)
                .rentalLoss(netRentalIncome.negate().atLeastZero())
                .supportPaid(Money.ZERO)
                .build();
    }

    private static RrspRequest.RrspRequestBuilder base(Taxpayer person, Year year, Province province) {
        return base(person.getBirthDate(), year, province);
    }

    private static RrspRequest.RrspRequestBuilder base(LocalDate birthDate, Year year, Province province) {
        return RrspRequest.builder()
                .year(year)
                .province(province)
                .birthDate(birthDate)
                .netPastServicePensionAdjustment(Money.ZERO)
                .pensionAdjustmentReversal(Money.ZERO)
                .transitionalPremiums(Money.ZERO)
                .transitionalPremiumsReceived(List.of())
                .groupPlanAmountLastYear(Money.ZERO)
                .contributionsAfterYear(List.of())
                .contributionsReportedLastYear(List.of())
                .prppEmployerContributions(List.of())
                .deduction(null);
    }

    /**
     * What a person's year carries in: last year's unused room, earned income and pension adjustment, the
     * contributions not yet deducted and the undeducted premiums, the year's own earned income and pension adjustment
     * (next year's limit reads them), and the plan's wages.
     */
    @Builder(toBuilder = true)
    record Carried(
            Money unusedRoom,
            Money unusedContributions,
            Money undeductedPremiums,
            RrspRequest.EarnedIncome lastYearEarnedIncome,
            Money lastYearPensionAdjustment,
            RrspRequest.EarnedIncome earnedIncome,
            Money pensionAdjustment,
            InflationIndexRequest wages) {

        Carried {
            requireNonNull(unusedRoom);
            requireNonNull(unusedContributions);
            requireNonNull(undeductedPremiums);
            requireNonNull(lastYearEarnedIncome);
            requireNonNull(lastYearPensionAdjustment);
            requireNonNull(earnedIncome);
            requireNonNull(pensionAdjustment);
            requireNonNull(wages);
        }
    }
}
