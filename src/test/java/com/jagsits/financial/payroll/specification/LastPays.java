package com.jagsits.financial.payroll.specification;

import com.jagsits.financial.payroll.specification.PayrollModel.Case;
import com.jagsits.financial.payroll.specification.PayrollModel.Context;
import com.jagsits.financial.payroll.specification.PayrollModel.Deducted;
import com.jagsits.financial.payroll.specification.PayrollModel.Pay;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * The pays last worked on this thread, each worked once: a pay's deductions are a function of the pay, its year to
 * date, its context and what was deducted alone, and one pay of a request is worked many times over with the same
 * four (each of a year's other pays, Reg. 100(3), asked again by every set of deductions the cash is tried with:
 * docs/performance.md, The checks). Held by the four's equality, every field of each, and only the last few:
 * a pay no longer held is worked again, the same.
 */
final class LastPays {

    /** More than the pays one request's pay asks for. */
    private static final int HELD = 256;

    private static final ThreadLocal<Map<Asked, Pay>> LAST = ThreadLocal.withInitial(() -> new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Asked, Pay> eldest) {
            return size() > HELD;
        }
    });

    private LastPays() {}

    /** What a pay is a function of. Its hash leaves the tables out (a year's, long to hash), its equality doesn't. */
    private record Asked(
            Case c, YearToDate ytd, Context x, @Nullable Deducted deducted) {

        @Override
        public int hashCode() {
            return Objects.hash(
                    c,
                    ytd,
                    deducted,
                    x.months(),
                    x.contributes(),
                    x.pays(),
                    x.ordinary(),
                    x.laterPays(),
                    x.laterCovered());
        }
    }

    static Pay pay(Case c, YearToDate ytd, Context x, @Nullable Deducted deducted, Supplier<Pay> work) {
        var asked = new Asked(c, ytd, x, deducted);
        var last = LAST.get();
        Pay known = last.get(asked);
        if (known == null) {
            // Put once worked: the work asks for other pays meanwhile.
            known = work.get();
            last.put(asked, known);
        }
        return known;
    }
}
