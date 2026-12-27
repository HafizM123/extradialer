package com.hafizm.extradialer;

import static android.Manifest.permission.CALL_PHONE;
import static android.Manifest.permission.READ_CALL_LOG;
import static android.Manifest.permission.READ_CONTACTS;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Looper;
import android.provider.CallLog.Calls;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.telecom.TelecomManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowTelecomManager;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w390dp-h850dp-xhdpi")
public class DialerTest {
    private final Application app = RuntimeEnvironment.getApplication();

    private static View find(View v, String label) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (label.equals(v.getContentDescription()) || v instanceof TextView
                && label.equals(((TextView) v).getText().toString())) return v;
        if (v instanceof ViewGroup parent) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = find(parent.getChildAt(i), label);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static void click(MainActivity a, String label) {
        View view = find(a.getWindow().getDecorView(), label);
        assertNotNull(label, view);
        while (!view.isClickable()) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    @Test public void linkDoesNotCallUntilPressedAndPreservesEncodedHash() {
        shadowOf(app).grantPermissions(CALL_PHONE);
        Intent dial = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:*123%23"));
        try (var controller = Robolectric.buildActivity(MainActivity.class, dial).setup()) {
            MainActivity a = controller.get();
            ShadowTelecomManager telecom = shadowOf(a.getSystemService(TelecomManager.class));
            assertTrue(telecom.getAllOutgoingCalls().isEmpty());
            click(a, "Call");
            assertEquals("*123#", telecom.getOnlyOutgoingCall().address.getSchemeSpecificPart());
        }
    }

    @Test public void callPermissionDenialNeverPlacesACall() {
        shadowOf(app).denyPermissions(CALL_PHONE);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            click(a, "Open keypad");
            click(a, "7 PQRS");
            click(a, "5 JKL");
            click(a, "Delete digit");
            click(a, "Call");
            var request = shadowOf(a).getLastRequestedPermission();
            assertArrayEquals(new String[]{CALL_PHONE}, request.requestedPermissions);
            a.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, new int[]{-1});
            assertTrue(shadowOf(a.getSystemService(TelecomManager.class)).getAllOutgoingCalls().isEmpty());
        }
    }

    @Test public void googleBatchAssignsTheChosenAccountAndBackReferences() {
        List<ContentProviderOperation> batch = Directory.googleContact("person@example.invalid", " A. Example ", "+1 415 555 0123");
        assertEquals(3, batch.size());
        assertEquals(ContactsContract.RawContacts.CONTENT_URI, batch.get(0).getUri());
        ContentValues raw = batch.get(0).resolveValueBackReferences(null, 0);
        assertEquals("com.google", raw.getAsString(ContactsContract.RawContacts.ACCOUNT_TYPE));
        assertEquals("person@example.invalid", raw.getAsString(ContactsContract.RawContacts.ACCOUNT_NAME));
        ContentProviderResult[] inserted = {new ContentProviderResult(Uri.parse("content://com.android.contacts/raw_contacts/32"))};
        ContentValues name = batch.get(1).resolveValueBackReferences(inserted, 1);
        ContentValues phone = batch.get(2).resolveValueBackReferences(inserted, 1);
        assertEquals(32L, (long) name.getAsLong(ContactsContract.Data.RAW_CONTACT_ID));
        assertEquals(32L, (long) phone.getAsLong(ContactsContract.Data.RAW_CONTACT_ID));
        assertEquals("A. Example", name.getAsString(StructuredName.DISPLAY_NAME));
        assertEquals("+14155550123", phone.getAsString(Phone.NUMBER));
        assertThrows(IllegalArgumentException.class, () -> Directory.googleContact(null, "Test", "123"));
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void rendersContactsFavoritesHistoryFiltersAndMatches() throws Exception {
        shadowOf(app).grantPermissions(READ_CONTACTS, READ_CALL_LOG);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            shadowOf(a.getSystemService(TelecomManager.class)).setDefaultDialerPackage(a.getPackageName());
            Directory.IO.submit(() -> {}).get();
            shadowOf(Looper.getMainLooper()).idle();
            Directory directory = new Directory(a);
            String[] names = {"Aarav Sharma", "Ananya Iyer", "Dr. Kapoor", "Maa", "Priya Nair", "Rohan Verma", "Siddharth Rao"};
            for (int i = 0; i < names.length; i++) {
                Directory.Entry e = new Directory.Entry(i + 1, names[i], "+1415555010" + i, "Mobile", i < 6);
                directory.contacts.add(e);
                directory.frequency.put(e.id, 2);
                if (i < 4) directory.recents.add(new Directory.Recent(e,
                        System.currentTimeMillis() - i * 86400000L, 60, i + 1, i));
            }
            a.data = directory;
            a.go(MainActivity.CONTACTS);
            render(a, "contacts", "Create new contact", "Aarav Sharma");
            a.go(MainActivity.FAVORITES);
            render(a, "favorites", "Maa", "Frequents");
            a.go(MainActivity.RECENTS);
            render(a, "recents", "Today", "Aarav Sharma");
            click(a, "Missed");
            render(a, "missed", "Dr. Kapoor");
            assertNull(find(a.getWindow().getDecorView(), "Aarav Sharma"));
            a.dial("+14155550100");
            render(a, "keypad", "Aarav Sharma", "Call", "0 +");
        }
    }

    @Test @Config(qualifiers = "w320dp-h568dp-night-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void compactDarkKeypadHasVisibleActions() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a = controller.get();
            a.dial("+14155550123");
            render(a, "compact", "Call", "Delete digit", "Create new contact");
            assertEquals(0xff11131a, a.surface);
            View call = find(a.getWindow().getDecorView(), "Call");
            int[] screen = new int[2];
            call.getLocationInWindow(screen);
            assertTrue(screen[1] > 0 && screen[1] + call.getHeight() <= a.dp(568));
        }
    }

    @Test public void contactEditorRequiresAnExplicitGoogleAccount() {
        Intent create = new Intent(app, CreateActivity.class).putExtra("number", "+14155550123");
        try (var controller = Robolectric.buildActivity(CreateActivity.class, create).setup()) {
            CreateActivity a = controller.get();
            View root = a.getWindow().getDecorView();
            assertNotNull(find(root, "+14155550123"));
            find(root, "Choose a Google account").performClick();
            var request = shadowOf(a).getNextStartedActivityForResult();
            assertArrayEquals(new String[]{"com.google"}, request.intent.getStringArrayExtra("allowableAccountTypes"));
            a.onActivityResult(request.requestCode, android.app.Activity.RESULT_CANCELED, null);
            assertNotNull(find(root, "Choose a Google account"));
            Intent account = new Intent().putExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME, "user@example.invalid")
                    .putExtra(android.accounts.AccountManager.KEY_ACCOUNT_TYPE, "com.google");
            a.onActivityResult(request.requestCode, android.app.Activity.RESULT_OK, account);
            assertNotNull(find(root, "Google  ·  user@example.invalid"));
        }
    }

    private static void render(MainActivity a, String name, String... expected) throws Exception {
        View screen = a.findViewById(android.R.id.content);
        int w = a.dp(a.getResources().getConfiguration().screenWidthDp);
        int h = a.dp(a.getResources().getConfiguration().screenHeightDp);
        screen.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        screen.layout(0, 0, w, h);
        Bitmap image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        screen.draw(new Canvas(image));
        File out = new File("build/reports/screens");
        out.mkdirs();
        try (FileOutputStream file = new FileOutputStream(new File(out, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, file);
        }
        for (String label : expected) {
            View v = find(screen, label);
            assertNotNull(label, v);
            assertTrue(label, v.getWidth() > 0 && v.getHeight() > 0);
        }
    }
}
