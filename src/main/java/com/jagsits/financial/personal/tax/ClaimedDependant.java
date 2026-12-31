package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import java.util.List;
import java.util.Set;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * A dependant as the household's returns claim them.
 *
 * @param id                identifier matching {@code childCarePayments}, if named
 * @param type              what they are to their claimants: a parent or grandparent may be an eligible dependant at
 *     any age
 * @param netIncome         what reduces an infirm adult's caregiver amount, and the income their own tax is on, which
 *     uses part of a disability amount before it transfers
 * @param medicalExpenses   eligible medical expenses incurred for this dependant, by payer (ITA s. 118.2(1))
 * @param careExpenses      total child care (s. 63) and federal medical care/supervision (s. 118.2) expenses for this
 *     child under 18, reducing the disability supplement past its threshold (s. 118.3(1) C(a) and provincial equivalents)
 * @param spouse            the claimant's spouse, whose own disability amount transfers to them: a dependant only for
 *     what a province gives per dependant, where its rule counts one
 * @param caregiverBarred   no caregiver amount for them on this return: someone claims the amount for an eligible
 *     dependant for them, which bars an adult's on every return (ITA s. 118(4)(c), the claimant's addition instead)
 *     and, between two who aren't a couple, a child's on the other's (s. 118(1)(b.1)(ii): only one who may or could
 *     claim that amount for the child, which s. 118(4)(b) leaves to one), or another claimant claims the caregiver
 *     amount
 * @param disabilityBarred  no disability amount transferred for them on this return: another claimant claims it, or
 *     s. 118.3(2)(a)(ii) read with s. 118(4)(b) and (c) bars it (another claims the amount for an eligible dependant
 *     for them)
 * @param eligibleDependantEntitled someone in the household is entitled to the amount for an eligible dependant for
 *     them (s. 118(1)(b)): at 18 nobody would have the caregiver amount for them (s. 118(4)(c)), so a province's
 *     infirm-child rule that asks what would be claimed at 18 doesn't reach them
 * @param disabilityTransferEntitled with the disability tax credit, someone in the household is entitled to their
 *     disability amount transferred (s. 118.3(2)): one of their claimants it isn't barred for, by an attendant's or a
 *     nursing home's expenses claimed for them ((1)(c), (2)(b)) among the rest, whatever its formula leaves
 * @param eligibleDependantClaimants who of the claimants may claim the amount for an eligible dependant for them (s.
 *     118(1)(b), (4)(b)): the parent the dependant lives with while without a spouse, of two the one they agree on;
 *     null: any of the claimants who qualifies
 * @param eligibleIndividual of the claimants, the one who was their eligible individual (ITA s. 122.6) last in the
 *     year; null: not known apart from them
 * @param claimsGiven       who claims their amounts is given, not chosen: {@code eligibleDependantClaimant} claims the
 *     amount for an eligible dependant for them (s. 118(1)(b)), {@code caregiverClaimant} their caregiver amount (s.
 *     118(1)(b.1), (d)) and {@code disabilityClaimant} their disability amount transferred (s. 118.3(2)), nobody where
 *     null
 * @param eligibleDependantClaimant where the claims are given, who claims the amount for an eligible dependant for them
 * @param caregiverClaimant where the claims are given, who claims their caregiver amount (s. 118(1)(b.1), (d))
 * @param disabilityClaimant where the claims are given, who claims their disability amount transferred (s. 118.3(2))
 * @param rightsOrThingsClaimant whose separate return of rights or things claims the amount for an eligible dependant
 *     for them, given with that return's claims (s. 70(2)(c)); null: nobody's, or chosen
 * @param finalReturnProvincialClaimant whose return claims the province's amount for an eligible dependant for them,
 *     given (TaxpayerIncome.ProvincialClaim); null: nobody's, or chosen
 * @param rightsOrThingsProvincialClaimant the same on a separate return of rights or things
 */
@With
@Builder(toBuilder = true)
public record ClaimedDependant(
        @Nullable PersonId id,
        int age,
        PersonalTaxRequest.Dependant.Type type,
        boolean disabilityTaxCredit,
        boolean infirm,

        @FormLine(
                form = Form.T1_FEDERAL_WORKSHEET,
                line = "31800 line 11",
                name = "Dependant's taxable income from line 26000 of their return",
                precision = Precision.CENTS)
        Money netIncome,

        List<PersonalTaxRequest.MedicalExpense> medicalExpenses,

        @FormLine(
                form = Form.T1_FEDERAL_WORKSHEET,
                line = "31800 line 3",
                name = "Total of child care and attendant care expenses for your dependant",
                precision = Precision.CENTS)
        Money careExpenses,

        Set<PersonId> claimants,
        boolean spouse,
        boolean caregiverBarred,
        boolean disabilityBarred,
        boolean eligibleDependantEntitled,
        boolean disabilityTransferEntitled,
        @Nullable Set<PersonId> eligibleDependantClaimants,
        @Nullable PersonId eligibleIndividual,
        boolean claimsGiven,
        @Nullable PersonId eligibleDependantClaimant,
        @Nullable PersonId caregiverClaimant,
        @Nullable PersonId disabilityClaimant,
        @Nullable PersonId rightsOrThingsClaimant,
        @Nullable PersonId finalReturnProvincialClaimant,
        @Nullable PersonId rightsOrThingsProvincialClaimant) {
    public ClaimedDependant {
        requireNonNull(type);
        requireNonNull(netIncome);
        medicalExpenses = medicalExpenses == null ? List.of() : List.copyOf(medicalExpenses);
        careExpenses = careExpenses == null ? Money.ZERO : careExpenses;
        claimants = Set.copyOf(requireNonNull(claimants));
        eligibleDependantClaimants = eligibleDependantClaimants == null ? null : Set.copyOf(eligibleDependantClaimants);
    }

    public static ClaimedDependantBuilder builder() {
        return new ClaimedDependantBuilder()
                .type(PersonalTaxRequest.Dependant.Type.CHILD)
                .medicalExpenses(List.of())
                .careExpenses(Money.ZERO);
    }

    /** {@code rightsOrThingsProvincialClaimant} on a separate return, else {@code finalReturnProvincialClaimant}. */
    public @Nullable PersonId provincialClaimant(boolean rightsOrThings) {
        return rightsOrThings ? rightsOrThingsProvincialClaimant : finalReturnProvincialClaimant;
    }

    /** Whether any positive attendant or nursing-home expense under s. 118.2(2)(b)/(c)/(d) bars s. 118.3(2). */
    public boolean hasAttendantMedical() {
        for (int i = 0; i < medicalExpenses.size(); i++) {
            var e = medicalExpenses.get(i);
            if (e.getAmount().isPositive() && e.getKind().barsDisabilityAmount()) {
                return true;
            }
        }
        return false;
    }
}
