package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialTypes;
import tools.jackson.databind.annotation.JsonTypeIdResolver;

/** Its type is by province: the same facts the province's part of the sales tax credits' residence is built from. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonTypeIdResolver(ProvincialTypes.class)
public interface ProvincialHome {

    Province province();
}
