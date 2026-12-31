package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import java.time.Year;

/** The area that reads the reference tables implements it (common doesn't depend on them). */
public interface AmountTables {

    /**
     * Published limit for the year, or for later years the latest published limit indexed by the plan's inflation
     * and rounded to the nearest $500, as CRA does.
     */
    Money tfsaDollarLimit(Year year, InflationIndex inflation);

    /** Grown with the plan's wages after the last published year. */
    AmountRule.Yearly ympe(Market market);

    AmountRule.Yearly yampe(Market market);

    /**
     * The earned income that gives next year's RRSP dollar limit as room (ITA s. 146(1)).
     */
    AmountRule.Yearly mostRrspRoom(Market market);

    /** Net income above it claws the pension back (ITA s. 180.2). */
    AmountRule.Yearly oasRecoveryThreshold(Market market);

    /** From 1 (ITA s. 117(2)). */
    AmountRule.Yearly federalBracketTop(int bracket, Market market);

    /** From 1. */
    AmountRule.Yearly provincialBracketTop(int bracket, Province province, Market market);

    /**
     * The year's GIS income cut-off for the household (alone, couple both on OAS, or couple with one on OAS), indexed
     * after the published year.
     */
    Money gisThreshold(Year year, Market market, GisHousehold household);

    enum GisHousehold {
        SINGLE,
        COUPLE_BOTH_ON_OAS,
        COUPLE_ONE_ON_OAS
    }
}
