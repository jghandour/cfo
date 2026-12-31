package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * Who a slip is made out to, as the caller identifies them: a plan's person or corporation, or any name the caller gives
 * one. Of no kind, so a request carrying it reads back from JSON as it was written.
 */
public final class RecipientId extends StringId {

    private RecipientId(String value) {
        super(value);
    }

    @JsonCreator
    public static RecipientId of(String value) {
        return new RecipientId(value);
    }

    /** A plan's party, by its id. */
    public static RecipientId of(PartyId party) {
        return of(party.value());
    }
}
