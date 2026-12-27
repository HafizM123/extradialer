package hafiz.secretary.phone;

import static android.Manifest.permission.READ_CONTACTS;
import static hafiz.secretary.phone.Directory.Entry;
import static hafiz.secretary.phone.Directory.Recent;
import static hafiz.secretary.phone.Page.*;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.CallLog.Calls;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

final class HomeList extends BaseAdapter {
    private final MainActivity a;
    private final SharedPreferences favoriteNumbers;
    private final ArrayList<Supplier<View>> items = new ArrayList<>();
    private static final int[] AVATARS = {0xffb6c8fe, 0xff0041a2, 0xff802b00, 0xff4b5d8c, BLUE, 0xffdfe2f3};

    HomeList(MainActivity activity) {
        a = activity;
        favoriteNumbers = a.getSharedPreferences("favorite_numbers", android.content.Context.MODE_PRIVATE);
    }
    @Override public int getCount() { return items.size(); }
    @Override public Object getItem(int index) { return items.get(index); }
    @Override public long getItemId(int index) { return index; }
    @Override public boolean areAllItemsEnabled() { return false; }
    @Override public boolean isEnabled(int position) { return false; }
    @Override public View getView(int i, View old, ViewGroup parent) {
        LinearLayout box = old instanceof LinearLayout ? (LinearLayout) old : a.column();
        box.removeAllViews();
        box.addView(items.get(i).get(), a.margin(FILL, WRAP, 0, 2));
        return box;
    }

    void populate(int tab, boolean keypad, boolean picking, String query) {
        items.clear();
        if (keypad || picking || !query.isEmpty()) matches(keypad, picking, query);
        else if (tab == MainActivity.CONTACTS) contacts();
        else recents();
        notifyDataSetChanged();
    }

