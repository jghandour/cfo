package com.jagsits.financial.planning.projection.validation;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.person.ProvincialHome;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ValidPropertiesTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void householdUnmodelledCanadianProvinceDoesNotReportOutsideCanada() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "properties": [
                    {
                      "id": "bc-home",
                      "name": "BC Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "provinceOrState": "CA-BC",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "2026-06-01"}
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Canadian province or territory")
                .hasMessageNotContaining("outside Canada");
    }

    @Test
    void householdUsStateReportsOutsideCanada() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "properties": [
                    {
                      "id": "fl-home",
                      "name": "FL Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "provinceOrState": "US-FL",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "2026-06-01"}
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("outside Canada");
    }

    @Test
    void corporateUnmodelledCanadianProvinceAndUsStateReportDistinctMessages() {
        var bcRequest = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 0}],
                      "shareholders": [{"holderId": "alex", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {
                          "id": "bc-rental",
                          "name": "BC Rental",
                          "type": "RENTAL",
                          "provinceOrState": "CA-BC",
                          "value": 500000,
                          "sold": {"_type": "DATE", "date": "2028-06-01"}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(bcRequest))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Canadian province or territory")
                .hasMessageNotContaining("outside Canada");

        var flRequest = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 0}],
                      "shareholders": [{"holderId": "alex", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {
                          "id": "fl-rental",
                          "name": "FL Rental",
                          "type": "RENTAL",
                          "provinceOrState": "US-FL",
                          "value": 500000,
                          "sold": {"_type": "DATE", "date": "2028-06-01"}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(flRequest))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("outside Canada");
    }

    @Test
    void refusesPurchaseProvincialSubtypeMismatchedWithPropertyProvinceOrState() {
        var mismatched = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "properties": [
                    {
                      "id": "bc-home",
                      "name": "BC Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "provinceOrState": "CA-BC",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "2025-06-01"},
                      "purchase": {
                        "provincial": {
                          "_type": "ON",
                          "singleFamilyResidences": 1
                        }
                      }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(mismatched))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("properties[0].purchase.provincial");

        var matching = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "properties": [
                    {
                      "id": "on-home",
                      "name": "ON Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "provinceOrState": "CA-ON",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {
                        "provincial": {
                          "_type": "ON",
                          "singleFamilyResidences": 1
                        }
                      }
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatCode(() -> planNormalizer.validate(matching)).doesNotThrowAnyException();
    }

    @Test
    void refusesTaxpayerProvincialHomeMismatchedWithResidences() {
        var base = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55,
                      "residences": [{"from": "1980-01-01", "province": "ON"}]
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ]
                }
                """, ProjectionRequest.class);

        ProvincialHome mismatched = () -> null;
        var invalid = base.withPeople(List.of(base.getTaxpayers().getFirst().withProvincialHome(mismatched)));

        assertThatThrownBy(() -> planNormalizer.validate(invalid))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].provincialHome");
    }

    @Test
    void refusesCorporatePurchaseProvincialMismatchedWithPropertySubdivision() {
        var mismatched = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareClasses": [{"id": "common", "_type": "COMMON", "name": "Common", "paidUpCapital": 100}],
                      "shareholders": [
                        {"holderId": "alex", "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}]}
                      ],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Cash", "balance": 1000000}
                      ],
                      "properties": [
                        {
                          "id": "bc-rental",
                          "name": "BC Rental",
                          "type": "RENTAL",
                          "provinceOrState": "CA-BC",
                          "value": 500000,
                          "acquired": {"_type": "DATE", "date": "2026-06-01"},
                          "purchase": {
                            "provincial": {
                              "_type": "ON",
                              "singleFamilyResidences": 1
                            }
                          }
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(mismatched))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].properties[0].purchase.provincial");
    }

    @Test
    void refusesAccountReferencesOnCorporatePropertiesAndChecksHouseholdAccounts() {
        var corpAccountRefs = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 500000}
                      ],
                      "properties": [
                        {
                          "id": "corp-rental",
                          "name": "Corp Rental",
                          "type": "RENTAL",
                          "value": 500000,
                          "acquired": {"_type": "DATE", "date": "2026-06-01"},
                          "purchase": {"fromAccountId": "corp-cash"},
                          "rental": {"grossRents": 24000, "rentsToAccountId": "cash"},
                          "sold": {"_type": "DATE", "date": "2028-06-01"},
                          "sale": {"proceedsToAccountId": "corp-cash"}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(corpAccountRefs))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].properties[0].purchase.fromAccountId")
                .hasMessageContaining("corporations[0].properties[0].rental.rentsToAccountId")
                .hasMessageContaining("corporations[0].properties[0].sale.proceedsToAccountId")
                .hasMessageContaining("corporate property")
                .hasMessageNotContaining("must be an account id");

        var unknownHouseholdAccounts = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "properties": [
                    {
                      "id": "hh-rental",
                      "name": "Rental",
                      "type": "RENTAL",
                      "ownerId": "alex",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {"fromAccountId": "missing-buy"},
                      "rental": {"grossRents": 24000, "rentsToAccountId": "missing-rent"},
                      "sold": {"_type": "DATE", "date": "2028-06-01"},
                      "sale": {"proceedsToAccountId": "missing-sale"}
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(unknownHouseholdAccounts))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("properties[0].purchase.fromAccountId")
                .hasMessageContaining("properties[0].rental.rentsToAccountId")
                .hasMessageContaining("properties[0].sale.proceedsToAccountId")
                .hasMessageContaining("must be an account id");
    }

    @Test
    void enforcesDateOrderFlipAndShareBoundsOnCorporateProperties() {
        var soldBeforeAcquired = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "properties": [
                    {
                      "id": "hh-land",
                      "name": "HH Land",
                      "type": "LAND",
                      "ownerId": "alex",
                      "value": 200000,
                      "acquired": {"_type": "DATE", "date": "2027-06-01"},
                      "sold": {"_type": "DATE", "date": "2027-01-01"}
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 500000}
                      ],
                      "properties": [
                        {
                          "id": "corp-land",
                          "name": "Corp Land",
                          "type": "LAND",
                          "value": 300000,
                          "acquired": {"_type": "DATE", "date": "2027-06-01"},
                          "sold": {"_type": "DATE", "date": "2027-01-01"}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(soldBeforeAcquired))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("properties[0].sold")
                .hasMessageContaining("corporations[0].properties[0].sold")
                .hasMessageContaining("must not be before acquired");

        var flippedCorpRental = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 500000}
                      ],
                      "properties": [
                        {
                          "id": "corp-flip",
                          "name": "Corp Flip",
                          "type": "RENTAL",
                          "value": 500000,
                          "acquired": {"_type": "DATE", "date": "2026-01-01"},
                          "sold": {"_type": "DATE", "date": "2026-09-01"}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        // Flipped corporate housing unit sold within 365 days is now accepted and taxed as business income (s. 12(12)).
        assertThatCode(() -> planNormalizer.validate(flippedCorpRental)).doesNotThrowAnyException();

        var shortHeldCorpLand = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 500000}
                      ],
                      "properties": [
                        {
                          "id": "corp-land",
                          "name": "Corp Land",
                          "type": "LAND",
                          "value": 300000,
                          "acquired": {"_type": "DATE", "date": "2026-01-01"},
                          "sold": {"_type": "DATE", "date": "2026-09-01"}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatCode(() -> planNormalizer.validate(shortHeldCorpLand)).doesNotThrowAnyException();

        var invalidShares = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 500000}
                      ],
                      "properties": [
                        {
                          "id": "corp-rental",
                          "name": "Corp Rental",
                          "type": "RENTAL",
                          "value": 500000,
                          "acquired": {"_type": "DATE", "date": "2026-01-01"},
                          "purchase": {"buildingShareOfCost": 1.2},
                          "rental": {"grossRents": 24000, "incomeUseShare": -0.1},
                          "sold": {"_type": "DATE", "date": "2028-06-01"},
                          "sale": {"buildingShareOfValue": 1.5}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(invalidShares))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].properties[0].purchase.buildingShareOfCost")
                .hasMessageContaining("corporations[0].properties[0].rental.incomeUseShare")
                .hasMessageContaining("corporations[0].properties[0].sale.buildingShareOfValue")
                .hasMessageContaining("must be between 0 and 1");
    }

    @Test
    void refusesCommissionRateAboveOne() {
        var invalid = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "2020-01-01"},
                      "sold": {"_type": "DATE", "date": "2028-06-01"},
                      "sale": {"commissionRate": 1.05}
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 500000}
                      ],
                      "properties": [
                        {
                          "id": "corp-rental",
                          "name": "Corp Rental",
                          "type": "RENTAL",
                          "value": 500000,
                          "acquired": {"_type": "DATE", "date": "2020-01-01"},
                          "sold": {"_type": "DATE", "date": "2028-06-01"},
                          "sale": {"commissionRate": 1.25}
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> planNormalizer.validate(invalid))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("properties[0].sale.commissionRate")
                .hasMessageContaining("corporations[0].properties[0].sale.commissionRate");
    }

    @Test
    void refusesDistributedOnWindingUpUnlessCorporatePropertySoldOnOrBeforeClosing() {
        String template = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "subco",
                      "name": "SubCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "holdco"}],
                      "closes": %s,
                      "distributedOnWindingUp": true,
                      "accounts": [
                        {"id": "subco-cash", "_type": "CHEQUING", "name": "SubCo Cash", "balance": 50000}
                      ],
                      "properties": [
                        {
                          "id": "subco-rental",
                          "name": "SubCo Rental",
                          "type": "RENTAL",
                          "value": 500000,
                          "acquired": {"_type": "DATE", "date": "2020-01-01"}%s
                        }
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "holdco-cash", "_type": "CHEQUING", "name": "HoldCo Cash", "balance": 50000}
                      ]
                    }
                  ]
                }
                """;

        // sold == null with explicit closing date -> refused
        var unsold = Json.mapper()
                .readValue(
                        template.formatted("{\"_type\": \"DATE\", \"date\": \"2028-06-30\"}", ""),
                        ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(unsold))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].properties[0]")
                .hasMessageContaining("88(1)(a)");

        // sold > closes (explicit dates) -> refused
        var soldAfterClosing = Json.mapper()
                .readValue(
                        template.formatted(
                                "{\"_type\": \"DATE\", \"date\": \"2028-06-30\"}",
                                ", \"sold\": {\"_type\": \"DATE\", \"date\": \"2028-07-01\"}"),
                        ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(soldAfterClosing))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].properties[0]")
                .hasMessageContaining("88(1)(a)");

        // sold > closes (plan-relative RETIREMENT closes on 2029-12-31; sold on 2030-01-01 is after closing) -> refused
        var soldAfterRelativeClosing = Json.mapper()
                .readValue(
                        template.formatted(
                                "{\"_type\": \"RETIREMENT\", \"personId\": \"alex\"}",
                                ", \"sold\": {\"_type\": \"DATE\", \"date\": \"2030-01-01\"}"),
                        ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(soldAfterRelativeClosing))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].properties[0]")
                .hasMessageContaining("88(1)(a)");

        // sold == closes (explicit dates) -> accepted
        var soldOnClosing = Json.mapper()
                .readValue(
                        template.formatted(
                                "{\"_type\": \"DATE\", \"date\": \"2028-06-30\"}",
                                ", \"sold\": {\"_type\": \"DATE\", \"date\": \"2028-06-30\"}"),
                        ProjectionRequest.class);
        assertThatCode(() -> planNormalizer.validate(soldOnClosing)).doesNotThrowAnyException();

        // sold < closes (explicit dates) -> accepted
        var soldBeforeClosing = Json.mapper()
                .readValue(
                        template.formatted(
                                "{\"_type\": \"DATE\", \"date\": \"2028-06-30\"}",
                                ", \"sold\": {\"_type\": \"DATE\", \"date\": \"2028-01-15\"}"),
                        ProjectionRequest.class);
        assertThatCode(() -> planNormalizer.validate(soldBeforeClosing)).doesNotThrowAnyException();

        // sold == closes (plan-relative RETIREMENT closes on 2029-12-31) -> accepted
        var soldOnRelativeClosing = Json.mapper()
                .readValue(
                        template.formatted(
                                "{\"_type\": \"RETIREMENT\", \"personId\": \"alex\"}",
                                ", \"sold\": {\"_type\": \"DATE\", \"date\": \"2029-12-31\"}"),
                        ProjectionRequest.class);
        assertThatCode(() -> planNormalizer.validate(soldOnRelativeClosing)).doesNotThrowAnyException();
    }
}
