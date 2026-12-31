package com.jagsits.financial.planning.funding;

import com.jagsits.financial.common.Money;
import java.util.List;

/** What a source withholds on a further withdrawal, as the funding search reads it. */
public interface Withholding {

    Withholding NONE = new Withholding() {
        @Override
        public Money netOf(Money gross) {
            return gross;
        }

        @Override
        public List<Money> breaks() {
            return List.of();
        }
    };

    /** What a further withdrawal of `gross` delivers after withholding. */
    Money netOf(Money gross);

    /**
     * The further withdrawal sizes (gross) at which the withholding changes, ascending: between them, what a
     * withdrawal delivers is a straight line. Empty when nothing is ever withheld.
     */
    List<Money> breaks();
}
