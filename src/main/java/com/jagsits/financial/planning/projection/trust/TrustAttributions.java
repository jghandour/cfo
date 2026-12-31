package com.jagsits.financial.planning.projection.trust;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse.AttributedUnder;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.household.projector.SpousalAttributionRequests;
import com.jagsits.financial.planning.investment.Distributions;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.Contribution;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Who a trust's payouts are the income of where its property was lent or transferred to it by a taxpayer whose
 * spouse is a beneficiary (s. 74.3(1)(a), for s. 74.1(1)): the spouse's income from it, through the spousal
 * attribution calculator, the contributor's; and where a taxpayer lent it to split income with another beneficiary (s.
 * 56(4.1)), the lender's.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class TrustAttributions {

    private final SpousalAttributionCalculator spousalAttribution;
    private final @Nullable Undated<PrescribedRates> prescribedRates;
    private final int designatedPersonUnderAge;
    /** What the last round's trusts earned from an account's holdings, weighed with their dividends' payouts. */
    private final TrustInvestmentIncome investments;

    TrustAttributions(SpousalAttributionCalculator spousalAttribution, int designatedPersonUnderAge) {
        this(spousalAttribution, null, designatedPersonUnderAge, TrustInvestmentIncome.NONE);
    }

    TrustAttributions(
            SpousalAttributionCalculator spousalAttribution,
            @Nullable Undated<PrescribedRates> prescribedRates,
            int designatedPersonUnderAge) {
        this(spousalAttribution, prescribedRates, designatedPersonUnderAge, TrustInvestmentIncome.NONE);
    }

    int designatedPersonUnderAge() {
        return designatedPersonUnderAge;
    }

    /**
     * These, the payouts of the corporations' dividends weighed with what the trusts' investments earned in a round.
     */
    TrustAttributions with(TrustInvestmentIncome investments) {
        return new TrustAttributions(spousalAttribution, prescribedRates, designatedPersonUnderAge, investments);
    }

    /**
     * The trust's slips' parts of their payouts that are of its income in the year (s. 104(13)(a)), as the last round's
     * T3 wrote them: none within its income.
     */
    TrustIncomeParts incomeParts(TrustId trust, Year year) {
        return investments.incomeParts(trust, year);
    }

    /** What s. 75(2) deems each contributor's of each part of the trust's income (ContributedProperty). */
    List<Map<PersonId, Money>> deemedIncomeOfThePerson(
            Trust trust, List<ContributedProperty.Part> parts, DatedPlan plan) {
        return ContributedProperty.deemedIncomeOfThePerson(trust, parts, plan, spousalAttribution);
    }

    /**
     * What s. 75(2) deems each contributor's of the trust's gain from disposing of the corporation's shares
     * (ContributedProperty).
     */
    Map<PersonId, Money> deemedCapitalGainOrLossOfThePerson(
            Trust trust, CorporationId corporation, Money gain, LocalDate date, boolean endOfDay, DatedPlan plan) {
        return deemedCapitalGainOrLossOfThePerson(
                trust,
                ContributedProperty.ShareGain.builder()
                        .corporation(corporation)
                        .gain(gain)
                        .contributedBy(date)
                        .realizedOn(date)
                        .endOfDay(endOfDay)
                        .build(),
                plan);
    }

    /**
     * What s. 75(2) deems each contributor's of a gain or loss on shares bought by contributions made by
     * {@code shareGain.contributedBy()}, realized on {@code shareGain.realizedOn()} (ContributedProperty).
     */
    Map<PersonId, Money> deemedCapitalGainOrLossOfThePerson(
            Trust trust, ContributedProperty.ShareGain shareGain, DatedPlan plan) {
        return ContributedProperty.deemedCapitalGainOrLossOfThePerson(trust, shareGain, plan, spousalAttribution);
    }

    /**
     * What s. 75(2) deems the transferor's of each part of the trust's income that may be from the account holdings
     * they gave it, as the spousal attribution calculator answers, by their names.
     */
    Map<String, Money> deemedIncomeOfThePerson(
            Trust trust,
            PersonId transferor,
            List<SpousalAttributionRequest.IncomeOrLoss> parts,
            Year year,
            DatedPlan plan) {
        return transferred(
                        plan.contributionTerms()
                                .transferredTerms(trust, transferor)
                                .withIncomesOrLosses(parts),
                        year)
                .deemedIncomeOfThePerson();
    }

    /**
     * What s. 75(2) deems the transferor's of each part of the trust's capital gains or losses that may be from
     * disposing of the account holdings they gave it, as the spousal attribution calculator answers, by their
     * names.
     */
    Map<String, Money> deemedCapitalGainOrLossOfThePerson(
            Trust trust,
            PersonId transferor,
            List<SpousalAttributionRequest.IncomeOrLoss> parts,
            Year year,
            DatedPlan plan) {
        return transferred(
                        plan.contributionTerms()
                                .transferredTerms(trust, transferor)
                                .withCapitalGainsOrLosses(parts),
                        year)
                .deemedCapitalGainOrLossOfThePerson();
    }

    private SpousalAttributionResponse.Contributed transferred(
            SpousalAttributionRequest.Contributed property, Year year) {
        return getRequired(
                spousalAttribution
                        .calculate(SpousalAttributionRequests.forTrust(year, List.of(property)))
                        .lentOrTransferredProperty(),
                property.getProperty());
    }

    /**
     * The year's payouts (s. 75(2)'s already taken out), each spouse beneficiary's income from what each contributor
     * lent or transferred moved to the contributor as s. 74.3(1)(a) weighs the year (the spouse's payouts and the
     * trust's income from the property, both the year's), then each loan's part s. 56(4.1) makes its lender's.
     *
     * @param received the dividends the trust received in the year, one receipt per payer, day and type: the interest
     *     is kept back out of them (TrustPayouts.netOfInterest)
     */
    List<TrustPayout> of(
            Trust trust,
            Year year,
            List<TrustPayout> payouts,
            List<TrustReceipt> received,
            DatedPlan plan,
            Map<CorporationId, TosiFree> free) {
        var incomes = TrustPayouts.incomeByPayer(trust, year, received, plan);
        return new DividendAttributions(trust, year, received, plan, free, incomes).apply(payouts);
    }

    /** What s. 56(4.1)(c) deems the lender's of each payout for one loan (nil where it isn't asked), in their order. */
    @Builder
    private record LentToSplitIncome(PersonId lender, List<Money> creditorsIncome) {
        LentToSplitIncome {
            creditorsIncome = List.copyOf(creditorsIncome);
        }
    }

    /**
     * These payouts, each loan's part of each moved to its lender. Every loan's is measured on the same payouts (s.
     * 56(4.1)(c): "any income of the particular individual ... from the property", each loan's own property), so none
     * depends on another's or on their order; what stays the beneficiary's is what's left, at least nil.
     */
    private static List<TrustPayout> movedToLenders(List<TrustPayout> payouts, List<LentToSplitIncome> lent) {
        var result = new ArrayList<TrustPayout>();
        for (int i = 0; i < payouts.size(); i++) {
            var p = payouts.get(i);
            Money left = p.amount();
            for (var loan : lent) {
                Money part = loan.creditorsIncome().get(i).min(left);
                if (part.isPositive()) {
                    result.add(p.toBuilder()
                            .taxpayerId(loan.lender())
                            .attributedBy(TrustPayout.AttributedBy.SUBSECTION_56_4_1)
                            .amount(part)
                            .build());
                    left = left.minus(part);
                }
            }
            result.add(p.toBuilder().amount(left).build());
        }
        return result.stream().filter(p -> p.amount().isPositive()).toList();
    }

    /**
     * s. 74.3(1) on the payouts out of the investments of a trust funded from an account: each designated person's in
     * respect of the account's owner (s. 74.5(5)) income from its holdings, the lesser of their payouts (s. 12(1)(m),
     * s. 75(2)'s taken out) and their share of the trust's income from the holdings that s. 75(2) doesn't make the
     * owner's, is the owner's for s. 74.1 ((a)): a spouse's under s. 74.1(1), a minor's under s. 74.1(2); and a
     * spouse's gains designated to them, to the trust's gains over losses from the holdings, the owner's for s. 74.2
     * ((b); a minor has none, s. 74.2 reaching only a spouse). Each on a T3 slip in the owner's name.
     */
    List<TrustInvestments.Payout> ofInvestments(
            Year year,
            List<TrustInvestments.Payout> payouts,
            TrustInvestments.Earned earned,
            TrustInvestmentIncome.ByTransferor dividends,
            DatedPlan plan) {
        var result = payouts;
        for (var transferred : earned.transferred()) {
            result = ofInvestments(year, payouts, result, transferred, dividends.of(transferred.transferor()), plan);
        }
        return result;
    }

    /**
     * One transferor's s. 74.3(1) on the payouts as they stand after another's: what s. 74.1 has made another's
     * income is no longer the designated person's to be deemed this one's (docs/model/trusts.md, Readings).
     *
     * @param payouts the year's payouts before s. 74.3 moved any: (a)(ii)(B)'s
     */
    private List<TrustInvestments.Payout> ofInvestments(
            Year year,
            List<TrustInvestments.Payout> payouts,
            List<TrustInvestments.Payout> standing,
            TrustInvestments.Transferred transferred,
            TrustInvestmentIncome.Of dividends,
            DatedPlan plan) {
        var owner = transferred.transferor();
        var recipients = payouts.stream()
                .filter(p -> ownPayout(p) && !p.personId().equals(owner))
                .map(p -> p.personId().requirePerson())
                .distinct()
                .toList();
        var fromHoldings = transferred("holdings", incomeFromHoldings(transferred));
        var fromDividends = transferred("dividends", dividends.fromProperty())
                .withEligibleDividendsReceived(dividends.eligibleDividendsReceived())
                .withNonEligibleDividendsReceived(dividends.nonEligibleDividendsReceived());
        Money gains = transferred.gainsFromProperty();
        var result = standing;
        for (var recipient : recipients) {
            boolean minor = isDependant(recipient, plan);
            var request = periods(year, owner, recipient, plan);
            if (request.build().getAttributionPeriods().isEmpty()) {
                continue;
            }
            var theirs = result.stream()
                    .filter(p -> ownPayout(p) && p.personId().equals(recipient))
                    .toList();
            // Weighed on that side (TrustAttributions.of): the others' income from the trust, theirs from the
            // dividends' payouts too, and the recipient's from those; this side's part of the one lesser.
            Money others = Money.sum(recipients.stream()
                            .filter(other -> !other.equals(recipient) && designatedThroughout(other, owner, year, plan))
                            .flatMap(other -> payouts.stream()
                                    .filter(p -> ownPayout(p) && p.personId().equals(other)))
                            .map(TrustAttributions::included)
                            .toList())
                    .plus(dividends.of(recipient))
                    .plus(Money.sum(dividends.included().keySet().stream()
                            .filter(other -> !other.equals(recipient) && designatedThroughout(other, owner, year, plan))
                            .map(dividends::of)
                            .toList()));
            var earnings = new ArrayList<SpousalAttributionRequest.Earned>(theirs.size());
            theirs.forEach(p -> earnings.add(SpousalAttributionRequest.Earned.builder()
                    .date(year.atDay(year.length()))
                    .amounts(PropertyIncome.builder()
                            .interestAndInvestmentIncome(p.interest())
                            .eligibleDividends(p.eligibleDividends())
                            .nonEligibleDividends(p.nonEligibleDividends())
                            .trustCapitalGains(minor ? Money.ZERO : p.capitalGains())
                            .build())
                    .build()));
            request.earnings(earnings);
            request.trust(SpousalAttributionRequest.ThroughTrust.builder()
                    .lentOrTransferredProperty(List.of(fromHoldings, fromDividends))
                    .otherDesignatedPersonsIncome(others)
                    .gainsFromProperty(gains.atLeastZero())
                    .lossesFromProperty(gains.negate().atLeastZero())
                    .build());
            var moved = spousalAttribution.calculate(request.build()).transferor();
            result = movedTo(owner, theirs, moved, moved.getTrustCapitalGains(), result);
        }
        return result;
    }

    /**
     * The part of the account a spouse of its owner funded (Funders, at the transfer) is property the spouse
     * transferred to the owner and, through the owner, to the trust (s. 74.3(1): "indirectly ... by any other means
     * whatever"). Its transfer reaches the trust through s. 74.3(1) (s. 74.5(9)), the owner and a minor the owner's
     * doesn't reach designated persons in respect of the funder: for s. 74.1, (a) fixes their income from the funder's
     * share of the holdings as its lesser, so what s. 75(2) or s. 74.3 makes the owner's of the income goes no further.
     * The gains and losses s. 75(2) makes the owner's are from dispositions of the property, for the funder's share the
     * funder's by s. 74.2(1) (docs/model/trusts.md). Each on a T3 slip in the funder's name.
     *
     * @param before the year's payouts before s. 74.3 moved any: (a)(ii)(B)'s
     */
    List<TrustInvestments.Payout> ofFunders(
            Year year,
            List<TrustInvestments.Payout> before,
            List<TrustInvestments.Payout> payouts,
            TrustInvestments.Earned earned,
            DatedPlan plan,
            List<AccountsYear> accounts) {
        var result = payouts;
        for (var transferred : earned.transferred()) {
            result = ofFunders(year, before, result, transferred, plan, accounts);
        }
        return result;
    }

    /**
     * One transferor's funders' (ofFunders), on the payouts as they stand: each figure whole, with the holding of the
     * funders' parts (funders()).
     */
    private List<TrustInvestments.Payout> ofFunders(
            Year year,
            List<TrustInvestments.Payout> before,
            List<TrustInvestments.Payout> payouts,
            TrustInvestments.Transferred earned,
            DatedPlan plan,
            List<AccountsYear> accounts) {
        return new FunderAttributions(year, before, earned, incomeFromHoldings(earned), plan).apply(payouts, accounts);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private final class FunderAttributions {

        private final Year year;
        private final List<TrustInvestments.Payout> before;
        private final TrustInvestments.Transferred earned;
        private final PropertyIncome fromHoldings;
        private final DatedPlan plan;

        List<TrustInvestments.Payout> apply(List<TrustInvestments.Payout> payouts, List<AccountsYear> accounts) {
            var owner = earned.transferor();
            var result = payouts;
            Money ownersGains = sum(
                    payouts.stream()
                            .filter(p -> p.taxpayerId().equals(owner) && p.contributors())
                            .toList(),
                    TrustInvestments.Payout::capitalGains);
            for (var funded : earned.fundedBy().entrySet()) {
                var funder = funded.getKey();
                // A nil part's requests answer nil: skipping it only saves the calls.
                if (funder.personId().equals(owner)
                        || !funded.getValue().isPositive()
                        || plan.request().findTaxpayer(funder.personId()).isEmpty()) {
                    continue;
                }
                if (periods(year, funder.personId(), owner, plan)
                        .build()
                        .getAttributionPeriods()
                        .isEmpty()) {
                    continue;
                }
                var directLoan = funder.findLoanId()
                        .map(loanId -> directLoan(loanId, year, plan, accounts))
                        .orElse(null);
                var holding = funders(earned.fundedBy(), funder, plan);
                result = ownersGains(funder.personId(), directLoan, ownersGains, holding, result);
                result = ownersPayouts(funder.personId(), directLoan, holding, result);
                result = minorsOf(funder.personId(), directLoan, holding, result);
            }
            return result;
        }

        /**
         * Of the gains and losses s. 75(2) makes the owner's of the payouts and of what the trust keeps ({@code gains},
         * all of them), the funder's part of the holding: the owner's from dispositions of property the funder
         * transferred to them (s. 75(2) names the property), the funder's by s. 74.2(1). Its income isn't: s.
         * 74.3(1)(a) fixes it for s. 74.1 (ofFunders).
         */
        private List<TrustInvestments.Payout> ownersGains(
                PersonId funder,
                SpousalAttributionRequest.@Nullable DirectLoan directLoan,
                Money gains,
                SpousalAttributionRequest.Holding holding,
                List<TrustInvestments.Payout> payouts) {
            if (gains.isZero()) {
                return payouts;
            }
            var owner = earned.transferor();
            var theirs = payouts.stream()
                    .filter(p -> p.taxpayerId().equals(owner) && p.contributors())
                    .toList();
            var request = periods(year, funder, owner, plan)
                    .earnings(List.of(SpousalAttributionRequest.Earned.builder()
                            .date(year.atDay(year.length()))
                            .amounts(PropertyIncome.builder()
                                    .sharesGainOrLoss(gains)
                                    .build())
                            .holding(holding)
                            .loan(directLoan)
                            .build()));
            var moved = spousalAttribution.calculate(request.build()).transferor();
            return movedTo(funder, theirs, moved, moved.getSharesGainOrLoss(), payouts);
        }

        /**
         * s. 74.3(1) on the owner's own payouts, the owner a designated person in respect of the funder: (a)'s lesser
         * with the funder's part of the trust's income from the holdings, (b)'s with their part of its gains from them.
         * Where a direct spousal loan funded the holdings (s. 74.5(9)), s. 74.5(2) keeps both income and gains with the
         * owner.
         */
        private List<TrustInvestments.Payout> ownersPayouts(
                PersonId funder,
                SpousalAttributionRequest.@Nullable DirectLoan directLoan,
                SpousalAttributionRequest.Holding holding,
                List<TrustInvestments.Payout> payouts) {
            var owner = earned.transferor();
            var theirs = payouts.stream()
                    .filter(p -> ownPayout(p) && p.personId().equals(owner))
                    .toList();
            if (theirs.isEmpty()) {
                return payouts;
            }
            Money others = Money.sum(before.stream()
                    .filter(p -> ownPayout(p)
                            && !p.personId().equals(owner)
                            && !p.personId().equals(funder)
                            && designatedThroughout(p.personId().requirePerson(), funder, year, plan))
                    .map(TrustAttributions::included)
                    .toList());
            var request = periods(year, funder, owner, plan);
            var earnings = new ArrayList<SpousalAttributionRequest.Earned>(theirs.size());
            theirs.forEach(p -> earnings.add(SpousalAttributionRequest.Earned.builder()
                    .date(year.atDay(year.length()))
                    .amounts(PropertyIncome.builder()
                            .interestAndInvestmentIncome(p.interest())
                            .eligibleDividends(p.eligibleDividends())
                            .nonEligibleDividends(p.nonEligibleDividends())
                            .trustCapitalGains(p.capitalGains())
                            .build())
                    .build()));
            request.earnings(earnings);
            var lentOrTransferred = transferred("holdings", fromHoldings).withHolding(holding);
            boolean exempt = directLoan != null && lentForValue(directLoan, year);
            if (directLoan != null) {
                lentOrTransferred = lentOrTransferred.withLoan(trustLoan(directLoan));
            }
            Money gains = earned.gainsFromProperty();
            request.trust(SpousalAttributionRequest.ThroughTrust.builder()
                    .lentOrTransferredProperty(List.of(lentOrTransferred))
                    .otherDesignatedPersonsIncome(others)
                    .gainsFromProperty(exempt ? Money.ZERO : gains.atLeastZero())
                    .lossesFromProperty(exempt ? Money.ZERO : gains.negate().atLeastZero())
                    .holdingOfGainsAndLosses(holding)
                    .build());
            var moved = spousalAttribution.calculate(request.build()).transferor();
            return movedTo(funder, theirs, moved, moved.getTrustCapitalGains(), payouts);
        }

        /**
         * s. 74.3(1) on what's still a minor's of their payouts after the owner's s. 74.1(2) (all of them with the owner
         * abroad when they're paid, the rest where the owner's (ii) was the lesser): the minor, a designated person in
         * respect of the funder too, is beneficially interested in a trust the funder transferred property to through the
         * owner, so (a)'s lesser, (i) all that s. 12(1)(m) included, with the funder's part of the trust's income from
         * the holdings, the funder's by s. 74.1(2) up to what's still the minor's ("and not of that person": the
         * owner's first, docs/model/trusts.md, Conventions). The minor's payouts before s. 74.3 are one earning, what
         * other attributions already moved of them its deemedAnothersIncome. A minor has no gains s. 74.2 reaches.
         */
        private List<TrustInvestments.Payout> minorsOf(
                PersonId funder,
                SpousalAttributionRequest.@Nullable DirectLoan directLoan,
                SpousalAttributionRequest.Holding holding,
                List<TrustInvestments.Payout> payouts) {
            var minors = payouts.stream()
                    .filter(p -> ownPayout(p) && isDependant(p.personId().requirePerson(), plan))
                    .map(p -> p.personId().requirePerson())
                    .distinct()
                    .toList();
            var result = payouts;
            for (var minor : minors) {
                var request = periods(year, funder, minor, plan);
                if (request.build().getAttributionPeriods().isEmpty()) {
                    continue;
                }
                var theirs = result.stream()
                        .filter(p -> ownPayout(p) && p.personId().equals(minor))
                        .toList();
                Money others = Money.sum(before.stream()
                        .filter(p -> ownPayout(p)
                                && !p.personId().equals(minor)
                                && designatedThroughout(p.personId().requirePerson(), funder, year, plan))
                        .map(TrustAttributions::included)
                        .toList());
                var paid = before.stream()
                        .filter(p -> ownPayout(p) && p.personId().equals(minor))
                        .toList();
                request.earnings(List.of(SpousalAttributionRequest.Earned.builder()
                        .date(year.atDay(year.length()))
                        .amounts(income(paid, List.of()))
                        .deemedAnothersIncome(income(paid, theirs))
                        .build()));
                var lentOrTransferred = transferred("holdings", fromHoldings).withHolding(holding);
                if (directLoan != null) {
                    lentOrTransferred = lentOrTransferred.withLoan(trustLoan(directLoan));
                }
                request.trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(lentOrTransferred))
                        .otherDesignatedPersonsIncome(others)
                        .build());
                var moved = spousalAttribution.calculate(request.build()).transferor();
                result = movedTo(funder, theirs, moved, Money.ZERO, result);
            }
            return result;
        }
    }

    /**
     * Of the s. 104(4) day's gain from the account's holdings that s. 75(2) makes the owner's (a loss negative), each
     * funder's part of the holding is the owner's gain from disposing of property the funder transferred to them, the
     * funder's by s. 74.2(1) where the day is in its attribution period: what's the funder's, by funder.
     */
    Map<PersonId, Money> deemedOfFunders(
            PersonId owner,
            LocalDate day,
            Money ownersGain,
            Map<HouseholdFlow.Funder, Ratio> fundedBy,
            DatedPlan plan,
            List<AccountsYear> accounts) {
        if (ownersGain.isZero()) {
            return Map.of();
        }
        Year year = Year.from(day);
        var result = new LinkedHashMap<PersonId, Money>();
        for (var funded : fundedBy.entrySet()) {
            var funder = funded.getKey();
            // A nil part's request answers nil: skipping it only saves the call.
            if (funder.personId().equals(owner)
                    || !funded.getValue().isPositive()
                    || plan.request().findTaxpayer(funder.personId()).isEmpty()) {
                continue;
            }
            var directLoan = funder.findLoanId()
                    .map(loanId -> directLoan(loanId, year, plan, accounts))
                    .orElse(null);
            var request = periods(year, funder.personId(), owner, plan)
                    .earnings(List.of(SpousalAttributionRequest.Earned.builder()
                            .date(day)
                            .amounts(PropertyIncome.builder()
                                    .sharesGainOrLoss(ownersGain)
                                    .build())
                            .holding(funders(fundedBy, funder, plan))
                            .loan(directLoan)
                            .build()));
            Money moved =
                    spousalAttribution.calculate(request.build()).transferor().getSharesGainOrLoss();
            if (!moved.isZero()) {
                result.merge(funder.personId(), moved, Money::plus);
            }
        }
        return result;
    }

    /**
     * What s. 12(1)(m) includes of the payouts' income, by line (interest, dividends at their actual amount), less what
     * of it is still in {@code left}.
     */
    private static PropertyIncome income(List<TrustInvestments.Payout> payouts, List<TrustInvestments.Payout> left) {
        return PropertyIncome.builder()
                .interestAndInvestmentIncome(sum(payouts, TrustInvestments.Payout::interest)
                        .minus(sum(left, TrustInvestments.Payout::interest)))
                .eligibleDividends(sum(payouts, TrustInvestments.Payout::eligibleDividends)
                        .minus(sum(left, TrustInvestments.Payout::eligibleDividends)))
                .nonEligibleDividends(sum(payouts, TrustInvestments.Payout::nonEligibleDividends)
                        .minus(sum(left, TrustInvestments.Payout::nonEligibleDividends)))
                .build();
    }

    /**
     * The holding the funders' money bought of the account (Funders, at the transfer): each funder's part by a unique
     * name ({@link #partName}), weighed by their share, in the plan's order of people with gifts before loans (a cent's
     * tie goes to the part listed first, docs/model/conventions.md); the funder's own the property's.
     */
    private static SpousalAttributionRequest.Holding funders(
            Map<HouseholdFlow.Funder, Ratio> fundedBy, HouseholdFlow.Funder funder, DatedPlan plan) {
        var ordered = new LinkedHashSet<HouseholdFlow.Funder>();
        plan.timeline().people().forEach(person -> {
            var gift = HouseholdFlow.Funder.of(person.getId());
            if (fundedBy.containsKey(gift)) {
                ordered.add(gift);
            }
            fundedBy.keySet().stream()
                    .filter(f -> f.personId().equals(person.getId()) && f.loanId() != null)
                    .forEach(ordered::add);
        });
        ordered.addAll(fundedBy.keySet());
        BigInteger lcm = BigInteger.ONE;
        for (Ratio r : fundedBy.values()) {
            BigInteger d = r.denominator();
            if (!d.equals(BigInteger.ONE)) {
                lcm = lcm.divide(lcm.gcd(d)).multiply(d);
            }
        }
        var parts = new LinkedHashMap<String, BigDecimal>();
        for (var each : ordered) {
            var share = fundedBy.get(each);
            if (share != null) {
                parts.put(partName(each), new BigDecimal(share.numerator().multiply(lcm.divide(share.denominator()))));
            }
        }
        return SpousalAttributionRequest.Holding.builder()
                .parts(parts)
                .propertysParts(List.of(partName(funder)))
                .build();
    }

    private static String partName(HouseholdFlow.Funder funder) {
        return funder.findLoanId()
                .map(loan -> funder.personId().value() + ":" + loan.value())
                .orElseGet(() -> funder.personId().value());
    }

    private SpousalAttributionRequest.DirectLoan directLoan(
            SpousalLoanId loanId, Year year, DatedPlan plan, List<AccountsYear> accounts) {
        SpousalLoan loan = plan.request().getSpousalLoans().stream()
                .filter(l -> l.getId().equals(loanId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Unknown spousal loan: " + loanId));
        Year startYear = plan.timeline().getStartYear();
        boolean preStartMissed = loan.getDate().isBefore(plan.timeline().startDate())
                && loan.getMissedInterestYears().stream().anyMatch(y -> y.isBefore(startYear));
        SpousalLoanYear activeInYear = accounts.stream()
                .filter(a -> a.year().equals(year))
                .map(a -> a.spousalLoans().get(loanId))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        boolean missedInOrBeforeYear = accounts.stream()
                .filter(a -> !a.year().isAfter(year))
                .map(a -> a.spousalLoans().get(loanId))
                .filter(Objects::nonNull)
                .anyMatch(ly -> !ly.qualifies()
                        && (loan.isInterestAtArmsLength() || ly.interestRate().compareTo(ly.prescribedRate()) >= 0));
        Rate prescribed = activeInYear != null
                ? activeInYear.prescribedRate()
                : accounts.stream()
                        .map(a -> a.spousalLoans().get(loanId))
                        .filter(Objects::nonNull)
                        .map(SpousalLoanYear::prescribedRate)
                        .findFirst()
                        .orElseGet(() ->
                                Objects.requireNonNull(prescribedRates).file().on(loan.getDate()));
        return SpousalAttributionRequest.DirectLoan.builder()
                .interestRate(loan.getInterestRate())
                .prescribedRate(prescribed)
                .armsLengthRate(loan.isInterestAtArmsLength() ? loan.getInterestRate() : null)
                .interestPaid(!(preStartMissed || missedInOrBeforeYear))
                .build();
    }

    private static SpousalAttributionRequest.Loan trustLoan(SpousalAttributionRequest.DirectLoan loan) {
        return SpousalAttributionRequest.Loan.builder()
                .interestRate(loan.getInterestRate())
                .prescribedRate(loan.getPrescribedRate())
                .armsLengthRate(loan.findArmsLengthRate().orElse(null))
                .interestPaid(loan.isInterestPaid())
                .mainReasons(false)
                .build();
    }

    private boolean lentForValue(SpousalAttributionRequest.DirectLoan loan, Year year) {
        return spousalAttribution
                .calculate(SpousalAttributionRequests.forDirectLoanCheck(year, loan))
                .transferor()
                .getInterestAndInvestmentIncome()
                .isZero();
    }

    /**
     * What a trust funded from an account earned in the year from its holdings and paid each person out of its
     * investments, for the next round's dividends' side of s. 74.3(1)(a): its income from them that s. 75(2) doesn't
     * make the owner's, and each one's own payouts (s. 75(2)'s taken out, before s. 74.3). None without an account.
     */
    TrustInvestmentIncome.ByTransferor investmentsOf(
            TrustInvestments.Earned earned, List<TrustInvestments.Payout> payouts) {
        if (earned.transferred().isEmpty()) {
            return TrustInvestmentIncome.ByTransferor.NONE;
        }
        var included = new LinkedHashMap<PersonId, Money>();
        payouts.stream()
                .filter(TrustAttributions::ownPayout)
                .forEach(p -> included.merge(p.personId().requirePerson(), included(p), Money::plus));
        Money whole = paidOut(earned.distributions())
                .minus(Money.sum(earned.transferred().stream()
                        .map(t -> paidOut(t.attributed()))
                        .toList()));
        var byTransferor = new LinkedHashMap<PersonId, TrustInvestmentIncome.Of>();
        earned.transferred()
                .forEach(t -> byTransferor.put(
                        t.transferor(),
                        TrustInvestmentIncome.Of.builder()
                                .fromProperty(incomeFromHoldings(t))
                                .eligibleDividendsReceived(List.of())
                                .nonEligibleDividendsReceived(List.of())
                                .included(included)
                                .trustsIncomeFromTheHolding(whole.atLeastZero())
                                .build()));
        return TrustInvestmentIncome.ByTransferor.builder()
                .transferors(byTransferor)
                .build();
    }

    /** The lines s. 12(1)(m) carries to a payout of them: interest, dividends at their actual amount, foreign income. */
    private static Money paidOut(Distributions distributions) {
        return distributions
                .interest()
                .plus(distributions.eligibleDividends())
                .plus(distributions.nonEligibleDividends())
                .plus(distributions.foreignIncome());
    }

    private static Money sum(List<TrustInvestments.Payout> payouts, Function<TrustInvestments.Payout, Money> amount) {
        return Money.sum(payouts.stream().map(amount).toList());
    }

    /** Paid to the beneficiary, theirs: not s. 75(2)'s, not kept, not already another's. */
    private static boolean ownPayout(TrustInvestments.Payout payout) {
        // A corporation's is no designated person's (s. 74.5(5)): s. 74.1 to 74.3 never reach it.
        return !payout.contributors()
                && !payout.kept()
                && !payout.toCorporation()
                && payout.taxpayerId().equals(payout.personId());
    }

    /** What s. 12(1)(m) includes of a payout's income, (a)(i)'s: its gains are (b)'s (s. 12(1)(m)(i)). */
    private static Money included(TrustInvestments.Payout payout) {
        return payout.interest().plus(payout.eligibleDividends()).plus(payout.nonEligibleDividends());
    }

    /**
     * The trust's income for the year from the account's holdings, or property substituted for them, before s. 104(6)
     * ((a)(ii)), by line for the calculator: their share of its interest, dividends, foreign income and a fund's capital
     * gains designated to it, less what s. 75(2) makes the owner's (no income of the trust's).
     */
    private static PropertyIncome incomeFromHoldings(TrustInvestments.Transferred earned) {
        var all = earned.fromProperty();
        var owners = earned.attributed();
        return PropertyIncome.builder()
                .interestAndInvestmentIncome(all.interest().minus(owners.interest()))
                .eligibleDividends(all.eligibleDividends().minus(owners.eligibleDividends()))
                .nonEligibleDividends(all.nonEligibleDividends().minus(owners.nonEligibleDividends()))
                .foreignNonBusinessIncome(all.foreignIncome().minus(owners.foreignIncome()))
                .trustCapitalGains(all.capitalGains().minus(owners.capitalGains()))
                .build();
    }

    private static boolean isDependant(PersonId person, DatedPlan plan) {
        return plan.request().getDependants().stream().anyMatch(d -> d.getId().equals(person));
    }

    /** The periods s. 74.1 attributes the recipient's income in: a spouse's (s. 74.1(1)), a minor's (s. 74.1(2)). */
    private static SpousalAttributionRequest.SpousalAttributionRequestBuilder periods(
            Year year, PersonId owner, PersonId recipient, DatedPlan plan) {
        return plan.request().getDependants().stream()
                .filter(d -> d.getId().equals(recipient))
                .findFirst()
                .map(d -> SpousalAttributionRequests.ofMinor(
                        year,
                        owner,
                        d.getBirthDate(),
                        plan.events(),
                        plan.request().getTaxpayers()))
                .orElseGet(() -> SpousalAttributionRequests.of(
                        year, owner, recipient, plan.events(), plan.request().getTaxpayers()));
    }

    /** A designated person in respect of the owner throughout the year ((a)(ii)(B)): on its first day and its last. */
    private boolean designatedThroughout(PersonId person, PersonId owner, Year year, DatedPlan plan) {
        if (isDependant(person, plan)) {
            return TrustPayouts.isDesignated(person, owner, year.atDay(1), plan, designatedPersonUnderAge)
                    && TrustPayouts.isDesignated(
                            person, owner, year.atDay(year.length()), plan, designatedPersonUnderAge);
        }
        return plan.events()
                        .findSpouseOn(owner, year.atDay(1))
                        .filter(person::equals)
                        .isPresent()
                && plan.events()
                        .findSpouseOn(owner, year.atDay(year.length()))
                        .filter(person::equals)
                        .isPresent();
    }

    /**
     * These payouts, each with the part of each kind the calculator deemed another's moved to a slip in their name.
     *
     * @param movedGains of the gains, what it deemed theirs: as s. 74.3(1)(b)'s or as s. 74.2's
     */
    private static List<TrustInvestments.Payout> movedTo(
            PersonId owner,
            List<TrustInvestments.Payout> theirs,
            PropertyIncome moved,
            Money movedGains,
            List<TrustInvestments.Payout> payouts) {
        var interest = sharedAmong(theirs, TrustInvestments.Payout::interest, moved.getInterestAndInvestmentIncome());
        var eligible = sharedAmong(theirs, TrustInvestments.Payout::eligibleDividends, moved.getEligibleDividends());
        var nonEligible =
                sharedAmong(theirs, TrustInvestments.Payout::nonEligibleDividends, moved.getNonEligibleDividends());
        var gains = sharedAmong(theirs, TrustInvestments.Payout::capitalGains, movedGains);
        var foreign = sharedAmong(theirs, TrustInvestments.Payout::foreignIncome, moved.getForeignNonBusinessIncome());
        var result = new ArrayList<TrustInvestments.Payout>();
        for (var p : payouts) {
            int i = indexOf(theirs, p);
            if (i < 0) {
                result.add(p);
                continue;
            }
            var owners = p.toBuilder()
                    .taxpayerId(owner)
                    .interest(interest.get(i))
                    .eligibleDividends(eligible.get(i))
                    .nonEligibleDividends(nonEligible.get(i))
                    .capitalGains(gains.get(i))
                    .foreignIncome(foreign.get(i))
                    .build();
            result.add(p.minus(owners));
            result.add(owners);
        }
        return result.stream().filter(p -> !p.isNil()).toList();
    }

    /**
     * What was moved of a line, shared among the payouts by what each carries of it, at the cent by the largest
     * remainder (docs/model/conventions.md): a tie to the larger, then the one listed first.
     */
    private static List<Money> sharedAmong(
            List<TrustInvestments.Payout> theirs, Function<TrustInvestments.Payout, Money> line, Money moved) {
        Money whole = sum(theirs, line);
        if (whole.isZero()) {
            return theirs.stream().map(_ -> Money.ZERO).toList();
        }
        var parts = new LinkedHashMap<Integer, WorkingMoney>();
        for (int i = 0; i < theirs.size(); i++) {
            parts.put(i, line.apply(theirs.get(i)).proRata(moved, whole));
        }
        var shared = Money.atTheCent(parts);
        return List.copyOf(shared.values());
    }

    /** Where the payout itself is among these, or -1: one alike in every field is another payout. */
    // The payout itself, as theirs was filtered from the payouts.
    @SuppressWarnings("ReferenceEquality")
    private static int indexOf(List<TrustInvestments.Payout> theirs, TrustInvestments.Payout payout) {
        for (int i = 0; i < theirs.size(); i++) {
            if (theirs.get(i) == payout) {
                return i;
            }
        }
        return -1;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private final class DividendAttributions {

        private final Trust trust;
        private final Year year;
        private final List<TrustReceipt> received;
        private final DatedPlan plan;
        private final Map<CorporationId, TosiFree> free;
        private final Map<CorporationId, Money> incomes;

        List<TrustPayout> apply(List<TrustPayout> payouts) {
            var result = payouts;
            for (var contributor : contributors(trust, plan)) {
                var property = property(trust, contributor, plan);
                var holdings = holdingsOf(trust, contributor, year);
                if (property.isEmpty() && holdings.isNone()) {
                    continue;
                }
                var payers = payers(trust, year, incomes, payouts, holdings);
                for (var spouse : spouses(trust, contributor, plan)) {
                    var moved = moved(
                            contributor,
                            spouse,
                            result,
                            asked(contributor, payouts, holdings),
                            others(holdings, spouse, contributor, year, plan),
                            payers);
                    result = attributed(spouse, contributor, result, moved, free);
                }
            }
            var lent = new ArrayList<LentToSplitIncome>();
            for (var loan : trust.getContributions()) {
                var lender = loan.findContributorId();
                if (lender.isPresent() && plan.contributionTerms().is(trust, loan, AttributedUnder.SUBSECTION_56_4_1)) {
                    lent.add(LentToSplitIncome.builder()
                            .lender(lender.get())
                            .creditorsIncome(creditorsIncome(loan, lender.get(), result))
                            .build());
                }
            }
            return lent.isEmpty() ? result : movedToLenders(result, lent);
        }

        /**
         * The spouse's payouts from the trust in the year (what s. 12(1)(m) includes, (a)(i), its split income
         * flagged) against the trust's income from the property ((a)(ii)): what the calculator deems the contributor's,
         * and the payouts it comes off (theirs not split income).
         */
        private Moved moved(
                PersonId contributor,
                PersonId spouse,
                List<TrustPayout> payouts,
                List<SpousalAttributionRequest.Contributed> property,
                Money others,
                List<SpousalAttributionRequest.Payer> payers) {
            var theirs = payouts.stream().filter(p -> spouses(p, spouse)).toList();
            if (theirs.isEmpty()) {
                return Moved.NONE;
            }
            var request = SpousalAttributionRequests.of(
                    year, contributor, spouse, plan.events(), plan.request().getTaxpayers());
            if (request.build().getAttributionPeriods().isEmpty()) {
                return Moved.NONE;
            }
            var earnings = new ArrayList<SpousalAttributionRequest.Earned>(theirs.size());
            theirs.forEach(p -> earnings.add(SpousalAttributionRequest.Earned.builder()
                    .date(p.date())
                    .amounts(amounts(p.type(), p.amount()))
                    .splitIncome(!isFree(p, free))
                    .payer(p.payerId().value())
                    .build()));
            request.earnings(earnings);
            request.trust(SpousalAttributionRequest.ThroughTrust.builder()
                    .payers(payers)
                    .lentOrTransferredProperty(property)
                    .otherDesignatedPersonsIncome(others)
                    .build());
            return Moved.builder()
                    .amounts(spousalAttribution.calculate(request.build()).transferor())
                    .from(theirs.stream().filter(p -> isFree(p, free)).toList())
                    .build();
        }

        /**
         * s. 56(4.1) on a loan the calculator says was lent to split income: each beneficiary other than the lender,
         * whole (a dependant's payouts are split income, s. 56(5), so not asked): their attribution periods in respect
         * of the lender (none for one who isn't a designated person), D (deemedBySection74Point3()), and each of their
         * payouts of the corporations' dividends, before s. 74.3 moved any of it, with its payer, day, split income,
         * the lender resident on its day and the two related on it, and their payout out of the lender's holdings,
         * dated at the year's end; the trust keyed to its payers, the loan among the lender's property as asked() lists
         * it. What the calculator deems the lender's of each payout of the dividends, nil for one not asked; the
         * investments' part is nil while the plan's loans buy only shares.
         *
         * @param payouts the payouts as s. 74.3 left them, no loan's part yet moved
         */
        private List<Money> creditorsIncome(Contribution loan, PersonId lender, List<TrustPayout> payouts) {
            var byBeneficiary = new LinkedHashMap<PersonId, List<Integer>>();
            for (int i = 0; i < payouts.size(); i++) {
                var p = payouts.get(i);
                // A corporation's payout is no individual's income for s. 56(4.1) or s. 74.3(1).
                if (p.beneficiarys()
                        && !p.kept()
                        && !p.toDependant()
                        && !p.toCorporation()
                        && !p.personId().equals(lender)) {
                    byBeneficiary
                            .computeIfAbsent(p.personId().requirePerson(), _ -> new ArrayList<>())
                            .add(i);
                }
            }
            if (byBeneficiary.isEmpty()) {
                return payouts.stream().map(_ -> Money.ZERO).toList();
            }
            var holdings = holdingsOf(trust, lender, year);
            var payers = payers(trust, year, incomes, payouts, holdings);
            var property = asked(lender, payouts, holdings);
            var beneficiaries = new ArrayList<SpousalAttributionRequest.BeneficiaryIncome>();
            for (var entry : byBeneficiary.entrySet()) {
                var theirs = entry.getValue().stream()
                        .map(i -> beforeSection74_3(payouts.get(i), payouts))
                        .toList();
                beneficiaries.add(beneficiaryIncome(lender, entry.getKey(), theirs, holdings, property, payers));
            }
            var lendersContributions = lendersContributions(trust, lender);
            int loansPlace = placeOf(loan, lendersContributions);
            var lent = property.get(loansPlace);
            var asked = new ArrayList<>(property);
            asked.set(loansPlace, lent.withLoan(lent.findLoan().orElseThrow().withBeneficiariesIncome(beneficiaries)));
            var answered = spousalAttribution
                    .calculate(SpousalAttributionRequests.forTrust(year, payers, asked))
                    .lentOrTransferredProperty();
            var creditorsIncome = getRequired(answered, lent.getProperty()).creditorsIncome();
            var result = new ArrayList<>(Collections.nCopies(payouts.size(), Money.ZERO));
            for (var entry : byBeneficiary.entrySet()) {
                // Their payouts of the dividends, each by its name; the investments' isn't read.
                var parts = getRequired(creditorsIncome, entry.getKey().value()).payouts();
                for (int i : entry.getValue()) {
                    result.set(i, getRequired(parts, payoutName(payouts.get(i))).creditorsIncome());
                }
            }
            return result;
        }

        /**
         * What the contributor lent or transferred to the trust, each contribution on its terms with the trust's income
         * from it for the year (the calculator takes out what s. 75(2) or s. 74.5(2) reaches), and the last round's
         * holdings of an account they transferred to it, its part s. 75(2) makes theirs already out.
         */
        private List<SpousalAttributionRequest.Contributed> asked(
                PersonId contributor, List<TrustPayout> payouts, TrustInvestmentIncome.Of holdings) {
            var asked = new ArrayList<SpousalAttributionRequest.Contributed>();
            var contributions = lendersContributions(trust, contributor);
            var names = ContributedProperty.names(contributions);
            for (int i = 0; i < contributions.size(); i++) {
                var c = contributions.get(i);
                var property = List.of(c);
                asked.add(plan.contributionTerms()
                        .asked(trust, c, carryingCharges(property, year))
                        .withEligibleDividendsReceived(
                                receivedOf(trust, property, received, payouts, DividendType.ELIGIBLE))
                        .withNonEligibleDividendsReceived(
                                receivedOf(trust, property, received, payouts, DividendType.NON_ELIGIBLE))
                        .withProperty(names.get(i))
                        .withPayer(c.getCorporationId().value()));
            }
            asked.add(transferred("holdings", holdings.fromProperty())
                    .withPayer(trust.getId().value()));
            return asked;
        }

        /**
         * One beneficiary's income from the trust for s. 56(4.1)(c), whole: each payout of the dividends, and their
         * payout out of the investments where the last round's paid them one (s. 104(13)(a): payable at the trust's
         * year's end, out of the year's income as its T3 works it).
         */
        private SpousalAttributionRequest.BeneficiaryIncome beneficiaryIncome(
                PersonId lender,
                PersonId beneficiary,
                List<TrustPayout> theirs,
                TrustInvestmentIncome.Of holdings,
                List<SpousalAttributionRequest.Contributed> property,
                List<SpousalAttributionRequest.Payer> payers) {
            var periods = periods(year, lender, beneficiary, plan).build().getAttributionPeriods();
            var income = SpousalAttributionRequest.BeneficiaryIncome.builder()
                    .beneficiary(beneficiary.value())
                    .attributionPeriods(periods)
                    .deemedIncomeFromTheProperty(
                            periods.isEmpty()
                                    ? Money.ZERO
                                    : deemedBySection74Point3(lender, beneficiary, theirs, holdings, property, payers));
            var payouts = new ArrayList<SpousalAttributionRequest.Payout>(theirs.size() + 1);
            for (var p : theirs) {
                payouts.add(SpousalAttributionRequest.Payout.builder()
                        .payout(payoutName(p))
                        .date(p.date())
                        .amount(p.amount())
                        .payer(p.payerId().value())
                        .splitIncome(!isFree(p, free))
                        .lenderResident(ContributedProperty.existsResident(lender, p.date(), plan))
                        .notDealingAtArmsLength(notDealingAtArmsLength(lender, beneficiary, p.date(), plan))
                        .build());
            }
            Money fromTheInvestments = holdings.of(beneficiary);
            if (fromTheInvestments.isPositive()) {
                var day = year.atDay(year.length());
                payouts.add(SpousalAttributionRequest.Payout.builder()
                        .payout(INVESTMENTS)
                        .date(day)
                        .amount(fromTheInvestments)
                        .payer(trust.getId().value())
                        .lenderResident(ContributedProperty.existsResident(lender, day, plan))
                        .notDealingAtArmsLength(notDealingAtArmsLength(lender, beneficiary, day, plan))
                        .build());
            }
            return income.payouts(payouts).build();
        }

        /**
         * D: what s. 74.3(1)(a) deems the beneficiary's income from the lender's property for the year that relates to
         * their attribution periods, living apart or not ("or would, but for subsection 74.5(3)"): one request over
         * both sides, their payouts of the dividends and out of the investments as earnings, each with its payer, the
         * other designated persons' income alone beside them.
         */
        private Money deemedBySection74Point3(
                PersonId lender,
                PersonId beneficiary,
                List<TrustPayout> theirs,
                TrustInvestmentIncome.Of holdings,
                List<SpousalAttributionRequest.Contributed> property,
                List<SpousalAttributionRequest.Payer> payers) {
            var request = periods(year, lender, beneficiary, plan);
            request.livingApartPeriods(List.of());
            var earnings = new ArrayList<SpousalAttributionRequest.Earned>(theirs.size() + 1);
            theirs.forEach(p -> earnings.add(SpousalAttributionRequest.Earned.builder()
                    .date(p.date())
                    .amounts(amounts(p.type(), p.amount()))
                    .splitIncome(!isFree(p, free))
                    .payer(p.payerId().value())
                    .build()));
            Money fromTheInvestments = holdings.of(beneficiary);
            if (fromTheInvestments.isPositive()) {
                earnings.add(SpousalAttributionRequest.Earned.builder()
                        .date(year.atDay(year.length()))
                        .amounts(PropertyIncome.builder()
                                .interestAndInvestmentIncome(fromTheInvestments)
                                .build())
                        .payer(trust.getId().value())
                        .build());
            }
            request.earnings(earnings);
            request.trust(SpousalAttributionRequest.ThroughTrust.builder()
                    .payers(payers)
                    .lentOrTransferredProperty(property)
                    .otherDesignatedPersonsIncome(
                            others(holdings, beneficiary, lender, year, plan).minus(fromTheInvestments))
                    .build());
            var deemed = spousalAttribution.calculate(request.build()).transferor();
            return deemed.getInterestAndInvestmentIncome()
                    .plus(deemed.getEligibleDividends())
                    .plus(deemed.getNonEligibleDividends())
                    .plus(deemed.getForeignNonBusinessIncome());
        }
    }

    /**
     * What identifies a beneficiary's own payout of the dividends in the calculator's request: its payer, day and type
     * (one receipt a payer, day and type, and one payout of it the beneficiary's own).
     */
    private static String payoutName(TrustPayout payout) {
        return payout.payerId().value() + " " + payout.date() + " " + payout.type();
    }

    /** What names the beneficiary's payout out of the trust's investments in the calculator's request. */
    private static final String INVESTMENTS = "investments";

    /** The payout before s. 74.3 moved any of it: with what it moved off it to whichever contributor. */
    private static TrustPayout beforeSection74_3(TrustPayout payout, List<TrustPayout> payouts) {
        return payout.toBuilder()
                .amount(payout.amount().plus(movedBySection74_3(payout, payouts)))
                .build();
    }

    /**
     * s. 56(4.1)(c): the plan's people are one household, none dealing with another at arm's length (DesignatedPersons),
     * but a former spouse or common-law partner after their union's end, whom s. 251(2) and (6) relate no more: whether
     * they deal at arm's length is a question of fact (s. 251(1)(c)) the plan has no fact for, so the relation alone
     * (s. 251(1)(a)).
     */
    private static boolean notDealingAtArmsLength(
            PersonId lender, PersonId beneficiary, LocalDate day, DatedPlan plan) {
        return plan.events().isRelatedOn(lender, beneficiary, day)
                || plan.events().unionDays(lender, beneficiary).stream().noneMatch(day::isAfter);
    }

    /**
     * Every source the trust's payouts are out of, keyed by its id: each corporation whose shares it holds or whose
     * dividends it received, its whole what s. 75(2) left the year's payouts of it (whatsLeft()), and its investments,
     * their whole the trust's income from them (TrustInvestmentIncome.Of).
     */
    private static List<SpousalAttributionRequest.Payer> payers(
            Trust trust,
            Year year,
            Map<CorporationId, Money> incomes,
            List<TrustPayout> payouts,
            TrustInvestmentIncome.Of holdings) {
        var corporations = new LinkedHashSet<CorporationId>();
        trust.getContributions().forEach(c -> corporations.add(c.getCorporationId()));
        corporations.addAll(incomes.keySet());
        payouts.forEach(p -> corporations.add(p.payerId()));
        var payers = new ArrayList<SpousalAttributionRequest.Payer>();
        corporations.forEach(c -> payers.add(SpousalAttributionRequest.Payer.builder()
                .payer(c.value())
                .trustsIncomeFromTheHolding(whatsLeft(trust, year, c, incomes, payouts))
                .build()));
        payers.add(SpousalAttributionRequest.Payer.builder()
                .payer(trust.getId().value())
                .trustsIncomeFromTheHolding(holdings.trustsIncomeFromTheHolding())
                .build());
        return payers;
    }

    /**
     * What s. 75(2) leaves the beneficiaries of the payer's dividends in the year: the trust's income from the payer
     * less what s. 75(2) deems contributors' of it, paid or kept (a gift's income, none of the trust's). A gift's
     * income s. 74.5(13) leaves in a beneficiary's split income is the trust's (s. 75(2) doesn't apply to it), so in
     * the whole.
     */
    private static Money whatsLeft(
            Trust trust, Year year, CorporationId payer, Map<CorporationId, Money> incomes, List<TrustPayout> payouts) {
        Money deemed = Money.sum(payouts.stream()
                .filter(q -> q.contributors()
                        && q.trustId().equals(trust.getId())
                        && q.payerId().equals(payer)
                        && Year.from(q.date()).equals(year))
                .map(TrustPayout::amount)
                .toList());
        return incomes.getOrDefault(payer, Money.ZERO).minus(deemed).atLeastZero();
    }

    /** What s. 74.3 moved off the same payout to its beneficiary (to whichever contributor). */
    private static Money movedBySection74_3(TrustPayout payout, List<TrustPayout> payouts) {
        return Money.sum(payouts.stream()
                .filter(q -> q.attributedBy() == TrustPayout.AttributedBy.SECTION_74_3
                        && q.trustId().equals(payout.trustId())
                        && q.payerId().equals(payout.payerId())
                        && q.personId().equals(payout.personId())
                        && q.date().equals(payout.date())
                        && q.type() == payout.type())
                .map(TrustPayout::amount)
                .toList());
    }

    /**
     * What the last round's investments of a trust funded from the contributor's account earned from its holdings and
     * paid each person in the year: s. 74.3(1)(a) weighs all the property the contributor transferred as one, so the
     * dividends' payouts with them. None for another contributor.
     */
    private TrustInvestmentIncome.Of holdingsOf(Trust trust, PersonId contributor, Year year) {
        return investments.of(trust.getId(), year).of(contributor);
    }

    /**
     * (a)(ii)(B) less the spouse's (i) on the dividends' side: the spouse's own payouts out of the investments, and
     * every other designated person's in respect of the contributor throughout the year (their dividends' payouts are
     * split income, a dependant's, so none of (i): s. 74.5(13)).
     */
    private Money others(
            TrustInvestmentIncome.Of holdings, PersonId spouse, PersonId contributor, Year year, DatedPlan plan) {
        return holdings.of(spouse)
                .plus(Money.sum(holdings.included().keySet().stream()
                        .filter(p -> !p.equals(spouse) && designatedThroughout(p, contributor, year, plan))
                        .map(holdings::of)
                        .toList()));
    }

    /**
     * What the trust's payouts of the corporations' dividends are on the dividends' side for the account's owner, for
     * s. 74.3(1)(a) to weigh with its investments': the trust's income from the shares the owner's contributions
     * bought, and each person's payouts outside split income (s. 75(2)'s taken out, before s. 74.3). None without an
     * account.
     */
    TrustInvestmentIncome.ByTransferor dividendsOf(
            Trust trust,
            Year year,
            List<TrustPayout> payouts,
            List<TrustReceipt> received,
            DatedPlan plan,
            Map<CorporationId, TosiFree> free) {
        var transferors = TrustInvestments.transferors(trust, plan);
        if (transferors.isEmpty()) {
            return TrustInvestmentIncome.ByTransferor.NONE;
        }
        var included = new LinkedHashMap<PersonId, Money>();
        payouts.stream()
                .filter(p -> p.beneficiarys()
                        && !p.kept()
                        && !p.toDependant()
                        && !p.toCorporation()
                        && p.type() != DividendType.CAPITAL
                        && isFree(p, free))
                .forEach(p -> included.merge(p.personId().requirePerson(), p.amount(), Money::plus));
        var byTransferor = new LinkedHashMap<PersonId, TrustInvestmentIncome.Of>();
        transferors.forEach(owner -> byTransferor.put(
                owner,
                TrustInvestmentIncome.Of.builder()
                        .fromProperty(carryingCharges(property(trust, owner, plan), year))
                        .eligibleDividendsReceived(receivedOf(
                                trust, property(trust, owner, plan), received, payouts, DividendType.ELIGIBLE))
                        .nonEligibleDividendsReceived(receivedOf(
                                trust, property(trust, owner, plan), received, payouts, DividendType.NON_ELIGIBLE))
                        .included(included)
                        .build()));
        return TrustInvestmentIncome.ByTransferor.builder()
                .transferors(byTransferor)
                .build();
    }

    /**
     * What the contributor lent or transferred to the trust that s. 74.3 reaches: not on s. 75(2)'s terms, not for
     * value.
     */
    private static List<Contribution> property(Trust trust, PersonId contributor, DatedPlan plan) {
        return trust.getContributions().stream()
                .filter(c -> c.findContributorId().filter(contributor::equals).isPresent()
                        && plan.contributionTerms().is(trust, c, AttributedUnder.SECTION_74_3))
                .toList();
    }

    /** The beneficiaries who are taxpayers other than the contributor: their spouse, the plan's other taxpayer. */
    private static List<PersonId> spouses(Trust trust, PersonId contributor, DatedPlan plan) {
        return trust.getBeneficiaries().stream()
                .flatMap(b -> b.getBeneficiaryId().findPerson().stream())
                .filter(p ->
                        !p.equals(contributor) && plan.request().findTaxpayer(p).isPresent())
                .toList();
    }

    private static boolean spouses(TrustPayout payout, PersonId spouse) {
        return payout.beneficiarys() && !payout.kept() && payout.personId().equals(spouse);
    }

    /** What the calculator deemed the contributor's of the spouse's year, and the payouts it comes off. */
    @Builder
    private record Moved(PropertyIncome amounts, List<TrustPayout> from) {

        Moved {
            from = List.copyOf(from);
        }

        static final Moved NONE =
                Moved.builder().amounts(PropertyIncome.NONE).from(List.of()).build();

        /** The payout's part that's the contributor's: of its type's payouts, in proportion; of all, where none is. */
        WorkingMoney part(TrustPayout payout) {
            Money ofType = Money.sum(from.stream()
                    .filter(q -> q.type() == payout.type())
                    .map(TrustPayout::amount)
                    .toList());
            if (ofType.isPositive()) {
                return payout.amount().proRata(movedOf(amounts, payout.type()), ofType);
            }
            Money all = Money.sum(from.stream().map(TrustPayout::amount).toList());
            Money moved = movedOf(amounts, DividendType.ELIGIBLE).plus(movedOf(amounts, DividendType.NON_ELIGIBLE));
            return payout.amount().proRata(moved, all);
        }

        /** Each payout's part (part()), in their order, shared at the cent over the payouts it's in proportion to. */
        List<Money> partsAtTheCent() {
            var parts = from.stream().map(this::part).toList();
            var atTheCent = new ArrayList<>(Collections.nCopies(from.size(), Money.ZERO));
            var shared = new LinkedHashMap<Optional<DividendType>, List<Integer>>();
            for (int i = 0; i < from.size(); i++) {
                var type = from.get(i).type();
                boolean ofType = from.stream()
                        .anyMatch(q -> q.type() == type && q.amount().isPositive());
                shared.computeIfAbsent(ofType ? Optional.of(type) : Optional.empty(), _ -> new ArrayList<>())
                        .add(i);
            }
            for (var payouts : shared.values()) {
                var rounded = Money.atTheCent(payouts.stream().map(parts::get).toList());
                for (int j = 0; j < payouts.size(); j++) {
                    int i = payouts.get(j);
                    atTheCent.set(i, rounded.get(j).min(from.get(i).amount()));
                }
            }
            return atTheCent;
        }
    }

    /** These payouts, each of the spouse's not split income with its part s. 74.3 makes the contributor's taken out. */
    private static List<TrustPayout> attributed(
            PersonId spouse,
            PersonId contributor,
            List<TrustPayout> payouts,
            Moved moved,
            Map<CorporationId, TosiFree> free) {
        if (moved.from().isEmpty()) {
            return payouts;
        }
        var parts = moved.partsAtTheCent();
        int next = 0;
        var result = new ArrayList<TrustPayout>();
        for (var p : payouts) {
            if (!spouses(p, spouse) || !isFree(p, free)) {
                result.add(p);
                continue;
            }
            Money part = parts.get(next++);
            result.add(p.toBuilder()
                    .taxpayerId(contributor)
                    .attributedBy(TrustPayout.AttributedBy.SECTION_74_3)
                    .amount(part)
                    .build());
            result.add(p.toBuilder().amount(p.amount().minus(part)).build());
        }
        return result.stream().filter(p -> p.amount().isPositive()).toList();
    }

    /** The interest on what was lent, the property's carrying charges for the year (s. 20(1)(c)). */
    private static PropertyIncome carryingCharges(List<Contribution> property, Year year) {
        return PropertyIncome.builder()
                .carryingCharges(
                        Money.sum(property.stream().map(c -> c.interest(year)).toList()))
                .build();
    }

    /**
     * The dividends of the type the trust received in the year on shares the property bought, for the calculator to
     * work the property's part of each: each with its payouts s. 75(2) makes the contributors' and what it designated
     * to its beneficiaries (s. 104(19): its payouts to them, whoever s. 74.3 or s. 56(4.1) makes them taxable to).
     *
     * @param payouts the year's payouts
     */
    private static List<SpousalAttributionRequest.DividendReceived> receivedOf(
            Trust trust,
            List<Contribution> property,
            List<TrustReceipt> received,
            List<TrustPayout> payouts,
            DividendType type) {
        var result = new ArrayList<SpousalAttributionRequest.DividendReceived>();
        for (var dividend : received) {
            if (dividend.type() != type || !dividend.trustId().equals(trust.getId())) {
                continue;
            }
            var ofProperty = ContributedProperty.received(trust, property, dividend);
            if (ofProperty.isEmpty()) {
                continue;
            }
            var key = dividend.key();
            var ofDividend =
                    payouts.stream().filter(p -> p.receiptKey().equals(key)).toList();
            result.add(ofProperty
                    .get()
                    .withAttributedBySubsection75Point2(Money.sum(ofDividend.stream()
                            .filter(TrustPayout::contributors)
                            .map(TrustPayout::amount)
                            .toList()))
                    .withDesignated(Money.sum(ofDividend.stream()
                            .filter(p -> !p.contributors() && !p.kept())
                            .map(TrustPayout::amount)
                            .toList())));
        }
        return result;
    }

    /** The loan's place among them: another alike in every field is still another. */
    @SuppressWarnings("ReferenceEquality")
    private static int placeOf(Contribution loan, List<Contribution> contributions) {
        for (int i = 0; i < contributions.size(); i++) {
            if (contributions.get(i) == loan) {
                return i;
            }
        }
        throw new IllegalStateException("a loan is one of its lender's contributions");
    }

    /** The contributions the contributor made to the trust, in its order. */
    private static List<Contribution> lendersContributions(Trust trust, PersonId contributor) {
        return trust.getContributions().stream()
                .filter(c -> c.findContributorId().filter(contributor::equals).isPresent())
                .toList();
    }

    /** Property transferred to the trust on none of s. 75(2)'s conditions, or its part s. 75(2) doesn't reach. */
    private static SpousalAttributionRequest.Contributed transferred(String name, PropertyIncome incomeFromProperty) {
        return SpousalAttributionRequest.Contributed.builder()
                .property(name)
                .incomeFromProperty(incomeFromProperty)
                .build();
    }

    private static PropertyIncome amounts(DividendType type, Money amount) {
        return switch (type) {
            case ELIGIBLE -> PropertyIncome.builder().eligibleDividends(amount).build();
            case NON_ELIGIBLE ->
                PropertyIncome.builder().nonEligibleDividends(amount).build();
            case CAPITAL -> PropertyIncome.NONE;
        };
    }

    private static Money movedOf(PropertyIncome moved, DividendType type) {
        return switch (type) {
            case ELIGIBLE -> moved.getEligibleDividends();
            case NON_ELIGIBLE -> moved.getNonEligibleDividends();
            case CAPITAL -> Money.ZERO;
        };
    }

    /** On the day it's received: the spouse then ((1.1)(c)(i)), as the payer's TosiFree has it by part of the year. */
    private static boolean isFree(TrustPayout payout, Map<CorporationId, TosiFree> free) {
        return getRequired(free, payout.payerId()).isFree(payout.personId().requirePerson(), payout.date());
    }

    /** Those who lent or transferred property to it: each contribution's contributor, and the account's owner. */
    private static List<PersonId> contributors(Trust trust, DatedPlan plan) {
        return Stream.concat(
                        trust.getContributions().stream().flatMap(c -> c.findContributorId().stream()),
                        TrustInvestments.transferors(trust, plan).stream())
                .distinct()
                .toList();
    }
}
