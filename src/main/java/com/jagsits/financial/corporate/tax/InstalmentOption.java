package com.jagsits.financial.corporate.tax;

/** Which of s. 157(1)(a)'s (and (1.1)(a)'s) three ways it pays its instalments: T7B-CORP's options. */
public enum InstalmentOption {
    /** Option 1, (i): each 1/12 (1/4) of the tax it estimates for the year. */
    ESTIMATED_TAX,
    /** Option 2, (ii): each 1/12 (1/4) of its first instalment base, last year's tax. */
    FIRST_INSTALMENT_BASE,
    /**
     * Option 3, (iii): the first two months' 1/12 (the first quarter's 1/4) of its second instalment base, the year
     * before last's tax; each later one 1/10 (1/3) of the first instalment base less those.
     */
    SECOND_AND_FIRST_INSTALMENT_BASES
}
