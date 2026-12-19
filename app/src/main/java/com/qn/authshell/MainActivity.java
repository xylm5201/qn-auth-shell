package com.qn.authshell;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.UUID;

public class MainActivity extends Activity {

    private static final String VERIFY_BASE =
            "https://zengjia.us.ci/verify";
    private static final String PREFS_NAME = "qn_auth_prefs";

    private EditText etCard;
    private TextView tvStatus;
    private Button btnVerify;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(48, 48, 48, 48);
        root.setBackgroundColor(Color.parseColor("#111318"));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("请输入激活卡密");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(22);
        root.addView(tvTitle);

        tvStatus = new TextView(this);
        tvStatus.setText("未激活：验证通过后显示剩余天数");
        tvStatus.setTextColor(Color.parseColor("#A0A8B8"));
        tvStatus.setTextSize(14);
        tvStatus.setPadding(0, 16, 0, 24);
        root.addView(tvStatus);

        etCard = new EditText(this);
        etCard.setHint("例如 KM6F363F655EE240");
        etCard.setHintTextColor(Color.parseColor("#6B7280"));
        etCard.setTextColor(Color.WHITE);
        etCard.setBackgroundColor(Color.parseColor("#1E2430"));
        etCard.setPadding(28, 24, 28, 24);
        etCard.setSingleLine(true);
        root.addView(etCard);

        btnVerify = new Button(this);
        btnVerify.setText("立即验证并激活");
        btnVerify.setBackgroundColor(Color.parseColor("#2563EB"));
        btnVerify.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = 28;
        btnVerify.setLayoutParams(lp);
        root.addView(btnVerify);

        setContentView(root);

        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String savedCard = sp.getString("card", "");
        long savedExpiresAt = sp.getLong("expires_at", 0L);
        int savedDaysLeft = sp.getInt("days_left", 0);
        long now = System.currentTimeMillis();

        if (!TextUtils.isEmpty(savedCard) && savedExpiresAt > now) {
            etCard.setText(savedCard);
            long daysLeft = Math.max(1L, (long) Math.ceil((savedExpiresAt - now) / 86400000.0));
            tvStatus.setText("已激活：验证通过 | 剩余 " + (savedDaysLeft > 0 ? Math.min(savedDaysLeft, daysLeft) : daysLeft) + " 天");
            tvStatus.setTextColor(Color.parseColor("#34D399"));
        }
        btnVerify.setOnClickListener(v -> {
            String card = etCard.getText().toString().trim().toUpperCase();
            if (TextUtils.isEmpty(card)) {
                tvStatus.setText("请先输入卡密");
                tvStatus.setTextColor(Color.parseColor("#F87171"));
                return;
            }
            verifyCard(card, true);
        });
    }

    private String getOrCreateDeviceId() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String devId = sp.getString("device_id", "");
        if (!TextUtils.isEmpty(devId)) {
            return devId;
        }
        String androidId = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ANDROID_ID
        );
        if (TextUtils.isEmpty(androidId)) {
            androidId = UUID.randomUUID().toString().replace("-", "");
        }
        devId = "dev_" + androidId;
        sp.edit().putString("device_id", devId).apply();
        return devId;
    }

    private void verifyCard(String card, boolean showErrors) {
        btnVerify.setEnabled(false);
        tvStatus.setText("正在连接验证服务器...");
        tvStatus.setTextColor(Color.parseColor("#60A5FA"));

        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                String deviceId = getOrCreateDeviceId();
                String urlStr = VERIFY_BASE
                        + "?card=" + URLEncoder.encode(card, "UTF-8")
                        + "&device_id=" + URLEncoder.encode(deviceId, "UTF-8");

                URL url = new URL(urlStr);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 300)
                        ? conn.getInputStream()
                        : conn.getErrorStream();

                BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
                br.close();

                JSONObject json = new JSONObject(sb.toString());
                boolean valid = json.optBoolean("valid", false);
                int daysLeft = json.optInt("days_left", 0);
                long expiresAt = json.optLong("expires_at", 0L);
                String msg = json.optString("msg", "验证失败");

                runOnUiThread(() -> {
                    btnVerify.setEnabled(true);
                    if (valid && daysLeft > 0) {
                        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
                        sp.edit()
                                .putString("card", card)
                                .putLong("expires_at", expiresAt)
                                .putInt("days_left", daysLeft)
                                .apply();
                        tvStatus.setText("已激活：" + msg + "｜剩余 " + daysLeft + " 天");
                        tvStatus.setTextColor(Color.parseColor("#34D399"));
                    } else {
                        tvStatus.setText("拦截（" + code + "）：" + msg);
                        tvStatus.setTextColor(Color.parseColor("#F87171"));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btnVerify.setEnabled(true);
                    if (showErrors) {
                        tvStatus.setText("网络异常，无法放行：" + e.getMessage());
                        tvStatus.setTextColor(Color.parseColor("#F87171"));
                    } else {
                        tvStatus.setText("需联网验证卡密后使用");
                        tvStatus.setTextColor(Color.parseColor("#FBBF24"));
                    }
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }
}
