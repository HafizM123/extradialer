package hafiz.secretary.phone;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.os.Build;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
    private static View find(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (text.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())
                || v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) v;
            for (int i = 0; i < children.getChildCount(); i++) {
                View result = find(children.getChildAt(i), text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static View require(MainActivity activity, String label) {
        View v = find(activity.getWindow().getDecorView(), label);
        assertNotNull("Expected visible view " + label, v);
        return v;
    }

    static void tapCall(MainActivity activity) {
        View call = require(activity, "Call");
        while (!call.isClickable()) call = (View) call.getParent();
        assertTrue(call.performClick());
    }

    @Test public void launcherIdentityAndIcon() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        var pm = app.getPackageManager();
        assertEquals("hafiz.secretary.phone", app.getPackageName());
        Intent launcher = pm.getLaunchIntentForPackage(app.getPackageName());
        assertNotNull(launcher);
        assertEquals(MainActivity.class.getName(), launcher.getComponent().getClassName());
        var entry = pm.getActivityInfo(launcher.getComponent(), 0);
        assertEquals("Phone", entry.loadLabel(pm).toString());
        AdaptiveIconDrawable icon = (AdaptiveIconDrawable) app.getDrawable(entry.getIconResource());
        assertNotNull(icon.getBackground());
        assertNotNull(icon.getForeground());
        if (Build.VERSION.SDK_INT >= 33) assertNotNull(icon.getMonochrome());
    }

    @Test public void deepLinkCanBeEditedWithoutCalling() {
        Intent dial = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class)
                .setAction(Intent.ACTION_DIAL).setData(Uri.fromParts("tel", "+1 415 555 0101", null));
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(dial)) {
            screen.onActivity(a -> {
                require(a, "+14155550101");
                require(a, "Delete digit").performClick();
                require(a, "2 ABC").performClick();
                require(a, "+14155550102");
                require(a, "Delete digit").performLongClick();
                require(a, "0 +").performLongClick();
                require(a, "3 DEF").performClick();
                require(a, "+3");
                require(a, "Hide keypad").performClick();
                require(a, "Keypad");
            });
        }
    }

    @Test public void tabsAndKeypadRemainReachable() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                for (String label : new String[]{"Contacts", "Recents", "Keypad"}) {
                    View tab = (View) require(a, label).getParent();
                    tab.performClick();
                    assertTrue(tab.isSelected());
                    if (label.equals("Recents")) {
                        require(a, "Open favorites and frequently dialed").performClick();
                        require(a, "Close favorites").performClick();
                    } else {
                        assertNull(find(a.getWindow().getDecorView(), "Open favorites and frequently dialed"));
                    }
                }
                require(a, "Call");
                require(a, "Hide keypad").performClick();
                require(a, "Open favorites and frequently dialed");
            });
        }
    }
}
