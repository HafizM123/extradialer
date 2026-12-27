package hafiz.secretary.phone;

import static org.junit.Assert.*;

import android.graphics.Color;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class AvatarColorsTest {
    @Test public void latinInitialsGetDistinctReadableSwatches() {
        Set<Integer> colors = new HashSet<>();
        for (char letter = 'A'; letter <= 'Z'; letter++) {
            int background = AvatarColors.background(String.valueOf(letter));
            assertTrue(colors.add(background));
            float bg = Color.luminance(background);
            float fg = Color.luminance(AvatarColors.foreground(background));
            assertTrue((Math.max(bg, fg) + 0.05f) / (Math.min(bg, fg) + 0.05f) >= 4.5f);
        }
    }

    @Test public void matchingInitialsShareAColor() {
        assertEquals("A", AvatarColors.initial("  amina"));
        assertEquals("É", AvatarColors.initial("E\u0301va"));
        assertEquals(AvatarColors.background("A"), AvatarColors.background(AvatarColors.initial("Alice")));
        assertEquals(AvatarColors.background("E"), AvatarColors.background(AvatarColors.initial("Éva")));
        assertEquals("李", AvatarColors.initial("李明"));
        assertEquals("#", AvatarColors.initial("+14155550123"));
    }
}
