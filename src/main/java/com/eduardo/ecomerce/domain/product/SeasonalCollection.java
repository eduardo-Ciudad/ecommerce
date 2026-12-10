package com.eduardo.ecomerce.domain.product;

import java.util.List;
import java.util.Locale;

public enum SeasonalCollection {

    NATAL(
            List.of("%vermelh%", "%vinho%", "%marsala%"),
            List.of("%natal%", "%noel%"),
            List.of("natal", "natalino", "natalina"),
            List.of("roupa", "look")
    );

    static final int MAX_COLOR_PATTERNS = 3;
    static final int MAX_NAME_PATTERNS = 3;

    private final List<String> colorPatterns;
    private final List<String> namePatterns;
    private final List<String> triggerTokens;
    private final List<String> fillerTokens;

    SeasonalCollection(List<String> colorPatterns, List<String> namePatterns,
                       List<String> triggerTokens, List<String> fillerTokens) {
        this.colorPatterns = colorPatterns;
        this.namePatterns = namePatterns;
        this.triggerTokens = triggerTokens;
        this.fillerTokens = fillerTokens;
    }

    public List<String> getColorPatterns() {
        return colorPatterns;
    }

    public List<String> getNamePatterns() {
        return namePatterns;
    }

    public static SeasonalCollection fromParam(String param) {
        if (param == null || param.isBlank()) {
            return null;
        }
        String normalized = param.trim().toUpperCase(Locale.ROOT);
        for (SeasonalCollection collection : values()) {
            if (collection.name().equals(normalized)) {
                return collection;
            }
        }
        return null;
    }

    public static SeasonalCollection fromTokens(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return null;
        }
        for (SeasonalCollection collection : values()) {
            if (tokens.stream().anyMatch(collection.triggerTokens::contains)) {
                return collection;
            }
        }
        return null;
    }

    public List<String> remainingTokens(List<String> tokens) {
        if (tokens == null) {
            return List.of();
        }
        return tokens.stream()
                .filter(token -> !triggerTokens.contains(token) && !fillerTokens.contains(token))
                .toList();
    }
}
