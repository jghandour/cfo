package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.DividendType;
import lombok.RequiredArgsConstructor;

/**
 * Up to what it holds: the capital dividend account (capital dividends), the general rate income pool (eligible), the
 * dividends whose refund recovers an eligible or non-eligible RDTOH (the balance ÷ the dividend refund rate: ITA
 * s. 129(1)(a)), or what's left (non-eligible).
 */
@RequiredArgsConstructor
public enum DividendPool {
    CAPITAL_DIVIDEND_ACCOUNT(DividendType.CAPITAL),
    /**
     * Shares the GRIP with ERDTOH: what one takes, the other can't.
     */
    GENERAL_RATE_INCOME_POOL(DividendType.ELIGIBLE),
    /** Within the GRIP. */
    ERDTOH(DividendType.ELIGIBLE),
    NERDTOH(DividendType.NON_ELIGIBLE),
    /**
     * All the rest the corporation can pay: a pool after it gets nothing.
     */
    NON_ELIGIBLE(DividendType.NON_ELIGIBLE);

    private final DividendType type;

    public DividendType type() {
        return type;
    }
}
