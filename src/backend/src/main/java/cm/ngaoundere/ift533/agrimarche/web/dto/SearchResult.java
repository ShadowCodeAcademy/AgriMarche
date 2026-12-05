package cm.ngaoundere.ift533.agrimarche.web.dto;

import java.util.List;

/** Resultat pagine generique renvoye par les endpoints de recherche. */
public record SearchResult<T>(List<T> items, long total, int page, int size, long tookMs) {

    public static <T> SearchResult<T> of(List<T> items, long total, int page, int size, long tookMs) {
        return new SearchResult<>(items, total, page, size, tookMs);
    }
}
