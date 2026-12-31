package com.jagsits.financial.estate;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The Succession Law Reform Act's revocation on separation (s. 17(3)): the spouses separated at the death by s. 17(4)'s
 * test, from an event on or after the day it came into force (s. 17(5)); and its simultaneous deaths (s. 55(1)).
 */
@RequiredArgsConstructor
final class OntarioSuccessionLawReformAct implements ProvincialSuccession {

    /** The day s. 17(3) came into force (reference/tax/estate/on.json). */
    private final LocalDate inForce;

    @Override
    public Province province() {
        return Province.ON;
    }

    /** The Act's spouse is the Family Law Act's, married (s. 1(1)); a contrary intention keeps the gifts. */
    @Override
    @Statute(act = Act.ONTARIO_FAMILY_LAW_ACT, section = "1(1) \"spouse\"", name = "Spouse")
    @Statute(
            act = Act.ONTARIO_SUCCESSION_LAW_REFORM_ACT,
            section = "17(2)",
            name = "Exception on termination of marriage")
    @Statute(act = Act.ONTARIO_SUCCESSION_LAW_REFORM_ACT, section = "17(3)", name = "Exception on separation")
    public boolean revokesGiftsToSeparatedSpouse(
            boolean married, LocalDate apart, @Nullable LocalDate settled, LocalDate death, boolean contraryIntention) {
        return married && !contraryIntention && separatedAtDeath(apart, settled, death);
    }

    /** Each one's property disposed of as if they had survived the other (s. 55(1)). */
    @Override
    @Statute(act = Act.ONTARIO_SUCCESSION_LAW_REFORM_ACT, section = "55(1)", name = "Succession")
    public boolean eachSurvivesSimultaneousDeaths() {
        return true;
    }

    /**
     * Living apart at the death (s. 17(4)(b)) after three years apart or their affairs settled before it (s. 17(4)(a)),
     * from the day the rule came into force: the three years only where they began to live apart on or after it. The
     * three years include their first day apart, a day they lived apart, and the day of the death, the period ending
     * with it (Legislation Act, 2006 s. 89(4)): apart from January 1 of one year, three years end on December 31 two
     * years on.
     */
    @Statute(act = Act.ONTARIO_SUCCESSION_LAW_REFORM_ACT, section = "17(4)", name = "Separated at the testator's death")
    @Statute(act = Act.ONTARIO_SUCCESSION_LAW_REFORM_ACT, section = "17(5)", name = "Transition")
    @Statute(act = Act.ONTARIO_LEGISLATION_ACT, section = "89(4)", name = "Specified day included")
    private boolean separatedAtDeath(LocalDate apart, @Nullable LocalDate settled, LocalDate death) {
        boolean threeYearsApart =
                !apart.isBefore(inForce) && !death.isBefore(apart.plusYears(3).minusDays(1));
        boolean affairsSettled = settled != null && !settled.isBefore(inForce) && settled.isBefore(death);
        return apart.isBefore(death) && (threeYearsApart || affairsSettled);
    }
}
