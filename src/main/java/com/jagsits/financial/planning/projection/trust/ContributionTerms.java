package com.jagsits.financial.planning.projection.trust;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse.AttributedUnder;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.household.projector.SpousalAttributionRequests;
import com.jagsits.financial.planning.trust.Contribution;
import com.jagsits.financial.planning.trust.GiftContribution;
import com.jagsits.financial.planning.trust.LoanContribution;
import com.jagsits.financial.planning.trust.Trust;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What attributes the income from each contribution to the plan's trusts (s. 75(2), s. 74.3, s. 56(4.1), or nothing
 * where it's lent for value), and from each account's holdings transferred to them, as the spousal attribution
 * calculator answers from their terms, by trust.
 *
 * @param transferredBy each transferor's account holdings given the trust, one property a transferor: their transfers'
 *     terms are alike, s. 75(2)'s condition being whether they are a capital beneficiary
 * @param holdingShareReachedCache the calculator's answers of the share of a trust's holding s. 75(2) reaches on a day
 *     (holdingShareReached), by the whole request, for the plan's life
 */
@Builder
public record ContributionTerms(
        Map<TrustId, Map<Contribution, Terms>> byTrust,
        Map<TrustId, Map<PersonId, Terms>> transferredBy,
        RequestCache<SpousalAttributionRequest, SpousalAttributionResponse> holdingShareReachedCache) {

    /** More than the holdings, days and contributors a plan asks the share of. */
    private static final int ASKED_A_PLAN = 4096;

    public ContributionTerms {
        byTrust = Map.copyOf(byTrust);
        transferredBy = Map.copyOf(transferredBy);
    }

    /**
     * The share of a trust's holding of a corporation's shares on a day that s. 75(2) reaches, as the calculator answers
     * the request at the part named {@code part} (one such part a property, the holding's contributions in each
     * property's holdingOfIncomesAndGains).
     */
    Ratio holdingShareReached(SpousalAttributionRequest asked, String part) {
        return getRequired(holdingShareReachedCache.answer(asked).holdingShareReached(), part);
    }

    /**
     * Each trust's contributions and transferors asked of the calculator, one request a trust (the plan's first year:
     * it reads no tables).
     */
    public static ContributionTerms of(
            Year year,
            List<Trust> trusts,
            List<Account> accounts,
            SpousalAttributionCalculator calculator,
            Undated<PrescribedRates> prescribedRates) {
        var byTrust = new LinkedHashMap<TrustId, Map<Contribution, Terms>>();
        var transferredBy = new LinkedHashMap<TrustId, Map<PersonId, Terms>>();
        for (var trust : trusts) {
            var contributions = trust.getContributions();
            var transferors = transferors(trust, accounts);
            if (contributions.isEmpty() && transferors.isEmpty()) {
                continue;
            }
            var names = ContributedProperty.names(contributions);
            var asked = new ArrayList<SpousalAttributionRequest.Contributed>();
            for (int i = 0; i < contributions.size(); i++) {
                asked.add(contributed(trust, contributions.get(i), prescribedRates)
                        .withProperty(names.get(i)));
            }
            transferors.forEach(t -> asked.add(transferred(trust, t)));
            var answered = calculator
                    .calculate(SpousalAttributionRequests.forTrust(year, asked))
                    .lentOrTransferredProperty();
            var terms = new LinkedHashMap<Contribution, Terms>();
            for (int i = 0; i < contributions.size(); i++) {
                terms.put(
                        contributions.get(i),
                        Terms.builder()
                                .asked(asked.get(i))
                                .answered(getRequired(answered, names.get(i)))
                                .build());
            }
            byTrust.put(trust.getId(), terms);
            var byTransferor = new LinkedHashMap<PersonId, Terms>();
            for (int i = 0; i < transferors.size(); i++) {
                int at = contributions.size() + i;
                byTransferor.put(
                        transferors.get(i),
                        Terms.builder()
                                .asked(asked.get(at))
                                .answered(getRequired(answered, asked.get(at).getProperty()))
                                .build());
            }
            transferredBy.put(trust.getId(), byTransferor);
        }
        return ContributionTerms.builder()
                .byTrust(byTrust)
                .transferredBy(transferredBy)
                .holdingShareReachedCache(new RequestCache<>(calculator::calculate, ASKED_A_PLAN))
                .build();
    }

    /** Those who transferred an account's holdings to the trust (each owner of a co-owned account), in order. */
    private static List<PersonId> transferors(Trust trust, List<Account> accounts) {
        return trust.getTransfers().stream()
                .flatMap(t -> accounts.stream()
                        .filter(a -> a.getId().equals(t.getFromAccountId()))
                        .flatMap(a -> ((NonRegisteredAccount) a).holderShares().keySet().stream()))
                .distinct()
                .toList();
    }

    /**
     * An account's holdings the transferor gave the trust, as the calculator takes them: s. 75(2)'s condition that
     * they may revert to a transferor who is a capital beneficiary ((a)(i)); the plan gives a transfer no other.
     */
    private static SpousalAttributionRequest.Contributed transferred(Trust trust, PersonId transferor) {
        return SpousalAttributionRequest.Contributed.builder()
                .property("transfer " + transferor.value())
                .mayRevert(ContributedProperty.capitalBeneficiary(trust, transferor))
                .build();
    }

    /**
     * The contribution as the calculator takes it, its income left for the year to fill in: a gift's s. 75(2)
     * conditions (a contributor who is a capital beneficiary may have it revert to them, (a)(i)); a loan's terms (none
     * of s. 75(2)'s: a loan is never held on them), the prescribed rate on its day (Reg. 4301(c)), its own rate the
     * arm's length one where the plan says it is.
     */
    private static SpousalAttributionRequest.Contributed contributed(
            Trust trust, Contribution contribution, Undated<PrescribedRates> prescribedRates) {
        var contributed = SpousalAttributionRequest.Contributed.builder();
        return switch (contribution) {
            case GiftContribution gift ->
                contributed
                        .mayRevert(gift.findContributorId()
                                .filter(c -> ContributedProperty.capitalBeneficiary(trust, c))
                                .isPresent())
                        .individualDetermines(gift.isContributorDetermines())
                        .build();
            case LoanContribution loan ->
                contributed
                        .loan(SpousalAttributionRequest.Loan.builder()
                                .interestRate(loan.getInterestRate())
                                .prescribedRate(prescribedRates.file().on(loan.getDate()))
                                .armsLengthRate(loan.isInterestAtArmsLength() ? loan.getInterestRate() : null)
                                .interestPaid(loan.isInterestPaid())
                                .mainReasons(loan.isMainReasons())
                                .build())
                        .build();
        };
    }

    boolean is(Trust trust, Contribution contribution, AttributedUnder provision) {
        return of(trust, contribution).answered().is(provision);
    }

    /** The contribution as the calculator takes it, with the trust's income from it for the year. */
    SpousalAttributionRequest.Contributed asked(Trust trust, Contribution contribution, PropertyIncome income) {
        return of(trust, contribution).asked().withIncomeFromProperty(income);
    }

    /** The contribution as the calculator takes it, with the parts of the trust's income that may be from it. */
    SpousalAttributionRequest.Contributed asked(
            Trust trust, Contribution contribution, List<SpousalAttributionRequest.IncomeOrLoss> incomesOrLosses) {
        return of(trust, contribution).asked().withIncomesOrLosses(incomesOrLosses);
    }

    /** The contribution as the calculator takes it, with the parts of the trust's capital gains that may be from it. */
    SpousalAttributionRequest.Contributed askedGains(
            Trust trust, Contribution contribution, List<SpousalAttributionRequest.IncomeOrLoss> capitalGainsOrLosses) {
        return of(trust, contribution).asked().withCapitalGainsOrLosses(capitalGainsOrLosses);
    }

    /** Whether the provision reaches the account holdings the transferor gave the trust. */
    boolean transferredIs(Trust trust, PersonId transferor, AttributedUnder provision) {
        return getRequired(getRequired(transferredBy, trust.getId()), transferor)
                .answered()
                .is(provision);
    }

    /** The account holdings the transferor gave the trust as the calculator takes them, before any of their parts. */
    SpousalAttributionRequest.Contributed transferredTerms(Trust trust, PersonId transferor) {
        return getRequired(getRequired(transferredBy, trust.getId()), transferor)
                .asked();
    }

    private Terms of(Trust trust, Contribution contribution) {
        return getRequired(getRequired(byTrust, trust.getId()), contribution);
    }

    @Builder
    record Terms(SpousalAttributionRequest.Contributed asked, SpousalAttributionResponse.Contributed answered) {}
}
