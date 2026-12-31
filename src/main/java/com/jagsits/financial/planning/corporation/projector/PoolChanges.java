package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.ReassessmentChange;

/**
 * A reassessment's change to the accounts a later return opens with: each RDTOH as the reassessed year closes it, its
 * refund taken (each side nil at least, s. 129(4)), and GRIP after eligible dividends within GRIP (s. 89(1) C − G,
 * signed: zero for the corporation's own loss carried back, which reaches GRIP only through the loss year's B; non-zero
 * when another corporation's carry-back moves its Part IV and s. 55(2) gain).
 */
final class PoolChanges {

    private PoolChanges() {}

    static NotionalAccounts rdtohMoved(NotionalAccounts accounts, ReassessmentChange change) {
        return accounts.toBuilder()
                .eligibleRdtoh(accounts.eligibleRdtoh()
                        .plus(change.eligibleRdtohAfterRefund())
                        .atLeastZero())
                .nonEligibleRdtoh(accounts.nonEligibleRdtoh()
                        .plus(change.nonEligibleRdtohAfterRefund())
                        .atLeastZero())
                .grip(accounts.grip().plus(change.gripAfterDividends()))
                .build();
    }
}
