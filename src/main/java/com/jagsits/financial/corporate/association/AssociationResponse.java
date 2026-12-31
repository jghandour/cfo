package com.jagsits.financial.corporate.association;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Engine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * The year's related and associated corporations, and the individuals related to each other.
 *
 * @param corporations     by id, in the request's order
 * @param associatedGroups the corporations each associated with every other in the year for section 125 purposes
 *                         (s. 256(1), (2), after any third corporation's Schedule 28 election under s. 256(2)(b)(ii)),
 *                         none inside another: one corporation in two when the year's association changed partners or a
 *                         third corporation elected
 * @param relatedIndividuals each individual the request names or a share register holds, by id in the request's
 *                         order: the other individuals related to them at a time in the year (s. 251(2)(a))
 */
@Builder(toBuilder = true)
public record AssociationResponse(
        Engine engine,
        Year year,

        @FormLine(form = Form.T2, line = "060", name = "Tax year start")
        LocalDate taxYearStart,

        @FormLine(form = Form.T2, line = "061", name = "Tax year-end")
        LocalDate taxYearEnd,

        Map<CorporationId, RelatedAndAssociated> corporations,
        List<AssociatedGroup> associatedGroups,

        @Statute(act = Act.INCOME_TAX_ACT, section = "251(2)", name = "Related persons")
        Map<PersonId, List<PersonId>> relatedIndividuals,

        List<Warning> warnings)
        implements Warned<AssociationResponse> {

    @Override
    public AssociationResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static AssociationResponseBuilder builder() {
        return new AssociationResponseBuilder().warnings(List.of());
    }

    public AssociationResponse {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(year);
        requireNonNull(taxYearStart);
        requireNonNull(taxYearEnd);
        corporations = unmodifiableMap(new LinkedHashMap<>(corporations));
        associatedGroups = List.copyOf(associatedGroups);
        var related = new LinkedHashMap<PersonId, List<PersonId>>();
        relatedIndividuals.forEach((person, others) -> related.put(person, List.copyOf(others)));
        relatedIndividuals = unmodifiableMap(related);
    }

    /**
     * T2 Schedule 9, and the individuals related to the corporation at a time in the year (s. 251(2)(b)).
     *
     * @param businessLimitNil       whether s. 256(2)(b)(ii) deems the corporation's business limit nil for the year
     *                               because it elected on Schedule 28 as a third corporation
     * @param associatedAtYearEnd    the corporations associated with it at the end of the taxation year (s. 256(1),
     *                               (2)(a) read at that time), for a law that asks at a year's end
     * @param relatedCorporations    at a time in the year (s. 251(2)(c), (3)), which Schedule 9 lists under another
     *                               code when one applies
     * @param relatedTrusts          at a time in the year: a trust that controls it or is a member of a related group
     *                               that does, or one related to such a person (s. 251(2)(b))
     * @param notAtArmsLengthPersons the persons it doesn't deal with at arm's length in the year, as the Act deems
     *                               it: those related to it (s. 251(1)(a)), and each trust of the request it or one of
     *                               them is beneficially interested in, directly or through other trusts (s. 251(1)(b),
     *                               248(25)(a)), every one a personal trust. Individuals, corporations and trusts in one
     *                               list on purpose, unlike the related persons beside it: no form splits it, and the
     *                               projection reads it as one
     */
    @Builder(toBuilder = true)
    public record RelatedAndAssociated(
            @FormLine(form = Form.T2, line = "160", name = "Is the corporation an associated CCPC?")
            boolean associated,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "256(2)(b)(ii)",
                    name = "Corporations associated through a third corporation")
            boolean businessLimitNil,

            @Statute(act = Act.INCOME_TAX_ACT, section = "256(1)", name = "Associated corporations")
            List<CorporationId> associatedAtYearEnd,

            List<Schedule9Line> schedule9,

            @Statute(act = Act.INCOME_TAX_ACT, section = "251(2)", name = "Related persons")
            List<PersonId> relatedIndividuals,

            @Statute(act = Act.INCOME_TAX_ACT, section = "251(2)", name = "Related persons")
            List<CorporationId> relatedCorporations,

            @Statute(act = Act.INCOME_TAX_ACT, section = "251(2)", name = "Related persons")
            List<TrustId> relatedTrusts,

            @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
            List<PartyId> notAtArmsLengthPersons,

            @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)(b)", name = "Affiliated persons")
            List<List<PartyId>> controlledBy,

            @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)", name = "Affiliated persons")
            List<PartyId> affiliatedPersons) {

        public RelatedAndAssociated {
            associatedAtYearEnd = List.copyOf(associatedAtYearEnd);
            schedule9 = List.copyOf(schedule9);
            relatedIndividuals = List.copyOf(relatedIndividuals);
            relatedCorporations = List.copyOf(relatedCorporations);
            relatedTrusts = List.copyOf(relatedTrusts);
            notAtArmsLengthPersons = List.copyOf(notAtArmsLengthPersons);
            controlledBy = controlledBy.stream().map(List::copyOf).toList();
            affiliatedPersons = List.copyOf(affiliatedPersons);
        }
    }

    /**
     * A corporation related to or associated with the filer, and the filer's shares of it at the year end.
     *
     * @param relationship the first of Schedule 9's codes that applies: parent (it controls the filer), subsidiary
     *                     (the filer controls it), associated, related but not associated
     */
    @Builder(toBuilder = true)
    public record Schedule9Line(
            @FormLine(form = Form.T2_SCHEDULE_9, line = "100", name = "Name")
            CorporationId corporationId,

            @FormLine(form = Form.T2_SCHEDULE_9, line = "400", name = "Relationship code")
            Relationship relationship,

            @FormLine(form = Form.T2_SCHEDULE_9, line = "500", name = "Number of common shares you own")
            BigDecimal commonShares,

            @FormLine(form = Form.T2_SCHEDULE_9, line = "550", name = "% of common shares you own")
            Rate commonSharesShare,

            @FormLine(form = Form.T2_SCHEDULE_9, line = "600", name = "Number of preferred shares you own")
            BigDecimal preferredShares,

            @FormLine(form = Form.T2_SCHEDULE_9, line = "650", name = "% of preferred shares you own")
            Rate preferredSharesShare) {

        public Schedule9Line {
            requireNonNull(corporationId);
            requireNonNull(relationship);
            requireNonNull(commonShares);
            requireNonNull(commonSharesShare);
            requireNonNull(preferredShares);
            requireNonNull(preferredSharesShare);
        }
    }

    /** Schedule 9 line 400's codes 1 to 4. */
    public enum Relationship {
        PARENT,
        SUBSIDIARY,
        ASSOCIATED,
        RELATED
    }

    @Builder(toBuilder = true)
    public record AssociatedGroup(
            @Statute(act = Act.INCOME_TAX_ACT, section = "256(1)", name = "Associated corporations")
            List<CorporationId> corporationIds) {

        public AssociatedGroup {
            corporationIds = List.copyOf(corporationIds);
        }
    }
}
