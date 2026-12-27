package hafiz.secretary.phone;

import static android.telecom.Call.Details.*;
import static android.telecom.CallAudioState.*;

import android.Manifest;
import android.app.AlertDialog;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract.PhoneLookup;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.telecom.Call;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Chronometer;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public final class CallActivity extends Page {
    private final Handler handler = new Handler(android.os.Looper.getMainLooper());
    private PowerManager.WakeLock proximity;
    private LinearLayout body;
    private boolean keypad;
    private Call displayed, tone;
    private String keys = "";
    private String lookupNumber;
    private long lookupId;
    private TextView digits;
    private final Runnable stopTone = () -> {
        if (tone != null) tone.stopDtmfTone();
        tone = null;
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        PowerManager power = getSystemService(PowerManager.class);
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximity = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "Phone:earpiece");
            proximity.setReferenceCounted(false);
        }
        keypad = saved == null ? getIntent().getBooleanExtra("keypad", false) : saved.getBoolean("pad");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        body = column();
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        pad(body, 22, 20);
        scroll.addView(body);
        content(scroll);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.hasExtra("keypad")) keypad = intent.getBooleanExtra("keypad", false);
        render();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("pad", keypad);
    }

    @Override protected void onResume() {
        super.onResume();
        lookupNumber = null;
        PhoneService.screenChanged = this::render;
        render();
    }

    @Override protected void onPause() {
        PhoneService.screenChanged = null;
        lookupNumber = null;
        handler.removeCallbacks(stopTone);
        stopTone.run();
        nearEar(false);
        super.onPause();
    }

    private void nearEar(boolean enable) {
        if (proximity == null) return;
        if (enable && !proximity.isHeld()) proximity.acquire(4 * 60 * 60 * 1000L);
        if (!enable && proximity.isHeld()) proximity.release();
    }

    private void render() {
        PhoneService service = PhoneService.get();
        Call call = PhoneService.current();
        if (service == null || call == null) { finishAndRemoveTask(); return; }
        if (displayed != call) {
            if (displayed != null) keypad = false;
            keys = "";
            displayed = call;
        }
        boolean incoming = PhoneService.ringing(call);
        boolean active = call.getState() == Call.STATE_ACTIVE;
        int route = service.audio == null ? 0 : service.audio.getRoute();
        nearEar(route == ROUTE_EARPIECE && active && !keypad);
        body.removeAllViews();
        body.addView(center(PhoneService.status(call), 16, primary, true), size(FILL, 42));
        body.addView(new View(this), grow(FILL, 0));
        String name = PhoneService.name(call), number = PhoneService.number(call);
        if (!keypad) {
            String initial = AvatarColors.initial(name);
            Uri photo = null;
            long contactId = 0;
            if (!number.isEmpty() && call.getChildren().isEmpty()) {
                Uri lookup = PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(number).build();
                contactId = contactId(number, lookup);
                if (Build.VERSION.SDK_INT >= 34) photo = call.getDetails().getContactPhotoUri();
                if (photo == null) photo = lookup;
            }
            int background = contactId == 0 ? selection : contactColors().background(contactId);
            int foreground = contactId == 0 ? selectedText : AvatarColors.foreground(background);
            TextView avatar = center(initial, 36, foreground, false);
            avatar.setBackground(shape(background, 56));
            body.addView(photos.avatar(this, avatar, photo, 96), margin(96, 96, 0, 14));
        }
        body.addView(center(name, keypad ? 22 : 30, ink, false), size(FILL, 46));
        if (!name.equals(number) && !number.isEmpty())
            body.addView(center(number, 17, soft, false), size(FILL, 28));
        long connected = call.getDetails().getConnectTimeMillis();
        if (active && connected > 0) {
            Chronometer timer = new Chronometer(this);
            timer.setBase(SystemClock.elapsedRealtime() - Math.max(0, System.currentTimeMillis() - connected));
            timer.setTextColor(primary);
            timer.setTextSize(16);
            timer.setGravity(Gravity.CENTER);
            timer.start();
            body.addView(timer, size(FILL, 32));
        }
        body.addView(new View(this), grow(FILL, 0));
        if (incoming) {
            LinearLayout options = row();
            options.addView(button(R.drawable.ic_call_end, "Decline", RED, WHITE,
                    () -> call.reject(false, null)), grow(0, 64));
            options.addView(new View(this), size(14, 1));
            options.addView(button(R.drawable.ic_call, "Answer", GREEN, WHITE,
                    () -> call.answer(VideoProfile.STATE_AUDIO_ONLY)), grow(0, 64));
            body.addView(options, margin(FILL, WRAP, 0, 32));
            return;
        }
        if (service.waiting == call) {
            body.addView(center("Send " + service.remaining + "?", 16, ink, true));
            LinearLayout decision = row();
            for (boolean proceed : new boolean[]{false, true}) {
                decision.addView(button(0, proceed ? "Send" : "Cancel", panel, primary, () -> {
                    service.waiting = null;
                    call.postDialContinue(proceed);
                    render();
                }), grow(0, 50));
            }
            body.addView(decision, margin(FILL, WRAP, 0, 8));
        }
        if (call.getState() == Call.STATE_SELECT_PHONE_ACCOUNT) {
            accounts(call);
        } else if (keypad) {
            digits = center(keys, 20, primary, true);
            body.addView(digits, size(FILL, 40));
            body.addView(keyGrid(50, key -> {
                stopTone.run();
                handler.removeCallbacks(stopTone);
                tone = call;
                call.playDtmfTone(key.charAt(0));
                handler.postDelayed(stopTone, 160);
                keys += key;
                digits.setText(keys);
            }, null, null));
            body.addView(button(0, "Hide keypad", panel, primary, () -> { keypad = false; render(); }),
                    margin(WRAP, WRAP, 0, 6));
        } else {
            controls(service, call, route);
        }
        LinearLayout end = button(R.drawable.ic_call_end, "End call", RED, WHITE, call::disconnect);
        body.addView(end, margin(168, 62, 0, 18));
    }

    private long contactId(String number, Uri lookup) {
        if (!granted(Manifest.permission.READ_CONTACTS)) return 0;
        if (number.equals(lookupNumber)) return lookupId;
        lookupNumber = number;
        lookupId = 0;
        Directory.IO.execute(() -> {
            long id = 0;
            try (Cursor rows = getContentResolver().query(lookup, new String[]{PhoneLookup._ID},
                    null, null, null)) {
                if (rows != null && rows.moveToFirst()) id = rows.getLong(0);
            } catch (RuntimeException unavailable) { /* Keep the default avatar. */ }
            long result = id;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || !number.equals(lookupNumber)) return;
                lookupId = result;
                if (result != 0 && !keypad && PhoneService.current() != null) render();
            });
        });
        return 0;
    }

    private void accounts(Call call) {
        Bundle extras = call.getDetails().getIntentExtras();
        List<PhoneAccountHandle> choices = extras == null ? null : extras.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS);
        TelecomManager telecom = getSystemService(TelecomManager.class);
        if (choices == null) {
            try { choices = telecom.getCallCapablePhoneAccounts(); }
            catch (SecurityException unavailable) { toast("Allow phone access to choose a SIM"); return; }
        }
        for (PhoneAccountHandle handle : choices) {
            PhoneAccount account;
            try { account = telecom.getPhoneAccount(handle); }
            catch (SecurityException denied) { account = null; }
            String label = account == null ? "SIM " + (choices.indexOf(handle) + 1) : account.getLabel().toString();
            body.addView(button(R.drawable.ic_sim_card, label, selection, selectedText,
                    () -> call.phoneAccountSelected(handle, false)), margin(FILL, 54, 0, 6));
        }
    }

    private void controls(PhoneService service, Call call, int route) {
        LinearLayout first = row(), second = row();
        boolean muted = service.audio != null && service.audio.isMuted();
        control(first, muted ? "Unmute" : "Mute", muted ? R.drawable.ic_mic_off : R.drawable.ic_mic,
                muted, () -> service.setMuted(!muted));
        control(first, "Keypad", R.drawable.ic_dialpad, false, () -> { keypad = true; render(); });
        boolean bluetooth = route == ROUTE_BLUETOOTH;
        control(first, bluetooth ? "Bluetooth" : "Speaker", bluetooth ? R.drawable.ic_bluetooth : R.drawable.ic_volume_up,
                route == ROUTE_SPEAKER || bluetooth, () -> audioMenu(service, route));
        Call held = service.held(call);
        if (held != null) {
            body.addView(center("On hold · " + PhoneService.name(held), 15, soft, true), size(FILL, 36));
            control(second, "Swap", R.drawable.ic_swap_calls, false, held::unhold);
        } else if (call.getDetails().can(CAPABILITY_HOLD)) {
            boolean paused = call.getState() == Call.STATE_HOLDING;
            control(second, paused ? "Resume" : "Hold", paused ? R.drawable.ic_play_arrow : R.drawable.ic_pause,
                    paused, paused ? call::unhold : call::hold);
        }
        if (service.canAddCall())
            control(second, "Add call", R.drawable.ic_add, false, () ->
                    launch(new Intent(this, MainActivity.class).setAction(Intent.ACTION_DIAL)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        if (!call.getConferenceableCalls().isEmpty()) {
            Call other = call.getConferenceableCalls().get(0);
            control(second, "Merge", R.drawable.ic_call_merge, false, () -> call.conference(other));
        } else if (call.getDetails().can(CAPABILITY_MERGE_CONFERENCE))
            control(second, "Merge", R.drawable.ic_call_merge, false, call::mergeConference);
        body.addView(first, size(FILL, 96));
        if (second.getChildCount() > 0) body.addView(second, size(FILL, 96));
    }

    private void control(LinearLayout row, String label, int image, boolean selected, Runnable action) {
        LinearLayout control = column();
        control.setGravity(Gravity.CENTER);
        addControlIcon(control, image, selected);
        control.addView(center(label, 13, ink, true), size(FILL, 26));
        tap(control, 0, 40, action);
        row.addView(control, grow(0, 94));
    }

    private void addControlIcon(LinearLayout control, int icon, boolean selected) {
        View circle = image(icon, selected ? selectedText : ink);
        circle.setBackground(shape(selected ? selection : high, 32));
        control.addView(circle, size(64, 60));
    }

    private void audioMenu(PhoneService service, int route) {
        int available = service.audio == null ? 0 : service.audio.getSupportedRouteMask();
        if ((available & ROUTE_BLUETOOTH) == 0) {
            service.setAudioRoute(route == ROUTE_SPEAKER ? ROUTE_WIRED_OR_EARPIECE : ROUTE_SPEAKER);
            return;
        }
        String[] labels = {"Phone or headset", "Speaker", "Bluetooth"};
        int[] routes = {ROUTE_WIRED_OR_EARPIECE, ROUTE_SPEAKER, ROUTE_BLUETOOTH};
        new AlertDialog.Builder(this).setTitle("Call audio").setItems(labels,
                (dialog, index) -> service.setAudioRoute(routes[index])).show();
    }

    @Override public void onBackPressed() {
        if (keypad) { keypad = false; render(); }
        else moveTaskToBack(true);
    }
}
