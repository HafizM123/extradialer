package com.hafizm.extradialer;

import static android.Manifest.permission.WRITE_CONTACTS;
import static com.hafizm.extradialer.DialerTest.click;
import static com.hafizm.extradialer.DialerTest.find;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Looper;
import android.provider.ContactsContract;
import android.widget.EditText;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ContactSaveTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private final Account selected = new Account("b@example.invalid", Directory.GOOGLE);
    private final Provider provider = new Provider();

    @Before public void setup() {
        shadowOf(app).grantPermissions(WRITE_CONTACTS);
        shadowOf(AccountManager.get(app)).addAccount(new Account("a@example.invalid", Directory.GOOGLE));
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider);
    }

    private void fill(CreateActivity a) {
        ((EditText) find(a.getWindow().getDecorView(), "")).setText("Sample");
        click(a, "Choose a Google account");
        var request = shadowOf(a).getNextStartedActivityForResult();
        a.onActivityResult(request.requestCode, Activity.RESULT_OK, new Intent()
                .putExtra(AccountManager.KEY_ACCOUNT_TYPE, selected.type)
                .putExtra(AccountManager.KEY_ACCOUNT_NAME, selected.name));
    }

    private void drain() throws Exception {
        Directory.IO.submit(() -> {}).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void removedAccountCannotFallBackAndProviderFailureAllowsRetry() throws Exception {
        Intent intent = new Intent(app, CreateActivity.class).putExtra("number", "5550102");
        try (var controller = Robolectric.buildActivity(CreateActivity.class, intent).setup()) {
            var a = controller.get();
            fill(a);
            click(a, "Save to Google");
            drain();
            assertEquals(0, provider.attempts);
            assertFalse(a.isFinishing());

            shadowOf(AccountManager.get(app)).addAccount(selected);
            provider.fail = true;
            click(a, "Save to Google");
            drain();
            assertEquals(1, provider.attempts);
            assertFalse(a.isFinishing());

            provider.fail = false;
            click(a, "Save to Google");
            drain();
            assertTrue(a.isFinishing());
            assertEquals(2, provider.attempts);
            assertEquals(selected.name, provider.target);
        }
    }

    @Test public void doubleSaveAndRotationWriteOneBatchToAccountB() throws Exception {
        shadowOf(AccountManager.get(app)).addAccount(selected);
        Intent intent = new Intent(app, CreateActivity.class).putExtra("number", "5550102");
        CountDownLatch gate = new CountDownLatch(1);
        try (var controller = Robolectric.buildActivity(CreateActivity.class, intent).setup()) {
            var a = controller.get();
            fill(a);
            Directory.IO.submit(() -> gate.await(10, TimeUnit.SECONDS));
            click(a, "Save to Google");
            click(a, "Save to Google");
            a = controller.recreate().get();
            gate.countDown();
            drain();
            assertTrue(a.isFinishing());
            assertEquals(1, provider.attempts);
            assertEquals(selected.name, provider.target);
        } finally {
            gate.countDown();
        }
    }

    @Test public void invalidExtensionIsNotSilentlyConvertedIntoDigits() throws Exception {
        Intent intent = new Intent(app, CreateActivity.class).putExtra("number", "5550102 ext 3");
        try (var controller = Robolectric.buildActivity(CreateActivity.class, intent).setup()) {
            var a = controller.get();
            fill(a);
            click(a, "Save to Google");
            var phone = (EditText) find(a.getWindow().getDecorView(), "5550102 ext 3");
            assertNotNull(phone.getError());
            drain();
            assertEquals(0, provider.attempts);
        }
    }

    private static final class Provider extends ContentProvider {
        int attempts;
        String target;
        boolean fail;
        @Override public ContentProviderResult[] applyBatch(ArrayList<ContentProviderOperation> ops) {
            attempts++;
            if (fail) throw new SecurityException("Provider denied write");
            target = ops.get(0).resolveValueBackReferences(null, 0)
                    .getAsString(ContactsContract.RawContacts.ACCOUNT_NAME);
            ContentProviderResult[] results = new ContentProviderResult[ops.size()];
            for (int i = 0; i < results.length; i++) {
                results[i] = new ContentProviderResult(Uri.withAppendedPath(ops.get(i).getUri(), "1"));
            }
            return results;
        }
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues values) { throw new AssertionError(); }
        @Override public int delete(Uri uri, String where, String[] args) { throw new AssertionError(); }
        @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new AssertionError(); }
        @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
            throw new AssertionError();
        }
    }
}
