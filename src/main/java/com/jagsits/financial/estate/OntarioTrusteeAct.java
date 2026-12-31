package com.jagsits.financial.estate;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;

/**
 * The Trustee Act's survivorship (s. 3(2)): until new trustees are appointed, the personal representatives of a sole or
 * last surviving trustee may exercise any power or trust that trustee could; its trust includes the duties of a
 * deceased's personal representative (s. 1), so an estate's too.
 */
final class OntarioTrusteeAct implements ProvincialTrustees {

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    @Statute(act = Act.ONTARIO_TRUSTEE_ACT, section = "1 \"trust\"", name = "Trust")
    @Statute(act = Act.ONTARIO_TRUSTEE_ACT, section = "3(2)", name = "Survivorship")
    public boolean representativesOfLastTrusteeAct() {
        return true;
    }
}
