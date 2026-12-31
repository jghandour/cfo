package com.jagsits.financial.planning.person;

import java.time.LocalDate;

class DefaultRelationshipNormalizer implements RelationshipNormalizer {

    @Override
    public Relationship normalize(Relationship relationship) {
        return switch (relationship) {
            case UnionRelationship union when union.findStartDate().isEmpty() -> union.withStartDate(LocalDate.MIN);
            case UnionRelationship _, ParentRelationship _ -> relationship;
        };
    }
}
