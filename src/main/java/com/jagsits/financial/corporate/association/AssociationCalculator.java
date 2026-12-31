package com.jagsits.financial.corporate.association;

import com.jagsits.financial.common.reference.Calculator;

/**
 * A taxation year's related and associated corporations (ITA s. 251, 256; T2 Schedule 9), from who holds their shares
 * and who is related to whom. It reads no tables.
 */
public interface AssociationCalculator extends Calculator {
    AssociationResponse calculate(AssociationRequest request);
}
