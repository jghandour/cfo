package com.jagsits.financial.common.id;

/**
 * An id read from JSON where it may name more than one kind of thing (a person, a corporation or a trust): a bare string doesn't
 * say which, so it waits here until the projection resolves the request against the plan. One left unresolved names
 * nothing in the plan, and validation reports it.
 */
public final class UnresolvedId extends StringId implements PartyId {

    UnresolvedId(String value) {
        super(value);
    }

    @Override
    public boolean resolved() {
        return false;
    }
}
