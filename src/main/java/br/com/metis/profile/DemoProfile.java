package br.com.metis.profile;

import br.com.metis.shared.Json;

import java.text.Normalizer;

public record DemoProfile(String name, String activity) {
    public static final DemoProfile SAMPLE = new DemoProfile("Mariana Alves", "Manicure autônoma");

    public DemoProfile {
        name = validate(name, "nome fictício", 80);
        activity = validate(activity, "atividade do negócio", 80);
    }

    public String json() {
        return "{\"name\":" + Json.text(name) + ",\"activity\":" + Json.text(activity) + "}";
    }

    private static String validate(String value, String field, int maxLength) {
        if (value == null || value.codePoints().anyMatch(cp -> Character.isISOControl(cp)
                || Character.getType(cp) == Character.FORMAT
                || Character.getType(cp) == Character.LINE_SEPARATOR
                || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR)) {
            throw new Invalid("Informe " + field + " em uma linha.");
        }
        String normalized = Normalizer.normalize(value.strip(), Normalizer.Form.NFC);
        if (normalized.length() > maxLength || normalized.codePoints().filter(Character::isLetter).count() < 2) {
            throw new Invalid("Informe " + field + " com pelo menos duas letras e até " + maxLength + " caracteres.");
        }
        return normalized;
    }

    public static final class Invalid extends IllegalArgumentException {
        Invalid(String message) { super(message); }
    }
}
