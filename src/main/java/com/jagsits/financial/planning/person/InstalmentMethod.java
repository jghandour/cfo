package com.jagsits.financial.planning.person;

/**
 * How an individual, a taxpayer or a trust (s. 104(2)), pays tax not withheld, each a method of s. 161(4.01): AUTO
 * follows CRA (its (d): the reminders' no-calculation option on net tax owing, when either of the two years before had
 * net tax owing over the threshold, s. 156.1(2)(b); for a trust, whose year is worked once the run is done, only where
 * the year's own T3 tax, with them paid, is over it too, as (b) excepts a year at or under it); QUARTERLY always pays a
 * quarter of last year's tax payable on each instalment date (the prior-year option, (b), s. 156(1)(a)(ii)); NONE pays
 * it all on the balance-due day (CRA's interest on missed instalments isn't modelled).
 */
public enum InstalmentMethod {
    AUTO,
    QUARTERLY,
    NONE
}
