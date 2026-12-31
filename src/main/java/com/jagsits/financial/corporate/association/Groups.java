package com.jagsits.financial.corporate.association;

import com.jagsits.financial.common.id.PartyId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The groups of persons (two or more) that can be made of some: a few holders a corporation, so every one is tried. */
final class Groups {

    /** Largest set size enumerable with a signed 32-bit bitmask ({@code 1 << n} without overflow). */
    static final int MAX_SUBSET_SIZE = Integer.SIZE - 2;

    private Groups() {}

    static void checkSubsetSize(int n, String kind) {
        if (n > MAX_SUBSET_SIZE) {
            throw new IllegalArgumentException(
                    "Too many " + kind + " (" + n + ") for subset enumeration; at most " + MAX_SUBSET_SIZE);
        }
    }

    static List<Set<PartyId>> of(List<PartyId> persons) {
        int n = persons.size();
        if (n < 2) {
            return List.of();
        }
        checkSubsetSize(n, "persons");
        int total = (1 << n) - n - 1;
        var groups = new ArrayList<Set<PartyId>>(total);
        for (int mask = 1; mask < 1 << n; mask++) {
            int bits = Integer.bitCount(mask);
            if (bits < 2) {
                continue;
            }
            var group = HashSet.<PartyId>newHashSet(bits);
            for (int i = 0; i < n; i++) {
                if ((mask & 1 << i) != 0) {
                    group.add(persons.get(i));
                }
            }
            groups.add(group);
        }
        return groups;
    }
}
