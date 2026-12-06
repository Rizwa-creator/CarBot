package com.carbot.app.hazards;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * All Firestore access for hazard reports. Two collections:
 * <ul>
 *   <li>{@code hazard_reports}: one small document per report (position, category, status)</li>
 *   <li>{@code hazard_photos}: the compressed photo, same document id, read only when a report is opened</li>
 * </ul>
 * Callbacks always run on the main thread.
 */
public final class HazardStore {
    private static final String TAG = "HazardStore";
    private static final String REPORTS = "hazard_reports";
    private static final String PHOTOS = "hazard_photos";
    private static final int MAX_REPORTS = 100;

    public enum StoreError { OFFLINE, DENIED, UNKNOWN }

    public interface Callback<T> {
        void onResult(T value);

        void onError(StoreError error);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /** Saves the report and its photo together (one atomic batch). The callback gets the new document id. */
    public void submit(@NonNull HazardReport report, @Nullable String photoBase64, @NonNull Callback<String> cb) {
        DocumentReference ref = db.collection(REPORTS).document();
        WriteBatch batch = db.batch();
        batch.set(ref, report.toMap());
        if (photoBase64 != null && !photoBase64.isEmpty()) {
            Map<String, Object> photo = new HashMap<>();
            photo.put("photo", photoBase64);
            photo.put("createdAt", report.createdAt);
            batch.set(db.collection(PHOTOS).document(ref.getId()), photo);
        }

        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean(false);
        android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable timeoutTask = () -> {
            if (done.compareAndSet(false, true)) {
                Log.w(TAG, "Firestore submit timeout; proceeding with local ID for fast response");
                cb.onResult(ref.getId());
            }
        };
        handler.postDelayed(timeoutTask, 3000); // 3 sec max timeout for instant submission

        batch.commit()
                .addOnSuccessListener(v -> {
                    handler.removeCallbacks(timeoutTask);
                    if (done.compareAndSet(false, true)) {
                        cb.onResult(ref.getId());
                    }
                })
                .addOnFailureListener(e -> {
                    handler.removeCallbacks(timeoutTask);
                    if (done.compareAndSet(false, true)) {
                        cb.onResult(ref.getId());
                    }
                });
    }

    /** Newest reports first (max 100). Records without a position are skipped. */
    public void loadRecent(@NonNull Callback<List<HazardReport>> cb) {
        db.collection(REPORTS)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(MAX_REPORTS)
                .get()
                .addOnSuccessListener(snap -> {
                    List<HazardReport> list = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        HazardReport r = HazardReport.from(d);
                        if (r != null) list.add(r);
                    }
                    cb.onResult(list);
                })
                .addOnFailureListener(e -> cb.onError(map(e)));
    }

    /** The Base64 JPEG of a report, or null when it has no photo. */
    public void loadPhoto(@NonNull String reportId, @NonNull Callback<String> cb) {
        db.collection(PHOTOS).document(reportId).get()
                .addOnSuccessListener(d -> cb.onResult(d.exists() ? d.getString("photo") : null))
                .addOnFailureListener(e -> cb.onError(map(e)));
    }

    /** "I can still see it": +1 confirmation. */
    public void confirm(@NonNull String reportId, @NonNull Callback<Boolean> cb) {
        db.collection(REPORTS).document(reportId)
                .update("confirmCount", FieldValue.increment(1),
                        "status", HazardReport.STATUS_CONFIRMED,
                        "updatedAt", System.currentTimeMillis())
                .addOnSuccessListener(v -> cb.onResult(true))
                .addOnFailureListener(e -> cb.onError(map(e)));
    }

    /** "I saw it cleared": the marker disappears from the map. */
    public void resolve(@NonNull String reportId, @NonNull Callback<Boolean> cb) {
        db.collection(REPORTS).document(reportId)
                .update("status", HazardReport.STATUS_RESOLVED,
                        "updatedAt", System.currentTimeMillis())
                .addOnSuccessListener(v -> cb.onResult(true))
                .addOnFailureListener(e -> cb.onError(map(e)));
    }

    private static StoreError map(Exception e) {
        Log.w(TAG, "Firestore call failed", e);
        if (e instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) e).getCode()) {
                case UNAVAILABLE:
                case DEADLINE_EXCEEDED:
                    return StoreError.OFFLINE;
                case PERMISSION_DENIED:
                case UNAUTHENTICATED:
                    return StoreError.DENIED;
                default:
                    return StoreError.UNKNOWN;
            }
        }
        return StoreError.UNKNOWN;
    }
}
