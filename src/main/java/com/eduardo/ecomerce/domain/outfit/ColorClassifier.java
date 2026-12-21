package com.eduardo.ecomerce.domain.outfit;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lê o texto livre de cor que vem do Bling ("Off-White e Verde", "amarelo panda", "preta")
 * e devolve as famílias de cor da peça. Palavras que sobram depois da cor marcam a peça como estampada.
 */
public final class ColorClassifier {

    private static final Map<String, ColorFamily> KEYWORDS = new LinkedHashMap<>();
    private static final List<String> KEYWORDS_LONGEST_FIRST;

    private static final Set<String> MODIFIERS = Set.of(
            "claro", "clara", "medio", "media", "bebe", "escuro", "escura", "neon", "fluorescente",
            "agua", "musgo", "militar", "pistache", "menta", "erva", "doce", "limao", "piscina",
            "meninas", "meninos"
    );

    static {
        register(ColorFamily.NEUTRO, "offwhite", "branco", "branca", "creme", "natural", "bege", "palha", "caqui",
                "caramelo", "marrom", "chocolate", "preto", "preta", "cinza", "chumbo", "grafite", "mescla",
                "prata", "dourado", "dourada", "azul marinho", "marinho", "jeans", "cru");
        register(ColorFamily.ROSA, "rosa", "pink", "salmao", "coral", "goiaba", "pessego");
        register(ColorFamily.ROXO, "lilas", "roxo", "roxa");
        register(ColorFamily.AZUL, "azul");
        register(ColorFamily.VERDE, "verde");
        register(ColorFamily.AMARELO, "amarelo", "amarela", "mostarda");
        register(ColorFamily.LARANJA, "laranja", "telha", "terracota");
        register(ColorFamily.VERMELHO, "vermelho", "vermelha", "vinho", "marsala");
        List<String> sorted = new ArrayList<>(KEYWORDS.keySet());
        sorted.sort(Comparator.comparingInt(String::length).reversed());
        KEYWORDS_LONGEST_FIRST = List.copyOf(sorted);
    }

    private ColorClassifier() {
    }

    private static void register(ColorFamily family, String... keywords) {
        for (String keyword : keywords) {
            KEYWORDS.put(keyword, family);
        }
    }

    public static ColorProfile classify(String raw) {
        if (raw == null || raw.isBlank()) {
            return ColorProfile.unknown();
        }

        Set<ColorFamily> colorful = EnumSet.noneOf(ColorFamily.class);
        boolean known = false;
        boolean patterned = false;

        for (String part : normalize(raw).split(" e | com ")) {
            String rest = " " + part.trim() + " ";
            for (String keyword : KEYWORDS_LONGEST_FIRST) {
                int index;
                while ((index = indexOfWordStartingWith(rest, keyword)) >= 0) {
                    known = true;
                    ColorFamily family = KEYWORDS.get(keyword);
                    if (family != ColorFamily.NEUTRO) {
                        colorful.add(family);
                    }
                    int end = rest.indexOf(' ', index + keyword.length());
                    rest = rest.substring(0, index) + rest.substring(end);
                }
            }
            for (String word : rest.trim().split(" +")) {
                if (!word.isEmpty() && !MODIFIERS.contains(word)) {
                    patterned = true;
                }
            }
        }

        return known ? new ColorProfile(colorful, patterned, true) : ColorProfile.unknown();
    }

    private static String normalize(String raw) {
        String noAccents = Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT)
                .replace("off-white", "offwhite")
                .replace("off white", "offwhite")
                .replace("-", " e ")
                .replaceAll("[^a-z ]", " ")
                .replaceAll(" +", " ")
                .trim();
    }

    /** Posição do espaço antes da primeira palavra que começa com a palavra-chave, ou -1. */
    private static int indexOfWordStartingWith(String padded, String keyword) {
        int from = 0;
        while (true) {
            int index = padded.indexOf(" " + keyword, from);
            if (index < 0) {
                return -1;
            }
            if (keyword.indexOf(' ') < 0 || padded.charAt(index + 1 + keyword.length()) == ' ') {
                return index;
            }
            from = index + 1;
        }
    }
}
