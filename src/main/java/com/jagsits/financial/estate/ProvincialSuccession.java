package com.jagsits.financial.estate;

import com.jagsits.financial.common.Province;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A province's succession law, where it decides who takes what a will gives. */
public interface ProvincialSuccession {

    Province province();

    /**
     * Whether the will's gifts to the deceased's spouse, separated from them and not divorced, are revoked at the
     * death, the will read as if the spouse had died first.
     *
     * @param married           a marriage, not a common-law partnership
     * @param apart             the first day they lived separate and apart, as they still did at the death
     * @param settled           the latest separation agreement, court order or arbitration award settling their affairs
     *                          arising from the breakdown; null: none
     * @param death             the day they die, taken as at its end (the plan's deaths are at a year's end)
     * @param contraryIntention the will shows it means its gifts to the spouse to stand
     */
    boolean revokesGiftsToSeparatedSpouse(
            boolean married, LocalDate apart, @Nullable LocalDate settled, LocalDate death, boolean contraryIntention);

    /**
     * Whether, where two people die at the same time or it's uncertain which survived the other, each one's property is
     * disposed of as if they had survived the other: their will's gift to the other then fails, its gift over taking
     * effect.
     */
    boolean eachSurvivesSimultaneousDeaths();
}
