package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.math.RoundingMode;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

/**
 * How a table's indexed amounts follow their index, as its statute says: each period's ratio rounded to so many
 * decimals (or not), and the amounts rounded to a multiple of roundTo (HALF_UP: the nearest, half up; DOWN: the
 * multiple below). Whether a period grows from the last one's unrounded amounts (IndexedByYear, ITA s. 117.1) or its
 * rounded ones (the OAS pension, OAS Regulations s. 8) is the user's.
 */
@Value
@Builder
public class Indexing {
    @Nullable
    Integer ratioDecimals;

    Money roundTo;
    RoundingMode rounding;

    public Factor yearlyFactor(Factor ratio) {
        return ratioDecimals == null ? ratio : ratio.roundedTo(ratioDecimals);
    }

    public Money round(Money amount) {
        return amount.roundedTo(roundTo, rounding);
    }

    /** An amount worked unrounded made money: to a multiple of roundTo, as rounding says. */
    public Money round(WorkingMoney amount) {
        return amount.toMoney(roundTo, rounding);
    }

    /** {@code amount} indexed by {@code factor} and rounded once. */
    public Money indexed(Money amount, Factor factor) {
        return indexed(amount.toWorking(), factor);
    }

    /** The same from an amount worked unrounded. */
    public Money indexed(WorkingMoney amount, Factor factor) {
        return round(amount.times(factor));
    }
}
