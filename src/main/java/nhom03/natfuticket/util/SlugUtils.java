package nhom03.natfuticket.util;

import java.text.Normalizer;
import java.util.regex.Pattern;

public final class SlugUtils {

    private SlugUtils() {}

    private static final Pattern NON_LATIN = Pattern.compile("[^\\w-]");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s]+");
    private static final Pattern MULTIPLE_DASH = Pattern.compile("-{2,}");
    private static final Pattern LEADING_TRAILING_DASH = Pattern.compile("^-|-$");
    private static final int MAX_SLUG_BASE_LENGTH = 160;

    public static String toSlug(String input) {
        if (input == null || input.isBlank()) return "su-kien";
        String normalized = Normalizer.normalize(input.trim(), Normalizer.Form.NFD);
        normalized = normalized.replaceAll("[\\p{InCombiningDiacriticalMarks}]", "");
        // Tiếng Việt: đ → d, Đ → D
        normalized = normalized.replace("đ", "d").replace("Đ", "D");
        normalized = normalized.toLowerCase();
        normalized = WHITESPACE.matcher(normalized).replaceAll("-");
        normalized = NON_LATIN.matcher(normalized).replaceAll("");
        normalized = MULTIPLE_DASH.matcher(normalized).replaceAll("-");
        normalized = LEADING_TRAILING_DASH.matcher(normalized).replaceAll("");
        if (normalized.length() > MAX_SLUG_BASE_LENGTH) {
            normalized = normalized.substring(0, MAX_SLUG_BASE_LENGTH);
            int lastDash = normalized.lastIndexOf('-');
            if (lastDash > MAX_SLUG_BASE_LENGTH / 2) normalized = normalized.substring(0, lastDash);
        }
        return normalized.isBlank() ? "su-kien" : normalized;
    }
}
