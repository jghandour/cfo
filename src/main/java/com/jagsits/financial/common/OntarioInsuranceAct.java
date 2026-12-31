package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.TrustId;

/** The Insurance Act's Part V (life insurance), for a contract made in the province (s. 172(1)). */
final class OntarioInsuranceAct implements ProvincialInsuranceLaw {

    @Override
    public Province province() {
        return Province.ON;
    }

    /**
     * With no beneficiary surviving the insured, the share is payable to the insured, the person who makes the
     * contract with the insurer (the policy's owner), or their personal representative (s. 194(1)(c), 171(1)
     * "insured"): the owner's estate where the owner died first.
     */
    @Override
    @Statute(act = Act.ONTARIO_INSURANCE_ACT, section = "171(1) \"insured\"", name = "Insured")
    @Statute(act = Act.ONTARIO_INSURANCE_ACT, section = "172(1)", name = "Application of Part")
    @Statute(act = Act.ONTARIO_INSURANCE_ACT, section = "194(1)(c)", name = "No surviving beneficiary")
    public PartyId withNoBeneficiary(PartyId owner, boolean ownersDeath) {
        return ownersDeath
                ? TrustId.estateOf(owner.findPerson()
                        .orElseThrow(() -> new IllegalArgumentException("Only a person dies: " + owner)))
                : owner;
    }
}
