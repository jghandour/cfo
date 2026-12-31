package com.jagsits.financial.accounting.compliance;

import com.jagsits.financial.accounting.compliance.ComplianceRequest.WindUpType;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.EventType;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.MinuteBookEntry;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.MinuteBookEntryType;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.reference.TablesUsed;
import java.util.ArrayList;
import java.util.List;

/**
 * Ontario corporate-law minute-book entries under the Business Corporations Act (OBCA).
 */
class OntarioCompliance implements ProvincialCompliance {

    /** OBCA s. 140.2(4): record changes to the ISC register within 15 days of becoming aware. */
    private static final int ISC_UPDATE_DAYS = 15;

    /** OBCA s. 193(4): file notice of voluntary winding-up resolution with the Director within 10 days. */
    private static final int WINDING_UP_NOTICE_DAYS = 10;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(TimeLimits timeLimits) {
        return timeLimits.tablesUsed(Province.ON);
    }

    @Override
    public List<MinuteBookEntry> minuteBookEntries(ComplianceRequest request, TimeLimits timeLimits) {
        var entries = new ArrayList<MinuteBookEntry>();

        // Annual ISC register review duty (OBCA s. 140.2(3))
        entries.add(MinuteBookEntry.builder()
                .type(MinuteBookEntryType.ISC_REGISTER_ANNUAL_REVIEW)
                .event(EventType.ANNUAL)
                .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                .section("140.2(3)")
                .eventDate(request.getTaxYearEnd())
                .build());

        for (var dividend : request.getDividends()) {
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.DIVIDEND_DECLARATION_AND_SOLVENCY)
                    .event(EventType.DIVIDEND)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("38(1), (3)")
                    .eventDate(dividend.getPayableDate())
                    .build());
        }

        for (var redemption : request.getRedemptions()) {
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.SHARE_REDEMPTION_AND_SOLVENCY)
                    .event(EventType.REDEMPTION)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("32(1), (2)")
                    .eventDate(redemption.getDate())
                    .build());
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.STATED_CAPITAL_REDUCTION)
                    .event(EventType.REDEMPTION)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("35(1)")
                    .eventDate(redemption.getDate())
                    .build());
            // Note: a redemption that changes significant-control ownership (25%+) also triggers a conditional
            // ISC_REGISTER_UPDATE within 15 days under OBCA s. 140.2(1), (4).
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.SECURITIES_REGISTER_UPDATE)
                    .event(EventType.REDEMPTION)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("141(1)")
                    .eventDate(redemption.getDate())
                    .build());
        }

        request.findEstateFreeze().ifPresent(freeze -> {
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.ARTICLES_OF_AMENDMENT_SPECIAL_RESOLUTION)
                    .event(EventType.ESTATE_FREEZE)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("168(1), (5), 171(1)")
                    .eventDate(freeze.getDate())
                    .build());
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.SHARE_EXCHANGE_DIRECTORS_RESOLUTION)
                    .event(EventType.ESTATE_FREEZE)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("23(4), 24(3)")
                    .eventDate(freeze.getDate())
                    .build());
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.SHARE_CERTIFICATES_ISSUANCE)
                    .event(EventType.ESTATE_FREEZE)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("54(1), (3)")
                    .eventDate(freeze.getDate())
                    .build());
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.SECURITIES_REGISTER_UPDATE)
                    .event(EventType.ESTATE_FREEZE)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("141(1), (2)")
                    .eventDate(freeze.getDate())
                    .build());
            entries.add(MinuteBookEntry.builder()
                    .type(MinuteBookEntryType.ISC_REGISTER_UPDATE)
                    .event(EventType.ESTATE_FREEZE)
                    .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                    .section("140.2(1), (4)")
                    .eventDate(freeze.getDate())
                    .due(timeLimits.dueDay(freeze.getDate().plusDays(ISC_UPDATE_DAYS), Province.ON))
                    .build());
        });

        request.findWindUp().ifPresent(windUp -> {
            if (windUp.getType() == WindUpType.VOLUNTARY_WINDING_UP) {
                entries.add(MinuteBookEntry.builder()
                        .type(MinuteBookEntryType.VOLUNTARY_WINDING_UP_SPECIAL_RESOLUTION)
                        .event(EventType.WIND_UP)
                        .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                        .section("193(1)")
                        .eventDate(windUp.getResolutionDate())
                        .build());
                entries.add(MinuteBookEntry.builder()
                        .type(MinuteBookEntryType.VOLUNTARY_WINDING_UP_DIRECTOR_NOTICE)
                        .event(EventType.WIND_UP)
                        .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                        .section("193(4)")
                        .eventDate(windUp.getResolutionDate())
                        .due(timeLimits.dueDay(
                                windUp.getResolutionDate().plusDays(WINDING_UP_NOTICE_DAYS), Province.ON))
                        .build());
            } else {
                entries.add(MinuteBookEntry.builder()
                        .type(MinuteBookEntryType.VOLUNTARY_DISSOLUTION_AUTHORIZATION)
                        .event(EventType.WIND_UP)
                        .act(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT)
                        .section("237, 238")
                        .eventDate(windUp.getResolutionDate())
                        .build());
            }
        });

        return entries;
    }
}
