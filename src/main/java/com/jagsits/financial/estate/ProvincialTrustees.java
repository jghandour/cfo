package com.jagsits.financial.estate;

import com.jagsits.financial.common.Province;

/** A province's trustee law, where it decides who acts for a trust whose trustees have all died. */
public interface ProvincialTrustees {

    Province province();

    /**
     * Whether, until new trustees are appointed, the personal representatives of a trust's sole or last surviving
     * trustee may exercise the powers given to that trustee: a will's estate trustees then act for the trusts the
     * testator was the last trustee of, an estate among them where the province's law reads its personal
     * representatives' office as a trust.
     */
    boolean representativesOfLastTrusteeAct();
}
