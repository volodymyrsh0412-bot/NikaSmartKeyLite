package com.google.android.accessibility.talkback.preference.base;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Nika SmartKey: the activation key over the internet, for phones without Telegram. The program sends the
 * device code, the name, the phone number and the asked term to the Nika bot; the developer confirms in
 * Telegram; then the program takes the key from the bot and activates itself. The same bot and the same
 * endpoints as Nika Audio; the product is told by prog ("sk" or "skl").
 */
public final class OnlineKey {
    private OnlineKey() { }

    static final String BASE = "https://nika-bot.nika-90404.workers.dev";
    static final String[] TERMS = {"m1", "m3", "m6", "y1", "f"};
    private static final String[] NAMES = {"1 місяць", "3 місяці", "6 місяців", "1 рік", "Безстроково"};
    private static final String PREFS = "online_key";
    private static final long CHECK_MS = 2 * 60 * 1000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean busy = false;

    public interface Done {
        void on(String text);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** "skl" for SmartKey Lite, "sk" for SmartKey. */
    static String prog(Context c) {
        return c.getPackageName().endsWith(".lite") ? "skl" : "sk";
    }

    public static boolean pending(Context c) {
        return !prefs(c).getString("id", "").isEmpty();
    }

    static String savedName(Context c) {
        return prefs(c).getString("name", "");
    }

    static String savedPhone(Context c) {
        return prefs(c).getString("phone", "");
    }

    static String[] termNames() {
        return NAMES.clone();
    }

    private static void post(Done done, String text) {
        if (done != null) MAIN.post(() -> done.on(text));
    }

    /** Sends the request on a background thread. */
    static void request(Context c0, String name, String phone, String term, Done done) {
        final Context c = c0.getApplicationContext();
        prefs(c).edit().putString("name", name).putString("phone", phone).apply();
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("prog", prog(c));
                body.put("code", NikaLicense.deviceCode(c));
                body.put("name", name);
                body.put("phone", phone);
                body.put("term", term);
                String[] r = http("POST", BASE + "/lic/req", body.toString());
                int code = Integer.parseInt(r[0]);
                if (code == 429) {
                    post(done, "Забагато запитів з цього телефона сьогодні. Спробуйте, будь ласка, завтра.");
                    return;
                }
                JSONObject j = new JSONObject(r[1]);
                if (code != 200 || !j.optBoolean("ok") || j.optString("id").isEmpty()) {
                    post(done, "Немає зв'язку з сервером. Перевірте інтернет і спробуйте ще раз.");
                    return;
                }
                prefs(c).edit().putString("id", j.optString("id")).putLong("checked", System.currentTimeMillis()).apply();
                post(done, "Запит надіслано розробнику. Коли він підтвердить, ключ прийде і активує програму сам, потрібен лише інтернет.");
            } catch (Exception e) {
                post(done, "Немає зв'язку з сервером. Перевірте інтернет і спробуйте ще раз.");
            }
        }).start();
    }

    /** Asks the bot once about the request; [done] gets a text only when the key came or the request was declined. */
    public static void check(Context c0, boolean sayWaiting, Done done) {
        final Context c = c0.getApplicationContext();
        final String id = prefs(c).getString("id", "");
        if (id.isEmpty() || busy) return;
        busy = true;
        new Thread(() -> {
            try {
                String url = BASE + "/lic/st?id=" + URLEncoder.encode(id, "UTF-8")
                        + "&code=" + URLEncoder.encode(NikaLicense.deviceCode(c), "UTF-8");
                String[] r = http("GET", url, null);
                prefs(c).edit().putLong("checked", System.currentTimeMillis()).apply();
                if (!"200".equals(r[0])) {
                    if (sayWaiting) post(done, "Немає зв'язку з сервером. Перевірте інтернет і спробуйте ще раз.");
                    return;
                }
                JSONObject j = new JSONObject(r[1]);
                String stt = j.optString("status");
                if ("ok".equals(stt)) {
                    int err = NikaLicense.activate(c, j.optString("key"));
                    prefs(c).edit().remove("id").apply();
                    if (err == 0) post(done, "Ключ прийшов. " + NikaLicense.summary(c) + " Дякуємо за підтримку!");
                    else post(done, NikaLicense.errorText(c, err));
                } else if ("no".equals(stt)) {
                    prefs(c).edit().remove("id").apply();
                    post(done, "Розробник не підтвердив запит на ключ.");
                } else if ("none".equals(stt)) {
                    prefs(c).edit().remove("id").apply();
                } else if (sayWaiting) {
                    post(done, "Запит чекає на розробника.");
                }
            } catch (Exception e) {
                if (sayWaiting) post(done, "Немає зв'язку з сервером. Перевірте інтернет і спробуйте ще раз.");
            } finally {
                busy = false;
            }
        }).start();
    }

    /** Called every minute by the reminder: checks a waiting request once in 2 minutes. */
    public static void tick(Context c, Done done) {
        try {
            if (!pending(c)) return;
            long last = prefs(c).getLong("checked", 0L);
            long now = System.currentTimeMillis();
            if (now - last < CHECK_MS && now >= last) return;
            check(c, false, done);
        } catch (RuntimeException ignored) { }
    }

    private static String[] http(String method, String url, String body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(20000);
        h.setReadTimeout(30000);
        h.setRequestMethod(method);
        h.setRequestProperty("Accept", "application/json");
        if (body != null) {
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream o = h.getOutputStream()) {
                o.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        String text = "";
        if (in != null) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            in.close();
            text = new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
        h.disconnect();
        return new String[] {String.valueOf(code), text.isEmpty() ? "{}" : text};
    }
}
