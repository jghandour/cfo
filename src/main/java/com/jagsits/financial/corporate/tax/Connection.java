package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;

/**
 * Whether a corporation is connected with the payer of a dividend it receives (s. 186(4)): it controls the payer (a),
 * with the persons it doesn't deal with at arm's length (s. 186(2): more than half the voting shares), or holds more
 * than 10% of the payer's voting shares and of the fair market value of all its issued shares (b). A party is named by
 * its id within the request, whichever kind it is. A dividend a trust designated to it (s. 104(19)) is read the same:
 * the trust's shares count toward (a) where the trust is among its persons not at arm's length (s. 251(1)(b)), never
 * toward (b), which asks what "the particular corporation owned".
 */
final class Connection {

    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private Connection() {}

    @Statute(act = Act.INCOME_TAX_ACT, section = "186(2)", name = "Control of a payer corporation")
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    static boolean connected(CorporateTaxYear holder, TaxableDividendReceived received) {
        return received.findPayerShareholdings()
                .map(held -> connected(holder, held))
                .orElse(false);
    }

    /**
     * Exactly, by the shares and values themselves: no rounding of a share decides a threshold. The values are read
     * only where (b) decides ({@link #valuesRead}).
     */
    static boolean connected(CorporateTaxYear holder, Shareholdings held) {
        var votes = Votes.of(holder, held);
        return votes.controlled() || (votes.overTenPercent() && overTenPercentOfValue(holder, held));
    }

    /**
     * Whether s. 186(4)(b)(ii) decides the connection, and so reads each class's fair market value: the corporation
     * holds more than 10% of the voting shares and doesn't control the payer ((a)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    static boolean valuesRead(CorporateTaxYear holder, Shareholdings held) {
        var votes = Votes.of(holder, held);
        return !votes.controlled() && votes.overTenPercent();
    }

    private static boolean overTenPercentOfValue(CorporateTaxYear holder, Shareholdings held) {
        String own = holder.getId().value();
        var classes = classes(held);
        BigDecimal value = BigDecimal.ZERO;
        for (var k : held.getShareClasses()) {
            value = value.add(k.getFairMarketValuePerShare().value().multiply(k.getIssuedShares()));
        }
        BigDecimal ownValue = BigDecimal.ZERO;
        for (var h : held.getShareholders()) {
            if (h.getHolderId().value().equals(own)) {
                var k = getRequired(classes, h.getShareClassId());
                ownValue = ownValue.add(k.getFairMarketValuePerShare().value().multiply(h.getShares()));
            }
        }
        return ownValue.multiply(BigDecimal.TEN).compareTo(value) > 0;
    }

    private static Map<ShareClassId, ShareClass> classes(Shareholdings held) {
        var classes = new HashMap<ShareClassId, ShareClass>();
        held.getShareClasses().forEach(k -> classes.put(k.getId(), k));
        return classes;
    }

    /** The payer's voting shares: all of them, the corporation's own, and its with its persons not at arm's length. */
    @Builder(toBuilder = true)
    private record Votes(BigDecimal all, BigDecimal own, BigDecimal group) {

        static Votes of(CorporateTaxYear holder, Shareholdings held) {
            String own = holder.getId().value();
            Set<String> notAtArmsLength =
                    holder.getNotAtArmsLengthPersons().stream().map(Id::value).collect(Collectors.toSet());
            var classes = classes(held);
            BigDecimal all = BigDecimal.ZERO;
            for (var k : held.getShareClasses()) {
                all = k.isVoting() ? all.add(k.getIssuedShares()) : all;
            }
            BigDecimal ownVotes = BigDecimal.ZERO;
            BigDecimal groupVotes = BigDecimal.ZERO;
            for (var h : held.getShareholders()) {
                if (!getRequired(classes, h.getShareClassId()).isVoting()) {
                    continue;
                }
                String holderId = h.getHolderId().value();
                boolean isOwn = holderId.equals(own);
                if (isOwn) {
                    ownVotes = ownVotes.add(h.getShares());
                }
                if (isOwn || notAtArmsLength.contains(holderId)) {
                    groupVotes = groupVotes.add(h.getShares());
                }
            }
            return Votes.builder().all(all).own(ownVotes).group(groupVotes).build();
        }

        /** (a), through s. 186(2): more than half the voting shares. */
        boolean controlled() {
            return group.multiply(TWO).compareTo(all) > 0;
        }

        /** (b)(i): more than 10% of the voting shares. */
        boolean overTenPercent() {
            return own.multiply(BigDecimal.TEN).compareTo(all) > 0;
        }
    }
}
