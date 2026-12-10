package dev.galib.risklens.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** RFC 9457 problem details body with an extra stable "code" field. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record Problem(String type, String title, int status, String detail, String code, Map<String, String> errors) {

    public static Problem of(int status, String code, String detail, Map<String, String> errors) {
        String slug = code.toLowerCase().replace('_', '-');
        return new Problem("https://risklens.dev/problems/" + slug, title(status), status, detail, code, errors);
    }

    private static String title(int status) {
        return switch (status) {
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 409 -> "Conflict";
            default -> "Error";
        };
    }
}
