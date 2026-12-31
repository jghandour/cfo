package com.jagsits.financial.personal.benefit.credit;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Amounts;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.Unrounded;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import tools.jackson.databind.JsonNode;

/**
 * reference/benefits/credit/{year}/on.json: the Ontario trillium benefit's credits for the benefit year from that July:
 * the Ontario sales tax credit, the energy and property tax credit and the Northern Ontario energy credit.
 */
@Value
@With
@Builder
class OntarioSalesTaxCreditTables implements ReferenceFile, Indexable<OntarioSalesTaxCreditTables> {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year year;
    Money perPerson;
    Money singleThreshold;

    Money familyThreshold;
    Rate reductionRate;
    /**
     * A year's trillium benefit this much or less is paid at once (Taxation Act, 2007 s. 103.3(3.0.1) para. 3).
     */
    Money smallAnnualAmount;
    /**
     * A year's trillium benefit this much or less is nil (s. 103.3(2)).
     */
    Money nilAnnualAmount;
    /**
     * A year's trillium benefit over the nil amount and under this is this (O. Reg. 468/11 s. 3 para. 1).
     */
    Money minimumSinglePayment;
    /** Nothing is repayable for a year this much or less (s. 103.15(2)); not indexed. */
    Money repaymentThreshold;
    /**
     * CRA's seniors' income threshold for the year's base year (s. 103.4(1), (2)).
     */
    Money seniorsIncomeThreshold;
    /** s. 103.4(1). */
    int seniorAge;

    /**
     * The energy and property tax and Northern Ontario energy credits' amounts (ss. 103.9(3), (4), 103.10(3), (4),
     * 103.12(3)), each indexed apart.
     */
    ResidenceAmounts residenceAmounts;

    /** s. 103.9(3), 103.10(3). */
    Rate energyAndPropertyRate;

    /** s. 103.12(3). */
    Rate northernRate;

    /** s. 103.9(3) G (c)(ii), 103.10(3) M (c)(ii). */
    Rate propertyTaxShare;

    /** s. 98(2) para. 3, (3) para. 3. */
    Rate rentShare;

    /** s. 103.9(3) F (b)(iii). */
    Rate longTermCareShare;

    /** s. 98(2) para. 5; not indexed. */
    Money studentResidenceCost;

    /**
     * s. 103.5(2), 103.9(2) para. 2: the age an energy credit reads where the sales tax credit reads 19.
     */
    int residenceCreditAge;

    Indexing indexing;
    /**
     * The amounts before rounding, which the next July's are indexed from (Taxation Act, 2007 s. 23(3.3) G).
     */
    Unrounded unrounded;

    @Override
    public OntarioSalesTaxCreditTables indexed(Factor factor) {
        return unrounded.indexed(this::map, indexing, factor);
    }

    @Override
    public Factor yearlyFactor(Factor ratio) {
        return indexing.yearlyFactor(ratio);
    }

    private OntarioSalesTaxCreditTables map(Amounts f) {
        return withPerPerson(f.at("perPerson", perPerson))
                .withSingleThreshold(f.at("singleThreshold", singleThreshold))
                .withFamilyThreshold(f.at("familyThreshold", familyThreshold))
                .withResidenceAmounts(residenceAmounts.map(f.in("residenceAmounts")));
    }

    @Value
    @With
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class ResidenceAmounts {
        Money energy;
        Money propertyTax;
        Money propertyTaxBase;
        Money singleThreshold;
        Money familyThreshold;
        Money sharedThreshold;
        Money seniorPropertyTax;
        Money seniorPropertyTaxBase;
        Money seniorSingleThreshold;
        Money seniorFamilyThreshold;
        Money seniorSharedThreshold;
        Money northernSingle;
        Money northernSingleThreshold;
        Money northernFamily;
        Money northernFamilyThreshold;

        ResidenceAmounts map(Amounts f) {
            return builder()
                    .energy(f.at("energy", energy))
                    .propertyTax(f.at("propertyTax", propertyTax))
                    .propertyTaxBase(f.at("propertyTaxBase", propertyTaxBase))
                    .singleThreshold(f.at("singleThreshold", singleThreshold))
                    .familyThreshold(f.at("familyThreshold", familyThreshold))
                    .sharedThreshold(f.at("sharedThreshold", sharedThreshold))
                    .seniorPropertyTax(f.at("seniorPropertyTax", seniorPropertyTax))
                    .seniorPropertyTaxBase(f.at("seniorPropertyTaxBase", seniorPropertyTaxBase))
                    .seniorSingleThreshold(f.at("seniorSingleThreshold", seniorSingleThreshold))
                    .seniorFamilyThreshold(f.at("seniorFamilyThreshold", seniorFamilyThreshold))
                    .seniorSharedThreshold(f.at("seniorSharedThreshold", seniorSharedThreshold))
                    .northernSingle(f.at("northernSingle", northernSingle))
                    .northernSingleThreshold(f.at("northernSingleThreshold", northernSingleThreshold))
                    .northernFamily(f.at("northernFamily", northernFamily))
                    .northernFamilyThreshold(f.at("northernFamilyThreshold", northernFamilyThreshold))
                    .build();
        }
    }
}
