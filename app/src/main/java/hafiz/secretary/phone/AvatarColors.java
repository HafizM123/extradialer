package hafiz.secretary.phone;

import android.graphics.Color;

import java.text.Normalizer;

final class AvatarColors {
    // One swatch per A–Z initial. Keep the order stable across app updates.
    private static final int[] PALETTE = {
            0xff1e40af, 0xfffecdd3, 0xff065f46, 0xfffed7aa, 0xff6b21a8, 0xffbae6fd,
            0xff9f1239, 0xffd9f99d, 0xff155e75, 0xffddd6fe, 0xff92400e, 0xff99f6e4,
            0xff3f6212, 0xfffbcfe8, 0xff3730a3, 0xfffde68a, 0xff0f766e, 0xffbfdbfe,
            0xff9d174d, 0xffbbf7d0, 0xff9a3412, 0xffe9d5ff, 0xff334155, 0xfffef08a,
            0xff136398, 0xffe2e8f0
    };

    private AvatarColors() {}

    static String initial(String name) {
        String normalized = Normalizer.normalize(name.trim(), Normalizer.Form.NFC);
        if (normalized.isEmpty() || !Character.isLetter(normalized.codePointAt(0))) return "#";
        return new String(Character.toChars(Character.toUpperCase(normalized.codePointAt(0))));
    }

    static int background(String initial) {
        int letter = Normalizer.normalize(initial, Normalizer.Form.NFD).codePointAt(0);
        int index = letter >= 'A' && letter <= 'Z' ? letter - 'A'
                : Math.floorMod(letter, PALETTE.length);
        return PALETTE[index];
    }

    static int foreground(int background) {
        // Select the higher-contrast text color using the background's relative luminance.
        return Color.luminance(background) > 0.179f ? Color.BLACK : Color.WHITE;
    }
}
