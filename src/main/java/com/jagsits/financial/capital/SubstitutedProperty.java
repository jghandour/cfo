package com.jagsits.financial.capital;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest.Disposition;
import com.jagsits.financial.common.Units;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A disposition's substituted property (s. 54 "superficial loss" (a), (b); s. 40(3.3)(b), (c)): what the seller or a
 * person affiliated with it acquired in the period from 30 days before to 30 days after and owns at its end. Unit by
 * unit, an acquired unit substituting for one disposed of; the units an account holds are told apart from another
 * account's (docs/model/capital-property.md), so each account's substitutes are the fewer of the units acquired into
 * it in the period while its holder was affiliated and those it holds at the period's end while affiliated. A seller
 * dead by the period's end owns nothing then and is affiliated with no one (s. 70(5), 251.1(1)): no loss in the 30 days
 * before a death is superficial.
 */
@RequiredArgsConstructor
final class SubstitutedProperty {

    private final HeldProperty property;
    private final YearlyAffiliations affiliated;
    private final int periodDays;

    /**
     * @param holder the account's holder at the period's end
     */
    @Builder(toBuilder = true)
    record Substitute(BigDecimal units, Holder holder) {
        Substitute {
            requireNonNull(units);
            requireNonNull(holder);
        }
    }

    static BigDecimal total(Map<AccountId, Substitute> substitutes) {
        return substitutes.values().stream().map(Substitute::units).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "54 \"superficial loss\"", name = "Superficial loss")
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.3)", name = "When subsection (3.4) applies")
    Map<AccountId, Substitute> of(Holder seller, Disposition disposition) {
        LocalDate from = disposition.getDate().minusDays(periodDays);
        LocalDate to = disposition.getDate().plusDays(periodDays);
        int end = property.lastOnOrBefore(to);
        var acquired = new LinkedHashMap<AccountId, Units>();
        var acquisitions = property.acquisitions(disposition.getSecurity());
        for (int i = HeldProperty.firstOnOrAfter(acquisitions, from);
                i < acquisitions.size() && !acquisitions.get(i).date().isAfter(to);
                i++) {
            HeldProperty.Acquired a = acquisitions.get(i);
            if (affiliated.affiliated(seller, a.holder(), affiliated.at(a.date(), a.atDeath()))) {
                acquired.merge(a.account(), a.units(), Units::plus);
            }
        }
        var substitutes = new LinkedHashMap<AccountId, Substitute>();
        var atEnd = affiliated.at(to, true);
        acquired.forEach((account, bought) -> {
            Holder holder = property.holderOf(account, end);
            if (!affiliated.affiliated(seller, holder, atEnd)) {
                return;
            }
            BigDecimal units = bought.min(property.units(account, disposition.getSecurity(), end))
                    .value();
            if (units.signum() > 0) {
                substitutes.put(
                        account,
                        Substitute.builder().units(units).holder(holder).build());
            }
        });
        return substitutes;
    }
}
