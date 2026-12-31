package com.jagsits.financial.common;

import com.jagsits.financial.common.id.PartyId;

/** A province's insurance law, where it decides who takes a life insurance policy's money. */
public interface ProvincialInsuranceLaw {

    Province province();

    /**
     * To whom the insurance money is payable where the contract's one beneficiary is gone before the insured's death
     * (a corporation dissolved), the contract naming none in its place.
     *
     * @param owner       the policy's owner, who made the contract
     * @param ownersDeath whether the owner, a person, died before the insured
     */
    PartyId withNoBeneficiary(PartyId owner, boolean ownersDeath);
}
