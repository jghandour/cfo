package com.jagsits.financial.common;

public enum ExpenseCategory {
    /** Deductible in full from the income it's spent to earn (ITA s. 9, 18(1)(a)). */
    GENERAL,
    /**
     * Private health services plan (medical and dental costs paid by the corporation for an employee): deductible in
     * full to the corporation (s. 9, 18(1)(a)) and tax-free to the employee (s. 6(1)(a)(i), s. 248(1)).
     */
    PRIVATE_HEALTH_SERVICES_PLAN,
    /**
     * Food, beverages and entertainment: half deductible (s. 67.1(1)), the rest added back on T2 Schedule 1, line 121.
     */
    MEALS_AND_ENTERTAINMENT,
    /**
     * Food, beverages and entertainment at one of six or fewer special events a year open to all employees at a
     * workplace: deductible in full (s. 67.1(2)(f)); the six are the plan's to keep to.
     */
    STAFF_EVENT,
    /**
     * Food, beverages and entertainment it's reasonably compensated for, the amount identified in writing (billed to a
     * client): deductible in full (s. 67.1(2)(c)).
     */
    BILLED_TO_CLIENT,
    /**
     * A fundraising event whose main purpose is to benefit a registered charity: deductible in full (s. 67.1(2)(b)).
     */
    CHARITY_FUNDRAISER,
    /**
     * Food and beverages at a remote work site (outside any population centre of 40,000 and 30 km from one) or a
     * construction work camp, not for entertainment or a conference: deductible in full (s. 67.1(2)(e), (e.1)).
     */
    REMOTE_WORK_SITE,
    /**
     * Its long-haul truck drivers' food and beverages during an eligible travel period (24 hours or more away, driving
     * goods more than 160 km): 80% deductible (s. 67.1(1.1)), from its business income.
     */
    LONG_HAUL_TRUCK_DRIVER_MEALS,
    /**
     * Expenses in attending a convention held by a business or professional organization in connection with a
     * business: deductible in full from business income for up to two conventions per taxation year (ITA s. 20(10));
     * additional conventions in the taxation year (or any without a business) are not deductible (s. 18(1)(b)). Any
     * food, beverages or entertainment included in a convention fee (s. 67.1(3)) is entered separately as
     * {@link #MEALS_AND_ENTERTAINMENT}.
     */
    CONVENTION,
    /**
     * Dues to a club for dining, recreation or sport, or the use of a yacht, camp, lodge or golf course: none
     * deductible (s. 18(1)(l), Schedule 1 line 120).
     */
    CLUB_DUES,
    /** A fine or penalty imposed under a law: none deductible (s. 67.6, Schedule 1 line 128). */
    FINES_AND_PENALTIES,
    /**
     * Premiums on a life insurance policy it owns: none deductible (s. 18(1)(a), (b), Schedule 1 line 123); a policy
     * assigned as collateral for a loan to it (s. 20(1)(e.2)) isn't modelled.
     */
    LIFE_INSURANCE_PREMIUM,
    /** Paid from after-tax income, none deductible: anything else not spent to earn its income. */
    NON_DEDUCTIBLE
}
