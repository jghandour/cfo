package com.jagsits.financial.planning.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.Year;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/** Given for nothing in return. */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class GiftContribution extends Contribution {

    /**
     * The trust's terms let the contributor decide, after its creation, who receives the property, or bar its
     * disposition without their consent or direction (s. 75(2)(a)(ii), (b)): a fact of the deed (a sole trustee's
     * power, a veto), never inferred.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)(a)(ii)", name = "Individual determines recipients")
    boolean contributorDetermines;

    @Override
    public Money interest(Year year) {
        return Money.ZERO;
    }

    @Override
    public Type getType() {
        return Type.GIFT;
    }
}
