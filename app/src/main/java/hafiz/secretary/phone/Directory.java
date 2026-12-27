package hafiz.secretary.phone;

import android.Manifest;
import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CallLog.Calls;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.Contacts;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.Profile;
import android.provider.ContactsContract.RawContacts;
import android.telephony.PhoneNumberUtils;
import android.telephony.TelephonyManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Directory {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static final String GOOGLE = "com.google";

    static final class Entry {
        final long id;
        final String name, number, label, folded, t9;
        final boolean starred, preferred;
        final Uri photo;
        Entry(long id, String name, String number, String label, boolean starred) {
            this(id, name, number, label, starred, false);
        }
        Entry(long id, String name, String number, String label, boolean starred, boolean preferred) {
            this(id, name, number, label, starred, preferred, null);
        }
        Entry(long id, String name, String number, String label, boolean starred, boolean preferred, Uri photo) {
            this.photo = photo;
            this.preferred = preferred;
            this.id = id;
            this.name = name == null || name.isEmpty() ? number : name;
            this.number = number;
            this.label = label;
            this.starred = starred;
            folded = Numbers.fold(this.name);
            t9 = Numbers.t9(this.name);
        }
        Uri uri() { return ContentUris.withAppendedId(Contacts.CONTENT_URI, id); }
    }

    static final class Recent {
        final Entry entry;
        final long time, duration, id;
        final int type;
        Recent(Entry entry, long time, long duration, int type, long id) {
            this.entry = entry;
            this.time = time;
            this.duration = duration;
            this.type = type;
            this.id = id;
        }

        String direction() {
            return switch (type) {
                case Calls.OUTGOING_TYPE -> "Outgoing";
                case Calls.MISSED_TYPE -> "Missed";
                case Calls.BLOCKED_TYPE -> "Blocked";
                case Calls.REJECTED_TYPE -> "Declined";
                case Calls.VOICEMAIL_TYPE -> "Voicemail";
                case Calls.ANSWERED_EXTERNALLY_TYPE -> "Answered elsewhere";
                default -> "Incoming";
            };
        }
    }

    final List<Entry> contacts = new ArrayList<>();
    final List<Recent> recents = new ArrayList<>();
    final Map<Long, Integer> frequency = new HashMap<>();
    final Map<Long, String> lastDialed = new HashMap<>();
    private final Map<String, String> keys = new HashMap<>();
    private final Map<String, Entry> byNumber = new HashMap<>();
    Entry me;
    boolean contactsFailed, callsFailed;
    private final String region;

    Directory(Context app) {
        region = country(app);
    }

    static String country(Context context) {
        TelephonyManager tm = context.getSystemService(TelephonyManager.class);
        String iso = null;
        try { if (tm != null) iso = tm.getNetworkCountryIso(); }
        catch (UnsupportedOperationException unavailable) { /* Wi-Fi only device */ }
        if (iso == null || iso.isEmpty()) iso = Locale.getDefault().getCountry();
        return iso.toUpperCase(Locale.ROOT);
    }

    void load(Context app, boolean readLog) {
        if (app.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            try { loadContacts(app); }
            catch (RuntimeException unavailable) { contactsFailed = true; }
            try { loadProfile(app.getContentResolver()); }
            catch (RuntimeException unavailable) { /* Profiles are optional on Android devices. */ }
        }
        if (readLog) {
            try { loadCalls(app.getContentResolver()); }
            catch (RuntimeException unavailable) { callsFailed = true; }
        }
    }

    private void loadProfile(ContentResolver resolver) {
        Uri data = Uri.withAppendedPath(Profile.CONTENT_URI, Contacts.Data.CONTENT_DIRECTORY);
        try (Cursor c = resolver.query(data, new String[]{Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_THUMBNAIL_URI},
                Data.MIMETYPE + "=?", new String[]{Phone.CONTENT_ITEM_TYPE}, null)) {
            if (c != null && c.moveToFirst() && c.getString(2) != null)
                me = new Entry(c.getLong(0), c.getString(1), c.getString(2), "My number", false, false, photo(c.getString(3)));
        }
    }

    private static Uri photo(String uri) {
        return uri == null || uri.isEmpty() ? null : Uri.parse(uri);
    }

    private void loadContacts(Context app) {
        Set<String> seen = new HashSet<>();
        String[] columns = {Phone.CONTACT_ID, Phone.DISPLAY_NAME_PRIMARY, Phone.NUMBER,
                Phone.TYPE, Phone.LABEL, Phone.STARRED, Phone.NORMALIZED_NUMBER, Phone.IS_SUPER_PRIMARY, Phone.PHOTO_THUMBNAIL_URI};
        String order = Phone.SORT_KEY_PRIMARY + " ASC, " + Phone.IS_SUPER_PRIMARY + " DESC";
        try (Cursor c = app.getContentResolver().query(Phone.CONTENT_URI, columns, null, null, order)) {
            if (c == null) { contactsFailed = true; return; }
            while (c.moveToNext()) {
                String number = Numbers.clean(c.getString(2));
                if (!Numbers.callable(number)) continue;
                CharSequence type = Phone.getTypeLabel(app.getResources(), c.getInt(3), c.getString(4));
                String normalized = c.getString(6);
                if (normalized != null && normalized.startsWith("+") && number.matches("[+]?[0-9]+"))
                    keys.put(number, normalized);
                String key = flagKey(number);
                long id = c.getLong(0);
                if (!seen.add(id + ":" + key)) continue;
                Entry e = new Entry(id, c.getString(1), number, type.toString(), c.getInt(5) != 0,
                        c.getInt(7) != 0, photo(c.getString(8)));
                contacts.add(e);
                byNumber.putIfAbsent(number, e);
                byNumber.putIfAbsent(key, e);
            }
        }
    }

    private void loadCalls(ContentResolver resolver) {
        Uri log = Calls.CONTENT_URI.buildUpon().appendQueryParameter(Calls.LIMIT_PARAM_KEY, "500").build();
        String[] cols = {Calls.NUMBER, Calls.DATE, Calls.DURATION, Calls.TYPE,
                Calls._ID, Calls.NUMBER_PRESENTATION};
        try (Cursor c = resolver.query(log, cols, null, null, Calls.DEFAULT_SORT_ORDER)) {
            if (c == null) { callsFailed = true; return; }
            while (c.moveToNext()) {
                int presentation = c.getInt(5);
                String number = presentation == Calls.PRESENTATION_ALLOWED ? Numbers.clean(c.getString(0)) : "";
                if (!Numbers.callable(number)) number = "";
                Entry contact = byNumber.get(number);
                if (!number.isEmpty() && contact == null) {
                    contact = byNumber.get(flagKey(number));
                }
                int type = c.getInt(3);
                String unknown = presentation == Calls.PRESENTATION_RESTRICTED ? "Private number" : "Unknown caller";
                Entry entry = contact == null
                        ? new Entry(0, number.isEmpty() ? unknown : format(number), number, "", false)
                        : new Entry(contact.id, contact.name, number, contact.label, contact.starred, contact.preferred, contact.photo);
                recents.add(new Recent(entry, c.getLong(1), c.getLong(2), type, c.getLong(4)));
                if (contact != null && type == Calls.OUTGOING_TYPE) {
                    frequency.merge(contact.id, 1, Integer::sum);
                    lastDialed.putIfAbsent(contact.id, contact.number);
                }
            }
        }
    }

    String flagKey(String number) {
        String known = keys.get(number);
        if (known != null) return known;
        if (!number.matches("\\+?[0-9]+")) return number;
        return keys.computeIfAbsent(number, n -> {
            String normalized = PhoneNumberUtils.formatNumberToE164(n, region);
            return normalized == null ? n : normalized;
        });
    }

    String format(String number) {
        if (number.isEmpty() || !number.matches("\\+?[0-9]+")) return number;
        String formatted = PhoneNumberUtils.formatNumber(number, region);
        return formatted == null ? number : formatted;
    }

    // Keep all three writes in one transaction. Never substitute a local account for Google.
    static ArrayList<ContentProviderOperation> googleContact(String account, String name, String phone) {
        String number = Numbers.clean(phone);
        if (account == null || account.trim().isEmpty() || name.trim().isEmpty() || !Numbers.callable(number))
            throw new IllegalArgumentException("Missing contact details");
        ArrayList<ContentProviderOperation> operations = new ArrayList<>();
        operations.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, GOOGLE)
                .withValue(RawContacts.ACCOUNT_NAME, account).build());
        operations.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                .withValue(StructuredName.DISPLAY_NAME, name.trim()).build());
        operations.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                .withValue(Phone.TYPE, Phone.TYPE_MOBILE)
                .withValue(Phone.NUMBER, number).build());
        return operations;
    }
}
