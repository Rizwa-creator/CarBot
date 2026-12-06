package com.carbot.app;

import android.content.Context;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.carbot.app.ai.GeminiClient;
import com.carbot.app.hazards.HazardCategory;
import com.carbot.app.hazards.HazardReport;
import com.carbot.app.hazards.HazardStore;
import com.carbot.app.ui.InsetsHelper;
import com.carbot.app.ui.Kit;
import com.carbot.app.util.Net;

import java.util.ArrayList;
import java.util.List;

/**
 * "CarBot Assistant" (sitemap 4.0): a chat with Google Gemini that knows the app and the latest
 * community hazard reports. Answers are advice only; the system prompt forbids claiming live traffic.
 */
public class AssistantActivity extends AppCompatActivity {
    private static final int MAX_HISTORY = 12;
    private static final int MAX_CONTEXT_REPORTS = 15;

    private final List<GeminiClient.Turn> history = new ArrayList<>();

    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private TextView sendButton;
    private TextView errorBanner;
    private TextView typingBubble;

    private boolean busy;
    private String pendingText;
    private String reportContext = "";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Kit.color(this, R.color.cb_bg));
        InsetsHelper.pad(root, true, true, true);
        root.addView(Kit.topBar(this, R.string.cbx_chat_bar, this::finish));

        LinearLayout header = Kit.card(this);
        TextView title = Kit.text(this, getString(R.string.cbx_chat_title), 24, R.color.cb_text, true);
        ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title);
        header.addView(Kit.text(this, getString(R.string.cbx_chat_sub), 16, R.color.cb_text, false),
                Kit.matchWrap(this, 4));
        LinearLayout.LayoutParams hp = Kit.matchWrap(this, 4);
        hp.leftMargin = Kit.dp(this, 16);
        hp.rightMargin = Kit.dp(this, 16);
        root.addView(header, hp);

        messages = new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        int pad = Kit.dp(this, 16);
        messages.setPadding(pad, pad, pad, pad);
        scroll = new ScrollView(this);
        scroll.addView(messages);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        errorBanner = Kit.errorBanner(this);
        errorBanner.setOnClickListener(v -> retry());
        LinearLayout.LayoutParams ep = Kit.matchWrap(this, 0);
        ep.leftMargin = Kit.dp(this, 16);
        ep.rightMargin = Kit.dp(this, 16);
        root.addView(errorBanner, ep);

        root.addView(buildChips());
        root.addView(buildInputRow());
        setContentView(root);

        addBubble(getString(R.string.cbx_chat_greeting), false);
        if (!GeminiClient.isConfigured()) {
            Kit.showBanner(errorBanner, getString(R.string.cbx_chat_err_key));
        }
        loadReportContext();
    }

    // ------------------------------------------------------------------ UI pieces

    private View buildChips() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Kit.dp(this, 16), Kit.dp(this, 8), Kit.dp(this, 16), Kit.dp(this, 4));
        int[] chips = {R.string.cbx_chip_hazards, R.string.cbx_chip_routes, R.string.cbx_chip_report};
        for (int res : chips) {
            String text = getString(res);
            TextView chip = Kit.text(this, text, 14, R.color.cb_text, false);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(Kit.dp(this, 48));
            chip.setPadding(Kit.dp(this, 16), 0, Kit.dp(this, 16), 0);
            chip.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_card_item), 24,
                    Kit.color(this, R.color.cb_divider), 1));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> submitUserText(text));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Kit.dp(this, 8);
            row.addView(chip, lp);
        }
        hs.addView(row);
        return hs;
    }

    private View buildInputRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Kit.dp(this, 16), Kit.dp(this, 8), Kit.dp(this, 16), Kit.dp(this, 12));

        input = new EditText(this);
        input.setHint(R.string.cbx_chat_hint);
        input.setHintTextColor(Kit.color(this, R.color.cb_muted));
        input.setTextColor(Kit.color(this, R.color.cb_text));
        input.setTextSize(16);
        input.setMaxLines(4);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinHeight(Kit.dp(this, 52));
        input.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_card_item), 14,
                Kit.color(this, R.color.cb_divider), 1));
        input.setPadding(Kit.dp(this, 14), Kit.dp(this, 8), Kit.dp(this, 14), Kit.dp(this, 8));
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitUserText(input.getText().toString());
                return true;
            }
            return false;
        });
        row.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sendButton = Kit.text(this, getString(R.string.cbx_chat_send), 16, R.color.cb_accent, true);
        sendButton.setGravity(Gravity.CENTER);
        sendButton.setMinWidth(Kit.dp(this, 64));
        sendButton.setMinHeight(Kit.dp(this, 52));
        sendButton.setClickable(true);
        sendButton.setFocusable(true);
        sendButton.setOnClickListener(v -> submitUserText(input.getText().toString()));
        row.addView(sendButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private TextView addBubble(String text, boolean fromUser) {
        TextView b = Kit.text(this, text, 16, R.color.cb_text, false);
        b.setTextIsSelectable(true);
        int p = Kit.dp(this, 12);
        b.setPadding(p, p, p, p);
        b.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.82f));
        if (fromUser) {
            b.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_selected), 16,
                    Kit.color(this, R.color.cb_accent), 1));
        } else {
            b.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_card_item), 16,
                    Kit.color(this, R.color.cb_divider), 1));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Kit.dp(this, 10);
        lp.gravity = fromUser ? Gravity.END : Gravity.START;
        messages.addView(b, lp);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        return b;
    }

    // ------------------------------------------------------------------ chat flow

    private void submitUserText(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty() || busy) return;
        errorBanner.setVisibility(View.GONE);
        if (!Net.isOnline(this)) {
            Kit.showBanner(errorBanner, getString(R.string.cbx_chat_err_offline));
            return;
        }
        if (!GeminiClient.isConfigured()) {
            Kit.showBanner(errorBanner, getString(R.string.cbx_chat_err_key));
            return;
        }
        input.setText("");
        hideKeyboard();
        addBubble(text, true);
        pendingText = text;
        request();
    }

    /** Tap on the error strip: ask the same question again (the bubble is already on screen). */
    private void retry() {
        if (busy || pendingText == null || errorBanner.getVisibility() != View.VISIBLE) return;
        errorBanner.setVisibility(View.GONE);
        request();
    }

    private void request() {
        if (!Net.isOnline(this)) {
            showError(R.string.cbx_chat_err_offline);
            return;
        }
        setBusy(true);
        typingBubble = addBubble(getString(R.string.cbx_chat_thinking), false);
        final String text = pendingText;
        GeminiClient.chat(new ArrayList<>(history), text, systemPrompt(), new GeminiClient.Callback() {
            @Override
            public void onSuccess(String reply) {
                if (isDestroyed()) return;
                history.add(new GeminiClient.Turn("user", text));
                history.add(new GeminiClient.Turn("model", reply));
                while (history.size() > MAX_HISTORY) history.remove(0);
                typingBubble.setText(reply);
                pendingText = null;
                setBusy(false);
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }

            @Override
            public void onError(GeminiClient.Error error) {
                if (isDestroyed()) return;
                removeTyping();
                setBusy(false);
                switch (error) {
                    case OFFLINE:        showError(R.string.cbx_chat_err_offline); break;
                    case RATE_LIMIT:     showError(R.string.cbx_chat_err_rate); break;
                    case NOT_CONFIGURED: showError(R.string.cbx_chat_err_key); break;
                    case BLOCKED:        showError(R.string.cbx_chat_err_blocked); break;
                    default:             showError(R.string.cbx_chat_err_server); break;
                }
            }
        });
    }

    private void removeTyping() {
        if (typingBubble != null) {
            messages.removeView(typingBubble);
            typingBubble = null;
        }
    }

    private void showError(@StringRes int res) {
        Kit.showBanner(errorBanner, getString(res));
    }

    private void setBusy(boolean b) {
        busy = b;
        Kit.setEnabledLook(sendButton, !b);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ what the model knows

    private String systemPrompt() {
        return "You are CarBot Assistant inside CarBot, a road-awareness and route-planning app for drivers in "
                + "Lahore, Pakistan. Help with: comparing routes (A is the shortest; B and C are alternatives), "
                + "vehicle choice, reporting hazards (potholes, construction, accidents, waterlogging, dangerous "
                + "areas) and how the app works. Hazard reports are made by other drivers and may be outdated; "
                + "never claim live traffic or guaranteed accuracy. Never ask the driver to use the phone while "
                + "driving. For emergencies tell them to call Rescue 1122 or Police 15. Keep answers under 90 words, "
                + "in simple English; reply in Roman Urdu if the user writes Roman Urdu. "
                + (reportContext.isEmpty()
                ? "No community reports are available right now."
                : "Latest community reports:\n" + reportContext);
    }

    /** Gives the model the newest open reports (category, place, age: nothing personal). */
    private void loadReportContext() {
        new HazardStore().loadRecent(new HazardStore.Callback<List<HazardReport>>() {
            @Override
            public void onResult(List<HazardReport> list) {
                StringBuilder sb = new StringBuilder();
                int n = 0;
                long now = System.currentTimeMillis();
                for (HazardReport r : list) {
                    if (r.isResolved()) continue;
                    HazardCategory c = HazardCategory.fromKey(r.category);
                    String kind = c == null ? r.category : getString(c.label);
                    String age = DateUtils.getRelativeTimeSpanString(r.createdAt, now, DateUtils.MINUTE_IN_MILLIS).toString();
                    sb.append("- ").append(kind).append(" at ")
                            .append(r.address.isEmpty() ? "unknown place" : r.address)
                            .append(", reported ").append(age)
                            .append(r.isConfirmed() ? ", confirmed by " + r.confirmCount : ", unconfirmed")
                            .append('\n');
                    if (++n >= MAX_CONTEXT_REPORTS) break;
                }
                reportContext = sb.toString();
            }

            @Override
            public void onError(HazardStore.StoreError error) { /* the assistant still works without reports */ }
        });
    }
}
