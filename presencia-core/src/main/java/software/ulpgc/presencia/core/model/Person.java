package software.ulpgc.presencia.core.model;

import java.util.Locale;

public record Person(String code, String name, String team) {
    public Person {
        code = normalizeCode(code);
        name = required(name, "nombre", 60);
        team = required(team, "equipo", 50);
    }

    public static String normalizeCode(String input) {
        String code = input == null ? "" : input.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z0-9][A-Z0-9-]{1,15}")) {
            throw new IllegalArgumentException("Usa un código de 2 a 16 letras, números o guiones.");
        }
        return code;
    }

    public static String required(String value, String field, int maximum) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > maximum || text.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Indica un " + field + " de 1 a " + maximum + " caracteres.");
        }
        return text;
    }
}
