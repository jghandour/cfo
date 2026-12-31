package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.corporation.model.DividendsThroughTrusts;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.trust.ContributionTerms;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import lombok.Builder;

/**
 * Made only by {@link PlanProjection#dated}: what reads the parts normalizing and dating fill in (a {@code getX()} that
 * throws until then) takes this, not a request.
 * Public as {@link PlanProjection}'s answer, which a proxy of the bean (the counts' test) must reach; only this
 * package uses it.
 *
 * @param request dated; in a run, with the incomes its class dividends pay ({@link ClassDividendPayouts})
 * @param contributionTerms what attributes the income from each contribution to its trusts
 * @param charitableGiftsByWill by each who dies in the plan's years, what their will gives charities at the death
 *     (Taxpayer.charitableGiftsByWillAt), where it gives any: worked once, for the estate's payment, the returns' claims
 *     and the estate's T3
 */
@Builder(toBuilder = true)
public record DatedPlan(
        Normalized<ProjectionRequest> normalized,
        ProjectionRequest request,
        Timeline timeline,
        Market market,
        DrawdownPolicy policy,
        LifeEvents events,
        ContributionTerms contributionTerms,
        Map<PersonId, Money> charitableGiftsByWill) {

    public DatedPlan {
        requireNonNull(normalized);
        requireNonNull(request);
        requireNonNull(timeline);
        requireNonNull(market);
        requireNonNull(policy);
        requireNonNull(events);
        requireNonNull(contributionTerms);
        // In the plan's order of people, as the estates are worked.
        charitableGiftsByWill = Collections.unmodifiableMap(new LinkedHashMap<>(charitableGiftsByWill));
    }

    /** Which of its corporations receive which one's dividends, as holders or through its trusts. */
    public DividendsThroughTrusts dividendsThroughTrusts() {
        return DividendsThroughTrusts.of(request.getCorporations(), request.getTrusts());
    }

    ShareholderLoanAccount getShareholderLoan(CorporationId corporationId, AccountId paidFrom) {
        return findShareholderLoan(corporationId, paidFrom)
                .orElseThrow(() -> new NoSuchElementException(
                        "No shareholder loan account in " + corporationId + " for " + paidFrom));
    }

    private Optional<ShareholderLoanAccount> findShareholderLoan(CorporationId corporationId, AccountId paidFrom) {
        return request.findAccount(paidFrom).flatMap(account -> request.findShareholderLoan(corporationId, account));
    }
}
