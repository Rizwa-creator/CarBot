package com.carbot.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.core.view.GravityCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.drawerlayout.widget.DrawerLayout;

import com.carbot.app.data.AppConfig;
import com.carbot.app.data.AssetText;
import com.carbot.app.data.AssetHazardRepository;
import com.carbot.app.data.ProfileStore;
import com.carbot.app.data.RoutePrefs;
import com.carbot.app.data.VehicleProfile;
import com.carbot.app.data.VehicleType;
import com.carbot.app.engine.EngineConfig;
import com.carbot.app.engine.OverpassSource;
import com.carbot.app.engine.TrafficModel;
import com.carbot.app.routing.FallbackProvider;
import com.carbot.app.routing.LatLon;
import com.carbot.app.routing.LocalRouteProvider;
import com.carbot.app.routing.RouteProvider;
import com.carbot.app.routing.GeoMath;
import com.carbot.app.routing.NavigationMonitor;
import com.carbot.app.routing.OsrmClient;
import com.carbot.app.routing.PlanResult;
import com.carbot.app.routing.RouteCandidate;
import com.carbot.app.routing.RouteException;
import com.carbot.app.routing.RoutePlanner;
import com.carbot.app.ui.Fmt;
import com.carbot.app.ui.InsetsHelper;
import com.carbot.app.ui.PrefsLayer;
import com.carbot.app.ui.RoutesLayer;
import com.carbot.app.ui.VehicleCards;
import com.carbot.app.ui.VehicleDialog;
import com.carbot.app.vehicle.VehicleRules;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import org.json.JSONArray;
import org.json.JSONObject;
import com.carbot.app.map.GeoPoint;
import com.carbot.app.map.MapHost;
import org.osmdroid.views.MapView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "CarBotMain";
    private static final GeoPoint DEFAULT_CENTER = new GeoPoint(31.5204, 74.3587);   // Lahore city centre (launch city)
    private static final double SEARCH_BIAS_DEGREES = 0.8;                            // ~90 km around the user

    private static final String PREFS_RECENT = "recent_searches";
    private static final String KEY_RECENT = "items";
    private static final int MAX_RECENT = 6;

    private static final String PREFS_SETTINGS = "settings";
    private static final String KEY_THEME = "theme";
    private static final int THEME_AUTO = 0;
    private static final int THEME_LIGHT = 1;
    private static final int THEME_DARK = 2;                   // default look

    private static final int[] ROUTE_COLORS = {0xFF64748B, 0xFFFF5C16, 0xFF9A8BB8};   // A, B, C
    private static final long ALERT_SHOW_MS = 8000;

    private MapView map;                       // Google map view (see MapHost)
    private MapHost host;                      // everything that talks to Google Maps
    private DrawerLayout drawer;
    private WindowInsetsControllerCompat bars;
    private FusedLocationProviderClient fused;
    private GeoPoint current;                  // last known device location
    private EditText etFrom;
    private EditText etTo;
    private TextView tvInfo;
    private TextView tvSearchHint;
    private TextView tvPrefsCardTitle;
    private TextView tvPrefsCardSub;
    private View searchLayer;
    private View tvNoRecent;
    private LinearLayout vehicleRow;
    private LinearLayout recentList;
    private final List<Recent> recents = new ArrayList<>();

    private SessionManager session;
    private ProfileStore store;
    private VehicleProfile vehicle;
    private RoutePrefs routePrefs;
    private RoutePlanner planner;
    private NavigationMonitor monitor;
    private RoutesLayer routesLayer;
    private PrefsLayer prefsLayer;
    private PlanResult plan;                   // routes currently on screen (null = none)
    private String planToName = "";
    private int selectedRoute;
    private boolean navigating;
    private String navInfoText = "";

    private OnBackPressedCallback clearRouteOnBack;
    private OnBackPressedCallback closeSearchOnBack;
    private OnBackPressedCallback closeRoutesOnBack;
    private OnBackPressedCallback closePrefsOnBack;
    private boolean autoPermissionRequest;    // permission asked automatically at launch (not by a tap)
    private int searchSeq;                     // bumped on every search/clear: stale async results are ignored

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable restoreInfo = () -> {
        if (navigating) showInfo(navInfoText);
    };
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private ActivityResultLauncher<String[]> permLauncher;

    private record Place(GeoPoint point, String subtitle) {}

    private record Recent(String name, String sub, double lat, double lon) {}

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applySavedTheme();                              // light / dark / auto, before the screen is built
        super.onCreate(savedInstanceState);
        session = new SessionManager(this);
        if (!session.isLoggedIn()) {
            openLogin();
            return;
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        setContentView(R.layout.activity_main);
        UiUtils.gradientText(findViewById(R.id.tvBrand));
        bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        InsetsHelper.pad(findViewById(R.id.topBar), true, false, false);       // top bar floats over the map
        InsetsHelper.pad(findViewById(R.id.bottomPanel), false, true, false);

        store = new ProfileStore(this);
        vehicle = store.loadVehicle();
        routePrefs = store.loadRoutePrefs();
        // Fast online routing engine first (OSRM/Google 0.5 - 1.5s response time), fallback to local engine if offline
        RouteProvider primaryFast = new OsrmClient(getPackageName());
        RouteProvider localFallback = new LocalRouteProvider(
                new OverpassSource(new File(getCacheDir(), "overpass"), getPackageName()),
                loadTrafficModel(), EngineConfig.defaults());
        RouteProvider provider = new FallbackProvider(primaryFast, localFallback);
        planner = new RoutePlanner(provider, new AssetHazardRepository(this), AppConfig.USE_SAMPLE_REPORTS);
        monitor = new NavigationMonitor(this);

        fused = LocationServices.getFusedLocationProviderClient(this);
        etFrom = findViewById(R.id.etFrom);
        etTo = findViewById(R.id.etTo);
        tvInfo = findViewById(R.id.tvInfo);
        tvPrefsCardTitle = findViewById(R.id.tvPrefsCardTitle);
        tvPrefsCardSub = findViewById(R.id.tvPrefsCardSub);

        permLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> onPermissionResult());

        clearRouteOnBack = addBack(this::clearRoute);

        initMap();
        setupVehicles();

        findViewById(R.id.btnLocate).setOnClickListener(v -> fetchLocation());
        findViewById(R.id.btnVehicleInfo).setOnClickListener(v -> showVehicleDialog(false, null));
        findViewById(R.id.prefsCard).setOnClickListener(v -> openPrefs());
        tvInfo.setOnClickListener(v -> { if (navigating) clearRoute(); });

        setupMenus();
        setupSearch();
        setupRoutes();                                   // registered before prefs: prefs sits on top of routes
        setupPrefs();
        updatePrefsCard();
        onLayersChanged();
        new com.carbot.app.hazards.HomeExtras(this, host).install();   // Phase 4: report button, hazard markers, AI chat

        etTo.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                onSearch();
                return true;
            }
            return false;
        });
        etFrom.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) etFrom.selectAll(); });

        if (hasLocationPermission()) {
            enableLocation();
        } else {
            autoPermissionRequest = true;
            askPermission();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map == null) return;
        // The user may have come back from Settings after allowing location / turning GPS on.
        if (hasLocationPermission()) {
            showMyLocation();
            if (current == null && isLocationOn()) fetchLocation();
        }
        if (navigating) startCameraAlerts();
    }

    @Override
    protected void onPause() {
        if (map != null) {
            monitor.stop();                              // no location tracking while the app is in the background
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        if (monitor != null) monitor.stop();
        super.onDestroy();
    }

    private OnBackPressedCallback addBack(Runnable action) {
        OnBackPressedCallback cb = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() { action.run(); }
        };
        getOnBackPressedDispatcher().addCallback(this, cb);
        return cb;
    }

    // ------------------------------------------------------------------ map + location

    private void initMap() {
        map = findViewById(R.id.map);
        host = new MapHost(this, map, DEFAULT_CENTER, 12f, null);   // Google Maps; lifecycle is forwarded by MapHost
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermission() {
        permLauncher.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION});
    }

    private void onPermissionResult() {
        boolean auto = autoPermissionRequest;
        autoPermissionRequest = false;
        if (hasLocationPermission()) {
            enableLocation();
        } else if (!auto) {
            if (!ActivityCompat.shouldShowRequestPermissionRationale(
                    this, Manifest.permission.ACCESS_FINE_LOCATION)) {
                // "Don't ask again": only the Settings screen can grant it now.
                showSettingsDialog(R.string.dialog_perm_title, R.string.dialog_perm_msg,
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            } else {
                toast(R.string.perm_needed);
            }
        }
    }

    private boolean isLocationOn() {
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        return lm != null && LocationManagerCompat.isLocationEnabled(lm);
    }

    private void enableLocation() {
        if (map == null || !hasLocationPermission()) return;
        showMyLocation();
        fetchLocation();
    }

    /** Blue "you are here" dot on the map. */
    private void showMyLocation() {
        host.setMyLocationEnabled(true);
    }

    private void fetchLocation() {
        withLocation(gp -> {
            if (map == null) return;
            host.moveTo(gp, 15f);
        }, null);
    }

    /** Gets a fresh device location (falls back to the last one) or explains what is missing. */
    @SuppressLint("MissingPermission")
    private void withLocation(Consumer<GeoPoint> ok, @Nullable Runnable fail) {
        if (!hasLocationPermission()) {
            askPermission();
            if (fail != null) fail.run();
            return;
        }
        if (!isLocationOn()) {
            showSettingsDialog(R.string.dialog_gps_title, R.string.dialog_gps_msg,
                    Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            if (fail != null) fail.run();
            return;
        }
        boolean fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        int priority = fine ? Priority.PRIORITY_HIGH_ACCURACY : Priority.PRIORITY_BALANCED_POWER_ACCURACY;
        fused.getCurrentLocation(priority, new CancellationTokenSource().getToken())
                .addOnSuccessListener(loc -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (loc != null) current = new GeoPoint(loc.getLatitude(), loc.getLongitude());
                    if (current != null) {
                        ok.accept(current);
                    } else {
                        toast(R.string.err_no_location);
                        if (fail != null) fail.run();
                    }
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    Log.w(TAG, "Location request failed");
                    if (current != null) {
                        ok.accept(current);
                    } else {
                        toast(R.string.err_no_location);
                        if (fail != null) fail.run();
                    }
                });
    }

    // ------------------------------------------------------------------ vehicles + route preferences (dashboard)

    private void setupVehicles() {
        vehicleRow = findViewById(R.id.vehicleRow);
        for (VehicleType t : VehicleType.values()) {
            View card = getLayoutInflater().inflate(R.layout.item_vehicle, vehicleRow, false);
            VehicleCards.bind(card, t);
            card.setOnClickListener(v -> pickVehicle(t));
            vehicleRow.addView(card);
        }
        refreshVehicleCards();
    }

    private void pickVehicle(VehicleType t) {
        vehicle = vehicle.withType(t);
        store.saveVehicle(vehicle);
        refreshVehicleCards();
    }

    private void refreshVehicleCards() {
        VehicleType[] all = VehicleType.values();
        for (int i = 0; i < all.length; i++) {
            VehicleCards.style(this, vehicleRow.getChildAt(i), all[i] == vehicle.type);
        }
    }

    private void showVehicleDialog(boolean first, @Nullable Runnable afterSave) {
        VehicleDialog.show(this, vehicle, first, saved -> {
            vehicle = saved;
            store.saveVehicle(saved);
            refreshVehicleCards();
            if (afterSave != null) afterSave.run();
        });
    }

    private void updatePrefsCard() {
        if (routePrefs.isDefault()) {
            tvPrefsCardTitle.setText(R.string.cb_prefs_card_title);
            tvPrefsCardSub.setText(R.string.cb_prefs_card_sub_default);
        } else {
            tvPrefsCardTitle.setText(R.string.cb_prefs_card_title_set);
            tvPrefsCardSub.setText(String.join(" · ", Fmt.prefsLines(this, routePrefs)));
        }
    }

    private void setupPrefs() {
        closePrefsOnBack = addBack(this::closePrefs);
        prefsLayer = new PrefsLayer(this, new PrefsLayer.Listener() {
            @Override
            public void onApplied(RoutePrefs prefs) { applyPrefs(prefs); }

            @Override
            public void onClose() { closePrefs(); }

            @Override
            public void onProfile(View anchor) { showAccountPopup(anchor); }
        });
    }

    private void openPrefs() {
        prefsLayer.show(routePrefs);
        closePrefsOnBack.setEnabled(true);
        onLayersChanged();
    }

    private void closePrefs() {
        prefsLayer.hide();
        closePrefsOnBack.setEnabled(false);
        onLayersChanged();
    }

    private void applyPrefs(RoutePrefs p) {
        routePrefs = p;
        store.saveRoutePrefs(p);
        updatePrefsCard();
        closePrefs();
        if (plan != null && routesLayer.isShown()) {
            plan = plan.rerank(p);                       // same routes, new ranking: no network needed
            selectedRoute = plan.ranking.recommended;
            routesLayer.update(plan, p);
            drawRoutes();
            fitRoutes(false);
        }
    }

    // ------------------------------------------------------------------ search layer + recent searches

    private void setupSearch() {
        searchLayer = findViewById(R.id.searchLayer);
        tvSearchHint = findViewById(R.id.tvSearchHint);
        recentList = findViewById(R.id.recentList);
        tvNoRecent = findViewById(R.id.tvNoRecent);
        InsetsHelper.pad(searchLayer, true, true, true);
        loadRecents();

        closeSearchOnBack = addBack(this::closeSearch);

        findViewById(R.id.searchBar).setOnClickListener(v -> onWhereTo());
        findViewById(R.id.btnSearchClose).setOnClickListener(v -> closeSearch());
        etTo.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) { refreshRecent(); }
        });
    }

    /** The vehicle must be confirmed once before the first route search. */
    private void onWhereTo() {
        if (vehicle.configured) openSearch();
        else showVehicleDialog(true, this::openSearch);
    }

    private void openSearch() {
        refreshRecent();
        searchLayer.setVisibility(View.VISIBLE);
        closeSearchOnBack.setEnabled(true);
        etTo.requestFocus();
        etTo.setSelection(etTo.getText().length());
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) etTo.post(() -> imm.showSoftInput(etTo, InputMethodManager.SHOW_IMPLICIT));
        onLayersChanged();
    }

    private void closeSearch() {
        hideKeyboard();
        etFrom.clearFocus();
        etTo.clearFocus();
        searchLayer.setVisibility(View.GONE);
        closeSearchOnBack.setEnabled(false);
        onLayersChanged();
    }

    private void setSearchBarText(@Nullable String text) {
        tvSearchHint.setText(text == null || text.isEmpty() ? getString(R.string.cb_search_where) : text);
    }

    private void loadRecents() {
        recents.clear();
        String raw = getSharedPreferences(PREFS_RECENT, MODE_PRIVATE).getString(KEY_RECENT, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                recents.add(new Recent(o.getString("name"), o.optString("sub", ""),
                        o.getDouble("lat"), o.getDouble("lon")));
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not read recent searches");
        }
    }

    private void saveRecent(String name, Place place) {
        recents.removeIf(r -> r.name().equalsIgnoreCase(name));
        recents.add(0, new Recent(name, place.subtitle(),
                place.point().getLatitude(), place.point().getLongitude()));
        while (recents.size() > MAX_RECENT) recents.remove(recents.size() - 1);
        try {
            JSONArray arr = new JSONArray();
            for (Recent r : recents) {
                arr.put(new JSONObject()
                        .put("name", r.name()).put("sub", r.sub())
                        .put("lat", r.lat()).put("lon", r.lon()));
            }
            getSharedPreferences(PREFS_RECENT, MODE_PRIVATE).edit()
                    .putString(KEY_RECENT, arr.toString()).apply();
        } catch (Exception e) {
            Log.w(TAG, "Could not save recent searches");
        }
    }

    /** Rebuilds the recent list; typing in the TO field filters it. */
    private void refreshRecent() {
        if (recentList == null) return;
        String filter = etTo.getText().toString().trim().toLowerCase(Locale.ROOT);
        recentList.removeAllViews();
        int shown = 0;
        for (Recent r : recents) {
            if (!filter.isEmpty() && !r.name().toLowerCase(Locale.ROOT).contains(filter)) continue;
            View row = getLayoutInflater().inflate(R.layout.item_recent, recentList, false);
            ((TextView) row.findViewById(R.id.recentName)).setText(r.name());
            TextView sub = row.findViewById(R.id.recentSub);
            sub.setText(r.sub());
            sub.setVisibility(r.sub().isEmpty() ? View.GONE : View.VISIBLE);
            TextView dist = row.findViewById(R.id.recentDist);
            if (current != null) {
                float[] res = new float[1];
                Location.distanceBetween(current.getLatitude(), current.getLongitude(),
                        r.lat(), r.lon(), res);
                dist.setText(Fmt.distance(this, res[0]));
            } else {
                dist.setText("");
            }
            row.setOnClickListener(v ->
                    search(r.name(), new Place(new GeoPoint(r.lat(), r.lon()), r.sub())));
            recentList.addView(row);
            shown++;
        }
        tvNoRecent.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ search -> route planning

    private void onSearch() {
        search(etTo.getText().toString().trim(), null);
    }

    /** {@code known} is set when the place comes from a recent search (no geocoding needed). */
    private void search(String to, @Nullable Place known) {
        if (to.isEmpty()) {
            etTo.requestFocus();
            return;
        }
        if (!isOnline()) {
            toast(R.string.cb_err_network);
            return;
        }
        etTo.setText(to);
        closeSearch();
        final int seq = ++searchSeq;
        monitor.stop();
        navigating = false;
        plan = null;
        routesLayer.hide();
        closeRoutesOnBack.setEnabled(false);
        clearMapOverlays();
        setSearchBarText(to);
        showInfo(getString(R.string.cb_finding_routes));

        String from = etFrom.getText().toString().trim();
        resolveOrigin(from, seq, origin -> {
            if (known != null) {
                planRoutes(origin, known.point(), to, seq);
            } else {
                geocode(to, origin, seq, dest -> {
                    saveRecent(to, dest);
                    planRoutes(origin, dest.point(), to, seq);
                });
            }
        });
    }

    private void resolveOrigin(String text, int seq, Consumer<GeoPoint> ok) {
        if (text.isEmpty() || text.equalsIgnoreCase(getString(R.string.current_location))) {
            withLocation(
                    gp -> { if (!stale(seq)) ok.accept(gp); },
                    () -> { if (!stale(seq)) hideInfo(); });
        } else {
            geocode(text, current, seq, place -> ok.accept(place.point()));
        }
    }

    /** Place name -> coordinates (Android Geocoder), preferring results near {@code bias}. */
    @SuppressWarnings("deprecation")
    private void geocode(String query, @Nullable GeoPoint bias, int seq, Consumer<Place> ok) {
        io.execute(() -> {
            final boolean unavailable = !Geocoder.isPresent();
            Place found = null;
            if (!unavailable) {
                try {
                    Geocoder g = new Geocoder(this, Locale.getDefault());
                    List<Address> list = null;
                    if (bias != null) {
                        list = g.getFromLocationName(query, 1,
                                bias.getLatitude() - SEARCH_BIAS_DEGREES, bias.getLongitude() - SEARCH_BIAS_DEGREES,
                                bias.getLatitude() + SEARCH_BIAS_DEGREES, bias.getLongitude() + SEARCH_BIAS_DEGREES);
                    }
                    if (list == null || list.isEmpty()) list = g.getFromLocationName(query, 1);
                    if (list != null && !list.isEmpty()) {
                        Address address = list.get(0);
                        found = new Place(
                                new GeoPoint(address.getLatitude(), address.getLongitude()),
                                subtitleOf(address));
                    }
                } catch (IOException e) {
                    Log.w(TAG, "Geocoder failed");
                }
            }
            final Place result = found;
            runOnUiThread(() -> {
                if (stale(seq)) return;
                if (result != null) {
                    ok.accept(result);
                } else {
                    hideInfo();
                    if (unavailable) toast(R.string.err_geocoder_missing);
                    else toast(R.string.err_place_not_found, query);
                }
            });
        });
    }

    /** "Gulberg III, Lahore" style second line for a recent search. */
    private static String subtitleOf(Address a) {
        List<String> parts = new ArrayList<>();
        for (String p : new String[]{a.getSubLocality(), a.getLocality(), a.getAdminArea()}) {
            if (p != null && !p.isEmpty() && !parts.contains(p)) parts.add(p);
        }
        return String.join(", ", parts);
    }

    private void planRoutes(GeoPoint from, GeoPoint to, String toName, int seq) {
        final RoutePrefs prefs = routePrefs;
        final VehicleRules rules = vehicle.rules();
        io.execute(() -> {
            PlanResult result = null;
            RouteException error = null;
            try {
                result = planner.plan(toLatLon(from), toLatLon(to), prefs, rules, System.currentTimeMillis());
            } catch (RouteException e) {
                error = e;
            } catch (RuntimeException e) {
                Log.w(TAG, "Route planning failed");
                error = new RouteException(RouteException.Kind.BAD_DATA);
            }
            final PlanResult p = result;
            final RouteException err = error;
            runOnUiThread(() -> {
                if (stale(seq)) return;
                hideInfo();
                if (p != null) showRoutes(p, toName);
                else toast(messageFor(err));
            });
        });
    }

    private @StringRes int messageFor(@Nullable RouteException e) {
        if (e == null) return R.string.cb_err_service;
        return switch (e.kind) {
            case NETWORK -> R.string.cb_err_network;
            case NO_ROUTE -> R.string.cb_err_no_route;
            case BAD_DATA -> R.string.cb_err_bad_data;
            case UNSUPPORTED -> R.string.cb_err_unsupported;
            default -> R.string.cb_err_service;
        };
    }

    /** Typical-day congestion by hour, learned from the Lahore dataset; no effect if the file is missing. */
    private TrafficModel loadTrafficModel() {
        try {
            return TrafficModel.fromJson(AssetText.read(this, "traffic_model.json"));
        } catch (Exception e) {
            Log.w(TAG, "traffic_model.json unavailable, times will not include traffic");
            return TrafficModel.neutral();
        }
    }

    private boolean isOnline() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return true;                     // cannot tell: try anyway
        try {
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (SecurityException e) {
            return true;
        }
    }

    private boolean stale(int seq) {
        return seq != searchSeq || isFinishing() || isDestroyed();
    }

    private static LatLon toLatLon(GeoPoint p) {
        return new LatLon(p.getLatitude(), p.getLongitude());
    }

    private static List<GeoPoint> toGeo(List<LatLon> pts) {
        List<GeoPoint> out = new ArrayList<>(pts.size());
        for (LatLon p : pts) out.add(new GeoPoint(p.lat(), p.lon()));
        return out;
    }

    // ------------------------------------------------------------------ "Choose your route" screen

    private void setupRoutes() {
        closeRoutesOnBack = addBack(this::clearRoute);
        routesLayer = new RoutesLayer(this, new RoutesLayer.Listener() {
            @Override
            public void onBack() { clearRoute(); }

            @Override
            public void onChangePrefs() { openPrefs(); }

            @Override
            public void onSelect(int index) {
                selectedRoute = index;
                drawRoutes();
            }

            @Override
            public void onStart() { startNavigation(); }

            @Override
            public void onProfile(View anchor) { showAccountPopup(anchor); }
        });
    }

    private void showRoutes(PlanResult p, String toName) {
        plan = p;
        planToName = toName;
        navigating = false;
        selectedRoute = p.ranking.recommended;
        String from = etFrom.getText().toString().trim();
        if (from.isEmpty()) from = getString(R.string.current_location);
        routesLayer.show(p, vehicle, routePrefs, from, toName);
        closeRoutesOnBack.setEnabled(true);
        drawRoutes();
        onLayersChanged();
        fitRoutes(false);
    }

    private void startNavigation() {
        if (plan == null) return;
        navigating = true;
        routesLayer.hide();
        closeRoutesOnBack.setEnabled(false);
        clearRouteOnBack.setEnabled(true);
        RouteCandidate r = plan.ranking.ordered.get(selectedRoute);
        navInfoText = getString(R.string.route_info, planToName,
                Fmt.distance(this, r.meters), Fmt.duration(this, r.seconds));
        showInfo(navInfoText);
        drawRoutes();
        onLayersChanged();
        fitRoutes(true);
        startCameraAlerts();
    }

    private void startCameraAlerts() {
        if (plan == null || !routePrefs.cameraAlerts) return;
        if (!hasLocationPermission() || !isLocationOn()) return;
        monitor.start(plan.ranking.ordered.get(selectedRoute), meters -> {
            tvInfo.setText(getString(R.string.cb_alert_camera, meters));
            tvInfo.setVisibility(View.VISIBLE);
            tvInfo.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            ui.removeCallbacks(restoreInfo);
            ui.postDelayed(restoreInfo, ALERT_SHOW_MS);
        });
    }

    private void clearRoute() {
        searchSeq++;                                     // cancels any search still in flight
        monitor.stop();
        ui.removeCallbacks(restoreInfo);
        navigating = false;
        plan = null;
        routesLayer.hide();
        closeRoutesOnBack.setEnabled(false);
        clearRouteOnBack.setEnabled(false);
        clearMapOverlays();
        hideInfo();
        etTo.setText("");
        setSearchBarText(null);
        onLayersChanged();
    }

    // ------------------------------------------------------------------ drawing routes on the map

    private void drawRoutes() {
        clearMapOverlays();
        if (plan == null) return;
        List<RouteCandidate> routes = plan.ranking.ordered;

        for (int pass = 0; pass < 2; pass++) {           // unselected first, selected on top
            for (int i = 0; i < routes.size(); i++) {
                boolean sel = i == selectedRoute;
                if ((navigating && !sel) || (pass == 1) != sel) continue;
                host.addRouteLine(toGeo(routes.get(i).points), ROUTE_COLORS[i % ROUTE_COLORS.length],
                        dp(sel ? 6 : 4), sel ? 255 : 170, sel);
            }
        }

        List<GeoPoint> chosen = toGeo(routes.get(selectedRoute).points);
        addMarker(chosen.get(0), getString(R.string.cb_label_from));
        addMarker(chosen.get(chosen.size() - 1), planToName);

        if (!navigating) {
            for (int i = 0; i < routes.size(); i++) {
                LatLon at = GeoMath.pointAtFraction(routes.get(i).points, 0.35 + 0.15 * i);
                final int index = i;
                host.addRouteMarker(new GeoPoint(at.lat(), at.lon()), null, tagIcon(Fmt.letter(i)).getBitmap(),
                        0.5f, 0.5f, () -> ui.post(() -> routesLayer.select(index)));   // same as tapping the card
            }
        }
    }

    private BitmapDrawable tagIcon(String letter) {
        int size = dp(30);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(Color.WHITE);
        c.drawRoundRect(new RectF(0, 0, size, size), dp(8), dp(8), bg);
        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setColor(0xFF1F2937);
        txt.setTextSize(dp(15));
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        txt.setTextAlign(Paint.Align.CENTER);
        c.drawText(letter, size / 2f, size / 2f - (txt.descent() + txt.ascent()) / 2f, txt);
        return new BitmapDrawable(getResources(), bmp);
    }

    /** Zooms so the routes sit in the part of the map not hidden by the header / route cards. */
    private void fitRoutes(boolean selectedOnly) {
        if (plan == null || map == null) return;
        List<GeoPoint> all = new ArrayList<>();
        List<RouteCandidate> rs = plan.ranking.ordered;
        for (int i = 0; i < rs.size(); i++) {
            if (!selectedOnly || i == selectedRoute) all.addAll(toGeo(rs.get(i).points));
        }
        final boolean covered = routesLayer.isShown();
        View ref = covered ? routesLayer.header() : map;
        afterLayout(ref, () -> {
            int[] cover = covered ? routesLayer.coverOver(map) : new int[]{0, 0};
            host.fit(all, cover[0], cover[1], dp(32));        // Google keeps the covered strips free (map padding)
        });
    }

    /** Runs once, after the next layout pass of the view (so sizes are final). */
    private void afterLayout(View ref, Runnable r) {
        ref.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ref.getViewTreeObserver().removeOnPreDrawListener(this);
                r.run();
                return true;
            }
        });
        ref.invalidate();
    }

    private void addMarker(GeoPoint p, String title) {
        host.addRouteMarker(p, title, null, 0.5f, 1f, null);
    }

    /** Removes only the route/markers; the map and "you are here" dot stay. */
    private void clearMapOverlays() {
        if (host != null) host.clearRoute();
    }

    // ------------------------------------------------------------------ system bars

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** The dashboard map is light even in the dark theme, so its status-bar icons must be dark. */
    private void onLayersChanged() {
        boolean layerOnTop = searchLayer.getVisibility() == View.VISIBLE
                || prefsLayer.isShown() || routesLayer.isShown();
        boolean night = isNight();
        bars.setAppearanceLightStatusBars(!night || !layerOnTop);
        bars.setAppearanceLightNavigationBars(!night);
    }

    // ------------------------------------------------------------------ menu, account popup, sign out

    private void setupMenus() {
        drawer = findViewById(R.id.drawer);

        OnBackPressedCallback closeDrawerOnBack = addBack(() -> drawer.closeDrawer(GravityCompat.START));
        drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(@NonNull View v) { closeDrawerOnBack.setEnabled(true); }

            @Override
            public void onDrawerClosed(@NonNull View v) { closeDrawerOnBack.setEnabled(false); }
        });

        findViewById(R.id.btnMenu).setOnClickListener(v -> drawer.openDrawer(GravityCompat.START));
        findViewById(R.id.btnProfile).setOnClickListener(this::showAccountPopup);
        findViewById(R.id.btnDrawerClose).setOnClickListener(v -> drawer.closeDrawer(GravityCompat.START));
        findViewById(R.id.itemHome).setOnClickListener(v -> drawer.closeDrawer(GravityCompat.START));
        findViewById(R.id.itemChat).setOnClickListener(v -> toast(R.string.cb_coming_soon));
        findViewById(R.id.itemVehicle).setOnClickListener(v -> {
            drawer.closeDrawer(GravityCompat.START);
            showVehicleDialog(false, null);
        });
        findViewById(R.id.itemAbout).setOnClickListener(v -> {
            drawer.closeDrawer(GravityCompat.START);
            showAbout();
        });
        findViewById(R.id.itemTheme).setOnClickListener(v -> {
            drawer.closeDrawer(GravityCompat.START);
            showThemeDialog();
        });
        ((TextView) findViewById(R.id.tvThemeValue)).setText(themeLabel(savedTheme()));
        findViewById(R.id.itemSignOut).setOnClickListener(v -> {
            drawer.closeDrawer(GravityCompat.START);
            confirmSignOut();
        });
    }

    /** "Your account" card that drops down from the profile button. */
    private void showAccountPopup(View anchor) {
        View content = getLayoutInflater().inflate(R.layout.dialog_account, findViewById(android.R.id.content), false);
        PopupWindow popup = new PopupWindow(content, dp(300), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(dp(12));
        content.findViewById(R.id.btnAccountClose).setOnClickListener(v -> popup.dismiss());
        content.findViewById(R.id.rowVehicle).setOnClickListener(v -> {
            popup.dismiss();
            showVehicleDialog(false, null);
        });
        content.findViewById(R.id.rowSignOut).setOnClickListener(v -> {
            popup.dismiss();
            confirmSignOut();
        });
        popup.showAsDropDown(anchor, 0, dp(8), Gravity.END);
    }

    /** "Sign out of CarBot?" confirmation. */
    private void confirmSignOut() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(R.layout.dialog_sign_out);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.88),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.findViewById(R.id.btnCancel).setOnClickListener(v -> d.dismiss());
        d.findViewById(R.id.btnConfirmSignOut).setOnClickListener(v -> {
            d.dismiss();
            signOut();
        });
        d.show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.brand_name)
                .setMessage(getString(R.string.cb_about_msg, BuildConfig.VERSION_NAME))
                .setPositiveButton(R.string.btn_close, null)
                .show();
    }

    private void signOut() {
        monitor.stop();
        session.clear();                               // signed out locally right away
        CredentialManager.create(this).clearCredentialStateAsync(
                new ClearCredentialStateRequest(),
                new CancellationSignal(),
                ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<>() {
                    @Override
                    public void onResult(Void result) { openLogin(); }

                    @Override
                    public void onError(@NonNull ClearCredentialException e) {
                        Log.w(TAG, "clearCredentialState failed");
                        openLogin();
                    }
                });
    }

    private void openLogin() {
        if (isFinishing()) return;
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    // ------------------------------------------------------------------ light / dark / auto

    private int savedTheme() {
        return getSharedPreferences(PREFS_SETTINGS, MODE_PRIVATE).getInt(KEY_THEME, THEME_DARK);
    }

    private static int nightModeFor(int theme) {
        switch (theme) {
            case THEME_LIGHT: return AppCompatDelegate.MODE_NIGHT_NO;
            case THEME_DARK:  return AppCompatDelegate.MODE_NIGHT_YES;
            default:          return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }

    private void applySavedTheme() {
        AppCompatDelegate.setDefaultNightMode(nightModeFor(savedTheme()));
    }

    private String themeLabel(int theme) {
        return getString(theme == THEME_LIGHT ? R.string.cb_theme_light
                : theme == THEME_DARK ? R.string.cb_theme_dark
                : R.string.cb_theme_auto);
    }

    private void showThemeDialog() {
        String[] labels = {themeLabel(THEME_AUTO), themeLabel(THEME_LIGHT), themeLabel(THEME_DARK)};
        int now = savedTheme();
        new AlertDialog.Builder(this)
                .setTitle(R.string.cb_appearance)
                .setSingleChoiceItems(labels, now, (d, which) -> {
                    d.dismiss();
                    if (which == now) return;
                    getSharedPreferences(PREFS_SETTINGS, MODE_PRIVATE).edit()
                            .putInt(KEY_THEME, which).apply();
                    AppCompatDelegate.setDefaultNightMode(nightModeFor(which));   // recreates the screen
                })
                .setNegativeButton(R.string.cb_btn_cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ helpers

    private void showSettingsDialog(@StringRes int title, @StringRes int message, String settingsAction) {
        Intent intent = new Intent(settingsAction);
        if (Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(settingsAction)) {
            intent.setData(Uri.fromParts("package", getPackageName(), null));
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.btn_open_settings, (d, w) -> {
                    try {
                        startActivity(intent);
                    } catch (ActivityNotFoundException ignored) {
                        // no settings screen to open
                    }
                })
                .setNegativeButton(R.string.btn_not_now, null)
                .show();
    }

    private void showInfo(String text) {
        tvInfo.setText(text);
        tvInfo.setVisibility(View.VISIBLE);
    }

    private void hideInfo() {
        tvInfo.setVisibility(View.GONE);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        View focus = getCurrentFocus();
        if (imm != null && focus != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(@StringRes int message, Object... args) {
        Toast.makeText(this, getString(message, args), Toast.LENGTH_LONG).show();
    }
}
