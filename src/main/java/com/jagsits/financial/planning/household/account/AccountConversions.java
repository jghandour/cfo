package com.jagsits.financial.planning.household.account;

import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.person.Timeline;
import java.util.List;

public interface AccountConversions {

    List<LifeEvent> of(List<Account> accounts, DrawdownPolicy policy, Timeline timeline, List<LifeEvent> events);
}