    private void matches(boolean keypad, boolean picking, String query) {
        if (keypad && query.isEmpty()) return;
        String digits = Numbers.clean(query), folded = Numbers.fold(query);
        List<Entry> results = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Entry e : a.data.contacts) {
            if (picking && e.starred) continue;
            if (Numbers.match(e.folded, e.t9, e.number, folded, digits) && (!picking || seen.add(e.id))) {
                results.add(e);
                if (keypad && results.size() == 3) break;
            }
        }
        boolean valid = Numbers.callable(digits);
        if (keypad) {
            if (results.isEmpty() && valid) newContact(digits);
            for (int i = results.size() - 1; i >= 0; i--) {
                Entry e = results.get(i);
                items.add(() -> contact(e, true, false));
            }
            return;
        }
        if (!a.granted(READ_CONTACTS)) access();
        if (valid && !picking) {
            items.add(() -> a.button(R.drawable.ic_dialpad, "Dial " + digits, a.card, a.primary, () -> a.dial(digits)));
            newContact(digits);
        }
        if (results.isEmpty() && a.granted(READ_CONTACTS))
            message(picking && query.isEmpty() ? "No more contacts to add" : "No matching contacts");
        for (Entry e : results) items.add(() -> contact(e, true, picking));
        if (!picking) {
            items.add(() -> a.button(R.drawable.ic_search, "Search places in Maps", a.card, a.primary,
                    () -> a.launch(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query))))));
        }
    }

    private void newContact(String number) {
        items.add(() -> {
            LinearLayout l = a.button(R.drawable.ic_person_add, "Create new contact", a.card, a.primary, () -> a.create(number));
            l.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            a.pad(l, 16, 0);
            ((LinearLayout.LayoutParams) l.getChildAt(1).getLayoutParams()).width = a.dp(16);
            return l;
        });
    }

    private void contacts() {
        newContact("");
        if (!a.granted(READ_CONTACTS)) { access(); return; }
        if (a.data.contactsFailed) { message("Couldn’t read contacts"); return; }
        if (a.data.me != null) items.add(() -> contact(a.data.me, true, false));
        if (a.data.contacts.isEmpty()) message("No contacts with phone numbers yet");
        String last = "";
        for (Entry e : a.data.contacts) {
            String initial = initial(e.name);
            if (!initial.equals(last)) {
                items.add(() -> heading(initial, a.primary));
                last = initial;
            }
            items.add(() -> contact(e, false, false));
        }
    }

    private void access() {
        items.add(() -> prompt(R.drawable.ic_group, "Find people on your phone",
                "Allow contact access to see names, favorites and matching numbers.", "Allow contacts", a::askContacts));
    }

    void populateFavorites() {
        items.clear();
        if (!a.granted(READ_CONTACTS)) access();
        else favorites();
        notifyDataSetChanged();
    }

    private void favorites() {
        Map<Long, List<Entry>> groups = new LinkedHashMap<>();
        List<Entry> frequent = new ArrayList<>();
        for (Entry e : a.data.contacts) {
            if (e.starred) groups.computeIfAbsent(e.id, id -> new ArrayList<>()).add(e);
            else if (e.number.equals(a.data.lastDialed.get(e.id))) frequent.add(e);
        }
        List<List<Entry>> favorites = new ArrayList<>(groups.values());
        if (favorites.isEmpty())
            items.add(() -> prompt(R.drawable.ic_star_border, "Your favorite people",
                    "Add contacts here for one-tap calling.", "Add favorite", a::pickFavorite));
        for (int i = 0; i < favorites.size(); i += 3) {
            int start = i;
            items.add(() -> favoriteRow(favorites, start));
        }
        items.add(() -> heading("Frequently dialed", a.soft));
        if (frequent.isEmpty()) {
            message(a.canReadCalls() ? "People you call often will appear here."
                    : "Allow call history access to see frequent contacts.");
        } else {
            frequent.sort(Comparator.comparingInt(e -> -a.data.frequency.get(e.id)));
            for (Entry e : frequent.subList(0, Math.min(frequent.size(), 6)))
                items.add(() -> contact(e, true, false));
        }
    }

    private Entry favoriteTarget(List<Entry> choices) {
        if (choices.size() == 1) return choices.get(0);
        long id = choices.get(0).id;
        String saved = favoriteNumbers.getString(String.valueOf(id), null);
        for (Entry entry : choices) if (entry.number.equals(saved)) return entry;
        for (Entry entry : choices) if (entry.preferred) return entry;
        for (Entry entry : choices) if (entry.number.equals(a.data.lastDialed.get(id))) return entry;
        return null;
    }

    private View favoriteRow(List<List<Entry>> favorites, int start) {
        LinearLayout line = a.row();
        a.pad(line, 0, 4);
        for (int j = 0; j < 3; j++) {
            LinearLayout tile = a.column();
            tile.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = a.grow(0, WRAP);
            lp.setMargins(a.dp(j == 0 ? 0 : 6), 0, a.dp(j == 2 ? 0 : 6), 0);
            line.addView(tile, lp);
            if (start + j >= favorites.size()) continue;
            List<Entry> choices = favorites.get(start + j);
            Entry target = favoriteTarget(choices);
            Entry e = target == null ? choices.get(0) : target;
            String label = target == null ? choices.size() + " numbers" : e.label;
            a.pad(tile, 6, 12);
            tile.addView(avatar(e, 64, false, false), a.size(64, 64));
            tile.addView(new View(a), a.size(1, 8));
            tile.addView(a.center(e.name, 14, a.ink, true), a.size(FILL, WRAP));
            tile.addView(a.center(label, 12, a.soft, true), a.size(FILL, WRAP));
            tile.setContentDescription("Call " + e.name + ", " + label);
            a.tap(tile, a.card, 24, () -> {
                if (target == null) chooseNumber(choices, false);
                else a.place(e.number);
            });
            tile.setOnLongClickListener(v -> {
                if (choices.size() > 1) chooseNumber(choices, true);
                else a.details(e, null);
                return true;
            });
        }
        return line;
    }

    private void chooseNumber(List<Entry> choices, boolean details) {
        String[] labels = choices.stream().map(e -> e.label + " · " + a.data.format(e.number))
                .toArray(String[]::new);
        new AlertDialog.Builder(a).setTitle(choices.get(0).name)
                .setItems(labels, (dialog, index) -> {
                    Entry selected = choices.get(index);
                    if (details) a.details(selected, null);
                    else {
                        remember(selected);
                        a.place(selected.number);
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    void remember(Entry entry) {
        favoriteNumbers.edit().putString(String.valueOf(entry.id), entry.number).apply();
        a.refresh(false);
    }

    private void recents() {
        if (!a.isDefault()) {
            items.add(() -> prompt(R.drawable.ic_schedule, "Your calls in one place",
                    "Set this app as your default dialer to see call history and answer incoming calls.",
                    "Set as default", a::setup));
            return;
        }
        Intent settings = a.alertSettings();
        if (settings != null)
            items.add(() -> a.button(R.drawable.ic_call, "Review incoming call alerts",
                    a.dangerBg, a.danger, () -> a.launch(settings)));
        if (!a.canReadCalls()) {
            items.add(() -> prompt(R.drawable.ic_schedule, "Show recent calls",
                    "Allow call history access to see your calls here.", "Allow access", a::setup));
            return;
        }
        if (a.data.callsFailed) { message("Couldn’t read call history"); return; }
        LocalDate today = LocalDate.now(), previous = null;
        int before = items.size();
        List<Recent> stack = null;
        boolean previousSpam = false;
        for (Recent call : a.data.recents) {
            boolean spam = a.flagged(call.entry.number) || call.type == Calls.BLOCKED_TYPE;
            if (a.filter == 1 && call.type != Calls.MISSED_TYPE || a.filter == 2 && !spam) continue;
            LocalDate day = Instant.ofEpochMilli(call.time).atZone(ZoneId.systemDefault()).toLocalDate();
            if (!day.equals(previous)) {
                String label = day.equals(today) ? "Today" : day.equals(today.minusDays(1)) ? "Yesterday"
                        : day.format(DateTimeFormatter.ofPattern(day.getYear() == today.getYear() ? "EEE, MMM d" : "MMM d, yyyy"));
                items.add(() -> heading(label, a.soft));
                previous = day;
                stack = null;
            }
            // Group adjacent calls in the filtered timeline, keeping private callers separate.
            if (stack == null || spam != previousSpam || !sameCaller(stack.get(0), call)) {
                List<Recent> group = new ArrayList<>();
                items.add(() -> recent(group, spam));
                stack = group;
                previousSpam = spam;
            }
            stack.add(call);
        }
        if (items.size() == before) {
            String[] labels = {"No recent calls", "No missed calls", "No spam or blocked calls"};
            String[] body = {"Use the keypad to make your first call.", "You’re all caught up.",
                    "Numbers you mark as spam and blocked calls appear here."};
            items.add(() -> prompt(a.filter == 2 ? R.drawable.ic_report : R.drawable.ic_schedule,
                    labels[a.filter], body[a.filter], null, null));
        }
    }

    private boolean sameCaller(Recent one, Recent two) {
        Entry x = one.entry, y = two.entry;
        if (x.number.isEmpty() || y.number.isEmpty()) return false;
        if ((one.type == Calls.BLOCKED_TYPE) != (two.type == Calls.BLOCKED_TYPE)) return false;
        if (x.id != 0 || y.id != 0) return x.id == y.id;
        return a.data.flagKey(x.number).equals(a.data.flagKey(y.number));
    }

    private void history(List<Recent> calls) {
        if (calls.size() == 1) {
            a.details(calls.get(0).entry, calls.get(0));
            return;
        }
        String[] rows = new String[calls.size()];
        for (int i = 0; i < calls.size(); i++) {
            Recent call = calls.get(i);
            String when = DateFormat.getTimeFormat(a).format(new Date(call.time));
            rows[i] = call.direction() + "  ·  " + when + "  ·  " + a.data.format(call.entry.number);
        }
        new AlertDialog.Builder(a).setTitle(calls.get(0).entry.name + " (" + calls.size() + ")")
                .setItems(rows, (dialog, index) -> {
                    Recent selected = calls.get(index);
                    a.details(selected.entry, selected);
                }).setNegativeButton("Close", null).show();
    }

    private View recent(List<Recent> calls, boolean spam) {
        Recent call = calls.get(0);
        Entry e = call.entry;
        boolean missed = call.type == Calls.MISSED_TYPE;
        boolean outgoing = call.type == Calls.OUTGOING_TYPE;
        String title = call.type == Calls.BLOCKED_TYPE ? "Blocked call" : spam ? "Marked as spam" : e.name;
        if (calls.size() > 1) title += " (" + calls.size() + ")";
        LinearLayout row = entryBox(e, title, missed || spam, spam);
        LinearLayout info = (LinearLayout) row.getChildAt(1);
        LinearLayout detail = a.row();
        if (!spam) {
            int icon = missed ? R.drawable.ic_call_missed : outgoing ? R.drawable.ic_call_made : R.drawable.ic_call_received;
            detail.addView(a.image(icon, missed ? a.danger : outgoing ? 0xff2b9447 : a.primary), a.size(15, 15));
            detail.addView(new View(a), a.size(4, 1));
        }
        String when = DateFormat.getTimeFormat(a).format(new Date(call.time));
        String subtitle = spam && !e.number.isEmpty() ? a.data.format(e.number) : call.direction();
        if (calls.size() > 1 && !spam) {
            long missedCount = calls.stream().filter(r -> r.type == Calls.MISSED_TYPE).count();
            if (missedCount > 0) subtitle = missedCount + " missed";
            if (calls.stream().anyMatch(r -> !r.entry.number.equals(e.number))) subtitle += " · " + e.label;
        }
        detail.addView(a.single(subtitle + " · " + when, 14, a.soft, false));
        info.addView(detail);
        if (!e.number.isEmpty()) {
            if (spam && call.type != Calls.BLOCKED_TYPE)
                row.addView(a.icon(R.drawable.ic_block, a.soft, "Block number", () -> a.block(e.number)), a.size(48, 48));
            else if (!spam) callIcon(row, e);
        }
        a.tap(row, a.card, 24, () -> history(calls));
        return row;
    }

    private View contact(Entry e, boolean type, boolean picking) {
        LinearLayout row = entryBox(e, e.name, false, false);
        String description = (type ? e.label + " · " : "") + a.data.format(e.number);
        ((LinearLayout) row.getChildAt(1)).addView(a.single(description, 14, a.soft, false));
        if (e != a.data.me) {
            if (picking) row.addView(a.image(R.drawable.ic_star_border, a.primary), a.size(48, 48));
            else callIcon(row, e);
        }
        row.setMinimumHeight(a.dp(type ? 68 : 60));
        a.tap(row, e == a.data.me ? a.panel : a.card, 24, () -> {
            if (picking) a.star(e.id, true); else a.details(e, null);
        });
        return row;
    }

    private void callIcon(LinearLayout row, Entry e) {
        row.addView(a.icon(R.drawable.ic_call, a.primary, "Call " + e.name,
                () -> a.place(e.number)), a.size(48, 48));
    }

    private LinearLayout entryBox(Entry e, String title, boolean alert, boolean spam) {
        LinearLayout row = a.row();
        row.setPadding(a.dp(16), a.dp(5), a.dp(8), a.dp(5));
        row.setMinimumHeight(a.dp(68));
        row.addView(avatar(e, 40, alert, spam), a.size(40, 40));
        LinearLayout info = a.column();
        a.pad(info, 12, 2);
        TextView name = a.single(title, 16, alert ? a.danger : a.ink, true);
        name.setPadding(0, 0, 0, a.dp(2));
        info.addView(name);
        row.addView(info, a.grow(0, WRAP));
        return row;
    }

    private String initial(String name) {
        if (name.isEmpty() || !Character.isLetter(name.codePointAt(0))) return "#";
        return name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault());
    }

    private View avatar(Entry e, int size, boolean alert, boolean spam) {
        int index = Math.floorMod(e.name.hashCode(), AVATARS.length);
        View avatar;
        if (alert) avatar = a.image(spam ? R.drawable.ic_report : R.drawable.ic_call_missed, a.danger);
        else if (e.id == 0) avatar = a.image(R.drawable.ic_person, a.selectedText);
        else avatar = a.center(initial(e.name), size == 40 ? 17 : 26,
                    index == 0 || index == 5 ? 0xff1c2e5b : WHITE, size == 40);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatar.setBackground(a.shape(alert ? a.dangerBg : e.id == 0 ? a.selection : AVATARS[index], size));
        return spam ? avatar : a.photos.avatar(a, avatar, e.photo, size);
    }

    private View heading(String label, int color) {
        TextView title = a.single(label, 14, color, true);
        title.setPadding(a.dp(8), a.dp(10), 0, a.dp(5));
        return title;
    }

    private void message(String label) {
        items.add(() -> {
            TextView message = a.text(label, 16, a.soft, false);
            a.pad(message, 16, 32);
            message.setGravity(Gravity.CENTER);
            return message;
        });
    }

    private View prompt(int icon, String title, String subtitle, String action, Runnable onClick) {
        LinearLayout box = a.column();
        box.setGravity(Gravity.CENTER);
        a.pad(box, 20, 40);
        ImageView badge = a.image(icon, a.primary);
        badge.setBackground(a.shape(a.high, 32));
        box.addView(badge, a.size(60, 60));
        TextView heading = a.text(title, 20, a.ink, true);
        heading.setGravity(Gravity.CENTER);
        box.addView(heading, a.margin(FILL, WRAP, 0, 12));
        TextView body = a.text(subtitle, 15, a.soft, false);
        body.setLineSpacing(a.dp(3), 1f);
        body.setGravity(Gravity.CENTER);
        box.addView(body);
        if (action != null) {
            LinearLayout b = a.button(0, action, BLUE, WHITE, onClick);
            a.pad(b, 24, 0);
            box.addView(b, a.margin(WRAP, 48, 0, 20));
        }
        return box;
    }
}
