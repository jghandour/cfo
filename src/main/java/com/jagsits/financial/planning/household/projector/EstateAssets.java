package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.planning.common.AccountType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a death's estate holds, thing by thing as the plan has them: each account and each property, the deceased's
 * share of its value at the death and how it passes.
 */
@Builder(toBuilder = true)
public record EstateAssets(List<Asset> assets) {

    public static final EstateAssets NONE = EstateAssets.builder().build();

    public static EstateAssetsBuilder builder() {
        return new EstateAssetsBuilder().assets(List.of());
    }

    public EstateAssets {
        assets = List.copyOf(assets);
    }

    public sealed interface Asset {

        PassesBy passesBy();

        /** The deceased's share of its value at the death. */
        Money value();
    }

    /**
     * An account held at death.
     *
     * @param name the plan's account's
     */
    @Builder(toBuilder = true)
    public record OfAccount(String name, AccountType type, PassesBy passesBy, Money value) implements Asset {
        public OfAccount {
            requireNonNull(name);
            requireNonNull(type);
            requireNonNull(passesBy);
            requireNonNull(value);
        }
    }

    /**
     * A property held at death.
     *
     * @param name the plan's property's
     * @param provinceOrState where it's situated; null: in the deceased's province
     * @param encumbrances the deceased's share of charges registered against the property (e.g. a HELOC)
     */
    @Builder(toBuilder = true)
    public record OfRealEstate(
            String name, @Nullable Subdivision provinceOrState, PassesBy passesBy, Money value, Money encumbrances)
            implements Asset {
        public OfRealEstate {
            requireNonNull(name);
            requireNonNull(passesBy);
            requireNonNull(value);
            requireNonNull(encumbrances);
        }
    }

    /** Shares of the household's private corporations. */
    @Builder(toBuilder = true)
    public record OfShares(PassesBy passesBy, Money value) implements Asset {
        public OfShares {
            requireNonNull(passesBy);
            requireNonNull(value);
        }
    }

    public boolean isEmpty() {
        return assets.isEmpty();
    }

    public EstateAssets plus(EstateAssets other) {
        if (other.isEmpty()) {
            return this;
        }
        if (isEmpty()) {
            return other;
        }
        var combined = new ArrayList<Asset>(assets.size() + other.assets.size());
        combined.addAll(assets);
        combined.addAll(other.assets);
        return toBuilder().assets(combined).build();
    }

    /** What it holds by how it passes, each way's total. */
    public Map<PassesBy, Money> byPassing() {
        var values = new EnumMap<PassesBy, Money>(PassesBy.class);
        assets.forEach(a -> values.merge(a.passesBy(), a.value(), Money::plus));
        return values;
    }
}
