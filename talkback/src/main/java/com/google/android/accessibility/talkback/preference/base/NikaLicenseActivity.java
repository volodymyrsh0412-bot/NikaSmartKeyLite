package com.google.android.accessibility.talkback.preference.base;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** The screen of the activation: the state, the code of the phone, the field for the key, the contacts. */
public class NikaLicenseActivity extends Activity {
    private TextView status;
    private EditText field;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(NikaLicense.t(this, "title"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);

        status = new TextView(this);
        status.setTextSize(18);
        root.addView(status);

        TextView code = new TextView(this);
        code.setText(String.format(NikaLicense.t(this, "device"), NikaLicense.deviceCode(this)));
        code.setTextIsSelectable(true);
        code.setPadding(0, 24, 0, 12);
        root.addView(code);

        button(root, NikaLicense.t(this, "copy"), v -> {
            copy(NikaLicense.deviceCode(this));
            toast(NikaLicense.t(this, "copied"));
        });
        button(root, NikaLicense.t(this, "send"), v -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, String.format(NikaLicense.t(this, "share"), appName(), NikaLicense.deviceCode(this)));
            startActivity(Intent.createChooser(send, NikaLicense.t(this, "send")));
        });
        button(root, "Попросити ключ через інтернет (без Телеграму)", v -> askOnline());

        field = new EditText(this);
        field.setHint(NikaLicense.t(this, "keyhint"));
        field.setContentDescription(NikaLicense.t(this, "keyhint"));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setMinLines(3);
        root.addView(field);

        button(root, NikaLicense.t(this, "paste"), v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData d = cm == null ? null : cm.getPrimaryClip();
            if (d != null && d.getItemCount() > 0 && d.getItemAt(0).getText() != null) {
                field.setText(d.getItemAt(0).getText());
            }
        });
        button(root, NikaLicense.t(this, "activate"), v -> {
            String key = field.getText().toString().trim();
            if (key.isEmpty()) {
                toast(NikaLicense.t(this, "empty"));
                return;
            }
            int r = NikaLicense.activate(this, key);
            if (r == 0) {
                field.setText("");
                toast(NikaLicense.t(this, "ok"));
            } else {
                toast(NikaLicense.errorText(this, r));
            }
            refresh();
        });
        button(root, NikaLicense.t(this, "mail"), v -> {
            Intent mail = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + NikaLicense.EMAIL))
                    .putExtra(Intent.EXTRA_SUBJECT, appName())
                    .putExtra(Intent.EXTRA_TEXT, String.format(NikaLicense.t(this, "share"), appName(), NikaLicense.deviceCode(this)));
            open(mail);
        });
        button(root, NikaLicense.t(this, "tg"), v ->
                open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + NikaLicense.TELEGRAM))));

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (OnlineKey.pending(this)) OnlineKey.check(this, false, this::onlineDone);
    }

    private void onlineDone(String text) {
        if (text == null || text.isEmpty()) return;
        toast(text);
        refresh();
    }

    private void askOnline() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText name = new EditText(this);
        name.setHint("Ваше ім'я");
        name.setContentDescription("Ваше ім'я");
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setText(OnlineKey.savedName(this));
        box.addView(name);
        final EditText phone = new EditText(this);
        phone.setHint("Ваш номер телефону");
        phone.setContentDescription("Ваш номер телефону");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        phone.setText(OnlineKey.savedPhone(this));
        box.addView(phone);
        new AlertDialog.Builder(this).setTitle("Ключ через інтернет").setView(box)
                .setPositiveButton("Далі", (d, w) -> {
                    final String n = name.getText().toString().trim();
                    final String ph = phone.getText().toString().trim();
                    if (n.isEmpty() || ph.isEmpty()) {
                        toast("Спочатку впишіть ім'я і номер телефону.");
                        return;
                    }
                    new AlertDialog.Builder(this).setTitle("На який строк?")
                            .setItems(OnlineKey.termNames(), (d2, which) -> {
                                toast("Надсилаю запит…");
                                OnlineKey.request(this, n, ph, OnlineKey.TERMS[which], this::onlineDone);
                            })
                            .setNegativeButton("Скасувати", null).show();
                })
                .setNegativeButton("Скасувати", null).show();
    }

    private String appName() {
        return "Nika SmartKey";
    }

    private void refresh() {
        String s = NikaLicense.summary(this);
        if (!NikaLicense.allowed(this)) s += "\n" + String.format(NikaLicense.t(this, "contact"), NikaLicense.EMAIL, NikaLicense.TELEGRAM);
        status.setText(s);
        status.announceForAccessibility(s);
    }

    private void button(LinearLayout root, String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(l);
        root.addView(b);
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("code", text));
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            toast(i.getDataString() == null ? "" : i.getDataString());
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        if (status != null) status.announceForAccessibility(text);
    }
}
