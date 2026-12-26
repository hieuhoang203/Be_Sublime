package com.example.be_sublime.common;

import java.text.Normalizer;
import java.util.regex.Pattern;

public final class TextSearchUtil {

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private TextSearchUtil() {}

    /**
     * Normalizes text for accent-insensitive & case-insensitive search (supports Vietnamese đ/Đ and diacritics).
     */
    public static String normalize(String input) {
        if (input == null) return "";
        String decomposed = Normalizer.normalize(input.trim(), Normalizer.Form.NFD);
        String stripped = DIACRITICS.matcher(decomposed).replaceAll("");
        return stripped
                .replace('đ', 'd')
                .replace('Đ', 'd')
                .toLowerCase();
    }

    public static boolean contains(String haystack, String query) {
        String normQ = normalize(query);
        if (normQ.isEmpty()) return true;
        return normalize(haystack).contains(normQ);
    }

    public static boolean matchesAny(String query, String... fields) {
        String normQ = normalize(query);
        if (normQ.isEmpty()) return true;
        for (String field : fields) {
            if (field != null && normalize(field).contains(normQ)) {
                return true;
            }
        }
        return false;
    }

}
