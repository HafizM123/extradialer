package com.hafizm.extradialer;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.*;

import android.content.ContentProviderResult;
import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.os.Build;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.provider.ContactsContract.RawContacts;
import android.telecom.Call;
import android.telecom.TelecomManager;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicReference;

// Run exclusively on the disposable AOSP emulator via tools/emulator-smoke.sh.
@RunWith(AndroidJUnit4.class)
public class EmulatorTest {
    private final Context context = getInstrumentation().getTargetContext();

    @Before public void emulatorOnly() {
        org.junit.Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("emulatorChecks")));
        assertTrue(Build.HARDWARE.equals("ranchu") || Build.HARDWARE.equals("goldfish"));
        assertEquals(context.getPackageName(), context.getSystemService(TelecomManager.class).getDefaultDialerPackage());
    }

    @Test public void contactBatchRoundTripsThroughAndroidProvider() throws Exception {
        ContentResolver resolver = context.getContentResolver();
        String account = "dialer-test@example.invalid";
        ContentProviderResult[] result = resolver.applyBatch(ContactsContract.AUTHORITY,
                Directory.googleContact(account, "Test Contact", "+14155550123"));
        assertNotNull(result[0].uri);
        try (Cursor c = resolver.query(result[0].uri,
                new String[]{RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE}, null, null, null)) {
            assertTrue(c.moveToFirst());
            assertEquals(account, c.getString(0));
            assertEquals("com.google", c.getString(1));
            Directory data = new Directory(context);
            data.load(context, false);
            assertTrue(data.contacts.stream().anyMatch(e -> e.name.equals("Test Contact")
                    && e.number.equals("+14155550123")));
        } finally {
            resolver.delete(result[0].uri, null, null);
        }
    }

    @Test public void outgoingCallUsesEmulatedModemAndInCallService() {
        AtomicReference<Call> observed = new AtomicReference<>();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(a -> a.place("5550102"));
            long deadline = SystemClock.elapsedRealtime() + 30000;
            while (SystemClock.elapsedRealtime() < deadline) {
                getInstrumentation().runOnMainSync(() -> observed.set(PhoneService.current()));
                if (observed.get() != null && observed.get().getState() == Call.STATE_ACTIVE) break;
                SystemClock.sleep(200);
            }
            assertNotNull("Telecom did not bind Extra Dialer", observed.get());
            assertEquals(Call.STATE_ACTIVE, observed.get().getState());
            assertTrue(PhoneService.number(observed.get()).endsWith("5550102"));
        } finally {
            getInstrumentation().runOnMainSync(() -> {
                Call call = PhoneService.current();
                if (call != null) call.disconnect();
            });
        }
    }
}
