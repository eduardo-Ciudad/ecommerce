package com.eduardo.ecomerce.domain.outfit;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Cores de uma variante já classificadas: as famílias coloridas (neutro não entra),
 * se tem estampa e se alguma cor foi reconhecida.
 */
public record ColorProfile(Set<ColorFamily> colorful, boolean patterned, boolean known) {

    public ColorProfile {
        colorful = colorful == null || colorful.isEmpty()
                ? Collections.unmodifiableSet(EnumSet.noneOf(ColorFamily.class))
                : Collections.unmodifiableSet(EnumSet.copyOf(colorful));
    }

    public static ColorProfile unknown() {
        return new ColorProfile(Set.of(), false, false);
    }

    public boolean isNeutralOnly() {
        return known && colorful.isEmpty();
    }

    public boolean sharesFamilyWith(ColorProfile other) {
        return !Collections.disjoint(colorful, other.colorful);
    }
}
