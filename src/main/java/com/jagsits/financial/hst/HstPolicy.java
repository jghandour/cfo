package com.jagsits.financial.hst;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The policy each election the request leaves out is chosen by, each left out its default (docs/api.md, Policy names).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class HstPolicy {

    public static final HstPolicy DEFAULT = builder().build();

    /** How the quick method's election (Form GST74) is chosen where quickMethodElected and its day are left out. */
    public enum QuickMethod {
        /** Elected where the quick method is eligible and its net tax (line 109) is less than the regular method's. */
        LEAST_TAX
    }

    @Statute(act = Act.EXCISE_TAX_ACT, section = "227(2)", name = "Form and contents of election")
    @NotNull
    @Builder.Default
    QuickMethod quickMethod = QuickMethod.LEAST_TAX;
}
