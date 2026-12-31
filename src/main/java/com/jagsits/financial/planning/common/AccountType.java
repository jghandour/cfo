package com.jagsits.financial.planning.common;

public enum AccountType {
    TFSA,
    /** First Home Savings Account (ITA s. 146.6). */
    FHSA,
    /** Registered Education Savings Plan (ITA s. 146.1). */
    RESP,
    RRSP,
    /**
     * RRSP owned by one spouse, funded by the other (contributorId); withdrawals may be attributed to the contributor.
     */
    SPOUSAL_RRSP,
    /**
     * Employer group RRSP: like an RRSP, but no withdrawals before the owner's retirement date.
     */
    GROUP_RRSP,
    SAVINGS,
    /**
     * The household's operating account: budget items are paid from it unless they name another source.
     */
    CHEQUING,
    /**
     * Interest and eligible dividends (yields, reinvested) are taxed each year; price growth is a capital gain realized
     * in proportion as money is withdrawn (adjusted cost base tracked).
     */
    NON_REGISTERED,
    /** From a pension. */
    LIRA,
    LIF,
    /**
     * Reported, never entered: an RRSP or group RRSP once converted (enter an RRSP with a RRIF conversion in the
     * drawdown).
     */
    RRIF,
    /**
     * Reported, never entered: a spousal RRSP once converted (withdrawals may still be attributed to the contributor).
     */
    SPOUSAL_RRIF,
    /** A corporation's: what it owes a shareholder, repaid tax-free. */
    SHAREHOLDER_LOAN,
    /** A corporation's: what a person owes it. */
    DUE_FROM_SHAREHOLDER
}
