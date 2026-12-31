package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * An individual's instalment base for a year, one for each tax: Part I's (Reg. 5300, s. 156(3)), Part I.2's (s.
 * 180.2(6)) and Part X.5's (s. 204.94(4)), each applying sections 155 to 156.1 to its own tax, and the province's
 * under its own Act ({@link ProvincialInstalmentBase}); the personal tax request's and the plan's opening's. Each day's
 * amount is worked on each base and rounded on its own, never on their sum: s. 156(1)(b)(ii)'s "amount, if any, by
 * which" is each tax's.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class InstalmentBases {

    public static final InstalmentBases NONE = InstalmentBases.builder().build();

    /** Tax payable under Part I, line 41500 in it (s. 117(2.1)), less what s. 120(2) deems paid: line 42000 less 41800. */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5300", name = "Instalment base of an individual")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money partI = Money.ZERO;

    /** The OAS recovery tax (line 42200). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "180.2(6)", name = "Part I.2 instalments")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money partI2 = Money.ZERO;

    /** The tax on accumulated income payments (line 41800). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.94(4)", name = "Part X.5 instalments")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money partX5 = Money.ZERO;

    /**
     * Negative where its own Act's words set no floor and the credits it takes off pass the tax (each province's rule
     * says); a payment worked on it is never below nil.
     */
    @StatuteByJurisdiction(by = ProvincialInstalmentBase.class, method = "instalmentBase")
    @NotNull
    @Builder.Default
    Money provincial = Money.ZERO;

    /** Each tax's base, in the order the fields have them. */
    public List<Money> each() {
        return List.of(partI, partI2, partX5, provincial);
    }
}
