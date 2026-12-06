package com.carbot.app.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.carbot.app.R;
import com.carbot.app.data.VehicleCatalogStore;
import com.carbot.app.data.VehicleProfile;
import com.carbot.app.data.VehicleType;
import com.carbot.app.vehicle.VehicleCatalog;
import com.carbot.app.vehicle.VehicleSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * "Vehicle info" popup. Step 1: pick the vehicle type (the boxes). Step 2: search the brand / model:
 * suggestions appear from the first typed letter and come only from the Pakistan vehicle list of the
 * type that was picked. No name or registration number is asked.
 */
public final class VehicleDialog {
    public interface Listener {
        void onSaved(VehicleProfile profile);
    }

    private static final int MAX_SUGGESTIONS = 8;

    private VehicleDialog() { }

    public static void show(Activity a, VehicleProfile current, boolean first, Listener listener) {
        new Controller(a, current, first, listener).open();
    }

    private static final class Controller {
        private final Activity a;
        private final VehicleCatalog catalog;
        private final Listener listener;
        private final Dialog dialog;
        private final View root;
        private final EditText etSearch;
        private final View selectedBox;
        private final TextView selName;
        private final TextView selSummary;
        private final LinearLayout suggestions;
        private final View noMatch;
        private final TextView notListed;
        private final List<View> cards = new ArrayList<>();
        private final VehicleType[] all = VehicleType.values();

        private VehicleType type;
        private VehicleSpec chosen;
        private boolean generic;                 // "my vehicle isn't listed"
        private boolean silent;                  // true while the code (not the user) edits the search box

        Controller(Activity a, VehicleProfile current, boolean first, Listener listener) {
            this.a = a;
            this.listener = listener;
            this.catalog = VehicleCatalogStore.get(a);
            this.type = current.type;
            this.chosen = current.spec;
            this.generic = current.configured && current.spec == null;

            dialog = new Dialog(a);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            ViewGroup parent = a.findViewById(android.R.id.content);
            root = a.getLayoutInflater().inflate(R.layout.dialog_vehicle, parent, false);
            dialog.setContentView(root);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.94),
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }

            ((TextView) root.findViewById(R.id.tvVdTitle))
                    .setText(first ? R.string.cb_vd_title_first : R.string.cb_vd_title);
            ((TextView) root.findViewById(R.id.btnVdSave))
                    .setText(first ? R.string.cb_vd_save_continue : R.string.cb_vd_save);
            etSearch = root.findViewById(R.id.etVdSearch);
            selectedBox = root.findViewById(R.id.vdSelected);
            selName = root.findViewById(R.id.vdSelName);
            selSummary = root.findViewById(R.id.vdSelSummary);
            suggestions = root.findViewById(R.id.vdSuggestions);
            noMatch = root.findViewById(R.id.vdNoMatch);
            notListed = root.findViewById(R.id.vdNotListed);

            buildTypeCards();
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) { }

                @Override
                public void afterTextChanged(Editable s) {
                    if (silent) return;
                    generic = false;                  // the user is searching again
                    renderSearch();
                }
            });
            root.findViewById(R.id.vdChange).setOnClickListener(v -> {
                chosen = null;
                generic = false;
                renderSearch();
                etSearch.requestFocus();
            });
            notListed.setOnClickListener(v -> {
                chosen = null;
                generic = true;
                clearSearchText();
                hideKeyboard();
                renderSearch();
            });
            root.findViewById(R.id.btnVdClose).setOnClickListener(v -> dialog.dismiss());
            root.findViewById(R.id.btnVdSave).setOnClickListener(v -> save());
            renderCards();
            renderSearch();
        }

        void open() {
            dialog.show();
        }

        private void buildTypeCards() {
            LinearLayout[] rows = {root.findViewById(R.id.vdRow1), root.findViewById(R.id.vdRow2)};
            for (int i = 0; i < all.length; i++) {
                final VehicleType t = all[i];
                LinearLayout row = rows[i / 4];
                View card = a.getLayoutInflater().inflate(R.layout.item_vehicle_grid, row, false);
                VehicleCards.bind(card, t);
                card.setOnClickListener(x -> setType(t));
                row.addView(card);
                cards.add(card);
            }
        }

        private void setType(VehicleType t) {
            if (t == type) return;
            type = t;
            if (chosen != null && chosen.kind != t.kind) chosen = null;   // cross-check: wrong kind is dropped
            generic = false;
            clearSearchText();
            renderCards();
            renderSearch();
        }

        private void renderCards() {
            for (int k = 0; k < cards.size(); k++) VehicleCards.style(a, cards.get(k), all[k] == type);
        }

        private void renderSearch() {
            setCheck(notListed, generic);
            if (chosen != null) {
                selectedBox.setVisibility(View.VISIBLE);
                selName.setText(chosen.displayName());
                selSummary.setText(chosen.summary());
                etSearch.setVisibility(View.GONE);
                suggestions.setVisibility(View.GONE);
                noMatch.setVisibility(View.GONE);
                return;
            }
            selectedBox.setVisibility(View.GONE);
            etSearch.setVisibility(View.VISIBLE);

            String q = etSearch.getText().toString();
            List<VehicleSpec> hits = catalog.search(type.kind, q, MAX_SUGGESTIONS);
            suggestions.removeAllViews();
            for (int i = 0; i < hits.size(); i++) {
                final VehicleSpec s = hits.get(i);
                if (i > 0) suggestions.addView(divider());
                View row = a.getLayoutInflater().inflate(R.layout.item_vehicle_suggestion, suggestions, false);
                ((TextView) row.findViewById(R.id.sgName)).setText(s.displayName());
                ((TextView) row.findViewById(R.id.sgSummary)).setText(s.summary());
                row.setOnClickListener(v -> choose(s));
                suggestions.addView(row);
            }
            suggestions.setVisibility(hits.isEmpty() ? View.GONE : View.VISIBLE);
            noMatch.setVisibility(hits.isEmpty() && !q.trim().isEmpty() ? View.VISIBLE : View.GONE);
        }

        private void choose(VehicleSpec s) {
            chosen = s;
            generic = false;
            clearSearchText();
            hideKeyboard();
            renderSearch();
        }

        private void save() {
            if (chosen == null && !generic) {
                Toast.makeText(a, R.string.cb_vd_pick_first, Toast.LENGTH_LONG).show();
                return;
            }
            VehicleProfile p = new VehicleProfile(type, chosen, true);
            dialog.dismiss();
            listener.onSaved(p);
        }

        private void clearSearchText() {
            silent = true;
            etSearch.setText("");
            silent = false;
        }

        private void hideKeyboard() {
            InputMethodManager imm = (InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }

        private View divider() {
            View v = new View(a);
            v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            v.setBackgroundColor(ContextCompat.getColor(a, R.color.cb_divider));
            return v;
        }

        /** Small check mark in front of the "not listed" button while it is the active choice. */
        private void setCheck(TextView t, boolean on) {
            if (!on) {
                t.setCompoundDrawablesRelative(null, null, null, null);
                return;
            }
            Drawable d = ContextCompat.getDrawable(a, R.drawable.cb_ic_check);
            if (d == null) return;
            d = d.mutate();
            int s = Math.round(16 * a.getResources().getDisplayMetrics().density);
            d.setBounds(0, 0, s, s);
            t.setCompoundDrawablesRelative(d, null, null, null);
            t.setCompoundDrawableTintList(ColorStateList.valueOf(ContextCompat.getColor(a, R.color.cb_accent)));
            t.setCompoundDrawablePadding(Math.round(6 * a.getResources().getDisplayMetrics().density));
        }
    }
}
