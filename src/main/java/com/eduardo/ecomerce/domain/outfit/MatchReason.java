package com.eduardo.ecomerce.domain.outfit;

public enum MatchReason {
    SAME_BRAND,
    NEUTRAL,
    COMPATIBLE;

    public static MatchReason fromScore(int score) {
        return switch (score) {
            case OutfitMatcher.SAME_BRAND -> SAME_BRAND;
            case OutfitMatcher.NEUTRAL -> NEUTRAL;
            case OutfitMatcher.COMPATIBLE -> COMPATIBLE;
            default -> throw new IllegalArgumentException("Pontuação sem motivo: " + score);
        };
    }
}
