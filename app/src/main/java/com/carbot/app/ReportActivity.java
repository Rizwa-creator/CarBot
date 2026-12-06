package com.carbot.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.view.WindowCompat;

import com.carbot.app.ai.GeminiClient;
import com.carbot.app.hazards.HazardCategory;
import com.carbot.app.hazards.HazardReport;
import com.carbot.app.hazards.HazardStore;
import com.carbot.app.ui.InsetsHelper;
import com.carbot.app.ui.Kit;
import com.carbot.app.util.Net;
import com.carbot.app.util.PhotoUtil;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Report a road hazard (sitemap 2.1 to 2.3) in one screen with three steps:
 * PICK a photo (camera or gallery) -> REVIEW (AI suggested category, location, note) -> DONE.
 * The report is saved to Firestore together with its photo.
 */
public class ReportActivity extends AppCompatActivity {
    private enum Step { PICK, REVIEW, DONE }

    private enum LocState { LOADING, READY, NEEDS_PERMISSION, UNAVAILABLE }

    private static final String STATE_CAPTURE = "capture_path";
    private static final int PREVIEW_SIDE = 1280;
    private static final int UPLOAD_SIDE = 480;
    private static final int UPLOAD_QUALITY = 50;
    private static final int NOTE_MAX = 140;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private HazardStore store;
    private FusedLocationProviderClient fused;
    private CancellationTokenSource locationCancel;

    private ActivityResultLauncher<Uri> takePicture;
    private ActivityResultLauncher<PickVisualMediaRequest> pickPhoto;
    private ActivityResultLauncher<String[]> permissionLauncher;

    // ---- state
    private Step step = Step.PICK;
    private LocState locState = LocState.LOADING;
    private String pendingCapturePath;
    private String photoBase64;
    private double lat = Double.NaN;
    private double lng = Double.NaN;
    private String address = "";
    private HazardCategory selected;
    private HazardCategory suggested;
    private boolean submitting;
    private boolean permissionAsked;

    // ---- views
    private FrameLayout content;
    private View pickView;
    private View reviewView;
    private View doneView;
    private TextView pickError;
    private View pickButtons;
    private TextView pickBusy;

    private ImageView ivPhoto;
    private TextView tvSuggest;
    private RadioGroup categoryGroup;
    private final Map<HazardCategory, RadioButton> categoryButtons = new EnumMap<>(HazardCategory.class);
    private TextView tvLocation;
    private TextView tvLocationHint;
    private TextView btnLocationAction;
    private EditText etNote;
    private TextView reviewError;
    private TextView btnSubmit;

    private TextView doneCategory;
    private TextView doneLocation;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        store = new HazardStore();
        fused = LocationServices.getFusedLocationProviderClient(this);
        if (savedInstanceState != null) pendingCapturePath = savedInstanceState.getString(STATE_CAPTURE);

