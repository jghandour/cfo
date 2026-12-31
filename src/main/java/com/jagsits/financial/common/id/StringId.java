package com.jagsits.financial.common.id;

import com.jagsits.financial.common.StrongType;

public abstract class StringId extends StrongType<String> implements Id {

    protected StringId(String value) {
        super(value);
    }
}
