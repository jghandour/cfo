package com.jagsits.financial.planning.projection.validation;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.OutsidePerson;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.UnionRelationship;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.Trust;
import jakarta.validation.ConstraintViolation;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link YearEndHeirsRelated}: non-December corporations whose deaths leave no unrelated holder acquiring control pass
 * (ITA ss. 249(4)(a), 251.2(2)(a), 256(7)(a)(i)(C), (D) and (ii)(B)).
 */
class YearEndHeirsRelatedTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final PersonId KIM = PersonId.of("kim");
    private static final TrustId PAT_TRUST = TrustId.of("pat-trust");

    @Test
    void soleShareholderDyingAfterCommonLawSeparationPasses() {
        var request = baseRequest()
                .relationships(List.of(UnionRelationship.builder()
                        .type(UnionRelationship.Type.COMMON_LAW)
                        .personIds(List.of(ALEX, SAM))
                        .startDate(LocalDate.parse("2010-01-01"))
                        .endDate(LocalDate.parse("2027-06-30"))
                        .build()))
                .corporations(List.of(holdco("alex-holdco", List.of(ALEX)), holdco("sam-holdco", List.of(SAM))))
                .build();

        assertThat(yearEndHeirsRelatedViolations(request)).isEmpty();
    }

    @Test
    void marriedSpouseTakingByWillBesideOutsideTrusteePasses() {
        var request = baseRequest()
                .relationships(List.of(UnionRelationship.builder()
                        .type(UnionRelationship.Type.MARRIED)
                        .personIds(List.of(ALEX, SAM))
                        .startDate(LocalDate.parse("2010-01-01"))
                        .build()))
                .outsidePeople(List.of(OutsidePerson.builder().id(KIM).build()))
                .trusts(List.of(Trust.builder()
                        .id(PAT_TRUST)
                        .name("Pat's trust")
                        .created(LocalDate.parse("2020-01-01"))
                        .trusteeIds(List.of(KIM))
                        .beneficiaries(List.of(
                                Trust.Beneficiary.builder().beneficiaryId(SAM).build()))
                        .build()))
                .corporations(List.of(holdco("alex-holdco", List.of(ALEX, PAT_TRUST))))
                .build();

        assertThat(yearEndHeirsRelatedViolations(request)).isEmpty();
    }

    @Test
    void separatedHolderBesideOutsideTrusteeIsRefused() {
        var request = baseRequest()
                .relationships(List.of(UnionRelationship.builder()
                        .type(UnionRelationship.Type.MARRIED)
                        .personIds(List.of(ALEX, SAM))
                        .startDate(LocalDate.parse("2010-01-01"))
                        .endDate(LocalDate.parse("2027-06-30"))
                        .build()))
                .outsidePeople(List.of(OutsidePerson.builder().id(KIM).build()))
                .trusts(List.of(Trust.builder()
                        .id(PAT_TRUST)
                        .name("Pat's trust")
                        .created(LocalDate.parse("2020-01-01"))
                        .trusteeIds(List.of(KIM))
                        .beneficiaries(List.of(
                                Trust.Beneficiary.builder().beneficiaryId(SAM).build()))
                        .build()))
                .corporations(List.of(holdco("alex-holdco", List.of(ALEX, PAT_TRUST))))
                .build();

        assertThat(yearEndHeirsRelatedViolations(request)).containsExactly("corporations[0].taxYearEnd");
    }

    private static ProjectionRequest.ProjectionRequestBuilder baseRequest() {
        return ProjectionRequest.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .people(List.of(
                        taxpayer(ALEX, "Alex", LocalDate.parse("1976-01-01"), 52),
                        taxpayer(SAM, "Sam", LocalDate.parse("1978-01-01"), 60)))
                .accounts(List.of(ChequingAccount.builder()
                        .id(AccountId.of("chequing"))
                        .ownerId(ALEX)
                        .balance(Money.ZERO)
                        .build()));
    }

    private static Taxpayer taxpayer(PersonId id, String name, LocalDate birthDate, int lifeExpectancy) {
        return Taxpayer.builder()
                .id(id)
                .name(name)
                .birthDate(birthDate)
                .retirementDate(LocalDate.parse("2026-06-30"))
                .lifeExpectancy(lifeExpectancy)
                .residences(List.of(Residence.builder()
                        .from(LocalDate.MIN)
                        .province(Province.ON)
                        .build()))
                .build();
    }

    private static Corporation holdco(String id, List<PartyId> holders) {
        return Corporation.builder()
                .id(CorporationId.of(id))
                .name(id)
                .province(Province.ON)
                .taxYearEnd(MonthDay.parse("--06-30"))
                .shareholders(holders.stream()
                        .map(h -> Corporation.Shareholder.builder().holderId(h).build())
                        .toList())
                .build();
    }

    private List<String> yearEndHeirsRelatedViolations(ProjectionRequest request) {
        return planNormalizer.validator(request).validate(request).stream()
                .filter(v -> v.getConstraintDescriptor().getAnnotation() instanceof YearEndHeirsRelated)
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .toList();
    }
}
