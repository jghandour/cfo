package com.jagsits.financial.accounting.reconcile;

import com.jagsits.financial.common.reference.Calculator;

/**
 * Reconciles a corporation's actual or filed T2 return against {@link com.jagsits.financial.corporate.tax.CorporateTaxCalculator}
 * and returns next year's opening balances.
 */
public interface ReconcileCalculator extends Calculator {

    ReconcileResponse reconcile(ReconcileRequest request);
}
