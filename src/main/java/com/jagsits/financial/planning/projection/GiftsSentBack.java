package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

/**
 * A person's return of their year of death, or their spouse's, as filed again once a final return's gifts went back
 * to the year before (s. 118.1(1) "total charitable gifts" (c)(i)(B)): the gifts that went back out of its pool, a gift
 * being claimed once, and its claim held.
 *
 * @param ownGifts    of the person's own gifts of the year, those that went back: their own first
 *     (docs/model/personal-tax.md, Conventions, Gifts ordering)
 * @param pooledGifts of the household's gifts of the year they made, those that went back after their own
 * @param estateGifts of their estate's gifts the return claimed (s. 118.1(1) "total charitable gifts" (c)(i)(C)),
 *     those that went back after both
 * @param claimed     the year's Schedule 9 line 34000 as the return first chose it, held (s. 118.1(3)): the year is
 *     filed again for what the reassessment leaves it, not to choose its claims again
 */
@Builder(toBuilder = true)
record GiftsSentBack(Money ownGifts, Money pooledGifts, Money estateGifts, Money claimed) {

    GiftsSentBack {
        requireNonNull(ownGifts);
        requireNonNull(pooledGifts);
        requireNonNull(estateGifts);
        requireNonNull(claimed);
    }
}
