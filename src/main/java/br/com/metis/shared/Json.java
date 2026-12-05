package br.com.metis.shared;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Serialização dos DTOs fixos da demo, sem biblioteca externa. */
public final class Json {
    private Json() {}

    public static String text(String input) {
        var result = new StringBuilder("\"");
        input.codePoints().forEach(cp -> {
            switch (cp) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\b' -> result.append("\\b");
                case '\f' -> result.append("\\f");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (cp < 32) result.append("\\u%04x".formatted(cp));
                    else result.appendCodePoint(cp);
                }
            }
        });
        return result.append('"').toString();
    }

    public static <T> String array(List<T> values, Function<T, String> serializer) {
        return values.stream().map(serializer).collect(Collectors.joining(",", "[", "]"));
    }
}
