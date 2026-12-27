package com.hafizm.extradialer;

import java.text.Normalizer;
import java.util.Locale;

final class Numbers {
    private Numbers() {}

    static final String[] KEYS = {"1","2","3","4","5","6","7","8","9","*","0","#"};
    static final String[] LETTERS = {"","ABC","DEF","GHI","JKL","MNO","PQRS","TUV","WXYZ","","+",""};

    // Never silently dial a truncated number or coerce arbitrary intent text to a number.
    static String clean(String input) {
        if (input == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            int digit = Character.digit(c, 10);
            if (digit >= 0) out.append(digit);
            else if (c == '+' && out.length() == 0 || "*#".indexOf(c) >= 0) out.append(c);
            else if ((c == ',' || c == ';') && out.length() > 0) out.append(c);
            else if ("()-.\u2010\u2011".indexOf(c) < 0 && !Character.isSpaceChar(c)) return "";
        }
        return out.length() <= 128 ? out.toString() : "";
    }

    static boolean callable(String number) {
        return !number.isEmpty() && number.equals(clean(number))
                && number.split("[,;]", 2)[0].matches(".*[0-9*#].*");
    }

    static String fold(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
    }

    static String t9(String name) {
        StringBuilder out = new StringBuilder();
        for (char c : fold(name).toUpperCase(Locale.ROOT).toCharArray()) {
            if (c >= 'A' && c <= 'Z') out.append("22233344455566677778889999".charAt(c - 'A'));
        }
        return out.toString();
    }

    static boolean match(String foldedName, String t9, String number, String query, String digits) {
        return foldedName.contains(query) || !digits.isEmpty() &&
                (number.contains(digits) || t9.startsWith(digits));
    }
}
