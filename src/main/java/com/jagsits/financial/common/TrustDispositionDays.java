package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The days at whose end s. 104(4) deems a trust to dispose of its capital property at fair market value and reacquire
 * it at that value: an alter ego or joint trust's lifetime beneficiary's death ((a)); the day 21 years after the latest
 * of the trust's creation and that death ((b); January 1, 1972, (b)(i), is earlier: a trust created before 1972 is out
 * of scope), and every 21 years after each such day ((c)). For a trust (a) reaches, none falls before the death
 * (docs/model/trusts.md, Readings).
 */
public final class TrustDispositionDays {

    private static final int YEARS = 21;

    private TrustDispositionDays() {}

    /**
     * The day that falls in the calendar year, if one does.
     *
     * @param lifetimeBenefit a trust (a) reaches through (iv): an alter ego or joint trust
     * @param lifetimeBeneficiaryDeath its lifetime beneficiary's death (the later of a joint trust's two), null while
     *     they live
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
    public static Optional<LocalDate> in(
            Year year, LocalDate created, boolean lifetimeBenefit, @Nullable LocalDate lifetimeBeneficiaryDeath) {
        if (lifetimeBenefit && lifetimeBeneficiaryDeath == null) {
            return Optional.empty();
        }
        if (lifetimeBeneficiaryDeath != null
                && Year.from(lifetimeBeneficiaryDeath).equals(year)) {
            return Optional.of(lifetimeBeneficiaryDeath);
        }
        LocalDate since = lifetimeBeneficiaryDeath == null ? created : latest(created, lifetimeBeneficiaryDeath);
        for (var day = since.plusYears(YEARS); !Year.from(day).isAfter(year); day = day.plusYears(YEARS)) {
            if (Year.from(day).equals(year)) {
                return Optional.of(day);
            }
        }
        return Optional.empty();
    }

    /**
     * The last day that fell in a calendar year before this one, for a trust whose lifetime beneficiary, where (a)
     * reaches it, was alive through them (none then).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(4)", name = "Deemed disposition by trust")
    public static Optional<LocalDate> lastBefore(Year year, LocalDate created, boolean lifetimeBenefit) {
        Optional<LocalDate> last = Optional.empty();
        for (var y = Year.from(created); y.isBefore(year); y = y.plusYears(1)) {
            var day = in(y, created, lifetimeBenefit, null);
            if (day.isPresent()) {
                last = day;
            }
        }
        return last;
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
