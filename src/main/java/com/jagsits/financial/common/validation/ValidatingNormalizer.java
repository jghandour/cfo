package com.jagsits.financial.common.validation;

import jakarta.validation.Validator;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class ValidatingNormalizer<Q> implements RequestNormalizer<Q> {

    @Getter(AccessLevel.PROTECTED)
    private final Validator validator;

    @Override
    public final Q normalize(Q request) {
        Q completed = complete(request);
        validate(completed);
        return completed;
    }

    /** Fills in what validation needs. It runs first, so what it reads may still be missing. */
    protected Q complete(Q request) {
        return request;
    }

    /**
     * Refuses what the completed request's constraints refuse. A calculator whose refusals gather adds its own to them
     * here, so the response names every one.
     */
    protected void validate(Q completed) {
        InvalidRequestException.throwIfInvalid(validator, completed);
    }
}
