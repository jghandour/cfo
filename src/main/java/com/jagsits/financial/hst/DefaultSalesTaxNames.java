package com.jagsits.financial.hst;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Province;
import java.util.EnumMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultSalesTaxNames implements SalesTaxNames {

    private final ByProvince<ProvincialHst> provinces;

    @Override
    public Map<Province, String> byProvince() {
        var names = new EnumMap<Province, String>(Province.class);
        provinces.all().forEach(province -> names.put(province.province(), province.name()));
        return names;
    }
}
