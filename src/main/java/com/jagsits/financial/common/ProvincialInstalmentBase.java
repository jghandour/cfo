package com.jagsits.financial.common;

/**
 * An individual's instalment base under a province's own Act, from its tax on the year's return ({@code T}): each
 * province's rules name its statute ({@link InstalmentBases#getProvincial}).
 */
public interface ProvincialInstalmentBase<T> {

    Money instalmentBase(T tax);
}
