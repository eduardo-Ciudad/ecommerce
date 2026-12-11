package com.eduardo.ecomerce.domain.productvariant;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Ordena tamanhos como na grade da loja: bebê, números em ordem crescente, letras e o resto no fim. */
public final class SizeSorter {

    private static final List<String> BABY_SIZES = List.of("rn", "p bebê", "m bebê", "g bebê");
    private static final List<String> LETTER_SIZES = List.of("pp", "p", "m", "g", "gg", "xg");

    private static final int BABY = 0;
    private static final int NUMBER = 1;
    private static final int LETTER = 2;
    private static final int OTHER = 3;

    private static final Comparator<String> GRID_ORDER = Comparator
            .comparingInt(SizeSorter::group)
            .thenComparingInt(SizeSorter::rankInGroup)
            .thenComparing(size -> size.toLowerCase(Locale.ROOT));

    private SizeSorter() {
    }

    public static List<String> sort(Collection<String> sizes) {
        if (sizes == null) {
            return List.of();
        }
        return sizes.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(size -> !size.isEmpty())
                .distinct()
                .sorted(GRID_ORDER)
                .toList();
    }

    private static int group(String size) {
        String key = size.toLowerCase(Locale.ROOT);
        if (BABY_SIZES.contains(key)) {
            return BABY;
        }
        if (key.chars().allMatch(Character::isDigit)) {
            return NUMBER;
        }
        if (LETTER_SIZES.contains(key)) {
            return LETTER;
        }
        return OTHER;
    }

    private static int rankInGroup(String size) {
        String key = size.toLowerCase(Locale.ROOT);
        return switch (group(size)) {
            case BABY -> BABY_SIZES.indexOf(key);
            case NUMBER -> key.length() > 9 ? Integer.MAX_VALUE : Integer.parseInt(key);
            case LETTER -> LETTER_SIZES.indexOf(key);
            default -> 0;
        };
    }
}
