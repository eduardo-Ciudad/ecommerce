package com.eduardo.ecomerce.domain.outfit;

/**
 * Diz se a peça candidata combina com a peça vista e o quanto ela é preferida.
 * -1 = não combina; quanto maior, melhor.
 */
public final class OutfitMatcher {

    public static final int NO_MATCH = -1;
    public static final int COMPATIBLE = 1;
    public static final int NEUTRAL = 2;
    public static final int SAME_BRAND = 3;

    private OutfitMatcher() {
    }

    public static int score(ColorProfile viewed, ColorProfile candidate, boolean sameBrand) {
        if (!candidate.known()) {
            return NO_MATCH;
        }
        if (viewed.patterned() && candidate.patterned()) {
            return NO_MATCH;
        }
        if (!viewed.known()) {
            return candidate.isNeutralOnly() ? NEUTRAL : NO_MATCH;
        }

        boolean shared = viewed.sharesFamilyWith(candidate);
        if (sameBrand && shared) {
            return SAME_BRAND;
        }
        if (candidate.isNeutralOnly()) {
            return NEUTRAL;
        }
        if (viewed.isNeutralOnly() || shared) {
            return COMPATIBLE;
        }
        return NO_MATCH;
    }
}
