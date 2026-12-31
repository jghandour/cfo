package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.planning.common.RequestCache;

/**
 * The corporate tax calculator's and its rules' answers, kept through one projection: it runs its plan again while a
 * corporation can't pay what's asked of it (its payment rounds) and while the trusts' payouts move, and each run asks
 * again of the years that came out the same. A calculator is a pure function of what it's asked, so a kept answer is
 * the answer.
 */
public final class CorporateCaches {

    private final RequestCache<CorporateTaxRequest, CorporateTaxResponse> returnsCache;
    private final RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache;

    CorporateCaches(
            RequestCache<CorporateTaxRequest, CorporateTaxResponse> returns,
            RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalments) {
        this.returnsCache = requireNonNull(returns);
        this.instalmentsCache = requireNonNull(instalments);
    }

    /** The corporate tax calculator's answers. */
    RequestCache<CorporateTaxRequest, CorporateTaxResponse> returns() {
        return returnsCache;
    }

    /** Answers a corporate tax request through this projection's cache (e.g. wind-up share valuations). */
    public CorporateTaxResponse answer(CorporateTaxRequest request) {
        return returnsCache.answer(request);
    }

    /** The rules' instalments, each corporation-year's as it opens (CorporateTaxPayments.estimated). */
    RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalments() {
        return instalmentsCache;
    }
}
