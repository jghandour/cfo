package com.jagsits.financial.app;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(OntarioBeanConfig.class)
public class ProvincesBeanConfig {}