        takePicture = registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
            String path = pendingCapturePath;
            if (path == null) return;
            if (ok) {
                onPhotoChosen(Uri.fromFile(new File(path)), path);
            } else {
                deleteQuietly(path);                    // user closed the camera without a photo
                pendingCapturePath = null;
            }
        });
        pickPhoto = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
            if (uri != null) onPhotoChosen(uri, null);
        });
        permissionLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    if (hasLocationPermission()) startLocation();
                    else setLocation(LocState.NEEDS_PERMISSION);
                });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Kit.color(this, R.color.cb_bg));
        InsetsHelper.pad(root, true, true, true);
        root.addView(Kit.topBar(this, R.string.cbx_report_bar, this::handleBack));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        pickView = buildPick();
        reviewView = buildReview();
        doneView = buildDone();
        content.addView(pickView);
        content.addView(reviewView);
        content.addView(doneView);
        setContentView(root);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() { handleBack(); }
        });
        showStep(Step.PICK);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_CAPTURE, pendingCapturePath);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // back from Settings after allowing location
        if (step == Step.REVIEW && Double.isNaN(lat) && locState == LocState.NEEDS_PERMISSION && hasLocationPermission()) {
            startLocation();
        }
    }

    @Override
    protected void onDestroy() {
        cancelLocation();
        io.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void handleBack() {
        if (submitting) return;
        if (step == Step.REVIEW) {
            cancelLocation();
            showStep(Step.PICK);
        } else {
            finish();
        }
    }

    private void showStep(Step s) {
        step = s;
        pickView.setVisibility(s == Step.PICK ? View.VISIBLE : View.GONE);
        reviewView.setVisibility(s == Step.REVIEW ? View.VISIBLE : View.GONE);
        doneView.setVisibility(s == Step.DONE ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ step 1: pick a photo

    private View buildPick() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Kit.dp(this, 20);
        col.setPadding(pad, Kit.dp(this, 8), pad, pad);

        TextView title = Kit.text(this, getString(R.string.cbx_pick_title), 28, R.color.cb_text, true);
        ViewCompat.setAccessibilityHeading(title, true);
        col.addView(title);
        col.addView(Kit.text(this, getString(R.string.cbx_safety_note), 16, R.color.cb_text, false),
                Kit.matchWrap(this, 8));

        LinearLayout hero = Kit.card(this);
        hero.setGravity(Gravity.CENTER);
        ImageView camera = new ImageView(this);
        camera.setImageResource(R.drawable.cbx_ic_camera);
        camera.setColorFilter(Kit.color(this, R.color.cb_muted));
        camera.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hero.addView(camera, new LinearLayout.LayoutParams(Kit.dp(this, 48), Kit.dp(this, 48)));
        TextView hint = Kit.text(this, getString(R.string.cbx_pick_hint), 16, R.color.cb_muted, false);
        hint.setGravity(Gravity.CENTER);
        hero.addView(hint, Kit.matchWrap(this, 12));
        col.addView(hero, Kit.lp(this, ViewGroup.LayoutParams.MATCH_PARENT, Kit.dp(this, 220), 20));

        pickError = Kit.errorBanner(this);
        col.addView(pickError, Kit.matchWrap(this, 14));

        pickBusy = Kit.text(this, getString(R.string.cbx_pick_busy), 16, R.color.cb_muted, false);
        pickBusy.setGravity(Gravity.CENTER);
        pickBusy.setVisibility(View.GONE);
        col.addView(pickBusy, Kit.matchWrap(this, 14));

        View spacer = new View(this);
        col.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout sheet = Kit.card(this);
        sheet.addView(Kit.text(this, getString(R.string.cbx_pick_source), 18, R.color.cb_text, true));
        TextView btnCamera = Kit.primaryButton(this, getString(R.string.cbx_pick_camera));
        btnCamera.setOnClickListener(v -> openCamera());
        sheet.addView(btnCamera, Kit.matchWrap(this, 14));
        TextView btnGallery = Kit.secondaryButton(this, getString(R.string.cbx_pick_gallery));
        btnGallery.setOnClickListener(v -> openGallery());
        sheet.addView(btnGallery, Kit.matchWrap(this, 10));
        pickButtons = sheet;
        col.addView(sheet, Kit.matchWrap(this, 16));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void openCamera() {
        pickError.setVisibility(View.GONE);
        try {
            File dir = new File(getCacheDir(), "captures");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
            File file = File.createTempFile("hazard_", ".jpg", dir);
            pendingCapturePath = file.getAbsolutePath();
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            takePicture.launch(uri);
        } catch (IOException | IllegalArgumentException | ActivityNotFoundException e) {
            Kit.showBanner(pickError, getString(R.string.cbx_err_camera));
        }
    }

    private void openGallery() {
        pickError.setVisibility(View.GONE);
        try {
            pickPhoto.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
        } catch (ActivityNotFoundException e) {
            Kit.showBanner(pickError, getString(R.string.cbx_err_gallery));
        }
    }

    /** Reads and shrinks the photo off the UI thread, then moves to the review step. */
    private void onPhotoChosen(Uri uri, @Nullable String tempPath) {
        pickBusy.setVisibility(View.VISIBLE);
        Kit.setEnabledLook(pickButtons, false);
        io.execute(() -> {
            Bitmap preview = PhotoUtil.decode(getContentResolver(), uri, PREVIEW_SIDE);
            Bitmap upload = preview == null ? null : PhotoUtil.scale(preview, UPLOAD_SIDE);
            String b64 = upload == null ? null : PhotoUtil.toBase64Jpeg(upload, UPLOAD_QUALITY);
            if (tempPath != null) deleteQuietly(tempPath);
            ui.post(() -> {
                if (isDestroyed()) return;
                pendingCapturePath = null;
                pickBusy.setVisibility(View.GONE);
                Kit.setEnabledLook(pickButtons, true);
                if (preview == null || upload == null || b64 == null) {
                    Kit.showBanner(pickError, getString(R.string.cbx_err_photo_read));
                    return;
                }
                photoBase64 = b64;
                startReview(preview, upload);
            });
        });
    }

    // ------------------------------------------------------------------ step 2: review

    private View buildReview() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Kit.dp(this, 20);
        col.setPadding(pad, Kit.dp(this, 8), pad, pad);

        TextView title = Kit.text(this, getString(R.string.cbx_review_title), 26, R.color.cb_text, true);
        ViewCompat.setAccessibilityHeading(title, true);
        col.addView(title);
        col.addView(Kit.text(this, getString(R.string.cbx_review_sub), 16, R.color.cb_text, false),
                Kit.matchWrap(this, 6));

        ivPhoto = new ImageView(this);
        ivPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivPhoto.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_card_item), 14, 0, 0));
        ivPhoto.setClipToOutline(true);
        ivPhoto.setContentDescription(getString(R.string.cbx_cd_photo));
        col.addView(ivPhoto, Kit.lp(this, ViewGroup.LayoutParams.MATCH_PARENT, Kit.dp(this, 210), 16));

        // category
        col.addView(Kit.label(this, getString(R.string.cbx_label_category)), Kit.matchWrap(this, 18));
        tvSuggest = Kit.text(this, "", 14, R.color.cb_muted, false);
        col.addView(tvSuggest, Kit.matchWrap(this, 4));
        categoryGroup = new RadioGroup(this);
        categoryGroup.setOrientation(RadioGroup.VERTICAL);
        for (HazardCategory c : HazardCategory.values()) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(c.label);
            rb.setTextSize(16);
            rb.setTextColor(Kit.color(this, R.color.cb_text));
            rb.setMinHeight(Kit.dp(this, 52));
            rb.setPadding(Kit.dp(this, 8), 0, Kit.dp(this, 8), 0);
            rb.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_card_item), 14, 0, 0));
            categoryButtons.put(c, rb);
            RadioGroup.LayoutParams lp = new RadioGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Kit.dp(this, 8);
            categoryGroup.addView(rb, lp);
        }
        categoryGroup.setOnCheckedChangeListener((group, checkedId) -> {
            for (Map.Entry<HazardCategory, RadioButton> e : categoryButtons.entrySet()) {
                if (e.getValue().getId() == checkedId) selected = e.getKey();
            }
            updateSubmit();
        });
        col.addView(categoryGroup, Kit.matchWrap(this, 4));

        // location
        col.addView(Kit.label(this, getString(R.string.cbx_label_location)), Kit.matchWrap(this, 20));
        LinearLayout locCard = Kit.card(this);
        tvLocation = Kit.text(this, "", 16, R.color.cb_text, true);
        locCard.addView(tvLocation);
        tvLocationHint = Kit.text(this, "", 14, R.color.cb_muted, false);
        locCard.addView(tvLocationHint, Kit.matchWrap(this, 4));
        btnLocationAction = Kit.secondaryButton(this, "");
        btnLocationAction.setOnClickListener(v -> onLocationAction());
        locCard.addView(btnLocationAction, Kit.matchWrap(this, 12));
        col.addView(locCard, Kit.matchWrap(this, 8));

        // note
        col.addView(Kit.label(this, getString(R.string.cbx_label_note)), Kit.matchWrap(this, 20));
        etNote = new EditText(this);
        etNote.setHint(R.string.cbx_note_hint);
        etNote.setHintTextColor(Kit.color(this, R.color.cb_muted));
        etNote.setTextColor(Kit.color(this, R.color.cb_text));
        etNote.setTextSize(16);
        etNote.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etNote.setFilters(new InputFilter[]{new InputFilter.LengthFilter(NOTE_MAX)});
        etNote.setMinLines(2);
        etNote.setGravity(Gravity.TOP | Gravity.START);
        etNote.setBackground(Kit.rounded(this, Kit.color(this, R.color.cb_card_item), 14,
                Kit.color(this, R.color.cb_divider), 1));
        etNote.setPadding(Kit.dp(this, 14), Kit.dp(this, 12), Kit.dp(this, 14), Kit.dp(this, 12));
        col.addView(etNote, Kit.matchWrap(this, 8));

        reviewError = Kit.errorBanner(this);
        col.addView(reviewError, Kit.matchWrap(this, 16));

        btnSubmit = Kit.primaryButton(this, getString(R.string.cbx_submit));
        btnSubmit.setOnClickListener(v -> submit());
        col.addView(btnSubmit, Kit.matchWrap(this, 16));

        TextView change = Kit.secondaryButton(this, getString(R.string.cbx_change_photo));
        change.setOnClickListener(v -> handleBack());
        col.addView(change, Kit.matchWrap(this, 10));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void startReview(Bitmap preview, Bitmap upload) {
        ivPhoto.setImageBitmap(preview);
        selected = null;
        suggested = null;
        categoryGroup.clearCheck();
        for (Map.Entry<HazardCategory, RadioButton> e : categoryButtons.entrySet()) {
            e.getValue().setText(e.getKey().label);
        }
        reviewError.setVisibility(View.GONE);
        etNote.setText("");
        lat = Double.NaN;
        lng = Double.NaN;
        address = "";
        submitting = false;
        showStep(Step.REVIEW);
        updateSubmit();
        suggestCategory(upload);
        startLocation();
    }

    /** Sitemap 2.2 "Review AI result": the model only suggests, the driver always decides. */
    private void suggestCategory(Bitmap upload) {
        if (!GeminiClient.isConfigured()) {
            tvSuggest.setText(R.string.cbx_suggest_choose);
            return;
        }
        tvSuggest.setText(R.string.cbx_suggest_wait);
        GeminiClient.classifyHazard(upload, new GeminiClient.Callback() {
            @Override
            public void onSuccess(String text) {
                if (isDestroyed() || step != Step.REVIEW) return;
                HazardCategory c = HazardCategory.fromAi(text);
                if (c == null) {
                    tvSuggest.setText(R.string.cbx_suggest_none);
                    return;
                }
                suggested = c;
                RadioButton rb = categoryButtons.get(c);
                if (rb != null) rb.setText(getString(R.string.cbx_suggested_row, getString(c.label)));
                tvSuggest.setText(getString(R.string.cbx_suggest_result, getString(c.label)));
                if (selected == null && rb != null) categoryGroup.check(rb.getId());
            }

            @Override
            public void onError(GeminiClient.Error error) {
                if (isDestroyed() || step != Step.REVIEW) return;
                tvSuggest.setText(R.string.cbx_suggest_choose);
            }
        });
    }

    // ---- location

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")          // checked in hasLocationPermission()
    private void startLocation() {
        if (!hasLocationPermission()) {
            setLocation(LocState.NEEDS_PERMISSION);
            return;
        }
        setLocation(LocState.LOADING);
        cancelLocation();
        locationCancel = new CancellationTokenSource();
        fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, locationCancel.getToken())
                .addOnSuccessListener(this, loc -> {
                    if (loc != null) onLocation(loc);
                    else lastKnownLocation();
                })
                .addOnFailureListener(this, e -> lastKnownLocation());
    }

    @SuppressLint("MissingPermission")
    private void lastKnownLocation() {
        if (!hasLocationPermission()) {
            setLocation(LocState.NEEDS_PERMISSION);
            return;
        }
        fused.getLastLocation()
                .addOnSuccessListener(this, loc -> {
                    if (loc != null) onLocation(loc);
                    else setLocation(LocState.UNAVAILABLE);
                })
                .addOnFailureListener(this, e -> setLocation(LocState.UNAVAILABLE));
    }

    private void cancelLocation() {
        if (locationCancel != null) {
            locationCancel.cancel();
            locationCancel = null;
        }
    }

    private void onLocation(Location loc) {
        lat = loc.getLatitude();
        lng = loc.getLongitude();
        address = "";
        setLocation(LocState.READY);
        final double fLat = lat;
        final double fLng = lng;
        io.execute(() -> {
            String line = reverseGeocode(fLat, fLng);
            ui.post(() -> {
                if (isDestroyed() || fLat != lat || fLng != lng) return;
                address = line == null ? "" : line;
                setLocation(LocState.READY);
            });
        });
    }

    @Nullable
    @SuppressWarnings("deprecation")           // sync Geocoder call, we are already on a worker thread
    private String reverseGeocode(double la, double lo) {
        try {
            List<Address> list = new Geocoder(this, Locale.getDefault()).getFromLocation(la, lo, 1);
            if (list == null || list.isEmpty()) return null;
            Address a = list.get(0);
            List<String> parts = new ArrayList<>();
            addPart(parts, a.getThoroughfare());
            addPart(parts, a.getSubLocality());
            addPart(parts, a.getLocality());
            if (!parts.isEmpty()) return String.join(", ", parts);
            return a.getMaxAddressLineIndex() >= 0 ? a.getAddressLine(0) : null;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    private static void addPart(List<String> parts, @Nullable String s) {
        if (s != null && !s.trim().isEmpty() && !parts.contains(s.trim())) parts.add(s.trim());
    }

    private String coords() {
        return String.format(Locale.US, "%.5f, %.5f", lat, lng);
    }

    private void setLocation(LocState s) {
        locState = s;
        btnLocationAction.setVisibility(View.GONE);
        switch (s) {
            case LOADING:
                tvLocation.setText(R.string.cbx_loc_loading);
                tvLocationHint.setText(R.string.cbx_loc_loading_hint);
                break;
            case READY:
                tvLocation.setText(address.isEmpty() ? coords() : address);
                tvLocationHint.setText(R.string.cbx_loc_ready_hint);
                break;
            case NEEDS_PERMISSION:
                tvLocation.setText(R.string.cbx_loc_off);
                tvLocationHint.setText(R.string.cbx_loc_off_hint);
                btnLocationAction.setText(permissionAsked && !shouldAskAgain()
                        ? R.string.cbx_loc_open_settings : R.string.cbx_loc_allow);
                btnLocationAction.setVisibility(View.VISIBLE);
                break;
            default:
                tvLocation.setText(R.string.cbx_loc_fail);
                tvLocationHint.setText(R.string.cbx_loc_fail_hint);
                btnLocationAction.setText(R.string.cbx_loc_retry);
                btnLocationAction.setVisibility(View.VISIBLE);
                break;
        }
        updateSubmit();
    }

    private boolean shouldAskAgain() {
        return shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    private void onLocationAction() {
        if (locState == LocState.UNAVAILABLE) {
            startLocation();
        } else if (permissionAsked && !shouldAskAgain()) {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null));
            try {
                startActivity(i);
            } catch (ActivityNotFoundException ignored) {
                // no settings app: nothing else to do
            }
        } else {
            permissionAsked = true;
            permissionLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION});
        }
    }

    // ---- submit

    private void updateSubmit() {
        boolean ready = selected != null && !Double.isNaN(lat) && !submitting;
        Kit.setEnabledLook(btnSubmit, ready);
        btnSubmit.setText(submitting ? R.string.cbx_submitting : R.string.cbx_submit);
    }

    private void submit() {
        if (submitting || selected == null || Double.isNaN(lat)) return;
        reviewError.setVisibility(View.GONE);
        if (!Net.isOnline(this)) {
            Kit.showBanner(reviewError, getString(R.string.cbx_err_offline));
            return;
        }
        submitting = true;
        updateSubmit();

        HazardReport r = new HazardReport();
        r.category = selected.key;
        r.lat = lat;
        r.lng = lng;
        r.address = address.isEmpty() ? coords() : address;
        r.note = etNote.getText().toString().trim();
        r.createdAt = System.currentTimeMillis();
        r.aiSuggested = suggested != null && suggested == selected;

        store.submit(r, photoBase64, new HazardStore.Callback<String>() {
            @Override
            public void onResult(String id) {
                if (isDestroyed()) return;
                submitting = false;
                showDone(r);
            }

            @Override
            public void onError(HazardStore.StoreError error) {
                if (isDestroyed()) return;
                submitting = false;
                updateSubmit();
                @StringRes int msg = error == HazardStore.StoreError.OFFLINE ? R.string.cbx_err_offline
                        : error == HazardStore.StoreError.DENIED ? R.string.cbx_err_denied
                        : R.string.cbx_err_generic;
                Kit.showBanner(reviewError, getString(msg));
            }
        });
    }

    // ------------------------------------------------------------------ step 3: done

    private View buildDone() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Kit.dp(this, 20);
        col.setPadding(pad, Kit.dp(this, 16), pad, pad);

        TextView check = Kit.text(this, "\u2713", 34, R.color.cb_bg, true);
        check.setGravity(Gravity.CENTER);
        check.setBackground(Kit.rounded(this, Kit.SUCCESS, 36, 0, 0));
        check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        col.addView(check, new LinearLayout.LayoutParams(Kit.dp(this, 72), Kit.dp(this, 72)));

        TextView title = Kit.text(this, getString(R.string.cbx_done_title), 28, R.color.cb_text, true);
        ViewCompat.setAccessibilityHeading(title, true);
        col.addView(title, Kit.matchWrap(this, 16));
        col.addView(Kit.text(this, getString(R.string.cbx_done_sub), 16, R.color.cb_text, false),
                Kit.matchWrap(this, 6));

        LinearLayout card = Kit.card(this);
        card.addView(Kit.text(this, getString(R.string.cbx_done_status), 18, R.color.cb_text, true));
        doneCategory = Kit.text(this, "", 16, R.color.cb_text, false);
        card.addView(doneCategory, Kit.matchWrap(this, 8));
        doneLocation = Kit.text(this, "", 16, R.color.cb_text, false);
        card.addView(doneLocation, Kit.matchWrap(this, 6));
        card.addView(Kit.text(this, getString(R.string.cbx_done_attached), 14, R.color.cb_muted, false),
                Kit.matchWrap(this, 8));
        col.addView(card, Kit.matchWrap(this, 20));

        col.addView(Kit.text(this, getString(R.string.cbx_done_note), 14, R.color.cb_muted, false),
                Kit.matchWrap(this, 12));

        View spacer = new View(this);
        col.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        TextView done = Kit.primaryButton(this, getString(R.string.cbx_done_button));
        done.setOnClickListener(v -> finish());
        col.addView(done, Kit.matchWrap(this, 16));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void showDone(HazardReport r) {
        HazardCategory c = HazardCategory.fromKey(r.category);
        doneCategory.setText(getString(R.string.cbx_done_category, c == null ? r.category : getString(c.label)));
        doneLocation.setText(getString(R.string.cbx_done_location, r.address));
        showStep(Step.DONE);
        doneView.announceForAccessibility(getString(R.string.cbx_done_title));
    }

    // ------------------------------------------------------------------ helpers

    private static void deleteQuietly(@Nullable String path) {
        if (path == null) return;
        File f = new File(path);
        if (f.exists() && !f.delete()) f.deleteOnExit();
    }
}
